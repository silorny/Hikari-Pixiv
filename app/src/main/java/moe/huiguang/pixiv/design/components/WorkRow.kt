/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import moe.huiguang.pixiv.data.store.ContentBadgeKind
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.design.shape.CachedCouiShape
import moe.huiguang.pixiv.nav.ViewerReturnSource

private val WorkRowThumbRadius = 12.dp
private val WorkRowThumbShape = CachedCouiShape(WorkRowThumbRadius, 3f)
internal val WorkRowCardShape = CachedCouiShape(18.dp, 3f)

/** Prefer explicit novel covers because illustration CDN crop rewrites can invalidate book URLs. */
internal fun resolveWorkRowThumbUrl(
    thumbUrl: String,
    fullUrl: String,
    quality: ImageQuality,
    isNovel: Boolean,
): String {
    if (!isNovel) return resolveListThumbUrl(thumbUrl, quality)
    return when (quality) {
        ImageQuality.HIGH, ImageQuality.ORIGINAL -> fullUrl.ifBlank { thumbUrl }
        ImageQuality.LOW, ImageQuality.MEDIUM -> thumbUrl.ifBlank { fullUrl }
    }
}

/** Thumbnail row used by history, bookmarks and the series list. */
@Composable
fun WorkRow(
    thumbUrl: String,
    title: String,
    author: String,
    meta: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    enabled: Boolean = true,
    /** `false` renders the same content without its own card, for use inside a Group. */
    surface: Boolean = true,
    outerHorizontalPadding: Dp = 16.dp,
    listQuality: ImageQuality = ImageQuality.MEDIUM,
    xRestrict: Int = 0,
    aiType: Int = 0,
    tags: List<String> = emptyList(),
    maskBlockedTags: Boolean = false,
    contentFilter: ContentFilter = ContentFilter(),
    thumbBottomEndBadge: String? = null,
    isNovel: Boolean = false,
    fullUrl: String = "",
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val interaction = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    val cardShape = WorkRowCardShape
    val cardIndication = rememberCardPressIndication(if (surface) cardShape else RectangleShape, dark)
    val artwork = remember { RowArtworkSource() }
    val row = if (enabled) rememberControlAnchor(meta to title, if (surface) 18.dp else 0.dp) else null
    val clickModifier = Modifier.controlSource(row, colors.card, artwork = artwork).clickable(
        interactionSource = interaction,
        indication = cardIndication,
        enabled = enabled,
        role = Role.Button,
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            artwork.open(row, onClick)
        },
    )
    val container = if (surface) {
        Modifier
            .padding(horizontal = outerHorizontalPadding, vertical = 6.dp)
            .background(colors.card, cardShape)
            .then(clickModifier)
            .padding(10.dp)
    } else {
        Modifier
            .then(clickModifier)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    }
    WorkRowBody(
        artwork = artwork,
        thumbUrl = thumbUrl,
        title = title,
        author = author,
        meta = meta,
        highlighted = highlighted,
        enabled = enabled,
        listQuality = listQuality,
        xRestrict = xRestrict,
        aiType = aiType,
        tags = tags,
        maskBlockedTags = maskBlockedTags,
        contentFilter = contentFilter,
        thumbBottomEndBadge = thumbBottomEndBadge,
        isNovel = isNovel,
        fullUrl = fullUrl,
        modifier = modifier
            .fillMaxWidth()
            .then(container),
    )
}

/** Shared thumbnail + text body used by [WorkRow] and [SwipeRevealRow]. */
@Composable
internal fun WorkRowBody(
    thumbUrl: String,
    title: String,
    author: String,
    meta: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    enabled: Boolean = true,
    listQuality: ImageQuality = ImageQuality.MEDIUM,
    xRestrict: Int = 0,
    aiType: Int = 0,
    tags: List<String> = emptyList(),
    maskBlockedTags: Boolean = false,
    contentFilter: ContentFilter = ContentFilter(),
    artwork: RowArtworkSource? = LocalRowArtworkSource.current,
    placeholderIcon: ImageVector? = null,
    badgeText: String? = null,
    thumbBottomEndBadge: String? = null,
    isNovel: Boolean = false,
    fullUrl: String = "",
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val density = LocalDensity.current
    val thumbShape = WorkRowThumbShape
    val maskBlur = contentFilter.shouldBlur(xRestrict, aiType, tags, maskBlockedTags)
    val badges = contentFilter.activeBadges(xRestrict, aiType, tags, maskBlockedTags)
    val resolvedThumb = resolveWorkRowThumbUrl(thumbUrl, fullUrl, listQuality, isNovel)
    val anchor = rememberArtworkAnchor(
        resolvedThumb, WorkRowThumbRadius,
        enabled = artwork != null && enabled && resolvedThumb.isNotBlank(),
    )
    val thumbReturnSource = remember(resolvedThumb, isNovel, density, colors.background) {
        ViewerReturnSource(
            cornerRadiusPx = with(density) { WorkRowThumbRadius.toPx() },
            isCrop = !isNovel,
            slotColor = colors.background.toArgb(),
        )
    }
    artwork?.Bind(anchor)
    artwork?.BindReturn(if (enabled && resolvedThumb.isNotBlank()) thumbReturnSource else null)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(width = 64.dp, height = if (isNovel) 96.dp else 64.dp)
                .onGloballyPositioned { thumbReturnSource.layout = it }
                .clip(thumbShape)
                .background(colors.background),
        ) {
            if (resolvedThumb.isNotBlank()) {
                RetryableImage(
                    url = resolvedThumb,
                    contentDescription = null,
                    contentScale = if (isNovel) ContentScale.Fit else ContentScale.Crop,
                    placeholderColor = colors.background.copy(alpha = 0.5f),
                    allowRgb565 = listQuality != ImageQuality.ORIGINAL,
                    maxDecodeSizePx = if (maskBlur) 64 else listMaxDecodeSizePx(listQuality),
                    showLoadingSpinner = true,
                    spinnerColor = colors.accent.copy(alpha = 0.78f),
                    spinnerSize = 20.dp,
                    onReadyChanged = anchor?.let { a -> { a.ready = it } },
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = if (thumbReturnSource.hiddenForLanding) 0f else 1f }
                        .artworkSource(anchor)
                        .then(if (maskBlur) Modifier.blur(6.dp) else Modifier),
                )
            }
            if (resolvedThumb.isBlank() && placeholderIcon != null) {
                androidx.compose.foundation.Image(
                    placeholderIcon, null, Modifier.align(Alignment.Center).size(28.dp),
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(colors.accent),
                )
            }
            if (maskBlur) {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(Color(0x55000000)),
                    contentAlignment = Alignment.Center,
                ) {
                    val toShow = badges.ifEmpty { listOf(ContentBadgeKind.R18) }.take(1)
                    ContentBadgeRow(badges = toShow, dark = dark, compact = true)
                }
            } else if (badges.isNotEmpty() && resolvedThumb.isNotBlank()) {
                ContentBadgeRow(
                    badges = badges,
                    dark = dark,
                    compact = true,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(3.dp),
                )
            }
            if (!maskBlur && !thumbBottomEndBadge.isNullOrBlank() && resolvedThumb.isNotBlank()) {
                CornerBadge(
                    text = thumbBottomEndBadge,
                    compact = true,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            if (!badgeText.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = title.ifBlank { meta },
                        kind = CouiTextKind.ItemTitle,
                        color = when {
                            !enabled -> colors.summary
                            highlighted -> colors.accent
                            else -> colors.title
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Box(
                        modifier = Modifier
                            .clip(com.itos.coui.shape.CouiCapsuleShape)
                            .background(colors.accent.copy(alpha = if (dark) 0.22f else 0.12f))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        androidx.compose.foundation.text.BasicText(
                            text = badgeText,
                            style = androidx.compose.ui.text.TextStyle(
                                color = colors.accent,
                                fontSize = androidx.compose.ui.unit.TextUnit(10f, androidx.compose.ui.unit.TextUnitType.Sp),
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            } else {
                Text(
                    text = title.ifBlank { meta },
                    kind = CouiTextKind.ItemTitle,
                    color = when {
                        !enabled -> colors.summary
                        highlighted -> colors.accent
                        else -> colors.title
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (author.isNotBlank()) {
                Text(
                    text = author,
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = meta,
                kind = CouiTextKind.ItemSummary,
                color = colors.summary,
                maxLines = 1,
            )
        }
    }
}
