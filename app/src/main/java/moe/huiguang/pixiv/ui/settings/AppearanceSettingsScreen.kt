/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.theme.CouiTheme
import moe.huiguang.pixiv.HikariActivity
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.data.store.ThemeMode
import moe.huiguang.pixiv.design.components.ArtworkCardOuterShape
import moe.huiguang.pixiv.design.components.FloatingSegmentedControl
import moe.huiguang.pixiv.design.components.ProceduralAnimeArtwork
import moe.huiguang.pixiv.design.components.RadioSettingItem
import moe.huiguang.pixiv.design.components.SwitchSettingItem

private const val PreviewItemCount = 12

internal fun ThemeMode.labelResource() = when (this) {
    ThemeMode.SYSTEM -> R.string.settings_theme_system
    ThemeMode.LIGHT -> R.string.settings_theme_light
    ThemeMode.DARK -> R.string.settings_theme_dark
}

@Composable
internal fun AppearanceSettingsScreen(
    settings: SettingsStore,
    onBack: () -> Unit,
) {
    ThemeWaveHost(settings) { selectTheme ->
        AppearanceSettingsContent(settings, onBack, selectTheme)
    }
}

@Composable
private fun AppearanceSettingsContent(
    settings: SettingsStore,
    onBack: () -> Unit,
    selectTheme: (ThemeMode, Offset) -> Unit,
) {
    val state by settings.state.collectAsState()
    SettingsSubpageScaffold(title = stringResource(R.string.settings_appearance_effects), onBack = onBack) {
        var section by rememberSaveable { mutableIntStateOf(0) }
        val backdrop = rememberCouiBackdrop()
        val colors = CouiPageDefaults.themeColors()
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(304.dp).clip(ArtworkCardOuterShape)) {
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Adaptive(104.dp),
                modifier = Modifier.fillMaxSize().couiBackdrop(backdrop).background(colors.background),
                verticalItemSpacing = 8.dp,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                userScrollEnabled = false,
            ) {
                items(PreviewItemCount) { index ->
                    ProceduralAnimeArtwork(
                        seed = section * PreviewItemCount + index,
                        modifier = Modifier.fillMaxWidth().aspectRatio(if (index % 2 == 0) 0.9f else 1.35f)
                            .clip(ArtworkCardOuterShape),
                    )
                }
            }
            FloatingSegmentedControl(
                labels = listOf(stringResource(R.string.home_recommend), stringResource(R.string.home_ranking)),
                selectedIndex = section,
                onSelected = { section = it },
                backdrop = backdrop,
                dark = CouiTheme.isDark,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
            )
        }

        Group(title = stringResource(R.string.settings_appearance)) {
            Column(Modifier.selectableGroup()) {
                ThemeMode.entries.forEachIndexed { index, mode ->
                    if (index > 0) Divider()
                    var origin by remember(mode) { mutableStateOf(Offset.Unspecified) }
                    RadioSettingItem(
                        title = stringResource(mode.labelResource()),
                        selected = state.themeMode == mode,
                        first = index == 0,
                        last = index == ThemeMode.entries.lastIndex,
                        indicatorModifier = Modifier.onGloballyPositioned { origin = it.boundsInWindow().center },
                        onSelect = { selectTheme(mode, origin) },
                    )
                }
            }
        }

        val sharedViewSupported = (LocalActivity.current as? HikariActivity)?.artworkMotion?.supported == true
        Group(
            title = stringResource(R.string.settings_visual_effects),
            footer = if (sharedViewSupported) {
                stringResource(R.string.settings_shared_view_experimental_footer)
            } else {
                null
            },
        ) {
            SwitchSettingItem(
                title = stringResource(R.string.settings_contour_glow),
                summary = stringResource(R.string.settings_contour_glow_summary),
                checked = state.contourGlow,
                first = sharedViewSupported,
                onCheckedChange = { settings.setContourGlow(it) },
            )
            if (sharedViewSupported) {
                Divider()
                SwitchSettingItem(
                    title = stringResource(R.string.settings_shared_view),
                    summary = stringResource(R.string.settings_shared_view_summary),
                    checked = state.sharedViewEnabled,
                    last = true,
                    onCheckedChange = { settings.setSharedViewEnabled(it) },
                )
            }
        }
    }
}
