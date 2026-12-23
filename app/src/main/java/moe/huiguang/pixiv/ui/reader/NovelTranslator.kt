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
import moe.huiguang.pixiv.data.net.PromptAnchorPair
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationProvider
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.net.TranslationTargetLanguage
import moe.huiguang.pixiv.data.store.ChineseScriptMode
import moe.huiguang.pixiv.data.text.ChineseScriptConverter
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
) {
    private val bodyConfig: TranslationConfig? = config?.forScope(TranslationScope.NOVEL_BODY)
    private val titleConfig: TranslationConfig? = config?.forScope(TranslationScope.TITLE)

    val resolvedTargetCode: String = TranslationTargetLanguage.resolveGoogleCode(
        target = config?.targetLanguage ?: TranslationTargetLanguage.FOLLOW_APP,
        appLocaleTag = appLocaleTag,
    )

    private val translatableIndices: List<Int> = sourceBlocks.mapIndexedNotNull { index, block ->
        val text = blockProseText(block)
        if (text != null && text.isNotBlank()) index else null
    }

    private val needsNovelTranslation: Boolean = run {
        if (service == null || bodyConfig?.isEnabled != true) return@run false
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

    var mode by mutableStateOf(NovelTranslationMode.OFF)
        private set
    var translatedTitle by mutableStateOf<String?>(null)
        private set
    val translatedBlocks = mutableStateMapOf<Int, String>()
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

    @Volatile
    private var isPagedMode: Boolean = false

    fun setPaged(paged: Boolean) {
        isPagedMode = paged
    }

    fun setMode(next: NovelTranslationMode, anchorBlockIndex: Int = 0) {
        mode = next
        if (next == NovelTranslationMode.OFF) {
            cancel()
            return
        }
        priorityAnchor = anchorBlockIndex.coerceAtLeast(0)
        if (!available) return
        if (completedCount >= totalCount && totalCount > 0) {
            return
        }
        if (!translating) {
            startTranslation(anchorBlockIndex)
        }
    }

    fun prioritizeAround(anchorBlockIndex: Int) {
        priorityAnchor = anchorBlockIndex.coerceAtLeast(0)
    }

    fun triggerTitleTranslateIfNeeded() {
        val svc = service ?: return
        val cfg = titleConfig ?: return
        if (titleAutoTriggered || config?.shouldTranslateNovelTitle != true || !cfg.isEnabled) return
        if (translatedTitle != null || title.isBlank()) return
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
        setMode(NovelTranslationMode.TRANSLATED, anchorBlockIndex)
    }

    fun cancel() {
        job?.cancel()
        job = null
        translating = false
    }

    fun retry(anchorBlockIndex: Int) {
        if (!available || mode == NovelTranslationMode.OFF) return
        errorMessage = null
        startTranslation(anchorBlockIndex)
    }

    private fun startTranslation(anchorBlockIndex: Int) {
        val svc = service ?: return
        val cfg = bodyConfig ?: return
        if (!cfg.isEnabled || translatableIndices.isEmpty()) return

        priorityAnchor = anchorBlockIndex.coerceAtLeast(0)
        totalCount = translatableIndices.size
        completedCount = translatableIndices.count { translatedBlocks.containsKey(it) }
        errorMessage = null

        val isPureChineseScriptSwap =
            novelLanguage == NovelLanguage.CHINESE &&
                resolvedTargetCode.trim().lowercase().startsWith("zh")

        job?.cancel()
        translating = true
        job = scope.launch {
            try {
                if (isPureChineseScriptSwap) {
                    val scriptMode = if (isTraditionalCode(resolvedTargetCode)) {
                        ChineseScriptMode.TRADITIONAL
                    } else {
                        ChineseScriptMode.SIMPLIFIED
                    }
                    if (config?.shouldTranslateNovelTitle == true && title.isNotBlank()) {
                        translatedTitle = ChineseScriptConverter.convert(title, scriptMode)
                    }
                    val convertedMap = withContext(Dispatchers.Default) {
                        val out = LinkedHashMap<Int, String>(translatableIndices.size)
                        for (idx in translatableIndices) {
                            val raw = blockProseText(sourceBlocks[idx]).orEmpty()
                            if (raw.isNotEmpty()) {
                                out[idx] = ChineseScriptConverter.convert(raw, scriptMode)
                            }
                        }
                        out
                    }
                    translatedBlocks.putAll(convertedMap)
                    completedCount = translatableIndices.size
                    return@launch
                }

                val pendingSet = LinkedHashSet<Int>(translatableIndices.size)
                for (idx in translatableIndices) {
                    if (!translatedBlocks.containsKey(idx)) pendingSet += idx
                }

                val steadyChunkSize = if (cfg.provider == TranslationProvider.CUSTOM_LLM) 20 else 24
                val steadyMaxChars = if (cfg.provider == TranslationProvider.CUSTOM_LLM) 3200 else 3600
                val workerCount = if (cfg.provider == TranslationProvider.CUSTOM_LLM) 3 else 1

                coroutineScope {
                    // Phase 1: Fast-start anchor batch (streams live in Scroll mode & freezes KV cache prefix).
                    var anchorPair: PromptAnchorPair? = null
                    if (pendingSet.isNotEmpty() && mode != NovelTranslationMode.OFF) {
                        val orderedFirst = orderAroundAnchor(pendingSet, priorityAnchor)
                        val firstIndices = ArrayList<Int>(12)
                        var firstChars = 0
                        for (idx in orderedFirst) {
                            val txt = blockProseText(sourceBlocks[idx]).orEmpty()
                            if (firstIndices.isNotEmpty() && (firstIndices.size >= 12 || firstChars + txt.length > 1800)) {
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
                                onSegmentUpdate = { localIdx, text, isFinal ->
                                    if (!isFinal && isPagedMode) return@translateBatchStreaming
                                    val blockIdx = firstIndices[localIdx]
                                    withContext(Dispatchers.Main) {
                                        translatedBlocks[blockIdx] = text
                                        if (isFinal) {
                                            completedCount = translatableIndices.count { translatedBlocks.containsKey(it) }
                                        }
                                    }
                                },
                            )
                            if (cfg.provider == TranslationProvider.CUSTOM_LLM) {
                                anchorPair = buildFrozenAnchorPair(firstTexts, firstOut)
                            }
                            withContext(Dispatchers.Main) {
                                for (k in firstIndices.indices) {
                                    val t = firstOut.getOrNull(k)?.trim().orEmpty()
                                    if (t.isNotEmpty()) translatedBlocks[firstIndices[k]] = t
                                }
                                completedCount = translatableIndices.count { translatedBlocks.containsKey(it) }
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
                                val translatedList = svc.translateBatchStreaming(
                                    segments = batchTexts,
                                    config = cfg,
                                    appLocaleTag = appLocaleTag,
                                    anchorPair = anchorPair,
                                    onSegmentUpdate = { localIdx, text, isFinal ->
                                        if (!isFinal && isPagedMode) return@translateBatchStreaming
                                        val blockIdx = batchIndices[localIdx]
                                        withContext(Dispatchers.Main) {
                                            translatedBlocks[blockIdx] = text
                                            if (isFinal) {
                                                completedCount = translatableIndices.count { translatedBlocks.containsKey(it) }
                                            }
                                        }
                                    },
                                )
                                withContext(Dispatchers.Main) {
                                    for (k in batchIndices.indices) {
                                        val t = translatedList.getOrNull(k)?.trim().orEmpty()
                                        if (t.isNotEmpty()) translatedBlocks[batchIndices[k]] = t
                                    }
                                    completedCount = translatableIndices.count { translatedBlocks.containsKey(it) }
                                }
                            }
                        }
                    }
                    workers.awaitAll()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                errorMessage = e.message?.takeIf { it.isNotBlank() } ?: "Error"
            } finally {
                translating = false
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
        val windowStart = (anchor - 2).coerceAtLeast(0)
        val windowEnd = anchor + 40
        val immediate = ArrayList<Int>()
        val after = ArrayList<Int>()
        val before = ArrayList<Int>()
        for (idx in pending) {
            when {
                idx in windowStart..windowEnd -> immediate += idx
                idx > windowEnd -> after += idx
                else -> before += idx
            }
        }
        return immediate + after + before
    }

    private fun isTraditionalCode(code: String): Boolean {
        val n = code.trim().lowercase()
        return n == "zh-tw" || n == "zh-hk" || n == "zh-mo" || n.contains("hant")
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
    isPaged: Boolean,
): NovelTranslationController {
    val scope = rememberCoroutineScope()
    val localeTag = LocalLocale.current.platformLocale.toLanguageTag()
    val controller = remember(
        novelId,
        sourceBlocks.size,
        novelLanguage,
        service,
        config?.provider,
        config?.targetLanguage,
        config?.novelEngine,
        config?.titleEngine,
        config?.translateNovelTitle,
        config?.llmBaseUrl,
        config?.llmModel,
        config?.llmSystemPrompt,
        config?.llmApiKey,
        localeTag,
    ) {
        NovelTranslationController(
            title = title,
            sourceBlocks = sourceBlocks,
            novelLanguage = novelLanguage,
            service = service,
            config = config,
            appLocaleTag = localeTag,
            scope = scope,
        )
    }
    LaunchedEffect(controller, isPaged) {
        controller.setPaged(isPaged)
    }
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

internal fun blockProseText(block: NovelBlock): String? = when (block) {
    is NovelBlock.Chapter -> block.title.takeIf { it.isNotBlank() }
    is NovelBlock.Paragraph -> {
        val hasProseSpan = block.spans.isEmpty() || block.spans.any {
            it is NovelSpan.Text || it is NovelSpan.Ruby || it is NovelSpan.EmphasisMark
        }
        if (hasProseSpan && block.text.isNotBlank()) block.text else null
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
        when (block) {
            is NovelBlock.Chapter -> {
                val combined = when (mode) {
                    NovelTranslationMode.TRANSLATED -> translated
                    NovelTranslationMode.BILINGUAL -> "${block.title}\n$translated"
                    NovelTranslationMode.OFF -> block.title
                }
                NovelBlock.Chapter(combined)
            }
            is NovelBlock.Paragraph -> {
                val combined = when (mode) {
                    NovelTranslationMode.TRANSLATED -> translated
                    NovelTranslationMode.BILINGUAL -> "${block.text}\n$translated"
                    NovelTranslationMode.OFF -> block.text
                }
                block.copy(
                    text = combined,
                    spans = listOf(NovelSpan.Text(combined)),
                )
            }
            is NovelBlock.Image, NovelBlock.PageBreak -> block
        }
    }
}
