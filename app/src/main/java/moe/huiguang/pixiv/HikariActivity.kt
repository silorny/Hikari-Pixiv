/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv

import moe.huiguang.pixiv.design.components.ProvideMotionPlacement
import android.content.res.Configuration
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.core.view.WindowCompat
import com.itos.coui.menu.ProvideCouiMenuBackdrop
import java.util.Locale
import kotlin.math.roundToInt
import moe.huiguang.pixiv.data.store.ThemeMode
import moe.huiguang.pixiv.design.HikariTheme
import moe.huiguang.pixiv.design.components.BarRole
import moe.huiguang.pixiv.nav.PullDismissHandoff
import moe.huiguang.pixiv.ui.viewer.PullDismissLandingOverlay
import moe.huiguang.pixiv.ui.viewer.computeLandingBottomBarReveal
import moe.huiguang.pixiv.ui.viewer.computeLandingTopBarReveal

internal val LocalVolumeKeyHandler = staticCompositionLocalOf<MutableState<((KeyEvent) -> Boolean)?>?> { null }

@Stable
internal class PullDismissOverlayHost {
    var handoff by mutableStateOf<PullDismissHandoff?>(null)
        private set
    var contentSlotAttached by mutableStateOf(false)
    var topBarRevealAlpha by mutableFloatStateOf(1f)
    var bottomBarRevealAlpha by mutableFloatStateOf(1f)

    fun start(next: PullDismissHandoff) {
        clear()
        topBarRevealAlpha = computeLandingTopBarReveal(
            progress = 0f,
            startBackdropAlpha = next.startBackdropAlpha,
            startClipTop = next.startClipRect.top,
            topBarBottomPx = next.topBarBottomPx,
            topBarWasHidden = next.topBarWasHidden,
        )
        bottomBarRevealAlpha = computeLandingBottomBarReveal(
            progress = 0f,
            startBackdropAlpha = next.startBackdropAlpha,
            bottomBarWasHidden = next.bottomBarWasHidden,
        )
        next.source?.hiddenForLanding = true
        handoff = next
    }

    fun clear() {
        handoff?.source?.hiddenForLanding = false
        handoff = null
        topBarRevealAlpha = 1f
        bottomBarRevealAlpha = 1f
    }
}

internal val LocalPullDismissOverlayHost = staticCompositionLocalOf<PullDismissOverlayHost?> { null }

/**
 * Shared host for every Activity in the app: edge-to-edge window plus the COUI
 * theme.
 *
 * The theme follows [ThemeMode] from the shared settings store, so switching
 * light/dark updates every Activity without recreating them. Deliberately
 * contains no window-animation override and no back interception, which is what
 * lets the ROM own the task transitions and the predictive back animation.
 */
abstract class HikariActivity : ComponentActivity() {

    // Keep each bar legible until the theme reveal reaches its background.
    internal var themeWaveStatusDark by mutableStateOf<Boolean?>(null)
    internal var themeWaveNavigationDark by mutableStateOf<Boolean?>(null)

    internal val artworkMotion by lazy { moe.huiguang.pixiv.nav.ArtworkWindowTransition() }
    internal val motionBars by lazy { mutableMapOf<Any, moe.huiguang.pixiv.design.components.MotionBar>() }
    internal val avoidance by lazy { moe.huiguang.pixiv.nav.MotionAvoidance() }
    internal val motionEnabled get() = (application as App).container.settings.state.value.let {
        it.welcomeAccepted && it.sharedViewEnabled
    }
    private var configRevision by mutableIntStateOf(0)
    private val volumeKeyHandlerState = mutableStateOf<((KeyEvent) -> Boolean)?>(null)
    private val pullDismissHost = PullDismissOverlayHost()

    internal fun startPullDismissLanding(handoff: PullDismissHandoff) {
        pullDismissHost.start(handoff)
    }

    internal fun clearPullDismissLanding() {
        pullDismissHost.clear()
    }

    internal fun isTopBarDisplacedForMotion(): Boolean =
        avoidance.displaced && avoidance.plan.top

    internal fun isBottomBarDisplacedForMotion(): Boolean =
        avoidance.displaced && avoidance.plan.bottom

    internal fun topOverlayBarBottomPx(): Int {
        var bottom = 0
        for (bar in motionBars.values) {
            if (!bar.layout.isAttached || !bar.visible() || !bar.top || bar.role != BarRole.Surface) continue
            val rect = bar.layout.boundsInWindow()
            if (rect.isFinite) {
                bottom = maxOf(bottom, rect.bottom.roundToInt(), bar.layout.size.height)
            }
        }
        return bottom
    }

    protected open fun shouldFinishEarlyOnCreate(): Boolean = false

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) &&
            event != null &&
            volumeKeyHandlerState.value?.invoke(event) == true
        ) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) &&
            event != null &&
            volumeKeyHandlerState.value?.invoke(event) == true
        ) {
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        if (shouldFinishEarlyOnCreate()) {
            super.onCreate(savedInstanceState)
            finish()
            return
        }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val settings = (application as App).container.settings
        setContent {
            val currentRevision = configRevision
            val state by settings.state.collectAsState()
            val dark = when (state.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            val statusDark = themeWaveStatusDark ?: dark
            val navigationDark = themeWaveNavigationDark ?: dark
            SideEffect {
                currentRevision
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !statusDark
                    isAppearanceLightNavigationBars = !navigationDark
                }
            }
            HikariTheme(
                darkTheme = dark,
                contourGlow = state.contourGlow,
                touchHaptics = state.touchHaptics,
            ) {
                ProvideCouiMenuBackdrop(isolateContent = false) { windowSource ->
                    CompositionLocalProvider(
                        LocalVolumeKeyHandler provides volumeKeyHandlerState,
                        LocalPullDismissOverlayHost provides pullDismissHost,
                    ) {
                        Box(Modifier.fillMaxSize().then(windowSource)) {
                            if (artworkMotion.supported) ProvideMotionPlacement(avoidance) { Page() } else Page()
                            if (!pullDismissHost.contentSlotAttached) {
                                pullDismissHost.handoff?.let { handoff ->
                                    PullDismissLandingOverlay(
                                        handoff = handoff,
                                        onFinished = {
                                            if (pullDismissHost.handoff === handoff) clearPullDismissLanding()
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Some ROMs omit the back callback, including after activity recreation.
        avoidance.currentKey()?.let { key ->
            window.decorView.postDelayed({ avoidance.recoverMissingReturn(key) }, 160L)
            // Keep ownership until a normal BACK end can report its duration.
            window.decorView.postDelayed({ avoidance.finish(key) }, 1200L)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        newConfig.locales.takeIf { !it.isEmpty }?.get(0)?.let { Locale.setDefault(it) }
        configRevision++
    }

    override fun onDestroy() {
        clearPullDismissLanding()
        super.onDestroy()
    }

    @Composable
    protected abstract fun Page()
}
