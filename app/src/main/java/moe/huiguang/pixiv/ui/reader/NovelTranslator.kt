/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLocale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.huiguang.pixiv.data.model.NovelBlock
import moe.huiguang.pixiv.data.model.NovelSpan
import moe.huiguang.pixiv.data.model.OfficialTextTranslation
import moe.huiguang.pixiv.data.net.PromptAnchorPair
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationProvider
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.net.sanitizeUserFacingError
import moe.huiguang.pixiv.data.net.TranslationTargetLanguage
import moe.huiguang.pixiv.data.text.NovelLanguage

internal enum class NovelTranslationMode {
    OFF,
    TRANSLATED,
    BILINGUAL,
}

@Stable
internal class NovelTranslationController(
    private val title: String,
    private val sourceBlocks: List<NovelBlock>,
    private val novelLanguage: NovelLanguage,
    private val service: TranslationService?,
    private val config: TranslationConfig?,
    private val appLocaleTag: String,
    private val scope: CoroutineScope,
    private val officialTitle: OfficialTextTranslation? = null,
) {
    private var connection = config
    private val bodyConfig: TranslationConfig? get() = connection?.forScope(TranslationScope.NOVEL_BODY)
    private val titleConfig: TranslationConfig? get() = connection?.forScope(TranslationScope.TITLE)

    val resolvedTargetCode: String = TranslationTargetLanguage.resolveGoogleCode(
        target = config?.targetLanguage ?: TranslationTargetLanguage.FOLLOW_APP,
        appLocaleTag = appLocaleTag,
    )

    private val translatableIndices: List<Int> = sourceBlocks.mapIndexedNotNull { index, block ->
        val text = blockProseText(block)
        if (text != null && text.isNotBlank()) index else null
    }

    private val chineseToChinese = novelLanguage == NovelLanguage.CHINESE && resolvedTargetCode.startsWith("zh", true)

    private val needsNovelTranslation: Boolean = run {
        if (chineseToChinese || service == null || bodyConfig?.isEnabled != true) return@run false
        val sample = buildString {
            if (title.isNotBlank()) append(title).append('\n')
            for (idx in translatableIndices) {
                if (length >= 1800) break
                val t = blockProseText(sourceBlocks[idx]) ?: continue
                append(t).append('\n')
            }
        }
        sample.isNotBlank() && TranslationService.needsTranslation(sample, resolvedTargetCode)
    }

    val available: Boolean
        get() = service != null && bodyConfig?.isEnabled == true && needsNovelTranslation

    private val usableOfficialTitle: OfficialTextTranslation? =
        moe.huiguang.pixiv.ui.common.resolveUsableOfficialTranslation(title, officialTitle, titleConfig)

    var mode by mutableStateOf(NovelTranslationMode.OFF)
        private set
    var translatedTitle by mutableStateOf<String?>(
        usableOfficialTitle?.takeIf {
            it.isManual || (titleConfig?.let { cfg -> cfg.isEnabled && cfg.preferPixivOfficial } == true)
        }?.text,
    )
        private set
    val translatedBlocks = mutableStateMapOf<Int, String>()
    val previews = mutableStateMapOf<Int, String>()
    private var generation = 0
    private val refreshing = mutableSetOf<Int>()

    fun reconnect(next: TranslationConfig?) {
        if (connection == next) return
        connection = next
        val resume = translating
        dispose()
        titleAutoTriggered = false
        triggerTitleTranslateIfNeeded()
        if (resume) retry(priorityAnchor)
    }

    fun dispose() {
        cancel()
        titleJob?.cancel()
    }

    fun retranslate(anchor: Int) {
        refreshing.addAll(translatableIndices)
        retry(anchor)
    }

    private suspend fun update(token: Int, index: Int, text: String, final: Boolean) {
        withContext(Dispatchers.Main) {
            if (generation != token || text.isBlank()) return@withContext
            if (final) {
                previews.remove(index)
                if (liveIndex == index) liveIndex = null
                val previous = translatedBlocks.put(index, text)
                if (refreshing.remove(index) || previous == null) completedCount++
            } else {
                liveIndex = index
                previews[index] = text
            }
        }
    }

    var translating by mutableStateOf(false)
        private set
    var completedCount by mutableIntStateOf(0)
        private set
    var totalCount by mutableIntStateOf(translatableIndices.size)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    private var job: Job? = null
    private var titleJob: Job? = null
    private var autoTriggered = false
    private var titleAutoTriggered = false

    @Volatile
    private var priorityAnchor: Int = 0

    fun preview(index: Int): String? = previews[index]?.let { if (liveIndex == index) "$it▏" else it }

    var liveIndex by mutableStateOf<Int?>(null)
        private set

    var started by mutableStateOf(false)
        private set
    val canStart: Boolean get() = available && !translating && completedCount < totalCount

    fun setMode(next: NovelTranslationMode, anchorBlockIndex: Int = 0) {
        mode = next
        if (next == NovelTranslationMode.OFF) {
            cancel()
            return
        }
        priorityAnchor = anchorBlockIndex.coerceAtLeast(0)
        // Display changes may restore cached text, but only explicit actions start requests.
        if (!canStart || started || job?.isActive == true) return
        val svc = service ?: return
        val cfg = bodyConfig ?: return
        val token = generation
        job = scope.launch {
            val texts = translatableIndices.associateWith { blockProseText(sourceBlocks[it]).orEmpty() }
            val cached = svc.cachedNovelParagraphs(texts, cfg, appLocaleTag)
            if (token != generation) return@launch
            translatedBlocks.putAll(cached)
            completedCount = translatedBlocks.size
        }
    }

    fun prioritizeAround(anchorBlockIndex: Int) {
        priorityAnchor = anchorBlockIndex.coerceAtLeast(0)
    }

    fun triggerTitleTranslateIfNeeded() {
        val official = usableOfficialTitle
        if (official != null && (official.isManual || (titleConfig?.let { it.isEnabled && it.preferPixivOfficial } == true))) {
            translatedTitle = official.text
            return
        }
        val svc = service ?: return
        val cfg = titleConfig ?: return
        if (chineseToChinese || titleAutoTriggered || config?.shouldTranslateNovelTitle != true || !cfg.isEnabled) return
        if (translatedTitle != null || title.isBlank() || !isTranslatableProse(title)) return
        if (!TranslationService.needsTranslation(title, resolvedTargetCode)) return
        titleAutoTriggered = true
        titleJob?.cancel()
        titleJob = scope.launch {
            runCatching {
                val res = svc.translate(
                    text = title,
                    config = cfg,
                    appLocaleTag = appLocaleTag,
                    useCache = true,
                ).translatedText
                if (res.isNotBlank()) translatedTitle = res
            }
        }
    }

    fun triggerAutoTranslateIfNeeded(anchorBlockIndex: Int) {
        if (autoTriggered || !available || config?.isAutoTranslateReady != true) return
        autoTriggered = true
        retry(anchorBlockIndex)
    }

    fun cancel() {
        generation++
        liveIndex = null
        previews.clear()
        job?.cancel()
        job = null
        translating = false
    }

    fun retry(anchorBlockIndex: Int) {
        if (!available) return
        if (mode == NovelTranslationMode.OFF) mode = NovelTranslationMode.TRANSLATED
        errorMessage = null
        startTranslation(anchorBlockIndex)
    }

    private fun startTranslation(anchorBlockIndex: Int) {
        val svc = service ?: return
        val cfg = bodyConfig ?: return
        if (!cfg.isEnabled || translatableIndices.isEmpty()) return

        priorityAnchor = anchorBlockIndex.coerceAtLeast(0)
        totalCount = translatableIndices.size
        val token = ++generation
        liveIndex = null
        previews.clear()
        val refresh = refreshing.isNotEmpty()
        completedCount = translatedBlocks.size - refreshing.count { it in translatedBlocks }
        errorMessage = null

        job?.cancel()
        started = true
        translating = true
        job = scope.launch {
            try {
                val pendingSet = LinkedHashSet<Int>(translatableIndices.size)
                for (idx in translatableIndices) {
                    if (idx in refreshing || !translatedBlocks.containsKey(idx)) pendingSet += idx
                }

                if (!refresh) {
                    val cached = svc.cachedNovelParagraphs(
                        pendingSet.associateWith { blockProseText(sourceBlocks[it]).orEmpty() }, cfg, appLocaleTag,
                    )
                    translatedBlocks.putAll(cached)
                    completedCount = translatedBlocks.size
                    pendingSet.removeAll(cached.keys)
                    if (pendingSet.isEmpty()) return@launch
                }
                val steadyChunkSize = if (cfg.provider == TranslationProvider.CUSTOM_LLM) 20 else 24
                val steadyMaxChars = if (cfg.provider == TranslationProvider.CUSTOM_LLM) 3200 else 3600
                val workerCount = if (cfg.provider == TranslationProvider.CUSTOM_LLM) 3 else 1

                coroutineScope {
                    // Phase 1: Fast-start anchor batch (streams live in Scroll mode & freezes KV cache prefix).
                    var anchorPair: PromptAnchorPair? = null
                    if (pendingSet.isNotEmpty() && mode != NovelTranslationMode.OFF) {
                        val orderedFirst = orderAroundAnchor(pendingSet, priorityAnchor)
                        val llm = cfg.provider == TranslationProvider.CUSTOM_LLM
                        val firstLimit = if (llm) 3 else 12
                        val firstBudget = if (llm) 420 else 1800
                        val firstIndices = ArrayList<Int>(firstLimit)
                        var firstChars = 0
                        for (idx in orderedFirst) {
                            val txt = blockProseText(sourceBlocks[idx]).orEmpty()
                            if (firstIndices.isNotEmpty() && (firstIndices.size >= firstLimit || firstChars + txt.length > firstBudget)) {
                                break
                            }
                            firstIndices += idx
                            firstChars += txt.length
                        }
                        for (idx in firstIndices) pendingSet.remove(idx)
                        if (firstIndices.isNotEmpty()) {
                            val firstTexts = firstIndices.map { blockProseText(sourceBlocks[it]).orEmpty() }
                            val firstOut = svc.translateBatchStreaming(
                                segments = firstTexts,
                                config = cfg,
                                appLocaleTag = appLocaleTag,
                                anchorPair = null,
                                refresh = refresh,
                                onSegmentUpdate = { localIdx, text, isFinal ->
                                    update(token, firstIndices[localIdx], text, isFinal)
                                },
                            )
                            if (cfg.provider == TranslationProvider.CUSTOM_LLM) {
                                anchorPair = buildFrozenAnchorPair(firstTexts, firstOut)
                            }
                        }
                    }

                    // Phase 2: 3 concurrent streaming workers for LLM sharing the frozen KV anchor prefix,
                    // or 1 sequential worker for Google Translate to avoid triggering 302/429 rate limits.
                    val queueLock = Any()
                    val workers = List(workerCount) {
                        async(Dispatchers.IO) {
                            while (mode != NovelTranslationMode.OFF) {
                                val batchIndices: List<Int> = synchronized(queueLock) {
                                    if (pendingSet.isEmpty()) {
                                        emptyList()
                                    } else {
                                        val ordered = orderAroundAnchor(pendingSet, priorityAnchor)
                                        val picked = ArrayList<Int>(steadyChunkSize)
                                        var chars = 0
                                        for (idx in ordered) {
                                            val txt = blockProseText(sourceBlocks[idx]).orEmpty()
                                            if (picked.isNotEmpty() &&
                                                (picked.size >= steadyChunkSize || chars + txt.length > steadyMaxChars)
                                            ) {
                                                break
                                            }
                                            picked += idx
                                            chars += txt.length
                                        }
                                        for (idx in picked) pendingSet.remove(idx)
                                        picked
                                    }
                                }
                                if (batchIndices.isEmpty()) break

                                val batchTexts = batchIndices.map { blockProseText(sourceBlocks[it]).orEmpty() }
                                svc.translateBatchStreaming(
                                    segments = batchTexts,
                                    config = cfg,
                                    appLocaleTag = appLocaleTag,
                                    anchorPair = anchorPair,
                                    refresh = refresh,
                                    onSegmentUpdate = { localIdx, text, isFinal ->
                                        update(token, batchIndices[localIdx], text, isFinal)
                                    },
                                )
                            }
                        }
                    }
                    workers.awaitAll()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                errorMessage = sanitizeUserFacingError(e.message, "Error")
            } finally {
                if (token == generation) {
                    liveIndex = null
                    previews.clear()
                    translating = false
                }
            }
        }
    }

    private fun buildFrozenAnchorPair(
        sources: List<String>,
        translations: List<String>,
    ): PromptAnchorPair? {
        if (sources.size < 2 || translations.size < sources.size) return null
        val userSb = StringBuilder()
        val assistantSb = StringBuilder()
        var included = 0
        for (k in sources.indices) {
            val s = sources[k].trim()
            val t = translations[k].trim()
            if (s.isEmpty() || t.isEmpty()) continue
            if (TranslationService.isLlmRefusal(t, s)) continue
            if (included > 0 && userSb.length + s.length > 1500) break
            if (included > 0) {
                userSb.append("\n\n")
                assistantSb.append("\n\n")
            }
            userSb.append("<<<SEG_").append(included).append(">>>\n").append(s)
            assistantSb.append("<<<SEG_").append(included).append(">>>\n").append(t)
            included++
        }
        return if (included >= 2) {
            PromptAnchorPair(
                userPrompt = userSb.toString(),
                assistantReply = assistantSb.toString(),
            )
        } else {
            null
        }
    }

    private fun orderAroundAnchor(pending: Set<Int>, anchor: Int): List<Int> {
        // A small first request must start on the visible paragraph, not the preceding page.
        val (forward, earlier) = pending.partition { it >= anchor }
        return forward + earlier
    }

}

@Composable
internal fun rememberNovelTranslation(
    novelId: String,
    title: String,
    sourceBlocks: List<NovelBlock>,
    novelLanguage: NovelLanguage,
    service: TranslationService?,
    config: TranslationConfig?,
    anchorBlockIndex: Int,
    officialTitle: OfficialTextTranslation? = null,
): NovelTranslationController {
    val scope = rememberCoroutineScope()
    val localeTag = LocalLocale.current.platformLocale.toLanguageTag()
    val controller = remember(
        novelId,
        sourceBlocks, title, novelLanguage, service,
        config?.copy(llmBaseUrl = "", llmModel = "", llmApiKey = ""),
        config?.isCustomLlmReady, localeTag,
        officialTitle,
    ) {
        NovelTranslationController(
            title = title,
            sourceBlocks = sourceBlocks,
            novelLanguage = novelLanguage,
            service = service,
            config = config,
            appLocaleTag = localeTag,
            scope = scope,
            officialTitle = officialTitle,
        )
    }
    androidx.compose.runtime.DisposableEffect(controller) { onDispose { controller.dispose() } }
    LaunchedEffect(controller, config) { controller.reconnect(config) }
    LaunchedEffect(controller, config?.shouldTranslateNovelTitle) {
        if (config?.shouldTranslateNovelTitle == true) {
            controller.triggerTitleTranslateIfNeeded()
        }
    }
    LaunchedEffect(controller, config?.isAutoTranslateReady) {
        if (config?.isAutoTranslateReady == true && controller.available) {
            controller.triggerAutoTranslateIfNeeded(anchorBlockIndex)
        }
    }
    LaunchedEffect(controller, anchorBlockIndex) {
        controller.prioritizeAround(anchorBlockIndex)
    }
    return controller
}

/**
 * Returns true only when [text] contains at least one non-modifier Unicode letter
 * (Lu/Ll/Lt/Lo), skipping pure symbol dividers (`***`, `――――`, `ーーーー`, `◇`, `◆◇◆`,
 * `……`, `───`, punctuation/emoji/number-only lines) from translation & bilingual pairing.
 */
internal fun isTranslatableProse(text: String): Boolean {
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        val type = Character.getType(cp)
        if (type == Character.UPPERCASE_LETTER.toInt() ||
            type == Character.LOWERCASE_LETTER.toInt() ||
            type == Character.TITLECASE_LETTER.toInt() ||
            type == Character.OTHER_LETTER.toInt()
        ) {
            return true
        }
        i += Character.charCount(cp)
    }
    return false
}

/**
 * Compares source and translated strings ignoring surrounding/redundant whitespace and case
 * so identical translations are never duplicated in bilingual mode.
 */
internal fun isEquivalentTranslation(source: String, translated: String): Boolean {
    fun normalize(s: String): String = buildString(s.length) {
        var prevSpace = false
        for (ch in s.trim()) {
            if (ch.isWhitespace() || ch == '\u3000') {
                if (!prevSpace) {
                    append(' ')
                    prevSpace = true
                }
            } else {
                append(ch.lowercaseChar())
                prevSpace = false
            }
        }
    }
    val a = normalize(source)
    val b = normalize(translated)
    return a.isEmpty() || b.isEmpty() || a == b
}

internal data class ReaderHeadingTitle(
    val primary: String,
    val originalSubtitle: String? = null,
)

internal fun resolveReaderHeadingTitle(
    originalTitle: String,
    translatedTitle: String?,
    mode: NovelTranslationMode,
    translateTitleWhenOff: Boolean,
): ReaderHeadingTitle {
    val distinctTranslated = translatedTitle
        ?.takeIf { it.isNotBlank() && isTranslatableProse(originalTitle) && !isEquivalentTranslation(originalTitle, it) }
    return when (mode) {
        NovelTranslationMode.OFF -> {
            if (translateTitleWhenOff && distinctTranslated != null) {
                ReaderHeadingTitle(primary = distinctTranslated)
            } else {
                ReaderHeadingTitle(primary = originalTitle)
            }
        }
        NovelTranslationMode.TRANSLATED -> {
            ReaderHeadingTitle(primary = distinctTranslated ?: originalTitle)
        }
        NovelTranslationMode.BILINGUAL -> {
            if (distinctTranslated != null) {
                ReaderHeadingTitle(primary = distinctTranslated, originalSubtitle = originalTitle)
            } else {
                ReaderHeadingTitle(primary = originalTitle)
            }
        }
    }
}

internal fun blockProseText(block: NovelBlock): String? = when (block) {
    is NovelBlock.Chapter -> block.title.takeIf { it.isNotBlank() && isTranslatableProse(it) }
    is NovelBlock.Paragraph -> {
        val hasProseSpan = block.spans.isEmpty() || block.spans.any {
            it is NovelSpan.Text || it is NovelSpan.Ruby || it is NovelSpan.EmphasisMark
        }
        if (hasProseSpan && block.text.isNotBlank() && isTranslatableProse(block.text)) block.text else null
    }
    is NovelBlock.Image, NovelBlock.PageBreak -> null
}

internal fun applyNovelTranslation(
    blocks: List<NovelBlock>,
    mode: NovelTranslationMode,
    translations: Map<Int, String>,
): List<NovelBlock> {
    if (mode == NovelTranslationMode.OFF || translations.isEmpty()) return blocks
    return blocks.mapIndexed { index, block ->
        val translated = translations[index]?.takeIf { it.isNotBlank() } ?: return@mapIndexed block
        val source = blockProseText(block) ?: return@mapIndexed block
        if (mode == NovelTranslationMode.BILINGUAL && isEquivalentTranslation(source, translated)) {
            return@mapIndexed block
        }
        val text = if (mode == NovelTranslationMode.BILINGUAL) "${source}\n$translated" else translated
        translatedBlock(block, text)
    }
}

internal fun translatedBlock(block: NovelBlock, text: String): NovelBlock = when (block) {
    is NovelBlock.Chapter -> NovelBlock.Chapter(text)
    is NovelBlock.Paragraph -> block.copy(text = text, spans = listOf(NovelSpan.Text(text)))
    is NovelBlock.Image, NovelBlock.PageBreak -> block
}
