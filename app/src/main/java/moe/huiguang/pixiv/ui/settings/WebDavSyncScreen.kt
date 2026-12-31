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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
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
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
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
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.layout.rememberCouiImeInsets
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.textfield.TextField
import com.itos.coui.theme.CouiTheme
import java.text.SimpleDateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.net.isLocalNetworkPermissionRequired
import moe.huiguang.pixiv.data.net.sanitizeUserFacingError
import moe.huiguang.pixiv.permission.LocalNetworkPermission
import moe.huiguang.pixiv.permission.rememberLocalNetworkPermissionController
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.data.sync.SyncMode
import moe.huiguang.pixiv.data.sync.WebDavBackupEntry
import moe.huiguang.pixiv.data.sync.WebDavConfig
import moe.huiguang.pixiv.data.sync.WebDavSyncEngine
import moe.huiguang.pixiv.data.sync.WebDavSyncSummary
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.design.WindowWidthTier
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.SwitchSettingItem
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.rememberWindowWidthTier
import moe.huiguang.pixiv.storage.formatStorageBytes
import moe.huiguang.pixiv.ui.common.SecondaryTopBar
import moe.huiguang.pixiv.ui.common.SecureWindowEffect

private val PasswordMaskOutputTransformation = OutputTransformation {
    for (i in 0 until length) {
        replace(i, i + 1, "\u2022")
    }
}

/**
 * WebDAV cloud sync settings & control screen.
 *
 * All WebDAV credentials and the optional E2E sync passphrase are encrypted at
 * rest via Android Keystore (`CookieEncryptingKeyValueStore`), and account OAuth
 * tokens/cookies are ALWAYS encrypted with AES-256-GCM before leaving the device.
 */
@Composable
fun WebDavSyncScreen(
    settings: SettingsStore,
    syncEngine: WebDavSyncEngine,
    onBack: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val backdrop = rememberCouiBackdrop()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val autofillManager = LocalAutofillManager.current
    val locale = LocalLocale.current.platformLocale
    val resources = LocalResources.current
    val lanPermission = rememberLocalNetworkPermissionController(windowBackdrop = windowBackdrop)
    val lanDeniedMessage = resources.getString(R.string.local_network_permission_error)
    val isLargeScreen = rememberWindowWidthTier() != WindowWidthTier.Compact
    val state by settings.state.collectAsState()

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // Sensitive visibility toggles stay strictly in transient memory.
    var showPassword by remember { mutableStateOf(false) }
    var showPassphrase by remember { mutableStateOf(false) }
    SecureWindowEffect(active = showPassword || showPassphrase)

    val serverUrlState = rememberTextFieldState(initialText = state.webdavServerUrl)
    val usernameState = rememberTextFieldState(initialText = state.webdavUsername)
    val passwordState = remember { TextFieldState(initialText = state.webdavPassword) }
    val remoteDirState = rememberTextFieldState(initialText = state.webdavRemoteDir)
    val passphraseState = remember { TextFieldState(initialText = state.webdavPassphrase) }
    DisposableEffect(Unit) {
        onDispose {
            passwordState.clearText()
            passphraseState.clearText()
        }
    }

    LaunchedEffect(serverUrlState) {
        snapshotFlow { serverUrlState.text.toString() }
            .drop(1)
            .distinctUntilChanged()
            .collect { settings.setWebDavServerUrl(it) }
    }
    LaunchedEffect(usernameState) {
        snapshotFlow { usernameState.text.toString() }
            .drop(1)
            .distinctUntilChanged()
            .collect { settings.setWebDavUsername(it) }
    }
    LaunchedEffect(passwordState) {
        snapshotFlow { passwordState.text.toString() }
            .drop(1)
            .distinctUntilChanged()
            .collect { settings.setWebDavPassword(it) }
    }
    LaunchedEffect(remoteDirState) {
        snapshotFlow { remoteDirState.text.toString() }
            .drop(1)
            .distinctUntilChanged()
            .collect { settings.setWebDavRemoteDir(it) }
    }
    LaunchedEffect(passphraseState) {
        snapshotFlow { passphraseState.text.toString() }
            .drop(1)
            .distinctUntilChanged()
            .collect { settings.setWebDavPassphrase(it) }
    }

    var confirmUploadVisible by rememberSaveable { mutableStateOf(false) }
    var confirmDownloadVisible by rememberSaveable { mutableStateOf(false) }
    var backupsDialogVisible by rememberSaveable { mutableStateOf(false) }
    var pendingRestoreFile by rememberSaveable { mutableStateOf<String?>(null) }

    var busy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var backups by remember { mutableStateOf<List<WebDavBackupEntry>>(emptyList()) }
    var loadingBackups by remember { mutableStateOf(false) }

    fun currentConfig(): WebDavConfig = WebDavConfig(
        serverUrl = serverUrlState.text.toString().trim(),
        username = usernameState.text.toString().trim(),
        password = passwordState.text.toString(),
        remoteDir = remoteDirState.text.toString().trim().ifEmpty { SettingsStore.DEFAULT_WEBDAV_REMOTE_DIR },
        passphrase = passphraseState.text.toString(),
        encryptAllData = state.webdavEncryptAll,
        syncAccountTokens = state.webdavSyncAccounts,
    )

    fun runSync(mode: SyncMode, allowPermissionRetry: Boolean = true) {
        val cfg = currentConfig()
        if (!cfg.isConfigured) {
            errorMessage = resources.getString(R.string.webdav_error_incomplete)
            return
        }
        if (cfg.syncAccountTokens && cfg.passphrase.isBlank() && mode != SyncMode.DOWNLOAD_OVERWRITE) {
            errorMessage = resources.getString(R.string.webdav_error_passphrase_required)
            return
        }
        if (cfg.encryptAllData && cfg.passphrase.isBlank() && mode != SyncMode.DOWNLOAD_OVERWRITE) {
            errorMessage = resources.getString(R.string.webdav_error_passphrase_required_encrypt_all)
            return
        }
        lanPermission.runWithAccess(
            url = cfg.serverUrl,
            onDenied = { errorMessage = lanDeniedMessage },
        ) {
            busy = true
            statusMessage = null
            errorMessage = null
            scope.launch {
                try {
                    val result = syncEngine.sync(cfg, mode)
                    val summaryRecord = WebDavSyncSummary.Synced(
                        moduleCount = result.syncedModules.size,
                        encryptedCount = result.encryptedModules.size,
                    )
                    val encodedSummary = summaryRecord.encode()
                    val displaySummary = resources.formatWebDavSyncSummary(encodedSummary, compact = false)
                    autofillManager?.commit()
                    settings.recordWebDavSyncResult(encodedSummary, result.syncedAtMillis)
                    statusMessage = displaySummary
                    Toast.makeText(context, displaySummary, Toast.LENGTH_SHORT).show()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (e.isLocalNetworkPermissionRequired()) {
                        if (allowPermissionRetry &&
                            LocalNetworkPermission.isRequiredOnDevice() &&
                            !LocalNetworkPermission.isGranted(context)
                        ) {
                            lanPermission.requestOnDemand(
                                onDenied = { errorMessage = lanDeniedMessage },
                            ) {
                                runSync(mode, allowPermissionRetry = false)
                            }
                        } else {
                            errorMessage = lanDeniedMessage
                        }
                    } else {
                        errorMessage = sanitizeUserFacingError(
                            e.message,
                            resources.getString(R.string.webdav_sync_failed_generic),
                        )
                    }
                } finally {
                    busy = false
                }
            }
        }
    }

    fun runTestConnection(allowPermissionRetry: Boolean = true) {
        val cfg = currentConfig()
        if (!cfg.isConfigured) {
            errorMessage = resources.getString(R.string.webdav_error_incomplete)
            return
        }
        lanPermission.runWithAccess(
            url = cfg.serverUrl,
            onDenied = { errorMessage = lanDeniedMessage },
        ) {
            busy = true
            statusMessage = null
            errorMessage = null
            scope.launch {
                try {
                    syncEngine.testConnection(cfg)
                    autofillManager?.commit()
                    statusMessage = resources.getString(R.string.webdav_test_ok)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (e.isLocalNetworkPermissionRequired()) {
                        if (allowPermissionRetry &&
                            LocalNetworkPermission.isRequiredOnDevice() &&
                            !LocalNetworkPermission.isGranted(context)
                        ) {
                            lanPermission.requestOnDemand(
                                onDenied = { errorMessage = lanDeniedMessage },
                            ) {
                                runTestConnection(allowPermissionRetry = false)
                            }
                        } else {
                            errorMessage = lanDeniedMessage
                        }
                    } else {
                        errorMessage = sanitizeUserFacingError(
                            e.message,
                            resources.getString(R.string.webdav_sync_failed_generic),
                        )
                    }
                } finally {
                    busy = false
                }
            }
        }
    }

    fun runListBackups(allowPermissionRetry: Boolean = true) {
        val cfg = currentConfig()
        if (!cfg.isConfigured) {
            errorMessage = resources.getString(R.string.webdav_error_incomplete)
            return
        }
        lanPermission.runWithAccess(
            url = cfg.serverUrl,
            onDenied = { errorMessage = lanDeniedMessage },
        ) {
            backupsDialogVisible = true
            loadingBackups = true
            scope.launch {
                try {
                    backups = syncEngine.listBackups(cfg)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    backups = emptyList()
                    if (e.isLocalNetworkPermissionRequired()) {
                        backupsDialogVisible = false
                        if (allowPermissionRetry &&
                            LocalNetworkPermission.isRequiredOnDevice() &&
                            !LocalNetworkPermission.isGranted(context)
                        ) {
                            lanPermission.requestOnDemand(
                                onDenied = { errorMessage = lanDeniedMessage },
                            ) {
                                runListBackups(allowPermissionRetry = false)
                            }
                        } else {
                            errorMessage = lanDeniedMessage
                        }
                    } else {
                        errorMessage = sanitizeUserFacingError(
                            e.message,
                            resources.getString(R.string.webdav_sync_failed_generic),
                        )
                    }
                } finally {
                    loadingBackups = false
                }
            }
        }
    }

    fun runRestoreBackup(file: String, allowPermissionRetry: Boolean = true) {
        val cfg = currentConfig()
        lanPermission.runWithAccess(
            url = cfg.serverUrl,
            onDenied = { errorMessage = lanDeniedMessage },
        ) {
            busy = true
            statusMessage = null
            errorMessage = null
            scope.launch {
                try {
                    val result = syncEngine.restoreBackup(cfg, file)
                    val summaryRecord = WebDavSyncSummary.Restored(result.syncedModules.size)
                    val encodedSummary = summaryRecord.encode()
                    val msg = resources.formatWebDavSyncSummary(encodedSummary, compact = false)
                    settings.recordWebDavSyncResult(encodedSummary, result.syncedAtMillis)
                    statusMessage = msg
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (e.isLocalNetworkPermissionRequired()) {
                        if (allowPermissionRetry &&
                            LocalNetworkPermission.isRequiredOnDevice() &&
                            !LocalNetworkPermission.isGranted(context)
                        ) {
                            lanPermission.requestOnDemand(
                                onDenied = { errorMessage = lanDeniedMessage },
                            ) {
                                runRestoreBackup(file, allowPermissionRetry = false)
                            }
                        } else {
                            errorMessage = lanDeniedMessage
                        }
                    } else {
                        errorMessage = e.message?.takeIf { it.isNotBlank() }
                            ?: resources.getString(R.string.webdav_sync_failed_generic)
                    }
                } finally {
                    busy = false
                }
            }
        }
    }

    val lastSyncFormatted = remember(state.webdavLastSyncAt, locale) {
        if (state.webdavLastSyncAt <= 0L) ""
        else "\u2066" + SimpleDateFormat("yyyy-MM-dd HH:mm", locale).format(Date(state.webdavLastSyncAt)) + "\u2069"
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
                    .padding(top = statusTop + 56.dp + 8.dp, bottom = navBottom + 36.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier
                        .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                        .fillMaxWidth(),
                ) {
                    // Server & auth group
                    Group(
                        title = stringResource(R.string.webdav_group_server),
                        footer = stringResource(R.string.webdav_https_footer),
                    ) {
                        TextField(
                            state = serverUrlState,
                            title = stringResource(R.string.webdav_server_url),
                            placeholder = "",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            minLines = 1,
                            maxLines = 1,
                        )
                        Divider()
                        TextField(
                            state = usernameState,
                            modifier = Modifier.semantics {
                                contentType = ContentType.Username + ContentType.EmailAddress
                            },
                            title = stringResource(R.string.webdav_username),
                            placeholder = "user@example.com",
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Next,
                                autoCorrectEnabled = false,
                            ),
                            minLines = 1,
                            maxLines = 1,
                        )
                        Divider()
                        TextField(
                            state = passwordState,
                            modifier = Modifier.semantics {
                                contentType = ContentType.Password
                            },
                            title = stringResource(R.string.webdav_password),
                            placeholder = stringResource(R.string.webdav_password_hint),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Next,
                                autoCorrectEnabled = false,
                            ),
                            minLines = 1,
                            maxLines = 1,
                            outputTransformation = if (showPassword) {
                                null
                            } else {
                                PasswordMaskOutputTransformation
                            },
                            trailing = {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .softClickable(role = Role.Button) { showPassword = !showPassword },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Image(
                                        imageVector = if (showPassword) LucideThin.EyeOff else LucideThin.Eye,
                                        contentDescription = stringResource(
                                            if (showPassword) R.string.translation_hide_key else R.string.translation_show_key,
                                        ),
                                        colorFilter = ColorFilter.tint(colors.summary),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            },
                        )
                        Divider()
                        TextField(
                            state = remoteDirState,
                            title = stringResource(R.string.webdav_remote_dir),
                            placeholder = SettingsStore.DEFAULT_WEBDAV_REMOTE_DIR,
                            minLines = 1,
                            maxLines = 1,
                        )
                    }

                    // Encryption & Account Token sync group
                    Group(
                        title = stringResource(R.string.webdav_group_security),
                        footer = stringResource(R.string.webdav_security_footer),
                    ) {
                        TextField(
                            state = passphraseState,
                            modifier = Modifier.semantics {
                                contentType = ContentType.Password
                            },
                            title = stringResource(R.string.webdav_passphrase),
                            placeholder = stringResource(R.string.webdav_passphrase_hint),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                                autoCorrectEnabled = false,
                            ),
                            minLines = 1,
                            maxLines = 1,
                            outputTransformation = if (showPassphrase) {
                                null
                            } else {
                                PasswordMaskOutputTransformation
                            },
                            trailing = {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .softClickable(role = Role.Button) { showPassphrase = !showPassphrase },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Image(
                                        imageVector = if (showPassphrase) LucideThin.EyeOff else LucideThin.Eye,
                                        contentDescription = stringResource(
                                            if (showPassphrase) R.string.translation_hide_key else R.string.translation_show_key,
                                        ),
                                        colorFilter = ColorFilter.tint(colors.summary),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            },
                        )
                        Divider()
                        SwitchSettingItem(
                            title = stringResource(R.string.webdav_encrypt_all),
                            summary = stringResource(R.string.webdav_encrypt_all_summary),
                            checked = state.webdavEncryptAll,
                            onCheckedChange = { settings.setWebDavEncryptAll(it) },
                        )
                        Divider()
                        SwitchSettingItem(
                            title = stringResource(R.string.webdav_sync_accounts),
                            summary = stringResource(R.string.webdav_sync_accounts_summary),
                            checked = state.webdavSyncAccounts,
                            onCheckedChange = { checked ->
                                settings.setWebDavSyncAccounts(checked)
                                if (checked && passphraseState.text.toString().isBlank()) {
                                    errorMessage = resources.getString(R.string.webdav_error_passphrase_required)
                                } else if (errorMessage == resources.getString(R.string.webdav_error_passphrase_required)) {
                                    errorMessage = null
                                }
                            },
                        )
                    }

                    // Primary actions
                    Spacer(Modifier.height(8.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !busy,
                            style = CouiButtonStyle.Primary,
                            onClick = touchAction(HapticFeedbackType.Confirm) { runSync(SyncMode.SMART_MERGE) },
                        ) {
                            Text(
                                text = stringResource(
                                    if (busy) R.string.webdav_syncing else R.string.webdav_action_smart_sync,
                                ),
                                kind = CouiTextKind.Button,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                modifier = Modifier.weight(1f),
                                enabled = !busy,
                                style = CouiButtonStyle.Secondary,
                                onClick = touchAction(HapticFeedbackType.Confirm) {
                                    runTestConnection()
                                },
                            ) {
                                Text(
                                    text = stringResource(R.string.webdav_action_test),
                                    kind = CouiTextKind.Button,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Button(
                                modifier = Modifier.weight(1f),
                                enabled = !busy,
                                style = CouiButtonStyle.Secondary,
                                onClick = touchAction(HapticFeedbackType.Confirm) {
                                    runListBackups()
                                },
                            ) {
                                Text(
                                    text = stringResource(R.string.webdav_action_backups),
                                    kind = CouiTextKind.Button,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        statusMessage?.let { msg ->
                            Text(
                                text = msg,
                                kind = CouiTextKind.GroupFooter,
                                color = colors.accent,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                        errorMessage?.let { err ->
                            Text(
                                text = err,
                                kind = CouiTextKind.GroupFooter,
                                color = CouiDialogDefaults.colors(dark).destructive,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                        if (lastSyncFormatted.isNotEmpty()) {
                            val lastSyncSummaryText = remember(resources, locale, state.webdavLastSyncSummary) {
                                resources.formatWebDavSyncSummary(state.webdavLastSyncSummary, compact = false)
                            }
                            Text(
                                text = if (lastSyncSummaryText.isNotEmpty()) {
                                    stringResource(
                                        R.string.webdav_last_sync_fmt,
                                        lastSyncFormatted,
                                        lastSyncSummaryText,
                                    )
                                } else {
                                    lastSyncFormatted
                                },
                                kind = CouiTextKind.GroupFooter,
                                color = colors.summary,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // Overwrite operations
                    Group(title = stringResource(R.string.webdav_group_overwrite)) {
                        Item(
                            enabled = !busy,
                            onClick = touchAction { confirmUploadVisible = true },
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = stringResource(R.string.webdav_upload_overwrite_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.webdav_upload_overwrite),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        Item(
                            enabled = !busy,
                            onClick = touchAction { confirmDownloadVisible = true },
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = stringResource(R.string.webdav_download_overwrite_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.webdav_download_overwrite),
                                kind = CouiTextKind.ItemTitle,
                                color = CouiDialogDefaults.colors(dark).destructive,
                            )
                        }
                    }
                }
            }
        }

        SecondaryTopBar(
            title = stringResource(R.string.webdav_title),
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
            visible = confirmUploadVisible,
            onDismissRequest = { confirmUploadVisible = false },
            title = stringResource(R.string.webdav_upload_overwrite),
            message = stringResource(R.string.webdav_upload_overwrite_confirm),
            placement = rememberAdaptiveDialogPlacement(),
            material = dialogMaterial,
            backdrop = windowBackdrop,
            confirmAction = CouiDialogAction(
                text = stringResource(R.string.action_confirm),
                onClick = touchAction(HapticFeedbackType.Confirm) {
                    confirmUploadVisible = false
                    runSync(SyncMode.UPLOAD_OVERWRITE)
                },
                style = CouiDialogActionStyle.Primary,
            ),
            dismissAction = CouiDialogAction(
                text = stringResource(R.string.action_cancel),
                onClick = touchAction { confirmUploadVisible = false },
            ),
        )

        Dialog(
            visible = confirmDownloadVisible,
            onDismissRequest = { confirmDownloadVisible = false },
            title = stringResource(R.string.webdav_download_overwrite),
            message = stringResource(R.string.webdav_download_overwrite_confirm),
            placement = rememberAdaptiveDialogPlacement(),
            material = dialogMaterial,
            backdrop = windowBackdrop,
            confirmAction = CouiDialogAction(
                text = stringResource(R.string.action_confirm),
                onClick = touchAction(HapticFeedbackType.Confirm) {
                    confirmDownloadVisible = false
                    runSync(SyncMode.DOWNLOAD_OVERWRITE)
                },
                style = CouiDialogActionStyle.Primary,
                colors = destructiveColors,
            ),
            dismissAction = CouiDialogAction(
                text = stringResource(R.string.action_cancel),
                onClick = touchAction { confirmDownloadVisible = false },
            ),
        )

        val backupItems = backups.map { entry ->
            val dateLabel = if (entry.createdAtMillis > 0L) {
                "\u2066" + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", locale).format(Date(entry.createdAtMillis)) + "\u2069"
            } else {
                entry.fileName
            }
            CouiSingleChoiceItem(
                value = entry.fileName,
                text = "$dateLabel · ${formatStorageBytes(entry.sizeBytes)}",
            )
        }
        SingleChoiceDialog(
            visible = backupsDialogVisible && !loadingBackups && backups.isNotEmpty(),
            onDismissRequest = { backupsDialogVisible = false },
            title = stringResource(R.string.webdav_action_backups),
            items = backupItems,
            selectedValue = pendingRestoreFile ?: backupItems.firstOrNull()?.value.orEmpty(),
            onItemSelected = touchSelection { fileName ->
                backupsDialogVisible = false
                pendingRestoreFile = fileName
            },
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = stringResource(R.string.action_cancel),
                        onClick = touchAction { backupsDialogVisible = false },
                    ),
                ),
            ),
            placement = rememberAdaptiveDialogPlacement(),
            backdrop = windowBackdrop,
        )

        Dialog(
            visible = backupsDialogVisible && !loadingBackups && backups.isEmpty(),
            onDismissRequest = { backupsDialogVisible = false },
            title = stringResource(R.string.webdav_action_backups),
            message = stringResource(R.string.webdav_backups_empty),
            placement = rememberAdaptiveDialogPlacement(),
            material = dialogMaterial,
            backdrop = windowBackdrop,
            confirmAction = CouiDialogAction(
                text = stringResource(R.string.action_confirm),
                onClick = touchAction(HapticFeedbackType.Confirm) { backupsDialogVisible = false },
                style = CouiDialogActionStyle.Primary,
            ),
        )

        Dialog(
            visible = pendingRestoreFile != null,
            onDismissRequest = { pendingRestoreFile = null },
            title = stringResource(R.string.webdav_restore_backup_title),
            message = stringResource(R.string.webdav_restore_backup_confirm, pendingRestoreFile.orEmpty()),
            placement = rememberAdaptiveDialogPlacement(),
            material = dialogMaterial,
            backdrop = windowBackdrop,
            confirmAction = CouiDialogAction(
                text = stringResource(R.string.action_confirm),
                onClick = touchAction(HapticFeedbackType.Confirm) {
                    val file = pendingRestoreFile ?: return@touchAction
                    pendingRestoreFile = null
                    runRestoreBackup(file)
                },
                style = CouiDialogActionStyle.Primary,
                colors = destructiveColors,
            ),
            dismissAction = CouiDialogAction(
                text = stringResource(R.string.action_cancel),
                onClick = touchAction { pendingRestoreFile = null },
            ),
        )
    }
}
