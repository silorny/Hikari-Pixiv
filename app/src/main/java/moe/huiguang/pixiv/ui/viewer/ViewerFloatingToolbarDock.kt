/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.CouiFloatingSurface
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.effect.couiFloatingSurface
import com.itos.coui.effect.couiToolbarFeedback
import com.itos.coui.effect.rememberCouiSpotlight
import com.itos.coui.floatingtoolbar.CouiFloatingToolbarDefaults
import com.itos.coui.floatingtoolbar.CouiFloatingToolbarItem
import com.itos.coui.floatingtoolbar.FloatingToolbar
import com.itos.coui.icon.Icon
import com.itos.coui.motion.couiTouchMotion
import com.itos.coui.motion.couiPressMotion
import com.itos.coui.motion.rememberCouiPressMotion
import com.itos.coui.motion.rememberCouiScaleVisibility
import com.itos.coui.motion.rememberCouiTouchMotion
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.theme.CouiTheme
import moe.huiguang.pixiv.data.store.ViewerToolbarPosition

internal data class ViewerToolbarLayoutInsets(
    val occupiesBottomBar: Boolean,
    val occupiesTopSubBar: Boolean,
    val occupiesLeftSide: Boolean,
    val occupiesRightSide: Boolean,
    val progressBarBottomPaddingDp: Float,
    val verticalListTopExtraDp: Float,
    val verticalListBottomExtraDp: Float,
)

internal fun computeViewerToolbarLayoutInsets(
    toolbarEnabled: Boolean,
    position: ViewerToolbarPosition,
    navBottomDp: Float,
): ViewerToolbarLayoutInsets = when {
    !toolbarEnabled -> ViewerToolbarLayoutInsets(
        occupiesBottomBar = false,
        occupiesTopSubBar = false,
        occupiesLeftSide = false,
        occupiesRightSide = false,
        progressBarBottomPaddingDp = navBottomDp + 14f,
        verticalListTopExtraDp = 12f,
        verticalListBottomExtraDp = 96f,
    )
    position == ViewerToolbarPosition.BOTTOM -> ViewerToolbarLayoutInsets(
        occupiesBottomBar = true,
        occupiesTopSubBar = false,
        occupiesLeftSide = false,
        occupiesRightSide = false,
        progressBarBottomPaddingDp = navBottomDp + 84f,
        verticalListTopExtraDp = 12f,
        verticalListBottomExtraDp = 168f,
    )
    position == ViewerToolbarPosition.TOP -> ViewerToolbarLayoutInsets(
        occupiesBottomBar = false,
        occupiesTopSubBar = true,
        occupiesLeftSide = false,
        occupiesRightSide = false,
        progressBarBottomPaddingDp = navBottomDp + 14f,
        verticalListTopExtraDp = 68f,
        verticalListBottomExtraDp = 96f,
    )
    position == ViewerToolbarPosition.LEFT -> ViewerToolbarLayoutInsets(
        occupiesBottomBar = false,
        occupiesTopSubBar = false,
        occupiesLeftSide = true,
        occupiesRightSide = false,
        progressBarBottomPaddingDp = navBottomDp + 14f,
        verticalListTopExtraDp = 12f,
        verticalListBottomExtraDp = 96f,
    )
    else -> ViewerToolbarLayoutInsets(
        occupiesBottomBar = false,
        occupiesTopSubBar = false,
        occupiesLeftSide = false,
        occupiesRightSide = true,
        progressBarBottomPaddingDp = navBottomDp + 14f,
        verticalListTopExtraDp = 12f,
        verticalListBottomExtraDp = 96f,
    )
}

private val CapsuleThickness = CouiFloatingToolbarDefaults.height
private val CapsuleItemMainSize = 44.dp
private val CapsuleItemCrossSize = 40.dp
private val CapsuleItemSpacing = 4.dp
private val CapsuleEdgeInset = 6.dp
private val CapsuleSingleFeedbackInset = 2.dp
private val CapsuleIconSize = 24.dp
private const val DisabledContentAlpha = 0.38f

@Composable
internal fun <T : Any> BoxScope.ViewerFloatingToolbarDock(
    items: List<CouiFloatingToolbarItem<T>>,
    position: ViewerToolbarPosition,
    visible: Boolean,
    backdrop: CouiBackdrop,
    dark: Boolean,
    onItemClick: (T) -> Unit,
) {
    if (items.isEmpty()) return
    key(position) {
        when (position) {
            ViewerToolbarPosition.BOTTOM -> {
                // The stock COUI bar converts items to More on a narrow window. Keep
                // the preset where it fits and use our direct capsule at smaller sizes.
                BoxWithConstraints(
                    Modifier.align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.tappableElement.only(WindowInsetsSides.Horizontal)),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    val required = CapsuleItemMainSize * items.size + CapsuleItemSpacing * (items.size - 1) +
                        CapsuleEdgeInset * 2 + 40.dp
                    if (maxWidth >= required) {
                        FloatingToolbar(items = items, visible = visible, backdrop = backdrop, dark = dark, onItemClick = onItemClick)
                    } else {
                        FloatingCapsuleDock(
                            items = items, vertical = false, visible = visible, backdrop = backdrop,
                            dark = dark, onItemClick = onItemClick,
                            modifier = Modifier.windowInsetsPadding(WindowInsets.tappableElement.only(WindowInsetsSides.Bottom))
                                .padding(horizontal = 12.dp, vertical = 16.dp),
                        )
                    }
                }
            }
            ViewerToolbarPosition.TOP -> {
                FloatingCapsuleDock(
                    items = items,
                    vertical = false,
                    visible = visible,
                    backdrop = backdrop,
                    dark = dark,
                    onItemClick = onItemClick,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 60.dp, start = 16.dp, end = 16.dp),
                )
            }
            ViewerToolbarPosition.LEFT -> {
                FloatingCapsuleDock(
                    items = items,
                    vertical = true,
                    visible = visible,
                    backdrop = backdrop,
                    dark = dark,
                    onItemClick = onItemClick,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Start))
                        .padding(start = 16.dp, top = 72.dp, bottom = 72.dp),
                )
            }
            ViewerToolbarPosition.RIGHT -> {
                FloatingCapsuleDock(
                    items = items,
                    vertical = true,
                    visible = visible,
                    backdrop = backdrop,
                    dark = dark,
                    onItemClick = onItemClick,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.End))
                        .padding(end = 16.dp, top = 72.dp, bottom = 72.dp),
                )
            }
        }
    }
}

@Composable
private fun <T : Any> FloatingCapsuleDock(
    items: List<CouiFloatingToolbarItem<T>>,
    vertical: Boolean,
    visible: Boolean,
    backdrop: CouiBackdrop,
    dark: Boolean,
    onItemClick: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = CouiFloatingToolbarDefaults.style(dark)
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val renderer = remember { runCatching { CouiFloatingRenderer.standalone() }.getOrNull() }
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
    val cornerRadiusPx = with(density) { (CapsuleThickness / 2).toPx() }
    val disabledColor = CouiTheme.colorSchemeFor(style.dark).onSurface.copy(alpha = DisabledContentAlpha)

    val isSingle = items.size == 1
    val edgeInset = if (isSingle) 0.dp else CapsuleEdgeInset
    val maskInset = if (isSingle) CapsuleSingleFeedbackInset else -CapsuleItemSpacing
    val canInteract = visible

    val glass = if (renderer == null) Modifier else Modifier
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
                visible = visibility.isPresent && widthPx > 0 && heightPx > 0,
            )
        }
    val sizeModifier = if (vertical) Modifier.width(CapsuleThickness) else Modifier.height(CapsuleThickness)
    BoxWithConstraints(
        modifier = modifier
            .then(sizeModifier)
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
            .then(glass),
        contentAlignment = Alignment.Center,
    ) {
        if (!visibility.isPresent) return@BoxWithConstraints
        val available = if (vertical) maxHeight else maxWidth
        val itemMain = ((available - edgeInset * 2 - CapsuleItemSpacing * (items.size - 1)) / items.size)
            .coerceIn(1.dp, CapsuleItemMainSize)
        val contentModifier = Modifier
            .graphicsLayer {
                transformOrigin = TransformOrigin(0.5f, 0.5f)
                translationX = motion.translationX.value
                translationY = motion.translationY.value
                scaleX = (motion.scaleX.value + press.scale.value - 1f) * visibility.scale.value
                scaleY = (motion.scaleY.value + press.scale.value - 1f) * visibility.scale.value
                alpha = visibility.alpha.value.coerceIn(0f, 1f)
            }
            .couiTouchMotion(motion, canInteract)
            .couiPressMotion(press, canInteract)
            .then(spotlightInput)
            .drawWithContent {
                if (renderer == null) return@drawWithContent drawContent()
                contentLayer.pivotOffset = Offset(widthPx / 2f, heightPx / 2f)
                contentLayer.renderEffect = visibility.foregroundBlurEffect
                contentLayer.record { this@drawWithContent.drawContent() }
            }
            .clip(shape)
            .then(if (renderer == null) Modifier.background(CouiTheme.colorSchemeFor(dark).surface) else Modifier)
            .drawBehind { drawSpotlight?.invoke(this) }

        val renderActions: @Composable () -> Unit = {
            CompositionLocalProvider(LocalViewConfiguration provides buttonConfiguration) {
                items.forEach { item ->
                    key(item.value) {
                        val interaction = remember(item.value) { MutableInteractionSource() }
                        val tint = if (!item.enabled) {
                            disabledColor
                        } else {
                            item.iconTint ?: style.contentColor
                        }
                        val itemModifier = if (vertical) {
                            Modifier.width(CapsuleItemCrossSize).height(itemMain)
                        } else {
                            Modifier.width(itemMain).height(CapsuleItemCrossSize)
                        }
                        val inputModifier = if (canInteract) {
                            Modifier
                                .couiToolbarFeedback(
                                    dark = style.dark,
                                    interactionSource = interaction,
                                    enabled = item.enabled,
                                    pressFeedback = true,
                                    maskInset = maskInset,
                                )
                                .clickable(
                                    interactionSource = interaction,
                                    indication = null,
                                    enabled = canInteract && item.enabled,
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
                            modifier = itemModifier.then(inputModifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                modifier = Modifier.size(CapsuleIconSize),
                                tint = tint,
                            )
                        }
                    }
                }
            }
        }

        if (vertical) {
            Column(
                modifier = contentModifier
                    .width(CapsuleThickness)
                    .padding(vertical = edgeInset),
                verticalArrangement = Arrangement.spacedBy(CapsuleItemSpacing),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                renderActions()
            }
        } else {
            Row(
                modifier = contentModifier
                    .height(CapsuleThickness)
                    .padding(horizontal = edgeInset),
                horizontalArrangement = Arrangement.spacedBy(CapsuleItemSpacing),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                renderActions()
            }
        }
    }
}
