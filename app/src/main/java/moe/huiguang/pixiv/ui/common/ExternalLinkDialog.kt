/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.common

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiDialogMaterial
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.Dialog
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.shape.CouiShape
import com.itos.coui.theme.CouiTheme
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.nav.ExternalLinkIntegration

private val ExternalUrlCardShape = CouiShape(14.dp, 3f)

@Composable
fun ExternalLinkConfirmDialog(
    visible: Boolean,
    url: String,
    dark: Boolean,
    colors: CouiPageColors,
    material: CouiDialogMaterial?,
    backdrop: CouiBackdrop?,
    onDismiss: () -> Unit,
    onCopyUrl: () -> Unit,
    onOpenUrl: () -> Unit,
) {
    val borderColor = if (dark) Color(0x24FFFFFF) else Color(0x16000000)
    val urlSurface = if (dark) Color(0x18FFFFFF) else Color(0x0B000000)
    val isCleartextHttp = url.trim().startsWith("http://", ignoreCase = true)
    Dialog(
        visible = visible,
        onDismissRequest = onDismiss,
        dark = dark,
        title = stringResource(R.string.author_external_link_title),
        message = stringResource(
            if (isCleartextHttp) {
                R.string.author_external_link_http_warning
            } else {
                R.string.author_external_link_message
            },
        ),
        placement = rememberAdaptiveDialogPlacement(),
        material = material,
        backdrop = backdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.author_external_link_open),
            onClick = touchAction(HapticFeedbackType.Confirm, onOpenUrl),
            style = CouiDialogActionStyle.Primary,
            colors = CouiDialogDefaults.primaryActionColors(CouiTheme.colorScheme.accent),
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction(action = onDismiss),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CouiDialogDefaults.contentPadding)
                .padding(bottom = 16.dp)
                .clip(ExternalUrlCardShape)
                .background(urlSurface, ExternalUrlCardShape)
                .border(0.5.dp, borderColor, ExternalUrlCardShape)
                .softClickable(onClick = onCopyUrl)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BasicText(
                text = url,
                style = TextStyle(
                    color = colors.title,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
                ),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            BasicText(
                text = stringResource(R.string.about_github_copy),
                style = TextStyle(
                    color = CouiTheme.colorScheme.accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
            )
        }
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Sets [WindowManager.LayoutParams.FLAG_SECURE] on the host [Activity] window while [active] is
 * true, restoring the prior flag state when deactivated or disposed.
 */
@Composable
internal fun SecureWindowEffect(active: Boolean) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val hostWindow = androidx.compose.runtime.remember(context) { context.findActivity()?.window }
    DisposableEffect(hostWindow, active) {
        if (hostWindow != null && active) {
            val hadFlagSecure = (hostWindow.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
            if (!hadFlagSecure) {
                hostWindow.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            onDispose {
                if (!hadFlagSecure) {
                    hostWindow.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        } else {
            onDispose { }
        }
    }
}

internal fun copyPlainText(
    context: Context,
    label: String,
    text: String,
    toastMessage: String,
    isSensitive: Boolean = false,
) {
    val cm = context.getSystemService(ClipboardManager::class.java)
    val clip = ClipData.newPlainText(label, text).apply {
        if (isSensitive) {
            description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
    }
    cm?.setPrimaryClip(clip)
    Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
}

internal fun openExternalUrl(context: Context, url: String) {
    val parsed = runCatching { Uri.parse(url.trim()) }.getOrNull()
    val scheme = parsed?.scheme?.lowercase()
    val host = parsed?.host
    val hasValidHost = !host.isNullOrBlank() && host.contains('.')
    if (parsed == null || (scheme != "http" && scheme != "https") || !hasValidHost || !parsed.userInfo.isNullOrEmpty()) {
        Toast.makeText(context, context.getString(R.string.action_failed), Toast.LENGTH_SHORT).show()
        return
    }
    runCatching {
        val viewIntent = Intent(Intent.ACTION_VIEW, parsed).addCategory(Intent.CATEGORY_BROWSABLE)
        val pm = context.packageManager
        val externalTargets = queryExternalViewTargets(pm, viewIntent, context.packageName)
        val defaultBrowserPkg = resolveDefaultBrowserPackage(pm, scheme, context.packageName)
        val targetIntent = when {
            defaultBrowserPkg != null && externalTargets.any { it.activityInfo.packageName == defaultBrowserPkg } -> {
                Intent(viewIntent).setPackage(defaultBrowserPkg)
            }
            externalTargets.size == 1 -> {
                val info = externalTargets.first().activityInfo
                Intent(viewIntent).setComponent(ComponentName(info.packageName, info.name))
            }
            externalTargets.isNotEmpty() -> {
                Intent.createChooser(viewIntent, null).apply {
                    putExtra(
                        Intent.EXTRA_EXCLUDE_COMPONENTS,
                        arrayOf(ComponentName(context.packageName, EXTERNAL_LINK_ACTIVITY)),
                    )
                }
            }
            defaultBrowserPkg != null -> {
                Intent(viewIntent).setPackage(defaultBrowserPkg)
            }
            else -> {
                Intent.createChooser(viewIntent, null).apply {
                    putExtra(
                        Intent.EXTRA_EXCLUDE_COMPONENTS,
                        arrayOf(ComponentName(context.packageName, EXTERNAL_LINK_ACTIVITY)),
                    )
                }
            }
        }
        if (context !is Activity) targetIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(targetIntent)
    }.onFailure {
        Toast.makeText(context, context.getString(R.string.action_failed), Toast.LENGTH_SHORT).show()
    }
}

private const val EXTERNAL_LINK_ACTIVITY = ExternalLinkIntegration.WEB_LINK_ACTIVITY

private fun queryExternalViewTargets(
    pm: PackageManager,
    intent: Intent,
    ownPackage: String,
) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
} else {
    @Suppress("DEPRECATION")
    pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
}.filter { it.activityInfo?.packageName != null && it.activityInfo.packageName != ownPackage }

private fun resolveDefaultBrowserPackage(
    pm: PackageManager,
    scheme: String,
    ownPackage: String,
): String? {
    val probe = Intent(Intent.ACTION_VIEW, Uri.parse("$scheme://example.com"))
        .addCategory(Intent.CATEGORY_BROWSABLE)
    val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.resolveActivity(probe, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
    } else {
        @Suppress("DEPRECATION")
        pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)
    } ?: return null
    val pkg = resolved.activityInfo?.packageName ?: return null
    if (pkg == ownPackage || pkg == "android" || pkg.startsWith("com.android.internal.")) return null
    return pkg
}
