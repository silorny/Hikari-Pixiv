/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import moe.huiguang.pixiv.design.components.NavigationItem
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.design.components.rememberControlAnchor
import moe.huiguang.pixiv.design.components.artworkSource
import moe.huiguang.pixiv.design.components.withMotion
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import moe.huiguang.pixiv.data.store.TranslationProfile
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.CouiSingleChoiceItem
import com.itos.coui.dialog.Dialog
import com.itos.coui.dialog.SingleChoiceDialog
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.layout.rememberCouiImeInsets
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.textfield.TextField
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.net.LlmProviderPreset
import moe.huiguang.pixiv.data.net.TranslationProvider
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.net.TranslationTargetLanguage
import moe.huiguang.pixiv.data.net.isLocalNetworkPermissionRequired
import moe.huiguang.pixiv.data.net.sanitizeUserFacingError
import moe.huiguang.pixiv.permission.LocalNetworkPermission
import moe.huiguang.pixiv.permission.rememberLocalNetworkPermissionController
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.WindowWidthTier
import moe.huiguang.pixiv.design.components.MenuSettingItem
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.SwitchSettingItem
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.rememberWindowWidthTier
import moe.huiguang.pixiv.ui.common.SecondaryTopBar
import moe.huiguang.pixiv.ui.common.SecureWindowEffect

/**
 * Secondary subpage (`设置 -> 翻译服务`) configuring translation enablement,
 * target language, per-content engine routing, novel title translation, and
 * OpenAI-compatible custom LLM API parameters.
 */
@Composable
fun TranslationSettingsScreen(
    settings: SettingsStore,
    translation: TranslationService,
    onBack: () -> Unit,
    managing: Boolean,
    editorId: String?,
    onManage: () -> Unit,
    onEdit: (String) -> Unit,
    customizingScopes: Boolean = false,
    onOpenContentScopes: () -> Unit = {},
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val backdrop = rememberCouiBackdrop()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val editing = editorId != null
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current
    val localeTag = LocalLocale.current.platformLocale.toLanguageTag()
    val lanPermission = rememberLocalNetworkPermissionController(windowBackdrop = windowBackdrop)
    val isLargeScreen = rememberWindowWidthTier() != WindowWidthTier.Compact
    val state by settings.state.collectAsState()
    val enabled = state.translationConfig.isEnabled
    val llmReady = state.translationConfig.isCustomLlmReady

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var presetDialogVisible by rememberSaveable { mutableStateOf(false) }
    var modelsDialogVisible by remember { mutableStateOf(false) }
    var clearCacheDialogVisible by rememberSaveable { mutableStateOf(false) }
    var cacheStats by remember(translation) { mutableStateOf(translation.cacheStats()) }
    var fetchingModels by remember { mutableStateOf(false) }
    var fetchedModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var modelsErrorText by remember { mutableStateOf<String?>(null) }
    // Keep password visibility strictly in transient memory (never rememberSaveable).
    var showApiKey by remember { mutableStateOf(false) }
    SecureWindowEffect(active = showApiKey)

    val profiles = state.translationProfiles
    val active = profiles.firstOrNull { it.id == state.activeProfileId }
    val empty = TranslationProfile("", "", "", "", "")
    var draft by remember(editorId) { mutableStateOf(profiles.firstOrNull { it.id == editorId } ?: empty) }
    var deleting by remember { mutableStateOf<TranslationProfile?>(null) }
    var profileError by remember { mutableStateOf(false) }
    var globalPrompt by remember(state.translationLlmPrompt) { mutableStateOf(state.translationLlmPrompt) }
    val draftConfig = state.translationConfig.copy(llmBaseUrl = draft.baseUrl.trim(), llmModel = draft.model.trim(),
        llmApiKey = draft.apiKey.trim())
    val duplicateName = profiles.any { it.id != draft.id && it.name.equals(draft.name.trim(), ignoreCase = true) }
    val canSave = draft.name.isNotBlank() && !duplicateName && draftConfig.isCustomLlmReady
    var modelJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var testJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var testing by remember { mutableStateOf(false) }
    var testResultText by remember { mutableStateOf<String?>(null) }
    var testErrorText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(draftConfig, editing) {
        modelJob?.cancel()
        testJob?.cancel()
        fetchingModels = false
        testing = false
        modelsDialogVisible = false
        // COUI validates the list throughout its exit animation. Replace it only on a successful fetch.
        modelsErrorText = null
        testResultText = null
        testErrorText = null
        profileError = false
    }
    LaunchedEffect(active, draft.baseUrl) { showApiKey = false }

    val targetLabel = when (state.translationTargetLanguage) {
        TranslationTargetLanguage.FOLLOW_APP -> stringResource(R.string.translation_target_follow_app)
        TranslationTargetLanguage.ZH_CN -> stringResource(R.string.settings_language_zh)
        TranslationTargetLanguage.ZH_TW -> stringResource(R.string.settings_language_hk)
        TranslationTargetLanguage.EN -> stringResource(R.string.settings_language_en)
        TranslationTargetLanguage.JA -> stringResource(R.string.settings_language_ja)
        TranslationTargetLanguage.AR -> stringResource(R.string.settings_language_ar)
    }

    @Composable
    fun engineLabel(engine: TranslationProvider): String = when (engine) {
        TranslationProvider.OFF -> stringResource(R.string.translation_provider_off)
        TranslationProvider.GOOGLE -> stringResource(R.string.translation_provider_google)
        TranslationProvider.CUSTOM_LLM -> {
            if (llmReady) {
                stringResource(R.string.translation_provider_llm)
            } else {
                stringResource(R.string.translation_engine_llm_unconfigured)
            }
        }
    }

    @Composable
    fun profileRow(profile: TranslationProfile) {
        Item(
            onClick = touchAction {
                val ok = settings.selectProfile(profile.id)
                profileError = !ok
                if (ok) {
                    if (managing) {
                        lanPermission.ensurePromptIfNeeded(profile.baseUrl) { onBack() }
                    } else {
                        lanPermission.ensurePromptIfNeeded(profile.baseUrl)
                    }
                }
            },
            summary = { Text(text = profile.model, kind = CouiTextKind.ItemSummary, color = colors.summary, maxLines = 1) },
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (profile.id == active?.id) {
                        Icon(imageVector = LucideThin.Check, contentDescription = stringResource(R.string.profile_current),
                            tint = if (dark) Color(0xFF56D58F) else Color(0xFF138448), modifier = Modifier.size(22.dp))
                    }
                    if (managing) {
                        val editAnchor = rememberControlAnchor(profile.id, 12.dp)
                        Text(text = stringResource(R.string.profile_edit), kind = CouiTextKind.ItemValue, color = colors.accent,
                            modifier = Modifier.artworkSource(editAnchor).softClickable(role = Role.Button) {
                                editAnchor.withMotion { onEdit(profile.id) }
                            }.padding(10.dp))
                        Text(text = stringResource(R.string.profile_delete), kind = CouiTextKind.ItemValue,
                            color = CouiDialogDefaults.colors(dark).destructive,
                            modifier = Modifier.softClickable(role = Role.Button) { deleting = profile }.padding(10.dp))
                    }
                }
            },
        ) {
            Text(text = profile.name, kind = CouiTextKind.ItemTitle, color = colors.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(rememberCouiImeInsets()),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .couiVerticalScroll(scroll, overscrollEffect = overscroll)
                    .padding(top = statusTop + 56.dp + 8.dp, bottom = navBottom + 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier
                        .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                        .fillMaxWidth(),
                ) {
                    if (managing && !editing) {
                        Group(title = stringResource(R.string.profile_manage)) {
                            if (profiles.isEmpty()) {
                                NavigationItem(onClick = { onEdit("") }, trailing = { NextChevron() }) {
                                    Text(text = stringResource(R.string.profile_add), kind = CouiTextKind.ItemTitle, color = colors.accent)
                                }
                            }
                            profiles.forEachIndexed { index, profile ->
                                if (index > 0) Divider()
                                profileRow(profile)
                            }
                        }
                    } else if (customizingScopes && !editing) {
                        val engineOffLabel = stringResource(R.string.translation_provider_off)
                        val engineGoogleLabel = stringResource(R.string.translation_provider_google)
                        val engineLlmLabel = stringResource(R.string.translation_provider_llm)
                        fun engineMenuItems(selectedEngine: TranslationProvider): List<CouiMenuItem<TranslationProvider>> =
                            listOf(
                                CouiMenuItem(
                                    value = TranslationProvider.OFF,
                                    text = engineOffLabel,
                                    selected = selectedEngine == TranslationProvider.OFF,
                                ),
                                CouiMenuItem(
                                    value = TranslationProvider.GOOGLE,
                                    text = engineGoogleLabel,
                                    selected = selectedEngine == TranslationProvider.GOOGLE,
                                ),
                                CouiMenuItem(
                                    value = TranslationProvider.CUSTOM_LLM,
                                    text = engineLlmLabel,
                                    selected = selectedEngine == TranslationProvider.CUSTOM_LLM,
                                ),
                            )

                        @Composable
                        fun engineSetting(title: Int, scope: TranslationScope, engine: TranslationProvider) {
                            MenuSettingItem(
                                title = stringResource(title),
                                valueText = engineLabel(engine),
                                items = engineMenuItems(engine),
                                first = scope == TranslationScope.NOVEL_BODY,
                                last = scope == TranslationScope.COMMENT,
                                onSelect = { selected ->
                                    settings.setTranslationEngine(scope, selected)
                                    if (scope == TranslationScope.TITLE) {
                                        settings.setTranslateNovelTitle(selected != TranslationProvider.OFF)
                                    }
                                },
                            )
                        }

                        Group(title = stringResource(R.string.translation_content_group)) {
                            engineSetting(R.string.translation_scope_novel, TranslationScope.NOVEL_BODY, state.translationNovelEngine)
                            Divider()
                            engineSetting(
                                R.string.translation_scope_title,
                                TranslationScope.TITLE,
                                if (state.translateNovelTitle) state.translationTitleEngine else TranslationProvider.OFF,
                            )
                            Divider()
                            engineSetting(R.string.translation_scope_caption, TranslationScope.CAPTION, state.translationCaptionEngine)
                            Divider()
                            engineSetting(R.string.translation_scope_series, TranslationScope.SERIES, state.translationSeriesEngine)
                            Divider()
                            engineSetting(R.string.translation_scope_author, TranslationScope.AUTHOR, state.translationAuthorEngine)
                            Divider()
                            engineSetting(R.string.translation_scope_tag, TranslationScope.TAG, state.translationTagEngine)
                            Divider()
                            engineSetting(R.string.translation_scope_pixpedia, TranslationScope.PIXPEDIA, state.translationPixpediaEngine)
                            Divider()
                            engineSetting(R.string.translation_scope_comment, TranslationScope.COMMENT, state.translationCommentEngine)
                        }
                    } else if (!editing) {
                        Group(
                            title = stringResource(R.string.settings_translation_title),
                            footer = stringResource(R.string.translation_privacy_footer),
                        ) {
                            SwitchSettingItem(
                                title = stringResource(R.string.translation_enable_title),
                                summary = stringResource(R.string.translation_enable_summary),
                                checked = enabled,
                                onCheckedChange = { checked ->
                                    val next = when {
                                        !checked -> TranslationProvider.OFF
                                        state.translationConfig.isCustomLlmReady -> TranslationProvider.CUSTOM_LLM
                                        else -> TranslationProvider.GOOGLE
                                    }
                                    settings.setTranslationProvider(next)
                                    testResultText = null
                                    testErrorText = null
                                },
                            )
                            if (enabled) {
                                Divider()
                                val targetMenuItems = listOf(
                                    CouiMenuItem(
                                        value = TranslationTargetLanguage.FOLLOW_APP,
                                        text = stringResource(R.string.translation_target_follow_app),
                                        selected = state.translationTargetLanguage == TranslationTargetLanguage.FOLLOW_APP,
                                    ),
                                    CouiMenuItem(
                                        value = TranslationTargetLanguage.ZH_CN,
                                        text = stringResource(R.string.settings_language_zh),
                                        selected = state.translationTargetLanguage == TranslationTargetLanguage.ZH_CN,
                                    ),
                                    CouiMenuItem(
                                        value = TranslationTargetLanguage.ZH_TW,
                                        text = stringResource(R.string.settings_language_hk),
                                        selected = state.translationTargetLanguage == TranslationTargetLanguage.ZH_TW,
                                    ),
                                    CouiMenuItem(
                                        value = TranslationTargetLanguage.EN,
                                        text = stringResource(R.string.settings_language_en),
                                        selected = state.translationTargetLanguage == TranslationTargetLanguage.EN,
                                    ),
                                    CouiMenuItem(
                                        value = TranslationTargetLanguage.JA,
                                        text = stringResource(R.string.settings_language_ja),
                                        selected = state.translationTargetLanguage == TranslationTargetLanguage.JA,
                                    ),
                                    CouiMenuItem(
                                        value = TranslationTargetLanguage.AR,
                                        text = stringResource(R.string.settings_language_ar),
                                        selected = state.translationTargetLanguage == TranslationTargetLanguage.AR,
                                    ),
                                )
                                MenuSettingItem(
                                    title = stringResource(R.string.translation_target_title),
                                    valueText = targetLabel,
                                    items = targetMenuItems,
                                    first = true,
                                    onSelect = { selected ->
                                        settings.setTranslationTargetLanguage(selected)
                                    },
                                )
                                Divider()
                                SwitchSettingItem(
                                    title = stringResource(R.string.translation_prefer_official_title),
                                    summary = stringResource(R.string.translation_prefer_official_summary),
                                    checked = state.preferPixivOfficialTranslation,
                                    onCheckedChange = settings::setPreferPixivOfficialTranslation,
                                )
                                Divider()
                                SwitchSettingItem(
                                    title = stringResource(R.string.settings_auto_translate),
                                    summary = stringResource(R.string.settings_auto_translate_summary),
                                    checked = state.autoTranslate,
                                    onCheckedChange = { settings.setAutoTranslate(it) },
                                )
                                Divider()
                                val fallbackLabels = mapOf(
                                    TranslationProvider.OFF to stringResource(R.string.translation_fallback_none),
                                    TranslationProvider.GOOGLE to stringResource(R.string.translation_provider_google),
                                    TranslationProvider.CUSTOM_LLM to stringResource(R.string.translation_fallback_llm),
                                )
                                MenuSettingItem(
                                    title = stringResource(R.string.translation_fallback),
                                    valueText = fallbackLabels.getValue(state.translationFallback),
                                    summary = stringResource(R.string.translation_fallback_hint),
                                    last = true,
                                    items = fallbackLabels.map { (provider, label) ->
                                        CouiMenuItem(value = provider, text = label, selected = provider == state.translationFallback)
                                    },
                                    onSelect = settings::setTranslationFallback,
                                )
                            }
                        }

                        if (enabled) {
                            val activeScopesCount = listOf(
                                state.translationNovelEngine,
                                if (state.translateNovelTitle) state.translationTitleEngine else TranslationProvider.OFF,
                                state.translationCaptionEngine,
                                state.translationSeriesEngine,
                                state.translationAuthorEngine,
                                state.translationTagEngine,
                                state.translationPixpediaEngine,
                                state.translationCommentEngine,
                            ).count { it != TranslationProvider.OFF }
                            Group {
                                NavigationItem(
                                    onClick = onOpenContentScopes,
                                    trailing = { NextChevron() },
                                    summary = {
                                        Text(
                                            text = stringResource(
                                                R.string.translation_custom_content_summary_fmt,
                                                activeScopesCount,
                                                TranslationScope.entries.size,
                                            ),
                                            kind = CouiTextKind.ItemSummary,
                                            color = colors.summary,
                                        )
                                    },
                                ) {
                                    Text(
                                        text = stringResource(R.string.translation_custom_content_title),
                                        kind = CouiTextKind.ItemTitle,
                                        color = colors.title,
                                    )
                                }
                            }

                            Group(title = stringResource(R.string.profile_select), footer = stringResource(R.string.profile_hint)) {
                                val quick = profiles.take(3).let { first ->
                                    if (active == null || active in first) first else first.take(2) + active
                                }
                                quick.forEach { profile ->
                                    profileRow(profile)
                                    Divider()
                                }
                                NavigationItem(onClick = onManage, trailing = { NextChevron() }) {
                                    Text(text = stringResource(R.string.profile_manage), kind = CouiTextKind.ItemTitle, color = colors.title)
                                }
                                Divider()
                                NavigationItem(onClick = { onEdit("") }, trailing = { NextChevron() }) {
                                    Text(text = stringResource(R.string.profile_add), kind = CouiTextKind.ItemTitle, color = colors.accent)
                                }
                            }
                            Group {
                                NavigationItem(onClick = { onEdit(active?.id.orEmpty()) }, trailing = { NextChevron() },
                                    summary = { Text(text = active?.name ?: stringResource(R.string.profile_empty),
                                        kind = CouiTextKind.ItemSummary, color = colors.summary) }) {
                                    Text(text = stringResource(R.string.translation_llm_group), kind = CouiTextKind.ItemTitle, color = colors.title)
                                }
                            }
                            Group(title = stringResource(R.string.profile_global_prompt)) {
                                TextField(
                                    value = globalPrompt,
                                    onValueChange = { globalPrompt = it },
                                    title = stringResource(R.string.translation_llm_prompt),
                                    placeholder = stringResource(R.string.translation_llm_prompt_hint),
                                    minLines = 2, maxLines = 6,
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                            Button(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                enabled = globalPrompt.trim() != state.translationLlmPrompt,
                                style = CouiButtonStyle.Secondary,
                                onClick = touchAction { settings.setTranslationLlmPrompt(globalPrompt) }) {
                                Text(text = stringResource(R.string.tag_save_name), kind = CouiTextKind.Button)
                            }
                        }
                    } else {
                        Group(
                            title = stringResource(R.string.translation_llm_group),
                            footer = stringResource(R.string.translation_llm_footer),
                        ) {
                            Column(Modifier.padding(vertical = 2.dp)) {
                                TextField(
                                    value = draft.name,
                                    onValueChange = { draft = draft.copy(name = it); profileError = false },
                                    title = stringResource(R.string.profile_name),
                                    minLines = 1, maxLines = 1,
                                )
                                if (duplicateName) {
                                    Text(text = stringResource(R.string.profile_duplicate), kind = CouiTextKind.GroupFooter,
                                        color = CouiDialogDefaults.colors(dark).destructive, modifier = Modifier.padding(horizontal = 16.dp))
                                }
                                Divider()
                                val matchedPreset = remember(draft.baseUrl) {
                                    LlmProviderPreset.matchByBaseUrl(draft.baseUrl)
                                }
                                Item(
                                    onClick = touchAction { presetDialogVisible = true },
                                    trailing = { NextChevron() },
                                    summary = {
                                        Text(
                                            text = matchedPreset?.label
                                                ?: stringResource(R.string.translation_llm_preset_custom),
                                            kind = CouiTextKind.ItemSummary,
                                            color = colors.summary,
                                        )
                                    },
                                ) {
                                    Text(
                                        text = stringResource(R.string.translation_llm_preset),
                                        kind = CouiTextKind.ItemTitle,
                                        color = colors.title,
                                    )
                                }
                                Divider()
                                TextField(
                                    value = draft.baseUrl,
                                    onValueChange = { draft = draft.copy(baseUrl = it, apiKey = if (it == draft.baseUrl) draft.apiKey else "") },
                                    title = stringResource(R.string.translation_llm_base_url),
                                    placeholder = "https://api.openai.com/v1",
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                    minLines = 1,
                                    maxLines = 1,
                                )
                                Divider()
                                TextField(
                                    value = draft.model,
                                    onValueChange = { draft = draft.copy(model = it) },
                                    title = stringResource(R.string.translation_llm_model),
                                    placeholder = "gpt-4o-mini",
                                    minLines = 1,
                                    maxLines = 1,
                                )
                                Divider()
                                val lanDeniedMsg = resources.getString(R.string.local_network_permission_error)
                                fun startFetchModels(allowPermissionRetry: Boolean = true) {
                                    if (fetchingModels) return
                                    lanPermission.runWithAccess(
                                        url = draft.baseUrl,
                                        onDenied = { modelsErrorText = lanDeniedMsg },
                                    ) {
                                        fetchingModels = true
                                        modelsErrorText = null
                                        val cfg = draftConfig
                                        modelJob = scope.launch {
                                            try {
                                                val list = translation.fetchModels(cfg)
                                                    .map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                                                if (list.isEmpty()) {
                                                    modelsErrorText = ""
                                                } else {
                                                    fetchedModels = list
                                                    modelsDialogVisible = true
                                                }
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (e: Throwable) {
                                                if (e.isLocalNetworkPermissionRequired()) {
                                                    if (allowPermissionRetry &&
                                                        LocalNetworkPermission.isRequiredOnDevice() &&
                                                        !LocalNetworkPermission.isGranted(context)
                                                    ) {
                                                        lanPermission.requestOnDemand(
                                                            onDenied = { modelsErrorText = lanDeniedMsg },
                                                        ) {
                                                            startFetchModels(allowPermissionRetry = false)
                                                        }
                                                    } else {
                                                        modelsErrorText = lanDeniedMsg
                                                    }
                                                } else {
                                                    modelsErrorText = TranslationService.redactSecret(
                                                        sanitizeUserFacingError(e.message, "Error"),
                                                        draft.apiKey.trim(),
                                                    )
                                                }
                                            } finally {
                                                fetchingModels = false
                                            }
                                        }
                                    }
                                }
                                Item(
                                    enabled = !fetchingModels,
                                    onClick = touchAction { startFetchModels() },
                                    trailing = { NextChevron() },
                                    summary = modelsErrorText?.let { err ->
                                        {
                                            Text(
                                                text = if (err.isEmpty()) {
                                                    stringResource(R.string.translation_llm_models_empty)
                                                } else {
                                                    stringResource(R.string.translation_llm_models_failed, err)
                                                },
                                                kind = CouiTextKind.ItemSummary,
                                                color = CouiDialogDefaults.colors(dark).destructive,
                                            )
                                        }
                                    },
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (fetchingModels) {
                                                R.string.translation_llm_fetching_models
                                            } else {
                                                R.string.translation_llm_fetch_models
                                            },
                                        ),
                                        kind = CouiTextKind.ItemTitle,
                                        color = colors.accent,
                                    )
                                }
                                Divider()
                                TextField(
                                    value = draft.apiKey,
                                    onValueChange = { draft = draft.copy(apiKey = it) },
                                    title = stringResource(R.string.translation_llm_api_key),
                                    placeholder = if (matchedPreset == null) {
                                        stringResource(R.string.translation_llm_api_key_optional_placeholder)
                                    } else {
                                        "sk-..."
                                    },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    minLines = 1,
                                    maxLines = 1,
                                    visualTransformation = if (showApiKey) {
                                        VisualTransformation.None
                                    } else {
                                        PasswordVisualTransformation()
                                    },
                                    trailing = {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .softClickable(role = Role.Button) {
                                                    showApiKey = !showApiKey
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Image(
                                                imageVector = if (showApiKey) LucideThin.EyeOff else LucideThin.Eye,
                                                contentDescription = stringResource(
                                                    if (showApiKey) R.string.translation_hide_key else R.string.translation_show_key,
                                                ),
                                                colorFilter = ColorFilter.tint(colors.summary),
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    },
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                modifier = Modifier.fillMaxWidth(),
                                enabled = canSave && draft != active,
                                style = CouiButtonStyle.Primary,
                                onClick = touchAction(HapticFeedbackType.Confirm) {
                                    val saved = settings.saveProfile(draft)
                                    profileError = !saved
                                    if (saved) {
                                        lanPermission.ensurePromptIfNeeded(draft.baseUrl) { onBack() }
                                    }
                                },
                            ) {
                                Text(text = stringResource(R.string.profile_save), kind = CouiTextKind.Button)
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                val lanDeniedMsg = resources.getString(R.string.local_network_permission_error)
                                fun startTestConnection(allowPermissionRetry: Boolean = true) {
                                    if (testing) return
                                    lanPermission.runWithAccess(
                                        url = draft.baseUrl,
                                        onDenied = { testErrorText = lanDeniedMsg },
                                    ) {
                                        testing = true
                                        testResultText = null
                                        testErrorText = null
                                        val testCfg = draftConfig.copy(provider = TranslationProvider.CUSTOM_LLM)
                                        testJob = scope.launch {
                                            try {
                                                val result = translation.testConnection(testCfg, localeTag)
                                                testResultText = result.translatedText
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (e: Throwable) {
                                                if (e.isLocalNetworkPermissionRequired()) {
                                                    if (allowPermissionRetry &&
                                                        LocalNetworkPermission.isRequiredOnDevice() &&
                                                        !LocalNetworkPermission.isGranted(context)
                                                    ) {
                                                        lanPermission.requestOnDemand(
                                                            onDenied = { testErrorText = lanDeniedMsg },
                                                        ) {
                                                            startTestConnection(allowPermissionRetry = false)
                                                        }
                                                    } else {
                                                        testErrorText = lanDeniedMsg
                                                    }
                                                } else {
                                                    testErrorText = TranslationService.redactSecret(
                                                        sanitizeUserFacingError(e.message, "Error"),
                                                        draft.apiKey.trim(),
                                                    )
                                                }
                                            } finally {
                                                testing = false
                                            }
                                        }
                                    }
                                }
                                Button(
                                    modifier = Modifier.weight(1f),
                                    enabled = !testing && draftConfig.isCustomLlmReady,
                                    style = CouiButtonStyle.Secondary,
                                    onClick = touchAction(HapticFeedbackType.Confirm) { startTestConnection() },
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (testing) R.string.translation_testing else R.string.translation_test_connection,
                                        ),
                                        kind = CouiTextKind.Button,
                                    )
                                }
                            }
                            testResultText?.let { preview ->
                                Text(
                                    text = stringResource(R.string.translation_test_success, preview),
                                    kind = CouiTextKind.GroupFooter,
                                    color = colors.accent,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                            }
                            testErrorText?.let { err ->
                                Text(
                                    text = stringResource(R.string.translation_test_failed, err),
                                    kind = CouiTextKind.GroupFooter,
                                    color = CouiDialogDefaults.colors(dark).destructive,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                            }
                        }
                    }

                    if (profileError) {
                        Text(text = stringResource(R.string.profile_error), kind = CouiTextKind.GroupFooter,
                            color = CouiDialogDefaults.colors(dark).destructive, modifier = Modifier.padding(16.dp))
                    }
                    if (!editing && !managing) {
                        Spacer(Modifier.height(12.dp))
                        Group(title = stringResource(R.string.translation_cache_group)) {
                            val cacheSummary = if (cacheStats.entryCount <= 0) {
                                stringResource(R.string.translation_cache_empty)
                            } else {
                                stringResource(
                                    R.string.translation_cache_stats,
                                    cacheStats.entryCount,
                                    formatCacheSize(cacheStats.sizeBytes),
                                )
                            }
                            Item(
                                onClick = touchAction {
                                    cacheStats = translation.cacheStats()
                                    if (cacheStats.entryCount > 0 || cacheStats.sizeBytes > 0L) {
                                        clearCacheDialogVisible = true
                                    }
                                },
                                trailing = { NextChevron() },
                                summary = {
                                    Text(
                                        text = cacheSummary,
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                            ) {
                                Text(
                                    text = stringResource(R.string.translation_cache_clear_title),
                                    kind = CouiTextKind.ItemTitle,
                                    color = colors.title,
                                )
                            }
                        }
                    }
                }
            }
        }

        SecondaryTopBar(
            title = stringResource(when {
                editing -> R.string.translation_llm_group
                managing -> R.string.profile_manage
                customizingScopes -> R.string.translation_custom_content_title
                else -> R.string.settings_translation_title
            }),
            backdrop = backdrop,
            onBack = onBack,
        )

        val dialogMaterial = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
            CouiDialogDefaults.material(dark)
        } else {
            null
        }
        val destructiveColors = CouiDialogDefaults.primaryActionColors(
            CouiDialogDefaults.colors(dark).destructive,
        )
        Dialog(
            visible = clearCacheDialogVisible,
            onDismissRequest = { clearCacheDialogVisible = false },
            title = stringResource(R.string.translation_cache_clear_title),
            message = stringResource(R.string.translation_cache_clear_message),
            placement = rememberAdaptiveDialogPlacement(),
            material = dialogMaterial,
            backdrop = windowBackdrop,
            confirmAction = CouiDialogAction(
                text = stringResource(R.string.action_confirm),
                onClick = touchAction(HapticFeedbackType.Confirm) {
                    translation.clearCache()
                    cacheStats = translation.cacheStats()
                    clearCacheDialogVisible = false
                },
                style = CouiDialogActionStyle.Primary,
                colors = destructiveColors,
            ),
            dismissAction = CouiDialogAction(
                text = stringResource(R.string.action_cancel),
                onClick = touchAction { clearCacheDialogVisible = false },
            ),
        )

        Dialog(
            visible = deleting != null,
            onDismissRequest = { deleting = null },
            title = stringResource(R.string.profile_delete),
            message = stringResource(R.string.profile_remove, deleting?.name.orEmpty()),
            placement = rememberAdaptiveDialogPlacement(),
            material = dialogMaterial, backdrop = windowBackdrop,
            confirmAction = CouiDialogAction(text = stringResource(R.string.action_confirm), colors = destructiveColors,
                onClick = touchAction {
                    deleting?.let { profileError = !settings.deleteProfile(it.id) }
                    deleting = null
                    if (settings.current.translationProfiles.isEmpty()) onBack()
                }),
            dismissAction = CouiDialogAction(text = stringResource(R.string.action_cancel), onClick = touchAction { deleting = null }),
        )

        val presetChoices = remember {
            LlmProviderPreset.entries.map { preset ->
                CouiSingleChoiceItem(preset, preset.label)
            }
        }
        val selectedPreset = remember(draft.baseUrl) {
            LlmProviderPreset.matchByBaseUrl(draft.baseUrl)
        }
        SingleChoiceDialog(
            visible = presetDialogVisible,
            title = stringResource(R.string.translation_llm_preset),
            items = presetChoices,
            selectedValue = selectedPreset ?: LlmProviderPreset.OPENAI,
            placement = rememberAdaptiveDialogPlacement(),
            onItemSelected = touchSelection { chosen ->
                draft = draft.copy(baseUrl = chosen.baseUrl, model = chosen.defaultModel,
                    apiKey = if (draft.baseUrl == chosen.baseUrl) draft.apiKey else "")
                modelsErrorText = null
                testResultText = null
                testErrorText = null
                presetDialogVisible = false
            },
            onDismissRequest = { presetDialogVisible = false },
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = stringResource(R.string.action_cancel),
                        onClick = touchAction { presetDialogVisible = false },
                    ),
                ),
            ),
            backdrop = windowBackdrop,
        )

        val modelChoices = remember(fetchedModels) {
            fetchedModels.map { id -> CouiSingleChoiceItem(id, id) }
        }
        SingleChoiceDialog(
            visible = modelsDialogVisible && modelChoices.isNotEmpty(),
            title = stringResource(R.string.translation_llm_select_model),
            items = modelChoices,
            selectedValue = draft.model.takeIf { it in fetchedModels },
            placement = rememberAdaptiveDialogPlacement(),
            onItemSelected = touchSelection { chosenModel ->
                draft = draft.copy(model = chosenModel)
                modelsDialogVisible = false
            },
            onDismissRequest = { modelsDialogVisible = false },
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = stringResource(R.string.action_cancel),
                        onClick = touchAction { modelsDialogVisible = false },
                    ),
                ),
            ),
            backdrop = windowBackdrop,
        )
    }
}

private fun formatCacheSize(bytes: Long): String = when {
    bytes <= 0L -> "0 KB"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
    else -> String.format(java.util.Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
}
