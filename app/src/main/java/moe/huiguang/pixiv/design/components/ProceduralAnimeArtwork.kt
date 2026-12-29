/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.design.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

internal const val LOCAL_APP_ICON_URI = "local://app_icon"
internal const val LOCAL_PROCEDURAL_PREFIX = "local://procedural/"

internal fun proceduralArtworkUri(seed: Int): String = "$LOCAL_PROCEDURAL_PREFIX$seed"

/**
 * Zero-asset procedural anime-style placeholder artwork rendered natively with
 * Compose [Canvas], rotating across 8 curated lighting palettes and 4 aspect-ratio-adaptive
 * compositions without allocating bitmaps.
 */
@Composable
fun ProceduralAnimeArtwork(
    seed: Int,
    modifier: Modifier = Modifier,
) {
    val scene = remember(seed) { buildSceneSpec(seed) }
    val reusablePath = remember { Path() }

    Canvas(modifier = modifier) {
        if (size.width <= 1f || size.height <= 1f) return@Canvas

        clipRect {
            val aspectRatio = size.width / size.height
            val layout = computeResponsiveLayout(size, aspectRatio, scene)

            drawSkyBackdrop(scene, layout)
            if (scene.palette.isNightOrTwilight) {
                drawNightSkyDetails(scene, layout, reusablePath)
            }
            drawCelestialBody(scene, layout, reusablePath)
            drawCloudLayer(scene, layout, isForeground = false)
            if (scene.hasTyndallBeams) {
                drawTyndallBeams(scene, layout, reusablePath)
            }
            drawMountainLayers(scene, layout, reusablePath)

            when (scene.archetype) {
                CompositionArchetype.LAKESIDE_REFLECTION,
                CompositionArchetype.COASTAL_HORIZON -> {
                    drawWaterReflectionAndGlints(scene, layout)
                }
                CompositionArchetype.CLOUD_SEA_PEAKS -> {
                    drawCloudSeaMist(scene, layout, reusablePath)
                }
                CompositionArchetype.ROLLING_HILLS_BEAMS -> {
                    drawForegroundMeadowHills(scene, layout, reusablePath)
                }
            }

            drawCloudLayer(scene, layout, isForeground = true)
            drawAtmosphereParticles(scene, layout, reusablePath)
            drawSubtleLensFlare(scene, layout)
            drawAtmosphericFinish(scene)
        }
    }
}

private enum class CompositionArchetype {
    LAKESIDE_REFLECTION,
    ROLLING_HILLS_BEAMS,
    CLOUD_SEA_PEAKS,
    COASTAL_HORIZON,
}

private enum class CelestialType {
    SUN,
    CRESCENT_MOON,
    FULL_MOON,
}

private enum class ParticleStyle {
    BOKEH_LIGHT,
    SAKURA_PETALS,
    FIREFLIES,
    SNOW_FLAKES,
}

@Immutable
private data class AnimePalette(
    val id: String,
    val skyTop: Color,
    val skyUpperMid: Color,
    val skyLowerMid: Color,
    val skyHorizon: Color,
    val celestialCore: Color,
    val celestialHalo: Color,
    val cloudHighlight: Color,
    val cloudBody: Color,
    val cloudShadow: Color,
    val mountainFar: Color,
    val mountainMid: Color,
    val mountainNear: Color,
    val mountainMist: Color,
    val waterTop: Color,
    val waterBottom: Color,
    val waterGlint: Color,
    val beamColor: Color,
    val particleColor: Color,
    val accentSparkle: Color,
    val isNightOrTwilight: Boolean,
    val celestialType: CelestialType,
    val particleStyle: ParticleStyle,
)

private val ANIME_PALETTES: List<AnimePalette> = listOf(
    // 0. Clear Summer Sky & Cumulonimbus
    AnimePalette(
        id = "summer_sky",
        skyTop = Color(0xFF1A65D6),
        skyUpperMid = Color(0xFF47A0F5),
        skyLowerMid = Color(0xFF93DCFF),
        skyHorizon = Color(0xFFEAF9FF),
        celestialCore = Color(0xFFFFFDF4),
        celestialHalo = Color(0xFFFFF2C2),
        cloudHighlight = Color(0xFFFFFFFF),
        cloudBody = Color(0xFFE8F4FF),
        cloudShadow = Color(0xFF91B8E4),
        mountainFar = Color(0xFF6B9BD2),
        mountainMid = Color(0xFF3E6FA8),
        mountainNear = Color(0xFF204578),
        mountainMist = Color(0xFFCDEEFF),
        waterTop = Color(0xFF68C2F0),
        waterBottom = Color(0xFF1D5D9E),
        waterGlint = Color(0xFFFFFBE6),
        beamColor = Color(0xFFFFFCEB),
        particleColor = Color(0xFFFFFFFF),
        accentSparkle = Color(0xFFFFF4C8),
        isNightOrTwilight = false,
        celestialType = CelestialType.SUN,
        particleStyle = ParticleStyle.BOKEH_LIGHT,
    ),
    // 1. Sakura Dusk
    AnimePalette(
        id = "sakura_dusk",
        skyTop = Color(0xFF3C3A78),
        skyUpperMid = Color(0xFF8E5E97),
        skyLowerMid = Color(0xFFF099B1),
        skyHorizon = Color(0xFFFFE1BA),
        celestialCore = Color(0xFFFFF5E4),
        celestialHalo = Color(0xFFFFB8A2),
        cloudHighlight = Color(0xFFFFF1F3),
        cloudBody = Color(0xFFF7C5D2),
        cloudShadow = Color(0xFFA66B9A),
        mountainFar = Color(0xFF8C669C),
        mountainMid = Color(0xFF5D3F76),
        mountainNear = Color(0xFF33214D),
        mountainMist = Color(0xFFFCD2CE),
        waterTop = Color(0xFFF2A9B8),
        waterBottom = Color(0xFF4C356B),
        waterGlint = Color(0xFFFFECD1),
        beamColor = Color(0xFFFFE0C8),
        particleColor = Color(0xFFFFD6E4),
        accentSparkle = Color(0xFFFFF2DB),
        isNightOrTwilight = true,
        celestialType = CelestialType.SUN,
        particleStyle = ParticleStyle.SAKURA_PETALS,
    ),
    // 2. Mint Summer Night
    AnimePalette(
        id = "mint_night",
        skyTop = Color(0xFF0A1D33),
        skyUpperMid = Color(0xFF123B54),
        skyLowerMid = Color(0xFF2D8B8E),
        skyHorizon = Color(0xFF9DF0DC),
        celestialCore = Color(0xFFF4FFF9),
        celestialHalo = Color(0xFF8EF2D8),
        cloudHighlight = Color(0xFFD0FAF0),
        cloudBody = Color(0xFF66B8B6),
        cloudShadow = Color(0xFF1A4B5C),
        mountainFar = Color(0xFF256A75),
        mountainMid = Color(0xFF144452),
        mountainNear = Color(0xFF09222E),
        mountainMist = Color(0xFF7BE3CF),
        waterTop = Color(0xFF3DA6A3),
        waterBottom = Color(0xFF0B2436),
        waterGlint = Color(0xFFDDFEF5),
        beamColor = Color(0xFFB3FAEA),
        particleColor = Color(0xFFC8FF9C),
        accentSparkle = Color(0xFFE8FFF8),
        isNightOrTwilight = true,
        celestialType = CelestialType.CRESCENT_MOON,
        particleStyle = ParticleStyle.FIREFLIES,
    ),
    // 3. Starlight Sea
    AnimePalette(
        id = "starlight_sea",
        skyTop = Color(0xFF0B0F2B),
        skyUpperMid = Color(0xFF232B66),
        skyLowerMid = Color(0xFF6B53A6),
        skyHorizon = Color(0xFFF2B6CE),
        celestialCore = Color(0xFFFFFBF2),
        celestialHalo = Color(0xFFD2B4FF),
        cloudHighlight = Color(0xFFF5E6FF),
        cloudBody = Color(0xFFA285CC),
        cloudShadow = Color(0xFF332D6B),
        mountainFar = Color(0xFF53488C),
        mountainMid = Color(0xFF2E2A63),
        mountainNear = Color(0xFF15163B),
        mountainMist = Color(0xFFD6A4D9),
        waterTop = Color(0xFF7C64B0),
        waterBottom = Color(0xFF14173D),
        waterGlint = Color(0xFFFFEBF7),
        beamColor = Color(0xFFE6CCFF),
        particleColor = Color(0xFFEADBFF),
        accentSparkle = Color(0xFFFFFFFF),
        isNightOrTwilight = true,
        celestialType = CelestialType.CRESCENT_MOON,
        particleStyle = ParticleStyle.BOKEH_LIGHT,
    ),
    // 4. Golden Wheat Meadow
    AnimePalette(
        id = "golden_meadow",
        skyTop = Color(0xFF3B83C4),
        skyUpperMid = Color(0xFF7AB8DF),
        skyLowerMid = Color(0xFFF3D59B),
        skyHorizon = Color(0xFFFFF0C4),
        celestialCore = Color(0xFFFFFEF2),
        celestialHalo = Color(0xFFFFDC8A),
        cloudHighlight = Color(0xFFFFFDF2),
        cloudBody = Color(0xFFF7E7C8),
        cloudShadow = Color(0xFFC9A97E),
        mountainFar = Color(0xFFA69868),
        mountainMid = Color(0xFF8C723C),
        mountainNear = Color(0xFF59451F),
        mountainMist = Color(0xFFFCE8BA),
        waterTop = Color(0xFFEBC378),
        waterBottom = Color(0xFF7D5D28),
        waterGlint = Color(0xFFFFF7D6),
        beamColor = Color(0xFFFFF1BF),
        particleColor = Color(0xFFFFEFA8),
        accentSparkle = Color(0xFFFFFBE0),
        isNightOrTwilight = false,
        celestialType = CelestialType.SUN,
        particleStyle = ParticleStyle.BOKEH_LIGHT,
    ),
    // 5. First Snow Ridge
    AnimePalette(
        id = "first_snow",
        skyTop = Color(0xFF386BA6),
        skyUpperMid = Color(0xFF7FB1DE),
        skyLowerMid = Color(0xFFD4E6F7),
        skyHorizon = Color(0xFFF9ECEB),
        celestialCore = Color(0xFFFFFFFF),
        celestialHalo = Color(0xFFFFE8E5),
        cloudHighlight = Color(0xFFFFFFFF),
        cloudBody = Color(0xFFEBF3FC),
        cloudShadow = Color(0xFFA9C2DF),
        mountainFar = Color(0xFF8AA8CC),
        mountainMid = Color(0xFF5D7FA8),
        mountainNear = Color(0xFF365178),
        mountainMist = Color(0xFFEDF4FC),
        waterTop = Color(0xFFB5D3EE),
        waterBottom = Color(0xFF426791),
        waterGlint = Color(0xFFFFFFFF),
        beamColor = Color(0xFFFFFFFF),
        particleColor = Color(0xFFFFFFFF),
        accentSparkle = Color(0xFFE8F6FF),
        isNightOrTwilight = false,
        celestialType = CelestialType.FULL_MOON,
        particleStyle = ParticleStyle.SNOW_FLAKES,
    ),
    // 6. Violet Wisteria Twilight
    AnimePalette(
        id = "violet_wisteria",
        skyTop = Color(0xFF282357),
        skyUpperMid = Color(0xFF6352A3),
        skyLowerMid = Color(0xFFB59CE0),
        skyHorizon = Color(0xFFFCD5DC),
        celestialCore = Color(0xFFFFF9F5),
        celestialHalo = Color(0xFFE3C2FF),
        cloudHighlight = Color(0xFFF9EEFF),
        cloudBody = Color(0xFFD6BCF2),
        cloudShadow = Color(0xFF7863A8),
        mountainFar = Color(0xFF6C5B9E),
        mountainMid = Color(0xFF493A7A),
        mountainNear = Color(0xFF281F4D),
        mountainMist = Color(0xFFE9D2FA),
        waterTop = Color(0xFFB99CE0),
        waterBottom = Color(0xFF362A63),
        waterGlint = Color(0xFFFFEEF6),
        beamColor = Color(0xFFF2DCFF),
        particleColor = Color(0xFFF0D9FF),
        accentSparkle = Color(0xFFFFFFFF),
        isNightOrTwilight = true,
        celestialType = CelestialType.FULL_MOON,
        particleStyle = ParticleStyle.SAKURA_PETALS,
    ),
    // 7. Citrus Sunset Coast
    AnimePalette(
        id = "citrus_coast",
        skyTop = Color(0xFF227DD1),
        skyUpperMid = Color(0xFF63C3E6),
        skyLowerMid = Color(0xFFFFBE85),
        skyHorizon = Color(0xFFFF8866),
        celestialCore = Color(0xFFFFFDF0),
        celestialHalo = Color(0xFFFFB775),
        cloudHighlight = Color(0xFFFFF5EB),
        cloudBody = Color(0xFFFFC9A8),
        cloudShadow = Color(0xFFD97C73),
        mountainFar = Color(0xFF6E7BA3),
        mountainMid = Color(0xFF425882),
        mountainNear = Color(0xFF223457),
        mountainMist = Color(0xFFFFC8A8),
        waterTop = Color(0xFFFFA87D),
        waterBottom = Color(0xFF24497A),
        waterGlint = Color(0xFFFFF3CC),
        beamColor = Color(0xFFFFE2BA),
        particleColor = Color(0xFFFFE7B8),
        accentSparkle = Color(0xFFFFF8DE),
        isNightOrTwilight = false,
        celestialType = CelestialType.SUN,
        particleStyle = ParticleStyle.BOKEH_LIGHT,
    ),
)

@Immutable
private data class CloudClusterSpec(
    val xFraction: Float,
    val yFraction: Float,
    val scale: Float,
    val puffCount: Int,
    val puffOffsetsX: List<Float>,
    val puffOffsetsY: List<Float>,
    val puffRadii: List<Float>,
    val isForeground: Boolean,
)

@Immutable
private data class MountainRidgeSpec(
    val layerIndex: Int,
    val heightScale: Float,
    val baseDropFraction: Float,
    val controlHeights: List<Float>,
)

@Immutable
private data class StarSpec(
    val xFraction: Float,
    val yFraction: Float,
    val radiusFactor: Float,
    val alpha: Float,
    val isFourPoint: Boolean,
)

@Immutable
private data class ShootingStarSpec(
    val startX: Float,
    val startY: Float,
    val lengthFactor: Float,
    val angleRad: Float,
    val alpha: Float,
)

@Immutable
private data class TyndallBeamSpec(
    val angleOffsetDeg: Float,
    val widthFactor: Float,
    val lengthFactor: Float,
    val alpha: Float,
)

@Immutable
private data class ParticleSpec(
    val xFraction: Float,
    val yFraction: Float,
    val sizeFactor: Float,
    val alpha: Float,
    val rotationDeg: Float,
)

@Immutable
private data class ArtworkSceneSpec(
    val palette: AnimePalette,
    val archetype: CompositionArchetype,
    val celestialXFraction: Float,
    val celestialYFraction: Float,
    val celestialScale: Float,
    val horizonBias: Float,
    val hasTyndallBeams: Boolean,
    val clouds: List<CloudClusterSpec>,
    val mountains: List<MountainRidgeSpec>,
    val stars: List<StarSpec>,
    val shootingStars: List<ShootingStarSpec>,
    val beams: List<TyndallBeamSpec>,
    val particles: List<ParticleSpec>,
    val waterGlintSeed: Int,
)

private data class ResponsiveLayout(
    val width: Float,
    val height: Float,
    val minDim: Float,
    val aspectRatio: Float,
    val horizonY: Float,
    val celestialCenter: Offset,
    val celestialRadius: Float,
)

private fun mixSeed(seed: Int): Int {
    var h = seed xor 0x5BF03635
    h = (h xor (h ushr 16)) * 0x45D9F3B
    h = (h xor (h ushr 16)) * 0x45D9F3B
    h = h xor (h ushr 16)
    return h
}

private fun floorMod(value: Int, modulus: Int): Int {
    val rem = value % modulus
    return if (rem < 0) rem + modulus else rem
}

/** Use the generated lower scene, not the application's theme, for floating chrome. */
internal fun artworkDockIsDark(seed: Int): Boolean {
    val scene = buildSceneSpec(seed)
    val color = when (scene.archetype) {
        CompositionArchetype.LAKESIDE_REFLECTION, CompositionArchetype.COASTAL_HORIZON -> scene.palette.waterBottom
        CompositionArchetype.CLOUD_SEA_PEAKS -> scene.palette.cloudBody
        CompositionArchetype.ROLLING_HILLS_BEAMS -> scene.palette.mountainNear
    }
    return isDarkBackdrop(color)
}

private fun buildSceneSpec(seed: Int): ArtworkSceneSpec {
    val palette = ANIME_PALETTES[floorMod(seed, ANIME_PALETTES.size)]
    val rng = Random(mixSeed(seed))

    val archetype = when (palette.id) {
        "golden_meadow" -> {
            if (rng.nextFloat() < 0.7f) CompositionArchetype.ROLLING_HILLS_BEAMS
            else CompositionArchetype.LAKESIDE_REFLECTION
        }
        "citrus_coast" -> {
            if (rng.nextFloat() < 0.7f) CompositionArchetype.COASTAL_HORIZON
            else CompositionArchetype.LAKESIDE_REFLECTION
        }
        else -> {
            val all = CompositionArchetype.entries
            all[floorMod(mixSeed(seed + 17), all.size)]
        }
    }

    val placeLeft = rng.nextBoolean()
    val celestialX = if (placeLeft) 0.22f + rng.nextFloat() * 0.16f else 0.62f + rng.nextFloat() * 0.16f
    val celestialY = when (archetype) {
        CompositionArchetype.COASTAL_HORIZON -> 0.34f + rng.nextFloat() * 0.16f
        CompositionArchetype.CLOUD_SEA_PEAKS -> 0.20f + rng.nextFloat() * 0.14f
        else -> 0.22f + rng.nextFloat() * 0.18f
    }
    val celestialScale = 0.065f + rng.nextFloat() * 0.03f
    val horizonBias = (rng.nextFloat() - 0.5f) * 0.06f
    val hasTyndallBeams = !palette.isNightOrTwilight || rng.nextFloat() < 0.55f

    val cloudCount = 5 + rng.nextInt(3)
    val clouds = List(cloudCount) { idx ->
        val isFg = idx >= cloudCount - 2
        val baseX = (idx + 0.5f) / cloudCount + (rng.nextFloat() - 0.5f) * 0.18f
        val baseY = if (isFg) 0.36f + rng.nextFloat() * 0.16f else 0.18f + rng.nextFloat() * 0.28f
        val puffCount = if (isFg) 4 + rng.nextInt(3) else 6 + rng.nextInt(4)
        val offsetsX = mutableListOf<Float>()
        val offsetsY = mutableListOf<Float>()
        val radii = mutableListOf<Float>()

        for (p in 0 until puffCount) {
            val t = if (puffCount <= 1) 0f else (p.toFloat() / (puffCount - 1)) * 2f - 1f
            val dome = 1f - t * t * 0.72f
            offsetsX.add(t * (1.15f + rng.nextFloat() * 0.35f))
            offsetsY.add(-dome * (0.45f + rng.nextFloat() * 0.45f) + (rng.nextFloat() - 0.5f) * 0.18f)
            radii.add((0.42f + dome * 0.55f) * (0.82f + rng.nextFloat() * 0.32f))
        }
        CloudClusterSpec(
            xFraction = baseX.coerceIn(0.05f, 0.95f),
            yFraction = baseY,
            scale = if (isFg) 0.09f + rng.nextFloat() * 0.05f else 0.11f + rng.nextFloat() * 0.08f,
            puffCount = puffCount,
            puffOffsetsX = offsetsX,
            puffOffsetsY = offsetsY,
            puffRadii = radii,
            isForeground = isFg,
        )
    }

    val mountains = List(3) { layer ->
        val segments = 6 + layer * 2
        val heights = List(segments + 1) { i ->
            val edgeDamp = if (archetype == CompositionArchetype.COASTAL_HORIZON) {
                val distFromCenter = abs(i.toFloat() / segments - 0.5f) * 2f
                0.15f + distFromCenter * distFromCenter * 0.85f
            } else {
                0.45f + 0.55f * sin(i.toFloat() / segments * PI).toFloat()
            }
            (0.18f + rng.nextFloat() * 0.82f) * edgeDamp
        }
        MountainRidgeSpec(
            layerIndex = layer,
            heightScale = when (layer) {
                0 -> 0.22f
                1 -> 0.16f
                else -> 0.10f
            },
            baseDropFraction = when (layer) {
                0 -> -0.02f
                1 -> 0.01f
                else -> 0.045f
            },
            controlHeights = heights,
        )
    }

    val starCount = if (palette.isNightOrTwilight) 46 else 12
    val stars = List(starCount) { idx ->
        StarSpec(
            xFraction = rng.nextFloat(),
            yFraction = rng.nextFloat() * 0.62f,
            radiusFactor = 0.0022f + rng.nextFloat() * 0.0045f,
            alpha = 0.35f + rng.nextFloat() * 0.65f,
            isFourPoint = idx < (if (palette.isNightOrTwilight) 9 else 3),
        )
    }

    val shootingStarCount = if (palette.isNightOrTwilight) 1 + rng.nextInt(2) else 0
    val shootingStars = List(shootingStarCount) {
        val fromLeft = rng.nextBoolean()
        ShootingStarSpec(
            startX = if (fromLeft) 0.12f + rng.nextFloat() * 0.45f else 0.45f + rng.nextFloat() * 0.42f,
            startY = 0.08f + rng.nextFloat() * 0.24f,
            lengthFactor = 0.14f + rng.nextFloat() * 0.14f,
            angleRad = if (fromLeft) (0.42f + rng.nextFloat() * 0.25f) else (2.45f + rng.nextFloat() * 0.25f),
            alpha = 0.65f + rng.nextFloat() * 0.3f,
        )
    }

    val beamCount = 4 + rng.nextInt(3)
    val beams = List(beamCount) { idx ->
        TyndallBeamSpec(
            angleOffsetDeg = -28f + idx * (56f / max(1, beamCount - 1)) + (rng.nextFloat() - 0.5f) * 6f,
            widthFactor = 0.055f + rng.nextFloat() * 0.07f,
            lengthFactor = 0.85f + rng.nextFloat() * 0.45f,
            alpha = 0.07f + rng.nextFloat() * 0.09f,
        )
    }

    val particleCount = when (palette.particleStyle) {
        ParticleStyle.SNOW_FLAKES -> 28
        ParticleStyle.FIREFLIES -> 22
        ParticleStyle.SAKURA_PETALS -> 18
        ParticleStyle.BOKEH_LIGHT -> 16
    }
    val particles = List(particleCount) {
        val yMin = if (palette.particleStyle == ParticleStyle.FIREFLIES) 0.42f else 0.08f
        ParticleSpec(
            xFraction = rng.nextFloat(),
            yFraction = yMin + rng.nextFloat() * (0.94f - yMin),
            sizeFactor = 0.007f + rng.nextFloat() * 0.022f,
            alpha = 0.22f + rng.nextFloat() * 0.58f,
            rotationDeg = rng.nextFloat() * 360f,
        )
    }

    return ArtworkSceneSpec(
        palette = palette,
        archetype = archetype,
        celestialXFraction = celestialX,
        celestialYFraction = celestialY,
        celestialScale = celestialScale,
        horizonBias = horizonBias,
        hasTyndallBeams = hasTyndallBeams,
        clouds = clouds,
        mountains = mountains,
        stars = stars,
        shootingStars = shootingStars,
        beams = beams,
        particles = particles,
        waterGlintSeed = mixSeed(seed + 99),
    )
}

private fun computeResponsiveLayout(
    size: Size,
    aspectRatio: Float,
    scene: ArtworkSceneSpec,
): ResponsiveLayout {
    val minDim = min(size.width, size.height)
    val baseHorizon = when {
        aspectRatio < 0.85f -> 0.67f
        aspectRatio > 1.55f -> 0.70f
        else -> 0.64f
    }
    val horizonY = (size.height * (baseHorizon + scene.horizonBias))
        .coerceIn(size.height * 0.54f, size.height * 0.78f)
    val celestialX = size.width * scene.celestialXFraction
    val celestialY = (horizonY * (0.34f + scene.celestialYFraction * 0.85f))
        .coerceIn(size.height * 0.14f, horizonY - minDim * 0.08f)
    val celestialRadius = (minDim * scene.celestialScale).coerceAtLeast(6f)

    return ResponsiveLayout(
        width = size.width,
        height = size.height,
        minDim = minDim,
        aspectRatio = aspectRatio,
        horizonY = horizonY,
        celestialCenter = Offset(celestialX, celestialY),
        celestialRadius = celestialRadius,
    )
}

private fun DrawScope.drawSkyBackdrop(
    scene: ArtworkSceneSpec,
    layout: ResponsiveLayout,
) {
    val p = scene.palette
    val horizonStop = (layout.horizonY / layout.height).coerceIn(0.45f, 0.85f)

    drawRect(
        brush = Brush.verticalGradient(
            0.0f to p.skyTop,
            horizonStop * 0.42f to p.skyUpperMid,
            horizonStop * 0.78f to p.skyLowerMid,
            horizonStop to p.skyHorizon,
            1.0f to p.waterBottom,
        ),
        topLeft = Offset.Zero,
        size = size,
    )

    val bloomRadius = max(layout.width, layout.height) * 0.78f
    drawCircle(
        brush = Brush.radialGradient(
            0.0f to p.celestialHalo.copy(alpha = if (p.isNightOrTwilight) 0.34f else 0.44f),
            0.35f to p.skyHorizon.copy(alpha = 0.18f),
            1.0f to Color.Transparent,
            center = layout.celestialCenter,
            radius = bloomRadius.coerceAtLeast(1f),
        ),
        radius = bloomRadius,
        center = layout.celestialCenter,
    )

    val mistBandHeight = layout.height * 0.24f
    drawRect(
        brush = Brush.verticalGradient(
            0.0f to Color.Transparent,
            0.55f to p.skyHorizon.copy(alpha = 0.42f),
            1.0f to Color.Transparent,
            startY = layout.horizonY - mistBandHeight * 0.7f,
            endY = layout.horizonY + mistBandHeight * 0.5f,
        ),
        topLeft = Offset(0f, layout.horizonY - mistBandHeight * 0.7f),
        size = Size(layout.width, mistBandHeight * 1.2f),
    )
}

private fun DrawScope.drawNightSkyDetails(
    scene: ArtworkSceneSpec,
    layout: ResponsiveLayout,
    path: Path,
) {
    val p = scene.palette
    val nebulaCenter = Offset(layout.width * 0.52f, layout.horizonY * 0.44f)
    val nebulaRadius = max(layout.width, layout.height) * 0.55f
    drawCircle(
        brush = Brush.radialGradient(
            0.0f to p.accentSparkle.copy(alpha = 0.12f),
            0.5f to p.skyLowerMid.copy(alpha = 0.08f),
            1.0f to Color.Transparent,
            center = nebulaCenter,
            radius = nebulaRadius.coerceAtLeast(1f),
        ),
        radius = nebulaRadius,
        center = nebulaCenter,
    )

    scene.stars.forEach { star ->
        val sx = star.xFraction * layout.width
        val sy = star.yFraction * layout.horizonY
        val r = (layout.minDim * star.radiusFactor).coerceAtLeast(1.1f)
        val starColor = p.accentSparkle.copy(alpha = star.alpha)

        if (star.isFourPoint) {
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to starColor.copy(alpha = star.alpha * 0.55f),
                    1.0f to Color.Transparent,
                    center = Offset(sx, sy),
                    radius = (r * 4.5f).coerceAtLeast(1f),
                ),
                radius = r * 4.5f,
                center = Offset(sx, sy),
            )
            val arm = r * 3.2f
            path.reset()
            path.moveTo(sx, sy - arm)
            path.quadraticTo(sx, sy, sx + arm, sy)
            path.quadraticTo(sx, sy, sx, sy + arm)
            path.quadraticTo(sx, sy, sx - arm, sy)
            path.quadraticTo(sx, sy, sx, sy - arm)
            path.close()
            drawPath(path = path, color = starColor)
        } else {
            drawCircle(color = starColor, radius = r, center = Offset(sx, sy))
        }
    }

    scene.shootingStars.forEach { meteor ->
        val start = Offset(meteor.startX * layout.width, meteor.startY * layout.horizonY)
        val len = layout.minDim * meteor.lengthFactor
        val end = Offset(start.x + cos(meteor.angleRad) * len, start.y + sin(meteor.angleRad) * len)
        drawLine(
            brush = Brush.linearGradient(
                0.0f to Color.Transparent,
                0.7f to p.accentSparkle.copy(alpha = meteor.alpha * 0.65f),
                1.0f to Color.White.copy(alpha = meteor.alpha),
                start = start,
                end = end,
            ),
            start = start,
            end = end,
            strokeWidth = (layout.minDim * 0.0038f).coerceAtLeast(1.2f),
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = Color.White.copy(alpha = meteor.alpha),
            radius = (layout.minDim * 0.0055f).coerceAtLeast(1.6f),
            center = end,
        )
    }
}

private fun DrawScope.drawCelestialBody(
    scene: ArtworkSceneSpec,
    layout: ResponsiveLayout,
    path: Path,
) {
    val p = scene.palette
    val center = layout.celestialCenter
    val r = layout.celestialRadius

    drawCircle(
        brush = Brush.radialGradient(
            0.0f to p.celestialHalo.copy(alpha = 0.65f),
            0.42f to p.celestialHalo.copy(alpha = 0.22f),
            1.0f to Color.Transparent,
            center = center,
            radius = (r * 4.4f).coerceAtLeast(1f),
        ),
        radius = r * 4.4f,
        center = center,
    )
    drawCircle(
        brush = Brush.radialGradient(
            0.0f to p.celestialCore.copy(alpha = 0.92f),
            0.65f to p.celestialHalo.copy(alpha = 0.45f),
            1.0f to Color.Transparent,
            center = center,
            radius = (r * 1.9f).coerceAtLeast(1f),
        ),
        radius = r * 1.9f,
        center = center,
    )

    when (p.celestialType) {
        CelestialType.SUN,
        CelestialType.FULL_MOON -> {
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to Color.White,
                    0.75f to p.celestialCore,
                    1.0f to p.celestialHalo.copy(alpha = 0.85f),
                    center = center,
                    radius = r.coerceAtLeast(1f),
                ),
                radius = r,
                center = center,
            )
        }
        CelestialType.CRESCENT_MOON -> {
            val moonR = r * 0.95f
            path.reset()
            path.moveTo(center.x + moonR * 0.28f, center.y - moonR * 0.96f)
            path.cubicTo(
                center.x - moonR * 0.92f, center.y - moonR * 0.88f,
                center.x - moonR * 0.92f, center.y + moonR * 0.88f,
                center.x + moonR * 0.28f, center.y + moonR * 0.96f,
            )
            path.cubicTo(
                center.x - moonR * 0.30f, center.y + moonR * 0.62f,
                center.x - moonR * 0.30f, center.y - moonR * 0.62f,
                center.x + moonR * 0.28f, center.y - moonR * 0.96f,
            )
            path.close()
            drawPath(
                path = path,
                brush = Brush.linearGradient(
                    colors = listOf(Color.White, p.celestialCore, p.celestialHalo),
                    start = Offset(center.x - moonR, center.y - moonR),
                    end = Offset(center.x + moonR, center.y + moonR),
                ),
            )
        }
    }
}

private fun DrawScope.drawCloudLayer(
    scene: ArtworkSceneSpec,
    layout: ResponsiveLayout,
    isForeground: Boolean,
) {
    val p = scene.palette
    val cloudList = scene.clouds.filter { it.isForeground == isForeground }
    val alphaFactor = if (isForeground) 0.52f else 0.88f

    cloudList.forEach { cluster ->
        val cx = cluster.xFraction * layout.width
        val cy = cluster.yFraction * layout.horizonY
        val baseUnit = layout.minDim * cluster.scale * if (layout.aspectRatio > 1.5f) 1.15f else 1.0f
        val horizontalStretch = if (layout.aspectRatio > 1.45f) 1.35f else 1.05f

        for (i in 0 until cluster.puffCount) {
            val px = cx + cluster.puffOffsetsX[i] * baseUnit * horizontalStretch
            val py = cy + cluster.puffOffsetsY[i] * baseUnit * 0.68f + baseUnit * 0.22f
            val pr = (cluster.puffRadii[i] * baseUnit * 1.02f).coerceAtLeast(2f)
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to p.cloudShadow.copy(alpha = 0.50f * alphaFactor),
                    0.75f to p.cloudShadow.copy(alpha = 0.22f * alphaFactor),
                    1.0f to Color.Transparent,
                    center = Offset(px, py),
                    radius = pr,
                ),
                radius = pr,
                center = Offset(px, py),
            )
        }

        for (i in 0 until cluster.puffCount) {
            val px = cx + cluster.puffOffsetsX[i] * baseUnit * horizontalStretch
            val py = cy + cluster.puffOffsetsY[i] * baseUnit * 0.72f
            val pr = (cluster.puffRadii[i] * baseUnit).coerceAtLeast(2f)
            drawCircle(
                brush = Brush.verticalGradient(
                    0.0f to p.cloudHighlight.copy(alpha = 0.92f * alphaFactor),
                    0.55f to p.cloudBody.copy(alpha = 0.80f * alphaFactor),
                    1.0f to p.cloudShadow.copy(alpha = 0.35f * alphaFactor),
                    startY = py - pr,
                    endY = py + pr,
                ),
                radius = pr,
                center = Offset(px, py),
            )
        }

        val toLightX = (layout.celestialCenter.x - cx).coerceIn(-1f, 1f)
        for (i in 0 until cluster.puffCount) {
            val px = cx + cluster.puffOffsetsX[i] * baseUnit * horizontalStretch + toLightX * baseUnit * 0.08f
            val py = cy + cluster.puffOffsetsY[i] * baseUnit * 0.72f - baseUnit * 0.12f
            val pr = (cluster.puffRadii[i] * baseUnit * 0.72f).coerceAtLeast(1.5f)
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to p.cloudHighlight.copy(alpha = 0.65f * alphaFactor),
                    0.65f to p.cloudHighlight.copy(alpha = 0.18f * alphaFactor),
                    1.0f to Color.Transparent,
                    center = Offset(px, py),
                    radius = pr,
                ),
                radius = pr,
                center = Offset(px, py),
            )
        }
    }
}

private fun DrawScope.drawTyndallBeams(
    scene: ArtworkSceneSpec,
    layout: ResponsiveLayout,
    path: Path,
) {
    val p = scene.palette
    val origin = layout.celestialCenter
    val maxReach = max(layout.width, layout.height) * 1.15f
    val baseDirectionDeg = if (origin.x < layout.width * 0.5f) 56f else 124f

    scene.beams.forEach { beam ->
        val angleRad = ((baseDirectionDeg + beam.angleOffsetDeg) * PI / 180.0).toFloat()
        val length = maxReach * beam.lengthFactor
        val dirX = cos(angleRad)
        val dirY = sin(angleRad)
        val perpX = -dirY
        val perpY = dirX

        val startHalfW = layout.celestialRadius * 0.38f
        val endHalfW = layout.minDim * beam.widthFactor * 2.2f

        val endCenter = Offset(origin.x + dirX * length, origin.y + dirY * length)
        val p1 = Offset(origin.x + perpX * startHalfW, origin.y + perpY * startHalfW)
        val p2 = Offset(origin.x - perpX * startHalfW, origin.y - perpY * startHalfW)
        val p3 = Offset(endCenter.x - perpX * endHalfW, endCenter.y - perpY * endHalfW)
        val p4 = Offset(endCenter.x + perpX * endHalfW, endCenter.y + perpY * endHalfW)

        path.reset()
        path.moveTo(p1.x, p1.y)
        path.lineTo(p2.x, p2.y)
        path.lineTo(p3.x, p3.y)
        path.lineTo(p4.x, p4.y)
        path.close()

        drawPath(
            path = path,
            brush = Brush.linearGradient(
                0.0f to p.beamColor.copy(alpha = beam.alpha * 1.15f),
                0.45f to p.beamColor.copy(alpha = beam.alpha * 0.55f),
                1.0f to Color.Transparent,
                start = origin,
                end = endCenter,
            ),
        )
    }
}

private fun DrawScope.drawMountainLayers(
    scene: ArtworkSceneSpec,
    layout: ResponsiveLayout,
    path: Path,
) {
    val p = scene.palette
    val aspectHeightFactor = when {
        layout.aspectRatio > 1.55f -> 0.82f
        layout.aspectRatio < 0.82f -> 1.05f
        else -> 0.95f
    }

    scene.mountains.forEach { ridge ->
        if (scene.archetype == CompositionArchetype.COASTAL_HORIZON && ridge.layerIndex == 2) {
            return@forEach
        }

        val ridgeTopColor = when (ridge.layerIndex) {
            0 -> p.mountainFar
            1 -> p.mountainMid
            else -> p.mountainNear
        }
        val ridgeBottomColor = when (ridge.layerIndex) {
            0 -> p.mountainMist.copy(alpha = 0.88f)
            1 -> p.mountainFar.copy(alpha = 0.92f)
            else -> p.mountainNear
        }

        val baseLineY = layout.horizonY + layout.height * ridge.baseDropFraction
        val maxPeakH = layout.height * ridge.heightScale * aspectHeightFactor
        val points = ridge.controlHeights.mapIndexed { i, h ->
            val x = (i.toFloat() / (ridge.controlHeights.size - 1)) * layout.width
            val y = baseLineY - h * maxPeakH
            Offset(x, y)
        }

        buildSmoothRidgePath(
            path = path,
            points = points,
            bottomY = layout.horizonY + layout.height * 0.08f,
        )

        val topY = (baseLineY - maxPeakH).coerceAtLeast(0f)
        val endY = (layout.horizonY + layout.height * 0.08f).coerceAtLeast(topY + 1f)

        drawPath(
            path = path,
            brush = Brush.verticalGradient(
                0.0f to ridgeTopColor,
                0.78f to ridgeBottomColor,
                1.0f to p.mountainMist.copy(alpha = if (ridge.layerIndex == 2) 0.45f else 0.72f),
                startY = topY,
                endY = endY,
            ),
        )

        if (ridge.layerIndex < 2) {
            buildOpenSmoothCurvePath(path, points)
            drawPath(
                path = path,
                color = p.skyHorizon.copy(alpha = if (ridge.layerIndex == 0) 0.30f else 0.16f),
                style = Stroke(width = (layout.minDim * 0.0028f).coerceAtLeast(1f)),
            )
        }
    }
}

private fun DrawScope.drawWaterReflectionAndGlints(
    scene: ArtworkSceneSpec,
    layout: ResponsiveLayout,
) {
    val p = scene.palette
    val waterTopY = layout.horizonY
    val waterHeight = (layout.height - waterTopY).coerceAtLeast(1f)

    drawRect(
        brush = Brush.verticalGradient(
            0.0f to p.skyHorizon.copy(alpha = 0.90f),
            0.18f to p.waterTop,
            1.0f to p.waterBottom,
            startY = waterTopY,
            endY = layout.height,
        ),
        topLeft = Offset(0f, waterTopY),
        size = Size(layout.width, waterHeight),
    )

    val reflectCenterX = layout.celestialCenter.x
    val reflectRadius = layout.minDim * 0.45f
    drawCircle(
        brush = Brush.radialGradient(
            0.0f to p.celestialHalo.copy(alpha = 0.45f),
            0.55f to p.waterTop.copy(alpha = 0.18f),
            1.0f to Color.Transparent,
            center = Offset(reflectCenterX, waterTopY + waterHeight * 0.18f),
            radius = reflectRadius.coerceAtLeast(1f),
        ),
        radius = reflectRadius,
        center = Offset(reflectCenterX, waterTopY + waterHeight * 0.18f),
    )

    val rng = Random(scene.waterGlintSeed)
    val glintRows = (18 + (layout.height / 36f).toInt()).coerceIn(16, 36)
    for (i in 0 until glintRows) {
        val t = (i + 0.5f) / glintRows
        val perspectiveT = t * t
        val y = waterTopY + waterHeight * (0.04f + perspectiveT * 0.90f)
        val spreadWidth = layout.minDim * (0.12f + perspectiveT * 0.36f)
        val segLength = layout.minDim * (0.03f + perspectiveT * 0.11f) * (0.65f + rng.nextFloat() * 0.7f)
        val offsetX = (rng.nextFloat() - 0.5f) * spreadWidth
        val startX = reflectCenterX + offsetX - segLength * 0.5f
        val endX = reflectCenterX + offsetX + segLength * 0.5f
        val strokeW = (layout.minDim * (0.0025f + perspectiveT * 0.0055f)).coerceAtLeast(1f)
        val alpha = (0.78f - perspectiveT * 0.48f) * (0.6f + rng.nextFloat() * 0.4f)

        drawLine(
            brush = Brush.horizontalGradient(
                0.0f to Color.Transparent,
                0.3f to p.waterGlint.copy(alpha = alpha),
                0.7f to p.waterGlint.copy(alpha = alpha),
                1.0f to Color.Transparent,
                startX = startX,
                endX = endX,
            ),
            start = Offset(startX, y),
            end = Offset(endX, y),
            strokeWidth = strokeW,
            cap = StrokeCap.Round,
        )
    }

    drawLine(
        brush = Brush.horizontalGradient(
            0.0f to Color.Transparent,
            0.25f to p.skyHorizon.copy(alpha = 0.55f),
            0.75f to p.skyHorizon.copy(alpha = 0.55f),
            1.0f to Color.Transparent,
        ),
        start = Offset(0f, waterTopY),
        end = Offset(layout.width, waterTopY),
        strokeWidth = (layout.minDim * 0.003f).coerceAtLeast(1f),
    )
}

private fun DrawScope.drawCloudSeaMist(
    scene: ArtworkSceneSpec,
    layout: ResponsiveLayout,
    path: Path,
) {
    val p = scene.palette
    val seaTopY = layout.horizonY - layout.height * 0.03f
    val seaHeight = (layout.height - seaTopY).coerceAtLeast(1f)

    drawRect(
        brush = Brush.verticalGradient(
            0.0f to Color.Transparent,
            0.25f to p.cloudBody.copy(alpha = 0.85f),
            0.72f to p.cloudShadow.copy(alpha = 0.92f),
            1.0f to p.mountainNear.copy(alpha = 0.95f),
            startY = seaTopY,
            endY = layout.height,
        ),
        topLeft = Offset(0f, seaTopY),
        size = Size(layout.width, seaHeight),
    )

    val layers = 3
    for (layer in 0 until layers) {
        val layerT = layer.toFloat() / (layers - 1).coerceAtLeast(1)
        val baseY = layout.horizonY + seaHeight * (0.06f + layerT * 0.45f)
        val waveAmp = layout.height * (0.045f + layerT * 0.025f)
        val segments = if (layout.aspectRatio > 1.4f) 9 else 6
        val pts = List(segments + 1) { i ->
            val x = (i.toFloat() / segments) * layout.width
            val phase = i * 1.15f + layer * 2.1f
            Offset(x, baseY + sin(phase) * waveAmp)
        }
        buildSmoothRidgePath(path, pts, layout.height)
        val topColor = when (layer) {
            0 -> p.cloudHighlight.copy(alpha = 0.82f)
            1 -> p.cloudBody.copy(alpha = 0.88f)
            else -> p.cloudShadow.copy(alpha = 0.85f)
        }
        drawPath(
            path = path,
            brush = Brush.verticalGradient(
                0.0f to topColor,
                1.0f to p.mountainMid.copy(alpha = 0.72f),
                startY = (baseY - waveAmp).coerceAtLeast(0f),
                endY = layout.height,
            ),
        )
    }
}

private fun DrawScope.drawForegroundMeadowHills(
    scene: ArtworkSceneSpec,
    layout: ResponsiveLayout,
    path: Path,
) {
    val p = scene.palette
    val lowerH = (layout.height - layout.horizonY).coerceAtLeast(1f)

    val hill1Points = listOf(
        Offset(0f, layout.horizonY + lowerH * 0.10f),
        Offset(layout.width * 0.28f, layout.horizonY - lowerH * 0.05f),
        Offset(layout.width * 0.62f, layout.horizonY + lowerH * 0.22f),
        Offset(layout.width, layout.horizonY + lowerH * 0.04f),
    )
    buildSmoothRidgePath(path, hill1Points, layout.height)
    drawPath(
        path = path,
        brush = Brush.verticalGradient(
            0.0f to p.mountainMid,
            1.0f to p.mountainNear,
            startY = (layout.horizonY - lowerH * 0.05f).coerceAtLeast(0f),
            endY = layout.height,
        ),
    )

    buildOpenSmoothCurvePath(path, hill1Points)
    drawPath(
        path = path,
        color = p.celestialHalo.copy(alpha = 0.42f),
        style = Stroke(width = (layout.minDim * 0.004f).coerceAtLeast(1.2f)),
    )

    val hill2Points = listOf(
        Offset(0f, layout.horizonY + lowerH * 0.42f),
        Offset(layout.width * 0.35f, layout.horizonY + lowerH * 0.58f),
        Offset(layout.width * 0.72f, layout.horizonY + lowerH * 0.24f),
        Offset(layout.width, layout.horizonY + lowerH * 0.38f),
    )
    buildSmoothRidgePath(path, hill2Points, layout.height)
    drawPath(
        path = path,
        brush = Brush.verticalGradient(
            0.0f to p.mountainNear.copy(alpha = 0.94f),
            1.0f to p.waterBottom,
            startY = layout.horizonY + lowerH * 0.22f,
            endY = layout.height,
        ),
    )

    for (i in 0 until 4) {
        val wy = layout.horizonY + lowerH * (0.28f + i * 0.17f)
        val startX = layout.width * (0.08f + i * 0.14f)
        val endX = (startX + layout.width * 0.34f).coerceAtMost(layout.width * 0.95f)
        path.reset()
        path.moveTo(startX, wy)
        path.cubicTo(
            startX + (endX - startX) * 0.35f, wy - lowerH * 0.06f,
            startX + (endX - startX) * 0.68f, wy + lowerH * 0.05f,
            endX, wy - lowerH * 0.02f,
        )
        drawPath(
            path = path,
            brush = Brush.horizontalGradient(
                0.0f to Color.Transparent,
                0.5f to p.celestialHalo.copy(alpha = 0.28f),
                1.0f to Color.Transparent,
                startX = startX,
                endX = endX,
            ),
            style = Stroke(
                width = (layout.minDim * 0.0032f).coerceAtLeast(1f),
                cap = StrokeCap.Round,
            ),
        )
    }
}

private fun DrawScope.drawAtmosphereParticles(
    scene: ArtworkSceneSpec,
    layout: ResponsiveLayout,
    path: Path,
) {
    val p = scene.palette

    scene.particles.forEach { particle ->
        val px = particle.xFraction * layout.width
        val py = particle.yFraction * layout.height
        val r = (layout.minDim * particle.sizeFactor).coerceAtLeast(1.8f)

        when (p.particleStyle) {
            ParticleStyle.BOKEH_LIGHT -> {
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to p.particleColor.copy(alpha = particle.alpha * 0.72f),
                        0.65f to p.particleColor.copy(alpha = particle.alpha * 0.24f),
                        1.0f to Color.Transparent,
                        center = Offset(px, py),
                        radius = (r * 1.6f).coerceAtLeast(1f),
                    ),
                    radius = r * 1.6f,
                    center = Offset(px, py),
                )
            }
            ParticleStyle.FIREFLIES -> {
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to p.particleColor.copy(alpha = particle.alpha * 0.9f),
                        0.38f to p.particleColor.copy(alpha = particle.alpha * 0.35f),
                        1.0f to Color.Transparent,
                        center = Offset(px, py),
                        radius = (r * 2.1f).coerceAtLeast(1f),
                    ),
                    radius = r * 2.1f,
                    center = Offset(px, py),
                )
                drawCircle(
                    color = Color.White.copy(alpha = particle.alpha * 0.9f),
                    radius = (r * 0.34f).coerceAtLeast(1.1f),
                    center = Offset(px, py),
                )
            }
            ParticleStyle.SNOW_FLAKES -> {
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to Color.White.copy(alpha = particle.alpha * 0.92f),
                        0.6f to p.particleColor.copy(alpha = particle.alpha * 0.45f),
                        1.0f to Color.Transparent,
                        center = Offset(px, py),
                        radius = (r * 0.85f).coerceAtLeast(1f),
                    ),
                    radius = r * 0.85f,
                    center = Offset(px, py),
                )
            }
            ParticleStyle.SAKURA_PETALS -> {
                val petalLen = r * 1.25f
                val petalW = r * 0.72f
                rotate(degrees = particle.rotationDeg, pivot = Offset(px, py)) {
                    path.reset()
                    path.moveTo(px, py - petalLen)
                    path.cubicTo(
                        px + petalW, py - petalLen * 0.5f,
                        px + petalW * 0.85f, py + petalLen * 0.55f,
                        px, py + petalLen,
                    )
                    path.cubicTo(
                        px - petalW * 0.85f, py + petalLen * 0.55f,
                        px - petalW, py - petalLen * 0.5f,
                        px, py - petalLen,
                    )
                    path.close()
                    drawPath(
                        path = path,
                        color = p.particleColor.copy(alpha = particle.alpha * 0.82f),
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawSubtleLensFlare(
    scene: ArtworkSceneSpec,
    layout: ResponsiveLayout,
) {
    val p = scene.palette
    val center = Offset(layout.width * 0.5f, layout.height * 0.5f)
    val axis = Offset(center.x - layout.celestialCenter.x, center.y - layout.celestialCenter.y)
    val flareSpecs = listOf(
        Triple(0.55f, 0.055f, 0.11f),
        Triple(1.12f, 0.085f, 0.08f),
        Triple(1.58f, 0.036f, 0.13f),
    )
    flareSpecs.forEach { (step, radiusFactor, alpha) ->
        val pos = Offset(layout.celestialCenter.x + axis.x * step, layout.celestialCenter.y + axis.y * step)
        val r = (layout.minDim * radiusFactor).coerceAtLeast(2f)
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to p.celestialHalo.copy(alpha = alpha * 0.45f),
                0.78f to p.accentSparkle.copy(alpha = alpha),
                1.0f to Color.Transparent,
                center = pos,
                radius = r,
            ),
            radius = r,
            center = pos,
        )
    }
}

private fun DrawScope.drawAtmosphericFinish(scene: ArtworkSceneSpec) {
    val edgeRadius = max(size.width, size.height) * 0.92f
    drawRect(
        brush = Brush.radialGradient(
            0.0f to Color.Transparent,
            0.68f to Color.Transparent,
            1.0f to scene.palette.skyTop.copy(alpha = 0.18f),
            center = Offset(size.width * 0.5f, size.height * 0.46f),
            radius = edgeRadius.coerceAtLeast(1f),
        ),
        topLeft = Offset.Zero,
        size = size,
    )
}

private fun buildOpenSmoothCurvePath(path: Path, points: List<Offset>) {
    path.reset()
    if (points.isEmpty()) return
    path.moveTo(points.first().x, points.first().y)
    if (points.size == 1) return

    for (i in 0 until points.size - 1) {
        val p0 = points[max(0, i - 1)]
        val p1 = points[i]
        val p2 = points[i + 1]
        val p3 = points[min(points.size - 1, i + 2)]

        val c1x = p1.x + (p2.x - p0.x) / 6f
        val c1y = p1.y + (p2.y - p0.y) / 6f
        val c2x = p2.x - (p3.x - p1.x) / 6f
        val c2y = p2.y - (p3.y - p1.y) / 6f

        path.cubicTo(c1x, c1y, c2x, c2y, p2.x, p2.y)
    }
}

private fun buildSmoothRidgePath(
    path: Path,
    points: List<Offset>,
    bottomY: Float,
) {
    buildOpenSmoothCurvePath(path, points)
    if (points.isEmpty()) return
    path.lineTo(points.last().x, bottomY)
    path.lineTo(points.first().x, bottomY)
    path.close()
}
