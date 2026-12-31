/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.permission

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog
import com.itos.coui.theme.CouiTheme
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.net.LocalNetworkAddress
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement

/** Android 17 (API 37+) Local Network Protection permission helpers. */
object LocalNetworkPermission {
    const val MIN_SDK_VERSION = 37

    @SuppressLint("InlinedApi")
    val permissionName: String = Manifest.permission.ACCESS_LOCAL_NETWORK

    fun isRequiredOnDevice(): Boolean = Build.VERSION.SDK_INT >= MIN_SDK_VERSION

    fun isGranted(context: Context): Boolean {
        if (!isRequiredOnDevice()) return true
        return ContextCompat.checkSelfPermission(context, permissionName) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun openAppPermissionSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        runCatching { context.startActivity(intent) }
    }
}

@Stable
class LocalNetworkPermissionController internal constructor(
    private val context: Context,
    private val launchRequest: (String) -> Unit,
    private val onShowSettingsDialog: () -> Unit,
) {
    private var pendingAction: (() -> Unit)? = null
    private var pendingOnDenied: (() -> Unit)? = null

    fun runWithAccess(
        url: String,
        onDenied: (() -> Unit)? = null,
        action: () -> Unit,
    ) {
        if (!LocalNetworkPermission.isRequiredOnDevice() ||
            !LocalNetworkAddress.isLikelyLocalNetworkUrl(url) ||
            LocalNetworkPermission.isGranted(context)
        ) {
            action()
            return
        }
        pendingAction = action
        pendingOnDenied = onDenied
        launchRequest(LocalNetworkPermission.permissionName)
    }

    /** Used after catching a Split-DNS local-network failure to prompt and retry once. */
    fun requestOnDemand(
        onDenied: (() -> Unit)? = null,
        action: () -> Unit,
    ) {
        if (!LocalNetworkPermission.isRequiredOnDevice() ||
            LocalNetworkPermission.isGranted(context)
        ) {
            action()
            return
        }
        pendingAction = action
        pendingOnDenied = onDenied
        launchRequest(LocalNetworkPermission.permissionName)
    }

    fun ensurePromptIfNeeded(url: String, onFinished: () -> Unit = {}) {
        if (!LocalNetworkPermission.isRequiredOnDevice() ||
            !LocalNetworkAddress.isLikelyLocalNetworkUrl(url) ||
            LocalNetworkPermission.isGranted(context)
        ) {
            onFinished()
            return
        }
        pendingAction = onFinished
        pendingOnDenied = onFinished
        launchRequest(LocalNetworkPermission.permissionName)
    }

    internal fun onResult(granted: Boolean) {
        val action = pendingAction
        val denied = pendingOnDenied
        pendingAction = null
        pendingOnDenied = null
        if (granted) {
            action?.invoke()
        } else {
            denied?.invoke()
            onShowSettingsDialog()
        }
    }
}

@Composable
fun rememberLocalNetworkPermissionController(
    windowBackdrop: CouiBackdrop? = null,
): LocalNetworkPermissionController {
    val context = LocalContext.current
    val dark = CouiTheme.isDark
    var settingsDialogVisible by remember { mutableStateOf(false) }

    lateinit var controller: LocalNetworkPermissionController
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        controller.onResult(granted || LocalNetworkPermission.isGranted(context))
    }
    controller = remember(context, launcher) {
        LocalNetworkPermissionController(
            context = context,
            launchRequest = { permission -> launcher.launch(permission) },
            onShowSettingsDialog = { settingsDialogVisible = true },
        )
    }

    val dialogMaterial = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
        CouiDialogDefaults.material(dark)
    } else {
        null
    }
    Dialog(
        visible = settingsDialogVisible,
        onDismissRequest = { settingsDialogVisible = false },
        title = stringResource(R.string.local_network_permission_title),
        message = stringResource(R.string.local_network_permission_message),
        placement = rememberAdaptiveDialogPlacement(),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.local_network_permission_open_settings),
            style = CouiDialogActionStyle.Primary,
            onClick = touchAction(HapticFeedbackType.Confirm) {
                settingsDialogVisible = false
                LocalNetworkPermission.openAppPermissionSettings(context)
            },
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { settingsDialogVisible = false },
        ),
    )

    return controller
}
