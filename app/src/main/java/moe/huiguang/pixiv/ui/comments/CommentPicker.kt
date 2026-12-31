/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.comments

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.CommentEmoji
import moe.huiguang.pixiv.data.model.CommentStamp
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.SecondaryButton
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.shape.CachedCouiShape

internal enum class CommentPickerTab { Emoji, Stamps }

private val PickerCellShape = CachedCouiShape(12.dp, 3f)
private val StampImageShape = CachedCouiShape(10.dp, 3f)

@Composable
internal fun CommentPicker(
    tab: CommentPickerTab,
    onTabChange: (CommentPickerTab) -> Unit,
    emojis: List<CommentEmoji>?,
    emojisFailed: Boolean,
    onRetryEmojis: () -> Unit,
    onEmoji: (CommentEmoji) -> Unit,
    stamps: List<CommentStamp>?,
    stampsFailed: Boolean,
    onRetryStamps: () -> Unit,
    onStamp: (CommentStamp) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val navBottom = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)
        .asPaddingValues().calculateBottomPadding()
    val labels = listOf(
        stringResource(R.string.comments_tab_emoji),
        stringResource(R.string.comments_tab_stamps),
    )
    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = CouiPageDefaults.rowPadding,
                    top = 12.dp,
                    end = CouiPageDefaults.rowPadding,
                    bottom = 10.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.comments_picker_title),
                kind = CouiTextKind.SheetTitle,
                color = colors.title,
            )
            Spacer(Modifier.weight(1f))
            SegmentedControl(
                modifier = Modifier.widthIn(min = 196.dp),
                labels = labels,
                selectedIndex = tab.ordinal,
                onSelected = touchSelection { index ->
                    onTabChange(if (index == 0) CommentPickerTab.Emoji else CommentPickerTab.Stamps)
                },
                small = true,
            )
        }
        Divider(startIndent = CouiPageDefaults.rowPadding, endIndent = CouiPageDefaults.rowPadding)
        val isRtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                val sign = if (isRtl) -1 else 1
                val dir = (if (targetState.ordinal >= initialState.ordinal) 1 else -1) * sign
                (fadeIn() + slideInHorizontally { it / 6 * dir }) togetherWith
                    (fadeOut() + slideOutHorizontally { -it / 6 * dir })
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            label = "CommentPickerTabContent",
        ) { activeTab ->
            when (activeTab) {
                CommentPickerTab.Emoji -> EmojiGridContent(
                    emojis = emojis,
                    failed = emojisFailed,
                    dark = dark,
                    bottomPadding = navBottom,
                    onRetry = onRetryEmojis,
                    onSelect = onEmoji,
                )
                CommentPickerTab.Stamps -> StampGridContent(
                    stamps = stamps,
                    failed = stampsFailed,
                    dark = dark,
                    bottomPadding = navBottom,
                    onRetry = onRetryStamps,
                    onSelect = onStamp,
                )
            }
        }
    }
}

@Composable
private fun EmojiGridContent(
    emojis: List<CommentEmoji>?,
    failed: Boolean,
    dark: Boolean,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onRetry: () -> Unit,
    onSelect: (CommentEmoji) -> Unit,
) {
    if (failed || emojis.isNullOrEmpty()) {
        PickerStatusBox(
            label = when {
                failed -> R.string.comments_emojis_failed
                emojis == null -> R.string.search_loading
                else -> R.string.comments_emojis_empty
            },
            showRetry = failed || emojis != null,
            bottomPadding = bottomPadding,
            onRetry = onRetry,
        )
    } else {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(52.dp),
            contentPadding = PaddingValues(
                start = CouiPageDefaults.rowPadding,
                top = 10.dp,
                end = CouiPageDefaults.rowPadding,
                bottom = 10.dp + bottomPadding,
            ),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            overscrollEffect = rememberCouiOverscrollEffect(),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(emojis, key = { it.slug }) { emoji ->
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(PickerCellShape)
                        .softClickable(dark = dark, role = Role.Button) { onSelect(emoji) },
                    contentAlignment = Alignment.Center,
                ) {
                    RetryableImage(
                        url = emoji.url,
                        contentDescription = emoji.slug,
                        contentScale = ContentScale.Fit,
                        maxDecodeSizePx = COMMENT_EMOJI_DECODE_PX,
                        cacheKey = commentEmojiCacheKey(emoji.url),
                        modifier = Modifier.size(34.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun StampGridContent(
    stamps: List<CommentStamp>?,
    failed: Boolean,
    dark: Boolean,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onRetry: () -> Unit,
    onSelect: (CommentStamp) -> Unit,
) {
    if (failed || stamps.isNullOrEmpty()) {
        PickerStatusBox(
            label = when {
                failed -> R.string.comments_stamps_failed
                stamps == null -> R.string.search_loading
                else -> R.string.comments_stamps_empty
            },
            showRetry = failed || stamps != null,
            bottomPadding = bottomPadding,
            onRetry = onRetry,
        )
    } else {
        val context = LocalContext.current
        LazyVerticalGrid(
            columns = GridCells.Adaptive(76.dp),
            contentPadding = PaddingValues(
                start = CouiPageDefaults.rowPadding,
                top = 10.dp,
                end = CouiPageDefaults.rowPadding,
                bottom = 10.dp + bottomPadding,
            ),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            overscrollEffect = rememberCouiOverscrollEffect(),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(stamps, key = { it.id }) { stamp ->
                var ready by remember(context, stamp.url) {
                    mutableStateOf(isCommentAssetMemoryCached(context, stamp.url, isStamp = true))
                }
                Box(
                    modifier = Modifier
                        .height(74.dp)
                        .clip(PickerCellShape)
                        .softClickable(dark = dark, enabled = ready, role = Role.Button) {
                            onSelect(stamp)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    RetryableImage(
                        url = stamp.url,
                        contentDescription = stringResource(R.string.comments_stamp_number, stamp.id),
                        contentScale = ContentScale.Fit,
                        maxDecodeSizePx = COMMENT_STAMP_DECODE_PX,
                        cacheKey = commentStampCacheKey(stamp.url),
                        modifier = Modifier.size(64.dp).clip(StampImageShape),
                        onReadyChanged = { ready = it },
                    )
                }
            }
        }
    }
}

@Composable
private fun PickerStatusBox(
    label: Int,
    showRetry: Boolean,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onRetry: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    Box(
        modifier = Modifier.fillMaxSize().padding(bottom = bottomPadding),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = stringResource(label), kind = CouiTextKind.ItemSummary, color = colors.summary)
            if (showRetry) {
                SecondaryButton(text = stringResource(R.string.action_retry), onClick = onRetry)
            }
        }
    }
}
