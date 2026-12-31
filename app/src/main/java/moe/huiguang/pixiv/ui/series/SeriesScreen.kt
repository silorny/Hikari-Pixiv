/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.series

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.TopAppBarSurface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.SeriesDetail
import moe.huiguang.pixiv.data.model.SeriesLink
import moe.huiguang.pixiv.data.model.WatchedSeriesUpdate
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.net.TranslationTargetLanguage
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.data.store.FavoriteStore
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.GlowSurface
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.PillColorTransitionStiffness
import moe.huiguang.pixiv.design.components.RetryErrorState
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.SecondaryButton
import moe.huiguang.pixiv.design.components.WorkRow
import moe.huiguang.pixiv.design.components.formatUiError
import moe.huiguang.pixiv.design.components.isDarkBackdrop
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.rememberAdaptiveLayoutMetrics
import moe.huiguang.pixiv.ui.common.InlineTranslationController
import moe.huiguang.pixiv.ui.common.IntroCard
import moe.huiguang.pixiv.ui.common.SeriesHeading
import moe.huiguang.pixiv.ui.common.TagTranslationAction
import moe.huiguang.pixiv.ui.common.copyPlainText
import moe.huiguang.pixiv.ui.common.openExternalUrl
import moe.huiguang.pixiv.ui.common.rememberInlineTranslation
import moe.huiguang.pixiv.ui.common.rememberTopBarMenuBounds
import moe.huiguang.pixiv.ui.common.resolveUsableOfficialTranslation
import moe.huiguang.pixiv.ui.common.resolvedTranslationTargetLabel
import moe.huiguang.pixiv.ui.detail.plainCaption
import java.util.Locale

private val SeriesAuthorRowShape = RoundedCornerShape(14.dp)

/**
 * Editorial ColorOS series page for both manga/illust and novel series:
 * proportional cover, series badges, title + right-aligned title
 * translation, clickable author row, metadata strip, IntroCard with translation
 * and expand chips, GlowSurface Watchlist / Read-from-start CTAs, sortable &
 * translatable episode list with cover page-count badges, fast scroller,
 * constant-theme glass top bar, and adaptive landscape two-pane layout.
 */
@Composable
fun SeriesScreen(
    kind: String,
    seriesId: String,
    startId: String,
    api: PixivApi,
    onBack: () -> Unit,
    onOpen: (SeriesLink) -> Unit,
    settings: SettingsStore? = null,
    translation: TranslationService? = null,
    favorites: FavoriteStore? = null,
    onOpenWatchedSeries: () -> Unit = {},
    onOpenAuthor: (String) -> Unit = {},
    onOpenMediaPreview: (imageUrl: String, tag: String) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val resources = LocalResources.current
    val haptics = LocalHapticFeedback.current
    val localeTag = LocalLocale.current.platformLocale.toLanguageTag()
    val backdrop = rememberCouiBackdrop()
    val staticBackdrop = rememberCouiBackdrop()
    val errorBackdrop = rememberCouiBackdrop()
    val effectDark = isDarkBackdrop(colors.background)
    val topBarInsets = CouiTopAppBarDefaults.windowInsets
    // The blur extends below the hit area. Keep the initial cover clear of both.
    val contentTop = topBarInsets.asPaddingValues().calculateTopPadding() +
        CouiTopAppBarDefaults.height + CouiTopAppBarDefaults.bottomExtension
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val isNovel = kind == "novel"
    val layout = rememberAdaptiveLayoutMetrics()
    val isTwoPane = layout.isLandscapeSplit
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val settingsState = settings?.state?.collectAsState()?.value
    val translationConfig = settingsState?.translationConfig
    val listQuality = settingsState?.listQuality ?: ImageQuality.MEDIUM
    val contentFilter = settingsState?.contentFilter ?: ContentFilter()

    var seriesDetail by remember(seriesId, isNovel) { mutableStateOf<SeriesDetail?>(null) }
    var fallbackTitle by remember(seriesId, isNovel) { mutableStateOf<String?>(null) }
    var episodes by remember(seriesId, isNovel) { mutableStateOf<List<SeriesLink>>(emptyList()) }
    var loading by remember(seriesId, isNovel) { mutableStateOf(true) }
    var error by remember(seriesId, isNovel) { mutableStateOf<String?>(null) }
    var loadingMore by remember(seriesId, isNovel) { mutableStateOf(false) }
    var loadMoreError by remember(seriesId, isNovel) { mutableStateOf<String?>(null) }
    var ended by remember(seriesId, isNovel) { mutableStateOf(false) }
    var reloadKey by remember(seriesId, isNovel) { mutableIntStateOf(0) }
    var sortDescending by rememberSaveable(seriesId, isNovel) { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }

    // Episode title batch translation state.
    var translatedEpisodeTitles by remember(seriesId, isNovel) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var episodeTitlesTranslated by rememberSaveable(seriesId, isNovel) { mutableStateOf(false) }
    var translatingEpisodes by remember(seriesId, isNovel) { mutableStateOf(false) }
    var episodesAutoTranslated by rememberSaveable(seriesId, isNovel) { mutableStateOf(false) }
    var autoTranslatedEpisodesOnce by rememberSaveable(seriesId, isNovel) { mutableStateOf(false) }

    val seriesTransCfg = remember(translationConfig) { translationConfig?.forScope(TranslationScope.SERIES) }
    val episodeTranslateAvailable = translation != null && seriesTransCfg?.isEnabled == true
    val resolvedTargetCode = remember(seriesTransCfg?.targetLanguage, localeTag) {
        TranslationTargetLanguage.resolveGoogleCode(
            target = seriesTransCfg?.targetLanguage ?: TranslationTargetLanguage.FOLLOW_APP,
            appLocaleTag = localeTag,
        )
    }
    val targetLangLabel = resolvedTranslationTargetLabel(resolvedTargetCode)
    val autoTranslatedNote = stringResource(R.string.translation_auto_translated_to, targetLangLabel)

    val followedNovels = favorites?.followedSeries?.collectAsState()?.value.orEmpty()
    val followedManga = favorites?.followedMangaSeries?.collectAsState()?.value.orEmpty()
    val watchedCache = favorites?.watchedSeriesCache?.collectAsState()?.value.orEmpty()
    val cachedSnapshot = remember(watchedCache, isNovel, seriesId) {
        watchedCache.firstOrNull { (it.kind == "novel") == isNovel && it.seriesId == seriesId }
    }
    var remoteWatched by remember(seriesId, isNovel) { mutableStateOf<Boolean?>(null) }
    val localWatched = (if (isNovel) seriesId in followedNovels else seriesId in followedManga) || cachedSnapshot != null
    val isWatched = remoteWatched ?: localWatched

    LaunchedEffect(seriesId, startId, reloadKey, isNovel) {
        loading = true
        error = null
        try {
            coroutineScope {
                val detailJob = async {
                    runCatching { api.seriesDetail(isNovel = isNovel, seriesId = seriesId) }.getOrNull()
                }
                val episodesJob = async {
                    if (isNovel) {
                        val content = api.novelSeriesContent(seriesId)
                        if (!content?.episodes.isNullOrEmpty()) {
                            content.episodes
                        } else if (startId.isNotBlank()) {
                            api.seriesEpisodes(
                                seriesId = seriesId,
                                startId = startId,
                                isNovel = true,
                                cap = 20,
                            )
                        } else {
                            emptyList()
                        }
                    } else {
                        if (startId.isNotBlank()) {
                            runCatching { api.illust(startId)?.series?.title }.getOrNull()?.let { fallbackTitle = it }
                        }
                        val loaded = api.seriesEpisodes(
                            seriesId = seriesId,
                            startId = startId,
                            isNovel = false,
                            onProgress = { partial -> episodes = partial },
                        )
                        if (fallbackTitle.isNullOrBlank() && loaded.isNotEmpty()) {
                            runCatching { api.illust(loaded.first().id)?.series?.title }.getOrNull()?.let { fallbackTitle = it }
                        }
                        loaded
                    }
                }
                val detail = detailJob.await()
                val loadedEpisodes = episodesJob.await()
                if (detail != null) {
                    seriesDetail = detail
                    remoteWatched = detail.isWatched || localWatched
                }
                if (loadedEpisodes.isNotEmpty() || episodes.isEmpty()) {
                    episodes = loadedEpisodes
                }
                if (seriesDetail == null) {
                    runCatching { api.seriesDetail(isNovel = isNovel, seriesId = seriesId) }.getOrNull()?.let { meta ->
                        seriesDetail = meta
                        remoteWatched = meta.isWatched || localWatched
                    }
                }
            }
        } catch (c: CancellationException) {
            throw c
        } catch (err: Throwable) {
            if (episodes.isEmpty() && seriesDetail == null) {
                error = formatUiError(err, resources)
            }
        }
        loading = false
    }

    fun runEpisodeTitlesTranslation(auto: Boolean) {
        val cfg = seriesTransCfg
        if (translatingEpisodes) return
        val resolvedOfficial = HashMap<String, String>()
        val needService = ArrayList<SeriesLink>()
        for (ep in episodes) {
            if (ep.title.isBlank() || ep.id in translatedEpisodeTitles) continue
            val official = resolveUsableOfficialTranslation(ep.title, ep.officialTitleTranslation, cfg)
            if (official != null) {
                resolvedOfficial[ep.id] = official.text
            } else {
                needService.add(ep)
            }
        }
        val svc = translation
        if (needService.isEmpty() || svc == null || cfg?.isEnabled != true) {
            if (resolvedOfficial.isNotEmpty()) {
                translatedEpisodeTitles = translatedEpisodeTitles + resolvedOfficial
            }
            if (resolvedOfficial.isNotEmpty() || translatedEpisodeTitles.isNotEmpty()) {
                episodeTitlesTranslated = true
                if (auto) episodesAutoTranslated = true
            }
            return
        }
        translatingEpisodes = true
        scope.launch {
            try {
                val updated = HashMap<String, String>(translatedEpisodeTitles)
                updated.putAll(resolvedOfficial)
                val res = runCatching { svc.translateBatch(needService.map { it.title }, cfg, localeTag) }.getOrNull()
                if (res != null) {
                    needService.forEachIndexed { idx, ep ->
                        val t = res.getOrNull(idx)?.trim().orEmpty()
                        if (t.isNotEmpty()) updated[ep.id] = t
                    }
                }
                if (updated.isNotEmpty()) {
                    translatedEpisodeTitles = updated
                    episodeTitlesTranslated = true
                    if (auto) episodesAutoTranslated = true
                }
            } finally {
                translatingEpisodes = false
            }
        }
    }

    fun toggleEpisodeTitlesTranslation() {
        if (translatingEpisodes) return
        if (episodeTitlesTranslated) {
            episodeTitlesTranslated = false
            episodesAutoTranslated = false
            return
        }
        runEpisodeTitlesTranslation(auto = false)
    }

    val hasAnyOfficialEpisodeTitle = remember(episodes, seriesTransCfg) {
        episodes.any { resolveUsableOfficialTranslation(it.title, it.officialTitleTranslation, seriesTransCfg) != null }
    }
    val showEpisodeTranslateControl = episodeTranslateAvailable || hasAnyOfficialEpisodeTitle

    // Auto-translate episode titles when auto-translate is enabled for SERIES scope (official translations first).
    LaunchedEffect(episodes.size, seriesTransCfg?.isEnabled, seriesTransCfg?.isAutoTranslateReady, hasAnyOfficialEpisodeTitle) {
        if (
            !autoTranslatedEpisodesOnce &&
            episodes.isNotEmpty() &&
            ((episodeTranslateAvailable && seriesTransCfg.isAutoTranslateReady) || hasAnyOfficialEpisodeTitle)
        ) {
            autoTranslatedEpisodesOnce = true
            val shouldAutoTranslate = episodeTranslateAvailable && seriesTransCfg.isAutoTranslateReady
            if (shouldAutoTranslate) {
                runEpisodeTitlesTranslation(auto = true)
            } else {
                val officialMap = buildMap {
                    for (ep in episodes) {
                        resolveUsableOfficialTranslation(ep.title, ep.officialTitleTranslation, seriesTransCfg)
                            ?.let { put(ep.id, it.text) }
                    }
                }
                if (officialMap.isNotEmpty()) {
                    translatedEpisodeTitles = translatedEpisodeTitles + officialMap
                    episodeTitlesTranslated = true
                }
            }
        }
    }

    fun triggerLoadMore() {
        if (loadingMore || episodes.isEmpty()) return
        loadingMore = true
        loadMoreError = null
        scope.launch {
            val last = episodes.last()
            try {
                val more = if (isNovel) {
                    val contentMore = api.novelSeriesContent(
                        seriesId = seriesId,
                        limit = 30,
                        lastOrder = last.order,
                    )?.episodes.orEmpty().filter { ep -> episodes.none { it.id == ep.id } }
                    contentMore.ifEmpty { api.seriesMore(last.id, true, 10) }
                } else {
                    api.seriesMore(last.id, false, 10)
                }
                if (more.isEmpty()) {
                    ended = true
                } else {
                    episodes = (episodes + more)
                        .distinctBy { it.id }
                        .sortedWith(compareBy { if (it.order > 0) it.order else Int.MAX_VALUE })
                }
            } catch (c: CancellationException) {
                throw c
            } catch (err: Throwable) {
                loadMoreError = formatUiError(err, resources)
            }
            loadingMore = false
        }
    }

    val rawSeriesTitle = seriesDetail?.title?.takeIf { it.isNotBlank() }
        ?: cachedSnapshot?.seriesTitle?.takeIf { it.isNotBlank() }
        ?: fallbackTitle?.takeIf { it.isNotBlank() }

    val titleTranslator = rememberInlineTranslation(
        sourceText = rawSeriesTitle.orEmpty(),
        service = translation,
        config = translationConfig,
        translationScope = TranslationScope.SERIES,
        officialTranslation = seriesDetail?.officialTranslation?.title,
    )
    val displaySeriesTitle = when {
        titleTranslator.showingTranslated && !titleTranslator.translatedText.isNullOrBlank() ->
            titleTranslator.translatedText.orEmpty()
        !rawSeriesTitle.isNullOrBlank() -> rawSeriesTitle
        else -> stringResource(R.string.series_title)
    }

    val headerCoverUrl = seriesDetail?.coverUrl?.takeIf { it.isNotBlank() }
        ?: cachedSnapshot?.coverUrl?.takeIf { it.isNotBlank() }
        ?: episodes.firstOrNull { it.thumbUrl.isNotBlank() }?.thumbUrl.orEmpty()
    val authorId = seriesDetail?.authorId?.takeIf { it.isNotBlank() }
        ?: cachedSnapshot?.authorId.orEmpty()
    val authorName = seriesDetail?.authorName?.takeIf { it.isNotBlank() }
        ?: cachedSnapshot?.authorName?.takeIf { it.isNotBlank() }
        ?: episodes.firstOrNull { it.userName.isNotBlank() }?.userName.orEmpty()
    val authorAvatarUrl = seriesDetail?.authorAvatarUrl.orEmpty()
    val totalCount = maxOf(seriesDetail?.total ?: 0, cachedSnapshot?.episodeCount ?: 0, episodes.size)
    val totalCharCount = seriesDetail?.totalCharacterCount ?: 0
    val rawCaption = seriesDetail?.caption.orEmpty()
    val cleanBio = remember(rawCaption) { plainCaption(rawCaption).trim() }
    val seriesUrl = remember(isNovel, seriesId, authorId) {
        if (isNovel) {
            "https://www.pixiv.net/novel/series/$seriesId"
        } else {
            "https://www.pixiv.net/user/${authorId.ifBlank { "0" }}/series/$seriesId"
        }
    }

    fun toggleWatchlist() {
        val nextWatch = !isWatched
        remoteWatched = nextWatch
        haptics.performHapticFeedback(
            if (nextWatch) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff,
        )
        if (isNovel) {
            favorites?.setSeriesFollowed(seriesId, nextWatch)
        } else {
            favorites?.setMangaSeriesFollowed(seriesId, nextWatch)
        }
        val seriesKind = if (isNovel) "novel" else "manga"
        if (nextWatch) {
            val latestEp = episodes.maxByOrNull { it.order } ?: episodes.lastOrNull()
            favorites?.upsertWatchedSeriesSnapshot(
                WatchedSeriesUpdate(
                    seriesId = seriesId,
                    seriesTitle = rawSeriesTitle.orEmpty(),
                    kind = seriesKind,
                    authorId = authorId,
                    authorName = authorName.ifBlank { latestEp?.userName.orEmpty() },
                    latestWorkId = latestEp?.id ?: startId,
                    latestWorkTitle = latestEp?.title.orEmpty(),
                    coverUrl = seriesDetail?.coverUrl?.takeIf { it.isNotBlank() }
                        ?: cachedSnapshot?.coverUrl?.takeIf { it.isNotBlank() }
                        ?: latestEp?.thumbUrl.orEmpty(),
                    episodeCount = totalCount,
                ),
            )
        } else {
            favorites?.removeWatchedSeriesSnapshot(seriesKind, seriesId)
        }
        scope.launch {
            runCatching {
                if (isNovel) {
                    api.watchNovelSeries(seriesId, nextWatch)
                } else {
                    api.watchMangaSeries(seriesId, nextWatch)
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

    val displayedEpisodes = remember(episodes, sortDescending) {
        if (sortDescending) episodes.asReversed() else episodes
    }

    val listState = rememberLazyListState()
    val leftPaneScroll = rememberScrollState()
    val shortScroll = rememberScrollState()
    // Lazy lists skip overscroll when everything fits. Only compose rows eagerly
    // when their thumbnails and padding could fit inside the available viewport.
    val minRowHeight = if (isNovel) 128.dp else 96.dp
    val shortList = minRowHeight * episodes.size <= layout.windowSize.height - contentTop - navBottom
    val titleRevealPx = with(density) { 120.dp.toPx() }
    val showCollapsedTitle by remember(isTwoPane, shortList, titleRevealPx) {
        derivedStateOf {
            if (isTwoPane) {
                leftPaneScroll.value > titleRevealPx
            } else if (shortList) {
                shortScroll.value > titleRevealPx
            } else {
                listState.firstVisibleItemIndex >= 1 ||
                    (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset > titleRevealPx)
            }
        }
    }
    val topBarTitleProgress by animateFloatAsState(
        targetValue = if (showCollapsedTitle) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 460f),
        label = "seriesTopBarTitle",
    )

    val metaLine = buildList {
        if (totalCount > 0) add(stringResource(R.string.series_count, totalCount))
        if (isNovel && totalCharCount > 0) {
            add(stringResource(R.string.series_char_count_fmt, formatCharCount(totalCharCount)))
        }
    }.joinToString(" · ")

    val heading: @Composable () -> Unit = {
        SeriesHeading(
            coverUrl = headerCoverUrl,
            title = displaySeriesTitle,
            isNovel = isNovel,
            isConcluded = seriesDetail?.isConcluded?.takeIf { isNovel },
            onCoverClick = { onOpenMediaPreview(headerCoverUrl, "series_cover_$seriesId") },
        )
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        // Flat sibling backdrop for all GlowSurface/GlowChip controls (prevents self-sampling).
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(staticBackdrop)
                .background(colors.background),
        )
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(errorBackdrop)
                .background(colors.background),
        )
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background)
                .windowInsetsPadding(topBarInsets.only(WindowInsetsSides.Horizontal)),
        ) {
            if (episodes.isEmpty() && seriesDetail == null) {
                when {
                    loading -> {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = stringResource(R.string.search_loading),
                                kind = CouiTextKind.ItemSummary,
                                color = colors.summary,
                            )
                        }
                    }

                    error != null -> {
                        RetryErrorState(
                            error = error,
                            onRetry = { reloadKey++ },
                            backdrop = errorBackdrop,
                        )
                    }

                    else -> {
                        RetryErrorState(
                            error = stringResource(R.string.series_empty),
                            onRetry = { reloadKey++ },
                            backdrop = errorBackdrop,
                        )
                    }
                }
            } else {
                val metadata: @Composable (ScrollableState) -> Unit = { parent ->
                    SeriesMetadataContent(
                        parentScroll = parent,
                        titleTranslator = titleTranslator,
                        authorId = authorId,
                        authorName = authorName,
                        authorAvatarUrl = authorAvatarUrl,
                        metaLine = metaLine,
                        isWatched = isWatched,
                        hasEpisodes = episodes.isNotEmpty(),
                        cleanBio = cleanBio,
                        rawCaption = rawCaption,
                        officialCaptionTranslation = seriesDetail?.officialTranslation?.caption,
                        translation = translation,
                        translationConfig = translationConfig,
                        staticBackdrop = staticBackdrop,
                        onExternalLink = { url -> openExternalUrl(context, url) },
                        onToggleWatch = ::toggleWatchlist,
                        onReadFromStart = { episodes.firstOrNull()?.let(onOpen) },
                        onOpenAuthor = onOpenAuthor,
                        dark = dark,
                        colors = colors,
                    )
                }
                val cover: @Composable () -> Unit = {
                    CenteredReadableBox {
                        Box(Modifier.padding(start = 20.dp, end = 20.dp, top = contentTop, bottom = 10.dp)) {
                            heading()
                        }
                    }
                }
                val details: @Composable () -> Unit = {
                    CenteredReadableBox {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            metadata(if (shortList) shortScroll else listState)
                        }
                    }
                }
                val episodeWidth = if (isTwoPane) layout.windowSize.width else AdaptiveTokens.ReadableMaxWidth
                val header: @Composable () -> Unit = {
                    if (episodes.isNotEmpty() || isTwoPane) {
                        CenteredReadableBox(maxWidth = episodeWidth) {
                            EpisodesHeaderRow(
                                count = totalCount,
                                sortDescending = sortDescending,
                                onToggleSort = { sortDescending = !sortDescending },
                                showTranslateButton = showEpisodeTranslateControl && episodes.isNotEmpty(),
                                translating = translatingEpisodes,
                                translated = episodeTitlesTranslated,
                                autoTranslatedNote = if (episodesAutoTranslated && episodeTitlesTranslated && !translatingEpisodes) autoTranslatedNote else null,
                                onToggleTranslate = ::toggleEpisodeTitlesTranslation,
                                colors = colors,
                                modifier = if (isTwoPane) Modifier else Modifier.padding(top = 12.dp, bottom = 2.dp),
                            )
                        }
                    } else if (loading) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 36.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = stringResource(R.string.search_loading),
                                kind = CouiTextKind.ItemSummary,
                                color = colors.summary,
                            )
                        }
                    }
                }
                val episodeRow: @Composable (SeriesLink) -> Unit = { link ->
                    CenteredReadableBox(maxWidth = episodeWidth) {
                        SeriesEpisodeRow(
                            link = link,
                            isNovel = isNovel,
                            highlighted = link.id == startId,
                            listQuality = listQuality,
                            contentFilter = contentFilter,
                            translatedTitle = if (episodeTitlesTranslated) translatedEpisodeTitles[link.id] else null,
                            onClick = { onOpen(link) },
                        )
                    }
                }
                val footer: @Composable () -> Unit = {
                    SeriesLoadMoreFooter(
                        ended = ended,
                        loadingMore = loadingMore,
                        loadMoreError = loadMoreError,
                        errorBackdrop = errorBackdrop,
                        onRetry = ::triggerLoadMore,
                        colors = colors,
                    )
                }
                Row(Modifier.fillMaxSize()) {
                    if (isTwoPane) {
                        Column(
                            Modifier
                                .width(AdaptiveTokens.AuthorPaneWidth)
                                .fillMaxHeight()
                                .couiVerticalScroll(leftPaneScroll)
                                .padding(
                                    top = contentTop,
                                    bottom = navBottom + 24.dp,
                                    start = 20.dp,
                                    end = 12.dp,
                                ),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            heading()
                            metadata(leftPaneScroll)
                        }
                    }
                    val viewport = Modifier.weight(1f).fillMaxHeight()
                    val padding = if (isTwoPane) {
                        PaddingValues(start = 8.dp, top = contentTop, end = 8.dp, bottom = navBottom + 28.dp)
                    } else {
                        PaddingValues(bottom = navBottom + 28.dp)
                    }
                    if (shortList) {
                        Column(viewport.couiVerticalScroll(shortScroll).padding(padding)) {
                            if (!isTwoPane) {
                                cover()
                                details()
                            }
                            header()
                            displayedEpisodes.forEach { link -> key(link.id) { episodeRow(link) } }
                            if (episodes.size >= 20) footer()
                        }
                    } else {
                        LazyColumn(
                            modifier = viewport,
                            state = listState,
                            overscrollEffect = rememberCouiOverscrollEffect(),
                            contentPadding = padding,
                        ) {
                            if (!isTwoPane) {
                                item(key = "hero") { cover() }
                                item(key = "meta") { details() }
                            }
                            item(key = "episodes-header") { header() }
                            items(displayedEpisodes, key = { it.id }) { link -> episodeRow(link) }
                            if (episodes.size >= 20) item(key = "more") { footer() }
                        }
                    }
                }
            }
        }

        // Floating collapsing Top Bar with constant theme-matched glass buttons.
        val menuBounds = rememberTopBarMenuBounds(offsetY = 8.dp)
        val topBarTitleAlpha = if (isTwoPane) 0.9f.coerceAtLeast(topBarTitleProgress) else topBarTitleProgress
        TopAppBarSurface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
            backdrop = backdrop,
            gradientColor = colors.background,
            dark = effectDark,
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(topBarInsets)
                    .height(CouiTopAppBarDefaults.height)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleTopBarButton(
                    icon = CouiIcons.Outlined.Back,
                    contentDescription = stringResource(R.string.action_back),
                    onClick = onBack,
                    backdrop = backdrop,
                    dark = dark,
                    blurRadius = 20f,
                )
                Text(
                    text = displaySeriesTitle,
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp)
                        .graphicsLayer { alpha = topBarTitleAlpha },
                )
                Box(menuBounds.anchorModifier) {
                    CircleTopBarButton(
                        icon = CouiIcons.Filled.More,
                        contentDescription = stringResource(R.string.action_more),
                        onClick = { menuExpanded = true },
                        backdrop = backdrop,
                        dark = dark,
                        blurRadius = 20f,
                    )
                    Menu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        modifier = menuBounds.menuModifier(minWidth = 188.dp),
                        offset = DpOffset(0.dp, 8.dp),
                        items = listOf(
                            CouiMenuItem(
                                value = 0,
                                text = stringResource(
                                    if (isWatched) R.string.reader_series_unwatch else R.string.series_watchlist_add,
                                ),
                            ),
                            CouiMenuItem(
                                value = 1,
                                text = stringResource(
                                    if (sortDescending) R.string.series_sort_asc else R.string.series_sort_desc,
                                ),
                            ),
                            CouiMenuItem(
                                value = 2,
                                text = stringResource(R.string.detail_copy_link),
                                dividerBefore = true,
                            ),
                            CouiMenuItem(
                                value = 3,
                                text = stringResource(R.string.detail_action_share),
                            ),
                            CouiMenuItem(
                                value = 4,
                                text = stringResource(R.string.detail_action_browser),
                            ),
                        ),
                        onItemClick = touchSelection { menuItem ->
                            menuExpanded = false
                            when (menuItem.value) {
                                0 -> toggleWatchlist()
                                1 -> sortDescending = !sortDescending
                                2 -> copyPlainText(
                                    context,
                                    "pixiv_series",
                                    seriesUrl,
                                    resources.getString(R.string.detail_link_copied),
                                )
                                3 -> {
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, "$displaySeriesTitle\n$seriesUrl")
                                    }
                                    context.startActivity(Intent.createChooser(send, null))
                                }
                                4 -> openExternalUrl(context, seriesUrl)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SeriesMetadataContent(
    parentScroll: ScrollableState,
    titleTranslator: InlineTranslationController,
    authorId: String,
    authorName: String,
    authorAvatarUrl: String,
    metaLine: String,
    isWatched: Boolean,
    hasEpisodes: Boolean,
    cleanBio: String,
    rawCaption: String,
    officialCaptionTranslation: moe.huiguang.pixiv.data.model.OfficialTextTranslation?,
    translation: TranslationService?,
    translationConfig: TranslationConfig?,
    staticBackdrop: CouiBackdrop,
    onExternalLink: (String) -> Unit,
    onToggleWatch: () -> Unit,
    onReadFromStart: () -> Unit,
    onOpenAuthor: (String) -> Unit,
    dark: Boolean,
    colors: com.itos.coui.layout.CouiPageColors,
) {
    if (authorName.isNotBlank() || titleTranslator.available) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (authorName.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clip(SeriesAuthorRowShape)
                        .softClickable(enabled = authorId.isNotBlank(), role = Role.Button) {
                            if (authorId.isNotBlank()) onOpenAuthor(authorId)
                        }
                        .padding(vertical = 4.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(colors.card),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (authorAvatarUrl.isNotBlank()) {
                            RetryableImage(
                                url = authorAvatarUrl,
                                contentDescription = authorName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                imageVector = CouiIcons.Filled.UserCircle,
                                contentDescription = null,
                                tint = colors.summary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    BasicText(
                        text = authorName,
                        style = TextStyle(
                            color = colors.title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (authorId.isNotBlank()) {
                        NextChevron()
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (titleTranslator.available) {
                Spacer(Modifier.width(8.dp))
                TagTranslationAction(
                    controller = titleTranslator,
                    backdrop = staticBackdrop,
                )
            }
        }
    }

    if (metaLine.isNotBlank()) {
        BasicText(
            text = metaLine,
            style = TextStyle(
                color = colors.summary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }

    if (cleanBio.isNotBlank()) {
        IntroCard(
            parentScroll = parentScroll,
            text = cleanBio,
            colors = colors,
            collapsedLines = 3,
            rawHtml = rawCaption,
            onExternalLink = onExternalLink,
            translation = translation,
            translationConfig = translationConfig,
            officialTranslation = officialCaptionTranslation,
            translationScope = TranslationScope.SERIES,
        )
    }

    // Iconless GlowSurface capsule CTAs positioned below IntroCard.
    val accent = CouiTheme.colorSchemeFor(dark).controlAccent
    val watchBg = when {
        !isWatched -> accent
        dark -> Color(0xEAEFF3F6)
        else -> null
    }
    val watchTargetFg = when {
        !isWatched -> Color.White
        dark -> Color(0xFF14171A)
        else -> colors.title
    }
    val watchFg by animateColorAsState(
        targetValue = watchTargetFg,
        animationSpec = spring(dampingRatio = 1f, stiffness = PillColorTransitionStiffness),
        label = "seriesWatchFg",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlowSurface(
            backdrop = staticBackdrop,
            dark = dark,
            modifier = Modifier
                .weight(1f)
                .height(44.dp),
            shape = CouiCapsuleShape,
            preset = SpotlightPreset.ChipTab,
            whiteMaterial = !dark && watchBg == null,
            colored = watchBg,
            staticSurface = true,
            contentSizeKey = isWatched,
            haptic = if (isWatched) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn,
            onClick = onToggleWatch,
        ) {
            BasicText(
                text = stringResource(
                    if (isWatched) R.string.series_watchlist_added else R.string.series_watchlist_add,
                ),
                style = TextStyle(color = watchFg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        GlowSurface(
            backdrop = staticBackdrop,
            dark = dark,
            modifier = Modifier
                .weight(1f)
                .height(44.dp),
            shape = CouiCapsuleShape,
            preset = SpotlightPreset.ChipTab,
            whiteMaterial = !dark,
            colored = if (dark) colors.card else null,
            staticSurface = true,
            interactive = hasEpisodes,
            onClick = if (hasEpisodes) onReadFromStart else null,
        ) {
            val readTint = if (hasEpisodes) colors.title else colors.summary
            BasicText(
                text = stringResource(R.string.series_read_from_start),
                style = TextStyle(color = readTint, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EpisodesHeaderRow(
    count: Int,
    sortDescending: Boolean,
    onToggleSort: () -> Unit,
    showTranslateButton: Boolean,
    translating: Boolean,
    translated: Boolean,
    autoTranslatedNote: String?,
    onToggleTranslate: () -> Unit,
    colors: com.itos.coui.layout.CouiPageColors,
    modifier: Modifier = Modifier,
) {
    val arrowRotation by animateFloatAsState(
        targetValue = if (sortDescending) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "seriesSortArrow",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        val headerLabel = if (count > 0) {
            "${stringResource(R.string.series_all_episodes)} · ${stringResource(R.string.series_count, count)}"
        } else {
            stringResource(R.string.series_all_episodes)
        }
        Text(
            text = headerLabel,
            kind = CouiTextKind.GroupTitle,
            color = colors.summary,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (autoTranslatedNote != null) {
                Text(
                    text = autoTranslatedNote,
                    kind = CouiTextKind.GroupFooter,
                    color = colors.summary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(CouiCapsuleShape)
                        .softClickable(shape = CouiCapsuleShape, role = Role.Button, onClick = onToggleTranslate)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            } else if (showTranslateButton) {
                val translateLabel = stringResource(
                    when {
                        translating -> R.string.translation_loading
                        translated -> R.string.translation_show_original
                        else -> R.string.translation_action
                    },
                )
                Box(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(CouiCapsuleShape)
                        .background(colors.card)
                        .softClickable(
                            enabled = !translating,
                            shape = CouiCapsuleShape,
                            role = Role.Button,
                            onClick = onToggleTranslate,
                        )
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = translateLabel,
                        style = TextStyle(
                            color = colors.title,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }
            }
            Row(
                modifier = Modifier
                    .height(32.dp)
                    .clip(CouiCapsuleShape)
                    .background(colors.card)
                    .softClickable(shape = CouiCapsuleShape, role = Role.Button, onClick = onToggleSort)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BasicText(
                    text = stringResource(if (sortDescending) R.string.series_sort_desc else R.string.series_sort_asc),
                    style = TextStyle(
                        color = colors.title,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
                Image(
                    imageVector = LucideThin.ArrowUp,
                    contentDescription = null,
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer { rotationZ = arrowRotation },
                    colorFilter = ColorFilter.tint(colors.title),
                )
            }
        }
    }
}

@Composable
private fun SeriesEpisodeRow(
    link: SeriesLink,
    isNovel: Boolean,
    highlighted: Boolean,
    listQuality: ImageQuality,
    contentFilter: ContentFilter,
    translatedTitle: String?,
    onClick: () -> Unit,
) {
    val rawItemTitle = link.title.ifBlank { link.id }
    val displayTitle = translatedTitle?.takeIf { it.isNotBlank() } ?: rawItemTitle
    val meta = "${stringResource(R.string.detail_series_order, link.order)} · PID ${link.id}"
    val coverBadge = if (!isNovel && link.pageCount > 1) "P·${link.pageCount}" else null
    WorkRow(
        isNovel = isNovel,
        thumbUrl = link.thumbUrl,
        title = displayTitle,
        author = link.userName,
        meta = meta,
        highlighted = highlighted,
        listQuality = listQuality,
        contentFilter = contentFilter,
        thumbBottomEndBadge = coverBadge,
        onClick = onClick,
    )
}

@Composable
private fun SeriesLoadMoreFooter(
    ended: Boolean,
    loadingMore: Boolean,
    loadMoreError: String?,
    errorBackdrop: CouiBackdrop,
    onRetry: () -> Unit,
    colors: com.itos.coui.layout.CouiPageColors,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            ended -> Text(
                text = stringResource(R.string.series_end),
                kind = CouiTextKind.ItemSummary,
                color = colors.summary,
            )
            loadMoreError != null -> RetryErrorState(
                error = loadMoreError,
                onRetry = onRetry,
                backdrop = errorBackdrop,
                fillScreen = false,
            )
            else -> SecondaryButton(
                text = stringResource(if (loadingMore) R.string.search_loading else R.string.series_load_more),
                onClick = onRetry,
            )
        }
    }
}

private fun formatCharCount(count: Int): String = when {
    count >= 10_000 -> String.format(Locale.getDefault(), "%.1f万", count / 10_000f)
    else -> count.toString()
}
