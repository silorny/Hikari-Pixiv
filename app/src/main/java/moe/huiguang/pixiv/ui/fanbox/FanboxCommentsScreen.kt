/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.fanbox

import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Scaffold
import com.itos.coui.layout.rememberCouiImeInsets
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.TopAppBar
import com.itos.coui.topappbar.TopAppBarButton
import java.text.NumberFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.FanboxComment
import moe.huiguang.pixiv.data.net.FanboxApi
import moe.huiguang.pixiv.data.net.FanboxHttpException
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.design.components.ArcLoadingSpinner
import moe.huiguang.pixiv.design.components.PrimaryButton
import moe.huiguang.pixiv.design.components.RetryErrorState
import moe.huiguang.pixiv.design.components.SecondaryButton
import moe.huiguang.pixiv.design.components.formatUiError
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.ui.author.AuthorAvatar
import moe.huiguang.pixiv.ui.comments.PlainCommentComposer
import moe.huiguang.pixiv.ui.common.TranslatedStatusNote
import moe.huiguang.pixiv.ui.common.TranslationPillButton
import moe.huiguang.pixiv.ui.common.rememberInlineTranslation

private const val FANBOX_COMMENT_MAX_LENGTH = 1000

private data class FanboxReplyTarget(
    val parentCommentId: String,
    val rootCommentId: String,
    val userName: String,
)

/**
 * Paginated FANBOX post comment screen reusing Pixiv's COUI Scaffold, TopAppBar,
 * and plain-text [PlainCommentComposer] (no Pixiv stamps).
 */
@Composable
fun FanboxCommentsScreen(
    postId: String,
    creatorId: String,
    api: FanboxApi,
    settings: SettingsStore,
    onBack: () -> Unit,
    translation: TranslationService? = null,
    pixivApi: PixivApi? = null,
) {
    val settingsState by settings.state.collectAsState()
    val hasSession = settingsState.hasFanboxSession
    val translationConfig = settingsState.translationConfig
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val bodyBackdrop = rememberCouiBackdrop()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val imeInsets = rememberCouiImeInsets()
    val listState = rememberLazyListState()
    val overscroll = rememberCouiOverscrollEffect()
    val draftState = rememberTextFieldState()
    val context = LocalContext.current
    val resources = LocalResources.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    var items by remember(postId) { mutableStateOf<List<FanboxComment>>(emptyList()) }
    var nextUrl by remember(postId) { mutableStateOf<String?>(null) }
    var loading by remember(postId) { mutableStateOf(true) }
    var loadingMore by remember(postId) { mutableStateOf(false) }
    var error by remember(postId) { mutableStateOf<String?>(null) }
    var viewMode by remember(postId) { mutableStateOf("") }
    var reloadKey by remember(postId) { mutableIntStateOf(0) }

    var replyTarget by remember(postId) { mutableStateOf<FanboxReplyTarget?>(null) }
    var focusRequestKey by remember(postId) { mutableIntStateOf(0) }
    var submitting by remember(postId) { mutableStateOf(false) }
    var deleting by remember(postId) { mutableStateOf(false) }
    var pendingDelete by remember(postId) { mutableStateOf<FanboxComment?>(null) }
    var likingIds by remember(postId) { mutableStateOf<Set<String>>(emptySet()) }
    var webSheetVisible by remember { mutableStateOf(false) }
    var manualDialogVisible by remember { mutableStateOf(false) }

    val browserUrl = remember(creatorId, postId) {
        if (creatorId.isNotBlank()) FanboxApi.postWebUrl(creatorId, postId)
        else "https://www.fanbox.cc/posts/$postId"
    }
    val loginRequired = viewMode.equals("LOGIN_REQUIRED", ignoreCase = true)
    val totalComments = remember(items) {
        items.sumOf { 1 + it.replies.size }
    }

    LaunchedEffect(postId, reloadKey) {
        loading = true
        error = null
        try {
            val page = api.postComments(postId, limit = 20)
            items = page.items
            nextUrl = page.nextUrl
            viewMode = page.viewMode
        } catch (c: CancellationException) {
            throw c
        } catch (err: Throwable) {
            error = formatUiError(err, resources, R.string.fanbox_error_load_failed)
        } finally {
            loading = false
        }
    }

    fun loadMore() {
        val url = nextUrl ?: return
        if (loadingMore || loading) return
        loadingMore = true
        scope.launch {
            try {
                val page = api.postComments(postId, nextUrl = url)
                val existing = items.mapTo(HashSet()) { it.id }
                items = items + page.items.filter { it.id !in existing }
                nextUrl = page.nextUrl
            } catch (c: CancellationException) {
                throw c
            } catch (_: Throwable) {
                // Keep existing list on pagination error.
            } finally {
                loadingMore = false
            }
        }
    }

    fun updateCommentLike(targetId: String, liked: Boolean, delta: Int) {
        items = items.map { root ->
            val updatedRoot = if (root.id == targetId) {
                root.copy(isLiked = liked, likeCount = (root.likeCount + delta).coerceAtLeast(0))
            } else {
                root
            }
            if (updatedRoot.replies.any { it.id == targetId }) {
                updatedRoot.copy(
                    replies = updatedRoot.replies.map { reply ->
                        if (reply.id == targetId) {
                            reply.copy(isLiked = liked, likeCount = (reply.likeCount + delta).coerceAtLeast(0))
                        } else {
                            reply
                        }
                    },
                )
            } else {
                updatedRoot
            }
        }
    }

    fun removeCommentLocally(targetId: String) {
        items = items.mapNotNull { root ->
            if (root.id == targetId) {
                null
            } else if (root.replies.any { it.id == targetId }) {
                root.copy(replies = root.replies.filterNot { it.id == targetId })
            } else {
                root
            }
        }
    }

    fun submitComment() {
        if (!hasSession) {
            webSheetVisible = true
            return
        }
        if (submitting || deleting) return
        val text = draftState.text.toString().trim()
        val length = Character.codePointCount(text, 0, text.length)
        if (length !in 1..FANBOX_COMMENT_MAX_LENGTH) return
        val target = replyTarget
        submitting = true
        scope.launch {
            try {
                api.addComment(
                    postId = postId,
                    body = text,
                    parentCommentId = target?.parentCommentId ?: "0",
                    rootCommentId = target?.rootCommentId ?: "0",
                )
                draftState.edit { replace(0, this.length, "") }
                replyTarget = null
                focusManager.clearFocus()
                keyboard?.hide()
                Toast.makeText(context, resources.getString(R.string.comments_sent), Toast.LENGTH_SHORT).show()
                runCatching { api.postComments(postId, limit = 20) }
                    .onFailure { if (it is CancellationException) throw it }
                    .onSuccess { page ->
                        items = page.items
                        nextUrl = page.nextUrl
                        viewMode = page.viewMode
                    }
            } catch (c: CancellationException) {
                throw c
            } catch (err: FanboxHttpException) {
                val msg = if (err.httpCode == 403) {
                    resources.getString(R.string.fanbox_action_pop_required)
                } else {
                    formatUiError(err, resources, R.string.comments_failed)
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            } catch (err: Throwable) {
                Toast.makeText(
                    context,
                    formatUiError(err, resources, R.string.comments_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            } finally {
                submitting = false
            }
        }
    }

    fun confirmDeleteComment(target: FanboxComment) {
        pendingDelete = null
        if (!hasSession) {
            webSheetVisible = true
            return
        }
        if (deleting) return
        deleting = true
        scope.launch {
            try {
                api.deleteComment(target.id)
                removeCommentLocally(target.id)
                if (replyTarget?.parentCommentId == target.id || replyTarget?.rootCommentId == target.id) {
                    replyTarget = null
                }
                Toast.makeText(context, resources.getString(R.string.comments_deleted), Toast.LENGTH_SHORT).show()
            } catch (c: CancellationException) {
                throw c
            } catch (err: FanboxHttpException) {
                val msg = if (err.httpCode == 403) {
                    resources.getString(R.string.fanbox_action_pop_required)
                } else {
                    formatUiError(err, resources, R.string.comments_failed)
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            } catch (err: Throwable) {
                Toast.makeText(
                    context,
                    formatUiError(err, resources, R.string.comments_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            } finally {
                deleting = false
            }
        }
    }

    fun likeComment(comment: FanboxComment) {
        if (!hasSession) {
            webSheetVisible = true
            return
        }
        if (comment.isLiked) {
            Toast.makeText(context, resources.getString(R.string.fanbox_like_already_liked), Toast.LENGTH_SHORT).show()
            return
        }
        if (comment.id in likingIds) return
        likingIds = likingIds + comment.id
        updateCommentLike(comment.id, liked = true, delta = 1)
        scope.launch {
            try {
                api.likeComment(comment.id)
            } catch (c: CancellationException) {
                throw c
            } catch (err: FanboxHttpException) {
                updateCommentLike(comment.id, liked = false, delta = -1)
                val msg = if (err.httpCode == 403) {
                    resources.getString(R.string.fanbox_action_pop_required)
                } else {
                    formatUiError(err, resources, R.string.comments_failed)
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            } catch (err: Throwable) {
                updateCommentLike(comment.id, liked = false, delta = -1)
                Toast.makeText(
                    context,
                    formatUiError(err, resources, R.string.comments_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            } finally {
                likingIds = likingIds - comment.id
            }
        }
    }

    fun startReply(comment: FanboxComment, rootId: String) {
        if (!hasSession) {
            webSheetVisible = true
            return
        }
        replyTarget = FanboxReplyTarget(
            parentCommentId = comment.id,
            rootCommentId = rootId,
            userName = comment.userName.ifBlank { comment.userId },
        )
        focusRequestKey++
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            nextUrl != null && !loadingMore && !loading && lastVisible >= (items.size - 3).coerceAtLeast(0)
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) loadMore()
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    TopAppBarButton(onClick = touchAction(action = onBack)) {
                        Icon(
                            imageVector = CouiIcons.Filled.Back,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                title = {
                    val formattedTotal = remember(totalComments) {
                        if (totalComments > 0) NumberFormat.getIntegerInstance().format(totalComments) else null
                    }
                    Text(
                        text = if (formattedTotal != null) {
                            stringResource(R.string.comments_all_title_count, formattedTotal)
                        } else {
                            stringResource(R.string.comments_all_title)
                        },
                        kind = CouiTextKind.TopBar,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                actions = {
                    val refreshing = loading && items.isNotEmpty()
                    val rotation = if (refreshing) {
                        rememberInfiniteTransition(label = "FanboxCommentsRefresh").animateFloat(
                            initialValue = 0f,
                            targetValue = -360f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(750, easing = LinearEasing),
                                repeatMode = RepeatMode.Restart,
                            ),
                            label = "FanboxCommentsRefreshAngle",
                        ).value
                    } else {
                        0f
                    }
                    TopAppBarButton(
                        enabled = !loading && !submitting && !deleting,
                        onClick = touchAction {
                            listState.requestScrollToItem(0)
                            reloadKey++
                        },
                    ) {
                        Icon(
                            imageVector = LucideThin.RotateCcw,
                            contentDescription = stringResource(R.string.comments_refresh),
                            modifier = Modifier.graphicsLayer { rotationZ = rotation },
                        )
                    }
                    TopAppBarButton(
                        onClick = touchAction {
                            openSafeBrowserUrl(context, browserUrl, requireHttps = true)
                        },
                    ) {
                        Icon(
                            imageVector = LucideThin.ExternalLink,
                            contentDescription = stringResource(R.string.fanbox_comments_write_in_browser),
                        )
                    }
                },
            )
        },
        bottomBar = {
            if (error == null) {
                if (hasSession && !loginRequired) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val statusRes = when {
                            submitting -> R.string.comments_sending
                            deleting -> R.string.comments_deleting
                            else -> null
                        }
                        if (statusRes != null) {
                            Text(
                                text = stringResource(statusRes),
                                color = colors.summary,
                                kind = CouiTextKind.ItemValue,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }
                        val replyLabel = replyTarget?.let {
                            stringResource(R.string.comments_reply_to, it.userName)
                        }
                        PlainCommentComposer(
                            state = draftState,
                            backdrop = bodyBackdrop,
                            imeInsets = imeInsets,
                            enabled = !submitting && !deleting,
                            placeholder = replyLabel ?: stringResource(R.string.comments_placeholder),
                            replyLabel = replyLabel,
                            maxLength = FANBOX_COMMENT_MAX_LENGTH,
                            focusRequestKey = focusRequestKey,
                            onCancelReply = { replyTarget = null },
                            onSubmit = ::submitComment,
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.background)
                            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CenteredReadableBox {
                            PrimaryButton(
                                text = stringResource(R.string.fanbox_comments_bind_to_comment),
                                onClick = { webSheetVisible = true },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(bodyBackdrop)
                .background(colors.background),
        ) {
            CenteredReadableBox {
                val ld = LocalLayoutDirection.current
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .consumeWindowInsets(padding),
                    contentPadding = PaddingValues(
                        start = padding.calculateStartPadding(ld) + 16.dp,
                        top = padding.calculateTopPadding() + 10.dp,
                        end = padding.calculateEndPadding(ld) + 16.dp,
                        bottom = padding.calculateBottomPadding() + 14.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    overscrollEffect = overscroll,
                ) {
                    if (loginRequired && items.isNotEmpty()) {
                        item(key = "web_notice") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(FanboxMediaShape)
                                    .background(fanboxGoldContainerColor(dark), FanboxMediaShape)
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = CouiIcons.Outlined.Info,
                                    contentDescription = null,
                                    tint = fanboxGoldTextColor(dark),
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = stringResource(R.string.fanbox_comments_web_hint),
                                    kind = CouiTextKind.ItemSummary,
                                    color = fanboxGoldTextColor(dark),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    when {
                        loading && items.isEmpty() -> {
                            item(key = "loading") {
                                Box(
                                    modifier = Modifier
                                        .fillParentMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    ArcLoadingSpinner(
                                        color = fanboxGoldTextColor(dark),
                                        size = 28.dp,
                                        strokeWidth = 2.4.dp,
                                    )
                                }
                            }
                        }
                        error != null && items.isEmpty() -> {
                            item(key = "error") {
                                Box(
                                    modifier = Modifier
                                        .fillParentMaxSize()
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    RetryErrorState(
                                        error = error,
                                        onRetry = { reloadKey++ },
                                        fillScreen = false,
                                    )
                                }
                            }
                        }
                        items.isEmpty() -> {
                            item(key = "empty") {
                                Column(
                                    modifier = Modifier
                                        .fillParentMaxSize()
                                        .padding(vertical = 48.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                                ) {
                                    Icon(
                                        imageVector = LucideThin.MessageCircle,
                                        contentDescription = null,
                                        tint = colors.summary,
                                        modifier = Modifier.size(36.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.comments_empty),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                    if (!hasSession) {
                                        SecondaryButton(
                                            text = stringResource(R.string.fanbox_comments_write_in_browser),
                                            onClick = {
                                                openSafeBrowserUrl(context, browserUrl, requireHttps = true)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        else -> {
                            val seenKeys = HashSet<String>()
                            itemsIndexed(
                                items = items,
                                key = { index, item ->
                                    val base = item.id.ifBlank { "comment-$index" }
                                    if (seenKeys.add(base)) base else "$base#$index"
                                },
                            ) { _, comment ->
                                FanboxCommentCard(
                                    comment = comment,
                                    translation = translation,
                                    translationConfig = translationConfig,
                                    canMutate = !loginRequired,
                                    onLike = ::likeComment,
                                    onReply = { target -> startReply(target, rootId = comment.id) },
                                    onDelete = { target -> pendingDelete = target },
                                    modifier = Modifier.animateItem(),
                                )
                            }
                            if (loadingMore) {
                                item(key = "loading_more") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        ArcLoadingSpinner(
                                            color = fanboxGoldTextColor(dark),
                                            size = 22.dp,
                                            strokeWidth = 2.dp,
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

    val dialogMaterial = if (windowBackdrop != null) CouiDialogDefaults.material(dark) else null
    Dialog(
        visible = pendingDelete != null,
        onDismissRequest = { pendingDelete = null },
        title = stringResource(R.string.comments_confirm_delete),
        message = stringResource(R.string.comments_delete_message),
        placement = rememberAdaptiveDialogPlacement(),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.comments_delete),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                pendingDelete?.let(::confirmDeleteComment)
            },
            style = CouiDialogActionStyle.Primary,
            colors = CouiDialogDefaults.primaryActionColors(CouiDialogDefaults.colors(dark).destructive),
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { pendingDelete = null },
        ),
    )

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

@Composable
private fun FanboxCommentCard(
    comment: FanboxComment,
    translation: TranslationService?,
    translationConfig: TranslationConfig?,
    canMutate: Boolean,
    onLike: (FanboxComment) -> Unit,
    onReply: (FanboxComment) -> Unit,
    onDelete: (FanboxComment) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val borderColor = if (dark) Color(0x16FFFFFF) else Color(0x0E000000)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(FanboxCardShape)
            .background(colors.card, FanboxCardShape)
            .border(0.5.dp, borderColor, FanboxCardShape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FanboxCommentItemBody(
            comment = comment,
            translation = translation,
            translationConfig = translationConfig,
            avatarSize = 36.dp,
            canMutate = canMutate,
            onLike = { onLike(comment) },
            onReply = { onReply(comment) },
            onDelete = { onDelete(comment) },
        )
        if (comment.replies.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 44.dp)
                    .clip(FanboxMediaShape)
                    .background(if (dark) Color(0x14FFFFFF) else colors.background, FanboxMediaShape)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                comment.replies.forEach { reply ->
                    FanboxCommentItemBody(
                        comment = reply,
                        translation = translation,
                        translationConfig = translationConfig,
                        avatarSize = 28.dp,
                        canMutate = canMutate,
                        onLike = { onLike(reply) },
                        onReply = { onReply(reply) },
                        onDelete = { onDelete(reply) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FanboxCommentItemBody(
    comment: FanboxComment,
    translation: TranslationService?,
    translationConfig: TranslationConfig?,
    avatarSize: Dp,
    canMutate: Boolean,
    onLike: () -> Unit,
    onReply: () -> Unit,
    onDelete: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val translator = rememberInlineTranslation(
        sourceText = comment.body,
        service = translation,
        config = translationConfig,
        translationScope = TranslationScope.COMMENT,
    )
    val displayBody = if (translator.showingTranslated && !translator.translatedText.isNullOrBlank()) {
        translator.translatedText.orEmpty()
    } else {
        comment.body
    }
    val dateLabel = formatFanboxDate(comment.createdAt)
    val pillBg = colors.title.copy(alpha = if (dark) 0.10f else 0.06f)
    val pillText = colors.title.copy(alpha = 0.72f)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        AuthorAvatar(
            avatarUrl = comment.userAvatarUrl,
            size = avatarSize,
            ringWidth = 0.dp,
            ringColor = Color.Transparent,
            placeholderColor = colors.divider,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = comment.userName.ifBlank { comment.userId },
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (dateLabel.isNotBlank()) {
                    Text(
                        text = dateLabel,
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                        maxLines = 1,
                    )
                }
            }
            BasicText(
                text = displayBody,
                style = TextStyle(
                    color = colors.title.copy(alpha = 0.9f),
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .clip(CouiCapsuleShape)
                        .softClickable(dark = dark, enabled = canMutate, role = Role.Button, shape = CouiCapsuleShape, onClick = onLike)
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = if (comment.isLiked) CouiIcons.Filled.Favorite else CouiIcons.Outlined.Favorite,
                        contentDescription = null,
                        tint = if (comment.isLiked) Color(0xFFFF4D6A) else colors.summary,
                        modifier = Modifier.size(14.dp),
                    )
                    if (comment.likeCount > 0) {
                        BasicText(
                            text = comment.likeCount.toString(),
                            style = TextStyle(
                                color = if (comment.isLiked) Color(0xFFFF4D6A) else colors.summary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                    }
                }
                if (canMutate) {
                    Box(
                        modifier = Modifier
                            .clip(CouiCapsuleShape)
                            .background(pillBg, CouiCapsuleShape)
                            .softClickable(dark = dark, role = Role.Button, shape = CouiCapsuleShape, onClick = onReply)
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    ) {
                        BasicText(
                            text = stringResource(R.string.comments_reply),
                            style = TextStyle(
                                color = pillText,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                    }
                    if (comment.isOwn) {
                        Box(
                            modifier = Modifier
                                .clip(CouiCapsuleShape)
                                .softClickable(dark = dark, role = Role.Button, shape = CouiCapsuleShape, onClick = onDelete)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            BasicText(
                                text = stringResource(R.string.comments_delete),
                                style = TextStyle(
                                    color = fanboxRedTextColor(dark),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                if (translator.available) {
                    if (translator.showingTranslated && !translator.translatedText.isNullOrBlank()) {
                        TranslatedStatusNote(
                            controller = translator,
                            summaryColor = colors.summary,
                        )
                    } else {
                        TranslationPillButton(
                            controller = translator,
                            containerColor = pillBg,
                            textColor = pillText,
                        )
                    }
                }
            }
        }
    }
}
