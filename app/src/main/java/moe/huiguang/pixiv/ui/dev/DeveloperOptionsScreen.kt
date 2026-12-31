/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.dev

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.saveable.rememberSaveable
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.CouiSingleChoiceItem
import com.itos.coui.dialog.SingleChoiceDialog
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.media.DownloadPageTarget
import moe.huiguang.pixiv.data.media.DownloadTaskSnapshot
import moe.huiguang.pixiv.data.media.DownloadTaskStatus
import moe.huiguang.pixiv.data.media.DownloadWorkRequest
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.data.store.TagHeaderStyle
import moe.huiguang.pixiv.design.WindowWidthTier
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.rememberWindowWidthTier
import moe.huiguang.pixiv.nav.Route
import moe.huiguang.pixiv.notifications.GroupedWorkSummaryItem
import moe.huiguang.pixiv.notifications.HikariNotificationManager
import moe.huiguang.pixiv.notifications.WorkUpdateNotice
import moe.huiguang.pixiv.ui.settings.SettingsSubpageScaffold

private data class DevMockPageSpec(
    val key: String,
    @param:StringRes val titleRes: Int,
    @param:StringRes val descRes: Int,
)

private val DEV_MOCK_PAGES = listOf(
    DevMockPageSpec("onboarding", R.string.dev_page_onboarding, R.string.dev_page_onboarding_desc),
    DevMockPageSpec("home", R.string.dev_page_home, R.string.dev_page_home_desc),
    DevMockPageSpec("search", R.string.dev_page_search, R.string.dev_page_search_desc),
    DevMockPageSpec("profile", R.string.dev_page_profile, R.string.dev_page_profile_desc),
    DevMockPageSpec("following", R.string.dev_page_following, R.string.dev_page_following_desc),
    DevMockPageSpec("history", R.string.dev_page_history, R.string.dev_page_history_desc),
    DevMockPageSpec("download_history", R.string.dev_page_download_history, R.string.dev_page_download_history_desc),
    DevMockPageSpec("bookmarks", R.string.dev_page_bookmarks, R.string.dev_page_bookmarks_desc),
    DevMockPageSpec("author", R.string.dev_page_author, R.string.dev_page_author_desc),
    DevMockPageSpec("detail", R.string.dev_page_detail, R.string.dev_page_detail_desc),
    DevMockPageSpec("comments", R.string.dev_page_comments, R.string.dev_page_comments_desc),
    DevMockPageSpec("search_results", R.string.dev_page_search_results, R.string.dev_page_search_results_desc),
    DevMockPageSpec("tag", R.string.dev_page_tag, R.string.dev_page_tag_desc),
)

/**
 * Developer options screen unlocked by tapping the About version row 7 times.
 * Lists completely offline simulated UI previews and background notification
 * style test cases.
 */
@SuppressLint("MissingPermission")
@Composable
fun DeveloperOptionsScreen(
    settings: SettingsStore,
    notifications: HikariNotificationManager,
    onBack: () -> Unit,
    onOpenMockPage: (String) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val colors = CouiPageDefaults.themeColors()
    val state by settings.state.collectAsState()
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var notifGranted by remember { mutableStateOf(notifications.canPostNotifications()) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var tagHeaderDialogVisible by rememberSaveable { mutableStateOf(false) }
    val windowBackdrop = rememberCouiWindowBackdrop()
    val isLargeScreen = rememberWindowWidthTier() != WindowWidthTier.Compact

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notifGranted = granted && notifications.canPostNotifications()
        if (notifGranted) {
            pendingAction?.invoke()
        } else {
            Toast.makeText(
                context,
                resources.getString(R.string.dev_notif_permission_needed),
                Toast.LENGTH_SHORT,
            ).show()
        }
        pendingAction = null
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

    fun runWithNotificationPermission(action: () -> Unit) {
        if (notifications.canPostNotifications()) {
            action()
        } else {
            pendingAction = action
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun openSystemNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            data = Uri.fromParts("package", context.packageName, null)
        }
        runCatching { context.startActivity(intent) }
    }

    SettingsSubpageScaffold(
        title = stringResource(R.string.dev_options_title),
        onBack = onBack,
    ) {
        Group(title = stringResource(R.string.dev_group_notifications)) {
            Item(
                modifier = Modifier.defaultMinSize(minHeight = CouiPageDefaults.rowMinHeight + 2.dp),
                contentPadding = PaddingValues(
                    start = CouiPageDefaults.rowPadding,
                    top = CouiPageDefaults.contentPadding + 2.dp,
                    end = CouiPageDefaults.rowPadding,
                    bottom = CouiPageDefaults.contentPadding,
                ),
                onClick = touchAction {
                    if (notifGranted) {
                        openSystemNotificationSettings()
                    } else {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                trailing = {
                    Text(
                        text = stringResource(
                            if (notifGranted) R.string.dev_notif_perm_granted
                            else R.string.dev_notif_perm_denied,
                        ),
                        kind = CouiTextKind.ItemValue,
                        color = if (notifGranted) colors.summary else colors.accent,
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
            Divider()
            Item(
                onClick = touchAction {
                    runWithNotificationPermission {
                        scope.launch {
                            notifications.cancelNotification(HikariNotificationManager.NOTIFICATION_ID_WORK_SUMMARY)
                            notifications.cancelNotification(9011)
                            notifications.cancelNotification(9012)
                            notifications.postWorkUpdateNotification(
                                WorkUpdateNotice(
                                    notificationId = 9001,
                                    groupKey = HikariNotificationManager.GROUP_WORK_UPDATES,
                                    authorId = "1001",
                                    authorName = resources.getString(R.string.dev_notif_sample_author),
                                    workId = "99001",
                                    workKind = "illust",
                                    workTitle = resources.getString(R.string.dev_mock_work_title_5),
                                    summaryText = resources.getString(R.string.dev_notif_sample_single_sub),
                                    fallbackThumb = notifications.createSampleWorkBitmap(0),
                                    targetRoute = Route.DevMockPage("detail"),
                                ),
                            )
                            Toast.makeText(
                                context,
                                resources.getString(R.string.dev_notif_sent_toast),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                },
                trailing = { NextChevron() },
                summary = {
                    Text(
                        text = stringResource(R.string.dev_notif_single_work_desc),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
            ) {
                Text(
                    text = stringResource(R.string.dev_notif_single_work_title),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
            }
            Divider()
            Item(
                onClick = touchAction {
                    runWithNotificationPermission {
                        scope.launch {
                            notifications.cancelNotification(9001)
                            val author1 = resources.getString(R.string.dev_notif_sample_author)
                            val author2 = resources.getString(R.string.dev_notif_sample_author_2)
                            val work1 = resources.getString(R.string.dev_mock_work_title_1)
                            val work2 = resources.getString(R.string.dev_mock_work_title_3)
                            val sub = resources.getString(R.string.dev_notif_sample_single_sub)

                            val samples = listOf(
                                Triple(author1, "1001", work1),
                                Triple(author2, "1002", work2),
                            )
                            samples.forEachIndexed { idx, (authorName, authorId, workTitle) ->
                                notifications.postWorkUpdateNotification(
                                    notice = WorkUpdateNotice(
                                        notificationId = 9011 + idx,
                                        groupKey = HikariNotificationManager.GROUP_WORK_UPDATES,
                                        authorId = authorId,
                                        authorName = authorName,
                                        workId = "9910$idx",
                                        workKind = "illust",
                                        workTitle = workTitle,
                                        summaryText = sub,
                                        fallbackThumb = notifications.createSampleWorkBitmap(idx),
                                        groupAlertBehavior = NotificationCompat.GROUP_ALERT_SUMMARY,
                                        targetRoute = Route.DevMockPage("detail"),
                                    ),
                                    autoUpdateSummary = false,
                                )
                            }
                            notifications.postGroupedWorkSummaryNotification(
                                summaryId = HikariNotificationManager.NOTIFICATION_ID_WORK_SUMMARY,
                                groupKey = HikariNotificationManager.GROUP_WORK_UPDATES,
                                items = samples.map { (authorName, _, workTitle) ->
                                    GroupedWorkSummaryItem(
                                        authorName = authorName,
                                        previewText = "$workTitle · $sub",
                                    )
                                },
                                targetRoute = Route.Home,
                            )
                            Toast.makeText(
                                context,
                                resources.getString(R.string.dev_notif_sent_toast),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                },
                trailing = { NextChevron() },
                summary = {
                    Text(
                        text = stringResource(R.string.dev_notif_grouped_desc),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
            ) {
                Text(
                    text = stringResource(R.string.dev_notif_grouped_title),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
            }
            Divider()
            Item(
                onClick = touchAction {
                    runWithNotificationPermission {
                        scope.launch {
                            val compat = NotificationManagerCompat.from(context)
                            val req = DownloadWorkRequest(
                                workId = "998877",
                                kind = HistoryEntry.KIND_ILLUST,
                                illustType = 1,
                                title = resources.getString(R.string.dev_mock_work_title_6),
                                userName = resources.getString(R.string.dev_notif_sample_author),
                                typeLabel = "manga",
                                items = listOf(
                                    DownloadPageTarget.RemoteImage(0, "https://example.invalid/p0.jpg"),
                                    DownloadPageTarget.RemoteImage(1, "https://example.invalid/p1.jpg"),
                                    DownloadPageTarget.RemoteImage(2, "https://example.invalid/p2.jpg"),
                                ),
                            )
                            val total = req.items.size
                            for (done in 1..total) {
                                val progressSnap = DownloadTaskSnapshot(
                                    id = "dev_dl_1",
                                    request = req,
                                    status = DownloadTaskStatus.DOWNLOADING,
                                    completedIndices = (0 until done).toSet(),
                                    progressFraction = done.toFloat() / total,
                                    createdAt = System.currentTimeMillis(),
                                )
                                compat.notify(
                                    HikariNotificationManager.NOTIFICATION_ID_DOWNLOAD_ACTIVE,
                                    notifications.buildDownloadProgressNotification(progressSnap),
                                )
                                delay(450)
                            }
                            compat.cancel(HikariNotificationManager.NOTIFICATION_ID_DOWNLOAD_ACTIVE)
                            notifications.postDownloadTerminalNotification(
                                DownloadTaskSnapshot(
                                    id = "dev_dl_1",
                                    request = req,
                                    status = DownloadTaskStatus.COMPLETED,
                                    completedIndices = setOf(0, 1, 2),
                                    progressFraction = 1f,
                                    createdAt = System.currentTimeMillis(),
                                ),
                            )
                        }
                    }
                },
                trailing = { NextChevron() },
                summary = {
                    Text(
                        text = stringResource(R.string.dev_notif_download_desc),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
            ) {
                Text(
                    text = stringResource(R.string.dev_notif_download_title),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
            }
            Divider()
            Item(
                onClick = touchAction {
                    runWithNotificationPermission {
                        notifications.postAppUpdateNotification(
                            versionTag = "v0.2.2-dev",
                            summary = resources.getString(R.string.dev_notif_update_sample_body),
                        )
                        Toast.makeText(
                            context,
                            resources.getString(R.string.dev_notif_sent_toast),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                trailing = { NextChevron() },
                summary = {
                    Text(
                        text = stringResource(R.string.dev_notif_update_desc),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
            ) {
                Text(
                    text = stringResource(R.string.dev_notif_update_title),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
            }
            Divider()
            Item(
                modifier = Modifier.defaultMinSize(minHeight = CouiPageDefaults.rowMinHeight + 2.dp),
                contentPadding = PaddingValues(
                    start = CouiPageDefaults.rowPadding,
                    top = CouiPageDefaults.contentPadding,
                    end = CouiPageDefaults.rowPadding,
                    bottom = CouiPageDefaults.contentPadding + 2.dp,
                ),
                onClick = touchAction {
                    notifications.clearAllNotifications()
                    Toast.makeText(
                        context,
                        resources.getString(R.string.dev_notif_cleared_toast),
                        Toast.LENGTH_SHORT,
                    ).show()
                },
            ) {
                Text(
                    text = stringResource(R.string.dev_notif_clear_all),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.accent,
                )
            }
        }

        Group(title = stringResource(R.string.dev_group_ui_styles)) {
            val currentStyleLabel = stringResource(
                when (state.tagHeaderStyle) {
                    TagHeaderStyle.MAGAZINE_HERO -> R.string.dev_tag_header_style_magazine
                    TagHeaderStyle.COMPACT_PIXPEDIA -> R.string.dev_tag_header_style_compact
                    TagHeaderStyle.CLASSIC_NO_PIXPEDIA -> R.string.dev_tag_header_style_classic
                },
            )
            Item(
                onClick = touchAction { tagHeaderDialogVisible = true },
                trailing = { NextChevron() },
                summary = {
                    Text(
                        text = currentStyleLabel,
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
            ) {
                Text(
                    text = stringResource(R.string.dev_tag_header_style_title),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
            }
        }

        Group(title = stringResource(R.string.dev_group_simulation)) {
            DEV_MOCK_PAGES.forEachIndexed { index, spec ->
                if (index > 0) Divider()
                Item(
                    onClick = touchAction { onOpenMockPage(spec.key) },
                    trailing = { NextChevron() },
                    summary = {
                        Text(
                            text = stringResource(spec.descRes),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    },
                ) {
                    Text(
                        text = stringResource(spec.titleRes),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title,
                    )
                }
            }
        }

        if (state.developerModeEnabled) {
            Spacer(Modifier.height(4.dp))
            Group {
                Item(
                    onClick = touchAction {
                        settings.setDeveloperModeEnabled(false)
                        onBack()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.dev_exit_mode),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.accent,
                    )
                }
            }
        }
    }

    val styleChoices = listOf(
        CouiSingleChoiceItem(
            value = TagHeaderStyle.MAGAZINE_HERO,
            text = stringResource(R.string.dev_tag_header_style_magazine),
        ),
        CouiSingleChoiceItem(
            value = TagHeaderStyle.COMPACT_PIXPEDIA,
            text = stringResource(R.string.dev_tag_header_style_compact),
        ),
        CouiSingleChoiceItem(
            value = TagHeaderStyle.CLASSIC_NO_PIXPEDIA,
            text = stringResource(R.string.dev_tag_header_style_classic),
        ),
    )
    SingleChoiceDialog(
        visible = tagHeaderDialogVisible,
        title = stringResource(R.string.dev_tag_header_style_title),
        items = styleChoices,
        selectedValue = state.tagHeaderStyle,
        placement = rememberAdaptiveDialogPlacement(),
        onItemSelected = touchSelection { chosen ->
            settings.setTagHeaderStyle(chosen)
            tagHeaderDialogVisible = false
        },
        onDismissRequest = { tagHeaderDialogVisible = false },
        actionRows = listOf(
            listOf(
                CouiDialogAction(
                    text = stringResource(R.string.action_cancel),
                    onClick = touchAction { tagHeaderDialogVisible = false },
                ),
            ),
        ),
        backdrop = windowBackdrop,
    )
}
