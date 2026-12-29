/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.author

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.FanboxCreator
import moe.huiguang.pixiv.data.model.UserProfile
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.design.components.FollowChip
import moe.huiguang.pixiv.design.components.GlowChip
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.StatCapsule
import moe.huiguang.pixiv.design.components.GlowSurface
import moe.huiguang.pixiv.design.components.ArtworkAnchor
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.artworkSource
import moe.huiguang.pixiv.design.components.rememberArtworkAnchor
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.withMotion
import moe.huiguang.pixiv.design.components.StatValue
import moe.huiguang.pixiv.ui.common.TranslatedStatusNote
import moe.huiguang.pixiv.ui.common.TranslationGlowChip
import moe.huiguang.pixiv.ui.common.copyPlainText
import moe.huiguang.pixiv.ui.common.rememberInlineTranslation
import moe.huiguang.pixiv.ui.common.rememberTextHasOverflow
import moe.huiguang.pixiv.ui.fanbox.FanboxBadgePill
import moe.huiguang.pixiv.ui.fanbox.FanboxGoldChipColor

private val AuthorCoverShape = RoundedCornerShape(20.dp)
private val UidChipShape = RoundedCornerShape(6.dp)
private val BioCardShape = RoundedCornerShape(20.dp)

/**
 * Author profile header card: fused cover banner, overlapping avatar, UID badge,
 * follow toggle, expandable bio card with clickable links, platform chips, and stats capsule.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProfileHeader(
    userId: String,
    profile: UserProfile?,
    bookmarksCount: Int?,
    error: String?,
    isFollowed: Boolean,
    isFollowedPrivate: Boolean = false,
    onToggleFollow: () -> Unit,
    onFollowLongClick: (() -> Unit)? = null,
    onOpenFollowing: () -> Unit,
    onOpenMyPixiv: () -> Unit,
    onOpenBookmarks: () -> Unit,
    backdrop: CouiBackdrop,
    dark: Boolean,
    titleProgress: Float,
    onNameRowPositioned: (Float) -> Unit,
    onRequestExternalLink: (AuthorLink) -> Unit,
    onOpenImagePreview: (imageUrl: String, tag: String) -> Unit = { _, _ -> },
    translation: TranslationService? = null,
    translationConfig: TranslationConfig? = null,
    fanboxCreator: FanboxCreator? = null,
    onOpenFanboxCreator: (creatorId: String) -> Unit = {},
) {
    val colors = CouiPageDefaults.themeColors()
    val context = LocalContext.current
    val resources = LocalResources.current
    val density = LocalDensity.current
    val nameShiftPx = with(density) { 10.dp.toPx() }
    val displayUid = profile?.id?.takeIf { it.isNotBlank() } ?: userId
    val coverUrl = profile?.backgroundUrl.orEmpty()
    val webpageFallback = stringResource(R.string.author_webpage_label)
    val commentText = profile?.comment?.trim().orEmpty()
    val profileLinks = remember(commentText, profile?.webpage, profile?.socialLinks, webpageFallback) {
        extractProfileLinks(
            comment = commentText,
            webpage = profile?.webpage,
            webpageFallbackLabel = webpageFallback,
            extraUrls = profile?.socialLinks.orEmpty(),
        )
    }
    val inlineLinks = remember(commentText, webpageFallback) {
        extractInlineLinkSpans(commentText, webpageFallback)
    }

    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        if (coverUrl.isNotBlank()) {
            // Fused cover + overlapping avatar + far-right UID strip.
            Box(Modifier.fillMaxWidth()) {
                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 38.dp),
                ) {
                    val coverHeight = (maxWidth / 1.9f).coerceAtMost(220.dp)
                    val coverAnchor = rememberArtworkAnchor(displayUid to coverUrl, 20.dp)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(coverHeight)
                            .clip(AuthorCoverShape)
                            .background(colors.card, AuthorCoverShape)
                            .softClickable(role = Role.Image) {
                                coverAnchor.withMotion { onOpenImagePreview(coverUrl, "user_cover_$displayUid") }
                            },
                    ) {
                        RetryableImage(
                            url = coverUrl,
                            contentDescription = profile?.name,
                            contentScale = ContentScale.Crop,
                            onReadyChanged = coverAnchor?.let { a -> { a.ready = it } },
                            modifier = Modifier.fillMaxSize().artworkSource(coverAnchor),
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, colors.background.copy(alpha = 0.28f)),
                                    ),
                                ),
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomStart)
                        .height(38.dp)
                        .padding(start = 94.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                ) {
                    UidCopyChip(
                        uid = displayUid,
                        summaryColor = colors.summary,
                        onCopy = {
                            copyPlainText(context, "uid", displayUid, resources.getString(R.string.author_uid_copied))
                        },
                    )
                }

                val avatarUrl = profile?.avatarUrl.orEmpty()
                val avatarAnchor = rememberArtworkAnchor(displayUid to avatarUrl, 32.5.dp, avatarUrl.isNotBlank())
                AuthorAvatar(
                    anchor = avatarAnchor,
                    avatarUrl = avatarUrl,
                    size = 72.dp,
                    ringWidth = 3.5.dp,
                    ringColor = colors.background,
                    placeholderColor = colors.card,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 12.dp)
                        .then(
                            if (avatarUrl.isNotBlank()) {
                                Modifier
                                    .clip(CircleShape)
                                    .softClickable(role = Role.Image) {
                                        avatarAnchor.withMotion { onOpenImagePreview(avatarUrl, "user_avatar_$displayUid") }
                                    }
                            } else {
                                Modifier
                            },
                        ),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .onPlaced { coords ->
                        if (coords.isAttached) onNameRowPositioned(coords.positionInParent().y)
                    },
            ) {
                BasicText(
                    text = profile?.name ?: error ?: stringResource(R.string.search_loading),
                    style = TextStyle(
                        color = colors.title,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 28.sp,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp)
                        .graphicsLayer {
                            val p = titleProgress.coerceIn(0f, 1f)
                            translationY = -nameShiftPx * p
                            alpha = (1f - p * 0.7f).coerceIn(0.3f, 1f)
                        },
                )
                Spacer(Modifier.width(12.dp))
                FollowChip(
                    isFollowed = isFollowed,
                    isPrivate = isFollowedPrivate,
                    onClick = onToggleFollow,
                    onLongClick = onFollowLongClick,
                    backdrop = backdrop,
                    dark = dark,
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UidCopyChip(
                    uid = displayUid,
                    summaryColor = colors.summary,
                    onCopy = {
                        copyPlainText(context, "uid", displayUid, resources.getString(R.string.author_uid_copied))
                    },
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .onPlaced { coords ->
                        if (coords.isAttached) onNameRowPositioned(coords.positionInParent().y)
                    },
            ) {
                val avatarUrl = profile?.avatarUrl.orEmpty()
                val avatarAnchor = rememberArtworkAnchor(displayUid to avatarUrl, 32.dp, avatarUrl.isNotBlank())
                AuthorAvatar(
                    anchor = avatarAnchor,
                    avatarUrl = avatarUrl,
                    size = 64.dp,
                    ringWidth = 0.dp,
                    ringColor = colors.background,
                    placeholderColor = colors.card,
                    modifier = if (avatarUrl.isNotBlank()) {
                        Modifier
                            .clip(CircleShape)
                            .softClickable(role = Role.Image) {
                                avatarAnchor.withMotion { onOpenImagePreview(avatarUrl, "user_avatar_$displayUid") }
                            }
                    } else {
                        Modifier
                    },
                )
                Spacer(Modifier.width(14.dp))
                BasicText(
                    text = profile?.name ?: error ?: stringResource(R.string.search_loading),
                    style = TextStyle(
                        color = colors.title,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 28.sp,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            val p = titleProgress.coerceIn(0f, 1f)
                            translationY = -nameShiftPx * p
                            alpha = (1f - p * 0.7f).coerceIn(0.3f, 1f)
                        },
                )
                Spacer(Modifier.width(10.dp))
                FollowChip(
                    isFollowed = isFollowed,
                    isPrivate = isFollowedPrivate,
                    onClick = onToggleFollow,
                    onLongClick = onFollowLongClick,
                    backdrop = backdrop,
                    dark = dark,
                )
            }
        }

        if (profile != null && commentText.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            AuthorBioCard(
                comment = commentText,
                inlineLinks = inlineLinks,
                colors = colors,
                backdrop = backdrop,
                dark = dark,
                onLinkClick = onRequestExternalLink,
                translation = translation,
                translationConfig = translationConfig,
            )
        }
        if (profile != null && profileLinks.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                profileLinks.forEach { link ->
                    key(link.url) {
                        AuthorLinkChip(
                            link = link,
                            backdrop = backdrop,
                            dark = dark,
                            accent = colors.accent,
                            onClick = { onRequestExternalLink(link) },
                        )
                    }
                }
            }
        }
        if (profile != null) {
            Spacer(Modifier.height(12.dp))
            StatCapsule(
                stats = listOf(
                    StatValue("${profile.following}", stringResource(R.string.author_following), onClick = onOpenFollowing),
                    StatValue("${profile.mypixivCount}", stringResource(R.string.author_mypixiv), onClick = onOpenMyPixiv),
                    StatValue(bookmarksCount?.toString() ?: "—", stringResource(R.string.author_bookmarks), onClick = onOpenBookmarks),
                ),
                backdrop = backdrop,
                dark = dark,
            )
            if (fanboxCreator != null) {
                Spacer(Modifier.height(10.dp))
                FanboxCreatorBannerCard(
                    creator = fanboxCreator,
                    dark = dark,
                    colors = colors,
                    onClick = { onOpenFanboxCreator(fanboxCreator.creatorId) },
                )
            }
        }
    }
}

@Composable
private fun FanboxCreatorBannerCard(
    creator: FanboxCreator,
    dark: Boolean,
    colors: CouiPageColors,
    onClick: () -> Unit,
) {
    val accentTextColor = if (dark) Color(0xFFFFB53D) else Color(0xFFC27800)
    val tintOverlay = FanboxGoldChipColor.copy(alpha = if (dark) 0.14f else 0.08f)
    val borderColor = FanboxGoldChipColor.copy(alpha = if (dark) 0.34f else 0.24f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(BioCardShape)
            .background(colors.card, BioCardShape)
            .background(tintOverlay, BioCardShape)
            .border(1.dp, borderColor, BioCardShape)
            .softClickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (creator.avatarUrl.isNotBlank()) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, FanboxGoldChipColor, CircleShape)
                    .padding(1.5.dp),
            ) {
                RetryableImage(
                    url = creator.avatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(colors.background),
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(FanboxGoldChipColor, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = "F",
                    style = TextStyle(
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BasicText(
                    text = stringResource(R.string.fanbox_title),
                    style = TextStyle(
                        color = accentTextColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    maxLines = 1,
                )
                BasicText(
                    text = "@${creator.creatorId}",
                    style = TextStyle(
                        color = colors.summary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (creator.isSupported) {
                    FanboxBadgePill(
                        text = stringResource(R.string.fanbox_author_supported_badge),
                        backgroundColor = FanboxGoldChipColor,
                        contentColor = Color.White,
                    )
                }
            }
            Text(
                text = stringResource(R.string.fanbox_author_banner_subtitle),
                kind = CouiTextKind.ItemSummary,
                color = colors.summary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        NextChevron()
    }
}

@Composable
internal fun AuthorAvatar(
    avatarUrl: String,
    size: Dp,
    ringWidth: Dp,
    ringColor: Color,
    placeholderColor: Color,
    modifier: Modifier = Modifier,
    anchor: ArtworkAnchor? = null,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (ringWidth > 0.dp) ringColor else placeholderColor)
            .then(if (ringWidth > 0.dp) Modifier.padding(ringWidth) else Modifier),
    ) {
        if (avatarUrl.isNotBlank()) {
            RetryableImage(
                url = avatarUrl,
                onReadyChanged = anchor?.let { a -> { a.ready = it } },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .artworkSource(anchor)
                    .background(placeholderColor),
            )
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(placeholderColor),
            )
        }
    }
}

@Composable
internal fun UidCopyChip(
    uid: String,
    summaryColor: Color,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Text(
        text = "UID $uid",
        kind = CouiTextKind.ItemSummary,
        color = summaryColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(UidChipShape)
            .softClickable(onClick = onCopy)
            .padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

@Composable
private fun AuthorBioCard(
    comment: String,
    inlineLinks: List<AuthorLink>,
    colors: CouiPageColors,
    backdrop: CouiBackdrop,
    dark: Boolean,
    onLinkClick: (AuthorLink) -> Unit,
    translation: TranslationService? = null,
    translationConfig: TranslationConfig? = null,
) {
    var expanded by remember(comment) { mutableStateOf(false) }
    val translator = rememberInlineTranslation(
        sourceText = comment,
        service = translation,
        config = translationConfig,
        translationScope = TranslationScope.AUTHOR,
    )
    val displayText = if (translator.showingTranslated && !translator.translatedText.isNullOrBlank()) {
        translator.translatedText.orEmpty()
    } else {
        comment
    }

    val annotatedComment = remember(displayText, comment, inlineLinks, translator.showingTranslated, colors.accent) {
        if (translator.showingTranslated) {
            androidx.compose.ui.text.AnnotatedString(displayText)
        } else {
            buildLinkedBioAnnotatedString(
                text = comment,
                inlineLinks = inlineLinks,
                linkColor = colors.accent,
                onLinkClick = onLinkClick,
            )
        }
    }
    val bioTextStyle = remember(colors.title) {
        TextStyle(
            color = colors.title.copy(alpha = 0.86f),
            fontSize = 14.sp,
            lineHeight = 22.sp,
            textAlign = TextAlign.Start,
        )
    }
    val horizontalInsetPx = with(LocalDensity.current) { 32.dp.roundToPx() }

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .clip(BioCardShape)
            .background(colors.card, BioCardShape)
            .animateContentSize(
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 360f),
            ),
    ) {
        val textMaxWidthPx = (constraints.maxWidth - horizontalInsetPx).coerceAtLeast(0)
        val canExpand = rememberTextHasOverflow(
            text = annotatedComment,
            style = bioTextStyle,
            maxLines = 3,
            maxWidthPx = textMaxWidthPx,
        )
        Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            BasicText(
                text = annotatedComment,
                style = bioTextStyle,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )

            translator.errorMessage?.let { err ->
                Spacer(Modifier.height(6.dp))
                BasicText(
                    text = stringResource(R.string.translation_inline_error, err),
                    style = TextStyle(
                        color = colors.summary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                    ),
                )
            }
            if (canExpand || translator.available) {
                Spacer(Modifier.height(10.dp))
                val showAutoTranslatedNote =
                    translator.available &&
                        translator.isAutoTranslate &&
                        translator.showingTranslated &&
                        !translator.translatedText.isNullOrBlank()
                val showAutoTranslatingNote =
                    translator.available && translator.isAutoTranslate && translator.loading
                val showTranslateButton =
                    translator.available && !showAutoTranslatedNote && !showAutoTranslatingNote
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(
                        if (showAutoTranslatedNote || showAutoTranslatingNote) 12.dp else 8.dp,
                        Alignment.End,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showAutoTranslatedNote) {
                        TranslatedStatusNote(
                            controller = translator,
                            summaryColor = colors.summary,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    } else if (showAutoTranslatingNote) {
                        Text(
                            text = stringResource(R.string.translation_loading),
                            kind = CouiTextKind.GroupFooter,
                            color = colors.summary,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                    } else if (showTranslateButton) {
                        TranslationGlowChip(
                            controller = translator,
                            backdrop = backdrop,
                            dark = dark,
                        )
                    }
                    if (canExpand) {
                        GlowChip(
                            text = stringResource(if (expanded) R.string.detail_collapse else R.string.detail_expand),
                            selected = true,
                            onClick = { expanded = !expanded },
                            backdrop = backdrop,
                            dark = dark,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun AuthorLinkChip(
    link: AuthorLink,
    backdrop: CouiBackdrop,
    dark: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val chipColor = platformChipColor(link.platform, dark = dark, fallbackAccent = accent)
    GlowSurface(
        backdrop = backdrop,
        dark = dark,
        modifier = modifier.height(34.dp),
        shape = CouiCapsuleShape,
        cornerWeight = 1f,
        preset = SpotlightPreset.ChipTab,
        colored = chipColor,
        cancelSpotlightOnScroll = true,
        onClick = {
            onClick()
        },
        foregroundComposition = true,
        staticSurface = true,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            ExternalLinkGlyph(Color.White)
            BasicText(
                text = link.label,
                style = TextStyle(
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 200.dp),
            )
        }
    }
}

@Composable
private fun ExternalLinkGlyph(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(14.dp)) {
        val isRtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
        val strokeWidth = 1.6.dp.toPx()
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.45f, h * 0.22f)
            lineTo(w * 0.18f, h * 0.22f)
            lineTo(w * 0.18f, h * 0.84f)
            lineTo(w * 0.78f, h * 0.84f)
            lineTo(w * 0.78f, h * 0.55f)
        }
        val arrowHead = Path().apply {
            moveTo(w * 0.58f, h * 0.16f)
            lineTo(w * 0.84f, h * 0.16f)
            lineTo(w * 0.84f, h * 0.42f)
        }
        if (isRtl) {
            drawContext.canvas.save()
            drawContext.canvas.translate(w, 0f)
            drawContext.canvas.scale(-1f, 1f)
        }
        drawPath(path, color = tint, style = stroke)
        drawLine(
            color = tint,
            start = Offset(w * 0.48f, h * 0.52f),
            end = Offset(w * 0.84f, h * 0.16f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
        )
        drawPath(arrowHead, color = tint, style = stroke)
        if (isRtl) {
            drawContext.canvas.restore()
        }
    }
}
