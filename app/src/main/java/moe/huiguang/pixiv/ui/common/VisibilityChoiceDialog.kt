/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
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
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.theme.CouiTheme
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.icons.LucideThin

internal const val MENU_VISIBILITY_PUBLIC = 101
internal const val MENU_VISIBILITY_PRIVATE = 102
internal const val MENU_VISIBILITY_REMOVE = 103

/**
 * Shared COUI menu items for toggling public/private follows and bookmarks from top-bar menus.
 */
internal fun buildVisibilityMenuItems(
    isActive: Boolean,
    isPrivate: Boolean?,
    addPublicLabel: String,
    addPrivateLabel: String,
    switchPublicLabel: String,
    switchPrivateLabel: String,
    removeLabel: String,
    dividerBefore: Boolean = false,
): List<CouiMenuItem<Int>> = buildList {
    if (!isActive) {
        add(CouiMenuItem(value = MENU_VISIBILITY_PUBLIC, text = addPublicLabel, dividerBefore = dividerBefore))
        add(CouiMenuItem(value = MENU_VISIBILITY_PRIVATE, text = addPrivateLabel))
    } else {
        add(CouiMenuItem(value = MENU_VISIBILITY_REMOVE, text = removeLabel, dividerBefore = dividerBefore))
        if (isPrivate != false) {
            add(CouiMenuItem(value = MENU_VISIBILITY_PUBLIC, text = switchPublicLabel))
        }
        if (isPrivate != true) {
            add(CouiMenuItem(value = MENU_VISIBILITY_PRIVATE, text = switchPrivateLabel))
        }
    }
}

private val OptionCardShape = RoundedCornerShape(14.dp)

/**
 * Shared COUI bottom dialog letting users choose public vs private visibility
 * for follows ("公开关注 / 悄悄关注") or bookmarks ("公开收藏 / 非公开收藏"),
 * and optionally remove an already-active follow or bookmark.
 */
@Composable
fun VisibilityChoiceDialog(
    visible: Boolean,
    title: String,
    message: String,
    publicLabel: String,
    privateLabel: String,
    removeLabel: String,
    isActive: Boolean,
    isPrivate: Boolean?,
    dark: Boolean,
    colors: CouiPageColors,
    material: CouiDialogMaterial?,
    backdrop: CouiBackdrop?,
    onDismiss: () -> Unit,
    onSelectPublic: () -> Unit,
    onSelectPrivate: () -> Unit,
    onRemove: () -> Unit,
) {
    val privateColor = if (dark) Color(0xFF9E66FF) else Color(0xFF8E44EC)
    val publicAccent = CouiTheme.colorSchemeFor(dark).accent
    val cancelLabel = stringResource(R.string.action_cancel)
    Dialog(
        visible = visible,
        onDismissRequest = onDismiss,
        dark = dark,
        title = title,
        message = message,
        placement = rememberAdaptiveDialogPlacement(),
        material = material,
        backdrop = backdrop,
        confirmAction = if (isActive) {
            CouiDialogAction(
                text = removeLabel,
                onClick = touchAction(action = onRemove),
                style = CouiDialogActionStyle.Primary,
                colors = CouiDialogDefaults.primaryActionColors(CouiDialogDefaults.colors(dark).destructive),
            )
        } else {
            CouiDialogAction(
                text = cancelLabel,
                onClick = touchAction(action = onDismiss),
            )
        },
        dismissAction = if (isActive) {
            CouiDialogAction(
                text = cancelLabel,
                onClick = touchAction(action = onDismiss),
            )
        } else {
            null
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CouiDialogDefaults.contentPadding)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VisibilityOptionRow(
                label = publicLabel,
                icon = LucideThin.Eye,
                selected = isActive && isPrivate == false,
                accentColor = publicAccent,
                dark = dark,
                titleColor = colors.title,
                onClick = onSelectPublic,
            )
            VisibilityOptionRow(
                label = privateLabel,
                icon = LucideThin.EyeOff,
                selected = isActive && isPrivate == true,
                accentColor = privateColor,
                dark = dark,
                titleColor = colors.title,
                onClick = onSelectPrivate,
            )
        }
    }
}

@Composable
private fun VisibilityOptionRow(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    accentColor: Color,
    dark: Boolean,
    titleColor: Color,
    onClick: () -> Unit,
) {
    val defaultSurface = if (dark) Color(0x18FFFFFF) else Color(0x0B000000)
    val defaultBorder = if (dark) Color(0x24FFFFFF) else Color(0x16000000)
    val bg = if (selected) accentColor.copy(alpha = if (dark) 0.22f else 0.12f) else defaultSurface
    val border = if (selected) accentColor.copy(alpha = 0.55f) else defaultBorder
    val fg = if (selected) accentColor else titleColor

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(OptionCardShape)
            .background(bg, OptionCardShape)
            .border(0.75.dp, border, OptionCardShape)
            .softClickable(haptic = HapticFeedbackType.SegmentTick, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Image(
            imageVector = icon,
            contentDescription = null,
            colorFilter = ColorFilter.tint(fg),
            modifier = Modifier.size(18.dp),
        )
        BasicText(
            text = label,
            style = TextStyle(
                color = fg,
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
        )
        Spacer(Modifier.weight(1f))
        if (selected) {
            Image(
                imageVector = LucideThin.Check,
                contentDescription = null,
                colorFilter = ColorFilter.tint(fg),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
