/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.fanbox

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.CancellationException
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.FanboxPlan
import moe.huiguang.pixiv.data.net.FanboxApi
import moe.huiguang.pixiv.data.net.FanboxExchangeRateClient
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.components.ArcLoadingSpinner
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.RetryErrorState
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.formatUiError
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.ui.common.ExpandableText
import moe.huiguang.pixiv.ui.common.SecondaryTopBar
import moe.huiguang.pixiv.ui.common.copyPlainText
import moe.huiguang.pixiv.ui.common.rememberTopBarMenuBounds

private val PlanCardShape = CouiShape(20.dp, 3f)

/**
 * FANBOX support plan detail page showing the plan header image, price summary,
 * full plan description, and a fixed bottom CTA that opens the official payment page.
 */
@Composable
fun FanboxPlanScreen(
    creatorId: String,
    planId: String,
    api: FanboxApi,
    settings: SettingsStore,
    onBack: () -> Unit,
    onOpenImagePreview: (urls: List<String>, index: Int) -> Unit,
    translation: TranslationService? = null,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val backdrop = rememberCouiBackdrop()
    val cardBackdrop = rememberCouiBackdrop()
    val errorBackdrop = rememberCouiBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val scroll = rememberScrollState()

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val settingsState by settings.state.collectAsState()
    val translationConfig = settingsState.translationConfig
    val fxEnabled = settingsState.fanboxCurrencyConvertEnabled
    val fxCurrency = settingsState.fanboxTargetCurrency
    val cachedRates = remember(
        settingsState.fanboxFxRatesJson,
        settingsState.fanboxFxDate,
        settingsState.fanboxFxFetchedAtMs,
        settingsState.fanboxFxSource,
    ) {
        FanboxExchangeRateClient.decodeRatesJson(
            rawJson = settingsState.fanboxFxRatesJson,
            dateLabel = settingsState.fanboxFxDate,
            fetchedAtMs = settingsState.fanboxFxFetchedAtMs,
            source = settingsState.fanboxFxSource,
        )
    }

    var plan by remember(creatorId, planId) { mutableStateOf<FanboxPlan?>(null) }
    var loading by remember(creatorId, planId) { mutableStateOf(true) }
    var error by remember(creatorId, planId) { mutableStateOf<String?>(null) }
    var reloadKey by remember(creatorId, planId) { mutableIntStateOf(0) }
    var menuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(creatorId, planId, reloadKey) {
        loading = true
        error = null
        try {
            val loaded = api.plan(creatorId, planId)
            if (loaded != null) {
                plan = loaded
            } else {
                error = resources.getString(R.string.fanbox_error_load_failed)
            }
        } catch (c: CancellationException) {
            throw c
        } catch (err: Throwable) {
            if (plan == null) {
                error = formatUiError(err, resources, R.string.fanbox_error_load_failed)
            }
        } finally {
            loading = false
        }
    }

    val effectiveCreatorId = plan?.creatorId?.takeIf { it.isNotBlank() } ?: creatorId
    val planWebUrl = remember(effectiveCreatorId, planId) {
        FanboxApi.planWebUrl(effectiveCreatorId, planId)
    }
    val cardSurface = colors.card.compositeOver(colors.background)
    val borderColor = if (dark) Color(0x1FFFFFFF) else Color(0x12000000)

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(errorBackdrop)
                .background(colors.background),
        )
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            val currentPlan = plan
            when {
                currentPlan == null && loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ArcLoadingSpinner(
                            color = fanboxGoldTextColor(dark),
                            size = 28.dp,
                            strokeWidth = 2.4.dp,
                        )
                    }
                }
                currentPlan == null -> {
                    RetryErrorState(
                        error = error,
                        onRetry = { reloadKey++ },
                        backdrop = errorBackdrop,
                        fallbackMessage = stringResource(R.string.fanbox_error_load_failed),
                    )
                }
                else -> {
                    val converted = remember(fxEnabled, currentPlan.fee, fxCurrency, cachedRates) {
                        if (fxEnabled) {
                            FanboxExchangeRateClient.formatConvertedAmount(currentPlan.fee, fxCurrency, cachedRates)
                        } else {
                            null
                        }
                    }
                    val feeLabel = if (converted != null) {
                        stringResource(R.string.fanbox_fx_plan_monthly_fmt, converted)
                    } else {
                        stringResource(R.string.fanbox_plan_fee_fmt, currentPlan.fee)
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .overscroll(overscroll)
                            .couiVerticalScroll(scroll, overscrollEffect = overscroll)
                            .padding(
                                top = statusTop + 56.dp + 12.dp,
                                bottom = navBottom + 104.dp,
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CenteredReadableBox {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                // 套餐头图
                                if (currentPlan.coverUrl.isNotBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .clip(PlanCardShape)
                                            .background(cardSurface)
                                            .softClickable(role = Role.Image) {
                                                onOpenImagePreview(listOf(currentPlan.coverUrl), 0)
                                            },
                                    ) {
                                        RetryableImage(
                                            url = currentPlan.coverUrl,
                                            contentDescription = currentPlan.title,
                                            contentScale = ContentScale.Crop,
                                            darkPlaceholder = dark,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(120.dp)
                                            .clip(PlanCardShape)
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(
                                                        fanboxGoldContainerColor(dark).compositeOver(cardSurface),
                                                        cardSurface,
                                                    ),
                                                ),
                                            )
                                            .border(0.5.dp, borderColor, PlanCardShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        FanboxBadgePill(
                                            text = feeLabel,
                                            backgroundColor = FanboxGoldChipColor,
                                            contentColor = Color.White,
                                        )
                                    }
                                }

                                // 套餐标题与费用摘要卡
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(PlanCardShape)
                                        .background(cardSurface, PlanCardShape)
                                        .border(0.5.dp, borderColor, PlanCardShape)
                                        .padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    BasicText(
                                        text = currentPlan.title.ifBlank {
                                            stringResource(R.string.fanbox_plan_detail_title)
                                        },
                                        style = TextStyle(
                                            color = colors.title,
                                            fontSize = 20.sp,
                                            lineHeight = 28.sp,
                                            fontWeight = FontWeight.Bold,
                                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                                        ),
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        BasicText(
                                            text = "@$effectiveCreatorId",
                                            style = TextStyle(
                                                color = colors.summary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                            ),
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            if (converted != null) {
                                                BasicText(
                                                    text = stringResource(
                                                        R.string.fanbox_plan_original_jpy_fmt,
                                                        currentPlan.fee,
                                                    ),
                                                    style = TextStyle(
                                                        color = colors.summary,
                                                        fontSize = 12.sp,
                                                    ),
                                                )
                                            }
                                            FanboxBadgePill(
                                                text = feeLabel,
                                                backgroundColor = fanboxGoldContainerColor(dark),
                                                contentColor = fanboxGoldTextColor(dark),
                                                shape = FanboxCompactTagShape,
                                            )
                                        }
                                    }
                                }

                                // 套餐内容卡
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(PlanCardShape)
                                        .border(0.5.dp, borderColor, PlanCardShape),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .matchParentSize()
                                            .couiBackdrop(cardBackdrop)
                                            .background(cardSurface, PlanCardShape),
                                    )
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.fanbox_plan_content_title),
                                            kind = CouiTextKind.GroupTitle,
                                            color = colors.summary,
                                        )
                                        if (currentPlan.description.isNotBlank()) {
                                            ExpandableText(
                                                parentScroll = scroll,
                                                text = currentPlan.description,
                                                colors = colors,
                                                collapsedLines = 100,
                                                backdrop = cardBackdrop,
                                                dark = dark,
                                                onExternalLink = { url ->
                                                    openSafeBrowserUrl(context, url, requireHttps = false)
                                                },
                                                translation = translation,
                                                translationConfig = translationConfig,
                                                translationScope = TranslationScope.CAPTION,
                                            )
                                        } else {
                                            Text(
                                                text = stringResource(R.string.fanbox_plan_no_description),
                                                kind = CouiTextKind.ItemSummary,
                                                color = colors.summary,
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

        val menuBounds = rememberTopBarMenuBounds(offsetY = 6.dp)
        SecondaryTopBar(
            title = plan?.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.fanbox_plan_detail_title),
            backdrop = backdrop,
            onBack = onBack,
            trailing = {
                Box(menuBounds.anchorModifier) {
                    CircleTopBarButton(
                        icon = CouiIcons.Outlined.More,
                        contentDescription = stringResource(R.string.action_more),
                        onClick = { menuExpanded = true },
                        backdrop = backdrop,
                        dark = dark,
                        blurRadius = 20f,
                    )
                    Menu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        modifier = menuBounds.menuModifier(minWidth = 160.dp),
                        offset = DpOffset(0.dp, 6.dp),
                        items = listOf(
                            CouiMenuItem(
                                text = stringResource(R.string.fanbox_copy_link),
                                value = "copy",
                            ),
                            CouiMenuItem(
                                text = stringResource(R.string.fanbox_post_open_browser),
                                value = "browser",
                            ),
                        ),
                        onItemClick = { item ->
                            menuExpanded = false
                            when (item.value) {
                                "copy" -> copyPlainText(
                                    context = context,
                                    label = "fanbox_plan",
                                    text = planWebUrl,
                                    toastMessage = resources.getString(R.string.fanbox_link_copied),
                                )
                                "browser" -> openSafeBrowserUrl(
                                    context = context,
                                    rawUrl = planWebUrl,
                                    requireHttps = true,
                                )
                            }
                        },
                    )
                }
            },
        )

        // 底部固定操作区：前往官网支付
        if (plan != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.45f to colors.background.copy(alpha = 0.88f),
                            1f to colors.background,
                        ),
                    )
                    .padding(horizontal = 20.dp)
                    .padding(top = 20.dp, bottom = navBottom + 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                CenteredReadableBox {
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        style = CouiButtonStyle.Primary,
                        onClick = touchAction {
                            openSafeBrowserUrl(
                                context = context,
                                rawUrl = planWebUrl,
                                requireHttps = true,
                            )
                        },
                    ) {
                        Text(
                            text = stringResource(R.string.fanbox_plan_pay_on_web),
                            kind = CouiTextKind.Button,
                        )
                    }
                    Spacer(Modifier.height(0.dp))
                }
            }
        }
    }
}
