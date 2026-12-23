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
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalLocale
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
import com.itos.coui.menu.Menu
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.textfield.TextField
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.net.LlmProviderPreset
import moe.huiguang.pixiv.data.net.TranslationProvider
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.net.TranslationTargetLanguage
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.WindowWidthTier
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
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val backdrop = rememberCouiBackdrop()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val localeTag = LocalLocale.current.platformLocale.toLanguageTag()
    val isLargeScreen = rememberWindowWidthTier() != WindowWidthTier.Compact
    val state by settings.state.collectAsState()
    val enabled = state.translationConfig.isEnabled
    val llmReady = state.translationConfig.isCustomLlmReady

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var presetDialogVisible by rememberSaveable { mutableStateOf(false) }
    var modelsDialogVisible by rememberSaveable { mutableStateOf(false) }
    var clearCacheDialogVisible by rememberSaveable { mutableStateOf(false) }
    var cacheStats by remember(translation) { mutableStateOf(translation.cacheStats()) }
    var fetchingModels by remember { mutableStateOf(false) }
    var fetchedModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var modelsErrorText by remember { mutableStateOf<String?>(null) }
    // Keep password visibility strictly in transient memory (never rememberSaveable).
    var showApiKey by remember { mutableStateOf(false) }
    SecureWindowEffect(active = showApiKey)

    val baseUrlState = rememberTextFieldState(initialText = state.translationLlmBaseUrl)
    val modelState = rememberTextFieldState(initialText = state.translationLlmModel)
    var apiKeyText by remember { mutableStateOf(state.translationLlmApiKey) }
    val promptState = rememberTextFieldState(initialText = state.translationLlmPrompt)

    LaunchedEffect(baseUrlState) {
        snapshotFlow { baseUrlState.text.toString() }
            .drop(1)
            .distinctUntilChanged()
            .collect { settings.setTranslationLlmBaseUrl(it) }
    }
    LaunchedEffect(modelState) {
        snapshotFlow { modelState.text.toString() }
            .drop(1)
            .distinctUntilChanged()
            .collect { settings.setTranslationLlmModel(it) }
    }
    LaunchedEffect(promptState) {
        snapshotFlow { promptState.text.toString() }
            .drop(1)
            .distinctUntilChanged()
            .collect { settings.setTranslationLlmPrompt(it) }
    }

    var testing by remember { mutableStateOf(false) }
    var testResultText by remember { mutableStateOf<String?>(null) }
    var testErrorText by remember { mutableStateOf<String?>(null) }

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
                                onSelect = { selected ->
                                    settings.setTranslationTargetLanguage(selected)
                                },
                            )
                            Divider()
                            SwitchSettingItem(
                                title = stringResource(R.string.settings_auto_translate),
                                summary = stringResource(R.string.settings_auto_translate_summary),
                                checked = state.autoTranslate,
                                onCheckedChange = { settings.setAutoTranslate(it) },
                            )
                        }
                    }

                    if (enabled) {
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
                                onSelect = { engine ->
                                    settings.setTranslationEngine(scope, engine)
                                    if (scope == TranslationScope.TITLE) {
                                        settings.setTranslateNovelTitle(engine != TranslationProvider.OFF)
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
                            engineSetting(R.string.translation_scope_author, TranslationScope.AUTHOR, state.translationAuthorEngine)
                            Divider()
                            engineSetting(R.string.translation_scope_tag, TranslationScope.TAG, state.translationTagEngine)
                            Divider()
                            engineSetting(R.string.translation_scope_pixpedia, TranslationScope.PIXPEDIA, state.translationPixpediaEngine)
                            Divider()
                            engineSetting(R.string.translation_scope_comment, TranslationScope.COMMENT, state.translationCommentEngine)
                        }

                        Group(
                            title = stringResource(R.string.translation_llm_group),
                            footer = stringResource(R.string.translation_llm_footer),
                        ) {
                            Column(Modifier.padding(vertical = 2.dp)) {
                                val matchedPreset = remember(state.translationLlmBaseUrl) {
                                    LlmProviderPreset.matchByBaseUrl(state.translationLlmBaseUrl)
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
                                    state = baseUrlState,
                                    title = stringResource(R.string.translation_llm_base_url),
                                    placeholder = "https://api.openai.com/v1",
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                    minLines = 1,
                                    maxLines = 1,
                                )
                                Divider()
                                TextField(
                                    state = modelState,
                                    title = stringResource(R.string.translation_llm_model),
                                    placeholder = "gpt-4o-mini",
                                    minLines = 1,
                                    maxLines = 1,
                                )
                                Divider()
                                Item(
                                    enabled = !fetchingModels,
                                    onClick = touchAction {
                                        if (fetchingModels) return@touchAction
                                        fetchingModels = true
                                        modelsErrorText = null
                                        val cfg = settings.current.translationConfig
                                        scope.launch {
                                            try {
                                                val list = translation.fetchModels(cfg)
                                                if (list.isEmpty()) {
                                                    modelsErrorText = ""
                                                } else {
                                                    fetchedModels = list
                                                    modelsDialogVisible = true
                                                }
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (e: Throwable) {
                                                modelsErrorText = e.message?.takeIf { it.isNotBlank() } ?: "Error"
                                            } finally {
                                                fetchingModels = false
                                            }
                                        }
                                    },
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
                                    value = apiKeyText,
                                    onValueChange = { next ->
                                        apiKeyText = next
                                        settings.setTranslationLlmApiKey(next)
                                    },
                                    title = stringResource(R.string.translation_llm_api_key),
                                    placeholder = "sk-...",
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
                                Divider()
                                TextField(
                                    state = promptState,
                                    title = stringResource(R.string.translation_llm_prompt),
                                    placeholder = stringResource(R.string.translation_llm_prompt_hint),
                                    minLines = 2,
                                    maxLines = 4,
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
                                enabled = !testing,
                                style = CouiButtonStyle.Primary,
                                onClick = touchAction(HapticFeedbackType.Confirm) {
                                    testing = true
                                    testResultText = null
                                    testErrorText = null
                                    val baseCfg = settings.current.translationConfig
                                    val testCfg = baseCfg.copy(
                                        provider = if (baseCfg.isCustomLlmReady) {
                                            TranslationProvider.CUSTOM_LLM
                                        } else {
                                            TranslationProvider.GOOGLE
                                        },
                                    )
                                    scope.launch {
                                        try {
                                            val result = translation.testConnection(testCfg, localeTag)
                                            testResultText = result.translatedText
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Throwable) {
                                            testErrorText = e.message?.takeIf { it.isNotBlank() } ?: "Error"
                                        } finally {
                                            testing = false
                                        }
                                    }
                                },
                            ) {
                                Text(
                                    text = stringResource(
                                        if (testing) R.string.translation_testing else R.string.translation_test_connection,
                                    ),
                                    kind = CouiTextKind.Button,
                                )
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

        SecondaryTopBar(
            title = stringResource(R.string.settings_translation_title),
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
            placement = if (isLargeScreen) CouiDialogPlacement.Center else CouiDialogPlacement.Bottom,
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

        val presetChoices = remember {
            LlmProviderPreset.entries.map { preset ->
                CouiSingleChoiceItem(preset, preset.label)
            }
        }
        val selectedPreset = remember(state.translationLlmBaseUrl) {
            LlmProviderPreset.matchByBaseUrl(state.translationLlmBaseUrl)
        }
        SingleChoiceDialog(
            visible = presetDialogVisible,
            title = stringResource(R.string.translation_llm_preset),
            items = presetChoices,
            selectedValue = selectedPreset ?: LlmProviderPreset.OPENAI,
            placement = if (isLargeScreen) CouiDialogPlacement.Center else CouiDialogPlacement.Bottom,
            onItemSelected = touchSelection { chosen ->
                baseUrlState.setTextAndPlaceCursorAtEnd(chosen.baseUrl)
                modelState.setTextAndPlaceCursorAtEnd(chosen.defaultModel)
                settings.setTranslationLlmBaseUrl(chosen.baseUrl)
                settings.setTranslationLlmModel(chosen.defaultModel)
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
            selectedValue = state.translationLlmModel.ifBlank { modelChoices.firstOrNull()?.value.orEmpty() },
            placement = if (isLargeScreen) CouiDialogPlacement.Center else CouiDialogPlacement.Bottom,
            onItemSelected = touchSelection { chosenModel ->
                modelState.setTextAndPlaceCursorAtEnd(chosenModel)
                settings.setTranslationLlmModel(chosenModel)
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

@Composable
internal fun <T> MenuSettingItem(
    title: String,
    valueText: String,
    items: List<CouiMenuItem<T>>,
    first: Boolean = false,
    last: Boolean = false,
    summary: String? = null,
    onSelect: (T) -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val anchor = rememberCouiMenuAnchor()
    var expanded by remember { mutableStateOf(false) }
    Box {
        Item(
            modifier = Modifier.couiMenuAnchor(anchor).then(
                if (first || last) Modifier.defaultMinSize(minHeight = CouiPageDefaults.rowMinHeight + 2.dp) else Modifier,
            ),
            contentPadding = PaddingValues(
                start = CouiPageDefaults.rowPadding,
                top = CouiPageDefaults.contentPadding + if (first) 2.dp else 0.dp,
                end = CouiPageDefaults.rowPadding,
                bottom = CouiPageDefaults.contentPadding + if (last) 2.dp else 0.dp,
            ),
            onClick = touchAction { anchor.open { expanded = true } },
            summary = summary?.let { label ->
                @Composable { Text(text = label, kind = CouiTextKind.ItemSummary, color = colors.summary) }
            },
            trailing = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = valueText,
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 160.dp),
                    )
                    Icon(
                        imageVector = CouiIcons.Outlined.Popup,
                        contentDescription = null,
                        tint = colors.summary,
                    )
                }
            },
        ) {
            Text(
                text = title,
                kind = CouiTextKind.ItemTitle,
                color = colors.title,
            )
        }
        Menu(
            anchor = anchor,
            expanded = expanded,
            onDismissRequest = { expanded = false },
            items = items,
            showSelectionCheckmark = true,
            onItemClick = touchSelection { item ->
                expanded = false
                onSelect(item.value)
            },
        )
    }
}

private fun formatCacheSize(bytes: Long): String = when {
    bytes <= 0L -> "0 KB"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
    else -> String.format(java.util.Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
}
