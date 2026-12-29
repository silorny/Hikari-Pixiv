/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.huiguang.pixiv.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.Item
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.theme.CouiTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.RecommendQualityLevel
import moe.huiguang.pixiv.data.net.FanboxApi
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.store.ContentFilterPolicy
import moe.huiguang.pixiv.data.store.HomeRecommendSource
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.components.RadioSettingItem
import moe.huiguang.pixiv.design.components.SwitchSettingItem
import moe.huiguang.pixiv.design.components.TagButton
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.ui.common.SecondaryTopBar

private enum class PendingWebBindAction {
    ENABLE_R18_RECOMMEND,
    SELECT_WEB_SOURCE,
    MANAGE_ONLY,
}

// The page owns its ViewModelStore. A rotation or going into the background keeps
// this draft alive. Finishing the page (including system back) commits it once.
internal class PendingUnblocks(private val commit: (Set<String>) -> Unit) : ViewModel() {
    val tags = mutableStateListOf<String>()

    fun toggle(tag: String) {
        if (!tags.remove(tag)) tags.add(tag)
    }

    override fun onCleared() {
        if (tags.isNotEmpty()) commit(tags.toSet())
    }
}

/** Secondary settings page for per-category R-18, R-18G, AI, and recommendation filtering. */
@Composable
fun ContentFilterScreen(
    settings: SettingsStore,
    api: PixivApi,
    fanboxApi: FanboxApi? = null,
    onBack: () -> Unit,
) {
    val state by settings.state.collectAsState()
    val webR18Expired by api.webR18SessionExpired.collectAsState()
    val pending = viewModel { PendingUnblocks(settings::removeBlockedTags) }
    val dark = CouiTheme.isDark
    val windowBackdrop = rememberCouiWindowBackdrop()
    val dialogMaterial = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
        CouiDialogDefaults.material(dark)
    } else {
        null
    }

    val webSheetVisible = remember { mutableStateOf(false) }
    var manualDialogVisible by remember { mutableStateOf(false) }
    var manageDialogVisible by remember { mutableStateOf(false) }
    var boundToastVisible by remember { mutableStateOf(false) }
    var pendingWebBindAction by remember { mutableStateOf(PendingWebBindAction.ENABLE_R18_RECOMMEND) }

    val session = state.session
    val isOAuthSession = session?.isOAuth == true
    val hasWebCookie = session?.hasCookie == true

    val policyOptions = listOf(
        ContentFilterPolicy.FILTER to stringResource(R.string.content_filter_mode_filter),
        ContentFilterPolicy.SHOW to stringResource(R.string.content_filter_mode_show),
        ContentFilterPolicy.BLUR to stringResource(R.string.content_filter_mode_blur),
    )
    val recommendQualityOptions = listOf(
        RecommendQualityLevel.OFF to stringResource(R.string.content_filter_recommend_off),
        RecommendQualityLevel.STANDARD to stringResource(R.string.content_filter_recommend_standard),
        RecommendQualityLevel.STRICT to stringResource(R.string.content_filter_recommend_strict),
    )
    val recommendSourceOptions = listOf(
        HomeRecommendSource.APP to stringResource(R.string.content_filter_recommend_source_app),
        HomeRecommendSource.WEB to stringResource(R.string.content_filter_recommend_source_web),
    )
    val effectiveRecommendSource = when {
        !isOAuthSession && hasWebCookie -> HomeRecommendSource.WEB
        state.homeRecommendSource == HomeRecommendSource.WEB && hasWebCookie -> HomeRecommendSource.WEB
        else -> HomeRecommendSource.APP
    }
    val canSwitchRecommendSource = session != null && isOAuthSession

    SettingsSubpageScaffold(
        title = stringResource(R.string.settings_content_filter),
        onBack = onBack,
    ) {
        Group(
            title = stringResource(R.string.content_filter_group_content),
            footer = stringResource(R.string.profile_r18_summary),
        ) {
            MenuOptionSettingItem(
                title = stringResource(R.string.content_filter_r18),
                options = policyOptions,
                selected = state.r18Filter,
                onSelect = settings::setR18Filter,
            )
            Divider()
            MenuOptionSettingItem(
                title = stringResource(R.string.content_filter_r18g),
                options = policyOptions,
                selected = state.r18gFilter,
                onSelect = settings::setR18gFilter,
            )
            Divider()
            MenuOptionSettingItem(
                title = stringResource(R.string.content_filter_ai),
                options = policyOptions,
                selected = state.aiFilter,
                onSelect = settings::setAiFilter,
            )
        }
        Group(title = stringResource(R.string.content_filter_group_recommend)) {
            MenuOptionSettingItem(
                title = stringResource(R.string.content_filter_recommend_source),
                summary = stringResource(
                    if (!isOAuthSession && hasWebCookie) {
                        R.string.content_filter_recommend_source_web_only_summary
                    } else {
                        R.string.content_filter_recommend_source_summary
                    },
                ),
                options = recommendSourceOptions,
                selected = effectiveRecommendSource,
                enabled = canSwitchRecommendSource,
                onSelect = { source ->
                    if (source == HomeRecommendSource.APP) {
                        settings.setHomeRecommendSource(HomeRecommendSource.APP)
                    } else if (isOAuthSession && (!hasWebCookie || webR18Expired)) {
                        pendingWebBindAction = PendingWebBindAction.SELECT_WEB_SOURCE
                        webSheetVisible.value = true
                    } else {
                        settings.setHomeRecommendSource(HomeRecommendSource.WEB)
                    }
                },
            )
            Divider()
            MenuOptionSettingItem(
                title = stringResource(R.string.content_filter_recommend_quality),
                summary = stringResource(R.string.content_filter_recommend_quality_summary),
                options = recommendQualityOptions,
                selected = state.recommendQuality,
                onSelect = settings::setRecommendQuality,
            )
            Divider()
            SwitchSettingItem(
                title = stringResource(R.string.content_filter_hide_bookmarked),
                summary = stringResource(R.string.content_filter_hide_bookmarked_summary),
                checked = state.hideBookmarkedInRecommend,
                onCheckedChange = settings::setHideBookmarkedInRecommend,
            )
            Divider()
            SwitchSettingItem(
                title = stringResource(R.string.content_filter_show_r18_recommend),
                summary = stringResource(R.string.content_filter_show_r18_recommend_summary),
                enabled = session != null,
                checked = state.showR18InRecommend && session != null && (!isOAuthSession || hasWebCookie),
                onCheckedChange = { enabled ->
                    if (!enabled) {
                        settings.setShowR18InRecommend(false)
                    } else if (isOAuthSession && (!hasWebCookie || webR18Expired)) {
                        pendingWebBindAction = PendingWebBindAction.ENABLE_R18_RECOMMEND
                        webSheetVisible.value = true
                    } else {
                        settings.setShowR18InRecommend(true)
                    }
                },
            )
            if (isOAuthSession) {
                Divider()
                val sessionSummary = when {
                    !hasWebCookie -> stringResource(R.string.content_filter_web_r18_session_unbound)
                    webR18Expired -> stringResource(R.string.content_filter_web_r18_session_expired)
                    else -> stringResource(R.string.content_filter_web_r18_session_bound)
                }
                val pageColors = CouiPageDefaults.themeColors()
                Item(
                    modifier = Modifier.softClickable {
                        if (!hasWebCookie || webR18Expired) {
                            pendingWebBindAction = PendingWebBindAction.MANAGE_ONLY
                            webSheetVisible.value = true
                        } else {
                            manageDialogVisible = true
                        }
                    },
                    title = {
                        Text(
                            text = stringResource(R.string.content_filter_web_r18_session_title),
                            kind = CouiTextKind.ItemTitle,
                            color = pageColors.title,
                        )
                    },
                    summary = {
                        Text(
                            text = sessionSummary,
                            kind = CouiTextKind.ItemSummary,
                            color = if (webR18Expired && hasWebCookie) {
                                CouiDialogDefaults.colors(dark).destructive
                            } else {
                                pageColors.summary
                            },
                        )
                    },
                )
            }
        }
        val pageColors = CouiPageDefaults.themeColors()
        if (state.showR18InRecommend && state.r18Filter == ContentFilterPolicy.FILTER) {
            Text(
                text = stringResource(R.string.content_filter_show_r18_recommend_filter_hint),
                kind = CouiTextKind.ItemSummary,
                color = pageColors.summary,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
        }
        if (boundToastVisible) {
            Text(
                text = stringResource(R.string.web_r18_bind_success),
                kind = CouiTextKind.ItemSummary,
                color = pageColors.accent,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
        }
        if (state.blockedTags.isNotEmpty()) {
            val tagBackdrop = LocalSettingsBackdrop.current ?: rememberCouiBackdrop()
            Group(title = stringResource(R.string.content_filter_blocked_tags)) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.blockedTags.forEach { tag ->
                        val marked = tag in pending.tags
                        TagButton(
                            text = tag,
                            onClick = { pending.toggle(tag) },
                            colored = if (marked) CouiDialogDefaults.colors(CouiTheme.isDark).destructive else null,
                            textColor = if (marked) Color.White else null,
                            selected = marked,
                            backdrop = tagBackdrop,
                        )
                    }
                }
            }
            Text(
                text = stringResource(R.string.content_filter_blocked_tags_summary),
                kind = CouiTextKind.ItemSummary,
                color = pageColors.summary,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
        }
    }

    WebR18BindOverlay(
        webSheetVisible = webSheetVisible,
        manualDialogVisible = manualDialogVisible,
        onDismissManualDialog = { manualDialogVisible = false },
        onOpenManualDialog = { manualDialogVisible = true },
        activeUserId = session?.userId,
        api = api,
        settings = settings,
        fanboxApi = fanboxApi,
        autoEnableR18Recommend = pendingWebBindAction == PendingWebBindAction.ENABLE_R18_RECOMMEND,
        onBoundSuccess = {
            if (pendingWebBindAction == PendingWebBindAction.SELECT_WEB_SOURCE) {
                settings.setHomeRecommendSource(HomeRecommendSource.WEB)
            }
            boundToastVisible = true
        },
    )

    Dialog(
        visible = manageDialogVisible,
        onDismissRequest = { manageDialogVisible = false },
        title = stringResource(R.string.content_filter_web_r18_session_title),
        message = stringResource(R.string.web_r18_manage_message),
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.web_r18_relogin_web),
            onClick = touchAction {
                manageDialogVisible = false
                pendingWebBindAction = PendingWebBindAction.MANAGE_ONLY
                webSheetVisible.value = true
            },
            style = CouiDialogActionStyle.Primary,
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { manageDialogVisible = false },
            style = CouiDialogActionStyle.Secondary,
        ),
        material = dialogMaterial,
        backdrop = windowBackdrop,
    ) {
        val dlgColors = CouiPageDefaults.themeColors()
        Item(
            modifier = Modifier.softClickable {
                manageDialogVisible = false
                manualDialogVisible = true
            },
            title = {
                Text(
                    text = stringResource(R.string.web_r18_manual_dialog_title),
                    kind = CouiTextKind.ItemTitle,
                    color = dlgColors.accent,
                )
            },
        )
        Divider()
        Item(
            modifier = Modifier.softClickable {
                manageDialogVisible = false
                boundToastVisible = false
                val uid = session?.userId ?: return@softClickable
                settings.clearSupplementalWebCookie(uid)
                api.clearWebR18SessionExpired()
            },
            title = {
                Text(
                    text = stringResource(R.string.web_r18_unbind),
                    kind = CouiTextKind.ItemTitle,
                    color = CouiDialogDefaults.colors(dark).destructive,
                )
            },
        )
    }
}

@Composable
internal fun SettingsSubpageScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val backdrop = rememberCouiBackdrop()
    val staticBackdrop = rememberCouiBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val scroll = rememberScrollState()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(staticBackdrop)
                .background(colors.background),
        )
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .couiVerticalScroll(scroll, overscrollEffect = overscroll)
                    .padding(top = statusTop + 56.dp + 8.dp, bottom = navBottom + 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier
                        .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                        .fillMaxWidth(),
                ) {
                    CompositionLocalProvider(LocalSettingsBackdrop provides staticBackdrop) {
                        content()
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
        SecondaryTopBar(
            title = title,
            backdrop = backdrop,
            onBack = onBack,
        )
    }
}

private val LocalSettingsBackdrop = staticCompositionLocalOf<CouiBackdrop?> { null }

@Composable
private fun <T : Any> MenuOptionSettingItem(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    summary: String? = null,
    enabled: Boolean = true,
) {
    val anchor = rememberCouiMenuAnchor()
    var expanded by remember { mutableStateOf(false) }
    val colors = CouiPageDefaults.themeColors()
    val rowSource = remember { MutableInteractionSource() }
    val selectedLabel = options.firstOrNull { it.first == selected }?.second.orEmpty()
    val titleColor = if (enabled) colors.title else colors.disabled
    val valueColor = if (enabled) colors.summary else colors.disabled

    Box {
        Item(
            modifier = Modifier
                .couiMenuAnchor(anchor)
                .then(
                    if (enabled) {
                        Modifier
                            .couiButtonFeedback(
                                dark = CouiTheme.isDark,
                                interactionSource = rowSource,
                                list = true,
                                hoverLocked = expanded,
                            )
                            .clickable(
                                interactionSource = rowSource,
                                indication = null,
                                onClick = touchAction { anchor.open { expanded = true } },
                            )
                    } else {
                        Modifier
                    },
                ),
            enabled = enabled,
            summary = if (!summary.isNullOrBlank()) {
                {
                    Text(
                        text = summary,
                        kind = CouiTextKind.ItemSummary,
                        color = valueColor,
                    )
                }
            } else {
                null
            },
            trailing = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = selectedLabel,
                        kind = CouiTextKind.ItemSummary,
                        color = valueColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 152.dp),
                    )
                    Icon(
                        imageVector = CouiIcons.Outlined.Popup,
                        contentDescription = null,
                        tint = valueColor,
                    )
                }
            },
        ) {
            Text(
                text = title,
                kind = CouiTextKind.ItemTitle,
                color = titleColor,
            )
        }
        Menu(
            anchor = anchor,
            expanded = expanded && enabled,
            showSelectionCheckmark = true,
            onDismissRequest = { expanded = false },
            items = options.map { (value, label) ->
                CouiMenuItem(
                    value = value,
                    text = label,
                    selected = value == selected,
                )
            },
            onItemClick = touchSelection { item ->
                expanded = false
                onSelect(item.value)
            },
        )
    }
}

@Composable
internal fun <T> OptionRadioGroup(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    summary: String? = null,
) {
    val colors = CouiPageDefaults.themeColors()
    Group(title = title) {
        Column(Modifier.selectableGroup()) {
            options.forEachIndexed { index, (value, label) ->
                if (index > 0) Divider()
                RadioSettingItem(
                    title = label,
                    selected = selected == value,
                    onSelect = { onSelect(value) },
                )
            }
        }
    }
    if (!summary.isNullOrBlank()) {
        Text(
            text = summary,
            kind = CouiTextKind.ItemSummary,
            color = colors.summary,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
        )
    }
}
