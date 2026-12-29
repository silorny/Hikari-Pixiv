/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.fanbox

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.TopAppBarSurface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.FanboxCurrency
import moe.huiguang.pixiv.data.model.FanboxExchangeRates
import moe.huiguang.pixiv.data.model.FanboxSelfUser
import moe.huiguang.pixiv.data.net.FanboxApi
import moe.huiguang.pixiv.data.net.FanboxExchangeRateClient
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.components.ArcLoadingSpinner
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.movingHeader
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.ui.author.AuthorAvatar

private const val FANBOX_POP_REGISTER_URL = "https://www.fanbox.cc/pop?mode=register"

/**
 * Dedicated FANBOX settings screen covering session management, feed preferences,
 * optional daily JPY foreign-exchange conversion, and local cache/history maintenance.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FanboxSettingsScreen(
    api: FanboxApi,
    settings: SettingsStore,
    onRefreshExchangeRates: suspend (force: Boolean) -> FanboxExchangeRates?,
    onBack: () -> Unit,
    onOpenHistory: () -> Unit = {},
    pixivApi: PixivApi? = null,
) {
    val state by settings.state.collectAsState()
    val hasSession = state.hasFanboxSession
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val backdrop = rememberCouiBackdrop()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val dialogMaterial = fanboxDialogMaterial(dark, windowBackdrop)
    val dialogPlacement = fanboxDialogPlacement()
    val destructiveColor = CouiDialogDefaults.colors(dark).destructive
    val overscroll = rememberCouiOverscrollEffect()
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var webSheetVisible by remember { mutableStateOf(false) }
    var manualDialogVisible by remember { mutableStateOf(false) }
    var unbindDialogVisible by remember { mutableStateOf(false) }
    var fxRefreshing by remember { mutableStateOf(false) }
    var selfUser by remember { mutableStateOf<FanboxSelfUser?>(null) }

    LaunchedEffect(hasSession) {
        selfUser = if (hasSession) {
            runCatching { api.currentUser() }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
        } else {
            null
        }
    }

    val cachedRates = remember(state.fanboxFxRatesJson, state.fanboxFxDate, state.fanboxFxFetchedAtMs, state.fanboxFxSource) {
        FanboxExchangeRateClient.decodeRatesJson(
            rawJson = state.fanboxFxRatesJson,
            dateLabel = state.fanboxFxDate,
            fetchedAtMs = state.fanboxFxFetchedAtMs,
            source = state.fanboxFxSource,
        )
    }

    fun triggerFxRefresh(force: Boolean = true) {
        if (fxRefreshing) return
        fxRefreshing = true
        scope.launch {
            try {
                val updated = onRefreshExchangeRates(force)
                if (updated != null) {
                    Toast.makeText(
                        context,
                        resources.getString(R.string.fanbox_fx_refresh_success),
                        Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        resources.getString(R.string.fanbox_fx_refresh_failed),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            } catch (c: CancellationException) {
                throw c
            } catch (_: Throwable) {
                Toast.makeText(
                    context,
                    resources.getString(R.string.fanbox_fx_refresh_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            } finally {
                fxRefreshing = false
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background)
                .overscroll(overscroll),
            contentPadding = PaddingValues(
                top = statusTop + 56.dp + 10.dp,
                bottom = navBottom + 36.dp,
            ),
        ) {
            // Top Account Card: Avatar + Username + Contrast Green Bound Pill
            item(key = "account_card") {
                CenteredReadableBox {
                    val activeAccount = state.activeAccount
                    val displayName = when {
                        !hasSession -> stringResource(R.string.fanbox_settings_unbound_account)
                        !selfUser?.name.isNullOrBlank() -> selfUser?.name.orEmpty()
                        activeAccount != null && activeAccount.name.isNotBlank() -> activeAccount.name
                        state.sessionUserName.isNotBlank() -> state.sessionUserName
                        else -> stringResource(R.string.fanbox_title)
                    }
                    val displayAvatar = when {
                        !hasSession -> ""
                        !selfUser?.avatarUrl.isNullOrBlank() -> selfUser?.avatarUrl.orEmpty()
                        else -> activeAccount?.avatarUrl.orEmpty()
                    }
                    val subLabel = when {
                        !hasSession -> stringResource(R.string.fanbox_status_guest)
                        !selfUser?.creatorId.isNullOrBlank() -> "@${selfUser?.creatorId}"
                        !selfUser?.userId.isNullOrBlank() -> "UID ${selfUser?.userId}"
                        activeAccount != null && activeAccount.userId.isNotBlank() -> "UID ${activeAccount.userId}"
                        else -> null
                    }
                    val greenBg = if (dark) Color(0x2E22C55E) else Color(0x1F16A34A)
                    val greenFg = if (dark) Color(0xFF4ADE80) else Color(0xFF15803D)
                    val pillBg = if (hasSession) greenBg else if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.055f)
                    val pillFg = if (hasSession) greenFg else colors.summary
                    val borderColor = if (dark) Color(0x18FFFFFF) else Color(0x10000000)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .clip(FanboxCardShape)
                            .background(colors.card, FanboxCardShape)
                            .border(0.5.dp, borderColor, FanboxCardShape)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AuthorAvatar(
                            avatarUrl = displayAvatar,
                            size = 50.dp,
                            ringWidth = if (hasSession) 2.dp else 0.dp,
                            ringColor = greenFg.copy(alpha = 0.45f),
                            placeholderColor = colors.divider,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            BasicText(
                                text = displayName,
                                style = TextStyle(
                                    color = colors.title,
                                    fontSize = 17.sp,
                                    lineHeight = 22.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!subLabel.isNullOrBlank()) {
                                Text(
                                    text = subLabel,
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .clip(CouiCapsuleShape)
                                .background(pillBg, CouiCapsuleShape)
                                .padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            BasicText(
                                text = stringResource(
                                    if (hasSession) R.string.fanbox_status_bound else R.string.fanbox_status_unbound,
                                ),
                                style = TextStyle(
                                    color = pillFg,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                                maxLines = 1,
                            )
                            if (hasSession) {
                                Icon(
                                    imageVector = LucideThin.Check,
                                    contentDescription = null,
                                    tint = pillFg,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Account Actions Group: Rebind (blue), Manual Cookie, PoP verification
            item(key = "session_actions") {
                CenteredReadableBox {
                    Group {
                        Item(
                            onClick = touchAction { webSheetVisible = true },
                            trailing = { NextChevron() },
                        ) {
                            Text(
                                text = stringResource(
                                    if (hasSession) R.string.fanbox_settings_rebind_account else R.string.fanbox_bind_session,
                                ),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.accent,
                            )
                        }
                        Divider()
                        Item(
                            onClick = touchAction { manualDialogVisible = true },
                            trailing = { NextChevron() },
                        ) {
                            Text(
                                text = stringResource(R.string.fanbox_settings_manual_cookie),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        Item(
                            onClick = touchAction {
                                openSafeBrowserUrl(context, FANBOX_POP_REGISTER_URL, requireHttps = true)
                            },
                            trailing = { NextChevron() },
                        ) {
                            Text(
                                text = stringResource(R.string.fanbox_settings_pop_verify),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        Item(
                            onClick = touchAction(action = onOpenHistory),
                            summary = {
                                Text(
                                    text = stringResource(
                                        R.string.fanbox_history_summary,
                                        state.fanboxHistory.size,
                                    ),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                            trailing = { NextChevron() },
                        ) {
                            Text(
                                text = stringResource(R.string.profile_history),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                    }
                }
            }

            // Feed & Display preferences
            item(key = "feed_prefs") {
                CenteredReadableBox {
                    Group(title = stringResource(R.string.fanbox_settings_feed_group)) {
                        Item(
                            onClick = { settings.setFanboxMergePixivFollowing(!state.fanboxMergePixivFollowing) },
                            summary = {
                                Text(
                                    text = stringResource(R.string.fanbox_settings_merge_pixiv_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                            trailing = {
                                Switch(
                                    checked = state.fanboxMergePixivFollowing,
                                    onCheckedChange = settings::setFanboxMergePixivFollowing,
                                    dark = dark,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.fanbox_settings_merge_pixiv_title),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        Item(
                            onClick = { settings.setFanboxShowRecommended(!state.fanboxShowRecommended) },
                            summary = {
                                Text(
                                    text = stringResource(R.string.fanbox_settings_show_recommended_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                            trailing = {
                                Switch(
                                    checked = state.fanboxShowRecommended,
                                    onCheckedChange = settings::setFanboxShowRecommended,
                                    dark = dark,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.fanbox_settings_show_recommended_title),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        Item(
                            onClick = { settings.setFanboxHideR18(!state.fanboxHideR18) },
                            summary = {
                                Text(
                                    text = stringResource(R.string.fanbox_settings_hide_r18_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                            trailing = {
                                Switch(
                                    checked = state.fanboxHideR18,
                                    onCheckedChange = settings::setFanboxHideR18,
                                    dark = dark,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.fanbox_settings_hide_r18_title),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        Item(
                            onClick = { settings.setFanboxShowPostComments(!state.fanboxShowPostComments) },
                            summary = {
                                Text(
                                    text = stringResource(R.string.fanbox_settings_show_comments_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                            trailing = {
                                Switch(
                                    checked = state.fanboxShowPostComments,
                                    onCheckedChange = settings::setFanboxShowPostComments,
                                    dark = dark,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.fanbox_settings_show_comments_title),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                    }
                }
            }

            // Currency Conversion (Daily FX rate)
            item(key = "fx_group") {
                CenteredReadableBox {
                    Group(title = stringResource(R.string.fanbox_settings_fx_group)) {
                        Item(
                            onClick = {
                                val next = !state.fanboxCurrencyConvertEnabled
                                settings.setFanboxCurrencyConvertEnabled(next)
                                if (next && cachedRates == null) triggerFxRefresh(force = true)
                            },
                            summary = {
                                Text(
                                    text = stringResource(R.string.fanbox_settings_fx_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                            trailing = {
                                Switch(
                                    checked = state.fanboxCurrencyConvertEnabled,
                                    onCheckedChange = { next ->
                                        settings.setFanboxCurrencyConvertEnabled(next)
                                        if (next && cachedRates == null) triggerFxRefresh(force = true)
                                    },
                                    dark = dark,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.fanbox_settings_fx_title),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        if (state.fanboxCurrencyConvertEnabled) {
                            Divider()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.fanbox_settings_fx_currency_label),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    FanboxCurrency.entries.forEach { currency ->
                                        val selected = state.fanboxTargetCurrency == currency
                                        Box(
                                            modifier = Modifier
                                                .clip(CouiCapsuleShape)
                                                .background(
                                                    if (selected) fanboxGoldContainerColor(dark) else colors.divider,
                                                    CouiCapsuleShape,
                                                )
                                                .softClickable(dark = dark, shape = CouiCapsuleShape) {
                                                    settings.setFanboxTargetCurrency(currency)
                                                }
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                        ) {
                                            BasicText(
                                                text = "${currency.code} (${currency.symbol})",
                                                style = TextStyle(
                                                    color = if (selected) fanboxGoldTextColor(dark) else colors.title,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                                ),
                                            )
                                        }
                                    }
                                }
                                val preview = FanboxExchangeRateClient.formatConvertedAmount(
                                    jpy = 500,
                                    currency = state.fanboxTargetCurrency,
                                    rates = cachedRates,
                                )
                                val statusText = if (cachedRates != null && preview != null) {
                                    val src = when (cachedRates.source) {
                                        "open.er-api.com" -> "Rates By Exchange Rate API"
                                        "api.frankfurter.dev" -> "Frankfurter (ECB)"
                                        else -> cachedRates.source.ifBlank { "FX" }
                                    }
                                    stringResource(
                                        R.string.fanbox_fx_status_fmt,
                                        preview,
                                        cachedRates.dateLabel.ifBlank { "-" },
                                        src,
                                    )
                                } else {
                                    stringResource(R.string.fanbox_fx_no_rate_yet)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = statusText,
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (fxRefreshing) {
                                        ArcLoadingSpinner(
                                            color = fanboxGoldTextColor(dark),
                                            size = 18.dp,
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .clip(CouiCapsuleShape)
                                                .background(colors.divider, CouiCapsuleShape)
                                                .softClickable(dark = dark, shape = CouiCapsuleShape) {
                                                    triggerFxRefresh(force = true)
                                                }
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                        ) {
                                            BasicText(
                                                text = stringResource(R.string.fanbox_fx_refresh_now),
                                                style = TextStyle(
                                                    color = colors.accent,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium,
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Data & Maintenance
            item(key = "data_group") {
                CenteredReadableBox {
                    Group(title = stringResource(R.string.fanbox_settings_data_group)) {
                        Item(
                            onClick = touchAction {
                                api.clearCaches()
                                Toast.makeText(
                                    context,
                                    resources.getString(R.string.fanbox_settings_cache_cleared),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                            summary = {
                                Text(
                                    text = stringResource(R.string.fanbox_settings_clear_cache_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.fanbox_settings_clear_cache_title),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        Item(
                            onClick = touchAction {
                                settings.clearFanboxSearchHistory()
                                Toast.makeText(
                                    context,
                                    resources.getString(R.string.fanbox_settings_history_cleared),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                            summary = {
                                Text(
                                    text = stringResource(
                                        R.string.fanbox_settings_clear_history_summary,
                                        state.fanboxSearchHistory.size,
                                    ),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.fanbox_settings_clear_history_title),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                    }
                }
            }

            // Bottom destructive account unbind option
            if (hasSession) {
                item(key = "unbind_account") {
                    CenteredReadableBox {
                        Group {
                            Item(
                                onClick = touchAction { unbindDialogVisible = true },
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = stringResource(R.string.fanbox_unbind_account),
                                        kind = CouiTextKind.ItemTitle,
                                        color = destructiveColor,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        TopAppBarSurface(
            modifier = Modifier
                .movingHeader()
                .fillMaxWidth(),
            backdrop = backdrop,
            backgroundAlpha = 0.94f,
            gradientColor = colors.background,
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleTopBarButton(
                    icon = CouiIcons.Filled.Back,
                    contentDescription = stringResource(R.string.action_back),
                    onClick = onBack,
                    backdrop = backdrop,
                    dark = dark,
                    blurRadius = 20f,
                )
                Spacer(Modifier.width(12.dp))
                BasicText(
                    text = stringResource(R.string.fanbox_settings_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    style = rememberCouiTextStyle(CouiTextKind.TopBar).copy(color = colors.title),
                )
            }
        }
    }

    FanboxSessionBindOverlay(
        webSheetVisible = webSheetVisible,
        onDismissWebSheet = { webSheetVisible = false },
        manualDialogVisible = manualDialogVisible,
        onDismissManualDialog = { manualDialogVisible = false },
        onOpenManualDialog = { manualDialogVisible = true },
        api = api,
        settings = settings,
        pixivApi = pixivApi,
        onBoundSuccess = { api.clearCaches() },
    )

    Dialog(
        visible = unbindDialogVisible,
        onDismissRequest = { unbindDialogVisible = false },
        title = stringResource(R.string.fanbox_unbind_account),
        message = stringResource(R.string.fanbox_unbind_confirm_message),
        placement = dialogPlacement,
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_confirm),
            style = CouiDialogActionStyle.Primary,
            colors = CouiDialogDefaults.primaryActionColors(destructiveColor),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                unbindDialogVisible = false
                settings.clearFanboxCookie()
                api.clearCaches()
                Toast.makeText(
                    context,
                    resources.getString(R.string.fanbox_session_unbound_toast),
                    Toast.LENGTH_SHORT,
                ).show()
            },
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { unbindDialogVisible = false },
        ),
    )
}
