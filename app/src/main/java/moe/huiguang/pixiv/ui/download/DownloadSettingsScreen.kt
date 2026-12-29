/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.download

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import moe.huiguang.pixiv.design.components.NavigationItem
import com.itos.coui.progressbar.CouiConicProgressRenderer
import com.itos.coui.progressbar.CouiProgressBarDefaults
import com.itos.coui.progressbar.ProgressBar
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.CouiTopAppBarButtonDefaults
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.media.DownloadFolderRule
import moe.huiguang.pixiv.data.media.DownloadManager
import moe.huiguang.pixiv.data.media.DownloadNameFormatter
import moe.huiguang.pixiv.data.media.DownloadSecurity
import moe.huiguang.pixiv.data.media.DownloadTaskSnapshot
import moe.huiguang.pixiv.data.media.DownloadTaskStatus
import moe.huiguang.pixiv.data.media.ImageDownloader
import moe.huiguang.pixiv.data.media.SingleFileVerifyStatus
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.components.GlowSurface
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.SwitchSettingItem
import moe.huiguang.pixiv.design.components.isDarkBackdrop
import moe.huiguang.pixiv.design.components.listMaxDecodeSizePx
import moe.huiguang.pixiv.design.components.resolveListThumbUrl
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.shape.CachedCouiShape
import moe.huiguang.pixiv.ui.common.SecondaryTopBar
import moe.huiguang.pixiv.ui.common.workTypeLabel

private val DownloadThumbShape = CachedCouiShape(12.dp, 3f)
private val DownloadTypeBadgeShape = CachedCouiShape(8.dp, 3f)

internal fun persistDownloadTreeUri(
    context: Context,
    settings: SettingsStore,
    uri: Uri?,
) {
    if (uri == null) return
    val state = settings.current
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    val raw = uri.toString()
    val isDefault = ImageDownloader.isDefaultDownloadUri(raw)
    val previousRaw = state.downloadTreeUri
    if (previousRaw.isNotBlank() && previousRaw != raw) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(Uri.parse(previousRaw), flags)
        }
    }
    val previousScanRaw = state.downloadScanTreeUri
    if (previousScanRaw.isNotBlank() && previousScanRaw != raw && previousScanRaw != previousRaw) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                Uri.parse(previousScanRaw),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }
    if (isDefault) {
        // Keep persisted read access so post-reinstall sync can scan Download/Hikari via SAF,
        // while writes continue using MediaStore.
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        settings.setDownloadScanTreeUri(raw)
        settings.setDownloadTreeUri("")
    } else {
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, flags)
        }
        settings.setDownloadTreeUri(raw)
        settings.setDownloadScanTreeUri(raw)
    }
}

/** Download center & storage/rule configuration secondary screen. */
@Composable
fun DownloadSettingsScreen(
    settings: SettingsStore,
    downloadManager: DownloadManager,
    onBack: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenNameFormat: () -> Unit,
    onOpenFolderRule: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val effectDark = isDarkBackdrop(colors.background)
    val backdrop = rememberCouiBackdrop()
    val staticBackdrop = rememberCouiBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val scroll = rememberScrollState()
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var openingExternal by remember { mutableStateOf(false) }
    val state by settings.state.collectAsState()
    val currentTask by downloadManager.currentTask.collectAsState()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val downloadDirPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        persistDownloadTreeUri(context, settings, uri)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        // Flat opaque sibling source for GlowSurface buttons inside cards.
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
                    // 1. Compact current progress card (standard non-glass Group card)
                    Group(title = stringResource(R.string.download_section_progress)) {
                        CurrentDownloadCard(
                            task = currentTask,
                            listQuality = state.listQuality,
                            blurMask = { xRestrict, aiType ->
                                state.contentFilter.shouldBlur(xRestrict, aiType)
                            },
                            dark = dark,
                            effectDark = effectDark,
                            staticBackdrop = staticBackdrop,
                            onPause = { downloadManager.pause() },
                            onResume = { downloadManager.resume() },
                            onCancel = { downloadManager.cancel() },
                            onRetry = { downloadManager.retry() },
                            onOpenWith = { task ->
                                if (!openingExternal) {
                                    openingExternal = true
                                    scope.launch {
                                        try {
                                            val firstUri = task.savedUris.firstOrNull()
                                            val fp = task.pageFingerprints.values.firstOrNull { it.uri == firstUri }
                                                ?: task.pageFingerprints.values.firstOrNull()
                                            val blocked = openUriWithSystemChooserAsync(
                                                context = context,
                                                uriString = firstUri,
                                                expectedSha256 = fp?.sha256,
                                                expectedSize = fp?.byteSize,
                                                expectNovelText = task.request.kind == HistoryEntry.KIND_NOVEL,
                                            )
                                            if (blocked != null) {
                                                val res = when (blocked) {
                                                    SingleFileVerifyStatus.MODIFIED,
                                                    SingleFileVerifyStatus.UNSAFE_FORMAT,
                                                    SingleFileVerifyStatus.TOO_LARGE -> R.string.download_open_blocked_tampered
                                                    else -> R.string.download_file_missing
                                                }
                                                Toast.makeText(
                                                    context,
                                                    resources.getString(res),
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                        } finally {
                                            openingExternal = false
                                        }
                                    }
                                }
                            },
                        )
                    }

                    // 2. Download history entry
                    Group(title = stringResource(R.string.download_section_history)) {
                        NavigationItem(
                            onClick = onOpenHistory,
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = stringResource(
                                        R.string.download_history_summary,
                                        state.downloadHistory.size,
                                    ),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.download_history_title),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                    }

                    // 3. Files & path section
                    Group(title = stringResource(R.string.download_section_files)) {
                        Item(
                            onClick = touchAction {
                                val initial = state.downloadTreeUri
                                    .takeIf { it.isNotBlank() }
                                    ?.let(Uri::parse)
                                downloadDirPicker.launch(initial)
                            },
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = ImageDownloader.formatTreeUriPath(state.downloadTreeUri),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_download_path),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        val displayTemplate = localizeDownloadTemplate(
                            template = state.downloadNameFormat.ifBlank {
                                DownloadNameFormatter.DEFAULT_TEMPLATE
                            },
                            illustIdLabel = stringResource(R.string.download_var_illust_id),
                            pageLabel = stringResource(R.string.download_var_page),
                            titleLabel = stringResource(R.string.share_var_title),
                            userIdLabel = stringResource(R.string.share_var_user_id),
                            userNameLabel = stringResource(R.string.share_var_user_name),
                        )
                        NavigationItem(
                            onClick = onOpenNameFormat,
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = stringResource(
                                        R.string.download_name_format_current,
                                        displayTemplate,
                                    ),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.download_name_format_title),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        SwitchSettingItem(
                            title = stringResource(R.string.download_auto_folder_title),
                            summary = stringResource(R.string.download_auto_folder_summary),
                            checked = state.downloadAutoFolder,
                            onCheckedChange = { settings.setDownloadAutoFolder(it) },
                        )
                        if (state.downloadAutoFolder) {
                            Divider()
                            NavigationItem(
                                onClick = onOpenFolderRule,
                                trailing = { NextChevron() },
                                summary = {
                                    Text(
                                        text = stringResource(
                                            R.string.download_folder_rule_current,
                                            stringResource(folderRuleTitleRes(state.downloadFolderRule)),
                                        ),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                            ) {
                                Text(
                                    text = stringResource(R.string.download_folder_rule_sub_title),
                                    kind = CouiTextKind.ItemTitle,
                                    color = colors.title,
                                )
                            }
                        }
                    }

                    // 4. Task concurrency management
                    Group(title = stringResource(R.string.download_section_tasks)) {
                        Item(
                            trailing = {
                                ConcurrencyStepper(
                                    value = state.downloadConcurrency,
                                    min = SettingsStore.MIN_DOWNLOAD_CONCURRENCY,
                                    max = SettingsStore.MAX_DOWNLOAD_CONCURRENCY,
                                    staticBackdrop = staticBackdrop,
                                    dark = effectDark,
                                    onValueChange = { settings.setDownloadConcurrency(it) },
                                )
                            },
                            summary = {
                                Text(
                                    text = stringResource(R.string.download_concurrency_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.download_concurrency_title),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                }
            }
        }

        SecondaryTopBar(
            title = stringResource(R.string.download_title),
            backdrop = backdrop,
            onBack = onBack,
        )
    }
}

@Composable
private fun CurrentDownloadCard(
    task: DownloadTaskSnapshot?,
    listQuality: ImageQuality,
    blurMask: (Int, Int) -> Boolean,
    dark: Boolean,
    effectDark: Boolean,
    staticBackdrop: CouiBackdrop,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onOpenWith: (DownloadTaskSnapshot) -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val accent = CouiTheme.colorSchemeFor(dark).controlAccent
    val progressTrackColor = CouiProgressBarDefaults.trackColor(dark = dark)
    val progressTextColor = CouiProgressBarDefaults.textColor(dark = dark)
    val renderer = remember { runCatching { CouiConicProgressRenderer() }.getOrNull() }
    val status = task?.status
    val isDownloading = status == DownloadTaskStatus.DOWNLOADING
    val isPaused = status == DownloadTaskStatus.PAUSED
    val isCompleted = status == DownloadTaskStatus.COMPLETED

    val progress = task?.progressFraction?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
    val gif = isDownloading && task?.request?.illustType == 2
    val encoding = gif && progress >= moe.huiguang.pixiv.data.media.ImageDownloader.GIF_DOWNLOAD_SHARE
    val countText = if (gif) {
        stringResource(if (encoding) R.string.ugoira_encoding else R.string.ugoira_fetching)
    } else if (task != null) "\u2066${task.completedCount} / ${task.totalCount}\u2069" else "\u20660 / 0\u2069"
    val speedText = when (status) {
        DownloadTaskStatus.DOWNLOADING -> if (encoding) "${(progress * 100).toInt()}%" else DownloadManager.formatSpeed(task.bytesPerSecond)
        DownloadTaskStatus.COMPLETED -> stringResource(R.string.download_status_done)
        DownloadTaskStatus.PAUSED -> stringResource(R.string.download_status_paused)
        DownloadTaskStatus.CANCELLED -> stringResource(R.string.download_status_cancelled)
        DownloadTaskStatus.FAILED -> stringResource(R.string.download_status_failed)
        null -> stringResource(R.string.download_speed_idle)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        // Task artwork header: enlarged thumbnail top-aligned with title, PID, author & type pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            val resolvedThumb = task?.request?.thumbUrl?.let { resolveListThumbUrl(it, listQuality) }.orEmpty()
            val shouldBlur = task != null && blurMask(task.request.xRestrict, task.request.aiType)
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(DownloadThumbShape)
                    .background(colors.background)
                    .border(0.5.dp, colors.divider, DownloadThumbShape),
                contentAlignment = Alignment.Center,
            ) {
                if (resolvedThumb.isNotBlank()) {
                    RetryableImage(
                        url = resolvedThumb,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        placeholderColor = colors.background,
                        allowRgb565 = true,
                        maxDecodeSizePx = if (shouldBlur) 64 else listMaxDecodeSizePx(listQuality),
                        modifier = Modifier
                            .matchParentSize()
                            .then(if (shouldBlur) Modifier.blur(6.dp) else Modifier),
                    )
                } else {
                    Image(
                        imageVector = LucideThin.Download,
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(colors.summary),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = task?.request?.title?.ifBlank { task.request.workId }
                        ?: stringResource(R.string.download_no_task),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (task != null) {
                    Text(
                        text = "PID ${task.request.workId}",
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val author = task.request.userName
                    if (author.isNotBlank()) {
                        Text(
                            text = author,
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (task != null) {
                Spacer(Modifier.width(8.dp))
                val typeText = task.request.typeLabel.ifBlank {
                    workTypeLabel(task.request.kind, task.request.illustType)
                }
                Box(
                    modifier = Modifier
                        .background(accent.copy(alpha = 0.12f), DownloadTypeBadgeShape)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = typeText,
                        style = TextStyle(
                            color = accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Direct theme-aware progress bar: conic light cone only displays in dark mode
        if (renderer != null) {
            ProgressBar(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp),
                progress = progress,
                playing = isDownloading && dark,
                onSeek = null,
                showConicLight = isDownloading && dark,
                expandBackgroundOnPress = false,
                renderer = renderer,
                dark = dark,
                color = accent,
                trackColor = progressTrackColor,
                textStyle = CouiProgressBarDefaults.textStyle(progressTextColor),
                elapsedText = { countText },
                durationText = speedText,
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BasicText(
                    text = countText,
                    style = TextStyle(color = progressTextColor, fontSize = 11.sp),
                )
                Box(
                    Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(progressTrackColor),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(accent),
                    )
                }
                BasicText(
                    text = speedText,
                    style = TextStyle(color = progressTextColor, fontSize = 11.sp),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Full COUI GlowSurface controls: [ X ]  ( Pause/Play/Done )  [ Retry ]   [ Open-With Folder ]
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Spacer(Modifier.width(36.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val canCancel = isDownloading || isPaused
                GlowCardActionButton(
                    icon = LucideThin.X,
                    contentDescription = stringResource(R.string.action_cancel),
                    enabled = canCancel,
                    backdrop = staticBackdrop,
                    dark = effectDark,
                    onClick = onCancel,
                )

                val centerIcon = when (status) {
                    DownloadTaskStatus.DOWNLOADING -> LucideThin.Pause
                    DownloadTaskStatus.COMPLETED -> LucideThin.Check
                    else -> LucideThin.Play
                }
                val centerDesc = when (status) {
                    DownloadTaskStatus.DOWNLOADING -> stringResource(R.string.download_action_pause)
                    DownloadTaskStatus.COMPLETED -> stringResource(R.string.download_status_done)
                    else -> stringResource(R.string.download_action_resume)
                }
                val centerInteractive = isDownloading || isPaused
                GlowPrimaryCardActionButton(
                    icon = centerIcon,
                    contentDescription = centerDesc,
                    highlighted = isDownloading || isPaused || isCompleted,
                    enabled = centerInteractive,
                    accent = accent,
                    backdrop = staticBackdrop,
                    dark = effectDark,
                    onClick = {
                        if (isDownloading) onPause() else if (isPaused) onResume()
                    },
                )

                val canRetry = task != null && !isDownloading
                GlowCardActionButton(
                    icon = LucideThin.RotateCcw,
                    contentDescription = stringResource(R.string.action_retry),
                    enabled = canRetry,
                    backdrop = staticBackdrop,
                    dark = effectDark,
                    onClick = onRetry,
                )
            }

            val canOpenWith = task != null && task.savedUris.isNotEmpty()
            GlowCardActionButton(
                icon = LucideThin.Folder,
                contentDescription = stringResource(R.string.download_action_open_with),
                enabled = canOpenWith,
                backdrop = staticBackdrop,
                dark = effectDark,
                onClick = { task?.let(onOpenWith) },
            )
        }
    }
}

@Composable
private fun GlowCardActionButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    backdrop: CouiBackdrop,
    dark: Boolean,
    onClick: () -> Unit,
    size: Dp = 36.dp,
) {
    val colors = CouiPageDefaults.themeColors()
    GlowSurface(
        backdrop = backdrop,
        dark = dark,
        modifier = Modifier
            .size(size)
            .semantics { this.contentDescription = contentDescription },
        shape = CouiTopAppBarButtonDefaults.circleShape,
        cornerWeight = 2f,
        preset = SpotlightPreset.OpaqueSmall2,
        blurRadius = 20f,
        whiteMaterial = true,
        interactive = enabled,
        onClick = if (enabled) {
            {
                onClick()
            }
        } else {
            null
        },
        foregroundComposition = true,
        staticSurface = true,
    ) {
        Image(
            imageVector = icon,
            contentDescription = null,
            colorFilter = ColorFilter.tint(if (enabled) colors.title else colors.disabled),
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun GlowPrimaryCardActionButton(
    icon: ImageVector,
    contentDescription: String,
    highlighted: Boolean,
    enabled: Boolean,
    accent: Color,
    backdrop: CouiBackdrop,
    dark: Boolean,
    onClick: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val iconColor = if (highlighted) Color.White else colors.disabled
    GlowSurface(
        backdrop = backdrop,
        dark = dark,
        modifier = Modifier
            .size(42.dp)
            .semantics { this.contentDescription = contentDescription },
        shape = CouiTopAppBarButtonDefaults.circleShape,
        cornerWeight = 1f,
        preset = SpotlightPreset.ChipTab,
        whiteMaterial = !highlighted,
        colored = if (highlighted) accent else null,
        interactive = enabled,
        onClick = if (enabled) {
            {
                onClick()
            }
        } else {
            null
        },
        foregroundComposition = true,
        staticSurface = true,
    ) {
        Image(
            imageVector = icon,
            contentDescription = null,
            colorFilter = ColorFilter.tint(iconColor),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun ConcurrencyStepper(
    value: Int,
    min: Int,
    max: Int,
    staticBackdrop: CouiBackdrop,
    dark: Boolean,
    onValueChange: (Int) -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlowCardActionButton(
            icon = LucideThin.Minus,
            contentDescription = stringResource(R.string.download_concurrency_decrease),
            enabled = value > min,
            backdrop = staticBackdrop,
            dark = dark,
            onClick = { onValueChange(value - 1) },
            size = 32.dp,
        )
        BasicText(
            text = value.toString(),
            style = TextStyle(
                color = colors.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
            ),
        )
        GlowCardActionButton(
            icon = LucideThin.Plus,
            contentDescription = stringResource(R.string.download_concurrency_increase),
            enabled = value < max,
            backdrop = staticBackdrop,
            dark = dark,
            onClick = { onValueChange(value + 1) },
            size = 32.dp,
        )
    }
}

internal fun folderRuleTitleRes(rule: DownloadFolderRule): Int = when (rule) {
    DownloadFolderRule.BY_ARTIST -> R.string.download_rule_artist_title
    DownloadFolderRule.BY_ARTIST_ID -> R.string.download_rule_artist_id_title
    DownloadFolderRule.BY_WORK -> R.string.download_rule_work_title
    DownloadFolderRule.BY_ARTIST_WORK -> R.string.download_rule_artist_work_title
    DownloadFolderRule.BY_TYPE -> R.string.download_rule_type_title
    DownloadFolderRule.BY_MONTH -> R.string.download_rule_month_title
}

internal fun localizeDownloadTemplate(
    template: String,
    illustIdLabel: String,
    pageLabel: String,
    titleLabel: String,
    userIdLabel: String,
    userNameLabel: String,
): String = template
    .replace("{illust_id}", "{$illustIdLabel}")
    .replace("{page}", "{$pageLabel}")
    .replace("{title}", "{$titleLabel}")
    .replace("{user_id}", "{$userIdLabel}")
    .replace("{user_name}", "{$userNameLabel}")

/**
 * Runs integrity & magic-MIME verification on [Dispatchers.IO] and opens the system
 * chooser on [Dispatchers.Main]. Returns `null` on success, or the blocking status.
 */
internal suspend fun openUriWithSystemChooserAsync(
    context: Context,
    uriString: String?,
    expectedSha256: String? = null,
    expectedSize: Long? = null,
    expectNovelText: Boolean? = null,
): SingleFileVerifyStatus? {
    val raw = uriString?.takeIf { it.isNotBlank() } ?: return SingleFileVerifyStatus.MISSING
    val verify = withContext(Dispatchers.IO) {
        DownloadSecurity.verifyContentUri(
            context = context,
            uriString = raw,
            expectedSha256 = expectedSha256,
            expectedSize = expectedSize,
            expectNovelText = expectNovelText,
        )
    }
    if (verify.status != SingleFileVerifyStatus.VERIFIED &&
        verify.status != SingleFileVerifyStatus.UNVERIFIED_NO_HASH
    ) {
        return verify.status
    }
    if (!DownloadSecurity.isSafeExternalOpenMime(verify.detectedMime)) {
        return SingleFileVerifyStatus.UNSAFE_FORMAT
    }
    val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return SingleFileVerifyStatus.MISSING
    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, verify.detectedMime)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(viewIntent, context.getString(R.string.download_action_open_with)).apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val started = runCatching { context.startActivity(chooser) }.isSuccess
    return if (started) null else SingleFileVerifyStatus.MISSING
}
