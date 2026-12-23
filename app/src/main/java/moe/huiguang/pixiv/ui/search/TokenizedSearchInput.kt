/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.search

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.inputmethod.InputMethodManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect as ComposeRenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import com.itos.coui.icons.CouiIcons
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.effect.CouiFloatingMaterial
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.CouiFloatingShadow
import com.itos.coui.effect.CouiFloatingSurface
import com.itos.coui.effect.LocalCouiContourGlowEnabled
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.effect.couiFloatingPair
import com.itos.coui.effect.couiFloatingSurface
import com.itos.coui.effect.couiToolbarFeedback
import com.itos.coui.effect.rememberCouiSpotlight
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.motion.couiPressMotion
import com.itos.coui.motion.couiTouchMotion
import com.itos.coui.motion.rememberCouiPressMotion
import com.itos.coui.motion.rememberCouiTouchMotion
import com.itos.coui.search.CouiSearchBarDefaults
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiPresets
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.CouiTopAppBarButtonDefaults
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.SearchMode
import moe.huiguang.pixiv.data.search.MultiTagQuery
import moe.huiguang.pixiv.data.search.SearchTagToken
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.GlowSurface
import moe.huiguang.pixiv.design.components.PillColorTransitionStiffness
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.icons.LucideThin

internal const val TOKEN_SENTINEL = '\u200B'
private val TAG_WHITESPACE = Regex("\\s+")

/**
 * Pure immutable snapshot for an inline tokenized tag-bubble + draft search input.
 *
 * When [tokens] is non-empty, [fieldValue] stores a leading [TOKEN_SENTINEL] so
 * Android IME backspaces at index 0 always fire `onValueChange`, enabling reliable
 * two-step highlight-then-delete bubble removal across all soft keyboards.
 */
internal data class TokenizedSearchSnapshot(
    val tokens: List<SearchTagToken> = emptyList(),
    val fieldValue: TextFieldValue = TextFieldValue(""),
    val armedDeleteIndex: Int? = null,
) {
    /** Visible draft typed by the user after all committed tag bubbles. */
    val draftText: String
        get() = if (tokens.isNotEmpty()) {
            fieldValue.text.removePrefix(TOKEN_SENTINEL.toString())
        } else {
            fieldValue.text
        }

    val isEmpty: Boolean
        get() = tokens.isEmpty() && draftText.isEmpty()

    fun combinedQuery(): String = MultiTagQuery.combineQuery(tokens, draftText)

    companion object {
        fun fromDraftAndTokens(
            tokens: List<SearchTagToken>,
            draft: String,
            armedDeleteIndex: Int? = null,
            cursorAtEnd: Boolean = true,
        ): TokenizedSearchSnapshot {
            val rawText = if (tokens.isNotEmpty()) "$TOKEN_SENTINEL$draft" else draft
            val cursor = if (cursorAtEnd) {
                rawText.length
            } else if (tokens.isNotEmpty()) {
                1
            } else {
                0
            }
            return TokenizedSearchSnapshot(
                tokens = tokens,
                fieldValue = TextFieldValue(rawText, TextRange(cursor)),
                armedDeleteIndex = armedDeleteIndex?.takeIf { it in tokens.indices },
            )
        }

        /** Seeds input from an active search query + mode (e.g. clicking top-bar search). */
        fun fromExistingQuery(query: String, mode: SearchMode): TokenizedSearchSnapshot {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return TokenizedSearchSnapshot()
            return if (mode != SearchMode.KEYWORD) {
                fromDraftAndTokens(
                    tokens = MultiTagQuery.parseTokens(trimmed),
                    draft = "",
                    cursorAtEnd = true,
                )
            } else {
                fromDraftAndTokens(
                    tokens = emptyList(),
                    draft = trimmed,
                    cursorAtEnd = true,
                )
            }
        }
    }
}

/**
 * Pure state-transition engine for [TokenizedSearchSnapshot], tested directly in JUnit.
 */
internal object TokenizedSearchReducer {

    fun onFieldValueChange(
        current: TokenizedSearchSnapshot,
        incoming: TextFieldValue,
        commitOnSpace: Boolean,
    ): TokenizedSearchSnapshot {
        // Two-step backspace ONLY when genuine deletion stripped TOKEN_SENTINEL (leaving draft intact).
        // Never treat IME composing/replacement over index 0 as a Backspace delete.
        val sentinelMissing = current.tokens.isNotEmpty() && !incoming.text.startsWith(TOKEN_SENTINEL)
        val deletedOnlySentinel = sentinelMissing &&
            incoming.text.length < current.fieldValue.text.length &&
            incoming.text == current.draftText
        if (deletedOnlySentinel) {
            val remaining = incoming.text
            val armed = current.armedDeleteIndex
            return if (armed == null) {
                TokenizedSearchSnapshot.fromDraftAndTokens(
                    tokens = current.tokens,
                    draft = remaining,
                    armedDeleteIndex = current.tokens.lastIndex,
                    cursorAtEnd = false,
                )
            } else {
                val updatedTokens = current.tokens.filterIndexed { i, _ -> i != armed }
                TokenizedSearchSnapshot.fromDraftAndTokens(
                    tokens = updatedTokens,
                    draft = remaining,
                    armedDeleteIndex = null,
                    cursorAtEnd = false,
                )
            }
        }

        val cleanDraft = if (current.tokens.isNotEmpty()) {
            incoming.text.trimStart(TOKEN_SENTINEL)
        } else {
            incoming.text
        }
        val offsetShift = if (current.tokens.isNotEmpty() && !sentinelMissing) 1 else 0
        val selStart = (incoming.selection.start - offsetShift).coerceIn(0, cleanDraft.length)
        val selEnd = (incoming.selection.end - offsetShift).coerceIn(0, cleanDraft.length)

        if (commitOnSpace && cleanDraft.any { it.isWhitespace() }) {
            val split = MultiTagQuery.splitDraftOnSpace(cleanDraft)
            if (split != null && split.first.isNotEmpty()) {
                val merged = mergeTokens(current.tokens, split.first)
                return TokenizedSearchSnapshot.fromDraftAndTokens(
                    tokens = merged,
                    draft = split.second,
                    armedDeleteIndex = null,
                    cursorAtEnd = true,
                )
            } else if (cleanDraft.isBlank()) {
                return TokenizedSearchSnapshot.fromDraftAndTokens(
                    tokens = current.tokens,
                    draft = "",
                    armedDeleteIndex = null,
                    cursorAtEnd = true,
                )
            }
        }

        val finalText = if (current.tokens.isNotEmpty()) "$TOKEN_SENTINEL$cleanDraft" else cleanDraft
        val minOffset = if (current.tokens.isNotEmpty()) 1 else 0
        val mappedStart = (selStart + minOffset).coerceIn(minOffset, finalText.length)
        val mappedEnd = (selEnd + minOffset).coerceIn(minOffset, finalText.length)
        val mappedComposition = incoming.composition?.let { comp ->
            val compStart = (comp.start - offsetShift).coerceIn(0, cleanDraft.length) + minOffset
            val compEnd = (comp.end - offsetShift).coerceIn(0, cleanDraft.length) + minOffset
            TextRange(compStart, compEnd)
        }
        return TokenizedSearchSnapshot(
            tokens = current.tokens,
            fieldValue = incoming.copy(
                text = finalText,
                selection = TextRange(mappedStart, mappedEnd),
                composition = mappedComposition,
            ),
            armedDeleteIndex = null,
        )
    }

    fun appendBubble(
        current: TokenizedSearchSnapshot,
        rawTag: String,
        excluded: Boolean? = null,
    ): TokenizedSearchSnapshot {
        val cleanTag = rawTag.trim().trimStart('#').replace(TAG_WHITESPACE, "_")
        if (cleanTag.isEmpty()) return current
        val inferExcluded = excluded ?: current.draftText.trimStart().startsWith("-")
        val nextToken = SearchTagToken(tag = cleanTag, excluded = inferExcluded)
        val merged = mergeTokens(current.tokens, listOf(nextToken))
        return TokenizedSearchSnapshot.fromDraftAndTokens(
            tokens = merged,
            draft = "",
            armedDeleteIndex = null,
            cursorAtEnd = true,
        )
    }

    fun toggleExclusion(current: TokenizedSearchSnapshot, index: Int): TokenizedSearchSnapshot {
        if (index !in current.tokens.indices) return current
        val updated = current.tokens.mapIndexed { i, token ->
            if (i == index) token.nextCondition() else token
        }
        return current.copy(tokens = updated, armedDeleteIndex = null)
    }

    fun removeToken(current: TokenizedSearchSnapshot, index: Int): TokenizedSearchSnapshot {
        if (index !in current.tokens.indices) return current
        val updated = current.tokens.filterIndexed { i, _ -> i != index }
        return TokenizedSearchSnapshot.fromDraftAndTokens(
            tokens = updated,
            draft = current.draftText,
            armedDeleteIndex = null,
            cursorAtEnd = true,
        )
    }

    private fun mergeTokens(
        existing: List<SearchTagToken>,
        additions: List<SearchTagToken>,
    ): List<SearchTagToken> {
        val out = existing.toMutableList()
        for (item in additions) {
            val idx = out.indexOfFirst { it.tag.equals(item.tag, ignoreCase = true) }
            if (idx >= 0) {
                out[idx] = item
            } else {
                out += item
            }
        }
        return out
    }
}

@Stable
internal class TokenizedSearchState internal constructor(
    initial: TokenizedSearchSnapshot = TokenizedSearchSnapshot(),
    initialScope: SearchMode = SearchMode.TAG,
) {
    var snapshot by mutableStateOf(initial)
    var scope by mutableStateOf(initialScope.takeUnless { it == SearchMode.KEYWORD } ?: SearchMode.TAG)
    var lastChanged by mutableStateOf<SearchTagToken?>(null)
        private set

    fun cycleScope() {
        scope = when (scope) {
            SearchMode.TAG -> SearchMode.EXACT
            SearchMode.EXACT -> SearchMode.TITLE
            SearchMode.TITLE -> SearchMode.ALL
            else -> SearchMode.TAG
        }
    }

    val tokens: List<SearchTagToken> get() = snapshot.tokens
    val draftText: String get() = snapshot.draftText
    val armedDeleteIndex: Int? get() = snapshot.armedDeleteIndex

    fun handleFieldChange(incoming: TextFieldValue, commitOnSpace: Boolean) {
        snapshot = TokenizedSearchReducer.onFieldValueChange(snapshot, incoming, commitOnSpace)
        lastChanged = null
    }

    fun appendBubble(tag: String, excluded: Boolean? = null) {
        snapshot = TokenizedSearchReducer.appendBubble(snapshot, tag, excluded)
        lastChanged = null
    }

    fun toggleExclusion(index: Int) {
        snapshot = TokenizedSearchReducer.toggleExclusion(snapshot, index)
        lastChanged = tokens.getOrNull(index)
    }

    fun removeToken(index: Int) {
        snapshot = TokenizedSearchReducer.removeToken(snapshot, index)
        lastChanged = null
    }

    fun initFromExisting(query: String, mode: SearchMode) {
        snapshot = TokenizedSearchSnapshot.fromExistingQuery(query, mode)
        scope = mode.takeUnless { it == SearchMode.KEYWORD } ?: SearchMode.TAG
        lastChanged = null
    }

    fun clearAll() {
        snapshot = TokenizedSearchSnapshot()
        lastChanged = null
    }

    companion object {
        val Saver: Saver<TokenizedSearchState, Any> = listSaver(
            save = { state ->
                val snap = state.snapshot
                val encodedTokens = snap.tokens.map { token ->
                    MultiTagQuery.formatTokens(listOf(token))
                }
                listOf(encodedTokens, snap.draftText, snap.armedDeleteIndex ?: -1, state.scope.key)
            },
            restore = { saved ->
                @Suppress("UNCHECKED_CAST")
                val rawTokens = saved.getOrNull(0) as? List<String> ?: emptyList()
                val tokens = MultiTagQuery.parseTokens(rawTokens.joinToString(" "))
                val draft = saved.getOrNull(1) as? String ?: ""
                val armed = (saved.getOrNull(2) as? Int)?.takeIf { it in tokens.indices }
                TokenizedSearchState(
                    TokenizedSearchSnapshot.fromDraftAndTokens(
                        tokens = tokens,
                        draft = draft,
                        armedDeleteIndex = armed,
                        cursorAtEnd = true,
                    ),
                    initialScope = SearchMode.fromKey(saved.getOrNull(3) as? String ?: "tag"),
                )
            },
        )
    }
}

private object SentinelVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (text.text.isEmpty() || text.text[0] != TOKEN_SENTINEL) {
            return TransformedText(text, OffsetMapping.Identity)
        }
        val stripped = text.subSequence(1, text.length)
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int =
                (offset - 1).coerceIn(0, stripped.length)

            override fun transformedToOriginal(offset: Int): Int =
                (offset + 1).coerceIn(1, text.length)
        }
        return TransformedText(stripped, mapping)
    }
}

/**
 * Spring animation channel matching COUI's spring parameters (`response`, `bounce`),
 * preserving in-flight velocity when retargeted during expand/collapse gestures.
 */
@Stable
private class SearchSpringChannel(
    initial: Float,
    private val scope: CoroutineScope,
    private val onSettled: () -> Unit = {},
) {
    private val anim = Animatable(initial)
    private var activeJob: Job? = null

    val value: Float get() = anim.value
    val isRunning: Boolean get() = anim.isRunning

    fun animateTo(target: Float, response: Float, bounce: Float) {
        val dampingRatio = (1f - bounce).coerceAtLeast(0.1f)
        val stiffness = ((2.0 * PI / response) * (2.0 * PI / response)).toFloat()
        val carryVelocity = anim.velocity
        activeJob?.cancel()
        activeJob = scope.launch {
            anim.animateTo(
                targetValue = target,
                initialVelocity = carryVelocity,
                animationSpec = spring(
                    dampingRatio = dampingRatio,
                    stiffness = stiffness,
                    visibilityThreshold = 0.5f,
                ),
            )
            onSettled()
        }
    }

    fun snapTo(target: Float) {
        activeJob?.cancel()
        activeJob = null
        scope.launch {
            anim.snapTo(target)
        }
    }

    fun dispose() {
        activeJob?.cancel()
        activeJob = null
    }
}

@Composable
private fun rememberSearchPairModifier(
    enabled: Boolean,
    backdrop: CouiBackdrop,
    renderer: CouiFloatingRenderer?,
    materials: List<CouiFloatingMaterial>,
    shadows: List<CouiFloatingShadow>,
    shapes: List<Shape>,
    contentLayers: List<GraphicsLayer>,
    contourGlowEnabled: Boolean,
    lights: List<(DrawScope.() -> Unit)?>,
    surfaces: () -> List<CouiFloatingSurface>,
): Modifier = if (enabled && Build.VERSION.SDK_INT >= 34 && renderer != null) {
    Modifier.couiFloatingPair(
        backdrop = backdrop,
        renderer = renderer,
        materials = materials,
        shadows = shadows,
        shapes = shapes,
        contentLayers = contentLayers,
        contourGlowEnabled = contourGlowEnabled,
        drawOrder = listOf(1, 0),
        foregroundComposition = true,
        beforeContent = { index, path ->
            val node = surfaces()[index]
            val draw = lights[index]
            if (draw != null && node.visible && node.bounds.width > 0f && node.bounds.height > 0f) {
                val rInset = (size.width - node.bounds.right).coerceAtLeast(0f)
                val bInset = (size.height - node.bounds.bottom).coerceAtLeast(0f)
                inset(
                    node.bounds.left.coerceAtLeast(0f),
                    node.bounds.top.coerceAtLeast(0f),
                    rInset,
                    bInset,
                ) {
                    withTransform({ scale(node.scaleX, node.scaleY, center) }) {
                        clipPath(path) { draw() }
                    }
                }
            }
        },
        surfaces = surfaces,
    )
} else {
    Modifier
}

/**
 * Full-fidelity COUI search capsule paired with its metaball Cancel capsule for [SearchTab].
 * Uses COUI `CouiFloatingRenderer.pair()`, `couiFloatingPair` (`systemMaterial` + `shadow(search = true)`),
 * `SpotlightPreset.OpaqueMedium2`, `couiTouchMotion` / `couiPressMotion`, and AndroidX spring physics,
 * while hosting inline `#tag` bubbles and sentinel-backed two-step Backspace inside the input field.
 */
@Composable
internal fun TokenizedSearchBar(
    state: TokenizedSearchState,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    placeholder: String,
    cancelText: String,
    clearDescription: String,
    backdrop: CouiBackdrop,
    dark: Boolean,
    commitOnSpace: Boolean,
    focusPending: Boolean,
    onFocused: () -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shadowProgress: Float = 1f,
) {
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val cancelStyle = rememberCouiTextStyle(CouiTextKind.TopBar).copy(
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
    )
    val cancelColors = CouiSearchBarDefaults.colors(dark)
    val textMeasurer = rememberTextMeasurer()
    val cancelWidthPx = remember(cancelText, cancelStyle, density, textMeasurer) {
        with(density) {
            (textMeasurer.measure(cancelText, cancelStyle, maxLines = 1).size.width +
                2 * CouiSearchBarDefaults.cancelPadding.roundToPx())
                .coerceAtMost(CouiSearchBarDefaults.cancelMaxWidth.roundToPx())
        }
    }
    val surfaceHeightPx = with(density) { CouiSearchBarDefaults.surfaceHeight.roundToPx() }
    val gapPx = with(density) { CouiSearchBarDefaults.cancelGap.roundToPx() }
    var boundsSize by remember { mutableStateOf(IntSize.Zero) }

    val springScope = rememberCoroutineScope()
    val currentExpanded by rememberUpdatedState(expanded)
    var active by remember { mutableStateOf(expanded) }
    var springRunning by remember { mutableStateOf(false) }
    var lastTarget by remember { mutableStateOf(expanded) }
    lateinit var widthSpring: SearchSpringChannel
    lateinit var cancelSpring: SearchSpringChannel
    val updateMotion = {
        springRunning = widthSpring.isRunning || cancelSpring.isRunning
        if (!currentExpanded && !springRunning) {
            active = false
        }
    }
    widthSpring = remember { SearchSpringChannel(if (expanded) 1000f else 0f, springScope, updateMotion) }
    cancelSpring = remember { SearchSpringChannel(if (expanded) 1000f else 0f, springScope, updateMotion) }

    SideEffect {
        if (expanded != lastTarget) {
            lastTarget = expanded
            val target = if (expanded) 1000f else 0f
            if (expanded) active = true
            springRunning = true
            widthSpring.animateTo(target, response = 0.5f, bounce = 0.25f)
            cancelSpring.animateTo(target, response = 0.5f, bounce = 0.25f)
        }
    }
    DisposableEffect(widthSpring, cancelSpring) {
        onDispose {
            widthSpring.dispose()
            cancelSpring.dispose()
        }
    }

    val widthProgress = widthSpring.value / 1000f
    val cancelProgress = cancelSpring.value / 1000f

    val shape = CouiSearchBarDefaults.shape
    val contour = LocalCouiContourGlowEnabled.current
    val themeTint = CouiTheme.materialTintFor(dark)
    val renderer = if (Build.VERSION.SDK_INT >= 34) remember { CouiFloatingRenderer.pair() } else null
    val bodyLayer = rememberGraphicsLayer()
    val cancelLayer = rememberGraphicsLayer()

    val bodySource = remember { MutableInteractionSource() }
    val cancelSource = remember { MutableInteractionSource() }
    val bodyTouch = rememberCouiTouchMotion(enabled)
    val bodyPress = rememberCouiPressMotion()
    val cancelTouch = rememberCouiTouchMotion(enabled && expanded && !springRunning)
    val cancelPress = rememberCouiPressMotion()
    val (bodyLightInput, bodyLight) = rememberCouiSpotlight(enabled, SpotlightPreset.OpaqueMedium2, dark)
    val (cancelLightInput, cancelLight) = rememberCouiSpotlight(enabled && expanded, SpotlightPreset.OpaqueMedium2, dark)

    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val fieldHaptics = LocalHapticFeedback.current
    val triggerCancel = {
        if (enabled && expanded) {
            fieldHaptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
            keyboard?.hide()
            focusManager.clearFocus(force = true)
            onExpandedChange(false)
        }
    }

    fun bodySurface(): CouiFloatingSurface {
        if (boundsSize.width <= 0 || boundsSize.height <= 0) {
            return CouiFloatingSurface(Rect.Zero, visible = false)
        }
        val w = (boundsSize.width - (cancelWidthPx + gapPx) * widthProgress).roundToInt().coerceAtLeast(1).toFloat()
        val y = ((boundsSize.height - surfaceHeightPx) / 2).toFloat()
        val bodyX = if (rtl) boundsSize.width - w else 0f
        return CouiFloatingSurface(
            bounds = Rect(
                left = bodyX + bodyTouch.translationX.value,
                top = y + bodyTouch.translationY.value,
                right = bodyX + bodyTouch.translationX.value + w,
                bottom = y + bodyTouch.translationY.value + surfaceHeightPx,
            ),
            scaleX = bodyTouch.scaleX.value + bodyPress.scale.value - 1f,
            scaleY = bodyTouch.scaleY.value + bodyPress.scale.value - 1f,
            cornerWeight = 1f,
        )
    }

    fun cancelSurface(): CouiFloatingSurface {
        if (boundsSize.width <= 0 || boundsSize.height <= 0) {
            return CouiFloatingSurface(Rect.Zero, visible = false)
        }
        val f = cancelProgress
        val y = ((boundsSize.height - surfaceHeightPx) / 2).toFloat()
        val cancelX = if (rtl) 0f else boundsSize.width - cancelWidthPx.toFloat()
        val translation = 20f * (1f - f) * if (rtl) -1f else 1f
        val scale = (0.5f + 0.5f * f).coerceAtLeast(0.001f)
        return CouiFloatingSurface(
            bounds = Rect(
                left = cancelX + translation + cancelTouch.translationX.value,
                top = y + cancelTouch.translationY.value,
                right = cancelX + translation + cancelTouch.translationX.value + cancelWidthPx,
                bottom = y + cancelTouch.translationY.value + surfaceHeightPx,
            ),
            scaleX = scale * (cancelTouch.scaleX.value + cancelPress.scale.value - 1f),
            scaleY = scale * (cancelTouch.scaleY.value + cancelPress.scale.value - 1f),
            cornerWeight = 1f,
            alpha = (f / 0.2f).coerceIn(0f, 1f),
            visible = active,
        )
    }

    val drop = shadowProgress.coerceIn(0f, 1f)
    val baseShadow = CouiTopAppBarButtonDefaults.shadow(
        dark = dark,
        capsule = true,
        density = density.density,
        contour = contour,
        search = true,
        alphaScale = drop,
    )
    val pairShadow = baseShadow.copy(
        causticColor = baseShadow.causticColor.copy(alpha = baseShadow.causticColor.alpha * drop),
    )
    val material = CouiTopAppBarButtonDefaults.systemMaterial(dark, true).copy(
        extension = with(density) { 4.dp.roundToPx() },
        themeTint = themeTint,
    )
    val pairModifier = rememberSearchPairModifier(
        enabled = true,
        backdrop = backdrop,
        renderer = renderer,
        materials = listOf(material.copy(index = 1), material),
        shadows = listOf(pairShadow, pairShadow),
        shapes = listOf(shape, shape),
        contentLayers = listOf(bodyLayer, cancelLayer),
        contourGlowEnabled = contour,
        lights = listOf(bodyLight, cancelLight),
        surfaces = { listOf(bodySurface(), cancelSurface()) },
    )

    Layout(
        modifier = modifier
            .fillMaxWidth()
            .height(CouiSearchBarDefaults.height)
            .padding(horizontal = CouiSearchBarDefaults.horizontalMargin)
            .onSizeChanged { boundsSize = it }
            .then(pairModifier),
        content = {
            val recordBody = if (renderer != null) {
                Modifier.drawWithContent { bodyLayer.record { this@drawWithContent.drawContent() } }
            } else {
                Modifier
                    .background(cancelColors.fallbackBackground, shape)
                    .clip(shape)
                    .drawWithContent {
                        bodyLight?.invoke(this)
                        drawContent()
                    }
            }
            Box(
                Modifier
                    .graphicsLayer {
                        val node = bodySurface()
                        translationX = bodyTouch.translationX.value
                        translationY = bodyTouch.translationY.value
                        scaleX = node.scaleX
                        scaleY = node.scaleY
                    }
                    .couiTouchMotion(bodyTouch, enabled)
                    .couiPressMotion(bodyPress, enabled && !expanded && !springRunning)
                    .then(bodyLightInput)
                    .then(recordBody)
                    .clip(shape)
                    .couiToolbarFeedback(dark, bodySource, enabled && !expanded)
                    .then(
                        if (!expanded) {
                            Modifier
                                .semantics { contentDescription = placeholder }
                                .clickable(bodySource, null, enabled = enabled, role = Role.Button) {
                                    fieldHaptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    onExpandedChange(true)
                                }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                TokenizedSearchInputRow(
                    state = state,
                    placeholder = placeholder,
                    clearDescription = clearDescription,
                    dark = dark,
                    enabled = enabled,
                    active = expanded,
                    commitOnSpace = commitOnSpace,
                    focusPending = focusPending,
                    onFocused = onFocused,
                    onSearch = onSearch,
                )
            }

            val recordCancel = if (renderer != null) {
                Modifier.drawWithContent { cancelLayer.record { this@drawWithContent.drawContent() } }
            } else {
                Modifier
                    .background(cancelColors.fallbackBackground, shape)
                    .clip(shape)
                    .drawWithContent {
                        cancelLight?.invoke(this)
                        drawContent()
                    }
            }
            Box(
                Modifier
                    .width(with(density) { cancelWidthPx.toDp() })
                    .height(CouiSearchBarDefaults.surfaceHeight)
                    .graphicsLayer {
                        val node = cancelSurface()
                        translationX = node.bounds.left - (if (rtl) 0f else boundsSize.width - cancelWidthPx.toFloat())
                        translationY = cancelTouch.translationY.value
                        scaleX = node.scaleX
                        scaleY = node.scaleY
                        alpha = if (renderer != null) node.alpha else cancelProgress.coerceIn(0f, 1f)
                    }
                    .couiTouchMotion(cancelTouch, enabled && expanded && !springRunning)
                    .couiPressMotion(cancelPress, enabled && expanded)
                    .then(cancelLightInput)
                    .then(recordCancel)
                    .clip(shape)
                    .couiToolbarFeedback(dark, cancelSource, enabled && expanded)
                    .clickable(
                        interactionSource = cancelSource,
                        indication = null,
                        enabled = enabled && expanded,
                        role = Role.Button,
                        onClick = triggerCancel,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                val fg = cancelColors.foreground
                val textAlpha = (fg.alpha * 255f * cancelProgress.coerceIn(0f, 1f)).roundToInt() / 255f
                val blur = (1f - cancelProgress).coerceAtLeast(0f) * 30f
                BasicText(
                    text = cancelText,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.graphicsLayer {
                        renderEffect = if (Build.VERSION.SDK_INT >= 31 && blur > 0f) {
                            AndroidRenderEffect.createBlurEffect(
                                blur,
                                blur,
                                Shader.TileMode.DECAL,
                            ).asComposeRenderEffect()
                        } else {
                            null
                        }
                    },
                    style = cancelStyle.copy(color = fg.copy(alpha = textAlpha)),
                )
            }
        },
    ) { children, constraints ->
        val w = (constraints.maxWidth - (cancelWidthPx + gapPx) * widthProgress).roundToInt().coerceAtLeast(1)
        val body = children[0].measure(Constraints.fixed(w, surfaceHeightPx))
        val button = children[1].measure(Constraints.fixed(cancelWidthPx, surfaceHeightPx))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val y = (constraints.maxHeight - surfaceHeightPx) / 2
            if (active && cancelProgress > 0f) {
                button.placeRelative(constraints.maxWidth - cancelWidthPx, y, zIndex = 1f)
            }
            body.placeRelative(0, y)
        }
    }
}

/**
 * COUI top-bar morphing search control for [SearchResultsScreen]:
 * - Resting state: renders title slot, floating circular Search button, and trailing actions (`…`);
 * - Expanding/Active state: morphs the floating Search circle leftward via COUI spring physics
 *   to fill the full top-bar width beside the left back button using `CouiFloatingRenderer.standalone()`
 *   + `couiFloatingSurface` (`systemMaterial` + `shadow(search = true)` + specular spotlight).
 */
@Composable
internal fun TokenizedResultsSearchBar(
    expanded: Boolean,
    onExpand: () -> Unit,
    onSearch: () -> Unit,
    state: TokenizedSearchState,
    placeholder: String,
    clearDescription: String,
    searchDescription: String,
    backdrop: CouiBackdrop,
    dark: Boolean,
    commitOnSpace: Boolean,
    focusPending: Boolean,
    onFocused: () -> Unit,
    titleContent: @Composable () -> Unit,
    moreActionContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val colors = CouiSearchBarDefaults.colors(dark)
    val surfaceHeightPx = with(density) { CouiSearchBarDefaults.surfaceHeight.roundToPx() }
    val gapPx = with(density) { 8.dp.roundToPx() }

    val springScope = rememberCoroutineScope()
    val currentExpanded by rememberUpdatedState(expanded)
    var retained by remember { mutableStateOf(expanded) }
    var running by remember { mutableStateOf(false) }
    var lastExpandedTarget by remember { mutableStateOf(expanded) }
    lateinit var searchSpring: SearchSpringChannel
    lateinit var toolbarSpring: SearchSpringChannel
    val updateState = {
        running = searchSpring.isRunning || toolbarSpring.isRunning
        if (!currentExpanded && !running) {
            retained = false
        }
    }
    searchSpring = remember { SearchSpringChannel(if (expanded) 1000f else 0f, springScope, updateState) }
    toolbarSpring = remember { SearchSpringChannel(if (expanded) 0f else 1000f, springScope, updateState) }

    SideEffect {
        if (expanded != lastExpandedTarget) {
            lastExpandedTarget = expanded
            if (expanded) retained = true
            running = true
            searchSpring.animateTo(
                target = if (expanded) 1000f else 0f,
                response = if (expanded) 0.55f else 0.45f,
                bounce = 0.2f,
            )
            toolbarSpring.animateTo(
                target = if (expanded) 0f else 1000f,
                response = if (expanded) 0.40f else 0.50f,
                bounce = if (expanded) 0.3f else 0.2f,
            )
        }
    }
    DisposableEffect(searchSpring, toolbarSpring) {
        onDispose {
            searchSpring.dispose()
            toolbarSpring.dispose()
        }
    }

    fun finishCollapse() {
        if (expanded) return
        searchSpring.snapTo(0f)
        toolbarSpring.snapTo(1000f)
        retained = false
        running = false
        lastExpandedTarget = false
    }

    val present = expanded || retained
    val progress = searchSpring.value / 1000f
    val fraction = progress.coerceIn(0f, 1f)
    val toolbarAlpha = (toolbarSpring.value / 1000f).coerceIn(0f, 1f)
    val toolbarScaleEnd = if (expanded) 0.8f else 0.5f
    val toolbarScale = toolbarScaleEnd + (1f - toolbarScaleEnd) * toolbarAlpha

    val contour = LocalCouiContourGlowEnabled.current
    val themeTint = CouiTheme.materialTintFor(dark)
    val shape = CouiCapsuleShape
    val renderer = if (Build.VERSION.SDK_INT >= 34) {
        remember { runCatching { CouiFloatingRenderer.standalone() }.getOrNull() }
    } else {
        null
    }
    val inputLayer = rememberGraphicsLayer()
    val contentBlurRadius = max(0f, 1f - abs((1f - fraction) - 0.5f) * 2f) * 30f
    val contentBlurEffect = remember(contentBlurRadius) {
        if (Build.VERSION.SDK_INT >= 31 && contentBlurRadius > 0f) {
            AndroidRenderEffect.createBlurEffect(
                contentBlurRadius,
                contentBlurRadius,
                Shader.TileMode.DECAL,
            ).asComposeRenderEffect()
        } else {
            null
        }
    }
    SideEffect {
        // Keep the leading search icon unblurred while collapsing; contentBlurEffect blurs only
        // the fading input/clear content inside TokenizedSearchInputRow.
        inputLayer.renderEffect = null
    }

    val inputTouch = rememberCouiTouchMotion(enabled && expanded && !running)
    val inputPress = rememberCouiPressMotion()
    val (inputLightInput, inputLight) = rememberCouiSpotlight(enabled && expanded, SpotlightPreset.OpaqueMedium2, dark)
    var barBoundsSize by remember { mutableStateOf(IntSize.Zero) }
    var moreSlotWidthPx by remember { mutableIntStateOf(surfaceHeightPx) }

    fun computeInputBounds(totalW: Float): Rect {
        val btnW = surfaceHeightPx.toFloat()
        val collapsedRight = (totalW - moreSlotWidthPx.toFloat() - gapPx).coerceAtLeast(btnW)
        val collapsedLeft = (collapsedRight - btnW).coerceAtLeast(0f)
        val expandedRight = totalW.coerceAtLeast(btnW)
        val left = (collapsedLeft * (1f - progress)).coerceIn(0f, (totalW - btnW).coerceAtLeast(0f))
        val right = (collapsedRight + (expandedRight - collapsedRight) * progress)
            .coerceIn(left + btnW, totalW.coerceAtLeast(btnW))
        val mirL = if (rtl) totalW - right else left
        val mirR = if (rtl) totalW - left else right
        return Rect(mirL, 0f, mirR, surfaceHeightPx.toFloat())
    }

    fun inputSurface(): CouiFloatingSurface {
        if (barBoundsSize.width <= 0) {
            return CouiFloatingSurface(Rect.Zero, visible = false)
        }
        val totalW = barBoundsSize.width.toFloat().coerceAtLeast(1f)
        val b = computeInputBounds(totalW).translate(Offset(inputTouch.translationX.value, inputTouch.translationY.value))
        return CouiFloatingSurface(
            bounds = b,
            scaleX = inputTouch.scaleX.value + inputPress.scale.value - 1f,
            scaleY = inputTouch.scaleY.value + inputPress.scale.value - 1f,
            cornerWeight = 1f,
        )
    }

    val blurRadiusPx = 20f
    val inputMat = CouiTopAppBarButtonDefaults.systemMaterial(dark, expanded).copy(
        index = 1,
        extension = with(density) { 4.dp.roundToPx() },
        themeTint = themeTint,
        blurRadius = blurRadiusPx,
    )
    val inputShadow = CouiTopAppBarButtonDefaults.shadow(
        dark = dark,
        capsule = true,
        density = density.density,
        contour = contour,
        search = true,
    )
    val surfaceModifier = if (present && Build.VERSION.SDK_INT >= 34 && renderer != null) {
        Modifier.couiFloatingSurface(
            backdrop = backdrop,
            renderer = renderer,
            material = inputMat,
            shadow = inputShadow,
            shape = shape,
            contentLayer = inputLayer,
            contourGlowEnabled = contour,
            foregroundComposition = true,
            beforeContent = { path ->
                val node = inputSurface()
                val draw = inputLight
                if (draw != null && node.visible && node.bounds.width > 0f && node.bounds.height > 0f) {
                    val rInset = (size.width - node.bounds.right).coerceAtLeast(0f)
                    val bInset = (size.height - node.bounds.bottom).coerceAtLeast(0f)
                    inset(
                        node.bounds.left.coerceAtLeast(0f),
                        node.bounds.top.coerceAtLeast(0f),
                        rInset,
                        bInset,
                    ) {
                        withTransform({ scale(node.scaleX, node.scaleY, center) }) {
                            clipPath(path) { draw() }
                        }
                    }
                }
            },
            surface = { inputSurface() },
        )
    } else {
        Modifier
    }

    val toolbarLayerOutsets = remember(density) { LayerOutsets(all = (120f / density.density).dp) }
    val singleTag = state.tokens.size == 1
    var searchRestX by remember { mutableIntStateOf(0) }
    var searchRestY by remember { mutableIntStateOf(0) }

    Box(modifier.fillMaxWidth().height(CouiSearchBarDefaults.height)) {
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                Box(
                    Modifier
                        .graphicsLayer {
                            alpha = toolbarAlpha
                            translationX = if (singleTag) (if (rtl) -1 else 1) * surfaceHeightPx * (1f - toolbarAlpha) else 0f
                            scaleX = if (singleTag) 1f else toolbarScale
                            scaleY = scaleX
                            this.outsets = toolbarLayerOutsets
                        }
                        .then(if (expanded) Modifier.clearAndSetSemantics {} else Modifier),
                ) { titleContent() }

                Box(
                    Modifier
                        .graphicsLayer {
                            alpha = if (present) 0f else toolbarAlpha
                            scaleX = toolbarScale
                            scaleY = toolbarScale
                            this.outsets = toolbarLayerOutsets
                        }
                        .then(if (present) Modifier.clearAndSetSemantics {} else Modifier),
                ) {
                    CircleTopBarButton(
                        icon = LucideThin.Search,
                        contentDescription = searchDescription,
                        onClick = onExpand,
                        backdrop = backdrop,
                        dark = dark,
                        blurRadius = blurRadiusPx,
                    )
                }

                Box(
                    Modifier
                        .graphicsLayer {
                            alpha = toolbarAlpha
                            scaleX = toolbarScale
                            scaleY = toolbarScale
                            this.outsets = toolbarLayerOutsets
                        }
                        .then(if (expanded) Modifier.clearAndSetSemantics {} else Modifier),
                ) { moreActionContent() }
            },
        ) { measurables, constraints ->
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val searchP = measurables[1].measure(loose)
            val moreP = measurables[2].measure(loose)
            moreSlotWidthPx = moreP.width
            val titleW = (constraints.maxWidth - moreP.width - gapPx - searchP.width - gapPx).coerceAtLeast(0)
            val titleP = measurables[0].measure(Constraints.fixedWidth(titleW))
            val h = constraints.maxHeight
            val restX = (constraints.maxWidth - moreP.width - gapPx - searchP.width).coerceAtLeast(0)
            val restY = (h - searchP.height) / 2
            searchRestX = if (rtl) constraints.maxWidth - restX - searchP.width else restX
            searchRestY = restY
            layout(constraints.maxWidth, h) {
                titleP.placeRelative(0, (h - titleP.height) / 2)
                if (!present) {
                    searchP.placeRelative(restX, restY)
                }
                if (toolbarAlpha > 0f) {
                    moreP.placeRelative(constraints.maxWidth - moreP.width, (h - moreP.height) / 2)
                }
            }
        }

        if (present) {
            BoxWithConstraints(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .height(CouiSearchBarDefaults.surfaceHeight)
                    .onSizeChanged { barBoundsSize = it }
                    .then(surfaceModifier),
            ) {
                val totalW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val inputB = computeInputBounds(totalW)
                val finalInputWidthPx = totalW.roundToInt().coerceAtLeast(1)
                val outsets = remember(density) { LayerOutsets(all = (120f / density.density).dp) }

                val recordInput = if (renderer != null) {
                    Modifier.drawWithContent {
                        inputLayer.record { this@drawWithContent.drawContent() }
                    }
                } else {
                    Modifier
                        .background(colors.fallbackBackground, shape)
                        .clip(shape)
                        .drawWithContent {
                            inputLight?.invoke(this)
                            drawContent()
                        }
                }

                Layout(
                    content = {
                        Box(
                            Modifier
                                .graphicsLayer {
                                    translationX = inputTouch.translationX.value
                                    translationY = inputTouch.translationY.value
                                    scaleX = inputTouch.scaleX.value + inputPress.scale.value - 1f
                                    scaleY = inputTouch.scaleY.value + inputPress.scale.value - 1f
                                    this.outsets = outsets
                                }
                                .couiTouchMotion(inputTouch, enabled && expanded && !running)
                                .couiPressMotion(inputPress, enabled && expanded)
                                .then(inputLightInput)
                                .then(recordInput)
                                .clip(shape),
                        ) {
                            // Measure input row at its full expanded width during expand/collapse springs
                            // so single inline tag bubbles never compress or auto-scroll off the left edge.
                            Layout(
                                content = {
                                    TokenizedSearchInputRow(
                                        state = state,
                                        placeholder = placeholder,
                                        clearDescription = clearDescription,
                                        dark = dark,
                                        enabled = enabled && expanded,
                                        active = expanded,
                                        commitOnSpace = commitOnSpace,
                                        focusPending = focusPending,
                                        onFocused = onFocused,
                                        onSearch = onSearch,
                                        contentFade = if (singleTag) ((fraction - 0.72f) / 0.28f).coerceIn(0f, 1f) else fraction,
                                        contentRenderEffect = if (singleTag) null else contentBlurEffect,
                                        // Pin the text lane while the leading icon follows the capsule.
                                        tagOffsetPx = if (rtl) {
                                            finalInputWidthPx - inputB.left.roundToInt() - inputB.width.roundToInt()
                                        } else {
                                            -inputB.left.roundToInt()
                                        },
                                    )
                                },
                            ) { measurables, constraints ->
                                val child = measurables.single().measure(
                                    Constraints.fixed(finalInputWidthPx, constraints.maxHeight),
                                )
                                layout(constraints.maxWidth, constraints.maxHeight) {
                                    child.place(if (rtl) constraints.maxWidth - child.width else 0, 0)
                                }
                            }
                        }
                    },
                ) { children, constraints ->
                    val inputP = children[0].measure(
                        Constraints.fixed(inputB.width.roundToInt().coerceAtLeast(1), surfaceHeightPx),
                    )
                    layout(constraints.maxWidth, surfaceHeightPx) {
                        inputP.place(inputB.left.roundToInt(), 0)
                    }
                }
            }
        }

        // Allow interrupting collapse spring mid-flight by tapping the resting Search button slot.
        if (present && !expanded && enabled) {
            Box(
                Modifier
                    .align(androidx.compose.ui.AbsoluteAlignment.TopLeft)
                    .absoluteOffset { IntOffset(searchRestX, searchRestY) }
                    .size(CouiSearchBarDefaults.surfaceHeight)
                    .semantics { contentDescription = searchDescription }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = touchAction {
                            finishCollapse()
                            onExpand()
                        },
                    ),
            )
        }
    }
}

@Composable
private fun TokenizedSearchInputRow(
    state: TokenizedSearchState,
    placeholder: String,
    clearDescription: String,
    dark: Boolean,
    enabled: Boolean,
    active: Boolean,
    commitOnSpace: Boolean,
    focusPending: Boolean,
    onFocused: () -> Unit,
    onSearch: () -> Unit,
    contentFade: Float = 1f,
    contentRenderEffect: ComposeRenderEffect? = null,
    tagOffsetPx: Int? = null,
) {
    val colors = CouiSearchBarDefaults.colors(dark)
    val pageColors = CouiPageDefaults.themeColors()
    val textStyle = rememberCouiTextStyle(CouiTextKind.Search)
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val view = LocalView.current
    val horizontalScroll = rememberScrollState()
    val haptics = LocalHapticFeedback.current
    val snapshot = state.snapshot
    var previousTokens by remember { mutableStateOf(snapshot.tokens) }
    var draftContainerWidthPx by remember { mutableIntStateOf(0) }
    var draftTextWidthPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(active, focusPending) {
        if (active && focusPending) {
            if (requester.requestFocus()) {
                keyboard?.show()
            }
            onFocused()
        }
    }

    LaunchedEffect(active, snapshot.tokens) {
        if (active && snapshot.tokens != previousTokens) {
            previousTokens = snapshot.tokens
            view.post {
                context.getSystemService(InputMethodManager::class.java)?.restartInput(view)
            }
        } else if (!active) {
            previousTokens = snapshot.tokens
        }
    }

    LaunchedEffect(active, snapshot.tokens.size, snapshot.draftText) {
        if (active) {
            if (snapshot.draftText.isEmpty()) {
                horizontalScroll.scrollTo(0)
            } else {
                horizontalScroll.animateScrollTo(horizontalScroll.maxValue)
            }
        }
    }

    LaunchedEffect(snapshot.armedDeleteIndex) {
        if (snapshot.armedDeleteIndex == null) return@LaunchedEffect
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    val fieldMinWidth = if (snapshot.draftText.isNotEmpty()) 72.dp else 12.dp
    val fieldModifier = Modifier
        .focusRequester(requester)
        .then(
            if (snapshot.tokens.isEmpty()) {
                Modifier.fillMaxWidth()
            } else {
                Modifier
                    .defaultMinSize(minWidth = fieldMinWidth)
                    .width(IntrinsicSize.Min)
            },
        )
        .then(if (!active) Modifier.clearAndSetSemantics {} else Modifier)

    val unifiedSearchIconTint = if (dark) Color.White else CouiPresets.Light.onSurface
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = 0.dp,
                end = CouiSearchBarDefaults.textEnd,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Match CircleTopBarButton's 40dp slot, 22dp icon size, and primary tint pixel-for-pixel
        // so the magnifying glass stays seamless across expand/collapse transitions.
        Box(
            Modifier.size(CouiSearchBarDefaults.surfaceHeight),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                imageVector = LucideThin.Search,
                contentDescription = null,
                colorFilter = ColorFilter.tint(unifiedSearchIconTint),
                modifier = Modifier.size(22.dp),
            )
        }

        val showInlineBubbles = snapshot.tokens.size <= 1
        val needsInnerScroll = showInlineBubbles &&
            snapshot.tokens.isNotEmpty() &&
            snapshot.draftText.isNotEmpty()
        val draftOverflows = snapshot.draftText.isNotEmpty() &&
            draftContainerWidthPx > 0 &&
            draftTextWidthPx > draftContainerWidthPx
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val fadeStart = (needsInnerScroll && horizontalScroll.value > 0) || draftOverflows
        val fadeEnd = (needsInnerScroll && horizontalScroll.canScrollForward) || draftOverflows
        val fadeLeft = if (isRtl) fadeEnd else fadeStart
        val fadeRight = if (isRtl) fadeStart else fadeEnd
        val endEdgeTargetAlpha = if (draftOverflows && !needsInnerScroll) 0.18f else 0f

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .then(
                    if (snapshot.tokens.size == 1 && tagOffsetPx != null) {
                        Modifier.absoluteOffset { IntOffset(tagOffsetPx, 0) }
                    } else Modifier,
                )
                .graphicsLayer {
                    alpha = contentFade
                    renderEffect = contentRenderEffect
                    if (fadeLeft || fadeRight) {
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                }
                .drawWithContent {
                    drawContent()
                    val fadePx = 12.dp.toPx().coerceAtMost(size.width * 0.18f)
                    if (fadePx > 0f) {
                        if (fadeLeft) {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0f to if (isRtl) Color.Black.copy(alpha = endEdgeTargetAlpha) else Color.Transparent,
                                    1f to Color.Black,
                                    startX = 0f,
                                    endX = fadePx,
                                ),
                                topLeft = Offset.Zero,
                                size = Size(fadePx, size.height),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                        if (fadeRight) {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0f to Color.Black,
                                    1f to if (isRtl) Color.Transparent else Color.Black.copy(alpha = endEdgeTargetAlpha),
                                    startX = size.width - fadePx,
                                    endX = size.width,
                                ),
                                topLeft = Offset(size.width - fadePx, 0f),
                                size = Size(fadePx, size.height),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    }
                },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (active && enabled) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                requester.requestFocus()
                                keyboard?.show()
                            }
                        } else {
                            Modifier
                        },
                    )
                    .then(if (needsInnerScroll) Modifier.horizontalScroll(horizontalScroll) else Modifier),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (snapshot.tokens.isNotEmpty()) {
                    AnimatedContent(
                        targetState = showInlineBubbles,
                        modifier = if (snapshot.tokens.size == 1 && snapshot.draftText.isEmpty()) {
                            Modifier.weight(1f, fill = false)
                        } else {
                            Modifier
                        },
                        transitionSpec = {
                            (fadeIn(tween(180)) + scaleIn(
                                initialScale = 0.86f,
                                animationSpec = spring(dampingRatio = 0.86f, stiffness = 460f),
                            )).togetherWith(
                                fadeOut(tween(130)) + scaleOut(targetScale = 0.86f),
                            ).using(SizeTransform(clip = false))
                        },
                        label = "searchTokenBubbleCollapse",
                    ) { inlineMode ->
                        if (inlineMode) {
                            val inlineToken = snapshot.tokens.firstOrNull()
                            if (inlineToken != null) {
                                val constrainSingleBubble = snapshot.tokens.size == 1 && snapshot.draftText.isEmpty()
                                InlineTagBubble(
                                    token = inlineToken,
                                    tagScope = state.scope.tagScope,
                                    armedForDelete = snapshot.armedDeleteIndex == 0,
                                    dark = dark,
                                    pageColors = pageColors,
                                    enabled = active && enabled,
                                    constrainText = constrainSingleBubble,
                                    onToggleExclusion = { state.toggleExclusion(0) },
                                    onRemove = { state.removeToken(0) },
                                )
                            }
                        } else {
                            val accentColor = CouiTheme.colorSchemeFor(dark).controlAccent
                            val armedAny = snapshot.armedDeleteIndex != null
                            val badgeBg by animateColorAsState(
                                targetValue = if (armedAny) {
                                    CouiDialogDefaults.colors(dark).destructive
                                } else {
                                    accentColor
                                },
                                animationSpec = spring(dampingRatio = 1f, stiffness = PillColorTransitionStiffness),
                                label = "searchTokenCountBadgeBg",
                            )
                            Box(
                                modifier = Modifier
                                    .height(30.dp)
                                    .clip(CouiCapsuleShape)
                                    .background(badgeBg)
                                    .padding(horizontal = 11.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText(
                                    text = (if (state.scope.tagScope) "#" else "Tt") + snapshot.tokens.size,
                                    style = TextStyle(
                                        color = Color.White,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                    ),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = (if (snapshot.tokens.size != 1) {
                        Modifier.weight(1f).fillMaxHeight()
                    } else {
                        Modifier.defaultMinSize(minWidth = fieldMinWidth).fillMaxHeight()
                    }).onSizeChanged { draftContainerWidthPx = it.width },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    val addTagHint = stringResource(R.string.search_add_tag_hint)
                    val hintText = when {
                        snapshot.isEmpty -> placeholder
                        snapshot.tokens.isNotEmpty() && snapshot.draftText.isEmpty() -> addTagHint
                        else -> ""
                    }
                    if (hintText.isNotEmpty() && contentFade > 0.05f) {
                        BasicText(
                            text = hintText,
                            style = textStyle.copy(color = colors.secondary),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = snapshot.fieldValue,
                        onValueChange = { incoming ->
                            if (enabled && active) {
                                state.handleFieldChange(incoming, commitOnSpace = commitOnSpace)
                            }
                        },
                        onTextLayout = { draftTextWidthPx = it.size.width },
                        modifier = fieldModifier,
                        enabled = enabled && active,
                        readOnly = !enabled || !active,
                        singleLine = true,
                        visualTransformation = if (snapshot.tokens.isNotEmpty()) {
                            SentinelVisualTransformation
                        } else {
                            VisualTransformation.None
                        },
                        textStyle = textStyle.copy(color = colors.foreground),
                        cursorBrush = SolidColor(pageColors.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (enabled && active) {
                                    keyboard?.hide()
                                    onSearch()
                                }
                            },
                        ),
                    )
                }
            }
        }

        if (!snapshot.isEmpty && (tagOffsetPx != null || (active && contentFade > 0.2f))) {
            Canvas(
                Modifier
                    .size(CouiSearchBarDefaults.innerIconSlot)
                    .graphicsLayer {
                        alpha = contentFade
                        renderEffect = contentRenderEffect
                    }
                    .semantics { contentDescription = clearDescription }
                    .clip(CouiCapsuleShape)
                    .softClickable(
                        dark = dark,
                        enabled = enabled && active && contentFade > 0.2f,
                        role = Role.Button,
                    ) {
                        state.clearAll()
                        requester.requestFocus()
                    },
            ) {
                val unit = size.width / 36f
                drawCircle(colors.clear, radius = 9 * unit)
                val p = Path().apply {
                    moveTo(18f, 16.868f); lineTo(15.031f, 13.898f); lineTo(13.899f, 15.03f)
                    lineTo(16.869f, 18f); lineTo(13.898f, 20.97f); lineTo(15.03f, 22.101f)
                    lineTo(18f, 19.131f); lineTo(20.97f, 22.101f); lineTo(22.102f, 20.969f)
                    lineTo(19.132f, 18f); lineTo(22.101f, 15.03f); lineTo(20.969f, 13.899f)
                    close()
                }
                withTransform({ scale(unit, unit, Offset.Zero) }) { drawPath(p, Color.White) }
            }
        }
    }
}

@Composable
private fun InlineTagBubble(
    token: SearchTagToken,
    tagScope: Boolean,
    armedForDelete: Boolean,
    dark: Boolean,
    pageColors: com.itos.coui.layout.CouiPageColors,
    enabled: Boolean,
    constrainText: Boolean,
    onToggleExclusion: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val themeError = CouiDialogDefaults.colors(dark).destructive
    val accentColor = CouiTheme.colorSchemeFor(dark).controlAccent
    val targetBgColor = when {
        armedForDelete -> themeError
        token.anyOf -> AnyTagColor
        token.excluded -> if (dark) Color(0xFFE67E22) else Color(0xFFD96B1B)
        else -> accentColor
    }
    val bgColor by animateColorAsState(
        targetValue = targetBgColor,
        animationSpec = spring(dampingRatio = 1f, stiffness = PillColorTransitionStiffness),
        label = "inlineTagBubbleBg",
    )
    Row(
        modifier = modifier
            .animateContentSize(animationSpec = spring(dampingRatio = 0.86f, stiffness = 460f))
            .height(30.dp)
            .clip(CouiCapsuleShape)
            .background(bgColor)
            .softClickable(enabled = enabled, role = Role.Button, dark = dark, onClick = onToggleExclusion)
            .padding(start = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        BasicText(
            text = token.label(tagScope),
            style = TextStyle(
                color = Color.White,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (constrainText) Modifier.weight(1f, fill = false) else Modifier,
        )
        val removeDescription = stringResource(R.string.search_multitag_remove)
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CouiCapsuleShape)
                .softClickable(
                    dark = dark,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onRemove,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                imageVector = LucideThin.X,
                contentDescription = removeDescription,
                colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.9f)),
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

/** Scope and legend for any selection. A single tag stays in the search field. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SelectedTagSection(
    state: TokenizedSearchState,
    active: Boolean,
    backdrop: CouiBackdrop,
    dark: Boolean,
    modifier: Modifier = Modifier,
    maxWidth: Dp = AdaptiveTokens.ReadableMaxWidth,
) {
    val snapshot = state.snapshot
    val displayTokens = snapshot.tokens
    if (displayTokens.isEmpty()) return
    val pageColors = CouiPageDefaults.themeColors()
    val accentColor = CouiTheme.colorSchemeFor(dark).controlAccent
    val armedColor = CouiDialogDefaults.colors(dark).destructive
    val excludedColor = if (dark) Color(0xFFE67E22) else Color(0xFFD96B1B)

    val hint = when {
        snapshot.armedDeleteIndex != null -> R.string.search_hint_disarm
        state.lastChanged?.excluded == true -> R.string.search_hint_any
        state.lastChanged?.anyOf == true -> R.string.search_hint_required
        else -> null
    }

    CenteredReadableBox(modifier = modifier.fillMaxWidth(), maxWidth = maxWidth) {
        Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.search_selected_tags_label),
                    kind = CouiTextKind.ItemTitle,
                    color = pageColors.title,
                    modifier = Modifier.weight(1f),
                )
                SearchScopeChip(state.scope, backdrop, dark) { if (active) state.cycleScope() }
            }
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                TagColorLegendDot(
                    dotColor = accentColor,
                    label = stringResource(R.string.search_tag_legend_include),
                    textColor = pageColors.summary,
                )
                TagColorLegendDot(
                    dotColor = excludedColor,
                    label = stringResource(R.string.search_tag_legend_exclude),
                    textColor = pageColors.summary,
                )
                TagColorLegendDot(
                    dotColor = AnyTagColor,
                    label = stringResource(R.string.search_tag_legend_any),
                    textColor = pageColors.summary,
                )
                TagColorLegendDot(
                    dotColor = armedColor,
                    label = stringResource(R.string.search_tag_legend_armed),
                    textColor = pageColors.summary,
                )
            }
            if (hint != null) {
                Text(
                    text = stringResource(hint),
                    kind = CouiTextKind.ItemSummary,
                    color = pageColors.summary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 2.dp),
                )
            }
            if (displayTokens.size >= 2) FlowRow(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                displayTokens.forEachIndexed { index, token ->
                    key(token.tag.lowercase()) {
                        EditableTagTokenChip(
                            token = token,
                            tagScope = state.scope.tagScope,
                            modifier = Modifier.tagMotion(token.tag, editor = true, active = active),
                            backdrop = backdrop,
                            dark = dark,
                            armed = active && snapshot.armedDeleteIndex == index,
                            enabled = active,
                            onToggleExclude = { state.toggleExclusion(index) },
                            onRemove = { state.removeToken(index) },
                        )
                    }
                }
            }
        }
    }
}

internal val AnyTagColor = Color(0xFF198754)

internal fun SearchMode.scopeLabel() = when (this) {
    SearchMode.TAG -> R.string.search_scope_partial
    SearchMode.EXACT -> R.string.search_scope_exact
    SearchMode.ALL -> R.string.search_scope_all
    else -> R.string.search_scope_title
}

@Composable
private fun SearchScopeChip(
    scope: SearchMode, backdrop: CouiBackdrop, dark: Boolean,
    onClick: () -> Unit,
) {
    GlowSurface(
        backdrop = backdrop,
        dark = dark,
        modifier = Modifier.height(32.dp),
        shape = CouiCapsuleShape,
        cornerWeight = 1f,
        preset = SpotlightPreset.ChipTab,
        whiteMaterial = true,
        chipTabShadow = true,
        cancelSpotlightOnScroll = true,
        onClick = onClick,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            val tint = CouiPageDefaults.themeColors().accent
            Image(CouiIcons.Outlined.ListFilter, null, Modifier.size(16.dp), colorFilter = ColorFilter.tint(tint))
            Text(text = stringResource(scope.scopeLabel()), kind = CouiTextKind.ItemSummary, color = tint, maxLines = 1)
        }
    }
}

@Composable
private fun TagColorLegendDot(
    dotColor: Color,
    label: String,
    textColor: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = label,
            kind = CouiTextKind.ItemSummary,
            color = textColor,
        )
    }
}
