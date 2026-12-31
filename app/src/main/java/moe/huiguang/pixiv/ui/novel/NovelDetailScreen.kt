/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.novel

import moe.huiguang.pixiv.design.components.movingHeader
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.ui.common.rememberEditedTagNames
import moe.huiguang.pixiv.ui.common.rememberTopBarMenuBounds
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiColor
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.TopAppBarSurface
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.media.DownloadManager
import moe.huiguang.pixiv.data.media.DownloadPageTarget
import moe.huiguang.pixiv.data.media.DownloadWorkRequest
import moe.huiguang.pixiv.data.media.ImageDownloader
import moe.huiguang.pixiv.data.model.CaptionTarget
import moe.huiguang.pixiv.App
import moe.huiguang.pixiv.data.model.FanboxLinkTarget
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.NovelBlocks
import moe.huiguang.pixiv.data.model.NovelDetail
import moe.huiguang.pixiv.data.model.ShareFormatter
import moe.huiguang.pixiv.data.model.parseFanboxLinksFromHtml
import moe.huiguang.pixiv.data.model.parseFanboxUrl
import moe.huiguang.pixiv.data.net.FanboxApi
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.ui.fanbox.FanboxLinksSection
import moe.huiguang.pixiv.data.repo.EngagementEvent
import moe.huiguang.pixiv.data.repo.EngagementKind
import moe.huiguang.pixiv.data.repo.EngagementRepository
import moe.huiguang.pixiv.data.store.FavoriteEntry
import moe.huiguang.pixiv.data.store.FavoriteStore
import moe.huiguang.pixiv.data.store.SettingsState
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.components.DetailActionItem
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.DetailActionBar
import moe.huiguang.pixiv.design.components.FollowChip
import moe.huiguang.pixiv.design.components.StatCapsule
import moe.huiguang.pixiv.design.components.RetryErrorState
import moe.huiguang.pixiv.design.components.StatValue
import moe.huiguang.pixiv.design.components.formatUiError
import moe.huiguang.pixiv.design.components.TagButton
import moe.huiguang.pixiv.design.components.artworkSource
import moe.huiguang.pixiv.design.components.captureBeforePress
import moe.huiguang.pixiv.design.components.rememberArtworkAnchor
import moe.huiguang.pixiv.design.components.rememberControlAnchor
import moe.huiguang.pixiv.design.components.withMotion
import moe.huiguang.pixiv.design.components.isDarkBackdrop
import moe.huiguang.pixiv.nav.rememberDetailPreview
import moe.huiguang.pixiv.ui.comments.CommentsEntry
import moe.huiguang.pixiv.ui.comments.rememberCommentPreview
import moe.huiguang.pixiv.ui.common.ExternalLinkConfirmDialog
import moe.huiguang.pixiv.ui.common.IntroCard
import moe.huiguang.pixiv.ui.common.LinkedWorksSection
import moe.huiguang.pixiv.ui.common.MENU_VISIBILITY_PRIVATE
import moe.huiguang.pixiv.ui.common.MENU_VISIBILITY_PUBLIC
import moe.huiguang.pixiv.ui.common.MENU_VISIBILITY_REMOVE
import moe.huiguang.pixiv.ui.common.SeriesSection
import moe.huiguang.pixiv.ui.common.TagDetailBottomSheet
import moe.huiguang.pixiv.ui.common.VisibilityChoiceDialog
import moe.huiguang.pixiv.ui.common.rememberTranslatedNovelTitle
import moe.huiguang.pixiv.ui.common.WorkMetaHeader
import moe.huiguang.pixiv.ui.common.WorkTagDisplayMode
import moe.huiguang.pixiv.ui.common.WorkTagsHeader
import moe.huiguang.pixiv.ui.common.buildVisibilityMenuItems
import moe.huiguang.pixiv.ui.common.copyPlainText
import moe.huiguang.pixiv.ui.common.openExternalUrl
import moe.huiguang.pixiv.ui.common.toggleBlockedTagWithToast
import moe.huiguang.pixiv.ui.detail.plainCaption

/**
 * Novel detail: a floating blurred header over the content, then cover/title,
 * type/PID, author, stats, description, series, tags and the action group.
 */
@Composable
fun NovelDetailScreen(
    novelId: String,
    api: PixivApi,
    cache: NovelCache,
    downloads: ImageDownloader,
    downloadManager: DownloadManager? = null,
    engagement: EngagementRepository,
    onBack: () -> Unit,
    onStartReading: () -> Unit,
    onOpenComments: (replyId: String?, focus: Boolean, authorId: String?, commentsDisabled: Boolean) -> Unit,
    onOpenAuthor: (String) -> Unit,
    onOpenSeries: (String, String) -> Unit,
    onOpenLinked: (String, String) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenAsIllust: (String) -> Unit,
    onOpenFanboxCreator: (String) -> Unit = {},
    onOpenFanboxPost: (String) -> Unit = {},
    settings: moe.huiguang.pixiv.data.store.SettingsStore,
    translation: moe.huiguang.pixiv.data.net.TranslationService? = null,
    favorites: FavoriteStore? = null,
) {
    val colors = CouiPageDefaults.themeColors()
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val backdrop = rememberCouiBackdrop()
    // Flat sibling source for the stats capsule (the scrolling content is the
    // backdrop of the floating header, so it cannot host the capsule itself).
    val staticBackdrop = rememberCouiBackdrop()
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val effectDark = isDarkBackdrop(colors.background)
    val collapseDistancePx = with(density) { 112.dp.toPx() }
    val collapseProgress by remember(scroll, collapseDistancePx) {
        derivedStateOf { (scroll.value / collapseDistancePx).coerceIn(0f, 1f) }
    }

    val cached = remember(novelId) { cache.get(novelId) }
    var novel by remember(novelId) { mutableStateOf(cached) }
    val preview = rememberDetailPreview()
    var loading by remember { mutableStateOf(cached == null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var resumeTick by remember { mutableIntStateOf(0) }
    var exporting by remember { mutableStateOf(false) }
    var avatar by remember(novelId) { mutableStateOf<String?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val bookmarkedNovels by engagement.bookmarkedNovels.collectAsState()
    val bookmarkedNovelPrivate by engagement.bookmarkedNovelPrivate.collectAsState()
    val followedAuthors by engagement.followedAuthors.collectAsState()
    val followedPrivate by engagement.followedPrivate.collectAsState()
    val isFavorite = bookmarkedNovels[novelId] ?: (novel?.bookmarkId != null)
    val isFavoritePrivate = if (isFavorite) {
        bookmarkedNovelPrivate[novelId] ?: novel?.isBookmarkPrivate
    } else {
        null
    }
    val settingsState by settings.state.collectAsState()
    var pendingExternalUrl by remember { mutableStateOf<String?>(null) }
    var externalLinkDialogVisible by remember { mutableStateOf(false) }
    var bookmarkVisibilityDialogVisible by remember(novelId) { mutableStateOf(false) }
    var followVisibilityDialogVisible by remember(novelId) { mutableStateOf(false) }
    val tagSheetVisible = remember(novelId) { mutableStateOf(false) }
    var tagSheetTarget by remember(novelId) { mutableStateOf("") }
    val localeTag = androidx.compose.ui.platform.LocalLocale.current.platformLocale.toLanguageTag()
    val dialogDark = CouiTheme.isDark
    val windowBackdrop = rememberCouiWindowBackdrop()
    val dialogMaterial = if (windowBackdrop != null) CouiDialogDefaults.material(dialogDark) else null

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(engagement, novelId, novel?.userId) {
        engagement.events.collect { event ->
            val currentWork = novel
            when (event) {
                is EngagementEvent.Succeeded -> {
                    val matchesWork = event.kind == EngagementKind.NOVEL && event.id == novelId
                    if (matchesWork && currentWork != null) {
                        val bid = if (event.active) engagement.bookmarkIdOf(novelId, novel = true) else null
                        val updated = currentWork.copy(
                            bookmarkId = bid,
                            isBookmarkPrivate = if (event.active) {
                                engagement.bookmarkPrivacyOf(novelId, novel = true)
                            } else {
                                null
                            },
                        )
                        novel = updated
                        cache.put(novelId, updated)
                        val toastRes = when {
                            !event.active -> R.string.detail_unfavorited
                            updated.isBookmarkPrivate == true -> R.string.detail_favorited_private
                            else -> R.string.detail_favorited
                        }
                        Toast.makeText(
                            context,
                            resources.getString(toastRes),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }

                is EngagementEvent.Failed -> {
                    val matchesWork = event.kind == EngagementKind.NOVEL && event.id == novelId
                    val matchesAuthor = event.kind == EngagementKind.FOLLOW && event.id == currentWork?.userId
                    if (matchesWork || matchesAuthor) {
                        Toast.makeText(
                            context,
                            event.reason?.takeIf { it.isNotBlank() } ?: resources.getString(R.string.action_failed),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
        }
    }

    LaunchedEffect(novelId, reloadKey) {
        if (novel != null && reloadKey == 0) return@LaunchedEffect
        val offline = downloadManager?.loadOfflineNovel(novelId)
        if (offline != null && novel == null) {
            cache.put(novelId, offline.detail)
            novel = offline.detail
            error = null
            loading = false
        }
        if (novel == null) {
            loading = true
            error = null
        }
        runCatching { api.novel(novelId) ?: error(resources.getString(R.string.error_novel_not_found)) }
            .onSuccess {
                cache.put(novelId, it)
                novel = it
                error = null
            }
            .onFailure { err ->
                val fallbackOffline = offline ?: downloadManager?.loadOfflineNovel(novelId)
                if (fallbackOffline != null) {
                    if (novel == null) {
                        cache.put(novelId, fallbackOffline.detail)
                        novel = fallbackOffline.detail
                    }
                    error = null
                } else if (novel == null) {
                    error = formatUiError(err, resources)
                }
            }
        loading = false
    }

    LaunchedEffect(novelId, resumeTick) {
        val fresh = runCatching { api.novel(novelId) }.getOrNull() ?: return@LaunchedEffect
        novel = fresh
        cache.put(novelId, fresh)
        engagement.syncBookmark(
            id = fresh.id,
            novel = true,
            bookmarkId = fresh.bookmarkId,
            isPrivate = fresh.isBookmarkPrivate,
        )
    }

    val current = novel
    val tagTransCfg = settingsState.translationConfig.forScope(TranslationScope.TAG)
    var extraTagTranslations by remember(novelId, tagTransCfg.provider, tagTransCfg.targetLanguage, localeTag) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var translatingTags by remember(novelId, tagTransCfg.provider, tagTransCfg.targetLanguage, localeTag) { mutableStateOf(false) }
    val editedNames = rememberEditedTagNames(current?.tags.orEmpty(), translation, settingsState.translationConfig)

    LaunchedEffect(current?.id, current?.title) {
        current?.let(settings::recordNovelVisit)
    }

    LaunchedEffect(current?.userId, resumeTick) {
        val uid = current?.userId ?: return@LaunchedEffect
        runCatching { api.user(uid) }.getOrNull()?.let { u ->
            engagement.syncFollow(uid, u.isFollowed)
            if (avatar == null && u.avatarUrl.isNotEmpty()) {
                avatar = u.avatarUrl
            }
        }
    }

    LaunchedEffect(current?.id, current?.bookmarkId, current?.isBookmarkPrivate) {
        val work = current ?: return@LaunchedEffect
        engagement.syncBookmark(
            id = work.id,
            novel = true,
            bookmarkId = work.bookmarkId,
            entry = FavoriteEntry(
                id = work.id,
                title = work.title,
                thumbUrl = work.coverUrl,
                userName = work.userName,
                userId = work.userId,
                kind = "novel",
                illustType = -1,
                savedAt = System.currentTimeMillis(),
            ),
            isPrivate = work.isBookmarkPrivate,
        )
    }

    fun requireSignedIn(block: () -> Unit) {
        if (settingsState.session == null) {
            Toast.makeText(context, resources.getString(R.string.bookmarks_need_login), Toast.LENGTH_SHORT).show()
        } else {
            block()
        }
    }

    fun NovelDetail.toFavoriteEntry(): FavoriteEntry = FavoriteEntry(
        id = id,
        title = title,
        thumbUrl = coverUrl,
        userName = userName,
        userId = userId,
        kind = "novel",
        illustType = -1,
        savedAt = System.currentTimeMillis(),
    )

    fun toggleFavorite() {
        val work = current ?: return
        requireSignedIn { engagement.toggleBookmark(work.toFavoriteEntry()) }
    }

    fun favoriteWithVisibility(makePrivate: Boolean) {
        val work = current ?: return
        requireSignedIn { engagement.bookmarkWithVisibility(work.toFavoriteEntry(), makePrivate) }
    }

    fun openBookmarkVisibilityPicker() {
        if (current == null) return
        requireSignedIn { bookmarkVisibilityDialogVisible = true }
    }

    fun toggleFollow() {
        val uid = current?.userId ?: return
        requireSignedIn { engagement.toggleFollow(uid) }
    }

    fun followWithVisibility(makePrivate: Boolean) {
        val uid = current?.userId ?: return
        requireSignedIn { engagement.followWithVisibility(uid, makePrivate) }
    }

    fun openFollowVisibilityPicker() {
        if (current?.userId.isNullOrEmpty()) return
        requireSignedIn { followVisibilityDialogVisible = true }
    }

    fun exportTxt() {
        val work = current ?: return
        val body = NovelBlocks.toPlainText(
            NovelBlocks.build(work.content, work.embeddedImages),
        )
        val header = buildString {
            append(work.title).append('\n')
            append(resources.getString(R.string.novel_export_author_line, work.userName)).append('\n')
            append("https://www.pixiv.net/novel/show.php?id=").append(work.id).append("\n\n")
        }
        if (downloadManager != null) {
            val req = DownloadWorkRequest(
                workId = work.id,
                kind = HistoryEntry.KIND_NOVEL,
                illustType = 0,
                title = work.title,
                userName = work.userName,
                userId = work.userId,
                thumbUrl = work.coverUrl,
                xRestrict = work.xRestrict,
                aiType = work.aiType,
                typeLabel = resources.getString(R.string.filter_novel),
                items = listOf(DownloadPageTarget.TextFile(0, header + body)),
                offlineNovel = work,
            )
            downloadManager.enqueue(req)
            Toast.makeText(
                context,
                resources.getString(R.string.download_task_enqueued),
                Toast.LENGTH_SHORT,
            ).show()
        } else {
            exporting = true
            scope.launch {
                val name = ImageDownloader.safeName("pixiv_novel_${work.id}_${work.title}.txt", "pixiv_novel_${work.id}.txt")
                val res = runCatching { downloads.saveText(context, name, header + body) }
                exporting = false
                Toast.makeText(
                    context,
                    resources.getString(
                        if (res.isSuccess) R.string.viewer_saved else R.string.viewer_save_failed,
                        res.getOrNull() ?: "",
                    ),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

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
            Column(
                Modifier
                    .fillMaxSize()
                    .couiVerticalScroll(scroll),
            ) {
                Spacer(Modifier.height(statusTop + 52.dp + 8.dp))

                if (current == null && loading) {
                    if (preview != null) {
                        CenteredReadableBox(maxWidth = AdaptiveTokens.ReadableMaxWidth) {
                            Image(
                                painter = preview, contentDescription = null, contentScale = ContentScale.Crop,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp).novelCover(),
                            )
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 100.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.search_loading),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    }
                } else if (current == null) {
                    RetryErrorState(
                        error = error,
                        onRetry = { reloadKey++ },
                        backdrop = staticBackdrop,
                        fillScreen = false,
                        modifier = Modifier.padding(top = 48.dp),
                        extraAction = {
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                Box(Modifier.softClickable(shape = CouiCapsuleShape) { onOpenAsIllust(novelId) }) {
                                    Text(
                                        text = stringResource(R.string.detail_try_illust),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.accent,
                                    )
                                }
                                Box(Modifier.softClickable(shape = CouiCapsuleShape) { onOpenAuthor(novelId) }) {
                                    Text(
                                        text = stringResource(R.string.detail_try_author),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.accent,
                                    )
                                }
                            }
                        },
                    )
                } else {
                    val fanboxEnabled = settingsState.showFanboxEntry && settingsState.hasFanboxSession
                    val resolvedFanboxApi = remember(context, fanboxEnabled) {
                        if (fanboxEnabled) (context.applicationContext as? App)?.container?.fanboxApi else null
                    }
                    NovelDetailContent(
                        parentScroll = scroll,
                        novel = current,
                        preview = preview,
                        avatar = avatar,
                        colors = colors,
                        backdrop = staticBackdrop,
                        dark = effectDark,
                        api = api,
                        isFollowed = followedAuthors[current.userId] == true,
                        isFollowedPrivate = followedPrivate[current.userId] == true,
                        onToggleFollow = { toggleFollow() },
                        onFollowLongClick = { openFollowVisibilityPicker() },
                        collapseProgress = { collapseProgress },
                        commentAccount = settingsState.session?.takeIf { it.isOAuth }?.userId,
                        onOpenComments = onOpenComments,
                        onOpenAuthor = onOpenAuthor,
                        onOpenSeries = onOpenSeries,
                        onOpenLinked = onOpenLinked,
                        onSearchTag = onSearchTag,
                        blockedTags = settingsState.blockedTags,
                        tagTranslations = extraTagTranslations + current.tagTranslations + editedNames,
                        translatingTags = translatingTags,
                        hasExtraTagTranslations = extraTagTranslations.isNotEmpty(),
                        onTranslateTags = {
                            val svc = translation ?: return@NovelDetailContent
                            if (!tagTransCfg.isEnabled) return@NovelDetailContent
                            val known = extraTagTranslations + current.tagTranslations + editedNames
                            val missing = current.tags.filter { it !in known }
                            if (!translatingTags && missing.isNotEmpty()) {
                                translatingTags = true
                                scope.launch {
                                    val res = runCatching { svc.translateBatch(missing, tagTransCfg, localeTag) }.getOrNull()
                                    if (res != null) {
                                        val updated = HashMap<String, String>(extraTagTranslations)
                                        missing.forEachIndexed { idx, rawTag ->
                                            val t = res.getOrNull(idx)?.trim().orEmpty()
                                            if (t.isNotEmpty() && !t.equals(rawTag, ignoreCase = true)) {
                                                updated[rawTag] = t
                                            }
                                        }
                                        extraTagTranslations = updated
                                    }
                                    translatingTags = false
                                }
                            }
                        },
                        onToggleBlockTag = { tag ->
                            tagSheetTarget = tag
                            tagSheetVisible.value = true
                        },
                        onExternalLink = { url ->
                            val fanbox = if (fanboxEnabled) parseFanboxUrl(url) else null
                            when (fanbox) {
                                is FanboxLinkTarget.Creator -> onOpenFanboxCreator(fanbox.creatorId)
                                is FanboxLinkTarget.Post -> onOpenFanboxPost(fanbox.postId)
                                null -> {
                                    pendingExternalUrl = url
                                    externalLinkDialogVisible = true
                                }
                            }
                        },
                        translation = translation,
                        translationConfig = settingsState.translationConfig,
                        favorites = favorites,
                        fanboxEnabled = fanboxEnabled,
                        fanboxApi = resolvedFanboxApi,
                        settingsState = settingsState,
                        onOpenFanboxCreator = onOpenFanboxCreator,
                        onOpenFanboxPost = onOpenFanboxPost,
                    )
                }
            }
        }

        val defaultWorkTemplate = stringResource(R.string.share_format_default_work)
        val topBarTitle = rememberTranslatedNovelTitle(
            title = current?.title.orEmpty(),
            service = translation,
            config = settingsState.translationConfig,
            officialTitle = current?.officialTranslation?.title,
        )
        NovelTopBar(
            backdrop = backdrop,
            dark = effectDark,
            title = topBarTitle,
            isFavorite = isFavorite,
            isFavoritePrivate = isFavoritePrivate,
            hasNovel = current != null,
            backgroundColor = colors.background,
            collapseProgress = { collapseProgress },
            onBack = onBack,
            onToggleFavorite = { toggleFavorite() },
            onFavoriteWithVisibility = { makePrivate -> favoriteWithVisibility(makePrivate) },
            onExport = { exportTxt() },
            onOpenBrowser = {
                current?.let { work ->
                    openExternalUrl(context, PixivApi.NOVEL_PAGE_URL + work.id)
                }
            },
            onCopyLink = {
                current?.let { work ->
                    val cm = context.getSystemService(ClipboardManager::class.java)
                    cm?.setPrimaryClip(ClipData.newPlainText("pixiv", PixivApi.NOVEL_PAGE_URL + work.id))
                    Toast.makeText(context, resources.getString(R.string.detail_link_copied), Toast.LENGTH_SHORT).show()
                }
            },
            onShare = {
                current?.let { work ->
                    val shareText = ShareFormatter.formatWork(
                        template = settingsState.workShareFormat,
                        title = work.title,
                        userName = work.userName,
                        userId = work.userId,
                        illustId = work.id,
                        url = PixivApi.NOVEL_PAGE_URL + work.id,
                        tags = work.tags,
                        fallbackTemplate = defaultWorkTemplate,
                    )
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, shareText)
                    }
                    context.startActivity(Intent.createChooser(send, null))
                }
            },
        )

        if (current != null) {
            val favoriteColor = if (effectDark) CouiColor.Night.RED else CouiColor.Day.RED
            DetailActionBar(
                backdrop = backdrop,
                dark = effectDark,
                primaryOnLeft = settingsState.leftHanded,
                items = listOf(
                    DetailActionItem(
                        label = stringResource(R.string.reader_export),
                        icon = LucideThin.FileOutput,
                        onClick = { exportTxt() },
                    ),
                    DetailActionItem(
                        label = stringResource(
                            when {
                                !isFavorite -> R.string.detail_favorite
                                isFavoritePrivate == true -> R.string.detail_favorited_private_short
                                else -> R.string.detail_favorited_short
                            },
                        ),
                        icon = if (isFavorite) CouiIcons.Filled.Favorite else CouiIcons.Outlined.Favorite,
                        iconTint = when {
                            !isFavorite -> null
                            isFavoritePrivate == true ->
                                if (effectDark) Color(0xFF9E66FF) else Color(0xFF8E44EC)
                            else -> favoriteColor
                        },
                        haptic = if (isFavorite) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn,
                        onLongClick = { openBookmarkVisibilityPicker() },
                        onClick = { toggleFavorite() },
                    ),
                    DetailActionItem(
                        label = stringResource(R.string.detail_action_browser),
                        icon = LucideThin.ExternalLink,
                        onClick = {
                            openExternalUrl(context, PixivApi.NOVEL_PAGE_URL + current.id)
                        },
                    ),
                ),
                primaryIcon = CouiIcons.Filled.BookOpen,
                primaryDescription = stringResource(R.string.novel_start_reading),
                onPrimaryClick = onStartReading,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    val activeExternalUrl = pendingExternalUrl.orEmpty()
    ExternalLinkConfirmDialog(
        visible = externalLinkDialogVisible && activeExternalUrl.isNotBlank(),
        url = activeExternalUrl,
        dark = dialogDark,
        colors = colors,
        material = dialogMaterial,
        backdrop = windowBackdrop,
        onDismiss = { externalLinkDialogVisible = false },
        onCopyUrl = {
            copyPlainText(context, "novel_caption_link", activeExternalUrl, resources.getString(R.string.detail_link_copied))
            externalLinkDialogVisible = false
        },
        onOpenUrl = {
            externalLinkDialogVisible = false
            openExternalUrl(context, activeExternalUrl)
        },
    )

    VisibilityChoiceDialog(
        visible = bookmarkVisibilityDialogVisible,
        title = stringResource(R.string.detail_bookmark_visibility_title),
        message = stringResource(R.string.detail_bookmark_visibility_message),
        publicLabel = stringResource(R.string.detail_bookmark_public),
        privateLabel = stringResource(R.string.detail_bookmark_private),
        removeLabel = stringResource(R.string.detail_bookmark_remove),
        isActive = isFavorite,
        isPrivate = isFavoritePrivate,
        dark = dialogDark,
        colors = colors,
        material = dialogMaterial,
        backdrop = windowBackdrop,
        onDismiss = { bookmarkVisibilityDialogVisible = false },
        onSelectPublic = {
            bookmarkVisibilityDialogVisible = false
            favoriteWithVisibility(makePrivate = false)
        },
        onSelectPrivate = {
            bookmarkVisibilityDialogVisible = false
            favoriteWithVisibility(makePrivate = true)
        },
        onRemove = {
            bookmarkVisibilityDialogVisible = false
            if (isFavorite) toggleFavorite()
        },
    )

    VisibilityChoiceDialog(
        visible = followVisibilityDialogVisible,
        title = stringResource(R.string.author_follow_visibility_title),
        message = stringResource(R.string.author_follow_visibility_message),
        publicLabel = stringResource(R.string.author_follow_public),
        privateLabel = stringResource(R.string.author_follow_private),
        removeLabel = stringResource(R.string.author_unfollow),
        isActive = current?.userId?.let { followedAuthors[it] == true } == true,
        isPrivate = current?.userId?.let { followedPrivate[it] },
        dark = dialogDark,
        colors = colors,
        material = dialogMaterial,
        backdrop = windowBackdrop,
        onDismiss = { followVisibilityDialogVisible = false },
        onSelectPublic = {
            followVisibilityDialogVisible = false
            followWithVisibility(makePrivate = false)
        },
        onSelectPrivate = {
            followVisibilityDialogVisible = false
            followWithVisibility(makePrivate = true)
        },
        onRemove = {
            followVisibilityDialogVisible = false
            if (current?.userId?.let { followedAuthors[it] == true } == true) {
                toggleFollow()
            }
        },
    )

    val sheetTag = tagSheetTarget.ifBlank { current?.tags?.firstOrNull().orEmpty() }
    val sheetTranslations = current?.tagTranslations.orEmpty() + extraTagTranslations
    TagDetailBottomSheet(
        visible = tagSheetVisible,
        tag = sheetTag,
        initialTranslation = sheetTranslations[sheetTag],
        api = api,
        translation = translation,
        translationConfig = settingsState.translationConfig,
        favorited = settingsState.favoriteTags.any { it.trim().equals(sheetTag.trim(), ignoreCase = true) },
        blocked = settingsState.blockedTags.any { it.trim().equals(sheetTag.trim(), ignoreCase = true) },
        windowBackdrop = windowBackdrop,
        onSearchTag = onSearchTag,
        onToggleFavorite = { target ->
            val nowFav = settings.toggleFavoriteTag(target)
            Toast.makeText(
                context,
                resources.getString(if (nowFav) R.string.tag_favorite_added else R.string.tag_favorite_add),
                Toast.LENGTH_SHORT,
            ).show()
        },
        onToggleBlock = { target -> toggleBlockedTagWithToast(context, resources, settings, target) },
        onOpenExternalUrl = { url ->
            pendingExternalUrl = url
            externalLinkDialogVisible = true
        },
    )
}

/** Floating top bar with smooth scroll-linked title handoff and COUI overflow menu. */
@Composable
private fun NovelTopBar(
    backdrop: CouiBackdrop,
    dark: Boolean,
    title: String,
    isFavorite: Boolean,
    isFavoritePrivate: Boolean?,
    hasNovel: Boolean,
    backgroundColor: Color,
    collapseProgress: () -> Float,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onFavoriteWithVisibility: (Boolean) -> Unit,
    onExport: () -> Unit,
    onOpenBrowser: () -> Unit,
    onCopyLink: () -> Unit,
    onShare: () -> Unit,
) {
    val barColors = CouiTopAppBarDefaults.colors(dark = CouiTheme.isDark)
    val density = LocalDensity.current
    val topRisePx = with(density) { 16.dp.toPx() }
    var menuExpanded by remember { mutableStateOf(false) }

    TopAppBarSurface(
        modifier = Modifier.movingHeader().fillMaxWidth(),
        backdrop = backdrop,
        backgroundAlpha = 1f,
        gradientColor = backgroundColor,
        dark = dark,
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
                dark = dark,
                blurRadius = 20f,
            )
            Spacer(Modifier.width(4.dp))
            BasicText(
                text = title,
                style = TextStyle(
                    color = barColors.titleColor,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
                    .graphicsLayer {
                        val p = collapseProgress()
                        val t = ((p - 0.5f) / 0.5f).coerceIn(0f, 1f)
                        alpha = t
                        translationY = (1f - t) * topRisePx
                    },
            )
            if (hasNovel) {
                val menuBounds = rememberTopBarMenuBounds(offsetY = 8.dp)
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
                        modifier = menuBounds.menuModifier(minWidth = 168.dp),
                        offset = DpOffset(0.dp, 8.dp),
                        items = buildVisibilityMenuItems(
                            isActive = isFavorite,
                            isPrivate = isFavoritePrivate,
                            addPublicLabel = stringResource(R.string.detail_favorite),
                            addPrivateLabel = stringResource(R.string.detail_bookmark_private),
                            switchPublicLabel = stringResource(R.string.detail_make_bookmark_public),
                            switchPrivateLabel = stringResource(R.string.detail_make_bookmark_private),
                            removeLabel = stringResource(R.string.detail_bookmark_remove),
                        ) + listOf(
                            CouiMenuItem(
                                value = 1,
                                text = stringResource(R.string.novel_export_txt),
                                dividerBefore = true,
                            ),
                            CouiMenuItem(value = 2, text = stringResource(R.string.detail_open_browser)),
                            CouiMenuItem(value = 3, text = stringResource(R.string.detail_copy_link)),
                            CouiMenuItem(value = 4, text = stringResource(R.string.detail_action_share)),
                        ),
                        onItemClick = touchSelection { item ->
                            menuExpanded = false
                            when (item.value) {
                                MENU_VISIBILITY_PUBLIC -> onFavoriteWithVisibility(false)
                                MENU_VISIBILITY_PRIVATE -> onFavoriteWithVisibility(true)
                                MENU_VISIBILITY_REMOVE -> onToggleFavorite()
                                1 -> onExport()
                                2 -> onOpenBrowser()
                                3 -> onCopyLink()
                                4 -> onShare()
                            }
                        },
                    )
                }
            }
        }
    }
}

private fun Modifier.novelCover(): Modifier = width(120.dp).height(170.dp).clip(CouiShape(16.dp, 3f))

@Composable
private fun NovelDetailContent(
    parentScroll: ScrollableState,
    novel: NovelDetail,
    preview: Painter?,
    avatar: String?,
    colors: CouiPageColors,
    backdrop: CouiBackdrop,
    dark: Boolean,
    api: PixivApi,
    isFollowed: Boolean,
    isFollowedPrivate: Boolean,
    onToggleFollow: () -> Unit,
    onFollowLongClick: () -> Unit,
    collapseProgress: () -> Float,
    commentAccount: String?,
    onOpenComments: (replyId: String?, focus: Boolean, authorId: String?, commentsDisabled: Boolean) -> Unit,
    onOpenAuthor: (String) -> Unit,
    onOpenSeries: (String, String) -> Unit,
    onOpenLinked: (String, String) -> Unit,
    onSearchTag: (String) -> Unit,
    blockedTags: Collection<String> = emptyList(),
    tagTranslations: Map<String, String> = emptyMap(),
    translatingTags: Boolean = false,
    hasExtraTagTranslations: Boolean = false,
    onTranslateTags: () -> Unit = {},
    onToggleBlockTag: (String) -> Unit = {},
    onExternalLink: (String) -> Unit,
    translation: moe.huiguang.pixiv.data.net.TranslationService? = null,
    translationConfig: moe.huiguang.pixiv.data.net.TranslationConfig? = null,
    favorites: FavoriteStore? = null,
    fanboxEnabled: Boolean = false,
    fanboxApi: FanboxApi? = null,
    settingsState: SettingsState? = null,
    onOpenFanboxCreator: (String) -> Unit = {},
    onOpenFanboxPost: (String) -> Unit = {},
) {
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val density = LocalDensity.current
    val titleShiftPx = with(density) { 26.dp.toPx() }
    val displayTitle = rememberTranslatedNovelTitle(
        title = novel.title,
        service = translation,
        config = translationConfig,
        officialTitle = novel.officialTranslation?.title,
    ).ifBlank { stringResource(R.string.untitled_work) }
    CenteredReadableBox(maxWidth = AdaptiveTokens.ReadableMaxWidth) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 104.dp + navBottom),
        ) {
        // Cover + title, top aligned.
        Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            AsyncImage(
                model = novel.coverUrl,
                placeholder = preview,
                contentDescription = novel.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.novelCover().background(colors.card),
            )
            Spacer(Modifier.width(16.dp))
            Box(Modifier.weight(1f)) {
                val titleStyle = TextStyle(
                    color = colors.title,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 28.sp,
                )
                BasicText(
                    text = displayTitle,
                    style = titleStyle,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.graphicsLayer {
                        val p = collapseProgress()
                        translationY = -titleShiftPx * p
                        alpha = (1f - p / 0.55f).coerceIn(0f, 1f)
                    },
                )
                BasicText(
                    text = displayTitle,
                    style = titleStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.graphicsLayer {
                        val p = collapseProgress()
                        translationY = -titleShiftPx * p
                        val fadeIn = ((p - 0.25f) / 0.25f).coerceIn(0f, 1f)
                        val fadeOut = (1f - ((p - 0.52f) / 0.3f).coerceIn(0f, 1f))
                        alpha = fadeIn * fadeOut
                    },
                )
            }
        }

        // Type + PID + publish date sits below the cover, above the author.
        WorkMetaHeader(
            typeLabel = stringResource(R.string.filter_novel),
            id = novel.id,
            createDate = novel.createDate,
            modifier = Modifier.padding(horizontal = 20.dp),
        )

        Spacer(Modifier.height(8.dp))
        NovelAuthorRow(
            novel = novel,
            avatar = avatar,
            colors = colors,
            isFollowed = isFollowed,
            isFollowedPrivate = isFollowedPrivate,
            backdrop = backdrop,
            dark = dark,
            onToggleFollow = onToggleFollow,
            onFollowLongClick = onFollowLongClick,
            onClick = { onOpenAuthor(novel.userId) },
        )

        // Two capsules (reading size / reader reactions), no dividers.
        Spacer(Modifier.height(14.dp))
        StatCapsule(
            stats = listOf(
                StatValue("${novel.characterCount}", stringResource(R.string.novel_chars)),
                StatValue(
                    "${(novel.readingTime / 60).coerceAtLeast(if (novel.readingTime > 0) 1 else 0)}",
                    stringResource(R.string.novel_minutes),
                ),
            ),
            backdrop = backdrop,
            dark = dark,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Spacer(Modifier.height(8.dp))
        StatCapsule(
            stats = listOf(
                StatValue("${novel.bookmarkCount}", stringResource(R.string.detail_bookmarks)),
                StatValue("${novel.viewCount}", stringResource(R.string.detail_views)),
                StatValue("${novel.likeCount}", stringResource(R.string.detail_likes)),
            ),
            backdrop = backdrop,
            dark = dark,
            modifier = Modifier.padding(horizontal = 20.dp),
        )

        // Description.
        val description = plainCaption(novel.description)
        if (description.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.detail_intro),
                kind = CouiTextKind.GroupTitle,
                color = colors.summary,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
            )
            IntroCard(
                parentScroll = parentScroll,
                text = description,
                colors = colors,
                rawHtml = novel.description,
                onInternalLink = { target ->
                    when (target) {
                        is CaptionTarget.Illust -> onOpenLinked("illust", target.id)
                        is CaptionTarget.Novel -> onOpenLinked("novel", target.id)
                        is CaptionTarget.User -> onOpenAuthor(target.id)
                        is CaptionTarget.External -> onExternalLink(target.url)
                    }
                },
                onExternalLink = onExternalLink,
                translation = translation,
                translationConfig = translationConfig,
                officialTranslation = novel.officialTranslation?.caption,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
        val fanboxLinks = remember(novel.description, fanboxEnabled) {
            if (fanboxEnabled) parseFanboxLinksFromHtml(novel.description) else emptyList()
        }
        if (fanboxEnabled && fanboxLinks.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            FanboxLinksSection(
                links = fanboxLinks,
                fanboxApi = fanboxApi,
                settingsState = settingsState,
                onOpenCreator = onOpenFanboxCreator,
                onOpenPost = onOpenFanboxPost,
                titleHorizontalPadding = 24.dp,
                cardHorizontalPadding = 20.dp,
            )
        }

        // Series.
        novel.series?.let { series ->
            Spacer(Modifier.height(16.dp))
            SeriesSection(
                series = series,
                currentId = novel.id,
                isNovel = true,
                api = api,
                onOpenWork = { id -> onOpenLinked("novel", id) },
                onOpenSeries = { onOpenSeries(series.seriesId, novel.id) },
                translation = translation,
                translationConfig = translationConfig,
                favorites = favorites,
                officialSeriesTitle = novel.officialTranslation?.seriesTitle,
            )
        }

        LinkedWorksSection(
            descriptionHtml = novel.description,
            currentKind = "novel",
            currentId = novel.id,
            series = novel.series,
            api = api,
            onOpen = { work -> onOpenLinked(work.kind, work.id) },
            onOpenAuthor = onOpenAuthor,
        )

        // Tags: no group card, matching the artwork detail page.
        val tagChips = remember(novel.xRestrict, novel.aiType, novel.tags, blockedTags, tagTranslations) {
            moe.huiguang.pixiv.design.components.buildWorkTagChips(
                xRestrict = novel.xRestrict,
                aiType = novel.aiType,
                tags = novel.tags,
                blockedTags = blockedTags,
                tagTranslations = tagTranslations,
            )
        }
        if (tagChips.isNotEmpty()) {
            var tagDisplayMode by androidx.compose.runtime.saveable.rememberSaveable(novel.id) {
                mutableStateOf(WorkTagDisplayMode.BILINGUAL)
            }
            val tagTranslationEnabled = translation != null && translationConfig?.forScope(TranslationScope.TAG)?.isEnabled == true
            val hasAnyTranslation = tagTranslationEnabled && tagChips.any { !it.translatedLabel.isNullOrBlank() }
            val effectiveTagDisplayMode = if (tagTranslationEnabled) tagDisplayMode else WorkTagDisplayMode.BILINGUAL
            Spacer(Modifier.height(18.dp))
            WorkTagsHeader(
                displayMode = effectiveTagDisplayMode,
                onDisplayModeChange = { tagDisplayMode = it },
                hasAnyTranslation = hasAnyTranslation,
                showTranslateButton = tagTranslationEnabled,
                translateLabel = stringResource(
                    when {
                        translatingTags -> R.string.tag_translating
                        hasExtraTagTranslations -> R.string.tag_translate_done
                        else -> R.string.tag_translate_all
                    },
                ),
                translating = translatingTags,
                onTranslateTags = onTranslateTags,
                horizontalPadding = 24.dp,
            )
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                tagChips.forEach { chip ->
                    androidx.compose.runtime.key(chip.label, chip.searchTag) {
                        val tintPair = chip.badgeKind?.let {
                            moe.huiguang.pixiv.design.components.contentTagColors(it, CouiTheme.isDark)
                        }
                        val chipAnchor = rememberControlAnchor(chip.label to chip.searchTag, 20.dp)
                        val primaryLabel = when (effectiveTagDisplayMode) {
                            WorkTagDisplayMode.TRANSLATED -> chip.translatedLabel ?: chip.label
                            else -> chip.label
                        }
                        val secondaryLabel = when (effectiveTagDisplayMode) {
                            WorkTagDisplayMode.BILINGUAL -> chip.translatedLabel
                            else -> null
                        }
                        TagButton(
                            modifier = Modifier
                                .artworkSource(chipAnchor)
                                .captureBeforePress(chipAnchor),
                            text = primaryLabel,
                            secondaryText = secondaryLabel,
                            onClick = { chipAnchor.withMotion { onSearchTag(chip.searchTag) } },
                            onLongClick = { onToggleBlockTag(chip.searchTag) },
                            backdrop = backdrop,
                            colored = tintPair?.first,
                            textColor = tintPair?.second,
                        )
                    }
                }
            }
        }
        val commentPreview = rememberCommentPreview(
            api,
            novel.id,
            novel = true,
            account = commentAccount,
            commentsDisabled = novel.commentsDisabled,
            knownTotal = novel.commentCount,
        )
        CommentsEntry(
            preview = commentPreview,
            onOpenComments = { id, focus ->
                val disabled = novel.commentsDisabled || commentPreview.disabled
                onOpenComments(if (disabled) null else id, !disabled && focus, novel.userId, disabled)
            },
            modifier = Modifier.padding(horizontal = 20.dp).padding(top = 18.dp),
            workId = novel.id,
            translation = translation,
            translationConfig = translationConfig,
        )
        }
    }
}

@Composable
private fun NovelAuthorRow(
    novel: NovelDetail,
    avatar: String?,
    colors: CouiPageColors,
    isFollowed: Boolean,
    isFollowedPrivate: Boolean,
    backdrop: CouiBackdrop,
    dark: Boolean,
    onToggleFollow: () -> Unit,
    onFollowLongClick: () -> Unit,
    onClick: () -> Unit,
) {
    val anchor = rememberArtworkAnchor(novel.userId to avatar, 21.dp, enabled = !avatar.isNullOrBlank())
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .clip(CouiCapsuleShape)
                .softClickable { anchor.withMotion(onClick) }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!avatar.isNullOrBlank()) {
                AsyncImage(
                    model = avatar,
                    onLoading = { anchor?.ready = false },
                    onSuccess = { anchor?.ready = true },
                    onError = { anchor?.ready = false },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(42.dp)
                        .artworkSource(anchor)
                        .clip(CircleShape)
                        .background(colors.card),
                )
            } else {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(colors.accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = novel.userName.take(1).ifEmpty { "?" },
                        style = TextStyle(color = colors.accent, fontSize = 18.sp),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = novel.userName.ifBlank { stringResource(R.string.unknown_author) },
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "UID ${novel.userId}",
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (novel.userId.isNotEmpty()) {
            Spacer(Modifier.width(10.dp))
            FollowChip(
                isFollowed = isFollowed,
                isPrivate = isFollowedPrivate,
                onClick = onToggleFollow,
                onLongClick = onFollowLongClick,
                backdrop = backdrop,
                dark = dark,
            )
        }
    }
}
