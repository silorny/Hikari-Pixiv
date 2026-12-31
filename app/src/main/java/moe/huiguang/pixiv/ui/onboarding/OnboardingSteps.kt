/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.onboarding

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.input.CouiHapticFeedback
import com.itos.coui.input.performCouiHapticFeedback
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.shape.CouiShape
import com.itos.coui.switch.CouiSwitchDefaults
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.textfield.TextField
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.TopAppBarSurface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.media.ImageDownloader
import moe.huiguang.pixiv.data.net.DirectNetworkSupport
import moe.huiguang.pixiv.data.net.DirectProbeResult
import moe.huiguang.pixiv.data.net.isLocalNetworkPermissionRequired
import moe.huiguang.pixiv.data.net.sanitizeUserFacingError
import moe.huiguang.pixiv.permission.LocalNetworkPermission
import moe.huiguang.pixiv.permission.rememberLocalNetworkPermissionController
import moe.huiguang.pixiv.data.store.AppLanguage
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.data.store.ThemeMode
import moe.huiguang.pixiv.data.sync.WebDavConfig
import moe.huiguang.pixiv.data.sync.WebDavSyncEngine
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.RadioSettingItem
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.softPressFeedback
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.ui.common.SecureWindowEffect
import moe.huiguang.pixiv.ui.download.persistDownloadTreeUri
import moe.huiguang.pixiv.ui.settings.applyAppLanguage
import moe.huiguang.pixiv.ui.settings.labelResource
import okhttp3.OkHttpClient

internal const val WIZARD_PROGRESS_STEPS = 6

internal enum class OnboardingStep {
    Welcome,
    Language,
    Consent,
    DirectNetwork,
    Preferences,
    WebDav,
    Account,
    Ready;

    val requiresConsent: Boolean
        get() = ordinal >= DirectNetwork.ordinal

    val isSkippable: Boolean
        get() = this == DirectNetwork || this == Preferences || this == WebDav

    val isWizardStep: Boolean
        get() = this != Welcome && this != Ready

    val wizardIndex: Int
        get() = (ordinal - 1).coerceIn(0, WIZARD_PROGRESS_STEPS - 1)
}

internal data class OnboardingFlowState(
    val step: OnboardingStep = OnboardingStep.Welcome,
    val consentAccepted: Boolean = false,
)

internal fun canEnterOnboardingStep(
    target: OnboardingStep,
    consentAccepted: Boolean,
): Boolean = !target.requiresConsent || consentAccepted

internal fun transitionOnboardingStep(
    current: OnboardingFlowState,
    target: OnboardingStep,
): OnboardingFlowState = if (canEnterOnboardingStep(target, current.consentAccepted)) {
    current.copy(step = target)
} else {
    current
}

internal fun advanceOnboardingStep(current: OnboardingFlowState): OnboardingFlowState {
    val next = OnboardingStep.entries.getOrNull(current.step.ordinal + 1) ?: return current
    return transitionOnboardingStep(current, next)
}

internal fun acceptConsentAndAdvance(current: OnboardingFlowState): OnboardingFlowState =
    if (current.step == OnboardingStep.Consent) {
        OnboardingFlowState(step = OnboardingStep.DirectNetwork, consentAccepted = true)
    } else {
        current
    }

internal fun skipOnboardingStep(current: OnboardingFlowState): OnboardingFlowState =
    if (current.step.isSkippable) advanceOnboardingStep(current) else current

internal fun retreatOnboardingStep(current: OnboardingFlowState): OnboardingFlowState =
    if (current.step.ordinal == 0) {
        current
    } else {
        current.copy(step = OnboardingStep.entries[current.step.ordinal - 1])
    }

internal fun canCompleteOnboarding(state: OnboardingFlowState): Boolean =
    state.consentAccepted && (state.step == OnboardingStep.Account || state.step == OnboardingStep.Ready)

private val PasswordMaskOutput = OutputTransformation {
    for (i in 0 until length) {
        replace(i, i + 1, "\u2022")
    }
}

private fun onboardingGroupItemModifier(first: Boolean, last: Boolean): Modifier =
    if (first || last) {
        Modifier.defaultMinSize(minHeight = CouiPageDefaults.rowMinHeight + 2.dp)
    } else {
        Modifier
    }

private fun onboardingGroupItemPadding(first: Boolean, last: Boolean): PaddingValues =
    PaddingValues(
        start = CouiPageDefaults.rowPadding,
        top = CouiPageDefaults.contentPadding + if (first) 2.dp else 0.dp,
        end = CouiPageDefaults.rowPadding,
        bottom = CouiPageDefaults.contentPadding + if (last) 2.dp else 0.dp,
    )

@Composable
private fun OnboardingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    first: Boolean = false,
    last: Boolean = false,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val view = LocalView.current
    val source = remember { MutableInteractionSource() }
    Item(
        modifier = modifier
            .then(onboardingGroupItemModifier(first, last))
            .softPressFeedback(source, dark, enabled)
            .toggleable(checked, source, null, enabled, Role.Switch) { target ->
                view.performCouiHapticFeedback(CouiHapticFeedback.Switch)
                onCheckedChange(target)
            },
        enabled = enabled,
        contentPadding = onboardingGroupItemPadding(first, last),
        title = {
            Text(
                text = title,
                kind = CouiTextKind.ItemTitle,
                color = if (enabled) colors.title else colors.summary,
            )
        },
        summary = summary?.takeIf { it.isNotEmpty() }?.let { text ->
            @Composable {
                Text(
                    text = text,
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
            }
        },
        trailing = {
            Switch(
                modifier = Modifier.padding(start = 16.dp),
                checked = checked,
                onCheckedChange = null,
                dark = dark,
                colors = CouiSwitchDefaults.colors(CouiTheme.colorSchemeFor(dark).controlAccent, dark),
                enabled = enabled,
                interactionSource = source,
                onDragCheckedChange = onCheckedChange,
            )
        },
    )
}

@Composable
internal fun OnboardingWizardTopBar(
    step: OnboardingStep,
    backdrop: CouiBackdrop,
    dark: Boolean,
    onBack: () -> Unit,
    onSkip: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = CouiPageDefaults.themeColors()
    val accent = CouiTheme.colorScheme.controlAccent
    val progressDesc = stringResource(
        R.string.onboarding_progress_desc,
        step.wizardIndex + 1,
        WIZARD_PROGRESS_STEPS,
    )

    TopAppBarSurface(
        modifier = modifier.fillMaxWidth(),
        backdrop = backdrop,
        backgroundAlpha = 0.85f,
        gradientColor = Color.Transparent,
        dark = dark,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(CouiTopAppBarDefaults.windowInsets),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                CircleTopBarButton(
                    icon = CouiIcons.Filled.Back,
                    contentDescription = stringResource(R.string.action_back),
                    onClick = touchAction(action = onBack),
                    backdrop = backdrop,
                    dark = dark,
                )

                Row(
                    modifier = Modifier
                        .semantics { contentDescription = progressDesc }
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(WIZARD_PROGRESS_STEPS) { index ->
                        val active = index == step.wizardIndex
                        val completed = index < step.wizardIndex
                        val width by animateDpAsState(
                            targetValue = if (active) 24.dp else 8.dp,
                            animationSpec = spring(
                                dampingRatio = 0.72f,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                            label = "onboardingProgressWidth",
                        )
                        val color by animateColorAsState(
                            targetValue = when {
                                active -> accent
                                completed -> accent.copy(alpha = 0.45f)
                                dark -> Color.White.copy(alpha = 0.2f)
                                else -> Color.Black.copy(alpha = 0.14f)
                            },
                            animationSpec = tween(durationMillis = 240),
                            label = "onboardingProgressColor",
                        )
                        Box(
                            modifier = Modifier
                                .size(width = width, height = 6.dp)
                                .clip(CouiCapsuleShape)
                                .background(color),
                        )
                    }
                }

                Box(
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = onSkip != null,
                        enter = fadeIn(tween(200)) + scaleIn(tween(220), initialScale = 0.9f),
                        exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.9f),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CouiCapsuleShape)
                                .clickable(
                                    role = Role.Button,
                                    onClick = touchAction(action = { onSkip?.invoke() }),
                                )
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.onboarding_action_skip),
                                kind = CouiTextKind.Button,
                                color = colors.accent,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun OnboardingAppIconBadge(
    size: Dp,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
) {
    val iconShape = remember(cornerRadius) { CouiShape(cornerRadius, 3f) }
    Box(
        modifier = modifier
            .size(size)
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
}

@Composable
internal fun OnboardingSharedBottomArea(
    step: OnboardingStep,
    backdrop: CouiBackdrop,
    dark: Boolean,
    navBottom: Dp,
    compactHeight: Boolean,
    animate: Boolean,
    reducedMotion: Boolean,
    primaryLabel: String,
    heroContentDescription: String,
    onPrimaryClick: (buttonCenter: Offset) -> Unit,
    primaryEnabled: Boolean = true,
    secondaryLabel: String? = null,
    onSecondaryClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val accent = CouiTheme.colorScheme.controlAccent
    val isHeroButton = step == OnboardingStep.Welcome || step == OnboardingStep.Ready
    val heroScale = if (compactHeight) 0.78f else 1f
    val morphSpecDp = if (reducedMotion) {
        snap<Dp>()
    } else {
        spring<Dp>(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
    }

    var lastSecondaryLabel by remember { mutableStateOf(secondaryLabel.orEmpty()) }
    if (secondaryLabel != null) {
        lastSecondaryLabel = secondaryLabel
    }

    var primaryButtonCenter by remember { mutableStateOf(Offset.Unspecified) }

    // First-launch rising entrance so the button never sits still before animating.
    val entranceRise = remember { Animatable(if (reducedMotion) 0f else 1f) }
    val entranceAlpha = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            entranceRise.snapTo(0f)
            entranceAlpha.snapTo(1f)
            return@LaunchedEffect
        }
        delay(80L)
        launch {
            entranceAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
            )
        }
        launch {
            entranceRise.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
            )
        }
    }

    val arrowShiftDp = if (isHeroButton && animate && !reducedMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "sharedArrowBreath")
        val shift by infiniteTransition.animateFloat(
            initialValue = -3f,
            targetValue = 6f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = 1200,
                    easing = CubicBezierEasing(0.33f, 0f, 0.68f, 1f),
                ),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "sharedArrowShift",
        )
        shift.dp
    } else {
        0.dp
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val fullWidth = (minOf(maxWidth, AdaptiveTokens.ReadableMaxWidth) - 48.dp).coerceAtLeast(160.dp)
        val targetWidth = if (isHeroButton) 160.dp * heroScale else fullWidth
        val targetHeight = if (isHeroButton) 80.dp * heroScale else 48.dp
        val targetBottomPad = if (isHeroButton) navBottom + 44.dp else navBottom + 20.dp
        val targetSecondarySlotHeight = if (isHeroButton) 0.dp else 58.dp

        val buttonWidth by animateDpAsState(targetWidth, morphSpecDp, label = "onboardingSharedBtnWidth")
        val buttonHeight by animateDpAsState(targetHeight, morphSpecDp, label = "onboardingSharedBtnHeight")
        val bottomPadding by animateDpAsState(targetBottomPad, morphSpecDp, label = "onboardingSharedBottomPad")
        val secondarySlotHeight by animateDpAsState(
            targetValue = targetSecondarySlotHeight,
            animationSpec = morphSpecDp,
            label = "onboardingSecondarySlotHeight",
        )

        val hasSecondary = !isHeroButton && secondaryLabel != null && onSecondaryClick != null
        val secondaryAlpha by animateFloatAsState(
            targetValue = if (hasSecondary) 1f else 0f,
            animationSpec = if (reducedMotion) snap() else tween(durationMillis = if (hasSecondary) 160 else 110),
            label = "onboardingSecondaryAlpha",
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = bottomPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Button(
                modifier = Modifier
                    .offset(y = 140.dp * entranceRise.value)
                    .graphicsLayer { alpha = entranceAlpha.value }
                    .width(buttonWidth)
                    .height(buttonHeight)
                    .onGloballyPositioned { coords ->
                        primaryButtonCenter = coords.boundsInWindow().center
                    }
                    .semantics {
                        if (isHeroButton) {
                            contentDescription = heroContentDescription
                        }
                    },
                enabled = primaryEnabled,
                onClick = touchAction(HapticFeedbackType.Confirm) {
                    onPrimaryClick(primaryButtonCenter)
                },
                backdrop = backdrop,
                dark = dark,
                style = CouiButtonStyle.Primary,
                colors = CouiButtonDefaults.primaryColors(accent),
                contentPadding = if (isHeroButton) {
                    PaddingValues(0.dp)
                } else {
                    PaddingValues(horizontal = 24.dp, vertical = 0.dp)
                },
            ) {
                AnimatedContent(
                    targetState = if (isHeroButton) "" else primaryLabel,
                    contentAlignment = Alignment.Center,
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        } else {
                            fadeIn(tween(140)) togetherWith fadeOut(tween(90))
                        }
                    },
                    label = "onboardingSharedPrimaryContent",
                ) { label ->
                    if (label.isEmpty()) {
                        Box(
                            modifier = Modifier.offset(x = arrowShiftDp),
                            contentAlignment = Alignment.Center,
                        ) {
                            DefaultNextArrow(
                                color = Color.White,
                                size = if (compactHeight) 24.dp else 28.dp,
                            )
                        }
                    } else {
                        Text(
                            text = label,
                            kind = CouiTextKind.Button,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Across Language..Account secondarySlotHeight stays locked at 58.dp so the primary button never jumps.
            Box(
                modifier = Modifier
                    .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .height(secondarySlotHeight),
                contentAlignment = Alignment.BottomCenter,
            ) {
                if (secondaryAlpha > 0.01f && secondarySlotHeight > 40.dp) {
                    Button(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .graphicsLayer { alpha = secondaryAlpha },
                        enabled = hasSecondary && primaryEnabled,
                        onClick = touchAction(action = { onSecondaryClick?.invoke() }),
                        backdrop = backdrop,
                        dark = dark,
                        style = CouiButtonStyle.Secondary,
                    ) {
                        AnimatedContent(
                            targetState = lastSecondaryLabel,
                            contentAlignment = Alignment.Center,
                            transitionSpec = {
                                if (reducedMotion) {
                                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                                } else {
                                    fadeIn(tween(140)) togetherWith fadeOut(tween(90))
                                }
                            },
                            label = "onboardingSecondaryLabel",
                        ) { label ->
                            Text(
                                text = label,
                                kind = CouiTextKind.Button,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun OnboardingLanguageStep(
    settings: SettingsStore,
    dark: Boolean,
    topContentPadding: Dp,
) {
    val context = LocalContext.current
    val state by settings.state.collectAsState()
    val languages = listOf(
        AppLanguage.SYSTEM to R.string.settings_language_system,
        AppLanguage.SIMPLIFIED_CHINESE to R.string.settings_language_zh,
        AppLanguage.TRADITIONAL_CHINESE_HK to R.string.settings_language_hk,
        AppLanguage.ENGLISH to R.string.settings_language_en,
        AppLanguage.JAPANESE to R.string.settings_language_ja,
        AppLanguage.ARABIC to R.string.settings_language_ar,
    )

    OnboardingStepScrollBody(
        title = stringResource(R.string.onboarding_language_title),
        subtitle = stringResource(R.string.onboarding_language_subtitle),
        icon = CouiIcons.Outlined.Setting,
        dark = dark,
        topContentPadding = topContentPadding,
    ) {
        Group(title = stringResource(R.string.settings_app_language_group)) {
            Column(Modifier.selectableGroup()) {
                languages.forEachIndexed { index, (language, labelRes) ->
                    if (index > 0) Divider()
                    RadioSettingItem(
                        title = stringResource(labelRes),
                        selected = state.language == language,
                        onSelect = { applyAppLanguage(context, settings, language) },
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingStepHeader(
    title: String,
    subtitle: String,
    icon: ImageVector,
    dark: Boolean,
    iconContent: (@Composable () -> Unit)? = null,
) {
    val colors = CouiPageDefaults.themeColors()
    val accent = CouiTheme.colorScheme.controlAccent
    val iconShape = remember { CouiShape(14.dp, 3f) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (iconContent != null) {
            iconContent()
        } else {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(iconShape)
                    .background(accent.copy(alpha = if (dark) 0.2f else 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = title,
            style = TextStyle(
                color = colors.title,
                fontSize = 26.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = subtitle,
            kind = CouiTextKind.ItemSummary,
            color = colors.summary,
        )
    }
}

@Composable
private fun OnboardingStepScrollBody(
    title: String,
    subtitle: String,
    icon: ImageVector,
    dark: Boolean,
    topContentPadding: Dp,
    iconContent: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    val overscroll = rememberCouiOverscrollEffect()

    // Padding strictly follows couiVerticalScroll so content scrolls beneath the floating top bar,
    // while the parent viewport stops cleanly above the exclusive bottom action bar.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .couiVerticalScroll(scrollState, overscrollEffect = overscroll)
            .padding(top = topContentPadding, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                .fillMaxWidth(),
        ) {
            OnboardingStepHeader(
                title = title,
                subtitle = subtitle,
                icon = icon,
                dark = dark,
                iconContent = iconContent,
            )
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
internal fun OnboardingConsentStep(
    dark: Boolean,
    topContentPadding: Dp,
) {
    val colors = CouiPageDefaults.themeColors()
    val cardSurfaceColor = colors.card
    val cardShape = remember { CouiShape(24.dp, 3f) }
    val scrollState = rememberScrollState()
    val overscroll = rememberCouiOverscrollEffect()
    val showTopFade by remember { derivedStateOf { scrollState.canScrollBackward } }
    val showBottomFade by remember { derivedStateOf { scrollState.canScrollForward } }
    val sections = listOf(
        R.string.welcome_privacy_sec_network_title to R.string.welcome_privacy_sec_network_body,
        R.string.welcome_privacy_sec_storage_title to R.string.welcome_privacy_sec_storage_body,
        R.string.welcome_privacy_sec_privacy_title to R.string.welcome_privacy_sec_privacy_body,
        R.string.welcome_privacy_sec_translation_title to R.string.welcome_privacy_sec_translation_body,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = topContentPadding, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                .fillMaxSize(),
        ) {
            OnboardingStepHeader(
                title = stringResource(R.string.onboarding_consent_title),
                subtitle = stringResource(R.string.onboarding_consent_subtitle),
                icon = CouiIcons.Filled.Lock,
                dark = dark,
            )
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(cardShape)
                    .background(cardSurfaceColor),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .couiVerticalScroll(scrollState, overscrollEffect = overscroll)
                        .padding(vertical = 4.dp),
                ) {
                    sections.forEachIndexed { index, (titleRes, bodyRes) ->
                        if (index > 0) Divider()
                        val first = index == 0
                        val last = index == sections.lastIndex
                        Item(
                            modifier = onboardingGroupItemModifier(first, last),
                            contentPadding = onboardingGroupItemPadding(first, last),
                            summary = {
                                Text(
                                    text = stringResource(bodyRes),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(titleRes),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                    }
                }
                if (showTopFade) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(24.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(cardSurfaceColor, Color.Transparent),
                                ),
                            ),
                    )
                }
                if (showBottomFade) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(32.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, cardSurfaceColor),
                                ),
                            ),
                    )
                }
            }
        }
    }
}

@Composable
internal fun OnboardingDirectNetworkStep(
    settings: SettingsStore,
    directNetwork: DirectNetworkSupport,
    apiClient: OkHttpClient,
    dark: Boolean,
    topContentPadding: Dp,
) {
    val state by settings.state.collectAsState()
    val colors = CouiPageDefaults.themeColors()
    val destructiveColor = CouiDialogDefaults.colors(dark).destructive
    val scope = rememberCoroutineScope()
    var probing by remember { mutableStateOf(false) }
    var probeResults by remember { mutableStateOf<List<DirectProbeResult>>(emptyList()) }

    OnboardingStepScrollBody(
        title = stringResource(R.string.onboarding_direct_title),
        subtitle = stringResource(R.string.onboarding_direct_subtitle),
        icon = CouiIcons.Outlined.CloudLink,
        dark = dark,
        topContentPadding = topContentPadding,
    ) {
        Group(title = stringResource(R.string.network_direct_group_basic)) {
            OnboardingSwitchRow(
                title = stringResource(R.string.network_direct_enable),
                summary = stringResource(R.string.network_direct_enable_summary),
                checked = state.directAccessEnabled,
                onCheckedChange = settings::setDirectAccessEnabled,
                first = true,
                last = false,
            )
            Divider()
            OnboardingSwitchRow(
                title = stringResource(R.string.network_direct_sni_bypass),
                summary = stringResource(R.string.network_direct_sni_bypass_summary),
                checked = state.directSniBypass,
                onCheckedChange = settings::setDirectSniBypass,
                enabled = state.directAccessEnabled,
                first = false,
                last = true,
            )
        }

        Group(title = stringResource(R.string.network_direct_group_probe)) {
            Item(
                modifier = onboardingGroupItemModifier(first = true, last = false),
                enabled = !probing,
                contentPadding = onboardingGroupItemPadding(first = true, last = false),
                onClick = touchAction(HapticFeedbackType.Confirm) {
                    if (probing) return@touchAction
                    scope.launch {
                        probing = true
                        try {
                            probeResults = directNetwork.probeConnectivity(apiClient)
                        } finally {
                            probing = false
                        }
                    }
                },
                summary = {
                    Text(
                        text = stringResource(R.string.network_direct_probe_summary),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
                trailing = {
                    if (!probing) NextChevron()
                },
            ) {
                Text(
                    text = stringResource(
                        if (probing) R.string.network_direct_probe_running
                        else R.string.network_direct_probe_run,
                    ),
                    kind = CouiTextKind.ItemTitle,
                    color = if (probing) colors.disabled else colors.title,
                )
            }
            Divider()
            if (probeResults.isEmpty()) {
                Item(
                    modifier = onboardingGroupItemModifier(first = false, last = true),
                    contentPadding = onboardingGroupItemPadding(first = false, last = true),
                ) {
                    Text(
                        text = stringResource(R.string.network_direct_probe_idle),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                }
            } else {
                probeResults.forEachIndexed { index, result ->
                    if (index > 0) Divider()
                    val last = index == probeResults.lastIndex
                    val summaryText = if (result.ok) {
                        val base = stringResource(
                            R.string.network_direct_probe_ok_fmt,
                            result.httpCode,
                            result.latencyMs,
                        )
                        if (result.resolvedIp.isNotBlank()) "$base · ${result.resolvedIp}" else base
                    } else {
                        stringResource(R.string.network_direct_probe_fail_fmt, result.error)
                    }
                    val statusColor = if (result.ok) colors.accent else destructiveColor
                    Item(
                        modifier = onboardingGroupItemModifier(first = false, last = last),
                        contentPadding = onboardingGroupItemPadding(first = false, last = last),
                        summary = {
                            Text(
                                text = summaryText,
                                kind = CouiTextKind.ItemSummary,
                                color = statusColor,
                            )
                        },
                        trailing = {
                            if (result.ok && result.httpCode > 0) {
                                Text(
                                    text = result.httpCode.toString(),
                                    kind = CouiTextKind.ItemSummary,
                                    color = statusColor,
                                    modifier = Modifier.padding(start = 12.dp),
                                )
                            }
                        },
                    ) {
                        Text(
                            text = result.host,
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun OnboardingPreferencesStep(
    settings: SettingsStore,
    dark: Boolean,
    topContentPadding: Dp,
    onSelectTheme: (ThemeMode, Offset) -> Unit,
) {
    val state by settings.state.collectAsState()
    val colors = CouiPageDefaults.themeColors()
    val context = LocalContext.current
    val downloadDirPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        persistDownloadTreeUri(context, settings, uri)
    }

    OnboardingStepScrollBody(
        title = stringResource(R.string.onboarding_preferences_title),
        subtitle = stringResource(R.string.onboarding_preferences_subtitle),
        icon = CouiIcons.Outlined.DarkLight,
        dark = dark,
        topContentPadding = topContentPadding,
    ) {
        Group(title = stringResource(R.string.settings_appearance)) {
            Column(Modifier.selectableGroup()) {
                ThemeMode.entries.forEachIndexed { index, mode ->
                    if (index > 0) Divider()
                    var origin by remember(mode) { mutableStateOf(Offset.Unspecified) }
                    RadioSettingItem(
                        title = stringResource(mode.labelResource()),
                        selected = state.themeMode == mode,
                        indicatorModifier = Modifier.onGloballyPositioned { origin = it.boundsInWindow().center },
                        onSelect = { onSelectTheme(mode, origin) },
                    )
                }
            }
        }

        Group(title = stringResource(R.string.download_section_files)) {
            Item(
                modifier = onboardingGroupItemModifier(first = true, last = false),
                contentPadding = onboardingGroupItemPadding(first = true, last = false),
                onClick = touchAction {
                    val initial = state.downloadTreeUri
                        .takeIf { it.isNotBlank() }
                        ?.let(Uri::parse)
                    downloadDirPicker.launch(initial)
                },
                trailing = { NextChevron() },
                summary = {
                    Text(
                        text = ImageDownloader.formatTreeUriPath(state.downloadTreeUri),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
            ) {
                Text(
                    text = stringResource(R.string.settings_download_path),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
            }
            Divider()
            OnboardingSwitchRow(
                title = stringResource(R.string.download_auto_folder_title),
                summary = stringResource(R.string.download_auto_folder_summary),
                checked = state.downloadAutoFolder,
                onCheckedChange = settings::setDownloadAutoFolder,
                first = false,
                last = true,
            )
        }
    }
}

@Composable
internal fun OnboardingWebDavStep(
    settings: SettingsStore,
    webDavSyncEngine: WebDavSyncEngine,
    dark: Boolean,
    topContentPadding: Dp,
) {
    val state by settings.state.collectAsState()
    val colors = CouiPageDefaults.themeColors()
    val destructiveColor = CouiDialogDefaults.colors(dark).destructive
    val autofillManager = LocalAutofillManager.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val lanPermission = rememberLocalNetworkPermissionController(windowBackdrop = windowBackdrop)
    val lanDeniedMessage = resources.getString(R.string.local_network_permission_error)

    var showPassword by remember { mutableStateOf(false) }
    val serverUrlState = rememberTextFieldState(initialText = state.webdavServerUrl)
    val usernameState = rememberTextFieldState(initialText = state.webdavUsername)
    val passwordState = remember { TextFieldState(initialText = state.webdavPassword) }
    val remoteDirState = rememberTextFieldState(initialText = state.webdavRemoteDir)

    SecureWindowEffect(active = showPassword || passwordState.text.isNotEmpty())

    DisposableEffect(Unit) {
        onDispose {
            passwordState.clearText()
        }
    }

    LaunchedEffect(serverUrlState) {
        snapshotFlow { serverUrlState.text.toString() }
            .drop(1)
            .distinctUntilChanged()
            .collect { settings.setWebDavServerUrl(it) }
    }
    LaunchedEffect(usernameState) {
        snapshotFlow { usernameState.text.toString() }
            .drop(1)
            .distinctUntilChanged()
            .collect { settings.setWebDavUsername(it) }
    }
    LaunchedEffect(passwordState) {
        snapshotFlow { passwordState.text.toString() }
            .drop(1)
            .distinctUntilChanged()
            .collect { settings.setWebDavPassword(it) }
    }
    LaunchedEffect(remoteDirState) {
        snapshotFlow { remoteDirState.text.toString() }
            .drop(1)
            .distinctUntilChanged()
            .collect { settings.setWebDavRemoteDir(it) }
    }

    var testing by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun currentConfig(): WebDavConfig = WebDavConfig(
        serverUrl = serverUrlState.text.toString().trim(),
        username = usernameState.text.toString().trim(),
        password = passwordState.text.toString(),
        remoteDir = remoteDirState.text.toString().trim().ifEmpty { SettingsStore.DEFAULT_WEBDAV_REMOTE_DIR },
        passphrase = state.webdavPassphrase,
        encryptAllData = state.webdavEncryptAll,
        syncAccountTokens = state.webdavSyncAccounts,
    )

    OnboardingStepScrollBody(
        title = stringResource(R.string.onboarding_webdav_title),
        subtitle = stringResource(R.string.onboarding_webdav_subtitle),
        icon = CouiIcons.Outlined.CloudLink,
        dark = dark,
        topContentPadding = topContentPadding,
    ) {
        Group(
            title = stringResource(R.string.webdav_group_server),
            footer = stringResource(R.string.webdav_https_footer),
        ) {
            TextField(
                state = serverUrlState,
                title = stringResource(R.string.webdav_server_url),
                placeholder = "",
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Next,
                ),
                minLines = 1,
                maxLines = 1,
            )
            Divider()
            TextField(
                state = usernameState,
                modifier = Modifier.semantics {
                    contentType = ContentType.Username + ContentType.EmailAddress
                },
                title = stringResource(R.string.webdav_username),
                placeholder = "user@example.com",
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next,
                    autoCorrectEnabled = false,
                ),
                minLines = 1,
                maxLines = 1,
            )
            Divider()
            TextField(
                state = passwordState,
                modifier = Modifier.semantics {
                    contentType = ContentType.Password
                },
                title = stringResource(R.string.webdav_password),
                placeholder = stringResource(R.string.webdav_password_hint),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Next,
                    autoCorrectEnabled = false,
                ),
                minLines = 1,
                maxLines = 1,
                outputTransformation = if (showPassword) null else PasswordMaskOutput,
                trailing = {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .softClickable(role = Role.Button) { showPassword = !showPassword },
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            imageVector = if (showPassword) LucideThin.EyeOff else LucideThin.Eye,
                            contentDescription = stringResource(
                                if (showPassword) R.string.translation_hide_key else R.string.translation_show_key,
                            ),
                            colorFilter = ColorFilter.tint(colors.summary),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
            )
            Divider()
            TextField(
                state = remoteDirState,
                title = stringResource(R.string.webdav_remote_dir),
                placeholder = SettingsStore.DEFAULT_WEBDAV_REMOTE_DIR,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                minLines = 1,
                maxLines = 1,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            fun runTestConnection(allowPermissionRetry: Boolean = true) {
                val cfg = currentConfig()
                if (!cfg.isConfigured) {
                    errorMessage = resources.getString(R.string.webdav_error_incomplete)
                    statusMessage = null
                    return
                }
                lanPermission.runWithAccess(
                    url = cfg.serverUrl,
                    onDenied = {
                        statusMessage = null
                        errorMessage = lanDeniedMessage
                    },
                ) {
                    testing = true
                    statusMessage = null
                    errorMessage = null
                    scope.launch {
                        try {
                            webDavSyncEngine.testConnection(cfg)
                            autofillManager?.commit()
                            statusMessage = resources.getString(R.string.webdav_test_ok)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            if (e.isLocalNetworkPermissionRequired()) {
                                if (allowPermissionRetry &&
                                    LocalNetworkPermission.isRequiredOnDevice() &&
                                    !LocalNetworkPermission.isGranted(context)
                                ) {
                                    lanPermission.requestOnDemand(
                                        onDenied = { errorMessage = lanDeniedMessage },
                                    ) {
                                        runTestConnection(allowPermissionRetry = false)
                                    }
                                } else {
                                    errorMessage = lanDeniedMessage
                                }
                            } else {
                                errorMessage = sanitizeUserFacingError(
                                    e.message,
                                    resources.getString(R.string.webdav_sync_failed_generic),
                                )
                            }
                        } finally {
                            testing = false
                        }
                    }
                }
            }
            Button(
                modifier = Modifier.fillMaxWidth(),
                enabled = !testing,
                dark = dark,
                style = CouiButtonStyle.Secondary,
                onClick = touchAction(HapticFeedbackType.Confirm) { runTestConnection() },
            ) {
                Text(
                    text = stringResource(R.string.webdav_action_test),
                    kind = CouiTextKind.Button,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            statusMessage?.let { msg ->
                Text(
                    text = msg,
                    kind = CouiTextKind.ItemSummary,
                    color = colors.accent,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            errorMessage?.let { msg ->
                Text(
                    text = msg,
                    kind = CouiTextKind.ItemSummary,
                    color = destructiveColor,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}

@Composable
internal fun OnboardingAccountStep(
    settings: SettingsStore,
    dark: Boolean,
    topContentPadding: Dp,
    iconModifier: Modifier = Modifier,
) {
    val state by settings.state.collectAsState()
    val colors = CouiPageDefaults.themeColors()
    val webDavConfigured = remember(state.webdavServerUrl, state.webdavUsername, state.webdavPassword) {
        WebDavConfig(
            serverUrl = state.webdavServerUrl.trim(),
            username = state.webdavUsername.trim(),
            password = state.webdavPassword,
        ).isConfigured
    }

    OnboardingStepScrollBody(
        title = stringResource(R.string.onboarding_account_title),
        subtitle = stringResource(R.string.onboarding_account_subtitle),
        icon = CouiIcons.Filled.UserCircle,
        dark = dark,
        topContentPadding = topContentPadding,
        iconContent = {
            OnboardingAppIconBadge(
                size = 48.dp,
                cornerRadius = 14.dp,
                modifier = iconModifier,
            )
        },
    ) {
        Group(
            title = stringResource(R.string.onboarding_summary_group),
            footer = stringResource(R.string.onboarding_summary_footer),
        ) {
            Item(
                modifier = onboardingGroupItemModifier(first = true, last = false),
                contentPadding = onboardingGroupItemPadding(first = true, last = false),
                trailing = {
                    Text(
                        text = stringResource(
                            if (state.directAccessEnabled) R.string.onboarding_status_enabled
                            else R.string.onboarding_status_disabled,
                        ),
                        kind = CouiTextKind.ItemSummary,
                        color = if (state.directAccessEnabled) colors.accent else colors.summary,
                    )
                },
            ) {
                Text(
                    text = stringResource(R.string.network_direct_title),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
            }
            Divider()
            Item(
                modifier = onboardingGroupItemModifier(first = false, last = false),
                contentPadding = onboardingGroupItemPadding(first = false, last = false),
                trailing = {
                    Text(
                        text = stringResource(state.themeMode.labelResource()),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
            ) {
                Text(
                    text = stringResource(R.string.settings_appearance),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
            }
            Divider()
            Item(
                modifier = onboardingGroupItemModifier(first = false, last = false),
                contentPadding = onboardingGroupItemPadding(first = false, last = false),
                summary = {
                    Text(
                        text = ImageDownloader.formatTreeUriPath(state.downloadTreeUri),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
            ) {
                Text(
                    text = stringResource(R.string.settings_download_path),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
            }
            Divider()
            Item(
                modifier = onboardingGroupItemModifier(first = false, last = true),
                contentPadding = onboardingGroupItemPadding(first = false, last = true),
                trailing = {
                    Text(
                        text = stringResource(
                            if (webDavConfigured) R.string.onboarding_status_configured
                            else R.string.onboarding_status_unconfigured,
                        ),
                        kind = CouiTextKind.ItemSummary,
                        color = if (webDavConfigured) colors.accent else colors.summary,
                    )
                },
            ) {
                Text(
                    text = stringResource(R.string.webdav_title),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
            }
        }
    }
}
