/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.store

/** Dock position for the viewer floating/fixed toolbar. */
enum class ViewerToolbarPosition(val key: String) {
    BOTTOM("bottom"),
    LEFT("left"),
    RIGHT("right"),
    TOP("top"),
    ;

    companion object {
        fun fromKey(key: String?): ViewerToolbarPosition =
            entries.firstOrNull { it.key == key } ?: BOTTOM
    }
}

/** Configurable action buttons shown in the illust and manga viewer toolbars. */
enum class ViewerToolbarAction(val key: String, val mangaOnly: Boolean = false) {
    FAVORITE("favorite"),
    DOWNLOAD("download"),
    DOWNLOAD_ALL("download_all"),
    COMMENTS("comments"),
    SHARE("share"),
    COPY_LINK("copy_link"),
    OPEN_BROWSER("open_browser"),
    VIEW_MODE("view_mode"),
    CANVAS_BG("canvas_bg"),
    DETAIL("detail"),
    MANGA_PAGES("manga_pages", mangaOnly = true),
    MANGA_SETTINGS("manga_settings", mangaOnly = true),
    ;

    companion object {
        const val MAX_ACTIONS = 6
        val DEFAULT_ILLUST_ACTIONS: List<ViewerToolbarAction> =
            listOf(FAVORITE, DOWNLOAD, COMMENTS, SHARE, DETAIL)
        val DEFAULT_MANGA_ACTIONS: List<ViewerToolbarAction> =
            listOf(FAVORITE, MANGA_PAGES, VIEW_MODE, DOWNLOAD, COMMENTS, MANGA_SETTINGS)
        val ILLUST_AVAILABLE_ACTIONS: List<ViewerToolbarAction> = entries.filterNot { it.mangaOnly }
        val MANGA_AVAILABLE_ACTIONS: List<ViewerToolbarAction> = entries.toList()

        fun fromKey(key: String?): ViewerToolbarAction? =
            entries.firstOrNull { it.key == key }

        fun decodeList(
            raw: String?,
            allowed: List<ViewerToolbarAction>,
            default: List<ViewerToolbarAction>,
        ): List<ViewerToolbarAction> {
            if (raw == null) return default
            if (raw.isEmpty()) return emptyList()
            val allowedSet = allowed.toSet()
            return raw.split(',')
                .mapNotNull { fromKey(it.trim()) }
                .filter { it in allowedSet }
                .distinct()
        }

        /** Old installs have no tray key. Also repair stale or incomplete lists after upgrades. */
        fun trayOrder(
            allowed: List<ViewerToolbarAction>,
            active: List<ViewerToolbarAction>,
            saved: List<ViewerToolbarAction>,
        ): List<ViewerToolbarAction> = (saved + allowed).distinct().filter { it in allowed && it !in active }

        fun encodeList(actions: List<ViewerToolbarAction>): String =
            actions.distinct().joinToString(",") { it.key }
    }
}
