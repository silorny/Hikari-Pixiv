/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.controlSource
import moe.huiguang.pixiv.design.components.rememberControlAnchor
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.withMotion

/**
 * Reusable circular-avatar account row without a cover banner, matching the
 * visual language of `ProfileTab.AccountHeader` for compact Settings cards.
 */
@Composable
internal fun CompactAccountHeaderRow(
    uid: String,
    displayName: String,
    avatarUrl: String,
    handle: String,
    trailingHint: String,
    colors: CouiPageColors,
    dark: Boolean,
    enabled: Boolean = true,
    selected: Boolean = false,
    first: Boolean = false,
    last: Boolean = false,
    disableSharedMotion: Boolean = false,
    onClick: () -> Unit,
    onAvatarClick: (() -> Unit)? = null,
) {
    val subtitle = if (handle.isNotBlank()) "UID $uid · @$handle" else "UID $uid"
    val anchor = if (!disableSharedMotion) rememberControlAnchor(uid, 20.dp) else null
    val selectionBg = if (selected) {
        Modifier.background(Color(if (dark) 0x24FFFFFF else 0x14000000))
    } else {
        Modifier
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(selectionBg)
            .softClickable(
                dark = dark,
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    if (anchor != null) anchor.withMotion(onClick) else onClick()
                },
            )
            .controlSource(anchor, colors.card, afterChildren = true)
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = 14.dp + if (first) 2.dp else 0.dp,
                bottom = 14.dp + if (last) 2.dp else 0.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val avatarModifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .then(
                if (onAvatarClick != null && enabled) {
                    Modifier.softClickable(role = Role.Image, onClick = onAvatarClick)
                } else {
                    Modifier
                },
            )
        if (avatarUrl.isNotBlank()) {
            RetryableImage(
                url = avatarUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = avatarModifier.background(colors.background),
            )
        } else {
            Box(
                modifier = avatarModifier.background(colors.accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = displayName.take(1).ifEmpty { "?" },
                    style = TextStyle(color = colors.accent, fontSize = 20.sp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = displayName,
                kind = CouiTextKind.ItemTitle,
                color = if (enabled) colors.title else colors.disabled,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                kind = CouiTextKind.ItemSummary,
                color = if (enabled) colors.summary else colors.disabled,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailingHint.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = trailingHint,
                kind = CouiTextKind.ItemValue,
                color = if (enabled) colors.summary else colors.disabled,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(4.dp))
        NextChevron()
    }
}
