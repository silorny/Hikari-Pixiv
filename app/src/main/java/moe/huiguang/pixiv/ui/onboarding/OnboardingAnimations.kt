/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.onboarding

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.provider.Settings
import androidx.core.graphics.createBitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ColorOS 17-inspired first-launch onboarding animations ported from the reference report:
 * 1. [OnboardingFluidBackground] — AGSL dual-layer counter-rotating fluid shader with dither.
 * 2. [OnboardingFluidMorphButton] — 3-stage circle -> overshoot capsule -> final capsule button.
 * 3. [OnboardingTypewriterGreeting] — Grapheme-safe 4-stop gradient typewriter with breathing cursor.
 */
@Immutable
data class OnboardingFluidConfig(
    val baseColor: Color = Color.White,
    val color1: Color = Color(0.33333334f, 0.62352943f, 1.0f, 0.827451f),
    val color2: Color = Color(0.34509805f, 0.60784316f, 1.0f, 1.0f),
    val rotationSpeed1: Float = 6.8f,
    val moveSpeed1: Float = 4.1f,
    val rotationSpeed2: Float = 6.2f,
    val moveSpeed2: Float = 5.5f,
    val scale1: Float = 0.9f,
    val scale2: Float = 1.0f,
    val gradientPower: Float = 1.68f,
    val timeScale: Float = 0.1f,
    val verticalStretch: Float = 2.0f,
    val enableDither: Boolean = true,
) {
    companion object {
        fun light(timeScale: Float = 0.1f): OnboardingFluidConfig = OnboardingFluidConfig(
            baseColor = Color.White,
            color1 = Color(0.33333334f, 0.62352943f, 1.0f, 0.827451f),
            color2 = Color(0.34509805f, 0.60784316f, 1.0f, 1.0f),
            timeScale = timeScale,
        )

        fun dark(timeScale: Float = 0.1f): OnboardingFluidConfig = OnboardingFluidConfig(
            baseColor = Color(0xFF0A0F1F),
            color1 = Color(0xCC1B4BFF),
            color2 = Color(0xD96C3BFF),
            gradientPower = 1.68f,
            timeScale = timeScale,
        )
    }
}

private const val FLUID_BG_AGSL = """
    uniform shader uFluidTex;
    uniform float2 uResolution;
    uniform float2 uFluidTexSize;
    uniform float time;

    uniform float4 uBaseColor;
    uniform float4 uColor1;
    uniform float4 uColor2;
    uniform float uRSpeed1;
    uniform float uMSpeed1;
    uniform float uRSpeed2;
    uniform float uMSpeed2;
    uniform float uSize1;
    uniform float uSize2;
    uniform float uGradient;
    uniform float uVerticalStretch;
    uniform float uEnableDither;

    vec4 sampleFluid(vec2 uv) {
        vec2 st = uv;
        st.y = -st.y;
        return uFluidTex.eval(st * uFluidTexSize).rgba;
    }

    vec4 ditherV(vec2 coord, vec4 rgba, float temporalNoise01) {
        vec2 uv = coord + temporalNoise01;
        const vec3 m = vec3(0.06711056, 0.00583715, 52.9829189);
        float noise = fract(m.z * fract(dot(uv, m.xy)));
        noise -= 0.5;
        return rgba + vec4(noise * 0.0475) * uEnableDither;
    }

    half4 main(float2 fragcoord) {
        vec2 uv = fragcoord / max(uResolution, vec2(1.0));
        uv.y = 1.0 - uv.y;
        uv.y *= uVerticalStretch;

        float ang1 = -time * uRSpeed1;
        float c1 = cos(ang1);
        float s1 = sin(ang1);
        mat2 rot1 = mat2(c1, -s1, s1, c1);
        float scale1 = uSize1 * 0.075;
        vec2 uv1 = rot1 * (uv - vec2(0.5, 0.5)) * scale1 + time * uMSpeed1 * scale1;
        vec4 col1 = sampleFluid(uv1);

        float ang2 = time * uRSpeed2;
        float c2 = cos(ang2);
        float s2 = sin(ang2);
        mat2 rot2 = mat2(c2, -s2, s2, c2);
        float scale2 = uSize2 * 0.075;
        vec2 uv2 = rot2 * (uv - vec2(0.5, 0.5)) * scale2 + time * uMSpeed2 * scale2;
        vec4 col2 = sampleFluid(uv2);

        float2 grad = pow(clamp(float2(col1.r, col2.g), 0.0, 1.0), float2(uGradient));
        vec4 col = mix(uBaseColor, uColor1, grad.x);
        col = mix(col, uColor2, grad.y);
        return half4(ditherV(fragcoord, col, time));
    }
"""

@Composable
fun OnboardingFluidBackground(
    modifier: Modifier = Modifier,
    config: OnboardingFluidConfig = OnboardingFluidConfig.light(),
    noiseBitmap: Bitmap? = null,
    isPlaying: Boolean = true,
) {
    val elapsedTime by rememberFluidClock(
        isPlaying = isPlaying,
        timeScale = config.timeScale,
    )

    if (noiseBitmap != null) {
        FluidBackgroundAgsl(
            modifier = modifier,
            config = config,
            noiseBitmap = noiseBitmap,
            time = elapsedTime,
        )
    } else {
        FluidBackgroundFallback(
            modifier = modifier,
            config = config,
            time = elapsedTime,
        )
    }
}

@Composable
private fun FluidBackgroundAgsl(
    modifier: Modifier,
    config: OnboardingFluidConfig,
    noiseBitmap: Bitmap,
    time: Float,
) {
    val shader = remember { RuntimeShader(FLUID_BG_AGSL) }
    val bitmapShader = remember(noiseBitmap) {
        BitmapShader(noiseBitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        shader.setInputShader("uFluidTex", bitmapShader)
        shader.setFloatUniform(
            "uFluidTexSize",
            noiseBitmap.width.toFloat(),
            noiseBitmap.height.toFloat(),
        )
        shader.setFloatUniform("uResolution", size.width, size.height)
        shader.setFloatUniform("time", time)
        shader.setFloatUniform(
            "uBaseColor",
            config.baseColor.red,
            config.baseColor.green,
            config.baseColor.blue,
            config.baseColor.alpha,
        )
        shader.setFloatUniform(
            "uColor1",
            config.color1.red,
            config.color1.green,
            config.color1.blue,
            config.color1.alpha,
        )
        shader.setFloatUniform(
            "uColor2",
            config.color2.red,
            config.color2.green,
            config.color2.blue,
            config.color2.alpha,
        )
        shader.setFloatUniform("uRSpeed1", config.rotationSpeed1)
        shader.setFloatUniform("uMSpeed1", config.moveSpeed1)
        shader.setFloatUniform("uRSpeed2", config.rotationSpeed2)
        shader.setFloatUniform("uMSpeed2", config.moveSpeed2)
        shader.setFloatUniform("uSize1", config.scale1)
        shader.setFloatUniform("uSize2", config.scale2)
        shader.setFloatUniform("uGradient", config.gradientPower)
        shader.setFloatUniform("uVerticalStretch", config.verticalStretch)
        shader.setFloatUniform("uEnableDither", if (config.enableDither) 1f else 0f)

        drawRect(brush = ShaderBrush(shader))
    }
}

@Composable
private fun FluidBackgroundFallback(
    modifier: Modifier,
    config: OnboardingFluidConfig,
    time: Float,
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = config.baseColor)
        val angle1 = time * 1.4f
        val angle2 = -time * 1.1f
        val center1 = Offset(
            x = size.width * (0.5f + 0.28f * cos(angle1)),
            y = size.height * (0.35f + 0.22f * sin(angle1)),
        )
        val center2 = Offset(
            x = size.width * (0.5f + 0.30f * sin(angle2)),
            y = size.height * (0.65f + 0.20f * cos(angle2)),
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(config.color1.copy(alpha = 0.55f), Color.Transparent),
                center = center1,
                radius = size.maxDimension * 0.72f,
            ),
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(config.color2.copy(alpha = 0.50f), Color.Transparent),
                center = center2,
                radius = size.maxDimension * 0.68f,
            ),
        )
    }
}

// ----------------------------------------------------------------------------
// 2. Fluid Morph Button (VFXFluidBG / VFXCOUIButton + GuidePageAnimConstants)
// ----------------------------------------------------------------------------

@Immutable
data class OnboardingFluidButtonConfig(
    val baseColor: Color = Color(0f, 106f / 255f, 1f, 1f),
    val color1: Color = Color(0.44705883f, 0.6901961f, 1.0f, 0.7764706f),
    val color2: Color = Color(0.23529412f, 0.47058824f, 0.8352941f, 0.8392157f),
    val rotationSpeed1: Float = 5.4f,
    val moveSpeed1: Float = 4.1f,
    val rotationSpeed2: Float = 4.2f,
    val moveSpeed2: Float = 5.5f,
    val scale1: Float = 2.0f,
    val scale2: Float = 1.3f,
    val gradientPower: Float = 1.56f,
    val timeScale: Float = 0.1f,
    val startCircleSize: Dp = 255.dp,
    val overshootWidth: Dp = 200.dp,
    val overshootHeight: Dp = 95.dp,
    val finalWidth: Dp = 160.dp,
    val finalHeight: Dp = 80.dp,
    val morphDurationMs: Int = 900,
    val startDelayMs: Int = 80,
    val enableArrowOscillation: Boolean = true,
) {
    fun scaled(factor: Float): OnboardingFluidButtonConfig = copy(
        startCircleSize = startCircleSize * factor,
        overshootWidth = overshootWidth * factor,
        overshootHeight = overshootHeight * factor,
        finalWidth = finalWidth * factor,
        finalHeight = finalHeight * factor,
    )
}

internal data class OnboardingMorphMetrics(
    val width: Dp,
    val height: Dp,
    val riseOffset: Dp,
)

private val MorphPhase2Easing = CubicBezierEasing(0.25f, 0f, 0.15f, 1f)
private const val MORPH_PHASE1_SPLIT = 2f / 3f

internal fun computeOnboardingMorphMetrics(
    progress: Float,
    config: OnboardingFluidButtonConfig,
): OnboardingMorphMetrics {
    val p = progress.coerceIn(0f, 1f)
    return if (p <= MORPH_PHASE1_SPLIT) {
        val t = smoothstep(0f, 1f, p / MORPH_PHASE1_SPLIT)
        OnboardingMorphMetrics(
            width = lerpDp(config.startCircleSize, config.overshootWidth, t),
            height = lerpDp(config.startCircleSize, config.overshootHeight, t),
            riseOffset = lerpDp(140.dp, 24.dp, t),
        )
    } else {
        val rawT = ((p - MORPH_PHASE1_SPLIT) / (1f - MORPH_PHASE1_SPLIT)).coerceIn(0f, 1f)
        val t = MorphPhase2Easing.transform(rawT)
        OnboardingMorphMetrics(
            width = lerpDp(config.overshootWidth, config.finalWidth, t),
            height = lerpDp(config.overshootHeight, config.finalHeight, t),
            riseOffset = lerpDp(24.dp, 0.dp, t),
        )
    }
}

private const val FLUID_BUTTON_AGSL = """
    uniform shader uFluidTex;
    uniform float2 uResolution;
    uniform float2 uFluidTexSize;
    uniform float time;

    uniform float4 uBaseColor;
    uniform float4 uColor1;
    uniform float4 uColor2;
    uniform float uRSpeed1;
    uniform float uMSpeed1;
    uniform float uRSpeed2;
    uniform float uMSpeed2;
    uniform float uSize1;
    uniform float uSize2;
    uniform float uGradient;

    vec4 sampleFluid(vec2 uv) {
        vec2 st = uv;
        st.y = -st.y;
        return uFluidTex.eval(st * uFluidTexSize).rgba;
    }

    half4 main(float2 fragcoord) {
        vec2 uv = fragcoord / max(uResolution.x, 1.0);
        uv.y = 1.0 - uv.y;
        uv.y *= 2.0;

        float ang1 = -time * uRSpeed1;
        mat2 rot1 = mat2(cos(ang1), -sin(ang1), sin(ang1), cos(ang1));
        float scale1 = uSize1 * 0.075;
        vec2 uv1 = rot1 * (uv - vec2(0.5, 0.5)) * scale1 + time * uMSpeed1 * scale1;
        vec4 col1 = sampleFluid(uv1);

        float ang2 = time * uRSpeed2;
        mat2 rot2 = mat2(cos(ang2), -sin(ang2), sin(ang2), cos(ang2));
        float scale2 = uSize2 * 0.075;
        vec2 uv2 = rot2 * (uv - vec2(0.5, 0.5)) * scale2 + time * uMSpeed2 * scale2;
        vec4 col2 = sampleFluid(uv2);

        float2 grad = pow(clamp(float2(col1.r, col2.g), 0.0, 1.0), float2(uGradient));
        vec4 col = mix(uBaseColor, uColor1, grad.x);
        col = mix(col, uColor2, grad.y);
        return half4(col.rgb, 1.0);
    }
"""

@Composable
fun OnboardingFluidMorphButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    config: OnboardingFluidButtonConfig = OnboardingFluidButtonConfig(),
    noiseBitmap: Bitmap? = null,
    playEntranceMorph: Boolean = true,
    isPlaying: Boolean = true,
    content: (@Composable () -> Unit)? = null,
) {
    val morphProgress = remember { Animatable(if (playEntranceMorph) 0f else 1f) }
    val buttonAlpha = remember { Animatable(if (playEntranceMorph) 0f else 1f) }
    val arrowAlpha = remember { Animatable(if (playEntranceMorph) 0f else 1f) }
    val elapsedTime by rememberFluidClock(isPlaying = isPlaying, timeScale = config.timeScale)
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "onboardingButtonPressScale",
    )

    LaunchedEffect(playEntranceMorph) {
        if (!playEntranceMorph) {
            morphProgress.snapTo(1f)
            buttonAlpha.snapTo(1f)
            arrowAlpha.snapTo(1f)
            return@LaunchedEffect
        }
        morphProgress.snapTo(0f)
        buttonAlpha.snapTo(0f)
        arrowAlpha.snapTo(0f)
        if (config.startDelayMs > 0) delay(config.startDelayMs.toLong())
        launch {
            buttonAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 180,
                    easing = FastOutSlowInEasing,
                ),
            )
        }
        launch {
            morphProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = config.morphDurationMs,
                    easing = LinearEasing,
                ),
            )
        }
        delay((config.morphDurationMs * 0.6f).toLong())
        arrowAlpha.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing),
        )
    }

    val metrics = computeOnboardingMorphMetrics(morphProgress.value, config)

    val arrowShiftPx = if (config.enableArrowOscillation && isPlaying) {
        val infiniteTransition = rememberInfiniteTransition(label = "arrowOscillation")
        val shift by infiniteTransition.animateFloat(
            initialValue = -5f,
            targetValue = 11f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = 1200,
                    easing = CubicBezierEasing(0.33f, 0f, 0.68f, 1f),
                ),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "arrowShift",
        )
        shift
    } else {
        0f
    }

    val buttonShader = remember { RuntimeShader(FLUID_BUTTON_AGSL) }
    val buttonBitmapShader = remember(noiseBitmap) {
        noiseBitmap?.let { BitmapShader(it, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
    }
    val shape = RoundedCornerShape(percent = 50)

    Box(
        modifier = modifier
            .offset(y = metrics.riseOffset)
            .graphicsLayer {
                alpha = buttonAlpha.value
                scaleX = pressScale
                scaleY = pressScale
            }
            .size(width = metrics.width, height = metrics.height)
            .clip(shape)
            .drawFluidButtonSurface(
                config = config,
                noiseBitmap = noiseBitmap,
                runtimeShader = buttonShader,
                bitmapShader = buttonBitmapShader,
                time = elapsedTime,
            )
            .semantics {
                this.contentDescription = contentDescription
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .alpha(arrowAlpha.value)
                .offset { IntOffset(arrowShiftPx.roundToInt(), 0) },
            contentAlignment = Alignment.Center,
        ) {
            if (content != null) {
                content()
            } else {
                DefaultNextArrow()
            }
        }
    }
}

private fun Modifier.drawFluidButtonSurface(
    config: OnboardingFluidButtonConfig,
    noiseBitmap: Bitmap?,
    runtimeShader: RuntimeShader,
    bitmapShader: BitmapShader?,
    time: Float,
): Modifier {
    return if (noiseBitmap != null && bitmapShader != null) {
        drawBehind {
            val shader = runtimeShader.apply {
                setInputShader("uFluidTex", bitmapShader)
                setFloatUniform(
                    "uFluidTexSize",
                    noiseBitmap.width.toFloat(),
                    noiseBitmap.height.toFloat(),
                )
                setFloatUniform("uResolution", size.width, size.height)
                setFloatUniform("time", time)
                setFloatUniform(
                    "uBaseColor",
                    config.baseColor.red,
                    config.baseColor.green,
                    config.baseColor.blue,
                    config.baseColor.alpha,
                )
                setFloatUniform(
                    "uColor1",
                    config.color1.red,
                    config.color1.green,
                    config.color1.blue,
                    config.color1.alpha,
                )
                setFloatUniform(
                    "uColor2",
                    config.color2.red,
                    config.color2.green,
                    config.color2.blue,
                    config.color2.alpha,
                )
                setFloatUniform("uRSpeed1", config.rotationSpeed1)
                setFloatUniform("uMSpeed1", config.moveSpeed1)
                setFloatUniform("uRSpeed2", config.rotationSpeed2)
                setFloatUniform("uMSpeed2", config.moveSpeed2)
                setFloatUniform("uSize1", config.scale1)
                setFloatUniform("uSize2", config.scale2)
                setFloatUniform("uGradient", config.gradientPower)
            }
            drawRect(brush = ShaderBrush(shader))
        }
    } else {
        background(
            brush = Brush.linearGradient(
                colors = listOf(config.baseColor, config.color1, config.color2),
            ),
        )
    }
}

@Composable
internal fun DefaultNextArrow(
    color: Color = Color.White,
    size: Dp = 28.dp,
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeWidth = w * 0.11f
        val path = Path().apply {
            moveTo(w * 0.18f, h * 0.5f)
            lineTo(w * 0.80f, h * 0.5f)
            moveTo(w * 0.54f, h * 0.22f)
            lineTo(w * 0.82f, h * 0.5f)
            lineTo(w * 0.54f, h * 0.78f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(
                width = strokeWidth,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

// ----------------------------------------------------------------------------
// 3. Multilingual Gradient Typewriter Greeting (TypewriterView3)
// ----------------------------------------------------------------------------

@Immutable
data class OnboardingTypewriterConfig(
    val gradientColors: List<Color> = listOf(
        Color(0xFF00A1FF),
        Color(0xFF4964FD),
        Color(0xFFC851E6),
        Color(0xFFD64878),
    ),
    val charIntervalMs: Long = 55L,
    val charAlphaDurationMs: Int = 400,
    val charScaleDurationMs: Int = 584,
    val charStartScale: Float = 0.8f,
    val cursorBreathDurationMs: Int = 450,
    val cursorMargin: Dp = 4.dp,
    val cursorWidth: Dp = 3.5.dp,
    val pauseAfterGreetingMs: Long = 1200L,
    val clearDelayMs: Long = 120L,
    val fontSize: TextUnit = 46.sp,
    val fontWeight: FontWeight = FontWeight.SemiBold,
    val loop: Boolean = true,
) {
    companion object {
        fun light(fontSize: TextUnit = 46.sp): OnboardingTypewriterConfig =
            OnboardingTypewriterConfig(fontSize = fontSize)

        fun dark(fontSize: TextUnit = 46.sp): OnboardingTypewriterConfig =
            OnboardingTypewriterConfig(
                gradientColors = listOf(
                    Color(0xFF38BFFF),
                    Color(0xFF6E85FF),
                    Color(0xFFDC74F6),
                    Color(0xFFF26A99),
                ),
                fontSize = fontSize,
            )
    }
}

private class AnimatedGlyph(
    val text: String,
    val alpha: Animatable<Float, *>,
    val scale: Animatable<Float, *>,
)

@Composable
fun OnboardingTypewriterGreeting(
    greetings: List<String>,
    modifier: Modifier = Modifier,
    config: OnboardingTypewriterConfig = OnboardingTypewriterConfig.light(),
    initialDelayMs: Long = 400L,
    isPlaying: Boolean = true,
    onGreetingCompleted: ((index: Int, text: String) -> Unit)? = null,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val glyphs = remember { mutableStateListOf<AnimatedGlyph>() }
    var currentIndex by remember { mutableIntStateOf(0) }
    var lineAlpha by remember { mutableFloatStateOf(1f) }
    val fadeAnim = remember { Animatable(1f) }

    val cursorAlpha = if (isPlaying) {
        val cursorTransition = rememberInfiniteTransition(label = "cursorBreath")
        val alpha by cursorTransition.animateFloat(
            initialValue = 0.15f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = config.cursorBreathDurationMs,
                    easing = CubicBezierEasing(0.17f, 0f, 0.83f, 1f),
                ),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "cursorAlpha",
        )
        alpha
    } else {
        0.85f
    }

    val textStyle = remember(config.fontSize, config.fontWeight) {
        TextStyle(
            fontSize = config.fontSize,
            fontWeight = config.fontWeight,
        )
    }

    LaunchedEffect(greetings, config, isPlaying) {
        if (greetings.isEmpty()) {
            glyphs.clear()
            return@LaunchedEffect
        }
        if (!isPlaying) {
            fadeAnim.snapTo(1f)
            lineAlpha = 1f
            glyphs.clear()
            val firstClusters = splitGraphemeClusters(greetings.first())
            firstClusters.forEach { cluster ->
                glyphs.add(
                    AnimatedGlyph(
                        text = cluster,
                        alpha = Animatable(1f),
                        scale = Animatable(1f),
                    ),
                )
            }
            return@LaunchedEffect
        }

        if (initialDelayMs > 0) delay(initialDelayMs)

        while (isActive) {
            val greeting = greetings[currentIndex % greetings.size]
            val clusters = splitGraphemeClusters(greeting)

            fadeAnim.snapTo(1f)
            lineAlpha = 1f
            glyphs.clear()

            for (cluster in clusters) {
                val glyph = AnimatedGlyph(
                    text = cluster,
                    alpha = Animatable(0f),
                    scale = Animatable(config.charStartScale),
                )
                glyphs.add(glyph)

                launch {
                    glyph.alpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = config.charAlphaDurationMs,
                            easing = FastOutSlowInEasing,
                        ),
                    )
                }
                launch {
                    glyph.scale.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = 0.72f,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                }
                delay(config.charIntervalMs.coerceAtLeast(22L))
            }

            onGreetingCompleted?.invoke(currentIndex % greetings.size, greeting)
            delay(config.pauseAfterGreetingMs)

            if (!config.loop && currentIndex >= greetings.lastIndex) break

            fadeAnim.animateTo(0f, tween(durationMillis = 400, easing = FastOutSlowInEasing)) {
                lineAlpha = value
            }
            glyphs.clear()
            delay(config.clearDelayMs)
            currentIndex = (currentIndex + 1) % greetings.size
        }
    }

    val measuredGlyphs = glyphs.map { glyph ->
        glyph to textMeasurer.measure(text = glyph.text, style = textStyle)
    }

    val cursorMarginPx = with(density) { config.cursorMargin.toPx() }
    val cursorWidthPx = with(density) { config.cursorWidth.toPx() }
    val minHeightDp = with(density) { (config.fontSize.toPx() * 1.45f).toDp() }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(minHeightDp)
            .alpha(lineAlpha),
    ) {
        val totalTextWidth = measuredGlyphs.sumOf { it.second.size.width }.toFloat()
        val lineHeight = measuredGlyphs.maxOfOrNull { it.second.size.height }?.toFloat()
            ?: (size.height * 0.7f)
        val totalWithCursor = totalTextWidth + cursorMarginPx + cursorWidthPx
        var cursorX = (size.width - totalWithCursor) / 2f
        val topY = (size.height - lineHeight) / 2f

        val gradientWidth = totalWithCursor.coerceAtLeast(1f)
        val lineBrush = Brush.linearGradient(
            colors = config.gradientColors,
            start = Offset(cursorX, topY),
            end = Offset(cursorX + gradientWidth, topY + lineHeight),
        )

        for ((glyph, layoutResult) in measuredGlyphs) {
            val gw = layoutResult.size.width.toFloat()
            val gh = layoutResult.size.height.toFloat()
            val pivot = Offset(cursorX + gw / 2f, topY + gh / 2f)
            val s = glyph.scale.value
            val a = glyph.alpha.value.coerceIn(0f, 1f)

            withTransform({
                scale(scaleX = s, scaleY = s, pivot = pivot)
            }) {
                drawText(
                    textLayoutResult = layoutResult,
                    brush = lineBrush,
                    topLeft = Offset(cursorX, topY + (lineHeight - gh) / 2f),
                    alpha = a,
                )
            }
            cursorX += gw
        }

        val cursorHeight = lineHeight * 0.78f
        val cursorTop = topY + (lineHeight - cursorHeight) / 2f
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    config.gradientColors.first(),
                    config.gradientColors.last(),
                ),
                startY = cursorTop,
                endY = cursorTop + cursorHeight,
            ),
            topLeft = Offset(cursorX + cursorMarginPx, cursorTop),
            size = Size(cursorWidthPx, cursorHeight),
            cornerRadius = CornerRadius(cursorWidthPx / 2f, cursorWidthPx / 2f),
            alpha = cursorAlpha,
        )
    }
}

// ----------------------------------------------------------------------------
// 4. Shared Helpers: Fluid Clock, Reduced Motion, Cached Noise, Grapheme Split
// ----------------------------------------------------------------------------

@Composable
private fun rememberFluidClock(
    isPlaying: Boolean,
    timeScale: Float,
): State<Float> {
    val timeState = remember { mutableFloatStateOf(0f) }
    val latestScale by rememberUpdatedState(timeScale)
    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        var lastNanos = 0L
        while (isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val deltaSec = (frameNanos - lastNanos) * 1e-9f
                    timeState.floatValue += deltaSec * latestScale
                }
                lastNanos = frameNanos
            }
        }
    }
    return timeState
}

internal fun isReducedMotionEnabled(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) == 0f
}.getOrDefault(false)

internal object OnboardingFluidNoiseCache {
    @Volatile
    private var cached: Bitmap? = null

    fun peek(): Bitmap? = cached

    fun getOrCreate(size: Int = 256, seed: Int = 170300): Bitmap {
        val existing = cached
        if (existing != null && !existing.isRecycled && existing.width == size && existing.height == size) {
            return existing
        }
        return synchronized(this) {
            val rechecked = cached
            if (rechecked != null && !rechecked.isRecycled && rechecked.width == size && rechecked.height == size) {
                rechecked
            } else {
                generateSeamlessFluidNoiseBitmap(size = size, seed = seed).also { cached = it }
            }
        }
    }
}

@Composable
internal fun rememberSharedFluidNoiseBitmap(): Bitmap? {
    val bitmap by produceState<Bitmap?>(initialValue = OnboardingFluidNoiseCache.peek()) {
        if (value == null) {
            value = withContext(Dispatchers.Default) {
                OnboardingFluidNoiseCache.getOrCreate()
            }
        }
    }
    return bitmap
}

internal fun generateSeamlessFluidNoisePixels(
    size: Int = 256,
    seed: Int = 170300,
): IntArray {
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        val ny = y.toFloat() / size
        for (x in 0 until size) {
            val nx = x.toFloat() / size
            val rNorm = periodicFbm(nx, ny, basePeriod = 4, octaves = 4, seed = seed)
            val gNorm = periodicFbm(
                x = nx + 0.37f,
                y = ny + 0.61f,
                basePeriod = 4,
                octaves = 4,
                seed = seed + 997,
            )
            val r = (8f + rNorm * 137f).roundToInt().coerceIn(0, 255)
            val g = (29f + gNorm * 203f).roundToInt().coerceIn(0, 255)
            val b = 3
            pixels[y * size + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
    return pixels
}

fun generateSeamlessFluidNoiseBitmap(
    size: Int = 256,
    seed: Int = 170300,
): Bitmap {
    val bmp = createBitmap(size, size)
    val pixels = generateSeamlessFluidNoisePixels(size = size, seed = seed)
    bmp.setPixels(pixels, 0, size, 0, 0, size, size)
    return bmp
}

private fun periodicFbm(
    x: Float,
    y: Float,
    basePeriod: Int,
    octaves: Int,
    seed: Int,
): Float {
    var total = 0f
    var amplitude = 0.5f
    var maxAmp = 0f
    var period = basePeriod
    for (i in 0 until octaves) {
        total += periodicValueNoise(x * period, y * period, period, seed + i * 131) * amplitude
        maxAmp += amplitude
        amplitude *= 0.5f
        period *= 2
    }
    return (total / maxAmp).coerceIn(0f, 1f)
}

private fun periodicValueNoise(x: Float, y: Float, period: Int, seed: Int): Float {
    val xi = floor(x).toInt()
    val yi = floor(y).toInt()
    val xf = x - xi
    val yf = y - yi
    val u = xf * xf * (3f - 2f * xf)
    val v = yf * yf * (3f - 2f * yf)

    val x0 = ((xi % period) + period) % period
    val x1 = (x0 + 1) % period
    val y0 = ((yi % period) + period) % period
    val y1 = (y0 + 1) % period

    val a = hash2D(x0, y0, seed)
    val b = hash2D(x1, y0, seed)
    val c = hash2D(x0, y1, seed)
    val d = hash2D(x1, y1, seed)

    val top = a + (b - a) * u
    val bottom = c + (d - c) * u
    return top + (bottom - top) * v
}

private fun hash2D(x: Int, y: Int, seed: Int): Float {
    var h = x * 374761393 + y * 668265263 + seed * 1442695041
    h = (h xor (h ushr 13)) * 1274126177
    h = h xor (h ushr 16)
    return (h and 0x7FFFFFFF).toFloat() / 0x7FFFFFFF.toFloat()
}

internal fun splitGraphemeClusters(
    text: String,
    locale: Locale = Locale.getDefault(),
): List<String> {
    if (text.isEmpty()) return emptyList()
    val iterator = BreakIterator.getCharacterInstance(locale)
    iterator.setText(text)
    val result = mutableListOf<String>()
    var start = iterator.first()
    var end = iterator.next()
    while (end != BreakIterator.DONE) {
        result.add(text.substring(start, end))
        start = end
        end = iterator.next()
    }
    return result
}

private val DefaultGreetings = listOf(
    "你好",
    "Hello",
    "こんにちは",
    "Bonjour",
    "Hola",
    "안녕하세요",
)

/**
 * Returns the multilingual welcome greetings prioritizing the active locale first,
 * avoiding per-glyph Arabic rendering where ligatures would break apart.
 */
internal fun resolveOnboardingGreetings(languageTag: String): List<String> {
    val normalized = languageTag.lowercase(Locale.ROOT)
    val preferred = when {
        normalized.startsWith("zh") -> "你好"
        normalized.startsWith("ja") -> "こんにちは"
        normalized.startsWith("fr") -> "Bonjour"
        normalized.startsWith("es") -> "Hola"
        normalized.startsWith("ko") -> "안녕하세요"
        else -> "Hello"
    }
    return buildList {
        add(preferred)
        DefaultGreetings.forEach { if (it != preferred) add(it) }
    }
}

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun lerpDp(start: Dp, stop: Dp, fraction: Float): Dp =
    Dp(start.value + (stop.value - start.value) * fraction)
