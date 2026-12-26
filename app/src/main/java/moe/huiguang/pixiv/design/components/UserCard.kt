/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.design.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.data.model.UserSearchItem
import moe.huiguang.pixiv.data.store.ContentBadgeKind
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.design.shape.CachedCouiShape
import moe.huiguang.pixiv.nav.ViewerReturnSource
import moe.huiguang.pixiv.nav.withViewerReturn

private val UserCardShape = CachedCouiShape(18.dp, 3f)
private val UserAvatarSize = 48.dp
private val UserPreviewRadius = 12.dp
private val UserPreviewThumbShape = CachedCouiShape(UserPreviewRadius, 3f)

/** Author card shown in the "作者" tab of search results and in the Following list. */
@Composable
fun UserCard(
    user: UserSearchItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    outerPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
    contentFilter: ContentFilter = ContentFilter(),
    listQuality: ImageQuality = ImageQuality.MEDIUM,
    showWorks: Boolean = true,
    onOpenWork: ((SearchItem) -> Unit)? = null,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val interaction = remember { MutableInteractionSource() }
    val cardIndication = rememberCardPressIndication(UserCardShape, dark)
    val haptics = LocalHapticFeedback.current
    val artwork = remember { RowArtworkSource() }
    val row = rememberControlAnchor(user.userId, 18.dp)

    UserCardBody(
        user = user,
        contentFilter = contentFilter,
        listQuality = listQuality,
        showWorks = showWorks,
        onOpenWork = onOpenWork,
        artwork = artwork,
        modifier = modifier
            .fillMaxWidth()
            .padding(outerPadding)
            .background(colors.card, UserCardShape)
            .controlSource(row, colors.card, artwork = artwork)
            .clickable(
                interactionSource = interaction,
                indication = cardIndication,
                role = Role.Button,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    artwork.open(row, onClick)
                },
            )
            .padding(14.dp),
    )
}

/** Inner author header and optional recent-works preview strip for reuse inside [SwipeRevealActionRow]. */
@Composable
internal fun UserCardBody(
    user: UserSearchItem,
    modifier: Modifier = Modifier,
    contentFilter: ContentFilter = ContentFilter(),
    listQuality: ImageQuality = ImageQuality.MEDIUM,
    showWorks: Boolean = true,
    onOpenWork: ((SearchItem) -> Unit)? = null,
    artwork: RowArtworkSource? = LocalRowArtworkSource.current,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val placeholderColor = colors.background.copy(alpha = 0.5f)
    val haptics = LocalHapticFeedback.current
    val avatar = rememberArtworkAnchor(
        user.userId to user.avatarUrl, UserAvatarSize / 2f,
        enabled = artwork != null && user.avatarUrl.isNotBlank(),
    )
    artwork?.Bind(avatar)

    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (user.avatarUrl.isNotBlank()) {
                RetryableImage(
                    url = user.avatarUrl,
                    contentDescription = user.userName,
                    contentScale = ContentScale.Crop,
                    placeholderColor = placeholderColor,
                    onReadyChanged = avatar?.let { a -> { a.ready = it } },
                    modifier = Modifier
                        .size(UserAvatarSize)
                        .artworkSource(avatar)
                        .clip(CircleShape)
                        .background(colors.background),
                )
            } else {
                Box(
                    Modifier
                        .size(UserAvatarSize)
                        .clip(CircleShape)
                        .background(colors.accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = user.userName.take(1).ifEmpty { "?" },
                        style = TextStyle(color = colors.accent, fontSize = 18.sp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = user.userName.ifBlank { user.userId },
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "UID ${user.userId}",
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                    maxLines = 1,
                )
                if (user.comment.isNotBlank()) {
                    Text(
                        text = user.comment,
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        val previews = remember(user.recentWorks, contentFilter) {
            user.recentWorks.filterNot { contentFilter.shouldHide(it.xRestrict, it.aiType) }.take(3)
        }
        AnimatedVisibility(
            visible = showWorks && previews.isNotEmpty(),
            enter = expandVertically(
                animationSpec = spring(
                    stiffness = Spring.StiffnessMediumLow,
                    dampingRatio = Spring.DampingRatioNoBouncy,
                ),
            ) + fadeIn(animationSpec = tween(180)),
            exit = shrinkVertically(
                animationSpec = spring(
                    stiffness = Spring.StiffnessMediumLow,
                    dampingRatio = Spring.DampingRatioNoBouncy,
                ),
            ) + fadeOut(animationSpec = tween(140)),
        ) {
            Column {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    previews.forEach { work ->
                        val maskBlur = contentFilter.shouldBlur(work.xRestrict, work.aiType)
                        val badges = contentFilter.activeBadges(work.xRestrict, work.aiType)
                        val thumbUrl = resolveWaterfallThumbUrl(work.thumbUrl, work.fullUrl, listQuality)
                        val density = LocalDensity.current
                        val anchor = rememberArtworkAnchor(
                            work.id to thumbUrl, UserPreviewRadius,
                            enabled = showWorks && onOpenWork != null && thumbUrl.isNotBlank(),
                        )
                        val thumbReturnSource = remember(work.id, thumbUrl, density, colors.background) {
                            ViewerReturnSource(
                                cornerRadiusPx = with(density) { UserPreviewRadius.toPx() },
                                isCrop = true,
                                slotColor = colors.background.toArgb(),
                            )
                        }
                        val thumbInteraction = remember { MutableInteractionSource() }
                        val thumbIndication = rememberCardPressIndication(UserPreviewThumbShape, dark)
                        Box(
                            Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .onGloballyPositioned { thumbReturnSource.layout = it }
                                .clip(UserPreviewThumbShape)
                                .background(colors.background)
                                .then(
                                    if (onOpenWork != null) {
                                        Modifier.clickable(
                                            interactionSource = thumbInteraction,
                                            indication = thumbIndication,
                                            role = Role.Button,
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                thumbReturnSource.withViewerReturn {
                                                    anchor.withMotion { onOpenWork(work) }
                                                }
                                            },
                                        )
                                    } else {
                                        Modifier
                                    },
                                ),
                        ) {
                            RetryableImage(
                                url = thumbUrl,
                                contentDescription = work.title,
                                contentScale = ContentScale.Crop,
                                placeholderColor = placeholderColor,
                                allowRgb565 = listQuality != ImageQuality.ORIGINAL,
                                maxDecodeSizePx = if (maskBlur) 64 else listMaxDecodeSizePx(listQuality),
                                onReadyChanged = anchor?.let { a -> { a.ready = it } },
                                modifier = Modifier
                                    .matchParentSize()
                                    .graphicsLayer { alpha = if (thumbReturnSource.hiddenForLanding) 0f else 1f }
                                    .artworkSource(anchor)
                                    .then(if (maskBlur) Modifier.blur(6.dp) else Modifier),
                            )
                            if (maskBlur) {
                                Box(
                                    Modifier
                                        .matchParentSize()
                                        .background(Color(0x55000000)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    ContentBadgeRow(
                                        badges = badges.ifEmpty { listOf(ContentBadgeKind.R18) }.take(1),
                                        dark = dark,
                                        compact = true,
                                    )
                                }
                            } else if (badges.isNotEmpty()) {
                                ContentBadgeRow(
                                    badges = badges,
                                    dark = dark,
                                    compact = true,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(4.dp),
                                )
                            }
                        }
                    }
                    repeat(3 - previews.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
