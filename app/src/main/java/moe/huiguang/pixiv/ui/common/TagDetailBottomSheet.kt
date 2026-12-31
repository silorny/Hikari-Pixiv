/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.huiguang.pixiv.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.sheet.BottomSheet
import com.itos.coui.sheet.CouiSheetButton
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import java.text.NumberFormat
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.TagEncyclopediaKind
import moe.huiguang.pixiv.data.model.TagMetadata
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.search.MultiTagQuery
import moe.huiguang.pixiv.design.components.ArcLoadingSpinner
import moe.huiguang.pixiv.design.components.GlowChip
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.TagButton
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.ui.search.AnyTagColor

private val TagSheetBannerShape = CouiShape(16.dp, 3f)

/**
 * Persistent COUI BottomSheet showing a tag's translation, Pixpedia encyclopedia abstract,
 * redirect / disambiguation interactions, related tags, and quick Search / Favorite / Block actions.
 *
 * Always keep this composable mounted and toggle [visible].value to preserve exit animations.
 */
@Composable
internal fun TagDetailBottomSheet(
    visible: MutableState<Boolean>,
    tag: String,
    initialMetadata: TagMetadata? = null,
    initialTranslation: String? = null,
    api: PixivApi,
    translation: TranslationService? = null,
    translationConfig: TranslationConfig? = null,
    favorited: Boolean,
    blocked: Boolean,
    windowBackdrop: CouiBackdrop? = null,
    onSearchTag: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onToggleBlock: (String) -> Unit,
    onOpenExternalUrl: (String) -> Unit = {},
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val localeTag = LocalLocale.current.platformLocale.toLanguageTag()
    val chipBackdrop = rememberCouiBackdrop()

    var metadata by remember(tag, initialMetadata) { mutableStateOf(initialMetadata) }
    var loading by remember(tag, initialMetadata) {
        mutableStateOf(initialMetadata?.pixpediaAbstract.isNullOrBlank())
    }

    LaunchedEffect(visible.value, tag, initialMetadata) {
        if (!visible.value || tag.isBlank()) return@LaunchedEffect
        val existing = metadata?.takeIf { it.tag.equals(tag, ignoreCase = true) }
        if (!existing?.pixpediaAbstract.isNullOrBlank()) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        val fetched = runCatching { api.tagEncyclopedia(tag, lang = localeTag) }.getOrNull()
        if (fetched != null) {
            metadata = existing?.copy(
                englishName = fetched.englishName ?: existing.englishName,
                officialCoverUrl = fetched.officialCoverUrl ?: existing.officialCoverUrl,
                translatedName = fetched.translatedName ?: existing.translatedName,
                localizedNames = existing.localizedNames + fetched.localizedNames,
                romaji = fetched.romaji ?: existing.romaji,
                pixpediaTag = fetched.pixpediaTag ?: existing.pixpediaTag,
                pixpediaAbstract = fetched.pixpediaAbstract ?: existing.pixpediaAbstract,
                pixpediaParentTag = fetched.pixpediaParentTag ?: existing.pixpediaParentTag,
                pixpediaRelatedTags = fetched.pixpediaRelatedTags.ifEmpty { existing.pixpediaRelatedTags },
                pixpediaDisambiguationTags = fetched.pixpediaDisambiguationTags.ifEmpty { existing.pixpediaDisambiguationTags },
                pixpediaKind = if (fetched.pixpediaKind != TagEncyclopediaKind.NORMAL) fetched.pixpediaKind else existing.pixpediaKind,
                pixpediaRedirectTarget = fetched.pixpediaRedirectTarget ?: existing.pixpediaRedirectTarget,
                pixpediaUrl = fetched.pixpediaUrl ?: existing.pixpediaUrl,
            ) ?: fetched
        }
        loading = false
    }

    val abstractText = metadata?.pixpediaAbstract?.trim().orEmpty()
    BottomSheet(
        visible = visible,
        backdrop = windowBackdrop,
        showDragHandle = true,
        titleContent = {
            Text(
                text = stringResource(
                    if (abstractText.isBlank()) R.string.tag_sheet_title else R.string.tag_pixpedia_title,
                ),
                kind = CouiTextKind.SheetTitle,
            )
        },
        trailingButton = CouiSheetButton(
            onClick = touchAction { visible.value = false },
            label = stringResource(R.string.action_close),
            enabled = visible.value,
        ),
    ) {
        val name = rememberTagName(tag, metadata, loading, translation, translationConfig, initialTranslation)
        val abstractTranslation = rememberInlineTranslation(
            sourceText = abstractText,
            service = translation,
            config = translationConfig,
            translationScope = TranslationScope.PIXPEDIA,
        )
        Box(Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .matchParentSize()
                    .couiBackdrop(chipBackdrop)
                    .background(colors.background),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val shownTrans = name.text
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    metadata?.officialCoverUrl?.takeIf { it.isNotBlank() }?.let { cover ->
                        RetryableImage(
                            url = cover,
                            contentDescription = null,
                            maxDecodeSizePx = 360,
                            modifier = Modifier.size(76.dp).clip(TagSheetBannerShape).background(colors.card),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "#$tag",
                            kind = CouiTextKind.TopBar,
                            color = colors.title,
                            modifier = if (shownTrans == null) name.editModifier else Modifier,
                        )
                        if (!shownTrans.isNullOrBlank()) {
                            Text(text = shownTrans, kind = CouiTextKind.ItemTitle, color = colors.accent, modifier = name.editModifier)
                        }
                        val metaSub = buildList {
                            metadata?.romaji?.takeIf {
                                it.isNotBlank() && !it.equals(shownTrans, true) && !it.equals(tag, true)
                            }?.let(::add)
                            val total = metadata?.totalWorks ?: 0
                            if (total > 0) {
                                add(stringResource(R.string.tag_header_works_count, NumberFormat.getIntegerInstance().format(total)))
                            }
                        }.joinToString(" · ")
                        if (metaSub.isNotBlank()) {
                            Text(text = metaSub, kind = CouiTextKind.ItemSummary, color = colors.summary)
                        }
                        TagTranslationAction(name.controller, chipBackdrop)
                    }
                }

                // Redirect banner
                val redirectTarget = metadata?.pixpediaRedirectTarget
                if (metadata?.pixpediaKind == TagEncyclopediaKind.REDIRECT && !redirectTarget.isNullOrBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(TagSheetBannerShape)
                            .background(colors.accent.copy(alpha = if (dark) 0.18f else 0.10f))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.tag_redirect_label, redirectTarget),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.title,
                        )
                        Button(
                            onClick = touchAction(HapticFeedbackType.Confirm) {
                                visible.value = false
                                onSearchTag(redirectTarget)
                            },
                            style = CouiButtonStyle.Primary,
                        ) {
                            Text(
                                text = stringResource(R.string.tag_redirect_action),
                                kind = CouiTextKind.Button,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Disambiguation candidates
                val disambig = metadata?.pixpediaDisambiguationTags.orEmpty()
                if (metadata?.pixpediaKind == TagEncyclopediaKind.DISAMBIGUATION && disambig.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.tag_disambiguation_title),
                            kind = CouiTextKind.GroupTitle,
                            color = colors.accent,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            disambig.forEach { candidate ->
                                TagButton(
                                    text = "#$candidate",
                                    backdrop = chipBackdrop,
                                    onClick = {
                                        visible.value = false
                                        onSearchTag(candidate)
                                    },
                                )
                            }
                        }
                    }
                }

                // Pixpedia abstract
                Group {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when {
                            loading && abstractText.isBlank() -> Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ArcLoadingSpinner(
                                    color = colors.accent,
                                    size = 18.dp,
                                    strokeWidth = 2.dp,
                                )
                                Text(
                                    text = stringResource(R.string.tag_sheet_loading),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            }
                            abstractText.isNotBlank() -> {
                                val shownAbstract = if (abstractTranslation.showingTranslated && !abstractTranslation.translatedText.isNullOrBlank()) {
                                    abstractTranslation.translatedText.orEmpty()
                                } else {
                                    abstractText
                                }
                                Text(
                                    text = shownAbstract,
                                    kind = CouiTextKind.ItemTitle,
                                    color = colors.title,
                                )
                                TagTranslationAction(abstractTranslation)
                            }
                            else -> Text(
                                text = stringResource(R.string.tag_sheet_no_pixpedia),
                                kind = CouiTextKind.ItemSummary,
                                color = colors.summary,
                            )
                        }
                    }
                    metadata?.pixpediaUrl?.takeIf { abstractText.isNotBlank() && it.isNotBlank() }?.let { url ->
                        Divider()
                        Item(
                            onClick = touchAction { onOpenExternalUrl(url) },
                            trailing = { NextChevron() },
                            title = {
                                Text(
                                    text = stringResource(R.string.tag_sheet_open_dic),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.accent,
                                )
                            },
                        )
                    }
                }

                // Parent & related tags
                val parentTag = metadata?.pixpediaParentTag
                val relatedTags = metadata?.pixpediaRelatedTags.orEmpty()
                if (!parentTag.isNullOrBlank() || relatedTags.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!parentTag.isNullOrBlank()) {
                            Text(
                                text = stringResource(R.string.tag_sheet_parent),
                                kind = CouiTextKind.GroupTitle,
                                color = colors.summary,
                            )
                            TagButton(
                                text = "#$parentTag",
                                backdrop = chipBackdrop,
                                onClick = {
                                    visible.value = false
                                    onSearchTag(parentTag)
                                },
                            )
                        }
                        if (relatedTags.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.tag_sheet_related),
                                kind = CouiTextKind.GroupTitle,
                                color = colors.summary,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                relatedTags.forEach { rel ->
                                    TagButton(
                                        text = "#$rel",
                                        backdrop = chipBackdrop,
                                        onClick = {
                                            visible.value = false
                                            onSearchTag(rel)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GlowChip(
                        text = stringResource(R.string.tag_sheet_search),
                        selected = true,
                        onClick = {
                            visible.value = false
                            onSearchTag(tag)
                        },
                        backdrop = chipBackdrop,
                        dark = dark,
                    )
                    val splitQuery = remember(tag) { MultiTagQuery.fromSlashSeparatedTag(tag) }
                    if (splitQuery != null) {
                        GlowChip(
                            text = stringResource(R.string.tag_sheet_search_multiple),
                            colored = AnyTagColor,
                            onClick = {
                                visible.value = false
                                onSearchTag(splitQuery)
                            },
                            backdrop = chipBackdrop,
                            dark = dark,
                        )
                    }
                    GlowChip(
                        text = stringResource(if (favorited) R.string.tag_favorite_added else R.string.tag_favorite_add),
                        onClick = { onToggleFavorite(tag) },
                        selected = favorited,
                        whiteMaterial = !favorited,
                        backdrop = chipBackdrop,
                        dark = dark,
                    )
                    GlowChip(
                        text = stringResource(if (blocked) R.string.tag_block_added else R.string.tag_block_add),
                        onClick = { onToggleBlock(tag) },
                        colored = if (blocked) Color(0xFFD96B1B) else null,
                        whiteMaterial = !blocked,
                        backdrop = chipBackdrop,
                        dark = dark,
                    )
                }
            }
        }
    }
}
