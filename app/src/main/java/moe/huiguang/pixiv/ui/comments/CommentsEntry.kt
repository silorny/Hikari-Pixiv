/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.comments

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import coil3.compose.AsyncImage
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import java.text.NumberFormat
import kotlinx.coroutines.CancellationException
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.PixivComment
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.PixivException
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.controlSource
import moe.huiguang.pixiv.design.components.rememberControlAnchor
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.withMotion
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.shape.CachedCouiShape
import moe.huiguang.pixiv.ui.common.rememberInlineTranslation
import moe.huiguang.pixiv.ui.common.translationOriginStatusText

private val EntryActionShape = CachedCouiShape(12.dp, 3f)
private val PreviewStampShape = CachedCouiShape(10.dp, 3f)

/** Owned by the detail page, so scrolling the lazy card out of view does not refetch it. */
internal class CommentPreview(
    signedIn: Boolean,
    initialDisabled: Boolean = false,
    initialEmojiMap: Map<String, String> = emptyMap(),
) {
    var request by mutableIntStateOf(0)
    var refreshOnReturn = false
    var returnedFromComments = false
    var first by mutableStateOf<PixivComment?>(null)
    var total by mutableStateOf<Int?>(null)
    var disabled by mutableStateOf(initialDisabled)
    var hint by mutableStateOf<Int?>(
        when {
            initialDisabled -> R.string.preview_comments_disabled
            signedIn -> R.string.search_loading
            else -> R.string.comments_login
        },
    )
    var emojiMap by mutableStateOf(initialEmojiMap)
}

@Composable
internal fun rememberCommentPreview(
    api: PixivApi,
    workId: String,
    novel: Boolean,
    account: String?,
    commentsDisabled: Boolean = false,
    knownTotal: Int? = null,
): CommentPreview {
    val preview = remember(api, workId, novel, account) {
        CommentPreview(
            signedIn = account != null,
            initialDisabled = commentsDisabled,
            initialEmojiMap = api.peekCachedCommentEmojis()?.asSlugMap().orEmpty(),
        )
    }
    if (commentsDisabled && !preview.disabled) {
        preview.disabled = true
        if (preview.first == null && (preview.hint == R.string.preview_empty || preview.hint == R.string.comments_login)) {
            preview.hint = R.string.preview_comments_disabled
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (preview.refreshOnReturn) {
            preview.refreshOnReturn = false
            preview.returnedFromComments = true
            preview.request++
        }
    }
    LaunchedEffect(preview, preview.request) {
        if (account == null || preview.request == 0) return@LaunchedEffect
        try {
            val page = api.comments(workId, novel)
            val isDisabled = commentsDisabled || page.commentsDisabled
            preview.disabled = isDisabled
            preview.first = page.comments.firstOrNull()
            val minImplied = page.comments.size + page.comments.count { it.hasReplies }
            val pageTotal = page.total
            val suspectTotal = pageTotal == null || (page.nextCursor == null && pageTotal < minImplied)
            val returned = preview.returnedFromComments
            preview.returnedFromComments = false
            val resolvedTotal = when {
                !suspectTotal -> pageTotal
                !returned && knownTotal != null && knownTotal >= minImplied -> knownTotal
                else -> {
                    val fetchedTotal = try {
                        api.commentTotalCount(workId, novel)
                    } catch (c: CancellationException) {
                        throw c
                    } catch (_: Exception) {
                        null
                    }?.takeIf { it >= minImplied }
                    fetchedTotal ?: pageTotal?.let { maxOf(it, minImplied) } ?: knownTotal?.takeIf { it >= minImplied }
                }
            }
            preview.total = resolvedTotal?.takeIf { it > 0 || preview.first == null }
            preview.hint = when {
                preview.first != null -> null
                isDisabled -> R.string.preview_comments_disabled
                page.nextCursor != null || (page.total ?: 0) > 0 -> R.string.preview_unavailable
                else -> R.string.preview_empty
            }
            if (preview.emojiMap.isEmpty()) {
                val loaded = runCatching { api.commentEmojis() }.getOrDefault(emptyList())
                if (loaded.isNotEmpty()) preview.emojiMap = loaded.asSlugMap()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            preview.first = null
            preview.total = null
            preview.hint = when {
                preview.disabled -> R.string.preview_comments_disabled
                (e as? PixivException)?.code == 401 -> R.string.comments_login
                else -> R.string.preview_unavailable
            }
        }
    }
    return preview
}

@Composable
internal fun CommentsEntry(
    preview: CommentPreview,
    onOpenComments: (replyId: String?, focus: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    workId: String = "",
    translation: TranslationService? = null,
    translationConfig: TranslationConfig? = null,
) {
    LaunchedEffect(preview) { if (preview.request == 0) preview.request++ }
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val first = preview.first
    val total = preview.total
    val disabled = preview.disabled
    val empty = !disabled && preview.hint == R.string.preview_empty
    val formattedCount = remember(total) { total?.let { NumberFormat.getIntegerInstance().format(it) } }
    val buttonAnchor = rememberControlAnchor("comments-entry-$workId", 12.dp)
    val rowAnchor = rememberControlAnchor("comments-preview-$workId", 12.dp)
    fun open(replyId: String?, focus: Boolean) {
        preview.refreshOnReturn = true
        onOpenComments(replyId, focus)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(CouiPageDefaults.shape)
            .background(colors.card)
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
            if (first != null && formattedCount != null) {
                Text(
                    text = "($formattedCount)",
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
            }
        }
        if (first != null) {
            PreviewRow(
                comment = first,
                emojiMap = preview.emojiMap,
                translation = translation,
                translationConfig = translationConfig,
                modifier = Modifier.controlSource(rowAnchor, colors.card),
                onClick = {
                    rowAnchor.withMotion { open(null, false) }
                },
            )
            if (disabled) {
                Text(
                    text = stringResource(R.string.preview_comments_disabled),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
            }
        } else {
            val hintRes = if (disabled) R.string.preview_comments_disabled else preview.hint
            hintRes?.let {
                Text(text = stringResource(it), kind = CouiTextKind.ItemSummary, color = colors.summary)
            }
        }
        if (!(disabled && first == null)) {
            val actionBg = if (dark) colors.title.copy(alpha = 0.09f) else colors.background
            val actionSourceBg = if (dark) androidx.compose.ui.graphics.Color(0xFF28282A) else colors.background
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 36.dp)
                    .controlSource(buttonAnchor, actionSourceBg)
                    .clip(EntryActionShape)
                    .background(actionBg)
                    .softClickable(dark = dark, role = Role.Button) {
                        buttonAnchor.withMotion { open(null, empty && !disabled) }
                    }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = if (empty) CouiIcons.Outlined.Pen else LucideThin.MessageCircle,
                    contentDescription = null,
                    tint = colors.summary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = when {
                        empty -> stringResource(R.string.preview_write)
                        first == null || total == null -> stringResource(R.string.preview_view)
                        else -> pluralStringResource(R.plurals.preview_view_count, total, total)
                    },
                    kind = CouiTextKind.ItemSummary,
                    color = if (empty) colors.summary else colors.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(4.dp))
                NextChevron()
            }
        }
    }
}

@Composable
private fun PreviewRow(
    comment: PixivComment,
    emojiMap: Map<String, String>,
    translation: TranslationService? = null,
    translationConfig: TranslationConfig? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val translator = rememberInlineTranslation(
        sourceText = comment.text,
        service = translation,
        config = translationConfig,
        ignoredTokens = emojiMap.keys,
        translationScope = TranslationScope.COMMENT,
        officialTranslation = comment.officialTranslation,
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(EntryActionShape)
            .softClickable(dark = dark, onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(
            model = comment.user.avatarUrl.ifBlank { null },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(colors.background),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = comment.user.name.ifBlank { stringResource(R.string.unknown_author) },
                    modifier = Modifier.weight(1f, fill = false),
                    kind = CouiTextKind.Search,
                    color = colors.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (comment.date.isNotBlank()) {
                    Text(
                        text = commentDate(comment.date),
                        kind = CouiTextKind.GroupFooter,
                        color = colors.summary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (comment.text.isNotBlank()) {
                val showTranslated = translator.showingTranslated && !translator.translatedText.isNullOrBlank()
                val displayText = if (showTranslated) translator.translatedText.orEmpty() else comment.text
                CommentBodyText(
                    text = displayText,
                    emojiMap = emojiMap,
                    color = colors.title.copy(alpha = 0.86f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (showTranslated) {
                    Text(
                        text = translationOriginStatusText(
                            origin = translator.origin,
                            targetCode = translator.resolvedTargetCode,
                        ),
                        kind = CouiTextKind.GroupFooter,
                        color = colors.summary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (comment.stampUrl.isNotBlank()) {
                RetryableImage(
                    url = comment.stampUrl,
                    contentDescription = stringResource(R.string.comments_stamp),
                    contentScale = ContentScale.Fit,
                    maxDecodeSizePx = COMMENT_STAMP_DECODE_PX,
                    cacheKey = commentStampCacheKey(comment.stampUrl),
                    modifier = Modifier.size(68.dp).clip(PreviewStampShape),
                )
            } else if (comment.stampId != null) {
                Text(text = stringResource(R.string.comments_stamp), kind = CouiTextKind.ItemSummary, color = colors.summary)
            }
        }
    }
}
