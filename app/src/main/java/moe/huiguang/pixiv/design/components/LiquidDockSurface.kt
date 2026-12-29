/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.rememberGraphicsLayer
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.CouiFloatingSurface
import com.itos.coui.effect.couiFloatingPair
import com.itos.coui.effect.couiGlassPanel
import com.itos.coui.floatingtoolbar.CouiFloatingToolbarDefaults
import com.itos.coui.navigation.CouiNavigationBarDefaults
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.shape.CouiShape
import com.itos.coui.sheet.CouiSheetDefaults
import com.itos.coui.theme.CouiTheme

/** Two independently shadowed bodies. The editor keeps all touch targets and vectors above this node. */
@Composable
internal fun LiquidDockSurface(
    backdrop: CouiBackdrop,
    dark: Boolean,
    bar: Rect,
    button: Rect,
    modifier: Modifier = Modifier,
) {
    val style = CouiFloatingToolbarDefaults.style(dark)
    val attachment = CouiNavigationBarDefaults.transparentActionStyle(dark, style.material)
    val renderer = remember { runCatching { CouiFloatingRenderer.pair() }.getOrNull() }
    if (renderer == null) {
        val fill = CouiTheme.colorSchemeFor(dark).surface
        Box(modifier.drawBehind {
            if (!bar.isEmpty) drawRoundRect(fill, bar.topLeft, bar.size, CornerRadius(bar.height / 2))
            drawCircle(fill, button.width / 2, button.center)
        })
        return
    }
    val main = rememberGraphicsLayer()
    val action = rememberGraphicsLayer()
    val materials = remember(style.material) {
        listOf(style.material.copy(index = 1), style.material.copy(index = 2))
    }
    Box(modifier.couiFloatingPair(
        backdrop = backdrop,
        renderer = renderer,
        materials = materials,
        shadows = listOf(style.shadow, attachment.shadow),
        shapes = listOf(CouiCapsuleShape, CouiCapsuleShape),
        contentLayers = listOf(main, action),
        contourGlowEnabled = style.contourGlowEnabled,
        foregroundComposition = true,
    ) {
        listOf(
            CouiFloatingSurface(bounds = if (bar.isEmpty) button else bar, visible = !bar.isEmpty),
            CouiFloatingSurface(bounds = button),
        )
    }.drawWithContent {
        // Only transparent content here: never rasterize icons into the glass or its sampling source.
        main.record(size = androidx.compose.ui.unit.IntSize(1, 1)) { }
        action.record(size = androidx.compose.ui.unit.IntSize(1, 1)) { }
    })
}

@Composable
internal fun LiquidDockPanel(backdrop: CouiBackdrop, dark: Boolean, modifier: Modifier) {
    val shape = CouiShape(CouiSheetDefaults.cornerRadius, 3f)
    val renderer = remember { runCatching { CouiFloatingRenderer.standalone() }.getOrNull() }
    Box(if (renderer == null) modifier.background(CouiTheme.colorSchemeFor(dark).surface, shape)
        else modifier.couiGlassPanel(backdrop, renderer, dark, shape,
            material = CouiFloatingToolbarDefaults.style(dark).material))
}
