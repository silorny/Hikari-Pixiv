/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.design.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.theme.CouiTheme
import kotlin.math.PI
import moe.huiguang.pixiv.R

/** 200ms critically damped spring stiffness matching COUI's `ChipSelectionAlpha`. */
internal val PillColorTransitionStiffness: Float = ((2.0 * PI / 0.2) * (2.0 * PI / 0.2)).toFloat()

/**
 * 32dp capsule chip with the full 凝光 effect set.
 *
 * Restores `GlowSurface` (coloured FAB material, caustic shadow, contour edge,
 * touch-follow spotlight and press rebound, plus `whiteMaterial` when unselected
 * over flat surfaces) and caches static chrome via [staticSurface] when seated
 * on flat backgrounds. Interactive state transitions smoothly cross-fade both
 * chrome bitmaps (via [GlowSurface]) and text color without losing COUI rims or glow.
 */
@Composable
fun GlowChip(
    text: String,
    onClick: () -> Unit,
    backdrop: CouiBackdrop,
    dark: Boolean,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    whiteMaterial: Boolean = false,
    blurRadius: Float = 0f,
    chipTabShadow: Boolean = false,
    staticSurface: Boolean = true,
    colored: Color? = null,
    textColor: Color? = null,
    supportingText: String? = null,
    onLongClick: (() -> Unit)? = null,
    haptic: HapticFeedbackType = HapticFeedbackType.SegmentTick,
) {
    val colors = CouiPageDefaults.themeColors()
    val haptics = LocalHapticFeedback.current
    val resolvedColored = colored ?: if (selected) CouiTheme.colorSchemeFor(dark).controlAccent else null
    val targetTextColor = textColor ?: if (resolvedColored != null) Color.White else colors.title
    val animatedTextColor by animateColorAsState(
        targetValue = targetTextColor,
        animationSpec = spring(dampingRatio = 1f, stiffness = PillColorTransitionStiffness),
        label = "glowChipText",
    )
    val resolvedContourColor = if (!dark && resolvedColored != null && textColor != null && textColor != Color.White) textColor else null
    GlowSurface(
        backdrop = backdrop,
        dark = dark,
        modifier = modifier.height(32.dp),
        shape = CouiCapsuleShape,
        cornerWeight = 1f,
        preset = SpotlightPreset.ChipTab,
        blurRadius = blurRadius,
        whiteMaterial = whiteMaterial && resolvedColored == null && !selected,
        colored = resolvedColored,
        contourColor = resolvedContourColor,
        chipTabShadow = chipTabShadow && resolvedColored == null && !selected,
        cancelSpotlightOnScroll = true,
        haptic = haptic,
        onClick = onClick,
        // combinedClickable inside GlowSurface already performs platform LongPress haptics once.
        onLongClick = onLongClick,
        foregroundComposition = true,
        staticSurface = staticSurface,
        contentSizeKey = if (supportingText.isNullOrBlank()) text else "$text|$supportingText",
    ) {
        BasicText(
            text = buildAnnotatedString {
                append(text)
                if (!supportingText.isNullOrBlank()) {
                    withStyle(SpanStyle(color = colors.summary, fontSize = 12.sp, fontWeight = FontWeight.Normal)) {
                        append(" · ")
                        append(supportingText)
                    }
                }
            },
            style = TextStyle(
                color = animatedTextColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp),
        )
    }
}

/**
 * Shared follow button matching AuthorScreen's visual contract:
 * blue CTA when unfollowed, luminous white capsule when publicly followed,
 * and orange capsule ("已悄悄关注") when privately followed, with smooth
 * 200ms color cross-fade across all three states.
 */
@Composable
fun FollowChip(
    isFollowed: Boolean,
    onClick: () -> Unit,
    backdrop: CouiBackdrop,
    dark: Boolean,
    modifier: Modifier = Modifier,
    isPrivate: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val label = stringResource(
        when {
            !isFollowed -> R.string.author_follow_chip
            isPrivate -> R.string.author_followed_private
            else -> R.string.author_followed
        },
    )
    val followAccent = CouiTheme.colorSchemeFor(dark).controlAccent
    val privateColor = if (dark) Color(0xFFFFAB59) else Color(0xFFC45100)
    val targetColor = when {
        !isFollowed -> followAccent
        isPrivate -> privateColor
        dark -> Color(0xEAEFF3F6)
        else -> null
    }
    val targetTextColor = if (dark && isFollowed) Color(0xFF14171A) else null
    GlowChip(
        text = label,
        selected = !isFollowed,
        haptic = if (isFollowed) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn,
        whiteMaterial = !dark,
        colored = targetColor,
        textColor = targetTextColor,
        onClick = onClick,
        onLongClick = onLongClick,
        backdrop = backdrop,
        dark = dark,
        modifier = modifier,
    )
}

/**
 * Shared watchlist toggle pill mirroring [FollowChip]'s exact material and
 * 200ms color cross-fade: blue accent when unwatched, luminous white capsule
 * when watched (no leading icon).
 */
@Composable
fun WatchSeriesChip(
    isWatched: Boolean,
    unwatchedLabel: String,
    watchedLabel: String,
    onClick: () -> Unit,
    backdrop: CouiBackdrop,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = CouiTheme.colorSchemeFor(dark).controlAccent
    val targetColor = when {
        !isWatched -> accent
        dark -> Color(0xEAEFF3F6)
        else -> null
    }
    val targetTextColor = if (dark && isWatched) Color(0xFF14171A) else null
    GlowChip(
        text = if (isWatched) watchedLabel else unwatchedLabel,
        selected = !isWatched,
        haptic = if (isWatched) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn,
        whiteMaterial = !dark,
        colored = targetColor,
        textColor = targetTextColor,
        onClick = onClick,
        backdrop = backdrop,
        dark = dark,
        modifier = modifier,
    )
}
