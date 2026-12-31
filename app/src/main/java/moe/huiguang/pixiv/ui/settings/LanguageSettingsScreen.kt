/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.store.AppLanguage
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.components.RadioSettingItem

internal fun applyAppLanguage(
    context: Context,
    settings: SettingsStore,
    language: AppLanguage,
) {
    settings.setLanguage(language)
    runCatching {
        val manager = context.getSystemService(LocaleManager::class.java)
        manager?.applicationLocales = if (language == AppLanguage.SYSTEM) {
            LocaleList.getEmptyLocaleList()
        } else {
            LocaleList.forLanguageTags(language.tag)
        }
    }
}

/**
 * Secondary subpage (`设置 -> 应用语言`) allowing the user to pick the app's
 * display locale via platform [LocaleManager].
 */
@Composable
fun LanguageSettingsScreen(
    settings: SettingsStore,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val state by settings.state.collectAsState()

    fun applyLanguage(language: AppLanguage) = applyAppLanguage(context, settings, language)

    SettingsSubpageScaffold(
        title = stringResource(R.string.settings_app_language),
        onBack = onBack,
    ) {
        Group(title = stringResource(R.string.settings_app_language_group)) {
            Column(Modifier.selectableGroup()) {
                RadioSettingItem(
                    title = stringResource(R.string.settings_language_system),
                    selected = state.language == AppLanguage.SYSTEM,
                    first = true,
                    onSelect = { applyLanguage(AppLanguage.SYSTEM) },
                )
                Divider()
                RadioSettingItem(
                    title = stringResource(R.string.settings_language_zh),
                    selected = state.language == AppLanguage.SIMPLIFIED_CHINESE,
                    onSelect = { applyLanguage(AppLanguage.SIMPLIFIED_CHINESE) },
                )
                Divider()
                RadioSettingItem(
                    title = stringResource(R.string.settings_language_hk),
                    selected = state.language == AppLanguage.TRADITIONAL_CHINESE_HK,
                    onSelect = { applyLanguage(AppLanguage.TRADITIONAL_CHINESE_HK) },
                )
                Divider()
                RadioSettingItem(
                    title = stringResource(R.string.settings_language_en),
                    selected = state.language == AppLanguage.ENGLISH,
                    onSelect = { applyLanguage(AppLanguage.ENGLISH) },
                )
                Divider()
                RadioSettingItem(
                    title = stringResource(R.string.settings_language_ja),
                    selected = state.language == AppLanguage.JAPANESE,
                    onSelect = { applyLanguage(AppLanguage.JAPANESE) },
                )
                Divider()
                RadioSettingItem(
                    title = stringResource(R.string.settings_language_ar),
                    selected = state.language == AppLanguage.ARABIC,
                    last = true,
                    onSelect = { applyLanguage(AppLanguage.ARABIC) },
                )
            }
        }
    }
}
