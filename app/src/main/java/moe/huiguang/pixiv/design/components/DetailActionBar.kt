/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.design.components

import android.graphics.BlendMode
import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.effect.CouiFloatingMaterial
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.CouiFloatingShadow
import com.itos.coui.effect.CouiFloatingSurface
import com.itos.coui.effect.LocalCouiContourGlowEnabled
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.effect.couiFabFeedback
import com.itos.coui.effect.couiFloatingPair
import com.itos.coui.effect.couiNavigationFeedback
import com.itos.coui.effect.rememberCouiSpotlight
import com.itos.coui.floatingactionbutton.CouiFabColor
import com.itos.coui.floatingactionbutton.CouiFabDefaults
import com.itos.coui.motion.CouiPressMotion
import com.itos.coui.motion.CouiTouchMotion
import com.itos.coui.motion.couiPressMotion
import com.itos.coui.motion.couiTouchMotion
import com.itos.coui.motion.rememberCouiPressMotion
import com.itos.coui.motion.rememberCouiTouchMotion
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.design.icons.LucideThin
import kotlin.math.roundToInt

/**
 * Trigger-mode action item inside [DetailActionBar].
 *
 * Unlike tab-based `CouiNavigationItem`, items here are stateless or
 * toggle-triggered actions without a persistent "selected tab" highlight.
 */
data class DetailActionItem(
    val label: String,
    val icon: ImageVector? = null,
    @param:DrawableRes val iconRes: Int = 0,
    val iconTint: Color? = null,
    val haptic: HapticFeedbackType = HapticFeedbackType.TextHandleMove,
    val onLongClick: (() -> Unit)? = null,
    val onClick: () -> Unit,
) {
    init {
        require(icon != null || iconRes != 0) { "DetailActionItem requires icon or iconRes" }
    }
}

/**
 * Floating COUI action navigation bar for Artwork and Novel detail screens.
 *
 * Assembled directly with `CouiFloatingRenderer.pair()` + `couiFloatingPair` so the
 * continuous action capsule (3 icon+label triggers) and the independent blue
 * circular primary button share COUI's full 凝光 pipeline and metaball
 * emergence/collapse transition when [primaryVisible] toggles.
 */
@RequiresApi(34)
@Composable
fun DetailActionBar(
    backdrop: CouiBackdrop,
    items: List<DetailActionItem>,
    primaryDescription: String,
    onPrimaryClick: () -> Unit,
    modifier: Modifier = Modifier,
    primaryVisible: Boolean = true,
    @DrawableRes primaryIconRes: Int = 0,
    primaryIcon: ImageVector? = null,
    primaryOnLeft: Boolean = false,
    dark: Boolean = CouiTheme.isDark,
    lightColor: Color = Color.White,
    themeTint: Color = CouiTheme.materialTintFor(dark),
) {
    require(items.isNotEmpty())
    require(primaryIcon != null || primaryIconRes != 0) { "DetailActionBar primary requires icon or iconRes" }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val currentItems by rememberUpdatedState(items)
    val itemForeground = (if (dark) Color.White else Color.Black).copy(alpha = 230f / 255f)
    val maxMenuWidth = 24.dp + 80.dp * items.size + 8.dp * (items.size - 1)

    PairedActionBarShell(
        backdrop = backdrop,
        maxMenuWidth = maxMenuWidth,
        primaryVisible = primaryVisible,
        primaryDescription = primaryDescription,
        onPrimaryClick = onPrimaryClick,
        primaryIconRes = primaryIconRes,
        primaryIcon = primaryIcon,
        primaryOnLeft = primaryOnLeft,
        dark = dark,
        lightColor = lightColor,
        themeTint = themeTint,
        modifier = modifier,
    ) {
        val itemBounds = remember(items.size) { mutableMapOf<Int, Rect>() }
        val interactionSources = remember(items.size) { List(items.size) { MutableInteractionSource() } }
        var menuCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

        Row(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { menuCoordinates = it }
                .pointerInput(items.size) {
                    var active: PointerId? = null
                    var downItem: Int? = null
                    var downOrigin = Offset.Zero
                    var dragged = false
                    var longPressed = false
                    var longPressJob: Job? = null
                    var activePress: Pair<Int, PressInteraction.Press>? = null

                    fun hit(position: Offset): Int? =
                        itemBounds.entries.firstOrNull { it.value.contains(position) }?.key

                    fun cancelLongPress() {
                        longPressJob?.cancel()
                        longPressJob = null
                    }

                    fun clearPress(commit: Boolean) {
                        val pair = activePress ?: return
                        activePress = null
                        val src = interactionSources.getOrNull(pair.first) ?: return
                        scope.launch {
                            src.emit(
                                if (commit) PressInteraction.Release(pair.second)
                                else PressInteraction.Cancel(pair.second),
                            )
                        }
                    }

                    try {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                if (event.isTouchCancelled()) {
                                    cancelLongPress()
                                    clearPress(commit = false)
                                    active = null
                                    downItem = null
                                    dragged = false
                                    longPressed = false
                                    continue
                                }
                                val tracked = event.changes.firstOrNull { it.id == active }
                                val pointer = tracked?.takeIf { it.pressed }
                                    ?: event.changes.firstOrNull { it.pressed }
                                    ?: tracked ?: continue

                                if (active == null) {
                                    active = pointer.id
                                    downOrigin = pointer.position
                                    dragged = false
                                    longPressed = false
                                    cancelLongPress()
                                    downItem = hit(pointer.position)
                                    downItem?.let { idx ->
                                        val pressEvent = PressInteraction.Press(pointer.position)
                                        activePress = idx to pressEvent
                                        interactionSources.getOrNull(idx)?.let { src ->
                                            scope.launch { src.emit(pressEvent) }
                                        }
                                        val hasLongClick = currentItems.getOrNull(idx)?.onLongClick != null
                                        if (hasLongClick) {
                                            longPressJob = scope.launch {
                                                delay(viewConfiguration.longPressTimeoutMillis)
                                                if (active == pointer.id && !dragged && downItem == idx) {
                                                    longPressed = true
                                                    clearPress(commit = false)
                                                    currentItems.getOrNull(idx)?.onLongClick?.let { onLong ->
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        onLong()
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } else if (pointer.pressed) {
                                    if (!dragged &&
                                        (pointer.position - downOrigin).getDistance() > viewConfiguration.touchSlop
                                    ) {
                                        dragged = true
                                        cancelLongPress()
                                        clearPress(commit = false)
                                    }
                                }

                                if ((dragged || longPressed) && pointer.pressed) {
                                    // Keep drag inside the floating bar for liquid follow/rebound
                                    // without scrolling the underlying detail content.
                                    event.changes.forEach { if (it.pressed) it.consume() }
                                }

                                if (!pointer.pressed) {
                                    cancelLongPress()
                                    val targetIdx = downItem
                                    val upItem = hit(pointer.position)
                                    val shouldTrigger = !dragged && !longPressed && targetIdx != null && upItem == targetIdx
                                    clearPress(commit = shouldTrigger)
                                    if (shouldTrigger) {
                                        currentItems.getOrNull(targetIdx)?.let { triggered ->
                                            haptics.performHapticFeedback(triggered.haptic)
                                            triggered.onClick()
                                        }
                                    }
                                    active = null
                                    downItem = null
                                    dragged = false
                                    longPressed = false
                                }
                            }
                        }
                    } finally {
                        cancelLongPress()
                        clearPress(commit = false)
                    }
                }
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                val interactionSource = interactionSources[index]
                val tint = item.iconTint ?: itemForeground
                Box(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .onGloballyPositioned { node ->
                            menuCoordinates?.let { itemBounds[index] = it.localBoundingBoxOf(node, false) }
                        }
                        .semantics(mergeDescendants = true) {
                            role = Role.Button
                            contentDescription = item.label
                            onClick {
                                currentItems.getOrNull(index)?.let { triggered ->
                                    haptics.performHapticFeedback(triggered.haptic)
                                    triggered.onClick()
                                }
                                true
                            }
                        }
                        .onKeyEvent {
                            if (it.type == KeyEventType.KeyUp &&
                                (it.key == Key.Enter || it.key == Key.Spacebar)
                            ) {
                                currentItems.getOrNull(index)?.let { triggered ->
                                    haptics.performHapticFeedback(triggered.haptic)
                                    triggered.onClick()
                                }
                                true
                            } else {
                                false
                            }
                        }
                        .focusable(interactionSource = interactionSource),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .couiNavigationFeedback(dark, interactionSource)
                            .padding(top = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Top,
                    ) {
                        if (item.icon != null) {
                            Image(
                                imageVector = item.icon,
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(tint),
                                modifier = Modifier.size(24.dp),
                            )
                        } else {
                            Image(
                                painter = painterResource(item.iconRes),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(tint),
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        BasicText(
                            text = item.label,
                            style = TextStyle(
                                color = itemForeground,
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Floating COUI category-tab bar with an emerging/collapsing scroll-to-top blue button.
 *
 * Uses the same [PairedActionBarShell] metaball stickiness & centering motion as
 * [DetailActionBar], while preserving COUI `NavigationBar`'s horizontal slide-across-tabs
 * selection gesture and adding double-tap scroll-to-top on category icons.
 */
@RequiresApi(34)
@Composable
fun TabActionBar(
    backdrop: CouiBackdrop,
    items: List<CouiNavigationItem>,
    selectedIndex: Int,
    onSelection: (Int) -> Unit,
    onDoubleTap: (Int) -> Unit,
    primaryVisible: Boolean,
    primaryDescription: String,
    onPrimaryClick: () -> Unit,
    modifier: Modifier = Modifier,
    primaryIcon: ImageVector = LucideThin.ArrowUpToLine,
    primaryOnLeft: Boolean = false,
    dark: Boolean = CouiTheme.isDark,
    lightColor: Color = Color.White,
    themeTint: Color = CouiTheme.materialTintFor(dark),
    itemWidth: Dp = 70.dp,
    showSelectionIndicator: Boolean = false,
) {
    require(items.isNotEmpty() && selectedIndex in items.indices)
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val selectedColor = (if (dark) Color.White else Color.Black).copy(alpha = 230f / 255f)
    val unselectedColor = (if (dark) Color.White else Color.Black).copy(alpha = 184f / 255f)
    val maxMenuWidth = 24.dp + itemWidth * items.size + 8.dp * (items.size - 1)

    var previewSelection by remember { mutableIntStateOf(selectedIndex) }
    val currentSelection by rememberUpdatedState(selectedIndex)
    val currentOnSelection by rememberUpdatedState(onSelection)
    val currentOnDoubleTap by rememberUpdatedState(onDoubleTap)
    LaunchedEffect(selectedIndex) { previewSelection = selectedIndex }

    var lastTapAt by remember { mutableLongStateOf(0L) }
    var lastTapTab by remember { mutableIntStateOf(-1) }

    PairedActionBarShell(
        backdrop = backdrop,
        maxMenuWidth = maxMenuWidth,
        primaryVisible = primaryVisible,
        primaryDescription = primaryDescription,
        onPrimaryClick = onPrimaryClick,
        primaryIcon = primaryIcon,
        primaryOnLeft = primaryOnLeft,
        dark = dark,
        lightColor = lightColor,
        themeTint = themeTint,
        modifier = modifier,
    ) {
        val itemBounds = remember(items.size) { mutableMapOf<Int, Rect>() }
        val interactionSources = remember(items.size) { List(items.size) { MutableInteractionSource() } }
        var menuCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

        Row(
            Modifier
                .fillMaxSize()
                .selectableGroup()
                .onGloballyPositioned { menuCoordinates = it }
                .pointerInput(items.size) {
                    var active: PointerId? = null
                    var downItem: Int? = null
                    var pending: Int? = null
                    var downOrigin = Offset.Zero
                    var dragged = false
                    var activePress: Pair<Int, PressInteraction.Press>? = null

                    fun hit(position: Offset): Int? =
                        itemBounds.entries.firstOrNull { it.value.contains(position) }?.key

                    fun setPress(idx: Int?, position: Offset, commitPrevious: Boolean) {
                        val prev = activePress
                        if (prev != null && prev.first == idx) return
                        if (prev != null) {
                            activePress = null
                            interactionSources.getOrNull(prev.first)?.let { src ->
                                scope.launch {
                                    src.emit(
                                        if (commitPrevious) PressInteraction.Release(prev.second)
                                        else PressInteraction.Cancel(prev.second),
                                    )
                                }
                            }
                        }
                        if (idx != null) {
                            val press = PressInteraction.Press(position)
                            activePress = idx to press
                            interactionSources.getOrNull(idx)?.let { src ->
                                scope.launch { src.emit(press) }
                            }
                        }
                    }

                    try {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                if (event.isTouchCancelled()) {
                                    setPress(null, Offset.Zero, commitPrevious = false)
                                    previewSelection = currentSelection
                                    active = null
                                    downItem = null
                                    pending = null
                                    dragged = false
                                    continue
                                }
                                val tracked = event.changes.firstOrNull { it.id == active }
                                val pointer = tracked?.takeIf { it.pressed }
                                    ?: event.changes.firstOrNull { it.pressed }
                                    ?: tracked ?: continue

                                if (active == null) {
                                    active = pointer.id
                                    downOrigin = pointer.position
                                    dragged = false
                                    downItem = hit(pointer.position)
                                    setPress(downItem, pointer.position, commitPrevious = false)
                                } else if (pointer.pressed) {
                                    if (!dragged &&
                                        (pointer.position - downOrigin).getDistance() > viewConfiguration.touchSlop
                                    ) {
                                        dragged = true
                                    }
                                    if (pointer.position != pointer.previousPosition) {
                                        val hovered = hit(pointer.position)
                                        setPress(hovered, pointer.position, commitPrevious = false)
                                        if (hovered != null && previewSelection != hovered) {
                                            previewSelection = hovered
                                            pending = hovered
                                        }
                                    }
                                }

                                event.changes.forEach { it.consume() }

                                if (!pointer.pressed) {
                                    val upItem = hit(pointer.position)
                                    setPress(null, pointer.position, commitPrevious = !dragged)
                                    if (!dragged) {
                                        val tapped = upItem ?: downItem
                                        if (tapped != null) {
                                            val now = SystemClock.uptimeMillis()
                                            if (tapped == currentSelection &&
                                                lastTapTab == tapped &&
                                                now - lastTapAt <= 400L
                                            ) {
                                                lastTapAt = 0L
                                                lastTapTab = -1
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                currentOnDoubleTap(tapped)
                                            } else {
                                                lastTapAt = now
                                                lastTapTab = tapped
                                                if (tapped != currentSelection) {
                                                    previewSelection = tapped
                                                    currentOnSelection(tapped)
                                                }
                                            }
                                        }
                                    } else {
                                        lastTapAt = 0L
                                        lastTapTab = -1
                                        val target = navigationReleaseTarget(
                                            preview = previewSelection,
                                            pending = pending,
                                            down = downItem,
                                            up = upItem,
                                        )
                                        if (target != null) {
                                            previewSelection = target
                                            currentOnSelection(target)
                                        } else {
                                            previewSelection = currentSelection
                                        }
                                    }
                                    active = null
                                    downItem = null
                                    pending = null
                                    dragged = false
                                }
                            }
                        }
                    } finally {
                        setPress(null, Offset.Zero, commitPrevious = false)
                        previewSelection = currentSelection
                    }
                }
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                val isSelected = previewSelection == index
                val itemContentColor = if (isSelected) selectedColor else unselectedColor
                val interactionSource = interactionSources[index]
                Box(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .onGloballyPositioned { node ->
                            menuCoordinates?.let { itemBounds[index] = it.localBoundingBoxOf(node, false) }
                        }
                        .semantics(mergeDescendants = true) {
                            role = Role.Tab
                            selected = isSelected
                            onClick {
                                if (index != currentSelection) currentOnSelection(index)
                                true
                            }
                        }
                        .onKeyEvent {
                            if (it.type == KeyEventType.KeyUp &&
                                (it.key == Key.Enter || it.key == Key.Spacebar)
                            ) {
                                if (index != currentSelection) currentOnSelection(index)
                                true
                            } else {
                                false
                            }
                        }
                        .focusable(interactionSource = interactionSource),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .then(
                                if (showSelectionIndicator && isSelected) {
                                    Modifier.background(
                                        color = if (dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f),
                                        shape = CouiCapsuleShape,
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .couiNavigationFeedback(dark, interactionSource)
                            .padding(top = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Top,
                    ) {
                        Image(
                            imageVector = if (isSelected) item.selectedIcon else item.icon,
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(itemContentColor),
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(Modifier.height(2.dp))
                        BasicText(
                            text = item.title,
                            style = TextStyle(
                                color = itemContentColor,
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@RequiresApi(34)
@Composable
private fun PairedActionBarShell(
    backdrop: CouiBackdrop,
    maxMenuWidth: Dp,
    primaryVisible: Boolean,
    primaryDescription: String,
    onPrimaryClick: () -> Unit,
    @DrawableRes primaryIconRes: Int = 0,
    primaryIcon: ImageVector? = null,
    primaryOnLeft: Boolean = false,
    dark: Boolean = CouiTheme.isDark,
    lightColor: Color = Color.White,
    themeTint: Color = CouiTheme.materialTintFor(dark),
    modifier: Modifier = Modifier,
    menuContent: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val contour = LocalCouiContourGlowEnabled.current
    val renderer = remember { CouiFloatingRenderer.pair() }

    val capsuleMaterial = remember(dark, lightColor, themeTint, density) {
        CouiFloatingMaterial(
            firstColor = if (dark) Color(0x80666666) else Color(0xA3666666),
            firstBlendMode = if (dark) BlendMode.OVERLAY else BlendMode.COLOR_DODGE,
            secondColor = if (dark) Color(0xB3262626) else Color(0x80F0F0F0),
            edgeAlpha = if (dark) 0.8f else 0.25f,
            innerGlowAlpha = if (dark) 0.03f else 0.1f,
            index = 1,
            extension = with(density) { 4.dp.roundToPx() },
            lightColor = lightColor,
            themeTint = themeTint,
        )
    }
    val coloredFab = CouiFabDefaults.containerColor(CouiFabColor.InfraredRemote, dark)
    val materials = remember(capsuleMaterial, coloredFab, dark, density) {
        val extension = with(density) { 4.dp.roundToPx() }
        listOf(capsuleMaterial, CouiFabDefaults.material(coloredFab, dark, extension))
    }

    val shadows = remember(coloredFab, density, lightColor, dark, contour) {
        fun pixelOffset(dp: Float): Float = (dp * density.density).toInt().toFloat()
        fun pixelSize(dp: Float): Float {
            val px = dp * density.density
            return (if (px >= 0f) px + 0.5f else px - 0.5f).toInt().toFloat()
        }
        val projectionColor = when {
            contour -> Color(0x2D000000)
            dark -> Color(0x78000000)
            else -> Color(0x28000000)
        }
        val capsuleShadow = CouiFloatingShadow(
            elevation = pixelSize(if (contour) 24f else 350f),
            color = projectionColor,
            lightY = pixelSize(if (contour) -320f else -160f),
            lightZ = if (contour) 0f else pixelSize(10000f),
            lightRadius = pixelSize(if (contour) 1600f else 2000f),
            causticColor = lightColor.copy(alpha = 0x42 / 255f),
            layout = Rect(0f, 0f, 0f, pixelOffset(4.9f)),
            sdf = pixelOffset(10.4f),
            smoothCorner = true,
        )
        listOf(capsuleShadow, CouiFabDefaults.shadow(coloredFab, density.density, contour))
    }

    val capsuleShape = CouiCapsuleShape
    val circleShape = CouiFabDefaults.circleShape
    val shapes = remember(capsuleShape, circleShape) { listOf(capsuleShape, circleShape) }
    val menuLayer = rememberGraphicsLayer()
    val fabLayer = rememberGraphicsLayer()
    val contentLayers = remember(menuLayer, fabLayer) { listOf(menuLayer, fabLayer) }

    val expansion = remember { Animatable(if (primaryVisible) 1f else 0f) }
    LaunchedEffect(primaryVisible) {
        expansion.animateTo(
            targetValue = if (primaryVisible) 1f else 0f,
            animationSpec = spring(dampingRatio = 0.65f, stiffness = 140f),
        )
    }
    val fabPresent by remember(primaryVisible, expansion) {
        derivedStateOf { primaryVisible || expansion.value > 0.02f }
    }
    val fabInteractive by remember(primaryVisible, expansion) {
        derivedStateOf { primaryVisible && expansion.value > 0.5f }
    }

    val menuMotion = rememberCouiTouchMotion(true)
    val fabMotion = rememberCouiTouchMotion(fabInteractive)
    val menuPress = rememberCouiPressMotion()
    val fabPress = rememberCouiPressMotion()
    LaunchedEffect(fabInteractive) {
        if (!fabInteractive) {
            fabPress.release()
            fabMotion.release(Offset.Zero)
        }
    }

    var pairCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var baseMenuBounds by remember { mutableStateOf(Rect.Zero) }
    val hasMenuBounds by remember { derivedStateOf { baseMenuBounds.width > 0f } }
    val currentPrimaryClick by rememberUpdatedState(onPrimaryClick)

    val fabSizeDp = 56.dp
    val fabGapDp = 12.dp
    val fabSlotWidth = fabSizeDp + fabGapDp
    val fabSizePx = with(density) { fabSizeDp.roundToPx().toFloat() }
    val fabGapPx = with(density) { fabGapDp.roundToPx().toFloat() }
    val fabSlotWidthPx = fabSizePx + fabGapPx
    val shiftSign = if (primaryOnLeft) 1f else -1f
    val bottomMargin = if (WindowInsets.tappableElement.getBottom(density) > 0) 0.dp else 16.dp

    fun computeMenuShiftPx(p: Float): Float = (shiftSign * (fabSlotWidthPx * 0.5f) * p).roundToInt().toFloat()
    fun computeFabLeftPx(shiftedMenu: Rect, p: Float): Float {
        if (shiftedMenu.width <= 0f) return 0f
        val hiddenLeft = if (primaryOnLeft) shiftedMenu.left else shiftedMenu.right - fabSizePx
        val expandedLeft = if (primaryOnLeft) shiftedMenu.left - fabGapPx - fabSizePx else shiftedMenu.right + fabGapPx
        return hiddenLeft + (expandedLeft - hiddenLeft) * p
    }
    fun computeFabScale(p: Float): Float = (0.5f + 0.5f * p).coerceIn(0.5f, 1.08f)

    Box(
        modifier = modifier
            .placeChrome(top = false)
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.tappableElement.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
            )
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + bottomMargin),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            Modifier
                .widthIn(max = maxMenuWidth + fabSlotWidth)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            val menuWidth = (maxWidth - fabSlotWidth).coerceAtLeast(0.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .onGloballyPositioned { pairCoordinates = it }
                    .couiFloatingPair(
                        backdrop = backdrop,
                        renderer = renderer,
                        materials = materials,
                        shadows = shadows,
                        shapes = shapes,
                        contentLayers = contentLayers,
                        contourGlowEnabled = contour,
                    ) {
                        val p = expansion.value
                        val shiftedMenu = baseMenuBounds.translate(Offset(computeMenuShiftPx(p), 0f))
                        val fabLeft = computeFabLeftPx(shiftedMenu, p)
                        val fabBounds = if (shiftedMenu.width > 0f) {
                            Rect(fabLeft, 0f, fabLeft + fabSizePx, fabSizePx)
                        } else {
                            Rect.Zero
                        }
                        val fabScale = computeFabScale(p)
                        val menuSurface = floatingSurface(shiftedMenu, menuMotion, menuPress, cornerWeight = 1f)
                        val baseFabSurface = floatingSurface(
                            bounds = fabBounds,
                            motion = fabMotion,
                            press = fabPress,
                            cornerWeight = 2f,
                        )
                        val fabSurface = if (!fabPresent || fabBounds.width <= 0f) {
                            baseFabSurface.copy(alpha = 0f, visible = false)
                        } else {
                            val sx = baseFabSurface.scaleX * fabScale
                            val sy = baseFabSurface.scaleY * fabScale
                            val fabDraw = drawingBounds(baseFabSurface.bounds, sx, sy)
                            val menuDraw = drawingBounds(menuSurface.bounds, menuSurface.scaleX, menuSurface.scaleY)
                            val overlap = fabOverlapRatio(fabDraw, menuDraw)
                            val alpha = fabOverlapAlpha(overlap)
                            baseFabSurface.copy(
                                scaleX = sx,
                                scaleY = sy,
                                alpha = alpha,
                                visible = alpha > 0.005f,
                            )
                        }
                        listOf(menuSurface, fabSurface)
                    },
                contentAlignment = Alignment.Center,
            ) {
                ActionFloatingNode(
                    width = menuWidth,
                    motion = menuMotion,
                    press = menuPress,
                    dark = dark,
                    shape = capsuleShape,
                    lightColor = lightColor,
                    contentLayer = menuLayer,
                    coloredFab = false,
                    interactive = true,
                    present = true,
                    extraTranslationX = { computeMenuShiftPx(expansion.value) },
                    onBounds = { node ->
                        pairCoordinates?.let { coords ->
                            val raw = coords.localBoundingBoxOf(node, false)
                            baseMenuBounds = Rect(
                                left = raw.left,
                                top = raw.top,
                                right = raw.left + raw.width.roundToInt().toFloat(),
                                bottom = raw.top + raw.height.roundToInt().toFloat(),
                            )
                        }
                    },
                    content = menuContent,
                )

                if (fabPresent && hasMenuBounds) {
                    Box(Modifier.align(AbsoluteAlignment.CenterLeft)) {
                        ActionFloatingNode(
                            width = fabSizeDp,
                            motion = fabMotion,
                            press = fabPress,
                            dark = dark,
                            shape = circleShape,
                            lightColor = lightColor,
                            contentLayer = fabLayer,
                            coloredFab = true,
                            interactive = fabInteractive,
                            present = true,
                            extraTranslationX = {
                                val p = expansion.value
                                val shiftedMenu = baseMenuBounds.translate(Offset(computeMenuShiftPx(p), 0f))
                                computeFabLeftPx(shiftedMenu, p)
                            },
                            extraScale = { computeFabScale(expansion.value) },
                            onBounds = {},
                        ) {
                            val fabInteraction = remember { MutableInteractionSource() }
                            val interactiveModifier = if (fabInteractive) {
                                Modifier
                                    .couiFabFeedback(dark, fabInteraction)
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = primaryDescription
                                        onClick {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            currentPrimaryClick()
                                            true
                                        }
                                    }
                                    .onKeyEvent {
                                        if (it.type == KeyEventType.KeyUp &&
                                            (it.key == Key.Enter || it.key == Key.Spacebar)
                                        ) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            currentPrimaryClick()
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                    .focusable(interactionSource = fabInteraction)
                                    .pointerInput(Unit) {
                                        var active: PointerId? = null
                                        var downOrigin = Offset.Zero
                                        var dragged = false
                                        var activePress: PressInteraction.Press? = null

                                        fun clearPress(commit: Boolean) {
                                            val p = activePress ?: return
                                            activePress = null
                                            scope.launch {
                                                fabInteraction.emit(
                                                    if (commit) PressInteraction.Release(p)
                                                    else PressInteraction.Cancel(p),
                                                )
                                            }
                                        }

                                        try {
                                            awaitPointerEventScope {
                                                while (true) {
                                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                                    if (event.isTouchCancelled()) {
                                                        clearPress(commit = false)
                                                        active = null
                                                        dragged = false
                                                        continue
                                                    }
                                                    val tracked = event.changes.firstOrNull { it.id == active }
                                                    val pointer = tracked?.takeIf { it.pressed }
                                                        ?: event.changes.firstOrNull { it.pressed }
                                                        ?: tracked ?: continue

                                                    if (active == null) {
                                                        active = pointer.id
                                                        downOrigin = pointer.position
                                                        dragged = false
                                                        val p = PressInteraction.Press(pointer.position)
                                                        activePress = p
                                                        scope.launch { fabInteraction.emit(p) }
                                                    } else if (pointer.pressed) {
                                                        if (!dragged &&
                                                            (pointer.position - downOrigin).getDistance() > viewConfiguration.touchSlop
                                                        ) {
                                                            dragged = true
                                                            clearPress(commit = false)
                                                        }
                                                    }

                                                    if (dragged && pointer.pressed) {
                                                        event.changes.forEach { if (it.pressed) it.consume() }
                                                    }

                                                    if (!pointer.pressed) {
                                                        val inside = pointer.position.x in 0f..size.width.toFloat() &&
                                                            pointer.position.y in 0f..size.height.toFloat()
                                                        val trigger = !dragged && inside
                                                        clearPress(commit = trigger)
                                                        if (trigger) {
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            currentPrimaryClick()
                                                        }
                                                        active = null
                                                        dragged = false
                                                    }
                                                }
                                            }
                                        } finally {
                                            clearPress(commit = false)
                                        }
                                    }
                            } else {
                                Modifier.clearAndSetSemantics {}
                            }
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .then(interactiveModifier),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (primaryIcon != null) {
                                    Image(
                                        imageVector = primaryIcon,
                                        contentDescription = if (fabInteractive) primaryDescription else null,
                                        colorFilter = ColorFilter.tint(Color.White),
                                        modifier = Modifier.size(24.dp),
                                    )
                                } else if (primaryIconRes != 0) {
                                    Image(
                                        painter = painterResource(primaryIconRes),
                                        contentDescription = if (fabInteractive) primaryDescription else null,
                                        colorFilter = ColorFilter.tint(Color.White),
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionFloatingNode(
    width: Dp,
    motion: CouiTouchMotion,
    press: CouiPressMotion,
    dark: Boolean,
    shape: Shape,
    lightColor: Color,
    contentLayer: GraphicsLayer,
    coloredFab: Boolean,
    interactive: Boolean,
    present: Boolean = true,
    extraTranslationX: () -> Float = { 0f },
    extraScale: () -> Float = { 1f },
    onBounds: (LayoutCoordinates) -> Unit,
    content: @Composable () -> Unit,
) {
    val (spotlightInput, drawSpotlight) = rememberCouiSpotlight(
        interactive = interactive,
        preset = if (coloredFab) SpotlightPreset.OpaqueSmall1 else SpotlightPreset.OpaqueSmall2,
        dark = dark,
        color = if (coloredFab) Color.White else lightColor,
    )
    Box(
        Modifier
            .width(width)
            .height(56.dp)
            .onGloballyPositioned(onBounds),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val scaleMult = extraScale()
                    translationX = motion.translationX.value + extraTranslationX()
                    translationY = motion.translationY.value
                    scaleX = (motion.scaleX.value + press.scale.value - 1f) * scaleMult
                    scaleY = (motion.scaleY.value + press.scale.value - 1f) * scaleMult
                }
                .motionBar(top = false, role = BarRole.Capsule) { present }
                .then(
                    if (interactive) {
                        Modifier
                            .couiTouchMotion(motion, true)
                            .couiPressMotion(press)
                            .then(spotlightInput)
                    } else {
                        Modifier
                    },
                )
                .drawWithContent {
                    if (present) {
                        contentLayer.record { this@drawWithContent.drawContent() }
                    }
                }
                .clip(shape)
                .drawBehind { drawSpotlight?.invoke(this) },
        ) {
            content()
        }
    }
}

private fun floatingSurface(
    bounds: Rect,
    motion: CouiTouchMotion,
    press: CouiPressMotion,
    cornerWeight: Float,
): CouiFloatingSurface = CouiFloatingSurface(
    bounds = bounds.translate(Offset(motion.translationX.value, motion.translationY.value)),
    scaleX = motion.scaleX.value + press.scale.value - 1f,
    scaleY = motion.scaleY.value + press.scale.value - 1f,
    cornerWeight = cornerWeight,
)

private fun drawingBounds(bounds: Rect, scaleX: Float, scaleY: Float): Rect = Rect(
    bounds.center.x - bounds.width * scaleX * 0.5f,
    bounds.center.y - bounds.height * scaleY * 0.5f,
    bounds.center.x + bounds.width * scaleX * 0.5f,
    bounds.center.y + bounds.height * scaleY * 0.5f,
)

private fun fabOverlapRatio(fab: Rect, menu: Rect): Float {
    val area = fab.width * fab.height
    if (area <= 0f) return 0f
    val intersection = fab.intersect(menu)
    return (intersection.width.coerceAtLeast(0f) * intersection.height.coerceAtLeast(0f) / area).coerceIn(0f, 1f)
}

private fun fabOverlapAlpha(ratio: Float): Float =
    if (ratio > 0.5f) (1f - (ratio - 0.5f) / 0.5f).coerceIn(0f, 1f) else 1f

private fun navigationReleaseTarget(
    preview: Int,
    pending: Int?,
    down: Int?,
    up: Int?,
): Int? {
    if (up != null && up != down && up != preview) return up
    if (pending != null && pending == preview) return pending
    if (up != null && up == down && up != preview) return up
    return null
}

private fun PointerEvent.isTouchCancelled(): Boolean =
    changes.any { it.previousPressed } && changes.all {
        !it.pressed && (!it.previousPressed ||
            (it.isConsumed && it.uptimeMillis == it.previousUptimeMillis &&
                it.position == it.previousPosition))
    }
