/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.components.SwitchSettingItem
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.notifications.AppUpdateCheckWorker
import moe.huiguang.pixiv.notifications.HikariNotificationManager
import moe.huiguang.pixiv.notifications.PixivNotificationPollWorker

/**
 * Notification management subpage (`设置 -> 网络与储存 -> 通知管理`).
 *
 * Only surfaces categories backed by an actual Pixiv poll endpoint or local
 * Hikari background service (`用戶`, `來自 pixiv` including watched series &
 * Pixivision spotlight updates, `来自本应用`); Pixiv
 * server-only FCM categories (Commission / Comic / BOOTH / Sketch / FANBOX /
 * Collections / Pending MyPixiv requests / Official system notices) are omitted.
 */
@Composable
fun NotificationSettingsScreen(
    settings: SettingsStore,
    notifications: HikariNotificationManager,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val colors = CouiPageDefaults.themeColors()
    val state by settings.state.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current

    var notifGranted by remember { mutableStateOf(notifications.canPostNotifications()) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notifGranted = granted && notifications.canPostNotifications()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notifGranted = notifications.canPostNotifications()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun openSystemNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            data = Uri.fromParts("package", context.packageName, null)
        }
        runCatching { context.startActivity(intent) }
    }

    fun syncPixivWorker(
        nextFollowed: Boolean = state.notifFollowedYou,
        nextMyPixiv: Boolean = state.notifMyPixivApproved,
        nextFollowingWorks: Boolean = state.notifFollowingWorks,
        nextSeriesUpdates: Boolean = state.notifSeriesUpdates,
        nextPixivision: Boolean = state.notifPixivision,
        nextFanboxPosts: Boolean = state.notifFanboxFollowingPosts,
        nextIntervalMinutes: Int = state.notifPollIntervalMinutes,
        nextWifiOnly: Boolean = state.notifWifiOnly,
    ) {
        PixivNotificationPollWorker.syncSchedule(
            context = context,
            state = state.copy(
                notifFollowedYou = nextFollowed,
                notifMyPixivApproved = nextMyPixiv,
                notifFollowingWorks = nextFollowingWorks,
                notifSeriesUpdates = nextSeriesUpdates,
                notifPixivision = nextPixivision,
                notifFanboxFollowingPosts = nextFanboxPosts,
                notifPollIntervalMinutes = nextIntervalMinutes,
                notifWifiOnly = nextWifiOnly,
            ),
        )
    }

    SettingsSubpageScaffold(
        title = stringResource(R.string.notif_manage_title),
        onBack = onBack,
    ) {
        if (!notifGranted) {
            Group(title = stringResource(R.string.notif_manage_group_permission)) {
                Item(
                    modifier = Modifier.defaultMinSize(minHeight = CouiPageDefaults.rowMinHeight + 2.dp),
                    contentPadding = PaddingValues(
                        start = CouiPageDefaults.rowPadding,
                        top = CouiPageDefaults.contentPadding + 2.dp,
                        end = CouiPageDefaults.rowPadding,
                        bottom = CouiPageDefaults.contentPadding + 2.dp,
                    ),
                    onClick = touchAction {
                        runCatching {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }.onFailure { openSystemNotificationSettings() }
                    },
                    trailing = {
                        Text(
                            text = stringResource(R.string.dev_notif_perm_denied),
                            kind = CouiTextKind.ItemValue,
                            color = colors.accent,
                        )
                    },
                    summary = {
                        Text(
                            text = stringResource(R.string.dev_notif_perm_summary),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    },
                ) {
                    Text(
                        text = stringResource(R.string.dev_notif_perm_title),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title,
                    )
                }
            }
        }

        Group(title = stringResource(R.string.notif_manage_group_user)) {
            SwitchSettingItem(
                title = stringResource(R.string.notif_manage_followed_you),
                summary = stringResource(R.string.notif_manage_followed_you_summary),
                checked = state.notifFollowedYou,
                onCheckedChange = { enabled ->
                    settings.setNotifFollowedYou(enabled)
                    syncPixivWorker(
                        enabled,
                        state.notifMyPixivApproved,
                        state.notifFollowingWorks,
                        state.notifSeriesUpdates,
                        state.notifPixivision,
                    )
                },
            )
            Divider()
            SwitchSettingItem(
                title = stringResource(R.string.notif_manage_mypixiv_approved),
                summary = stringResource(R.string.notif_manage_mypixiv_approved_summary),
                checked = state.notifMyPixivApproved,
                onCheckedChange = { enabled ->
                    settings.setNotifMyPixivApproved(enabled)
                    syncPixivWorker(
                        state.notifFollowedYou,
                        enabled,
                        state.notifFollowingWorks,
                        state.notifSeriesUpdates,
                        state.notifPixivision,
                    )
                },
            )
        }

        Group(title = stringResource(R.string.notif_manage_group_pixiv)) {
            SwitchSettingItem(
                title = stringResource(R.string.notif_manage_following_works),
                summary = stringResource(R.string.notif_manage_following_works_summary),
                checked = state.notifFollowingWorks,
                onCheckedChange = { enabled ->
                    settings.setNotifFollowingWorks(enabled)
                    syncPixivWorker(
                        state.notifFollowedYou,
                        state.notifMyPixivApproved,
                        enabled,
                        state.notifSeriesUpdates,
                        state.notifPixivision,
                    )
                },
            )
            Divider()
            SwitchSettingItem(
                title = stringResource(R.string.notif_manage_series_updates),
                summary = stringResource(R.string.notif_manage_series_updates_summary),
                checked = state.notifSeriesUpdates,
                onCheckedChange = { enabled ->
                    settings.setNotifSeriesUpdates(enabled)
                    syncPixivWorker(
                        state.notifFollowedYou,
                        state.notifMyPixivApproved,
                        state.notifFollowingWorks,
                        enabled,
                        state.notifPixivision,
                    )
                },
            )
            Divider()
            SwitchSettingItem(
                title = stringResource(R.string.notif_manage_pixivision),
                summary = stringResource(R.string.notif_manage_pixivision_summary),
                checked = state.notifPixivision,
                onCheckedChange = { enabled ->
                    settings.setNotifPixivision(enabled)
                    syncPixivWorker(
                        state.notifFollowedYou,
                        state.notifMyPixivApproved,
                        state.notifFollowingWorks,
                        state.notifSeriesUpdates,
                        enabled,
                    )
                },
            )
            Divider()
            SwitchSettingItem(
                title = stringResource(R.string.notif_manage_fanbox_posts),
                summary = stringResource(R.string.notif_manage_fanbox_posts_summary),
                checked = state.notifFanboxFollowingPosts,
                onCheckedChange = { enabled ->
                    settings.setNotifFanboxFollowingPosts(enabled)
                    syncPixivWorker(nextFanboxPosts = enabled)
                },
            )
        }

        Group(title = stringResource(R.string.notif_manage_group_app)) {
            SwitchSettingItem(
                title = stringResource(R.string.notif_manage_download),
                summary = stringResource(R.string.notif_manage_download_summary),
                checked = state.notifDownload,
                onCheckedChange = { settings.setNotifDownload(it) },
            )
            Divider()
            SwitchSettingItem(
                title = stringResource(R.string.notif_manage_app_update),
                summary = stringResource(R.string.notif_manage_app_update_summary),
                checked = state.notifAppUpdate,
                onCheckedChange = { enabled ->
                    settings.setNotifAppUpdate(enabled)
                    AppUpdateCheckWorker.syncSchedule(context, enabled, state.notifWifiOnly)
                },
            )
        }

        Group(title = stringResource(R.string.notif_manage_group_power)) {
            SwitchSettingItem(
                title = stringResource(R.string.notif_manage_wifi_only),
                summary = stringResource(R.string.notif_manage_wifi_only_summary),
                checked = state.notifWifiOnly,
                onCheckedChange = { enabled ->
                    settings.setNotifWifiOnly(enabled)
                    syncPixivWorker(nextWifiOnly = enabled)
                    AppUpdateCheckWorker.syncSchedule(context, state.notifAppUpdate, enabled)
                },
            )
            Divider()
            SwitchSettingItem(
                title = stringResource(R.string.notif_manage_quiet_hours),
                summary = stringResource(R.string.notif_manage_quiet_hours_summary),
                checked = state.notifQuietHours,
                onCheckedChange = { settings.setNotifQuietHours(it) },
            )
        }

        OptionRadioGroup(
            title = stringResource(R.string.notif_manage_poll_interval),
            summary = stringResource(R.string.notif_manage_poll_interval_summary),
            options = listOf(
                30 to stringResource(R.string.notif_manage_poll_30m),
                60 to stringResource(R.string.notif_manage_poll_1h),
                120 to stringResource(R.string.notif_manage_poll_2h),
                240 to stringResource(R.string.notif_manage_poll_4h),
            ),
            selected = state.notifPollIntervalMinutes,
            onSelect = { minutes ->
                settings.setNotifPollIntervalMinutes(minutes)
                syncPixivWorker(nextIntervalMinutes = minutes)
            },
        )
    }
}
