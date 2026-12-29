/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.common

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import moe.huiguang.pixiv.design.components.GlowChip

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
) {
    val shape = CouiShape(20.dp, 3f)
    val cardBackdrop = rememberCouiBackdrop()
    val dark = CouiTheme.isDark
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .animateContentSize(
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 360f),
            ),
    ) {
        Box(
            Modifier
                .matchParentSize()
                .couiBackdrop(cardBackdrop)
                .background(colors.card, shape),
        )
        ExpandableText(
            text = text,
            colors = colors,
            collapsedLines = collapsedLines,
            backdrop = cardBackdrop,
            dark = dark,
            rawHtml = rawHtml,
            onInternalLink = onInternalLink,
            onExternalLink = onExternalLink,
            translation = translation,
            translationConfig = translationConfig,
            officialTranslation = officialTranslation,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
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
    val translator = rememberInlineTranslation(
        sourceText = originalText,
        service = translation,
        config = translationConfig,
        translationScope = translationScope,
        officialTranslation = parsedOfficial,
    )
    val displayText = if (translator.showingTranslated && !translator.translatedText.isNullOrBlank()) {
        translator.translatedText.orEmpty()
    } else {
        originalText
    }
    var expanded by remember(originalText) { mutableStateOf(false) }
    val annotated = remember(displayText, originalText, parsedCaption, translator.showingTranslated, colors.accent, onInternalLink, onExternalLink) {
        if (translator.showingTranslated || parsedCaption == null || parsedCaption.links.isEmpty()) {
            AnnotatedString(displayText)
        } else {
            buildCaptionAnnotatedString(
                text = parsedCaption.text,
                links = parsedCaption.links,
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
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val maxWidthPx = constraints.maxWidth
        val canExpand = rememberTextHasOverflow(
            text = annotated,
            style = textStyle,
            maxLines = collapsedLines,
            maxWidthPx = maxWidthPx,
        )
        Column(Modifier.fillMaxWidth()) {
            // Animate ONLY the text container with a critically damped spring so collapse is
            // snappy (no tail stall) and the GlowChip shadow row below is never clipped.
            Column(
                Modifier
                    .fillMaxWidth()
                    .animateContentSize(
                        animationSpec = spring(dampingRatio = 1.0f, stiffness = 520f),
                    ),
            ) {
                BasicText(
                    text = annotated,
                    style = textStyle,
                    maxLines = if (expanded) Int.MAX_VALUE else collapsedLines,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
                translator.errorMessage?.let { err ->
                    Spacer(Modifier.height(6.dp))
                    BasicText(
                        text = stringResource(R.string.translation_inline_error, err),
                        style = TextStyle(
                            color = colors.summary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        ),
                    )
                }
            }
            if (canExpand || translator.available) {
                val chipBackdrop = backdrop ?: rememberCouiBackdrop()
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 6.dp),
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
                    } else if (showTranslateButton) {
                        TranslationGlowChip(
                            controller = translator,
                            backdrop = chipBackdrop,
                            dark = dark,
                        )
                    }
                    if (canExpand) {
                        GlowChip(
                            text = if (expanded) collapseLabel else expandLabel,
                            selected = true,
                            onClick = { expanded = !expanded },
                            backdrop = chipBackdrop,
                            dark = dark,
                        )
                    }
                }
            }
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
): Boolean {
    val measurer = rememberTextMeasurer()
    return remember(text, style, maxLines, maxWidthPx, measurer) {
        if (maxWidthPx <= 0 || text.isEmpty()) {
            false
        } else {
            measurer.measure(
                text = text,
                style = style,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                constraints = Constraints(maxWidth = maxWidthPx),
            ).hasVisualOverflow
        }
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
