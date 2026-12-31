/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.comments

import android.icu.text.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import java.time.DateTimeException
import java.time.OffsetDateTime
import java.time.Year
import java.time.ZoneId
import java.util.Date
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.PixivComment
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.RetryErrorState
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.artworkSource
import moe.huiguang.pixiv.design.components.rememberArtworkAnchor
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.withMotion
import moe.huiguang.pixiv.design.shape.CachedCouiShape
import moe.huiguang.pixiv.ui.common.InlineTranslationController
import moe.huiguang.pixiv.ui.common.TranslatedStatusNote
import moe.huiguang.pixiv.ui.common.TranslationPillButton
import moe.huiguang.pixiv.ui.common.rememberInlineTranslation

private val ReplyCardShape = CachedCouiShape(14.dp, 3f)
private val RootStampShape = CachedCouiShape(12.dp, 3f)
private val NestedStampShape = CachedCouiShape(10.dp, 3f)
private val ThreadGutterWidth = 22.dp

@Composable
internal fun CommentThread(
    root: PixivComment,
    replies: CommentList?,
    expanded: Boolean,
    authorId: String?,
    emojiMap: Map<String, String>,
    onOpenAuthor: (String) -> Unit,
    onReply: (PixivComment) -> Unit,
    canDelete: (PixivComment) -> Boolean,
    onDelete: (PixivComment) -> Unit,
    onExpand: () -> Unit,
    onMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    canReply: Boolean = true,
    translation: TranslationService? = null,
    translationConfig: TranslationConfig? = null,
) {
    val colors = CouiPageDefaults.themeColors()
    val inset = CouiPageDefaults.rowPadding
    val hasThreadArea = root.hasReplies || (
        replies != null && (
            replies.items.isNotEmpty() || replies.loading || replies.error != null || replies.next != null
        )
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = CouiPageDefaults.horizontalMargin)
            .clip(CouiPageDefaults.shape)
            .background(colors.card)
            .padding(inset),
    ) {
        RootCommentContent(
            comment = root,
            isWorkAuthor = authorId != null && root.user.id == authorId,
            emojiMap = emojiMap,
            onOpenAuthor = onOpenAuthor,
            canReply = canReply,
            onReply = { onReply(root) },
            canDelete = canDelete(root),
            onDelete = { onDelete(root) },
            translation = translation,
            translationConfig = translationConfig,
        )
        if (hasThreadArea) {
            val allReplies = replies?.items.orEmpty()
            val authors = remember(allReplies) {
                allReplies.associate { it.id to it.user.name }
            }
            val showFooter = !expanded || hasExpandedFooter(replies)
            Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                AnimatedVisibility(
                    visible = expanded && allReplies.isNotEmpty(),
                    enter = expandVertically(
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        expandFrom = Alignment.Top,
                    ) + fadeIn(tween(180)),
                    exit = shrinkVertically(
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        shrinkTowards = Alignment.Top,
                    ) + fadeOut(tween(140)),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        allReplies.forEachIndexed { index, reply ->
                            key(reply.id) {
                                val parent = reply.parentCommentId?.takeUnless { it == root.id }
                                val otherAuthor = reply.parentUser?.id?.let { it.isNotEmpty() && it != root.user.id } == true
                                val replyToName = if (parent != null || otherAuthor) {
                                    reply.parentUser?.name?.ifBlank { null } ?: parent?.let(authors::get)
                                } else {
                                    null
                                }
                                val isLast = !showFooter && index == allReplies.lastIndex
                                TreeBranchRow(
                                    isLast = isLast,
                                    branchOffsetY = 28.dp,
                                    bottomPadding = if (isLast) 0.dp else 10.dp,
                                ) {
                                    NestedReplyCard(
                                        reply = reply,
                                        replyTo = replyToName,
                                        isWorkAuthor = authorId != null && reply.user.id == authorId,
                                        emojiMap = emojiMap,
                                        onOpenAuthor = onOpenAuthor,
                                        canReply = canReply,
                                        onReply = { onReply(reply) },
                                        canDelete = canDelete(reply),
                                        onDelete = { onDelete(reply) },
                                        translation = translation,
                                        translationConfig = translationConfig,
                                    )
                                }
                            }
                        }
                    }
                }
                if (showFooter) {
                    TreeBranchRow(isLast = true, branchOffsetY = null, bottomPadding = 0.dp) {
                        ReplyFooter(replies, expanded, onExpand, onMore, onRetry)
                    }
                }
            }
        }
    }
}

@Composable
private fun RootCommentContent(
    comment: PixivComment,
    isWorkAuthor: Boolean,
    emojiMap: Map<String, String>,
    onOpenAuthor: (String) -> Unit,
    canReply: Boolean = true,
    onReply: () -> Unit,
    canDelete: Boolean,
    onDelete: () -> Unit,
    translation: TranslationService? = null,
    translationConfig: TranslationConfig? = null,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val user = comment.user
    val validAuthor = (user.id.toLongOrNull() ?: 0L) > 0
    val avatarAnchor = rememberArtworkAnchor(
        identity = comment.id to user.avatarUrl,
        radius = 20.dp,
        enabled = validAuthor && user.avatarUrl.isNotBlank(),
    )
    val avatarFallback = if (dark) Color(0xFF2C2C2E) else colors.background
    val rootReplyBg = colors.title.copy(alpha = if (dark) 0.10f else 0.06f)
    val rootReplyText = colors.title.copy(alpha = 0.72f)
    val translator = rememberInlineTranslation(
        sourceText = comment.text,
        service = translation,
        config = translationConfig,
        ignoredTokens = emojiMap.keys,
        translationScope = TranslationScope.COMMENT,
        officialTranslation = comment.officialTranslation,
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ReplyCardShape)
                .then(
                    if (validAuthor) {
                        Modifier
                            .softClickable(dark = dark) {
                                avatarAnchor.withMotion { onOpenAuthor(user.id) }
                            }
                    } else {
                        Modifier
                    },
                )
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = user.avatarUrl.ifBlank { null },
                onLoading = { avatarAnchor?.ready = false },
                onSuccess = { avatarAnchor?.ready = true },
                onError = { avatarAnchor?.ready = false },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(40.dp)
                    .artworkSource(avatarAnchor)
                    .clip(CircleShape)
                    .background(avatarFallback),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = user.name.ifBlank { stringResource(R.string.unknown_author) },
                        modifier = Modifier.weight(1f, fill = false),
                        kind = CouiTextKind.Search,
                        color = colors.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isWorkAuthor) AuthorBadge()
                }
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
        }
        if (comment.text.isNotBlank()) {
            val bodyText = if (translator.showingTranslated && !translator.translatedText.isNullOrBlank()) {
                translator.translatedText.orEmpty()
            } else {
                comment.text
            }
            CommentBodyText(
                text = bodyText,
                emojiMap = emojiMap,
                color = colors.title.copy(alpha = 0.86f),
                modifier = Modifier.fillMaxWidth(),
            )
            translator.errorMessage?.let { err ->
                Text(
                    text = stringResource(R.string.translation_inline_error, err),
                    kind = CouiTextKind.GroupFooter,
                    color = colors.summary,
                    modifier = Modifier.fillMaxWidth(),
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
                modifier = Modifier.size(104.dp).clip(RootStampShape),
            )
        } else if (comment.stampId != null) {
            Text(text = stringResource(R.string.comments_stamp), kind = CouiTextKind.ItemSummary, color = colors.summary)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (canReply) {
                ReplyPillButton(
                    containerColor = rootReplyBg,
                    textColor = rootReplyText,
                    onClick = onReply,
                )
            }
            CommentTranslationActionOrNote(
                controller = translator,
                containerColor = rootReplyBg,
                textColor = rootReplyText,
                summaryColor = colors.summary,
            )
            Spacer(Modifier.weight(1f))
            if (canDelete) {
                DeleteTextAction(onDelete)
            }
        }
    }
}

@Composable
private fun NestedReplyCard(
    reply: PixivComment,
    replyTo: String?,
    isWorkAuthor: Boolean,
    emojiMap: Map<String, String>,
    onOpenAuthor: (String) -> Unit,
    canReply: Boolean = true,
    onReply: () -> Unit,
    canDelete: Boolean,
    onDelete: () -> Unit,
    translation: TranslationService? = null,
    translationConfig: TranslationConfig? = null,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val user = reply.user
    val validAuthor = (user.id.toLongOrNull() ?: 0L) > 0
    val avatarAnchor = rememberArtworkAnchor(
        identity = reply.id to user.avatarUrl,
        radius = 16.dp,
        enabled = validAuthor && user.avatarUrl.isNotBlank(),
    )
    val nestedCardBg = if (dark) Color(0xFF252527) else Color(0xFFF3F4F6)
    val nestedAvatarFallback = if (dark) Color(0xFF333336) else colors.card
    val nestedReplyPillBg = colors.title.copy(alpha = if (dark) 0.14f else 0.09f)
    val nestedReplyPillText = colors.title.copy(alpha = 0.78f)
    val translator = rememberInlineTranslation(
        sourceText = reply.text,
        service = translation,
        config = translationConfig,
        ignoredTokens = emojiMap.keys,
        translationScope = TranslationScope.COMMENT,
        officialTranslation = reply.officialTranslation,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ReplyCardShape)
            .background(nestedCardBg)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AsyncImage(
            model = user.avatarUrl.ifBlank { null },
            onLoading = { avatarAnchor?.ready = false },
            onSuccess = { avatarAnchor?.ready = true },
            onError = { avatarAnchor?.ready = false },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(32.dp)
                .artworkSource(avatarAnchor)
                .clip(CircleShape)
                .background(nestedAvatarFallback)
                .then(
                    if (validAuthor) {
                        Modifier
                            .softClickable(dark = dark) {
                                avatarAnchor.withMotion { onOpenAuthor(user.id) }
                            }
                    } else {
                        Modifier
                    },
                ),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (validAuthor) {
                                Modifier
                                    .softClickable(dark = dark) {
                                        avatarAnchor.withMotion { onOpenAuthor(user.id) }
                                    }
                            } else {
                                Modifier
                            },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = user.name.ifBlank { stringResource(R.string.unknown_author) },
                        modifier = Modifier.weight(1f, fill = false),
                        kind = CouiTextKind.ItemValue,
                        color = colors.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isWorkAuthor) AuthorBadge()
                }
                if (reply.date.isNotBlank()) {
                    Text(
                        text = commentDate(reply.date),
                        kind = CouiTextKind.GroupFooter,
                        color = colors.summary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (reply.text.isNotBlank() || !replyTo.isNullOrBlank()) {
                val bodyText = if (translator.showingTranslated && !translator.translatedText.isNullOrBlank()) {
                    translator.translatedText.orEmpty()
                } else {
                    reply.text
                }
                CommentBodyText(
                    text = bodyText,
                    emojiMap = emojiMap,
                    replyTo = replyTo,
                    color = colors.title.copy(alpha = 0.84f),
                    kind = CouiTextKind.ItemSummary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            translator.errorMessage?.let { err ->
                Text(
                    text = stringResource(R.string.translation_inline_error, err),
                    kind = CouiTextKind.GroupFooter,
                    color = colors.summary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (reply.stampUrl.isNotBlank()) {
                RetryableImage(
                    url = reply.stampUrl,
                    contentDescription = stringResource(R.string.comments_stamp),
                    contentScale = ContentScale.Fit,
                    maxDecodeSizePx = COMMENT_STAMP_DECODE_PX,
                    cacheKey = commentStampCacheKey(reply.stampUrl),
                    modifier = Modifier.size(80.dp).clip(NestedStampShape),
                )
            } else if (reply.stampId != null) {
                Text(text = stringResource(R.string.comments_stamp), kind = CouiTextKind.ItemSummary, color = colors.summary)
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (canReply) {
                    ReplyPillButton(
                        containerColor = nestedReplyPillBg,
                        textColor = nestedReplyPillText,
                        onClick = onReply,
                    )
                }
                CommentTranslationActionOrNote(
                    controller = translator,
                    containerColor = nestedReplyPillBg,
                    textColor = nestedReplyPillText,
                    summaryColor = colors.summary,
                )
                Spacer(Modifier.weight(1f))
                if (canDelete) {
                    DeleteTextAction(onDelete)
                }
            }
        }
    }
}

@Composable
private fun AuthorBadge() {
    val dark = CouiTheme.isDark
    val scheme = CouiTheme.colorSchemeFor(dark)
    Box(
        modifier = Modifier
            .clip(CouiCapsuleShape)
            .background(scheme.accent.copy(alpha = if (dark) 0.18f else 0.12f))
            .padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.comments_author_badge),
            kind = CouiTextKind.GroupFooter,
            color = scheme.accent,
            maxLines = 1,
        )
    }
}

@Composable
private fun CommentTranslationActionOrNote(
    controller: InlineTranslationController,
    containerColor: Color,
    textColor: Color,
    summaryColor: Color,
) {
    if (!controller.available) return
    if (controller.showingTranslated && !controller.translatedText.isNullOrBlank()) {
        TranslatedStatusNote(
            controller = controller,
            summaryColor = summaryColor,
        )
    } else {
        TranslationPillButton(
            controller = controller,
            containerColor = containerColor,
            textColor = textColor,
        )
    }
}

@Composable
private fun ReplyPillButton(
    containerColor: Color,
    textColor: Color,
    onClick: () -> Unit,
) {
    val dark = CouiTheme.isDark
    Box(
        modifier = Modifier
            .clip(CouiCapsuleShape)
            .background(containerColor)
            .softClickable(dark = dark, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.comments_reply),
            kind = CouiTextKind.GroupFooter,
            color = textColor,
        )
    }
}

@Composable
private fun DeleteTextAction(onClick: () -> Unit) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    Box(
        modifier = Modifier
            .clip(CouiCapsuleShape)
            .softClickable(dark = dark, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.comments_delete),
            kind = CouiTextKind.GroupFooter,
            color = colors.summary,
        )
    }
}

@Composable
private fun TreeBranchRow(
    isLast: Boolean,
    branchOffsetY: Dp?,
    bottomPadding: Dp,
    content: @Composable () -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    // Opaque interpolated color avoids alpha-stacking dots/ghosting where trunk segments meet curves.
    val lineColor = remember(dark, colors.card, colors.summary) {
        if (dark) Color(0xFF38383A) else lerp(colors.card, colors.summary, 0.24f)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
    ) {
        Box(
            modifier = Modifier
                .width(ThreadGutterWidth)
                .fillMaxHeight()
                .drawBehind {
                    val isRtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
                    val strokePx = 1.2.dp.toPx()
                    val trunkX = if (isRtl) size.width - 8.dp.toPx() else 8.dp.toPx()
                    val curve = 7.dp.toPx()
                    val rawY = branchOffsetY?.toPx() ?: ((size.height - bottomPadding.toPx()) / 2f)
                    val branchY = rawY.coerceIn(curve, (size.height - curve).coerceAtLeast(curve))
                    val curveStart = (branchY - curve).coerceAtLeast(0f)
                    val endX = if (isRtl) 4.dp.toPx() else size.width - 4.dp.toPx()
                    val curveEndX = if (isRtl) (trunkX - curve).coerceAtLeast(endX) else (trunkX + curve).coerceAtMost(endX)
                    if (curveStart > 0f) {
                        drawLine(
                            color = lineColor,
                            start = Offset(trunkX, 0f),
                            end = Offset(trunkX, curveStart),
                            strokeWidth = strokePx,
                            cap = StrokeCap.Butt,
                        )
                    }
                    if (!isLast && curveStart < size.height) {
                        drawLine(
                            color = lineColor,
                            start = Offset(trunkX, curveStart),
                            end = Offset(trunkX, size.height),
                            strokeWidth = strokePx,
                            cap = StrokeCap.Butt,
                        )
                    }
                    val path = Path().apply {
                        moveTo(trunkX, curveStart)
                        quadraticTo(trunkX, branchY, curveEndX, branchY)
                        lineTo(endX, branchY)
                    }
                    drawPath(
                        path = path,
                        color = lineColor,
                        style = Stroke(width = strokePx, cap = StrokeCap.Butt),
                    )
                },
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = bottomPadding),
        ) {
            content()
        }
    }
}

private fun hasExpandedFooter(replies: CommentList?): Boolean =
    replies != null && (replies.loading || replies.error != null || replies.next != null || replies.items.isNotEmpty())

@Composable
private fun ReplyFooter(
    replies: CommentList?,
    expanded: Boolean,
    onExpand: () -> Unit,
    onMore: () -> Unit,
    onRetry: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when {
            replies?.loading == true -> Text(
                text = stringResource(R.string.search_loading),
                kind = CouiTextKind.ItemSummary,
                color = colors.summary,
                modifier = Modifier.padding(vertical = 6.dp),
            )
            replies?.error != null -> RetryErrorState(error = replies.error, onRetry = onRetry, fillScreen = false)
            !expanded -> {
                val count = when {
                    replies == null -> null
                    replies.next == null && replies.items.isNotEmpty() -> replies.items.size
                    else -> replies.total?.takeIf { it > 0 }
                }
                Row(
                    modifier = Modifier
                        .clip(CouiCapsuleShape)
                        .softClickable(dark = dark, role = Role.Button, onClick = onExpand)
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = if (count == null) stringResource(R.string.thread_all_replies)
                        else stringResource(R.string.thread_reply_count, count),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                    NextChevron()
                }
            }
            replies?.next != null -> {
                Row(
                    modifier = Modifier
                        .clip(CouiCapsuleShape)
                        .softClickable(dark = dark, role = Role.Button, onClick = onMore)
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.thread_more_replies),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.accent,
                    )
                    NextChevron()
                }
            }
        }
        if (expanded && replies != null && !replies.loading && replies.error == null && replies.items.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .clip(CouiCapsuleShape)
                    .softClickable(dark = dark, role = Role.Button, onClick = onExpand)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.comments_hide_replies),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
            }
        }
    }
}

@Composable
internal fun commentDate(raw: String): String {
    val locale = LocalLocale.current.platformLocale
    val zone = ZoneId.systemDefault()
    return remember(raw, locale, zone) {
        try {
            val date = OffsetDateTime.parse(raw).atZoneSameInstant(zone)
            val sameYear = date.year == Year.now(zone).value
            val formatter = DateFormat.getInstanceForSkeleton(if (sameYear) "MMMdHm" else "yMMMdHm", locale)
            formatter.format(Date.from(date.toInstant()))
        } catch (_: DateTimeException) {
            raw
        }
    }
}
