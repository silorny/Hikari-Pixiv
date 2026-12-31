/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.huiguang.pixiv.ui.search

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.icons.CouiIcons
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiTheme
import java.text.NumberFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.SearchHistoryEntry
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.data.model.SearchMode
import moe.huiguang.pixiv.data.model.TagMetadata
import moe.huiguang.pixiv.data.model.TagSuggestion
import moe.huiguang.pixiv.data.model.TrendingTagItem
import moe.huiguang.pixiv.data.model.UserSearchItem
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.PixivException
import moe.huiguang.pixiv.data.search.MultiTagQuery
import moe.huiguang.pixiv.data.search.SearchIntent
import moe.huiguang.pixiv.data.search.SearchIntentParser
import moe.huiguang.pixiv.data.search.SearchTagToken
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.data.store.SettingsState
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.components.ArcLoadingSpinner
import moe.huiguang.pixiv.design.components.FloatingArcLoadingSpinner
import moe.huiguang.pixiv.design.components.GlowSurface
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.UserCard
import moe.huiguang.pixiv.design.components.WorkRow
import moe.huiguang.pixiv.design.components.listMaxDecodeSizePx
import moe.huiguang.pixiv.design.components.resolveListThumbUrl
import moe.huiguang.pixiv.design.components.resolveWorkRowThumbUrl
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.shape.CachedCouiShape
import moe.huiguang.pixiv.ui.common.rememberTopBarMenuBounds

private const val AUTOCOMPLETE_DEBOUNCE_MS = 300L
private const val TAG_COUNT_GRACE_MS = 120L
private const val DIRECT_PREVIEW_DEBOUNCE_MS = 650L
private const val AUTOCOMPLETE_RATE_LIMIT_COOLDOWN_MS = 60_000L
private const val MAX_KEYWORD_ENTITY_SUGGESTIONS = 3
private const val MAX_REMOTE_TAG_COVERS = 4
private const val MAX_DIRECT_PREVIEW_CACHE = 32
private val MultiTagHeaderShape = CachedCouiShape(24.dp, 3f)
private val SuggestionCoverShape = CachedCouiShape(12.dp, 3f)

internal enum class DirectPreviewStatus {
    IDLE,
    LOADING,
    FOUND,
    NOT_FOUND,
}

internal data class DirectPreviewInfo(
    val status: DirectPreviewStatus = DirectPreviewStatus.IDLE,
    val title: String = "",
    val subtitle: String = "",
    val coverUrl: String = "",
    val isAvatar: Boolean = false,
    val blurCover: Boolean = false,
    val hiddenByFilter: Boolean = false,
    val resolvedCategory: SearchCategory? = null,
    val fullCoverUrl: String = "",
)

private data class DirectProbeRaw(
    val work: SearchItem? = null,
    val author: UserSearchItem? = null,
)

internal enum class SearchSuggestionKind {
    DIRECT,
    HISTORY,
    FAVORITE,
    TRENDING,
    REMOTE,
}

internal data class SearchSuggestion(
    val text: String,
    val secondaryText: String = "",
    val kind: SearchSuggestionKind,
    val historyMode: SearchMode? = null,
    val directIntent: SearchIntent? = null,
    val coverUrl: String = "",
    val totalWorks: Int = 0,
    val directPreview: DirectPreviewInfo? = null,
)

internal fun buildDirectWorkPreview(
    item: SearchItem?,
    contentFilter: ContentFilter,
): DirectPreviewInfo {
    if (item == null) return DirectPreviewInfo(status = DirectPreviewStatus.NOT_FOUND)
    if (contentFilter.shouldHide(item.xRestrict, item.aiType, item.tags)) {
        return DirectPreviewInfo(
            status = DirectPreviewStatus.FOUND,
            hiddenByFilter = true,
            resolvedCategory = item.category,
        )
    }
    val detailMeta = when {
        item.category == SearchCategory.NOVEL && item.textCount > 0 ->
            "${NumberFormat.getIntegerInstance().format(item.textCount)}字"
        item.category != SearchCategory.NOVEL && item.pageCount > 1 ->
            "P·${item.pageCount}"
        else -> ""
    }
    val subtitle = listOf(item.userName.trim(), detailMeta)
        .filter { it.isNotEmpty() }
        .joinToString(" · ")
    return DirectPreviewInfo(
        status = DirectPreviewStatus.FOUND,
        title = item.title.trim(),
        subtitle = subtitle,
        coverUrl = item.thumbUrl,
        fullCoverUrl = if (item.category == SearchCategory.NOVEL) item.fullUrl else "",
        blurCover = contentFilter.shouldBlur(item.xRestrict, item.aiType),
        resolvedCategory = item.category,
    )
}

internal fun buildDirectAuthorPreview(user: UserSearchItem?): DirectPreviewInfo {
    if (user == null) return DirectPreviewInfo(status = DirectPreviewStatus.NOT_FOUND)
    val summary = user.comment.replace(Regex("\\s+"), " ").trim()
    return DirectPreviewInfo(
        status = DirectPreviewStatus.FOUND,
        title = user.userName.trim(),
        subtitle = summary,
        coverUrl = user.avatarUrl,
        isAvatar = true,
    )
}

internal fun applyDirectPreviews(
    suggestions: List<SearchSuggestion>,
    previews: Map<Pair<SearchIntent.Kind, String>, DirectPreviewInfo>,
): List<SearchSuggestion> {
    if (previews.isEmpty()) return suggestions
    return suggestions.map { suggestion ->
        val direct = suggestion.directIntent as? SearchIntent.Direct ?: return@map suggestion
        val preview = previews[direct.kind to direct.id] ?: return@map suggestion
        suggestion.copy(directPreview = preview)
    }
}

@Stable
internal class SearchAutocompleteState(
    val suggestions: List<SearchSuggestion>,
    val showingRelatedTags: Boolean,
    val remoteLoading: Boolean,
    val resolvingCoverTags: Set<String>,
    val authorSuggestions: List<UserSearchItem>,
    val authorsRequireLogin: Boolean,
    val workSuggestions: List<SearchItem>,
    val keywordEntityLoading: Boolean,
    val tokens: List<SearchTagToken>,
)

/**
 * Builds instant local candidates from direct PID/URL intents, search history,
 * favorited tags, and loaded trending tags, attaching cached trending covers and
 * excluding already-committed [committedTokens] and blocked tags.
 */
internal fun buildLocalSuggestions(
    draftInput: String,
    committedTokens: List<SearchTagToken>,
    history: List<SearchHistoryEntry>,
    favoriteTags: List<String>,
    trendingTags: List<TrendingTagItem>,
    contentFilter: ContentFilter,
    includeTagSuggestions: Boolean = true,
    maxCount: Int = 8,
): List<SearchSuggestion> {
    val trimmed = draftInput.trim()
    if (trimmed.isEmpty()) return emptyList()

    if (committedTokens.isEmpty()) {
        val parsed = SearchIntentParser.parse(trimmed)
        if (parsed != null && parsed !is SearchIntent.Text) {
            val isBareDigits = trimmed.all { it in '0'..'9' } && trimmed.length in 1..12
            if (isBareDigits && parsed is SearchIntent.Direct && parsed.kind == SearchIntent.Kind.AUTO) {
                return listOf(
                    SearchSuggestion(
                        text = trimmed,
                        kind = SearchSuggestionKind.DIRECT,
                        directIntent = SearchIntent.Direct(SearchIntent.Kind.ILLUST, parsed.id),
                    ),
                    SearchSuggestion(
                        text = trimmed,
                        kind = SearchSuggestionKind.DIRECT,
                        directIntent = SearchIntent.Direct(SearchIntent.Kind.AUTHOR, parsed.id),
                    ),
                    SearchSuggestion(
                        text = trimmed,
                        kind = SearchSuggestionKind.DIRECT,
                        directIntent = SearchIntent.Direct(SearchIntent.Kind.NOVEL, parsed.id),
                    ),
                )
            }
            return listOf(
                SearchSuggestion(
                    text = trimmed,
                    kind = SearchSuggestionKind.DIRECT,
                    directIntent = parsed,
                ),
            )
        }
    }

    if (!includeTagSuggestions) return emptyList()

    val target = MultiTagQuery.extractAutocompleteTarget(trimmed) ?: return emptyList()
    val query = target.token
    val queryLower = query.lowercase()
    val hasCommitted = committedTokens.isNotEmpty()
    val committedLower = committedTokens.mapTo(HashSet()) { it.tag.lowercase() }
    val trendingCovers = trendingTags
        .filter { it.thumbUrl.isNotBlank() && !contentFilter.shouldBlur(it.xRestrict, it.aiType) }
        .associate { it.tag.lowercase() to it.thumbUrl }

    val ranked = ArrayList<Pair<Int, SearchSuggestion>>()
    val seen = HashSet<String>()

    fun consider(
        candidate: String,
        secondary: String,
        kind: SearchSuggestionKind,
        historyMode: SearchMode? = null,
        coverUrl: String = "",
        extraTagForBlockCheck: String = "",
    ) {
        val clean = candidate.trim()
        if (clean.isEmpty()) return
        val lower = clean.lowercase()
        if (lower in committedLower) return
        val checkTags = if (extraTagForBlockCheck.isNotEmpty()) {
            listOf(clean, extraTagForBlockCheck)
        } else {
            listOf(clean)
        }
        if (contentFilter.hasBlockedTag(checkTags)) return
        val matchesMain = lower.contains(queryLower)
        val matchesSecondary = secondary.isNotEmpty() && secondary.lowercase().contains(queryLower)
        if (!matchesMain && !matchesSecondary) return
        if (!seen.add(lower)) return

        val score = when {
            lower == queryLower -> 0
            lower.startsWith(queryLower) -> 1
            secondary.lowercase().startsWith(queryLower) -> 2
            else -> 3
        }
        ranked += score to SearchSuggestion(
            text = clean,
            secondaryText = secondary,
            kind = kind,
            historyMode = historyMode,
            coverUrl = coverUrl.ifEmpty { trendingCovers[lower].orEmpty() },
        )
    }

    favoriteTags.forEach { tag ->
        consider(
            candidate = tag,
            secondary = "",
            kind = SearchSuggestionKind.FAVORITE,
        )
    }

    trendingTags.forEach { item ->
        val translated = item.translatedName.trim()
            .takeUnless { it.equals(item.tag, ignoreCase = true) }
            .orEmpty()
        val safeThumb = if (contentFilter.shouldBlur(item.xRestrict, item.aiType)) "" else item.thumbUrl
        consider(
            candidate = item.tag,
            secondary = translated,
            kind = SearchSuggestionKind.TRENDING,
            coverUrl = safeThumb,
            extraTagForBlockCheck = translated,
        )
    }

    history.forEach { entry ->
        if (!hasCommitted || !MultiTagQuery.isCompoundTagQuery(entry.query)) {
            val mode = SearchMode.fromKey(entry.mode)
            consider(
                candidate = entry.query,
                secondary = "",
                kind = SearchSuggestionKind.HISTORY,
                historyMode = mode,
            )
        }
    }

    // Place history tags after favorite & trending tags while keeping prefix ranking inside each tier.
    return ranked
        .sortedWith(
            compareBy<Pair<Int, SearchSuggestion>>(
                { it.second.kind == SearchSuggestionKind.HISTORY },
                { it.first },
            ),
        )
        .take(maxCount)
        .map { it.second }
}

/**
 * Merges instant local candidates with debounced remote Pixiv tag autocomplete
 * results and any resolved tag metadata (official cover / first work cover & work counts),
 * deferring search history entries behind non-history tag suggestions.
 */
internal fun mergeSuggestions(
    local: List<SearchSuggestion>,
    remote: List<TagSuggestion>,
    committedTokens: List<SearchTagToken>,
    contentFilter: ContentFilter,
    resolvedMetadata: Map<String, TagMetadata> = emptyMap(),
    includeTagSuggestions: Boolean = true,
    maxTotal: Int = 14,
    earlyCovers: Map<String, String> = emptyMap(),
): List<SearchSuggestion> {
    if (local.firstOrNull()?.kind == SearchSuggestionKind.DIRECT) {
        return local
    }
    if (!includeTagSuggestions) {
        return emptyList()
    }
    val committedLower = committedTokens.mapTo(HashSet()) { it.tag.lowercase() }
    val remoteTranslations = HashMap<String, String>(remote.size)
    remote.forEach { item ->
        val clean = item.tag.trim()
        val trans = item.translatedName.trim()
        if (clean.isNotEmpty() && trans.isNotEmpty()) {
            remoteTranslations[clean.lowercase()] = trans
        }
    }

    val out = ArrayList<SearchSuggestion>(maxTotal.coerceAtLeast(1))
    val seen = HashSet<String>()
    val deferredHistory = ArrayList<SearchSuggestion>()

    fun enrichSuggestion(item: SearchSuggestion, lower: String): SearchSuggestion {
        val meta = resolvedMetadata[lower]
        val enrichedSecondary = item.secondaryText.ifEmpty {
            meta?.englishName?.trim().orEmpty().ifEmpty { remoteTranslations[lower].orEmpty() }
        }
        val officialOrFallback = meta?.officialCoverUrl?.trim().orEmpty()
        val enrichedCover = officialOrFallback.ifEmpty { earlyCovers[lower] ?: item.coverUrl }
        val enrichedTotal = meta?.totalWorks ?: item.totalWorks
        return if (enrichedSecondary != item.secondaryText ||
            enrichedCover != item.coverUrl ||
            enrichedTotal != item.totalWorks
        ) {
            item.copy(
                secondaryText = enrichedSecondary,
                coverUrl = enrichedCover,
                totalWorks = enrichedTotal,
            )
        } else {
            item
        }
    }

    for (item in local) {
        if (item.kind == SearchSuggestionKind.HISTORY) {
            deferredHistory += item
            continue
        }
        if (out.size >= maxTotal) break
        val lower = item.text.lowercase()
        if (!seen.add(lower)) continue
        out += enrichSuggestion(item, lower)
    }
    for (item in remote) {
        if (out.size >= maxTotal) break
        val clean = item.tag.trim()
        if (clean.isEmpty()) continue
        val lower = clean.lowercase()
        if (lower in committedLower || !seen.add(lower)) continue
        val trans = item.translatedName.trim()
        val checkTags = if (trans.isNotEmpty()) listOf(clean, trans) else listOf(clean)
        if (contentFilter.hasBlockedTag(checkTags)) continue
        val meta = resolvedMetadata[lower]
        out += SearchSuggestion(
            text = clean,
            secondaryText = trans,
            kind = SearchSuggestionKind.REMOTE,
            coverUrl = meta?.officialCoverUrl?.trim().orEmpty().ifEmpty { earlyCovers[lower].orEmpty() },
            totalWorks = meta?.totalWorks ?: 0,
        )
    }
    for (item in deferredHistory) {
        if (out.size >= maxTotal) break
        val lower = item.text.lowercase()
        if (!seen.add(lower)) continue
        out += enrichSuggestion(item, lower)
    }
    return out
}

/**
 * Extracts up to [limit] matching authors from fetched keyword [works] when the
 * dedicated user-search endpoint requires sign-in.
 */
internal fun extractMatchedAuthorsFromWorks(
    query: String,
    works: List<SearchItem>,
    limit: Int = MAX_KEYWORD_ENTITY_SUGGESTIONS,
): List<UserSearchItem> {
    val q = query.trim()
    if (q.isEmpty() || works.isEmpty()) return emptyList()
    return works
        .filter { it.userId.isNotBlank() && it.userName.contains(q, ignoreCase = true) }
        .groupBy { it.userId }
        .values
        .sortedByDescending { group -> group.first().userName.equals(q, ignoreCase = true) }
        .take(limit)
        .map { group ->
            val first = group.first()
            UserSearchItem(
                userId = first.userId,
                userName = first.userName,
                avatarUrl = group.firstNotNullOfOrNull { it.userAvatarUrl.ifBlank { null } }.orEmpty(),
                recentWorks = group.take(3),
            )
        }
}

/**
 * Shared debounced (300ms) autocomplete controller supporting:
 * - Tag autocomplete + lazy cached cover preview resolution;
 * - Keyword-mode top-3 Author + top-3 Work live suggestions;
 * - Silent 60s cooldown fallback on HTTP 429.
 */
@Composable
internal fun rememberSearchAutocompleteController(
    draftInput: String,
    committedTokens: List<SearchTagToken>,
    mode: SearchMode,
    enabled: Boolean,
    api: PixivApi,
    settingsState: SettingsState,
    trendingTags: List<TrendingTagItem> = emptyList(),
    relatedWorks: List<SearchItem> = emptyList(),
): SearchAutocompleteState = key(
    api, settingsState.session?.userId, settingsState.session?.isOAuth, settingsState.session?.hasCookie,
) {
    val includeTagSuggestions = mode.tagScope || committedTokens.isNotEmpty()
    val target = remember(draftInput, committedTokens) {
        if (committedTokens.isEmpty() && SearchIntentParser.parse(draftInput) !is SearchIntent.Text) {
            null
        } else {
            MultiTagQuery.extractAutocompleteTarget(draftInput.trim())
        }
    }
    val showingRelatedTags = enabled && committedTokens.isNotEmpty() && draftInput.isBlank()
    val relatedSuggestions = rememberRelatedTagSuggestions(
        enabled = showingRelatedTags,
        tokens = committedTokens,
        settings = settingsState,
        works = relatedWorks,
        trending = trendingTags,
    )
    val typedSuggestions = remember(
        draftInput,
        committedTokens,
        settingsState.searchHistory,
        settingsState.favoriteTags,
        trendingTags,
        settingsState.contentFilter,
        includeTagSuggestions,
    ) {
        buildLocalSuggestions(
            draftInput = draftInput,
            committedTokens = committedTokens,
            history = settingsState.searchHistory,
            favoriteTags = settingsState.favoriteTags,
            trendingTags = trendingTags,
            contentFilter = settingsState.contentFilter,
            includeTagSuggestions = includeTagSuggestions,
        )
    }
    val local = if (showingRelatedTags) relatedSuggestions else typedSuggestions

    var remoteTagState by remember { mutableStateOf<Pair<String, List<TagSuggestion>>>("" to emptyList()) }
    var remoteLoading by remember { mutableStateOf(false) }

    var authorState by remember { mutableStateOf<Pair<String, Pair<List<UserSearchItem>, Boolean>>>("" to (emptyList<UserSearchItem>() to false)) }
    var workState by remember { mutableStateOf<Pair<String, List<SearchItem>>>("" to emptyList()) }
    var keywordEntityLoading by remember { mutableStateOf(false) }

    var rateLimitedUntilMs by remember { mutableLongStateOf(0L) }
    val resolvedMetadata = remember { mutableStateMapOf<String, TagMetadata>() }
    // Keep a usable cover if the counts are rate-limited, only for the current input.
    val earlyCovers = remember(enabled, draftInput, committedTokens, mode) { mutableStateMapOf<String, String>() }
    val resolvingCoverState = remember { mutableStateMapOf<String, Boolean>() }
    val directPreviewCache = remember { LinkedHashMap<String, DirectProbeRaw>() }
    val directPreviewMap = remember { mutableStateMapOf<Pair<SearchIntent.Kind, String>, DirectPreviewInfo>() }

    val tokenKey = if (enabled && includeTagSuggestions) target?.token.orEmpty() else ""
    val directProbeTarget: Pair<SearchIntent.Kind, String>? = if (enabled && committedTokens.isEmpty()) {
        val parsed = SearchIntentParser.parse(draftInput.trim())
        if (parsed is SearchIntent.Direct && (
                parsed.kind == SearchIntent.Kind.AUTO ||
                    parsed.kind == SearchIntent.Kind.ILLUST ||
                    parsed.kind == SearchIntent.Kind.AUTHOR ||
                    parsed.kind == SearchIntent.Kind.NOVEL
                )
        ) {
            parsed.kind to parsed.id
        } else {
            null
        }
    } else {
        null
    }
    val keywordEntityKey = if (enabled && mode == SearchMode.KEYWORD && committedTokens.isEmpty()) {
        val trimmed = draftInput.trim()
        val parsed = SearchIntentParser.parse(trimmed)
        if (trimmed.isNotEmpty() && parsed is SearchIntent.Text) trimmed else ""
    } else {
        ""
    }

    // Debounced preview lookup for numeric IDs and explicit work/author/novel links.
    LaunchedEffect(directProbeTarget, settingsState.session?.userId, settingsState.contentFilter) {
        val targetPair = directProbeTarget
        if (targetPair == null) {
            directPreviewMap.clear()
            return@LaunchedEffect
        }
        val (targetKind, targetId) = targetPair
        val accountKey = settingsState.session?.userId ?: "guest"
        val filter = settingsState.contentFilter
        val kindsToProbe = if (targetKind == SearchIntent.Kind.AUTO) {
            listOf(SearchIntent.Kind.ILLUST, SearchIntent.Kind.AUTHOR, SearchIntent.Kind.NOVEL)
        } else {
            listOf(targetKind)
        }
        // Drop stale entries from any previously typed ID.
        directPreviewMap.keys.filter { it.second != targetId || it.first !in kindsToProbe }
            .forEach { directPreviewMap.remove(it) }

        fun previewOf(kind: SearchIntent.Kind, raw: DirectProbeRaw): DirectPreviewInfo =
            if (kind == SearchIntent.Kind.AUTHOR) {
                buildDirectAuthorPreview(raw.author)
            } else {
                buildDirectWorkPreview(raw.work, filter)
            }

        val uncachedKinds = ArrayList<SearchIntent.Kind>(kindsToProbe.size)
        for (kind in kindsToProbe) {
            val cacheKey = "$accountKey:${kind.name}:$targetId"
            val cached = directPreviewCache[cacheKey]
            if (cached != null) {
                directPreviewMap[kind to targetId] = previewOf(kind, cached)
            } else {
                uncachedKinds += kind
                directPreviewMap.putIfAbsent(kind to targetId, DirectPreviewInfo(status = DirectPreviewStatus.IDLE))
            }
        }
        if (uncachedKinds.isEmpty()) return@LaunchedEffect

        // Wait before hitting network so rapid typing never triggers redundant requests.
        delay(DIRECT_PREVIEW_DEBOUNCE_MS)
        if (System.currentTimeMillis() < rateLimitedUntilMs) return@LaunchedEffect

        uncachedKinds.forEach { kind ->
            directPreviewMap[kind to targetId] = DirectPreviewInfo(status = DirectPreviewStatus.LOADING)
        }
        val gate = Semaphore(2)
        try {
            coroutineScope {
                uncachedKinds.map { kind ->
                    async {
                        gate.withPermit {
                            if (System.currentTimeMillis() < rateLimitedUntilMs) {
                                directPreviewMap[kind to targetId] = DirectPreviewInfo(status = DirectPreviewStatus.IDLE)
                                return@withPermit
                            }
                            try {
                                val raw = when (kind) {
                                    SearchIntent.Kind.AUTHOR -> {
                                        val user = api.user(targetId)?.let { u ->
                                            UserSearchItem(
                                                userId = u.id,
                                                userName = u.name,
                                                avatarUrl = u.avatarUrl,
                                                comment = u.comment,
                                            )
                                        }
                                        DirectProbeRaw(author = user)
                                    }
                                    SearchIntent.Kind.NOVEL -> DirectProbeRaw(work = api.novelPreview(targetId))
                                    else -> DirectProbeRaw(work = api.illustPreview(targetId))
                                }
                                val cacheKey = "$accountKey:${kind.name}:$targetId"
                                directPreviewCache[cacheKey] = raw
                                while (directPreviewCache.size > MAX_DIRECT_PREVIEW_CACHE) {
                                    val eldestKey = directPreviewCache.entries.firstOrNull()?.key ?: break
                                    directPreviewCache.remove(eldestKey)
                                }
                                directPreviewMap[kind to targetId] = previewOf(kind, raw)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: PixivException) {
                                if (e.code == 429) {
                                    rateLimitedUntilMs = System.currentTimeMillis() + AUTOCOMPLETE_RATE_LIMIT_COOLDOWN_MS
                                }
                                directPreviewMap[kind to targetId] = DirectPreviewInfo(status = DirectPreviewStatus.IDLE)
                            } catch (_: Exception) {
                                directPreviewMap[kind to targetId] = DirectPreviewInfo(status = DirectPreviewStatus.IDLE)
                            }
                        }
                    }
                }.forEach { it.await() }
            }
        } catch (e: CancellationException) {
            uncachedKinds.forEach { kind ->
                if (directPreviewMap[kind to targetId]?.status == DirectPreviewStatus.LOADING) {
                    directPreviewMap[kind to targetId] = DirectPreviewInfo(status = DirectPreviewStatus.IDLE)
                }
            }
            throw e
        }
    }

    // One debounce for both typed tags and their covers, including local-only related tags.
    var countDeadlineMs by remember(enabled, draftInput, committedTokens, mode) { mutableLongStateOf(0L) }
    LaunchedEffect(enabled, draftInput, committedTokens, mode) {
        remoteLoading = false
        if (!enabled || !includeTagSuggestions || (tokenKey.isEmpty() && !showingRelatedTags)) return@LaunchedEffect
        delay(AUTOCOMPLETE_DEBOUNCE_MS)
        if (System.currentTimeMillis() < rateLimitedUntilMs) return@LaunchedEffect
        // A single grace period overlaps the text lookup and all queued candidates.
        val deadline = android.os.SystemClock.elapsedRealtime() + TAG_COUNT_GRACE_MS
        if (tokenKey.isEmpty()) {
            countDeadlineMs = deadline
            return@LaunchedEffect
        }
        remoteLoading = true
        try {
            val fetched = api.searchTagAutocomplete(word = tokenKey, limit = 10)
            remoteTagState = tokenKey.lowercase() to fetched
        } catch (e: CancellationException) {
            throw e
        } catch (e: PixivException) {
            if (e.code == 429) {
                rateLimitedUntilMs = System.currentTimeMillis() + AUTOCOMPLETE_RATE_LIMIT_COOLDOWN_MS
            }
        } catch (_: Exception) {
            // Keep local suggestions visible without disrupting active typing.
        } finally {
            remoteLoading = false
            // Wait for the merged list so transient history matches don't start three requests each.
            countDeadlineMs = deadline
        }
    }

    // Keyword-mode top-3 Author + top-3 Work live lookup.
    LaunchedEffect(keywordEntityKey, settingsState.session?.userId) {
        if (keywordEntityKey.isEmpty()) {
            keywordEntityLoading = false
            return@LaunchedEffect
        }
        val now = System.currentTimeMillis()
        if (now < rateLimitedUntilMs) {
            keywordEntityLoading = false
            return@LaunchedEffect
        }
        delay(AUTOCOMPLETE_DEBOUNCE_MS)
        keywordEntityLoading = true
        try {
            coroutineScope {
                val usersJob = async { runCatching { api.searchUsers(keywordEntityKey, page = 1) } }
                val worksJob = async {
                    runCatching {
                        api.searchArtworksPage(
                            word = keywordEntityKey,
                            mode = SearchMode.KEYWORD,
                            page = 1,
                            limit = MAX_KEYWORD_ENTITY_SUGGESTIONS,
                        )
                    }
                }
                val usersRes = usersJob.await()
                val worksRes = worksJob.await()

                val usersErr = usersRes.exceptionOrNull()
                val worksErr = worksRes.exceptionOrNull()
                if (usersErr is CancellationException) throw usersErr
                if (worksErr is CancellationException) throw worksErr
                if ((usersErr as? PixivException)?.code == 429 || (worksErr as? PixivException)?.code == 429) {
                    rateLimitedUntilMs = System.currentTimeMillis() + AUTOCOMPLETE_RATE_LIMIT_COOLDOWN_MS
                }

                val keyLower = keywordEntityKey.lowercase()
                val rawWorks = worksRes.getOrNull()?.items.orEmpty()
                    .filterNot { settingsState.contentFilter.shouldHide(it.xRestrict, it.aiType, it.tags) }
                    .take(MAX_KEYWORD_ENTITY_SUGGESTIONS)
                workState = keyLower to rawWorks

                val userResult = usersRes.getOrNull()
                val rawUsers = userResult?.users.orEmpty()
                    .take(MAX_KEYWORD_ENTITY_SUGGESTIONS)
                val fallbackUsers = if (rawUsers.isEmpty() && userResult?.requiresLogin == true) {
                    extractMatchedAuthorsFromWorks(keywordEntityKey, rawWorks)
                } else {
                    emptyList()
                }
                val finalUsers = rawUsers.ifEmpty { fallbackUsers }
                val requiresLoginHint = userResult?.requiresLogin == true && finalUsers.isEmpty()
                authorState = keyLower to (finalUsers to requiresLoginHint)
            }
        } catch (e: CancellationException) {
            throw e
        } finally {
            keywordEntityLoading = false
        }
    }

    val matchingRemote = if (includeTagSuggestions && tokenKey.isNotEmpty() && remoteTagState.first == tokenKey.lowercase()) {
        remoteTagState.second
    } else {
        emptyList()
    }

    val directPreviewsSnapshot = directPreviewMap.toMap()
    val metadataSnapshot = resolvedMetadata.toMap()
    val earlySnapshot = earlyCovers.toMap()
    val merged = remember(
        local,
        matchingRemote,
        committedTokens,
        settingsState.contentFilter,
        metadataSnapshot,
        earlySnapshot,
        includeTagSuggestions,
        directPreviewsSnapshot,
    ) {
        val base = mergeSuggestions(
            local = local,
            remote = matchingRemote,
            committedTokens = committedTokens,
            contentFilter = settingsState.contentFilter,
            resolvedMetadata = metadataSnapshot,
            earlyCovers = earlySnapshot,
            includeTagSuggestions = includeTagSuggestions,
        )
        applyDirectPreviews(base, directPreviewsSnapshot)
    }

    // Key requests by displayed tag so a change in one candidate doesn't restart its neighbours.
    val coverGate = remember { Semaphore(2) }
    if (countDeadlineMs != 0L) {
        for (suggestion in merged.take(MAX_REMOTE_TAG_COVERS)) {
            if (suggestion.kind == SearchSuggestionKind.DIRECT) continue
            val tag = suggestion.text
            val lower = tag.lowercase()
            key(lower) {
                LaunchedEffect(Unit) {
                    if (lower in resolvedMetadata || System.currentTimeMillis() < rateLimitedUntilMs) return@LaunchedEffect
                    resolvingCoverState[lower] = true
                    try {
                        coverGate.withPermit {
                            if (System.currentTimeMillis() >= rateLimitedUntilMs) {
                                val remaining = (countDeadlineMs - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                                val metadata = api.tagSuggestionPreview(tag, countDelayMillis = remaining) { earlyCovers[lower] = it }
                                if (metadata != null) {
                                    resolvedMetadata[lower] = metadata
                                    earlyCovers.remove(lower)
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        earlyCovers.remove(lower)
                        throw e
                    } catch (e: PixivException) {
                        if (e.code == 429) {
                            rateLimitedUntilMs = System.currentTimeMillis() + AUTOCOMPLETE_RATE_LIMIT_COOLDOWN_MS
                        }
                    } catch (_: Exception) {
                        // Keep any cover already delivered for this input.
                    } finally {
                        resolvingCoverState.remove(lower)
                    }
                }
            }
        }
    }

    val (activeAuthors, activeAuthorsRequireLogin) = if (
        keywordEntityKey.isNotEmpty() && authorState.first == keywordEntityKey.lowercase()
    ) {
        authorState.second
    } else {
        emptyList<UserSearchItem>() to false
    }
    val activeWorks = if (
        keywordEntityKey.isNotEmpty() && workState.first == keywordEntityKey.lowercase()
    ) {
        workState.second
    } else {
        emptyList()
    }

    val resolvingTagsSnapshot = resolvingCoverState.keys.toSet()

    remember(
        merged,
        showingRelatedTags,
        remoteLoading,
        resolvingTagsSnapshot,
        activeAuthors,
        activeAuthorsRequireLogin,
        activeWorks,
        keywordEntityLoading,
        committedTokens,
    ) {
        SearchAutocompleteState(
            suggestions = merged,
            showingRelatedTags = showingRelatedTags,
            remoteLoading = remoteLoading,
            resolvingCoverTags = resolvingTagsSnapshot,
            authorSuggestions = activeAuthors,
            authorsRequireLogin = activeAuthorsRequireLogin,
            workSuggestions = activeWorks,
            keywordEntityLoading = keywordEntityLoading,
            tokens = committedTokens,
        )
    }
}

/**
 * Renders keyword-mode entity suggestions (up to 3 Authors + up to 3 Works)
 * alongside tag smart-autocomplete rows inside a consistent COUI column.
 */
@Composable
internal fun SearchAutocompleteColumnContent(
    state: SearchAutocompleteState,
    backdrop: CouiBackdrop,
    contentFilter: ContentFilter,
    listQuality: ImageQuality,
    dark: Boolean,
    colors: CouiPageColors,
    onSelectSuggestion: (SearchSuggestion) -> Unit,
    onAppendSuggestion: (SearchSuggestion) -> Unit,
    onOpenAuthor: (String) -> Unit,
    onOpenWork: (SearchItem) -> Unit,
    onLogin: (() -> Unit)? = null,
) {
    val showBlankLoadingSpinner = (state.remoteLoading || state.keywordEntityLoading) &&
        state.suggestions.isEmpty() &&
        state.authorSuggestions.isEmpty() &&
        state.workSuggestions.isEmpty()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showBlankLoadingSpinner) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                FloatingArcLoadingSpinner(
                    backdrop = backdrop,
                    dark = dark,
                    contentDescription = stringResource(R.string.search_suggestions_loading),
                    containerSize = 44.dp,
                    spinnerSize = 24.dp,
                    strokeWidth = 2.2.dp,
                )
            }
        }

        if (state.authorSuggestions.isNotEmpty()) {
            CenteredReadableBox {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.search_suggestion_authors_header),
                        kind = CouiTextKind.GroupTitle,
                        color = colors.summary,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                    )
                    state.authorSuggestions.forEach { user ->
                        UserCard(
                            user = user,
                            onClick = { onOpenAuthor(user.userId) },
                            contentFilter = contentFilter,
                            listQuality = listQuality,
                            showWorks = user.recentWorks.isNotEmpty(),
                            onOpenWork = onOpenWork,
                        )
                    }
                }
            }
        } else if (state.authorsRequireLogin && onLogin != null) {
            CenteredReadableBox {
                Group(
                    title = stringResource(R.string.search_suggestion_authors_header),
                    colors = colors,
                ) {
                    Item(
                        dark = dark,
                        onClick = touchAction(action = onLogin),
                    ) {
                        Text(
                            text = stringResource(R.string.search_author_login_short),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.accent,
                        )
                    }
                }
            }
        }

        if (state.workSuggestions.isNotEmpty()) {
            val works = state.workSuggestions
            val multiWorks = works.size > 1
            CenteredReadableBox {
                Group(
                    title = stringResource(R.string.search_suggestion_works_header),
                    colors = colors,
                ) {
                    works.forEachIndexed { index, item ->
                        if (index > 0) Divider()
                        val metaParts = buildList {
                            add(
                                stringResource(
                                    when (item.category) {
                                        SearchCategory.MANGA -> R.string.filter_manga
                                        SearchCategory.NOVEL -> R.string.filter_novel
                                        SearchCategory.ILLUST -> R.string.filter_illust
                                    },
                                ),
                            )
                            if (item.category != SearchCategory.NOVEL && item.pageCount > 1) {
                                add("P·${item.pageCount}")
                            }
                        }.joinToString(" · ")
                        val padTop = if (multiWorks && index == 0) 2.dp else 0.dp
                        val padBottom = if (multiWorks && index == works.lastIndex) 2.dp else 0.dp
                        Box(Modifier.padding(top = padTop, bottom = padBottom)) {
                            WorkRow(
                                isNovel = item.category == SearchCategory.NOVEL,
                                thumbUrl = item.thumbUrl,
                                fullUrl = item.fullUrl,
                                title = item.title,
                                author = item.userName,
                                meta = metaParts,
                                onClick = { onOpenWork(item) },
                                surface = false,
                                listQuality = listQuality,
                                xRestrict = item.xRestrict,
                                aiType = item.aiType,
                                tags = item.tags,
                                contentFilter = contentFilter,
                            )
                        }
                    }
                }
            }
        }

        SearchSuggestionGroup(
            title = stringResource(if (state.showingRelatedTags) R.string.search_recommended_tags else R.string.search_suggestions_header),
            suggestions = state.suggestions,
            remoteLoading = state.remoteLoading,
            resolvingCoverTags = state.resolvingCoverTags,
            listQuality = listQuality,
            dark = dark,
            colors = colors,
            onSelectSuggestion = onSelectSuggestion,
            onAppendSuggestion = onAppendSuggestion,
        )
    }
}

@Composable
internal fun SearchSuggestionGroup(
    title: String,
    suggestions: List<SearchSuggestion>,
    remoteLoading: Boolean,
    resolvingCoverTags: Set<String> = emptySet(),
    listQuality: ImageQuality,
    dark: Boolean,
    colors: CouiPageColors,
    onSelectSuggestion: (SearchSuggestion) -> Unit,
    onAppendSuggestion: (SearchSuggestion) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (suggestions.isEmpty()) return
    val multiCount = suggestions.size > 1
    val haptics = LocalHapticFeedback.current
    val footer = if (remoteLoading) {
        stringResource(R.string.search_suggestions_loading)
    } else {
        null
    }
    CenteredReadableBox {
        Group(
            title = title,
            footer = footer,
            colors = colors,
            modifier = modifier,
        ) {
            suggestions.forEachIndexed { index, suggestion ->
                if (index > 0) Divider()
                val topExtra = if (multiCount && index == 0) 4.dp else 0.dp
                val bottomExtra = if (multiCount && index == suggestions.lastIndex) 4.dp else 0.dp
                val secondaryLine = formatSuggestionSecondaryLine(suggestion)
                val worksCountLine = formatSuggestionWorksCount(suggestion)
                val directIntent = suggestion.directIntent as? SearchIntent.Direct
                val directPreview = suggestion.directPreview
                val showDirectCover = suggestion.kind == SearchSuggestionKind.DIRECT && directIntent != null
                val showCover = suggestion.kind != SearchSuggestionKind.DIRECT || showDirectCover
                val coverResolving = suggestion.text.lowercase() in resolvingCoverTags
                val titleText = when {
                    suggestion.kind == SearchSuggestionKind.DIRECT -> {
                        if (directPreview?.status == DirectPreviewStatus.FOUND &&
                            !directPreview.hiddenByFilter &&
                            directPreview.title.isNotBlank()
                        ) {
                            directPreview.title
                        } else {
                            suggestion.text
                        }
                    }
                    suggestion.kind == SearchSuggestionKind.REMOTE ||
                        suggestion.kind == SearchSuggestionKind.FAVORITE ||
                        suggestion.kind == SearchSuggestionKind.TRENDING ||
                        (suggestion.kind == SearchSuggestionKind.HISTORY && suggestion.historyMode?.tagScope == true) -> {
                        "#${suggestion.text}"
                    }
                    else -> suggestion.text
                }
                val thirdLine = if (suggestion.kind == SearchSuggestionKind.DIRECT) {
                    when {
                        directPreview?.status == DirectPreviewStatus.FOUND && directPreview.hiddenByFilter ->
                            stringResource(R.string.search_direct_preview_filtered)
                        directPreview?.status == DirectPreviewStatus.FOUND && directPreview.subtitle.isNotBlank() ->
                            directPreview.subtitle
                        directPreview?.status == DirectPreviewStatus.NOT_FOUND ->
                            stringResource(R.string.search_direct_preview_not_found)
                        else -> ""
                    }
                } else {
                    worksCountLine
                }
                Item(
                    modifier = Modifier.defaultMinSize(
                        minHeight = CouiPageDefaults.rowMinHeight + topExtra + bottomExtra,
                    ),
                    dark = dark,
                    onClick = touchAction { onSelectSuggestion(suggestion) },
                    contentPadding = PaddingValues(
                        start = CouiPageDefaults.rowPadding,
                        end = CouiPageDefaults.rowPadding,
                        top = CouiPageDefaults.contentPadding + topExtra,
                        bottom = CouiPageDefaults.contentPadding + bottomExtra,
                    ),
                    trailing = {
                        if (suggestion.kind != SearchSuggestionKind.DIRECT) {
                            Box(
                                modifier = Modifier.padding(start = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CouiButton(
                                    modifier = Modifier.size(40.dp),
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onAppendSuggestion(suggestion)
                                    },
                                    backdrop = null,
                                    dark = dark,
                                    style = CouiButtonStyle.Secondary,
                                    colors = CouiButtonDefaults.secondaryColors(dark).copy(content = colors.accent),
                                    contentPadding = PaddingValues(0.dp),
                                ) {
                                    CouiIcon(
                                        imageVector = LucideThin.Plus,
                                        contentDescription = stringResource(R.string.search_suggestion_append),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = if (showCover) Alignment.Top else Alignment.CenterVertically,
                    ) {
                        if (showDirectCover) {
                            DirectSuggestionCover(
                                intent = directIntent,
                                preview = directPreview,
                                listQuality = listQuality,
                                dark = dark,
                                colors = colors,
                            )
                            Spacer(Modifier.width(12.dp))
                        } else if (showCover) {
                            TagSuggestionCover(
                                tag = suggestion.text,
                                coverUrl = suggestion.coverUrl,
                                coverResolving = coverResolving,
                                listQuality = listQuality,
                                dark = dark,
                                colors = colors,
                            )
                            Spacer(Modifier.width(12.dp))
                        }
                        val itemTitleStyle = rememberCouiTextStyle(CouiTextKind.ItemTitle)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            BasicText(
                                text = titleText,
                                style = itemTitleStyle.copy(
                                    color = colors.title,
                                    textAlign = TextAlign.Start,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                    lineHeightStyle = LineHeightStyle(
                                        alignment = LineHeightStyle.Alignment.Top,
                                        trim = LineHeightStyle.Trim.FirstLineTop,
                                    ),
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (secondaryLine.isNotBlank()) {
                                Text(
                                    text = secondaryLine,
                                    kind = CouiTextKind.ItemSummary,
                                    color = if (suggestion.kind == SearchSuggestionKind.DIRECT) colors.accent else colors.summary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (thirdLine.isNotBlank()) {
                                Text(
                                    text = thirdLine,
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectSuggestionCover(
    intent: SearchIntent.Direct,
    preview: DirectPreviewInfo?,
    listQuality: ImageQuality,
    dark: Boolean,
    colors: CouiPageColors,
) {
    val isAuthor = intent.kind == SearchIntent.Kind.AUTHOR || preview?.isAvatar == true
    val isNovel = intent.kind == SearchIntent.Kind.NOVEL || preview?.resolvedCategory == SearchCategory.NOVEL
    val shape = if (isAuthor) CircleShape else SuggestionCoverShape
    val resolvedUrl = remember(preview, listQuality, isNovel) {
        if (preview?.status == DirectPreviewStatus.FOUND && !preview.hiddenByFilter) {
            resolveWorkRowThumbUrl(preview.coverUrl, preview.fullCoverUrl, listQuality, isNovel)
        } else ""
    }
    val showImage = preview != null && resolvedUrl.isNotBlank()
    Box(
        modifier = Modifier
            .size(width = 60.dp, height = if (isNovel) 90.dp else 60.dp)
            .clip(shape)
            .background(
                if (showImage) colors.background else colors.accent.copy(alpha = if (dark) 0.18f else 0.10f),
            ),
        contentAlignment = Alignment.Center,
    ) {
        when {
            showImage -> RetryableImage(
                url = resolvedUrl,
                contentDescription = preview.title.ifBlank { intent.id },
                contentScale = if (isNovel) ContentScale.Fit else ContentScale.Crop,
                placeholderColor = colors.background.copy(alpha = 0.5f),
                allowRgb565 = listQuality != ImageQuality.ORIGINAL,
                maxDecodeSizePx = listMaxDecodeSizePx(listQuality),
                showLoadingSpinner = true,
                spinnerColor = colors.accent.copy(alpha = 0.85f),
                spinnerSize = 20.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (preview.blurCover) Modifier.blur(10.dp) else Modifier),
            )
            preview?.status == DirectPreviewStatus.LOADING -> ArcLoadingSpinner(
                color = colors.accent.copy(alpha = 0.85f),
                size = 20.dp,
                strokeWidth = 2.dp,
            )
            else -> CouiIcon(
                imageVector = when (intent.kind) {
                    SearchIntent.Kind.AUTHOR -> CouiIcons.Filled.UserCircle
                    SearchIntent.Kind.NOVEL -> CouiIcons.Filled.BookOpen
                    else -> CouiIcons.Outlined.Photo
                },
                contentDescription = null,
                tint = colors.accent.copy(alpha = 0.78f),
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun TagSuggestionCover(
    tag: String,
    coverUrl: String,
    coverResolving: Boolean,
    listQuality: ImageQuality,
    dark: Boolean,
    colors: CouiPageColors,
) {
    val hasCover = coverUrl.isNotBlank()
    val resolvedUrl = remember(coverUrl, listQuality) {
        if (hasCover) resolveListThumbUrl(coverUrl, listQuality) else coverUrl
    }
    Box(
        modifier = Modifier
            .size(60.dp)
            .clip(SuggestionCoverShape)
            .background(
                if (hasCover) colors.background else colors.accent.copy(alpha = if (dark) 0.18f else 0.10f),
            ),
        contentAlignment = Alignment.Center,
    ) {
        when {
            hasCover -> RetryableImage(
                url = resolvedUrl,
                contentDescription = tag,
                contentScale = ContentScale.Crop,
                placeholderColor = colors.background.copy(alpha = 0.5f),
                allowRgb565 = listQuality != ImageQuality.ORIGINAL,
                maxDecodeSizePx = listMaxDecodeSizePx(listQuality),
                showLoadingSpinner = true,
                spinnerColor = colors.accent.copy(alpha = 0.85f),
                spinnerSize = 20.dp,
                modifier = Modifier.fillMaxSize(),
            )
            coverResolving -> ArcLoadingSpinner(
                color = colors.accent.copy(alpha = 0.85f),
                size = 20.dp,
                strokeWidth = 2.dp,
            )
            else -> BasicText(
                text = "#",
                style = TextStyle(
                    color = colors.accent.copy(alpha = 0.72f),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
            )
        }
    }
}

@Composable
private fun formatSuggestionSecondaryLine(suggestion: SearchSuggestion): String {
    if (suggestion.kind == SearchSuggestionKind.DIRECT) {
        return stringResource(
            R.string.search_suggestion_direct,
            describeDirectIntent(suggestion.directIntent),
        )
    }
    val badge = when (suggestion.kind) {
        SearchSuggestionKind.DIRECT -> ""
        SearchSuggestionKind.HISTORY -> stringResource(
            if (suggestion.historyMode?.tagScope == true) {
                R.string.search_suggestion_history_tag
            } else {
                R.string.search_suggestion_history_keyword
            },
        )
        SearchSuggestionKind.FAVORITE -> stringResource(R.string.search_suggestion_favorite)
        SearchSuggestionKind.TRENDING -> stringResource(R.string.search_suggestion_trending)
        // Per UI design, remote Pixiv tag rows omit the redundant "Pixiv 标签" label
        // and show only translated name when available.
        SearchSuggestionKind.REMOTE -> ""
    }
    return listOf(suggestion.secondaryText, badge)
        .filter { it.isNotBlank() }
        .joinToString(" · ")
}

@Composable
private fun formatSuggestionWorksCount(suggestion: SearchSuggestion): String {
    if (suggestion.kind == SearchSuggestionKind.DIRECT || suggestion.totalWorks <= 0) return ""
    return stringResource(
        R.string.tag_header_works_count,
        NumberFormat.getIntegerInstance().format(suggestion.totalWorks),
    )
}

private fun describeDirectIntent(intent: SearchIntent?): String = when (intent) {
    is SearchIntent.Direct -> when (intent.kind) {
        SearchIntent.Kind.AUTHOR -> "UID ${intent.id}"
        SearchIntent.Kind.NOVEL -> "Novel ${intent.id}"
        else -> "PID ${intent.id}"
    }
    is SearchIntent.Tag -> "#${intent.tag}"
    is SearchIntent.Series -> "Series ${intent.seriesId}"
    is SearchIntent.Pixivision -> "Pixivision ${intent.id}"
    is SearchIntent.FanboxCreator -> "FANBOX @${intent.creatorId}"
    is SearchIntent.FanboxPost -> "FANBOX #${intent.postId}"
    else -> ""
}

/**
 * Interactive multi-tag chip strip shown in headers on multi-tag results pages.
 */
@Composable
private fun MultiTagTokenStrip(
    tokens: List<SearchTagToken>,
    scope: SearchMode,
    backdrop: CouiBackdrop,
    dark: Boolean,
    colors: CouiPageColors,
    onToggleExclude: (String) -> Unit,
    onRemoveToken: (String) -> Unit,
    onAddTag: () -> Unit,
    onChangeScope: (SearchMode) -> Unit,
    modifier: Modifier = Modifier,
    shareTags: Boolean = false,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tokens.forEach { token ->
            key(token.tag.lowercase()) {
                EditableTagTokenChip(
                    token = token,
                    tagScope = scope.tagScope,
                    modifier = if (shareTags) Modifier.tagMotion(token.tag, editor = false) else Modifier,
                    backdrop = backdrop,
                    dark = dark,
                    onToggleExclude = { onToggleExclude(token.tag) },
                    onRemove = { onRemoveToken(token.tag) },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchPanelButton(
                modifier = Modifier.height(32.dp),
                onClick = onAddTag,
                backdrop = backdrop,
                dark = dark,
            ) {
                Text(text = stringResource(R.string.search_multitag_add), kind = CouiTextKind.ItemValue, color = colors.accent, maxLines = 1)
            }
            val menuBounds = rememberTopBarMenuBounds(offsetY = 4.dp)
            Box(menuBounds.anchorModifier) {
                var expanded by remember { mutableStateOf(false) }
                val scopes = remember { listOf(SearchMode.TAG, SearchMode.EXACT, SearchMode.TITLE, SearchMode.ALL) }
                SearchPanelButton(Modifier.height(32.dp), backdrop, dark, onClick = { expanded = true }) {
                    Image(CouiIcons.Outlined.ListFilter, null, Modifier.size(16.dp), colorFilter = ColorFilter.tint(colors.accent))
                    Spacer(Modifier.width(5.dp))
                    Text(text = stringResource(scope.scopeLabel()), kind = CouiTextKind.ItemValue, color = colors.accent, maxLines = 1)
                }
                Menu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    showSelectionCheckmark = true,
                    modifier = menuBounds.menuModifier(minWidth = 160.dp),
                    offset = DpOffset(0.dp, 4.dp),
                    items = scopes.mapIndexed { index, mode ->
                        CouiMenuItem(index, stringResource(mode.scopeLabel()), selected = scope == mode)
                    },
                    onItemClick = touchSelection {
                        expanded = false
                        val target = scopes[it.value]
                        if (target != scope) onChangeScope(target)
                    },
                )
            }
        }
    }
}

@Composable
internal fun SearchPanelButton(
    modifier: Modifier,
    backdrop: CouiBackdrop,
    dark: Boolean,
    onClick: () -> Unit,
    style: CouiButtonStyle = CouiButtonStyle.Secondary,
    content: @Composable RowScope.() -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val neutral = CouiButtonDefaults.secondaryColors(dark)
    // With a backdrop only the primary material accepts a custom surface colour.
    val lightNeutral = !dark && style == CouiButtonStyle.Secondary
    CouiButton(
        modifier = modifier,
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        backdrop = backdrop,
        dark = dark,
        style = if (lightNeutral) CouiButtonStyle.Primary else style,
        colors = when {
            lightNeutral -> neutral.copy(surface = neutral.surface.compositeOver(CouiPageDefaults.themeColors().card))
            style == CouiButtonStyle.Primary -> CouiButtonDefaults.primaryColors(dark)
            else -> neutral
        },
        content = content,
    )
}

@Composable
internal fun EditableTagTokenChip(
    token: SearchTagToken,
    tagScope: Boolean,
    modifier: Modifier,
    backdrop: CouiBackdrop,
    dark: Boolean,
    armed: Boolean = false,
    enabled: Boolean = true,
    onToggleExclude: () -> Unit,
    onRemove: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val accentColor = CouiTheme.colorSchemeFor(dark).controlAccent
    val excludedTint = if (dark) Color(0xFFE67E22) else Color(0xFFD96B1B)
    val fill by animateColorAsState(
        targetValue = when {
            armed -> CouiDialogDefaults.colors(dark).destructive
            token.anyOf -> AnyTagColor
            token.excluded -> excludedTint
            else -> accentColor
        },
        animationSpec = tween(160),
        label = "resultTagFill",
    )
    GlowSurface(
        backdrop = backdrop,
        dark = dark,
        modifier = modifier.height(32.dp),
        shape = CouiCapsuleShape,
        cornerWeight = 1f,
        preset = SpotlightPreset.ChipTab,
        whiteMaterial = false,
        colored = fill,
        chipTabShadow = false,
        cancelSpotlightOnScroll = true,
        interactive = enabled,
        onClick = {
            if (!enabled) return@GlowSurface
            onToggleExclude()
        },
        foregroundComposition = true,
        staticSurface = false,
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BasicText(
                text = token.label(tagScope),
                style = TextStyle(
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CouiCapsuleShape)
                    .softClickable(
                        dark = dark,
                        enabled = enabled,
                        role = Role.Button,
                    ) {
                        onRemove()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    imageVector = LucideThin.X,
                    contentDescription = stringResource(R.string.search_multitag_remove),
                    colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.9f)),
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

/**
 * Header card shown on multi-tag / exclusion result pages instead of single-tag
 * Pixpedia metadata, allowing users to inspect, exclude, remove, or append tags inline.
 */
@Composable
internal fun MultiTagHeaderCard(
    query: String,
    scope: SearchMode,
    warning: Boolean,
    currentPage: Boolean,
    backdrop: CouiBackdrop,
    dark: Boolean,
    colors: CouiPageColors,
    onToggleExclude: (String) -> Unit,
    onRemoveToken: (String) -> Unit,
    onAddTag: () -> Unit,
    onChangeScope: (SearchMode) -> Unit,
) {
    val tokens = remember(query) { MultiTagQuery.parseTokens(query) }
    if (tokens.isEmpty()) return
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = AdaptiveTokens.TagHeaderMaxWidth)
                .fillMaxWidth()
                .background(colors.card, MultiTagHeaderShape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(
                    if (!warning && tokens.all { it.excluded }) R.string.search_excluded_discovery else R.string.search_multitag_header,
                ),
                kind = CouiTextKind.ItemSummary,
                color = colors.summary,
            )
            MultiTagTokenStrip(
                tokens = tokens,
                shareTags = currentPage,
                backdrop = backdrop,
                dark = dark,
                colors = colors,
                onToggleExclude = onToggleExclude,
                onRemoveToken = onRemoveToken,
                onAddTag = onAddTag,
                onChangeScope = onChangeScope,
                scope = scope,
            )
        }
    }
}
