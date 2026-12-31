/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.slider.Slider
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import kotlin.math.roundToInt
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.components.MenuSettingItem

/** Secondary settings page for thumbnail, detail, viewer image quality, and manga preload depth. */
@Composable
fun QualitySettingsScreen(
    settings: SettingsStore,
    onBack: () -> Unit,
) {
    val state by settings.state.collectAsState()
    val colors = CouiPageDefaults.themeColors()
    val cardQualityOptions = listOf(
        ImageQuality.LOW to stringResource(R.string.quality_tier_low),
        ImageQuality.MEDIUM to stringResource(R.string.quality_tier_medium),
        ImageQuality.HIGH to stringResource(R.string.quality_tier_high),
    )
    val detailQualityOptions = cardQualityOptions + (
        ImageQuality.ORIGINAL to stringResource(R.string.quality_tier_original)
    )

    SettingsSubpageScaffold(
        title = stringResource(R.string.settings_quality),
        onBack = onBack,
    ) {
        @Composable
        fun qualityRow(
            title: Int,
            summary: Int,
            selected: ImageQuality,
            onSelect: (ImageQuality) -> Unit,
            options: List<Pair<ImageQuality, String>> = cardQualityOptions,
            first: Boolean = false,
            last: Boolean = false,
        ) {
            MenuSettingItem(
                title = stringResource(title),
                summary = stringResource(summary),
                valueText = options.firstOrNull { it.first == selected }?.second.orEmpty(),
                items = options.map { (tier, label) ->
                    CouiMenuItem(value = tier, text = label, selected = tier == selected)
                },
                first = first,
                last = last,
                onSelect = onSelect,
            )
        }
        Group {
            qualityRow(R.string.quality_waterfall, R.string.quality_waterfall_summary,
                state.waterfallQuality, settings::setWaterfallQuality, first = true)
            Divider()
            qualityRow(R.string.quality_list, R.string.quality_list_summary,
                state.listQuality, settings::setListQuality)
            Divider()
            qualityRow(R.string.quality_detail, R.string.quality_detail_summary,
                state.detailQuality, settings::setDetailQuality, detailQualityOptions)
            Divider()
            qualityRow(R.string.quality_viewer_illust, R.string.quality_viewer_illust_summary,
                state.illustViewerQuality, settings::setIllustViewerQuality, detailQualityOptions)
            Divider()
            qualityRow(R.string.quality_viewer_manga, R.string.quality_viewer_manga_summary,
                state.mangaViewerQuality, settings::setMangaViewerQuality, detailQualityOptions, last = true)
        }

        val preloadTitle = stringResource(R.string.quality_manga_preload)
        var draftPreload by remember { mutableFloatStateOf(state.mangaPreloadPages.toFloat()) }
        LaunchedEffect(state.mangaPreloadPages) {
            draftPreload = state.mangaPreloadPages.toFloat()
        }
        val roundedPreload = draftPreload.roundToInt().coerceIn(0, 6)
        val valueLabel = if (roundedPreload == 0) {
            stringResource(R.string.quality_manga_preload_off)
        } else {
            stringResource(R.string.quality_manga_preload_pages_fmt, roundedPreload)
        }

        Group(
            title = stringResource(R.string.quality_preload_group),
            footer = stringResource(R.string.quality_manga_preload_footer),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = preloadTitle,
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title,
                    )
                    Text(
                        text = valueLabel,
                        kind = CouiTextKind.ItemValue,
                        color = if (roundedPreload == 0) colors.summary else colors.accent,
                    )
                }
                Slider(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = preloadTitle },
                    value = draftPreload,
                    onValueChange = { draftPreload = it },
                    valueRange = 0f..6f,
                    steps = 5,
                    showTickMarks = true,
                    hapticEnabled = state.touchHaptics,
                    onValueChangeFinished = {
                        settings.setMangaPreloadPages(draftPreload.roundToInt().coerceIn(0, 6))
                    },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    (0..6).forEach { step ->
                        Text(
                            text = step.toString(),
                            kind = CouiTextKind.ItemSummary,
                            color = if (step == roundedPreload) colors.accent else colors.summary,
                        )
                    }
                }
            }
        }
    }
}
