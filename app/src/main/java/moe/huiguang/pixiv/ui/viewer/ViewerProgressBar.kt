/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.viewer

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.effect.rememberCouiSpotlight
import com.itos.coui.motion.rememberCouiScaleVisibility
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.slider.CouiSliderColors
import com.itos.coui.slider.CouiSliderDefaults
import com.itos.coui.theme.CouiTheme
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.GlowSurface
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.ui.manga.canStepMangaDirection
import moe.huiguang.pixiv.ui.manga.resolveMangaTapStepPage

/**
 * Shared pill-style bottom progress bar for both Manga and multi-page Illustration viewers.
 *
 * Uses COUI `rememberCouiScaleVisibility` and `toolbarMaterial = true` so its glass material,
 * blur, shadow, and enter/exit motion match the official `FloatingToolbar` 1:1.
 * Keep permanently composed while `pageCount > 1` so exit animations play smoothly.
 */
@Composable
internal fun ViewerBottomProgressBar(
    visible: Boolean,
    backdrop: CouiBackdrop,
    dark: Boolean,
    accent: Color,
    currentPage: Int,
    currentProgress: Float,
    pageCount: Int,
    isRtl: Boolean,
    leftDelta: Int,
    rightDelta: Int,
    pageLabelForPage: (Int) -> String,
    onScrubPositionLive: (Float) -> Unit,
    onScrubFinished: (Float) -> Unit,
    onTapStep: (Int) -> Unit,
    onStepDirection: (Int) -> Unit,
    canStepLeft: Boolean = canStepMangaDirection(currentPage, pageCount, leftDelta),
    canStepRight: Boolean = canStepMangaDirection(currentPage, pageCount, rightDelta),
    onBubbleVisibleChange: ((Boolean) -> Unit)? = null,
    touchHaptics: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val maxPage = (pageCount - 1).coerceAtLeast(1)
    val sliderColors = remember(accent, dark, pageCount) {
        CouiSliderDefaults.colors(primary = accent, dark = dark, enabled = pageCount > 1)
    }

    val visibility = rememberCouiScaleVisibility(visible)

    var sliderPressed by remember { mutableStateOf(false) }
    var scrubbingValue by remember { mutableStateOf<Float?>(null) }
    var lastBubblePage by remember { mutableIntStateOf(currentPage) }
    var bubbleAnchorToThumb by remember { mutableStateOf(false) }
    var stepBubbleNonce by remember { mutableIntStateOf(0) }
    var stepBubbleVisible by remember { mutableStateOf(false) }
    var capsuleWidthPx by remember { mutableIntStateOf(0) }
    var bubbleWidthPx by remember { mutableIntStateOf(0) }
    var bubbleHeightPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(visible) {
        if (!visible) {
            stepBubbleVisible = false
            sliderPressed = false
            scrubbingValue = null
        }
    }

    LaunchedEffect(stepBubbleNonce) {
        if (stepBubbleNonce > 0) {
            stepBubbleVisible = true
            delay(1100L)
            stepBubbleVisible = false
        }
    }

    val latestCurrentProgress by rememberUpdatedState(currentProgress)
    val latestLeftDelta by rememberUpdatedState(leftDelta)
    val latestRightDelta by rememberUpdatedState(rightDelta)
    val latestOnScrubPositionLive by rememberUpdatedState(onScrubPositionLive)
    val latestOnScrubFinished by rememberUpdatedState(onScrubFinished)
    val latestOnTapStep by rememberUpdatedState(onTapStep)
    val latestOnStepDirection by rememberUpdatedState(onStepDirection)
    val latestOnBubbleVisibleChange by rememberUpdatedState(onBubbleVisibleChange)

    val displaySliderValue = (scrubbingValue ?: currentProgress).coerceIn(0f, maxPage.toFloat())
    val activePage = when {
        scrubbingValue != null -> scrubbingValue!!.roundToInt().coerceIn(0, pageCount - 1)
        sliderPressed || (!stepBubbleVisible && bubbleAnchorToThumb) -> lastBubblePage.coerceIn(0, pageCount - 1)
        else -> currentPage.coerceIn(0, pageCount - 1)
    }
    val bubbleFraction = if (scrubbingValue != null) {
        (scrubbingValue!! / maxPage.toFloat()).coerceIn(0f, 1f)
    } else if (sliderPressed || (!stepBubbleVisible && bubbleAnchorToThumb)) {
        (activePage.toFloat() / maxPage.toFloat()).coerceIn(0f, 1f)
    } else {
        (currentProgress / maxPage.toFloat()).coerceIn(0f, 1f)
    }
    val bubbleVisible = visible && (sliderPressed || scrubbingValue != null || stepBubbleVisible)
    LaunchedEffect(bubbleVisible) {
        latestOnBubbleVisibleChange?.invoke(bubbleVisible)
    }
    DisposableEffect(Unit) {
        onDispose { latestOnBubbleVisibleChange?.invoke(false) }
    }
    // Match outer 44.dp capsule cap radius (22.dp) so track ends & thumb stay strictly concentric.
    val trackPadPx = with(density) { 22.dp.toPx() }
    val bubbleGapPx = with(density) { 10.dp.roundToPx() }
    val fallbackBubbleH = with(density) { 32.dp.roundToPx() }

    Layout(
        modifier = modifier,
        content = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircleTopBarButton(
                    icon = LucideThin.ChevronLeft,
                    contentDescription = stringResource(
                        if (leftDelta < 0) R.string.reader_progress_prev_step else R.string.reader_progress_next_step,
                    ),
                    onClick = {
                        bubbleAnchorToThumb = false
                        stepBubbleNonce++
                        latestOnStepDirection(latestLeftDelta)
                    },
                    backdrop = backdrop,
                    dark = dark,
                    enabled = visible && canStepLeft,
                    size = 40.dp,
                    blurRadius = 0f,
                    whiteMaterial = false,
                    toolbarMaterial = true,
                    scaleVisibility = visibility,
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    GlowSurface(
                        backdrop = backdrop,
                        dark = dark,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .onSizeChanged { capsuleWidthPx = it.width },
                        shape = CouiCapsuleShape,
                        whiteMaterial = false,
                        toolbarMaterial = true,
                        blurRadius = 0f,
                        interactive = false,
                        foregroundComposition = true,
                        scaleVisibility = visibility,
                    ) {
                        ViewerProgressSlider(
                            value = displaySliderValue,
                            pageCount = pageCount,
                            isRtl = isRtl,
                            colors = sliderColors,
                            dark = dark,
                            enabled = visible && pageCount > 1,
                            touchHaptics = touchHaptics,
                            onPressedChange = { pressed ->
                                sliderPressed = pressed
                                if (pressed) {
                                    stepBubbleVisible = false
                                    bubbleAnchorToThumb = true
                                    lastBubblePage = latestCurrentProgress.roundToInt().coerceIn(0, pageCount - 1)
                                }
                            },
                            onScrubLive = { raw ->
                                scrubbingValue = raw
                                stepBubbleVisible = false
                                bubbleAnchorToThumb = true
                                lastBubblePage = raw.roundToInt().coerceIn(0, pageCount - 1)
                                latestOnScrubPositionLive(raw)
                            },
                            onScrubFinished = { finalRaw ->
                                lastBubblePage = finalRaw.roundToInt().coerceIn(0, pageCount - 1)
                                scrubbingValue = null
                                latestOnScrubFinished(finalRaw)
                            },
                            onTapStep = { targetPage ->
                                scrubbingValue = null
                                lastBubblePage = targetPage
                                bubbleAnchorToThumb = true
                                stepBubbleNonce++
                                latestOnTapStep(targetPage)
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    val usablePx = (capsuleWidthPx - 2f * trackPadPx).coerceAtLeast(1f)
                    val thumbCenterX = if (isRtl) {
                        trackPadPx + (1f - bubbleFraction) * usablePx
                    } else {
                        trackPadPx + bubbleFraction * usablePx
                    }
                    val bubbleX = if (sliderPressed || scrubbingValue != null || (!stepBubbleVisible && bubbleAnchorToThumb)) {
                        (thumbCenterX - bubbleWidthPx / 2f)
                            .roundToInt()
                            .coerceIn(0, (capsuleWidthPx - bubbleWidthPx).coerceAtLeast(0))
                    } else {
                        ((capsuleWidthPx - bubbleWidthPx) / 2f).roundToInt().coerceAtLeast(0)
                    }
                    val bubbleYOffset = (if (bubbleHeightPx > 0) bubbleHeightPx else fallbackBubbleH) + bubbleGapPx

                    androidx.compose.animation.AnimatedVisibility(
                        visible = bubbleVisible,
                        enter = scaleIn(tween(140), initialScale = 0f),
                        exit = scaleOut(tween(110), targetScale = 0f),
                        modifier = Modifier
                            .align(AbsoluteAlignment.TopLeft)
                            .absoluteOffset { IntOffset(bubbleX, -bubbleYOffset) },
                    ) {
                        GlowSurface(
                            backdrop = backdrop,
                            dark = dark,
                            shape = CouiCapsuleShape,
                            preset = SpotlightPreset.OpaqueSmall2,
                            whiteMaterial = false,
                            toolbarMaterial = true,
                            blurRadius = 0f,
                            interactive = false,
                            foregroundComposition = true,
                            modifier = Modifier.onSizeChanged {
                                bubbleWidthPx = it.width
                                bubbleHeightPx = it.height
                            },
                        ) {
                            BasicText(
                                text = pageLabelForPage(activePage),
                                style = TextStyle(
                                    color = if (dark) Color.White else CouiTheme.colorSchemeFor(false).onSurface,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
                CircleTopBarButton(
                    icon = LucideThin.ChevronRight,
                    contentDescription = stringResource(
                        if (rightDelta > 0) R.string.reader_progress_next_step else R.string.reader_progress_prev_step,
                    ),
                    onClick = {
                        bubbleAnchorToThumb = false
                        stepBubbleNonce++
                        latestOnStepDirection(latestRightDelta)
                    },
                    backdrop = backdrop,
                    dark = dark,
                    enabled = visible && canStepRight,
                    size = 40.dp,
                    blurRadius = 0f,
                    whiteMaterial = false,
                    toolbarMaterial = true,
                    scaleVisibility = visibility,
                )
            }
        },
    ) { measurables, constraints ->
        val placeable = measurables.single().measure(constraints)
        layout(placeable.width, placeable.height) {
            if (!visibility.isPresent) return@layout
            placeable.place(0, 0)
        }
    }
}

/**
 * Concentric pill progress slider tailored for viewer scrubbing inside a 44.dp [GlowSurface] capsule:
 * - Both inactive and active tracks share identical height & cap radius so corners remain uniform.
 * - Spotlight clips cleanly to the outer [CouiCapsuleShape], avoiding inner radius mismatch artifacts.
 * - Single tap jumps directly to the nearest discrete page step; dragging scrubs continuously.
 */
@Composable
private fun ViewerProgressSlider(
    value: Float,
    pageCount: Int,
    isRtl: Boolean,
    colors: CouiSliderColors,
    dark: Boolean,
    enabled: Boolean,
    touchHaptics: Boolean,
    onPressedChange: (Boolean) -> Unit,
    onScrubLive: (Float) -> Unit,
    onScrubFinished: (Float) -> Unit,
    onTapStep: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val haptics = LocalHapticFeedback.current
    val maxPage = (pageCount - 1).coerceAtLeast(1)

    val latestValue by rememberUpdatedState(value)
    val latestOnPressedChange by rememberUpdatedState(onPressedChange)
    val latestOnScrubLive by rememberUpdatedState(onScrubLive)
    val latestOnScrubFinished by rememberUpdatedState(onScrubFinished)
    val latestOnTapStep by rememberUpdatedState(onTapStep)
    val latestTouchHaptics by rememberUpdatedState(touchHaptics)

    var activeTouch by remember { mutableStateOf(false) }
    val trackHeightDp by animateDpAsState(
        targetValue = if (activeTouch) 22.dp else 18.dp,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
        label = "viewerSliderTrack",
    )
    val thumbRadiusDp by animateDpAsState(
        targetValue = if (activeTouch) 8.dp else 6.dp,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
        label = "viewerSliderThumb",
    )
    val (spotlightInput, drawSpotlight) = rememberCouiSpotlight(
        interactive = enabled,
        preset = SpotlightPreset.OpaqueMedium1,
        dark = dark,
    )
    val trackPadPx = with(density) { 22.dp.toPx() }

    Canvas(
        modifier = modifier
            .clip(CouiCapsuleShape)
            .then(spotlightInput)
            .pointerInput(enabled, pageCount, trackPadPx, isRtl) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val usable = (size.width - 2f * trackPadPx).coerceAtLeast(1f)
                    val downX = down.position.x
                    val downY = down.position.y
                    var dragging = false
                    var completed = false
                    var lastRaw = latestValue.coerceIn(0f, maxPage.toFloat())
                    var lastHapticPage = lastRaw.roundToInt().coerceIn(0, maxPage)
                    activeTouch = true
                    latestOnPressedChange(true)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (!dragging) {
                                    val inside = change.position.x in 0f..size.width.toFloat() &&
                                        change.position.y in -24f..(size.height + 24f)
                                    if (inside) {
                                        val targetPage = resolveMangaTapStepPage(
                                            tapX = change.position.x,
                                            widthPx = size.width.toFloat(),
                                            trackPadPx = trackPadPx,
                                            pageCount = pageCount,
                                            isRtl = isRtl,
                                        )
                                        if (latestTouchHaptics) {
                                            performViewerSliderHaptic(
                                                view = view,
                                                haptics = haptics,
                                                isEndpoint = targetPage == 0 || targetPage == maxPage,
                                            )
                                        }
                                        latestOnTapStep(targetPage)
                                        change.consume()
                                    }
                                } else {
                                    latestOnScrubFinished(lastRaw)
                                    change.consume()
                                }
                                completed = true
                                break
                            }

                            val dx = change.position.x - downX
                            val dy = change.position.y - downY
                            if (!dragging) {
                                val slop = viewConfiguration.touchSlop * 0.5f
                                if (abs(dy) > viewConfiguration.touchSlop && abs(dy) > abs(dx)) {
                                    break
                                }
                                if (abs(dx) > slop) {
                                    dragging = true
                                }
                            }
                            if (dragging) {
                                change.consume()
                                val rawFrac = ((change.position.x - trackPadPx) / usable).coerceIn(0f, 1f)
                                val logicalFrac = if (isRtl) 1f - rawFrac else rawFrac
                                val rawPage = (logicalFrac * maxPage.toFloat()).coerceIn(0f, maxPage.toFloat())
                                lastRaw = rawPage
                                val crossedPage = rawPage.roundToInt().coerceIn(0, maxPage)
                                if (latestTouchHaptics && crossedPage != lastHapticPage) {
                                    lastHapticPage = crossedPage
                                    performViewerSliderHaptic(
                                        view = view,
                                        haptics = haptics,
                                        isEndpoint = crossedPage == 0 || crossedPage == maxPage,
                                    )
                                }
                                latestOnScrubLive(rawPage)
                            }
                        }
                    } finally {
                        activeTouch = false
                        latestOnPressedChange(false)
                        if (!completed && dragging) {
                            latestOnScrubFinished(lastRaw)
                        }
                    }
                }
            },
    ) {
        val usable = (size.width - 2f * trackPadPx).coerceAtLeast(1f)
        val trackHeight = trackHeightDp.toPx()
        val cy = size.height / 2f
        val halfTrack = trackHeight / 2f
        val cornerRadius = CornerRadius(halfTrack)

        drawRoundRect(
            color = colors.inactiveTrack,
            topLeft = Offset(trackPadPx - halfTrack, cy - halfTrack),
            size = Size(usable + trackHeight, trackHeight),
            cornerRadius = cornerRadius,
        )

        val fraction = (value / maxPage.toFloat()).coerceIn(0f, 1f)
        val activeWidth = fraction * usable
        val activeStartX = if (isRtl) (trackPadPx + usable - activeWidth) - halfTrack else trackPadPx - halfTrack
        drawRoundRect(
            color = colors.activeTrack,
            topLeft = Offset(activeStartX, cy - halfTrack),
            size = Size(activeWidth + trackHeight, trackHeight),
            cornerRadius = cornerRadius,
        )

        drawSpotlight?.invoke(this)

        val thumbRadius = thumbRadiusDp.toPx()
        val thumbCenter = Offset(if (isRtl) trackPadPx + usable - activeWidth else trackPadPx + activeWidth, cy)
        val shadowRadius = thumbRadius + 3.dp.toPx()
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.55f to colors.thumbShadow,
                    1f to Color.Transparent,
                ),
                center = thumbCenter,
                radius = shadowRadius,
            ),
            radius = shadowRadius,
            center = thumbCenter,
        )
        drawCircle(
            color = colors.thumb,
            radius = thumbRadius,
            center = thumbCenter,
        )
    }
}

private fun performViewerSliderHaptic(
    view: View,
    haptics: HapticFeedback,
    isEndpoint: Boolean,
) {
    if (!view.isHapticFeedbackEnabled) return
    val code = if (isEndpoint) 306 else 305
    if (view.performHapticFeedback(code)) return
    val fallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        if (isEndpoint) HapticFeedbackConstants.GESTURE_END else HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
    } else {
        HapticFeedbackConstants.CLOCK_TICK
    }
    if (!view.performHapticFeedback(fallback)) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
}
