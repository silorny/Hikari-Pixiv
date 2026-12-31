/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.fanbox

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.widget.Toast
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.TopAppBarSurface
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.FanboxComment
import moe.huiguang.pixiv.data.model.FanboxPostBlock
import moe.huiguang.pixiv.data.model.FanboxPostDetail
import moe.huiguang.pixiv.data.model.FanboxPostFile
import moe.huiguang.pixiv.data.model.FanboxPostImage
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.net.FanboxApi
import moe.huiguang.pixiv.data.net.FanboxHttpException
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.components.ArcLoadingSpinner
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.DetailActionBar
import moe.huiguang.pixiv.design.components.DetailActionItem
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.PrimaryButton
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.SecondaryButton
import moe.huiguang.pixiv.design.components.controlSource
import moe.huiguang.pixiv.design.components.formatUiError
import moe.huiguang.pixiv.design.components.movingHeader
import moe.huiguang.pixiv.design.components.rememberControlAnchor
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.components.withMotion
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.shape.CachedCouiShape
import moe.huiguang.pixiv.ui.author.AuthorAvatar
import moe.huiguang.pixiv.ui.common.TranslatedStatusNote
import moe.huiguang.pixiv.ui.common.rememberTopBarMenuBounds
import moe.huiguang.pixiv.ui.common.TranslationGlowChip
import moe.huiguang.pixiv.ui.common.copyPlainText
import moe.huiguang.pixiv.ui.common.rememberInlineTranslation

/**
 * FANBOX post detail screen with rich Heading/Paragraph/Image/Link/File block rendering,
 * unreferenced residual image recovery, multi-image page counter badges, collapsing top bar,
 * adjacent prev/next post navigation, actionable HTTP 403 recovery, and inline session bind.
 */
private val FanboxCommentActionShape = CachedCouiShape(12.dp, 3f)
private const val FANBOX_TRANSLATION_DELIM = "\n[[[HG_SEP]]]\n"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FanboxPostScreen(
    postId: String,
    api: FanboxApi,
    settings: SettingsStore,
    onBack: () -> Unit,
    onOpenCreator: (creatorId: String) -> Unit,
    onOpenImagePreview: (urls: List<String>, index: Int) -> Unit,
    onOpenPost: (postId: String) -> Unit = {},
    onOpenComments: (postId: String, creatorId: String) -> Unit = { _, _ -> },
    translation: TranslationService? = null,
    pixivApi: PixivApi? = null,
) {
    val settingsState by settings.state.collectAsState()
    val hasSession = settingsState.hasFanboxSession
    val showComments = settingsState.fanboxShowPostComments
    val translationConfig = settingsState.translationConfig
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val backdrop = rememberCouiBackdrop()
    val staticBackdrop = rememberCouiBackdrop()
    val listState = rememberLazyListState()
    val overscroll = rememberCouiOverscrollEffect()
    val context = LocalContext.current
    val resources = LocalResources.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var detail by remember(postId) { mutableStateOf<FanboxPostDetail?>(null) }
    var loading by remember(postId) { mutableStateOf(true) }
    var error by remember(postId) { mutableStateOf<String?>(null) }
    var errorIs403 by remember(postId) { mutableStateOf(false) }
    var reloadKey by remember(postId) { mutableIntStateOf(0) }

    var liked by remember(postId) { mutableStateOf(false) }
    var likeCount by remember(postId) { mutableIntStateOf(0) }
    var likeBusy by remember(postId) { mutableStateOf(false) }

    var firstComment by remember(postId) { mutableStateOf<FanboxComment?>(null) }
    var commentsLoaded by remember(postId) { mutableStateOf(false) }
    var commentsFailed by remember(postId) { mutableStateOf(false) }

    var webSheetVisible by remember { mutableStateOf(false) }
    var manualDialogVisible by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(postId, reloadKey) {
        loading = true
        error = null
        errorIs403 = false
        try {
            val loaded = api.postDetail(postId)
            detail = loaded
            liked = loaded.summary.isLiked
            likeCount = loaded.summary.likeCount
            settings.addFanboxHistory(
                HistoryEntry(
                    pid = loaded.summary.id.ifBlank { postId },
                    kind = HistoryEntry.KIND_FANBOX_POST,
                    title = loaded.summary.title.ifBlank { resources.getString(R.string.untitled_work) },
                    thumbUrl = loaded.summary.coverUrl.ifBlank { loaded.summary.creatorAvatarUrl },
                    at = System.currentTimeMillis(),
                    userName = loaded.summary.creatorName.ifBlank { loaded.summary.creatorId },
                    illustType = -1,
                ),
            )
        } catch (c: CancellationException) {
            throw c
        } catch (err: FanboxHttpException) {
            errorIs403 = err.httpCode == 403
            error = if (err.httpCode == 403) {
                resources.getString(R.string.fanbox_post_error_403_hint)
            } else {
                formatUiError(err, resources, R.string.fanbox_error_load_failed)
            }
        } catch (err: Throwable) {
            error = formatUiError(err, resources, R.string.fanbox_error_load_failed)
        } finally {
            loading = false
        }
    }

    val loadedDetail = detail
    val summary = loadedDetail?.summary
    val isRestricted = summary?.isRestricted

    LaunchedEffect(postId, reloadKey, showComments, isRestricted) {
        if (!showComments || isRestricted != false) {
            firstComment = null
            commentsLoaded = false
            commentsFailed = false
            return@LaunchedEffect
        }
        commentsLoaded = false
        commentsFailed = false
        try {
            val page = api.postComments(postId, limit = 5)
            firstComment = page.items.firstOrNull()
        } catch (c: CancellationException) {
            throw c
        } catch (_: Throwable) {
            commentsFailed = true
            firstComment = null
        } finally {
            commentsLoaded = true
        }
    }

    // Collect every unique image in display order (blocks first, then any residual images in detail.images).
    val orderedImages = remember(loadedDetail) {
        if (loadedDetail == null) {
            emptyList()
        } else {
            val map = LinkedHashMap<String, FanboxPostImage>()
            loadedDetail.blocks.filterIsInstance<FanboxPostBlock.Image>().forEach { block ->
                val img = block.image
                val key = img.id.ifBlank { img.originalUrl.ifBlank { img.thumbnailUrl } }
                if (key.isNotBlank()) map[key] = img
            }
            loadedDetail.images.forEach { img ->
                val key = img.id.ifBlank { img.originalUrl.ifBlank { img.thumbnailUrl } }
                if (key.isNotBlank() && key !in map) map[key] = img
            }
            map.values.toList()
        }
    }
    val allOriginalImageUrls = remember(orderedImages) {
        orderedImages.mapNotNull { img ->
            img.originalUrl.ifBlank { img.thumbnailUrl }.takeIf { it.isNotBlank() }
        }
    }
    val imageIndexByKey = remember(orderedImages) {
        val map = HashMap<String, Int>()
        orderedImages.forEach { img ->
            val targetUrl = img.originalUrl.ifBlank { img.thumbnailUrl }
            val urlIdx = allOriginalImageUrls.indexOf(targetUrl)
            if (urlIdx >= 0) {
                val key = img.id.ifBlank { targetUrl }
                map[key] = urlIdx
            }
        }
        map
    }

    // Build unified block list including any residual images not referenced by blocks.
    val contentBlocks = remember(loadedDetail) {
        if (loadedDetail == null) {
            emptyList()
        } else {
            val renderedImageKeys = HashSet<String>()
            val base = loadedDetail.blocks.filterNot { it is FanboxPostBlock.File }
            base.filterIsInstance<FanboxPostBlock.Image>().forEach { b ->
                val key = b.image.id.ifBlank { b.image.originalUrl.ifBlank { b.image.thumbnailUrl } }
                if (key.isNotBlank()) renderedImageKeys += key
            }
            val residuals = loadedDetail.images.filter { img ->
                val key = img.id.ifBlank { img.originalUrl.ifBlank { img.thumbnailUrl } }
                key.isNotBlank() && key !in renderedImageKeys
            }.map { FanboxPostBlock.Image(it) }
            base + residuals
        }
    }

    val deduplicatedFiles = remember(loadedDetail) {
        if (loadedDetail == null) {
            emptyList()
        } else {
            val map = LinkedHashMap<String, FanboxPostFile>()
            loadedDetail.blocks.filterIsInstance<FanboxPostBlock.File>().forEach { block ->
                val f = block.file
                val key = f.id.ifBlank { f.url.ifBlank { f.name } }
                if (key.isNotBlank()) map[key] = f
            }
            loadedDetail.files.forEach { f ->
                val key = f.id.ifBlank { f.url.ifBlank { f.name } }
                if (key.isNotBlank() && key !in map) map[key] = f
            }
            map.values.toList()
        }
    }

    val browserUrl = remember(summary, postId) {
        if (summary != null && summary.creatorId.isNotBlank()) {
            FanboxApi.postWebUrl(summary.creatorId, summary.id.ifBlank { postId })
        } else {
            "https://www.fanbox.cc/posts/$postId"
        }
    }

    val textBlockEntries = remember(contentBlocks) {
        buildList {
            contentBlocks.forEachIndexed { idx, block ->
                when (block) {
                    is FanboxPostBlock.Heading -> if (block.text.isNotBlank()) add(idx to block.text)
                    is FanboxPostBlock.Paragraph -> if (block.text.isNotBlank()) add(idx to block.text)
                    else -> Unit
                }
            }
        }
    }
    val combinedTextSource = remember(textBlockEntries) {
        textBlockEntries.joinToString(FANBOX_TRANSLATION_DELIM) { it.second }
    }
    val postTranslator = rememberInlineTranslation(
        sourceText = combinedTextSource,
        service = translation,
        config = translationConfig,
        translationScope = TranslationScope.CAPTION,
    )
    val translatedBlockTexts = remember(postTranslator.showingTranslated, postTranslator.translatedText, textBlockEntries) {
        if (!postTranslator.showingTranslated || postTranslator.translatedText.isNullOrBlank()) {
            emptyMap()
        } else {
            val parts = postTranslator.translatedText.orEmpty()
                .split(Regex("""\s*\[\[\[HG_SEP]]]\s*"""))
            if (parts.size == textBlockEntries.size) {
                textBlockEntries.mapIndexed { i, (blockIdx, _) -> blockIdx to parts[i].trim() }.toMap()
            } else {
                emptyMap()
            }
        }
    }
    val showWholeTranslatedFallback =
        postTranslator.showingTranslated &&
            !postTranslator.translatedText.isNullOrBlank() &&
            translatedBlockTexts.isEmpty()

    val hasCover = summary?.coverUrl?.isNotBlank() == true
    val collapseThresholdPx = with(density) { (if (hasCover) 220.dp else 84.dp).toPx() }
    val topBarCollapsed by remember(listState, collapseThresholdPx) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > collapseThresholdPx
        }
    }
    val topBarTitleAlpha by animateFloatAsState(
        targetValue = if (loadedDetail == null || topBarCollapsed) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(180),
        label = "fanboxPostTopBarAlpha",
    )
    val showScrollToTop by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 360
        }
    }

    fun toggleLike() {
        val currentSummary = summary ?: return
        if (!hasSession) {
            webSheetVisible = true
            return
        }
        if (likeBusy) return
        val wasLiked = liked
        if (wasLiked) {
            // FANBOX API exposes likePost (one-way like); notify user instead of faking unlike.
            Toast.makeText(context, resources.getString(R.string.fanbox_like_already_liked), Toast.LENGTH_SHORT).show()
            return
        }
        likeBusy = true
        liked = true
        likeCount += 1
        scope.launch {
            try {
                api.likePost(currentSummary.id.ifBlank { postId })
                Toast.makeText(context, resources.getString(R.string.fanbox_like_success), Toast.LENGTH_SHORT).show()
            } catch (c: CancellationException) {
                throw c
            } catch (err: FanboxHttpException) {
                liked = wasLiked
                likeCount = (likeCount - 1).coerceAtLeast(0)
                val msg = if (err.httpCode == 403) {
                    resources.getString(R.string.fanbox_action_pop_required)
                } else {
                    formatUiError(err, resources, R.string.fanbox_error_load_failed)
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            } catch (err: Throwable) {
                liked = wasLiked
                likeCount = (likeCount - 1).coerceAtLeast(0)
                Toast.makeText(
                    context,
                    formatUiError(err, resources, R.string.fanbox_error_load_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            } finally {
                likeBusy = false
            }
        }
    }

    val fxState = rememberFanboxFxState(settingsState)
    CompositionLocalProvider(LocalFanboxFx provides fxState) {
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
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            when {
                loadedDetail == null && loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ArcLoadingSpinner(
                            color = fanboxGoldTextColor(dark),
                            size = 28.dp,
                            strokeWidth = 2.4.dp,
                        )
                    }
                }
                loadedDetail == null && error != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CenteredReadableBox {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(FanboxCardShape)
                                    .background(colors.card, FanboxCardShape)
                                    .border(0.5.dp, if (dark) Color(0x1FFFFFFF) else Color(0x12000000), FanboxCardShape)
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(if (errorIs403) fanboxGoldContainerColor(dark) else colors.divider),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = if (errorIs403) CouiIcons.Filled.Lock else CouiIcons.Outlined.Info,
                                        contentDescription = null,
                                        tint = if (errorIs403) fanboxGoldTextColor(dark) else colors.summary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                Text(
                                    text = error ?: stringResource(R.string.fanbox_error_load_failed),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                    textAlign = TextAlign.Center,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    PrimaryButton(
                                        text = stringResource(R.string.action_retry),
                                        onClick = { reloadKey++ },
                                        modifier = Modifier.weight(1f),
                                    )
                                    SecondaryButton(
                                        text = stringResource(R.string.fanbox_post_open_browser),
                                        onClick = {
                                            openSafeBrowserUrl(context, browserUrl, requireHttps = true)
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (errorIs403 && !hasSession) {
                                    SecondaryButton(
                                        text = stringResource(R.string.fanbox_bind_session),
                                        onClick = { webSheetVisible = true },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }
                loadedDetail != null && summary != null -> {
                    val borderColor = if (dark) Color(0x16FFFFFF) else Color(0x0E000000)
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .overscroll(overscroll),
                        contentPadding = PaddingValues(
                            top = statusTop + 56.dp + 8.dp,
                            bottom = navBottom + 132.dp,
                        ),
                    ) {
                        // Editorial Header Card
                        item(key = "header") {
                            CenteredReadableBox {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp)
                                        .clip(FanboxCardShape)
                                        .background(colors.card, FanboxCardShape)
                                        .border(0.5.dp, borderColor, FanboxCardShape),
                                ) {
                                    if (summary.coverUrl.isNotBlank()) {
                                        val coverAnchor = rememberControlAnchor("fanbox_post_cover_${summary.id}", 20.dp)
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(16f / 9f),
                                        ) {
                                            RetryableImage(
                                                url = summary.coverUrl,
                                                contentDescription = summary.title,
                                                contentScale = ContentScale.Crop,
                                                darkPlaceholder = dark,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .controlSource(coverAnchor, colors.card)
                                                    .softClickable(dark = dark) {
                                                        coverAnchor.withMotion {
                                                            val idx = allOriginalImageUrls.indexOf(summary.coverUrl)
                                                            if (idx >= 0) {
                                                                onOpenImagePreview(allOriginalImageUrls, idx)
                                                            } else {
                                                                onOpenImagePreview(listOf(summary.coverUrl), 0)
                                                            }
                                                        }
                                                    },
                                            )
                                        }
                                    }

                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 18.dp, vertical = 16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        if (summary.creatorName.isNotBlank() || summary.creatorId.isNotBlank()) {
                                            val authorAnchor = rememberControlAnchor("fanbox_post_author_${summary.creatorId}", 20.dp)
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(CouiCapsuleShape)
                                                    .controlSource(authorAnchor, colors.card)
                                                    .softClickable(dark = dark, shape = CouiCapsuleShape) {
                                                        if (summary.creatorId.isNotBlank()) {
                                                            authorAnchor.withMotion { onOpenCreator(summary.creatorId) }
                                                        }
                                                    }
                                                    .padding(vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                AuthorAvatar(
                                                    avatarUrl = summary.creatorAvatarUrl,
                                                    size = 36.dp,
                                                    ringWidth = 0.dp,
                                                    ringColor = Color.Transparent,
                                                    placeholderColor = colors.divider,
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = summary.creatorName.ifBlank { "@${summary.creatorId}" },
                                                        kind = CouiTextKind.ItemTitle,
                                                        color = colors.title,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    if (summary.creatorId.isNotBlank()) {
                                                        Text(
                                                            text = "@${summary.creatorId}",
                                                            kind = CouiTextKind.ItemSummary,
                                                            color = colors.summary,
                                                            maxLines = 1,
                                                        )
                                                    }
                                                }
                                                NextChevron()
                                            }
                                        }

                                        BasicText(
                                            text = summary.title.ifBlank { stringResource(R.string.untitled_work) },
                                            style = TextStyle(
                                                color = colors.title,
                                                fontSize = 21.sp,
                                                lineHeight = 28.sp,
                                                fontWeight = FontWeight.Bold,
                                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                            ),
                                        )

                                        val dateText = formatFanboxDate(summary.publishedAt)
                                        val typeLabel = fanboxPostTypeLabel(summary.type)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            FanboxFeePill(feeRequired = summary.feeRequired)
                                            if (typeLabel != null) {
                                                FanboxBadgePill(
                                                    text = typeLabel,
                                                    backgroundColor = colors.divider,
                                                    contentColor = colors.summary,
                                                    shape = FanboxCompactTagShape,
                                                )
                                            }
                                            if (dateText.isNotBlank()) {
                                                Text(
                                                    text = dateText,
                                                    kind = CouiTextKind.ItemSummary,
                                                    color = colors.summary,
                                                )
                                            }
                                            Spacer(Modifier.weight(1f))
                                            if (summary.likeCount > 0 || summary.isLiked) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = if (summary.isLiked) {
                                                            CouiIcons.Filled.Favorite
                                                        } else {
                                                            CouiIcons.Outlined.Favorite
                                                        },
                                                        contentDescription = null,
                                                        tint = if (summary.isLiked) Color(0xFFFF4D6A) else colors.summary,
                                                        modifier = Modifier.size(14.dp),
                                                    )
                                                    BasicText(
                                                        text = summary.likeCount.toString(),
                                                        style = TextStyle(color = colors.summary, fontSize = 12.sp),
                                                    )
                                                }
                                            }
                                            if (!summary.isRestricted && summary.commentCount > 0) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = LucideThin.MessageCircle,
                                                        contentDescription = null,
                                                        tint = colors.summary,
                                                        modifier = Modifier.size(14.dp),
                                                    )
                                                    BasicText(
                                                        text = summary.commentCount.toString(),
                                                        style = TextStyle(color = colors.summary, fontSize = 12.sp),
                                                    )
                                                }
                                            }
                                        }

                                        if (summary.tags.isNotEmpty()) {
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                summary.tags.forEach { tag ->
                                                    FanboxBadgePill(
                                                        text = "#$tag",
                                                        backgroundColor = colors.divider,
                                                        contentColor = colors.summary,
                                                        shape = FanboxCompactTagShape,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (summary.isRestricted) {
                            item(key = "restricted") {
                                CenteredReadableBox {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 10.dp)
                                            .clip(FanboxCardShape)
                                            .background(colors.card, FanboxCardShape)
                                            .border(0.75.dp, fanboxGoldTextColor(dark).copy(alpha = 0.28f), FanboxCardShape)
                                            .padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .background(fanboxGoldContainerColor(dark)),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = CouiIcons.Filled.Lock,
                                                    contentDescription = null,
                                                    tint = fanboxGoldTextColor(dark),
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                            Text(
                                                text = stringResource(R.string.fanbox_post_restricted_title),
                                                kind = CouiTextKind.ItemTitle,
                                                color = colors.title,
                                            )
                                        }
                                        val convertedFee = LocalFanboxFx.current.formatConverted(summary.feeRequired)
                                        Text(
                                            text = when {
                                                convertedFee != null && hasSession -> stringResource(
                                                    R.string.fanbox_post_restricted_fx_summary_bound,
                                                    convertedFee,
                                                    summary.feeRequired,
                                                )
                                                convertedFee != null -> stringResource(
                                                    R.string.fanbox_post_restricted_fx_summary_unbound,
                                                    convertedFee,
                                                    summary.feeRequired,
                                                )
                                                hasSession -> stringResource(
                                                    R.string.fanbox_post_restricted_summary_bound,
                                                    summary.feeRequired,
                                                )
                                                else -> stringResource(
                                                    R.string.fanbox_post_restricted_summary_unbound,
                                                    summary.feeRequired,
                                                )
                                            },
                                            kind = CouiTextKind.ItemSummary,
                                            color = colors.summary,
                                        )
                                        if (!hasSession) {
                                            PrimaryButton(
                                                text = stringResource(R.string.fanbox_bind_session),
                                                onClick = { webSheetVisible = true },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                        SecondaryButton(
                                            text = stringResource(R.string.fanbox_post_open_official_support),
                                            onClick = {
                                                val targetUrl = if (summary.creatorId.isNotBlank() && summary.id.isNotBlank()) {
                                                    FanboxApi.postWebUrl(summary.creatorId, summary.id)
                                                } else if (summary.creatorId.isNotBlank()) {
                                                    FanboxApi.creatorPlansWebUrl(summary.creatorId)
                                                } else {
                                                    browserUrl
                                                }
                                                openSafeBrowserUrl(
                                                    context = context,
                                                    rawUrl = targetUrl,
                                                    requireHttps = true,
                                                )
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        } else {
                            if (postTranslator.available && combinedTextSource.isNotBlank()) {
                                item(key = "translation_bar") {
                                    CenteredReadableBox {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 18.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.End,
                                        ) {
                                            if (postTranslator.showingTranslated && !postTranslator.translatedText.isNullOrBlank()) {
                                                TranslatedStatusNote(
                                                    controller = postTranslator,
                                                    summaryColor = colors.summary,
                                                    modifier = Modifier.weight(1f, fill = false),
                                                )
                                            } else {
                                                TranslationGlowChip(
                                                    controller = postTranslator,
                                                    backdrop = staticBackdrop,
                                                    dark = dark,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (showWholeTranslatedFallback) {
                                item(key = "translated_fallback_card") {
                                    CenteredReadableBox {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                                .clip(FanboxCardShape)
                                                .background(colors.card, FanboxCardShape)
                                                .border(0.5.dp, borderColor, FanboxCardShape)
                                                .padding(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = stringResource(R.string.fanbox_translated_full_text_label),
                                                kind = CouiTextKind.ItemSummary,
                                                color = colors.accent,
                                            )
                                            BasicText(
                                                text = postTranslator.translatedText.orEmpty()
                                                    .replace("[[[HG_SEP]]]", "\n\n"),
                                                style = TextStyle(
                                                    color = colors.title,
                                                    fontSize = 15.sp,
                                                    lineHeight = 24.sp,
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                            itemsIndexed(
                                items = contentBlocks,
                                key = { index, _ -> "block_$index" },
                            ) { blockIndex, block ->
                                CenteredReadableBox {
                                    when (block) {
                                        is FanboxPostBlock.Heading -> {
                                            if (block.text.isNotBlank()) {
                                                val displayHeading = translatedBlockTexts[blockIndex] ?: block.text
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(
                                                            start = 20.dp,
                                                            end = 20.dp,
                                                            top = 20.dp,
                                                            bottom = 8.dp,
                                                        ),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .width(3.5.dp)
                                                            .height(20.dp)
                                                            .clip(CouiCapsuleShape)
                                                            .background(FanboxGoldChipColor),
                                                    )
                                                    BasicText(
                                                        text = displayHeading,
                                                        style = TextStyle(
                                                            color = colors.title,
                                                            fontSize = 17.5.sp,
                                                            lineHeight = 25.sp,
                                                            fontWeight = FontWeight.Bold,
                                                        ),
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                }
                                            }
                                        }
                                        is FanboxPostBlock.Paragraph -> {
                                            if (block.text.isNotBlank()) {
                                                val displayParagraph = translatedBlockTexts[blockIndex] ?: block.text
                                                BasicText(
                                                    text = displayParagraph,
                                                    style = TextStyle(
                                                        color = colors.title,
                                                        fontSize = 15.5.sp,
                                                        lineHeight = 26.sp,
                                                    ),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 20.dp, vertical = 7.dp),
                                                )
                                            }
                                        }
                                        is FanboxPostBlock.Image -> {
                                            val img = block.image
                                            val displayUrl = img.thumbnailUrl.ifBlank { img.originalUrl }
                                            val aspect = if (img.width > 0 && img.height > 0) {
                                                (img.width.toFloat() / img.height.toFloat()).coerceIn(0.45f, 2.2f)
                                            } else {
                                                4f / 3f
                                            }
                                            val key = img.id.ifBlank {
                                                img.originalUrl.ifBlank { img.thumbnailUrl }
                                            }
                                            val idx = imageIndexByKey[key] ?: 0
                                            if (displayUrl.isNotBlank()) {
                                                val imgAnchor = rememberControlAnchor("fanbox_post_img_${key}_$idx", 16.dp)
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                                        .clip(FanboxMediaShape)
                                                        .aspectRatio(aspect)
                                                        .controlSource(imgAnchor, colors.background)
                                                        .softClickable(dark = dark, shape = FanboxMediaShape) {
                                                            imgAnchor.withMotion {
                                                                if (allOriginalImageUrls.isNotEmpty()) {
                                                                    onOpenImagePreview(allOriginalImageUrls, idx)
                                                                } else {
                                                                    onOpenImagePreview(listOf(displayUrl), 0)
                                                                }
                                                            }
                                                        },
                                                ) {
                                                    RetryableImage(
                                                        url = displayUrl,
                                                        contentDescription = summary.title,
                                                        contentScale = ContentScale.Crop,
                                                        darkPlaceholder = dark,
                                                        showLoadingSpinner = true,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                    if (allOriginalImageUrls.size > 1) {
                                                        Box(
                                                            modifier = Modifier
                                                                .align(Alignment.BottomEnd)
                                                                .padding(10.dp)
                                                                .clip(CouiCapsuleShape)
                                                                .background(Color(0xA8111418), CouiCapsuleShape)
                                                                .padding(horizontal = 9.dp, vertical = 3.dp),
                                                        ) {
                                                            BasicText(
                                                                text = "${idx + 1} / ${allOriginalImageUrls.size}",
                                                                style = TextStyle(
                                                                    color = Color.White,
                                                                    fontSize = 11.sp,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                                                ),
                                                                maxLines = 1,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        is FanboxPostBlock.Link -> {
                                            FanboxLinkBlockCard(
                                                label = block.label,
                                                url = block.url,
                                                onClick = {
                                                    openSafeBrowserUrl(
                                                        context = context,
                                                        rawUrl = block.url,
                                                        requireHttps = false,
                                                    )
                                                },
                                            )
                                        }
                                        is FanboxPostBlock.File -> Unit
                                    }
                                }
                            }

                            if (deduplicatedFiles.isNotEmpty()) {
                                item(key = "attachments") {
                                    CenteredReadableBox {
                                        Group(title = stringResource(R.string.fanbox_post_attachments)) {
                                            deduplicatedFiles.forEachIndexed { index, file ->
                                                if (index > 0) Divider(startIndent = 56.dp)
                                                FanboxAttachmentRow(
                                                    file = file,
                                                    onClick = {
                                                        openSafeBrowserUrl(
                                                            context = context,
                                                            rawUrl = file.url,
                                                            requireHttps = true,
                                                        )
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Comments preview card directly below images/text (hidden on restricted posts).
                        if (showComments && !summary.isRestricted) {
                            item(key = "comments_preview") {
                                CenteredReadableBox {
                                    FanboxCommentsPreviewCard(
                                        first = firstComment,
                                        totalCount = summary.commentCount,
                                        loading = !commentsLoaded,
                                        failed = commentsFailed,
                                        translation = translation,
                                        translationConfig = translationConfig,
                                        onOpenComments = {
                                            onOpenComments(summary.id.ifBlank { postId }, summary.creatorId)
                                        },
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }

                        // Adjacent prev/next post navigation
                        if (loadedDetail.prevPost != null || loadedDetail.nextPost != null) {
                            item(key = "adjacent_posts") {
                                CenteredReadableBox {
                                    Group(title = stringResource(R.string.fanbox_post_continue_reading)) {
                                        val next = loadedDetail.nextPost
                                        val prev = loadedDetail.prevPost
                                        if (next != null) {
                                            val nextAnchor = rememberControlAnchor("fanbox_post_adj_${next.id}", 0.dp)
                                            Item(
                                                modifier = Modifier.controlSource(nextAnchor, colors.card),
                                                onClick = touchAction { nextAnchor.withMotion { onOpenPost(next.id) } },
                                                icon = {
                                                    Icon(
                                                        imageVector = LucideThin.ChevronUp,
                                                        contentDescription = null,
                                                        tint = fanboxGoldTextColor(dark),
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                },
                                                summary = {
                                                    Text(
                                                        text = stringResource(R.string.fanbox_post_next),
                                                        kind = CouiTextKind.ItemSummary,
                                                        color = colors.summary,
                                                    )
                                                },
                                                trailing = { NextChevron() },
                                            ) {
                                                Text(
                                                    text = next.title.ifBlank { stringResource(R.string.untitled_work) },
                                                    kind = CouiTextKind.ItemTitle,
                                                    color = colors.title,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        if (next != null && prev != null) {
                                            Divider(startIndent = 52.dp)
                                        }
                                        if (prev != null) {
                                            val prevAnchor = rememberControlAnchor("fanbox_post_adj_${prev.id}", 0.dp)
                                            Item(
                                                modifier = Modifier.controlSource(prevAnchor, colors.card),
                                                onClick = touchAction { prevAnchor.withMotion { onOpenPost(prev.id) } },
                                                icon = {
                                                    Icon(
                                                        imageVector = LucideThin.ChevronDown,
                                                        contentDescription = null,
                                                        tint = colors.summary,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                },
                                                summary = {
                                                    Text(
                                                        text = stringResource(R.string.fanbox_post_prev),
                                                        kind = CouiTextKind.ItemSummary,
                                                        color = colors.summary,
                                                    )
                                                },
                                                trailing = { NextChevron() },
                                            ) {
                                                Text(
                                                    text = prev.title.ifBlank { stringResource(R.string.untitled_work) },
                                                    kind = CouiTextKind.ItemTitle,
                                                    color = colors.title,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Progressive Collapsing TopBar
        TopAppBarSurface(
            modifier = Modifier
                .movingHeader()
                .fillMaxWidth(),
            backdrop = backdrop,
            fadeHeight = 72.dp,
            bottomExtension = 8.dp,
            backgroundAlpha = topBarTitleAlpha,
            gradientColor = colors.background,
            dark = dark,
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleTopBarButton(
                    icon = CouiIcons.Filled.Back,
                    contentDescription = stringResource(R.string.action_back),
                    onClick = onBack,
                    backdrop = backdrop,
                    dark = dark,
                    blurRadius = 20f,
                )
                Spacer(Modifier.width(12.dp))
                BasicText(
                    text = summary?.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.fanbox_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer { alpha = topBarTitleAlpha },
                    style = rememberCouiTextStyle(CouiTextKind.TopBar).copy(color = colors.title),
                )
                Spacer(Modifier.width(10.dp))
                val menuBounds = rememberTopBarMenuBounds(offsetY = 6.dp)
                Box(menuBounds.anchorModifier) {
                    val menuItems = buildList {
                        add(
                            CouiMenuItem(
                                text = resources.getString(R.string.fanbox_copy_link),
                                value = "copy",
                            ),
                        )
                        add(
                            CouiMenuItem(
                                text = resources.getString(R.string.fanbox_post_open_browser),
                                value = "browser",
                            ),
                        )
                        val creatorId = summary?.creatorId.orEmpty()
                        if (creatorId.isNotBlank()) {
                            add(
                                CouiMenuItem(
                                    text = resources.getString(R.string.fanbox_view_creator_profile),
                                    value = "creator",
                                ),
                            )
                        }
                    }
                    CircleTopBarButton(
                        icon = CouiIcons.Outlined.More,
                        contentDescription = stringResource(R.string.action_more),
                        onClick = { menuExpanded = true },
                        backdrop = backdrop,
                        dark = dark,
                        blurRadius = 20f,
                    )
                    Menu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        modifier = menuBounds.menuModifier(minWidth = 160.dp),
                        items = menuItems,
                        offset = DpOffset(0.dp, 6.dp),
                        onItemClick = { item ->
                            menuExpanded = false
                            when (item.value) {
                                "copy" -> copyPlainText(
                                    context = context,
                                    label = "fanbox_post",
                                    text = browserUrl,
                                    toastMessage = resources.getString(R.string.fanbox_link_copied),
                                )
                                "browser" -> openSafeBrowserUrl(
                                    context = context,
                                    rawUrl = browserUrl,
                                    requireHttps = true,
                                )
                                "creator" -> summary?.creatorId?.takeIf { it.isNotBlank() }?.let(onOpenCreator)
                            }
                        },
                    )
                }
            }
        }

        // Floating DetailActionBar (Comment / Like / Open Browser) + Scroll-to-top primary button.
        if (loadedDetail != null && summary != null) {
            DetailActionBar(
                backdrop = backdrop,
                dark = dark,
                primaryOnLeft = settingsState.leftHanded,
                items = buildList {
                    if (!summary.isRestricted) {
                        add(
                            DetailActionItem(
                                label = stringResource(R.string.preview_title),
                                icon = LucideThin.MessageCircle,
                                onClick = {
                                    onOpenComments(summary.id.ifBlank { postId }, summary.creatorId)
                                },
                            ),
                        )
                    }
                    add(
                        DetailActionItem(
                            label = stringResource(
                                if (liked) R.string.fanbox_post_liked else R.string.fanbox_post_like,
                            ),
                            icon = if (liked) CouiIcons.Filled.Favorite else CouiIcons.Outlined.Favorite,
                            iconTint = if (liked) Color(0xFFFF4D6A) else null,
                            onClick = ::toggleLike,
                        ),
                    )
                    add(
                        DetailActionItem(
                            label = stringResource(R.string.detail_action_browser),
                            icon = LucideThin.ExternalLink,
                            onClick = {
                                openSafeBrowserUrl(context, browserUrl, requireHttps = true)
                            },
                        ),
                    )
                },
                primaryVisible = showScrollToTop,
                primaryIcon = LucideThin.ArrowUpToLine,
                primaryDescription = stringResource(R.string.action_scroll_to_top),
                onPrimaryClick = {
                    scope.launch { listState.animateScrollToItem(0) }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navBottom + 14.dp),
            )
        }
    }

    // Permanently composed session bind overlay so restricted posts can reload immediately after binding.
    FanboxSessionBindOverlay(
        webSheetVisible = webSheetVisible,
        onDismissWebSheet = { webSheetVisible = false },
        manualDialogVisible = manualDialogVisible,
        onDismissManualDialog = { manualDialogVisible = false },
        onOpenManualDialog = { manualDialogVisible = true },
        api = api,
        settings = settings,
        pixivApi = pixivApi,
        onBoundSuccess = { reloadKey++ },
    )
    }
}

@Composable
private fun FanboxCommentsPreviewCard(
    first: FanboxComment?,
    totalCount: Int,
    loading: Boolean,
    failed: Boolean,
    translation: TranslationService?,
    translationConfig: moe.huiguang.pixiv.data.net.TranslationConfig?,
    onOpenComments: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val borderColor = if (dark) Color(0x16FFFFFF) else Color(0x0E000000)
    val displayCount = if (totalCount > 0) totalCount else if (first != null) 1 else 0
    val formattedCount = remember(displayCount) {
        if (displayCount > 0) NumberFormat.getIntegerInstance().format(displayCount) else null
    }
    val commentsAnchor = rememberControlAnchor("fanbox_post_comments_${first?.id.orEmpty()}_$totalCount", 20.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(FanboxCardShape)
            .background(colors.card, FanboxCardShape)
            .border(0.5.dp, borderColor, FanboxCardShape)
            .controlSource(commentsAnchor, colors.card)
            .padding(CouiPageDefaults.rowPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(if (first == null) R.string.preview_title else R.string.preview_latest),
                kind = CouiTextKind.ItemTitle,
                color = colors.title,
            )
            if (formattedCount != null) {
                Text(
                    text = "($formattedCount)",
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
            }
        }
        when {
            first != null -> {
                val translator = rememberInlineTranslation(
                    sourceText = first.body,
                    service = translation,
                    config = translationConfig,
                    translationScope = TranslationScope.COMMENT,
                )
                val bodyText = if (translator.showingTranslated && !translator.translatedText.isNullOrBlank()) {
                    translator.translatedText.orEmpty()
                } else {
                    first.body
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(FanboxCommentActionShape)
                        .softClickable(dark = dark) { commentsAnchor.withMotion(onOpenComments) }
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AuthorAvatar(
                        avatarUrl = first.userAvatarUrl,
                        size = 32.dp,
                        ringWidth = 0.dp,
                        ringColor = Color.Transparent,
                        placeholderColor = colors.divider,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = first.userName.ifBlank { first.userId },
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        BasicText(
                            text = bodyText,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                color = colors.title,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                            ),
                        )
                    }
                }
            }
            loading -> {
                Text(
                    text = stringResource(R.string.search_loading),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
            }
            failed -> {
                Text(
                    text = stringResource(R.string.preview_unavailable),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
            }
            else -> {
                Text(
                    text = stringResource(R.string.preview_empty),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
            }
        }
        val actionBg = if (dark) colors.title.copy(alpha = 0.09f) else colors.background
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 36.dp)
                .clip(FanboxCommentActionShape)
                .background(actionBg, FanboxCommentActionShape)
                .softClickable(dark = dark, role = Role.Button) { commentsAnchor.withMotion(onOpenComments) }
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = LucideThin.MessageCircle,
                contentDescription = null,
                tint = colors.summary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = when {
                    first == null || displayCount <= 0 -> stringResource(R.string.preview_view)
                    else -> pluralStringResource(R.plurals.preview_view_count, displayCount, displayCount)
                },
                kind = CouiTextKind.ItemSummary,
                color = colors.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(4.dp))
            NextChevron()
        }
    }
}

@Composable
private fun FanboxLinkBlockCard(
    label: String,
    url: String,
    onClick: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val borderColor = if (dark) Color(0x16FFFFFF) else Color(0x0E000000)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(FanboxMediaShape)
            .background(colors.card, FanboxMediaShape)
            .border(0.5.dp, borderColor, FanboxMediaShape)
            .softClickable(dark = dark, shape = FanboxMediaShape, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(FanboxMediaShape)
                .background(colors.accent.copy(alpha = if (dark) 0.16f else 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = CouiIcons.Outlined.CloudLink,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label.ifBlank { url },
                kind = CouiTextKind.ItemTitle,
                color = colors.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (label.isNotBlank() && label != url) {
                Text(
                    text = url,
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            imageVector = LucideThin.ExternalLink,
            contentDescription = null,
            tint = colors.summary,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun FanboxAttachmentRow(
    file: FanboxPostFile,
    onClick: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val metaParts = buildList {
        val ext = file.extension.trim().uppercase(Locale.ROOT)
        if (ext.isNotEmpty()) add(ext)
        val sizeText = formatFanboxBytes(file.size)
        if (sizeText.isNotEmpty()) add(sizeText)
    }
    Item(
        onClick = touchAction(action = onClick),
        icon = {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(FanboxMediaShape)
                    .background(fanboxGoldContainerColor(dark)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = LucideThin.FileOutput,
                    contentDescription = null,
                    tint = fanboxGoldTextColor(dark),
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        summary = if (metaParts.isNotEmpty()) {
            {
                Text(
                    text = metaParts.joinToString(" · "),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                    maxLines = 1,
                )
            }
        } else {
            null
        },
        trailing = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .clip(CouiCapsuleShape)
                    .background(colors.divider, CouiCapsuleShape)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Icon(
                    imageVector = LucideThin.Download,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(14.dp),
                )
                BasicText(
                    text = stringResource(R.string.fanbox_post_download_file),
                    style = TextStyle(
                        color = colors.accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    maxLines = 1,
                )
            }
        },
    ) {
        Text(
            text = file.name.ifBlank { file.id },
            kind = CouiTextKind.ItemTitle,
            color = colors.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
