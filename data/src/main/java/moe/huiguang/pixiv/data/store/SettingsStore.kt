/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.store

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.huiguang.pixiv.data.media.DownloadFolderRule
import moe.huiguang.pixiv.data.media.DownloadHistoryRecord
import moe.huiguang.pixiv.data.media.TrustedDownloadManifestEntry
import moe.huiguang.pixiv.data.media.VerifiedFileFingerprint
import moe.huiguang.pixiv.data.model.FanboxCurrency
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.NovelDetail
import moe.huiguang.pixiv.data.model.RecommendFilterConfig
import moe.huiguang.pixiv.data.model.RecommendQualityLevel
import moe.huiguang.pixiv.data.model.SearchAiFilter
import moe.huiguang.pixiv.data.model.SearchDateRange
import moe.huiguang.pixiv.data.model.SearchHistoryEntry
import moe.huiguang.pixiv.data.model.SearchMode
import moe.huiguang.pixiv.data.model.SearchRatingFilter
import moe.huiguang.pixiv.data.model.SearchSortOrder
import moe.huiguang.pixiv.data.model.normalizeHistoryTimestamp
import moe.huiguang.pixiv.data.net.DirectDohProvider
import moe.huiguang.pixiv.data.net.DirectNetworkConfig
import moe.huiguang.pixiv.data.net.FanboxApi
import moe.huiguang.pixiv.data.net.OAuthTokenResponse
import moe.huiguang.pixiv.data.net.Session
import moe.huiguang.pixiv.data.net.SessionHolder
import moe.huiguang.pixiv.data.net.StoredAccount
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationProvider
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationTargetLanguage
import moe.huiguang.pixiv.data.net.normalizeCookieHeader
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Bitmask selecting which work types open directly into immersive viewer/reader mode. */
object ImmersiveViewingMask {
    const val NONE = 0
    const val ILLUST = 1 shl 0
    const val MANGA = 1 shl 1
    const val NOVEL = 1 shl 2
    const val ALL = ILLUST or MANGA or NOVEL
}

/** Display languages the app ships with; `SYSTEM` follows the device locale. */
enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    SIMPLIFIED_CHINESE("zh-CN"),
    TRADITIONAL_CHINESE_HK("zh-HK"),
    ENGLISH("en"),
    JAPANESE("ja"),
    ARABIC("ar"),
    ;

    companion object {
        fun fromTag(tag: String?): AppLanguage =
            if (tag.isNullOrEmpty()) SYSTEM
            else entries.firstOrNull { it.tag.equals(tag, ignoreCase = true) } ?: SYSTEM
    }
}

/** Light / dark override; `SYSTEM` keeps following the OS. */
enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark"),
    ;

    companion object {
        fun fromKey(value: String?): ThemeMode =
            entries.firstOrNull { it.key == value } ?: SYSTEM
    }
}

/** Data source for the signed-in Home "Recommended" waterfall stream. */
enum class HomeRecommendSource(val key: String) {
    APP("app"),
    WEB("web"),
    ;

    companion object {
        fun fromKey(key: String?): HomeRecommendSource =
            entries.firstOrNull { it.key == key } ?: APP
    }
}

/** User-configurable maximum number of persisted browsing history entries. */
enum class BrowseHistoryLimit(val key: String, val maxEntries: Int?) {
    INCOGNITO("incognito", 0),
    LIMIT_30("30", 30),
    LIMIT_60("60", 60),
    LIMIT_120("120", 120),
    UNLIMITED("unlimited", null),
    ;

    val stepIndex: Int get() = ordinal
    val isIncognito: Boolean get() = this == INCOGNITO

    companion object {
        val DEFAULT = LIMIT_60

        fun fromKey(key: String?): BrowseHistoryLimit =
            entries.firstOrNull { it.key == key } ?: DEFAULT

        fun fromStepIndex(index: Int): BrowseHistoryLimit =
            entries[index.coerceIn(0, entries.lastIndex)]
    }
}

/** Reading layout direction for the dedicated manga viewer. */
enum class MangaReadingMode(val key: String) {
    VERTICAL_STRIP("vertical"),
    RTL_PAGER("rtl"),
    LTR_PAGER("ltr"),
    ;

    val isVertical: Boolean
        get() = this == VERTICAL_STRIP

    companion object {
        fun fromKey(key: String?, fallbackVertical: Boolean): MangaReadingMode =
            entries.firstOrNull { it.key == key }
                ?: if (fallbackVertical) VERTICAL_STRIP else RTL_PAGER
    }
}

/** Reader canvas palette; `SYSTEM` tracks the app light/dark theme. */
enum class PaperTheme(val key: String) {
    SYSTEM("system"),
    IVORY("ivory"),
    SAGE("sage"),
    DARK("dark"),
    ;

    companion object {
        fun fromKey(value: String?): PaperTheme =
            entries.firstOrNull { it.key == value } ?: SYSTEM
    }
}

/** Pure local script conversion mode for novel reader text. */
enum class ChineseScriptMode(val key: String) {
    ORIGINAL("original"),
    SIMPLIFIED("simplified"),
    TRADITIONAL("traditional"),
    ;

    companion object {
        fun fromKey(value: String?): ChineseScriptMode =
            entries.firstOrNull { it.key == value } ?: ORIGINAL
    }
}

enum class TagHeaderStyle(val key: String) {
    /** Original pre-Pixpedia layout (cover + tag + official translation + count + favorite chip). */
    CLASSIC_NO_PIXPEDIA("classic"),
    /** First Pixpedia integration layout before the Magazine Hero redesign. */
    COMPACT_PIXPEDIA("compact"),
    /** Ambient cover wash, unified action strip, horizontal disambiguation, expandable abstract. */
    MAGAZINE_HERO("magazine"),
    ;

    companion object {
        fun fromKey(value: String?): TagHeaderStyle =
            entries.firstOrNull { it.key == value } ?: MAGAZINE_HERO
    }
}

/** Typography font family choice for the novel reader. */
enum class ReaderFontFamily(val key: String) {
    SYSTEM("system"),
    SERIF("serif"),
    SANS_SERIF("sans_serif"),
    ;

    companion object {
        fun fromKey(value: String?): ReaderFontFamily =
            entries.firstOrNull { it.key == value } ?: SYSTEM
    }
}

/** Page-turn transition style used in paged novel reading mode. */
enum class ReaderPageAnimation(val key: String) {
    SLIDE("slide"),
    SIMULATION("simulation"),
    PARAGRAPH_WAVE("paragraph_wave"),
    COVER("cover"),
    ;

    companion object {
        fun fromKey(value: String?): ReaderPageAnimation =
            entries.firstOrNull { it.key == value } ?: SLIDE
    }
}

/** Per-category filtering policy configured under Settings -> Content -> Content Filter. */
enum class ContentFilterPolicy(val key: String) {
    FILTER("filter"),
    SHOW("show"),
    BLUR("blur"),
    ;

    companion object {
        fun fromKey(value: String?): ContentFilterPolicy? =
            entries.firstOrNull { it.key == value }
    }
}

/** Content warning badge types ordered by visual display priority: BLOCKED > R18G > R18 > AI. */
enum class ContentBadgeKind {
    R18G,
    R18,
    AI,
    BLOCKED,
}

/** Combined filtering & masking rules evaluated by feeds, cards, and detail screens. */
data class ContentFilter(
    val r18: ContentFilterPolicy = ContentFilterPolicy.SHOW,
    val r18g: ContentFilterPolicy = ContentFilterPolicy.SHOW,
    val ai: ContentFilterPolicy = ContentFilterPolicy.SHOW,
    val blockedTags: Set<String> = emptySet(),
) {
    private val normalizedBlockedTags: Set<String> =
        if (blockedTags.isEmpty()) emptySet()
        else blockedTags.mapTo(HashSet(blockedTags.size)) { it.trim().lowercase() }

    fun hasBlockedTag(tags: List<String>): Boolean =
        normalizedBlockedTags.isNotEmpty() && tags.any { it.trim().lowercase() in normalizedBlockedTags }

    fun shouldHide(xRestrict: Int, aiType: Int, tags: List<String> = emptyList()): Boolean =
        (xRestrict == 2 && r18g == ContentFilterPolicy.FILTER) ||
            (xRestrict == 1 && r18 == ContentFilterPolicy.FILTER) ||
            (aiType == 2 && ai == ContentFilterPolicy.FILTER) ||
            hasBlockedTag(tags)

    fun withoutBlockedTag(tag: String): ContentFilter {
        val target = tag.trim()
        if (target.isEmpty() || blockedTags.isEmpty()) return this
        val remaining = blockedTags.filterNot { it.trim().equals(target, ignoreCase = true) }.toSet()
        return if (remaining.size == blockedTags.size) this else copy(blockedTags = remaining)
    }

    fun shouldBlur(
        xRestrict: Int,
        aiType: Int,
        tags: List<String> = emptyList(),
        maskBlockedTags: Boolean = false,
    ): Boolean =
        (xRestrict == 2 && r18g == ContentFilterPolicy.BLUR) ||
            (xRestrict == 1 && r18 == ContentFilterPolicy.BLUR) ||
            (aiType == 2 && ai == ContentFilterPolicy.BLUR) ||
            (maskBlockedTags && hasBlockedTag(tags))

    /** Active warning badges sorted by priority: Blocked tag (when masked), R-18G, R-18, AI. */
    fun activeBadges(
        xRestrict: Int,
        aiType: Int,
        tags: List<String> = emptyList(),
        maskBlockedTags: Boolean = false,
    ): List<ContentBadgeKind> = buildList {
        if (maskBlockedTags && hasBlockedTag(tags)) add(ContentBadgeKind.BLOCKED)
        if (xRestrict == 2 && r18g != ContentFilterPolicy.FILTER) add(ContentBadgeKind.R18G)
        if (xRestrict == 1 && r18 != ContentFilterPolicy.FILTER) add(ContentBadgeKind.R18)
        if (aiType == 2 && ai != ContentFilterPolicy.FILTER) add(ContentBadgeKind.AI)
    }

    val allowR18Search: Boolean
        get() = r18 != ContentFilterPolicy.FILTER || r18g != ContentFilterPolicy.FILTER
}

/** Image quality tier aligned with Pixiv presets: square_medium (LOW), medium (MEDIUM), large (HIGH), original (ORIGINAL). */
enum class ImageQuality(val key: String) {
    LOW("low"),
    MEDIUM("medium"),
    HIGH("high"),
    ORIGINAL("original"),
    ;

    companion object {
        fun fromKey(value: String?, default: ImageQuality): ImageQuality =
            entries.firstOrNull { it.key == value } ?: default

        /** Waterfall and list cards forbid ORIGINAL to avoid decoding huge raw assets while scrolling. */
        fun coerceCardQuality(quality: ImageQuality): ImageQuality =
            if (quality == ORIGINAL) HIGH else quality
    }
}

/** Reader typography, persisted so the next novel opens with the same look. */
data class ReaderStyle(
    val fontSize: Int = 17,
    /** 300 / 400 / 500 / 700. */
    val weight: Int = 400,
    val indent: Boolean = true,
    val paperTheme: PaperTheme = PaperTheme.SYSTEM,
    val lineSpacing: Float = 1.9f,
    val paged: Boolean = false,
    val pageAnimation: ReaderPageAnimation = ReaderPageAnimation.SLIDE,
    val scriptMode: ChineseScriptMode = ChineseScriptMode.ORIGINAL,
    val fontFamily: ReaderFontFamily = ReaderFontFamily.SYSTEM,
    val paragraphSpacing: Int = 14,
    val horizontalMargin: Int = 24,
    val verticalMargin: Int = 16,
    val volumeKeyPaging: Boolean = false,
    val showRuby: Boolean = true,
)

/** Everything the UI needs to observe in one snapshot. */
data class SettingsState(
    val session: Session? = null,
    val sessionUserName: String = "",
    val accounts: List<StoredAccount> = emptyList(),
    val r18Filter: ContentFilterPolicy = ContentFilterPolicy.SHOW,
    val r18gFilter: ContentFilterPolicy = ContentFilterPolicy.SHOW,
    val aiFilter: ContentFilterPolicy = ContentFilterPolicy.SHOW,
    val recommendQuality: RecommendQualityLevel = RecommendQualityLevel.STANDARD,
    val hideBookmarkedInRecommend: Boolean = false,
    val showR18InRecommend: Boolean = false,
    val homeRecommendSource: HomeRecommendSource = HomeRecommendSource.APP,
    val waterfallQuality: ImageQuality = ImageQuality.LOW,
    val listQuality: ImageQuality = ImageQuality.MEDIUM,
    val detailQuality: ImageQuality = ImageQuality.MEDIUM,
    val illustViewerQuality: ImageQuality = ImageQuality.ORIGINAL,
    val mangaViewerQuality: ImageQuality = ImageQuality.HIGH,
    val mangaPreloadPages: Int = 0,
    val showFanboxEntry: Boolean = true,
    val legacySettingsLayout: Boolean = false,
    val touchHaptics: Boolean = true,
    val bottomBarScrollToTop: Boolean = true,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val contourGlow: Boolean = true,
    val sharedViewEnabled: Boolean = true,
    val leftHanded: Boolean = false,
    val welcomeAccepted: Boolean = false,
    val history: List<HistoryEntry> = emptyList(),
    val browseHistoryLimit: BrowseHistoryLimit = BrowseHistoryLimit.DEFAULT,
    val searchHistory: List<SearchHistoryEntry> = emptyList(),
    val favoriteTags: List<String> = emptyList(),
    val blockedTags: List<String> = emptyList(),
    val downloadTreeUri: String = "",
    val downloadScanTreeUri: String = "",
    val downloadNameFormat: String = "",
    val downloadAutoFolder: Boolean = true,
    val downloadFolderRule: DownloadFolderRule = DownloadFolderRule.BY_ARTIST_WORK,
    val downloadConcurrency: Int = 3,
    val downloadHistory: List<DownloadHistoryRecord> = emptyList(),
    val processTextEnabled: Boolean = true,
    val externalAppLinksEnabled: Boolean = true,
    val workShareFormat: String = "",
    val authorShareFormat: String = "",
    val tagShareFormat: String = "",
    val skippedUpdateTag: String = "",
    val viewerVertical: Boolean = true,
    val mangaViewerVertical: Boolean = true,
    val mangaReadingMode: MangaReadingMode = MangaReadingMode.VERTICAL_STRIP,
    val mangaPageGap: Boolean = false,
    val mangaDoublePage: Boolean = false,
    val mangaCoverSolo: Boolean = true,
    val mangaTapToTurn: Boolean = true,
    val mangaVolumeKeyPaging: Boolean = false,
    val mangaKeepScreenOn: Boolean = false,
    val mangaShowPageIndicator: Boolean = true,
    val mangaDimOverlay: Float = 0f,
    val developerModeEnabled: Boolean = false,
    val showFollowingAuthorWorks: Boolean = true,
    val notifFollowedYou: Boolean = true,
    val notifMyPixivApproved: Boolean = true,
    val notifFollowingWorks: Boolean = true,
    val notifSeriesUpdates: Boolean = true,
    val notifPixivision: Boolean = true,
    val notifFanboxFollowingPosts: Boolean = true,
    val notifDownload: Boolean = true,
    val notifAppUpdate: Boolean = true,
    val notifPollIntervalMinutes: Int = SettingsStore.DEFAULT_NOTIF_POLL_INTERVAL_MINUTES,
    val notifWifiOnly: Boolean = false,
    val notifQuietHours: Boolean = false,
    val autoFollowOnBookmark: Boolean = false,
    val autoDownloadOnBookmark: Boolean = false,
    val autoBookmarkOnDownload: Boolean = false,
    val defaultPrivateFollow: Boolean = false,
    val defaultPrivateBookmark: Boolean = false,
    val bookmarksWaterfall: Boolean = false,
    val bookmarksCategoryMask: Int = 7,
    val homeRecommendedFilter: Int = 7,
    val homeRankingTab: Int = 0,
    val homeFollowingFilter: Int = 7,
    val homeBookmarksFilter: Int = 7,
    val homeBookmarkPrivate: Boolean = false,
    val searchSortOrder: SearchSortOrder = SearchSortOrder.NEWEST,
    val searchRatingFilter: SearchRatingFilter = SearchRatingFilter.ALL,
    val searchDateRange: SearchDateRange = SearchDateRange.ALL,
    val searchAiFilter: SearchAiFilter = SearchAiFilter.ALL,
    val searchMinBookmarks: Int = 0,
    val searchHistoryFilter: Int = 0,
    val historyFilter: Int = 0,
    val historySortAscending: Boolean = false,
    val downloadHistoryFilter: Int = 0,
    val translationProvider: TranslationProvider = TranslationProvider.OFF,
    val translationTargetLanguage: TranslationTargetLanguage = TranslationTargetLanguage.FOLLOW_APP,
    val translationProfiles: List<TranslationProfile> = emptyList(),
    val activeProfileId: String = "",
    val translationLlmBaseUrl: String = "",
    val translationLlmApiKey: String = "",
    val translationLlmModel: String = "",
    val translationLlmPrompt: String = "",
    val translationNovelEngine: TranslationProvider = TranslationProvider.CUSTOM_LLM,
    val translationTitleEngine: TranslationProvider = TranslationProvider.GOOGLE,
    val translationCaptionEngine: TranslationProvider = TranslationProvider.GOOGLE,
    val translationTagEngine: TranslationProvider = TranslationProvider.GOOGLE,
    val translationPixpediaEngine: TranslationProvider = TranslationProvider.GOOGLE,
    val translationAuthorEngine: TranslationProvider = TranslationProvider.GOOGLE,
    val translationSeriesEngine: TranslationProvider = TranslationProvider.GOOGLE,
    val translationCommentEngine: TranslationProvider = TranslationProvider.GOOGLE,
    val translateNovelTitle: Boolean = false,
    val autoTranslate: Boolean = false,
    val preferPixivOfficialTranslation: Boolean = true,
    val translationFallback: TranslationProvider = TranslationProvider.OFF,
    val immersiveViewingMask: Int = ImmersiveViewingMask.NONE,
    val viewerToolbarNonImmersive: Boolean = false,
    val viewerToolbarPosition: ViewerToolbarPosition = ViewerToolbarPosition.BOTTOM,
    val viewerTrayOrder: List<ViewerToolbarAction> = emptyList(),
    val viewerToolbarActions: List<ViewerToolbarAction> = ViewerToolbarAction.DEFAULT_ILLUST_ACTIONS,
    val mangaTrayOrder: List<ViewerToolbarAction> = emptyList(),
    val mangaToolbarActions: List<ViewerToolbarAction> = ViewerToolbarAction.DEFAULT_MANGA_ACTIONS,
    val webdavServerUrl: String = "",
    val webdavUsername: String = "",
    val webdavPassword: String = "",
    val webdavRemoteDir: String = SettingsStore.DEFAULT_WEBDAV_REMOTE_DIR,
    val webdavPassphrase: String = "",
    val webdavEncryptAll: Boolean = true,
    val webdavSyncAccounts: Boolean = false,
    val webdavLastSyncAt: Long = 0L,
    val webdavLastSyncSummary: String = "",
    val tagHeaderStyle: TagHeaderStyle = TagHeaderStyle.MAGAZINE_HERO,
    val directAccessEnabled: Boolean = false,
    val directAutoYieldOnVpn: Boolean = true,
    val directSniBypass: Boolean = true,
    val directDohProvider: DirectDohProvider = DirectDohProvider.DNSPOD,
    val directCustomDohUrl: String = "",
    val directImageMirrorHost: String = "",
    val directCustomHostsRaw: String = "",
    val hasFanboxSession: Boolean = false,
    val fanboxMergePixivFollowing: Boolean = true,
    val fanboxShowRecommended: Boolean = true,
    val fanboxHideR18: Boolean = false,
    val fanboxShowPostComments: Boolean = true,
    val fanboxCurrencyConvertEnabled: Boolean = false,
    val fanboxTargetCurrency: FanboxCurrency = FanboxCurrency.CNY,
    val fanboxFxDate: String = "",
    val fanboxFxFetchedAtMs: Long = 0L,
    val fanboxFxRatesJson: String = "",
    val fanboxFxSource: String = "",
    val fanboxSearchHistory: List<String> = emptyList(),
    val fanboxHistory: List<HistoryEntry> = emptyList(),
    val reader: ReaderStyle = ReaderStyle(),
) {
    val immersiveViewing: Boolean
        get() = immersiveViewingMask != ImmersiveViewingMask.NONE

    fun isImmersiveFor(kind: String): Boolean = when (kind) {
        "novel" -> (immersiveViewingMask and ImmersiveViewingMask.NOVEL) != 0
        "manga" -> (immersiveViewingMask and ImmersiveViewingMask.MANGA) != 0
        else -> (immersiveViewingMask and ImmersiveViewingMask.ILLUST) != 0
    }

    val translationConfig: TranslationConfig
        get() = TranslationConfig(
            provider = translationProvider,
            targetLanguage = translationTargetLanguage,
            llmBaseUrl = translationLlmBaseUrl,
            llmApiKey = translationLlmApiKey,
            llmModel = translationLlmModel,
            llmSystemPrompt = translationLlmPrompt,
            autoTranslate = autoTranslate,
            preferPixivOfficial = preferPixivOfficialTranslation,
            fallbackProvider = translationFallback,
            novelEngine = translationNovelEngine,
            titleEngine = translationTitleEngine,
            captionEngine = translationCaptionEngine,
            tagEngine = translationTagEngine,
            pixpediaEngine = translationPixpediaEngine,
            authorEngine = translationAuthorEngine,
            seriesEngine = translationSeriesEngine,
            commentEngine = translationCommentEngine,
            translateNovelTitle = translateNovelTitle,
        )
    val activeAccount: StoredAccount?
        get() = session?.userId?.let { uid -> accounts.firstOrNull { it.userId == uid } }
    val revealR18: Boolean get() = r18Filter == ContentFilterPolicy.SHOW
    val contentFilter: ContentFilter
        get() = ContentFilter(
            r18 = r18Filter,
            r18g = r18gFilter,
            ai = aiFilter,
            blockedTags = blockedTags.toSet(),
        )
    val recommendFilter: RecommendFilterConfig
        get() = RecommendFilterConfig(level = recommendQuality, hideBookmarked = hideBookmarkedInRecommend)
    val anyPixivNotificationEnabled: Boolean
        get() = notifFollowedYou || notifMyPixivApproved || notifFollowingWorks || notifSeriesUpdates || notifPixivision || notifFanboxFollowingPosts
    val requiresSignedInNotificationPoll: Boolean
        get() = notifFollowedYou || notifMyPixivApproved || notifFollowingWorks || notifSeriesUpdates
    val requiresFanboxNotificationPoll: Boolean
        get() = notifFanboxFollowingPosts
    val excessHistoryCount: Int
        get() {
            val cap = browseHistoryLimit.maxEntries
            return if (cap != null && cap > 0) (history.size - cap).coerceAtLeast(0) else 0
        }
    val excessFanboxHistoryCount: Int
        get() {
            val cap = browseHistoryLimit.maxEntries
            return if (cap != null && cap > 0) (fanboxHistory.size - cap).coerceAtLeast(0) else 0
        }
    val directNetworkConfig: DirectNetworkConfig
        get() = DirectNetworkConfig(
            enabled = directAccessEnabled,
            autoYieldOnVpn = directAutoYieldOnVpn,
            sniBypassEnabled = directSniBypass,
            dohProvider = directDohProvider,
            customDohUrl = directCustomDohUrl,
            imageMirrorHost = directImageMirrorHost,
            customHostsRaw = directCustomHostsRaw,
        )
}

/**
 * Persisted session, browsing preferences and lookup history.
 *
 * Stores OAuth2 tokens (and legacy session cookies if present) — never the
 * account password, which is only entered in the user's system browser.
 */
class SettingsStore(private val store: KeyValueStore) {

    private val _state = MutableStateFlow(load().let { legacy ->
        val raw = store.getString(PROFILE_STORE_KEY)
        when {
            raw != null -> runCatching {
                legacy.restoreProfiles(raw) { restored ->
                    store.putString(KEY_TRANSLATION_LLM_PROMPT, restored.translationLlmPrompt)
                    persistProfiles(restored)
                }
            }.getOrElse { legacy }
            legacy.translationLlmBaseUrl.isBlank() && legacy.translationLlmApiKey.isBlank() &&
                legacy.translationLlmModel.isBlank() -> legacy
            else -> {
                val first = TranslationProfile("legacy", legacy.translationLlmModel.ifBlank { "API 1" },
                    legacy.translationLlmBaseUrl, legacy.translationLlmModel, legacy.translationLlmApiKey)
                val migrated = legacy.withProfiles(listOf(first), first.id)
                if (persistProfiles(migrated)) migrated else legacy
            }
        }
    })

    private fun persistProfiles(next: SettingsState): Boolean {
        val raw = next.encodeProfiles()
        store.putString(PROFILE_STORE_KEY, raw)
        return store.getString(PROFILE_STORE_KEY) == raw
    }

    private fun publishProfiles(profiles: List<TranslationProfile>, selected: String): Boolean {
        val next = current.withProfiles(profiles, selected)
        if (!persistProfiles(next)) return false
        _state.value = next
        for (key in listOf("translationLlmBaseUrl", "translationLlmModel")) preferenceTimes.touch(key)
        return true
    }

    @Synchronized
    fun saveProfile(draft: TranslationProfile): Boolean {
        val profiles = current.translationProfiles
        val profile = draft.copy(id = draft.id.ifEmpty { java.util.UUID.randomUUID().toString() },
            name = draft.name.trim(), baseUrl = draft.baseUrl.trim(), model = draft.model.trim(),
            apiKey = draft.apiKey.trim())
        if (profile.name.isEmpty() || profiles.any { it.id != profile.id && it.name.equals(profile.name, true) }) return false
        if (draft.id.isNotEmpty() && profiles.none { it.id == draft.id }) return false
        val next = if (draft.id.isEmpty()) profiles + profile else profiles.map { if (it.id == profile.id) profile else it }
        return publishProfiles(next, profile.id)
    }

    @Synchronized
    fun selectProfile(id: String): Boolean = current.translationProfiles.any { it.id == id } &&
        publishProfiles(current.translationProfiles, id)

    @Synchronized
    fun deleteProfile(id: String): Boolean {
        val remaining = current.translationProfiles.filterNot { it.id == id }
        if (remaining.size == current.translationProfiles.size) return false
        val selected = if (id == current.activeProfileId) remaining.firstOrNull()?.id.orEmpty() else current.activeProfileId
        if (!publishProfiles(remaining, selected)) return false
        if (remaining.none { it.id == "legacy" }) {
            listOf(KEY_TRANSLATION_LLM_API_KEY, KEY_TRANSLATION_LLM_MODEL, KEY_TRANSLATION_LLM_BASE_URL).forEach(store::remove)
        }
        return true
    }
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    val current: SettingsState get() = _state.value

    @Volatile
    var onSessionInvalidated: ((String?) -> Unit)? = null

    init {
        publishSession(_state.value.session)
        SessionHolder.onTokensRefreshed = null
        SessionHolder.onOAuthTokenResponse = { tokens ->
            saveOAuthAccount(tokens)
        }
        SessionHolder.onOAuthInvalidated = {
            invalidateActiveSession()
        }
    }

    // --------------------------------------------------------------- session

    fun saveSession(cookie: String, userId: String) {
        val prevUid = _state.value.session?.userId
        val existing = _state.value.accounts.firstOrNull { it.userId == userId }
        val updatedAccount = (existing ?: StoredAccount(userId = userId)).copy(
            cookie = cookie,
            accessToken = "",
            refreshToken = "",
            expiresAtMillis = 0L,
        )
        val nextAccounts = upsertAccount(_state.value.accounts, updatedAccount)
        persistAccounts(nextAccounts)
        persistActiveSessionKeys(updatedAccount)
        val next = updatedAccount.toSession()
        publishSession(next)
        _state.value = _state.value.copy(
            session = next,
            sessionUserName = updatedAccount.name,
            accounts = nextAccounts,
            history = if (prevUid != next.userId) loadHistoryFor(next.userId) else _state.value.history,
        )
    }

    fun saveOAuthSession(
        accessToken: String,
        refreshToken: String,
        expiresAtMillis: Long,
        userId: String,
    ) {
        saveOAuthAccount(
            OAuthTokenResponse(
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresInSeconds = ((expiresAtMillis - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L),
                expiresAtMillis = expiresAtMillis,
                userId = userId,
            ),
        )
    }

    /**
     * Upserts an OAuth2 account into [SettingsState.accounts] and activates it,
     * preserving any previously known profile metadata omitted by a partial refresh.
     */
    fun saveOAuthAccount(tokens: OAuthTokenResponse) {
        val prevUid = _state.value.session?.userId
        val existing = _state.value.accounts.firstOrNull { it.userId == tokens.userId }
        val resolvedName = tokens.userName.trim().ifEmpty { existing?.name.orEmpty() }
        val resolvedAccount = tokens.userAccount.trim().ifEmpty { existing?.account.orEmpty() }
        val resolvedMail = tokens.mailAddress.trim().ifEmpty { existing?.mailAddress.orEmpty() }
        val resolvedAvatar = tokens.avatarUrl.trim().ifEmpty { existing?.avatarUrl.orEmpty() }
        val resolvedBackground = existing?.backgroundUrl.orEmpty()
        val metadataSynced = tokens.hasUserMetadata || existing?.metadataSynced == true
        val updatedAccount = StoredAccount(
            userId = tokens.userId,
            cookie = existing?.cookie.orEmpty(),
            accessToken = tokens.accessToken,
            refreshToken = tokens.refreshToken,
            expiresAtMillis = tokens.expiresAtMillis,
            name = resolvedName,
            account = resolvedAccount,
            mailAddress = resolvedMail,
            avatarUrl = resolvedAvatar,
            backgroundUrl = resolvedBackground,
            isPremium = if (tokens.hasUserMetadata) tokens.isPremium else (existing?.isPremium ?: false),
            xRestrict = if (tokens.hasUserMetadata) tokens.xRestrict else (existing?.xRestrict ?: 0),
            isMailAuthorized = if (tokens.hasUserMetadata) tokens.isMailAuthorized else (existing?.isMailAuthorized ?: false),
            metadataSynced = metadataSynced,
        )
        store.remove(KEY_PENDING_PKCE_VERIFIER)
        val nextAccounts = upsertAccount(_state.value.accounts, updatedAccount)
        persistAccounts(nextAccounts)
        persistActiveSessionKeys(updatedAccount)
        val next = updatedAccount.toSession()
        publishSession(next)
        _state.value = _state.value.copy(
            session = next,
            sessionUserName = updatedAccount.name,
            accounts = nextAccounts,
            history = if (prevUid != next.userId) loadHistoryFor(next.userId) else _state.value.history,
        )
    }

    fun savePendingPkceVerifier(verifier: String) {
        store.putString(KEY_PENDING_PKCE_VERIFIER, verifier)
    }

    fun peekPendingPkceVerifier(): String? =
        store.getString(KEY_PENDING_PKCE_VERIFIER)?.takeIf { it.isNotBlank() }

    fun clearPendingPkceVerifier() {
        store.remove(KEY_PENDING_PKCE_VERIFIER)
    }

    fun setSessionUserName(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val activeUid = _state.value.session?.userId
        if (activeUid != null) {
            updateAccountProfile(userId = activeUid, name = trimmed)
        } else if (trimmed != _state.value.sessionUserName) {
            store.putString(KEY_USER_NAME, trimmed)
            _state.value = _state.value.copy(sessionUserName = trimmed)
        }
    }

    /**
     * Updates cached display metadata (nickname, avatar, handle, cover) for a stored account.
     * Passing `backgroundUrl = null` preserves the existing cover URL, while `""` clears it.
     */
    fun updateAccountProfile(
        userId: String,
        name: String = "",
        avatarUrl: String = "",
        account: String = "",
        backgroundUrl: String? = null,
    ) {
        val cleanName = name.trim()
        val cleanAvatar = avatarUrl.trim()
        val cleanAccount = account.trim()
        val cleanBackground = backgroundUrl?.trim()
        if (cleanName.isEmpty() && cleanAvatar.isEmpty() && cleanAccount.isEmpty() && cleanBackground == null) return

        val currentAccounts = _state.value.accounts
        val index = currentAccounts.indexOfFirst { it.userId == userId }
        if (index < 0) {
            if (userId == _state.value.session?.userId && cleanName.isNotEmpty() && cleanName != _state.value.sessionUserName) {
                store.putString(KEY_USER_NAME, cleanName)
                _state.value = _state.value.copy(sessionUserName = cleanName)
            }
            return
        }
        val existing = currentAccounts[index]
        val updated = existing.copy(
            name = cleanName.ifEmpty { existing.name },
            avatarUrl = cleanAvatar.ifEmpty { existing.avatarUrl },
            account = cleanAccount.ifEmpty { existing.account },
            backgroundUrl = cleanBackground ?: existing.backgroundUrl,
        )
        if (updated == existing && (userId != _state.value.session?.userId || updated.name == _state.value.sessionUserName)) {
            return
        }
        val nextAccounts = currentAccounts.toMutableList().apply { set(index, updated) }
        persistAccounts(nextAccounts)
        val isActive = userId == _state.value.session?.userId
        if (isActive && updated.name.isNotEmpty()) {
            store.putString(KEY_USER_NAME, updated.name)
        }
        _state.value = _state.value.copy(
            accounts = nextAccounts,
            sessionUserName = if (isActive) updated.name else _state.value.sessionUserName,
        )
    }

    /**
     * Switches the active session to a previously saved account in [SettingsState.accounts].
     * Returns `true` when the active account actually changed.
     */
    fun switchAccount(userId: String): Boolean {
        val target = _state.value.accounts.firstOrNull { it.userId == userId } ?: return false
        if (_state.value.session?.userId == userId) return false
        persistActiveSessionKeys(target)
        clearNotificationBaselines()
        val nextSession = target.toSession()
        publishSession(nextSession)
        _state.value = _state.value.copy(
            session = nextSession,
            sessionUserName = target.name,
            history = loadHistoryFor(nextSession.userId),
        )
        return true
    }

    /**
     * Removes [userId] from [SettingsState.accounts].
     *
     * When removing the currently active account, activates the first remaining
     * saved account if any exist, otherwise clears the session back to guest mode.
     * Returns `true` if the account existed and was removed.
     */
    fun removeAccount(userId: String): Boolean {
        val currentAccounts = _state.value.accounts
        if (currentAccounts.none { it.userId == userId }) return false
        removeHistoryFor(userId)
        val nextAccounts = currentAccounts.filterNot { it.userId == userId }
        persistAccounts(nextAccounts)
        val removingActive = _state.value.session?.userId == userId
        if (!removingActive) {
            _state.value = _state.value.copy(accounts = nextAccounts)
            return true
        }
        val fallback = nextAccounts.firstOrNull()
        clearNotificationBaselines()
        if (fallback != null) {
            persistActiveSessionKeys(fallback)
            val nextSession = fallback.toSession()
            publishSession(nextSession)
            _state.value = _state.value.copy(
                session = nextSession,
                sessionUserName = fallback.name,
                accounts = nextAccounts,
                history = loadHistoryFor(nextSession.userId),
            )
        } else {
            if (_state.value.hasFanboxSession) {
                clearFanboxHistory()
            }
            clearActiveSessionKeys()
            clearFanboxCookie()
            publishSession(null)
            _state.value = _state.value.copy(
                session = null,
                sessionUserName = "",
                accounts = emptyList(),
                history = loadHistoryFor(null),
            )
        }
        return true
    }

    /**
     * Called when the active OAuth2 refresh token is rejected with `invalid_grant`.
     * Drops only the expired active account and falls back to guest mode without
     * silently switching to another saved account, then triggers [onSessionInvalidated].
     */
    fun invalidateActiveSession() {
        val activeUid = _state.value.session?.userId
        val nextAccounts = if (activeUid != null) {
            _state.value.accounts.filterNot { it.userId == activeUid }
        } else {
            _state.value.accounts
        }
        persistAccounts(nextAccounts)
        clearActiveSessionKeys()
        if (nextAccounts.isEmpty()) {
            if (_state.value.hasFanboxSession) {
                clearFanboxHistory()
            }
            clearFanboxCookie()
        }
        clearNotificationBaselines()
        publishSession(null)
        _state.value = _state.value.copy(
            session = null,
            sessionUserName = "",
            accounts = nextAccounts,
            history = loadHistoryFor(null),
        )
        if (!activeUid.isNullOrBlank()) {
            removeHistoryFor(activeUid)
        }
        onSessionInvalidated?.invoke(activeUid)
    }

    /** Clears all stored accounts and active session credentials. */
    fun logout() {
        val uidsToClear = buildSet {
            _state.value.session?.userId?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
            _state.value.accounts.forEach { acct ->
                acct.userId.trim().takeIf { it.isNotEmpty() }?.let(::add)
            }
        }
        uidsToClear.forEach(::removeHistoryFor)
        if (_state.value.hasFanboxSession) {
            clearFanboxHistory()
        }
        store.remove(KEY_ACCOUNTS)
        clearActiveSessionKeys()
        clearFanboxCookie()
        clearNotificationBaselines()
        publishSession(null)
        _state.value = _state.value.copy(
            session = null,
            sessionUserName = "",
            accounts = emptyList(),
            history = loadHistoryFor(null),
        )
    }

    /**
     * Attaches or replaces a supplemental web `PHPSESSID` cookie on an existing account
     * without disturbing its OAuth2 tokens (used for dual-API R-18 Home recommendations).
     */
    @Synchronized
    fun saveSupplementalWebCookie(userId: String, rawCookie: String): Boolean {
        val normalized = normalizeCookieHeader(rawCookie).takeIf { it.isNotBlank() } ?: return false
        val existing = _state.value.accounts.firstOrNull { it.userId == userId } ?: return false
        val updated = existing.copy(cookie = normalized)
        val nextAccounts = upsertAccount(_state.value.accounts, updated)
        persistAccounts(nextAccounts)
        if (_state.value.session?.userId == userId) {
            persistActiveSessionKeys(updated)
            val nextSession = updated.toSession()
            publishSession(nextSession)
            _state.value = _state.value.copy(
                session = nextSession,
                accounts = nextAccounts,
            )
        } else {
            _state.value = _state.value.copy(accounts = nextAccounts)
        }
        return true
    }

    /**
     * Clears only the supplemental web cookie on an OAuth2 account, keeping the OAuth2
     * session active. Refuses to clear cookie-only accounts so they are never signed out.
     */
    @Synchronized
    fun clearSupplementalWebCookie(userId: String): Boolean {
        val existing = _state.value.accounts.firstOrNull { it.userId == userId } ?: return false
        if (!existing.isOAuth) return false
        val updated = existing.copy(cookie = "")
        val nextAccounts = upsertAccount(_state.value.accounts, updated)
        persistAccounts(nextAccounts)
        if (_state.value.session?.userId == userId) {
            persistActiveSessionKeys(updated)
            val nextSession = updated.toSession()
            publishSession(nextSession)
            store.putBoolean(KEY_SHOW_R18_IN_RECOMMEND, false)
            store.putString(KEY_HOME_RECOMMEND_SOURCE, HomeRecommendSource.APP.key)
            _state.value = _state.value.copy(
                session = nextSession,
                accounts = nextAccounts,
                showR18InRecommend = false,
                homeRecommendSource = HomeRecommendSource.APP,
            )
        } else {
            _state.value = _state.value.copy(accounts = nextAccounts)
        }
        return true
    }

    @Synchronized
    fun setShowR18InRecommend(enabled: Boolean) {
        store.putBoolean(KEY_SHOW_R18_IN_RECOMMEND, enabled)
        updatePreference("showR18InRecommend", _state.value.copy(showR18InRecommend = enabled))
    }

    @Synchronized
    fun setHomeRecommendSource(source: HomeRecommendSource) {
        store.putString(KEY_HOME_RECOMMEND_SOURCE, source.key)
        updatePreference("homeRecommendSource", _state.value.copy(homeRecommendSource = source))
    }

    // ---------------------------------------------------------------- fanbox

    fun peekFanboxCookie(): String? =
        store.getString(KEY_FANBOX_SESSION_COOKIE)?.takeIf { it.isNotBlank() }

    @Synchronized
    fun saveFanboxCookie(raw: String): Boolean {
        val normalized = FanboxApi.normalizeSessionCookieInput(raw)
        if (normalized.isBlank()) return false
        store.putString(KEY_FANBOX_SESSION_COOKIE, normalized)
        val saved = store.getString(KEY_FANBOX_SESSION_COOKIE) == normalized
        if (saved) {
            _state.value = _state.value.copy(hasFanboxSession = true)
        }
        return saved
    }

    @Synchronized
    fun clearFanboxCookie() {
        store.remove(KEY_FANBOX_SESSION_COOKIE)
        _state.value = _state.value.copy(hasFanboxSession = false)
    }

    fun setFanboxMergePixivFollowing(enabled: Boolean) {
        store.putBoolean(KEY_FANBOX_MERGE_PIXIV_FOLLOWING, enabled)
        updatePreference("fanboxMergePixivFollowing", _state.value.copy(fanboxMergePixivFollowing = enabled))
    }

    fun setFanboxShowRecommended(enabled: Boolean) {
        store.putBoolean(KEY_FANBOX_SHOW_RECOMMENDED, enabled)
        updatePreference("fanboxShowRecommended", _state.value.copy(fanboxShowRecommended = enabled))
    }

    fun setFanboxHideR18(enabled: Boolean) {
        store.putBoolean(KEY_FANBOX_HIDE_R18, enabled)
        updatePreference("fanboxHideR18", _state.value.copy(fanboxHideR18 = enabled))
    }

    fun setFanboxShowPostComments(enabled: Boolean) {
        store.putBoolean(KEY_FANBOX_SHOW_POST_COMMENTS, enabled)
        updatePreference("fanboxShowPostComments", _state.value.copy(fanboxShowPostComments = enabled))
    }

    fun setFanboxCurrencyConvertEnabled(enabled: Boolean) {
        store.putBoolean(KEY_FANBOX_CURRENCY_CONVERT_ENABLED, enabled)
        updatePreference("fanboxCurrencyConvertEnabled", _state.value.copy(fanboxCurrencyConvertEnabled = enabled))
    }

    fun setFanboxTargetCurrency(currency: FanboxCurrency) {
        store.putString(KEY_FANBOX_TARGET_CURRENCY, currency.code)
        updatePreference("fanboxTargetCurrency", _state.value.copy(fanboxTargetCurrency = currency))
    }

    fun saveFanboxFxCache(
        dateLabel: String,
        fetchedAtMs: Long,
        ratesJson: String,
        source: String,
    ) {
        store.putString(KEY_FANBOX_FX_DATE, dateLabel)
        store.putString(KEY_FANBOX_FX_FETCHED_AT_MS, fetchedAtMs.toString())
        store.putString(KEY_FANBOX_FX_RATES_JSON, ratesJson)
        store.putString(KEY_FANBOX_FX_SOURCE, source)
        _state.value = _state.value.copy(
            fanboxFxDate = dateLabel,
            fanboxFxFetchedAtMs = fetchedAtMs,
            fanboxFxRatesJson = ratesJson,
            fanboxFxSource = source,
        )
    }

    fun clearFanboxFxCache() {
        store.remove(KEY_FANBOX_FX_DATE)
        store.remove(KEY_FANBOX_FX_FETCHED_AT_MS)
        store.remove(KEY_FANBOX_FX_RATES_JSON)
        store.remove(KEY_FANBOX_FX_SOURCE)
        _state.value = _state.value.copy(
            fanboxFxDate = "",
            fanboxFxFetchedAtMs = 0L,
            fanboxFxRatesJson = "",
            fanboxFxSource = "",
        )
    }

    fun addFanboxSearchHistory(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        val next = (listOf(clean) + _state.value.fanboxSearchHistory.filterNot { it.equals(clean, ignoreCase = true) })
            .take(MAX_FANBOX_SEARCH_HISTORY)
        persistFanboxSearchHistory(next)
        _state.value = _state.value.copy(fanboxSearchHistory = next)
    }

    fun removeFanboxSearchHistory(query: String) {
        val next = _state.value.fanboxSearchHistory.filterNot { it == query }
        persistFanboxSearchHistory(next)
        _state.value = _state.value.copy(fanboxSearchHistory = next)
    }

    fun clearFanboxSearchHistory() {
        store.remove(KEY_FANBOX_SEARCH_HISTORY)
        _state.value = _state.value.copy(fanboxSearchHistory = emptyList())
    }

    /** Newest first, de-duplicated by (pid, kind), isolated from Pixiv browsing history. */
    fun addFanboxHistory(entry: HistoryEntry) {
        if (entry.pid.isBlank() || entry.title.isBlank()) return
        val limit = _state.value.browseHistoryLimit
        if (limit.isIncognito) return
        val resolvedAt = normalizeHistoryTimestamp(entry.at).let {
            if (it > 0L) it else System.currentTimeMillis()
        }
        val normalized = entry.copy(at = resolvedAt)
        val combined = listOf(normalized) + _state.value.fanboxHistory.filterNot {
            it.pid == normalized.pid && it.kind == normalized.kind
        }
        val cap = limit.maxEntries
        val effectiveCap = cap?.let { maxOf(it, _state.value.fanboxHistory.size) }
        val next = if (effectiveCap != null) combined.take(effectiveCap) else combined
        store.putString(KEY_FANBOX_HISTORY, encodeHistory(next))
        _state.value = _state.value.copy(fanboxHistory = next)
    }

    fun removeFanboxHistory(pid: String, kind: String) {
        val next = _state.value.fanboxHistory.filterNot { it.pid == pid && it.kind == kind }
        if (next.isEmpty()) store.remove(KEY_FANBOX_HISTORY)
        else store.putString(KEY_FANBOX_HISTORY, encodeHistory(next))
        _state.value = _state.value.copy(fanboxHistory = next)
    }

    fun clearFanboxHistory() {
        store.remove(KEY_FANBOX_HISTORY)
        _state.value = _state.value.copy(fanboxHistory = emptyList())
    }

    fun exportSyncFanboxHistory(): Pair<List<HistoryEntry>, List<String>> =
        _state.value.fanboxHistory to _state.value.fanboxSearchHistory

    fun applySyncFanboxHistory(
        history: List<HistoryEntry>,
        searchHistory: List<String>,
        merge: Boolean,
    ) {
        val nextHistory = mergeHistoryEntries(
            incoming = history,
            existing = _state.value.fanboxHistory,
            merge = merge,
        )
        val nextSearch = (if (merge) searchHistory + _state.value.fanboxSearchHistory else searchHistory)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .take(MAX_FANBOX_SEARCH_HISTORY)
        if (nextHistory.isEmpty()) store.remove(KEY_FANBOX_HISTORY)
        else store.putString(KEY_FANBOX_HISTORY, encodeHistory(nextHistory))
        if (nextSearch.isEmpty()) store.remove(KEY_FANBOX_SEARCH_HISTORY)
        else persistFanboxSearchHistory(nextSearch)
        _state.value = _state.value.copy(
            fanboxHistory = nextHistory,
            fanboxSearchHistory = nextSearch,
        )
    }

    private fun persistFanboxSearchHistory(list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        store.putString(KEY_FANBOX_SEARCH_HISTORY, arr.toString())
    }

    private fun loadFanboxSearchHistory(): List<String> {
        val raw = store.getString(KEY_FANBOX_SEARCH_HISTORY).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i, "").trim()
                    if (item.isNotEmpty()) add(item)
                }
            }.take(MAX_FANBOX_SEARCH_HISTORY)
        }.getOrElse { emptyList() }
    }

    private fun upsertAccount(list: List<StoredAccount>, account: StoredAccount): List<StoredAccount> {
        val existingIdx = list.indexOfFirst { it.userId == account.userId }
        return if (existingIdx >= 0) {
            list.toMutableList().apply { set(existingIdx, account) }
        } else {
            list + account
        }
    }

    private fun persistActiveSessionKeys(account: StoredAccount) {
        store.putString(KEY_USER_ID, account.userId)
        if (account.name.isNotEmpty()) {
            store.putString(KEY_USER_NAME, account.name)
        } else {
            store.remove(KEY_USER_NAME)
        }
        if (account.isOAuth) {
            if (account.cookie.isNotEmpty()) {
                store.putString(KEY_COOKIE, account.cookie)
            } else {
                store.remove(KEY_COOKIE)
            }
            store.putString(KEY_OAUTH_ACCESS_TOKEN, account.accessToken)
            store.putString(KEY_OAUTH_REFRESH_TOKEN, account.refreshToken)
            store.putString(KEY_OAUTH_EXPIRES_AT, account.expiresAtMillis.toString())
        } else {
            store.remove(KEY_OAUTH_ACCESS_TOKEN)
            store.remove(KEY_OAUTH_REFRESH_TOKEN)
            store.remove(KEY_OAUTH_EXPIRES_AT)
            if (account.cookie.isNotEmpty()) {
                store.putString(KEY_COOKIE, account.cookie)
            } else {
                store.remove(KEY_COOKIE)
            }
        }
    }

    private fun clearActiveSessionKeys() {
        store.remove(KEY_COOKIE)
        store.remove(KEY_OAUTH_ACCESS_TOKEN)
        store.remove(KEY_OAUTH_REFRESH_TOKEN)
        store.remove(KEY_OAUTH_EXPIRES_AT)
        store.remove(KEY_PENDING_PKCE_VERIFIER)
        store.remove(KEY_USER_ID)
        store.remove(KEY_USER_NAME)
    }

    private fun persistAccounts(accounts: List<StoredAccount>) {
        if (accounts.isEmpty()) {
            store.remove(KEY_ACCOUNTS)
        } else {
            store.putString(KEY_ACCOUNTS, encodeAccounts(accounts))
        }
    }

    private fun publishSession(session: Session?) {
        SessionHolder.cookie = session?.cookie?.takeIf { it.isNotBlank() }
        SessionHolder.accessToken = session?.accessToken?.takeIf { it.isNotBlank() }
        SessionHolder.refreshToken = session?.refreshToken?.takeIf { it.isNotBlank() }
        SessionHolder.expiresAtMillis = session?.expiresAtMillis ?: 0L
        SessionHolder.userId = session?.userId?.takeIf { it.isNotBlank() }
    }

    // ------------------------------------------------------------ preference

    fun setRevealR18(value: Boolean) {
        setR18Filter(if (value) ContentFilterPolicy.SHOW else ContentFilterPolicy.BLUR)
    }

    @Synchronized
    fun setR18Filter(policy: ContentFilterPolicy) {
        store.putString(KEY_R18_POLICY, policy.key)
        store.putBoolean(KEY_REVEAL_R18, policy == ContentFilterPolicy.SHOW)
        updatePreference("r18Filter", _state.value.copy(r18Filter = policy))
    }

    @Synchronized
    fun setR18gFilter(policy: ContentFilterPolicy) {
        store.putString(KEY_R18G_POLICY, policy.key)
        updatePreference("r18gFilter", _state.value.copy(r18gFilter = policy))
    }

    @Synchronized
    fun setAiFilter(policy: ContentFilterPolicy) {
        store.putString(KEY_AI_POLICY, policy.key)
        updatePreference("aiFilter", _state.value.copy(aiFilter = policy))
    }

    @Synchronized
    fun setRecommendQuality(level: RecommendQualityLevel) {
        store.putString(KEY_RECOMMEND_QUALITY, level.key)
        updatePreference("recommendQuality", _state.value.copy(recommendQuality = level))
    }

    @Synchronized
    fun setHideBookmarkedInRecommend(hide: Boolean) {
        store.putBoolean(KEY_HIDE_BOOKMARKED_IN_RECOMMEND, hide)
        updatePreference("hideBookmarkedInRecommend", _state.value.copy(hideBookmarkedInRecommend = hide))
    }

    @Synchronized
    fun setWaterfallQuality(quality: ImageQuality) {
        val safe = ImageQuality.coerceCardQuality(quality)
        store.putString(KEY_WATERFALL_QUALITY, safe.key)
        updatePreference("waterfallQuality", _state.value.copy(waterfallQuality = safe))
    }

    @Synchronized
    fun setListQuality(quality: ImageQuality) {
        val safe = ImageQuality.coerceCardQuality(quality)
        store.putString(KEY_LIST_QUALITY, safe.key)
        updatePreference("listQuality", _state.value.copy(listQuality = safe))
    }

    @Synchronized
    fun setDetailQuality(quality: ImageQuality) {
        store.putString(KEY_DETAIL_QUALITY, quality.key)
        updatePreference("detailQuality", _state.value.copy(detailQuality = quality))
    }

    @Synchronized
    fun setIllustViewerQuality(quality: ImageQuality) {
        store.putString(KEY_ILLUST_VIEWER_QUALITY, quality.key)
        updatePreference("illustViewerQuality", _state.value.copy(illustViewerQuality = quality))
    }

    @Synchronized
    fun setMangaViewerQuality(quality: ImageQuality) {
        store.putString(KEY_MANGA_VIEWER_QUALITY, quality.key)
        updatePreference("mangaViewerQuality", _state.value.copy(mangaViewerQuality = quality))
    }

    @Synchronized
    fun setViewerQuality(quality: ImageQuality) {
        store.putString(KEY_VIEWER_QUALITY, quality.key)
        store.putString(KEY_ILLUST_VIEWER_QUALITY, quality.key)
        store.putString(KEY_MANGA_VIEWER_QUALITY, quality.key)
        updatePreference(
            "viewerQuality",
            _state.value.copy(illustViewerQuality = quality, mangaViewerQuality = quality),
        )
    }

    @Synchronized
    fun setMangaPreloadPages(pages: Int) {
        val safe = pages.coerceIn(0, MAX_MANGA_PRELOAD_PAGES)
        store.putString(KEY_MANGA_PRELOAD_PAGES, safe.toString())
        updatePreference("mangaPreloadPages", _state.value.copy(mangaPreloadPages = safe))
    }

    @Synchronized
    fun setShowFanboxEntry(enabled: Boolean) {
        store.putBoolean(KEY_SHOW_FANBOX_ENTRY, enabled)
        updatePreference("showFanboxEntry", _state.value.copy(showFanboxEntry = enabled))
    }

    @Synchronized
    fun setLegacySettingsLayout(legacy: Boolean) {
        store.putBoolean(KEY_LEGACY_SETTINGS_LAYOUT, legacy)
        updatePreference("legacySettingsLayout", _state.value.copy(legacySettingsLayout = legacy))
    }

    fun setDeveloperModeEnabled(enabled: Boolean) {
        store.putBoolean(KEY_DEVELOPER_MODE, enabled)
        _state.value = _state.value.copy(developerModeEnabled = enabled)
    }

    @Synchronized
    fun setShowFollowingAuthorWorks(enabled: Boolean) {
        store.putBoolean(KEY_SHOW_FOLLOWING_AUTHOR_WORKS, enabled)
        updatePreference("showFollowingAuthorWorks", _state.value.copy(showFollowingAuthorWorks = enabled))
    }

    fun setNotifFollowedYou(enabled: Boolean) {
        store.putBoolean(KEY_NOTIF_FOLLOWED_YOU, enabled)
        _state.value = _state.value.copy(notifFollowedYou = enabled)
    }

    fun setNotifMyPixivApproved(enabled: Boolean) {
        store.putBoolean(KEY_NOTIF_MYPIXIV_APPROVED, enabled)
        _state.value = _state.value.copy(notifMyPixivApproved = enabled)
    }

    fun setNotifFollowingWorks(enabled: Boolean) {
        store.putBoolean(KEY_NOTIF_FOLLOWING_WORKS, enabled)
        _state.value = _state.value.copy(notifFollowingWorks = enabled)
    }

    fun setNotifSeriesUpdates(enabled: Boolean) {
        store.putBoolean(KEY_NOTIF_SERIES_UPDATES, enabled)
        _state.value = _state.value.copy(notifSeriesUpdates = enabled)
    }

    fun setNotifPixivision(enabled: Boolean) {
        store.putBoolean(KEY_NOTIF_PIXIVISION, enabled)
        _state.value = _state.value.copy(notifPixivision = enabled)
    }

    fun setNotifFanboxFollowingPosts(enabled: Boolean) {
        store.putBoolean(KEY_NOTIF_FANBOX_FOLLOWING_POSTS, enabled)
        _state.value = _state.value.copy(notifFanboxFollowingPosts = enabled)
    }

    fun setNotifDownload(enabled: Boolean) {
        store.putBoolean(KEY_NOTIF_DOWNLOAD, enabled)
        _state.value = _state.value.copy(notifDownload = enabled)
    }

    fun setNotifAppUpdate(enabled: Boolean) {
        store.putBoolean(KEY_NOTIF_APP_UPDATE, enabled)
        _state.value = _state.value.copy(notifAppUpdate = enabled)
    }

    fun setNotifPollIntervalMinutes(minutes: Int) {
        val safe = coerceNotifPollInterval(minutes)
        store.putString(KEY_NOTIF_POLL_INTERVAL_MINUTES, safe.toString())
        _state.value = _state.value.copy(notifPollIntervalMinutes = safe)
    }

    fun setNotifWifiOnly(enabled: Boolean) {
        store.putBoolean(KEY_NOTIF_WIFI_ONLY, enabled)
        _state.value = _state.value.copy(notifWifiOnly = enabled)
    }

    fun setNotifQuietHours(enabled: Boolean) {
        store.putBoolean(KEY_NOTIF_QUIET_HOURS, enabled)
        _state.value = _state.value.copy(notifQuietHours = enabled)
    }

    fun lastForegroundFollowFeedAt(): Long = readLong(KEY_NOTIF_LAST_FOREGROUND_FOLLOW_AT)

    fun markForegroundFollowFeedActive(nowMs: Long = System.currentTimeMillis()) {
        store.putString(KEY_NOTIF_LAST_FOREGROUND_FOLLOW_AT, nowMs.toString())
    }

    fun lastPixivisionPollAt(): Long = readLong(KEY_NOTIF_LAST_PIXIVISION_AT)

    fun markPixivisionPolled(nowMs: Long = System.currentTimeMillis()) {
        store.putString(KEY_NOTIF_LAST_PIXIVISION_AT, nowMs.toString())
    }

    fun lastLocalSeriesPollAt(): Long = readLong(KEY_NOTIF_LAST_LOCAL_SERIES_AT)

    fun markLocalSeriesPolled(nowMs: Long = System.currentTimeMillis()) {
        store.putString(KEY_NOTIF_LAST_LOCAL_SERIES_AT, nowMs.toString())
    }

    @Synchronized
    fun setAutoFollowOnBookmark(enabled: Boolean) {
        store.putBoolean(KEY_AUTO_FOLLOW_ON_BOOKMARK, enabled)
        updatePreference("autoFollowOnBookmark", _state.value.copy(autoFollowOnBookmark = enabled))
    }

    @Synchronized
    fun setAutoDownloadOnBookmark(enabled: Boolean) {
        store.putBoolean(KEY_AUTO_DOWNLOAD_ON_BOOKMARK, enabled)
        updatePreference("autoDownloadOnBookmark", _state.value.copy(autoDownloadOnBookmark = enabled))
    }

    @Synchronized
    fun setAutoBookmarkOnDownload(enabled: Boolean) {
        store.putBoolean(KEY_AUTO_BOOKMARK_ON_DOWNLOAD, enabled)
        updatePreference("autoBookmarkOnDownload", _state.value.copy(autoBookmarkOnDownload = enabled))
    }

    @Synchronized
    fun setDefaultPrivateFollow(enabled: Boolean) {
        store.putBoolean(KEY_DEFAULT_PRIVATE_FOLLOW, enabled)
        updatePreference("defaultPrivateFollow", _state.value.copy(defaultPrivateFollow = enabled))
    }

    @Synchronized
    fun setDefaultPrivateBookmark(enabled: Boolean) {
        store.putBoolean(KEY_DEFAULT_PRIVATE_BOOKMARK, enabled)
        updatePreference("defaultPrivateBookmark", _state.value.copy(defaultPrivateBookmark = enabled))
    }

    @Synchronized
    fun setBookmarksWaterfall(waterfall: Boolean) {
        store.putBoolean(KEY_BOOKMARKS_WATERFALL, waterfall)
        updatePreference("bookmarksWaterfall", _state.value.copy(bookmarksWaterfall = waterfall))
    }

    fun setBookmarksCategoryMask(mask: Int) {
        val safe = mask and 7
        if (safe == 0) return
        store.putString(KEY_BOOKMARKS_CATEGORY_MASK, safe.toString())
        _state.value = _state.value.copy(bookmarksCategoryMask = safe)
    }

    fun setHomeRecommendedFilter(mask: Int) {
        val safe = mask and 7
        if (safe == 0) return
        store.putString(KEY_HOME_RECOMMENDED_FILTER, safe.toString())
        _state.value = _state.value.copy(homeRecommendedFilter = safe)
    }

    fun setHomeRankingTab(tab: Int) {
        val safe = tab.coerceIn(0, 5)
        store.putString(KEY_HOME_RANKING_TAB, safe.toString())
        _state.value = _state.value.copy(homeRankingTab = safe)
    }

    fun setHomeFollowingFilter(mask: Int) {
        val safe = mask and 7
        if (safe == 0) return
        store.putString(KEY_HOME_FOLLOWING_FILTER, safe.toString())
        _state.value = _state.value.copy(homeFollowingFilter = safe)
    }

    fun setHomeBookmarksFilter(mask: Int) {
        val safe = mask and 7
        if (safe == 0) return
        store.putString(KEY_HOME_BOOKMARKS_FILTER, safe.toString())
        _state.value = _state.value.copy(homeBookmarksFilter = safe)
    }

    fun setHomeBookmarkPrivate(privateOnly: Boolean) {
        store.putBoolean(KEY_HOME_BOOKMARK_PRIVATE, privateOnly)
        _state.value = _state.value.copy(homeBookmarkPrivate = privateOnly)
    }

    fun setSearchSortOrder(order: SearchSortOrder) {
        store.putString(KEY_SEARCH_SORT_ORDER, order.name)
        _state.value = _state.value.copy(searchSortOrder = order)
    }

    fun setSearchRatingFilter(rating: SearchRatingFilter) {
        store.putString(KEY_SEARCH_RATING_FILTER, rating.name)
        _state.value = _state.value.copy(searchRatingFilter = rating)
    }

    fun setSearchDateRange(range: SearchDateRange) {
        store.putString(KEY_SEARCH_DATE_RANGE, range.name)
        _state.value = _state.value.copy(searchDateRange = range)
    }

    fun setSearchAiFilter(filter: SearchAiFilter) {
        store.putString(KEY_SEARCH_AI_FILTER, filter.name)
        _state.value = _state.value.copy(searchAiFilter = filter)
    }

    fun setSearchMinBookmarks(minBookmarks: Int) {
        val safe = minBookmarks.coerceAtLeast(0)
        store.putString(KEY_SEARCH_MIN_BOOKMARKS, safe.toString())
        _state.value = _state.value.copy(searchMinBookmarks = safe)
    }

    fun setSearchHistoryFilter(filter: Int) {
        val safe = filter.coerceIn(0, 3)
        store.putString(KEY_SEARCH_HISTORY_FILTER, safe.toString())
        _state.value = _state.value.copy(searchHistoryFilter = safe)
    }

    fun setHistoryFilter(filter: Int) {
        val safe = filter and 63
        store.putString(KEY_HISTORY_MASK, safe.toString())
        _state.value = _state.value.copy(historyFilter = safe)
    }

    fun setHistorySortAscending(ascending: Boolean) {
        store.putBoolean(KEY_HISTORY_SORT_ASCENDING, ascending)
        _state.value = _state.value.copy(historySortAscending = ascending)
    }

    fun setDownloadHistoryFilter(filter: Int) {
        val safe = filter.coerceIn(0, 2)
        store.putString(KEY_DOWNLOAD_HISTORY_FILTER, safe.toString())
        _state.value = _state.value.copy(downloadHistoryFilter = safe)
    }

    private fun coerceCategoryMask(mask: Int): Int =
        (mask and 7).takeIf { it != 0 } ?: 7

    private fun coerceNotifPollInterval(minutes: Int): Int =
        if (minutes in NOTIF_POLL_INTERVAL_OPTIONS) minutes else DEFAULT_NOTIF_POLL_INTERVAL_MINUTES

    private fun readInt(key: String, default: Int): Int =
        store.getString(key)?.toIntOrNull() ?: default

    private fun readLong(key: String, default: Long = 0L): Long =
        store.getString(key)?.toLongOrNull() ?: default

    /**
     * Compares incoming newest [currentIds] against stored seen IDs for [baselineKey].
     * First call for a user initializes the baseline silently (returning empty) so
     * enabling polling never floods historical items.
     */
    @Synchronized
    fun collectUnseenIdsAndUpdate(baselineKey: String, currentIds: List<String>, maxKeep: Int = 80): List<String> {
        val clean = currentIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (clean.isEmpty()) return emptyList()
        val hasBaseline = store.getString(baselineKey) != null
        val prev = loadStringList(baselineKey)
        val merged = (clean + prev).distinct().take(maxKeep)
        store.putString(baselineKey, encodeStringList(merged))
        if (!hasBaseline) return emptyList()
        val prevSet = prev.toSet()
        return clean.filter { it !in prevSet }
    }

    fun clearNotificationBaselines() {
        store.remove(KEY_NOTIF_SEEN_FOLLOWERS)
        store.remove(KEY_NOTIF_SEEN_MYPIXIV)
        store.remove(KEY_NOTIF_SEEN_FOLLOW_WORKS)
        store.remove(KEY_NOTIF_SEEN_SERIES_EPISODES)
        store.remove(KEY_NOTIF_SEEN_PIXIVISION)
        store.remove(KEY_NOTIF_SEEN_FANBOX_POSTS)
        store.remove(KEY_NOTIF_LAST_PIXIVISION_AT)
        store.remove(KEY_NOTIF_LAST_LOCAL_SERIES_AT)
        store.remove(KEY_NOTIF_LAST_FOREGROUND_FOLLOW_AT)
    }

    @Synchronized
    fun setTouchHaptics(enabled: Boolean) {
        store.putBoolean(KEY_TOUCH_HAPTICS, enabled)
        updatePreference("touchHaptics", _state.value.copy(touchHaptics = enabled))
    }

    @Synchronized
    fun setBottomBarScrollToTop(enabled: Boolean) {
        store.putBoolean(KEY_BOTTOM_BAR_SCROLL_TO_TOP, enabled)
        updatePreference("bottomBarScrollToTop", _state.value.copy(bottomBarScrollToTop = enabled))
    }

    @Synchronized
    fun setLanguage(value: AppLanguage) {
        store.putString(KEY_LANGUAGE, value.tag)
        updatePreference("language", _state.value.copy(language = value))
    }

    @Synchronized
    fun setThemeMode(value: ThemeMode) {
        store.putString(KEY_THEME, value.key)
        updatePreference("themeMode", _state.value.copy(themeMode = value))
    }

    @Synchronized
    fun setContourGlow(value: Boolean) {
        store.putBoolean(KEY_CONTOUR_GLOW, value)
        updatePreference("contourGlow", _state.value.copy(contourGlow = value))
    }

    @Synchronized
    fun setSharedViewEnabled(value: Boolean) {
        store.putBoolean(KEY_SHARED_VIEW_ENABLED, value)
        updatePreference("sharedViewEnabled", _state.value.copy(sharedViewEnabled = value))
    }

    @Synchronized
    fun setLeftHanded(value: Boolean) {
        store.putBoolean(KEY_LEFT_HANDED, value)
        updatePreference("leftHanded", _state.value.copy(leftHanded = value))
    }

    fun setWelcomeAccepted(value: Boolean) {
        store.putBoolean(KEY_WELCOME_ACCEPTED, value)
        _state.value = _state.value.copy(welcomeAccepted = value)
    }

    fun setDownloadTreeUri(uri: String) {
        val cleaned = uri.trim()
        if (cleaned.isEmpty()) store.remove(KEY_DOWNLOAD_TREE_URI)
        else store.putString(KEY_DOWNLOAD_TREE_URI, cleaned)
        _state.value = _state.value.copy(downloadTreeUri = cleaned)
    }

    /** Local read-only SAF tree URI granted specifically for scanning existing downloads. */
    fun setDownloadScanTreeUri(uri: String) {
        val cleaned = uri.trim()
        if (cleaned.isEmpty()) store.remove(KEY_DOWNLOAD_SCAN_TREE_URI)
        else store.putString(KEY_DOWNLOAD_SCAN_TREE_URI, cleaned)
        _state.value = _state.value.copy(downloadScanTreeUri = cleaned)
    }

    fun setProcessTextEnabled(enabled: Boolean) {
        store.putBoolean(KEY_PROCESS_TEXT_ENABLED, enabled)
        _state.value = _state.value.copy(processTextEnabled = enabled)
    }

    fun setExternalAppLinksEnabled(enabled: Boolean) {
        store.putBoolean(KEY_EXTERNAL_APP_LINKS_ENABLED, enabled)
        _state.value = _state.value.copy(externalAppLinksEnabled = enabled)
    }

    @Synchronized
    fun setDownloadNameFormat(template: String) {
        if (template.isEmpty()) store.remove(KEY_DOWNLOAD_NAME_FORMAT)
        else store.putString(KEY_DOWNLOAD_NAME_FORMAT, template)
        updatePreference("downloadNameFormat", _state.value.copy(downloadNameFormat = template))
    }

    @Synchronized
    fun resetDownloadNameFormat() {
        store.remove(KEY_DOWNLOAD_NAME_FORMAT)
        updatePreference("downloadNameFormat", _state.value.copy(downloadNameFormat = ""))
    }

    @Synchronized
    fun setDownloadAutoFolder(enabled: Boolean) {
        store.putBoolean(KEY_DOWNLOAD_AUTO_FOLDER, enabled)
        updatePreference("downloadAutoFolder", _state.value.copy(downloadAutoFolder = enabled))
    }

    @Synchronized
    fun setDownloadFolderRule(rule: DownloadFolderRule) {
        store.putString(KEY_DOWNLOAD_FOLDER_RULE, rule.key)
        updatePreference("downloadFolderRule", _state.value.copy(downloadFolderRule = rule))
    }

    @Synchronized
    fun setDownloadConcurrency(count: Int) {
        val clamped = count.coerceIn(MIN_DOWNLOAD_CONCURRENCY, MAX_DOWNLOAD_CONCURRENCY)
        store.putString(KEY_DOWNLOAD_CONCURRENCY, clamped.toString())
        updatePreference("downloadConcurrency", _state.value.copy(downloadConcurrency = clamped))
    }

    @Synchronized
    fun setWorkShareFormat(template: String) {
        if (template.isEmpty()) store.remove(KEY_WORK_SHARE_FORMAT)
        else store.putString(KEY_WORK_SHARE_FORMAT, template)
        updatePreference("workShareFormat", _state.value.copy(workShareFormat = template))
    }

    @Synchronized
    fun resetWorkShareFormat() {
        store.remove(KEY_WORK_SHARE_FORMAT)
        updatePreference("workShareFormat", _state.value.copy(workShareFormat = ""))
    }

    @Synchronized
    fun setAuthorShareFormat(template: String) {
        if (template.isEmpty()) store.remove(KEY_AUTHOR_SHARE_FORMAT)
        else store.putString(KEY_AUTHOR_SHARE_FORMAT, template)
        updatePreference("authorShareFormat", _state.value.copy(authorShareFormat = template))
    }

    @Synchronized
    fun resetAuthorShareFormat() {
        store.remove(KEY_AUTHOR_SHARE_FORMAT)
        updatePreference("authorShareFormat", _state.value.copy(authorShareFormat = ""))
    }

    @Synchronized
    fun setTagShareFormat(template: String) {
        if (template.isBlank()) store.remove(KEY_TAG_SHARE_FORMAT)
        else store.putString(KEY_TAG_SHARE_FORMAT, template)
        updatePreference("tagShareFormat", _state.value.copy(tagShareFormat = template.ifBlank { "" }))
    }

    fun setSkippedUpdateTag(tag: String) {
        val cleaned = tag.trim()
        if (cleaned.isEmpty()) store.remove(KEY_SKIPPED_UPDATE_TAG)
        else store.putString(KEY_SKIPPED_UPDATE_TAG, cleaned)
        _state.value = _state.value.copy(skippedUpdateTag = cleaned)
    }

    fun resetReaderStyle() {
        store.remove(KEY_READER_FONT)
        store.remove(KEY_READER_WEIGHT)
        store.remove(KEY_READER_INDENT)
        store.remove(KEY_READER_PAPER)
        store.remove(KEY_READER_LINE_SPACING)
        store.remove(KEY_READER_FONT_FAMILY)
        store.remove(KEY_READER_PARAGRAPH_SPACING)
        store.remove(KEY_READER_HORIZONTAL_MARGIN)
        store.remove(KEY_READER_VERTICAL_MARGIN)
        store.remove(KEY_READER_VOLUME_KEY_PAGING)
        store.remove(KEY_READER_PAGE_ANIMATION)
        _state.value = _state.value.copy(
            reader = ReaderStyle(
                paged = _state.value.reader.paged,
                scriptMode = _state.value.reader.scriptMode,
                showRuby = _state.value.reader.showRuby,
            ),
        )
    }

    @Synchronized
    fun setReaderFontSize(size: Int) {
        val clamped = size.coerceIn(MIN_FONT, MAX_FONT)
        store.putString(KEY_READER_FONT, clamped.toString())
        updatePreference("reader.fontSize", _state.value.copy(reader = _state.value.reader.copy(fontSize = clamped)))
    }

    @Synchronized
    fun setReaderWeight(weight: Int) {
        store.putString(KEY_READER_WEIGHT, weight.toString())
        updatePreference("reader.weight", _state.value.copy(reader = _state.value.reader.copy(weight = weight)))
    }

    @Synchronized
    fun setReaderIndent(indent: Boolean) {
        store.putBoolean(KEY_READER_INDENT, indent)
        updatePreference("reader.indent", _state.value.copy(reader = _state.value.reader.copy(indent = indent)))
    }

    @Synchronized
    fun setReaderPaperTheme(theme: PaperTheme) {
        store.putString(KEY_READER_PAPER, theme.key)
        updatePreference("reader.paperTheme", _state.value.copy(reader = _state.value.reader.copy(paperTheme = theme)))
    }

    @Synchronized
    fun setReaderLineSpacing(multiplier: Float) {
        val clamped = multiplier.coerceIn(MIN_LINE_SPACING, MAX_LINE_SPACING)
        store.putString(KEY_READER_LINE_SPACING, clamped.toString())
        updatePreference("reader.lineSpacing", _state.value.copy(reader = _state.value.reader.copy(lineSpacing = clamped)))
    }

    @Synchronized
    fun setReaderPaged(paged: Boolean) {
        store.putBoolean(KEY_READER_PAGED, paged)
        updatePreference("reader.paged", _state.value.copy(reader = _state.value.reader.copy(paged = paged)))
    }

    @Synchronized
    fun setReaderPageAnimation(animation: ReaderPageAnimation) {
        store.putString(KEY_READER_PAGE_ANIMATION, animation.key)
        updatePreference(
            "reader.pageAnimation",
            _state.value.copy(reader = _state.value.reader.copy(pageAnimation = animation)),
        )
    }

    @Synchronized
    fun setReaderScriptMode(mode: ChineseScriptMode) {
        store.putString(KEY_READER_SCRIPT_MODE, mode.key)
        updatePreference("reader.scriptMode", _state.value.copy(reader = _state.value.reader.copy(scriptMode = mode)))
    }

    @Synchronized
    fun setReaderFontFamily(family: ReaderFontFamily) {
        store.putString(KEY_READER_FONT_FAMILY, family.key)
        updatePreference("reader.fontFamily", _state.value.copy(reader = _state.value.reader.copy(fontFamily = family)))
    }

    @Synchronized
    fun setReaderParagraphSpacing(dp: Int) {
        val clamped = dp.coerceIn(MIN_PARAGRAPH_SPACING, MAX_PARAGRAPH_SPACING)
        store.putString(KEY_READER_PARAGRAPH_SPACING, clamped.toString())
        updatePreference("reader.paragraphSpacing", _state.value.copy(reader = _state.value.reader.copy(paragraphSpacing = clamped)))
    }

    @Synchronized
    fun setReaderHorizontalMargin(dp: Int) {
        val clamped = dp.coerceIn(MIN_HORIZONTAL_MARGIN, MAX_HORIZONTAL_MARGIN)
        store.putString(KEY_READER_HORIZONTAL_MARGIN, clamped.toString())
        updatePreference("reader.horizontalMargin", _state.value.copy(reader = _state.value.reader.copy(horizontalMargin = clamped)))
    }

    @Synchronized
    fun setReaderVerticalMargin(dp: Int) {
        val clamped = dp.coerceIn(MIN_VERTICAL_MARGIN, MAX_VERTICAL_MARGIN)
        store.putString(KEY_READER_VERTICAL_MARGIN, clamped.toString())
        updatePreference("reader.verticalMargin", _state.value.copy(reader = _state.value.reader.copy(verticalMargin = clamped)))
    }

    @Synchronized
    fun setReaderVolumeKeyPaging(enabled: Boolean) {
        store.putBoolean(KEY_READER_VOLUME_KEY_PAGING, enabled)
        updatePreference("reader.volumeKeyPaging", _state.value.copy(reader = _state.value.reader.copy(volumeKeyPaging = enabled)))
    }

    @Synchronized
    fun setReaderShowRuby(show: Boolean) {
        store.putBoolean(KEY_READER_SHOW_RUBY, show)
        updatePreference("reader.showRuby", _state.value.copy(reader = _state.value.reader.copy(showRuby = show)))
    }

    @Synchronized
    fun setViewerVertical(vertical: Boolean) {
        store.putBoolean(KEY_VIEWER_VERTICAL, vertical)
        updatePreference("viewerVertical", _state.value.copy(viewerVertical = vertical))
    }

    @Synchronized
    fun setMangaViewerVertical(vertical: Boolean) {
        val nextMode = if (vertical) {
            MangaReadingMode.VERTICAL_STRIP
        } else if (_state.value.mangaReadingMode == MangaReadingMode.LTR_PAGER) {
            MangaReadingMode.LTR_PAGER
        } else {
            MangaReadingMode.RTL_PAGER
        }
        store.putBoolean(KEY_MANGA_VIEWER_VERTICAL, vertical)
        store.putString(KEY_MANGA_READING_MODE, nextMode.key)
        updatePreference(
            "mangaViewerVertical",
            _state.value.copy(mangaViewerVertical = vertical, mangaReadingMode = nextMode),
        )
    }

    @Synchronized
    fun setMangaReadingMode(mode: MangaReadingMode) {
        store.putString(KEY_MANGA_READING_MODE, mode.key)
        store.putBoolean(KEY_MANGA_VIEWER_VERTICAL, mode.isVertical)
        updatePreference(
            "mangaReadingMode",
            _state.value.copy(mangaReadingMode = mode, mangaViewerVertical = mode.isVertical),
        )
    }

    @Synchronized
    fun setMangaPageGap(enabled: Boolean) {
        store.putBoolean(KEY_MANGA_PAGE_GAP, enabled)
        updatePreference("mangaPageGap", _state.value.copy(mangaPageGap = enabled))
    }

    @Synchronized
    fun setMangaDoublePage(enabled: Boolean) {
        store.putBoolean(KEY_MANGA_DOUBLE_PAGE, enabled)
        updatePreference("mangaDoublePage", _state.value.copy(mangaDoublePage = enabled))
    }

    @Synchronized
    fun setMangaCoverSolo(enabled: Boolean) {
        store.putBoolean(KEY_MANGA_COVER_SOLO, enabled)
        updatePreference("mangaCoverSolo", _state.value.copy(mangaCoverSolo = enabled))
    }

    @Synchronized
    fun setMangaTapToTurn(enabled: Boolean) {
        store.putBoolean(KEY_MANGA_TAP_TO_TURN, enabled)
        updatePreference("mangaTapToTurn", _state.value.copy(mangaTapToTurn = enabled))
    }

    @Synchronized
    fun setMangaVolumeKeyPaging(enabled: Boolean) {
        store.putBoolean(KEY_MANGA_VOLUME_KEY_PAGING, enabled)
        updatePreference("mangaVolumeKeyPaging", _state.value.copy(mangaVolumeKeyPaging = enabled))
    }

    @Synchronized
    fun setMangaKeepScreenOn(enabled: Boolean) {
        store.putBoolean(KEY_MANGA_KEEP_SCREEN_ON, enabled)
        updatePreference("mangaKeepScreenOn", _state.value.copy(mangaKeepScreenOn = enabled))
    }

    @Synchronized
    fun setMangaShowPageIndicator(enabled: Boolean) {
        store.putBoolean(KEY_MANGA_SHOW_PAGE_INDICATOR, enabled)
        updatePreference("mangaShowPageIndicator", _state.value.copy(mangaShowPageIndicator = enabled))
    }

    @Synchronized
    fun setMangaDimOverlay(value: Float) {
        val clamped = value.coerceIn(0f, 0.65f)
        val percent = kotlin.math.round(clamped * 100f).toInt().coerceIn(0, 65)
        store.putString(KEY_MANGA_DIM_OVERLAY, percent.toString())
        updatePreference("mangaDimOverlay", _state.value.copy(mangaDimOverlay = percent / 100f))
    }

    @Synchronized
    fun setTranslationProvider(provider: TranslationProvider) {
        store.putString(KEY_TRANSLATION_PROVIDER, provider.key)
        updatePreference("translationProvider", _state.value.copy(translationProvider = provider))
    }

    @Synchronized
    fun setTranslationTargetLanguage(target: TranslationTargetLanguage) {
        store.putString(KEY_TRANSLATION_TARGET_LANG, target.key)
        updatePreference("translationTargetLanguage", _state.value.copy(translationTargetLanguage = target))
    }

    @Synchronized
    fun setTranslationLlmBaseUrl(baseUrl: String) {
        val trimmed = baseUrl.trim()
        if (trimmed.isEmpty()) store.remove(KEY_TRANSLATION_LLM_BASE_URL)
        else store.putString(KEY_TRANSLATION_LLM_BASE_URL, trimmed)
        updatePreference("translationLlmBaseUrl", _state.value.copy(translationLlmBaseUrl = trimmed))
    }

    fun setTranslationLlmApiKey(apiKey: String) {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) store.remove(KEY_TRANSLATION_LLM_API_KEY)
        else store.putString(KEY_TRANSLATION_LLM_API_KEY, trimmed)
        _state.value = _state.value.copy(translationLlmApiKey = trimmed)
    }

    @Synchronized
    fun setTranslationLlmModel(model: String) {
        val trimmed = model.trim()
        if (trimmed.isEmpty()) store.remove(KEY_TRANSLATION_LLM_MODEL)
        else store.putString(KEY_TRANSLATION_LLM_MODEL, trimmed)
        updatePreference("translationLlmModel", _state.value.copy(translationLlmModel = trimmed))
    }

    @Synchronized
    fun setTranslationLlmPrompt(prompt: String) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) store.remove(KEY_TRANSLATION_LLM_PROMPT)
        else store.putString(KEY_TRANSLATION_LLM_PROMPT, trimmed)
        updatePreference("translationLlmPrompt", _state.value.copy(translationLlmPrompt = trimmed))
    }

    @Synchronized
    fun setTranslationFallback(provider: TranslationProvider) {
        store.putString(KEY_TRANSLATION_FALLBACK, provider.key)
        updatePreference("translationFallback", current.copy(translationFallback = provider))
    }

    @Synchronized
    fun setAutoTranslate(enabled: Boolean) {
        store.putBoolean(KEY_AUTO_TRANSLATE, enabled)
        updatePreference("autoTranslate", _state.value.copy(autoTranslate = enabled))
    }

    @Synchronized
    fun setPreferPixivOfficialTranslation(enabled: Boolean) {
        store.putBoolean(KEY_TRANSLATION_PREFER_OFFICIAL, enabled)
        updatePreference(
            "preferPixivOfficialTranslation",
            _state.value.copy(preferPixivOfficialTranslation = enabled),
        )
    }

    @Synchronized
    fun setImmersiveViewingMask(mask: Int) {
        val normalized = mask and ImmersiveViewingMask.ALL
        store.putString(KEY_IMMERSIVE_VIEWING_MASK, normalized.toString())
        store.putBoolean(KEY_IMMERSIVE_VIEWING, normalized != 0)
        val next = _state.value.copy(immersiveViewingMask = normalized)
        if (_state.value != next && !importingPreferences) {
            preferenceTimes.touch("immersiveViewing")
        }
        updatePreference("immersiveViewingMask", next)
    }

    @Synchronized
    fun setImmersiveViewing(enabled: Boolean) {
        setImmersiveViewingMask(if (enabled) ImmersiveViewingMask.ALL else ImmersiveViewingMask.NONE)
    }

    @Synchronized
    fun setViewerToolbarNonImmersive(enabled: Boolean) {
        store.putBoolean(KEY_VIEWER_TOOLBAR_NON_IMMERSIVE, enabled)
        updatePreference("viewerToolbarNonImmersive", _state.value.copy(viewerToolbarNonImmersive = enabled))
    }

    @Synchronized
    fun setViewerToolbarPosition(position: ViewerToolbarPosition) {
        store.putString(KEY_VIEWER_TOOLBAR_POSITION, position.key)
        updatePreference("viewerToolbarPosition", _state.value.copy(viewerToolbarPosition = position))
    }

    @Synchronized
    fun setViewerToolbarActions(
        actions: List<ViewerToolbarAction>,
        tray: List<ViewerToolbarAction> = current.viewerTrayOrder,
    ) {
        val allowed = ViewerToolbarAction.ILLUST_AVAILABLE_ACTIONS
        val valid = actions.filter { it in allowed }.distinct()
        val filtered = valid.take(ViewerToolbarAction.MAX_ACTIONS)
        val order = ViewerToolbarAction.trayOrder(allowed, filtered, valid.drop(ViewerToolbarAction.MAX_ACTIONS) + tray)
        store.putString(KEY_VIEWER_TOOLBAR_ACTIONS, ViewerToolbarAction.encodeList(filtered))
        store.putString(KEY_VIEWER_TRAY_ORDER, ViewerToolbarAction.encodeList(order))
        val next = _state.value.copy(viewerToolbarActions = filtered, viewerTrayOrder = order)
        if (!importingPreferences) {
            preferenceTimes.touch("viewerToolbarActions")
            preferenceTimes.touch("viewerTrayOrder")
        }
        _state.value = next
    }

    @Synchronized
    fun setMangaToolbarActions(
        actions: List<ViewerToolbarAction>,
        tray: List<ViewerToolbarAction> = current.mangaTrayOrder,
    ) {
        val allowed = ViewerToolbarAction.MANGA_AVAILABLE_ACTIONS
        val valid = actions.filter { it in allowed }.distinct()
        val filtered = valid.take(ViewerToolbarAction.MAX_ACTIONS)
        val order = ViewerToolbarAction.trayOrder(allowed, filtered, valid.drop(ViewerToolbarAction.MAX_ACTIONS) + tray)
        store.putString(KEY_MANGA_TOOLBAR_ACTIONS, ViewerToolbarAction.encodeList(filtered))
        store.putString(KEY_MANGA_TRAY_ORDER, ViewerToolbarAction.encodeList(order))
        val next = _state.value.copy(mangaToolbarActions = filtered, mangaTrayOrder = order)
        if (!importingPreferences) {
            preferenceTimes.touch("mangaToolbarActions")
            preferenceTimes.touch("mangaTrayOrder")
        }
        _state.value = next
    }

    @Synchronized
    fun resetViewerToolbarConfig() {
        store.remove(KEY_VIEWER_TOOLBAR_NON_IMMERSIVE)
        store.remove(KEY_VIEWER_TOOLBAR_POSITION)
        store.remove(KEY_VIEWER_TRAY_ORDER)
        store.remove(KEY_VIEWER_TOOLBAR_ACTIONS)
        store.remove(KEY_MANGA_TRAY_ORDER)
        store.remove(KEY_MANGA_TOOLBAR_ACTIONS)
        if (!importingPreferences) {
            listOf(
                "viewerToolbarNonImmersive",
                "viewerToolbarPosition",
                "viewerTrayOrder",
                "viewerToolbarActions",
                "mangaTrayOrder",
                "mangaToolbarActions",
            ).forEach(preferenceTimes::touch)
        }
        _state.value = _state.value.copy(
            viewerToolbarNonImmersive = false,
            viewerToolbarPosition = ViewerToolbarPosition.BOTTOM,
            viewerTrayOrder = emptyList(),
            viewerToolbarActions = ViewerToolbarAction.DEFAULT_ILLUST_ACTIONS,
            mangaTrayOrder = emptyList(),
            mangaToolbarActions = ViewerToolbarAction.DEFAULT_MANGA_ACTIONS,
        )
    }

    @Synchronized
    fun setTranslationEngine(scope: TranslationScope, provider: TranslationProvider) {
        when (scope) {
            TranslationScope.NOVEL_BODY -> {
                store.putString(KEY_TRANSLATION_NOVEL_ENGINE, provider.key)
                updatePreference("translationNovelEngine", _state.value.copy(translationNovelEngine = provider))
            }
            TranslationScope.TITLE -> {
                store.putString(KEY_TRANSLATION_TITLE_ENGINE, provider.key)
                updatePreference("translationTitleEngine", _state.value.copy(translationTitleEngine = provider))
            }
            TranslationScope.CAPTION -> {
                store.putString(KEY_TRANSLATION_CAPTION_ENGINE, provider.key)
                updatePreference("translationCaptionEngine", _state.value.copy(translationCaptionEngine = provider))
            }
            TranslationScope.TAG -> {
                store.putString(KEY_TRANSLATION_TAG_ENGINE, provider.key)
                updatePreference("translationTagEngine", _state.value.copy(translationTagEngine = provider))
            }
            TranslationScope.PIXPEDIA -> {
                store.putString(KEY_TRANSLATION_PIXPEDIA_ENGINE, provider.key)
                updatePreference("translationPixpediaEngine", _state.value.copy(translationPixpediaEngine = provider))
            }
            TranslationScope.AUTHOR -> {
                store.putString(KEY_TRANSLATION_AUTHOR_ENGINE, provider.key)
                updatePreference("translationAuthorEngine", _state.value.copy(translationAuthorEngine = provider))
            }
            TranslationScope.SERIES -> {
                store.putString(KEY_TRANSLATION_SERIES_ENGINE, provider.key)
                updatePreference("translationSeriesEngine", _state.value.copy(translationSeriesEngine = provider))
            }
            TranslationScope.COMMENT -> {
                store.putString(KEY_TRANSLATION_COMMENT_ENGINE, provider.key)
                updatePreference("translationCommentEngine", _state.value.copy(translationCommentEngine = provider))
            }
        }
    }

    @Synchronized
    fun setTranslateNovelTitle(enabled: Boolean) {
        store.putBoolean(KEY_TRANSLATE_NOVEL_TITLE, enabled)
        updatePreference("translateNovelTitle", _state.value.copy(translateNovelTitle = enabled))
    }

    // ---------------------------------------------------------------- webdav

    fun setWebDavServerUrl(url: String) {
        val trimmed = url.trim()
        store.putString(KEY_WEBDAV_SERVER_URL, trimmed)
        _state.value = _state.value.copy(webdavServerUrl = trimmed)
    }

    fun setWebDavUsername(username: String) {
        val trimmed = username.trim()
        store.putString(KEY_WEBDAV_USERNAME, trimmed)
        _state.value = _state.value.copy(webdavUsername = trimmed)
    }

    fun setWebDavPassword(password: String) {
        if (password.isEmpty()) store.remove(KEY_WEBDAV_PASSWORD)
        else store.putString(KEY_WEBDAV_PASSWORD, password)
        _state.value = _state.value.copy(webdavPassword = password)
    }

    fun setWebDavRemoteDir(dir: String) {
        val cleaned = dir.trim().trim('/').ifEmpty { DEFAULT_WEBDAV_REMOTE_DIR }
        store.putString(KEY_WEBDAV_REMOTE_DIR, cleaned)
        _state.value = _state.value.copy(webdavRemoteDir = cleaned)
    }

    fun setWebDavPassphrase(passphrase: String) {
        if (passphrase.isEmpty()) store.remove(KEY_WEBDAV_PASSPHRASE)
        else store.putString(KEY_WEBDAV_PASSPHRASE, passphrase)
        _state.value = _state.value.copy(webdavPassphrase = passphrase)
    }

    fun setWebDavEncryptAll(enabled: Boolean) {
        store.putBoolean(KEY_WEBDAV_ENCRYPT_ALL, enabled)
        _state.value = _state.value.copy(webdavEncryptAll = enabled)
    }

    fun setWebDavSyncAccounts(enabled: Boolean) {
        store.putBoolean(KEY_WEBDAV_SYNC_ACCOUNTS, enabled)
        _state.value = _state.value.copy(webdavSyncAccounts = enabled)
    }

    fun setTagHeaderStyle(style: TagHeaderStyle) {
        store.putString(KEY_TAG_HEADER_STYLE, style.key)
        _state.value = _state.value.copy(tagHeaderStyle = style)
    }

    fun recordWebDavSyncResult(summary: String, syncedAtMillis: Long = System.currentTimeMillis()) {
        store.putString(KEY_WEBDAV_LAST_SYNC_AT, syncedAtMillis.toString())
        store.putString(KEY_WEBDAV_LAST_SYNC_SUMMARY, summary)
        _state.value = _state.value.copy(
            webdavLastSyncAt = syncedAtMillis,
            webdavLastSyncSummary = summary,
        )
    }

    // -------------------------------------------------------- direct network

    fun setDirectAccessEnabled(enabled: Boolean) {
        store.putBoolean(KEY_DIRECT_ACCESS_ENABLED, enabled)
        updatePreference("directAccessEnabled", _state.value.copy(directAccessEnabled = enabled))
    }

    fun setDirectAutoYieldOnVpn(enabled: Boolean) {
        store.putBoolean(KEY_DIRECT_AUTO_YIELD_ON_VPN, enabled)
        updatePreference("directAutoYieldOnVpn", _state.value.copy(directAutoYieldOnVpn = enabled))
    }

    fun setDirectSniBypass(enabled: Boolean) {
        store.putBoolean(KEY_DIRECT_SNI_BYPASS, enabled)
        updatePreference("directSniBypass", _state.value.copy(directSniBypass = enabled))
    }

    fun setDirectDohProvider(provider: DirectDohProvider) {
        store.putString(KEY_DIRECT_DOH_PROVIDER, provider.key)
        updatePreference("directDohProvider", _state.value.copy(directDohProvider = provider))
    }

    fun setDirectCustomDohUrl(url: String) {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) store.remove(KEY_DIRECT_CUSTOM_DOH_URL)
        else store.putString(KEY_DIRECT_CUSTOM_DOH_URL, trimmed)
        updatePreference("directCustomDohUrl", _state.value.copy(directCustomDohUrl = trimmed))
    }

    fun setDirectImageMirrorHost(host: String) {
        val trimmed = host.trim()
        if (trimmed.isEmpty()) store.remove(KEY_DIRECT_IMAGE_MIRROR_HOST)
        else store.putString(KEY_DIRECT_IMAGE_MIRROR_HOST, trimmed)
        updatePreference("directImageMirrorHost", _state.value.copy(directImageMirrorHost = trimmed))
    }

    fun setDirectCustomHostsRaw(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) store.remove(KEY_DIRECT_CUSTOM_HOSTS_RAW)
        else store.putString(KEY_DIRECT_CUSTOM_HOSTS_RAW, trimmed)
        updatePreference("directCustomHostsRaw", _state.value.copy(directCustomHostsRaw = trimmed))
    }

    fun resetDirectNetworkConfig() {
        store.remove(KEY_DIRECT_ACCESS_ENABLED)
        store.remove(KEY_DIRECT_AUTO_YIELD_ON_VPN)
        store.remove(KEY_DIRECT_SNI_BYPASS)
        store.remove(KEY_DIRECT_DOH_PROVIDER)
        store.remove(KEY_DIRECT_CUSTOM_DOH_URL)
        store.remove(KEY_DIRECT_IMAGE_MIRROR_HOST)
        store.remove(KEY_DIRECT_CUSTOM_HOSTS_RAW)
        if (!importingPreferences) {
            listOf(
                "directAccessEnabled",
                "directAutoYieldOnVpn",
                "directSniBypass",
                "directDohProvider",
                "directCustomDohUrl",
                "directImageMirrorHost",
                "directCustomHostsRaw",
            ).forEach(preferenceTimes::touch)
        }
        _state.value = _state.value.copy(
            directAccessEnabled = false,
            directAutoYieldOnVpn = true,
            directSniBypass = true,
            directDohProvider = DirectDohProvider.DNSPOD,
            directCustomDohUrl = "",
            directImageMirrorHost = "",
            directCustomHostsRaw = "",
        )
    }

    private val preferenceTimes = SyncTimes(store, "sync_preference_times")
    private val favoriteTimes = SyncTimes(store, "sync_favorite_times")
    private val blockedTimes = SyncTimes(store, "sync_blocked_times")
    private var importingPreferences = false

    private fun updatePreference(field: String, next: SettingsState) {
        if (current == next) return
        if (!importingPreferences) preferenceTimes.touch(field)
        _state.value = next
    }

    /** Exports non-sensitive app preferences (never includes API keys, SAF URIs, tokens, or WebDAV creds). */
    @Synchronized
    fun exportSyncSettingsJson(): JSONObject {
        val s = _state.value
        val r = s.reader
        return JSONObject().apply {
            put("v", 2)
            put("updatedAt", preferenceTimes.snapshot())
            put("r18Filter", s.r18Filter.key)
            put("r18gFilter", s.r18gFilter.key)
            put("aiFilter", s.aiFilter.key)
            put("recommendQuality", s.recommendQuality.key)
            put("hideBookmarkedInRecommend", s.hideBookmarkedInRecommend)
            put("waterfallQuality", s.waterfallQuality.key)
            put("listQuality", s.listQuality.key)
            put("detailQuality", s.detailQuality.key)
            put("illustViewerQuality", s.illustViewerQuality.key)
            put("mangaViewerQuality", s.mangaViewerQuality.key)
            put("mangaPreloadPages", s.mangaPreloadPages)
            put("showFanboxEntry", s.showFanboxEntry)
            put("fanboxMergePixivFollowing", s.fanboxMergePixivFollowing)
            put("fanboxShowRecommended", s.fanboxShowRecommended)
            put("fanboxHideR18", s.fanboxHideR18)
            put("fanboxShowPostComments", s.fanboxShowPostComments)
            put("fanboxCurrencyConvertEnabled", s.fanboxCurrencyConvertEnabled)
            put("fanboxTargetCurrency", s.fanboxTargetCurrency.code)
            put("directAccessEnabled", s.directAccessEnabled)
            put("directAutoYieldOnVpn", s.directAutoYieldOnVpn)
            put("directSniBypass", s.directSniBypass)
            put("directDohProvider", s.directDohProvider.key)
            put("directCustomDohUrl", s.directCustomDohUrl.takeIf(moe.huiguang.pixiv.data.net.TranslationService::isSafeExportBaseUrl).orEmpty())
            put("directImageMirrorHost", s.directImageMirrorHost)
            put("directCustomHostsRaw", s.directCustomHostsRaw)
            put("viewerToolbarNonImmersive", s.viewerToolbarNonImmersive)
            put("viewerToolbarPosition", s.viewerToolbarPosition.key)
            put("viewerToolbarActions", ViewerToolbarAction.encodeList(s.viewerToolbarActions))
            put("viewerTrayOrder", ViewerToolbarAction.encodeList(s.viewerTrayOrder))
            put("mangaToolbarActions", ViewerToolbarAction.encodeList(s.mangaToolbarActions))
            put("mangaTrayOrder", ViewerToolbarAction.encodeList(s.mangaTrayOrder))
            put("touchHaptics", s.touchHaptics)
            put("bottomBarScrollToTop", s.bottomBarScrollToTop)
            put("language", s.language.tag)
            put("themeMode", s.themeMode.key)
            put("contourGlow", s.contourGlow)
            put("sharedViewEnabled", s.sharedViewEnabled)
            put("leftHanded", s.leftHanded)
            put("browseHistoryLimit", s.browseHistoryLimit.key)
            put("downloadNameFormat", s.downloadNameFormat)
            put("downloadAutoFolder", s.downloadAutoFolder)
            put("downloadFolderRule", s.downloadFolderRule.key)
            put("downloadConcurrency", s.downloadConcurrency)
            put("workShareFormat", s.workShareFormat)
            put("authorShareFormat", s.authorShareFormat)
            put("tagShareFormat", s.tagShareFormat)
            put("viewerVertical", s.viewerVertical)
            put("mangaViewerVertical", s.mangaViewerVertical)
            put("mangaReadingMode", s.mangaReadingMode.key)
            put("mangaPageGap", s.mangaPageGap)
            put("mangaDoublePage", s.mangaDoublePage)
            put("mangaCoverSolo", s.mangaCoverSolo)
            put("mangaTapToTurn", s.mangaTapToTurn)
            put("mangaVolumeKeyPaging", s.mangaVolumeKeyPaging)
            put("mangaKeepScreenOn", s.mangaKeepScreenOn)
            put("mangaShowPageIndicator", s.mangaShowPageIndicator)
            put("showFollowingAuthorWorks", s.showFollowingAuthorWorks)
            put("autoFollowOnBookmark", s.autoFollowOnBookmark)
            put("autoDownloadOnBookmark", s.autoDownloadOnBookmark)
            put("autoBookmarkOnDownload", s.autoBookmarkOnDownload)
            put("defaultPrivateFollow", s.defaultPrivateFollow)
            put("defaultPrivateBookmark", s.defaultPrivateBookmark)
            put("bookmarksWaterfall", s.bookmarksWaterfall)
            put("immersiveViewing", s.immersiveViewing)
            put("immersiveViewingMask", s.immersiveViewingMask)
            put("translationProvider", s.translationProvider.key)
            put("translationTargetLanguage", s.translationTargetLanguage.key)
            put("translationLlmBaseUrl", s.translationLlmBaseUrl.takeIf(moe.huiguang.pixiv.data.net.TranslationService::isSafeExportLlmBaseUrl).orEmpty())
            put("translationLlmModel", s.translationLlmModel)
            put("translationLlmPrompt", s.translationLlmPrompt)
            put("translationNovelEngine", s.translationNovelEngine.key)
            put("translationTitleEngine", s.translationTitleEngine.key)
            put("translationCaptionEngine", s.translationCaptionEngine.key)
            put("translationTagEngine", s.translationTagEngine.key)
            put("translationPixpediaEngine", s.translationPixpediaEngine.key)
            put("translationAuthorEngine", s.translationAuthorEngine.key)
            put("translationSeriesEngine", s.translationSeriesEngine.key)
            put("translationCommentEngine", s.translationCommentEngine.key)
            put("translateNovelTitle", s.translateNovelTitle)
            put("translationFallback", s.translationFallback.key)
            put("autoTranslate", s.autoTranslate)
            put("preferPixivOfficialTranslation", s.preferPixivOfficialTranslation)
            put("reader", JSONObject().apply {
                put("fontSize", r.fontSize)
                put("weight", r.weight)
                put("indent", r.indent)
                put("paperTheme", r.paperTheme.key)
                put("lineSpacing", r.lineSpacing.toDouble())
                put("paged", r.paged)
                put("pageAnimation", r.pageAnimation.key)
                put("scriptMode", r.scriptMode.key)
                put("fontFamily", r.fontFamily.key)
                put("paragraphSpacing", r.paragraphSpacing)
                put("horizontalMargin", r.horizontalMargin)
                put("verticalMargin", r.verticalMargin)
                put("volumeKeyPaging", r.volumeKeyPaging)
                put("showRuby", r.showRuby)
            })
        }
    }

    /** Applies synced non-sensitive preferences, keeping local credentials and SAF URIs untouched. */
    @Synchronized
    fun applySyncSettingsJson(json: JSONObject, merge: Boolean = false) {
        val remoteTimes = json.optJSONObject("updatedAt")
        val local = exportSyncSettingsJson()
        // Traverse only the existing sync allowlist. Legacy payloads have time zero.
        fun select(values: JSONObject, remote: JSONObject, prefix: String): JSONObject {
            val accepted = JSONObject()
            for (key in values.keys()) {
                if (remote.isNull(key) || key == "updatedAt" || key == "v") continue
                if (key == "reader") {
                    remote.optJSONObject(key)?.let { accepted.put(key, select(values.getJSONObject(key), it, "reader.")) }
                    continue
                }
                val field = prefix + key
                val at = remoteTimes.syncTime(field)
                if (!merge || at >= preferenceTimes[field]) {
                    preferenceTimes[field] = at
                    if (remote.opt(key) != values.opt(key)) accepted.put(key, remote.get(key))
                }
            }
            return accepted
        }
        importingPreferences = true
        try {
            applyPreferenceValues(select(local, json, ""))
            preferenceTimes.save()
        } finally {
            importingPreferences = false
        }
    }

    private fun applyPreferenceValues(json: JSONObject) {
        if (json.has("r18Filter")) ContentFilterPolicy.fromKey(json.optString("r18Filter"))?.let(::setR18Filter)
        if (json.has("r18gFilter")) ContentFilterPolicy.fromKey(json.optString("r18gFilter"))?.let(::setR18gFilter)
        if (json.has("aiFilter")) ContentFilterPolicy.fromKey(json.optString("aiFilter"))?.let(::setAiFilter)
        if (json.has("recommendQuality")) setRecommendQuality(RecommendQualityLevel.fromKey(json.optString("recommendQuality")))
        if (json.has("hideBookmarkedInRecommend")) setHideBookmarkedInRecommend(json.optBoolean("hideBookmarkedInRecommend"))
        if (json.has("waterfallQuality")) setWaterfallQuality(ImageQuality.fromKey(json.optString("waterfallQuality"), ImageQuality.LOW))
        if (json.has("listQuality")) setListQuality(ImageQuality.fromKey(json.optString("listQuality"), ImageQuality.MEDIUM))
        if (json.has("detailQuality")) setDetailQuality(ImageQuality.fromKey(json.optString("detailQuality"), ImageQuality.MEDIUM))
        if (json.has("illustViewerQuality")) setIllustViewerQuality(ImageQuality.fromKey(json.optString("illustViewerQuality"), ImageQuality.ORIGINAL))
        if (json.has("mangaViewerQuality")) setMangaViewerQuality(ImageQuality.fromKey(json.optString("mangaViewerQuality"), ImageQuality.HIGH))
        if (json.has("viewerQuality") && !json.has("illustViewerQuality") && !json.has("mangaViewerQuality")) {
            setViewerQuality(ImageQuality.fromKey(json.optString("viewerQuality"), ImageQuality.HIGH))
        }
        if (json.has("mangaPreloadPages")) setMangaPreloadPages(json.optInt("mangaPreloadPages", 0))
        if (json.has("showFanboxEntry")) setShowFanboxEntry(json.optBoolean("showFanboxEntry", true))
        if (json.has("fanboxMergePixivFollowing")) setFanboxMergePixivFollowing(json.optBoolean("fanboxMergePixivFollowing", true))
        if (json.has("fanboxShowRecommended")) setFanboxShowRecommended(json.optBoolean("fanboxShowRecommended", true))
        if (json.has("fanboxHideR18")) setFanboxHideR18(json.optBoolean("fanboxHideR18", false))
        if (json.has("fanboxShowPostComments")) setFanboxShowPostComments(json.optBoolean("fanboxShowPostComments", true))
        if (json.has("fanboxCurrencyConvertEnabled")) setFanboxCurrencyConvertEnabled(json.optBoolean("fanboxCurrencyConvertEnabled", false))
        if (json.has("fanboxTargetCurrency")) setFanboxTargetCurrency(FanboxCurrency.fromCode(json.optString("fanboxTargetCurrency")))
        if (json.has("directAccessEnabled")) setDirectAccessEnabled(json.optBoolean("directAccessEnabled", false))
        if (json.has("directAutoYieldOnVpn")) setDirectAutoYieldOnVpn(json.optBoolean("directAutoYieldOnVpn", true))
        if (json.has("directSniBypass")) setDirectSniBypass(json.optBoolean("directSniBypass", true))
        if (json.has("directDohProvider")) setDirectDohProvider(DirectDohProvider.fromKey(json.optString("directDohProvider")))
        if (json.has("directCustomDohUrl")) {
            val rawDoh = json.optString("directCustomDohUrl")
            if (rawDoh.isBlank() || moe.huiguang.pixiv.data.net.TranslationService.isSafeExportBaseUrl(rawDoh)) {
                setDirectCustomDohUrl(rawDoh)
            }
        }
        if (json.has("directImageMirrorHost")) setDirectImageMirrorHost(json.optString("directImageMirrorHost"))
        if (json.has("directCustomHostsRaw")) setDirectCustomHostsRaw(json.optString("directCustomHostsRaw"))
        if (json.has("browseHistoryLimit")) {
            setBrowseHistoryLimit(BrowseHistoryLimit.fromKey(json.optString("browseHistoryLimit")))
        }
        if (json.has("viewerToolbarNonImmersive")) setViewerToolbarNonImmersive(json.optBoolean("viewerToolbarNonImmersive", false))
        if (json.has("viewerToolbarPosition")) setViewerToolbarPosition(ViewerToolbarPosition.fromKey(json.optString("viewerToolbarPosition")))
        if (json.has("viewerToolbarActions") || json.has("viewerTrayOrder")) {
            val actions = if (json.has("viewerToolbarActions")) {
                ViewerToolbarAction.decodeList(
                    json.optString("viewerToolbarActions"),
                    ViewerToolbarAction.ILLUST_AVAILABLE_ACTIONS,
                    ViewerToolbarAction.DEFAULT_ILLUST_ACTIONS,
                )
            } else current.viewerToolbarActions
            val tray = if (json.has("viewerTrayOrder")) {
                ViewerToolbarAction.decodeList(
                    json.optString("viewerTrayOrder"),
                    ViewerToolbarAction.ILLUST_AVAILABLE_ACTIONS,
                    emptyList(),
                )
            } else current.viewerTrayOrder
            setViewerToolbarActions(actions, tray)
        }
        if (json.has("mangaToolbarActions") || json.has("mangaTrayOrder")) {
            val actions = if (json.has("mangaToolbarActions")) {
                ViewerToolbarAction.decodeList(
                    json.optString("mangaToolbarActions"),
                    ViewerToolbarAction.MANGA_AVAILABLE_ACTIONS,
                    ViewerToolbarAction.DEFAULT_MANGA_ACTIONS,
                )
            } else current.mangaToolbarActions
            val tray = if (json.has("mangaTrayOrder")) {
                ViewerToolbarAction.decodeList(
                    json.optString("mangaTrayOrder"),
                    ViewerToolbarAction.MANGA_AVAILABLE_ACTIONS,
                    emptyList(),
                )
            } else current.mangaTrayOrder
            setMangaToolbarActions(actions, tray)
        }
        if (json.has("touchHaptics")) setTouchHaptics(json.optBoolean("touchHaptics", true))
        if (json.has("bottomBarScrollToTop")) setBottomBarScrollToTop(json.optBoolean("bottomBarScrollToTop"))
        if (json.has("language")) setLanguage(AppLanguage.fromTag(json.optString("language")))
        if (json.has("themeMode")) setThemeMode(ThemeMode.fromKey(json.optString("themeMode")))
        if (json.has("contourGlow")) setContourGlow(json.optBoolean("contourGlow"))
        if (json.has("sharedViewEnabled")) setSharedViewEnabled(json.optBoolean("sharedViewEnabled"))
        if (json.has("leftHanded")) setLeftHanded(json.optBoolean("leftHanded"))
        if (json.has("downloadNameFormat")) setDownloadNameFormat(json.optString("downloadNameFormat"))
        if (json.has("downloadAutoFolder")) setDownloadAutoFolder(json.optBoolean("downloadAutoFolder"))
        if (json.has("downloadFolderRule")) setDownloadFolderRule(DownloadFolderRule.fromKey(json.optString("downloadFolderRule")))
        if (json.has("downloadConcurrency")) setDownloadConcurrency(json.optInt("downloadConcurrency", DEFAULT_DOWNLOAD_CONCURRENCY))
        if (json.has("workShareFormat")) setWorkShareFormat(json.optString("workShareFormat"))
        if (json.has("authorShareFormat")) setAuthorShareFormat(json.optString("authorShareFormat"))
        if (json.has("tagShareFormat")) setTagShareFormat(json.optString("tagShareFormat"))
        if (json.has("viewerVertical")) setViewerVertical(json.optBoolean("viewerVertical"))
        if (json.has("mangaViewerVertical")) setMangaViewerVertical(json.optBoolean("mangaViewerVertical"))
        if (json.has("mangaReadingMode")) {
            setMangaReadingMode(
                MangaReadingMode.fromKey(json.optString("mangaReadingMode"), current.mangaViewerVertical),
            )
        }
        if (json.has("mangaPageGap")) setMangaPageGap(json.optBoolean("mangaPageGap"))
        if (json.has("mangaDoublePage")) setMangaDoublePage(json.optBoolean("mangaDoublePage"))
        if (json.has("mangaCoverSolo")) setMangaCoverSolo(json.optBoolean("mangaCoverSolo"))
        if (json.has("mangaTapToTurn")) setMangaTapToTurn(json.optBoolean("mangaTapToTurn"))
        if (json.has("mangaVolumeKeyPaging")) setMangaVolumeKeyPaging(json.optBoolean("mangaVolumeKeyPaging"))
        if (json.has("mangaKeepScreenOn")) setMangaKeepScreenOn(json.optBoolean("mangaKeepScreenOn"))
        if (json.has("mangaShowPageIndicator")) setMangaShowPageIndicator(json.optBoolean("mangaShowPageIndicator"))
        if (json.has("showFollowingAuthorWorks")) setShowFollowingAuthorWorks(json.optBoolean("showFollowingAuthorWorks"))
        if (json.has("autoFollowOnBookmark")) setAutoFollowOnBookmark(json.optBoolean("autoFollowOnBookmark"))
        if (json.has("autoDownloadOnBookmark")) setAutoDownloadOnBookmark(json.optBoolean("autoDownloadOnBookmark"))
        if (json.has("autoBookmarkOnDownload")) setAutoBookmarkOnDownload(json.optBoolean("autoBookmarkOnDownload"))
        if (json.has("defaultPrivateFollow")) setDefaultPrivateFollow(json.optBoolean("defaultPrivateFollow"))
        if (json.has("defaultPrivateBookmark")) setDefaultPrivateBookmark(json.optBoolean("defaultPrivateBookmark"))
        if (json.has("bookmarksWaterfall")) setBookmarksWaterfall(json.optBoolean("bookmarksWaterfall"))
        if (json.has("immersiveViewingMask")) setImmersiveViewingMask(json.optInt("immersiveViewingMask", 0))
        else if (json.has("immersiveViewing")) setImmersiveViewing(json.optBoolean("immersiveViewing"))
        if (json.has("translationProvider")) setTranslationProvider(TranslationProvider.fromKey(json.optString("translationProvider")))
        if (json.has("translationTargetLanguage")) setTranslationTargetLanguage(TranslationTargetLanguage.fromKey(json.optString("translationTargetLanguage")))
        // A remote single configuration must never retarget a saved local credential.
        if (current.translationProfiles.isEmpty()) {
            if (json.has("translationLlmBaseUrl")) setTranslationLlmBaseUrl(json.optString("translationLlmBaseUrl"))
            if (json.has("translationLlmModel")) setTranslationLlmModel(json.optString("translationLlmModel"))
        }
        if (json.has("translationLlmPrompt")) setTranslationLlmPrompt(json.optString("translationLlmPrompt"))
        if (json.has("translationNovelEngine")) setTranslationEngine(TranslationScope.NOVEL_BODY, TranslationProvider.fromKey(json.optString("translationNovelEngine")))
        if (json.has("translationTitleEngine")) setTranslationEngine(TranslationScope.TITLE, TranslationProvider.fromKey(json.optString("translationTitleEngine")))
        if (json.has("translationCaptionEngine")) setTranslationEngine(TranslationScope.CAPTION, TranslationProvider.fromKey(json.optString("translationCaptionEngine")))
        if (json.has("translationTagEngine")) setTranslationEngine(TranslationScope.TAG, TranslationProvider.fromKey(json.optString("translationTagEngine")))
        if (json.has("translationPixpediaEngine")) setTranslationEngine(TranslationScope.PIXPEDIA, TranslationProvider.fromKey(json.optString("translationPixpediaEngine")))
        if (json.has("translationAuthorEngine")) setTranslationEngine(TranslationScope.AUTHOR, TranslationProvider.fromKey(json.optString("translationAuthorEngine")))
        if (json.has("translationSeriesEngine")) setTranslationEngine(TranslationScope.SERIES, TranslationProvider.fromKey(json.optString("translationSeriesEngine")))
        if (json.has("translationCommentEngine")) setTranslationEngine(TranslationScope.COMMENT, TranslationProvider.fromKey(json.optString("translationCommentEngine")))
        if (json.has("translateNovelTitle")) setTranslateNovelTitle(json.optBoolean("translateNovelTitle"))
        if (json.has("translationFallback")) setTranslationFallback(TranslationProvider.fromKey(json.optString("translationFallback")))
        if (json.has("autoTranslate")) setAutoTranslate(json.optBoolean("autoTranslate"))
        if (json.has("preferPixivOfficialTranslation")) {
            setPreferPixivOfficialTranslation(json.optBoolean("preferPixivOfficialTranslation", true))
        }
        json.optJSONObject("reader")?.let { r ->
            if (r.has("fontSize")) setReaderFontSize(r.optInt("fontSize", 17))
            if (r.has("weight")) setReaderWeight(r.optInt("weight", 400))
            if (r.has("indent")) setReaderIndent(r.optBoolean("indent", true))
            if (r.has("paperTheme")) setReaderPaperTheme(PaperTheme.fromKey(r.optString("paperTheme")))
            if (r.has("lineSpacing")) setReaderLineSpacing(r.optDouble("lineSpacing", 1.9).toFloat())
            if (r.has("paged")) setReaderPaged(r.optBoolean("paged", false))
            if (r.has("pageAnimation")) setReaderPageAnimation(ReaderPageAnimation.fromKey(r.optString("pageAnimation")))
            if (r.has("scriptMode")) setReaderScriptMode(ChineseScriptMode.fromKey(r.optString("scriptMode")))
            if (r.has("fontFamily")) setReaderFontFamily(ReaderFontFamily.fromKey(r.optString("fontFamily")))
            if (r.has("paragraphSpacing")) setReaderParagraphSpacing(r.optInt("paragraphSpacing", 14))
            if (r.has("horizontalMargin")) setReaderHorizontalMargin(r.optInt("horizontalMargin", 24))
            if (r.has("verticalMargin")) setReaderVerticalMargin(r.optInt("verticalMargin", 16))
            if (r.has("volumeKeyPaging")) setReaderVolumeKeyPaging(r.optBoolean("volumeKeyPaging", false))
            if (r.has("showRuby")) setReaderShowRuby(r.optBoolean("showRuby", true))
        }
    }

    @Synchronized
    fun exportSyncTagsJson(): JSONObject = JSONObject()
        .put("v", 2)
        .put("favoriteTags", JSONArray(current.favoriteTags))
        .put("blockedTags", JSONArray(current.blockedTags))
        .put("favoriteTimes", favoriteTimes.snapshot())
        .put("blockedTimes", blockedTimes.snapshot())

    @Synchronized
    fun applySyncTags(json: JSONObject, merge: Boolean) {
        fun applyList(key: String, times: SyncTimes, field: String, list: List<String>): List<String> {
            val array = json.optJSONArray(field + "Tags") ?: return list
            val remote = (0 until array.length()).map { array.optString(it).trim() }.filter { it.isNotEmpty() }.toSet()
            val next = times.mergeMembership(list, remote, json.optJSONObject(field + "Times"), merge)
            if (next.isEmpty()) store.remove(key) else store.putString(key, encodeStringList(next))
            return next
        }
        val favorites = applyList(KEY_FAVORITE_TAGS, favoriteTimes, "favorite", current.favoriteTags)
        val blocked = applyList(KEY_BLOCKED_TAGS, blockedTimes, "blocked", current.blockedTags)
        _state.value = current.copy(favoriteTags = favorites, blockedTags = blocked)
    }

    fun exportSyncHistory(): Pair<List<HistoryEntry>, List<SearchHistoryEntry>> =
        _state.value.history to _state.value.searchHistory

    internal fun syncHistoryBucketFor(userId: String?): String =
        userId?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { "$SYNC_HISTORY_HASHED_PREFIX${hashAccountId(it)}" }
            ?: SYNC_HISTORY_GUEST_BUCKET

    /** Exports non-empty browsing history buckets across all stored accounts and guest mode using hashed bucket keys. */
    fun exportAllAccountHistories(): Map<String, List<HistoryEntry>> {
        val activeUid = _state.value.session?.userId?.trim()?.takeIf { it.isNotEmpty() }
        val result = LinkedHashMap<String, List<HistoryEntry>>()
        val candidateUids = linkedSetOf<String>()
        if (activeUid != null) candidateUids += activeUid
        _state.value.accounts.forEach { acct ->
            val uid = acct.userId.trim()
            if (uid.isNotEmpty()) candidateUids += uid
        }
        for (uid in candidateUids) {
            val list = if (uid == activeUid) {
                _state.value.history
            } else {
                loadHistoryFor(uid)
            }
            if (list.isNotEmpty()) result[syncHistoryBucketFor(uid)] = list
        }
        val guestList = if (activeUid == null) {
            _state.value.history
        } else {
            store.getString(KEY_HISTORY_GUEST)?.let(::decodeHistory).orEmpty()
        }
        if (guestList.isNotEmpty()) result[SYNC_HISTORY_GUEST_BUCKET] = guestList
        return result
    }

    /** Exports only the active account (or guest) browsing history bucket using a hashed bucket key for plaintext backups. */
    fun exportActiveAccountHistoryBucket(): Map<String, List<HistoryEntry>> {
        val activeUid = _state.value.session?.userId?.trim()?.takeIf { it.isNotEmpty() }
        val activeHistory = _state.value.history
        if (activeHistory.isEmpty()) return emptyMap()
        val bucketKey = syncHistoryBucketFor(activeUid)
        return linkedMapOf(bucketKey to activeHistory)
    }

    fun applySyncHistory(
        history: List<HistoryEntry>,
        searchHistory: List<SearchHistoryEntry>,
        merge: Boolean,
    ) {
        val nextHistory = mergeHistoryEntries(
            incoming = history,
            existing = _state.value.history,
            merge = merge,
        )
        val nextSearch = mergeSearchHistoryEntries(searchHistory, _state.value.searchHistory, merge)
        val historyKey = historyKeyFor(_state.value.session?.userId)
        if (nextHistory.isEmpty()) store.remove(historyKey) else store.putString(historyKey, encodeHistory(nextHistory))
        if (nextSearch.isEmpty()) store.remove(KEY_SEARCH_HISTORY) else store.putString(KEY_SEARCH_HISTORY, encodeSearchHistory(nextSearch))
        _state.value = _state.value.copy(history = nextHistory, searchHistory = nextSearch)
    }

    /**
     * Applies per-account browsing history buckets from WebDAV v2+ backups.
     * Supports both hashed bucket keys (`h:<24-hex>`) and legacy raw UID bucket keys,
     * falling back seamlessly to [applySyncHistory] for v1 backups without buckets.
     */
    fun applySyncHistoryByAccount(
        byAccount: Map<String, List<HistoryEntry>>,
        fallbackHistory: List<HistoryEntry>,
        searchHistory: List<SearchHistoryEntry>,
        merge: Boolean,
    ) {
        if (byAccount.isEmpty()) {
            applySyncHistory(fallbackHistory, searchHistory, merge)
            return
        }
        val activeUid = _state.value.session?.userId?.trim()?.takeIf { it.isNotEmpty() }
        val activeHashedBucket = syncHistoryBucketFor(activeUid)
        val activeLegacyBucket = activeUid ?: SYNC_HISTORY_GUEST_BUCKET
        val touchedKeys = HashSet<String>()
        byAccount.forEach { (bucket, incomingList) ->
            val key: String
            val existingList: List<HistoryEntry>
            when {
                bucket == SYNC_HISTORY_GUEST_BUCKET -> {
                    key = KEY_HISTORY_GUEST
                    existingList = loadHistoryFor(null)
                }
                bucket.startsWith(SYNC_HISTORY_HASHED_PREFIX) -> {
                    val hash = bucket.removePrefix(SYNC_HISTORY_HASHED_PREFIX).trim().lowercase(Locale.ROOT)
                    if (!SYNC_HASHED_BUCKET_REGEX.matches(hash)) return@forEach
                    key = "$KEY_HISTORY_HASHED_PREFIX$hash"
                    existingList = store.getString(key)?.let(::decodeHistory).orEmpty()
                }
                else -> {
                    // Legacy backup keyed by raw Pixiv UID; map transparently to the hashed local bucket.
                    key = historyKeyFor(bucket)
                    existingList = loadHistoryFor(bucket)
                }
            }
            val effectiveMerge = merge || (key in touchedKeys)
            val nextList = mergeHistoryEntries(incoming = incomingList, existing = existingList, merge = effectiveMerge)
            if (nextList.isEmpty()) store.remove(key) else store.putString(key, encodeHistory(nextList))
            touchedKeys += key
        }
        if (activeHashedBucket !in byAccount && activeLegacyBucket !in byAccount && fallbackHistory.isNotEmpty()) {
            val activeKey = historyKeyFor(activeUid)
            val existingActive = loadHistoryFor(activeUid)
            val nextActive = mergeHistoryEntries(incoming = fallbackHistory, existing = existingActive, merge = merge)
            if (nextActive.isEmpty()) store.remove(activeKey) else store.putString(activeKey, encodeHistory(nextActive))
        }
        val nextSearch = mergeSearchHistoryEntries(searchHistory, _state.value.searchHistory, merge)
        if (nextSearch.isEmpty()) store.remove(KEY_SEARCH_HISTORY) else store.putString(KEY_SEARCH_HISTORY, encodeSearchHistory(nextSearch))
        _state.value = _state.value.copy(
            history = loadHistoryFor(activeUid),
            searchHistory = nextSearch,
        )
    }

    private fun mergeHistoryEntries(
        incoming: List<HistoryEntry>,
        existing: List<HistoryEntry>,
        merge: Boolean,
    ): List<HistoryEntry> {
        val validIncoming = incoming
            .filter { it.pid.isNotBlank() && it.title.isNotBlank() }
            .map { it.copy(at = normalizeHistoryTimestamp(it.at)) }
        val cap = _state.value.browseHistoryLimit.maxEntries
        fun applyCap(list: List<HistoryEntry>): List<HistoryEntry> =
            if (cap != null && cap > 0) list.take(cap) else list
        if (!merge) {
            return applyCap(
                validIncoming
                    .distinctBy { it.pid to it.kind }
                    .sortedByDescending { it.at },
            )
        }
        val validExisting = existing
            .filter { it.pid.isNotBlank() && it.title.isNotBlank() }
            .map { it.copy(at = normalizeHistoryTimestamp(it.at)) }
        val byKey = LinkedHashMap<Pair<String, String>, HistoryEntry>()
        for (entry in validIncoming + validExisting) {
            val key = entry.pid to entry.kind
            val prev = byKey[key]
            if (prev == null) {
                byKey[key] = entry
            } else {
                val (winner, loser) = if (entry.at > prev.at) entry to prev else prev to entry
                byKey[key] = winner.copy(
                    thumbUrl = winner.thumbUrl.ifBlank { loser.thumbUrl },
                    userName = winner.userName.ifBlank { loser.userName },
                    tags = winner.tags.ifEmpty { loser.tags },
                )
            }
        }
        return applyCap(byKey.values.sortedByDescending { it.at })
    }

    private fun mergeSearchHistoryEntries(
        searchHistory: List<SearchHistoryEntry>,
        existing: List<SearchHistoryEntry>,
        merge: Boolean,
    ): List<SearchHistoryEntry> {
        val incoming = searchHistory
            .filter { it.query.isNotBlank() }
            .map { it.copy(at = normalizeHistoryTimestamp(it.at)) }
        val pool = if (merge) {
            incoming + existing
                .filter { it.query.isNotBlank() }
                .map { it.copy(at = normalizeHistoryTimestamp(it.at)) }
        } else {
            incoming
        }
        return pool
            .sortedByDescending { it.at }
            .distinctBy { it.query.trim().lowercase() }
            .take(MAX_SEARCH_HISTORY)
    }

    /**
     * Exports account OAuth tokens/cookies and custom LLM API key.
     * MUST ONLY be stored inside an AES-256-GCM encrypted envelope via SyncCrypto.
     */
    fun exportSyncSecretsJson(): JSONObject {
        val s = _state.value
        return JSONObject().apply {
            put("v", 1)
            put("activeUserId", s.session?.userId.orEmpty())
            put("accounts", JSONArray(encodeAccounts(s.accounts)))
            put("translationLlmApiKey", s.translationLlmApiKey)
            put("translationKeyEndpoint", s.translationLlmBaseUrl)
            put("fanboxCookie", peekFanboxCookie().orEmpty())
        }
    }

    /**
     * Imports decrypted account credentials and optional LLM API key.
     * Returns 	rue when the active Pixiv account session changed.
     */
    fun applySyncSecretsJson(json: JSONObject, merge: Boolean): Boolean {
        val prevActiveUid = _state.value.session?.userId
        val remoteAccountsJson = json.optJSONArray("accounts")
        val remoteAccounts = if (remoteAccountsJson != null) {
            decodeAccountsArray(remoteAccountsJson)
        } else {
            emptyList()
        }
        val remoteActiveUid = json.optString("activeUserId").trim()
        val nextAccounts = if (merge) {
            val byUid = LinkedHashMap<String, StoredAccount>()
            _state.value.accounts.forEach { byUid[it.userId] = it }
            remoteAccounts.forEach { incoming ->
                val local = byUid[incoming.userId]
                if (local == null) {
                    byUid[incoming.userId] = incoming
                } else {
                    // Prefer the token with the newer expiry; fill missing metadata.
                    val preferIncoming = incoming.expiresAtMillis >= local.expiresAtMillis &&
                        (incoming.isOAuth || !local.isOAuth)
                    val base = if (preferIncoming) incoming else local
                    val other = if (preferIncoming) local else incoming
                    byUid[incoming.userId] = base.copy(
                        name = base.name.ifBlank { other.name },
                        account = base.account.ifBlank { other.account },
                        mailAddress = base.mailAddress.ifBlank { other.mailAddress },
                        avatarUrl = base.avatarUrl.ifBlank { other.avatarUrl },
                        backgroundUrl = base.backgroundUrl.ifBlank { other.backgroundUrl },
                        metadataSynced = base.metadataSynced || other.metadataSynced,
                    )
                }
            }
            byUid.values.toList()
        } else {
            remoteAccounts
        }

        val targetActive = when {
            !prevActiveUid.isNullOrBlank() && merge && nextAccounts.any { it.userId == prevActiveUid } ->
                nextAccounts.first { it.userId == prevActiveUid }
            remoteActiveUid.isNotEmpty() && nextAccounts.any { it.userId == remoteActiveUid } ->
                nextAccounts.first { it.userId == remoteActiveUid }
            else -> nextAccounts.firstOrNull()
        }

        persistAccounts(nextAccounts)
        val nextSession = targetActive?.toSession()
        if (targetActive != null) {
            persistActiveSessionKeys(targetActive)
        } else if (!merge) {
            clearActiveSessionKeys()
        }
        publishSession(nextSession)

        val remoteApiKey = json.optString("translationLlmApiKey").takeIf {
            json.optString("translationKeyEndpoint", current.translationLlmBaseUrl) == current.translationLlmBaseUrl
        }.orEmpty()
        val nextApiKey = if (merge && remoteApiKey.isBlank()) {
            _state.value.translationLlmApiKey
        } else {
            remoteApiKey
        }
        if (current.translationProfiles.isEmpty() && nextApiKey != _state.value.translationLlmApiKey) {
            setTranslationLlmApiKey(nextApiKey)
        }
        if (json.has("fanboxCookie")) {
            val remoteFanboxCookie = FanboxApi.normalizeSessionCookieInput(json.optString("fanboxCookie"))
            if (remoteFanboxCookie.isNotEmpty()) {
                saveFanboxCookie(remoteFanboxCookie)
            } else if (!merge) {
                clearFanboxCookie()
            }
        }

        val sessionChanged = prevActiveUid != nextSession?.userId
        _state.value = _state.value.copy(
            accounts = nextAccounts,
            session = nextSession,
            sessionUserName = targetActive?.name.orEmpty(),
            history = if (sessionChanged) loadHistoryFor(nextSession?.userId) else _state.value.history,
        )
        return sessionChanged
    }

    // --------------------------------------------------------------- history

    fun recordNovelVisit(work: NovelDetail) {
        addHistory(HistoryEntry(
            pid = work.id, kind = HistoryEntry.KIND_NOVEL, title = work.title,
            thumbUrl = work.coverUrl, at = System.currentTimeMillis(), userName = work.userName,
            illustType = -1, xRestrict = work.xRestrict, aiType = work.aiType, tags = work.tags,
        ))
    }

    /**
     * Updates the browsing history retention cap. Switching to [BrowseHistoryLimit.INCOGNITO]
     * stops recording new visits without wiping existing saved entries; lowering a positive cap
     * trims currently saved Pixiv and FANBOX histories immediately.
     */
    /**
     * Updates the browsing history display/recording cap. Lowering the cap never silently
     * deletes already-saved entries — excess older entries stay persisted and are folded
     * in the history screen until the user explicitly invokes [trimHistoryToLimit].
     */
    @Synchronized
    fun setBrowseHistoryLimit(limit: BrowseHistoryLimit) {
        store.putString(KEY_BROWSE_HISTORY_LIMIT, limit.key)
        updatePreference(
            "browseHistoryLimit",
            _state.value.copy(browseHistoryLimit = limit),
        )
    }

    /**
     * Explicitly trims persisted Pixiv and FANBOX histories down to the active positive
     * [BrowseHistoryLimit]. Returns the number of Pixiv history records removed.
     */
    @Synchronized
    fun trimHistoryToLimit(): Int {
        val cap = _state.value.browseHistoryLimit.maxEntries ?: return 0
        if (cap <= 0) return 0
        val currentHistory = _state.value.history
        val currentFanbox = _state.value.fanboxHistory
        val removedPixiv = (currentHistory.size - cap).coerceAtLeast(0)
        val removedFanbox = (currentFanbox.size - cap).coerceAtLeast(0)
        if (removedPixiv == 0 && removedFanbox == 0) return 0
        val nextHistory = if (removedPixiv > 0) {
            currentHistory.take(cap).also {
                store.putString(historyKeyFor(_state.value.session?.userId), encodeHistory(it))
            }
        } else {
            currentHistory
        }
        val nextFanbox = if (removedFanbox > 0) {
            currentFanbox.take(cap).also {
                store.putString(KEY_FANBOX_HISTORY, encodeHistory(it))
            }
        } else {
            currentFanbox
        }
        _state.value = _state.value.copy(
            history = nextHistory,
            fanboxHistory = nextFanbox,
        )
        return removedPixiv
    }

    /** Newest first, de-duplicated by (pid, kind), without silently dropping existing excess entries. */
    fun addHistory(entry: HistoryEntry) {
        if (entry.pid.isBlank() || entry.title.isBlank()) return
        val limit = _state.value.browseHistoryLimit
        if (limit.isIncognito) return
        val resolvedAt = normalizeHistoryTimestamp(entry.at).let {
            if (it > 0L) it else System.currentTimeMillis()
        }
        val normalized = entry.copy(at = resolvedAt)
        val history = _state.value.history
        val visit = if (normalized.kind == HistoryEntry.KIND_TAG && normalized.thumbUrl.isBlank()) {
            val previous = history.firstOrNull { it.kind == normalized.kind && it.pid == normalized.pid }
            normalized.copy(thumbUrl = previous?.thumbUrl.orEmpty())
        } else normalized
        val combined = listOf(visit) + history.filterNot {
            it.pid == normalized.pid && it.kind == normalized.kind
        }
        val cap = limit.maxEntries
        val effectiveCap = cap?.let { maxOf(it, history.size) }
        val next = if (effectiveCap != null) combined.take(effectiveCap) else combined
        store.putString(historyKeyFor(_state.value.session?.userId), encodeHistory(next))
        _state.value = _state.value.copy(history = next)
    }

    /** A late cover must not move a row, revive a deletion or update a newer visit. */
    fun updateTagHistoryCover(pid: String, visitedAt: Long, url: String) {
        if (url.isBlank()) return
        val history = _state.value.history
        val index = history.indexOfFirst { it.kind == HistoryEntry.KIND_TAG && it.pid == pid && it.at == visitedAt }
        if (index < 0 || history[index].thumbUrl == url) return
        val next = history.toMutableList()
        next[index] = history[index].copy(thumbUrl = url)
        store.putString(historyKeyFor(_state.value.session?.userId), encodeHistory(next))
        _state.value = _state.value.copy(history = next)
    }

    fun removeHistory(pid: String, kind: String) {
        val next = _state.value.history.filterNot { it.pid == pid && it.kind == kind }
        if (next.size == _state.value.history.size) return
        val key = historyKeyFor(_state.value.session?.userId)
        if (next.isEmpty()) store.remove(key) else store.putString(key, encodeHistory(next))
        _state.value = _state.value.copy(history = next)
    }

    fun clearHistory() {
        store.remove(historyKeyFor(_state.value.session?.userId))
        _state.value = _state.value.copy(history = emptyList())
    }

    // -------------------------------------------------------- search history

    /** Records a searched keyword or tag separately from work browsing history (newest first). */
    fun addSearchHistory(
        query: String,
        mode: SearchMode = SearchMode.KEYWORD,
        at: Long = System.currentTimeMillis(),
    ) {
        val normalized = query.trim()
        if (normalized.isEmpty()) return
        val modeKey = mode.key
        val entry = SearchHistoryEntry(query = normalized, mode = modeKey, at = at)
        val next = (listOf(entry) + _state.value.searchHistory.filterNot {
            it.query.equals(normalized, ignoreCase = true)
        }).take(MAX_SEARCH_HISTORY)
        store.putString(KEY_SEARCH_HISTORY, encodeSearchHistory(next))
        _state.value = _state.value.copy(searchHistory = next)
    }

    fun removeSearchHistory(query: String) {
        val normalized = query.trim()
        if (normalized.isEmpty()) return
        val next = _state.value.searchHistory.filterNot {
            it.query.equals(normalized, ignoreCase = true)
        }
        if (next.size == _state.value.searchHistory.size) return
        if (next.isEmpty()) store.remove(KEY_SEARCH_HISTORY)
        else store.putString(KEY_SEARCH_HISTORY, encodeSearchHistory(next))
        _state.value = _state.value.copy(searchHistory = next)
    }

    fun clearSearchHistory() {
        store.remove(KEY_SEARCH_HISTORY)
        _state.value = _state.value.copy(searchHistory = emptyList())
    }

    @Synchronized
    fun recordDownloadHistory(entry: DownloadHistoryRecord) {
        val next = (listOf(entry) + _state.value.downloadHistory.filterNot { it.id == entry.id })
            .take(MAX_DOWNLOAD_HISTORY)
        store.putString(KEY_DOWNLOAD_HISTORY, encodeDownloadHistory(next))
        _state.value = _state.value.copy(downloadHistory = next)
    }

    @Synchronized
    fun updateDownloadHistoryRecords(transform: (List<DownloadHistoryRecord>) -> List<DownloadHistoryRecord>) {
        val current = _state.value.downloadHistory
        val next = transform(current).take(MAX_DOWNLOAD_HISTORY)
        if (next == current) return
        if (next.isEmpty()) store.remove(KEY_DOWNLOAD_HISTORY)
        else store.putString(KEY_DOWNLOAD_HISTORY, encodeDownloadHistory(next))
        _state.value = _state.value.copy(downloadHistory = next)
    }

    @Synchronized
    fun removeDownloadHistory(id: String) {
        val next = _state.value.downloadHistory.filterNot { it.id == id }
        if (next.size == _state.value.downloadHistory.size) return
        if (next.isEmpty()) store.remove(KEY_DOWNLOAD_HISTORY)
        else store.putString(KEY_DOWNLOAD_HISTORY, encodeDownloadHistory(next))
        _state.value = _state.value.copy(downloadHistory = next)
    }

    @Synchronized
    fun clearDownloadHistory() {
        store.remove(KEY_DOWNLOAD_HISTORY)
        _state.value = _state.value.copy(downloadHistory = emptyList())
    }

    /**
     * Returns all trusted, URI-free file hashes from both the persisted WebDAV manifest
     * and local verified download history entries (deduplicated by lowercase SHA-256).
     */
    fun trustedDownloadManifest(): List<TrustedDownloadManifestEntry> {
        val byHash = LinkedHashMap<String, TrustedDownloadManifestEntry>()
        loadTrustedDownloadManifest().forEach { entry ->
            val key = entry.sha256.trim().lowercase()
            if (key.isNotEmpty()) byHash[key] = entry.copy(sha256 = key)
        }
        _state.value.downloadHistory.forEach { rec ->
            if (rec.status != DownloadHistoryRecord.STATUS_COMPLETED) return@forEach
            rec.fileFingerprints.forEachIndexed { idx, fp ->
                val key = fp.sha256.trim().lowercase()
                if (key.isEmpty() || fp.byteSize <= 0L) return@forEach
                byHash.putIfAbsent(
                    key,
                    TrustedDownloadManifestEntry(
                        workId = rec.workId,
                        kind = rec.kind,
                        illustType = rec.illustType,
                        title = rec.title,
                        userName = rec.userName,
                        userId = rec.userId,
                        xRestrict = rec.xRestrict,
                        aiType = rec.aiType,
                        totalCount = rec.totalCount,
                        createdAt = rec.createdAt,
                        sha256 = key,
                        byteSize = fp.byteSize,
                        mimeType = fp.mimeType,
                        pageIndex = idx,
                    ),
                )
            }
        }
        return byHash.values.toList()
    }

    @Synchronized
    fun addTrustedDownloadManifestEntries(entries: List<TrustedDownloadManifestEntry>) {
        if (entries.isEmpty()) return
        val byHash = LinkedHashMap<String, TrustedDownloadManifestEntry>()
        (entries + loadTrustedDownloadManifest()).forEach { entry ->
            val key = entry.sha256.trim().lowercase()
            if (key.isNotEmpty() && entry.byteSize > 0L) {
                byHash.putIfAbsent(key, entry.copy(sha256 = key))
            }
        }
        val capped = byHash.values.take(MAX_TRUSTED_MANIFEST_ENTRIES)
        store.putString(KEY_TRUSTED_DOWNLOAD_MANIFEST, encodeTrustedDownloadManifest(capped))
    }

    /** Exports hashes and metadata only (never local `content://` URIs) for WebDAV sync. */
    fun exportDownloadManifestJson(): JSONObject {
        val entries = trustedDownloadManifest().take(MAX_TRUSTED_MANIFEST_ENTRIES)
        return JSONObject()
            .put("v", 1)
            .put("entries", JSONArray(encodeTrustedDownloadManifest(entries)))
    }

    @Synchronized
    fun applySyncDownloadManifestJson(json: JSONObject, merge: Boolean) {
        val incoming = decodeTrustedDownloadManifest(json.optJSONArray("entries"))
        val byHash = LinkedHashMap<String, TrustedDownloadManifestEntry>()
        val source = if (merge) loadTrustedDownloadManifest() + incoming else incoming
        source.forEach { entry ->
            val key = entry.sha256.trim().lowercase()
            if (key.isNotEmpty() && entry.byteSize > 0L) {
                val prev = byHash[key]
                if (prev == null || entry.createdAt > prev.createdAt) {
                    byHash[key] = entry.copy(sha256 = key)
                }
            }
        }
        val capped = byHash.values
            .sortedByDescending { it.createdAt }
            .take(MAX_TRUSTED_MANIFEST_ENTRIES)
        if (capped.isEmpty()) store.remove(KEY_TRUSTED_DOWNLOAD_MANIFEST)
        else store.putString(KEY_TRUSTED_DOWNLOAD_MANIFEST, encodeTrustedDownloadManifest(capped))
    }

    /** Toggles bookmarking [tag] locally; returns `true` when [tag] is now favorited. */
    @Synchronized
    fun toggleFavoriteTag(tag: String): Boolean =
        toggleTagPreference(KEY_FAVORITE_TAGS, _state.value.favoriteTags, tag) { next ->
            _state.value = _state.value.copy(favoriteTags = next)
        }

    /** Toggles blocking [tag] locally; returns `true` when [tag] is now blocked. */
    @Synchronized
    fun toggleBlockedTag(tag: String): Boolean =
        toggleTagPreference(KEY_BLOCKED_TAGS, _state.value.blockedTags, tag) { next ->
            _state.value = _state.value.copy(blockedTags = next)
        }

    @Synchronized
    fun removeBlockedTags(tags: Set<String>) {
        val removed = current.blockedTags.filter { it in tags }
        if (removed.isEmpty()) return
        val next = current.blockedTags.filterNot { it in tags }
        if (next.isEmpty()) store.remove(KEY_BLOCKED_TAGS) else store.putString(KEY_BLOCKED_TAGS, encodeStringList(next))
        blockedTimes.touchAll(removed)
        _state.value = current.copy(blockedTags = next)
    }

    private inline fun toggleTagPreference(
        key: String,
        currentList: List<String>,
        tag: String,
        apply: (List<String>) -> Unit,
    ): Boolean {
        val normalized = tag.trim()
        if (normalized.isEmpty()) return false
        val alreadyPresent = normalized in currentList
        val next = if (alreadyPresent) {
            currentList.filterNot { it == normalized }
        } else {
            listOf(normalized) + currentList
        }
        if (next.isEmpty()) store.remove(key)
        else store.putString(key, encodeStringList(next))
        val times = if (key == KEY_FAVORITE_TAGS) favoriteTimes else blockedTimes
        times.touch(normalized)
        apply(next)
        return !alreadyPresent
    }

    private fun load(): SettingsState {
        // Split the old shared engines once, so later changes remain independent on restart.
        fun splitEngine(key: String, previous: String): TranslationProvider {
            val keyValue = store.getString(key) ?: (store.getString(previous) ?: TranslationProvider.GOOGLE.key)
                .also { store.putString(key, it) }
            return TranslationProvider.fromKey(keyValue)
        }

        val cookie = store.getString(KEY_COOKIE).orEmpty()
        val accessToken = store.getString(KEY_OAUTH_ACCESS_TOKEN).orEmpty()
        val refreshToken = store.getString(KEY_OAUTH_REFRESH_TOKEN).orEmpty()
        val expiresAtMillis = store.getString(KEY_OAUTH_EXPIRES_AT)?.toLongOrNull() ?: 0L
        val userId = store.getString(KEY_USER_ID)
        val savedUserName = store.getString(KEY_USER_NAME).orEmpty()
        val legacySession = when {
            !userId.isNullOrBlank() && (accessToken.isNotBlank() || refreshToken.isNotBlank()) -> Session(
                cookie = cookie,
                userId = userId,
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresAtMillis = expiresAtMillis,
            )
            !userId.isNullOrBlank() && cookie.isNotBlank() -> Session(cookie = cookie, userId = userId)
            else -> null
        }
        val persistedAccounts = loadAccounts()
        val accounts = when {
            persistedAccounts.isNotEmpty() -> {
                if (legacySession != null && persistedAccounts.none { it.userId == legacySession.userId }) {
                    persistedAccounts + StoredAccount(
                        userId = legacySession.userId,
                        cookie = legacySession.cookie,
                        accessToken = legacySession.accessToken,
                        refreshToken = legacySession.refreshToken,
                        expiresAtMillis = legacySession.expiresAtMillis,
                        name = savedUserName,
                    )
                } else {
                    persistedAccounts
                }
            }
            legacySession != null -> listOf(
                StoredAccount(
                    userId = legacySession.userId,
                    cookie = legacySession.cookie,
                    accessToken = legacySession.accessToken,
                    refreshToken = legacySession.refreshToken,
                    expiresAtMillis = legacySession.expiresAtMillis,
                    name = savedUserName,
                ),
            )
            else -> emptyList()
        }
        val activeAccount = if (legacySession != null) {
            accounts.firstOrNull { it.userId == legacySession.userId }
        } else {
            null
        }
        val session = activeAccount?.toSession() ?: legacySession
        val resolvedUserName = when {
            session == null -> ""
            !activeAccount?.name.isNullOrBlank() -> activeAccount.name
            else -> savedUserName
        }
        val legacyRevealR18 = store.getBoolean(KEY_REVEAL_R18, true)
        val legacyDefaultPolicy = if (legacyRevealR18) ContentFilterPolicy.SHOW else ContentFilterPolicy.BLUR
        val r18Filter = ContentFilterPolicy.fromKey(store.getString(KEY_R18_POLICY)) ?: legacyDefaultPolicy
        val r18gFilter = ContentFilterPolicy.fromKey(store.getString(KEY_R18G_POLICY)) ?: r18Filter
        val aiFilter = ContentFilterPolicy.fromKey(store.getString(KEY_AI_POLICY)) ?: ContentFilterPolicy.SHOW
        val recommendQuality = RecommendQualityLevel.fromKey(store.getString(KEY_RECOMMEND_QUALITY))
        val hideBookmarkedInRecommend = store.getBoolean(KEY_HIDE_BOOKMARKED_IN_RECOMMEND, false)
        val showR18InRecommend = store.getBoolean(KEY_SHOW_R18_IN_RECOMMEND, false)
        val homeRecommendSource = HomeRecommendSource.fromKey(store.getString(KEY_HOME_RECOMMEND_SOURCE))
        // Old toolbars could have an arbitrary number of actions behind More. Recover
        // the tail before the saved tray, without rewriting preferences on a read.
        fun toolbar(actionsKey: String, trayKey: String, allowed: List<ViewerToolbarAction>,
                    defaults: List<ViewerToolbarAction>): Pair<List<ViewerToolbarAction>, List<ViewerToolbarAction>> {
            val actions = ViewerToolbarAction.decodeList(store.getString(actionsKey), allowed, defaults)
            val tray = ViewerToolbarAction.decodeList(store.getString(trayKey), allowed, emptyList())
            val active = actions.take(ViewerToolbarAction.MAX_ACTIONS)
            val remaining = (actions.drop(ViewerToolbarAction.MAX_ACTIONS) + tray).distinct() - active.toSet()
            return active to remaining
        }
        val (viewerActions, viewerTray) = toolbar(KEY_VIEWER_TOOLBAR_ACTIONS, KEY_VIEWER_TRAY_ORDER,
            ViewerToolbarAction.ILLUST_AVAILABLE_ACTIONS, ViewerToolbarAction.DEFAULT_ILLUST_ACTIONS)
        val (mangaActions, mangaTray) = toolbar(KEY_MANGA_TOOLBAR_ACTIONS, KEY_MANGA_TRAY_ORDER,
            ViewerToolbarAction.MANGA_AVAILABLE_ACTIONS, ViewerToolbarAction.DEFAULT_MANGA_ACTIONS)
        return SettingsState(
            session = session,
            sessionUserName = resolvedUserName,
            accounts = accounts,
            r18Filter = r18Filter,
            r18gFilter = r18gFilter,
            aiFilter = aiFilter,
            recommendQuality = recommendQuality,
            hideBookmarkedInRecommend = hideBookmarkedInRecommend,
            showR18InRecommend = showR18InRecommend,
            homeRecommendSource = homeRecommendSource,
            waterfallQuality = ImageQuality.coerceCardQuality(
                ImageQuality.fromKey(store.getString(KEY_WATERFALL_QUALITY), ImageQuality.LOW),
            ),
            listQuality = ImageQuality.coerceCardQuality(
                ImageQuality.fromKey(store.getString(KEY_LIST_QUALITY), ImageQuality.MEDIUM),
            ),
            detailQuality = ImageQuality.fromKey(store.getString(KEY_DETAIL_QUALITY), ImageQuality.MEDIUM),
            illustViewerQuality = ImageQuality.fromKey(
                store.getString(KEY_ILLUST_VIEWER_QUALITY) ?: store.getString(KEY_VIEWER_QUALITY),
                ImageQuality.ORIGINAL,
            ),
            mangaViewerQuality = ImageQuality.fromKey(
                store.getString(KEY_MANGA_VIEWER_QUALITY) ?: store.getString(KEY_VIEWER_QUALITY),
                ImageQuality.HIGH,
            ),
            mangaPreloadPages = readInt(KEY_MANGA_PRELOAD_PAGES, 0).coerceIn(0, MAX_MANGA_PRELOAD_PAGES),
            showFanboxEntry = store.getBoolean(KEY_SHOW_FANBOX_ENTRY, true),
            legacySettingsLayout = store.getBoolean(KEY_LEGACY_SETTINGS_LAYOUT, false),
            touchHaptics = store.getBoolean(KEY_TOUCH_HAPTICS, true),
            bottomBarScrollToTop = store.getBoolean(KEY_BOTTOM_BAR_SCROLL_TO_TOP, true),
            language = AppLanguage.fromTag(store.getString(KEY_LANGUAGE)),
            themeMode = ThemeMode.fromKey(store.getString(KEY_THEME)),
            contourGlow = store.getBoolean(KEY_CONTOUR_GLOW, true),
            sharedViewEnabled = store.getBoolean(KEY_SHARED_VIEW_ENABLED, true),
            leftHanded = store.getBoolean(KEY_LEFT_HANDED, false),
            welcomeAccepted = store.getBoolean(KEY_WELCOME_ACCEPTED, false),
            history = loadHistoryFor(session?.userId),
            searchHistory = loadSearchHistory(),
            favoriteTags = loadStringList(KEY_FAVORITE_TAGS),
            blockedTags = loadStringList(KEY_BLOCKED_TAGS),
            downloadTreeUri = store.getString(KEY_DOWNLOAD_TREE_URI).orEmpty(),
            downloadScanTreeUri = store.getString(KEY_DOWNLOAD_SCAN_TREE_URI).orEmpty(),
            downloadNameFormat = store.getString(KEY_DOWNLOAD_NAME_FORMAT).orEmpty(),
            downloadAutoFolder = store.getBoolean(KEY_DOWNLOAD_AUTO_FOLDER, true),
            downloadFolderRule = DownloadFolderRule.fromKey(store.getString(KEY_DOWNLOAD_FOLDER_RULE)),
            downloadConcurrency = store.getString(KEY_DOWNLOAD_CONCURRENCY)?.toIntOrNull()
                ?.coerceIn(MIN_DOWNLOAD_CONCURRENCY, MAX_DOWNLOAD_CONCURRENCY) ?: DEFAULT_DOWNLOAD_CONCURRENCY,
            downloadHistory = loadDownloadHistory(),
            processTextEnabled = store.getBoolean(KEY_PROCESS_TEXT_ENABLED, true),
            externalAppLinksEnabled = store.getBoolean(KEY_EXTERNAL_APP_LINKS_ENABLED, true),
            workShareFormat = store.getString(KEY_WORK_SHARE_FORMAT).orEmpty(),
            authorShareFormat = store.getString(KEY_AUTHOR_SHARE_FORMAT).orEmpty(),
            tagShareFormat = store.getString(KEY_TAG_SHARE_FORMAT).orEmpty(),
            skippedUpdateTag = store.getString(KEY_SKIPPED_UPDATE_TAG).orEmpty(),
            viewerVertical = store.getBoolean(KEY_VIEWER_VERTICAL, true),
            mangaViewerVertical = run {
                val fallbackVertical = runCatching {
                    store.getBoolean(KEY_MANGA_VIEWER_VERTICAL, store.getBoolean(KEY_VIEWER_VERTICAL, true))
                }.getOrElse {
                    store.getString(KEY_MANGA_VIEWER_VERTICAL)?.toBooleanStrictOrNull()
                        ?: store.getBoolean(KEY_VIEWER_VERTICAL, true)
                }
                MangaReadingMode.fromKey(store.getString(KEY_MANGA_READING_MODE), fallbackVertical).isVertical
            },
            mangaReadingMode = run {
                val fallbackVertical = runCatching {
                    store.getBoolean(KEY_MANGA_VIEWER_VERTICAL, store.getBoolean(KEY_VIEWER_VERTICAL, true))
                }.getOrElse {
                    store.getString(KEY_MANGA_VIEWER_VERTICAL)?.toBooleanStrictOrNull()
                        ?: store.getBoolean(KEY_VIEWER_VERTICAL, true)
                }
                MangaReadingMode.fromKey(store.getString(KEY_MANGA_READING_MODE), fallbackVertical)
            },
            mangaPageGap = store.getBoolean(KEY_MANGA_PAGE_GAP, false),
            mangaDoublePage = store.getBoolean(KEY_MANGA_DOUBLE_PAGE, false),
            mangaCoverSolo = store.getBoolean(KEY_MANGA_COVER_SOLO, true),
            mangaTapToTurn = store.getBoolean(KEY_MANGA_TAP_TO_TURN, true),
            mangaVolumeKeyPaging = store.getBoolean(KEY_MANGA_VOLUME_KEY_PAGING, false),
            mangaKeepScreenOn = store.getBoolean(KEY_MANGA_KEEP_SCREEN_ON, false),
            mangaShowPageIndicator = store.getBoolean(KEY_MANGA_SHOW_PAGE_INDICATOR, true),
            mangaDimOverlay = (readInt(KEY_MANGA_DIM_OVERLAY, 0).coerceIn(0, 65)) / 100f,
            developerModeEnabled = store.getBoolean(KEY_DEVELOPER_MODE, false),
            showFollowingAuthorWorks = store.getBoolean(KEY_SHOW_FOLLOWING_AUTHOR_WORKS, true),
            notifFollowedYou = store.getBoolean(KEY_NOTIF_FOLLOWED_YOU, true),
            notifMyPixivApproved = store.getBoolean(KEY_NOTIF_MYPIXIV_APPROVED, true),
            notifFollowingWorks = store.getBoolean(KEY_NOTIF_FOLLOWING_WORKS, true),
            notifSeriesUpdates = store.getBoolean(KEY_NOTIF_SERIES_UPDATES, true),
            notifPixivision = store.getBoolean(KEY_NOTIF_PIXIVISION, true),
            notifFanboxFollowingPosts = store.getBoolean(KEY_NOTIF_FANBOX_FOLLOWING_POSTS, true),
            notifDownload = store.getBoolean(KEY_NOTIF_DOWNLOAD, true),
            notifAppUpdate = store.getBoolean(KEY_NOTIF_APP_UPDATE, true),
            notifPollIntervalMinutes = coerceNotifPollInterval(
                readInt(KEY_NOTIF_POLL_INTERVAL_MINUTES, DEFAULT_NOTIF_POLL_INTERVAL_MINUTES),
            ),
            notifWifiOnly = store.getBoolean(KEY_NOTIF_WIFI_ONLY, false),
            notifQuietHours = store.getBoolean(KEY_NOTIF_QUIET_HOURS, false),
            autoFollowOnBookmark = store.getBoolean(KEY_AUTO_FOLLOW_ON_BOOKMARK, false),
            autoDownloadOnBookmark = store.getBoolean(KEY_AUTO_DOWNLOAD_ON_BOOKMARK, false),
            autoBookmarkOnDownload = store.getBoolean(KEY_AUTO_BOOKMARK_ON_DOWNLOAD, false),
            defaultPrivateFollow = store.getBoolean(KEY_DEFAULT_PRIVATE_FOLLOW, false),
            defaultPrivateBookmark = store.getBoolean(KEY_DEFAULT_PRIVATE_BOOKMARK, false),
            bookmarksWaterfall = store.getBoolean(KEY_BOOKMARKS_WATERFALL, false),
            bookmarksCategoryMask = coerceCategoryMask(readInt(KEY_BOOKMARKS_CATEGORY_MASK, 7)),
            homeRecommendedFilter = coerceCategoryMask(readInt(KEY_HOME_RECOMMENDED_FILTER, 7)),
            homeRankingTab = readInt(KEY_HOME_RANKING_TAB, 0).coerceIn(0, 5),
            homeFollowingFilter = coerceCategoryMask(readInt(KEY_HOME_FOLLOWING_FILTER, 7)),
            homeBookmarksFilter = coerceCategoryMask(readInt(KEY_HOME_BOOKMARKS_FILTER, 7)),
            homeBookmarkPrivate = store.getBoolean(KEY_HOME_BOOKMARK_PRIVATE, false),
            searchSortOrder = store.getString(KEY_SEARCH_SORT_ORDER)
                ?.let { raw -> SearchSortOrder.entries.firstOrNull { it.name == raw } }
                ?: SearchSortOrder.NEWEST,
            searchRatingFilter = store.getString(KEY_SEARCH_RATING_FILTER)
                ?.let { raw -> SearchRatingFilter.entries.firstOrNull { it.name == raw } }
                ?: SearchRatingFilter.ALL,
            searchDateRange = store.getString(KEY_SEARCH_DATE_RANGE)
                ?.let { raw -> SearchDateRange.entries.firstOrNull { it.name == raw } }
                ?: SearchDateRange.ALL,
            searchAiFilter = store.getString(KEY_SEARCH_AI_FILTER)
                ?.let { raw -> SearchAiFilter.entries.firstOrNull { it.name == raw } }
                ?: SearchAiFilter.ALL,
            searchMinBookmarks = readInt(KEY_SEARCH_MIN_BOOKMARKS, 0).coerceAtLeast(0),
            searchHistoryFilter = readInt(KEY_SEARCH_HISTORY_FILTER, 0).coerceIn(0, 3),
            browseHistoryLimit = BrowseHistoryLimit.fromKey(store.getString(KEY_BROWSE_HISTORY_LIMIT)),
            historyFilter = readInt(KEY_HISTORY_MASK, when (readInt(KEY_HISTORY_FILTER, 0)) {
                1 -> 1
                2 -> 2
                3 -> 4 // Legacy page 3 was novels, not illustrations + manga.
                else -> 0
            }) and 63,
            historySortAscending = runCatching {
                store.getBoolean(KEY_HISTORY_SORT_ASCENDING, false)
            }.getOrDefault(false),
            downloadHistoryFilter = readInt(KEY_DOWNLOAD_HISTORY_FILTER, 0).coerceIn(0, 2),
            translationProvider = TranslationProvider.fromKey(store.getString(KEY_TRANSLATION_PROVIDER)),
            translationTargetLanguage = TranslationTargetLanguage.fromKey(store.getString(KEY_TRANSLATION_TARGET_LANG)),
            translationLlmBaseUrl = store.getString(KEY_TRANSLATION_LLM_BASE_URL).orEmpty(),
            translationLlmApiKey = store.getString(KEY_TRANSLATION_LLM_API_KEY).orEmpty(),
            translationLlmModel = store.getString(KEY_TRANSLATION_LLM_MODEL).orEmpty(),
            translationLlmPrompt = store.getString(KEY_TRANSLATION_LLM_PROMPT).orEmpty(),
            translationNovelEngine = store.getString(KEY_TRANSLATION_NOVEL_ENGINE)
                ?.let(TranslationProvider::fromKey)
                ?: TranslationProvider.CUSTOM_LLM,
            translationTitleEngine = store.getString(KEY_TRANSLATION_TITLE_ENGINE)
                ?.let(TranslationProvider::fromKey)
                ?: TranslationProvider.GOOGLE,
            translationCaptionEngine = store.getString(KEY_TRANSLATION_CAPTION_ENGINE)
                ?.let(TranslationProvider::fromKey)
                ?: TranslationProvider.GOOGLE,
            translationTagEngine = splitEngine(KEY_TRANSLATION_TAG_ENGINE, KEY_TRANSLATION_TITLE_ENGINE),
            translationPixpediaEngine = splitEngine(KEY_TRANSLATION_PIXPEDIA_ENGINE, KEY_TRANSLATION_CAPTION_ENGINE),
            translationAuthorEngine = splitEngine(KEY_TRANSLATION_AUTHOR_ENGINE, KEY_TRANSLATION_CAPTION_ENGINE),
            translationSeriesEngine = splitEngine(KEY_TRANSLATION_SERIES_ENGINE, KEY_TRANSLATION_TITLE_ENGINE),
            translationCommentEngine = store.getString(KEY_TRANSLATION_COMMENT_ENGINE)
                ?.let(TranslationProvider::fromKey)
                ?: TranslationProvider.GOOGLE,
            translateNovelTitle = store.getBoolean(KEY_TRANSLATE_NOVEL_TITLE, false),
            translationFallback = TranslationProvider.fromKey(store.getString(KEY_TRANSLATION_FALLBACK) ?: TranslationProvider.OFF.key),
            autoTranslate = store.getBoolean(KEY_AUTO_TRANSLATE, false),
            preferPixivOfficialTranslation = store.getBoolean(KEY_TRANSLATION_PREFER_OFFICIAL, true),
            immersiveViewingMask = readInt(KEY_IMMERSIVE_VIEWING_MASK, -1).let { saved ->
                if (saved >= 0) saved and ImmersiveViewingMask.ALL
                else if (store.getBoolean(KEY_IMMERSIVE_VIEWING, false)) ImmersiveViewingMask.ALL
                else ImmersiveViewingMask.NONE
            },
            viewerToolbarNonImmersive = store.getBoolean(KEY_VIEWER_TOOLBAR_NON_IMMERSIVE, false),
            viewerToolbarPosition = ViewerToolbarPosition.fromKey(store.getString(KEY_VIEWER_TOOLBAR_POSITION)),
            viewerTrayOrder = viewerTray,
            viewerToolbarActions = viewerActions,
            mangaTrayOrder = mangaTray,
            mangaToolbarActions = mangaActions,
            webdavServerUrl = store.getString(KEY_WEBDAV_SERVER_URL).orEmpty(),
            webdavUsername = store.getString(KEY_WEBDAV_USERNAME).orEmpty(),
            webdavPassword = store.getString(KEY_WEBDAV_PASSWORD).orEmpty(),
            webdavRemoteDir = store.getString(KEY_WEBDAV_REMOTE_DIR)?.takeIf { it.isNotBlank() } ?: DEFAULT_WEBDAV_REMOTE_DIR,
            webdavPassphrase = store.getString(KEY_WEBDAV_PASSPHRASE).orEmpty(),
            webdavEncryptAll = store.getBoolean(KEY_WEBDAV_ENCRYPT_ALL, true),
            webdavSyncAccounts = store.getBoolean(KEY_WEBDAV_SYNC_ACCOUNTS, false),
            webdavLastSyncAt = readLong(KEY_WEBDAV_LAST_SYNC_AT),
            webdavLastSyncSummary = store.getString(KEY_WEBDAV_LAST_SYNC_SUMMARY).orEmpty(),
            tagHeaderStyle = TagHeaderStyle.fromKey(store.getString(KEY_TAG_HEADER_STYLE)),
            directAccessEnabled = store.getBoolean(KEY_DIRECT_ACCESS_ENABLED, false),
            directAutoYieldOnVpn = store.getBoolean(KEY_DIRECT_AUTO_YIELD_ON_VPN, true),
            directSniBypass = store.getBoolean(KEY_DIRECT_SNI_BYPASS, true),
            directDohProvider = DirectDohProvider.fromKey(store.getString(KEY_DIRECT_DOH_PROVIDER)),
            directCustomDohUrl = store.getString(KEY_DIRECT_CUSTOM_DOH_URL).orEmpty(),
            directImageMirrorHost = store.getString(KEY_DIRECT_IMAGE_MIRROR_HOST).orEmpty(),
            directCustomHostsRaw = store.getString(KEY_DIRECT_CUSTOM_HOSTS_RAW).orEmpty(),
            hasFanboxSession = !peekFanboxCookie().isNullOrBlank(),
            fanboxMergePixivFollowing = store.getBoolean(KEY_FANBOX_MERGE_PIXIV_FOLLOWING, true),
            fanboxShowRecommended = store.getBoolean(KEY_FANBOX_SHOW_RECOMMENDED, true),
            fanboxHideR18 = store.getBoolean(KEY_FANBOX_HIDE_R18, false),
            fanboxShowPostComments = store.getBoolean(KEY_FANBOX_SHOW_POST_COMMENTS, true),
            fanboxCurrencyConvertEnabled = store.getBoolean(KEY_FANBOX_CURRENCY_CONVERT_ENABLED, false),
            fanboxTargetCurrency = FanboxCurrency.fromCode(store.getString(KEY_FANBOX_TARGET_CURRENCY)),
            fanboxFxDate = store.getString(KEY_FANBOX_FX_DATE).orEmpty(),
            fanboxFxFetchedAtMs = readLong(KEY_FANBOX_FX_FETCHED_AT_MS),
            fanboxFxRatesJson = store.getString(KEY_FANBOX_FX_RATES_JSON).orEmpty(),
            fanboxFxSource = store.getString(KEY_FANBOX_FX_SOURCE).orEmpty(),
            fanboxSearchHistory = loadFanboxSearchHistory(),
            fanboxHistory = store.getString(KEY_FANBOX_HISTORY)?.let(::decodeHistory).orEmpty(),
            reader = ReaderStyle(
                fontSize = store.getString(KEY_READER_FONT)?.toIntOrNull()?.coerceIn(MIN_FONT, MAX_FONT) ?: 17,
                weight = store.getString(KEY_READER_WEIGHT)?.toIntOrNull() ?: 400,
                indent = store.getBoolean(KEY_READER_INDENT, true),
                paperTheme = PaperTheme.fromKey(store.getString(KEY_READER_PAPER)),
                lineSpacing = store.getString(KEY_READER_LINE_SPACING)?.toFloatOrNull()
                    ?.coerceIn(MIN_LINE_SPACING, MAX_LINE_SPACING) ?: 1.9f,
                paged = store.getBoolean(KEY_READER_PAGED, false),
                pageAnimation = ReaderPageAnimation.fromKey(store.getString(KEY_READER_PAGE_ANIMATION)),
                scriptMode = ChineseScriptMode.fromKey(store.getString(KEY_READER_SCRIPT_MODE)),
                fontFamily = ReaderFontFamily.fromKey(store.getString(KEY_READER_FONT_FAMILY)),
                paragraphSpacing = store.getString(KEY_READER_PARAGRAPH_SPACING)?.toIntOrNull()
                    ?.coerceIn(MIN_PARAGRAPH_SPACING, MAX_PARAGRAPH_SPACING) ?: 14,
                horizontalMargin = store.getString(KEY_READER_HORIZONTAL_MARGIN)?.toIntOrNull()
                    ?.coerceIn(MIN_HORIZONTAL_MARGIN, MAX_HORIZONTAL_MARGIN) ?: 24,
                verticalMargin = store.getString(KEY_READER_VERTICAL_MARGIN)?.toIntOrNull()
                    ?.coerceIn(MIN_VERTICAL_MARGIN, MAX_VERTICAL_MARGIN) ?: 16,
                volumeKeyPaging = store.getBoolean(KEY_READER_VOLUME_KEY_PAGING, false),
                showRuby = store.getBoolean(KEY_READER_SHOW_RUBY, true),
            ),
        )
    }

    private fun loadAccounts(): List<StoredAccount> {
        val raw = store.getString(KEY_ACCOUNTS) ?: return emptyList()
        return runCatching { decodeAccountsArray(JSONArray(raw)) }.getOrDefault(emptyList())
    }

    private fun decodeAccountsArray(array: JSONArray): List<StoredAccount> = buildList {
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val uid = o.optString("uid").trim()
            if (uid.isEmpty()) continue
            val cookie = o.optString("cookie")
            val access = o.optString("access")
            val refresh = o.optString("refresh")
            if (cookie.isBlank() && access.isBlank() && refresh.isBlank()) continue
            if (any { it.userId == uid }) continue
            add(
                StoredAccount(
                    userId = uid,
                    cookie = cookie,
                    accessToken = access,
                    refreshToken = refresh,
                    expiresAtMillis = o.optLong("expiresAt", 0L),
                    name = o.optString("name"),
                    account = o.optString("account"),
                    mailAddress = o.optString("mail"),
                    avatarUrl = o.optString("avatar"),
                    backgroundUrl = o.optString("bg"),
                    isPremium = o.optBoolean("premium", false),
                    xRestrict = o.optInt("xr", 0),
                    isMailAuthorized = o.optBoolean("mailAuth", false),
                    metadataSynced = o.optBoolean("metaSynced", false),
                ),
            )
        }
    }

    private fun encodeAccounts(accounts: List<StoredAccount>): String {
        val array = JSONArray()
        accounts.forEach { a ->
            array.put(
                JSONObject().apply {
                    put("uid", a.userId)
                    if (a.cookie.isNotEmpty()) put("cookie", a.cookie)
                    if (a.accessToken.isNotEmpty()) put("access", a.accessToken)
                    if (a.refreshToken.isNotEmpty()) put("refresh", a.refreshToken)
                    if (a.expiresAtMillis != 0L) put("expiresAt", a.expiresAtMillis)
                    if (a.name.isNotEmpty()) put("name", a.name)
                    if (a.account.isNotEmpty()) put("account", a.account)
                    if (a.mailAddress.isNotEmpty()) put("mail", a.mailAddress)
                    if (a.avatarUrl.isNotEmpty()) put("avatar", a.avatarUrl)
                    if (a.backgroundUrl.isNotEmpty()) put("bg", a.backgroundUrl)
                    if (a.isPremium) put("premium", true)
                    if (a.xRestrict != 0) put("xr", a.xRestrict)
                    if (a.isMailAuthorized) put("mailAuth", true)
                    if (a.metadataSynced) put("metaSynced", true)
                },
            )
        }
        return array.toString()
    }

    private fun loadSearchHistory(): List<SearchHistoryEntry> {
        val raw = store.getString(KEY_SEARCH_HISTORY) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                val seen = HashSet<String>()
                for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    val query = o.optString("q").trim()
                    if (query.isEmpty() || !seen.add(query.lowercase())) continue
                    val mode = SearchMode.fromKey(o.optString("m")).key
                    add(
                        SearchHistoryEntry(
                            query = query,
                            mode = mode,
                            at = o.optLong("at"),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeSearchHistory(entries: List<SearchHistoryEntry>): String {
        val array = JSONArray()
        entries.forEach { e ->
            array.put(
                JSONObject().apply {
                    put("q", e.query)
                    if (e.mode != "keyword") put("m", e.mode)
                    if (e.at != 0L) put("at", e.at)
                },
            )
        }
        return array.toString()
    }

    private fun hashAccountId(uid: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest("hikari.history.v1:$uid".toByteArray(Charsets.UTF_8))
        val hex = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            hex.append(HEX_CHARS[v ushr 4])
            hex.append(HEX_CHARS[v and 0x0F])
        }
        return hex.substring(0, 24)
    }

    private fun historyKeyFor(userId: String?): String =
        userId?.trim()?.takeIf { it.isNotEmpty() }?.let { "$KEY_HISTORY_HASHED_PREFIX${hashAccountId(it)}" } ?: KEY_HISTORY_GUEST

    private fun legacyPlainHistoryKeyFor(userId: String): String = "$KEY_HISTORY_PREFIX${userId.trim()}"

    private fun removeHistoryFor(userId: String) {
        val clean = userId.trim()
        if (clean.isEmpty()) return
        store.remove(historyKeyFor(clean))
        store.remove(legacyPlainHistoryKeyFor(clean))
    }

    private fun loadHistoryFor(userId: String?): List<HistoryEntry> {
        val key = historyKeyFor(userId)
        val stored = store.getString(key)
        if (stored != null) return decodeHistory(stored)
        val cleanUid = userId?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanUid != null) {
            val legacyPlainKey = legacyPlainHistoryKeyFor(cleanUid)
            val legacyPlain = store.getString(legacyPlainKey)
            if (legacyPlain != null) {
                store.putString(key, legacyPlain)
                store.remove(legacyPlainKey)
                return decodeHistory(legacyPlain)
            }
        }
        // One-time migration: assign legacy global history to the current account so it never leaks to another.
        val legacy = store.getString(KEY_HISTORY) ?: return emptyList()
        store.putString(key, legacy)
        store.remove(KEY_HISTORY)
        return decodeHistory(legacy)
    }

    private fun decodeHistory(raw: String): List<HistoryEntry> {
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    val pid = o.optString("pid")
                    if (pid.isEmpty()) continue
                    add(
                        HistoryEntry(
                            pid = pid,
                            kind = o.optString("kind", HistoryEntry.KIND_ILLUST),
                            title = o.optString("title"),
                            thumbUrl = o.optString("thumb"),
                            at = normalizeHistoryTimestamp(
                                when {
                                    o.has("at") -> o.optLong("at", 0L)
                                    o.has("visitedAt") -> o.optLong("visitedAt", 0L)
                                    o.has("timestamp") -> o.optLong("timestamp", 0L)
                                    else -> 0L
                                },
                            ),
                            userName = o.optString("user"),
                            illustType = o.optInt("type", 0),
                            xRestrict = o.optInt("xr", 0),
                            aiType = o.optInt("ai", 0),
                            exactTag = o.optBoolean("exactTag"),
                            tags = stringListFromJson(o.optJSONArray("tags")),
                        ),
                    )
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun encodeHistory(entries: List<HistoryEntry>): String {
        val array = JSONArray()
        entries.forEach { e ->
            array.put(
                JSONObject().apply {
                    put("pid", e.pid)
                    put("kind", e.kind)
                    put("title", e.title)
                    put("thumb", e.thumbUrl)
                    put("at", normalizeHistoryTimestamp(e.at))
                    put("user", e.userName)
                    put("type", e.illustType)
                    if (e.xRestrict != 0) put("xr", e.xRestrict)
                    if (e.aiType != 0) put("ai", e.aiType)
                    if (e.exactTag) put("exactTag", true)
                    if (e.tags.isNotEmpty()) put("tags", JSONArray().apply { e.tags.forEach(::put) })
                },
            )
        }
        return array.toString()
    }

    private fun loadStringList(key: String): List<String> {
        val raw = store.getString(key) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val value = array.optString(i).trim()
                    if (value.isNotEmpty() && value !in this) add(value)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun loadDownloadHistory(): List<DownloadHistoryRecord> {
        val raw = store.getString(KEY_DOWNLOAD_HISTORY) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    val workId = o.optString("workId")
                    if (id.isEmpty() || workId.isEmpty()) continue
                    add(
                        DownloadHistoryRecord(
                            id = id,
                            workId = workId,
                            kind = o.optString("kind", HistoryEntry.KIND_ILLUST),
                            illustType = o.optInt("type", 0),
                            title = o.optString("title"),
                            userName = o.optString("user"),
                            userId = o.optString("uid"),
                            thumbUrl = o.optString("thumb"),
                            xRestrict = o.optInt("xr", 0),
                            aiType = o.optInt("ai", 0),
                            completedCount = o.optInt("done", 0),
                            totalCount = o.optInt("total", 0),
                            status = o.optString("status", DownloadHistoryRecord.STATUS_COMPLETED),
                            savedUris = stringListFromJson(o.optJSONArray("uris")),
                            lastPath = o.optString("path"),
                            error = o.optString("error"),
                            createdAt = o.optLong("at"),
                            fileFingerprints = decodeFingerprints(o.optJSONArray("fps")),
                            integrityState = o.optString("chk", DownloadHistoryRecord.INTEGRITY_UNCHECKED),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeDownloadHistory(entries: List<DownloadHistoryRecord>): String {
        val array = JSONArray()
        entries.forEach { e ->
            array.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("workId", e.workId)
                    put("kind", e.kind)
                    put("type", e.illustType)
                    put("title", e.title)
                    put("user", e.userName)
                    if (e.userId.isNotEmpty()) put("uid", e.userId)
                    if (e.thumbUrl.isNotEmpty()) put("thumb", e.thumbUrl)
                    if (e.xRestrict != 0) put("xr", e.xRestrict)
                    if (e.aiType != 0) put("ai", e.aiType)
                    put("done", e.completedCount)
                    put("total", e.totalCount)
                    put("status", e.status)
                    if (e.savedUris.isNotEmpty()) put("uris", JSONArray().apply { e.savedUris.forEach(::put) })
                    if (e.lastPath.isNotEmpty()) put("path", e.lastPath)
                    if (e.error.isNotEmpty()) put("error", e.error)
                    put("at", e.createdAt)
                    if (e.fileFingerprints.isNotEmpty()) put("fps", encodeFingerprints(e.fileFingerprints))
                    if (e.integrityState != DownloadHistoryRecord.INTEGRITY_UNCHECKED) put("chk", e.integrityState)
                },
            )
        }
        return array.toString()
    }

    private fun decodeFingerprints(array: JSONArray?): List<VerifiedFileFingerprint> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val sha = o.optString("h").trim().lowercase()
                val size = o.optLong("s", 0L)
                if (sha.isEmpty() || size <= 0L) continue
                add(
                    VerifiedFileFingerprint(
                        uri = o.optString("u"),
                        sha256 = sha,
                        byteSize = size,
                        mimeType = o.optString("m"),
                        lastModifiedSec = o.optLong("t", 0L),
                    ),
                )
            }
        }
    }

    private fun encodeFingerprints(items: List<VerifiedFileFingerprint>): JSONArray = JSONArray().apply {
        items.forEach { fp ->
            put(
                JSONObject().apply {
                    if (fp.uri.isNotEmpty()) put("u", fp.uri)
                    put("h", fp.sha256.trim().lowercase())
                    put("s", fp.byteSize)
                    if (fp.mimeType.isNotEmpty()) put("m", fp.mimeType)
                    if (fp.lastModifiedSec > 0L) put("t", fp.lastModifiedSec)
                },
            )
        }
    }

    private fun loadTrustedDownloadManifest(): List<TrustedDownloadManifestEntry> {
        val raw = store.getString(KEY_TRUSTED_DOWNLOAD_MANIFEST) ?: return emptyList()
        return try {
            decodeTrustedDownloadManifest(JSONArray(raw))
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun decodeTrustedDownloadManifest(array: JSONArray?): List<TrustedDownloadManifestEntry> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val workId = o.optString("workId").trim()
                val sha = o.optString("h").trim().lowercase()
                val size = o.optLong("s", 0L)
                if (workId.isEmpty() || sha.isEmpty() || size <= 0L) continue
                add(
                    TrustedDownloadManifestEntry(
                        workId = workId,
                        kind = o.optString("kind", HistoryEntry.KIND_ILLUST),
                        illustType = o.optInt("type", 0),
                        title = o.optString("title"),
                        userName = o.optString("user"),
                        userId = o.optString("uid"),
                        xRestrict = o.optInt("xr", 0),
                        aiType = o.optInt("ai", 0),
                        totalCount = o.optInt("total", 1),
                        createdAt = o.optLong("at", 0L),
                        sha256 = sha,
                        byteSize = size,
                        mimeType = o.optString("m"),
                        pageIndex = o.optInt("p", 0),
                    ),
                )
            }
        }
    }

    private fun encodeTrustedDownloadManifest(entries: List<TrustedDownloadManifestEntry>): String = JSONArray().apply {
        entries.forEach { e ->
            put(
                JSONObject().apply {
                    put("workId", e.workId)
                    put("kind", e.kind)
                    if (e.illustType != 0) put("type", e.illustType)
                    if (e.title.isNotEmpty()) put("title", e.title)
                    if (e.userName.isNotEmpty()) put("user", e.userName)
                    if (e.userId.isNotEmpty()) put("uid", e.userId)
                    if (e.xRestrict != 0) put("xr", e.xRestrict)
                    if (e.aiType != 0) put("ai", e.aiType)
                    put("total", e.totalCount)
                    if (e.createdAt > 0L) put("at", e.createdAt)
                    put("h", e.sha256.trim().lowercase())
                    put("s", e.byteSize)
                    if (e.mimeType.isNotEmpty()) put("m", e.mimeType)
                    if (e.pageIndex != 0) put("p", e.pageIndex)
                },
            )
        }
    }.toString()

    private fun stringListFromJson(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val value = array.optString(i)
                if (value.isNotEmpty()) add(value)
            }
        }
    }

    private fun encodeStringList(items: List<String>): String =
        JSONArray().apply { items.forEach { put(it) } }.toString()

    companion object {
        private const val KEY_COOKIE = "session_cookie"
        private const val KEY_ACCOUNTS = "stored_accounts"
        private const val KEY_OAUTH_ACCESS_TOKEN = "oauth_access_token"
        private const val KEY_OAUTH_REFRESH_TOKEN = "oauth_refresh_token"
        private const val KEY_OAUTH_EXPIRES_AT = "oauth_expires_at"
        private const val KEY_PENDING_PKCE_VERIFIER = "pending_pkce_verifier"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_USER_NAME = "session_user_name"
        private const val KEY_REVEAL_R18 = "reveal_r18"
        private const val KEY_R18_POLICY = "r18_policy"
        private const val KEY_R18G_POLICY = "r18g_policy"
        private const val KEY_AI_POLICY = "ai_policy"
        private const val KEY_RECOMMEND_QUALITY = "recommend_quality"
        private const val KEY_HIDE_BOOKMARKED_IN_RECOMMEND = "hide_bookmarked_in_recommend"
        private const val KEY_SHOW_R18_IN_RECOMMEND = "show_r18_in_recommend"
        private const val KEY_HOME_RECOMMEND_SOURCE = "home_recommend_source"
        private const val KEY_WATERFALL_QUALITY = "waterfall_quality"
        private const val KEY_LIST_QUALITY = "list_quality"
        private const val KEY_DETAIL_QUALITY = "detail_quality"
        private const val KEY_VIEWER_QUALITY = "viewer_quality"
        private const val KEY_ILLUST_VIEWER_QUALITY = "illust_viewer_quality"
        private const val KEY_MANGA_VIEWER_QUALITY = "manga_viewer_quality"
        private const val KEY_MANGA_PRELOAD_PAGES = "manga_preload_pages"
        private const val MAX_MANGA_PRELOAD_PAGES = 6
        private const val KEY_SHOW_FANBOX_ENTRY = "show_fanbox_entry"
        private const val KEY_LEGACY_SETTINGS_LAYOUT = "legacy_settings_layout"
        private const val KEY_TOUCH_HAPTICS = "touch_haptics"
        private const val KEY_BOTTOM_BAR_SCROLL_TO_TOP = "bottom_bar_scroll_to_top"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_CONTOUR_GLOW = "contour_glow"
        private const val KEY_SHARED_VIEW_ENABLED = "shared_view_enabled"
        private const val KEY_LEFT_HANDED = "left_handed"
        private const val KEY_WELCOME_ACCEPTED = "welcome_accepted"
        private const val KEY_HISTORY = "history"
        private const val KEY_BROWSE_HISTORY_LIMIT = "browse_history_limit"
        private const val KEY_HISTORY_PREFIX = "history_user_"
        private const val KEY_HISTORY_HASHED_PREFIX = "history_acct_"
        private const val HEX_CHARS = "0123456789abcdef"
        private const val KEY_HISTORY_GUEST = "history_guest"
        const val SYNC_HISTORY_GUEST_BUCKET = "__guest__"
        const val SYNC_HISTORY_HASHED_PREFIX = "h:"
        private val SYNC_HASHED_BUCKET_REGEX = Regex("^[0-9a-f]{24}$")
        private const val KEY_SEARCH_HISTORY = "search_history"
        private const val KEY_FAVORITE_TAGS = "favorite_tags"
        private const val KEY_BLOCKED_TAGS = "blocked_tags"
        private const val KEY_DOWNLOAD_TREE_URI = "download_tree_uri"
        private const val KEY_DOWNLOAD_SCAN_TREE_URI = "download_scan_tree_uri"
        private const val KEY_DOWNLOAD_NAME_FORMAT = "download_name_format"
        private const val KEY_DOWNLOAD_AUTO_FOLDER = "download_auto_folder"
        private const val KEY_DOWNLOAD_FOLDER_RULE = "download_folder_rule"
        private const val KEY_DOWNLOAD_CONCURRENCY = "download_concurrency"
        private const val KEY_DOWNLOAD_HISTORY = "download_history"
        private const val KEY_TRUSTED_DOWNLOAD_MANIFEST = "trusted_download_manifest"
        private const val MAX_TRUSTED_MANIFEST_ENTRIES = 2_000
        private const val KEY_PROCESS_TEXT_ENABLED = "process_text_enabled"
        private const val KEY_EXTERNAL_APP_LINKS_ENABLED = "external_app_links_enabled"
        private const val KEY_WORK_SHARE_FORMAT = "work_share_format"
        private const val KEY_AUTHOR_SHARE_FORMAT = "author_share_format"
        private const val KEY_TAG_SHARE_FORMAT = "tag_share_format"
        private const val KEY_SKIPPED_UPDATE_TAG = "skipped_update_tag"
        private const val KEY_READER_FONT = "reader_font_size"
        private const val KEY_READER_WEIGHT = "reader_font_weight"
        private const val KEY_READER_INDENT = "reader_indent"
        private const val KEY_READER_PAPER = "reader_paper_theme"
        private const val KEY_READER_LINE_SPACING = "reader_line_spacing"
        private const val KEY_READER_PAGED = "reader_paged"
        private const val KEY_READER_PAGE_ANIMATION = "reader_page_animation"
        private const val KEY_READER_SCRIPT_MODE = "reader_script_mode"
        private const val KEY_READER_FONT_FAMILY = "reader_font_family"
        private const val KEY_READER_PARAGRAPH_SPACING = "reader_paragraph_spacing"
        private const val KEY_READER_HORIZONTAL_MARGIN = "reader_horizontal_margin"
        private const val KEY_READER_VERTICAL_MARGIN = "reader_vertical_margin"
        private const val KEY_READER_VOLUME_KEY_PAGING = "reader_volume_key_paging"
        private const val KEY_READER_SHOW_RUBY = "reader_show_ruby"
        private const val KEY_VIEWER_VERTICAL = "viewer_vertical"
        private const val KEY_MANGA_VIEWER_VERTICAL = "manga_viewer_vertical"
        private const val KEY_MANGA_READING_MODE = "manga_reading_mode"
        private const val KEY_MANGA_PAGE_GAP = "manga_page_gap"
        private const val KEY_MANGA_DOUBLE_PAGE = "manga_double_page"
        private const val KEY_MANGA_COVER_SOLO = "manga_cover_solo"
        private const val KEY_MANGA_TAP_TO_TURN = "manga_tap_to_turn"
        private const val KEY_MANGA_VOLUME_KEY_PAGING = "manga_volume_key_paging"
        private const val KEY_MANGA_KEEP_SCREEN_ON = "manga_keep_screen_on"
        private const val KEY_MANGA_SHOW_PAGE_INDICATOR = "manga_show_page_indicator"
        private const val KEY_MANGA_DIM_OVERLAY = "manga_dim_overlay"
        private const val KEY_DEVELOPER_MODE = "developer_mode"
        private const val KEY_SHOW_FOLLOWING_AUTHOR_WORKS = "show_following_author_works"
        private const val KEY_NOTIF_FOLLOWED_YOU = "notif_followed_you"
        private const val KEY_NOTIF_MYPIXIV_APPROVED = "notif_mypixiv_approved"
        private const val KEY_NOTIF_FOLLOWING_WORKS = "notif_following_works"
        private const val KEY_NOTIF_SERIES_UPDATES = "notif_series_updates"
        private const val KEY_NOTIF_PIXIVISION = "notif_pixivision"
        private const val KEY_NOTIF_DOWNLOAD = "notif_download"
        private const val KEY_NOTIF_APP_UPDATE = "notif_app_update"
        private const val KEY_NOTIF_POLL_INTERVAL_MINUTES = "notif_poll_interval_minutes"
        private const val KEY_NOTIF_WIFI_ONLY = "notif_wifi_only"
        private const val KEY_NOTIF_QUIET_HOURS = "notif_quiet_hours"
        private const val KEY_NOTIF_LAST_PIXIVISION_AT = "notif_last_pixivision_at"
        private const val KEY_NOTIF_LAST_LOCAL_SERIES_AT = "notif_last_local_series_at"
        private const val KEY_NOTIF_LAST_FOREGROUND_FOLLOW_AT = "notif_last_foreground_follow_at"
        private const val KEY_AUTO_FOLLOW_ON_BOOKMARK = "auto_follow_on_bookmark"
        private const val KEY_AUTO_DOWNLOAD_ON_BOOKMARK = "auto_download_on_bookmark"
        private const val KEY_AUTO_BOOKMARK_ON_DOWNLOAD = "auto_bookmark_on_download"
        private const val KEY_DEFAULT_PRIVATE_FOLLOW = "default_private_follow"
        private const val KEY_DEFAULT_PRIVATE_BOOKMARK = "default_private_bookmark"
        private const val KEY_BOOKMARKS_WATERFALL = "bookmarks_waterfall"
        private const val KEY_BOOKMARKS_CATEGORY_MASK = "bookmarks_category_mask"
        private const val KEY_HOME_RECOMMENDED_FILTER = "home_recommended_filter"
        private const val KEY_HOME_RANKING_TAB = "home_ranking_tab"
        private const val KEY_HOME_FOLLOWING_FILTER = "home_following_filter"
        private const val KEY_HOME_BOOKMARKS_FILTER = "home_bookmarks_filter"
        private const val KEY_HOME_BOOKMARK_PRIVATE = "home_bookmark_private"
        private const val KEY_SEARCH_SORT_ORDER = "search_sort_order"
        private const val KEY_SEARCH_RATING_FILTER = "search_rating_filter"
        private const val KEY_SEARCH_DATE_RANGE = "search_date_range"
        private const val KEY_SEARCH_AI_FILTER = "search_ai_filter"
        private const val KEY_SEARCH_MIN_BOOKMARKS = "search_min_bookmarks"
        private const val KEY_SEARCH_HISTORY_FILTER = "search_history_filter"
        private const val KEY_HISTORY_MASK = "history_mask"
        private const val KEY_HISTORY_FILTER = "history_filter"
        private const val KEY_HISTORY_SORT_ASCENDING = "history_sort_ascending"
        private const val KEY_DOWNLOAD_HISTORY_FILTER = "download_history_filter"
        private const val KEY_TRANSLATION_PROVIDER = "translation_provider"
        private const val KEY_TRANSLATION_TARGET_LANG = "translation_target_lang"
        private const val KEY_TRANSLATION_LLM_BASE_URL = "translation_llm_base_url"
        private const val KEY_TRANSLATION_LLM_API_KEY = "translation_llm_api_key"
        private const val KEY_TRANSLATION_LLM_MODEL = "translation_llm_model"
        private const val KEY_TRANSLATION_LLM_PROMPT = "translation_llm_prompt"
        private const val KEY_TRANSLATION_NOVEL_ENGINE = "translation_novel_engine"
        private const val KEY_TRANSLATION_TITLE_ENGINE = "translation_title_engine"
        private const val KEY_TRANSLATION_CAPTION_ENGINE = "translation_caption_engine"
        private const val KEY_TRANSLATION_TAG_ENGINE = "translation_tag_engine"
        private const val KEY_TRANSLATION_PIXPEDIA_ENGINE = "translation_pixpedia_engine"
        private const val KEY_TRANSLATION_AUTHOR_ENGINE = "translation_author_engine"
        private const val KEY_TRANSLATION_SERIES_ENGINE = "translation_series_engine"
        private const val KEY_TRANSLATION_COMMENT_ENGINE = "translation_comment_engine"
        private const val KEY_TRANSLATE_NOVEL_TITLE = "translate_novel_title"
        private const val KEY_TRANSLATION_FALLBACK = "translation_fallback"
        private const val KEY_AUTO_TRANSLATE = "auto_translate"
        private const val KEY_TRANSLATION_PREFER_OFFICIAL = "translation_prefer_official"
        private const val KEY_IMMERSIVE_VIEWING = "immersive_viewing"
        private const val KEY_IMMERSIVE_VIEWING_MASK = "immersive_viewing_mask"
        private const val KEY_VIEWER_TOOLBAR_NON_IMMERSIVE = "viewer_toolbar_non_immersive"
        private const val KEY_VIEWER_TOOLBAR_POSITION = "viewer_toolbar_position"
        private const val KEY_VIEWER_TRAY_ORDER = "viewer_tray_order"
        private const val KEY_VIEWER_TOOLBAR_ACTIONS = "viewer_toolbar_actions"
        private const val KEY_MANGA_TRAY_ORDER = "manga_tray_order"
        private const val KEY_MANGA_TOOLBAR_ACTIONS = "manga_toolbar_actions"
        private const val KEY_WEBDAV_SERVER_URL = "webdav_server_url"
        private const val KEY_WEBDAV_USERNAME = "webdav_username"
        private const val KEY_WEBDAV_PASSWORD = "webdav_password"
        private const val KEY_WEBDAV_REMOTE_DIR = "webdav_remote_dir"
        private const val KEY_WEBDAV_PASSPHRASE = "webdav_passphrase"
        private const val KEY_WEBDAV_ENCRYPT_ALL = "webdav_encrypt_all"
        private const val KEY_WEBDAV_SYNC_ACCOUNTS = "webdav_sync_accounts"
        private const val KEY_WEBDAV_LAST_SYNC_AT = "webdav_last_sync_at"
        private const val KEY_WEBDAV_LAST_SYNC_SUMMARY = "webdav_last_sync_summary"
        private const val KEY_TAG_HEADER_STYLE = "tag_header_style"
        private const val KEY_DIRECT_ACCESS_ENABLED = "direct_access_enabled"
        private const val KEY_DIRECT_AUTO_YIELD_ON_VPN = "direct_auto_yield_on_vpn"
        private const val KEY_DIRECT_SNI_BYPASS = "direct_sni_bypass"
        private const val KEY_DIRECT_DOH_PROVIDER = "direct_doh_provider"
        private const val KEY_DIRECT_CUSTOM_DOH_URL = "direct_custom_doh_url"
        private const val KEY_DIRECT_IMAGE_MIRROR_HOST = "direct_image_mirror_host"
        private const val KEY_DIRECT_CUSTOM_HOSTS_RAW = "direct_custom_hosts_raw"
        const val DEFAULT_WEBDAV_REMOTE_DIR = "huiguang"
        const val KEY_NOTIF_SEEN_FOLLOWERS = "notif_seen_followers"
        const val KEY_NOTIF_SEEN_MYPIXIV = "notif_seen_mypixiv"
        const val KEY_NOTIF_SEEN_FOLLOW_WORKS = "notif_seen_follow_works"
        const val KEY_NOTIF_SEEN_SERIES_EPISODES = "notif_seen_series_episodes"
        const val KEY_NOTIF_SEEN_PIXIVISION = "notif_seen_pixivision"
        const val KEY_NOTIF_SEEN_FANBOX_POSTS = "notif_seen_fanbox_posts"
        private const val KEY_NOTIF_FANBOX_FOLLOWING_POSTS = "notif_fanbox_following_posts"
        const val KEY_FANBOX_SESSION_COOKIE = "fanbox_session_cookie"
        private const val KEY_FANBOX_MERGE_PIXIV_FOLLOWING = "fanbox_merge_pixiv_following"
        private const val KEY_FANBOX_SHOW_RECOMMENDED = "fanbox_show_recommended"
        private const val KEY_FANBOX_HIDE_R18 = "fanbox_hide_r18"
        private const val KEY_FANBOX_SHOW_POST_COMMENTS = "fanbox_show_post_comments"
        private const val KEY_FANBOX_CURRENCY_CONVERT_ENABLED = "fanbox_currency_convert_enabled"
        private const val KEY_FANBOX_TARGET_CURRENCY = "fanbox_target_currency"
        private const val KEY_FANBOX_FX_DATE = "fanbox_fx_date"
        private const val KEY_FANBOX_FX_FETCHED_AT_MS = "fanbox_fx_fetched_at_ms"
        private const val KEY_FANBOX_FX_RATES_JSON = "fanbox_fx_rates_json"
        private const val KEY_FANBOX_FX_SOURCE = "fanbox_fx_source"
        private const val KEY_FANBOX_SEARCH_HISTORY = "fanbox_search_history"
        private const val KEY_FANBOX_HISTORY = "fanbox_history"
        private const val MAX_FANBOX_SEARCH_HISTORY = 20
        private const val MAX_HISTORY = 60
        private const val MAX_SEARCH_HISTORY = 40
        private const val MAX_DOWNLOAD_HISTORY = 200
        const val MIN_DOWNLOAD_CONCURRENCY = 1
        const val MAX_DOWNLOAD_CONCURRENCY = 5
        const val DEFAULT_DOWNLOAD_CONCURRENCY = 3
        val NOTIF_POLL_INTERVAL_OPTIONS = listOf(30, 60, 120, 240)
        const val DEFAULT_NOTIF_POLL_INTERVAL_MINUTES = 120
        private const val MIN_FONT = 13
        private const val MAX_FONT = 23
        private const val MIN_LINE_SPACING = 1.5f
        private const val MAX_LINE_SPACING = 2.4f
        private const val MIN_PARAGRAPH_SPACING = 6
        private const val MAX_PARAGRAPH_SPACING = 28
        private const val MIN_HORIZONTAL_MARGIN = 10
        private const val MAX_HORIZONTAL_MARGIN = 40
        private const val MIN_VERTICAL_MARGIN = 4
        private const val MAX_VERTICAL_MARGIN = 40

        /** Match Traditional Chinese, Japanese, and Arabic system locales automatically. */
        fun systemDefaultLanguage(locale: Locale = Locale.getDefault()): AppLanguage {
            if (locale.language == "ja") return AppLanguage.JAPANESE
            if (locale.language == "ar") return AppLanguage.ARABIC
            val isTraditional = locale.language == "zh" &&
                (locale.country == "HK" || locale.country == "TW" || locale.country == "MO")
            return if (isTraditional) AppLanguage.TRADITIONAL_CHINESE_HK else AppLanguage.SIMPLIFIED_CHINESE
        }
    }
}
