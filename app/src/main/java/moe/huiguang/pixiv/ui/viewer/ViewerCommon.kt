/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.viewer

import android.graphics.Bitmap
import android.graphics.Rect as AndroidRect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.AnimationVector4D
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.layout.CouiPageDefaults
import kotlin.math.abs
import kotlin.math.pow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.HikariActivity
import moe.huiguang.pixiv.LocalPullDismissOverlayHost
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.media.DownloadManager
import moe.huiguang.pixiv.data.media.OfflineIllustRecord
import moe.huiguang.pixiv.data.model.IllustDetail
import moe.huiguang.pixiv.data.model.IllustPage
import moe.huiguang.pixiv.data.model.ShareFormatter
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.components.FloatingArcLoadingSpinner
import moe.huiguang.pixiv.design.components.computeArcSpinnerAngles
import moe.huiguang.pixiv.design.components.formatUiError
import moe.huiguang.pixiv.nav.PageActivity
import moe.huiguang.pixiv.nav.PullDismissHandoff
import moe.huiguang.pixiv.nav.ViewerReturnTarget
import moe.huiguang.pixiv.nav.ViewerReturnTicket
import moe.huiguang.pixiv.nav.rememberDetailPreview
import moe.huiguang.pixiv.ui.detail.ArtworkCache

/**
 * Shared state holder for both [ViewerScreen] (illustrations / ugoira) and
 * `MangaViewerScreen` (manga), mirroring `ArtworkDetailController`.
 */
@Stable
class ArtworkViewerController internal constructor(
    val workId: String,
    initialDetail: IllustDetail?,
    initialPages: List<IllustPage>,
    initialOfflineChecked: Boolean,
    val coverPreview: Painter?,
) {
    var detail by mutableStateOf(initialDetail)
        internal set
    var pages by mutableStateOf(initialPages)
        internal set
    var loading by mutableStateOf(initialPages.isEmpty())
        internal set
    var error by mutableStateOf<String?>(null)
        internal set
    var reloadKey by mutableIntStateOf(0)
        internal set
    var offlineRecord by mutableStateOf<OfflineIllustRecord?>(null)
        internal set
    var offlineChecked by mutableStateOf(initialOfflineChecked)
        internal set
    var shareText by mutableStateOf(PixivApi.PAGE_URL + workId)
        internal set

    fun retry() {
        reloadKey++
    }
}

@Composable
fun rememberArtworkViewerController(
    workId: String,
    api: PixivApi,
    cache: ArtworkCache,
    downloadManager: DownloadManager?,
    settings: SettingsStore?,
): ArtworkViewerController {
    val resources = LocalResources.current
    val coverPreview = rememberDetailPreview()
    val cached = remember(workId) { cache.get(workId) }
    val controller = remember(workId, cache, downloadManager, coverPreview) {
        ArtworkViewerController(
            workId = workId,
            initialDetail = cached?.detail,
            initialPages = cached?.pages ?: emptyList(),
            initialOfflineChecked = downloadManager == null,
            coverPreview = coverPreview,
        )
    }

    val offlineRevision = downloadManager?.offlineRevision?.collectAsState()?.value ?: 0
    LaunchedEffect(workId, offlineRevision) {
        val offline = downloadManager?.loadOfflineIllust(workId)
        controller.offlineRecord = offline
        if (offline != null) {
            val restoredPages = offline.resolvedPages()
            if (controller.detail == null) controller.detail = offline.detail
            if (controller.pages.isEmpty()) {
                controller.pages = restoredPages
                cache.put(workId, ArtworkCache.Entry(controller.detail ?: offline.detail, restoredPages))
            }
            controller.error = null
            controller.loading = false
        }
        controller.offlineChecked = true
    }

    LaunchedEffect(workId, controller.reloadKey) {
        if (controller.pages.isNotEmpty() && controller.reloadKey == 0) return@LaunchedEffect
        val offline = downloadManager?.loadOfflineIllust(workId)
        if (offline != null) {
            controller.offlineRecord = offline
            val restoredPages = offline.resolvedPages()
            if (controller.detail == null) controller.detail = offline.detail
            if (controller.pages.isEmpty()) controller.pages = restoredPages
            cache.put(workId, ArtworkCache.Entry(controller.detail ?: offline.detail, controller.pages))
            controller.error = null
            controller.loading = false
            controller.offlineChecked = true
            if (controller.reloadKey == 0) return@LaunchedEffect
        }
        controller.offlineChecked = true
        if (controller.pages.isEmpty()) {
            controller.loading = true
            controller.error = null
        }
        runCatching {
            val loaded = api.illustPages(workId)
            if (controller.detail == null) controller.detail = runCatching { api.illust(workId) }.getOrNull()
            val work = controller.detail
            if (work?.illustType == 2) {
                loaded.take(1).ifEmpty { listOf(IllustPage(work.previewUrl, work.originalUrl, work.width, work.height)) }
            } else loaded
        }
            .onSuccess { loaded ->
                if (loaded.isEmpty()) {
                    if (controller.pages.isEmpty()) {
                        controller.error = resources.getString(R.string.error_illust_not_found)
                    }
                } else {
                    controller.pages = loaded
                    val loadedDetail = controller.detail
                    if (loadedDetail != null) {
                        controller.detail = loadedDetail
                        cache.put(workId, ArtworkCache.Entry(loadedDetail, loaded))
                    }
                    controller.error = null
                }
            }
            .onFailure { err ->
                val fallbackOffline = offline ?: downloadManager?.loadOfflineIllust(workId)
                if (fallbackOffline != null) {
                    val offlineDetail = controller.detail ?: fallbackOffline.detail
                    val offlinePages = fallbackOffline.resolvedPages()
                    controller.offlineRecord = fallbackOffline
                    controller.detail = offlineDetail
                    controller.pages = offlinePages
                    cache.put(workId, ArtworkCache.Entry(offlineDetail, offlinePages))
                    controller.error = null
                } else if (controller.pages.isEmpty()) {
                    controller.error = formatUiError(err, resources)
                }
            }
        controller.loading = false
    }

    val settingsState = settings?.state?.collectAsState()?.value
    val shareTemplate = settingsState?.workShareFormat.orEmpty()
    val defaultWorkTemplate = stringResource(R.string.share_format_default_work)
    val currentDetail = controller.detail
    controller.shareText = remember(currentDetail, workId, shareTemplate, defaultWorkTemplate) {
        val workUrl = PixivApi.PAGE_URL + workId
        if (currentDetail != null) {
            ShareFormatter.formatWork(
                template = shareTemplate,
                title = currentDetail.title,
                userName = currentDetail.userName,
                userId = currentDetail.userId,
                illustId = currentDetail.id,
                url = workUrl,
                tags = currentDetail.tags,
                fallbackTemplate = defaultWorkTemplate,
            )
        } else {
            workUrl
        }
    }

    return controller
}

internal const val PULL_DISMISS_MIN_SCALE = 0.62f
internal const val PULL_DISMISS_FLING_VELOCITY_DP = 420f
internal const val PULL_DISMISS_DISTANCE_FRACTION = 0.14f
private const val PULL_DISMISS_MAX_DRAG_RADIUS_DP = 18f
private val PullLandingEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val RectConverter: TwoWayConverter<Rect, AnimationVector4D> = TwoWayConverter(
    convertToVector = { r -> AnimationVector4D(r.left, r.top, r.right, r.bottom) },
    convertFromVector = { v -> Rect(v.v1, v.v2, v.v3, v.v4) },
)

internal fun clampPullReleaseVelocity(velocity: Offset): Offset = Offset(
    x = velocity.x.coerceIn(-2800f, 2800f),
    y = velocity.y.coerceIn(-2400f, 3600f),
)

internal enum class ViewerCanvasMode {
    THEME,
    BLACK,
    CHECKERBOARD,
}

internal data class ParallelLandingFrame(
    val offset: Offset,
    val scale: Float,
    val clipRect: Rect,
    val cornerRadiusPx: Float,
    val backdropAlpha: Float,
)

internal fun computeParallelLandingFrame(
    animatedOffset: Offset,
    progress: Float,
    startScale: Float,
    startClip: Rect,
    startCornerRadiusPx: Float,
    startBackdropAlpha: Float,
    baseSpec: PullLandingSpec,
    liveSpec: PullLandingSpec,
): ParallelLandingFrame {
    val p = progress.coerceIn(0f, 1f)
    val scrollDx = liveSpec.translationX - baseSpec.translationX
    val scrollDy = liveSpec.translationY - baseSpec.translationY
    val renderOffset = Offset(
        x = animatedOffset.x + scrollDx * p,
        y = animatedOffset.y + scrollDy * p,
    )
    val renderScale = startScale + (liveSpec.scale - startScale) * p
    val renderClip = Rect(
        left = startClip.left + (liveSpec.clipLeft - startClip.left) * p,
        top = startClip.top + (liveSpec.clipTop - startClip.top) * p,
        right = startClip.right + (liveSpec.clipRight - startClip.right) * p,
        bottom = startClip.bottom + (liveSpec.clipBottom - startClip.bottom) * p,
    )
    val renderCorner = startCornerRadiusPx + (liveSpec.cornerRadiusPx - startCornerRadiusPx) * p
    val renderBackdrop = (startBackdropAlpha * (1f - (p * 1.35f).coerceIn(0f, 1f))).coerceIn(0f, 1f)
    return ParallelLandingFrame(
        offset = renderOffset,
        scale = renderScale,
        clipRect = renderClip,
        cornerRadiusPx = renderCorner,
        backdropAlpha = renderBackdrop,
    )
}

internal fun shouldGrabReboundingPull(totalPan: Offset, touchSlop: Float): Boolean {
    val grabSlop = touchSlop * 0.4f
    return totalPan.y > grabSlop || (abs(totalPan.y) > grabSlop && abs(totalPan.y) >= abs(totalPan.x))
}

internal fun computeLandingTopBarReveal(
    progress: Float,
    startBackdropAlpha: Float,
    startClipTop: Float,
    topBarBottomPx: Float,
    topBarWasHidden: Boolean = false,
): Float {
    val startAlpha = if (topBarWasHidden) {
        0f
    } else {
        val scrimVis = (1f - startBackdropAlpha).coerceIn(0f, 1f)
        val overlapFactor = if (topBarBottomPx > 0f && startClipTop < topBarBottomPx) {
            (startClipTop / topBarBottomPx).coerceIn(0f, 1f)
        } else {
            1f
        }
        (scrimVis * overlapFactor).coerceIn(0f, 1f)
    }
    val t = ((progress - 0.04f) / 0.84f).coerceIn(0f, 1f)
    val eased = t * t * (3f - 2f * t)
    return (startAlpha + (1f - startAlpha) * eased).coerceIn(0f, 1f)
}

internal fun computeLandingBottomBarReveal(
    progress: Float,
    startBackdropAlpha: Float,
    bottomBarWasHidden: Boolean = false,
): Float {
    val startAlpha = if (bottomBarWasHidden) 0f else (1f - startBackdropAlpha).coerceIn(0f, 1f)
    val t = ((progress - 0.04f) / 0.84f).coerceIn(0f, 1f)
    val eased = t * t * (3f - 2f * t)
    return (startAlpha + (1f - startAlpha) * eased).coerceIn(0f, 1f)
}

internal data class PullLandingSpec(
    val translationX: Float,
    val translationY: Float,
    val scale: Float,
    val clipLeft: Float,
    val clipTop: Float,
    val clipRight: Float,
    val clipBottom: Float,
    val cornerRadiusPx: Float,
)

internal class ScreenRectClipShape(
    private val rect: Rect,
    private val cornerRadiusPx: Float,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val safeW = rect.width.coerceAtLeast(0f)
        val safeH = rect.height.coerceAtLeast(0f)
        val r = cornerRadiusPx.coerceIn(0f, minOf(safeW, safeH) * 0.5f)
        return Outline.Rounded(RoundRect(rect = rect, cornerRadius = CornerRadius(r, r)))
    }
}

@Stable
internal class PullToDismissController(
    private val scope: CoroutineScope,
    private val haptics: HapticFeedback,
    private val flingVelocityPx: Float,
    private val maxDragRadiusPx: Float,
    private val fallbackSlotColor: Int,
    private val pageHost: PageActivity?,
) {
    var offset by mutableStateOf(Offset.Zero)
        private set
    var scale by mutableFloatStateOf(1f)
        private set
    var backdropAlpha by mutableFloatStateOf(1f)
        private set
    var imageAlpha by mutableFloatStateOf(1f)
        private set
    var cornerRadiusPx by mutableFloatStateOf(0f)
        private set
    var clipRect by mutableStateOf<Rect?>(null)
        private set
    var active by mutableStateOf(false)
        private set
    var rebounding by mutableStateOf(false)
        private set
    var committing by mutableStateOf(false)
        private set
    val settling: Boolean get() = rebounding || committing
    val dragging: Boolean get() = active && !rebounding && !committing
    var isLocal by mutableStateOf(false)
        private set
    var target by mutableStateOf<ViewerReturnTarget?>(null)
        private set
    var containerSize by mutableStateOf(IntSize.Zero)
    var activeImageSize by mutableStateOf(IntSize.Zero)

    private var pullJob: Job? = null
    private var crossedThreshold = false

    fun interruptReboundIfActive(): Boolean {
        if (!rebounding || committing) return false
        pullJob?.cancel()
        pullJob = null
        rebounding = false
        return true
    }

    fun snapCancelRebound(onRestoreChrome: () -> Unit) {
        if (!rebounding) return
        pullJob?.cancel()
        pullJob = null
        reset()
        onRestoreChrome()
    }

    fun onStart(
        isLocalSinglePage: Boolean,
        imageSize: IntSize,
        onHideChrome: () -> Unit,
    ) {
        if (committing) return
        if (rebounding) {
            interruptReboundIfActive()
            return
        }
        pullJob?.cancel()
        pullJob = null
        if (!active) {
            onHideChrome()
            active = true
            isLocal = isLocalSinglePage
            activeImageSize = imageSize
            crossedThreshold = false
            target = if (isLocalSinglePage) null else resolveReturnTarget()
            clipRect = transformedFittedRect(containerSize, activeImageSize, Offset.Zero, 1f)
            cornerRadiusPx = 0f
        }
    }

    private fun resolveReturnTarget(): ViewerReturnTarget? {
        val ticket = pageHost?.viewerReturnTicket()
        ticket?.resolveTarget()?.let { return it }
        val fallback: AndroidRect = pageHost?.peekFallbackReturnBounds() ?: return null
        return ViewerReturnTarget(
            wholeRect = fallback,
            visibleRect = fallback,
            cornerRadiusPx = maxDragRadiusPx,
            isCrop = true,
            slotColor = fallbackSlotColor,
        )
    }

    fun onDelta(delta: Offset, hasHostBackdrop: Boolean) {
        if (!active || committing) return
        if (rebounding) interruptReboundIfActive()
        val vh = containerSize.height.toFloat().coerceAtLeast(1f)
        val rawY = offset.y + delta.y
        val nextY = if (rawY >= 0f) rawY else (offset.y + delta.y * 0.25f).coerceAtLeast(-vh * 0.08f)
        val nextOffset = Offset(x = offset.x + delta.x, y = nextY)
        offset = nextOffset
        scale = computePullToDismissScale(nextOffset.y.coerceAtLeast(0f), vh)
        backdropAlpha = when {
            isLocal -> computePullToDismissBackdropAlpha(nextOffset.y.coerceAtLeast(0f), vh).coerceAtLeast(0.15f)
            hasHostBackdrop -> computePullToDismissBackdropAlpha(nextOffset.y.coerceAtLeast(0f), vh)
            else -> 1f
        }
        val radiusProgress = (nextOffset.y.coerceAtLeast(0f) / (vh * 0.22f)).coerceIn(0f, 1f)
        cornerRadiusPx = radiusProgress * maxDragRadiusPx
        clipRect = transformedFittedRect(containerSize, activeImageSize, offset, scale)

        val nowOver = nextOffset.y >= vh * PULL_DISMISS_DISTANCE_FRACTION
        if (nowOver && !crossedThreshold) {
            crossedThreshold = true
            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        } else if (!nowOver && crossedThreshold) {
            crossedThreshold = false
        }
    }

    fun onEnd(
        velocity: Offset,
        currentPage: Int,
        hasHostBackdrop: Boolean,
        captureLayer: GraphicsLayer? = null,
        backdropColor: Color = Color.Black,
        onCommitLocal: () -> Unit,
        onCancelRestoreChrome: () -> Unit,
    ) {
        if (!active || committing) return
        val clampedVelocity = clampPullReleaseVelocity(velocity)
        val vh = containerSize.height.toFloat().coerceAtLeast(1f)
        val commit = shouldCommitPullToDismiss(
            dragY = offset.y,
            velocityYPxPerSec = clampedVelocity.y,
            thresholdPx = vh * PULL_DISMISS_DISTANCE_FRACTION,
            velocityThresholdPxPerSec = flingVelocityPx,
        )
        pullJob?.cancel()
        if (commit) {
            rebounding = false
            committing = true
        } else {
            rebounding = true
        }
        pullJob = scope.launch {
            val startOffset = offset
            val startScale = scale
            val startBg = backdropAlpha
            val startCorner = cornerRadiusPx
            val startClip = clipRect ?: transformedFittedRect(containerSize, activeImageSize, startOffset, startScale)
            if (commit) {
                val ticket: ViewerReturnTicket? = if (!isLocal) pageHost?.viewerReturnTicket() else null
                val resolvedTarget = if (!isLocal) {
                    ticket?.syncPage(currentPage)
                    ticket?.resolveTarget() ?: target
                } else {
                    null
                }
                if (resolvedTarget != null) {
                    target = resolvedTarget
                }
                val host = ticket?.hostActivity() as? HikariActivity
                if (!isLocal && host != null && !host.isFinishing && !host.isDestroyed && resolvedTarget != null && captureLayer != null) {
                    val snapshot = runCatching { captureLayer.toImageBitmap() }.getOrNull()
                        ?.takeIf { it.width > 0 && it.height > 0 }
                    if (snapshot != null) {
                        val handoff = PullDismissHandoff(
                            imageBitmap = snapshot,
                            startOffset = startOffset,
                            startScale = startScale,
                            startClipRect = startClip,
                            startCornerRadiusPx = startCorner,
                            startBackdropAlpha = if (hasHostBackdrop) startBg else 1f,
                            backdropColor = backdropColor,
                            releaseVelocity = clampedVelocity,
                            containerSize = containerSize,
                            imageSize = activeImageSize,
                            source = ticket.returnSource,
                            fallbackTarget = resolvedTarget,
                            topBarBottomPx = host.topOverlayBarBottomPx().toFloat(),
                            topBarWasHidden = host.isTopBarDisplacedForMotion(),
                            bottomBarWasHidden = host.isBottomBarDisplacedForMotion(),
                        )
                        host.startPullDismissLanding(handoff)
                        pageHost?.finishAfterPullToDismiss()
                        return@launch
                    }
                }
                val landing = if (!isLocal && resolvedTarget != null && hasHostBackdrop) {
                    computeLandingSpec(
                        wholeLeft = resolvedTarget.wholeRect.left.toFloat(),
                        wholeTop = resolvedTarget.wholeRect.top.toFloat(),
                        wholeRight = resolvedTarget.wholeRect.right.toFloat(),
                        wholeBottom = resolvedTarget.wholeRect.bottom.toFloat(),
                        visibleLeft = resolvedTarget.visibleRect.left.toFloat(),
                        visibleTop = resolvedTarget.visibleRect.top.toFloat(),
                        visibleRight = resolvedTarget.visibleRect.right.toFloat(),
                        visibleBottom = resolvedTarget.visibleRect.bottom.toFloat(),
                        cornerRadiusPx = resolvedTarget.cornerRadiusPx,
                        isCrop = resolvedTarget.isCrop,
                        container = containerSize,
                        image = activeImageSize,
                    )
                } else {
                    null
                }
                if (landing != null) {
                    val endOffset = Offset(landing.translationX, landing.translationY)
                    val endClip = Rect(landing.clipLeft, landing.clipTop, landing.clipRight, landing.clipBottom)
                    coroutineScope {
                        launch {
                            Animatable(startOffset, Offset.VectorConverter).animateTo(
                                targetValue = endOffset,
                                animationSpec = spring(
                                    dampingRatio = 0.90f,
                                    stiffness = 380f,
                                    visibilityThreshold = Offset(1.5f, 1.5f),
                                ),
                                initialVelocity = clampedVelocity,
                            ) {
                                offset = value
                            }
                        }
                        launch {
                            Animatable(startScale).animateTo(
                                targetValue = landing.scale,
                                animationSpec = spring(dampingRatio = 0.92f, stiffness = 400f, visibilityThreshold = 0.005f),
                            ) {
                                scale = value
                            }
                        }
                        launch {
                            Animatable(startClip, RectConverter).animateTo(
                                targetValue = endClip,
                                animationSpec = spring(
                                    dampingRatio = 0.92f,
                                    stiffness = 400f,
                                    visibilityThreshold = Rect(1.5f, 1.5f, 1.5f, 1.5f),
                                ),
                            ) {
                                clipRect = value
                            }
                        }
                        launch {
                            Animatable(startCorner).animateTo(
                                targetValue = landing.cornerRadiusPx,
                                animationSpec = spring(dampingRatio = 0.92f, stiffness = 400f, visibilityThreshold = 0.5f),
                            ) {
                                cornerRadiusPx = value
                            }
                        }
                        launch {
                            Animatable(startBg).animateTo(
                                targetValue = 0f,
                                animationSpec = spring(dampingRatio = 1.0f, stiffness = 460f, visibilityThreshold = 0.01f),
                            ) {
                                backdropAlpha = value
                            }
                        }
                    }
                    imageAlpha = 1f
                    withFrameNanos {}
                    pageHost?.finishAfterPullToDismiss()
                } else {
                    val endOffset = Offset(startOffset.x, vh * 0.55f)
                    val endScale = (startScale * 0.85f).coerceAtLeast(0.55f)
                    val progress = Animatable(0f)
                    progress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 150, easing = PullLandingEasing),
                    ) {
                        val t = value
                        offset = Offset(
                            x = startOffset.x + (endOffset.x - startOffset.x) * t,
                            y = startOffset.y + (endOffset.y - startOffset.y) * t,
                        )
                        scale = startScale + (endScale - startScale) * t
                        backdropAlpha = if (isLocal || hasHostBackdrop) startBg * (1f - t) else 1f
                        imageAlpha = (1f - t).coerceIn(0f, 1f)
                        clipRect = transformedFittedRect(containerSize, activeImageSize, offset, scale)
                    }
                    if (isLocal) {
                        reset()
                        onCommitLocal()
                    } else {
                        pageHost?.finishAfterPullToDismiss()
                    }
                }
            } else {
                var finishedNaturally = false
                try {
                    coroutineScope {
                        launch {
                            Animatable(startOffset, Offset.VectorConverter).animateTo(
                                targetValue = Offset.Zero,
                                animationSpec = spring(
                                    dampingRatio = 0.88f,
                                    stiffness = 500f,
                                    visibilityThreshold = Offset(1.5f, 1.5f),
                                ),
                                initialVelocity = clampedVelocity,
                            ) {
                                offset = value
                                clipRect = transformedFittedRect(containerSize, activeImageSize, offset, scale)
                            }
                        }
                        launch {
                            Animatable(startScale).animateTo(
                                targetValue = 1f,
                                animationSpec = spring(dampingRatio = 0.90f, stiffness = 500f, visibilityThreshold = 0.005f),
                            ) {
                                scale = value
                                clipRect = transformedFittedRect(containerSize, activeImageSize, offset, scale)
                            }
                        }
                        launch {
                            Animatable(startBg).animateTo(
                                targetValue = 1f,
                                animationSpec = spring(dampingRatio = 1.0f, stiffness = 520f, visibilityThreshold = 0.01f),
                            ) {
                                backdropAlpha = value
                            }
                        }
                        launch {
                            Animatable(startCorner).animateTo(
                                targetValue = 0f,
                                animationSpec = spring(dampingRatio = 0.92f, stiffness = 520f, visibilityThreshold = 0.5f),
                            ) {
                                cornerRadiusPx = value
                            }
                        }
                    }
                    finishedNaturally = true
                } catch (e: CancellationException) {
                    throw e
                }
                if (finishedNaturally) {
                    reset()
                    onCancelRestoreChrome()
                }
            }
        }
    }

    private fun reset() {
        offset = Offset.Zero
        scale = 1f
        backdropAlpha = 1f
        imageAlpha = 1f
        cornerRadiusPx = 0f
        clipRect = null
        active = false
        rebounding = false
        committing = false
        isLocal = false
        target = null
        crossedThreshold = false
    }
}

@Composable
internal fun rememberPullToDismissController(
    workId: String,
    pageHost: PageActivity?,
): PullToDismissController {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val fallbackSlotColor = CouiPageDefaults.themeColors().background.toArgb()
    val flingVelocityPx = with(density) { PULL_DISMISS_FLING_VELOCITY_DP.dp.toPx() }
    val maxDragRadiusPx = with(density) { PULL_DISMISS_MAX_DRAG_RADIUS_DP.dp.toPx() }
    return remember(workId, pageHost, flingVelocityPx, maxDragRadiusPx, fallbackSlotColor) {
        PullToDismissController(
            scope = scope,
            haptics = haptics,
            flingVelocityPx = flingVelocityPx,
            maxDragRadiusPx = maxDragRadiusPx,
            fallbackSlotColor = fallbackSlotColor,
            pageHost = pageHost,
        )
    }
}

@Composable
internal fun PullToDismissBackdropLayer(
    pull: PullToDismissController,
    hostBitmap: Bitmap?,
    modifier: Modifier = Modifier,
) {
    if (!pull.active || pull.isLocal || hostBitmap == null) return
    val imageBitmap = remember(hostBitmap) { hostBitmap.asImageBitmap() }
    val slotTarget = pull.target
    Box(
        modifier = modifier.fillMaxSize(),
    ) {
        Image(
            bitmap = imageBitmap,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            filterQuality = FilterQuality.High,
            modifier = Modifier.fillMaxSize(),
        )
        if (slotTarget != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val whole = slotTarget.wholeRect
                val vis = slotTarget.visibleRect
                val left = maxOf(whole.left, vis.left).toFloat()
                val top = maxOf(whole.top, vis.top).toFloat()
                val right = minOf(whole.right, vis.right).toFloat()
                val bottom = minOf(whole.bottom, vis.bottom).toFloat()
                val maskTop = maxOf(top, slotTarget.topOcclusionPx.toFloat())
                val w = (right - left).coerceAtLeast(0f)
                val h = (bottom - maskTop).coerceAtLeast(0f)
                if (w > 0f && h > 0f) {
                    val corner = slotTarget.cornerRadiusPx.coerceAtLeast(0f)
                    val topCorner = if (maskTop > top) 0f else corner
                    if (topCorner == corner) {
                        drawRoundRect(
                            color = Color(slotTarget.slotColor).copy(alpha = 1f),
                            topLeft = Offset(left, maskTop),
                            size = Size(w, h),
                            cornerRadius = CornerRadius(corner, corner),
                        )
                    } else {
                        val path = Path().apply {
                            addRoundRect(
                                RoundRect(
                                    left = left,
                                    top = maskTop,
                                    right = right,
                                    bottom = bottom,
                                    topLeftCornerRadius = CornerRadius.Zero,
                                    topRightCornerRadius = CornerRadius.Zero,
                                    bottomRightCornerRadius = CornerRadius(corner, corner),
                                    bottomLeftCornerRadius = CornerRadius(corner, corner),
                                ),
                            )
                        }
                        drawPath(path = path, color = Color(slotTarget.slotColor).copy(alpha = 1f))
                    }
                }
            }
        }
    }
}

@Composable
internal fun CheckerboardBackground(
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    val lightTile = if (dark) Color(0xFF2A2A2A) else Color(0xFFF5F5F5)
    val darkTile = if (dark) Color(0xFF1D1D1D) else Color(0xFFDCDCDC)
    Canvas(modifier = modifier) {
        val step = 12.dp.toPx()
        val cols = (size.width / step).toInt() + 1
        val rows = (size.height / step).toInt() + 1
        drawRect(color = lightTile)
        for (row in 0 until rows) {
            val startCol = if (row % 2 == 0) 1 else 0
            for (col in startCol until cols step 2) {
                drawRect(
                    color = darkTile,
                    topLeft = Offset(col * step, row * step),
                    size = Size(step, step),
                )
            }
        }
    }
}

@Composable
internal fun ViewerLoadingSpinner(
    backdrop: CouiBackdrop,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    FloatingArcLoadingSpinner(
        backdrop = backdrop,
        dark = dark,
        contentDescription = stringResource(R.string.viewer_loading_original),
        modifier = modifier,
    )
}

internal fun viewerSpinnerArc(phase: Float): Pair<Float, Float> = computeArcSpinnerAngles(phase)

internal fun fittedImageSize(container: IntSize, image: IntSize): Size {
    if (container.width <= 0 || container.height <= 0) return Size.Zero
    if (image.width <= 0 || image.height <= 0) {
        return Size(container.width.toFloat(), container.height.toFloat())
    }
    val boxRatio = container.width.toFloat() / container.height.toFloat()
    val imgRatio = image.width.toFloat() / image.height.toFloat()
    return if (imgRatio > boxRatio) {
        Size(container.width.toFloat(), container.width.toFloat() / imgRatio)
    } else {
        Size(container.height.toFloat() * imgRatio, container.height.toFloat())
    }
}

internal fun transformedFittedRect(
    container: IntSize,
    image: IntSize,
    offset: Offset,
    scale: Float,
): Rect {
    val fitted = fittedImageSize(container, image)
    val w = fitted.width * scale
    val h = fitted.height * scale
    val cx = container.width * 0.5f + offset.x
    val cy = container.height * 0.5f + offset.y
    return Rect(
        left = cx - w * 0.5f,
        top = cy - h * 0.5f,
        right = cx + w * 0.5f,
        bottom = cy + h * 0.5f,
    )
}

internal fun computePullToDismissScale(dragY: Float, viewportHeightPx: Float): Float {
    if (dragY <= 0f || viewportHeightPx <= 0f) return 1f
    val raw = (dragY / (viewportHeightPx * 0.55f)).coerceIn(0f, 1f)
    val eased = 1f - (1f - raw).pow(2f)
    return 1f - (1f - PULL_DISMISS_MIN_SCALE) * eased
}

internal fun computePullToDismissBackdropAlpha(dragY: Float, viewportHeightPx: Float): Float {
    if (dragY <= 0f || viewportHeightPx <= 0f) return 1f
    val progress = (dragY / (viewportHeightPx * 0.45f)).coerceIn(0f, 1f)
    return (1f - progress).coerceIn(0f, 1f)
}

internal fun shouldCommitPullToDismiss(
    dragY: Float,
    velocityYPxPerSec: Float,
    thresholdPx: Float,
    velocityThresholdPxPerSec: Float,
): Boolean = dragY >= thresholdPx || (dragY > 36f && velocityYPxPerSec >= velocityThresholdPxPerSec)

internal fun computeLandingSpec(
    wholeLeft: Float,
    wholeTop: Float,
    wholeRight: Float,
    wholeBottom: Float,
    visibleLeft: Float,
    visibleTop: Float,
    visibleRight: Float,
    visibleBottom: Float,
    cornerRadiusPx: Float,
    isCrop: Boolean,
    container: IntSize,
    image: IntSize,
): PullLandingSpec {
    if (container.width <= 0 || container.height <= 0) {
        return PullLandingSpec(0f, 0f, 1f, 0f, 0f, 0f, 0f, cornerRadiusPx)
    }
    val wholeW = (wholeRight - wholeLeft).coerceAtLeast(1f)
    val wholeH = (wholeBottom - wholeTop).coerceAtLeast(1f)
    val wholeCenterX = (wholeLeft + wholeRight) * 0.5f
    val wholeCenterY = (wholeTop + wholeBottom) * 0.5f
    val fitted = fittedImageSize(container, image)
    val fitW = fitted.width.coerceAtLeast(1f)
    val fitH = fitted.height.coerceAtLeast(1f)
    val scale = if (isCrop) {
        maxOf(wholeW / fitW, wholeH / fitH)
    } else {
        minOf(wholeW / fitW, wholeH / fitH)
    }.coerceIn(0.08f, 1.5f)
    val interL = maxOf(wholeLeft, visibleLeft)
    val interT = maxOf(wholeTop, visibleTop)
    val interR = minOf(wholeRight, visibleRight)
    val interB = minOf(wholeBottom, visibleBottom)
    val useInter = interR > interL && interB > interT
    val clipL = (if (useInter) interL else wholeLeft).coerceIn(0f, container.width.toFloat())
    val clipT = (if (useInter) interT else wholeTop).coerceIn(0f, container.height.toFloat())
    val clipR = (if (useInter) interR else wholeRight).coerceIn(clipL, container.width.toFloat())
    val clipB = (if (useInter) interB else wholeBottom).coerceIn(clipT, container.height.toFloat())
    return PullLandingSpec(
        translationX = wholeCenterX - container.width * 0.5f,
        translationY = wholeCenterY - container.height * 0.5f,
        scale = scale,
        clipLeft = clipL,
        clipTop = clipT,
        clipRight = clipR,
        clipBottom = clipB,
        cornerRadiusPx = cornerRadiusPx.coerceAtLeast(0f),
    )
}

internal fun Modifier.pullToDismissArtwork(
    pull: PullToDismissController,
    captureLayer: GraphicsLayer? = null,
): Modifier {
    val activeClip = pull.clipRect?.takeIf { pull.active }
    val clipped = if (activeClip != null) {
        clip(ScreenRectClipShape(activeClip, pull.cornerRadiusPx))
    } else {
        this
    }
    val transformed = clipped.graphicsLayer {
        translationX = pull.offset.x
        translationY = pull.offset.y
        scaleX = pull.scale
        scaleY = pull.scale
        alpha = pull.imageAlpha
    }
    return if (captureLayer != null) {
        transformed.drawWithContent {
            if (pull.active && !pull.isLocal) {
                captureLayer.record { this@drawWithContent.drawContent() }
                drawLayer(captureLayer)
            } else {
                drawContent()
            }
        }
    } else {
        transformed
    }
}

/**
 * Touch-transparent landing overlay rendered directly on the host [HikariActivity]
 * so the detail or list screen accepts scrolls and taps immediately while the pulled
 * artwork tracks the moving target slot in parallel.
 */
@Composable
internal fun PullDismissContentLandingSlot() {
    val host = LocalPullDismissOverlayHost.current ?: return
    DisposableEffect(host) {
        host.contentSlotAttached = true
        onDispose {
            host.contentSlotAttached = false
            host.topBarRevealAlpha = 1f
            host.bottomBarRevealAlpha = 1f
        }
    }
    host.handoff?.let { handoff ->
        PullDismissLandingOverlay(
            handoff = handoff,
            onChromeRevealChange = { topAlpha, bottomAlpha ->
                if (host.handoff === handoff) {
                    host.topBarRevealAlpha = topAlpha
                    host.bottomBarRevealAlpha = bottomAlpha
                }
            },
            onFinished = {
                if (host.handoff === handoff) host.clear()
            },
        )
    }
}

@Composable
internal fun PullDismissLandingOverlay(
    handoff: PullDismissHandoff,
    onChromeRevealChange: ((topAlpha: Float, bottomAlpha: Float) -> Unit)? = null,
    onFinished: () -> Unit,
) {
    val baseSpec = remember(handoff) {
        computeLandingSpec(
            wholeLeft = handoff.fallbackTarget.wholeRect.left.toFloat(),
            wholeTop = handoff.fallbackTarget.wholeRect.top.toFloat(),
            wholeRight = handoff.fallbackTarget.wholeRect.right.toFloat(),
            wholeBottom = handoff.fallbackTarget.wholeRect.bottom.toFloat(),
            visibleLeft = handoff.fallbackTarget.visibleRect.left.toFloat(),
            visibleTop = handoff.fallbackTarget.visibleRect.top.toFloat(),
            visibleRight = handoff.fallbackTarget.visibleRect.right.toFloat(),
            visibleBottom = handoff.fallbackTarget.visibleRect.bottom.toFloat(),
            cornerRadiusPx = handoff.fallbackTarget.cornerRadiusPx,
            isCrop = handoff.fallbackTarget.isCrop,
            container = handoff.containerSize,
            image = handoff.imageSize,
        )
    }
    val offsetAnim = remember(handoff) { Animatable(handoff.startOffset, Offset.VectorConverter) }
    val progressAnim = remember(handoff) { Animatable(0f) }
    val fadeOutAnim = remember(handoff) { Animatable(1f) }
    var lastLiveSpec by remember(handoff) { mutableStateOf(baseSpec) }
    var targetLost by remember(handoff) { mutableStateOf(false) }

    DisposableEffect(handoff) {
        handoff.source?.hiddenForLanding = true
        onChromeRevealChange?.invoke(
            computeLandingTopBarReveal(
                progress = 0f,
                startBackdropAlpha = handoff.startBackdropAlpha,
                startClipTop = handoff.startClipRect.top,
                topBarBottomPx = handoff.topBarBottomPx,
                topBarWasHidden = handoff.topBarWasHidden,
            ),
            computeLandingBottomBarReveal(
                progress = 0f,
                startBackdropAlpha = handoff.startBackdropAlpha,
                bottomBarWasHidden = handoff.bottomBarWasHidden,
            ),
        )
        onDispose {
            handoff.source?.hiddenForLanding = false
            onChromeRevealChange?.invoke(1f, 1f)
        }
    }

    LaunchedEffect(handoff) {
        val baseEnd = Offset(baseSpec.translationX, baseSpec.translationY)
        coroutineScope {
            launch {
                offsetAnim.animateTo(
                    targetValue = baseEnd,
                    animationSpec = spring(
                        dampingRatio = 0.90f,
                        stiffness = 420f,
                        visibilityThreshold = Offset(1.5f, 1.5f),
                    ),
                    initialVelocity = handoff.releaseVelocity,
                )
            }
            launch {
                progressAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.92f,
                        stiffness = 420f,
                        visibilityThreshold = 0.005f,
                    ),
                )
            }
        }
        onFinished()
    }

    LaunchedEffect(targetLost) {
        if (targetLost) {
            fadeOutAnim.animateTo(0f, tween(durationMillis = 110, easing = PullLandingEasing))
            onFinished()
        }
    }

    val liveTarget = handoff.source?.resolveTarget(
        decorWidth = handoff.containerSize.width,
        decorHeight = handoff.containerSize.height,
    )
    val resolvedLiveSpec = if (liveTarget != null && !liveTarget.visibleRect.isEmpty) {
        computeLandingSpec(
            wholeLeft = liveTarget.wholeRect.left.toFloat(),
            wholeTop = liveTarget.wholeRect.top.toFloat(),
            wholeRight = liveTarget.wholeRect.right.toFloat(),
            wholeBottom = liveTarget.wholeRect.bottom.toFloat(),
            visibleLeft = liveTarget.visibleRect.left.toFloat(),
            visibleTop = liveTarget.visibleRect.top.toFloat(),
            visibleRight = liveTarget.visibleRect.right.toFloat(),
            visibleBottom = liveTarget.visibleRect.bottom.toFloat(),
            cornerRadiusPx = liveTarget.cornerRadiusPx,
            isCrop = liveTarget.isCrop,
            container = handoff.containerSize,
            image = handoff.imageSize,
        ).also { lastLiveSpec = it }
    } else {
        if (handoff.source != null && !targetLost) targetLost = true
        lastLiveSpec
    }

    val frame = computeParallelLandingFrame(
        animatedOffset = offsetAnim.value,
        progress = progressAnim.value,
        startScale = handoff.startScale,
        startClip = handoff.startClipRect,
        startCornerRadiusPx = handoff.startCornerRadiusPx,
        startBackdropAlpha = handoff.startBackdropAlpha,
        baseSpec = baseSpec,
        liveSpec = resolvedLiveSpec,
    )
    val overlayAlpha = fadeOutAnim.value.coerceIn(0f, 1f)
    val revealProgress = if (targetLost) maxOf(progressAnim.value, 1f - overlayAlpha) else progressAnim.value
    val topAlpha = computeLandingTopBarReveal(
        progress = revealProgress,
        startBackdropAlpha = handoff.startBackdropAlpha,
        startClipTop = handoff.startClipRect.top,
        topBarBottomPx = handoff.topBarBottomPx,
        topBarWasHidden = handoff.topBarWasHidden,
    )
    val bottomAlpha = computeLandingBottomBarReveal(
        progress = revealProgress,
        startBackdropAlpha = handoff.startBackdropAlpha,
        bottomBarWasHidden = handoff.bottomBarWasHidden,
    )
    LaunchedEffect(handoff, topAlpha, bottomAlpha) {
        onChromeRevealChange?.invoke(topAlpha, bottomAlpha)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                if (handoff.containerSize.width > 0 && handoff.containerSize.height > 0 &&
                    (size.width != handoff.containerSize.width || size.height != handoff.containerSize.height)
                ) {
                    onFinished()
                }
            },
    ) {
        if (frame.backdropAlpha * overlayAlpha > 0.004f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(handoff.backdropColor.copy(alpha = frame.backdropAlpha * overlayAlpha)),
            )
        }
        Image(
            bitmap = handoff.imageBitmap,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            filterQuality = FilterQuality.High,
            modifier = Modifier
                .fillMaxSize()
                .clip(ScreenRectClipShape(frame.clipRect, frame.cornerRadiusPx))
                .graphicsLayer {
                    translationX = frame.offset.x
                    translationY = frame.offset.y
                    scaleX = frame.scale
                    scaleY = frame.scale
                    alpha = overlayAlpha
                },
        )
    }
}

internal fun activeImageSizeOrZero(
    decodedSizes: Map<Int, IntSize>,
    pages: List<IllustPage>,
    pageIndex: Int,
): IntSize {
    decodedSizes[pageIndex]?.takeIf { it.width > 0 && it.height > 0 }?.let { return it }
    val info = pages.getOrNull(pageIndex)
    return if (info != null && info.width > 0 && info.height > 0) {
        IntSize(info.width, info.height)
    } else {
        IntSize.Zero
    }
}

internal fun absFloatDiff(a: Float, b: Float): Float = abs(a - b)

internal const val FAST_VIEWER_DOUBLE_TAP_TIMEOUT_MS = 165L

/**
 * Low-latency tap and double-tap detector for image/manga viewers:
 * - Fires instantly (0ms) when [onDoubleTap] is null, disabled at the tap point via [allowDoubleTapAt],
 *   or allowed to bypass wait via [shouldFireTapImmediately] (e.g. hiding visible chrome or turning pages).
 * - Preserves rapid double-tap-to-zoom even right after an instant single-tap by tracking the previous up event.
 * - Uses a compact [FAST_VIEWER_DOUBLE_TAP_TIMEOUT_MS] disambiguation window otherwise (instead of 300ms).
 */
internal suspend fun PointerInputScope.detectFastViewerTapGestures(
    onTap: (Offset) -> Unit,
    onDoubleTap: ((Offset) -> Unit)? = null,
    shouldFireTapImmediately: (Offset) -> Boolean = { false },
    allowDoubleTapAt: (Offset) -> Boolean = { true },
) {
    val doubleTapTimeout = minOf(FAST_VIEWER_DOUBLE_TAP_TIMEOUT_MS, viewConfiguration.doubleTapTimeoutMillis)
    val doubleTapSlopPx = 56.dp.toPx()
    val touchSlop = viewConfiguration.touchSlop
    val longPressTimeout = viewConfiguration.longPressTimeoutMillis
    var lastInstantTapUptime = 0L
    var lastInstantTapPos = Offset.Zero

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (down.isConsumed) return@awaitEachGesture

        val isSecondAfterInstant = onDoubleTap != null &&
            lastInstantTapUptime > 0L &&
            (down.uptimeMillis - lastInstantTapUptime) in 0L..doubleTapTimeout &&
            (down.position - lastInstantTapPos).getDistance() <= doubleTapSlopPx &&
            allowDoubleTapAt(down.position)

        val up = awaitSingleTapUp(down, touchSlop, longPressTimeout)
        if (up == null) {
            lastInstantTapUptime = 0L
            return@awaitEachGesture
        }

        if (isSecondAfterInstant) {
            lastInstantTapUptime = 0L
            onDoubleTap(up.position)
            return@awaitEachGesture
        }

        if (onDoubleTap == null || !allowDoubleTapAt(up.position)) {
            lastInstantTapUptime = 0L
            onTap(up.position)
            return@awaitEachGesture
        }

        if (shouldFireTapImmediately(up.position)) {
            lastInstantTapUptime = up.uptimeMillis
            lastInstantTapPos = up.position
            onTap(up.position)
            return@awaitEachGesture
        }

        lastInstantTapUptime = 0L
        val secondDown = withTimeoutOrNull(doubleTapTimeout) {
            awaitFirstDown(requireUnconsumed = false)
        }
        if (secondDown == null || secondDown.isConsumed) {
            onTap(up.position)
            return@awaitEachGesture
        }

        val secondUp = awaitSingleTapUp(secondDown, touchSlop, longPressTimeout)
        if ((secondDown.position - up.position).getDistance() > doubleTapSlopPx) {
            onTap(up.position)
            if (secondUp != null) {
                onTap(secondUp.position)
            }
        } else if (secondUp != null) {
            onDoubleTap(secondUp.position)
        }
    }
}

private suspend fun AwaitPointerEventScope.awaitSingleTapUp(
    down: PointerInputChange,
    touchSlop: Float,
    longPressTimeout: Long,
): PointerInputChange? {
    while (true) {
        val event = awaitPointerEvent()
        if (event.changes.count { it.pressed } > 1) return null
        val change = event.changes.firstOrNull { it.id == down.id } ?: return null
        if (change.isConsumed) return null
        if ((change.position - down.position).getDistance() > touchSlop) return null
        if (change.uptimeMillis - down.uptimeMillis >= longPressTimeout) return null
        if (!change.pressed) return change
    }
}
