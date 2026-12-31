/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.pixivision

import moe.huiguang.pixiv.design.components.movingHeader
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.TopAppBarSurface
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.PixivisionBlock
import moe.huiguang.pixiv.data.model.PixivisionDetail
import moe.huiguang.pixiv.data.model.PixivisionSummary
import moe.huiguang.pixiv.data.model.PixivisionWork
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.repo.EngagementEvent
import moe.huiguang.pixiv.data.repo.EngagementKind
import moe.huiguang.pixiv.data.repo.EngagementRepository
import moe.huiguang.pixiv.data.store.FavoriteEntry
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.WindowWidthTier
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.rememberIsLandscapeSplit
import moe.huiguang.pixiv.design.rememberWindowWidthTier
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.FollowChip
import moe.huiguang.pixiv.design.components.GlowChip
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.PrimaryButton
import moe.huiguang.pixiv.design.components.RetryErrorState
import moe.huiguang.pixiv.design.components.formatUiError
import moe.huiguang.pixiv.design.components.artworkSource
import moe.huiguang.pixiv.design.components.rememberArtworkAnchor
import moe.huiguang.pixiv.design.components.withMotion
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.TagButton
import moe.huiguang.pixiv.ui.author.AuthorLink
import moe.huiguang.pixiv.ui.author.AuthorLinkChip
import moe.huiguang.pixiv.ui.author.AuthorLinkPlatform
import moe.huiguang.pixiv.ui.author.authorLinkFromUrl
import moe.huiguang.pixiv.ui.common.CategoryBadge
import moe.huiguang.pixiv.ui.common.rememberTopBarMenuBounds
import moe.huiguang.pixiv.ui.common.ExternalLinkConfirmDialog
import moe.huiguang.pixiv.ui.common.InlineTranslationController
import moe.huiguang.pixiv.ui.common.IntroCard
import moe.huiguang.pixiv.ui.common.TagTranslationAction
import moe.huiguang.pixiv.ui.common.copyPlainText
import moe.huiguang.pixiv.ui.common.isPixivisionTranslationEnabled
import moe.huiguang.pixiv.ui.common.openExternalUrl
import moe.huiguang.pixiv.ui.common.pixivisionTitleTranslationConfig
import moe.huiguang.pixiv.ui.common.rememberInlineTranslation
import moe.huiguang.pixiv.ui.common.rememberTranslatedPixivisionCardTitle

private sealed interface PixivisionUiState {
    data object Loading : PixivisionUiState
    data class Content(val detail: PixivisionDetail) : PixivisionUiState
    data class Error(val message: String) : PixivisionUiState
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PixivisionScreen(
    articleId: String,
    api: PixivApi,
    engagement: EngagementRepository,
    settings: SettingsStore,
    onBack: () -> Unit,
    onOpenWork: (kind: String, id: String) -> Unit,
    onOpenAuthor: (uid: String) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenPixivision: (articleId: String) -> Unit = {},
    translation: TranslationService? = null,
) {
    val colors = CouiPageDefaults.themeColors()
    val effectDark = CouiTheme.isDark
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val backdrop = rememberCouiBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val gridState = rememberLazyStaggeredGridState()
    val editorialListState = rememberLazyListState()
    val headerScroll = rememberScrollState()
    val density = LocalDensity.current
    val widthTier = rememberWindowWidthTier()
    val isExpanded = rememberIsLandscapeSplit()
    val isTablet = isExpanded || widthTier != WindowWidthTier.Compact
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val settingsState by settings.state.collectAsState()
    val bookmarkedIllusts by engagement.bookmarkedIllusts.collectAsState()
    val bookmarkedNovels by engagement.bookmarkedNovels.collectAsState()
    val followedAuthors by engagement.followedAuthors.collectAsState()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val dialogMaterial = if (windowBackdrop != null) CouiDialogDefaults.material(effectDark) else null

    var reloadKey by remember { mutableIntStateOf(0) }
    var state by remember(articleId) { mutableStateOf<PixivisionUiState>(PixivisionUiState.Loading) }
    var pendingExternalUrl by remember { mutableStateOf<String?>(null) }
    var externalLinkDialogVisible by remember { mutableStateOf(false) }

    LaunchedEffect(engagement) {
        engagement.events.collect { event ->
            when (event) {
                is EngagementEvent.Succeeded -> {
                    if (event.kind != EngagementKind.FOLLOW) {
                        Toast.makeText(
                            context,
                            resources.getString(if (event.active) R.string.detail_favorited else R.string.detail_unfavorited),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }

                is EngagementEvent.Failed -> {
                    Toast.makeText(
                        context,
                        event.reason?.takeIf { it.isNotBlank() } ?: resources.getString(R.string.action_failed),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    LaunchedEffect(articleId, reloadKey) {
        state = PixivisionUiState.Loading
        runCatching { api.pixivisionDetail(articleId) }
            .onSuccess { detail ->
                state = if (detail != null) {
                    PixivisionUiState.Content(detail)
                } else {
                    PixivisionUiState.Error(resources.getString(R.string.pixivision_works_empty))
                }
            }
            .onFailure { error ->
                state = PixivisionUiState.Error(formatUiError(error, resources))
            }
    }

    LaunchedEffect(state) {
        val detail = (state as? PixivisionUiState.Content)?.detail ?: return@LaunchedEffect
        settings.addHistory(
            HistoryEntry(
                pid = detail.id,
                kind = HistoryEntry.KIND_PIXIVISION,
                title = detail.title,
                thumbUrl = detail.coverUrl,
                at = System.currentTimeMillis(),
                userName = detail.category,
                illustType = -1,
            ),
        )
    }

    val useEditorialFlow by remember(state) {
        derivedStateOf {
            val d = (state as? PixivisionUiState.Content)?.detail ?: return@derivedStateOf false
            d.categorySlug == "interview" || d.blocks.any { it !is PixivisionBlock.Work }
        }
    }
    val topBarBottomPx = with(density) { (statusTop + 52.dp).toPx() }
    val gridTopPaddingPx = with(density) { (statusTop + 68.dp).toPx() }
    var titleOffsetInHeaderPx by remember(articleId, isExpanded) { mutableFloatStateOf(-1f) }
    var titleHeightPx by remember(articleId, isExpanded) { mutableFloatStateOf(0f) }
    val titleProgress by remember(isExpanded, topBarBottomPx, gridTopPaddingPx, useEditorialFlow) {
        derivedStateOf {
            if (state !is PixivisionUiState.Content || titleOffsetInHeaderPx < 0f || titleHeightPx <= 0f) {
                0f
            } else if (isExpanded) {
                val titleScreenTopPx = titleOffsetInHeaderPx - headerScroll.value
                val fadeStartY = topBarBottomPx + titleHeightPx * 0.2f
                ((fadeStartY - titleScreenTopPx) / titleHeightPx).coerceIn(0f, 1f)
            } else if (useEditorialFlow) {
                val headerItem = editorialListState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "header-section" }
                if (headerItem == null) {
                    if (editorialListState.firstVisibleItemIndex > 0) 1f else 0f
                } else {
                    val titleScreenTopPx = gridTopPaddingPx + headerItem.offset + titleOffsetInHeaderPx
                    val fadeStartY = topBarBottomPx + titleHeightPx * 0.2f
                    ((fadeStartY - titleScreenTopPx) / titleHeightPx).coerceIn(0f, 1f)
                }
            } else {
                val headerItem = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "header-section" }
                if (headerItem == null) {
                    if (gridState.firstVisibleItemIndex > 0) 1f else 0f
                } else {
                    val titleScreenTopPx = gridTopPaddingPx + headerItem.offset.y + titleOffsetInHeaderPx
                    val fadeStartY = topBarBottomPx + titleHeightPx * 0.2f
                    ((fadeStartY - titleScreenTopPx) / titleHeightPx).coerceIn(0f, 1f)
                }
            }
        }
    }
    val localeTag = LocalLocale.current.platformLocale.toLanguageTag()
    val currentDetail = (state as? PixivisionUiState.Content)?.detail
    val pixivisionTranslationEnabled = remember(localeTag, settingsState.translationConfig) {
        isPixivisionTranslationEnabled(localeTag, settingsState.translationConfig)
    }
    val pixivisionTitleConfig = remember(pixivisionTranslationEnabled, settingsState.translationConfig) {
        if (pixivisionTranslationEnabled) pixivisionTitleTranslationConfig(settingsState.translationConfig) else null
    }
    val pixivisionIntroConfig = remember(pixivisionTranslationEnabled, settingsState.translationConfig) {
        if (pixivisionTranslationEnabled) settingsState.translationConfig else null
    }
    val pixivisionTranslationService = if (pixivisionTranslationEnabled) translation else null
    val titleTranslator = rememberInlineTranslation(
        sourceText = currentDetail?.title.orEmpty(),
        service = pixivisionTranslationService,
        config = pixivisionTitleConfig,
        translationScope = TranslationScope.TITLE,
    )
    val displayTitle = if (titleTranslator.showingTranslated && !titleTranslator.translatedText.isNullOrBlank()) {
        titleTranslator.translatedText.orEmpty()
    } else {
        currentDetail?.title.orEmpty()
    }
    val articleUrl = currentDetail?.articleUrl
        ?: "https://www.pixivision.net/zh/a/$articleId"
    val barTitle = displayTitle.ifBlank { stringResource(R.string.pixivision_title) }

    val staticBackdrop = rememberCouiBackdrop()
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(staticBackdrop)
                .background(colors.background),
        )
        when (val current = state) {
            is PixivisionUiState.Loading -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(top = 72.dp, start = 16.dp, end = 16.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(
                        Modifier
                            .widthIn(max = AdaptiveTokens.TagHeaderMaxWidth)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val coverH = (maxWidth / 1.9f).coerceAtMost(240.dp)
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(coverH)
                                    .background(colors.card, CouiShape(20.dp, 3f)),
                            )
                        }
                        repeat(3) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(120.dp)
                                    .background(colors.card, CouiShape(20.dp, 3f)),
                            )
                        }
                    }
                }
            }

            is PixivisionUiState.Error -> {
                RetryErrorState(
                    error = current.message,
                    onRetry = { reloadKey++ },
                    backdrop = staticBackdrop,
                )
            }

            is PixivisionUiState.Content -> {
                val detail = current.detail
                val isInterview = detail.categorySlug == "interview" || detail.blocks.any {
                    it is PixivisionBlock.Profile || it is PixivisionBlock.Question || it is PixivisionBlock.Answer
                }
                val renderWorkCard: @Composable (PixivisionWork, Boolean) -> Unit = { work, twoCol ->
                    val isNovel = work.kind == "novel"
                    val isFollowed = work.authorId.isNotEmpty() && followedAuthors[work.authorId] == true
                    val isFavorite = if (isNovel) {
                        bookmarkedNovels[work.workId] == true
                    } else {
                        bookmarkedIllusts[work.workId] == true
                    }
                    PixivisionWorkCard(
                        work = work,
                        isFollowed = isFollowed,
                        isFavorite = isFavorite,
                        dark = effectDark,
                        isTwoColumn = twoCol,
                        showFollowButton = !isInterview,
                        onOpenWork = { onOpenWork(work.kind, work.workId) },
                        onOpenAuthor = {
                            if (work.authorId.isNotEmpty()) onOpenAuthor(work.authorId)
                        },
                        onToggleFollow = {
                            if (settingsState.session == null) {
                                Toast.makeText(context, resources.getString(R.string.bookmarks_need_login), Toast.LENGTH_SHORT).show()
                            } else {
                                engagement.toggleFollow(work.authorId)
                            }
                        },
                        onToggleFavorite = {
                            if (settingsState.session == null) {
                                Toast.makeText(context, resources.getString(R.string.bookmarks_need_login), Toast.LENGTH_SHORT).show()
                            } else {
                                val entry = FavoriteEntry(
                                    id = work.workId,
                                    title = work.title,
                                    thumbUrl = work.imageUrl,
                                    userName = work.authorName,
                                    userId = work.authorId,
                                    kind = if (isNovel) "novel" else "illust",
                                    savedAt = System.currentTimeMillis(),
                                    illustType = if (work.kind == "manga") 1 else if (isNovel) -1 else 0,
                                )
                                engagement.toggleBookmark(entry)
                            }
                        },
                    )
                }

                val headingIndexMap = remember(detail.blocks) {
                    val map = HashMap<String, Int>()
                    detail.blocks.forEachIndexed { idx, block ->
                        if (block is PixivisionBlock.Heading && block.anchorId.isNotEmpty()) {
                            map[block.anchorId] = idx
                        }
                    }
                    map
                }

                val renderEditorialBlock: @Composable (PixivisionBlock, Int) -> Unit = { block, headerOffset ->
                    CenteredReadableBox(maxWidth = AdaptiveTokens.TagHeaderMaxWidth) {
                        when (block) {
                            is PixivisionBlock.TableOfContents -> PixivisionTocCard(
                                block = block,
                                colors = colors,
                                onSelectAnchor = { anchorId ->
                                    val blockIdx = headingIndexMap[anchorId] ?: return@PixivisionTocCard
                                    scope.launch {
                                        editorialListState.animateScrollToItem(headerOffset + blockIdx)
                                    }
                                },
                            )

                            is PixivisionBlock.Profile -> {
                                val profileAuthorId = remember(block.links) {
                                    block.links.firstNotNullOfOrNull { link ->
                                        PixivUserLinkRegex.find(link.url)?.groupValues?.get(1)
                                    }
                                }
                                val profileFollowed = !profileAuthorId.isNullOrEmpty() &&
                                    followedAuthors[profileAuthorId] == true
                                PixivisionProfileCard(
                                    profile = block,
                                    authorId = profileAuthorId,
                                    isFollowed = profileFollowed,
                                    colors = colors,
                                    dark = effectDark,
                                    onToggleFollow = {
                                        if (profileAuthorId != null) {
                                            if (settingsState.session == null) {
                                                Toast.makeText(
                                                    context,
                                                    resources.getString(R.string.bookmarks_need_login),
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            } else {
                                                engagement.toggleFollow(profileAuthorId)
                                            }
                                        }
                                    },
                                    onOpenAuthor = onOpenAuthor,
                                    onOpenUrl = { url ->
                                        pendingExternalUrl = url
                                        externalLinkDialogVisible = true
                                    },
                                )
                            }

                            is PixivisionBlock.Heading -> PixivisionHeadingRow(
                                text = block.text,
                                colors = colors,
                            )

                            is PixivisionBlock.Subheading -> PixivisionSubheadingText(
                                text = block.text,
                                colors = colors,
                            )

                            is PixivisionBlock.Paragraph -> BasicText(
                                text = block.text,
                                style = TextStyle(
                                    color = colors.title.copy(alpha = 0.90f),
                                    fontSize = 15.sp,
                                    lineHeight = 28.sp,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )

                            is PixivisionBlock.Question -> PixivisionQuestionCard(
                                text = block.text,
                                colors = colors,
                                dark = effectDark,
                            )

                            is PixivisionBlock.Answer -> PixivisionAnswerCard(
                                answer = block,
                                colors = colors,
                            )

                            is PixivisionBlock.Image -> PixivisionEditorialImageCard(
                                image = block,
                                colors = colors,
                            )

                            is PixivisionBlock.Video -> PixivisionVideoCard(
                                video = block,
                                colors = colors,
                                onOpenVideo = {
                                    pendingExternalUrl = block.watchUrl
                                    externalLinkDialogVisible = true
                                },
                            )

                            is PixivisionBlock.Work -> renderWorkCard(block.work, false)

                            is PixivisionBlock.RelatedArticle -> PixivisionRelatedArticleCard(
                                summary = block.summary,
                                colors = colors,
                                onClick = { onOpenPixivision(block.summary.id) },
                                translation = pixivisionTranslationService,
                                translationConfig = settingsState.translationConfig,
                            )
                        }
                    }
                }

                Box(
                    Modifier
                        .fillMaxSize()
                        .couiBackdrop(backdrop)
                        .background(colors.background),
                ) {
                    if (isExpanded && !useEditorialFlow) {
                        Row(Modifier.fillMaxSize()) {
                            Column(
                                Modifier
                                    .width(380.dp)
                                    .fillMaxHeight()
                                    .overscroll(rememberCouiOverscrollEffect())
                                    .verticalScroll(headerScroll)
                                    .padding(
                                        start = 20.dp,
                                        end = 8.dp,
                                        top = statusTop + 68.dp,
                                        bottom = navBottom + 24.dp,
                                    ),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                PixivisionHeaderSection(
                                    parentScroll = headerScroll,
                                    detail = detail,
                                    accentColor = colors.accent,
                                    colors = colors,
                                    staticBackdrop = staticBackdrop,
                                    titleProgress = titleProgress,
                                    titleTranslator = titleTranslator,
                                    introTranslation = pixivisionTranslationService,
                                    introTranslationConfig = pixivisionIntroConfig,
                                    onTitlePositioned = { topInParent, heightPx ->
                                        titleOffsetInHeaderPx = topInParent
                                        titleHeightPx = heightPx
                                    },
                                    onSearchTag = onSearchTag,
                                )
                            }
                            LazyVerticalStaggeredGrid(
                                columns = StaggeredGridCells.Fixed(2),
                                state = gridState,
                                overscrollEffect = overscroll,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                contentPadding = PaddingValues(
                                    start = 12.dp,
                                    end = 20.dp,
                                    top = statusTop + 68.dp,
                                    bottom = navBottom + 24.dp,
                                ),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalItemSpacing = 14.dp,
                            ) {
                                if (detail.works.isEmpty()) {
                                    item(span = StaggeredGridItemSpan.FullLine, key = "works-empty") {
                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 48.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = stringResource(R.string.pixivision_works_empty),
                                                kind = CouiTextKind.ItemSummary,
                                                color = colors.summary,
                                            )
                                        }
                                    }
                                } else {
                                    items(
                                        items = detail.works,
                                        key = { "${it.kind}-${it.workId}-${it.imageUrl}" },
                                    ) { work ->
                                        renderWorkCard(work, true)
                                    }
                                }
                            }
                        }
                    } else if (isExpanded && useEditorialFlow) {
                        Row(Modifier.fillMaxSize()) {
                            Column(
                                Modifier
                                    .width(380.dp)
                                    .fillMaxHeight()
                                    .overscroll(rememberCouiOverscrollEffect())
                                    .verticalScroll(headerScroll)
                                    .padding(
                                        start = 20.dp,
                                        end = 8.dp,
                                        top = statusTop + 68.dp,
                                        bottom = navBottom + 24.dp,
                                    ),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                PixivisionHeaderSection(
                                    parentScroll = headerScroll,
                                    detail = detail,
                                    accentColor = colors.accent,
                                    colors = colors,
                                    staticBackdrop = staticBackdrop,
                                    titleProgress = titleProgress,
                                    titleTranslator = titleTranslator,
                                    introTranslation = pixivisionTranslationService,
                                    introTranslationConfig = pixivisionIntroConfig,
                                    onTitlePositioned = { topInParent, heightPx ->
                                        titleOffsetInHeaderPx = topInParent
                                        titleHeightPx = heightPx
                                    },
                                    onSearchTag = onSearchTag,
                                )
                            }
                            LazyColumn(
                                state = editorialListState,
                                overscrollEffect = overscroll,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                contentPadding = PaddingValues(
                                    start = 12.dp,
                                    end = 20.dp,
                                    top = statusTop + 68.dp,
                                    bottom = navBottom + 24.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                itemsIndexed(
                                    items = detail.blocks,
                                    key = { index, block -> "block-$index-${block::class.simpleName}" },
                                ) { _, block ->
                                    renderEditorialBlock(block, 0)
                                }
                            }
                        }
                    } else if (useEditorialFlow) {
                        LazyColumn(
                            state = editorialListState,
                            overscrollEffect = overscroll,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = statusTop + 68.dp,
                                bottom = navBottom + 24.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            item(key = "header-section") {
                                CenteredReadableBox(maxWidth = AdaptiveTokens.TagHeaderMaxWidth) {
                                    Column(
                                        Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        PixivisionHeaderSection(
                                            parentScroll = editorialListState,
                                            detail = detail,
                                            accentColor = colors.accent,
                                            colors = colors,
                                            staticBackdrop = staticBackdrop,
                                            titleProgress = titleProgress,
                                            titleTranslator = titleTranslator,
                                            introTranslation = pixivisionTranslationService,
                                            introTranslationConfig = pixivisionIntroConfig,
                                            onTitlePositioned = { topInParent, heightPx ->
                                                titleOffsetInHeaderPx = topInParent
                                                titleHeightPx = heightPx
                                            },
                                            onSearchTag = onSearchTag,
                                        )
                                    }
                                }
                            }
                            itemsIndexed(
                                items = detail.blocks,
                                key = { index, block -> "block-$index-${block::class.simpleName}" },
                            ) { _, block ->
                                renderEditorialBlock(block, 1)
                            }
                        }
                    } else {
                        LazyVerticalStaggeredGrid(
                            columns = StaggeredGridCells.Fixed(if (isTablet) 2 else 1),
                            state = gridState,
                            overscrollEffect = overscroll,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = statusTop + 68.dp,
                                bottom = navBottom + 24.dp,
                            ),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalItemSpacing = 14.dp,
                        ) {
                            item(span = StaggeredGridItemSpan.FullLine, key = "header-section") {
                                CenteredReadableBox(maxWidth = AdaptiveTokens.TagHeaderMaxWidth) {
                                    Column(
                                        Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        PixivisionHeaderSection(
                                            parentScroll = gridState,
                                            detail = detail,
                                            accentColor = colors.accent,
                                            colors = colors,
                                            staticBackdrop = staticBackdrop,
                                            titleProgress = titleProgress,
                                            titleTranslator = titleTranslator,
                                            introTranslation = pixivisionTranslationService,
                                            introTranslationConfig = pixivisionIntroConfig,
                                            onTitlePositioned = { topInParent, heightPx ->
                                                titleOffsetInHeaderPx = topInParent
                                                titleHeightPx = heightPx
                                            },
                                            onSearchTag = onSearchTag,
                                        )
                                    }
                                }
                            }

                            if (detail.works.isEmpty()) {
                                item(span = StaggeredGridItemSpan.FullLine, key = "works-empty") {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 32.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.pixivision_works_empty),
                                            kind = CouiTextKind.ItemSummary,
                                            color = colors.summary,
                                        )
                                    }
                                }
                            } else {
                                items(
                                    items = detail.works,
                                    key = { "${it.kind}-${it.workId}-${it.imageUrl}" },
                                ) { work ->
                                    renderWorkCard(work, isTablet)
                                }
                            }
                        }
                    }
                }
            }
        }

        PixivisionTopBar(
            title = barTitle,
            titleProgress = titleProgress,
            backdrop = backdrop,
            onBack = onBack,
            onOpenInBrowser = {
                openExternalUrl(context, articleUrl)
            },
            onCopyLink = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("pixivision", articleUrl))
                Toast.makeText(context, resources.getString(R.string.detail_link_copied), Toast.LENGTH_SHORT).show()
            },
        )
    }

    pendingExternalUrl?.let { targetUrl ->
        ExternalLinkConfirmDialog(
            visible = externalLinkDialogVisible,
            url = targetUrl,
            dark = effectDark,
            colors = colors,
            material = dialogMaterial,
            backdrop = windowBackdrop,
            onDismiss = { externalLinkDialogVisible = false },
            onCopyUrl = {
                copyPlainText(
                    context = context,
                    label = "pixivision_link",
                    text = targetUrl,
                    toastMessage = resources.getString(R.string.detail_link_copied),
                )
                externalLinkDialogVisible = false
            },
            onOpenUrl = {
                externalLinkDialogVisible = false
                openExternalUrl(context, targetUrl)
            },
        )
    }
}

private val PixivUserLinkRegex = Regex("""https?://(?:www\.)?pixiv\.net/(?:[a-z-]+/)?users/(\d+)""")

@Composable
private fun PixivisionTocCard(
    block: PixivisionBlock.TableOfContents,
    colors: com.itos.coui.layout.CouiPageColors,
    onSelectAnchor: (String) -> Unit,
) {
    var expanded by remember(block) { mutableStateOf(true) }
    val cardShape = CouiShape(20.dp, 3f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.card, cardShape)
            .animateContentSize(spring(dampingRatio = 0.85f, stiffness = 360f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .softClickable(role = Role.Button) { expanded = !expanded }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = block.title.ifBlank { stringResource(R.string.pixivision_toc) },
                kind = CouiTextKind.ItemTitle,
                color = colors.title,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier.graphicsLayer {
                    rotationZ = if (expanded) 90f else 0f
                },
            ) {
                NextChevron()
            }
        }
        if (expanded) {
            block.items.forEach { item ->
                Divider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .softClickable(role = Role.Button) { onSelectAnchor(item.anchorId) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(width = 4.dp, height = 14.dp)
                            .clip(CouiCapsuleShape)
                            .background(colors.accent.copy(alpha = 0.72f)),
                    )
                    Spacer(Modifier.width(10.dp))
                    BasicText(
                        text = item.label,
                        style = TextStyle(
                            color = colors.title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 20.sp,
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    NextChevron()
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PixivisionProfileCard(
    profile: PixivisionBlock.Profile,
    authorId: String?,
    isFollowed: Boolean,
    colors: com.itos.coui.layout.CouiPageColors,
    dark: Boolean,
    onToggleFollow: () -> Unit,
    onOpenAuthor: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val cardShape = CouiShape(20.dp, 3f)
    val cardBackdrop = rememberCouiBackdrop()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.card, cardShape),
    ) {
        Box(
            Modifier
                .matchParentSize()
                .couiBackdrop(cardBackdrop)
                .background(colors.card),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (profile.avatarUrl.isNotBlank()) {
                    val avatar = rememberArtworkAnchor(authorId to profile.avatarUrl, 26.dp, !authorId.isNullOrEmpty())
                    RetryableImage(
                        url = profile.avatarUrl,
                        onReadyChanged = avatar?.let { a -> { a.ready = it } },
                        contentDescription = profile.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(52.dp)
                            .artworkSource(avatar)
                            .clip(CircleShape)
                            .background(colors.background)
                            .softClickable(enabled = !authorId.isNullOrEmpty()) {
                                if (!authorId.isNullOrEmpty()) avatar.withMotion { onOpenAuthor(authorId) }
                            },
                    )
                    Spacer(Modifier.width(12.dp))
                }
                if (profile.name.isNotBlank()) {
                    BasicText(
                        text = profile.name,
                        style = TextStyle(
                            color = colors.title,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (!authorId.isNullOrEmpty()) {
                    Spacer(Modifier.width(10.dp))
                    FollowChip(
                        isFollowed = isFollowed,
                        onClick = onToggleFollow,
                        backdrop = cardBackdrop,
                        dark = dark,
                    )
                }
            }
            if (profile.bio.isNotBlank()) {
                BasicText(
                    text = profile.bio,
                    style = TextStyle(
                        color = colors.title.copy(alpha = 0.86f),
                        fontSize = 14.sp,
                        lineHeight = 23.sp,
                    ),
                )
            }
            if (profile.links.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    profile.links.forEach { link ->
                        val chipLink = remember(link.url, link.label) {
                            authorLinkFromUrl(link.url, link.label)
                                ?: AuthorLink(
                                    url = link.url,
                                    label = link.label.ifBlank { link.url },
                                    host = Uri.parse(link.url).host.orEmpty(),
                                    platform = AuthorLinkPlatform.WEBSITE,
                                )
                        }
                        AuthorLinkChip(
                            link = chipLink,
                            backdrop = cardBackdrop,
                            dark = dark,
                            accent = colors.accent,
                            onClick = {
                                val userMatch = PixivUserLinkRegex.find(link.url)
                                if (userMatch != null) {
                                    onOpenAuthor(userMatch.groupValues[1])
                                } else {
                                    onOpenUrl(link.url)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PixivisionHeadingRow(
    text: String,
    colors: com.itos.coui.layout.CouiPageColors,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(4.dp)
                .height(22.dp)
                .clip(CouiCapsuleShape)
                .background(colors.accent),
        )
        Spacer(Modifier.width(10.dp))
        BasicText(
            text = text,
            style = TextStyle(
                color = colors.title,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 26.sp,
            ),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PixivisionSubheadingText(
    text: String,
    colors: com.itos.coui.layout.CouiPageColors,
) {
    BasicText(
        text = text,
        style = TextStyle(
            color = colors.accent,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 23.sp,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
    )
}

@Composable
private fun PixivisionQuestionCard(
    text: String,
    colors: com.itos.coui.layout.CouiPageColors,
    dark: Boolean,
) {
    val cardShape = CouiShape(20.dp, 3f)
    val tintBg = colors.accent.copy(alpha = if (dark) 0.14f else 0.08f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(tintBg, cardShape)
            .padding(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(colors.accent),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = "Q",
                style = TextStyle(
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 36.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicText(
                text = text,
                style = TextStyle(
                    color = colors.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 27.sp,
                ),
            )
        }
    }
}

@Composable
private fun PixivisionAnswerCard(
    answer: PixivisionBlock.Answer,
    colors: com.itos.coui.layout.CouiPageColors,
) {
    val cardShape = CouiShape(20.dp, 3f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.card, cardShape)
            .padding(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (answer.avatarUrl.isNotBlank()) {
            RetryableImage(
                url = answer.avatarUrl,
                contentDescription = answer.speakerName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(colors.background),
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 36.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            if (answer.speakerName.isNotBlank()) {
                Text(
                    text = answer.speakerName,
                    kind = CouiTextKind.ItemSummary,
                    color = colors.accent,
                )
            }
            BasicText(
                text = answer.text,
                style = TextStyle(
                    color = colors.title,
                    fontSize = 15.sp,
                    lineHeight = 28.sp,
                ),
            )
        }
    }
}

@Composable
private fun PixivisionEditorialImageCard(
    image: PixivisionBlock.Image,
    colors: com.itos.coui.layout.CouiPageColors,
) {
    val cardShape = CouiShape(20.dp, 3f)
    var ratio by remember(image.url) { mutableStateOf<Float?>(null) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.card, cardShape),
    ) {
        val imageMod = if (ratio != null && ratio!! > 0f) {
            Modifier
                .fillMaxWidth()
                .aspectRatio(ratio!!.coerceIn(0.45f, 3.0f))
        } else {
            Modifier
                .fillMaxWidth()
                .heightIn(min = 160.dp, max = 320.dp)
        }
        RetryableImage(
            url = image.url,
            contentDescription = image.caption,
            contentScale = ContentScale.Crop,
            onIntrinsicAspectRatio = { r -> if (r > 0f) ratio = r },
            modifier = imageMod,
        )
        if (image.caption.isNotBlank()) {
            Text(
                text = image.caption,
                kind = CouiTextKind.ItemSummary,
                color = colors.summary,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun PixivisionVideoCard(
    video: PixivisionBlock.Video,
    colors: com.itos.coui.layout.CouiPageColors,
    onOpenVideo: () -> Unit,
) {
    val cardShape = CouiShape(20.dp, 3f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.card, cardShape)
            .softClickable(role = Role.Button, onClick = onOpenVideo),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color.Black),
        ) {
            if (video.thumbnailUrl.isNotBlank()) {
                RetryableImage(
                    url = video.thumbnailUrl,
                    contentDescription = video.provider,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.14f), Color.Black.copy(alpha = 0.42f)),
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .clip(CouiCapsuleShape)
                    .background(Color(0xD9FF0033), CouiCapsuleShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                BasicText(
                    text = video.provider,
                    style = TextStyle(
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(22.dp)) {
                    val w = size.width
                    val h = size.height
                    val tri = Path().apply {
                        moveTo(w * 0.28f, h * 0.16f)
                        lineTo(w * 0.86f, h * 0.50f)
                        lineTo(w * 0.28f, h * 0.84f)
                        close()
                    }
                    drawPath(tri, Color.White)
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                BasicText(
                    text = stringResource(R.string.pixivision_watch_video, video.provider),
                    style = TextStyle(
                        color = colors.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "\u2066${video.watchUrl}\u2069",
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            NextChevron()
        }
    }
}

@Composable
private fun PixivisionRelatedArticleCard(
    summary: PixivisionSummary,
    colors: com.itos.coui.layout.CouiPageColors,
    onClick: () -> Unit,
    translation: TranslationService? = null,
    translationConfig: TranslationConfig? = null,
) {
    val cardShape = CouiShape(20.dp, 3f)
    val accent = colors.accent
    val displayTitle = rememberTranslatedPixivisionCardTitle(
        title = summary.title,
        service = translation,
        config = translationConfig,
    ).ifBlank { summary.title }
    val cover = rememberArtworkAnchor(summary.id to summary.coverUrl, 12.dp, summary.coverUrl.isNotBlank())
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.card, cardShape)
            .softClickable(role = Role.Button) { cover.withMotion(onClick) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (summary.coverUrl.isNotBlank()) {
            RetryableImage(
                url = summary.coverUrl,
                onReadyChanged = cover?.let { a -> { a.ready = it } },
                contentDescription = displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(108.dp)
                    .height(68.dp)
                    .artworkSource(cover)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.background),
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (summary.category.isNotEmpty()) {
                    CategoryBadge(text = summary.category, accent = accent)
                }
                if (summary.date.isNotEmpty()) {
                    Text(
                        text = summary.date,
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                }
            }
            BasicText(
                text = displayTitle,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    color = colors.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Start,
                ),
            )
        }
        Spacer(Modifier.width(8.dp))
        NextChevron()
    }
}

@Composable
private fun PixivisionHeaderSection(
    parentScroll: ScrollableState,
    detail: PixivisionDetail,
    accentColor: androidx.compose.ui.graphics.Color,
    colors: com.itos.coui.layout.CouiPageColors,
    staticBackdrop: CouiBackdrop,
    titleProgress: Float,
    titleTranslator: InlineTranslationController,
    introTranslation: TranslationService? = null,
    introTranslationConfig: TranslationConfig? = null,
    onTitlePositioned: (topInParentPx: Float, heightPx: Float) -> Unit,
    onSearchTag: (String) -> Unit,
) {
    val displayTitle = if (titleTranslator.showingTranslated && !titleTranslator.translatedText.isNullOrBlank()) {
        titleTranslator.translatedText.orEmpty()
    } else {
        detail.title
    }
    // 1. 特辑封面
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val coverHeight = (maxWidth / 1.9f).coerceAtMost(240.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .height(coverHeight)
                .clip(CouiShape(20.dp, 3f))
                .background(colors.card),
        ) {
            RetryableImage(
                url = detail.coverUrl,
                contentDescription = displayTitle,
                contentScale = ContentScale.Crop,
                placeholderColor = colors.card,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    // 2. 特辑类型（插画/漫画/小说） + 时间
    if (detail.category.isNotEmpty() || detail.date.isNotEmpty()) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (detail.category.isNotEmpty()) {
                CategoryBadge(text = detail.category, accent = accentColor)
            } else {
                Spacer(Modifier.width(1.dp))
            }
            if (detail.date.isNotEmpty()) {
                Text(
                    text = detail.date,
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
            }
        }
    }

    // 3. 标题（保持作为 Header Column 直接子节点以确保 onPlaced 计算 titleProgress 准确）
    BasicText(
        text = displayTitle,
        style = TextStyle(
            color = colors.title,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 30.sp,
            textAlign = TextAlign.Start,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .onPlaced { coords ->
                if (coords.isAttached) {
                    onTitlePositioned(coords.positionInParent().y, coords.size.height.toFloat())
                }
            }
            .graphicsLayer {
                val p = titleProgress.coerceIn(0f, 1f)
                alpha = (1f - p * 0.7f).coerceIn(0.3f, 1f)
            },
    )

    if (titleTranslator.available || titleTranslator.errorMessage != null) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            titleTranslator.errorMessage?.let { err ->
                BasicText(
                    text = stringResource(R.string.translation_inline_error, err),
                    style = TextStyle(
                        color = colors.summary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        textAlign = TextAlign.Start,
                    ),
                )
            }
            TagTranslationAction(
                controller = titleTranslator,
                backdrop = staticBackdrop,
            )
        }
    }

    // 4. 标签
    if (detail.tags.isNotEmpty()) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            detail.tags.forEach { tag ->
                TagButton(
                    text = tag,
                    onClick = { onSearchTag(tag) },
                    backdrop = staticBackdrop,
                )
            }
        }
    }

    // 5. 简介（白色圆角卡片 + 蓝色展开简介 ChipTab）
    if (detail.intro.isNotEmpty()) {
        IntroCard(
            parentScroll = parentScroll,
            text = detail.intro,
            colors = colors,
            collapsedLines = 6,
            translation = introTranslation,
            translationConfig = introTranslationConfig,
        )
    }
}

@Composable
private fun PixivisionWorkCard(
    work: PixivisionWork,
    isFollowed: Boolean,
    isFavorite: Boolean,
    dark: Boolean,
    isTwoColumn: Boolean = false,
    showFollowButton: Boolean = true,
    onOpenWork: () -> Unit,
    onOpenAuthor: () -> Unit,
    onToggleFollow: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val cardShape = CouiShape(20.dp, 3f)
    val headerBackdrop = rememberCouiBackdrop()
    val imageBackdrop = rememberCouiBackdrop()
    val image = rememberArtworkAnchor(work.workId to work.imageUrl, 20.dp, work.imageUrl.isNotBlank())
    image?.allowCrop = true
    val avatar = rememberArtworkAnchor(
        work.authorId to work.authorAvatarUrl,
        if (isTwoColumn) 18.dp else 20.dp,
        work.authorId.isNotEmpty() && work.authorAvatarUrl.isNotBlank(),
    )
    Column(
        Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.card, cardShape),
    ) {
        Box(Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .matchParentSize()
                    .couiBackdrop(headerBackdrop)
                    .background(colors.card),
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .softClickable { image.withMotion(onOpenWork) }
                    .padding(
                        horizontal = if (isTwoColumn) 12.dp else 14.dp,
                        vertical = if (isTwoColumn) 10.dp else 12.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RetryableImage(
                    url = work.authorAvatarUrl,
                    onReadyChanged = avatar?.let { a -> { a.ready = it } },
                    contentDescription = work.authorName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(if (isTwoColumn) 36.dp else 40.dp)
                        .artworkSource(avatar)
                        .clip(CircleShape)
                        .softClickable(enabled = work.authorId.isNotEmpty()) { avatar.withMotion(onOpenAuthor) },
                )
                Spacer(Modifier.width(if (isTwoColumn) 10.dp else 12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BasicText(
                        text = work.title.ifEmpty { stringResource(R.string.untitled_work) },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            color = colors.title,
                            fontSize = if (isTwoColumn) 14.sp else 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                    if (work.authorName.isNotEmpty()) {
                        BasicText(
                            text = work.authorName,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.softClickable(enabled = work.authorId.isNotEmpty(), shape = CouiCapsuleShape) {
                                avatar.withMotion(onOpenAuthor)
                            },
                            style = TextStyle(
                                color = colors.summary,
                                fontSize = if (isTwoColumn) 12.sp else 13.sp,
                            ),
                        )
                    }
                }
                if (showFollowButton && work.authorId.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    FollowChip(
                        isFollowed = isFollowed,
                        onClick = onToggleFollow,
                        backdrop = headerBackdrop,
                        dark = dark,
                    )
                }
            }
        }
        if (work.imageUrl.isNotEmpty()) {
            var intrinsicAspect by remember(work.imageUrl) { mutableStateOf<Float?>(null) }
            Box(Modifier.fillMaxWidth()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .couiBackdrop(imageBackdrop)
                        .softClickable { image.withMotion(onOpenWork) },
                ) {
                    val imageModifier = if (isTwoColumn) {
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 150.dp, max = 300.dp)
                    } else {
                        val ratio = intrinsicAspect
                        if (ratio != null && ratio > 0f) {
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(ratio.coerceAtLeast(0.55f))
                                .heightIn(max = 460.dp)
                        } else {
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 180.dp, max = 260.dp)
                        }
                    }
                    RetryableImage(
                        url = work.imageUrl,
                        onReadyChanged = image?.let { a -> { a.ready = it } },
                        contentDescription = work.title,
                        contentScale = ContentScale.Crop,
                        onIntrinsicAspectRatio = { ratio ->
                            if (!isTwoColumn && ratio > 0f) intrinsicAspect = ratio
                        },
                        modifier = imageModifier.artworkSource(image),
                    )
                }
                GlowChip(
                    text = stringResource(if (isFavorite) R.string.detail_favorited_short else R.string.detail_favorite),
                    selected = isFavorite,
                    onClick = onToggleFavorite,
                    backdrop = imageBackdrop,
                    dark = dark,
                    blurRadius = 24f,
                    staticSurface = false,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp),
                )
            }
        }
    }
}

@Composable
private fun PixivisionTopBar(
    title: String,
    titleProgress: Float,
    backdrop: CouiBackdrop,
    onBack: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onCopyLink: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val barColors = CouiTopAppBarDefaults.colors(dark = CouiTheme.isDark)
    val baseTitleStyle = rememberCouiTextStyle(CouiTextKind.TopBar)
    val effectDark = CouiTheme.isDark
    val density = LocalDensity.current
    val topRisePx = with(density) { 12.dp.toPx() }
    val resolvedProgress = titleProgress.coerceIn(0f, 1f)
    var menuExpanded by remember { mutableStateOf(false) }

    TopAppBarSurface(
        modifier = Modifier.movingHeader().fillMaxWidth(),
        backdrop = backdrop,
        fadeHeight = 72.dp,
        bottomExtension = 8.dp,
        backgroundAlpha = 1f,
        gradientColor = colors.background,
        dark = effectDark,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(52.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleTopBarButton(
                icon = CouiIcons.Filled.Back,
                contentDescription = stringResource(R.string.action_back),
                onClick = onBack,
                backdrop = backdrop,
                dark = effectDark,
                blurRadius = 20f,
            )
            BasicText(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = baseTitleStyle.copy(color = barColors.titleColor),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
                    .graphicsLayer {
                        alpha = resolvedProgress
                        translationY = (1f - resolvedProgress) * topRisePx
                    },
            )
            val menuBounds = rememberTopBarMenuBounds(offsetY = 8.dp)
            Box(menuBounds.anchorModifier) {
                CircleTopBarButton(
                    icon = CouiIcons.Filled.More,
                    contentDescription = stringResource(R.string.action_more),
                    onClick = { menuExpanded = true },
                    backdrop = backdrop,
                    dark = effectDark,
                    blurRadius = 20f,
                )
                Menu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    modifier = menuBounds.menuModifier(minWidth = 168.dp),
                    offset = DpOffset(0.dp, 8.dp),
                    items = listOf(
                        CouiMenuItem(value = 0, text = stringResource(R.string.detail_open_browser)),
                        CouiMenuItem(value = 1, text = stringResource(R.string.detail_copy_link)),
                    ),
                    onItemClick = touchSelection { item ->
                        menuExpanded = false
                        when (item.value) {
                            0 -> onOpenInBrowser()
                            1 -> onCopyLink()
                        }
                    },
                )
            }
        }
    }
}
