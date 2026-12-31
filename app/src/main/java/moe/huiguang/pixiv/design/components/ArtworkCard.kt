/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.design.components

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.booleanResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.memory.MemoryCache
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiColor
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.CouiTopAppBarButtonDefaults
import kotlin.math.roundToInt
import moe.huiguang.pixiv.App
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.data.store.ContentBadgeKind
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.data.store.ContentFilterPolicy
import moe.huiguang.pixiv.data.store.FavoriteEntry
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.design.shape.CachedCouiShape
import moe.huiguang.pixiv.nav.ViewerReturnSource
import moe.huiguang.pixiv.nav.withViewerReturn

internal val ArtworkCardOuterShape = CachedCouiShape(20.dp, 3f)
private val CardImageRadius = 14.dp
private val CardInnerShape = CachedCouiShape(CardImageRadius, 3f)

private val BadgeShape = CachedCouiShape(8.dp, 3f)
private val BadgeTextStyle = TextStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
private val FavoriteButtonSize = 26.dp // 20.dp card corner minus 7.dp outer inset -> 13.dp concentric radius
private val FavoriteIconSize = 15.dp
private val ButtonOuterInset = 1.dp // 6.dp card padding + 1.dp -> 7.dp from card right & bottom edges
private val CardTextHorizontalPad = 4.dp
private val CardButtonGap = 6.dp

private val WATERFALL_THUMB_RULES = listOf(
    "/c/480x960/" to "/c/240x480/",
    "/c/540x540_70/" to "/c/360x360_70/",
    "/c/600x600/img-master/" to "/c/360x360_70/img-master/",
    "/c/600x600/custom-thumb/" to "/c/360x360_70/custom-thumb/",
)

/** Rewrites large Pixiv thumbnail CDN presets to lighter equivalents for fast waterfall scrolling. */
internal fun downgradeWaterfallThumbUrl(url: String): String {
    if (url.isEmpty()) return url
    for ((from, to) in WATERFALL_THUMB_RULES) {
        if (url.contains(from)) return url.replace(from, to)
    }
    return url
}

internal fun resolveWaterfallThumbUrl(
    thumbUrl: String,
    fullUrl: String,
    quality: ImageQuality,
): String {
    val rawThumb = thumbUrl.ifBlank { fullUrl }
    if (rawThumb.startsWith("android.resource://") || rawThumb.startsWith("local://")) return rawThumb
    return when (quality) {
        ImageQuality.LOW -> downgradeWaterfallThumbUrl(rawThumb)
        ImageQuality.MEDIUM -> rawThumb
        ImageQuality.HIGH, ImageQuality.ORIGINAL -> fullUrl.ifBlank { rawThumb }
    }
}

internal fun waterfallMaxDecodeSizePx(quality: ImageQuality): Int = when (quality) {
    ImageQuality.LOW -> 360
    ImageQuality.MEDIUM -> 600
    ImageQuality.HIGH, ImageQuality.ORIGINAL -> 1080
}

internal fun resolveListThumbUrl(
    thumbUrl: String,
    quality: ImageQuality,
): String {
    if (thumbUrl.isEmpty() || thumbUrl.startsWith("android.resource://") || thumbUrl.startsWith("local://")) {
        return thumbUrl
    }
    return when (quality) {
        ImageQuality.LOW -> downgradeWaterfallThumbUrl(thumbUrl)
        ImageQuality.MEDIUM -> thumbUrl
        ImageQuality.HIGH, ImageQuality.ORIGINAL -> thumbUrl
            .replace(Regex("/c/[0-9]+x[0-9]+(_[^/]+)?/"), "/")
            .replace("_square1200.jpg", "_master1200.jpg")
    }
}

internal fun listMaxDecodeSizePx(quality: ImageQuality): Int = when (quality) {
    ImageQuality.LOW -> 192
    ImageQuality.MEDIUM -> 360
    ImageQuality.HIGH, ImageQuality.ORIGINAL -> 720
}

/** Rewrites a `_p0` page URL when multi-page metadata is still loading. */
internal fun deriveMultiPageUrl(url: String, pageIndex: Int): String =
    if (pageIndex <= 0 || url.isBlank()) url
    else url.replace(Regex("_p0(?=[^0-9]|$)"), "_p$pageIndex")

internal fun resolveDetailImageUrl(
    smallUrl: String,
    regularUrl: String,
    originalUrl: String,
    quality: ImageQuality,
    thumbUrl: String = "",
): String {
    val rawFallback = regularUrl.ifBlank { originalUrl }.ifBlank { smallUrl }.ifBlank { thumbUrl }
    if (rawFallback.startsWith("android.resource://") || rawFallback.startsWith("local://")) return rawFallback
    return when (quality) {
        ImageQuality.LOW -> downgradeWaterfallThumbUrl(smallUrl)
            .ifBlank { thumbUrl }
            .ifBlank { regularUrl.replace("/img-master/", "/c/360x360_70/img-master/") }
            .ifBlank { originalUrl }
        ImageQuality.MEDIUM -> smallUrl
            .ifBlank { regularUrl.replace("/img-master/", "/c/540x540_70/img-master/") }
            .ifBlank { thumbUrl }
            .ifBlank { originalUrl }
        ImageQuality.HIGH -> regularUrl
            .ifBlank { originalUrl }
            .ifBlank { smallUrl }
            .ifBlank { thumbUrl }
        ImageQuality.ORIGINAL -> originalUrl
            .ifBlank { regularUrl }
            .ifBlank { smallUrl }
            .ifBlank { thumbUrl }
    }
}

internal fun detailMaxDecodeSizePx(quality: ImageQuality): Int = when (quality) {
    ImageQuality.LOW -> 480
    ImageQuality.MEDIUM -> 960
    ImageQuality.HIGH -> 1600
    ImageQuality.ORIGINAL -> 0
}

/**
 * The one media card used by home, search results and user pages.
 *
 * Illustrations and manga show their aspect-matched cover plus multi-page
 * (`P·N`) and R-18/R-18G/AI badges; novels use a vertical cover ratio, word-count badge
 * and a brief excerpt so all three types sit naturally in the same waterfall.
 */
@Composable
fun ArtworkCard(
    item: SearchItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showAuthor: Boolean = true,
    revealR18: Boolean = true,
    contentFilter: ContentFilter = ContentFilter(
        r18 = if (revealR18) ContentFilterPolicy.SHOW else ContentFilterPolicy.BLUR,
        r18g = if (revealR18) ContentFilterPolicy.SHOW else ContentFilterPolicy.BLUR,
    ),
    maskBlockedTags: Boolean = false,
    lowQualityThumb: Boolean = false,
    imageQuality: ImageQuality = if (lowQualityThumb) ImageQuality.LOW else ImageQuality.MEDIUM,
    colors: CouiPageColors = CouiPageDefaults.themeColors(),
    dark: Boolean = CouiTheme.isDark,
    cardIndication: IndicationNodeFactory = rememberCardPressIndication(ArtworkCardOuterShape, dark),
    titleStyle: TextStyle = rememberCouiTextStyle(CouiTextKind.ItemTitle).copy(
        color = colors.title,
        textAlign = TextAlign.Start,
    ),
    summaryStyle: TextStyle = rememberCouiTextStyle(CouiTextKind.ItemSummary).copy(
        color = colors.summary,
        textAlign = TextAlign.Start,
    ),
    accentSummaryStyle: TextStyle = summaryStyle.copy(color = colors.accent),
    backdrop: CouiBackdrop? = null,
    isLiked: Boolean = item.isBookmarked,
    showFavoriteButton: Boolean = true,
    onToggleLike: (() -> Unit)? = null,
    textMeasurer: TextMeasurer = rememberTextMeasurer(),
) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val isNovel = item.category == SearchCategory.NOVEL
    val isManga = item.category == SearchCategory.MANGA
    // Novels do not report image pixel dimensions; Pixiv covers are ~427x600.
    val ratio = item.aspectRatio?.takeIf { it > 0.1f } ?: if (isNovel) 1.38f else 0.75f
    val maskBlur = contentFilter.shouldBlur(item.xRestrict, item.aiType, item.tags, maskBlockedTags)
    val contentBadges = contentFilter.activeBadges(item.xRestrict, item.aiType, item.tags, maskBlockedTags)
    val imageUrl = resolveWaterfallThumbUrl(item.thumbUrl, item.fullUrl, imageQuality)
    val appContainer = (LocalContext.current.applicationContext as? App)?.container
    val pendingCover = appContainer?.pendingCover
    // Only the click reads the key, so loading thumbnails never recompose the grid.
    val coverKey = remember(item.id, imageUrl) { mutableStateOf<MemoryCache.Key?>(null) }
    // A covered image must include the blur, mask and badges but exclude the navigation bar.
    val anchor = rememberArtworkAnchor(item.id to imageUrl, CardImageRadius, imageUrl.isNotBlank())
    val density = LocalDensity.current
    val returnSource = remember(item.id, imageUrl, density, colors.background) {
        ViewerReturnSource(
            cornerRadiusPx = with(density) { CardImageRadius.toPx() },
            isCrop = true,
            slotColor = colors.background.toArgb(),
        )
    }
    val description = remember(item.title, item.userName) {
        when {
            item.title.isNotBlank() && item.userName.isNotBlank() -> "${item.title} · ${item.userName}"
            item.title.isNotBlank() -> item.title
            else -> item.userName
        }
    }

    Column(
        modifier = modifier
            .background(colors.card, ArtworkCardOuterShape)
            .captureBeforePress(anchor, dwell = true)
            .clickable(
                interactionSource = interaction,
                indication = cardIndication,
                role = Role.Button,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    pendingCover?.offer(item.id, isNovel, coverKey.value, maskBlur, SystemClock.elapsedRealtime())
                    returnSource.withViewerReturn { anchor.withMotion(onClick) }
                },
            )
            .padding(6.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio((1f / ratio).coerceIn(0.45f, 1.8f))
                .onGloballyPositioned { returnSource.layout = it }
                .cardCapture(anchor, maskBlur, contentBadges, dark)
                .clip(CardInnerShape)
                .background(colors.background),
        ) {
            RetryableImage(
                url = imageUrl,
                contentDescription = description,
                contentScale = ContentScale.Crop,
                placeholderColor = colors.background.copy(alpha = 0.5f),
                allowRgb565 = imageQuality != ImageQuality.ORIGINAL,
                maxDecodeSizePx = if (maskBlur) 64 else waterfallMaxDecodeSizePx(imageQuality),
                showLoadingSpinner = !maskBlur,
                onReadyChanged = anchor?.let { source -> { source.ready = it } },
                onCacheKey = { coverKey.value = it },
                spinnerColor = colors.accent.copy(alpha = 0.72f),
                spinnerSize = 24.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (returnSource.hiddenForLanding) 0f else 1f }
                    .artworkSource(anchor)
                    .then(if (maskBlur) Modifier.blur(8.dp) else Modifier),
            )
            if (maskBlur) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color(0x55000000)),
                    contentAlignment = Alignment.Center,
                ) {
                    val badgesToShow = contentBadges.ifEmpty { listOf(ContentBadgeKind.R18) }
                    ContentBadgeRow(badges = badgesToShow, dark = dark)
                }
            } else if (contentBadges.isNotEmpty()) {
                ContentBadgeRow(
                    badges = contentBadges,
                    dark = dark,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                )
            }
            val metaBadge = when {
                isNovel -> if (item.textCount > 0) {
                    stringResource(R.string.card_novel_words, formatCharCount(item.textCount))
                } else {
                    stringResource(R.string.filter_novel)
                }

                item.pageCount > 1 -> {
                    val prefix = if (isManga) "${stringResource(R.string.filter_manga)} · " else ""
                    "${prefix}P·${item.pageCount}"
                }

                isManga -> stringResource(R.string.filter_manga)
                else -> null
            }
            if (metaBadge != null) {
                CornerBadge(
                    text = metaBadge,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp),
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        val rawTitleText = item.title.ifBlank { stringResource(R.string.untitled_work) }
        val novelTranslationConfig = if (isNovel && appContainer != null) {
            appContainer.settings.state.collectAsState().value.translationConfig
        } else {
            null
        }
        val titleText = if (isNovel && item.title.isNotBlank() && appContainer != null && novelTranslationConfig != null) {
            moe.huiguang.pixiv.ui.common.rememberTranslatedNovelTitle(
                title = item.title,
                service = appContainer.translation,
                config = novelTranslationConfig,
            ).ifBlank { rawTitleText }
        } else {
            rawTitleText
        }
        val rawSeriesText = if (isNovel && !item.seriesTitle.isNullOrBlank()) item.seriesTitle.orEmpty() else null
        val seriesText = if (rawSeriesText != null && appContainer != null && novelTranslationConfig != null) {
            moe.huiguang.pixiv.ui.common.rememberTranslatedNovelTitle(
                title = rawSeriesText,
                service = appContainer.translation,
                config = novelTranslationConfig,
            ).ifBlank { rawSeriesText }
        } else {
            rawSeriesText
        }
        val descText = if (isNovel && item.description.isNotBlank()) item.description else null
        val authorText = if (showAuthor && item.userName.isNotBlank()) item.userName else null
        if (!showFavoriteButton) {
            BasicText(
                text = titleText,
                style = titleStyle,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = CardTextHorizontalPad),
            )
            if (seriesText != null) {
                BasicText(
                    text = seriesText,
                    style = accentSummaryStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = CardTextHorizontalPad, vertical = 1.dp),
                )
            }
            if (descText != null) {
                BasicText(
                    text = descText,
                    style = summaryStyle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = CardTextHorizontalPad, vertical = 2.dp),
                )
            }
            if (authorText != null) {
                BasicText(
                    text = authorText,
                    style = summaryStyle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = CardTextHorizontalPad, vertical = 2.dp),
                )
            } else if (descText == null) {
                Spacer(Modifier.height(4.dp))
            }
        } else {
            ArtworkCardFooter(
                titleText = titleText,
                seriesText = seriesText,
                descText = descText,
                authorText = authorText,
                titleStyle = titleStyle,
                summaryStyle = summaryStyle,
                accentSummaryStyle = accentSummaryStyle,
                colors = colors,
                dark = dark,
                backdrop = backdrop,
                isLiked = isLiked,
                onToggleLike = onToggleLike,
                textMeasurer = textMeasurer,
            )
        }
    }
}

/** Converts a [SearchItem] into a [FavoriteEntry] for optimistic bookmark toggles. */
fun SearchItem.toFavoriteEntry(): FavoriteEntry = FavoriteEntry(
    id = id,
    title = title,
    thumbUrl = thumbUrl,
    userName = userName,
    userId = userId,
    kind = if (category == SearchCategory.NOVEL) HistoryEntry.KIND_NOVEL else HistoryEntry.KIND_ILLUST,
    savedAt = System.currentTimeMillis(),
    illustType = when (category) {
        SearchCategory.NOVEL -> -1
        SearchCategory.MANGA -> 1
        SearchCategory.ILLUST -> 0
    },
)

/**
 * Resolves the effective favorite state for [item], combining [fallbackLiked]
 * with live in-session [EngagementRepository] state overrides.
 */
fun resolveCardLiked(
    item: SearchItem,
    bookmarkedIllusts: Map<String, Boolean>,
    bookmarkedNovels: Map<String, Boolean>,
    fallbackLiked: Boolean = item.isBookmarked,
): Boolean {
    val override = if (item.category == SearchCategory.NOVEL) {
        bookmarkedNovels[item.id]
    } else {
        bookmarkedIllusts[item.id]
    }
    return override ?: fallbackLiked
}

private data class CardTextBlockSpec(
    val text: String,
    val style: TextStyle,
    val maxLines: Int,
    val topPadPx: Int,
    val bottomPadPx: Int,
)

internal enum class CardBlockAvoidMode {
    FULL_WIDTH,
    SPLIT_SECOND_LINE,
    AVOID_WHOLE,
}

internal data class CardFullBlockMetric(
    val lineCount: Int,
    val heightPx: Int,
    val line0BottomPx: Int,
    val topPadPx: Int,
    val bottomPadPx: Int,
)

/**
 * Computes per-block avoidance mode for waterfall cards:
 * - 1 line: avoid only if single line touches button horizontally;
 * - 2 lines with room on line 2: full width, zero reflow;
 * - 2 lines without room on line 2: keep line 1 full width, avoid from line 2;
 * - 3+ lines: keep line 1 and any block strictly above the button's Y-band full width,
 *   narrowing only the bottom blocks (or splitting the straddling block's 2nd line) that intersect it.
 */
internal fun computeFooterAvoidanceModes(
    metrics: List<CardFullBlockMetric>,
    lastLineWidthPx: Float,
    wAvoidPx: Int,
    btnClearancePx: Int,
    bottomPadPx: Int,
): List<CardBlockAvoidMode> {
    if (metrics.isEmpty()) return emptyList()
    val totalLines = metrics.sumOf { it.lineCount }
    if (totalLines <= 1) {
        return listOf(
            if (lastLineWidthPx > wAvoidPx) CardBlockAvoidMode.AVOID_WHOLE else CardBlockAvoidMode.FULL_WIDTH,
        )
    }
    if (totalLines == 2) {
        if (lastLineWidthPx <= wAvoidPx) {
            return List(metrics.size) { CardBlockAvoidMode.FULL_WIDTH }
        }
        return if (metrics.size == 1) {
            listOf(CardBlockAvoidMode.SPLIT_SECOND_LINE)
        } else {
            metrics.indices.map { i ->
                if (i == 0) CardBlockAvoidMode.FULL_WIDTH else CardBlockAvoidMode.AVOID_WHOLE
            }
        }
    }

    var estimatedY = 0
    for (i in metrics.indices) {
        val m = metrics[i]
        if (i > 0) estimatedY += m.topPadPx
        estimatedY += m.heightPx + m.bottomPadPx
    }
    val line0Bottom = metrics[0].line0BottomPx
    val estimatedTotalH = maxOf(estimatedY + bottomPadPx, line0Bottom + btnClearancePx)
    val avoidStartY = maxOf(line0Bottom, estimatedTotalH - btnClearancePx)

    var curY = 0
    return metrics.mapIndexed { i, m ->
        val topY = curY + if (i > 0) m.topPadPx else 0
        val fullBottomY = topY + m.heightPx
        val line0EndY = topY + m.line0BottomPx
        curY = fullBottomY + m.bottomPadPx
        when {
            fullBottomY <= avoidStartY -> CardBlockAvoidMode.FULL_WIDTH
            i == 0 && m.lineCount >= 2 -> CardBlockAvoidMode.SPLIT_SECOND_LINE
            m.lineCount >= 2 && line0EndY <= avoidStartY -> CardBlockAvoidMode.SPLIT_SECOND_LINE
            else -> CardBlockAvoidMode.AVOID_WHOLE
        }
    }
}

private data class PlacedCardText(
    val layout: TextLayoutResult,
    val xPx: Float,
    val yPx: Float,
)

private class PlacedCardTextBuffer {
    var items: List<PlacedCardText> = emptyList()
}

@Composable
private fun ArtworkCardFooter(
    titleText: String,
    seriesText: String?,
    descText: String?,
    authorText: String?,
    titleStyle: TextStyle,
    summaryStyle: TextStyle,
    accentSummaryStyle: TextStyle,
    colors: CouiPageColors,
    dark: Boolean,
    backdrop: CouiBackdrop?,
    isLiked: Boolean,
    onToggleLike: (() -> Unit)?,
    textMeasurer: TextMeasurer,
) {
    val density = LocalDensity.current
    val hPadPx = with(density) { CardTextHorizontalPad.roundToPx() }
    val bottomPadPx = with(density) { 2.dp.roundToPx() }
    val seriesPadVPx = with(density) { 1.dp.roundToPx() }
    val blockPadVPx = with(density) { 2.dp.roundToPx() }
    val btnOuterInsetPx = with(density) { ButtonOuterInset.roundToPx() }
    val btnGapPx = with(density) { CardButtonGap.roundToPx() }
    val topBreathGapPx = with(density) { 3.dp.roundToPx() }

    val blocks = remember(titleText, seriesText, descText, authorText, titleStyle, accentSummaryStyle, summaryStyle, seriesPadVPx, blockPadVPx) {
        buildList {
            add(CardTextBlockSpec(titleText, titleStyle, maxLines = 2, topPadPx = 0, bottomPadPx = 0))
            if (seriesText != null) {
                add(CardTextBlockSpec(seriesText, accentSummaryStyle, maxLines = 1, topPadPx = seriesPadVPx, bottomPadPx = seriesPadVPx))
            }
            if (descText != null) {
                add(CardTextBlockSpec(descText, summaryStyle, maxLines = 2, topPadPx = blockPadVPx, bottomPadPx = blockPadVPx))
            }
            if (authorText != null) {
                add(CardTextBlockSpec(authorText, summaryStyle, maxLines = 2, topPadPx = blockPadVPx, bottomPadPx = blockPadVPx))
            }
        }
    }
    val accessibleSummary = remember(blocks) { blocks.joinToString(" · ") { it.text } }
    val drawBuffer = remember { PlacedCardTextBuffer() }

    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { text = AnnotatedString(accessibleSummary) }
            .drawBehind {
                for (entry in drawBuffer.items) {
                    drawText(
                        textLayoutResult = entry.layout,
                        topLeft = Offset(entry.xPx, entry.yPx),
                    )
                }
            },
        content = {
            CardFavoriteButton(
                liked = isLiked,
                dark = dark,
                colors = colors,
                backdrop = backdrop,
                onClick = onToggleLike,
            )
        },
    ) { measurables, constraints ->
        val btnPlaceable = measurables[0].measure(Constraints(minWidth = 0, minHeight = 0))
        val containerW = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            btnPlaceable.width + btnOuterInsetPx + hPadPx * 2 + 120
        }
        val wFullPx = (containerW - hPadPx * 2).coerceAtLeast(1)
        val avoidReservePx = (btnOuterInsetPx + btnPlaceable.width + btnGapPx - hPadPx).coerceAtLeast(0)
        val wAvoidPx = (wFullPx - avoidReservePx).coerceAtLeast(1)
        val btnClearancePx = (btnPlaceable.height - with(density) { 2.dp.roundToPx() }).coerceAtLeast(1)

        val fullLayouts = blocks.map { spec ->
            textMeasurer.measure(
                text = spec.text,
                style = spec.style,
                overflow = TextOverflow.Ellipsis,
                maxLines = spec.maxLines,
                constraints = Constraints(maxWidth = wFullPx),
                layoutDirection = layoutDirection,
            )
        }
        val totalFullLines = fullLayouts.sumOf { it.lineCount }
        val lastLayout = fullLayouts.last()
        val lastLineIdx = (lastLayout.lineCount - 1).coerceAtLeast(0)
        val lastLineWidthPx = lastLayout.getLineRight(lastLineIdx) - lastLayout.getLineLeft(lastLineIdx)

        val metrics = blocks.mapIndexed { i, spec ->
            val layout = fullLayouts[i]
            CardFullBlockMetric(
                lineCount = layout.lineCount,
                heightPx = layout.size.height,
                line0BottomPx = layout.getLineBottom(0).toInt(),
                topPadPx = spec.topPadPx,
                bottomPadPx = spec.bottomPadPx,
            )
        }
        val modes = computeFooterAvoidanceModes(
            metrics = metrics,
            lastLineWidthPx = lastLineWidthPx,
            wAvoidPx = wAvoidPx,
            btnClearancePx = btnClearancePx,
            bottomPadPx = bottomPadPx,
        )

        fun textX(layout: TextLayoutResult): Float =
            if (layoutDirection == LayoutDirection.Rtl) {
                (containerW - hPadPx - layout.size.width).toFloat()
            } else {
                hPadPx.toFloat()
            }

        val placed = ArrayList<PlacedCardText>(blocks.size + 1)
        val footerH: Int
        val btnY: Int
        if (totalFullLines <= 1) {
            val singleLayout = if (modes[0] == CardBlockAvoidMode.AVOID_WHOLE) {
                textMeasurer.measure(
                    text = blocks[0].text,
                    style = blocks[0].style,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = blocks[0].maxLines,
                    constraints = Constraints(maxWidth = wAvoidPx),
                    layoutDirection = layoutDirection,
                )
            } else {
                fullLayouts[0]
            }
            val contentH = singleLayout.size.height
            footerH = maxOf(contentH + bottomPadPx * 2, btnPlaceable.height + btnOuterInsetPx * 2)
            val y = ((footerH - contentH) / 2f).coerceAtLeast(0f)
            placed.add(PlacedCardText(singleLayout, textX(singleLayout), y))
            btnY = ((footerH - btnPlaceable.height) / 2f).roundToInt()
        } else {
            var curY = 0
            for (i in blocks.indices) {
                val spec = blocks[i]
                val full = fullLayouts[i]
                val blockTopY = curY + if (i > 0) spec.topPadPx else 0
                when (modes[i]) {
                    CardBlockAvoidMode.FULL_WIDTH -> {
                        placed.add(PlacedCardText(full, textX(full), blockTopY.toFloat()))
                        curY = blockTopY + full.size.height + spec.bottomPadPx
                    }

                    CardBlockAvoidMode.SPLIT_SECOND_LINE -> {
                        val splitIdx = full.getLineEnd(0, visibleEnd = false).coerceIn(0, spec.text.length)
                        val firstLine = spec.text.substring(0, splitIdx).trimEnd('\r', '\n', ' ')
                        val restText = spec.text.substring(splitIdx).trimStart()
                        val firstLayout = textMeasurer.measure(
                            text = firstLine,
                            style = spec.style,
                            maxLines = 1,
                            softWrap = false,
                            constraints = Constraints(maxWidth = wFullPx),
                            layoutDirection = layoutDirection,
                        )
                        placed.add(PlacedCardText(firstLayout, textX(firstLayout), blockTopY.toFloat()))
                        var blockBottomY = blockTopY + firstLayout.size.height
                        if (restText.isNotEmpty()) {
                            val restLayout = textMeasurer.measure(
                                text = restText,
                                style = spec.style,
                                overflow = TextOverflow.Ellipsis,
                                maxLines = 1,
                                constraints = Constraints(maxWidth = wAvoidPx),
                                layoutDirection = layoutDirection,
                            )
                            val line2Offset = if (full.lineCount >= 2) full.getLineTop(1).toInt() else firstLayout.size.height
                            val restTopY = blockTopY + line2Offset
                            placed.add(PlacedCardText(restLayout, textX(restLayout), restTopY.toFloat()))
                            blockBottomY = maxOf(blockBottomY, restTopY + restLayout.size.height)
                        }
                        curY = blockBottomY + spec.bottomPadPx
                    }

                    CardBlockAvoidMode.AVOID_WHOLE -> {
                        val avoided = textMeasurer.measure(
                            text = spec.text,
                            style = spec.style,
                            overflow = TextOverflow.Ellipsis,
                            maxLines = spec.maxLines,
                            constraints = Constraints(maxWidth = wAvoidPx),
                            layoutDirection = layoutDirection,
                        )
                        placed.add(PlacedCardText(avoided, textX(avoided), blockTopY.toFloat()))
                        curY = blockTopY + avoided.size.height + spec.bottomPadPx
                    }
                }
            }
            val lastIdx = placed.lastIndex
            val lastPlaced = placed[lastIdx]
            val lastLineIdx = (lastPlaced.layout.lineCount - 1).coerceAtLeast(0)
            val lastLineMidOffset =
                (lastPlaced.layout.getLineTop(lastLineIdx) + lastPlaced.layout.getLineBottom(lastLineIdx)) / 2f
            val lastLineCenterY = lastPlaced.yPx + lastLineMidOffset
            // Keep the concentric favorite button clear of Line 1 glyphs on compact 2-line cards.
            val minBtnY = (fullLayouts[0].getLineBottom(0) - with(density) { 1.dp.toPx() }).roundToInt().coerceAtLeast(0)
            val btnHalfH = btnPlaceable.height / 2f
            val desiredBtnY = (lastLineCenterY - btnHalfH).roundToInt()
            btnY = desiredBtnY.coerceAtLeast(minBtnY)
            // When the button is clamped beneath Line 1 on a 2+ block card (Title + Author), shift the
            // last block slightly down so the author baseline stays vertically centered with the button.
            if (placed.size >= 2 && btnY > desiredBtnY) {
                val shiftPx = (btnY + btnHalfH) - lastLineCenterY
                if (shiftPx > 0.5f) {
                    placed[lastIdx] = lastPlaced.copy(yPx = lastPlaced.yPx + shiftPx)
                    curY = maxOf(
                        curY,
                        (lastPlaced.yPx + shiftPx + lastPlaced.layout.size.height + blocks.last().bottomPadPx).roundToInt(),
                    )
                }
            }
            footerH = maxOf(curY + bottomPadPx, btnY + btnPlaceable.height + btnOuterInsetPx)
        }
        drawBuffer.items = placed

        val btnX = containerW - btnOuterInsetPx - btnPlaceable.width
        layout(containerW, footerH) {
            btnPlaceable.placeRelative(btnX, btnY)
        }
    }
}

@Composable
private fun CardFavoriteButton(
    liked: Boolean,
    dark: Boolean,
    colors: CouiPageColors,
    backdrop: CouiBackdrop?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val feedback = if (liked) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn
    val favoriteColor = if (dark) CouiColor.Night.RED else CouiColor.Day.RED
    val tint = if (liked) Color.White else colors.summary
    val label = stringResource(if (liked) R.string.detail_favorited_short else R.string.detail_favorite)

    if (backdrop != null) {
        GlowSurface(
            backdrop = backdrop,
            dark = dark,
            modifier = modifier.size(FavoriteButtonSize),
            shape = CouiTopAppBarButtonDefaults.circleShape,
            cornerWeight = 2f,
            preset = SpotlightPreset.OpaqueSmall2,
            blurRadius = if (liked) 0f else 20f,
            whiteMaterial = !dark && !liked,
            colored = if (liked) favoriteColor else null,
            contourColor = null,
            interactive = onClick != null,
            cancelSpotlightOnScroll = true,
            haptic = feedback,
            onClick = onClick,
            foregroundComposition = true,
            staticSurface = true,
            fixedSize = FavoriteButtonSize,
        ) {
            Image(
                imageVector = if (liked) CouiIcons.Filled.Favorite else CouiIcons.Outlined.Favorite,
                contentDescription = label,
                colorFilter = ColorFilter.tint(tint),
                modifier = Modifier.size(FavoriteIconSize),
            )
        }
    } else {
        val fallbackBg = when {
            liked -> favoriteColor
            dark -> Color(0xFF2C2C2E)
            else -> Color(0xFFF6F7F9)
        }
        val fallbackBorder = if (dark) Color(0x26FFFFFF) else Color(0x1A000000)
        Box(
            modifier = modifier
                .size(FavoriteButtonSize)
                .clip(CircleShape)
                .background(fallbackBg, CircleShape)
                .then(
                    if (!liked) Modifier.border(0.5.dp, fallbackBorder, CircleShape) else Modifier,
                )
                .then(
                    if (onClick != null) {
                        Modifier
                            .softClickable(
                                dark = dark,
                                role = Role.Button,
                                haptic = feedback,
                                onClick = onClick,
                            )
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                imageVector = if (liked) CouiIcons.Filled.Favorite else CouiIcons.Outlined.Favorite,
                contentDescription = label,
                colorFilter = ColorFilter.tint(tint),
                modifier = Modifier.size(FavoriteIconSize),
            )
        }
    }
}

@Composable
private fun formatCharCount(count: Int): String {
    val useMyriad = booleanResource(R.bool.use_myriad_unit)
    return when {
        useMyriad && count >= 10_000 -> stringResource(R.string.count_unit_myriad, count / 10_000f)
        count >= 1_000 -> stringResource(R.string.count_unit_thousand, count / 1_000f)
        else -> count.toString()
    }
}

@Composable
internal fun ContentBadgeRow(
    badges: List<ContentBadgeKind>,
    dark: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    if (badges.isEmpty()) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        badges.forEach { badge ->
            ContentKindBadge(kind = badge, dark = dark, compact = compact)
        }
    }
}

@Composable
private fun ContentKindBadge(
    kind: ContentBadgeKind,
    dark: Boolean,
    compact: Boolean = false,
) {
    val label = when (kind) {
        ContentBadgeKind.R18G -> "R-18G"
        ContentBadgeKind.R18 -> "R-18"
        ContentBadgeKind.AI -> "AI"
        ContentBadgeKind.BLOCKED -> stringResource(R.string.content_badge_blocked)
    }
    val bg = when (kind) {
        ContentBadgeKind.R18G -> if (dark) Color(0xE07B2CBF) else Color(0xE05B189A)
        ContentBadgeKind.R18 -> if (dark) Color(0xDFD64545) else Color(0xD9C83A3A)
        ContentBadgeKind.AI -> if (dark) Color(0xDF0097A7) else Color(0xD900838F)
        ContentBadgeKind.BLOCKED -> if (dark) Color(0xE0E67E22) else Color(0xE0D96B1B)
    }
    CornerBadge(
        text = label,
        background = bg,
        borderColor = null,
        compact = compact,
    )
}

@Composable
internal fun CornerBadge(
    text: String,
    modifier: Modifier = Modifier,
    background: Color = Color(0xB8000000),
    borderColor: Color? = Color(0x2EFFFFFF),
    compact: Boolean = false,
) {
    Box(
        modifier
            .background(background, BadgeShape)
            .then(if (borderColor != null) Modifier.border(0.5.dp, borderColor, BadgeShape) else Modifier)
            .padding(
                horizontal = if (compact) 4.dp else 6.dp,
                vertical = if (compact) 1.dp else 2.dp,
            ),
    ) {
        BasicText(
            text = text,
            style = if (compact) BadgeTextStyle.copy(fontSize = 8.sp) else BadgeTextStyle,
        )
    }
}
