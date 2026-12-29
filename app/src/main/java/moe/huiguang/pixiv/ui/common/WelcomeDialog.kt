/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.common

import android.graphics.Paint
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.effect.CouiContour
import com.itos.coui.effect.CouiContourStyle
import com.itos.coui.effect.LocalCouiContourGlowEnabled
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import moe.huiguang.pixiv.R

/**
 * First-launch welcome & privacy consent sheet styled with COUI-Kit shapes,
 * 凝光 contour glow, and official COUI [Button] actions.
 */
@Composable
fun WelcomeConsentDialog(
    onAgree: () -> Unit,
    onDisagree: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.apply {
                setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
                setBackgroundDrawable(android.graphics.Color.TRANSPARENT.toDrawable())
                addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                setDimAmount(if (dark) 0.6f else 0.25f)
                WindowCompat.getInsetsController(this, decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = statusTop + 20.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            WelcomeConsentSheetCard(
                onAgree = onAgree,
                onDisagree = onDisagree,
            )
        }
    }
}

/**
 * Reusable COUI privacy & service consent sheet shared by [WelcomeConsentDialog]
 * and the two-stage [moe.huiguang.pixiv.ui.onboarding.FirstLaunchOnboardingScreen].
 */
@Composable
internal fun WelcomeConsentSheetCard(
    onAgree: () -> Unit,
    onDisagree: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val dark = CouiTheme.isDark
    val dialogColors = CouiDialogDefaults.themeColors(dark)
    val accent = CouiTheme.colorScheme.controlAccent
    val contourEnabled = LocalCouiContourGlowEnabled.current
    val density = LocalDensity.current.density
    val haptics = LocalHapticFeedback.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val sheetCornerRadius = 38.dp
    val sheetShape = RoundedCornerShape(topStart = sheetCornerRadius, topEnd = sheetCornerRadius)
    val cardBg = if (dark) Color(0xFF282828) else Color(0xFFF4F5F7)
    val cardShape = remember { CouiShape(20.dp, 3f) }
    val sheetContour = remember(contourEnabled) {
        if (contourEnabled && Build.VERSION.SDK_INT >= 33) CouiContour(style = CouiContourStyle.Dialog) else null
    }
    val edgePaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }

    BoxWithConstraints(
        modifier = modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .fillMaxHeight()
            .clip(sheetShape)
            .drawBehind {
                drawRect(dialogColors.surface)
                if (Build.VERSION.SDK_INT >= 33 && sheetContour != null) {
                    val radiusPx = sheetCornerRadius.toPx()
                    drawIntoCanvas { canvas ->
                        edgePaint.shader = sheetContour.shader(
                            size = size,
                            density = density,
                            radiusPx = radiusPx,
                            cornerWeight = 3f,
                            surfaceColor = Color.Transparent,
                            innerGlowAlpha = if (dark) 0.03f else 0.4f,
                            lineAlpha = if (dark) 0.3f else 0.6f,
                            effectAlpha = 1f,
                            lineWidthPx = (if (dark) 2f else 4f) * density,
                        )
                        canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, edgePaint)
                    }
                }
            },
    ) {
        val compactHeight = maxHeight < 540.dp

        Column(modifier = Modifier.fillMaxSize()) {
            if (compactHeight) {
                val scrollState = rememberScrollState()
                val overscroll = rememberCouiOverscrollEffect()
                val showBottomFade by remember { derivedStateOf { scrollState.canScrollForward } }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .couiVerticalScroll(scrollState, overscrollEffect = overscroll)
                            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        WelcomeHeroHeader(
                            iconSize = 56.dp,
                            titleColor = dialogColors.title,
                            subtitleColor = dialogColors.message,
                            compact = true,
                        )
                        Spacer(Modifier.height(16.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(cardShape)
                                .background(cardBg)
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                        ) {
                            WelcomePrivacySections(
                                titleColor = dialogColors.title,
                                bodyColor = dialogColors.message,
                            )
                        }
                    }

                    if (showBottomFade) {
                        WelcomeScrollFade(
                            color = dialogColors.surface,
                            top = false,
                            height = 24.dp,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            } else {
                val scrollState = rememberScrollState()
                val overscroll = rememberCouiOverscrollEffect()
                val showTopFade by remember { derivedStateOf { scrollState.canScrollBackward } }
                val showBottomFade by remember { derivedStateOf { scrollState.canScrollForward } }

                WelcomeHeroHeader(
                    iconSize = 72.dp,
                    titleColor = dialogColors.title,
                    subtitleColor = dialogColors.message,
                    compact = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 28.dp, end = 28.dp, top = 32.dp, bottom = 20.dp),
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .clip(cardShape)
                        .background(cardBg),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .couiVerticalScroll(scrollState, overscrollEffect = overscroll)
                            .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 24.dp),
                    ) {
                        WelcomePrivacySections(
                            titleColor = dialogColors.title,
                            bodyColor = dialogColors.message,
                        )
                    }

                    if (showTopFade) {
                        WelcomeScrollFade(
                            color = cardBg,
                            top = true,
                            height = 20.dp,
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                    }
                    if (showBottomFade) {
                        WelcomeScrollFade(
                            color = cardBg,
                            top = false,
                            height = 32.dp,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, bottom = navBottom + 20.dp, top = 16.dp),
            ) {
                Button(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAgree()
                    },
                    dark = dark,
                    style = CouiButtonStyle.Primary,
                    colors = CouiButtonDefaults.primaryColors(accent),
                ) {
                    Text(
                        text = stringResource(R.string.welcome_agree),
                        kind = CouiTextKind.Button,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDisagree()
                    },
                    dark = dark,
                    style = CouiButtonStyle.Secondary,
                ) {
                    Text(
                        text = stringResource(R.string.welcome_disagree),
                        kind = CouiTextKind.Button,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (onBack != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 16.dp, top = 16.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(cardBg)
                    .clickable(
                        role = Role.Button,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onBack()
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = CouiIcons.Filled.Back,
                    contentDescription = stringResource(R.string.action_back),
                    tint = dialogColors.title,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun WelcomeHeroHeader(
    iconSize: Dp,
    titleColor: Color,
    subtitleColor: Color,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val iconShape = remember(compact) { CouiShape(if (compact) 16.dp else 20.dp, 3f) }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(iconSize)
                .clip(iconShape)
                .background(colorResource(R.color.ic_launcher_background)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground_art),
                contentDescription = stringResource(R.string.app_name),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Spacer(Modifier.height(if (compact) 12.dp else 16.dp))

        BasicText(
            text = stringResource(R.string.welcome_heading),
            style = TextStyle(
                color = subtitleColor,
                fontSize = if (compact) 14.sp else 15.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            ),
        )
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = stringResource(R.string.app_name),
            style = TextStyle(
                color = titleColor,
                fontSize = if (compact) 24.sp else 28.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            ),
        )
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = stringResource(R.string.welcome_subtitle),
            style = TextStyle(
                color = subtitleColor,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
            ),
        )
    }
}

@Composable
private fun WelcomePrivacySections(
    titleColor: Color,
    bodyColor: Color,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        WelcomePrivacySectionItem(
            title = stringResource(R.string.welcome_privacy_sec_network_title),
            body = stringResource(R.string.welcome_privacy_sec_network_body),
            titleColor = titleColor,
            bodyColor = bodyColor,
        )
        WelcomePrivacySectionItem(
            title = stringResource(R.string.welcome_privacy_sec_storage_title),
            body = stringResource(R.string.welcome_privacy_sec_storage_body),
            titleColor = titleColor,
            bodyColor = bodyColor,
        )
        WelcomePrivacySectionItem(
            title = stringResource(R.string.welcome_privacy_sec_privacy_title),
            body = stringResource(R.string.welcome_privacy_sec_privacy_body),
            titleColor = titleColor,
            bodyColor = bodyColor,
        )
        WelcomePrivacySectionItem(
            title = stringResource(R.string.welcome_privacy_sec_translation_title),
            body = stringResource(R.string.welcome_privacy_sec_translation_body),
            titleColor = titleColor,
            bodyColor = bodyColor,
        )
    }
}

@Composable
private fun WelcomePrivacySectionItem(
    title: String,
    body: String,
    titleColor: Color,
    bodyColor: Color,
) {
    Column(Modifier.fillMaxWidth()) {
        BasicText(
            text = title,
            style = TextStyle(
                color = titleColor,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 19.sp,
                textAlign = TextAlign.Start,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = body,
            style = TextStyle(
                color = bodyColor,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Start,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun WelcomeScrollFade(
    color: Color,
    top: Boolean,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(
                Brush.verticalGradient(
                    colors = if (top) listOf(color, Color.Transparent) else listOf(Color.Transparent, color),
                ),
            ),
    )
}
