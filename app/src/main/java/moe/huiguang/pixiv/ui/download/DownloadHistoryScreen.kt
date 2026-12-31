/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.download

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.media.DiscoveredExternalFile
import moe.huiguang.pixiv.data.media.DownloadHistoryRecord
import moe.huiguang.pixiv.data.media.DownloadManager
import moe.huiguang.pixiv.data.media.DownloadSyncReport
import moe.huiguang.pixiv.data.media.ExternalOnlineVerifyOutcome
import moe.huiguang.pixiv.data.media.ImageDownloader
import moe.huiguang.pixiv.data.media.SingleFileVerifyStatus
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.FloatingSegmentedControl
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.SwipeRevealRow
import moe.huiguang.pixiv.design.components.SwipeRevealState
import moe.huiguang.pixiv.design.components.TabActionBar
import moe.huiguang.pixiv.design.components.WorkRowBody
import moe.huiguang.pixiv.design.components.dismissSwipeOnOutsideTap
import moe.huiguang.pixiv.design.components.isDarkBackdrop
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.rememberIsLandscapeSplit
import moe.huiguang.pixiv.ui.common.SecondaryTopBar
import moe.huiguang.pixiv.ui.common.rememberTopBarMenuBounds
import moe.huiguang.pixiv.ui.common.smoothScrollListToTop
import moe.huiguang.pixiv.ui.common.workMeta
import java.util.Locale

/**
 * Completed & failed download records screen, matching HistoryScreen's
 * WorkRow + SwipeRevealRow + TabActionBar layout.
 *
 * Performance & security guarantees:
 * - Opens in O(1) without scanning, hashing, or making Pixiv network calls.
 * - Sync check is strictly zero-Pixiv-network; unknown files stay isolated.
 * - Online verification requires explicit single-item user confirmation.
 */
@Composable
fun DownloadHistoryScreen(
    settings: SettingsStore,
    onBack: () -> Unit,
    onOpenWork: (kind: String, id: String) -> Unit,
    downloadManager: DownloadManager? = null,
    api: PixivApi? = null,
) {
    val state by settings.state.collectAsState()
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    var syncing by remember { mutableStateOf(false) }
    var lastReport by remember { mutableStateOf<DownloadSyncReport?>(null) }
    var unverifiedFiles by remember { mutableStateOf<List<DiscoveredExternalFile>>(emptyList()) }
    var verifyingUri by remember { mutableStateOf<String?>(null) }
    var openingExternal by remember { mutableStateOf(false) }
    var hasScanAccess by remember(downloadManager) {
        mutableStateOf(downloadManager?.hasPersistedScanTreeAccess() == true)
    }

    fun runSync(deepHashCheck: Boolean) {
        val manager = downloadManager ?: return
        if (syncing) return
        syncing = true
        scope.launch {
            try {
                val report = manager.syncDownloadRecords(deepHashCheck = deepHashCheck)
                lastReport = report
                unverifiedFiles = report.unverifiedFiles
                hasScanAccess = manager.hasPersistedScanTreeAccess()
                val msg = resources.getString(
                    R.string.download_sync_done_toast,
                    report.checkedCount,
                    report.verifiedCount,
                    report.modifiedCount + report.missingCount,
                    report.unverifiedFiles.size,
                )
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            } finally {
                syncing = false
            }
        }
    }

    val scanDirPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        settings.setDownloadScanTreeUri(uri.toString())
        hasScanAccess = downloadManager?.hasPersistedScanTreeAccess() == true
        Toast.makeText(
            context,
            resources.getString(R.string.download_scan_auth_granted_toast),
            Toast.LENGTH_SHORT,
        ).show()
        runSync(deepHashCheck = false)
    }

    fun launchScanDirectoryPicker() {
        val existingRaw = state.downloadScanTreeUri.ifBlank { state.downloadTreeUri }.trim()
        val initialUri = if (existingRaw.isNotEmpty()) {
            runCatching { Uri.parse(existingRaw) }.getOrNull()
        } else {
            runCatching {
                DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents",
                    "primary:Download/${ImageDownloader.DEFAULT_SUBDIR}",
                )
            }.getOrNull()
        }
        scanDirPicker.launch(initialUri)
    }

    fun verifySingle(file: DiscoveredExternalFile) {
        val manager = downloadManager ?: return
        val client = api ?: return
        if (verifyingUri != null) return
        verifyingUri = file.uri
        scope.launch {
            try {
                val outcome = manager.verifySingleExternalFileWithPixiv(file, client)
                val toastRes = when (outcome) {
                    ExternalOnlineVerifyOutcome.VERIFIED_IMPORTED -> {
                        unverifiedFiles = unverifiedFiles.filterNot { it.uri == file.uri }
                        R.string.download_verify_outcome_imported
                    }
                    ExternalOnlineVerifyOutcome.CONTENT_MISMATCH ->
                        R.string.download_verify_outcome_mismatch
                    ExternalOnlineVerifyOutcome.NOT_FOUND_ON_PIXIV ->
                        R.string.download_verify_outcome_not_found
                    ExternalOnlineVerifyOutcome.RATE_LIMITED ->
                        R.string.download_verify_outcome_rate_limited
                    ExternalOnlineVerifyOutcome.UNSAFE_LOCAL_FILE ->
                        R.string.download_verify_outcome_unsafe
                    ExternalOnlineVerifyOutcome.NETWORK_ERROR ->
                        R.string.download_verify_outcome_network_error
                }
                Toast.makeText(context, resources.getString(toastRes), Toast.LENGTH_SHORT).show()
            } finally {
                verifyingUri = null
            }
        }
    }

    DownloadHistoryContent(
        records = state.downloadHistory,
        listQuality = state.listQuality,
        contentFilter = state.contentFilter,
        bottomBarScrollToTop = state.bottomBarScrollToTop,
        leftHanded = state.leftHanded,
        initialFilter = state.downloadHistoryFilter,
        onFilterChanged = { settled ->
            if (settled != settings.current.downloadHistoryFilter) {
                settings.setDownloadHistoryFilter(settled)
            }
        },
        onBack = onBack,
        onOpenWork = onOpenWork,
        onDeleteRecord = { settings.removeDownloadHistory(it) },
        onClearAll = { settings.clearDownloadHistory() },
        onOpenExternalFile = { entry ->
            if (!openingExternal) {
                openingExternal = true
                scope.launch {
                    try {
                        val firstUri = entry.savedUris.firstOrNull()
                        val fp = entry.fileFingerprints.firstOrNull { it.uri == firstUri }
                            ?: entry.fileFingerprints.firstOrNull()
                        val blocked = openUriWithSystemChooserAsync(
                            context = context,
                            uriString = firstUri,
                            expectedSha256 = fp?.sha256,
                            expectedSize = fp?.byteSize,
                            expectNovelText = entry.kind == HistoryEntry.KIND_NOVEL,
                        )
                        if (blocked != null) {
                            val res = when (blocked) {
                                SingleFileVerifyStatus.MODIFIED,
                                SingleFileVerifyStatus.UNSAFE_FORMAT,
                                SingleFileVerifyStatus.TOO_LARGE -> R.string.download_open_blocked_tampered
                                else -> R.string.download_file_missing
                            }
                            Toast.makeText(context, resources.getString(res), Toast.LENGTH_SHORT).show()
                        }
                    } finally {
                        openingExternal = false
                    }
                }
            }
        },
        syncing = syncing,
        lastReport = lastReport,
        unverifiedFiles = unverifiedFiles,
        verifyingUri = verifyingUri,
        onSyncIncremental = if (downloadManager != null) ({ runSync(deepHashCheck = false) }) else null,
        onSyncDeep = if (downloadManager != null) ({ runSync(deepHashCheck = true) }) else null,
        needsDirectoryAccess = downloadManager != null &&
            !hasScanAccess &&
            (lastReport?.needsDirectoryAccess == true || state.downloadHistory.isEmpty()),
        onAuthorizeScanDirectory = if (downloadManager != null) (::launchScanDirectoryPicker) else null,
        onVerifyExternalFile = if (downloadManager != null && api != null) (::verifySingle) else null,
        onDismissExternalFile = { file ->
            unverifiedFiles = unverifiedFiles.filterNot { it.uri == file.uri }
        },
    )
}

@Composable
internal fun DownloadHistoryContent(
    records: List<DownloadHistoryRecord>,
    listQuality: ImageQuality,
    contentFilter: ContentFilter,
    bottomBarScrollToTop: Boolean,
    leftHanded: Boolean,
    initialFilter: Int,
    onFilterChanged: (Int) -> Unit = {},
    onBack: () -> Unit,
    onOpenWork: (kind: String, id: String) -> Unit,
    onDeleteRecord: (String) -> Unit,
    onClearAll: () -> Unit,
    onOpenExternalFile: (DownloadHistoryRecord) -> Unit,
    syncing: Boolean = false,
    lastReport: DownloadSyncReport? = null,
    unverifiedFiles: List<DiscoveredExternalFile> = emptyList(),
    verifyingUri: String? = null,
    onSyncIncremental: (() -> Unit)? = null,
    onSyncDeep: (() -> Unit)? = null,
    needsDirectoryAccess: Boolean = false,
    onAuthorizeScanDirectory: (() -> Unit)? = null,
    onVerifyExternalFile: ((DiscoveredExternalFile) -> Unit)? = null,
    onDismissExternalFile: ((DiscoveredExternalFile) -> Unit)? = null,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val scheme = CouiTheme.colorSchemeFor(dark)
    val backdrop = rememberCouiBackdrop()
    val staticBackdrop = rememberCouiBackdrop()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val scope = rememberCoroutineScope()

    var confirmClear by remember { mutableStateOf(false) }
    var tamperedRecord by remember { mutableStateOf<DownloadHistoryRecord?>(null) }
    var confirmVerifyFile by remember { mutableStateOf<DiscoveredExternalFile?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }

    var savedFilter by rememberSaveable { mutableIntStateOf(initialFilter.coerceIn(0, 2)) }
    val pagerState = rememberPagerState(initialPage = savedFilter, pageCount = { 3 })
    val filter by remember { derivedStateOf { pagerState.currentPage } }
    var selectedNavTab by rememberSaveable { mutableIntStateOf(savedFilter) }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress to pagerState.settledPage }
            .distinctUntilChanged()
            .collect { (scrolling, settled) ->
                savedFilter = settled
                if (!scrolling) {
                    selectedNavTab = settled
                    onFilterChanged(settled)
                }
            }
    }

    val swipeController = remember { SwipeRevealState() }
    val listStates = List(3) { index ->
        rememberSaveable(index, saver = LazyListState.Saver) { LazyListState() }
    }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val isLandscapeSplit = rememberIsLandscapeSplit()
    val filterLabels = listOf(
        stringResource(R.string.filter_all),
        stringResource(R.string.download_history_filter_done),
        stringResource(R.string.download_history_filter_failed),
    )

    LaunchedEffect(filter) { swipeController.close() }
    val activeListState = listStates[filter]
    LaunchedEffect(activeListState.isScrollInProgress) {
        if (activeListState.isScrollInProgress) swipeController.close()
    }

    val effectDark = isDarkBackdrop(colors.background)
    var scrollTopActive by remember { mutableStateOf(false) }
    var autoScrollingToTop by remember { mutableStateOf(false) }
    val activeFirstItem by remember(filter, listStates) {
        derivedStateOf { listStates[filter].firstVisibleItemIndex }
    }
    LaunchedEffect(filter, activeFirstItem, autoScrollingToTop) {
        if (autoScrollingToTop) {
            scrollTopActive = false
            if (activeFirstItem <= 1) {
                autoScrollingToTop = false
            }
        } else if (!scrollTopActive && activeFirstItem >= 5) {
            scrollTopActive = true
        } else if (scrollTopActive && activeFirstItem <= 1) {
            scrollTopActive = false
        }
    }

    val density = LocalDensity.current
    fun scrollToTop(targetPage: Int = filter) {
        autoScrollingToTop = true
        scrollTopActive = false
        scope.launch {
            try {
                smoothScrollListToTop(listState = listStates[targetPage], densityPx = density.density)
            } finally {
                autoScrollingToTop = false
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .dismissSwipeOnOutsideTap(swipeController),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(staticBackdrop)
                .background(colors.background),
        )
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 2,
                userScrollEnabled = true,
                modifier = Modifier.fillMaxSize(),
            ) { pageFilter ->
                val overscroll = rememberCouiOverscrollEffect()
                val pageListState = listStates[pageFilter]
                val entries = remember(records, pageFilter, contentFilter) {
                    records.filter { record ->
                        val matchesTab = when (pageFilter) {
                            1 -> record.status == DownloadHistoryRecord.STATUS_COMPLETED
                            2 -> record.status != DownloadHistoryRecord.STATUS_COMPLETED
                            else -> true
                        }
                        matchesTab && !contentFilter.shouldHide(record.xRestrict, record.aiType)
                    }
                }
                val showUnverified = pageFilter == 0 && unverifiedFiles.isNotEmpty()
                val showAuthPrompt = pageFilter == 0 && needsDirectoryAccess && onAuthorizeScanDirectory != null
                val hasAnyContent = entries.isNotEmpty() || showUnverified || showAuthPrompt
                LazyColumn(
                    state = pageListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .overscroll(overscroll),
                    contentPadding = PaddingValues(
                        top = statusTop + 56.dp + 8.dp,
                        bottom = navBottom + if (isLandscapeSplit) 24.dp else 88.dp,
                    ),
                ) {
                    if (pageFilter == 0 && lastReport != null) {
                        item(key = "sync-report") {
                            CenteredReadableBox {
                                val reportSummary = stringResource(
                                    R.string.download_sync_report_summary,
                                    lastReport.checkedCount,
                                    lastReport.verifiedCount,
                                    lastReport.modifiedCount,
                                    lastReport.missingCount,
                                    lastReport.restoredFromManifestCount,
                                    lastReport.unverifiedFiles.size,
                                )
                                val text = if (lastReport.truncated) {
                                    "$reportSummary · ${stringResource(R.string.download_sync_report_truncated)}"
                                } else {
                                    reportSummary
                                }
                                Text(
                                    text = text,
                                    kind = CouiTextKind.ItemSummary,
                                    color = if (lastReport.modifiedCount > 0) Color(0xFFD93025) else colors.summary,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }

                    val authorizeAction = onAuthorizeScanDirectory
                    if (showAuthPrompt) {
                        item(key = "scan-auth-prompt") {
                            CenteredReadableBox {
                                Group {
                                    Item(
                                        onClick = touchAction { authorizeAction() },
                                        trailing = { NextChevron() },
                                    ) {
                                        Column(Modifier.fillMaxWidth()) {
                                            Text(
                                                text = stringResource(R.string.download_scan_auth_title),
                                                kind = CouiTextKind.ItemTitle,
                                                color = colors.title,
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(R.string.download_scan_auth_summary),
                                                kind = CouiTextKind.ItemSummary,
                                                color = colors.summary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        item(key = "scan-auth-spacer") { Spacer(Modifier.height(8.dp)) }
                    }

                    if (!hasAnyContent) {
                        item(key = "empty-$pageFilter") {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 72.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.download_history_empty),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            }
                        }
                    } else {
                        items(
                            items = entries,
                            key = { it.id },
                            contentType = { "downloadHistoryRow" },
                        ) { entry ->
                            val statusText = when (entry.status) {
                                DownloadHistoryRecord.STATUS_COMPLETED ->
                                    stringResource(R.string.download_status_done)
                                DownloadHistoryRecord.STATUS_CANCELLED ->
                                    stringResource(R.string.download_status_cancelled)
                                else -> stringResource(R.string.download_status_failed)
                            }
                            val integrityLabel = when (entry.integrityState) {
                                DownloadHistoryRecord.INTEGRITY_VERIFIED ->
                                    stringResource(R.string.download_integrity_verified)
                                DownloadHistoryRecord.INTEGRITY_MODIFIED ->
                                    stringResource(R.string.download_integrity_modified)
                                DownloadHistoryRecord.INTEGRITY_MISSING ->
                                    stringResource(R.string.download_integrity_missing)
                                else -> null
                            }
                            val baseMeta = workMeta(entry.kind, entry.illustType, entry.workId)
                            val rowMeta = buildString {
                                append("$baseMeta · $statusText (${entry.completedCount}/${entry.totalCount})")
                                if (!integrityLabel.isNullOrBlank()) {
                                    append(" · ")
                                    append(integrityLabel)
                                }
                            }
                            val routeKind = when {
                                entry.kind == HistoryEntry.KIND_NOVEL -> "novel"
                                entry.illustType == 1 -> "manga"
                                else -> "illust"
                            }
                            val isTampered = entry.integrityState == DownloadHistoryRecord.INTEGRITY_MODIFIED
                            val isMissing = entry.integrityState == DownloadHistoryRecord.INTEGRITY_MISSING
                            CenteredReadableBox {
                                SwipeRevealRow(
                                    rowKey = entry.id,
                                    controller = swipeController,
                                    backdrop = staticBackdrop,
                                    onClick = {
                                        if (isTampered) {
                                            tamperedRecord = entry
                                        } else {
                                            onOpenWork(routeKind, entry.workId)
                                        }
                                    },
                                    onDelete = { onDeleteRecord(entry.id) },
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        WorkRowBody(
                                            isNovel = entry.kind == HistoryEntry.KIND_NOVEL,
                                            thumbUrl = entry.thumbUrl,
                                            title = entry.title,
                                            author = entry.userName,
                                            meta = rowMeta,
                                            listQuality = listQuality,
                                            xRestrict = entry.xRestrict,
                                            aiType = entry.aiType,
                                            contentFilter = contentFilter,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (isTampered || isMissing) {
                                            Spacer(Modifier.width(6.dp))
                                            Image(
                                                imageVector = LucideThin.X,
                                                contentDescription = integrityLabel,
                                                colorFilter = ColorFilter.tint(
                                                    if (isTampered) Color(0xFFD93025) else colors.summary,
                                                ),
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                        if (entry.savedUris.isNotEmpty() && !isMissing) {
                                            Spacer(Modifier.width(8.dp))
                                            CircleTopBarButton(
                                                icon = LucideThin.Folder,
                                                contentDescription = stringResource(R.string.download_action_open_with),
                                                onClick = {
                                                    if (isTampered) {
                                                        tamperedRecord = entry
                                                    } else {
                                                        onOpenExternalFile(entry)
                                                    }
                                                },
                                                backdrop = staticBackdrop,
                                                dark = effectDark,
                                                size = 38.dp,
                                                blurRadius = 20f,
                                                staticSurface = true,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (showUnverified) {
                            item(key = "unverified-spacer") { Spacer(Modifier.height(12.dp)) }
                            item(key = "unverified-group") {
                                CenteredReadableBox {
                                    Group(title = stringResource(R.string.download_unverified_group_title)) {
                                        unverifiedFiles.forEach { file ->
                                            val isNovel = file.displayName.endsWith(".txt", ignoreCase = true) ||
                                                file.mimeType.equals("text/plain", ignoreCase = true)
                                            val isVerifying = verifyingUri == file.uri
                                            Item(
                                                onClick = touchAction {
                                                    if (onVerifyExternalFile != null && !isVerifying) {
                                                        confirmVerifyFile = file
                                                    }
                                                },
                                                trailing = {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        if (onVerifyExternalFile != null) {
                                                            Text(
                                                                text = stringResource(
                                                                    if (isVerifying) R.string.download_unverified_verifying
                                                                    else R.string.download_unverified_action_verify,
                                                                ),
                                                                kind = CouiTextKind.ItemSummary,
                                                                color = if (isVerifying) colors.summary else scheme.controlAccent,
                                                                modifier = Modifier.padding(end = 8.dp),
                                                            )
                                                        }
                                                        if (onDismissExternalFile != null) {
                                                            CircleTopBarButton(
                                                                icon = LucideThin.X,
                                                                contentDescription = stringResource(R.string.action_cancel),
                                                                onClick = { onDismissExternalFile(file) },
                                                                backdrop = staticBackdrop,
                                                                dark = effectDark,
                                                                size = 30.dp,
                                                                blurRadius = 16f,
                                                                staticSurface = true,
                                                            )
                                                        }
                                                    }
                                                },
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Image(
                                                        imageVector = if (isNovel) CouiIcons.Filled.BookOpen else CouiIcons.Outlined.Photo,
                                                        contentDescription = null,
                                                        colorFilter = ColorFilter.tint(colors.summary),
                                                        modifier = Modifier.size(22.dp),
                                                    )
                                                    Spacer(Modifier.width(12.dp))
                                                    Column(Modifier.weight(1f)) {
                                                        Text(
                                                            text = file.displayName,
                                                            kind = CouiTextKind.ItemTitle,
                                                            color = colors.title,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                        val sizeLabel = formatExternalFileSize(file.byteSize)
                                                        Text(
                                                            text = "${stringResource(R.string.download_unverified_label)} · $sizeLabel",
                                                            kind = CouiTextKind.ItemSummary,
                                                            color = colors.summary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "bottom-spacer-$pageFilter") { Spacer(Modifier.height(8.dp)) }
                    }
                }
            }
        }

        if (!isLandscapeSplit) {
            val navItems = listOf(
                CouiNavigationItem(
                    title = filterLabels[0],
                    icon = CouiIcons.Outlined.LayoutSpliced,
                    selectedIcon = CouiIcons.Filled.Grid,
                ),
                CouiNavigationItem(
                    title = filterLabels[1],
                    icon = LucideThin.Check,
                    selectedIcon = LucideThin.Check,
                ),
                CouiNavigationItem(
                    title = filterLabels[2],
                    icon = LucideThin.X,
                    selectedIcon = LucideThin.X,
                ),
            )
            TabActionBar(
                backdrop = backdrop,
                items = navItems,
                selectedIndex = selectedNavTab,
                onSelection = { target ->
                    selectedNavTab = target
                    scope.launch { pagerState.animateScrollToPage(target) }
                },
                onDoubleTap = { target -> scrollToTop(target) },
                primaryVisible = bottomBarScrollToTop && scrollTopActive && !autoScrollingToTop,
                primaryDescription = stringResource(R.string.action_scroll_to_top),
                onPrimaryClick = { scrollToTop(filter) },
                primaryOnLeft = leftHanded,
                dark = effectDark,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        val landscapeSwitcher: (@Composable () -> Unit)? = if (isLandscapeSplit) {
            {
                FloatingSegmentedControl(
                    labels = filterLabels,
                    selectedIndex = selectedNavTab,
                    onSelected = { target ->
                        selectedNavTab = target
                        scope.launch { pagerState.animateScrollToPage(target) }
                    },
                    backdrop = backdrop,
                    dark = dark,
                )
            }
        } else {
            null
        }
        val switcherAtStart = if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) {
            !leftHanded
        } else {
            leftHanded
        }
        SecondaryTopBar(
            title = stringResource(R.string.download_history_title),
            backdrop = backdrop,
            onBack = onBack,
            afterTitle = if (switcherAtStart && landscapeSwitcher != null) {
                { landscapeSwitcher() }
            } else {
                null
            },
            trailing = {
                if (!switcherAtStart && landscapeSwitcher != null) {
                    landscapeSwitcher()
                    Spacer(Modifier.width(8.dp))
                }
                if (onSyncIncremental != null) {
                    val syncModifier = if (syncing) {
                        val rotation = rememberInfiniteTransition(label = "syncSpin").animateFloat(
                            initialValue = 0f,
                            targetValue = 360f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(durationMillis = 900, easing = LinearEasing),
                                repeatMode = RepeatMode.Restart,
                            ),
                            label = "syncAngle",
                        )
                        Modifier.graphicsLayer { rotationZ = -rotation.value }
                    } else Modifier
                    CircleTopBarButton(
                        icon = LucideThin.RotateCcw,
                        contentDescription = stringResource(R.string.download_sync_action),
                        onClick = { if (!syncing) onSyncIncremental() },
                        backdrop = backdrop,
                        dark = dark,
                        blurRadius = 20f,
                        enabled = !syncing,
                        modifier = syncModifier,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                val menuBounds = rememberTopBarMenuBounds(offsetY = 8.dp)
                Box(menuBounds.anchorModifier) {
                    CircleTopBarButton(
                        icon = CouiIcons.Filled.More,
                        contentDescription = stringResource(R.string.action_more),
                        onClick = { menuExpanded = true },
                        backdrop = backdrop,
                        dark = dark,
                        blurRadius = 20f,
                    )
                    Menu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        showSelectionCheckmark = true,
                        modifier = menuBounds.menuModifier(minWidth = 188.dp),
                        offset = DpOffset(0.dp, 8.dp),
                        items = buildList {
                            add(CouiMenuItem(value = 0, text = filterLabels[0], selected = filter == 0))
                            add(CouiMenuItem(value = 1, text = filterLabels[1], selected = filter == 1))
                            add(CouiMenuItem(value = 2, text = filterLabels[2], selected = filter == 2))
                            if (onAuthorizeScanDirectory != null) {
                                add(
                                    CouiMenuItem(
                                        value = 5,
                                        text = stringResource(R.string.download_scan_auth_action),
                                        dividerBefore = true,
                                        enabled = !syncing,
                                    ),
                                )
                            }
                            if (onSyncDeep != null) {
                                add(
                                    CouiMenuItem(
                                        value = 4,
                                        text = stringResource(R.string.download_sync_deep_action),
                                        dividerBefore = onAuthorizeScanDirectory == null,
                                        enabled = !syncing,
                                    ),
                                )
                            }
                            add(
                                CouiMenuItem(
                                    value = 3,
                                    text = stringResource(R.string.download_history_clear),
                                    dividerBefore = onSyncDeep == null && onAuthorizeScanDirectory == null,
                                    enabled = records.isNotEmpty(),
                                ),
                            )
                        },
                        onItemClick = touchSelection { item ->
                            menuExpanded = false
                            when (item.value) {
                                in 0..2 -> scope.launch { pagerState.animateScrollToPage(item.value) }
                                3 -> confirmClear = true
                                4 -> onSyncDeep?.invoke()
                                5 -> onAuthorizeScanDirectory?.invoke()
                            }
                        },
                    )
                }
            },
        )
    }

    val dialogMaterial = if (windowBackdrop != null) CouiDialogDefaults.material(dark) else null
    val destructiveColors = CouiDialogDefaults.primaryActionColors(CouiDialogDefaults.colors(dark).destructive)

    Dialog(
        visible = confirmClear,
        onDismissRequest = { confirmClear = false },
        title = stringResource(R.string.download_history_clear),
        message = stringResource(R.string.download_history_clear_message),
        placement = rememberAdaptiveDialogPlacement(),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.download_history_clear),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                onClearAll()
                confirmClear = false
            },
            style = CouiDialogActionStyle.Primary,
            colors = destructiveColors,
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { confirmClear = false },
        ),
    )

    val activeTampered = tamperedRecord
    Dialog(
        visible = activeTampered != null,
        onDismissRequest = { tamperedRecord = null },
        title = stringResource(R.string.download_tampered_dialog_title),
        message = stringResource(R.string.download_tampered_dialog_message),
        placement = rememberAdaptiveDialogPlacement(),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.download_tampered_open_online),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                val target = activeTampered
                tamperedRecord = null
                if (target != null) {
                    val routeKind = when {
                        target.kind == HistoryEntry.KIND_NOVEL -> "novel"
                        target.illustType == 1 -> "manga"
                        else -> "illust"
                    }
                    onOpenWork(routeKind, target.workId)
                }
            },
            style = CouiDialogActionStyle.Primary,
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { tamperedRecord = null },
        ),
    )

    val activeVerifyFile = confirmVerifyFile
    Dialog(
        visible = activeVerifyFile != null,
        onDismissRequest = { confirmVerifyFile = null },
        title = stringResource(R.string.download_verify_dialog_title),
        placement = rememberAdaptiveDialogPlacement(),
        message = activeVerifyFile?.let { f ->
            stringResource(
                R.string.download_verify_dialog_message,
                f.displayName,
                f.inferredWorkId ?: stringResource(R.string.download_unverified_unknown_id),
            )
        } ?: "",
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.download_unverified_action_verify),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                val target = activeVerifyFile
                confirmVerifyFile = null
                if (target != null) {
                    onVerifyExternalFile?.invoke(target)
                }
            },
            style = CouiDialogActionStyle.Primary,
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { confirmVerifyFile = null },
        ),
    )
}

private fun formatExternalFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) {
        return if (kb < 1.0) "$bytes B" else String.format(Locale.US, "%.0f KB", kb)
    }
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
