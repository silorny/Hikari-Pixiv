/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.design.components

import android.graphics.BlendMode
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.roundToInt
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.chip.CouiChipTabDefaults
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.CouiFloatingShadow
import com.itos.coui.effect.CouiFloatingSurface
import com.itos.coui.effect.LocalCouiContourGlowEnabled
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.effect.couiFabFeedback
import com.itos.coui.effect.couiFloatingSurface
import com.itos.coui.effect.couiToolbarFeedback
import com.itos.coui.effect.rememberCouiSpotlight
import com.itos.coui.floatingactionbutton.CouiFabDefaults
import com.itos.coui.floatingtoolbar.CouiFloatingToolbarDefaults
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.motion.CouiScaleVisibilityState
import com.itos.coui.motion.couiPressMotion
import com.itos.coui.motion.couiTouchMotion
import com.itos.coui.motion.rememberCouiPressMotion
import com.itos.coui.motion.rememberCouiTouchMotion
import com.itos.coui.navigation.CouiNavigationBarDefaults
import com.itos.coui.segmentbutton.CouiSegmentedControlDefaults
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.CouiTopAppBarButtonDefaults

/**
 * COUI 浮动表面（Floating Surface）封装，用于项目自有的自定义 chrome：
 * 搜索框、模式胶囊、详情顶栏按钮与大图查看器。
 *
 * "凝光" is the product word for this combination; the COUI-native
 * decomposition is: floating material + shadow/caustic + contour glow +
 * touch-follow spotlight + COUI press motion.
 *
 * It assembles the same four effects the COUI components use:
 *  - the ordinary shadow + caustic from `CouiTopAppBarButtonDefaults`,
 *  - the floating material sampled from an opaque sibling backdrop,
 *  - the contour edge and the touch-follow spotlight,
 *  - the COUI touch / press motion with its spring rebound.
 *
 * [backdrop] must be an opaque **sibling** source (never a parent of this
 * node), otherwise the render graph becomes cyclic. Screens build one from the
 * flat page colour; because the material only needs a tone, it also keeps the
 * buttons uniform instead of taking on the cover image's colours.
 */
@Composable
fun GlowSurface(
    backdrop: CouiBackdrop,
    dark: Boolean,
    modifier: Modifier = Modifier,
    shape: Shape = CouiCapsuleShape,
    cornerWeight: Float = 1f,
    preset: SpotlightPreset = SpotlightPreset.OpaqueSmall2,
    spotlightBlendMode: BlendMode? = null,
    spotlightIntensity: Float? = null,
    search: Boolean = false,
    /** Pixel radius for the sampled backdrop; 0 keeps the preset (top-bar) blur. */
    blurRadius: Float = 0f,
    /** Light theme only: white frosted glass instead of the grey toolbar tint. */
    whiteMaterial: Boolean = false,
    /** Uses exact COUI FloatingToolbar material/blur/shadow parity when paired with FloatingToolbar. */
    toolbarMaterial: Boolean = false,
    /** Uses exact COUI SegmentedControl live frosted glass material/blur parity when paired next to SegmentedControl. */
    segmentMaterial: Boolean = false,
    /** Non-null paints a coloured FAB material (e.g. the selected mode chip). */
    colored: Color? = null,
    /** Optional tinted border / caustic accent for light pastel surfaces (avoids white rim on pastel fills). */
    contourColor: Color? = null,
    /** Disables outer elevation/caustic drop shadows while preserving surface material and contour. */
    disableShadow: Boolean = false,
    /** Uses COUI's unselected ChipTab shadow preset (no outer shadow) for dense tag groups. */
    chipTabShadow: Boolean = false,
    interactive: Boolean = true,
    cancelSpotlightOnScroll: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    haptic: HapticFeedbackType = HapticFeedbackType.VirtualKey,
    foregroundComposition: Boolean = true,
    /** Set true when [backdrop] is a flat uniform background colour so the chrome base caches cleanly once. */
    staticSurface: Boolean = false,
    /** Optional fixed square size so [staticSurface] hits cache on Frame 1 without BoxWithConstraints. */
    fixedSize: Dp? = null,
    /** Key identifying content that may change measured size (e.g. button label text) on [staticSurface]. */
    contentSizeKey: Any? = null,
    /** Optional COUI scale/alpha/blur visibility state mirroring FloatingToolbar enter/exit motion (live path). */
    scaleVisibility: CouiScaleVisibilityState? = null,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val contour = LocalCouiContourGlowEnabled.current
    val themeTint = CouiTheme.materialTintFor(dark)
    val pageBackground = CouiPageDefaults.themeColors().background
    val fixedSizePx = fixedSize?.let { with(density) { it.roundToPx() } }
    var bounds by remember(fixedSizePx) {
        mutableStateOf(fixedSizePx?.let { IntSize(it, it) } ?: IntSize.Zero)
    }
    val liveSizeRef = remember { LiveSizeRef() }
    if (fixedSizePx != null) {
        liveSizeRef.width = fixedSizePx
        liveSizeRef.height = fixedSizePx
    }
    var fullyInViewport by remember { mutableStateOf(false) }

    var settledSizeKey by remember { mutableStateOf(contentSizeKey) }
    val sizeKeyPending = staticSurface && contentSizeKey != settledSizeKey
    if (staticSurface) {
        LaunchedEffect(contentSizeKey) {
            settledSizeKey = contentSizeKey
        }
    }

    val staticKey = if (staticSurface && bounds.width > 0 && bounds.height > 0) {
        StaticGlowKey(
            width = bounds.width,
            height = bounds.height,
            shapeKey = if (shape === CouiCapsuleShape) "capsule" else shape.toString(),
            dark = dark,
            whiteMaterial = whiteMaterial,
            toolbarMaterial = toolbarMaterial,
            segmentMaterial = segmentMaterial,
            chipTabShadow = chipTabShadow,
            disableShadow = disableShadow,
            coloredArgb = colored?.toArgb() ?: 0,
            hasColored = colored != null,
            contourColorArgb = contourColor?.toArgb() ?: 0,
            hasContourColor = contourColor != null,
            contour = contour,
            blurRadius = blurRadius,
            search = search,
            foregroundComposition = foregroundComposition,
            cornerWeight = cornerWeight,
            themeTintArgb = themeTint.toArgb(),
            pageBackgroundArgb = pageBackground.toArgb(),
            density = density.density,
        )
    } else {
        null
    }
    var capturedChrome by remember(staticKey) {
        mutableStateOf(staticKey?.let { StaticGlowChromeCache.get(it) })
    }
    // Crossfade cached glass+caustic chrome bitmaps when a staticSurface chip changes visual
    // state (e.g., unselected -> selected/followed) at the same size so COUI rims never vanish.
    val visualSignature = if (staticSurface) {
        remember(
            dark,
            whiteMaterial,
            toolbarMaterial,
            segmentMaterial,
            chipTabShadow,
            disableShadow,
            colored,
            contourColor,
        ) {
            listOf(
                dark,
                whiteMaterial,
                toolbarMaterial,
                segmentMaterial,
                chipTabShadow,
                disableShadow,
                colored?.toArgb(),
                contourColor?.toArgb(),
            )
        }
    } else {
        null
    }
    var lastSettledChrome by remember { mutableStateOf<CachedStaticGlowChrome?>(null) }
    var lastSettledSignature by remember { mutableStateOf(visualSignature) }
    var outgoingChrome by remember { mutableStateOf<CachedStaticGlowChrome?>(null) }
    var transitionPending by remember { mutableStateOf(false) }
    val chromeTransition = remember { Animatable(1f) }
    if (staticSurface && sizeKeyPending) {
        outgoingChrome = null
        transitionPending = false
    }
    if (staticSurface && visualSignature != lastSettledSignature) {
        val candidate = lastSettledChrome
        val canCrossfade = !sizeKeyPending &&
            candidate != null &&
            candidate.width == bounds.width &&
            candidate.height == bounds.height
        outgoingChrome = if (canCrossfade) candidate else null
        transitionPending = canCrossfade
        lastSettledSignature = visualSignature
    }
    if (staticSurface &&
        !sizeKeyPending &&
        capturedChrome != null &&
        capturedChrome!!.width == bounds.width &&
        capturedChrome!!.height == bounds.height
    ) {
        lastSettledChrome = capturedChrome
    }
    if (staticSurface) {
        LaunchedEffect(visualSignature) {
            if (outgoingChrome != null) {
                chromeTransition.snapTo(0f)
                transitionPending = false
                chromeTransition.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 1f,
                        stiffness = ((2.0 * PI / 0.2) * (2.0 * PI / 0.2)).toFloat(),
                    ),
                )
                outgoingChrome = null
            } else {
                transitionPending = false
                chromeTransition.snapTo(1f)
            }
        }
    }

    val motion = rememberCouiTouchMotion(interactive)
    val press = rememberCouiPressMotion()
    val interaction = remember { MutableInteractionSource() }
    val (spotlightInput, drawSpotlight) = rememberCouiSpotlight(
        interactive = interactive,
        preset = preset,
        dark = dark,
        intensity = spotlightIntensity,
        blendMode = spotlightBlendMode,
        cancelOnConsumedMove = cancelSpotlightOnScroll,
    )
    val feedback = if (colored != null) {
        Modifier.couiFabFeedback(dark, interaction)
    } else {
        Modifier.couiToolbarFeedback(dark, interaction, interactive)
    }
    val touchMotionModifier = Modifier
        .couiTouchMotion(motion, interactive)
        .then(
            if (cancelSpotlightOnScroll && interactive) {
                Modifier.pointerInput(motion) {
                    awaitPointerEventScope {
                        while (true) {
                            val finalEvent = awaitPointerEvent(PointerEventPass.Final)
                            if (finalEvent.changes.any {
                                    it.isConsumed && it.pressed && it.position != it.previousPosition
                                }
                            ) {
                                motion.release(Offset.Zero)
                            }
                        }
                    }
                }
            } else {
                Modifier
            },
        )
    val borderModifier = if (contourColor != null) {
        Modifier.border(0.9.dp, contourColor.copy(alpha = 0.34f), shape)
    } else {
        Modifier
    }
    val clickModifier = glowClickModifier(
        interactive = interactive,
        interaction = interaction,
        onClick = onClick?.let { touchAction(haptic, it) },
        onLongClick = onLongClick,
    )

    // Unified staticSurface tree keeps GlowInteractiveBox mounted in slot 0 across cached and
    // uncached states, measures content FIRST so chrome matches width on Frame 1, and guards
    // crossfades strictly by matching (width, height).
    if (staticSurface) {
        val cachedEntry = if (!sizeKeyPending) capturedChrome else null
        val useCached = cachedEntry != null
        val activeOutgoing = outgoingChrome
        val transitionT = if (transitionPending) 0f else chromeTransition.value.coerceIn(0f, 1f)

        val capsule = bounds.width != bounds.height ||
            (bounds == IntSize.Zero && shape === CouiCapsuleShape && fixedSizePx == null)
        val toolbarStyle = if (!useCached && toolbarMaterial) CouiFloatingToolbarDefaults.style(dark) else null
        val actionGlassStyle = if (!useCached && toolbarMaterial) CouiNavigationBarDefaults.transparentActionStyle(dark) else null
        val material = if (!useCached) {
            remember(dark, capsule, search, colored, contourColor, themeTint, density, blurRadius, whiteMaterial, toolbarMaterial, segmentMaterial, toolbarStyle) {
                when {
                    toolbarStyle != null -> {
                        toolbarStyle.material.copy(
                            strokeType = if (capsule) 1 else 2,
                            extension = with(density) { 4.dp.roundToPx() },
                            blurRadius = if (blurRadius > 0f) blurRadius else toolbarStyle.material.blurRadius,
                        )
                    }

                    segmentMaterial -> {
                        val base = CouiSegmentedControlDefaults.material(dark).copy(themeTint = themeTint)
                        if (blurRadius > 0f) base.copy(blurRadius = blurRadius) else base
                    }

                    whiteMaterial && !dark && colored == null -> {
                        CouiTopAppBarButtonDefaults.material(false, capsule, search = search).copy(
                            firstColor = Color(0xCCFFFFFF),
                            firstBlendMode = BlendMode.SRC_OVER,
                            secondColor = Color(0x33FFFFFF),
                            secondBlendMode = BlendMode.OVERLAY,
                            blurRadius = if (blurRadius > 0f) blurRadius else 20f,
                            edgeAlpha = 0.7f,
                            innerGlowAlpha = 0.12f,
                            index = 2,
                            extension = with(density) { 4.dp.roundToPx() },
                            themeTint = Color.Transparent,
                        )
                    }

                    colored != null -> {
                        val base = CouiFabDefaults.material(
                            colored,
                            dark,
                            extension = with(density) { 4.dp.roundToPx() },
                        )
                        val tinted = if (contourColor != null) {
                            base.copy(
                                secondColor = Color.Transparent,
                                edgeAlpha = 0f,
                                innerGlowAlpha = 0f,
                            )
                        } else {
                            base
                        }
                        if (blurRadius > 0f) tinted.copy(blurRadius = blurRadius) else tinted
                    }

                    else -> {
                        CouiTopAppBarButtonDefaults.material(dark, capsule, search = search).copy(
                            index = 2,
                            extension = with(density) { 4.dp.roundToPx() },
                            themeTint = themeTint,
                            blurRadius = if (blurRadius > 0f) blurRadius else 0f,
                        )
                    }
                }
            }
        } else {
            null
        }
        val shadow = if (!useCached) {
            remember(dark, capsule, search, colored, contourColor, chipTabShadow, disableShadow, density, contour, toolbarMaterial, toolbarStyle, actionGlassStyle) {
                if (disableShadow) {
                    CouiChipTabDefaults.shadow(
                        dark = dark,
                        density = density.density,
                        checkedFraction = 0f,
                        caustic = false,
                    )
                } else if (segmentMaterial) {
                    CouiFloatingShadow(0f, Color.Transparent, 0f, 0f, 0f, Color.Transparent, Rect.Zero, 0f)
                } else if (toolbarStyle != null) {
                    if (capsule) toolbarStyle.shadow else checkNotNull(actionGlassStyle).shadow
                } else if (colored != null) {
                    CouiFabDefaults.shadow(contourColor ?: colored, density.density, contour)
                } else if (chipTabShadow) {
                    CouiChipTabDefaults.shadow(
                        dark = dark,
                        density = density.density,
                        checkedFraction = 0f,
                        caustic = contour,
                    )
                } else {
                    CouiTopAppBarButtonDefaults.shadow(
                        dark = dark,
                        capsule = capsule,
                        density = density.density,
                        contour = contour,
                        search = search,
                    )
                }
            }
        } else {
            null
        }
        val hasOuterShadow = shadow != null && (shadow.elevation > 0f || (contour && shadow.causticColor.alpha > 0f))
        val padH = if (!useCached) with(density) { (if (hasOuterShadow) 40.dp else 8.dp).roundToPx() } else 0
        val padTop = if (!useCached) with(density) { (if (hasOuterShadow) 36.dp else 8.dp).roundToPx() } else 0
        val padBottom = if (!useCached) with(density) { (if (hasOuterShadow) 48.dp else 12.dp).roundToPx() } else 0

        val viewportTrackModifier = if (!useCached) {
            Modifier.onGloballyPositioned { coords ->
                if (!coords.isAttached) {
                    fullyInViewport = false
                } else {
                    val viewport = coords.localBoundingBoxOf(coords.findRootCoordinates(), false)
                    fullyInViewport =
                        viewport.left <= 0f &&
                        viewport.top <= 0f &&
                        viewport.right >= coords.size.width.toFloat() &&
                        viewport.bottom >= coords.size.height.toFloat()
                }
            }
        } else {
            Modifier
        }

        val chromeDrawModifier = Modifier.drawBehind {
            val drawW = size.width.roundToInt()
            val drawH = size.height.roundToInt()
            val canCrossfade = activeOutgoing != null &&
                transitionT < 1f &&
                activeOutgoing.width == drawW &&
                activeOutgoing.height == drawH
            if (canCrossfade) {
                val outAlpha = ((1f - transitionT) * 1.4f).coerceIn(0f, 1f)
                if (outAlpha > 0f) {
                    drawImage(
                        activeOutgoing.bitmap,
                        dstOffset = IntOffset(-activeOutgoing.padH, -activeOutgoing.padTop),
                        alpha = outAlpha,
                    )
                }
            }
            if (cachedEntry != null && cachedEntry.width == drawW && cachedEntry.height == drawH) {
                drawImage(
                    cachedEntry.bitmap,
                    dstOffset = IntOffset(-cachedEntry.padH, -cachedEntry.padTop),
                    alpha = if (canCrossfade) transitionT else 1f,
                )
            }
        }

        Layout(
            modifier = modifier
                .onSizeChanged { newSize ->
                    if (fixedSizePx == null) {
                        bounds = newSize
                    }
                    val outgoing = outgoingChrome
                    if (outgoing != null && (outgoing.width != newSize.width || outgoing.height != newSize.height)) {
                        outgoingChrome = null
                        transitionPending = false
                    }
                }
                .then(viewportTrackModifier),
            content = {
                // Slot 0: Always mounted so press/touch motion state is never discarded.
                GlowInteractiveBox(
                    fillWidth = false,
                    fillHeight = false,
                    interactive = interactive,
                    cancelSpotlightOnScroll = cancelSpotlightOnScroll,
                    motion = motion,
                    press = press,
                    shape = shape,
                    touchMotionModifier = touchMotionModifier,
                    spotlightInput = spotlightInput,
                    borderModifier = borderModifier,
                    drawSpotlight = drawSpotlight,
                    feedback = feedback,
                    clickModifier = clickModifier,
                    chromeModifier = chromeDrawModifier,
                    contentAlignment = contentAlignment,
                    content = content,
                )
                // Slot 1: Live COUI chrome capture wrapper when no matching bitmap is cached.
                if (!useCached && material != null && shadow != null) {
                    val renderer = remember { CouiFloatingRenderer.standalone() }
                    val emptyContentLayer = rememberGraphicsLayer()
                    val captureLayer = rememberGraphicsLayer()
                    if (staticKey != null && fullyInViewport && !sizeKeyPending) {
                        LaunchedEffect(staticKey, fullyInViewport, sizeKeyPending) {
                            // Capture only once the pill is completely inside the root viewport so
                            // CouiFloatingSurfaces never clips off-screen or half-visible regions.
                            withFrameNanos { }
                            repeat(8) {
                                withFrameNanos { }
                                val expectedW = bounds.width + padH * 2
                                val expectedH = bounds.height + padTop + padBottom
                                val bmp = runCatching { captureLayer.toImageBitmap() }.getOrNull()
                                if (bmp != null &&
                                    bmp.width == expectedW &&
                                    bmp.height == expectedH &&
                                    hasVisibleChromePixels(bmp, padH, padTop, bounds.width, bounds.height)
                                ) {
                                    val cached = CachedStaticGlowChrome(bmp, bounds.width, bounds.height, padH, padTop)
                                    StaticGlowChromeCache.put(staticKey, cached)
                                    capturedChrome = cached
                                    return@LaunchedEffect
                                }
                            }
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val totalH = liveSizeRef.height + padTop + padBottom
                                transformOrigin = TransformOrigin(
                                    pivotFractionX = 0.5f,
                                    pivotFractionY = if (totalH > 0) (padTop + liveSizeRef.height * 0.5f) / totalH else 0.5f,
                                )
                                translationX = motion.translationX.value
                                translationY = motion.translationY.value
                                scaleX = motion.scaleX.value + press.scale.value - 1f
                                scaleY = motion.scaleY.value + press.scale.value - 1f
                                val canCrossfade = activeOutgoing != null &&
                                    transitionT < 1f &&
                                    activeOutgoing.width == liveSizeRef.width &&
                                    activeOutgoing.height == liveSizeRef.height
                                alpha = if (canCrossfade) transitionT.coerceAtLeast(0.01f) else 1f
                            }
                            .drawWithContent {
                                val cw = size.width.roundToInt()
                                val ch = size.height.roundToInt()
                                if (cw > 0 && ch > 0) {
                                    captureLayer.record(size = IntSize(cw, ch)) {
                                        this@drawWithContent.drawContent()
                                    }
                                    drawLayer(captureLayer)
                                }
                            },
                    ) {
                        Layout(
                            content = {
                                Box(
                                    Modifier.couiFloatingSurface(
                                        backdrop = backdrop,
                                        renderer = renderer,
                                        material = material,
                                        shadow = shadow,
                                        shape = shape,
                                        contentLayer = emptyContentLayer,
                                        contourGlowEnabled = contour,
                                        foregroundComposition = foregroundComposition,
                                    ) {
                                        CouiFloatingSurface(
                                            bounds = Rect(
                                                Offset.Zero,
                                                Size(liveSizeRef.width.toFloat(), liveSizeRef.height.toFloat()),
                                            ),
                                            scaleX = 1f,
                                            scaleY = 1f,
                                            cornerWeight = if (segmentMaterial) 1f else cornerWeight,
                                        )
                                    },
                                )
                            },
                        ) { innerMeasurables, innerConstraints ->
                            val boxW = (innerConstraints.maxWidth - padH * 2).coerceAtLeast(0)
                            val boxH = (innerConstraints.maxHeight - padTop - padBottom).coerceAtLeast(0)
                            val p = innerMeasurables.first().measure(Constraints.fixed(boxW, boxH))
                            layout(innerConstraints.maxWidth, innerConstraints.maxHeight) {
                                p.place(padH, padTop)
                            }
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val childConstraints = if (fixedSizePx != null) {
                Constraints.fixed(fixedSizePx, fixedSizePx)
            } else {
                constraints
            }
            val contentPlaceable = measurables[0].measure(childConstraints)
            val w = contentPlaceable.width
            val h = contentPlaceable.height
            liveSizeRef.width = w
            liveSizeRef.height = h
            val chromePlaceable = if (measurables.size > 1 && w > 0 && h > 0) {
                measurables[1].measure(Constraints.fixed(w + padH * 2, h + padTop + padBottom))
            } else {
                null
            }
            layout(w, h) {
                chromePlaceable?.place(-padH, -padTop)
                contentPlaceable.place(0, 0)
            }
        }
        return
    }

    val toolbarStyle = if (toolbarMaterial) CouiFloatingToolbarDefaults.style(dark) else null
    val actionGlassStyle = if (toolbarMaterial) CouiNavigationBarDefaults.transparentActionStyle(dark) else null
    // Wide surfaces are capsules, square ones are circles; this also drives the
    // material's stroke type the same way TopAppBarButton decides it.
    val capsule = bounds.width != bounds.height
    val material = remember(dark, capsule, search, colored, contourColor, themeTint, density, blurRadius, whiteMaterial, toolbarMaterial, segmentMaterial, toolbarStyle) {
        when {
            toolbarStyle != null -> {
                toolbarStyle.material.copy(
                    strokeType = if (capsule) 1 else 2,
                    extension = with(density) { 4.dp.roundToPx() },
                    blurRadius = if (blurRadius > 0f) blurRadius else toolbarStyle.material.blurRadius,
                )
            }

            segmentMaterial -> {
                val base = CouiSegmentedControlDefaults.material(dark).copy(themeTint = themeTint)
                if (blurRadius > 0f) base.copy(blurRadius = blurRadius) else base
            }

            whiteMaterial && !dark && colored == null -> {
                // Match the white glass of the standard COUI top bar: an almost
                // opaque white frost over the blurred backdrop, not a grey tint.
                CouiTopAppBarButtonDefaults.material(false, capsule, search = search).copy(
                    firstColor = Color(0xCCFFFFFF),
                    firstBlendMode = BlendMode.SRC_OVER,
                    secondColor = Color(0x33FFFFFF),
                    secondBlendMode = BlendMode.OVERLAY,
                    blurRadius = if (blurRadius > 0f) blurRadius else 20f,
                    edgeAlpha = 0.7f,
                    innerGlowAlpha = 0.12f,
                    index = 2,
                    extension = with(density) { 4.dp.roundToPx() },
                    themeTint = Color.Transparent,
                )
            }

            colored != null -> {
                val base = CouiFabDefaults.material(
                    colored,
                    dark,
                    extension = with(density) { 4.dp.roundToPx() },
                )
                val tinted = if (contourColor != null) {
                    // Pastel light-theme pills turn white under CouiFloatingShader's overlay rim;
                    // suppress the white shader rim and paint the explicit tinted border below.
                    base.copy(
                        secondColor = Color.Transparent,
                        edgeAlpha = 0f,
                        innerGlowAlpha = 0f,
                    )
                } else {
                    base
                }
                if (blurRadius > 0f) tinted.copy(blurRadius = blurRadius) else tinted
            }

            else -> {
                CouiTopAppBarButtonDefaults.material(dark, capsule, search = search).copy(
                    index = 2,
                    extension = with(density) { 4.dp.roundToPx() },
                    themeTint = themeTint,
                    blurRadius = if (blurRadius > 0f) blurRadius else 0f,
                )
            }
        }
    }
    val shadow = remember(dark, capsule, search, colored, contourColor, chipTabShadow, disableShadow, density, contour, toolbarMaterial, toolbarStyle, actionGlassStyle) {
        if (disableShadow) {
            CouiChipTabDefaults.shadow(
                dark = dark,
                density = density.density,
                checkedFraction = 0f,
                caustic = false,
            )
        } else if (segmentMaterial) {
            CouiFloatingShadow(0f, Color.Transparent, 0f, 0f, 0f, Color.Transparent, Rect.Zero, 0f)
        } else if (toolbarStyle != null) {
            if (capsule) toolbarStyle.shadow else checkNotNull(actionGlassStyle).shadow
        } else if (colored != null) {
            CouiFabDefaults.shadow(contourColor ?: colored, density.density, contour)
        } else if (chipTabShadow) {
            CouiChipTabDefaults.shadow(
                dark = dark,
                density = density.density,
                checkedFraction = 0f,
                caustic = contour,
            )
        } else {
            CouiTopAppBarButtonDefaults.shadow(
                dark = dark,
                capsule = capsule,
                density = density.density,
                contour = contour,
                search = search,
            )
        }
    }

    val renderer = remember { CouiFloatingRenderer.standalone() }
    val contentLayer = rememberGraphicsLayer()

    BoxWithConstraints(
        modifier
            .onSizeChanged { bounds = it }
            .couiFloatingSurface(
                backdrop = backdrop,
                renderer = renderer,
                material = material,
                shadow = shadow,
                shape = shape,
                contentLayer = contentLayer,
                contourGlowEnabled = contour,
                foregroundComposition = foregroundComposition,
            ) {
                val visScale = scaleVisibility?.scale?.value ?: 1f
                val visAlpha = scaleVisibility?.alpha?.value?.coerceIn(0f, 1f) ?: 1f
                val visPresent = scaleVisibility?.isPresent ?: true
                CouiFloatingSurface(
                    bounds = Rect(
                        Offset(motion.translationX.value, motion.translationY.value),
                        Size(bounds.width.toFloat(), bounds.height.toFloat()),
                    ),
                    scaleX = (motion.scaleX.value + press.scale.value - 1f) * visScale,
                    scaleY = (motion.scaleY.value + press.scale.value - 1f) * visScale,
                    cornerWeight = if (segmentMaterial) 1f else cornerWeight,
                    alpha = visAlpha,
                    visible = visPresent && bounds.width > 0 && bounds.height > 0,
                )
            },
    ) {
        GlowInteractiveBox(
            fillWidth = constraints.hasFixedWidth,
            fillHeight = constraints.hasFixedHeight,
            interactive = interactive,
            cancelSpotlightOnScroll = cancelSpotlightOnScroll,
            motion = motion,
            press = press,
            shape = shape,
            touchMotionModifier = touchMotionModifier,
            spotlightInput = spotlightInput,
            borderModifier = borderModifier,
            drawSpotlight = drawSpotlight,
            feedback = feedback,
            clickModifier = clickModifier,
            scaleVisibility = scaleVisibility,
            recordContentModifier = Modifier.drawWithContent {
                if (scaleVisibility != null) {
                    contentLayer.pivotOffset = Offset(size.width / 2f, size.height / 2f)
                    contentLayer.renderEffect = scaleVisibility.foregroundBlurEffect
                }
                contentLayer.record { this@drawWithContent.drawContent() }
            },
            contentAlignment = contentAlignment,
            content = content,
        )
    }
}

@Composable
private fun GlowInteractiveBox(
    fillWidth: Boolean,
    fillHeight: Boolean,
    interactive: Boolean,
    cancelSpotlightOnScroll: Boolean,
    motion: com.itos.coui.motion.CouiTouchMotion,
    press: com.itos.coui.motion.CouiPressMotion,
    shape: Shape,
    touchMotionModifier: Modifier,
    spotlightInput: Modifier,
    borderModifier: Modifier,
    drawSpotlight: (androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit)?,
    feedback: Modifier,
    clickModifier: Modifier,
    chromeModifier: Modifier = Modifier,
    recordContentModifier: Modifier = Modifier,
    scaleVisibility: CouiScaleVisibilityState? = null,
    contentAlignment: Alignment,
    content: @Composable BoxScope.() -> Unit,
) {
    // A plain Box measures children with minimum constraints zeroed; fill whichever axis the caller fixed.
    Box(
        Modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
            .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier)
            .graphicsLayer {
                val visScale = scaleVisibility?.scale?.value ?: 1f
                translationX = motion.translationX.value
                translationY = motion.translationY.value
                scaleX = (motion.scaleX.value + press.scale.value - 1f) * visScale
                scaleY = (motion.scaleY.value + press.scale.value - 1f) * visScale
            }
            .then(touchMotionModifier)
            .couiPressMotion(press, interactive, cancelOnConsumedMove = cancelSpotlightOnScroll)
            .then(chromeModifier)
            .then(spotlightInput)
            .then(recordContentModifier)
            .clip(shape)
            .then(borderModifier)
            .drawBehind { drawSpotlight?.invoke(this) }
            .then(feedback)
            .then(clickModifier),
        contentAlignment = contentAlignment,
        content = content,
    )
}

private fun glowClickModifier(
    interactive: Boolean,
    interaction: MutableInteractionSource,
    onClick: (() -> Unit)?,
    onLongClick: (() -> Unit)?,
): Modifier {
    if (!interactive || (onClick == null && onLongClick == null)) return Modifier
    if (onLongClick != null) {
        return Modifier.combinedClickable(
            interactionSource = interaction,
            indication = null,
            role = Role.Button,
            onClick = { onClick?.invoke() },
            onLongClick = onLongClick,
        )
    }
    return Modifier.clickable(
        interactionSource = interaction,
        indication = null,
        role = Role.Button,
        onClick = onClick ?: return Modifier,
    )
}

private data class StaticGlowKey(
    val width: Int,
    val height: Int,
    val shapeKey: String,
    val dark: Boolean,
    val whiteMaterial: Boolean,
    val toolbarMaterial: Boolean,
    val segmentMaterial: Boolean,
    val chipTabShadow: Boolean,
    val disableShadow: Boolean,
    val coloredArgb: Int,
    val hasColored: Boolean,
    val contourColorArgb: Int,
    val hasContourColor: Boolean,
    val contour: Boolean,
    val blurRadius: Float,
    val search: Boolean,
    val foregroundComposition: Boolean,
    val cornerWeight: Float,
    val themeTintArgb: Int,
    val pageBackgroundArgb: Int,
    val density: Float,
)

private class LiveSizeRef(var width: Int = 0, var height: Int = 0)

private data class CachedStaticGlowChrome(
    val bitmap: ImageBitmap,
    val width: Int,
    val height: Int,
    val padH: Int,
    val padTop: Int,
)

private object StaticGlowChromeCache {
    private val cache = LruCache<StaticGlowKey, CachedStaticGlowChrome>(96)
    fun get(key: StaticGlowKey): CachedStaticGlowChrome? = cache[key]
    fun put(key: StaticGlowKey, entry: CachedStaticGlowChrome) {
        cache.put(key, entry)
    }
}

private fun hasVisibleChromePixels(
    bitmap: ImageBitmap,
    padH: Int,
    padTop: Int,
    width: Int,
    height: Int,
): Boolean {
    if (bitmap.width <= 0 || bitmap.height <= 0 || width <= 0 || height <= 0) return false
    val pixel = IntArray(1)
    val cy = (padTop + height / 2).coerceIn(0, bitmap.height - 1)
    val leftX = (padH + (width / 5).coerceAtLeast(1)).coerceIn(0, bitmap.width - 1)
    val centerX = (padH + width / 2).coerceIn(0, bitmap.width - 1)
    val rightX = (padH + (width * 4 / 5).coerceAtMost(width - 1)).coerceIn(0, bitmap.width - 1)
    val topY = (padTop + 2).coerceIn(0, bitmap.height - 1)
    val bottomY = (padTop + (height - 3).coerceAtLeast(0)).coerceIn(0, bitmap.height - 1)
    return runCatching {
        listOf(
            centerX to cy,
            leftX to cy,
            rightX to cy,
            centerX to topY,
            centerX to bottomY,
        ).all { (px, py) ->
            bitmap.readPixels(pixel, startX = px, startY = py, width = 1, height = 1)
            (pixel[0] ushr 24) != 0
        }
    }.getOrDefault(false)
}

/**
 * Floating chrome follows the surface behind it, not the app theme: the viewer
 * sits on a black canvas even in light mode, so its chrome must use the dark
 * material.
 */
fun isDarkBackdrop(color: Color): Boolean = color.luminance() < 0.5f
