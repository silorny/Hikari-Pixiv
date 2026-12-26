/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.design.components

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import moe.huiguang.pixiv.nav.AvoidancePlan
import moe.huiguang.pixiv.nav.MotionAvoidance

private class EdgeSlides(val top: State<Float>, val bottom: State<Float>)
private val LocalSlides = staticCompositionLocalOf<EdgeSlides?> { null }

@Composable
internal fun ProvideMotionPlacement(avoidance: MotionAvoidance, content: @Composable () -> Unit) {
    val slides = key(avoidance.snapGeneration) {
        val motion = updateTransition(
            if (avoidance.displaced) avoidance.plan else AvoidancePlan.None, label = "ArtworkAvoidance",
        )
        val top = motion.animateFloat(
            transitionSpec = { if (targetState.top) tween(260) else returnSpring() }, label = "Header",
        ) { if (it.top) 1f else 0f }
        val bottom = motion.animateFloat(
            transitionSpec = { if (targetState.bottom) tween(260) else returnSpring() }, label = "Navigation",
        ) { if (it.bottom) 1f else 0f }
        remember(top, bottom) { EdgeSlides(top, bottom) }
    }
    CompositionLocalProvider(LocalSlides provides slides, content = content)
}

private fun returnSpring() = spring(dampingRatio = 1f, stiffness = 260f, visibilityThreshold = 0.001f)

// Place the live surface before its insets so sampling follows the bar without remeasuring the body.
@Composable
internal fun Modifier.placeChrome(top: Boolean): Modifier {
    val slides = LocalSlides.current ?: return this
    val progress = if (top) slides.top else slides.bottom
    return layout { measurable, constraints ->
        val bar = measurable.measure(constraints)
        val distance = (bar.height + 8.dp.roundToPx()) * if (top) -1 else 1
        layout(bar.width, bar.height) {
            bar.place(0, (distance * progress.value).roundToInt())
        }
    }
}

@Composable
internal fun Modifier.movingHeader() = placeChrome(top = true).motionBar(top = true, role = BarRole.Surface)
