/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import moe.huiguang.pixiv.data.model.OfficialTextTranslation
import moe.huiguang.pixiv.data.model.OfficialTranslationKind
import moe.huiguang.pixiv.data.model.WorkOfficialTranslation
import org.json.JSONObject

/**
 * Maps Hikari's translation target preference + app locale tag to the `lang`
 * query parameter understood by Pixiv's web Ajax endpoints.
 */
internal fun resolvePixivWebLang(
    target: TranslationTargetLanguage,
    appLocaleTag: String,
): String = when (target) {
    TranslationTargetLanguage.ZH_CN -> "zh"
    TranslationTargetLanguage.ZH_TW -> "zh_tw"
    TranslationTargetLanguage.EN -> "en"
    TranslationTargetLanguage.JA -> "ja"
    // Pixiv does not provide native Arabic translations; request English metadata as best fallback.
    TranslationTargetLanguage.AR -> "en"
    TranslationTargetLanguage.FOLLOW_APP -> {
        val norm = appLocaleTag.trim().lowercase().replace('_', '-')
        when {
            norm.startsWith("zh-hk") ||
                norm.startsWith("zh-tw") ||
                norm.startsWith("zh-mo") ||
                norm.contains("hant") -> "zh_tw"
            norm.startsWith("zh") -> "zh"
            norm.startsWith("ja") -> "ja"
            norm.startsWith("en") -> "en"
            norm.startsWith("ko") -> "ko"
            norm.startsWith("th") -> "th"
            norm.startsWith("ms") -> "ms"
            else -> "zh"
        }
    }
}

/**
 * Maps Hikari's translation target preference + app locale tag to the
 * `Accept-Language` header expected by `app-api.pixiv.net`.
 */
internal fun resolvePixivAppAcceptLanguage(
    target: TranslationTargetLanguage,
    appLocaleTag: String,
): String = when (target) {
    TranslationTargetLanguage.ZH_CN -> "zh-CN"
    TranslationTargetLanguage.ZH_TW -> "zh-TW"
    TranslationTargetLanguage.EN -> "en-US"
    TranslationTargetLanguage.JA -> "ja"
    TranslationTargetLanguage.AR -> "en-US"
    TranslationTargetLanguage.FOLLOW_APP -> {
        val norm = appLocaleTag.trim().lowercase().replace('_', '-')
        when {
            norm.startsWith("zh-hk") ||
                norm.startsWith("zh-tw") ||
                norm.startsWith("zh-mo") ||
                norm.contains("hant") -> "zh-TW"
            norm.startsWith("zh") -> "zh-CN"
            norm.startsWith("ja") -> "ja"
            norm.startsWith("ko") -> "ko-KR"
            norm.startsWith("th") -> "th-TH"
            norm.startsWith("ms") -> "ms-MY"
            norm.startsWith("en") -> "en-US"
            else -> "zh-CN"
        }
    }
}

/**
 * Parses Pixiv's native work translation object from either Web Ajax (camelCase)
 * or App API (snake_case) JSON payloads.
 */
internal fun parseWorkOfficialTranslation(
    obj: JSONObject,
): WorkOfficialTranslation? {
    val primary = obj.optJSONObject("translation")
    val legacy = obj.optJSONObject("titleCaptionTranslation")
        ?: obj.optJSONObject("title_caption_translation")

    val sourceTitle = obj.optNonNullString("illustTitle")
        ?: obj.optNonNullString("title")
        ?: ""
    val sourceCaption = obj.optNonNullString("description")
        ?: obj.optNonNullString("caption")
        ?: ""
    val sourceSeriesTitle = obj.optNonNullString("seriesTitle")
        ?: obj.optJSONObject("series")?.optNonNullString("title")
        ?: ""

    val primaryTitle = primary?.let {
        parseEntry(it.opt("title"), sourceTitle)
    }
    val primaryCaption = primary?.let {
        parseEntry(it.opt("caption") ?: it.opt("description"), sourceCaption)
    }
    val primarySeriesTitle = primary?.let {
        parseEntry(it.opt("seriesTitle") ?: it.opt("series_title"), sourceSeriesTitle)
    }

    val legacyTitle = if (primaryTitle == null) {
        legacy?.let {
            val raw = it.optNonNullString("workTitle") ?: it.optNonNullString("work_title")
            raw?.takeIf { text -> isDistinctOfficialText(text, sourceTitle) }
                ?.let { text -> OfficialTextTranslation(text, OfficialTranslationKind.LEGACY) }
        }
    } else {
        null
    }

    val legacyCaption = if (primaryCaption == null) {
        legacy?.let {
            val raw = it.optNonNullString("workCaption") ?: it.optNonNullString("work_caption")
            raw?.takeIf { text -> isDistinctOfficialText(text, sourceCaption) }
                ?.let { text -> OfficialTextTranslation(text, OfficialTranslationKind.LEGACY) }
        }
    } else {
        null
    }

    val result = WorkOfficialTranslation(
        title = primaryTitle ?: legacyTitle,
        caption = primaryCaption ?: legacyCaption,
        seriesTitle = primarySeriesTitle,
    )
    return result.takeUnless { it.isEmpty }
}

/**
 * Parses Pixiv's native comment translation entry when present on a comment JSON node.
 */
internal fun parseCommentOfficialTranslation(
    obj: JSONObject,
    originalText: String = obj.optNonNullString("comment") ?: obj.optNonNullString("caption") ?: "",
): OfficialTextTranslation? {
    val entryObj = obj.optJSONObject("translation") ?: obj.optJSONObject("comment_translation")
    if (entryObj != null) {
        val raw = entryObj.optNonNullString("text") ?: entryObj.optNonNullString("comment")
        if (raw != null && isDistinctOfficialText(raw, originalText)) {
            return OfficialTextTranslation(raw, parseKind(entryObj.optNonNullString("type")))
        }
    }
    val plain = obj.optNonNullString("translated_comment")
        ?: obj.optNonNullString("translatedComment")
    if (plain != null && isDistinctOfficialText(plain, originalText)) {
        return OfficialTextTranslation(plain, OfficialTranslationKind.AUTO)
    }
    return null
}

/**
 * Summarizes only translation-related key names and value shapes (never text or credentials)
 * so debug builds can inspect evolving App API payloads safely.
 */
internal fun summarizeTranslationKeys(obj: JSONObject?): String {
    if (obj == null) return "none"
    val keys = obj.keys()
    val found = mutableListOf<String>()
    val allKeys = mutableListOf<String>()
    while (keys.hasNext()) {
        val k = keys.next()
        allKeys += k
        if (k.contains("translat", ignoreCase = true) || k.contains("language", ignoreCase = true)) {
            val v = obj.opt(k)
            val shape = when {
                v == null || v === JSONObject.NULL -> "null"
                v is JSONObject -> {
                    val subKeys = buildList {
                        val it = v.keys()
                        while (it.hasNext()) add(it.next())
                    }.sorted().joinToString(",")
                    "obj{$subKeys}"
                }
                v is String -> if (v.isBlank()) "empty" else "str(${v.length})"
                else -> v::class.java.simpleName
            }
            found += "$k=$shape"
        }
    }
    return if (found.isEmpty()) {
        "none (allKeys=${allKeys.sorted().joinToString(",")})"
    } else {
        found.sorted().joinToString("; ")
    }
}

private fun parseEntry(raw: Any?, sourceText: String): OfficialTextTranslation? {
    if (raw == null || raw === JSONObject.NULL) return null
    return when (raw) {
        is JSONObject -> {
            val text = raw.optNonNullString("text") ?: return null
            if (!isDistinctOfficialText(text, sourceText)) return null
            OfficialTextTranslation(text, parseKind(raw.optNonNullString("type")))
        }
        is String -> {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return null
            if (!isDistinctOfficialText(trimmed, sourceText)) return null
            OfficialTextTranslation(trimmed, OfficialTranslationKind.AUTO)
        }
        else -> null
    }
}

private fun parseKind(type: String?): OfficialTranslationKind = when (type?.trim()?.lowercase()) {
    "manual" -> OfficialTranslationKind.MANUAL
    "legacy" -> OfficialTranslationKind.LEGACY
    else -> OfficialTranslationKind.AUTO
}

private fun JSONObject.optNonNullString(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val raw = opt(key) as? String ?: return null
    val trimmed = raw.trim()
    return trimmed.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
}

private fun isDistinctOfficialText(candidate: String, original: String): Boolean {
    val c = normalizeCompare(candidate)
    if (c.isEmpty()) return false
    val o = normalizeCompare(original)
    return c != o
}

private fun normalizeCompare(value: String): String =
    value.trim().replace(Regex("""\s+"""), " ").lowercase()
