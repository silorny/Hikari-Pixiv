/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.huiguang.pixiv.ui.common

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.progressbar.ProgressBar
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.OfficialTextTranslation
import moe.huiguang.pixiv.data.model.SeriesDetail
import moe.huiguang.pixiv.data.model.SeriesLink
import moe.huiguang.pixiv.data.model.SeriesNav
import moe.huiguang.pixiv.data.model.WatchedSeriesUpdate
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.store.FavoriteStore
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.WatchSeriesChip
import moe.huiguang.pixiv.design.components.controlSource
import moe.huiguang.pixiv.design.components.rememberControlAnchor
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.withMotion
import moe.huiguang.pixiv.design.shape.CachedCouiShape

private val SeriesTileShape = RoundedCornerShape(14.dp)
private val SeriesThumbShape = RoundedCornerShape(8.dp)
private val SeriesIconBoxShape = RoundedCornerShape(10.dp)
private val SeriesBadgeShape = CachedCouiShape(8.dp, 3f)

/**
 * Redesigned ColorOS editorial series card for Artwork & Novel detail pages:
 * proportional cover beside badges, title and reading progress,
 * FollowChip-style iconless watchlist pill, side-by-side equal-height prev/next
 * episode tiles, full series footer, and shared-view transition into SeriesScreen.
 */
@Composable
fun SeriesSection(
    series: SeriesNav,
    currentId: String,
    isNovel: Boolean,
    api: PixivApi,
    onOpenWork: (String) -> Unit,
    onOpenSeries: () -> Unit,
    insetInGrid: Boolean = false,
    translation: TranslationService? = null,
    translationConfig: TranslationConfig? = null,
    favorites: FavoriteStore? = null,
    officialSeriesTitle: OfficialTextTranslation? = null,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val cardBackdrop = rememberCouiBackdrop()
    val cardAnchor = rememberControlAnchor("series_card_${series.seriesId}", 20.dp)
    val openSeriesWithMotion: () -> Unit = { cardAnchor.withMotion(onOpenSeries) }

    var currentOrder by remember(series.seriesId, currentId, series.order) { mutableIntStateOf(series.order) }
    var prevLink by remember(series.seriesId, currentId, series.prev?.id) { mutableStateOf(series.prev) }
    var nextLink by remember(series.seriesId, currentId, series.next?.id) { mutableStateOf(series.next) }
    var detail by remember(series.seriesId, isNovel) { mutableStateOf<SeriesDetail?>(null) }

    val followedNovels = favorites?.followedSeries?.collectAsState()?.value.orEmpty()
    val followedManga = favorites?.followedMangaSeries?.collectAsState()?.value.orEmpty()
    val watchedCache = favorites?.watchedSeriesCache?.collectAsState()?.value.orEmpty()
    val localWatched = (if (isNovel) series.seriesId in followedNovels else series.seriesId in followedManga) ||
        watchedCache.any { (it.kind == "novel") == isNovel && it.seriesId == series.seriesId }
    var remoteWatched by remember(series.seriesId, isNovel) { mutableStateOf<Boolean?>(null) }
    val isWatched = remoteWatched ?: localWatched

    LaunchedEffect(series.seriesId, currentId, series.prev?.id, series.next?.id, isNovel) {
        runCatching { api.seriesDetail(isNovel = isNovel, seriesId = series.seriesId) }.getOrNull()?.let { meta ->
            detail = meta
            remoteWatched = meta.isWatched || localWatched
        }
        if (isNovel) {
            val needOrderOrNeighbors = currentOrder <= 0 || (prevLink == null && nextLink == null)
            val episodeList = if (needOrderOrNeighbors) {
                runCatching { api.novelSeriesAllEpisodes(series.seriesId) }.getOrDefault(emptyList())
            } else {
                val windowOffset = (currentOrder - 15).coerceAtLeast(0)
                val windowed = runCatching {
                    api.novelSeriesContent(series.seriesId, lastOrder = windowOffset)?.episodes
                }.getOrNull().orEmpty()
                if (windowed.isEmpty() && windowOffset > 0) {
                    runCatching { api.novelSeriesContent(series.seriesId)?.episodes }.getOrNull().orEmpty()
                } else {
                    windowed
                }
            }
            if (episodeList.isNotEmpty()) {
                val byId = episodeList.associateBy { it.id }
                val currentIdx = episodeList.indexOfFirst { it.id == currentId }
                if (currentIdx >= 0) {
                    if (currentOrder <= 0) currentOrder = episodeList[currentIdx].order
                    if (prevLink == null && nextLink == null) {
                        prevLink = episodeList.getOrNull(currentIdx - 1)
                        nextLink = episodeList.getOrNull(currentIdx + 1)
                    }
                }
                prevLink?.let { link -> byId[link.id]?.let { prevLink = it.copy(available = link.available) } }
                nextLink?.let { link -> byId[link.id]?.let { nextLink = it.copy(available = link.available) } }
            }
        } else {
            if (currentOrder <= 0 || (prevLink == null && nextLink == null)) {
                val episodes = runCatching {
                    api.seriesEpisodes(series.seriesId, currentId, isNovel = false)
                }.getOrDefault(emptyList())
                val currentIdx = episodes.indexOfFirst { it.id == currentId }
                if (currentIdx >= 0) {
                    if (currentOrder <= 0) currentOrder = episodes[currentIdx].order
                    if (prevLink == null && nextLink == null) {
                        prevLink = episodes.getOrNull(currentIdx - 1)
                        nextLink = episodes.getOrNull(currentIdx + 1)
                    }
                }
            }
            prevLink?.takeIf { it.thumbUrl.isBlank() || it.userName.isBlank() }?.let { link ->
                runCatching { api.illust(link.id) }.getOrNull()?.let { d ->
                    prevLink = link.copy(
                        thumbUrl = d.thumbUrl,
                        userName = d.userName,
                        illustType = d.illustType,
                    )
                }
            }
            nextLink?.takeIf { it.thumbUrl.isBlank() || it.userName.isBlank() }?.let { link ->
                runCatching { api.illust(link.id) }.getOrNull()?.let { d ->
                    nextLink = link.copy(
                        thumbUrl = d.thumbUrl,
                        userName = d.userName,
                        illustType = d.illustType,
                    )
                }
            }
        }
        // Re-check detail cache in case seriesEpisodes/novelSeriesContent populated it.
        if (detail == null) {
            runCatching { api.seriesDetail(isNovel = isNovel, seriesId = series.seriesId) }.getOrNull()?.let { meta ->
                detail = meta
                remoteWatched = meta.isWatched || localWatched
            }
        }
    }

    val rawTitle = detail?.title?.takeIf { it.isNotBlank() } ?: series.title.ifBlank { series.seriesId }
    val titleTranslator = rememberInlineTranslation(
        sourceText = rawTitle,
        service = translation,
        config = translationConfig,
        translationScope = TranslationScope.SERIES,
        officialTranslation = detail?.officialTranslation?.title ?: officialSeriesTitle,
    )
    val displayTitle = if (
        titleTranslator.showingTranslated &&
        !titleTranslator.translatedText.isNullOrBlank()
    ) {
        titleTranslator.translatedText.orEmpty()
    } else {
        rawTitle
    }

    val headerCoverUrl = detail?.coverUrl.orEmpty()
    val totalCount = detail?.total ?: 0
    val progressText = when {
        currentOrder > 0 && totalCount > 0 -> stringResource(R.string.series_order_of_total_fmt, currentOrder, totalCount)
        currentOrder > 0 -> stringResource(R.string.detail_series_order, currentOrder)
        totalCount > 0 -> stringResource(R.string.series_count, totalCount)
        else -> ""
    }

    fun toggleWatchlist() {
        val nextWatch = !isWatched
        remoteWatched = nextWatch
        haptics.performHapticFeedback(
            if (nextWatch) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff,
        )
        val kindStr = if (isNovel) "novel" else "manga"
        if (isNovel) {
            favorites?.setSeriesFollowed(series.seriesId, nextWatch)
        } else {
            favorites?.setMangaSeriesFollowed(series.seriesId, nextWatch)
        }
        if (nextWatch) {
            val latestWork = nextLink?.takeIf { it.available } ?: prevLink?.takeIf { it.available }
            favorites?.upsertWatchedSeriesSnapshot(
                WatchedSeriesUpdate(
                    seriesId = series.seriesId,
                    seriesTitle = rawTitle,
                    kind = kindStr,
                    authorId = detail?.authorId.orEmpty(),
                    authorName = detail?.authorName?.takeIf { it.isNotBlank() } ?: latestWork?.userName.orEmpty(),
                    latestWorkId = latestWork?.id ?: currentId,
                    latestWorkTitle = latestWork?.title.orEmpty(),
                    coverUrl = headerCoverUrl.ifBlank { latestWork?.thumbUrl.orEmpty() },
                    episodeCount = maxOf(totalCount, currentOrder),
                ),
            )
        } else {
            favorites?.removeWatchedSeriesSnapshot(kindStr, series.seriesId)
        }
        scope.launch {
            runCatching {
                if (isNovel) {
                    api.watchNovelSeries(series.seriesId, nextWatch)
                } else {
                    api.watchMangaSeries(series.seriesId, nextWatch)
                }
            }
        }
        Toast.makeText(
            context,
            resources.getString(
                if (nextWatch) R.string.watched_series_added_toast
                else R.string.watched_series_removed_toast,
            ),
            Toast.LENGTH_SHORT,
        ).show()
    }

    val cardContent: @Composable () -> Unit = {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(CouiPageDefaults.shape)
                .controlSource(cardAnchor, colors.card, afterChildren = true),
        ) {
            // Flat sibling backdrop so WatchSeriesChip (GlowChip) never self-samples.
            Box(
                Modifier
                    .matchParentSize()
                    .couiBackdrop(cardBackdrop)
                    .background(colors.card, CouiPageDefaults.shape),
            )
            Column(Modifier.fillMaxWidth()) {
                SeriesHeading(
                    coverUrl = headerCoverUrl,
                    title = displayTitle,
                    isNovel = isNovel,
                    isConcluded = detail?.isConcluded?.takeIf { isNovel },
                    onCoverClick = openSeriesWithMotion,
                    onOpenSeries = openSeriesWithMotion,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    // Let long progress labels and the watch button wrap independently.
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (progressText.isNotBlank()) {
                            BasicText(
                                text = progressText,
                                style = TextStyle(color = colors.summary, fontSize = 12.sp),
                                modifier = Modifier.padding(end = 6.dp),
                            )
                        }
                        WatchSeriesChip(
                            isWatched = isWatched,
                            unwatchedLabel = stringResource(R.string.series_watchlist_short_add),
                            watchedLabel = stringResource(R.string.series_watchlist_short_added),
                            onClick = ::toggleWatchlist,
                            backdrop = cardBackdrop,
                            dark = dark,
                        )
                    }
                }

                if (totalCount > 0 && currentOrder > 0) {
                    ProgressBar(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 12.dp)
                            .height(3.dp),
                        progress = (currentOrder.toFloat() / totalCount).coerceIn(0f, 1f),
                        thickness = 3.dp,
                        playing = false,
                        showConicLight = false,
                        onSeek = null,
                    )
                }

                // Side-by-side equal-height Prev / Next episode quick-jump tiles.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max)
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SeriesNavTile(
                        label = stringResource(R.string.series_prev),
                        link = prevLink,
                        fallback = stringResource(R.string.series_first),
                        isNext = false,
                        isNovel = isNovel,
                        translation = translation,
                        translationConfig = translationConfig,
                        colors = colors,
                        dark = dark,
                        onOpen = onOpenWork,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    SeriesNavTile(
                        label = stringResource(R.string.series_next),
                        link = nextLink,
                        fallback = stringResource(R.string.series_last),
                        isNext = true,
                        isNovel = isNovel,
                        translation = translation,
                        translationConfig = translationConfig,
                        colors = colors,
                        dark = dark,
                        onOpen = onOpenWork,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }

                Divider()

                // Footer action to open full series page.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .softClickable(role = Role.Button, onClick = openSeriesWithMotion)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText(
                        text = if (totalCount > 0) {
                            stringResource(R.string.series_view_all_fmt, totalCount)
                        } else {
                            stringResource(R.string.series_view)
                        },
                        style = TextStyle(
                            color = colors.accent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                    NextChevron()
                }
            }
        }
    }

    val horizontalPad = if (insetInGrid) 0.dp else 16.dp
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPad),
    ) {
        Text(
            text = stringResource(R.string.detail_series),
            kind = CouiTextKind.GroupTitle,
            color = colors.summary,
            modifier = Modifier.padding(horizontal = if (insetInGrid) 8.dp else 4.dp, vertical = 6.dp),
        )
        cardContent()
    }
}

/** The detail card opens the series. On the series page only the cover opens a preview. */
@Composable
internal fun SeriesHeading(
    coverUrl: String,
    title: String,
    isNovel: Boolean,
    isConcluded: Boolean?,
    onCoverClick: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSeries: (() -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null,
) {
    val colors = CouiPageDefaults.themeColors()
    val dark = CouiTheme.isDark
    val inCard = onOpenSeries != null
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (coverUrl.isNotBlank()) {
            // Use the dimensions returned by the existing request. Limit only the slot,
            // so even panoramic and very tall artwork stays fully visible inside it.
            var ratio by remember(coverUrl) { mutableFloatStateOf(if (isNovel) 2f / 3f else 1f) }
            RetryableImage(
                url = coverUrl,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                onIntrinsicAspectRatio = { ratio = it.coerceIn(0.6f, 2f) },
                modifier = Modifier
                    .sizeIn(maxWidth = 104.dp, maxHeight = 112.dp)
                    .aspectRatio(ratio)
                    .clip(SeriesIconBoxShape)
                    .background(if (inCard) colors.background else colors.card)
                    .softClickable(role = if (inCard) Role.Button else Role.Image, onClick = onCoverClick),
            )
        } else {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(SeriesIconBoxShape)
                    .background(colors.accent.copy(alpha = if (dark) 0.20f else 0.11f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isNovel) CouiIcons.Filled.BookOpen else CouiIcons.Outlined.Album,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(
                modifier = if (onOpenSeries != null) {
                    Modifier.fillMaxWidth().softClickable(role = Role.Button, onClick = onOpenSeries)
                } else Modifier,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SeriesBadge(
                        text = stringResource(if (isNovel) R.string.series_kind_novel else R.string.series_kind_manga),
                        background = CouiTheme.colorSchemeFor(dark).controlAccent,
                        foreground = Color.White,
                    )
                    if (isConcluded != null) {
                        SeriesBadge(
                            text = stringResource(
                                if (isConcluded) R.string.series_status_concluded else R.string.series_status_ongoing,
                            ),
                            background = if (inCard) colors.background else colors.card,
                            foreground = colors.summary,
                        )
                    }
                }
                BasicText(
                    text = title,
                    style = TextStyle(
                        color = colors.title,
                        fontSize = if (inCard) 16.sp else 22.sp,
                        fontWeight = if (inCard) FontWeight.SemiBold else FontWeight.Bold,
                        lineHeight = if (inCard) 22.sp else 30.sp,
                    ),
                    maxLines = if (inCard) 2 else 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            actions?.invoke()
        }
    }
}

@Composable
private fun SeriesBadge(text: String, background: Color, foreground: Color) {
    Box(
        Modifier
            .clip(SeriesBadgeShape)
            .background(background)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        BasicText(
            text = text,
            style = TextStyle(color = foreground, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
        )
    }
}

@Composable
private fun SeriesNavTile(
    label: String,
    link: SeriesLink?,
    fallback: String,
    isNext: Boolean,
    isNovel: Boolean,
    translation: TranslationService?,
    translationConfig: TranslationConfig?,
    colors: com.itos.coui.layout.CouiPageColors,
    dark: Boolean,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val usable = link?.takeIf { it.available }
    val rawTitle = usable?.let { it.title.ifBlank { it.id } } ?: fallback
    val navTitleTranslator = rememberInlineTranslation(
        sourceText = usable?.title.orEmpty(),
        service = translation,
        config = translationConfig,
        translationScope = TranslationScope.SERIES,
        officialTranslation = usable?.officialTitleTranslation,
    )
    val displayTitle = if (
        usable != null &&
        navTitleTranslator.showingTranslated &&
        !navTitleTranslator.translatedText.isNullOrBlank()
    ) {
        navTitleTranslator.translatedText.orEmpty()
    } else {
        rawTitle
    }
    val tileBg = colors.background.copy(alpha = if (dark) 0.65f else 0.78f)
    val thumbUrl = usable?.thumbUrl.orEmpty()
    Row(
        modifier = modifier
            .heightIn(min = 58.dp)
            .clip(SeriesTileShape)
            .background(tileBg)
            .softClickable(enabled = usable != null, shape = SeriesTileShape, role = Role.Button) {
                usable?.let { onOpen(it.id) }
            }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!isNext && thumbUrl.isNotBlank()) {
            RetryableImage(
                url = thumbUrl,
                contentDescription = null,
                contentScale = if (isNovel) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier
                    .size(38.dp, if (isNovel) 57.dp else 38.dp)
                    .clip(SeriesThumbShape)
                    .background(colors.card),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = if (isNext) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            BasicText(
                text = label,
                style = TextStyle(
                    color = if (usable != null) colors.accent else colors.summary.copy(alpha = 0.72f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
            )
            BasicText(
                text = displayTitle,
                style = TextStyle(
                    color = if (usable != null) colors.title else colors.summary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = if (isNext) TextAlign.End else TextAlign.Start,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isNext && thumbUrl.isNotBlank()) {
            RetryableImage(
                url = thumbUrl,
                contentDescription = null,
                contentScale = if (isNovel) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier
                    .size(38.dp, if (isNovel) 57.dp else 38.dp)
                    .clip(SeriesThumbShape)
                    .background(colors.card),
            )
        }
    }
}
