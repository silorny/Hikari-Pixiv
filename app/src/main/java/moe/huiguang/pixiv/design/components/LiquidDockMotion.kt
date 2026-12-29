/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.design.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.effect.rememberCouiSpotlight
import com.itos.coui.motion.couiPressMotion
import com.itos.coui.motion.couiTouchMotion
import com.itos.coui.motion.rememberCouiPressMotion
import com.itos.coui.motion.rememberCouiTouchMotion
import com.itos.coui.shape.CouiCapsuleShape

internal data class DockTouch(
    val input: Modifier,
    val spotlight: Modifier,
    val dx: Float,
    val dy: Float,
    val sx: Float,
    val sy: Float,
)

@Composable
internal fun rememberDockTouch(enabled: Boolean, dark: Boolean): DockTouch {
    val motion = rememberCouiTouchMotion(enabled)
    val press = rememberCouiPressMotion()
    val (input, light) = rememberCouiSpotlight(enabled, SpotlightPreset.OpaqueSmall2, dark)
    val limit = with(LocalDensity.current) { 3.dp.toPx() }
    val modifier = Modifier.couiTouchMotion(motion, enabled).couiPressMotion(press, enabled)
        .then(input)
    return DockTouch(
        modifier,
        Modifier.clip(CouiCapsuleShape).drawBehind { light?.invoke(this) },
        motion.translationX.value.coerceIn(-limit, limit),
        motion.translationY.value.coerceIn(-limit, limit),
        motion.scaleX.value + press.scale.value - 1f,
        motion.scaleY.value + press.scale.value - 1f,
    )
}

/** Critically damped follower (~27ms at steady speed). Read only while drawing glass. */
@Composable
internal fun liquidFollower(center: Offset): State<Offset> = animateOffsetAsState(
    targetValue = center,
    animationSpec = spring(dampingRatio = 1f, stiffness = 5400f),
    label = "dockLiquidFollower",
)

/** Even an instantaneous jump must leave the glyph inside the drop. */
internal fun liquidTrail(delta: Offset, radius: Float): Offset {
    val limit = radius * 0.21f
    val distance = delta.getDistance()
    return if (distance > limit) delta * (limit / distance) else delta
}

/** Project release velocity onto the landing path. A fling cannot change the chosen slot. */
@Composable
internal fun landingProgress(start: Offset?, target: Offset, velocity: Offset, onFinished: () -> Unit): Float {
    val progress = remember(start) { Animatable(0f) }
    val finish by rememberUpdatedState(onFinished)
    LaunchedEffect(start) {
        if (start == null) return@LaunchedEffect
        val direction = target - start
        val speed = (velocity.x * direction.x + velocity.y * direction.y) / direction.getDistanceSquared().coerceAtLeast(1f)
        progress.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 650f), initialVelocity = speed.coerceIn(0f, 8f))
        finish()
    }
    return progress.value.coerceIn(0f, 1f)
}
