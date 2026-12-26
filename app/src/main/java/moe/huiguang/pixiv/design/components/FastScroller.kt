/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.design.components

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.CouiShadowDefaults
import com.itos.coui.effect.CouiShadowOutline
import com.itos.coui.effect.CouiShadowRenderer
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Geometry, motion, and flat solid palette defaults for [LazyListFastScrollerOverlay]. */
object FastScrollerDefaults {
    val ThumbTouchWidth: Dp = 52.dp
    val ThumbTouchHeight: Dp = 70.dp

    val ThumbPillWidth: Dp = 23.dp
    val ThumbPillHeight: Dp = 34.5.dp

    val ThumbStartPadding: Dp = 3.dp
    val PressTranslationX: Dp = 3.dp
    val MinTrackHeight: Dp = 60.dp

    val BubbleHeight: Dp = 32.dp
    val BubbleHorizontalGap: Dp = 6.dp

    const val PressScaleX: Float = 1.36f
    const val PressScaleY: Float = 1.27f

    const val FadeDurationMs: Int = 350
    const val BubbleFadeDurationMs: Int = 180
    const val PressAnimDurationMs: Int = 500
    const val AutoHideDelayMs: Long = 2000L

    val FadeEasing = CubicBezierEasing(0.33f, 0f, 0.67f, 1f)
    val PressEasing = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)

    @Composable
    fun colors(
        dark: Boolean = CouiTheme.isDark,
        thumbColor: Color = if (dark) Color(0xFF333333) else Color(0xFFFFFFFF),
        arrowColor: Color = if (dark) Color(0xD4FFFFFF) else Color(0xD4000000),
        bubbleColor: Color = if (dark) Color(0xFF333333) else Color(0xFFFFFFFF),
        bubbleTextColor: Color = if (dark) Color(0xE6FFFFFF) else Color(0xE6000000),
    ): FastScrollerColors = FastScrollerColors(
        thumbColor = thumbColor,
        arrowColor = arrowColor,
        bubbleColor = bubbleColor,
        bubbleTextColor = bubbleTextColor,
    )
}

@Immutable
data class FastScrollerColors(
    val thumbColor: Color,
    val arrowColor: Color,
    val bubbleColor: Color = thumbColor,
    val bubbleTextColor: Color = arrowColor,
)

/** Computed target position passed to [LazyListState.requestScrollToItem]. */
internal data class FastScrollTarget(
    val index: Int,
    val scrollOffsetPx: Int,
)

/** Lightweight snapshot of a visible LazyList item used for pointer-Y hit testing. */
internal data class FastScrollVisibleItem(
    val index: Int,
    val offset: Int,
    val size: Int,
)

private data class LockedDragMetrics(
    val totalItems: Int,
    val stridePx: Float,
    val spacingPx: Float,
    val viewportHeightPx: Float,
    val beforePaddingPx: Int,
    val afterPaddingPx: Int,
    val maxScrollPx: Float,
)

/**
 * Returns the median item height in pixels so thin section headers or trailing
 * spacers entering the viewport never destabilize scroll-fraction estimates.
 */
internal fun medianItemSizePx(sizes: List<Int>, fallback: Float): Float {
    val valid = sizes.filter { it > 0 }.sorted()
    if (valid.isEmpty()) return fallback.coerceAtLeast(1f)
    val mid = valid.size / 2
    return if (valid.size % 2 == 1) {
        valid[mid].toFloat()
    } else {
        (valid[mid - 1] + valid[mid]) / 2f
    }.coerceAtLeast(1f)
}

/**
 * Finds the list item index visually under [pointerYInContainerPx] in LazyList
 * container coordinates (where item top is `offset - viewportStartOffset`).
 */
internal fun findItemIndexAtViewportY(
    visibleItems: List<FastScrollVisibleItem>,
    viewportStartOffset: Int,
    pointerYInContainerPx: Float,
    fallbackIndex: Int,
): Int {
    if (visibleItems.isEmpty()) return fallbackIndex
    var bestIndex = visibleItems.first().index
    var bestDistance = Float.MAX_VALUE
    for (item in visibleItems) {
        val top = (item.offset - viewportStartOffset).toFloat()
        val bottom = top + item.size.toFloat()
        if (pointerYInContainerPx in top..bottom) {
            return item.index
        }
        val center = (top + bottom) * 0.5f
        val dist = abs(pointerYInContainerPx - center)
        if (dist < bestDistance) {
            bestDistance = dist
            bestIndex = item.index
        }
    }
    val firstTop = (visibleItems.first().offset - viewportStartOffset).toFloat()
    if (pointerYInContainerPx < firstTop) return visibleItems.first().index
    val lastBottom = (visibleItems.last().offset - viewportStartOffset + visibleItems.last().size).toFloat()
    if (pointerYInContainerPx > lastBottom) return visibleItems.last().index
    return bestIndex
}

/**
 * Pure monotonic scroll-fraction mapping helper for fast-dragging a [LazyListState].
 */
internal fun computeFastScrollTarget(
    fraction: Float,
    totalItems: Int,
    avgItemSizePx: Float,
    spacingPx: Float,
    viewportHeightPx: Float,
    beforePaddingPx: Int,
    afterPaddingPx: Int,
): FastScrollTarget {
    if (totalItems <= 0) return FastScrollTarget(0, 0)
    val clamped = fraction.coerceIn(0f, 1f)
    if (clamped <= 0f) return FastScrollTarget(0, 0)
    if (clamped >= 0.999f) return FastScrollTarget(totalItems - 1, Int.MAX_VALUE / 4)

    val safeItemSize = avgItemSizePx.coerceAtLeast(1f)
    val safeSpacing = spacingPx.coerceAtLeast(0f)
    val stride = (safeItemSize + safeSpacing).coerceAtLeast(1f)
    val totalHeight = totalItems * stride - safeSpacing + beforePaddingPx + afterPaddingPx
    val maxScroll = max(0f, totalHeight - viewportHeightPx.coerceAtLeast(0f))
    if (maxScroll <= 0f) return FastScrollTarget(0, 0)

    val targetOffsetPx = clamped * maxScroll
    val targetIndex = (targetOffsetPx / stride).toInt().coerceIn(0, totalItems - 1)
    val intraOffset = (targetOffsetPx - targetIndex * stride).roundToInt().coerceAtLeast(0)
    return FastScrollTarget(targetIndex, intraOffset)
}

/**
 * ColorOS-style edge fast-scroller overlay for a `LazyColumn`.
 *
 * Uses solid capsule surfaces with unclipped [CouiShadowRenderer] soft shadows
 * (passing fade alpha directly into shadow and color draws instead of wrapping
 * in an offscreen `graphicsLayer`, preventing rectangular layer clipping). The
 * date bubble tracks the item located at the thumb's vertical gesture position.
 */
@Composable
fun LazyListFastScrollerOverlay(
    state: LazyListState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    minItemCount: Int = 15,
    trackPadding: PaddingValues = PaddingValues(0.dp),
    autoHideDelayMs: Long = FastScrollerDefaults.AutoHideDelayMs,
    hapticFeedbackEnabled: Boolean = true,
    dark: Boolean = CouiTheme.isDark,
    colors: FastScrollerColors = FastScrollerDefaults.colors(dark),
    bubbleLabelForIndex: ((itemIndex: Int) -> String)? = null,
    onDragStart: () -> Unit = {},
    onDragEnd: () -> Unit = {},
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    val latestBubbleProvider by rememberUpdatedState(bubbleLabelForIndex)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)

    val thumbHeightPx = with(density) { FastScrollerDefaults.ThumbTouchHeight.toPx() }
    val bubbleHeightPx = with(density) { FastScrollerDefaults.BubbleHeight.toPx() }
    val minTrackHeightPx = with(density) { FastScrollerDefaults.MinTrackHeight.toPx() }
    val trackTopPx = with(density) { trackPadding.calculateTopPadding().toPx() }

    var trackHeightPx by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var isThumbVisible by remember { mutableStateOf(false) }
    var dragThumbOffsetY by remember { mutableFloatStateOf(0f) }
    var bubbleText by remember { mutableStateOf("") }
    var stableItemSizePx by remember { mutableFloatStateOf(0f) }

    var lastHapticY by remember { mutableFloatStateOf(0f) }
    var lastHapticTimeMs by remember { mutableLongStateOf(-1L) }

    val maxThumbTravelPx by remember(trackHeightPx, thumbHeightPx) {
        derivedStateOf { (trackHeightPx - thumbHeightPx).coerceAtLeast(0f) }
    }

    val canShowScroller by remember(enabled, trackHeightPx, minTrackHeightPx, state, minItemCount) {
        derivedStateOf {
            enabled &&
                trackHeightPx > minTrackHeightPx &&
                state.layoutInfo.totalItemsCount >= minItemCount &&
                (state.canScrollForward || state.canScrollBackward)
        }
    }

    val isScrollInProgress by remember(state) {
        derivedStateOf { state.isScrollInProgress }
    }
    LaunchedEffect(isScrollInProgress, isDragging, canShowScroller) {
        if (!canShowScroller) {
            isThumbVisible = false
            return@LaunchedEffect
        }
        if (isScrollInProgress || isDragging) {
            isThumbVisible = true
        } else if (isThumbVisible) {
            delay(autoHideDelayMs)
            isThumbVisible = false
        }
    }

    // Track median visible item height only while not dragging so the scroll track
    // stays completely invariant during slow drags (zero jumping/jitter).
    val observedMedianSizePx by remember(state) {
        derivedStateOf {
            val visible = state.layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) 0f else medianItemSizePx(visible.map { it.size }, 0f)
        }
    }
    LaunchedEffect(observedMedianSizePx, isDragging) {
        if (!isDragging && observedMedianSizePx > 0f) {
            stableItemSizePx = if (stableItemSizePx <= 0f) {
                observedMedianSizePx
            } else {
                // Smooth updates while idle scrolling to prevent sudden bar jumps.
                stableItemSizePx * 0.7f + observedMedianSizePx * 0.3f
            }
        }
    }

    val scrollFraction by remember(state) {
        derivedStateOf {
            val info = state.layoutInfo
            val totalItems = info.totalItemsCount
            val visible = info.visibleItemsInfo
            if (totalItems == 0 || visible.isEmpty()) return@derivedStateOf 0f
            val itemSize = if (stableItemSizePx > 0f) {
                stableItemSizePx
            } else {
                medianItemSizePx(visible.map { it.size }, 1f)
            }
            val spacing = info.mainAxisItemSpacing.toFloat()
            val stride = (itemSize + spacing).coerceAtLeast(1f)
            val viewportHeight = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
            val totalHeight = totalItems * stride - spacing +
                info.beforeContentPadding + info.afterContentPadding
            val maxScroll = (totalHeight - viewportHeight).coerceAtLeast(1f)
            val currentOffset = state.firstVisibleItemIndex * stride + state.firstVisibleItemScrollOffset
            (currentOffset / maxScroll).coerceIn(0f, 1f)
        }
    }

    val scrollThumbOffsetY by remember(scrollFraction, maxThumbTravelPx) {
        derivedStateOf {
            (scrollFraction * maxThumbTravelPx).coerceIn(0f, maxThumbTravelPx)
        }
    }
    val currentThumbOffsetY = if (isDragging) dragThumbOffsetY else scrollThumbOffsetY

    // Resolve the date bubble from the item visually aligned with the thumb's vertical center.
    val itemIndexAtThumb by remember(state, trackTopPx, thumbHeightPx) {
        derivedStateOf {
            val info = state.layoutInfo
            val visible = info.visibleItemsInfo.map {
                FastScrollVisibleItem(index = it.index, offset = it.offset, size = it.size)
            }
            val pointerYInList = trackTopPx + currentThumbOffsetY + thumbHeightPx * 0.5f
            findItemIndexAtViewportY(
                visibleItems = visible,
                viewportStartOffset = info.viewportStartOffset,
                pointerYInContainerPx = pointerYInList,
                fallbackIndex = state.firstVisibleItemIndex,
            )
        }
    }
    LaunchedEffect(isDragging, itemIndexAtThumb, latestBubbleProvider) {
        if (isDragging) {
            val label = latestBubbleProvider?.invoke(itemIndexAtThumb).orEmpty()
            if (label.isNotBlank()) bubbleText = label
        }
    }

    val thumbAlpha by animateFloatAsState(
        targetValue = if (isThumbVisible && canShowScroller) 1f else 0f,
        animationSpec = tween(
            durationMillis = FastScrollerDefaults.FadeDurationMs,
            easing = FastScrollerDefaults.FadeEasing,
        ),
        label = "fastScrollerAlpha",
    )

    val bubbleAlpha by animateFloatAsState(
        targetValue = if (isDragging && bubbleLabelForIndex != null && bubbleText.isNotBlank()) 1f else 0f,
        animationSpec = tween(
            durationMillis = FastScrollerDefaults.BubbleFadeDurationMs,
            easing = FastScrollerDefaults.FadeEasing,
        ),
        label = "fastScrollerBubbleAlpha",
    )

    val pressAnimSpec = remember {
        tween<Float>(
            durationMillis = FastScrollerDefaults.PressAnimDurationMs,
            easing = FastScrollerDefaults.PressEasing,
        )
    }
    val bgScaleX by animateFloatAsState(
        targetValue = if (isDragging) FastScrollerDefaults.PressScaleX else 1f,
        animationSpec = pressAnimSpec,
        label = "fastScrollerBgScaleX",
    )
    val bgScaleY by animateFloatAsState(
        targetValue = if (isDragging) FastScrollerDefaults.PressScaleY else 1f,
        animationSpec = pressAnimSpec,
        label = "fastScrollerBgScaleY",
    )
    val pressShiftDir = if (layoutDirection == LayoutDirection.Rtl) 1f else -1f
    val shiftX by animateDpAsState(
        targetValue = if (isDragging) FastScrollerDefaults.PressTranslationX * pressShiftDir else 0.dp,
        animationSpec = tween(
            durationMillis = FastScrollerDefaults.PressAnimDurationMs,
            easing = FastScrollerDefaults.PressEasing,
        ),
        label = "fastScrollerShiftX",
    )

    val bubbleShadowRenderer = remember {
        if (Build.VERSION.SDK_INT >= 34) {
            runCatching { CouiShadowRenderer() }.getOrNull()
        } else {
            null
        }
    }
    val bubbleShadowStyle = remember(dark) {
        if (dark) {
            CouiShadowDefaults.menu(true).copy(elevation = 16.dp)
        } else {
            CouiShadowDefaults.menu(false).copy(elevation = 72.dp)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .fillMaxHeight()
                .padding(trackPadding)
                .onSizeChanged { trackHeightPx = it.height.toFloat() },
        ) {
            if (bubbleAlpha > 0.001f && bubbleText.isNotBlank()) {
                val maxBubbleOffset = (trackHeightPx - bubbleHeightPx).coerceAtLeast(0f)
                val bubbleOffsetY = (currentThumbOffsetY + (thumbHeightPx - bubbleHeightPx) / 2f)
                    .coerceIn(0f, maxBubbleOffset)
                    .roundToInt()
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = FastScrollerDefaults.ThumbTouchWidth + FastScrollerDefaults.BubbleHorizontalGap)
                        .offset { IntOffset(0, bubbleOffsetY) }
                        .height(FastScrollerDefaults.BubbleHeight)
                        .drawBehind {
                            if (Build.VERSION.SDK_INT >= 34 &&
                                bubbleShadowRenderer != null &&
                                bubbleAlpha > 0.001f &&
                                size.width > 0f &&
                                size.height > 0f
                            ) {
                                drawIntoCanvas { canvas ->
                                    bubbleShadowRenderer.draw(
                                        canvas = canvas.nativeCanvas,
                                        slot = 0,
                                        width = size.width,
                                        height = size.height,
                                        sx = 1f,
                                        sy = 1f,
                                        windowX = 0f,
                                        windowY = 0f,
                                        alpha = bubbleAlpha,
                                        color = bubbleShadowStyle.color.toArgb(),
                                        elevation = bubbleShadowStyle.elevation.roundToPx().toFloat(),
                                        lightY = bubbleShadowStyle.lightY.roundToPx().toFloat(),
                                        lightZ = bubbleShadowStyle.lightZ.roundToPx().toFloat(),
                                        lightRadius = bubbleShadowStyle.lightRadius.roundToPx().toFloat(),
                                        outline = CouiShadowOutline.SmoothCapsule,
                                        radius = size.height * 0.5f,
                                        clipping = true,
                                    )
                                }
                            }
                        }
                        .background(
                            color = colors.bubbleColor.copy(alpha = colors.bubbleColor.alpha * bubbleAlpha),
                            shape = CouiCapsuleShape,
                        )
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = bubbleText,
                        kind = CouiTextKind.ItemValue,
                        color = colors.bubbleTextColor.copy(alpha = colors.bubbleTextColor.alpha * bubbleAlpha),
                        maxLines = 1,
                    )
                }
            }

            if (thumbAlpha > 0f || isDragging) {
                FastScrollerThumb(
                    alpha = thumbAlpha,
                    bgScaleX = bgScaleX,
                    bgScaleY = bgScaleY,
                    shiftX = shiftX,
                    dark = dark,
                    colors = colors,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset { IntOffset(0, currentThumbOffsetY.roundToInt()) }
                        .size(
                            width = FastScrollerDefaults.ThumbTouchWidth,
                            height = FastScrollerDefaults.ThumbTouchHeight,
                        )
                        .pointerInput(state, maxThumbTravelPx, minTrackHeightPx, trackHeightPx, trackTopPx, hapticFeedbackEnabled) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                if (thumbAlpha <= 0f || maxThumbTravelPx <= 0f) return@awaitEachGesture

                                val downInfo = state.layoutInfo
                                val downVisible = downInfo.visibleItemsInfo
                                if (downInfo.totalItemsCount <= 0 || downVisible.isEmpty()) return@awaitEachGesture

                                down.consume()
                                // Lock scroll metrics at touch down so slow drags stay 100% monotonic.
                                val itemSize = if (stableItemSizePx > 0f) {
                                    stableItemSizePx
                                } else {
                                    medianItemSizePx(downVisible.map { it.size }, 1f)
                                }
                                stableItemSizePx = itemSize
                                val spacing = downInfo.mainAxisItemSpacing.toFloat().coerceAtLeast(0f)
                                val stride = (itemSize + spacing).coerceAtLeast(1f)
                                val viewportH = (downInfo.viewportEndOffset - downInfo.viewportStartOffset).toFloat()
                                val totalH = downInfo.totalItemsCount * stride - spacing +
                                    downInfo.beforeContentPadding + downInfo.afterContentPadding
                                val locked = LockedDragMetrics(
                                    totalItems = downInfo.totalItemsCount,
                                    stridePx = stride,
                                    spacingPx = spacing,
                                    viewportHeightPx = viewportH,
                                    beforePaddingPx = downInfo.beforeContentPadding,
                                    afterPaddingPx = downInfo.afterContentPadding,
                                    maxScrollPx = max(0f, totalH - viewportH),
                                )

                                isDragging = true
                                isThumbVisible = true
                                dragThumbOffsetY = scrollThumbOffsetY
                                lastHapticY = dragThumbOffsetY
                                val startThumbIndex = findItemIndexAtViewportY(
                                    visibleItems = downVisible.map {
                                        FastScrollVisibleItem(it.index, it.offset, it.size)
                                    },
                                    viewportStartOffset = downInfo.viewportStartOffset,
                                    pointerYInContainerPx = trackTopPx + dragThumbOffsetY + thumbHeightPx * 0.5f,
                                    fallbackIndex = state.firstVisibleItemIndex,
                                )
                                latestBubbleProvider?.invoke(startThumbIndex)
                                    ?.takeIf { it.isNotBlank() }
                                    ?.let { bubbleText = it }
                                latestOnDragStart()

                                scope.launch { state.stopScroll() }

                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: break
                                        if (!change.pressed) {
                                            change.consume()
                                            break
                                        }

                                        val deltaY = change.positionChange().y
                                        if (deltaY != 0f) {
                                            change.consume()
                                            val newY = (dragThumbOffsetY + deltaY)
                                                .coerceIn(0f, maxThumbTravelPx)
                                            dragThumbOffsetY = newY

                                            val fraction = (newY / maxThumbTravelPx).coerceIn(0f, 1f)
                                            val target = computeFastScrollTarget(
                                                fraction = fraction,
                                                totalItems = locked.totalItems,
                                                avgItemSizePx = (locked.stridePx - locked.spacingPx).coerceAtLeast(1f),
                                                spacingPx = locked.spacingPx,
                                                viewportHeightPx = locked.viewportHeightPx,
                                                beforePaddingPx = locked.beforePaddingPx,
                                                afterPaddingPx = locked.afterPaddingPx,
                                            )
                                            state.requestScrollToItem(target.index, target.scrollOffsetPx)

                                            val curInfo = state.layoutInfo
                                            val curVisible = curInfo.visibleItemsInfo.map {
                                                FastScrollVisibleItem(it.index, it.offset, it.size)
                                            }
                                            val pointerYInList = trackTopPx + newY + thumbHeightPx * 0.5f
                                            val idxUnderThumb = findItemIndexAtViewportY(
                                                visibleItems = curVisible,
                                                viewportStartOffset = curInfo.viewportStartOffset,
                                                pointerYInContainerPx = pointerYInList,
                                                fallbackIndex = target.index,
                                            )
                                            latestBubbleProvider?.invoke(idxUnderThumb)
                                                ?.takeIf { it.isNotBlank() }
                                                ?.let { bubbleText = it }

                                            if (hapticFeedbackEnabled) {
                                                val isTallTrack = trackHeightPx > minTrackHeightPx * 12f
                                                val stepPx = if (isTallTrack) {
                                                    minTrackHeightPx / 3f
                                                } else {
                                                    minTrackHeightPx / 6f
                                                }
                                                val minIntervalMs = if (isTallTrack) 60L else 30L
                                                val now = System.currentTimeMillis()
                                                if (abs(newY - lastHapticY) > stepPx &&
                                                    now - lastHapticTimeMs > minIntervalMs
                                                ) {
                                                    lastHapticTimeMs = now
                                                    lastHapticY = newY
                                                    view.performHapticFeedback(
                                                        HapticFeedbackConstants.CLOCK_TICK,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } finally {
                                    isDragging = false
                                    latestOnDragEnd()
                                }
                            }
                        },
                )
            }
        }
    }
}

@Composable
private fun FastScrollerThumb(
    alpha: Float,
    bgScaleX: Float,
    bgScaleY: Float,
    shiftX: Dp,
    dark: Boolean,
    colors: FastScrollerColors,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val shiftXPx = with(density) { shiftX.toPx() }
    val thumbShadowRenderer = remember {
        if (Build.VERSION.SDK_INT >= 34) {
            runCatching { CouiShadowRenderer() }.getOrNull()
        } else {
            null
        }
    }
    val shadowStyle = remember(dark) {
        if (dark) {
            CouiShadowDefaults.menu(true).copy(elevation = 16.dp)
        } else {
            CouiShadowDefaults.menu(false).copy(elevation = 72.dp)
        }
    }

    Box(
        modifier = modifier.padding(start = FastScrollerDefaults.ThumbStartPadding),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (alpha <= 0.001f) return@Canvas
            val cx = size.width * 0.5f + shiftXPx
            val cy = size.height * 0.5f
            val pillW = FastScrollerDefaults.ThumbPillWidth.toPx()
            val pillH = FastScrollerDefaults.ThumbPillHeight.toPx()
            val scaledW = pillW * bgScaleX
            val scaledH = pillH * bgScaleY
            val pillLeft = cx - scaledW * 0.5f
            val pillTop = cy - scaledH * 0.5f

            if (Build.VERSION.SDK_INT >= 34 && thumbShadowRenderer != null) {
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.save()
                    canvas.nativeCanvas.translate(pillLeft, pillTop)
                    thumbShadowRenderer.draw(
                        canvas = canvas.nativeCanvas,
                        slot = 0,
                        width = pillW,
                        height = pillH,
                        sx = bgScaleX,
                        sy = bgScaleY,
                        windowX = 0f,
                        windowY = 0f,
                        alpha = alpha,
                        color = shadowStyle.color.toArgb(),
                        elevation = shadowStyle.elevation.roundToPx().toFloat(),
                        lightY = shadowStyle.lightY.roundToPx().toFloat(),
                        lightZ = shadowStyle.lightZ.roundToPx().toFloat(),
                        lightRadius = shadowStyle.lightRadius.roundToPx().toFloat(),
                        outline = CouiShadowOutline.SmoothCapsule,
                        radius = pillW * 0.5f,
                        clipping = true,
                    )
                    canvas.nativeCanvas.restore()
                }
            }

            val pillOutline = CouiCapsuleShape.createOutline(
                size = Size(scaledW, scaledH),
                layoutDirection = layoutDirection,
                density = this,
            )
            translate(left = pillLeft, top = pillTop) {
                drawOutline(
                    outline = pillOutline,
                    color = colors.thumbColor.copy(alpha = colors.thumbColor.alpha * alpha),
                )
            }

            val arrowColor = colors.arrowColor.copy(alpha = colors.arrowColor.alpha * alpha)
            val triW = 6.dp.toPx()
            val triH = 3.8.dp.toPx()
            val gap = 3.6.dp.toPx()
            val cornerStroke = Stroke(
                width = 0.8.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            )

            val upBottom = cy - gap / 2f
            val upTop = upBottom - triH
            val upPath = Path().apply {
                moveTo(cx, upTop)
                lineTo(cx + triW / 2f, upBottom)
                lineTo(cx - triW / 2f, upBottom)
                close()
            }
            drawPath(upPath, color = arrowColor, style = Fill)
            drawPath(upPath, color = arrowColor, style = cornerStroke)

            val downTop = cy + gap / 2f
            val downBottom = downTop + triH
            val downPath = Path().apply {
                moveTo(cx, downBottom)
                lineTo(cx + triW / 2f, downTop)
                lineTo(cx - triW / 2f, downTop)
                close()
            }
            drawPath(downPath, color = arrowColor, style = Fill)
            drawPath(downPath, color = arrowColor, style = cornerStroke)
        }
    }
}
