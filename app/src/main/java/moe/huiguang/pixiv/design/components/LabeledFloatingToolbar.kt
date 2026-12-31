/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.design.components

import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.CouiFloatingSurface
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.effect.couiFloatingSurface
import com.itos.coui.effect.couiToolbarFeedback
import com.itos.coui.effect.rememberCouiSpotlight
import com.itos.coui.floatingtoolbar.CouiFloatingToolbarDefaults
import com.itos.coui.floatingtoolbar.CouiFloatingToolbarStyle
import com.itos.coui.motion.couiPressMotion
import com.itos.coui.motion.couiTouchMotion
import com.itos.coui.motion.rememberCouiPressMotion
import com.itos.coui.motion.rememberCouiScaleVisibility
import com.itos.coui.motion.rememberCouiTouchMotion
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.theme.CouiTheme

/**
 * Action entry for [LabeledFloatingToolbar], combining an icon (`icon` or `iconRes`)
 * with a concise text label rendered underneath.
 */
data class LabeledToolbarItem<T : Any>(
    val value: T,
    val label: String,
    val icon: ImageVector? = null,
    @param:DrawableRes val iconRes: Int = 0,
    val selected: Boolean = false,
    val enabled: Boolean = true,
    val tint: Color? = null,
) {
    init {
        require(icon != null || iconRes != 0) { "LabeledToolbarItem requires icon or iconRes" }
    }
}

private val LabeledToolbarHeight = 56.dp
private val LabeledToolbarItemMinWidth = 64.dp
private val LabeledToolbarIconSize = 20.dp

/**
 * 阅读器底部浮动操作栏：官方 `FloatingToolbar` 的项目特化版，用
 * `CouiFloatingToolbarDefaults` + `couiFloatingSurface` +
 * `rememberCouiScaleVisibility` 装配，并给每个操作项加文字标签。
 */
@RequiresApi(34)
@Composable
fun <T : Any> LabeledFloatingToolbar(
    items: List<LabeledToolbarItem<T>>,
    onItemClick: (T) -> Unit,
    backdrop: CouiBackdrop,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
    dark: Boolean = CouiTheme.isDark,
    style: CouiFloatingToolbarStyle = CouiFloatingToolbarDefaults.style(dark),
) {
    require(items.isNotEmpty())
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val renderer = remember { CouiFloatingRenderer.standalone() }
    val contentLayer = rememberGraphicsLayer()
    val visibility = rememberCouiScaleVisibility(visible)
    val motion = rememberCouiTouchMotion(visible)
    val press = rememberCouiPressMotion()
    val (spotlightInput, drawSpotlight) = rememberCouiSpotlight(
        interactive = visible,
        preset = SpotlightPreset.OpaqueSmall2,
        dark = style.dark,
        color = style.lightColor,
    )
    val latestOnClick by rememberUpdatedState(onItemClick)
    val viewConfiguration = LocalViewConfiguration.current
    val buttonConfiguration = remember(viewConfiguration) {
        object : ViewConfiguration by viewConfiguration {
            override val minimumTouchTargetSize = DpSize.Zero
        }
    }

    var widthPx by remember { mutableIntStateOf(0) }
    var heightPx by remember { mutableIntStateOf(0) }
    val shape = CouiCapsuleShape
    val cornerRadiusPx = with(density) { (LabeledToolbarHeight / 2).toPx() }
    val baseColor = if (dark) Color.White else CouiTheme.colorSchemeFor(false).onSurface
    val disabledAlpha = 0.38f

    BoxWithConstraints(
        modifier = modifier.height(LabeledToolbarHeight),
        contentAlignment = Alignment.Center,
    ) {
        val fillWidth = constraints.hasFixedWidth
        Box(
            modifier = Modifier
                .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                .height(LabeledToolbarHeight)
                .onSizeChanged {
                    widthPx = it.width
                    heightPx = it.height
                }
                .then(
                    if (visible) Modifier
                    else Modifier
                        .clearAndSetSemantics {}
                        .focusProperties { canFocus = false },
                )
                .couiFloatingSurface(
                    backdrop = backdrop,
                    renderer = renderer,
                    material = style.material,
                    shadow = style.shadow,
                    shape = shape,
                    contentLayer = contentLayer,
                    contourGlowEnabled = style.contourGlowEnabled,
                    foregroundComposition = true,
                ) {
                    val tx = motion.translationX.value
                    val ty = motion.translationY.value
                    val sx = (motion.scaleX.value + press.scale.value - 1f) * visibility.scale.value
                    val sy = (motion.scaleY.value + press.scale.value - 1f) * visibility.scale.value
                    CouiFloatingSurface(
                        bounds = Rect(tx, ty, tx + widthPx, ty + heightPx),
                        scaleX = sx,
                        scaleY = sy,
                        cornerWeight = 1f,
                        cornerRadius = cornerRadiusPx,
                        alpha = visibility.alpha.value.coerceIn(0f, 1f),
                        visible = visibility.isPresent && widthPx > 0,
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            if (!visibility.isPresent) return@Box
            Row(
                modifier = Modifier
                    .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                    .fillMaxHeight()
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                        translationX = motion.translationX.value
                        translationY = motion.translationY.value
                        val s = (motion.scaleX.value + press.scale.value - 1f) * visibility.scale.value
                        scaleX = s
                        scaleY = s
                        alpha = visibility.alpha.value.coerceIn(0f, 1f)
                    }
                    .then(if (visible) Modifier.systemGestureExclusion() else Modifier)
                    .couiTouchMotion(motion, visible)
                    .couiPressMotion(press, visible)
                    .then(spotlightInput)
                    .pointerInput(visible) {
                        if (!visible) return@pointerInput
                        // Main pass runs bottom-up: child buttons consume their own taps first,
                        // while taps on gaps/padding/disabled items stop here instead of falling
                        // through to the reader's chrome-toggle/page-turn tap zone.
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (!down.isConsumed) {
                                down.consume()
                                waitForUpOrCancellation()?.consume()
                            }
                        }
                    }
                    .drawWithContent {
                        contentLayer.pivotOffset = Offset(widthPx / 2f, heightPx / 2f)
                        contentLayer.renderEffect = visibility.foregroundBlurEffect
                        contentLayer.record { this@drawWithContent.drawContent() }
                    }
                    .clip(shape)
                    .drawBehind { drawSpotlight?.invoke(this) }
                    .padding(horizontal = 8.dp),
                horizontalArrangement = if (fillWidth) Arrangement.SpaceEvenly else Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompositionLocalProvider(LocalViewConfiguration provides buttonConfiguration) {
                    items.forEach { item ->
                        key(item.value) {
                            val interaction = remember(item.value) { MutableInteractionSource() }
                            val active = visible && item.enabled
                            val fgColor = when {
                                !item.enabled -> baseColor.copy(alpha = disabledAlpha)
                                item.tint != null -> item.tint
                                item.selected -> CouiTheme.colorSchemeFor(dark).accent
                                else -> baseColor.copy(alpha = 0.9f)
                            }
                            val clickModifier = if (visible) {
                                Modifier
                                    .semantics(mergeDescendants = true) {
                                        selected = item.selected
                                    }
                                    .couiToolbarFeedback(
                                        dark = dark,
                                        interactionSource = interaction,
                                        enabled = item.enabled,
                                        pressFeedback = true,
                                        maskInset = -2.dp,
                                    )
                                    .clickable(
                                        interactionSource = interaction,
                                        indication = null,
                                        enabled = active,
                                        role = Role.Button,
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            latestOnClick(item.value)
                                        },
                                    )
                            } else {
                                Modifier.clearAndSetSemantics {}
                            }
                            Box(
                                modifier = Modifier
                                    .then(if (fillWidth) Modifier.weight(1f) else Modifier.widthIn(min = LabeledToolbarItemMinWidth))
                                    .fillMaxHeight()
                                    .then(clickModifier)
                                    .padding(vertical = 4.dp, horizontal = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    if (item.icon != null) {
                                        Image(
                                            imageVector = item.icon,
                                            contentDescription = null,
                                            colorFilter = ColorFilter.tint(fgColor),
                                            modifier = Modifier.size(LabeledToolbarIconSize),
                                        )
                                    } else if (item.iconRes != 0) {
                                        Image(
                                            painter = painterResource(item.iconRes),
                                            contentDescription = null,
                                            colorFilter = ColorFilter.tint(fgColor),
                                            modifier = Modifier.size(LabeledToolbarIconSize),
                                        )
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    BasicText(
                                        text = item.label,
                                        style = TextStyle(
                                            color = fgColor,
                                            fontSize = 10.sp,
                                            lineHeight = 12.sp,
                                            fontWeight = if (item.selected) FontWeight.SemiBold else FontWeight.Medium,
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
        }
    }
}
