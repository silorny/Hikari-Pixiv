/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.comments

import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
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
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.TopAppBar
import com.itos.coui.topappbar.TopAppBarButton
import java.text.NumberFormat
import kotlinx.coroutines.flow.map
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.design.components.PrimaryButton
import moe.huiguang.pixiv.design.components.RetryErrorState
import moe.huiguang.pixiv.design.components.SecondaryButton
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.icons.LucideThin

@Composable
internal fun CommentsScreen(
    workId: String,
    novel: Boolean,
    initialReplyId: String?,
    initialCompose: Boolean,
    api: PixivApi,
    settings: SettingsStore,
    onBack: () -> Unit,
    onLogin: () -> Unit,
    onOpenAuthor: (String) -> Unit,
    authorId: String? = null,
    initialCommentsDisabled: Boolean = false,
    initialTotalComments: Int? = null,
    sessionKey: String = "comments-$novel-$workId",
    translation: TranslationService? = null,
) {
    val settingsState by settings.state.collectAsState()
    val vm: CommentsViewModel = viewModel(key = sessionKey) {
        CommentsViewModel(
            initialReplyId = initialReplyId,
            initialCompose = initialCompose,
            initialCommentsDisabled = initialCommentsDisabled,
            initialTotalComments = initialTotalComments,
            accounts = settings.state.map { it.session?.takeIf { session -> session.isOAuth }?.userId },
            fetch = { cursor, parent -> api.comments(workId, novel, cursor, parent) },
            fetchStamps = api::commentStamps,
            fetchEmojis = api::commentEmojis,
            fetchTotalCount = { api.commentTotalCount(workId, novel) },
            initialEmojis = api.peekCachedCommentEmojis(),
            initialStamps = api.peekCachedCommentStamps(),
            post = { text, parent, account, stampId ->
                api.addComment(workId, text, novel, parent, expectedUserId = account, stampId = stampId)
            },
            delete = { id, account -> api.deleteComment(workId, id, novel, expectedUserId = account) },
        )
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.resumeAfterLogin() }
    CommentsView(
        vm = vm,
        onBack = onBack,
        onLogin = onLogin,
        onOpenAuthor = onOpenAuthor,
        authorId = authorId,
        translation = translation,
        translationConfig = settingsState.translationConfig,
    )
}

@Composable
internal fun CommentsView(
    vm: CommentsViewModel,
    onBack: () -> Unit,
    onLogin: () -> Unit,
    onOpenAuthor: (String) -> Unit,
    authorId: String? = null,
    translation: TranslationService? = null,
    translationConfig: TranslationConfig? = null,
) {
    val state by vm.uiState.collectAsState()
    val colors = CouiPageDefaults.themeColors()
    key(state.account) {
        val list = rememberLazyListState()
        val context = LocalContext.current
        val resources = LocalResources.current
        val focus = LocalFocusManager.current
        val bodyBackdrop = rememberCouiBackdrop()
        val imeInsets = rememberCouiImeInsets()
        LaunchedEffect(state.notice) {
            val notice = state.notice ?: return@LaunchedEffect
            if (notice.label == R.string.comments_sent) focus.clearFocus()
            val message = notice.seconds?.let { resources.getString(notice.label, it) } ?: resources.getString(notice.label)
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            vm.dismissNotice()
        }
        Scaffold(
            modifier = Modifier.fillMaxSize().background(colors.background),
            containerColor = colors.background,
            bottomBar = {
                if (state.account != null && !state.loginRequired && !state.commentsDisabled) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        state.progress?.let { CommentHint(it) }
                        CommentComposer(
                            comments = state,
                            backdrop = bodyBackdrop,
                            imeInsets = imeInsets,
                            onLoadEmojis = vm::loadEmojis,
                            onLoadStamps = vm::loadStamps,
                            onSelectStamp = vm::selectStamp,
                            onFocusHandled = vm::focusHandled,
                            onCancelReply = vm::cancelReply,
                            onSubmit = vm::submit,
                        )
                    }
                }
            },
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        TopAppBarButton(onClick = touchAction(action = onBack)) {
                            Icon(imageVector = CouiIcons.Filled.Back, contentDescription = stringResource(R.string.action_back))
                        }
                    },
                    title = {
                        val displayTotal = state.displayTotal
                        val formattedTotal = remember(displayTotal) {
                            displayTotal?.let { NumberFormat.getIntegerInstance().format(it) }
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
                        if (state.account != null) {
                            val refreshing = state.main.loading && state.main.refreshing
                            val rotation = if (refreshing) {
                                rememberInfiniteTransition(label = "CommentsRefresh").animateFloat(
                                    initialValue = 0f,
                                    targetValue = -360f,
                                    animationSpec = infiniteRepeatable(
                                        animation = tween(750, easing = LinearEasing),
                                        repeatMode = RepeatMode.Restart,
                                    ),
                                    label = "CommentsRefreshAngle",
                                ).value
                            } else {
                                0f
                            }
                            TopAppBarButton(
                                enabled = !state.main.loading && !state.busy,
                                onClick = touchAction {
                                    list.requestScrollToItem(0)
                                    vm.refresh()
                                },
                            ) {
                                Icon(
                                    imageVector = LucideThin.RotateCcw,
                                    contentDescription = stringResource(R.string.comments_refresh),
                                    modifier = Modifier.graphicsLayer { rotationZ = rotation },
                                )
                            }
                        }
                    },
                )
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().couiBackdrop(bodyBackdrop).background(colors.background)) {
                CenteredReadableBox {
                    val ld = androidx.compose.ui.platform.LocalLayoutDirection.current
                    LazyColumn(
                        state = list,
                        modifier = Modifier.fillMaxSize().consumeWindowInsets(padding),
                    contentPadding = PaddingValues(
                        start = padding.calculateStartPadding(ld),
                        top = padding.calculateTopPadding() + 10.dp,
                        end = padding.calculateEndPadding(ld),
                        bottom = padding.calculateBottomPadding() + 12.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    overscrollEffect = rememberCouiOverscrollEffect(),
                ) {
                    if (state.loginRequired || state.main.items.isEmpty()) {
                        item(key = "status") {
                            Column(
                                modifier = Modifier.fillParentMaxSize().padding(horizontal = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                            ) {
                                when {
                                    state.loginRequired -> {
                                        CommentHint(R.string.comments_login)
                                        PrimaryButton(text = stringResource(R.string.login_submit), onClick = onLogin)
                                    }
                                    state.main.error != null -> RetryErrorState(
                                        error = state.main.error, onRetry = { vm.retry(null) }, fillScreen = false,
                                    )
                                    state.main.loading || state.account == null -> CommentHint(R.string.search_loading)
                                    state.commentsDisabled -> CommentHint(R.string.comments_disabled)
                                    else -> {
                                        CommentHint(R.string.comments_empty)
                                        if (state.main.next != null) MoreComments { vm.more() }
                                    }
                                }
                            }
                        }
                    } else {
                        if (state.commentsDisabled) {
                            item(key = "disabled-banner") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CommentHint(R.string.comments_disabled)
                                }
                            }
                        }
                        if (state.main.refreshing) {
                            item("refresh") { PageFooter(state.main, vm) }
                        }
                        items(state.main.items, key = { "root:${it.id}" }, contentType = { "thread" }) { root ->
                            val replies = state.replies[root.id]
                            CommentThread(
                                root = root,
                                replies = replies,
                                expanded = root.id in state.expanded,
                                authorId = authorId,
                                emojiMap = state.emojiMap,
                                onOpenAuthor = onOpenAuthor,
                                canReply = !state.commentsDisabled,
                                onReply = { vm.reply(root.id, it.id) },
                                canDelete = state::owns,
                                onDelete = { vm.requestDelete(root.id, it.id) },
                                onExpand = { vm.toggleReplies(root.id) },
                                onMore = { vm.more(root.id) },
                                onRetry = { vm.retry(root.id) },
                                translation = translation,
                                translationConfig = translationConfig,
                                modifier = Modifier.animateItem(),
                            )
                        }
                        if (!state.main.refreshing) {
                            item("footer") { PageFooter(state.main, vm) }
                        }
                    }
                }
            }
            }
        }
        CommentDialogs(state.confirmation, vm::confirm, vm::dismissConfirmation)
    }
}

@Composable
private fun CommentDialogs(pending: CommentConfirmation?, confirm: () -> Unit, dismiss: () -> Unit) {
    val dark = CouiTheme.isDark
    val backdrop = rememberCouiWindowBackdrop()
    val material = if (backdrop != null) CouiDialogDefaults.material(dark) else null
    val cancel = CouiDialogAction(text = stringResource(R.string.action_cancel), onClick = touchAction(action = dismiss))
    Dialog(
        visible = pending is CommentConfirmation.Delete,
        onDismissRequest = dismiss,
        title = stringResource(R.string.comments_confirm_delete),
        message = stringResource(R.string.comments_delete_message),
        placement = rememberAdaptiveDialogPlacement(),
        material = material,
        backdrop = backdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.comments_delete),
            onClick = touchAction(HapticFeedbackType.Confirm, confirm),
            style = CouiDialogActionStyle.Primary,
            colors = CouiDialogDefaults.primaryActionColors(CouiDialogDefaults.colors(dark).destructive),
        ),
        dismissAction = cancel,
    )
    Dialog(
        visible = pending is CommentConfirmation.Resend,
        onDismissRequest = dismiss,
        title = stringResource(R.string.comments_check_send),
        message = stringResource(R.string.comments_send_uncertain),
        placement = rememberAdaptiveDialogPlacement(),
        material = material,
        backdrop = backdrop,
        confirmAction = CouiDialogAction(text = stringResource(R.string.comments_resend), onClick = touchAction(HapticFeedbackType.Confirm, confirm)),
        dismissAction = cancel,
    )
}

@Composable
private fun PageFooter(list: CommentList, vm: CommentsViewModel) {
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when {
            list.loading -> CommentHint(R.string.search_loading)
            list.error != null -> RetryErrorState(error = list.error, onRetry = { vm.retry(null) }, fillScreen = false)
            list.next != null -> {
                if (list.autoLoad) LaunchedEffect(list.next) { vm.more() }
                MoreComments { vm.more() }
            }
            else -> CommentHint(R.string.search_end)
        }
    }
}

@Composable
private fun CommentHint(id: Int) {
    Text(text = stringResource(id), color = CouiPageDefaults.themeColors().summary, kind = CouiTextKind.ItemValue)
}

@Composable
private fun MoreComments(onClick: () -> Unit) {
    SecondaryButton(text = stringResource(R.string.comments_more), onClick = onClick)
}
