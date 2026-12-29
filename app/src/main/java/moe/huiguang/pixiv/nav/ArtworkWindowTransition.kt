/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.nav

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.PixelCopy
import android.view.WindowInsets
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInWindow
import androidx.lifecycle.lifecycleScope
import com.itgsa.animation.sharedview.ViewAnimationConfig
import com.itgsa.animation.sharedview.ViewAnimationExtras
import com.itgsa.animation.sharedview.ViewAnimationListener
import com.itgsa.animation.sharedview.ViewAnimationManager
import com.itgsa.animation.sharedview.ViewAnimationType
import java.lang.ref.WeakReference
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import moe.huiguang.pixiv.BuildConfig
import moe.huiguang.pixiv.HikariActivity
import moe.huiguang.pixiv.design.components.ArtworkAnchor
import moe.huiguang.pixiv.design.components.BarRole
import moe.huiguang.pixiv.design.components.CardCapture

internal class ArtworkWindowTransition {
    private var pending = false
    private val main = Handler(Looper.getMainLooper())
    private val returns = ReturnGate(
        schedule = { task, ms -> main.postDelayed(task, ms) },
        remove = main::removeCallbacks,
        interrupt = { key ->
            val cancelled = guarded { ViewAnimationManager.cancelCurrentViewAnimation() } == true
            if (BuildConfig.DEBUG) Log.i(TAG, "Interrupt #$key accepted=$cancelled")
            cancelled
        },
        nextFrame = { task -> android.view.Choreographer.getInstance().postFrameCallback { task() } },
    )

    fun selectTab(select: () -> Unit) {
        val start = SystemClock.uptimeMillis()
        returns.select {
            if (Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, "tabWaitMs=${SystemClock.uptimeMillis() - start}")
            select()
        }
    }

    var source: ArtworkAnchor? = null
    val supported = try {
        val version = ViewAnimationManager.isViewAnimationSupported()
        if (BuildConfig.DEBUG) Log.i(TAG, "protocol=$version returnBitmap=${version > 0 && supportsReturnBitmap}")
        version > 0
    } catch (e: RuntimeException) {
        Log.w("ArtworkMotion", "Protocol unavailable", e)
        false
    } catch (e: LinkageError) {
        Log.w("ArtworkMotion", "Protocol unavailable", e)
        false
    }

    private class Still(val bounds: Rect, val bitmap: Bitmap, val reservation: MotionBudget.Reservation) {
        var result: Boolean? = null
        var onResult: ((Boolean) -> Unit)? = null

        fun copied(ok: Boolean) {
            result = ok
            val notify = onResult
            onResult = null
            notify?.invoke(ok)
        }

        fun discard() {
            // PixelCopy cannot be cancelled. Keep its allocation charged until completion.
            if (result == null) {
                reservation.submitted(SystemClock.uptimeMillis())
                onResult = { reservation.release() }
            } else reservation.release()
        }
    }
    private class Press(val anchor: ArtworkAnchor, val area: Area, val frame: Still)
    private var still: Press? = null
    private class LayerPress(
        val area: Area, val slot: MotionBudget.Reservation, val image: Deferred<Bitmap?>,
    ) {
        fun discard() {
            image.cancel()
            image.invokeOnCompletion { slot.release() }
        }
    }
    private var layerPress: LayerPress? = null

    private fun record(host: HikariActivity, area: Area, timeoutMs: Long = COPY_WAIT_MS): LayerPress? {
        val capture = area.capture ?: return null
        val start = SystemClock.uptimeMillis()
        val slot = budget.reserve(area.bounds.width(), area.bounds.height(), start) ?: return null
        val image = host.lifecycleScope.async {
            try {
                withTimeoutOrNull(timeoutMs) { capture.capture(area.crop) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: RuntimeException) {
                null
            } catch (_: OutOfMemoryError) {
                null
            } finally {
                if (BuildConfig.DEBUG) Log.d(TAG, "captureMs=${SystemClock.uptimeMillis() - start}")
            }
        }
        return LayerPress(area, slot, image)
    }
    private var copyingPress = false
    private var spare: Still? = null
    private val dropSpare = Runnable {
        spare?.reservation?.release()
        spare = null
    }

    private fun allocate(bounds: Rect, allowReuse: Boolean): Still? {
        val width = bounds.width()
        val height = bounds.height()
        val old = spare
        if (old != null) {
            main.removeCallbacks(dropSpare)
            spare = null
            if (allowReuse && old.bitmap.width == width && old.bitmap.height == height) {
                return Still(bounds, old.bitmap, old.reservation)
            }
            old.reservation.release()
        }
        val slot = budget.reserve(width, height, SystemClock.uptimeMillis()) ?: return null
        return try {
            Still(bounds, Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888), slot)
        } catch (_: OutOfMemoryError) {
            slot.release()
            null
        }
    }

    // Request the last presented frame before COUI applies its press tint and scale.
    fun prepare(host: HikariActivity, anchor: ArtworkAnchor): () -> Unit {
        if (!host.motionEnabled || pending || copyingPress || still != null || layerPress != null || !host.hasWindowFocus()) return {}
        val area = Target(host, anchor).area() ?: return {}
        if (area.avoid && area.capture != null) {
            val press = record(host, area) ?: return {}
            layerPress = press
            return { main.post {
                if (layerPress === press) {
                    layerPress = null
                    press.discard()
                }
            } }
        }
        val bounds = area.bounds
        val trace = Log.isLoggable(TAG, Log.DEBUG)
        val started = if (trace) android.os.SystemClock.elapsedRealtimeNanos() else 0L
        val reuse = spare?.bitmap
        val frame = allocate(bounds, allowReuse = true) ?: return {}
        if (trace) Log.d(TAG, "prepare bytes=${frame.bitmap.byteCount} reused=${reuse === frame.bitmap}")
        still = Press(anchor, area, frame)
        copyingPress = true
        try {
            PixelCopy.request(host.window, Rect(bounds), frame.bitmap, { status ->
                copyingPress = false
                if (trace) Log.d(TAG, "copy status=$status us=${(android.os.SystemClock.elapsedRealtimeNanos() - started) / 1000}")
                frame.copied(status == PixelCopy.SUCCESS)
            }, main)
        } catch (_: IllegalArgumentException) {
            copyingPress = false
            frame.result = false
        }
        return { main.post {
            if (still?.frame === frame) {
                still = null
                if (trace) Log.d(TAG, "prepare unused")
                // open() detaches claimed frames. Never reuse a ROM-owned or in-flight bitmap.
                if (frame.result == true && frame.bitmap.byteCount <= 1024 * 1024) {
                    frame.bitmap.eraseColor(0)
                    spare = frame
                    main.postDelayed(dropSpare, 2000L)
                } else frame.discard()
            }
        } }
    }

    fun open(
        host: HikariActivity,
        route: Route,
        source: ArtworkAnchor?,
        viewerReturnKey: Long = 0L,
        fallback: () -> Unit,
    ) {
        if (pending) return
        if (!host.hasWindowFocus()) return fallback()
        if (source == null) return fallback()
        val started = SystemClock.uptimeMillis()
        fun reject(reason: String) {
            if (BuildConfig.DEBUG) Log.d(TAG, "fallback=$reason waitMs=${SystemClock.uptimeMillis() - started}")
            fallback()
        }
        val entry = when (route) {
            Route.Settings, Route.AppearanceSettings -> SettingsEntryState.read(host, route == Route.AppearanceSettings)
            else -> null
        }
        val openedPage = when (route) {
            is Route.Viewer -> route.page
            is Route.NovelImageViewer -> route.page
            is Route.FanboxImageViewer -> route.page
            else -> null
        }
        val target = Target(host, source, openedPage, entry)
        val area = target.area() ?: return reject("bounds")
        val bounds = area.bounds
        val prepared = still?.takeIf { it.anchor === source }?.let {
            still = null
            if (it.area == area) it.frame else {
                it.frame.discard()
                null
            }
        }
        // The capture is unique to this card, including its current filter and badges.
        val layer = layerPress?.let {
            layerPress = null
            if (it.area == area) it else {
                it.discard()
                null
            }
        }
        val color = source.color
        val radius = minOf(source.radiusPx, minOf(bounds.width(), bounds.height()) * 0.5f)
        // The ROM can draw the bitmap at native size from the top-left of the supplied rect.
        var timeout: Runnable? = null
        fun submit(frame: Still, success: Boolean) {
            val bitmap = frame.bitmap
            timeout?.let(main::removeCallbacks)
            pending = false
            if (host.isFinishing || host.isDestroyed || !host.hasWindowFocus()) return frame.discard()
            val copiedAt = SystemClock.uptimeMillis()
            val waited = copiedAt - started
            if (!host.motionEnabled || !success || waited > COPY_WAIT_MS || target.area() != area) {
                frame.discard()
                return reject(when {
                    waited >= COPY_WAIT_MS -> "timeout"
                    !success -> "copy"
                    else -> "changed"
                })
            }
            val key = ++sequence
            val options = guarded {
                val rect = target.toProtocolBounds(Rect(bounds)) ?: return@guarded null
                val config = ViewAnimationConfig().setColor(color)
                ViewAnimationManager.makeViewAnimationOptions(
                    bitmap, rect, radius, config.toBundle(), Listener(key, WeakReference(this), frame.reservation, WeakReference(host.avoidance)),
                )?.toBundle()
            } ?: run {
                frame.reservation.release()
                return reject("options")
            }
            frame.reservation.submitted(SystemClock.uptimeMillis())
            target.rememberLanding(area)
            active[key] = target
            val intent = PageActivity.intent(host, route)
                .putExtra(KEY, key)
                .apply {
                    if (viewerReturnKey != 0L) {
                        putExtra(PageActivity.EXTRA_VIEWER_RETURN_KEY, viewerReturnKey)
                    }
                }
            try {
                // Launch immediately. Start the bar's clock when the ROM starts moving the image.
                // An unobstructed follow-up tap also supersedes the previous return.
                host.avoidance.arm(key, area.plan)
                host.startActivity(intent, options)
                val launched = SystemClock.uptimeMillis()
                if (BuildConfig.DEBUG) Log.d(TAG, "avoid=${area.plan} waitMs=$waited totalMs=${launched - started} bytes=${bitmap.byteCount}")
                if (BuildConfig.DEBUG) Log.i(TAG, "Opened ${route.javaClass.simpleName} #$key at $bounds prePress=${prepared != null || layer != null} handoffMs=${launched - copiedAt}")
            } catch (e: RuntimeException) {
                host.avoidance.finish(key)
                frame.reservation.release()
                active.remove(key)
                Log.w(TAG, "Window options rejected", e)
                return fallback()
            }
        }
        if (area.avoid && area.capture != null) {
            val press = layer ?: record(host, area) ?: return reject("budget")
            pending = true
            host.lifecycleScope.launch {
                var claimed = press
                val image = try {
                    val first = press.image.await()
                    // A failed speculative read must not consume the actual tap's budget.
                    val remaining = started + COPY_WAIT_MS - SystemClock.uptimeMillis()
                    if (first == null && layer != null && remaining > 0) {
                        press.discard()
                        val retry = record(host, area, remaining)
                        if (retry != null) claimed = retry
                        retry?.image?.await()
                    } else first
                } catch (e: CancellationException) {
                    claimed.discard()
                    throw e
                } finally {
                    pending = false
                }
                if (image == null || image.width != bounds.width() || image.height != bounds.height()) {
                    claimed.discard()
                    if (!host.isDestroyed && !host.isFinishing && host.hasWindowFocus()) reject("layer")
                    return@launch
                }
                submit(Still(bounds, image, claimed.slot).apply { copied(true) }, true)
            }
            return
        }
        val frame = prepared ?: allocate(bounds, allowReuse = false) ?: return reject("budget")
        val bitmap = frame.bitmap
        pending = true
        fun complete(success: Boolean) = submit(frame, success)
        frame.result?.let { return complete(it) }
        frame.onResult = ::complete
        timeout = Runnable { complete(false) }
        main.postAtTime(timeout, started + COPY_WAIT_MS)
        if (prepared != null) return
        try {
            PixelCopy.request(host.window, Rect(bounds), bitmap, { frame.copied(it == PixelCopy.SUCCESS) }, main)
        } catch (_: IllegalArgumentException) {
            frame.copied(false)
        }
    }

    private data class Area(
        val bounds: Rect, val plan: AvoidancePlan, val crop: IntRect, val capture: CardCapture?,
        val full: IntRect,
    ) {
        val avoid get() = plan != AvoidancePlan.None
    }

    private class Landing(
        val full: IntRect, val capture: WeakReference<CardCapture>?, val bounds: Rect,
    )

    private class ReturnTarget(
        val bounds: Rect, val bitmap: Bitmap? = null, val inset: Boolean = false, val color: Int? = null,
    )

    private class Target(
        activity: HikariActivity, anchor: ArtworkAnchor, private val openedPage: Int? = null,
        private val entry: SettingsEntryState? = null,
    ) {
        private var entrySlot: MotionBudget.Reservation? = null
        val opened = CompletableDeferred<Unit>()
        val host = WeakReference(activity)
        private val source = WeakReference(anchor)
        private val cover = WeakReference(anchor.coverContainer)
        private var syncedPage = openedPage
        private var preparing: Job? = null
        private var frame: CoverReturnFrame? = null
        private var landing: Landing? = null

        fun rememberLanding(area: Area) {
            if (area.avoid) landing = Landing(area.full, area.capture?.let { WeakReference(it) }, area.bounds)
        }

        fun clearFrame(submitted: Boolean = false) {
            entrySlot?.let { if (submitted) it.submitted(SystemClock.uptimeMillis()) else it.release() }
            entrySlot = null
            preparing?.cancel()
            preparing = null
            frame?.slot?.let { if (submitted) it.submitted(SystemClock.uptimeMillis()) else it.release() }
            frame = null
        }

        private fun coverSpec(page: Int): CoverReturnSpec? {
            val container = cover.get() ?: return null
            val image = container.coverImage?.invoke(page)?.takeIf { it.url.isNotBlank() } ?: return null
            // The original viewport survives page changes. Moving bars are now off screen.
            val current = area(container, image.opaque565, returning = true) ?: return null
            val visible = landingBounds(current) ?: return null
            val node = container.layout ?: return null
            val pos = node.positionInWindow()
            val x = pos.x.roundToInt()
            val y = pos.y.roundToInt()
            val whole = Rect(x, y, x + node.size.width, y + node.size.height)
            return CoverReturnSpec(page, image, whole, visible)
        }

        fun pageChanged(activity: PageActivity, page: Int) {
            clearFrame()
            if (!syncPage(page) || page == openedPage || !supportsReturnBitmap || !activity.motionEnabled) return
            preparing = activity.lifecycleScope.launch {
                try {
                    delay(80) // Skip intermediate pages during fast thumbnail jumps.
                    val spec = coverSpec(page) ?: return@launch
                    frame = CoverReturnFrame.prepare(activity.applicationContext, spec, budget)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: OutOfMemoryError) {
                    Log.w(TAG, "No memory for cover return")
                } catch (_: RuntimeException) {
                    Log.w(TAG, "Cover return unavailable")
                }
            }
        }

        fun syncPage(page: Int): Boolean {
            if (openedPage == null) return false
            if (syncedPage == page) return true
            val container = cover.get()?.takeIf { it.layout?.isAttached == true } ?: return false
            if (container.showCoverPage?.invoke(page) != true) return false
            syncedPage = page
            return true
        }

        fun resolveReturnAnchor(page: Int?): ArtworkAnchor? =
            if (openedPage != null && page != null) cover.get() ?: source.get() else source.get()

        private fun landingBounds(current: Area): Rect? {
            val saved = landing ?: return current.bounds
            if (saved.capture != null && (current.capture == null || saved.capture.get() !== current.capture)) return null
            if (saved.full != current.full || !current.bounds.contains(saved.bounds)) return null
            return saved.bounds
        }

        fun returnTarget(activity: Activity): ReturnTarget? {
            val pageActivity = activity as? PageActivity
            if (openedPage != null && pageActivity?.viewerVisualReady == false) return null
            val page = pageActivity?.visibleViewerPage
            if (openedPage != null && page != null) {
                if (!syncPage(page)) return null
                if (page != openedPage) {
                    val prepared = frame ?: return null
                    if (prepared.spec != coverSpec(page)) return null
                    val rect = toProtocolBounds(Rect(prepared.spec.visible)) ?: return null
                    return ReturnTarget(rect, prepared.bitmap, inset = landing != null)
                }
            }
            val anchor = if (openedPage != null && page != null) cover.get() ?: source.get() else source.get()
            val current = area(anchor, returning = true) ?: return null
            val bounds = landingBounds(current) ?: return null
            val rect = toProtocolBounds(Rect(bounds)) ?: return null
            if (entry != null) {
                val updated = SettingsEntryState.read(activity, entry.summary != null)
                if (updated != entry) {
                    // The ROM otherwise replays the original screenshot, including the old theme label.
                    if (!supportsReturnBitmap || bounds != current.bounds) return null
                    val start = SystemClock.uptimeMillis()
                    entrySlot = budget.reserve(bounds.width(), bounds.height(), start) ?: return null
                    return try {
                        val (bitmap, color) = updated.render(activity, current.full, current.crop)
                        if (BuildConfig.DEBUG) Log.d(TAG, "entryMs=${SystemClock.uptimeMillis() - start}")
                        ReturnTarget(rect, bitmap, color = color)
                    } catch (_: OutOfMemoryError) {
                        null
                    } catch (e: RuntimeException) {
                        Log.w(TAG, "Settings return unavailable", e)
                        null
                    }
                }
            }
            return ReturnTarget(rect, inset = bounds != current.bounds)
        }

        fun area(candidate: ArtworkAnchor? = source.get(), rgb565: Boolean = false, returning: Boolean = false): Area? {
            val activity = host.get()?.takeUnless { it.isDestroyed } ?: return null
            val root = activity.window.decorView
            if (!root.isAttachedToWindow) return null
            val anchor = candidate?.takeIf { it.ready } ?: return null
            val node = anchor.layout?.takeIf { it.isAttached } ?: return null
            val pos = node.positionInWindow()
            if (!pos.x.isFinite() || !pos.y.isFinite()) return null
            val x = pos.x.roundToInt()
            val y = pos.y.roundToInt()
            val insets = root.rootWindowInsets?.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime(),
            ) ?: return null
            val safe = IntRect(insets.left, insets.top, root.width - insets.right, root.height - insets.bottom)
            val visible = node.boundsInWindow().takeIf { it.isFinite } ?: return null
            val card = anchor.cardCapture != null
            val header = mutableListOf<IntRect>()
            val controls = mutableListOf<IntRect>()
            val capsules = mutableListOf<IntRect>()
            val bars = mutableListOf<Pair<Boolean, IntRect>>()
            for (bar in activity.motionBars.values) {
                if (!bar.layout.isAttached || !bar.visible()) continue
                val movable = bar.role != BarRole.Fixed
                // Return geometry depends only on the image and fixed limits.
                // Neither moving edge may crop the landing position.
                if (movable && returning) continue
                val rect = bar.layout.boundsInWindow()
                if (!rect.isFinite) return null
                val bounds = rect.roundToIntRect()
                if (bounds.isEmpty) continue
                when {
                    !movable -> bars.add(bar.top to bounds)
                    !bar.top -> capsules.add(bounds)
                    bar.role == BarRole.Capsule -> controls.add(bounds)
                    else -> header.add(bounds)
                }
            }
            val whole = IntRect(x, y, x + node.size.width, y + node.size.height)
            val minSide = (24 * root.resources.displayMetrics.density).roundToInt()
            val area = motionBounds(
                whole, visible.roundToIntRect(), safe, bars,
                card || anchor.allowCrop, minSide, budget.maxPixels(rgb565),
            ) ?: return null
            if (area.width < minSide) return null
            val (plan, shared) = motionFrame(area, header, controls, capsules, minSide, isolated = card) ?: return null
            return Area(Rect(shared.left, shared.top, shared.right, shared.bottom), plan,
                localImageCrop(whole, shared), anchor.cardCapture, whole)
        }

        fun toProtocolBounds(rect: Rect): Rect? {
            val meta = ViewAnimationManager.getViewAnimationExtras()?.get(ViewAnimationExtras.EXTRA_BOUNDS)
            if (meta?.split('|')?.getOrNull(1)?.trim()?.equals("WINDOW", true) != true) {
                val origin = IntArray(2)
                host.get()?.window?.decorView?.getLocationOnScreen(origin) ?: return null
                rect.offset(origin[0], origin[1])
            }
            return rect
        }
    }

    private class Listener(
        val key: Long, val owner: WeakReference<ArtworkWindowTransition>, val slot: MotionBudget.Reservation,
        val bar: WeakReference<MotionAvoidance>,
    ) : ViewAnimationListener {
        private var openStarted: Long? = null
        private var openDuration: Long? = null
        private var restoreTask: Runnable? = null

        override fun onAnimationStart(mode: Int) {
            if (BuildConfig.DEBUG) Log.i(TAG, "start=$mode")
            val now = SystemClock.uptimeMillis()
            val main = owner.get()?.main ?: return
            main.post {
                when (mode) {
                    ViewAnimationManager.ANIM_MODE_OPEN -> {
                        if (openStarted == null && active[key]?.opened?.isCompleted == false) {
                            openStarted = now
                            bar.get()?.start(key)
                        }
                    }
                    ViewAnimationManager.ANIM_MODE_BACK -> {
                        val delay = bar.get()?.beginReturn(key, now, openDuration) ?: return@post
                        val task = Runnable {
                            restoreTask = null
                            val chrome = bar.get()?.takeIf { it.currentKey() == key } ?: return@Runnable
                            chrome.restore(key)
                            if (BuildConfig.DEBUG) Log.d(TAG, "restore #$key elapsedMs=${SystemClock.uptimeMillis() - now} delayMs=$delay")
                        }
                        restoreTask = task
                        main.postAtTime(task, now + delay)
                    }
                }
            }
        }
        override fun onAnimationEnd(mode: Int) = settle(mode, "end")
        override fun onAnimationCancel(mode: Int) = settle(mode, "cancel")

        private fun settle(mode: Int, event: String) {
            if (BuildConfig.DEBUG) Log.i(TAG, "$event=$mode #$key")
            if (mode == ViewAnimationManager.ANIM_MODE_OPEN) {
                val ended = SystemClock.uptimeMillis()
                Handler(Looper.getMainLooper()).post {
                    openDuration = openStarted?.let { ended - it }
                    slot.release()
                    if (event == "cancel") bar.get()?.finish(key)
                    active[key]?.opened?.complete(Unit)
                }
                return
            }
            if (mode != ViewAnimationManager.ANIM_MODE_BACK) return
            val ended = SystemClock.uptimeMillis()
            val main = owner.get()?.main ?: Handler(Looper.getMainLooper())
            main.post {
                restoreTask?.let(main::removeCallbacks)
                restoreTask = null
                bar.get()?.endReturn(key, ended, event == "end")
            }
            owner.get()?.let { motion ->
                motion.main.post {
                    android.view.Choreographer.getInstance().postFrameCallback { motion.returns.end(key) }
                }
            }
        }
    }

    companion object {
        private const val COPY_WAIT_MS = 48L
        private val budget = MotionBudget(Runtime.getRuntime().maxMemory())
        private const val TAG = "ArtworkMotion"
        private const val KEY = "moe.huiguang.pixiv.ARTWORK_MOTION"
        private var sequence = android.os.SystemClock.elapsedRealtimeNanos()
        private val active = mutableMapOf<Long, Target>()
        private val supportsReturnBitmap by lazy {
            val extras = guarded { ViewAnimationManager.getViewAnimationExtras() }
            if (BuildConfig.DEBUG) {
                // Capability names alone are not evidence that this ROM accepts an extra.
                val keys = listOf(
                    ViewAnimationExtras.EXTRA_BOUNDS, ViewAnimationExtras.EXTRA_VISIBLE_RECT,
                    ViewAnimationExtras.EXTRA_COVER_RATIO, ViewAnimationExtras.EXTRA_VIEW_VISIBLE,
                    ViewAnimationExtras.EXTRA_VIEW_WITH_ALPHA, ViewAnimationExtras.EXTRA_BITMAP,
                    ViewAnimationExtras.EXTRA_EDGE_FILL_MODE,
                )
                if (BuildConfig.DEBUG) Log.d(TAG, keys.joinToString(prefix = "return extras: ") { "$it=${extras?.get(it) ?: "-"}" })
            }
            extras?.containsKey(ViewAnimationExtras.EXTRA_BITMAP) == true
        }

        private fun <T> guarded(block: () -> T): T? = try {
            block()
        } catch (e: RuntimeException) {
            Log.w(TAG, "System fallback", e)
            null
        } catch (e: LinkageError) {
            Log.w(TAG, "System fallback", e)
            null
        }

        private fun supports(metadata: String, mode: String): Boolean {
            val choices = metadata.split('|').getOrNull(1) ?: return metadata.trim() == "int"
            return choices.split(',').any { it.trim() == mode }
        }

        fun pendingOpen(activity: Activity): Deferred<Unit>? =
            active[activity.intent.getLongExtra(KEY, 0L)]?.opened?.takeUnless { it.isCompleted }

        fun viewerPageChanged(activity: PageActivity, page: Int) {
            val target = active[activity.intent.getLongExtra(KEY, 0L)] ?: return
            target.pageChanged(activity, page)
        }

        fun release(activity: Activity) {
            val key = activity.intent?.getLongExtra(KEY, 0L) ?: return
            val target = active.remove(key) ?: return
            target.host.get()?.avoidance?.finish(key)
            target.clearFrame()
        }

        /**
         * Detaches any active SharedView transition and forces system close behavior
         * so an opaque pull-to-dismiss exit never replays a conflicting ROM return animation.
         */
        fun suppressReturnForPullDismiss(activity: Activity) {
            val key = activity.intent?.getLongExtra(KEY, 0L) ?: 0L
            if (key != 0L) {
                val target = active.remove(key)
                target?.host?.get()?.avoidance?.snapReset()
                target?.clearFrame()
            }
            guarded {
                if (ViewAnimationManager.isViewAnimationSupported() <= 0) return@guarded
                val modes = ViewAnimationManager.getViewAnimationExtras()?.get(ViewAnimationExtras.EXTRA_BACK_ANIM_TYPE)
                    ?: return@guarded
                if (!supports(modes, "VIEW_ANIM_FOLLOW_SYSTEM")) return@guarded
                val config = ViewAnimationConfig().setBackAnimType(ViewAnimationType.VIEW_ANIM_FOLLOW_SYSTEM)
                ViewAnimationManager.overrideViewAnimationTransition(activity, config.toBundle())
            }
        }

        /**
         * Returns the underlying host anchor rect in window pixel coordinates without
         * detaching the transition record, allowing interactive pull-to-dismiss to fly
         * toward the exact target while preserving normal Back fallback on cancel.
         */
        fun peekReturnBoundsInWindow(activity: Activity): Rect? {
            val key = activity.intent?.getLongExtra(KEY, 0L) ?: return null
            if (key == 0L) return null
            val target = active[key] ?: return null
            val page = (activity as? PageActivity)?.visibleViewerPage
            if (page != null) target.syncPage(page)
            val anchor = target.resolveReturnAnchor(page) ?: return null
            val bounds = target.area(anchor, returning = true)?.bounds ?: return null
            return if (bounds.isEmpty) null else Rect(bounds)
        }

        fun beforeFinish(activity: Activity) {
            val key = activity.intent?.getLongExtra(KEY, 0L) ?: return
            if (key == 0L) return
            val target = active.remove(key)
            // On an interrupted OPEN some devices send BACK end only. The
            // Activity has committed to finishing, so reverse without a timer.
            if (target != null && !target.opened.isCompleted) {
                target.host.get()?.avoidance?.takeIf { it.currentKey() == key }?.let {
                    it.finish(key)
                    if (BuildConfig.DEBUG) Log.d(TAG, "restore #$key interruptedOpen")
                }
            }
            var returningToImage = false
            val submitted = guarded {
                val destination = target?.takeIf { (activity as? HikariActivity)?.motionEnabled == true }
                    ?.returnTarget(activity)
                val rect = destination?.bounds
                val config = ViewAnimationConfig()
                if (rect != null) {
                    config.setBounds(rect)
                    destination.color?.let { config.setColor(it) }
                } else {
                    val modes = ViewAnimationManager.getViewAnimationExtras()?.get(ViewAnimationExtras.EXTRA_BACK_ANIM_TYPE)
                        ?: return@guarded false
                    if (!supports(modes, "VIEW_ANIM_FOLLOW_SYSTEM")) return@guarded false
                    config.setBackAnimType(ViewAnimationType.VIEW_ANIM_FOLLOW_SYSTEM)
                }
                val bundle = config.toBundle()
                val replacement = destination?.bitmap
                if (replacement != null) bundle.putParcelable(ViewAnimationExtras.EXTRA_BITMAP, replacement)
                if (destination != null && !destination.inset) target?.host?.get()?.avoidance?.markUncroppedReturn(key)
                ViewAnimationManager.overrideViewAnimationTransition(activity, bundle)
                if (rect != null) {
                    returningToImage = true
                    target?.host?.get()?.artworkMotion?.returns?.begin(key)
                }
                if (BuildConfig.DEBUG) Log.i(TAG, "Return #$key target=$rect replaced=${replacement != null} inset=${destination?.inset == true}")
                replacement != null
            }
            if (!returningToImage) target?.host?.get()?.avoidance?.finish(key)
            target?.clearFrame(submitted == true)
        }
    }
}
