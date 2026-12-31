/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.nav

import moe.huiguang.pixiv.data.model.SearchMode
import moe.huiguang.pixiv.data.search.SearchIntent

/**
 * Every page the app can show. Kept as a sealed hierarchy so the tab bar and
 * the page host never deal with string keys and `when` blocks stay exhaustive.
 */
sealed interface Route {

    // Root tabs, hosted by MainActivity.
    data object Home : Route
    data object Search : Route
    data object Profile : Route

    // Secondary pages, each hosted by its own PageActivity.
    data object Login : Route
    data object AccountManagement : Route
    data object AccountInfo : Route
    data object Settings : Route
    data object AppearanceSettings : Route
    data object LanguageSettings : Route
    data object TranslationSettings : Route
    data object TranslationContentScopes : Route
    data object TranslationProfiles : Route
    data class TranslationEditor(val profileId: String = "") : Route
    data object AutomationSettings : Route
    data object InteractionSettings : Route
    data object ExternalLinksSettings : Route
    data object ViewerToolbarSettings : Route
    data object ContentFilter : Route
    data object QualitySettings : Route
    data object ShareFormat : Route
    data object DownloadSettings : Route
    data object DownloadHistory : Route
    data object DownloadNameFormat : Route
    data object DownloadFolderRule : Route
    data object NotificationSettings : Route
    data object BrowseHistorySettings : Route
    data object HomeWidgetsSettings : Route
    data class WidgetConfig(val appWidgetId: Int) : Route
    data object StorageManagement : Route
    data object WebDavSync : Route
    data object NetworkSettings : Route
    data object History : Route
    data object WatchedSeries : Route
    data object Bookmarks : Route
    data class TagBookmarks(val initialTab: Int = 0) : Route
    data object About : Route
    data class AboutDoc(val doc: String) : Route
    data object DeveloperOptions : Route
    data class DevMockPage(val page: String) : Route

    // Work pages.
    /** Search results for [query]; [mode] is `keyword` or `tag`. */
    data class SearchResults(val query: String, val mode: String) : Route
    /** [kind] is `illust`, `manga` or `novel`. */
    data class Detail(val kind: String, val id: String) : Route
    data class Comments(
        val kind: String,
        val id: String,
        val replyId: String? = null,
        val compose: Boolean = false,
        val authorId: String? = null,
        val commentsDisabled: Boolean = false,
    ) : Route
    data class Author(val id: String, val fromComments: Boolean = false) : Route
    data class Series(val kind: String, val seriesId: String, val startId: String) : Route
    data class Reader(val novelId: String) : Route
    data class NovelImageViewer(val novelId: String, val page: Int) : Route
    data class Viewer(
        val illustId: String,
        val page: Int,
        val immersive: Boolean = false,
        val kind: String = "illust",
    ) : Route
    data class MediaPreview(val imageUrl: String, val tag: String) : Route
    data class Pixivision(val id: String) : Route
    data class ProfileList(val uid: String, val kind: String) : Route
    data class UserBookmarks(val uid: String) : Route

    // FANBOX pages.
    data object FanboxHome : Route
    data object FanboxSettings : Route
    data object FanboxHistory : Route
    data class FanboxCreator(val creatorId: String) : Route
    data class FanboxPlanDetail(val creatorId: String, val planId: String) : Route
    data class FanboxPost(val postId: String) : Route
    data class FanboxComments(val postId: String, val creatorId: String = "") : Route
    data class FanboxImageViewer(val galleryId: String, val page: Int) : Route

    companion object {
        val tabs: List<Route> = listOf(Home, Search, Profile)

        fun isTab(route: Route): Boolean = route in tabs

        /** `true` for routes that belong in a [PageActivity], not in the tab shell. */
        fun isPage(route: Route): Boolean = route !in tabs
    }
}

/**
 * Encodes a [Route] into a single string. This is the page identity carried by
 * `PageActivity`'s Intent extra (the COUI demo passes one page key the same
 * way); the system keeps the Activity stack, so no stack codec is needed.
 */
object RouteCodec {

    fun encode(route: Route): String = when (route) {
        Route.Home -> "home"
        Route.Search -> "search"
        Route.Profile -> "profile"
        Route.Login -> "login"
        Route.AccountManagement -> "accountmanagement"
        Route.AccountInfo -> "accountinfo"
        Route.Settings -> "settings"
        Route.AppearanceSettings -> "appearancesettings"
        Route.LanguageSettings -> "languagesettings"
        Route.TranslationSettings -> "translationsettings"
        Route.TranslationContentScopes -> "translationcontentscopes"
        Route.TranslationProfiles -> "translationprofiles"
        is Route.TranslationEditor -> "translationeditor|${encodeComponent(route.profileId)}"
        Route.AutomationSettings -> "automationsettings"
        Route.InteractionSettings -> "interactionsettings"
        Route.ExternalLinksSettings -> "externallinkssettings"
        Route.ViewerToolbarSettings -> "viewertoolbarsettings"
        Route.ContentFilter -> "contentfilter"
        Route.QualitySettings -> "qualitysettings"
        Route.ShareFormat -> "shareformat"
        Route.DownloadSettings -> "downloadsettings"
        Route.DownloadHistory -> "downloadhistory"
        Route.DownloadNameFormat -> "downloadnameformat"
        Route.DownloadFolderRule -> "downloadfolderrule"
        Route.NotificationSettings -> "notificationsettings"
        Route.BrowseHistorySettings -> "browsehistorysettings"
        Route.HomeWidgetsSettings -> "homewidgetssettings"
        is Route.WidgetConfig -> "widgetconfig|${route.appWidgetId}"
        Route.StorageManagement -> "storagemanagement"
        Route.WebDavSync -> "webdavsync"
        Route.NetworkSettings -> "networksettings"
        Route.History -> "history"
        Route.WatchedSeries -> "watchedseries"
        Route.Bookmarks -> "bookmarks"
        is Route.TagBookmarks -> "tagbookmarks|${route.initialTab.coerceIn(0, 1)}"
        Route.About -> "about"
        is Route.AboutDoc -> "aboutdoc|${encodeComponent(route.doc)}"
        Route.DeveloperOptions -> "devoptions"
        is Route.DevMockPage -> "devmock|${encodeComponent(route.page)}"
        is Route.Detail -> "detail|${encodeComponent(route.kind)}|${encodeComponent(route.id)}"
        is Route.Comments -> "comments|${encodeComponent(route.kind)}|${encodeComponent(route.id)}" + when {
            route.replyId != null -> "|reply|${encodeComponent(route.replyId)}"
            route.compose -> "|write"
            else -> ""
        } + (route.authorId?.takeIf(::isNumericId)?.let { "|author|${encodeComponent(it)}" }.orEmpty()) +
            if (route.commentsDisabled) "|closed" else ""
        is Route.SearchResults -> "results|${encodeComponent(route.query)}|${encodeComponent(route.mode)}"
        is Route.Author -> "author|${encodeComponent(route.id)}" + if (route.fromComments) "|comments" else ""
        is Route.Series ->
            "series|${encodeComponent(route.kind)}|${encodeComponent(route.seriesId)}|${encodeComponent(route.startId)}"
        is Route.Reader -> "reader|${encodeComponent(route.novelId)}"
        is Route.NovelImageViewer -> "novelviewer|${encodeComponent(route.novelId)}|${route.page}"
        is Route.Viewer -> {
            val safeKind = if (route.kind == "manga") "manga" else "illust"
            when {
                route.immersive -> "viewer|${encodeComponent(route.illustId)}|${route.page}|immersive|$safeKind"
                safeKind == "manga" -> "viewer|${encodeComponent(route.illustId)}|${route.page}|manga"
                else -> "viewer|${encodeComponent(route.illustId)}|${route.page}"
            }
        }
        is Route.MediaPreview -> "mediapreview|${encodeComponent(route.imageUrl)}|${encodeComponent(route.tag)}"
        is Route.Pixivision -> "pixivision|${encodeComponent(route.id)}"
        is Route.ProfileList -> "profilelist|${encodeComponent(route.uid)}|${encodeComponent(route.kind)}"
        is Route.UserBookmarks -> "userbookmarks|${encodeComponent(route.uid)}"
        Route.FanboxHome -> "fanboxhome"
        Route.FanboxSettings -> "fanboxsettings"
        Route.FanboxHistory -> "fanboxhistory"
        is Route.FanboxCreator -> "fanboxcreator|${encodeComponent(route.creatorId)}"
        is Route.FanboxPlanDetail -> "fanboxplan|${encodeComponent(route.creatorId)}|${encodeComponent(route.planId)}"
        is Route.FanboxPost -> "fanboxpost|${encodeComponent(route.postId)}"
        is Route.FanboxComments -> if (route.creatorId.isNotBlank()) {
            "fanboxcomments|${encodeComponent(route.postId)}|${encodeComponent(route.creatorId)}"
        } else {
            "fanboxcomments|${encodeComponent(route.postId)}"
        }
        is Route.FanboxImageViewer -> "fanboxviewer|${encodeComponent(route.galleryId)}|${route.page.coerceAtLeast(0)}"
    }

    fun decode(raw: String): Route? {
        val parts = raw.split('|')
        return when (parts.firstOrNull()) {
            "home" -> Route.Home
            "search" -> Route.Search
            "profile" -> Route.Profile
            "login" -> Route.Login
            "accountmanagement" -> Route.AccountManagement
            "accountinfo" -> Route.AccountInfo
            "settings" -> Route.Settings
            "appearancesettings" -> Route.AppearanceSettings
            "languagesettings" -> Route.LanguageSettings
            "translationsettings" -> Route.TranslationSettings
            "translationcontentscopes" -> Route.TranslationContentScopes
            "translationprofiles" -> Route.TranslationProfiles
            "translationeditor" -> parts.getOrNull(1)?.takeIf { parts.size == 2 }?.let {
                Route.TranslationEditor(decodeComponent(it))
            }
            "automationsettings" -> Route.AutomationSettings
            "interactionsettings" -> Route.InteractionSettings
            "externallinkssettings" -> Route.ExternalLinksSettings
            "viewertoolbarsettings" -> Route.ViewerToolbarSettings
            "contentfilter" -> Route.ContentFilter
            "qualitysettings" -> Route.QualitySettings
            "shareformat" -> Route.ShareFormat
            "downloadsettings" -> Route.DownloadSettings
            "downloadhistory" -> Route.DownloadHistory
            "downloadnameformat" -> Route.DownloadNameFormat
            "downloadfolderrule" -> Route.DownloadFolderRule
            "notificationsettings" -> Route.NotificationSettings
            "browsehistorysettings" -> Route.BrowseHistorySettings
            "homewidgetssettings" -> Route.HomeWidgetsSettings
            "widgetconfig" -> parts.getOrNull(1)?.toIntOrNull()?.let { Route.WidgetConfig(it) }
            "storagemanagement" -> Route.StorageManagement
            "webdavsync" -> Route.WebDavSync
            "networksettings" -> Route.NetworkSettings
            "history" -> Route.History
            "watchedseries" -> Route.WatchedSeries
            "bookmarks" -> Route.Bookmarks
            "tagbookmarks" -> when (parts.size) {
                1 -> Route.TagBookmarks(0)
                2 -> parts[1].toIntOrNull()?.takeIf { it in 0..1 }?.let { Route.TagBookmarks(it) }
                else -> null
            }
            "about" -> Route.About
            "aboutdoc" -> if (parts.size == 2) {
                val doc = decodeComponent(parts[1])
                if (isValidAboutDoc(doc)) Route.AboutDoc(doc) else null
            } else {
                null
            }
            "devoptions" -> Route.DeveloperOptions
            "devmock" -> if (parts.size == 2) {
                val page = decodeComponent(parts[1])
                if (isValidAboutDoc(page)) Route.DevMockPage(page) else null
            } else {
                null
            }
            "detail", "comments" -> if (parts.size >= 3) {
                val kind = decodeComponent(parts[1])
                val id = decodeComponent(parts[2])
                when {
                    !isValidWorkKind(kind) || !isNumericId(id) -> null
                    parts[0] == "detail" -> if (parts.size == 3) Route.Detail(kind, id) else null
                    else -> decodeCommentsRoute(kind, id, parts.drop(3))
                }
            } else {
                null
            }
            "results" -> if (parts.size == 3) {
                val query = decodeComponent(parts[1])
                val mode = decodeComponent(parts[2])
                if (query.isNotEmpty() && SearchMode.entries.any { it.key == mode }) {
                    Route.SearchResults(query, mode)
                } else {
                    null
                }
            } else {
                null
            }
            "author" -> if (parts.size == 2 || (parts.size == 3 && parts[2] == "comments")) {
                val id = decodeComponent(parts[1])
                if (isNumericId(id)) Route.Author(id, fromComments = parts.size == 3) else null
            } else {
                null
            }
            "series" -> if (parts.size == 4) {
                val kind = decodeComponent(parts[1])
                val seriesId = decodeComponent(parts[2])
                val startId = decodeComponent(parts[3])
                val validStart = isNumericId(startId) || (kind == "novel" && startId.isEmpty())
                if (isValidWorkKind(kind) && isNumericId(seriesId) && validStart) {
                    Route.Series(kind, seriesId, startId)
                } else {
                    null
                }
            } else {
                null
            }
            "reader" -> if (parts.size == 2) {
                val id = decodeComponent(parts[1])
                if (isNumericId(id)) Route.Reader(id) else null
            } else {
                null
            }
            "novelviewer" -> if (parts.size == 3) {
                val id = decodeComponent(parts[1])
                val page = parts[2].toIntOrNull()?.takeIf { it >= 0 }
                if (isNumericId(id) && page != null) Route.NovelImageViewer(id, page) else null
            } else {
                null
            }
            "viewer" -> when (parts.size) {
                3 -> {
                    val id = decodeComponent(parts[1])
                    val page = parts[2].toIntOrNull()?.takeIf { it >= 0 }
                    if (isNumericId(id) && page != null) Route.Viewer(id, page) else null
                }
                4 -> {
                    val id = decodeComponent(parts[1])
                    val page = parts[2].toIntOrNull()?.takeIf { it >= 0 }
                    val kind = decodeComponent(parts[3])
                    if (isNumericId(id) && page != null && (kind == "illust" || kind == "manga")) {
                        Route.Viewer(id, page, immersive = false, kind = kind)
                    } else {
                        null
                    }
                }
                5 -> {
                    val id = decodeComponent(parts[1])
                    val page = parts[2].toIntOrNull()?.takeIf { it >= 0 }
                    val marker = parts[3]
                    val kind = decodeComponent(parts[4])
                    if (
                        isNumericId(id) &&
                        page != null &&
                        marker == "immersive" &&
                        (kind == "illust" || kind == "manga")
                    ) {
                        Route.Viewer(id, page, immersive = true, kind = kind)
                    } else {
                        null
                    }
                }
                else -> null
            }
            "mediapreview" -> if (parts.size == 3) {
                val url = decodeComponent(parts[1])
                val tag = decodeComponent(parts[2])
                val validUrl = url.startsWith("https://") || url.startsWith("http://")
                val validTag = tag.isNotEmpty() && tag.length <= 80 &&
                    tag.all { it.isLetterOrDigit() || it == '_' || it == '-' }
                if (validUrl && validTag) Route.MediaPreview(url, tag) else null
            } else {
                null
            }
            "pixivision" -> if (parts.size == 2) {
                val id = decodeComponent(parts[1])
                if (isNumericId(id)) Route.Pixivision(id) else null
            } else {
                null
            }
            "profilelist" -> if (parts.size == 3) {
                val uid = decodeComponent(parts[1])
                val kind = decodeComponent(parts[2])
                if (isNumericId(uid) && (kind == "following" || kind == "mypixiv" || kind == "works")) {
                    Route.ProfileList(uid, kind)
                } else {
                    null
                }
            } else {
                null
            }
            "userbookmarks" -> if (parts.size == 2) {
                val uid = decodeComponent(parts[1])
                if (isNumericId(uid)) Route.UserBookmarks(uid) else null
            } else {
                null
            }
            "fanboxhome" -> if (parts.size == 1) Route.FanboxHome else null
            "fanboxsettings" -> if (parts.size == 1) Route.FanboxSettings else null
            "fanboxhistory" -> if (parts.size == 1) Route.FanboxHistory else null
            "fanboxcreator" -> if (parts.size == 2) {
                val creatorId = decodeComponent(parts[1])
                if (isValidFanboxCreatorId(creatorId)) Route.FanboxCreator(creatorId) else null
            } else {
                null
            }
            "fanboxplan" -> if (parts.size == 3) {
                val creatorId = decodeComponent(parts[1])
                val planId = decodeComponent(parts[2])
                val validPlan = planId.isNotEmpty() && planId.length <= 64 &&
                    planId.all { it.isLetterOrDigit() || it == '_' || it == '-' }
                if (isValidFanboxCreatorId(creatorId) && validPlan) {
                    Route.FanboxPlanDetail(creatorId, planId)
                } else {
                    null
                }
            } else {
                null
            }
            "fanboxpost" -> if (parts.size == 2) {
                val postId = decodeComponent(parts[1])
                if (isNumericId(postId)) Route.FanboxPost(postId) else null
            } else {
                null
            }
            "fanboxcomments" -> when (parts.size) {
                2 -> {
                    val postId = decodeComponent(parts[1])
                    if (isNumericId(postId)) Route.FanboxComments(postId) else null
                }
                3 -> {
                    val postId = decodeComponent(parts[1])
                    val creatorId = decodeComponent(parts[2])
                    if (isNumericId(postId) && isValidFanboxCreatorId(creatorId)) {
                        Route.FanboxComments(postId, creatorId)
                    } else {
                        null
                    }
                }
                else -> null
            }
            "fanboxviewer" -> if (parts.size == 3) {
                val galleryId = decodeComponent(parts[1])
                val page = parts[2].toIntOrNull()?.takeIf { it >= 0 }
                val validId = galleryId.isNotEmpty() && galleryId.length <= 80 &&
                    galleryId.all { it.isLetterOrDigit() || it == '_' || it == '-' }
                if (validId && page != null) Route.FanboxImageViewer(galleryId, page) else null
            } else {
                null
            }
            else -> null
        }
    }

    private fun decodeCommentsRoute(kind: String, id: String, tail: List<String>): Route.Comments? {
        var index = 0
        var replyId: String? = null
        var compose = false
        var authorId: String? = null
        var commentsDisabled = false
        when {
            index < tail.size && tail[index] == "write" -> {
                compose = true
                index++
            }
            index + 1 < tail.size && tail[index] == "reply" -> {
                val decoded = decodeComponent(tail[index + 1])
                if (!isNumericId(decoded) || decoded.none { it != '0' }) return null
                replyId = decoded
                index += 2
            }
        }
        if (index + 1 < tail.size && tail[index] == "author") {
            val decoded = decodeComponent(tail[index + 1])
            if (!isNumericId(decoded)) return null
            authorId = decoded
            index += 2
        }
        if (index < tail.size && tail[index] == "closed") {
            commentsDisabled = true
            index++
        }
        return if (index == tail.size) Route.Comments(kind, id, replyId, compose, authorId, commentsDisabled) else null
    }

    private fun isNumericId(value: String): Boolean =
        value.isNotEmpty() && value.length <= 32 && value.all { it in '0'..'9' }

    private fun isValidWorkKind(value: String): Boolean =
        value == "illust" || value == "manga" || value == "novel"

    private fun isValidAboutDoc(value: String): Boolean =
        value.isNotEmpty() && value.length <= 64 &&
            value.all { it.isLetterOrDigit() || it == ':' || it == '-' || it == '_' || it == '.' }

    private fun isValidFanboxCreatorId(value: String): Boolean =
        value.isNotEmpty() && value.length <= 64 &&
            value.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-' }

    private fun encodeComponent(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8")

    private fun decodeComponent(value: String): String =
        runCatching { java.net.URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
}

/** Maps a parsed [SearchIntent] to its destination [Route], recording text/tag searches when [recordHistory] is provided. */
internal fun SearchIntent.toRoute(
    mode: SearchMode,
    recordHistory: ((String, SearchMode) -> Unit)? = null,
): Route = when (this) {
    is SearchIntent.Direct -> when (kind) {
        SearchIntent.Kind.NOVEL -> Route.Detail("novel", id)
        SearchIntent.Kind.AUTHOR -> Route.Author(id)
        else -> Route.Detail("illust", id)
    }

    is SearchIntent.Tag -> {
        recordHistory?.invoke(tag, SearchMode.TAG)
        Route.SearchResults(tag, "tag")
    }

    is SearchIntent.Series -> Route.Series(kind, seriesId, "")

    is SearchIntent.Pixivision -> Route.Pixivision(id)

    is SearchIntent.FanboxCreator -> Route.FanboxCreator(creatorId)

    is SearchIntent.FanboxPost -> Route.FanboxPost(postId)

    is SearchIntent.Text -> {
        recordHistory?.invoke(query, mode)
        Route.SearchResults(query, mode.key)
    }
}
