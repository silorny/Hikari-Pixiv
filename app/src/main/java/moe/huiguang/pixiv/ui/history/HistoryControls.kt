/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.history

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.CouiFloatingSurface
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.effect.couiFabFeedback
import com.itos.coui.effect.couiFloatingSurface
import com.itos.coui.effect.couiFloatingSurfaces
import com.itos.coui.effect.couiNavigationFeedback
import com.itos.coui.effect.couiToolbarFeedback
import com.itos.coui.effect.rememberCouiSpotlight
import com.itos.coui.floatingactionbutton.CouiFabColor
import com.itos.coui.floatingactionbutton.CouiFabDefaults
import com.itos.coui.floatingtoolbar.CouiFloatingToolbarDefaults
import com.itos.coui.icons.CouiIcons
import com.itos.coui.motion.CouiPressMotion
import com.itos.coui.motion.CouiTouchMotion
import com.itos.coui.motion.couiPressMotion
import com.itos.coui.motion.couiTouchMotion
import com.itos.coui.motion.rememberCouiPressMotion
import com.itos.coui.motion.rememberCouiScaleVisibility
import com.itos.coui.motion.rememberCouiTouchMotion
import com.itos.coui.navigation.CouiNavigationBarDefaults
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.theme.CouiTheme
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.icons.LucideThin
import kotlin.math.PI
import kotlin.math.roundToInt

internal enum class HistoryPanel { FILTER, SEARCH }

internal data class HistoryFilterOption(
    val bit: Int,
    val labelRes: Int,
    val icon: ImageVector,
)

@Composable
private fun defaultPixivHistoryFilters(): List<HistoryFilterOption> = HistoryCategory.entries.map { category ->
    val (label, icon) = when (category) {
        HistoryCategory.ILLUST -> R.string.filter_illust to CouiIcons.Outlined.Photo
        HistoryCategory.MANGA -> R.string.filter_manga to CouiIcons.Outlined.Album
        HistoryCategory.NOVEL -> R.string.filter_novel to CouiIcons.Filled.BookOpen
        HistoryCategory.AUTHOR -> R.string.work_type_author to CouiIcons.Filled.UserCircle
        HistoryCategory.TAG -> R.string.search_mode_tag to LucideThin.Hash
        HistoryCategory.FEATURE -> R.string.pixivision_title to CouiIcons.Outlined.LayoutSpliced
    }
    HistoryFilterOption(bit = category.bit, labelRes = label, icon = icon)
}

private fun Float.smoothRange(start: Float, end: Float): Float {
    val t = ((this - start) / (end - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

// COUI's internal accessory expansion uses a 0.55 s response and 0.35 bounce.
// Only animate geometry here; COUI still handles the material, fusion and touch response.
@Composable
internal fun rememberPanelLift(open: Boolean): State<Float> = animateFloatAsState(
    targetValue = if (open) 1f else 0f,
    animationSpec = spring(dampingRatio = 0.65f, stiffness = ((2 * PI / 0.55) * (2 * PI / 0.55)).toFloat()),
    visibilityThreshold = 0.001f,
    label = "History filter lift",
)

internal fun computeHistoryFilterToolbarWidth(
    optionCount: Int,
    maxAvailableWidth: Dp,
): Dp {
    val count = optionCount.coerceAtLeast(1)
    val horizontalPadding = 12.dp // Row padding(horizontal = 6.dp)
    val itemWidth = 44.dp
    val itemSpacing = 4.dp // Arrangement.spacedBy(4.dp)
    val idealWidth = horizontalPadding + itemWidth * count + itemSpacing * (count - 1)
    return minOf(idealWidth, maxAvailableWidth.coerceAtLeast(0.dp))
}

@Composable
internal fun HistoryControls(
    backdrop: CouiBackdrop,
    panel: HistoryPanel?,
    filterLift: State<Float>,
    onPanel: (HistoryPanel) -> Unit,
    mask: Int,
    onMask: (Int) -> Unit,
    search: TextFieldState,
    showTop: Boolean,
    onTop: () -> Unit,
    onRefresh: () -> Unit,
    leftHanded: Boolean,
    dark: Boolean,
    modifier: Modifier = Modifier,
    filterOptions: List<HistoryFilterOption> = defaultPixivHistoryFilters(),
    searchHintRes: Int = R.string.history_search_hint,
) {
    val density = LocalDensity.current
    val navRenderer = remember { CouiFloatingRenderer() }
    val refreshRenderer = remember { CouiFloatingRenderer.standalone() }
    val searchOpen = panel == HistoryPanel.SEARCH
    val filterOpen = panel == HistoryPanel.FILTER
    val searchProgress by animateFloatAsState(
        targetValue = if (searchOpen) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.95f, stiffness = 245f),
        visibilityThreshold = 0.001f,
        label = "History search morph",
    )
    val clampedSearch = searchProgress.coerceIn(0f, 1f)
    // One interruptible handoff. The toolbar clears the text baseline before the field resolves.
    val accessoryAlpha = 1f - clampedSearch.smoothRange(0.04f, 0.58f)
    val actionAlpha = 1f - clampedSearch.smoothRange(0.02f, 0.36f)
    val fieldAlpha = clampedSearch.smoothRange(0.36f, 0.76f)
    val nav = rememberHistoryNode(!searchOpen)
    val topMotion = rememberCouiScaleVisibility(showTop && !searchOpen)
    val shortcut = rememberHistoryNode(topMotion.isPresent && showTop && !searchOpen)
    val filterInteractive = filterOpen && filterLift.value >= 0.92f
    val filterNode = rememberHistoryNode(filterInteractive)
    val refreshNode = rememberHistoryNode(filterInteractive && !searchOpen)
    val toolbar = CouiFloatingToolbarDefaults.style(dark)
    val bar = CouiNavigationBarDefaults.material(dark)
    val top = CouiNavigationBarDefaults.coloredActionStyle(
        CouiFabDefaults.containerColor(CouiFabColor.InfraredRemote, dark), dark,
    )
    val refreshExtension = with(density) { 4.dp.roundToPx() }
    val refreshMaterial = remember(top.material, refreshExtension) {
        top.material.copy(extension = refreshExtension)
    }
    val normal = if (dark) Color.White else Color.Black
    val blue = CouiTheme.colorSchemeFor(dark).accent

    // The host consumes IME insets. Only the remaining system bar inset applies here.
    val safeBars = WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    BoxWithConstraints(
        modifier
            .windowInsetsPadding(safeBars.union(WindowInsets(bottom = 20.dp)))
            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
            .widthIn(max = 372.dp)
            .fillMaxWidth()
            .height(124.dp),
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val size = with(density) { 56.dp.roundToPx().toFloat() }
        val slot = with(density) { 68.dp.roundToPx().toFloat() }
        val barWidth = minOf(172.dp, (maxWidth - 68.dp).coerceAtLeast(0.dp))
        val barPx = with(density) { barWidth.roundToPx().toFloat() }
        val sign = if (leftHanded) -1f else 1f
        val filterPresent = filterLift.value > 0f

        // A single capsule supplies the blur and shadow throughout. Its center follows the
        // accessory until the field takes over, with a shallow dip as the actions retreat.
        val reveal = clampedSearch.smoothRange(0f, 1f)
        val dockWidth = barWidth + (maxWidth - barWidth) * reveal
        val dockPx = with(density) { dockWidth.roundToPx().toFloat() }
        val dip = with(density) { 7.dp.toPx() } * 4f * reveal * (1f - reveal)
        fun barBounds(): Rect {
            val center = (width - sign * slot * topMotion.alpha.value * (1f - reveal)) / 2f
            val left = (center - dockPx / 2f).roundToInt().toFloat()
            return Rect(left, height - size + dip, left + dockPx, height + dip)
        }

        val filterHeight = CouiFloatingToolbarDefaults.height
        val refreshGap = 8.dp
        val refreshSlot = filterHeight + refreshGap
        val filterWidth = computeHistoryFilterToolbarWidth(
            optionCount = filterOptions.size,
            maxAvailableWidth = maxWidth - refreshSlot,
        )
        val filterPx = with(density) { filterWidth.roundToPx().toFloat() }
        val filterH = with(density) { filterHeight.roundToPx().toFloat() }
        val refreshGapPx = with(density) { refreshGap.roundToPx().toFloat() }
        val upperTotalW = filterPx + refreshGapPx + filterH
        val upperLeft = (width - upperTotalW) / 2f
        val filterTargetCenterX = if (leftHanded) {
            upperLeft + filterH + refreshGapPx + filterPx / 2f
        } else {
            upperLeft + filterPx / 2f
        }
        val refreshTargetCenterX = if (leftHanded) {
            upperLeft + filterH / 2f
        } else {
            upperLeft + filterPx + refreshGapPx + filterH / 2f
        }

        fun filterBounds(): Rect {
            val progress = filterLift.value.coerceIn(0f, 1f)
            val startW = minOf(barPx, filterPx) * 0.65f
            val spread = ((progress - 0.3f) / 0.7f).coerceIn(0f, 1f)
            val widthFraction = spread * spread * (3f - 2f * spread)
            val w = (startW + (filterPx - startW) * widthFraction).roundToInt().coerceAtLeast(1).toFloat()
            val h = (filterH * (0.5f + 0.5f * progress)).roundToInt().coerceAtLeast(1).toFloat()
            val navCenter = (width - sign * slot * topMotion.alpha.value) / 2f
            val x = (navCenter + (filterTargetCenterX - navCenter) * progress - w / 2f).roundToInt().toFloat()
            val y = ((height - size * 0.5f) - (slot + (filterH - size) / 2f) * filterLift.value - h / 2f)
                .roundToInt().toFloat()
            return Rect(x, y, x + w, y + h)
        }

        fun refreshBounds(): Rect {
            val emerge = ((filterLift.value - 0.45f) / 0.55f).coerceIn(0f, 1f)
            val eased = emerge * emerge * (3f - 2f * emerge)
            val slideOffset = with(density) { 16.dp.toPx() } * (1f - eased)
            val cx = refreshTargetCenterX + (if (leftHanded) slideOffset else -slideOffset)
            val liftY = filterLift.value.coerceAtLeast(0.65f)
            val cy = (height - size * 0.5f) - (slot + (filterH - size) / 2f) * liftY
            val x = (cx - filterH / 2f).roundToInt().toFloat()
            val y = (cy - filterH / 2f).roundToInt().toFloat()
            return Rect(x, y, x + filterH, y + filterH)
        }

        fun topBounds(): Rect {
            val navCenter = (width - sign * slot * topMotion.alpha.value) / 2f
            val dx = (barPx - size) / 2f + slot * topMotion.alpha.value
            val x = (navCenter + sign * dx - size / 2f).roundToInt().toFloat()
            return Rect(x, (height - size).roundToInt().toFloat(), x + size, height)
        }

        val retreat = Offset(0f, size * clampedSearch * 0.78f)
        fun barSurface() = nav.surface(barBounds())
        fun filterSurface(): CouiFloatingSurface {
            val bounds = filterBounds()
            val exposed = (((height - size) - bounds.top) / bounds.height).coerceIn(0f, 1f)
            return filterNode.surface(
                bounds.translate(retreat), alpha = (exposed * 2f).coerceAtMost(1f) * accessoryAlpha,
                visible = filterPresent && exposed > 0f && accessoryAlpha > 0f,
            )
        }
        fun refreshSurface(): CouiFloatingSurface {
            val bounds = refreshBounds()
            val emerge = ((filterLift.value - 0.45f) / 0.55f).coerceIn(0f, 1f)
            val eased = emerge * emerge * (3f - 2f * emerge)
            val liftScale = 0.55f + 0.45f * eased
            val alpha = eased * accessoryAlpha
            return refreshNode.surface(
                bounds.translate(retreat),
                scale = liftScale,
                alpha = alpha,
                visible = filterPresent && alpha > 0.001f,
            )
        }
        fun topSurface() = shortcut.surface(
            topBounds().translate(retreat), topMotion.scale.value, topMotion.alpha.value * accessoryAlpha,
            visible = topMotion.isPresent && accessoryAlpha > 0f,
        )
        // 3-body metaball chrome: filter toolbar + navigation bar + scroll-to-top FAB
        Box(
            Modifier.fillMaxSize().couiFloatingSurfaces(
                backdrop = backdrop,
                renderer = navRenderer,
                materials = listOf(toolbar.material.copy(index = 2), bar.copy(index = 1), top.material.copy(index = 2)),
                shadows = listOf(toolbar.shadow, toolbar.shadow, top.shadow),
                shapes = listOf(toolbar.shape, CouiCapsuleShape, CouiFabDefaults.circleShape),
                contentLayers = listOf(filterNode.layer, nav.layer, shortcut.layer),
                contourGlowEnabled = toolbar.contourGlowEnabled,
            ) {
                listOf(filterSurface(), barSurface(), topSurface())
            },
            contentAlignment = AbsoluteAlignment.TopLeft,
        ) {
            if (filterPresent) {
                Row(
                    Modifier.layout { measurable, _ ->
                        val bounds = filterBounds()
                        val w = bounds.width.roundToInt()
                        val h = bounds.height.roundToInt()
                        val child = measurable.measure(Constraints.fixed(w, h))
                        layout(w, h) { child.place(0, 0) }
                    }.recordSurface(filterNode, ::filterSurface, dark, toolbar.lightColor, toolbar.shape)
                        .blockListHits().wrapContentHeight(unbounded = true)
                        .fillMaxWidth().height(filterHeight)
                        .graphicsLayer {
                            alpha = ((filterLift.value - 0.72f) / 0.28f).coerceIn(0f, 1f)
                        }
                        .padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HistoryFilters(mask, onMask, normal, blue, dark, filterInteractive, filterOptions)
                }
            }
            Box(
                Modifier.size(dockWidth, 56.dp)
                    .recordSurface(nav, ::barSurface, dark, bar.lightColor, CouiCapsuleShape)
                    .blockListHits(),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    Modifier.size(barWidth, 56.dp)
                        .then(if (searchOpen) Modifier.clearAndSetSemantics { } else Modifier)
                        .graphicsLayer {
                            alpha = actionAlpha
                            translationY = this.size.height * 0.3f * (1f - actionAlpha)
                        }
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HistoryAction(stringResource(R.string.history_filter), CouiIcons.Outlined.SliderCustom,
                        if (filterOpen) blue else normal, dark, enabled = !searchOpen) { onPanel(HistoryPanel.FILTER) }
                    HistoryAction(stringResource(R.string.tab_search), CouiIcons.Outlined.Search,
                        normal, dark, enabled = !searchOpen) { onPanel(HistoryPanel.SEARCH) }
                }
            }
            if (topMotion.isPresent) {
                val source = remember { MutableInteractionSource() }
                Box(
                    Modifier.size(56.dp)
                        .recordSurface(shortcut, ::topSurface, dark, Color.White, CouiFabDefaults.circleShape, fab = true)
                        .couiFabFeedback(dark, source)
                        .clickable(source, indication = null, enabled = showTop && !searchOpen, role = Role.Button, onClick = touchAction(action = onTop)),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        LucideThin.ArrowUpToLine,
                        stringResource(R.string.action_scroll_to_top),
                        Modifier.size(24.dp),
                        colorFilter = ColorFilter.tint(top.contentColor),
                    )
                }
            }
        }

        // Render after couiFloatingSurfaces so its Src patches never clip the refresh FAB.
        Box(
            Modifier.fillMaxSize().couiFloatingSurface(
                backdrop = backdrop,
                renderer = refreshRenderer,
                material = refreshMaterial,
                shadow = top.shadow,
                shape = CouiFabDefaults.circleShape,
                contentLayer = refreshNode.layer,
                contourGlowEnabled = toolbar.contourGlowEnabled,
                foregroundComposition = true,
            ) {
                refreshSurface()
            },
            contentAlignment = AbsoluteAlignment.TopLeft,
        ) {
            if (filterPresent) {
                val source = remember { MutableInteractionSource() }
                Box(
                    Modifier.size(filterHeight)
                        .recordSurface(refreshNode, ::refreshSurface, dark, Color.White, CouiFabDefaults.circleShape, fab = true)
                        .couiFabFeedback(dark, source)
                        .then(if (!filterInteractive || searchOpen) Modifier.clearAndSetSemantics { } else Modifier)
                        .clickable(
                            source,
                            indication = null,
                            enabled = filterInteractive && !searchOpen,
                            role = Role.Button,
                            onClick = touchAction(action = onRefresh),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        LucideThin.RotateCcw,
                        stringResource(R.string.history_refresh_page),
                        Modifier.size(21.dp),
                        colorFilter = ColorFilter.tint(top.contentColor),
                    )
                }
            }
        }

        // Keep the editor in the normal Compose tree, outside COUI's recorded content layer.
        if (searchOpen || fieldAlpha > 0f) {
            Row(
                Modifier.size(dockWidth, 56.dp)
                    .graphicsLayer {
                        val bounds = barBounds()
                        translationX = bounds.left
                        translationY = bounds.top
                        alpha = fieldAlpha
                    }
                    .clip(CouiCapsuleShape).blockListHits().padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HistorySearch(search, normal, blue, active = searchOpen && fieldAlpha > 0f, hintRes = searchHintRes)
            }
        }
    }
}

// Include the capsule gaps in hit testing without consuming child gestures.
private fun Modifier.blockListHits() = pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent() }
}

private class HistoryNode(
    val layer: GraphicsLayer,
    val motion: CouiTouchMotion,
    val press: CouiPressMotion,
    val interactive: Boolean,
) {
    fun surface(bounds: Rect, scale: Float = 1f, alpha: Float = 1f, visible: Boolean = true) =
        CouiFloatingSurface(
            bounds.translate(Offset(motion.translationX.value, motion.translationY.value)),
            scaleX = (motion.scaleX.value + press.scale.value - 1f) * scale,
            scaleY = (motion.scaleY.value + press.scale.value - 1f) * scale,
            alpha = alpha.coerceIn(0f, 1f),
            visible = visible,
        )
}

@Composable
private fun rememberHistoryNode(interactive: Boolean) = HistoryNode(
    rememberGraphicsLayer(), rememberCouiTouchMotion(interactive), rememberCouiPressMotion(), interactive,
)

// The renderer and the hit target must use the same pivot, translation and press scale.
@Composable
private fun Modifier.recordSurface(
    node: HistoryNode,
    surface: () -> CouiFloatingSurface,
    dark: Boolean,
    lightColor: Color,
    shape: Shape,
    fab: Boolean = false,
): Modifier {
    val (input, drawLight) = rememberCouiSpotlight(
        interactive = node.interactive, dark = dark, color = lightColor,
        preset = if (fab) SpotlightPreset.OpaqueSmall1 else SpotlightPreset.OpaqueSmall2,
    )
    return graphicsLayer {
        val frame = surface()
        translationX = frame.bounds.left
        translationY = frame.bounds.top
        scaleX = frame.scaleX
        scaleY = frame.scaleY
    }.then(
        if (node.interactive) Modifier.couiTouchMotion(node.motion, true).couiPressMotion(node.press).then(input)
        else Modifier,
    ).drawWithContent {
        node.layer.pivotOffset = Offset(size.width / 2, size.height / 2)
        node.layer.record { this@drawWithContent.drawContent() }
    }.clip(shape).drawBehind { drawLight?.invoke(this) }
}

@Composable
private fun RowScope.HistoryFilters(
    mask: Int,
    onMask: (Int) -> Unit,
    normal: Color,
    blue: Color,
    dark: Boolean,
    enabled: Boolean,
    options: List<HistoryFilterOption>,
) {
    for (option in options) {
        val checked = mask and option.bit != 0
        val haptics = LocalHapticFeedback.current
        val source = remember { MutableInteractionSource() }
        Box(
            Modifier.weight(1f).height(40.dp)
                .couiToolbarFeedback(dark, source, enabled, pressFeedback = true, maskInset = (-4).dp)
                .toggleable(checked, source, indication = null, enabled = enabled, role = Role.Checkbox) {
                    haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    onMask(mask xor option.bit)
                },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                option.icon,
                stringResource(option.labelRes),
                Modifier.size(24.dp),
                colorFilter = ColorFilter.tint(if (checked) blue else normal),
            )
        }
    }
}

@Composable
private fun RowScope.HistoryAction(
    label: String,
    icon: ImageVector,
    tint: Color,
    dark: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Column(
        Modifier.weight(1f).height(48.dp).couiNavigationFeedback(dark, source)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = touchAction(action = onClick)).padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(icon, null, Modifier.size(24.dp), colorFilter = ColorFilter.tint(tint))
        Spacer(Modifier.height(2.dp))
        BasicText(
            label,
            style = TextStyle(color = tint, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RowScope.HistorySearch(
    search: TextFieldState,
    normal: Color,
    blue: Color,
    active: Boolean,
    hintRes: Int = R.string.history_search_hint,
) {
    val requester = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    LaunchedEffect(requester, active) {
        if (!active) return@LaunchedEffect
        withFrameNanos { }
        requester.requestFocus()
    }
    val style = TextStyle(fontSize = 16.sp, color = normal)
    Image(
        CouiIcons.Outlined.Search,
        null,
        Modifier.padding(horizontal = 10.dp).size(22.dp),
        colorFilter = ColorFilter.tint(normal),
    )
    BasicTextField(
        state = search,
        enabled = active,
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = style,
        cursorBrush = SolidColor(blue),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        onKeyboardAction = { focus.clearFocus() },
        modifier = Modifier.weight(1f).focusRequester(requester),
        decorator = { input ->
            Box(Modifier.height(48.dp), contentAlignment = Alignment.CenterStart) {
                if (search.text.isEmpty()) {
                    BasicText(
                        stringResource(hintRes),
                        style = style.copy(color = normal.copy(alpha = 0.52f)),
                        maxLines = 1,
                    )
                }
                input()
            }
        },
    )
    if (search.text.isNotEmpty()) {
        Image(
            CouiIcons.Filled.Close,
            stringResource(R.string.search_clear),
            Modifier.size(44.dp).softClickable(enabled = active, shape = CouiCapsuleShape, role = Role.Button) { search.clearText() }.padding(12.dp),
            colorFilter = ColorFilter.tint(normal),
        )
    }
}
