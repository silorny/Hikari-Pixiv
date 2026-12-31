/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.fanbox

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.CancellationException
import moe.huiguang.pixiv.App
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.FanboxCaptionLink
import moe.huiguang.pixiv.data.model.FanboxCreator
import moe.huiguang.pixiv.data.model.FanboxCreatorCardMeta
import moe.huiguang.pixiv.data.model.FanboxLinkTarget
import moe.huiguang.pixiv.data.model.FanboxPostSummary
import moe.huiguang.pixiv.data.net.FanboxApi
import moe.huiguang.pixiv.data.net.FanboxExchangeRateClient
import moe.huiguang.pixiv.data.store.SettingsState
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.controlSource
import moe.huiguang.pixiv.design.components.rememberControlAnchor
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.withMotion

private val FanboxLinksCardShape = CouiShape(20.dp, 3f)

private sealed interface FanboxLinkMetadata {
    data class CreatorMeta(
        val creator: FanboxCreator,
        val cardMeta: FanboxCreatorCardMeta? = null,
    ) : FanboxLinkMetadata

    data class PostMeta(val post: FanboxPostSummary) : FanboxLinkMetadata
}

/**
 * Clean detail-page card list displaying recognized FANBOX creator and post links extracted from
 * an artwork/novel description, lazily hydrated with creator/post metadata and FX-converted fees.
 */
@Composable
internal fun FanboxLinksSection(
    links: List<FanboxCaptionLink>,
    fanboxApi: FanboxApi?,
    onOpenCreator: (String) -> Unit,
    onOpenPost: (String) -> Unit,
    modifier: Modifier = Modifier,
    settingsState: SettingsState? = null,
    showHeader: Boolean = true,
    titleHorizontalPadding: Dp = 8.dp,
    cardHorizontalPadding: Dp = 0.dp,
    initialCreator: FanboxCreator? = null,
) {
    if (links.isEmpty()) return

    val context = LocalContext.current
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val fxState = if (settingsState != null) {
        rememberFanboxFxState(settingsState)
    } else {
        LocalFanboxFx.current
    }

    LaunchedEffect(
        settingsState?.fanboxCurrencyConvertEnabled,
        settingsState?.fanboxFxRatesJson,
        settingsState?.fanboxFxFetchedAtMs,
    ) {
        val current = settingsState ?: return@LaunchedEffect
        if (!current.fanboxCurrencyConvertEnabled) return@LaunchedEffect
        val stale = current.fanboxFxRatesJson.isBlank() ||
            System.currentTimeMillis() - current.fanboxFxFetchedAtMs >= FanboxExchangeRateClient.CACHE_TTL_MS
        if (stale) {
            (context.applicationContext as? App)?.container?.refreshFanboxExchangeRates()
        }
    }

    val initialMeta: Map<String, FanboxLinkMetadata> = remember(initialCreator) {
        if (initialCreator != null) {
            mapOf("creator:${initialCreator.creatorId.lowercase()}" to FanboxLinkMetadata.CreatorMeta(initialCreator))
        } else {
            emptyMap()
        }
    }
    var metadata by remember(links, initialMeta) { mutableStateOf<Map<String, FanboxLinkMetadata>>(initialMeta) }

    LaunchedEffect(links, fanboxApi) {
        val api = fanboxApi ?: return@LaunchedEffect
        val resolved = LinkedHashMap<String, FanboxLinkMetadata>(metadata)
        var changed = false
        for (item in links) {
            val existing = resolved[item.dedupKey]
            val fetched = try {
                when (val target = item.target) {
                    is FanboxLinkTarget.Creator -> {
                        val existingCreator = existing as? FanboxLinkMetadata.CreatorMeta
                        if (existingCreator?.cardMeta != null) {
                            existingCreator
                        } else {
                            val creator = existingCreator?.creator ?: api.creator(target.creatorId)
                            val cardMeta = try {
                                api.creatorCardMeta(creator)
                            } catch (c: CancellationException) {
                                throw c
                            } catch (_: Throwable) {
                                null
                            }
                            FanboxLinkMetadata.CreatorMeta(creator = creator, cardMeta = cardMeta)
                        }
                    }
                    is FanboxLinkTarget.Post -> {
                        if (existing is FanboxLinkMetadata.PostMeta) {
                            existing
                        } else {
                            FanboxLinkMetadata.PostMeta(api.postDetail(target.postId).summary)
                        }
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (_: Throwable) {
                null
            }
            if (fetched != null && fetched != existing) {
                resolved[item.dedupKey] = fetched
                changed = true
            }
        }
        if (changed) {
            metadata = resolved
        }
    }

    CompositionLocalProvider(LocalFanboxFx provides fxState) {
        Column(modifier = modifier.fillMaxWidth()) {
            if (showHeader) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = titleHorizontalPadding, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FanboxBadgePill(
                        text = stringResource(R.string.fanbox_title),
                        backgroundColor = FanboxGoldChipColor,
                        contentColor = Color.White,
                        shape = FanboxCompactTagShape,
                    )
                    Text(
                        text = stringResource(R.string.detail_fanbox_links),
                        kind = CouiTextKind.GroupTitle,
                        color = colors.summary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(6.dp))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = cardHorizontalPadding)
                    .clip(FanboxLinksCardShape)
                    .background(colors.card, FanboxLinksCardShape),
            ) {
                links.forEachIndexed { index, link ->
                    if (index > 0) {
                        Divider(
                            startIndent = 68.dp,
                            endIndent = 14.dp,
                        )
                    }
                    key(link.dedupKey) {
                        val meta = metadata[link.dedupKey]
                        when (val target = link.target) {
                            is FanboxLinkTarget.Creator -> {
                                val creatorMeta = meta as? FanboxLinkMetadata.CreatorMeta
                                FanboxCreatorLinkRow(
                                    creatorId = target.creatorId,
                                    creator = creatorMeta?.creator,
                                    cardMeta = creatorMeta?.cardMeta,
                                    fallbackLabel = link.label,
                                    dark = dark,
                                    onClick = { onOpenCreator(target.creatorId) },
                                )
                            }
                            is FanboxLinkTarget.Post -> {
                                val post = (meta as? FanboxLinkMetadata.PostMeta)?.post
                                FanboxPostLinkRow(
                                    postId = target.postId,
                                    creatorIdHint = target.creatorId,
                                    post = post,
                                    fallbackLabel = link.label,
                                    dark = dark,
                                    onClick = { onOpenPost(target.postId) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FanboxCreatorLinkRow(
    creatorId: String,
    creator: FanboxCreator?,
    cardMeta: FanboxCreatorCardMeta?,
    fallbackLabel: String,
    dark: Boolean,
    onClick: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val fx = LocalFanboxFx.current
    val rowAnchor = rememberControlAnchor("detail_fanbox_creator_$creatorId", 20.dp)
    val title = creator?.name?.ifBlank { null }
        ?: fallbackLabel.ifBlank { null }
        ?: "@$creatorId"
    val subtitle = if (creator != null) {
        "@${creator.creatorId} · ${stringResource(R.string.fanbox_author_banner_subtitle)}"
    } else {
        "@$creatorId · ${stringResource(R.string.fanbox_link_creator_subtitle)}"
    }
    val minPlanFee = cardMeta?.minPlanFee

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .controlSource(rowAnchor, colors.card)
            .softClickable(dark = dark, role = Role.Button) { rowAnchor.withMotion(onClick) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!creator?.avatarUrl.isNullOrBlank()) {
            RetryableImage(
                url = creator.avatarUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(colors.background),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(colors.background, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = "F",
                    style = TextStyle(
                        color = colors.summary,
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
                Text(
                    text = title,
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (creator?.isSupported == true) {
                    FanboxBadgePill(
                        text = stringResource(R.string.fanbox_author_supported_badge),
                        backgroundColor = FanboxGoldChipColor,
                        contentColor = Color.White,
                        shape = FanboxCompactTagShape,
                    )
                }
            }
            Text(
                text = subtitle,
                kind = CouiTextKind.ItemSummary,
                color = colors.summary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (minPlanFee != null && minPlanFee > 0) {
                val converted = fx.formatConverted(minPlanFee)
                val feeLabel = if (converted != null) {
                    stringResource(R.string.fanbox_fx_fee_min_fmt, converted)
                } else {
                    stringResource(R.string.fanbox_creator_min_fee_fmt, minPlanFee)
                }
                FanboxBadgePill(
                    text = feeLabel,
                    backgroundColor = fanboxGoldContainerColor(dark),
                    contentColor = fanboxGoldTextColor(dark),
                    shape = FanboxCompactTagShape,
                )
            }
            NextChevron()
        }
    }
}

@Composable
private fun FanboxPostLinkRow(
    postId: String,
    creatorIdHint: String?,
    post: FanboxPostSummary?,
    fallbackLabel: String,
    dark: Boolean,
    onClick: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val rowAnchor = rememberControlAnchor("detail_fanbox_post_$postId", 20.dp)
    val title = post?.title?.ifBlank { null }
        ?: fallbackLabel.ifBlank { null }
        ?: stringResource(R.string.fanbox_link_post_fallback_fmt, postId)
    val subtitle = buildList {
        val creatorLabel = post?.creatorName?.ifBlank { null }
            ?: post?.creatorId?.takeIf { it.isNotBlank() }?.let { "@$it" }
            ?: creatorIdHint?.takeIf { it.isNotBlank() }?.let { "@$it" }
        if (!creatorLabel.isNullOrBlank()) add(creatorLabel)
        val date = post?.publishedAt?.let(::formatFanboxDate).orEmpty()
        if (date.isNotBlank()) add(date)
        if (isEmpty()) add("ID $postId")
    }.joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .controlSource(rowAnchor, colors.card)
            .softClickable(dark = dark, role = Role.Button) { rowAnchor.withMotion(onClick) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!post?.coverUrl.isNullOrBlank()) {
            RetryableImage(
                url = post.coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(46.dp)
                    .clip(FanboxMediaShape)
                    .background(colors.background),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(FanboxMediaShape)
                    .background(colors.background, FanboxMediaShape),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = "F",
                    style = TextStyle(
                        color = colors.summary,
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
            Text(
                text = title,
                kind = CouiTextKind.ItemTitle,
                color = colors.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                kind = CouiTextKind.ItemSummary,
                color = colors.summary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (post != null) {
                FanboxFeePill(feeRequired = post.feeRequired)
            }
            NextChevron()
        }
    }
}
