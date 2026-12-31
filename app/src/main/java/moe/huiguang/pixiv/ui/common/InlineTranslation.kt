/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiColor
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.OfficialTextTranslation
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationProvider
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.net.TranslationTargetLanguage
import moe.huiguang.pixiv.data.net.TranslationTokenProtector
import moe.huiguang.pixiv.data.net.sanitizeUserFacingError
import moe.huiguang.pixiv.design.components.GlowChip
import moe.huiguang.pixiv.design.components.softClickable

/** Provenance of the currently resolved translation text. */
internal enum class TranslationOrigin {
    NONE,
    PIXIV_MANUAL,
    PIXIV_AUTO,
    SERVICE,
}

internal fun resolveUsableOfficialTranslation(
    sourceText: String,
    official: OfficialTextTranslation?,
    config: TranslationConfig?,
): OfficialTextTranslation? {
    if (official == null || sourceText.isBlank()) return null
    val trimmed = official.text.trim()
    if (trimmed.isEmpty()) return null
    if (normalizeComparableText(trimmed) == normalizeComparableText(sourceText)) return null
    if (official.isManual) return official.copy(text = trimmed)
    return if (config?.preferPixivOfficial != false) official.copy(text = trimmed) else null
}

private fun normalizeComparableText(raw: String): String =
    raw.trim().replace(Regex("""\s+"""), " ").lowercase()

@Stable
internal class InlineTranslationController(
    private val sourceText: String,
    private val service: TranslationService?,
    private val config: TranslationConfig?,
    private val appLocaleTag: String,
    private val scope: CoroutineScope,
    private val ignoredTokens: Set<String> = emptySet(),
    private val translationScope: TranslationScope = TranslationScope.CAPTION,
    private val isTagName: Boolean = false,
    private val officialTranslation: OfficialTextTranslation? = null,
    private val protectUrls: Boolean = false,
    private val protectedInputOverride: String? = null,
    private val restoreOverride: ((String) -> String)? = null,
) {
    private var effectiveConfig: TranslationConfig? = config?.forScope(translationScope)

    val resolvedTargetCode: String = TranslationTargetLanguage.resolveGoogleCode(
        target = effectiveConfig?.targetLanguage ?: TranslationTargetLanguage.FOLLOW_APP,
        appLocaleTag = appLocaleTag,
    )

    private val usableOfficial: OfficialTextTranslation? =
        resolveUsableOfficialTranslation(sourceText, officialTranslation, effectiveConfig)

    private val serviceNeedsTranslation: Boolean =
        service != null &&
            effectiveConfig?.isEnabled == true &&
            sourceText.isNotBlank() &&
            TranslationService.needsTranslation(sourceText, resolvedTargetCode, ignoredTokens)

    val hasOfficialTranslation: Boolean
        get() = usableOfficial != null

    val isOfficialManual: Boolean
        get() = usableOfficial?.isManual == true

    val needsTranslation: Boolean
        get() = when {
            usableOfficial?.isManual == true -> true
            usableOfficial != null -> effectiveConfig?.let { it.isEnabled && it.preferPixivOfficial } == true
            else -> serviceNeedsTranslation
        }

    var loading by mutableStateOf(false)
        private set
    var translatedText by mutableStateOf(usableOfficial?.text)
        private set
    var origin by mutableStateOf(
        when {
            usableOfficial == null -> TranslationOrigin.NONE
            usableOfficial.isManual -> TranslationOrigin.PIXIV_MANUAL
            else -> TranslationOrigin.PIXIV_AUTO
        },
    )
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var showingTranslated by mutableStateOf(
        usableOfficial != null && (
            usableOfficial.isManual ||
                (effectiveConfig?.let { it.isAutoTranslateReady && it.preferPixivOfficial } == true)
            ),
    )
        private set

    private var job: Job? = null
    private var autoTriggered = false

    val available: Boolean
        get() = needsTranslation

    val isAutoTranslate: Boolean
        get() = effectiveConfig?.isAutoTranslateReady == true

    fun triggerAutoTranslateIfNeeded() {
        if (autoTriggered || !available) return
        val official = usableOfficial
        if (official != null) {
            if (official.isManual || (effectiveConfig?.let { it.isAutoTranslateReady && it.preferPixivOfficial } == true)) {
                autoTriggered = true
                translatedText = official.text
                origin = if (official.isManual) TranslationOrigin.PIXIV_MANUAL else TranslationOrigin.PIXIV_AUTO
                showingTranslated = true
            }
            return
        }
        if (effectiveConfig?.isAutoTranslateReady != true || loading || translatedText != null) {
            return
        }
        autoTriggered = true
        runTranslate()
    }

    fun reconnect(next: TranslationConfig?) {
        if (next == effectiveConfig) return
        effectiveConfig = next
        if (loading) {
            job?.cancel()
            loading = false
            runTranslate()
        }
    }

    fun dispose() { job?.cancel() }

    fun toggle() {
        if (!available || loading) return
        if (translatedText != null) {
            showingTranslated = !showingTranslated
            return
        }
        runTranslate()
    }

    private fun runTranslate() {
        val official = usableOfficial
        if (official != null) {
            translatedText = official.text
            origin = if (official.isManual) TranslationOrigin.PIXIV_MANUAL else TranslationOrigin.PIXIV_AUTO
            showingTranslated = true
            return
        }
        val svc = service ?: return
        val cfg = effectiveConfig ?: return
        if (!cfg.isEnabled || sourceText.isBlank() || loading) return
        loading = true
        errorMessage = null
        job?.cancel()
        job = scope.launch {
            try {
                val (requestText, restoreFn) = when {
                    protectedInputOverride != null && restoreOverride != null -> {
                        protectedInputOverride to restoreOverride
                    }
                    translationScope == TranslationScope.COMMENT -> {
                        val p = TranslationTokenProtector.protectCommentTokens(sourceText, ignoredTokens)
                        p.protectedText to { out: String -> TranslationTokenProtector.restore(out, p.tokens) }
                    }
                    protectUrls || ignoredTokens.isNotEmpty() -> {
                        val p = TranslationTokenProtector.protectUrlsAndTokens(
                            text = sourceText,
                            exactTokens = ignoredTokens,
                        )
                        p.protectedText to { out: String -> TranslationTokenProtector.restore(out, p.tokens) }
                    }
                    else -> sourceText to { out: String -> out }
                }
                val result = svc.translate(
                    text = requestText,
                    config = cfg,
                    appLocaleTag = appLocaleTag,
                    isTagName = isTagName,
                )
                translatedText = restoreFn(result.translatedText)
                origin = TranslationOrigin.SERVICE
                showingTranslated = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                errorMessage = sanitizeUserFacingError(e.message, "Error")
            } finally {
                if (job == coroutineContext[Job]) loading = false
            }
        }
    }
}

@Composable
internal fun rememberInlineTranslation(
    sourceText: String,
    service: TranslationService?,
    config: TranslationConfig?,
    ignoredTokens: Set<String> = emptySet(),
    translationScope: TranslationScope = TranslationScope.CAPTION,
    isTagName: Boolean = false,
    officialTranslation: OfficialTextTranslation? = null,
    protectUrls: Boolean = false,
    protectedInputOverride: String? = null,
    restoreOverride: ((String) -> String)? = null,
): InlineTranslationController {
    val scope = rememberCoroutineScope()
    val localeTag = LocalLocale.current.platformLocale.toLanguageTag()
    val content = config?.copy(llmBaseUrl = "", llmModel = "", llmApiKey = "")
    val controller = remember(
        sourceText,
        service,
        content,
        config?.isCustomLlmReady,
        localeTag,
        ignoredTokens,
        translationScope,
        isTagName,
        officialTranslation,
        protectUrls,
        protectedInputOverride,
    ) {
        InlineTranslationController(
            sourceText = sourceText,
            service = service,
            config = config,
            appLocaleTag = localeTag,
            scope = scope,
            ignoredTokens = ignoredTokens,
            translationScope = translationScope,
            isTagName = isTagName,
            officialTranslation = officialTranslation,
            protectUrls = protectUrls,
            protectedInputOverride = protectedInputOverride,
            restoreOverride = restoreOverride,
        )
    }
    androidx.compose.runtime.DisposableEffect(controller) { onDispose { controller.dispose() } }
    LaunchedEffect(controller, config) { controller.reconnect(config?.forScope(translationScope)) }
    LaunchedEffect(controller, config?.isAutoTranslateReady) {
        if (config?.isAutoTranslateReady == true && controller.available) {
            controller.triggerAutoTranslateIfNeeded()
        }
    }
    return controller
}

@Composable
internal fun rememberTranslatedNovelTitle(
    title: String,
    service: TranslationService?,
    config: TranslationConfig?,
    officialTitle: OfficialTextTranslation? = null,
): String {
    val localeTag = LocalLocale.current.platformLocale.toLanguageTag()
    val titleConfig = remember(config) { config?.forScope(TranslationScope.TITLE) }
    val usableOfficial = remember(title, officialTitle, titleConfig) {
        resolveUsableOfficialTranslation(title, officialTitle, titleConfig)
    }
    val targetCode = remember(titleConfig?.targetLanguage, localeTag) {
        TranslationTargetLanguage.resolveGoogleCode(
            target = titleConfig?.targetLanguage ?: TranslationTargetLanguage.FOLLOW_APP,
            appLocaleTag = localeTag,
        )
    }
    val useOfficial = usableOfficial != null && (
        usableOfficial.isManual ||
            (titleConfig?.isEnabled == true && titleConfig.preferPixivOfficial)
        )
    val shouldRun =
        !useOfficial &&
            service != null &&
            config?.shouldTranslateNovelTitle == true &&
            titleConfig?.isEnabled == true &&
            title.isNotBlank() &&
            TranslationService.needsTranslation(title, targetCode)
    var translated by remember(title, service, titleConfig, localeTag, shouldRun) {
        mutableStateOf<String?>(null)
    }
    LaunchedEffect(title, service, titleConfig, localeTag, shouldRun) {
        if (!shouldRun) return@LaunchedEffect
        val result = runCatching {
            service.translate(
                text = title,
                config = titleConfig,
                appLocaleTag = localeTag,
                useCache = true,
            ).translatedText
        }.getOrNull()
        if (!result.isNullOrBlank()) {
            translated = result
        }
    }
    return when {
        useOfficial -> usableOfficial.text
        shouldRun && !translated.isNullOrBlank() -> translated.orEmpty()
        else -> title
    }
}

@Composable
internal fun rememberTranslatedWorkTitle(
    title: String,
    officialTitle: OfficialTextTranslation?,
    config: TranslationConfig?,
): Pair<String, TranslationOrigin> {
    val usableOfficial = remember(title, officialTitle, config) {
        resolveUsableOfficialTranslation(title, officialTitle, config)
    }
    if (usableOfficial == null) return title to TranslationOrigin.NONE
    return when {
        usableOfficial.isManual -> usableOfficial.text to TranslationOrigin.PIXIV_MANUAL
        config?.isEnabled == true && config.preferPixivOfficial ->
            usableOfficial.text to TranslationOrigin.PIXIV_AUTO
        else -> title to TranslationOrigin.NONE
    }
}

internal fun isPixivisionTranslationEnabled(
    appLocaleTag: String,
    config: TranslationConfig?,
): Boolean {
    if (config == null || !config.isEnabled) return false
    val normalizedLocale = appLocaleTag.trim().lowercase()
    if (normalizedLocale.startsWith("ar")) return true
    return TranslationTargetLanguage.resolveGoogleCode(
        target = config.targetLanguage,
        appLocaleTag = appLocaleTag,
    ) == "ar"
}

internal fun pixivisionTitleTranslationConfig(config: TranslationConfig?): TranslationConfig? {
    if (config == null || !config.isEnabled) return null
    val effectiveTitleEngine = if (config.resolveProvider(TranslationScope.TITLE) != TranslationProvider.OFF) {
        config.titleEngine
    } else {
        config.captionEngine
    }
    return config.copy(titleEngine = effectiveTitleEngine)
}

@Composable
internal fun rememberTranslatedPixivisionCardTitle(
    title: String,
    service: TranslationService?,
    config: TranslationConfig?,
): String {
    val localeTag = LocalLocale.current.platformLocale.toLanguageTag()
    val enabled = remember(localeTag, config) {
        isPixivisionTranslationEnabled(localeTag, config)
    }
    val titleConfig = remember(enabled, config) {
        if (enabled) pixivisionTitleTranslationConfig(config)?.forScope(TranslationScope.TITLE) else null
    }
    val targetCode = remember(titleConfig?.targetLanguage, localeTag) {
        TranslationTargetLanguage.resolveGoogleCode(
            target = titleConfig?.targetLanguage ?: TranslationTargetLanguage.FOLLOW_APP,
            appLocaleTag = localeTag,
        )
    }
    val shouldRun =
        enabled &&
            service != null &&
            config?.isAutoTranslateReady == true &&
            titleConfig?.isEnabled == true &&
            title.isNotBlank() &&
            TranslationService.needsTranslation(title, targetCode)
    var translated by remember(title, service, titleConfig, localeTag, shouldRun) {
        mutableStateOf<String?>(null)
    }
    LaunchedEffect(title, service, titleConfig, localeTag, shouldRun) {
        if (!shouldRun) return@LaunchedEffect
        val result = runCatching {
            service.translate(
                text = title,
                config = titleConfig,
                appLocaleTag = localeTag,
                useCache = true,
            ).translatedText
        }.getOrNull()
        if (!result.isNullOrBlank()) {
            translated = result
        }
    }
    return if (shouldRun && !translated.isNullOrBlank()) translated.orEmpty() else title
}

@Composable
internal fun translationActionLabel(controller: InlineTranslationController): String = when {
    controller.loading -> stringResource(R.string.translation_loading)
    controller.showingTranslated -> stringResource(R.string.translation_show_original)
    controller.errorMessage != null -> stringResource(R.string.translation_retry)
    else -> stringResource(R.string.translation_action)
}

@Composable
internal fun resolvedTranslationTargetLabel(targetCode: String): String = when (targetCode.trim().lowercase()) {
    "zh-tw" -> stringResource(R.string.settings_language_hk)
    "en" -> stringResource(R.string.settings_language_en)
    "ja" -> stringResource(R.string.settings_language_ja)
    "ar" -> stringResource(R.string.settings_language_ar)
    else -> stringResource(R.string.settings_language_zh)
}

@Composable
internal fun TranslationActionPill(
    label: String,
    containerColor: Color,
    textColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val dark = CouiTheme.isDark
    Box(
        modifier = modifier
            .clip(CouiCapsuleShape)
            .background(containerColor)
            .softClickable(
                dark = dark,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            kind = CouiTextKind.GroupFooter,
            color = textColor,
            maxLines = 1,
        )
    }
}

@Composable
internal fun TranslationPillButton(
    controller: InlineTranslationController,
    containerColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
) {
    if (!controller.available) return
    TranslationActionPill(
        label = translationActionLabel(controller),
        containerColor = containerColor,
        textColor = textColor,
        enabled = !controller.loading,
        onClick = controller::toggle,
        modifier = modifier,
    )
}

@Composable
internal fun translationOriginStatusText(
    origin: TranslationOrigin,
    targetCode: String,
    automatic: Boolean = false,
): String = when (origin) {
    TranslationOrigin.PIXIV_MANUAL -> stringResource(R.string.translation_source_author)
    TranslationOrigin.PIXIV_AUTO -> stringResource(R.string.translation_source_pixiv)
    else -> {
        val targetLabel = resolvedTranslationTargetLabel(targetCode)
        stringResource(
            if (automatic) R.string.translation_auto_translated_to else R.string.translation_translated_to,
            targetLabel,
        )
    }
}

@Composable
internal fun TranslatedStatusNote(
    controller: InlineTranslationController,
    summaryColor: Color,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Start,
    automatic: Boolean = false,
) {
    Text(
        text = translationOriginStatusText(controller.origin, controller.resolvedTargetCode, automatic),
        kind = CouiTextKind.GroupFooter,
        color = summaryColor,
        textAlign = textAlign,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(CouiCapsuleShape)
            .softClickable(role = Role.Button, onClick = controller::toggle)
            .padding(horizontal = if (automatic) 0.dp else 4.dp, vertical = 4.dp),
    )
}

@Composable
internal fun TranslationGlowChip(
    controller: InlineTranslationController,
    backdrop: CouiBackdrop,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    // Use CouiFabDefaults-compatible neutral gray accent with default white text (textColor = null)
    // so GlowChip omits the secondary contour border and matches the Expand chip's blur, sheen,
    // backdrop sampling, and caustic shadow parity exactly.
    GlowChip(
        text = translationActionLabel(controller),
        selected = false,
        colored = if (dark) Color(0xFF666666) else CouiColor.Day.GRAY,
        onClick = { if (!controller.loading) controller.toggle() },
        backdrop = backdrop,
        dark = dark,
        modifier = modifier,
    )
}

@Composable
internal fun TagTranslationAction(
    controller: InlineTranslationController,
    backdrop: CouiBackdrop? = null,
) {
    if (!controller.available) return
    val colors = CouiPageDefaults.themeColors()
    val dark = CouiTheme.isDark
    when {
        controller.isAutoTranslate && controller.showingTranslated && !controller.translatedText.isNullOrBlank() ->
            TranslatedStatusNote(controller, colors.summary, automatic = true)
        controller.isAutoTranslate && controller.loading -> Text(
            text = translationActionLabel(controller),
            kind = CouiTextKind.GroupFooter,
            color = colors.summary,
        )
        backdrop != null -> TranslationGlowChip(controller, backdrop, dark)
        else -> TranslationPillButton(
            controller = controller,
            containerColor = colors.accent.copy(alpha = if (dark) 0.22f else 0.12f),
            textColor = colors.accent,
        )
    }
}

/** Display mode for work detail tag chips. */
internal enum class WorkTagDisplayMode {
    ORIGINAL,
    TRANSLATED,
    BILINGUAL,
    ;

    fun next(): WorkTagDisplayMode = when (this) {
        BILINGUAL -> TRANSLATED
        TRANSLATED -> ORIGINAL
        ORIGINAL -> BILINGUAL
    }
}

@Composable
internal fun WorkTagsHeader(
    displayMode: WorkTagDisplayMode,
    onDisplayModeChange: (WorkTagDisplayMode) -> Unit,
    hasAnyTranslation: Boolean,
    showTranslateButton: Boolean,
    translateLabel: String,
    translating: Boolean,
    onTranslateTags: () -> Unit,
    horizontalPadding: Dp,
) {
    val colors = CouiPageDefaults.themeColors()
    val dark = CouiTheme.isDark
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(R.string.detail_tags),
            kind = CouiTextKind.GroupTitle,
            color = colors.summary,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (hasAnyTranslation) {
                val modeLabelRes = when (displayMode) {
                    WorkTagDisplayMode.ORIGINAL -> R.string.tag_view_original
                    WorkTagDisplayMode.TRANSLATED -> R.string.tag_view_translated
                    WorkTagDisplayMode.BILINGUAL -> R.string.tag_view_bilingual
                }
                Box(
                    modifier = Modifier
                        .clip(CouiCapsuleShape)
                        .softClickable(
                            dark = dark,
                            role = Role.Button,
                            onClick = { onDisplayModeChange(displayMode.next()) },
                        )
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(modeLabelRes),
                        kind = CouiTextKind.GroupFooter,
                        color = colors.accent,
                        maxLines = 1,
                    )
                }
            }
            if (showTranslateButton) {
                TranslationActionPill(
                    label = translateLabel,
                    containerColor = colors.accent.copy(alpha = if (dark) 0.22f else 0.12f),
                    textColor = colors.accent,
                    enabled = !translating,
                    onClick = onTranslateTags,
                )
            }
        }
    }
}
