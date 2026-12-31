/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.rememberCouiImeInsets
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.textfield.UnderlinedTextField
import com.itos.coui.theme.CouiTheme
import moe.huiguang.pixiv.App
import moe.huiguang.pixiv.HikariActivity
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.components.PrimaryButton
import moe.huiguang.pixiv.design.components.RadioSettingItem
import moe.huiguang.pixiv.design.components.SwitchSettingItem
import moe.huiguang.pixiv.ui.common.SecondaryTopBar

/**
 * Reconfigurable COUI configuration page for an individual Hikari desktop widget.
 */
class WidgetConfigActivity : HikariActivity() {

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        setResult(RESULT_CANCELED)
        appWidgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            super.onCreate(savedInstanceState)
            finish()
            return
        }
        super.onCreate(savedInstanceState)
    }

    @Composable
    override fun Page() {
        val currentId = appWidgetId
        WidgetConfigScreen(
            appWidgetId = currentId,
            onBack = { finish() },
            onSaved = {
                setResult(
                    RESULT_OK,
                    Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, currentId),
                )
                finish()
            },
        )
    }

    companion object {
        fun intent(context: Context, appWidgetId: Int): Intent =
            Intent(context, WidgetConfigActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
    }
}

@Composable
internal fun WidgetConfigScreen(
    appWidgetId: Int,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val app = remember(context) { context.applicationContext as App }
    val store = remember(app) { WidgetStore.create(app) }
    val kind = remember(app, appWidgetId) {
        WidgetManagerBridge.widgetKindOf(app, appWidgetId) ?: WidgetKind.ARTWORK_SHOWCASE
    }
    val initial = remember(store, appWidgetId) { store.instanceConfig(appWidgetId) }
    val settingsState by app.container.settings.state.collectAsState()
    val loggedIn = settingsState.session != null

    var source by remember(appWidgetId) { mutableStateOf(initial.source) }
    var customTag by remember(appWidgetId) { mutableStateOf(initial.customTag) }
    var pureFrame by remember(appWidgetId) { mutableStateOf(initial.pureFrame) }
    var cropMode by remember(appWidgetId) { mutableStateOf(initial.cropMode) }

    val colors = CouiPageDefaults.themeColors()
    val dark = CouiTheme.isDark
    val backdrop = rememberCouiBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val scroll = rememberScrollState()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val title = stringResource(
        if (kind == WidgetKind.ARTWORK_SHOWCASE) {
            R.string.widget_config_artwork_title
        } else {
            R.string.widget_config_discovery_title
        },
    )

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
                        title = stringResource(R.string.widget_config_source_group),
                        modifier = Modifier.selectableGroup(),
                    ) {
                        WidgetSource.entries.forEachIndexed { index, option ->
                            if (index > 0) Divider()
                            val needLoginHint = option.requiresLogin && !loggedIn
                            val label = stringResource(option.labelRes())
                            val summary = if (needLoginHint) {
                                stringResource(R.string.widget_source_login_hint)
                            } else {
                                null
                            }
                            RadioSettingItem(
                                title = label,
                                summary = summary,
                                selected = source == option,
                                first = index == 0,
                                last = index == WidgetSource.entries.lastIndex,
                                onSelect = { source = option },
                            )
                        }
                    }

                    if (source == WidgetSource.CUSTOM_TAG) {
                        Group(title = stringResource(R.string.widget_config_tag_group)) {
                            UnderlinedTextField(
                                value = customTag,
                                onValueChange = { customTag = it.take(40) },
                                placeholder = stringResource(R.string.widget_config_tag_hint),
                                clearable = true,
                                dark = dark,
                            )
                        }
                    }

                    Group(
                        title = stringResource(R.string.widget_config_crop_group),
                        modifier = Modifier.selectableGroup(),
                    ) {
                        WidgetCropMode.entries.forEachIndexed { index, option ->
                            if (index > 0) Divider()
                            RadioSettingItem(
                                title = stringResource(option.labelRes()),
                                summary = stringResource(option.summaryRes()),
                                selected = cropMode == option,
                                first = index == 0,
                                last = index == WidgetCropMode.entries.lastIndex,
                                onSelect = { cropMode = option },
                            )
                        }
                    }

                    if (kind == WidgetKind.ARTWORK_SHOWCASE) {
                        Group(
                            title = stringResource(R.string.widget_config_display_group),
                            footer = stringResource(R.string.widget_config_pure_frame_footer),
                        ) {
                            SwitchSettingItem(
                                title = stringResource(R.string.widget_pref_pure_frame),
                                summary = stringResource(R.string.widget_pref_pure_frame_summary),
                                checked = pureFrame,
                                onCheckedChange = { pureFrame = it },
                            )
                        }
                    }

                    Spacer(Modifier.height(20.dp))

                    PrimaryButton(
                        text = stringResource(R.string.widget_action_save),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        onClick = {
                            val sanitized = WidgetInstanceConfig(
                                appWidgetId = appWidgetId,
                                source = if (source == WidgetSource.CUSTOM_TAG && customTag.isBlank()) {
                                    WidgetSource.DAILY_RANKING
                                } else {
                                    source
                                },
                                customTag = customTag.trim(),
                                pureFrame = pureFrame,
                                cropMode = cropMode,
                            )
                            store.saveInstanceConfig(sanitized)
                            if (app.container.settings.current.welcomeAccepted) {
                                WidgetRefreshWorker.syncSchedule(app)
                                WidgetRefreshWorker.enqueueImmediate(
                                    context = app,
                                    appWidgetId = appWidgetId,
                                    forceNetwork = true,
                                )
                            } else {
                                Toast.makeText(
                                    context,
                                    resources.getString(R.string.external_link_need_onboarding),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                            onSaved()
                        },
                    )
                }
            }
        }

        SecondaryTopBar(
            title = title,
            backdrop = backdrop,
            onBack = onBack,
        )
    }
}

internal fun WidgetSource.labelRes(): Int = when (this) {
    WidgetSource.DAILY_RANKING -> R.string.widget_source_daily_ranking
    WidgetSource.HOME_RECOMMEND -> R.string.widget_source_recommend
    WidgetSource.FOLLOWING_LATEST -> R.string.widget_source_following
    WidgetSource.BOOKMARKS -> R.string.widget_source_bookmarks
    WidgetSource.CUSTOM_TAG -> R.string.widget_source_custom_tag
}

internal fun WidgetCropMode.labelRes(): Int = when (this) {
    WidgetCropMode.SMART_HEAD_SAFE -> R.string.widget_crop_smart
    WidgetCropMode.TOP -> R.string.widget_crop_top
    WidgetCropMode.CENTER -> R.string.widget_crop_center
}

internal fun WidgetCropMode.summaryRes(): Int = when (this) {
    WidgetCropMode.SMART_HEAD_SAFE -> R.string.widget_crop_smart_summary
    WidgetCropMode.TOP -> R.string.widget_crop_top_summary
    WidgetCropMode.CENTER -> R.string.widget_crop_center_summary
}
