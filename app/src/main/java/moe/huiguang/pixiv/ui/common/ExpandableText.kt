/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.CaptionTarget
import moe.huiguang.pixiv.data.model.OfficialTextTranslation
import moe.huiguang.pixiv.data.model.parseCaptionContent
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.net.TranslationTokenProtector
import moe.huiguang.pixiv.design.components.GlowChip

private val IntroCardShape = CouiShape(20.dp, 3f)

/**
 * Rounded card container matching Settings groups, hosting [ExpandableText]
 * with a blue COUI [GlowChip] expand/collapse action.
 */
@Composable
fun IntroCard(
    text: String,
    colors: CouiPageColors,
    modifier: Modifier = Modifier,
    collapsedLines: Int = 4,
    rawHtml: String? = null,
    onInternalLink: ((CaptionTarget) -> Unit)? = null,
    onExternalLink: ((String) -> Unit)? = null,
    translation: TranslationService? = null,
    translationConfig: TranslationConfig? = null,
    officialTranslation: OfficialTextTranslation? = null,
    translationScope: TranslationScope = TranslationScope.CAPTION,
    parentScroll: ScrollableState? = null,
) {
    val dark = CouiTheme.isDark
    // Composite translucent colors.card (e.g. 0x1AFFFFFF in dark mode) against colors.background
    // once so ExpandableText's scoped action-row backdrop never double-blends a brighter strip.
    val cardFill = remember(colors.card, colors.background) {
        colors.card.compositeOver(colors.background)
    }
    // Avoid .clip(CouiShape(...)) on tall cards: Compose hit-tests Outline.Generic via a 0.01px
    // Path.op(Intersect), which collapses to empty at large y-coordinates and drops button taps.
    // Also skip attaching a full-card couiBackdrop; ExpandableText scopes a tiny backdrop to its
    // action row only.
    Box(
        modifier
            .fillMaxWidth()
            .background(cardFill, IntroCardShape),
    ) {
        ExpandableText(
            text = text,
            colors = colors,
            collapsedLines = collapsedLines,
            backdrop = null,
            backdropColor = cardFill,
            dark = dark,
            rawHtml = rawHtml,
            onInternalLink = onInternalLink,
            onExternalLink = onExternalLink,
            translation = translation,
            translationConfig = translationConfig,
            officialTranslation = officialTranslation,
            translationScope = translationScope,
            parentScroll = parentScroll,
            cardInset = 16.dp,
        )
    }
}

/**
 * Collapsible text block with a blue COUI [GlowChip] expand/collapse affordance,
 * shared by detail cards and the update changelog card.
 */
@Composable
fun ExpandableText(
    text: String,
    colors: CouiPageColors,
    modifier: Modifier = Modifier,
    collapsedLines: Int = 4,
    backdrop: CouiBackdrop? = null,
    backdropColor: Color = Color.Unspecified,
    dark: Boolean = CouiTheme.isDark,
    expandLabel: String = stringResource(R.string.detail_expand),
    collapseLabel: String = stringResource(R.string.detail_collapse),
    rawHtml: String? = null,
    onInternalLink: ((CaptionTarget) -> Unit)? = null,
    onExternalLink: ((String) -> Unit)? = null,
    translation: TranslationService? = null,
    translationConfig: TranslationConfig? = null,
    officialTranslation: OfficialTextTranslation? = null,
    translationScope: TranslationScope = TranslationScope.CAPTION,
    parentScroll: ScrollableState? = null,
    cardInset: Dp = 0.dp,
) {
    val linksEnabled = rawHtml != null || onInternalLink != null || onExternalLink != null
    val parsedCaption = remember(text, rawHtml, linksEnabled) {
        if (linksEnabled) parseCaptionContent(rawHtml ?: text) else null
    }
    val originalText = parsedCaption?.text?.ifBlank { text } ?: text
    val parsedOfficial = remember(officialTranslation) {
        officialTranslation?.let { entry ->
            val cleaned = parseCaptionContent(entry.text).text.trim().ifBlank { entry.text.trim() }
            if (cleaned.isEmpty()) null else entry.copy(text = cleaned)
        }
    }
    val protectedCaption = remember(rawHtml, originalText, linksEnabled) {
        if (linksEnabled) {
            TranslationTokenProtector.protectCaptionForTranslation(
                rawHtml = rawHtml,
                plainText = originalText,
            )
        } else {
            null
        }
    }
    val translator = rememberInlineTranslation(
        sourceText = originalText,
        service = translation,
        config = translationConfig,
        translationScope = translationScope,
        officialTranslation = parsedOfficial,
        protectUrls = linksEnabled,
        protectedInputOverride = protectedCaption?.protectedText,
        restoreOverride = protectedCaption?.let { state ->
            { raw -> raw }
        },
    )
    val displayText = if (translator.showingTranslated && !translator.translatedText.isNullOrBlank()) {
        translator.translatedText.orEmpty()
    } else {
        originalText
    }
    val translatedCaption = remember(displayText, translator.showingTranslated, protectedCaption, linksEnabled) {
        if (!linksEnabled || !translator.showingTranslated || translator.translatedText.isNullOrBlank()) {
            null
        } else if (protectedCaption != null) {
            TranslationTokenProtector.restoreCaptionTranslation(displayText, protectedCaption)
        } else {
            parseCaptionContent(displayText)
        }
    }
    var expanded by rememberSaveable(originalText.length, originalText.hashCode()) {
        mutableStateOf(false)
    }
    val annotated = remember(displayText, parsedCaption, translatedCaption, translator.showingTranslated, colors.accent, onInternalLink, onExternalLink) {
        val active = if (translator.showingTranslated && translatedCaption != null) {
            translatedCaption
        } else {
            parsedCaption
        }
        if (active == null || active.links.isEmpty()) {
            AnnotatedString(active?.text ?: displayText)
        } else {
            buildCaptionAnnotatedString(
                text = active.text,
                links = active.links,
                linkColor = colors.accent,
                onInternalLink = onInternalLink,
                onExternalLink = onExternalLink,
            )
        }
    }
    val textStyle = remember(colors.title) {
        TextStyle(
            color = colors.title.copy(alpha = 0.85f),
            fontSize = 14.sp,
            lineHeight = 22.sp,
            textAlign = TextAlign.Start,
        )
    }
    BoxWithConstraints(modifier.fillMaxWidth().padding(top = cardInset)) {
        val maxWidthPx = constraints.maxWidth - 2 * with(LocalDensity.current) { cardInset.roundToPx() }
        val metrics = rememberCollapsedTextMetrics(
            text = annotated,
            style = textStyle,
            maxLines = collapsedLines,
            maxWidthPx = maxWidthPx,
        )
        val canExpand = metrics.hasOverflow
        Column(Modifier.fillMaxWidth()) {
            AnimatedExpandableTextBlock(
                text = annotated,
                style = textStyle,
                collapsedLines = collapsedLines,
                collapsedHeightPx = metrics.collapsedHeightPx,
                expanded = expanded,
                fadeColor = backdropColor,
                parentScroll = parentScroll,
                modifier = Modifier.fillMaxWidth().padding(horizontal = cardInset),
            )
            translator.errorMessage?.let { err ->
                Spacer(Modifier.height(6.dp))
                BasicText(
                    text = stringResource(R.string.translation_inline_error, err),
                    modifier = Modifier.padding(horizontal = cardInset),
                    style = TextStyle(
                        color = colors.summary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                    ),
                )
            }
            if (canExpand || translator.available) {
                val showAutoTranslatedNote =
                    translator.available &&
                        (translator.isAutoTranslate ||
                            translator.origin == TranslationOrigin.PIXIV_MANUAL ||
                            translator.origin == TranslationOrigin.PIXIV_AUTO) &&
                        translator.showingTranslated &&
                        !translator.translatedText.isNullOrBlank()
                val showAutoTranslatingNote =
                    translator.available && translator.isAutoTranslate && translator.loading
                val showTranslateButton =
                    translator.available && !showAutoTranslatedNote && !showAutoTranslatingNote
                val needsChipBackdrop = canExpand || showTranslateButton
                val scopedRowBackdrop = backdrop == null && backdropColor.isSpecified && needsChipBackdrop
                val rowBackdrop = if (scopedRowBackdrop) {
                    rememberCouiBackdrop()
                } else {
                    backdrop ?: if (needsChipBackdrop) rememberCouiBackdrop() else null
                }
                val actionRow: @Composable () -> Unit = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = cardInset, end = cardInset, top = 10.dp, bottom = 6.dp + cardInset),
                        horizontalArrangement = Arrangement.spacedBy(
                            if (showAutoTranslatedNote || showAutoTranslatingNote) 12.dp else 8.dp,
                            Alignment.End,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showAutoTranslatedNote) {
                            TranslatedStatusNote(
                                controller = translator,
                                summaryColor = colors.summary,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        } else if (showAutoTranslatingNote) {
                            Text(
                                text = stringResource(R.string.translation_loading),
                                kind = CouiTextKind.GroupFooter,
                                color = colors.summary,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                            )
                        } else if (showTranslateButton && rowBackdrop != null) {
                            TranslationGlowChip(
                                controller = translator,
                                backdrop = rowBackdrop,
                                dark = dark,
                            )
                        }
                        if (canExpand && rowBackdrop != null) {
                            GlowChip(
                                text = if (expanded) collapseLabel else expandLabel,
                                selected = true,
                                onClick = { expanded = !expanded },
                                backdrop = rowBackdrop,
                                dark = dark,
                            )
                        }
                    }
                }
                if (scopedRowBackdrop && rowBackdrop != null) {
                    // Include the card insets in the sibling source so the blue caustic does
                    // not end at the chip's lower or trailing edge. Only the source is rounded.
                    Box(Modifier.fillMaxWidth()) {
                        Box(
                            Modifier
                                .matchParentSize()
                                .couiBackdrop(rowBackdrop)
                                .background(backdropColor, IntroCardShape),
                        )
                        actionRow()
                    }
                } else {
                    actionRow()
                }
            } else if (cardInset > 0.dp) {
                Spacer(Modifier.height(cardInset))
            }
        }
    }
}

internal data class CollapsedTextMetrics(
    val hasOverflow: Boolean,
    val collapsedHeightPx: Int,
)

/**
 * Synchronously measures whether [text] overflows [maxLines] inside [maxWidthPx] and captures
 * its exact collapsed pixel height so expandable cards render at final height on Frame 1 and
 * smoothly animate without re-laying out [BasicText] per frame.
 */
@Composable
internal fun rememberCollapsedTextMetrics(
    text: AnnotatedString,
    style: TextStyle,
    maxLines: Int,
    maxWidthPx: Int,
): CollapsedTextMetrics {
    val measurer = rememberTextMeasurer()
    return remember(text, style, maxLines, maxWidthPx, measurer) {
        if (maxWidthPx <= 0 || text.isEmpty()) {
            CollapsedTextMetrics(hasOverflow = false, collapsedHeightPx = 0)
        } else {
            val result = measurer.measure(
                text = text,
                style = style,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                constraints = Constraints(maxWidth = maxWidthPx),
            )
            CollapsedTextMetrics(
                hasOverflow = result.hasVisualOverflow,
                collapsedHeightPx = result.size.height,
            )
        }
    }
}

/**
 * Synchronously checks whether [text] overflows [collapsedLines]/[maxLines] inside [maxWidthPx]
 * during composition/measure so expandable cards render at final height on the very first frame
 * without a post-layout height jump.
 */
@Composable
internal fun rememberTextHasOverflow(
    text: AnnotatedString,
    style: TextStyle,
    maxLines: Int,
    maxWidthPx: Int,
): Boolean = rememberCollapsedTextMetrics(text, style, maxLines, maxWidthPx).hasOverflow

/**
 * Keep the full text mounted during transitions. The scroll offset and visible text height
 * follow the same progress, so collapsing returns the action row to its original position.
 */
@Composable
internal fun AnimatedExpandableTextBlock(
    text: AnnotatedString,
    style: TextStyle,
    collapsedLines: Int,
    collapsedHeightPx: Int,
    expanded: Boolean,
    fadeColor: Color,
    parentScroll: ScrollableState?,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val windowHeightPx = LocalWindowInfo.current.containerSize.height
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var originalTopFraction by rememberSaveable { mutableStateOf<Float?>(null) }
    val fadeHeightPx = with(density) { 28.dp.toPx() }
    val progress = remember { Animatable(if (expanded) 1f else 0f) }
    var settledExpanded by remember { mutableStateOf(expanded) }
    var hasActiveAnim by remember { mutableStateOf(false) }
    val animating = hasActiveAnim || settledExpanded != expanded
    val targetProgress = if (expanded) 1f else 0f

    LaunchedEffect(expanded) {
        if (progress.value == targetProgress) {
            hasActiveAnim = false
            settledExpanded = expanded
            return@LaunchedEffect
        }
        hasActiveAnim = true
        val top = coordinates?.takeIf { it.isAttached }?.positionInRoot()?.y
        // A card can live inside a larger lazy item. Measure the text itself, not the item.
        // A fraction also keeps the anchor on screen when the window is resized.
        if (expanded && progress.value == 0f) {
            originalTopFraction = top?.div(windowHeightPx.coerceAtLeast(1))
        }
        val origin = originalTopFraction?.times(windowHeightPx)
        val distance = if (!expanded && top != null && origin != null) top - origin else 0f
        if (parentScroll != null && abs(distance) >= 0.5f) {
            val start = progress.value
            val duration = if (abs(distance) > windowHeightPx) 440 else 320
            try {
                // A drag may take ownership of scrolling. In that case finish the fold only.
                coroutineScope {
                    parentScroll.scroll {
                        var scrolled = 0f
                        progress.animateTo(0f, tween(duration)) {
                            val target = distance * (1f - value / start)
                            scrolled += scrollBy(target - scrolled)
                        }
                    }
                }
            } catch (_: CancellationException) {
                currentCoroutineContext().ensureActive()
            }
        }
        if (progress.value != targetProgress) {
            progress.animateTo(targetProgress, tween(300))
        }
        // Reached only when the animation settles without cancellation; rapid reversals cancel
        // the prior effect before clearing hasActiveAnim so the handoff stays seamless.
        settledExpanded = expanded
        hasActiveAnim = false
    }

    val showCollapsedEllipsis = !expanded && !animating

    Box(
        modifier = modifier
            .clipToBounds()
            .onGloballyPositioned { coordinates = it }
            .drawWithContent {
                drawContent()
                if (animating && fadeColor.isSpecified && size.height > 0f) {
                    val p = progress.value.coerceIn(0f, 1f)
                    val fadeAlpha = (sin(p * PI).toFloat() * 0.85f).coerceIn(0f, 0.85f)
                    if (fadeAlpha > 0.01f) {
                        val h = fadeHeightPx.coerceAtMost(size.height)
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Transparent, fadeColor.copy(alpha = fadeAlpha)),
                                startY = size.height - h,
                                endY = size.height,
                            ),
                            topLeft = Offset(0f, size.height - h),
                            size = Size(size.width, h),
                        )
                    }
                }
            }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val fullHeight = placeable.height
                val collapsedH = collapsedHeightPx.coerceIn(0, fullHeight)
                val animatedHeight = if (animating) {
                    val p = progress.value.coerceIn(0f, 1f)
                    val span = fullHeight - collapsedH
                    (collapsedH + span * p).roundToInt().coerceIn(collapsedH, fullHeight)
                } else {
                    fullHeight
                }
                layout(placeable.width, animatedHeight) {
                    placeable.placeRelative(0, 0)
                }
            },
    ) {
        BasicText(
            text = text,
            style = style,
            maxLines = if (showCollapsedEllipsis) collapsedLines else Int.MAX_VALUE,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun buildCaptionAnnotatedString(
    text: String,
    links: List<moe.huiguang.pixiv.data.model.CaptionLink>,
    linkColor: Color,
    onInternalLink: ((CaptionTarget) -> Unit)?,
    onExternalLink: ((String) -> Unit)?,
): AnnotatedString = buildAnnotatedString {
    append(text)
    val style = TextLinkStyles(
        style = SpanStyle(
            color = linkColor,
            textDecoration = TextDecoration.Underline,
        ),
    )
    for (link in links) {
        if (link.start < 0 || link.end > text.length || link.start >= link.end) continue
        addLink(
            clickable = LinkAnnotation.Clickable(
                tag = link.displayUrl,
                styles = style,
                linkInteractionListener = {
                    when (val target = link.target) {
                        is CaptionTarget.External -> onExternalLink?.invoke(target.url)
                        else -> onInternalLink?.invoke(target)
                    }
                },
            ),
            start = link.start,
            end = link.end,
        )
    }
}
