/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.AppContainer
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.design.components.MenuSettingItem
import moe.huiguang.pixiv.design.components.NavigationItem
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.PrimaryButton
import moe.huiguang.pixiv.design.components.SecondaryButton
import moe.huiguang.pixiv.design.components.SwitchSettingItem
import moe.huiguang.pixiv.design.components.settingRowMinHeight
import moe.huiguang.pixiv.design.components.settingRowPadding
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.shape.CachedCouiShape
import moe.huiguang.pixiv.widget.WidgetConfigActivity
import moe.huiguang.pixiv.widget.WidgetGlobalPrefs
import moe.huiguang.pixiv.widget.WidgetKind
import moe.huiguang.pixiv.widget.WidgetManagerBridge
import moe.huiguang.pixiv.widget.WidgetRefreshInterval
import moe.huiguang.pixiv.widget.WidgetRefreshWorker
import moe.huiguang.pixiv.widget.WidgetRenderer
import moe.huiguang.pixiv.widget.WidgetRepository
import moe.huiguang.pixiv.widget.WidgetStore
import moe.huiguang.pixiv.widget.labelRes

private data class ActiveWidgetEntry(
    val appWidgetId: Int,
    val kind: WidgetKind,
    val sourceLabelRes: Int,
    val customTag: String,
)

private val PreviewCardShape = CachedCouiShape(16.dp, cornerWeight = 2f)
private val PreviewThumbShape = CachedCouiShape(8.dp, cornerWeight = 2f)

/**
 * Secondary settings subpage (`设置 -> 桌面小组件`) providing in-app preview cards,
 * one-tap launcher pinning, active instance configuration, refresh cadence, and
 * safe-by-default R-18 unlocking controls.
 */
@Composable
fun HomeWidgetsSettingsScreen(
    @Suppress("UNUSED_PARAMETER") container: AppContainer,
    onBack: () -> Unit,
    onOpenWidgetConfig: ((Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val colors = CouiPageDefaults.themeColors()
    val dark = CouiTheme.isDark
    val store = remember(context) { WidgetStore.create(context) }

    fun loadActiveEntries(): List<ActiveWidgetEntry> {
        val ids = WidgetManagerBridge.allActiveWidgetIds(context)
        if (ids.isEmpty()) return emptyList()
        store.pruneRemovedInstances(ids.toSet())
        return ids.toList().mapNotNull { id ->
            val kind = WidgetManagerBridge.widgetKindOf(context, id) ?: return@mapNotNull null
            val cfg = store.instanceConfig(id)
            ActiveWidgetEntry(
                appWidgetId = id,
                kind = kind,
                sourceLabelRes = cfg.source.labelRes(),
                customTag = cfg.customTag,
            )
        }
    }

    var prefs by remember { mutableStateOf(store.globalPrefs()) }
    var activeWidgets by remember { mutableStateOf(loadActiveEntries()) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                prefs = store.globalPrefs()
                activeWidgets = loadActiveEntries()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun updatePrefs(next: WidgetGlobalPrefs, triggerRender: Boolean = false) {
        prefs = next
        store.saveGlobalPrefs(next)
        WidgetRefreshWorker.syncSchedule(context)
        if (triggerRender && WidgetManagerBridge.hasAnyWidgets(context)) {
            scope.launch {
                WidgetRenderer.renderAllWidgets(context)
                WidgetRefreshWorker.enqueueImmediate(context, forceNetwork = false)
            }
        }
    }

    fun pinWidget(kind: WidgetKind) {
        val requested = WidgetManagerBridge.requestPinWidget(context, kind)
        if (!requested) {
            Toast.makeText(
                context,
                resources.getString(R.string.widget_pin_unsupported_toast),
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    val intervalLabels = mapOf(
        WidgetRefreshInterval.MIN_30 to stringResource(R.string.widget_interval_30m),
        WidgetRefreshInterval.HOUR_1 to stringResource(R.string.widget_interval_1h),
        WidgetRefreshInterval.HOUR_3 to stringResource(R.string.widget_interval_3h),
        WidgetRefreshInterval.HOUR_6 to stringResource(R.string.widget_interval_6h),
        WidgetRefreshInterval.MANUAL to stringResource(R.string.widget_interval_manual),
    )
    val intervalItems = WidgetRefreshInterval.entries.map { interval ->
        CouiMenuItem(
            text = intervalLabels.getValue(interval),
            value = interval,
            selected = prefs.refreshInterval == interval,
        )
    }

    SettingsSubpageScaffold(
        title = stringResource(R.string.settings_home_widgets),
        onBack = onBack,
    ) {
        // Group 1: Available widget cards with in-app preview & one-tap pin
        Group(title = stringResource(R.string.widget_group_available)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ArtworkWidgetMiniPreview(dark = dark)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.widget_artwork_name),
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.widget_artwork_sizes),
                            kind = CouiTextKind.GroupTitle,
                            color = colors.accent,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.widget_artwork_desc),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    text = stringResource(R.string.widget_action_add_to_home),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { pinWidget(WidgetKind.ARTWORK_SHOWCASE) },
                )
            }

            Divider()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            ) {
                DiscoveryWidgetMiniPreview(dark = dark)
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.widget_discovery_name),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.widget_discovery_sizes),
                    kind = CouiTextKind.GroupTitle,
                    color = colors.accent,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.widget_discovery_desc),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
                Spacer(Modifier.height(12.dp))
                SecondaryButton(
                    text = stringResource(R.string.widget_action_add_to_home),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { pinWidget(WidgetKind.QUICK_DISCOVERY) },
                )
            }
        }

        // Group 2: Active instances currently placed on launcher
        if (activeWidgets.isNotEmpty()) {
            Group(title = stringResource(R.string.widget_group_active)) {
                activeWidgets.forEachIndexed { index, entry ->
                    if (index > 0) Divider()
                    val title = stringResource(
                        if (entry.kind == WidgetKind.ARTWORK_SHOWCASE) {
                            R.string.widget_artwork_name
                        } else {
                            R.string.widget_discovery_name
                        },
                    )
                    val sourceLabel = stringResource(entry.sourceLabelRes)
                    val summary = if (entry.customTag.isNotBlank()) {
                        "$sourceLabel · #${entry.customTag}"
                    } else {
                        sourceLabel
                    }
                    NavigationItem(
                        identity = "widget_active_${entry.appWidgetId}",
                        first = index == 0,
                        onClick = {
                            if (onOpenWidgetConfig != null) {
                                onOpenWidgetConfig(entry.appWidgetId)
                            } else {
                                context.startActivity(WidgetConfigActivity.intent(context, entry.appWidgetId))
                            }
                        },
                        trailing = { NextChevron() },
                        summary = {
                            Text(
                                text = summary,
                                kind = CouiTextKind.ItemSummary,
                                color = colors.summary,
                            )
                        },
                    ) {
                        Text(
                            text = title,
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                    }
                }
                Divider()
                Item(
                    modifier = Modifier.settingRowMinHeight(last = true),
                    contentPadding = settingRowPadding(last = true),
                    onClick = touchAction {
                        WidgetRefreshWorker.enqueueImmediate(context, forceNetwork = true)
                        Toast.makeText(
                            context,
                            resources.getString(R.string.widget_refresh_triggered_toast),
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                    trailing = { NextChevron() },
                ) {
                    Text(
                        text = stringResource(R.string.widget_action_refresh_all),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.accent,
                    )
                }
            }
        }

        // Group 3: Refresh cadence & network
        Group(title = stringResource(R.string.widget_group_refresh)) {
            MenuSettingItem(
                title = stringResource(R.string.widget_pref_refresh_interval),
                valueText = intervalLabels.getValue(prefs.refreshInterval),
                items = intervalItems,
                first = true,
                onSelect = { selected ->
                    updatePrefs(prefs.copy(refreshInterval = selected))
                },
            )
            Divider()
            SwitchSettingItem(
                title = stringResource(R.string.widget_pref_wifi_only),
                summary = stringResource(R.string.widget_pref_wifi_only_summary),
                checked = prefs.wifiOnly,
                last = true,
                onCheckedChange = { checked ->
                    updatePrefs(prefs.copy(wifiOnly = checked))
                },
            )
        }

        // Group 4: Display & content safety
        Group(
            title = stringResource(R.string.widget_group_safety),
            footer = stringResource(R.string.widget_safety_footer),
        ) {
            SwitchSettingItem(
                title = stringResource(R.string.widget_pref_default_pure_frame),
                summary = stringResource(R.string.widget_pref_default_pure_frame_summary),
                checked = prefs.defaultPureFrame,
                first = true,
                onCheckedChange = { checked ->
                    updatePrefs(prefs.copy(defaultPureFrame = checked))
                },
            )
            Divider()
            SwitchSettingItem(
                title = stringResource(R.string.widget_pref_allow_r18),
                summary = stringResource(R.string.widget_pref_allow_r18_summary),
                checked = prefs.allowR18,
                last = true,
                onCheckedChange = { checked ->
                    if (!checked) {
                        runCatching {
                            context.cacheDir.resolve(WidgetRepository.WIDGET_CACHE_DIR).deleteRecursively()
                        }
                    }
                    updatePrefs(prefs.copy(allowR18 = checked), triggerRender = true)
                },
            )
        }
    }
}

@Composable
private fun ArtworkWidgetMiniPreview(@Suppress("UNUSED_PARAMETER") dark: Boolean) {
    Box(
        modifier = Modifier
            .size(84.dp)
            .clip(PreviewCardShape)
            .background(colorResource(R.color.ic_launcher_background)),
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground_art),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0x99000000)),
                    ),
                ),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Box(
                    Modifier
                        .height(5.dp)
                        .fillMaxWidth(0.72f)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.90f)),
                )
                Spacer(Modifier.height(3.dp))
                Box(
                    Modifier
                        .height(4.dp)
                        .fillMaxWidth(0.45f)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.65f)),
                )
            }
            Box(
                Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.42f)),
            )
        }
    }
}

@Composable
private fun DiscoveryWidgetMiniPreview(dark: Boolean) {
    val surfaceColor = if (dark) Color(0xFF1E1E1E) else Color(0xFFFFFFFF)
    val pillColor = if (dark) Color(0xFF2E2E30) else Color(0xFFF2F4F7)
    val iconDotColor = if (dark) Color(0x8AFFFFFF) else Color(0x66000000)
    val placeholderColors = if (dark) {
        listOf(Color(0xFF1A3652), Color(0xFF2A264A), Color(0xFF163D3A), Color(0xFF3E2D1A))
    } else {
        listOf(Color(0xFFCFEAFF), Color(0xFFDFDAFF), Color(0xFFC7EFE4), Color(0xFFFBE3BE))
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PreviewCardShape)
            .background(surfaceColor)
            .padding(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(24.dp)
                    .clip(CircleShape)
                    .background(pillColor)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(iconDotColor),
                )
                Spacer(Modifier.width(5.dp))
                Box(
                    modifier = Modifier
                        .height(4.dp)
                        .fillMaxWidth(0.55f)
                        .clip(CircleShape)
                        .background(iconDotColor.copy(alpha = 0.45f)),
                )
            }
            repeat(3) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(pillColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(iconDotColor.copy(alpha = 0.72f)),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            placeholderColors.forEach { tint ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clip(PreviewThumbShape)
                        .background(tint),
                )
            }
        }
    }
}
