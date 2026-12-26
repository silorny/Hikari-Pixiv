/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import moe.huiguang.pixiv.data.model.CommentEmoji
import moe.huiguang.pixiv.data.model.CommentPage
import moe.huiguang.pixiv.data.model.CommentStamp
import moe.huiguang.pixiv.data.model.CommentUser
import moe.huiguang.pixiv.data.model.CommentWriteResult
import moe.huiguang.pixiv.data.model.PixivComment
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONException
import org.json.JSONObject

private val appOrigin = PixivAppApi.DEFAULT_APP_API_BASE.toHttpUrl()

/** Only the numeric offset travels between pages; never forward the server's URL. */
internal class CommentFeed(workId: String, novel: Boolean, private val parentId: String?) {
    private val kind = if (novel) "novel" else "illust"
    private val endpoint = if (parentId == null) "/v3/$kind/comments" else "/v2/$kind/comment/replies"
    private val key = if (parentId == null) "${kind}_id" else "comment_id"
    private val id = parentId ?: workId
    private val first = "$endpoint?$key=$id" + if (parentId == null) "&include_total_comments=true" else ""

    fun path(cursor: String?): String = if (cursor == null) first else {
        val offset = offsetOf(cursor) ?: throw PixivException("Invalid comment cursor", 400)
        "$first&offset=$offset"
    }

    private fun offsetOf(raw: String): Int? {
        val url = appOrigin.resolve(raw) ?: return null
        if (!url.isHttps || url.host != appOrigin.host || url.port != appOrigin.port ||
            url.username.isNotEmpty() || url.password.isNotEmpty() || url.encodedPath != endpoint ||
            url.queryParameterValues(key).singleOrNull() != id
        ) return null
        return url.queryParameterValues("offset").singleOrNull()?.toIntOrNull()?.takeIf { it > 0 }
    }

    fun parse(body: String, cursor: String?, userId: String?): CommentPage {
        val json = body.asJson() ?: throw PixivException("Invalid comment response")
        if (json.hasError()) {
            if (isCommentsDisabledError(body)) {
                return CommentPage(comments = emptyList(), nextCursor = null, total = 0, commentsDisabled = true)
            }
            throw PixivException("Comments unavailable")
        }
        val items = json.optJSONArray("comments") ?: throw PixivException("Invalid comment list")
        val comments = List(items.length()) { index ->
            items.optJSONObject(index)?.toComment(userId, parentId) ?: throw PixivException("Invalid comment")
        }.distinctBy { it.id }
        val currentOffset = cursor?.let(::offsetOf) ?: 0
        val next = offsetOf(json.text("next_url"))?.takeIf { it > currentOffset && comments.isNotEmpty() }
        val explicitTotal = json.optInt("total_comments", -1).takeIf { it >= 0 }
        val disabled = json.isCommentAccessDisabled()
        return CommentPage(
            comments = comments,
            nextCursor = next?.let { "$first&offset=$it" },
            total = explicitTotal ?: if (parentId == null && cursor == null && next == null && comments.none { it.hasReplies }) {
                comments.size
            } else {
                null
            },
            commentsDisabled = disabled,
        )
    }
}

internal fun parseCommentStamps(body: String): List<CommentStamp> {
    val stamps = body.asJson()?.takeUnless { it.hasError() }?.optJSONArray("stamps")
        ?: throw PixivException("Invalid stamp list")
    val catalog = buildList {
        for (index in 0 until stamps.length()) {
            val entry = stamps.optJSONObject(index) ?: continue
            val id = entry.id("stamp_id")?.toIntOrNull() ?: continue
            val url = entry.text("stamp_url").mediaUrl()
            if (url.isNotEmpty()) add(CommentStamp(id, url))
        }
    }.distinctBy { it.id }
    if (catalog.isEmpty() && stamps.length() > 0) throw PixivException("Invalid stamps")
    return catalog
}

internal fun parseCommentEmojis(body: String): List<CommentEmoji> {
    val definitions = body.asJson()?.takeUnless { it.hasError() }?.optJSONArray("emoji_definitions")
        ?: throw PixivException("Invalid emoji list")
    val catalog = buildList {
        for (index in 0 until definitions.length()) {
            val entry = definitions.optJSONObject(index) ?: continue
            val rawSlug = entry.text("slug").trim()
            if (rawSlug.isEmpty() || rawSlug.length > 32 || rawSlug.any { it.isWhitespace() }) continue
            val slug = if (rawSlug.startsWith("(") && rawSlug.endsWith(")")) {
                if (rawSlug.length <= 2) continue else rawSlug
            } else {
                "($rawSlug)"
            }
            val url = entry.text("image_url_medium")
                .ifEmpty { entry.optJSONObject("image_urls")?.text("medium").orEmpty() }
                .mediaUrl()
            if (url.isNotEmpty()) add(CommentEmoji(slug, url))
        }
    }.distinctBy { it.slug }
    if (catalog.isEmpty() && definitions.length() > 0) throw PixivException("Invalid emojis")
    return catalog
}

internal fun HttpTextResponse.commentResult(
    delete: Boolean,
    userId: String?,
    parentId: String?,
): CommentWriteResult {
    if (code == 429) return CommentWriteResult.RateLimited(retryAfterSeconds)
    if (code in 400..499) {
        if (!delete && isCommentsDisabledError(body)) return CommentWriteResult.Disabled
        return CommentWriteResult.Failure(code)
    }
    if (code !in 200..299) return CommentWriteResult.Unknown
    if (delete && body.isBlank()) return CommentWriteResult.Success()
    val json = body.asJson() ?: return CommentWriteResult.Unknown
    if (json.hasError()) {
        if (!delete && isCommentsDisabledError(body)) return CommentWriteResult.Disabled
        return CommentWriteResult.Failure(code)
    }
    if (delete) return CommentWriteResult.Success()
    val comment = json.optJSONObject("comment")
    // Some versions acknowledge a post with just the new ID. The UI then reloads the thread.
    if (json.id("comment_id") == null && comment?.id("id") == null) return CommentWriteResult.Unknown
    val row = comment?.takeIf { it.optJSONObject("user") != null }?.toComment(userId, parentId)
    return CommentWriteResult.Success(row?.takeIf { it.text.isNotBlank() || it.stampUrl.isNotEmpty() })
}

internal fun JSONObject.isCommentAccessDisabled(): Boolean =
    has("comment_access_control") && optInt("comment_access_control", 0) != 0

internal fun JSONObject?.isWebCommentOff(): Boolean =
    this != null && (optInt("commentOff", 0) != 0 || optBoolean("commentOff", false))

internal fun isCommentsDisabledError(raw: String): Boolean {
    val json = raw.asJson() ?: return false
    val errorObj = json.optJSONObject("error")
    val messages = listOf(
        errorObj?.optString("user_message").orEmpty(),
        errorObj?.optString("message").orEmpty(),
        json.optString("user_message"),
        json.optString("message"),
    )
    return messages.any { msg ->
        if (msg.isBlank()) return@any false
        val lower = msg.lowercase()
        msg.contains("コメントを受け付けていません") ||
            msg.contains("コメントはオフ") ||
            msg.contains("コメントできません") ||
            msg.contains("关闭评论") ||
            msg.contains("无法评论") ||
            msg.contains("無法留言") ||
            lower.contains("comment_access_control") ||
            lower.contains("commentoff") ||
            (lower.contains("comment") && (
                lower.contains("turned off") ||
                    lower.contains("disabled") ||
                    lower.contains("closed") ||
                    lower.contains("not allowed") ||
                    lower.contains("are off")
                ))
    }
}

private fun String.asJson() = try {
    JSONObject(this)
} catch (_: JSONException) {
    null
}

private fun JSONObject.hasError() =
    (!isNull("error") && opt("error") != false) || (has("success") && !optBoolean("success"))

private fun JSONObject.text(key: String) = (opt(key) as? String).orEmpty()

internal fun String.isCommentId() = length in 1..32 && all { it in '0'..'9' } && any { it != '0' }

private fun JSONObject.id(key: String) = optString(key).takeIf { it.isCommentId() }

private fun String.mediaUrl() = takeIf {
    val url = it.toHttpUrlOrNull()
    url != null && url.isHttps && (url.host == "pximg.net" || url.host.endsWith(".pximg.net"))
}.orEmpty()

private fun JSONObject.toUser() = CommentUser(
    id = id("id").orEmpty(),
    name = text("name"),
    avatarUrl = optJSONObject("profile_image_urls")?.text("medium").orEmpty()
        .ifEmpty { text("profile_image_url") }.mediaUrl(),
)

private fun JSONObject.toComment(userId: String?, threadId: String?): PixivComment? {
    val user = optJSONObject("user")?.toUser() ?: CommentUser("", "")
    val parent = optJSONObject("parent_comment")
    val stamp = optJSONObject("stamp")
    val bodyText = text("comment").ifEmpty { text("caption") }
    return PixivComment(
        id = id("id") ?: return null,
        text = bodyText,
        date = text("date").ifEmpty { text("created_at") },
        user = user,
        parentCommentId = id("parent_comment_id") ?: parent?.id("id") ?: threadId,
        parentUser = parent?.optJSONObject("user")?.toUser(),
        isOwn = user.id.isNotEmpty() && user.id == userId,
        hasReplies = optBoolean("has_replies"),
        stampUrl = stamp?.text("stamp_url").orEmpty().mediaUrl(),
        stampId = stamp?.id("stamp_id")?.toIntOrNull(),
        officialTranslation = parseCommentOfficialTranslation(this, bodyText),
    )
}
