/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.huiguang.pixiv.ui.search

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import java.text.NumberFormat
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.TagEncyclopediaKind
import moe.huiguang.pixiv.data.model.TagMetadata
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.data.store.TagHeaderStyle
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.components.GlowChip
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.TagButton
import moe.huiguang.pixiv.design.components.listMaxDecodeSizePx
import moe.huiguang.pixiv.design.components.resolveListThumbUrl
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.shape.CachedCouiShape
import moe.huiguang.pixiv.ui.common.TagTranslationAction
import moe.huiguang.pixiv.ui.common.TranslationPillButton
import moe.huiguang.pixiv.ui.common.rememberInlineTranslation
import moe.huiguang.pixiv.ui.common.rememberTagName

private val ClassicCardPadding = 12.dp
private val ClassicCardShape = CachedCouiShape(20.dp, 3f)
private val ClassicCoverShape = CachedCouiShape(12.dp, 3f)
private val MagazineCardShape = CachedCouiShape(24.dp, 3f)
private val MagazineThumbShape = CachedCouiShape(18.dp, 3f)
private val SkeletonBarShape = CachedCouiShape(6.dp, 3f)
private val RedirectBarShape = CachedCouiShape(2.dp, 3f)

/**
 * Dispatcher for single-tag search result headers supporting selectable layouts
 * across [TagHeaderStyle.CLASSIC_NO_PIXPEDIA], [TagHeaderStyle.COMPACT_PIXPEDIA], and
 * [TagHeaderStyle.MAGAZINE_HERO].
 */
@Composable
internal fun TagHeaderCard(
    tag: String,
    coverUrl: String,
    metadata: TagMetadata?,
    metadataLoading: Boolean,
    favorited: Boolean,
    blocked: Boolean,
    backdrop: CouiBackdrop,
    dark: Boolean,
    style: TagHeaderStyle = TagHeaderStyle.MAGAZINE_HERO,
    listQuality: ImageQuality = ImageQuality.MEDIUM,
    translation: TranslationService? = null,
    translationConfig: TranslationConfig? = null,
    onToggleFavorite: () -> Unit,
    onUnblock: () -> Unit,
    onSelectTag: (String) -> Unit = {},
    onAddRelatedTag: (String) -> Unit,
    onShareTag: (String?) -> Unit,
    onOpenDetails: (String) -> Unit = {},
    onPreviewCover: (String) -> Unit = {},
) {
    when (style) {
        TagHeaderStyle.CLASSIC_NO_PIXPEDIA -> ClassicTagHeaderCard(
            tag = tag,
            coverUrl = coverUrl,
            metadata = metadata,
            metadataLoading = metadataLoading,
            favorited = favorited,
            blocked = blocked,
            backdrop = backdrop,
            dark = dark,
            listQuality = listQuality,
            onToggleFavorite = onToggleFavorite,
            onUnblock = onUnblock,
        )
        TagHeaderStyle.COMPACT_PIXPEDIA -> CompactPixpediaTagHeaderCard(
            tag = tag,
            coverUrl = coverUrl,
            metadata = metadata,
            metadataLoading = metadataLoading,
            favorited = favorited,
            blocked = blocked,
            backdrop = backdrop,
            dark = dark,
            listQuality = listQuality,
            translation = translation,
            translationConfig = translationConfig,
            onToggleFavorite = onToggleFavorite,
            onUnblock = onUnblock,
            onSelectTag = onSelectTag,
            onOpenDetails = onOpenDetails,
        )
        TagHeaderStyle.MAGAZINE_HERO -> MagazineHeroTagHeaderCard(
            tag = tag,
            coverUrl = coverUrl,
            metadata = metadata,
            metadataLoading = metadataLoading,
            favorited = favorited,
            blocked = blocked,
            backdrop = backdrop,
            dark = dark,
            listQuality = listQuality,
            translation = translation,
            translationConfig = translationConfig,
            onToggleFavorite = onToggleFavorite,
            onUnblock = onUnblock,
            onSelectTag = onSelectTag,
            onOpenDetails = onOpenDetails,
            onAddRelatedTag = onAddRelatedTag,
            onShareTag = onShareTag,
            onPreviewCover = onPreviewCover,
        )
    }
}

/**
 * Magazine Hero card: subtle ambient cover wash fading into the card surface,
 * crisp bold typography with parent tag breadcrumb, unified action capsule strip, semantic
 * redirect accent bar, horizontal disambiguation picker, and breathable hairline-separated
 * inline Pixpedia abstract with in-place expand/collapse and related tags.
 */
@Composable
private fun MagazineHeroTagHeaderCard(
    tag: String,
    coverUrl: String,
    metadata: TagMetadata?,
    metadataLoading: Boolean,
    favorited: Boolean,
    blocked: Boolean,
    backdrop: CouiBackdrop,
    dark: Boolean,
    listQuality: ImageQuality,
    translation: TranslationService?,
    translationConfig: TranslationConfig?,
    onToggleFavorite: () -> Unit,
    onUnblock: () -> Unit,
    onSelectTag: (String) -> Unit,
    onOpenDetails: (String) -> Unit,
    onAddRelatedTag: (String) -> Unit,
    onShareTag: (String?) -> Unit,
    onPreviewCover: (String) -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val resolvedCoverUrl = remember(coverUrl, listQuality) {
        if (coverUrl.isBlank()) "" else resolveListThumbUrl(coverUrl, listQuality)
    }
    val name = rememberTagName(tag, metadata, metadataLoading, translation, translationConfig)
    val nameTranslation = name.controller
    val abstractText = metadata?.pixpediaAbstract?.trim().orEmpty()
    val abstractTranslation = rememberInlineTranslation(
        sourceText = abstractText,
        service = translation,
        config = translationConfig,
        translationScope = TranslationScope.PIXPEDIA,
    )
    var abstractExpanded by rememberSaveable(tag) { mutableStateOf(false) }

    val countText = when {
        metadata != null -> stringResource(
            R.string.tag_header_works_count,
            NumberFormat.getIntegerInstance().format(metadata.totalWorks),
        )
        metadataLoading -> stringResource(R.string.tag_header_works_loading)
        else -> stringResource(R.string.tag_header_works_unavailable)
    }
    val parentTag = metadata?.pixpediaParentTag?.trim().orEmpty()
    val redirectTarget = metadata?.pixpediaRedirectTarget?.trim().orEmpty()
    val disambig = metadata?.pixpediaDisambiguationTags.orEmpty()
    val relatedTags = metadata?.pixpediaRelatedTags.orEmpty()
    val blockedActionColor = if (blocked) {
        if (dark) Color(0xFFE67E22) else Color(0xFFD96B1B)
    } else {
        null
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = AdaptiveTokens.TagHeaderMaxWidth)
                .fillMaxWidth()
                .clip(MagazineCardShape)
                .background(colors.card)
                .animateContentSize(spring(dampingRatio = 0.88f, stiffness = 420f)),
        ) {
            // Ambient cover wash fading softly into the card surface (no custom RenderEffect blur).
            if (resolvedCoverUrl.isNotEmpty()) {
                val cardSurface = colors.card.compositeOver(colors.background)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clipToBounds(),
                ) {
                    RetryableImage(
                        url = resolvedCoverUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        placeholderColor = Color.Transparent,
                        // Decode the same thumbnail against the banner bounds, not the list tile cap.
                        filterQuality = FilterQuality.High,
                        showLoadingSpinner = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .alpha(if (dark) 0.38f else 0.32f),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .background(
                                Brush.verticalGradient(
                                    0.0f to cardSurface.copy(alpha = if (dark) 0.22f else 0.16f),
                                    0.55f to cardSurface.copy(alpha = if (dark) 0.64f else 0.58f),
                                    0.88f to cardSurface.copy(alpha = 0.94f),
                                    1.0f to cardSurface,
                                ),
                            ),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Hero title + metadata + clickable right thumbnail
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        BasicText(
                            text = tag,
                            modifier = if (name.text == null) name.editModifier else Modifier,
                            style = TextStyle(
                                color = colors.title,
                                fontSize = 21.sp,
                                lineHeight = 27.sp,
                                fontWeight = FontWeight.Bold,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val shownTrans = name.text
                        if (!shownTrans.isNullOrBlank()) {
                            BasicText(
                                text = shownTrans,
                                modifier = name.editModifier,
                                style = TextStyle(
                                    color = colors.accent,
                                    fontSize = 14.sp,
                                    lineHeight = 19.sp,
                                    fontWeight = FontWeight.Medium,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = countText,
                                kind = CouiTextKind.ItemSummary,
                                color = colors.summary,
                                maxLines = 1,
                            )
                            if (parentTag.isNotEmpty() && !parentTag.equals(tag, ignoreCase = true)) {
                                Text(
                                    text = "·",
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary.copy(alpha = 0.6f),
                                )
                                Text(
                                    text = stringResource(R.string.tag_header_parent_fmt, parentTag),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .clip(SkeletonBarShape)
                                        .softClickable(dark = dark, role = Role.Button) { onSelectTag(parentTag) },
                                )
                            }
                        }
                    }

                    if (resolvedCoverUrl.isNotEmpty()) {
                        RetryableImage(
                            url = resolvedCoverUrl,
                            contentDescription = tag,
                            contentScale = ContentScale.Crop,
                            allowRgb565 = listQuality != ImageQuality.ORIGINAL,
                            maxDecodeSizePx = listMaxDecodeSizePx(listQuality),
                            showLoadingSpinner = true,
                            spinnerColor = colors.accent.copy(alpha = 0.85f),
                            spinnerSize = 20.dp,
                            modifier = Modifier
                                .size(82.dp)
                                .clip(MagazineThumbShape)
                                .background(colors.background)
                                .border(0.5.dp, colors.title.copy(alpha = 0.08f), MagazineThumbShape)
                                .softClickable(dark = dark, role = Role.Image) { onPreviewCover(coverUrl) },
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(82.dp)
                                .clip(MagazineThumbShape)
                                .background(colors.background.copy(alpha = 0.7f)),
                        )
                    }
                }

                // Unified action capsule strip
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    GlowChip(
                        text = stringResource(
                            when {
                                blocked -> R.string.content_badge_blocked
                                favorited -> R.string.tag_favorite_added
                                else -> R.string.tag_favorite_add
                            },
                        ),
                        selected = !blocked && favorited,
                        whiteMaterial = !blocked && !favorited,
                        colored = blockedActionColor,
                        onClick = {
                            if (blocked) onUnblock() else onToggleFavorite()
                        },
                        backdrop = backdrop,
                        dark = dark,
                    )
                    GlowChip(
                        text = stringResource(R.string.tag_share),
                        selected = false,
                        whiteMaterial = true,
                        onClick = { onShareTag(name.text) },
                        backdrop = backdrop,
                        dark = dark,
                    )
                    TagTranslationAction(nameTranslation, backdrop)
                }

                // Semantic redirect strip (left accent bar, no heavy boxed fill)
                if (metadata?.pixpediaKind == TagEncyclopediaKind.REDIRECT && redirectTarget.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ClassicCoverShape)
                            .softClickable(dark = dark, role = Role.Button) { onSelectTag(redirectTarget) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(22.dp)
                                .clip(RedirectBarShape)
                                .background(colors.accent),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.tag_redirect_label, redirectTarget),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.title,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        val redirectArrow = if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) "←" else "→"
                        Text(
                            text = "${stringResource(R.string.tag_redirect_action)} $redirectArrow",
                            kind = CouiTextKind.GroupFooter,
                            color = colors.accent,
                            maxLines = 1,
                        )
                    }
                }

                // Horizontal scrollable disambiguation intent picker
                if (metadata?.pixpediaKind == TagEncyclopediaKind.DISAMBIGUATION && disambig.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.tag_disambiguation_title),
                            kind = CouiTextKind.GroupTitle,
                            color = colors.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(end = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(disambig.take(10), key = { it }) { candidate ->
                                TagButton(
                                    text = "#$candidate",
                                    backdrop = backdrop,
                                    onClick = { onSelectTag(candidate) },
                                )
                            }
                            if (disambig.size > 10) {
                                item(key = "disambig-more") {
                                    TagButton(
                                        text = stringResource(R.string.tag_disambiguation_more, disambig.size),
                                        backdrop = backdrop,
                                        onClick = { onOpenDetails(tag) },
                                    )
                                }
                            }
                        }
                    }
                }

                // Breathable inline Pixpedia abstract (hairline divider, zero nested grey box)
                val showSkeleton = metadataLoading && abstractText.isEmpty()
                if (showSkeleton || abstractText.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.5.dp)
                            .background(colors.title.copy(alpha = 0.08f)),
                    )
                    Crossfade(
                        targetState = abstractText.isNotEmpty(),
                        animationSpec = tween(220),
                        label = "tagPixpediaAbstractFade",
                    ) { hasAbstract ->
                        if (!hasAbstract) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                val barColor = colors.title.copy(alpha = if (dark) 0.09f else 0.06f)
                                Box(
                                    Modifier
                                        .fillMaxWidth(0.92f)
                                        .height(12.dp)
                                        .clip(SkeletonBarShape)
                                        .background(barColor),
                                )
                                Box(
                                    Modifier
                                        .fillMaxWidth(0.68f)
                                        .height(12.dp)
                                        .clip(SkeletonBarShape)
                                        .background(barColor),
                                )
                            }
                        } else {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val shownAbstract = if (
                                    abstractTranslation.showingTranslated &&
                                    !abstractTranslation.translatedText.isNullOrBlank()
                                ) {
                                    abstractTranslation.translatedText.orEmpty()
                                } else {
                                    abstractText
                                }
                                Text(
                                    text = shownAbstract,
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.title.copy(alpha = if (dark) 0.9f else 0.86f),
                                    maxLines = if (abstractExpanded) 8 else 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .softClickable(dark = dark, shape = SkeletonBarShape, role = Role.Button) {
                                            abstractExpanded = !abstractExpanded
                                        },
                                )
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (abstractExpanded) R.string.tag_header_collapse
                                            else R.string.tag_header_expand,
                                        ),
                                        kind = CouiTextKind.GroupFooter,
                                        color = colors.accent,
                                        modifier = Modifier
                                            .softClickable(dark = dark, shape = SkeletonBarShape, role = Role.Button) {
                                                abstractExpanded = !abstractExpanded
                                            }
                                            .padding(vertical = 2.dp),
                                    )
                                    TagTranslationAction(abstractTranslation)
                                    Spacer(Modifier.weight(1f))
                                    val pixpediaChevron = if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) "‹" else "›"
                                    Text(
                                        text = "${stringResource(R.string.tag_pixpedia_title)} $pixpediaChevron",
                                        kind = CouiTextKind.GroupFooter,
                                        color = colors.summary,
                                        modifier = Modifier
                                            .softClickable(dark = dark, role = Role.Button, shape = SkeletonBarShape) { onOpenDetails(tag) }
                                            .padding(vertical = 2.dp),
                                    )
                                }
                                if (abstractExpanded && relatedTags.isNotEmpty()) {
                                    LazyRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(top = 2.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        items(relatedTags.take(10), key = { it }) { rel ->
                                            TagButton(
                                                text = "#$rel",
                                                backdrop = backdrop,
                                                onClick = { onSelectTag(rel) },
                                                onLongClick = { onAddRelatedTag(rel) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact tag header layout with inline Pixpedia summary.
 */
@Composable
private fun CompactPixpediaTagHeaderCard(
    tag: String,
    coverUrl: String,
    metadata: TagMetadata?,
    metadataLoading: Boolean,
    favorited: Boolean,
    blocked: Boolean,
    backdrop: CouiBackdrop,
    dark: Boolean,
    listQuality: ImageQuality,
    translation: TranslationService?,
    translationConfig: TranslationConfig?,
    onToggleFavorite: () -> Unit,
    onUnblock: () -> Unit,
    onSelectTag: (String) -> Unit,
    onOpenDetails: (String) -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val name = rememberTagName(tag, metadata, metadataLoading, translation, translationConfig)
    val nameTranslation = name.controller
    val abstractText = metadata?.pixpediaAbstract?.trim().orEmpty()
    val abstractTranslation = rememberInlineTranslation(
        sourceText = abstractText,
        service = translation,
        config = translationConfig,
        translationScope = TranslationScope.PIXPEDIA,
    )
    val countText = when {
        metadata != null -> stringResource(
            R.string.tag_header_works_count,
            NumberFormat.getIntegerInstance().format(metadata.totalWorks),
        )
        metadataLoading -> stringResource(R.string.tag_header_works_loading)
        else -> stringResource(R.string.tag_header_works_unavailable)
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = AdaptiveTokens.TagHeaderMaxWidth)
                .fillMaxWidth()
                .clip(ClassicCardShape)
                .background(colors.card)
                .padding(ClassicCardPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                if (coverUrl.isBlank()) {
                    Box(
                        Modifier
                            .size(108.dp)
                            .clip(ClassicCoverShape)
                            .background(colors.background),
                    )
                } else {
                    val resolvedCoverUrl = remember(coverUrl, listQuality) {
                        resolveListThumbUrl(coverUrl, listQuality)
                    }
                    RetryableImage(
                        url = resolvedCoverUrl,
                        contentDescription = tag,
                        contentScale = ContentScale.Crop,
                        allowRgb565 = listQuality != ImageQuality.ORIGINAL,
                        maxDecodeSizePx = listMaxDecodeSizePx(listQuality),
                        showLoadingSpinner = true,
                        spinnerColor = colors.accent.copy(alpha = 0.85f),
                        spinnerSize = 24.dp,
                        modifier = Modifier
                            .size(108.dp)
                            .clip(ClassicCoverShape)
                            .background(colors.background),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 108.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            text = tag,
                            modifier = if (name.text == null) name.editModifier else Modifier,
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val shownTrans = name.text
                        if (!shownTrans.isNullOrBlank()) {
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = shownTrans,
                                modifier = name.editModifier,
                                kind = CouiTextKind.ItemSummary,
                                color = colors.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = countText,
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (nameTranslation.available) {
                            TranslationPillButton(
                                controller = nameTranslation,
                                containerColor = colors.accent.copy(alpha = if (dark) 0.22f else 0.12f),
                                textColor = colors.accent,
                            )
                        } else {
                            Spacer(Modifier.width(1.dp))
                        }
                        val blockedActionColor = if (blocked) {
                            if (dark) Color(0xFFE67E22) else Color(0xFFD96B1B)
                        } else {
                            null
                        }
                        GlowChip(
                            text = stringResource(
                                when {
                                    blocked -> R.string.content_badge_blocked
                                    favorited -> R.string.tag_favorite_added
                                    else -> R.string.tag_favorite_add
                                },
                            ),
                            selected = !blocked && favorited,
                            whiteMaterial = !blocked && !favorited,
                            colored = blockedActionColor,
                            onClick = if (blocked) onUnblock else onToggleFavorite,
                            backdrop = backdrop,
                            dark = dark,
                        )
                    }
                }
            }

            val redirectTarget = metadata?.pixpediaRedirectTarget
            if (metadata?.pixpediaKind == TagEncyclopediaKind.REDIRECT && !redirectTarget.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ClassicCoverShape)
                        .background(colors.accent.copy(alpha = if (dark) 0.18f else 0.10f))
                        .softClickable(dark = dark, role = Role.Button) { onSelectTag(redirectTarget) }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.tag_redirect_label, redirectTarget),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.title,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(R.string.tag_redirect_action),
                        kind = CouiTextKind.GroupFooter,
                        color = colors.accent,
                        maxLines = 1,
                    )
                }
            }

            val disambig = metadata?.pixpediaDisambiguationTags.orEmpty()
            if (metadata?.pixpediaKind == TagEncyclopediaKind.DISAMBIGUATION && disambig.isNotEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.tag_disambiguation_title),
                            kind = CouiTextKind.GroupTitle,
                            color = colors.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (disambig.size > 6) {
                            Text(
                                text = stringResource(R.string.tag_disambiguation_more, disambig.size),
                                kind = CouiTextKind.GroupFooter,
                                color = colors.accent,
                                modifier = Modifier
                                    .softClickable(dark = dark, role = Role.Button, shape = SkeletonBarShape) { onOpenDetails(tag) }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        disambig.take(6).forEach { candidate ->
                            TagButton(
                                text = "#$candidate",
                                backdrop = backdrop,
                                onClick = { onSelectTag(candidate) },
                            )
                        }
                    }
                }
            }

            if (abstractText.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ClassicCoverShape)
                        .background(colors.background.copy(alpha = if (dark) 0.55f else 0.72f))
                        .softClickable(dark = dark, role = Role.Button) { onOpenDetails(tag) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val shownAbstract = if (abstractTranslation.showingTranslated && !abstractTranslation.translatedText.isNullOrBlank()) {
                        abstractTranslation.translatedText.orEmpty()
                    } else {
                        abstractText
                    }
                    Text(
                        text = shownAbstract,
                        kind = CouiTextKind.ItemSummary,
                        color = colors.title,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (abstractTranslation.available) {
                            TranslationPillButton(
                                controller = abstractTranslation,
                                containerColor = colors.accent.copy(alpha = if (dark) 0.22f else 0.12f),
                                textColor = colors.accent,
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.tag_pixpedia_title),
                                kind = CouiTextKind.GroupFooter,
                                color = colors.summary,
                            )
                        }
                        Text(
                            text = stringResource(R.string.tag_pixpedia_more),
                            kind = CouiTextKind.GroupFooter,
                            color = colors.accent,
                            modifier = Modifier
                                .softClickable(dark = dark, role = Role.Button, shape = SkeletonBarShape) { onOpenDetails(tag) }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Classic pre-Pixpedia tag header layout.
 */
@Composable
private fun ClassicTagHeaderCard(
    tag: String,
    coverUrl: String,
    metadata: TagMetadata?,
    metadataLoading: Boolean,
    favorited: Boolean,
    blocked: Boolean,
    backdrop: CouiBackdrop,
    dark: Boolean,
    listQuality: ImageQuality,
    onToggleFavorite: () -> Unit,
    onUnblock: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val englishName = metadata?.englishName?.trim()?.takeIf { it.isNotEmpty() }
    val countText = when {
        metadata != null -> stringResource(
            R.string.tag_header_works_count,
            NumberFormat.getIntegerInstance().format(metadata.totalWorks),
        )
        metadataLoading -> stringResource(R.string.tag_header_works_loading)
        else -> stringResource(R.string.tag_header_works_unavailable)
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = AdaptiveTokens.TagHeaderMaxWidth)
                .fillMaxWidth()
                .clip(ClassicCardShape)
                .background(colors.card)
                .padding(ClassicCardPadding),
            verticalAlignment = Alignment.Top,
        ) {
            if (coverUrl.isBlank()) {
                Box(
                    Modifier
                        .size(108.dp)
                        .clip(ClassicCoverShape)
                        .background(colors.background),
                )
            } else {
                val resolvedCoverUrl = remember(coverUrl, listQuality) {
                    resolveListThumbUrl(coverUrl, listQuality)
                }
                RetryableImage(
                    url = resolvedCoverUrl,
                    contentDescription = tag,
                    contentScale = ContentScale.Crop,
                    allowRgb565 = listQuality != ImageQuality.ORIGINAL,
                    maxDecodeSizePx = listMaxDecodeSizePx(listQuality),
                    showLoadingSpinner = true,
                    spinnerColor = colors.accent.copy(alpha = 0.85f),
                    spinnerSize = 24.dp,
                    modifier = Modifier
                        .size(108.dp)
                        .clip(ClassicCoverShape)
                        .background(colors.background),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 108.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        text = tag,
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (englishName != null) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = englishName,
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = countText,
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(10.dp))
                val blockedActionColor = if (blocked) {
                    if (dark) Color(0xFFE67E22) else Color(0xFFD96B1B)
                } else {
                    null
                }
                GlowChip(
                    text = stringResource(
                        when {
                            blocked -> R.string.content_badge_blocked
                            favorited -> R.string.tag_favorite_added
                            else -> R.string.tag_favorite_add
                        },
                    ),
                    selected = !blocked && favorited,
                    whiteMaterial = !blocked && !favorited,
                    colored = blockedActionColor,
                    onClick = if (blocked) onUnblock else onToggleFavorite,
                    backdrop = backdrop,
                    dark = dark,
                    modifier = Modifier.align(Alignment.End),
                )
            }
        }
    }
}
