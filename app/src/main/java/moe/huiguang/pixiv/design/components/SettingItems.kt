/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.design.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.input.CouiHapticFeedback
import com.itos.coui.input.performCouiHapticFeedback
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Item
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.radiobutton.RadioButton
import com.itos.coui.switch.CouiSwitchDefaults
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme

/** Leading tonal circular badge size for top-level Settings rows (8dp padding around 18dp glyph). */
val SettingsLeadingBadgeSize: Dp = 34.dp
private val SettingsLeadingGlyphSize: Dp = 18.dp

/** Divider start indent aligned to the title edge of rows with a leading tonal badge. */
val SettingsIconDividerIndent: Dp =
    CouiPageDefaults.rowPadding + SettingsLeadingBadgeSize + CouiPageDefaults.iconSpacing

/** Restrained per-domain hue palette for top-level Settings icon micro-badges. */
enum class SettingsIconTone {
    BLUE,
    INDIGO,
    TEAL,
    AMBER,
    NEUTRAL,
}

/** Merge COUI multi-item Group edge padding (2dp) into `contentPadding` to avoid press-mask gaps. */
internal fun settingRowPadding(first: Boolean = false, last: Boolean = false): PaddingValues =
    PaddingValues(
        start = CouiPageDefaults.rowPadding,
        top = CouiPageDefaults.contentPadding + if (first) 2.dp else 0.dp,
        end = CouiPageDefaults.rowPadding,
        bottom = CouiPageDefaults.contentPadding + if (last) 2.dp else 0.dp,
    )

/** Raise row minimum height to match merged edge padding BEFORE interactive/feedback modifiers. */
internal fun Modifier.settingRowMinHeight(first: Boolean = false, last: Boolean = false): Modifier =
    if (first || last) this.defaultMinSize(minHeight = CouiPageDefaults.rowMinHeight + 2.dp) else this

/**
 * Full-row switch preference matching `DemoSwitchPreference`: the whole `Item`
 * owns `toggleable` and shares its [MutableInteractionSource] with [Switch].
 */
@Composable
fun SwitchSettingItem(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    first: Boolean = false,
    last: Boolean = false,
    icon: (@Composable () -> Unit)? = null,
    iconSize: Dp = SettingsLeadingBadgeSize,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val view = LocalView.current
    val source = remember { MutableInteractionSource() }
    Item(
        modifier = modifier
            .settingRowMinHeight(first, last)
            .softPressFeedback(source, dark, enabled)
            .toggleable(checked, source, null, enabled, Role.Switch) { target ->
                view.performCouiHapticFeedback(CouiHapticFeedback.Switch)
                onCheckedChange(target)
            },
        icon = icon,
        iconSize = iconSize,
        enabled = enabled,
        contentPadding = settingRowPadding(first, last),
        title = {
            Text(
                text = title,
                kind = CouiTextKind.ItemTitle,
                color = if (enabled) colors.title else colors.disabled,
            )
        },
        summary = summary?.takeIf { it.isNotEmpty() }?.let { text ->
            @Composable {
                Text(
                    text = text,
                    kind = CouiTextKind.ItemSummary,
                    color = if (enabled) colors.summary else colors.disabled,
                )
            }
        },
        trailing = {
            Switch(
                modifier = Modifier.padding(start = 16.dp),
                checked = checked,
                onCheckedChange = null,
                dark = dark,
                colors = CouiSwitchDefaults.colors(CouiTheme.colorSchemeFor(dark).controlAccent, dark),
                enabled = enabled,
                interactionSource = source,
                onDragCheckedChange = onCheckedChange,
            )
        },
    )
}

/**
 * Full-row radio option matching `DemoSelectPreference`: the row carries
 * `selectable` with `Role.RadioButton` and COUI state feedback.
 */
@Composable
fun RadioSettingItem(
    title: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    first: Boolean = false,
    last: Boolean = false,
    indicatorModifier: Modifier = Modifier,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val source = remember { MutableInteractionSource() }
    Item(
        modifier = modifier
            .settingRowMinHeight(first, last)
            .softPressFeedback(source, dark, enabled)
            .selectable(selected, source, null, enabled, Role.RadioButton, touchAction(HapticFeedbackType.SegmentTick, onSelect)),
        enabled = enabled,
        contentPadding = settingRowPadding(first, last),
        title = {
            Text(
                text = title,
                kind = CouiTextKind.ItemTitle,
                color = if (enabled) colors.title else colors.disabled,
            )
        },
        summary = summary?.takeIf { it.isNotEmpty() }?.let { text ->
            @Composable {
                Text(
                    text = text,
                    kind = CouiTextKind.ItemSummary,
                    color = if (enabled) colors.summary else colors.disabled,
                )
            }
        },
        trailing = {
            RadioButton(
                modifier = Modifier.padding(start = 16.dp).size(24.dp).then(indicatorModifier),
                selected = selected,
                enabled = enabled,
            )
        },
    )
}

/**
 * Unified dropdown menu preference row aligned with `DemoPopupPreference`.
 * Locks row press highlight while the menu is expanded and avoids double feedback.
 */
@Composable
fun <T> MenuSettingItem(
    title: String,
    valueText: String,
    items: List<CouiMenuItem<T>>,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    first: Boolean = false,
    last: Boolean = false,
    onSelect: (T) -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val anchor = rememberCouiMenuAnchor()
    var expanded by remember { mutableStateOf(false) }
    val rowSource = remember { MutableInteractionSource() }
    val titleColor = if (enabled) colors.title else colors.disabled
    val summaryColor = if (enabled) colors.summary else colors.disabled
    val chevronTint = if (enabled) Color(if (dark) 0x4DFFFFFF else 0x42000000) else colors.disabled

    Box(modifier) {
        Item(
            modifier = Modifier
                .couiMenuAnchor(anchor)
                .settingRowMinHeight(first, last)
                .then(
                    if (enabled) {
                        Modifier
                            .couiButtonFeedback(
                                dark = dark,
                                interactionSource = rowSource,
                                enabled = true,
                                list = true,
                                hoverLocked = expanded,
                            )
                            .clickable(
                                interactionSource = rowSource,
                                indication = null,
                                enabled = true,
                                role = Role.Button,
                                onClick = touchAction { anchor.open { expanded = true } },
                            )
                    } else {
                        Modifier
                    },
                ),
            enabled = enabled,
            contentPadding = settingRowPadding(first, last),
            summary = summary?.takeIf { it.isNotEmpty() }?.let { label ->
                @Composable {
                    Text(
                        text = label,
                        kind = CouiTextKind.ItemSummary,
                        color = summaryColor,
                    )
                }
            },
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = valueText,
                        kind = CouiTextKind.ItemValue,
                        color = summaryColor,
                        textAlign = TextAlign.End,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .widthIn(max = 162.dp)
                            .padding(start = 16.dp),
                    )
                    Icon(
                        imageVector = CouiIcons.Outlined.Popup,
                        contentDescription = null,
                        tint = chevronTint,
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .size(width = 14.dp, height = 24.dp),
                    )
                }
            },
        ) {
            Text(
                text = title,
                kind = CouiTextKind.ItemTitle,
                color = titleColor,
            )
        }
        Menu(
            anchor = anchor,
            expanded = expanded && enabled,
            showSelectionCheckmark = true,
            onDismissRequest = { expanded = false },
            items = items,
            onItemClick = touchSelection { item ->
                expanded = false
                onSelect(item.value)
            },
        )
    }
}

/** Right-side status value + optional disclosure chevron for navigation rows. */
@Composable
fun SettingValueTrailing(
    value: String? = null,
    enabled: Boolean = true,
    highlight: Boolean = false,
    showChevron: Boolean = true,
    maxWidth: Dp = 152.dp,
) {
    val colors = CouiPageDefaults.themeColors()
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (!value.isNullOrEmpty()) {
            Text(
                text = value,
                kind = CouiTextKind.ItemValue,
                color = when {
                    !enabled -> colors.disabled
                    highlight -> colors.accent
                    else -> colors.summary
                },
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .widthIn(max = maxWidth)
                    .padding(start = 12.dp),
            )
        }
        if (showChevron) {
            NextChevron()
        }
    }
}

/**
 * Leading 34dp low-saturation tonal circular badge wrapping an 18dp 1.4dp-stroke
 * [LucideThin] icon (8dp per-side breathing room) for top-level Settings rows. Uses
 * one restrained hue per domain group and highlights with theme accent when selected
 * in two-pane mode.
 */
@Composable
fun SettingsLeadingIcon(
    imageVector: ImageVector,
    tone: SettingsIconTone = SettingsIconTone.BLUE,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val (containerColor, glyphTint) = when {
        !enabled -> Color(if (dark) 0x14FFFFFF else 0x0A000000) to colors.disabled
        selected -> colors.accent.copy(alpha = if (dark) 0.24f else 0.16f) to colors.accent
        else -> when (tone) {
            SettingsIconTone.BLUE -> {
                val tint = if (dark) Color(0xFF4DA6FF) else colors.accent
                tint.copy(alpha = if (dark) 0.16f else 0.10f) to tint
            }
            SettingsIconTone.INDIGO -> {
                val tint = if (dark) Color(0xFF9B8CFF) else Color(0xFF5B4FE6)
                tint.copy(alpha = if (dark) 0.16f else 0.10f) to tint
            }
            SettingsIconTone.TEAL -> {
                val tint = if (dark) Color(0xFF3CCFA8) else Color(0xFF0E8A6E)
                tint.copy(alpha = if (dark) 0.16f else 0.10f) to tint
            }
            SettingsIconTone.AMBER -> {
                val tint = if (dark) Color(0xFFF5B24C) else Color(0xFFC4730A)
                tint.copy(alpha = if (dark) 0.16f else 0.10f) to tint
            }
            SettingsIconTone.NEUTRAL -> {
                val tint = if (dark) Color(0xFFB8BCC4) else Color(0xFF545B66)
                Color(if (dark) 0x1CFFFFFF else 0x0E000000) to tint
            }
        }
    }
    Box(
        modifier = modifier
            .size(SettingsLeadingBadgeSize)
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            modifier = Modifier.size(SettingsLeadingGlyphSize),
            imageVector = imageVector,
            contentDescription = null,
            tint = glyphTint,
        )
    }
}

/** Standard COUI trailing disclosure chevron for clickable setting/navigation rows. */
@Composable
fun NextChevron(modifier: Modifier = Modifier) {
    val dark = CouiTheme.isDark
    val tint = Color(if (dark) 0x4DFFFFFF else 0x42000000)
    Image(
        imageVector = CouiIcons.Filled.Next,
        contentDescription = null,
        colorFilter = ColorFilter.tint(tint),
        modifier = modifier
            .padding(start = 4.dp)
            .size(width = 12.dp, height = 24.dp),
    )
}
