/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.rememberCouiImeInsets
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.delay
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.net.DirectNetworkSupport
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.data.sync.WebDavSyncEngine
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.ui.settings.ThemeWaveHost
import okhttp3.OkHttpClient

private enum class OnboardingStageMode {
    Welcome,
    Wizard,
    Ready,
}

/**
 * Six-step first-launch onboarding wizard inspired by ColorOS 17:
 * Welcome -> Consent -> Direct Network -> Preferences -> WebDAV -> Account.
 *
 * The living AGSL fluid background sits on an isolated sibling layer carrying
 * [couiBackdrop] so foreground glass surfaces never self-sample. Zero network
 * requests fire until the user explicitly agrees in Consent and runs a probe
 * or test action.
 */
@Composable
fun FirstLaunchOnboardingScreen(
    settings: SettingsStore,
    directNetwork: DirectNetworkSupport,
    apiClient: OkHttpClient,
    webDavSyncEngine: WebDavSyncEngine,
    onFinish: (openLogin: Boolean, revealOrigin: Offset) -> Unit,
    onDisagree: () -> Unit,
    modifier: Modifier = Modifier,
    staticOverlay: Boolean = false,
) {
    ThemeWaveHost(settings) { selectTheme ->
        val dark = CouiTheme.isDark
        val colors = CouiPageDefaults.themeColors()
        val context = LocalContext.current
        val density = LocalDensity.current
        val lifecycleOwner = LocalLifecycleOwner.current
        val layoutDirection = LocalLayoutDirection.current
        val configLocale = LocalConfiguration.current.locales.get(0)?.toLanguageTag().orEmpty()
        val greetings = remember(configLocale) { resolveOnboardingGreetings(configLocale) }

        var stepOrdinal by rememberSaveable { mutableIntStateOf(OnboardingStep.Welcome.ordinal) }
        var consentAccepted by rememberSaveable { mutableStateOf(false) }

        val restoredStep = OnboardingStep.entries.getOrElse(stepOrdinal) { OnboardingStep.Welcome }
        val flowState = remember(restoredStep, consentAccepted) {
            val safeStep = if (canEnterOnboardingStep(restoredStep, consentAccepted)) {
                restoredStep
            } else {
                OnboardingStep.Consent
            }
            OnboardingFlowState(step = safeStep, consentAccepted = consentAccepted)
        }

        val stageMode = when (flowState.step) {
            OnboardingStep.Welcome -> OnboardingStageMode.Welcome
            OnboardingStep.Ready -> OnboardingStageMode.Ready
            else -> OnboardingStageMode.Wizard
        }
        val isWizard = stageMode == OnboardingStageMode.Wizard
        var lastWizardStep by remember { mutableStateOf(OnboardingStep.Language) }
        if (flowState.step.isWizardStep) {
            lastWizardStep = flowState.step
        }

        fun applyState(next: OnboardingFlowState) {
            if (staticOverlay) return
            consentAccepted = next.consentAccepted
            stepOrdinal = next.step.ordinal
        }

        var isResumed by remember(lifecycleOwner) {
            mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        }
        var reducedMotion by remember(context) { mutableStateOf(isReducedMotionEnabled(context)) }

        DisposableEffect(lifecycleOwner, context) {
            val observer = LifecycleEventObserver { _, _ ->
                isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                reducedMotion = isReducedMotionEnabled(context)
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }

        BackHandler(enabled = !staticOverlay && flowState.step != OnboardingStep.Welcome) {
            applyState(retreatOnboardingStep(flowState))
        }

        val animate = isResumed && !reducedMotion && !staticOverlay
        val sharedNoise = rememberSharedFluidNoiseBitmap()
        val bodyBackdrop = rememberCouiBackdrop()
        val fluidConfig = remember(dark, stageMode) {
            val speed = if (stageMode == OnboardingStageMode.Wizard) 0.055f else 0.1f
            if (dark) OnboardingFluidConfig.dark(timeScale = speed) else OnboardingFluidConfig.light(timeScale = speed)
        }
        val fogAlpha by animateFloatAsState(
            targetValue = when {
                stageMode != OnboardingStageMode.Wizard -> 0f
                dark -> 0.72f
                else -> 0.78f
            },
            animationSpec = tween(durationMillis = if (reducedMotion) 0 else 360, easing = FastOutSlowInEasing),
            label = "onboardingFogAlpha",
        )

        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val dirSign = if (layoutDirection == LayoutDirection.Rtl) -1 else 1

        var topBarHeight by remember(statusTop) { mutableStateOf(statusTop + 64.dp) }
        val wizardBottomClearance = navBottom + 138.dp

        val primaryLabel = stringResource(
            when (lastWizardStep) {
                OnboardingStep.Consent -> R.string.onboarding_consent_agree
                OnboardingStep.Account -> R.string.onboarding_account_login
                else -> R.string.onboarding_action_next
            },
        )
        val secondaryLabel = when (lastWizardStep) {
            OnboardingStep.Consent -> stringResource(R.string.welcome_disagree)
            OnboardingStep.Account -> stringResource(R.string.onboarding_action_next)
            else -> null
        }
        val heroContentDescription = stringResource(
            if (flowState.step == OnboardingStep.Ready) {
                R.string.onboarding_ready_enter
            } else {
                R.string.welcome_continue
            },
        )
        val iconBoundsTransform = remember(reducedMotion) {
            BoundsTransform { _, _ ->
                if (reducedMotion) snap() else spring(dampingRatio = 0.80f, stiffness = 320f)
            }
        }

        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .then(
                    if (flowState.step == OnboardingStep.WebDav) {
                        Modifier.windowInsetsPadding(rememberCouiImeInsets())
                    } else {
                        Modifier
                    },
                ),
        ) {
            val compactHeight = maxHeight < 560.dp

            // Sibling layer 1: continuous fluid background + fog veil + shared-element stage content sampled by bars.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .couiBackdrop(bodyBackdrop),
            ) {
                OnboardingFluidBackground(
                    modifier = Modifier.fillMaxSize(),
                    config = fluidConfig,
                    noiseBitmap = sharedNoise,
                    isPlaying = animate,
                )

                if (fogAlpha > 0.001f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colors.background.copy(alpha = fogAlpha)),
                    )
                }

                SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                    AnimatedContent(
                        targetState = stageMode,
                        transitionSpec = {
                            if (reducedMotion) {
                                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                            } else {
                                val involvesReady = initialState == OnboardingStageMode.Ready ||
                                    targetState == OnboardingStageMode.Ready
                                if (involvesReady) {
                                    (fadeIn(tween(260, delayMillis = 50)) + scaleIn(
                                        animationSpec = tween(280, easing = FastOutSlowInEasing),
                                        initialScale = 0.97f,
                                    )) togetherWith (fadeOut(tween(180)) + scaleOut(
                                        animationSpec = tween(180, easing = FastOutSlowInEasing),
                                        targetScale = 0.985f,
                                    ))
                                } else {
                                    (fadeIn(tween(280, delayMillis = 40)) + scaleIn(
                                        animationSpec = tween(320, easing = FastOutSlowInEasing),
                                        initialScale = 0.985f,
                                    )) togetherWith fadeOut(tween(180))
                                }
                            }
                        },
                        label = "onboardingModeTransition",
                        modifier = Modifier.fillMaxSize(),
                    ) { currentMode ->
                        val stageVisibilityScope = this
                        when (currentMode) {
                            OnboardingStageMode.Welcome -> OnboardingHeroStage(
                                dark = dark,
                                greetings = greetings,
                                animate = animate,
                                reducedMotion = reducedMotion,
                                compactHeight = compactHeight,
                                statusTop = statusTop,
                                navBottom = navBottom,
                            )

                            OnboardingStageMode.Wizard -> {
                                // Keep step scroll viewports strictly above the exclusive bottom action area
                                // while the fluid background + fog veil stay full-bleed for frosted buttons.
                                Column(modifier = Modifier.fillMaxSize()) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                            .clipToBounds(),
                                    ) {
                                        AnimatedContent(
                                            targetState = lastWizardStep,
                                            transitionSpec = {
                                                if (reducedMotion) {
                                                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                                                } else {
                                                    val forward = targetState.ordinal >= initialState.ordinal
                                                    val enterSign = if (forward) dirSign else -dirSign
                                                    val exitSign = -enterSign
                                                    (slideInHorizontally(
                                                        animationSpec = tween(260, easing = FastOutSlowInEasing),
                                                    ) { width -> enterSign * (width / 8) } +
                                                        fadeIn(tween(240, delayMillis = 30)) +
                                                        scaleIn(
                                                            animationSpec = tween(260, easing = FastOutSlowInEasing),
                                                            initialScale = 0.985f,
                                                        )) togetherWith
                                                        (slideOutHorizontally(
                                                            animationSpec = tween(180, easing = FastOutSlowInEasing),
                                                        ) { width -> exitSign * (width / 10) } +
                                                            fadeOut(tween(150)))
                                                }
                                            },
                                            label = "onboardingStepBodyTransition",
                                            modifier = Modifier.fillMaxSize(),
                                        ) { currentStep ->
                                            when (currentStep) {
                                                OnboardingStep.Welcome,
                                                OnboardingStep.Language,
                                                -> OnboardingLanguageStep(
                                                    settings = settings,
                                                    dark = dark,
                                                    topContentPadding = topBarHeight,
                                                )

                                                OnboardingStep.Consent -> OnboardingConsentStep(
                                                    dark = dark,
                                                    topContentPadding = topBarHeight,
                                                )

                                                OnboardingStep.DirectNetwork -> OnboardingDirectNetworkStep(
                                                    settings = settings,
                                                    directNetwork = directNetwork,
                                                    apiClient = apiClient,
                                                    dark = dark,
                                                    topContentPadding = topBarHeight,
                                                )

                                                OnboardingStep.Preferences -> OnboardingPreferencesStep(
                                                    settings = settings,
                                                    dark = dark,
                                                    topContentPadding = topBarHeight,
                                                    onSelectTheme = selectTheme,
                                                )

                                                OnboardingStep.WebDav -> OnboardingWebDavStep(
                                                    settings = settings,
                                                    webDavSyncEngine = webDavSyncEngine,
                                                    dark = dark,
                                                    topContentPadding = topBarHeight,
                                                )

                                                OnboardingStep.Account,
                                                OnboardingStep.Ready,
                                                -> {
                                                    val accountIconModifier = if (lastWizardStep == OnboardingStep.Account) {
                                                        with(this@SharedTransitionLayout) {
                                                            Modifier.sharedElement(
                                                                sharedContentState = rememberSharedContentState("onboarding_app_icon"),
                                                                animatedVisibilityScope = stageVisibilityScope,
                                                                boundsTransform = iconBoundsTransform,
                                                            )
                                                        }
                                                    } else {
                                                        Modifier
                                                    }
                                                    OnboardingAccountStep(
                                                        settings = settings,
                                                        dark = dark,
                                                        topContentPadding = topBarHeight,
                                                        iconModifier = accountIconModifier,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Spacer(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(wizardBottomClearance),
                                    )
                                }
                            }

                            OnboardingStageMode.Ready -> {
                                val readyIconModifier = with(this@SharedTransitionLayout) {
                                    Modifier.sharedElement(
                                        sharedContentState = rememberSharedContentState("onboarding_app_icon"),
                                        animatedVisibilityScope = stageVisibilityScope,
                                        boundsTransform = iconBoundsTransform,
                                    )
                                }
                                OnboardingReadyStage(
                                    dark = dark,
                                    compactHeight = compactHeight,
                                    statusTop = statusTop,
                                    navBottom = navBottom,
                                    iconModifier = readyIconModifier,
                                )
                            }
                        }
                    }
                }
            }

            // Sibling layer 2: persistent floating TopAppBarSurface on Wizard steps Language..Account.
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
            ) {
                AnimatedVisibility(
                    visible = isWizard,
                    enter = if (reducedMotion) {
                        fadeIn(tween(0))
                    } else {
                        fadeIn(tween(240)) + slideInVertically(tween(260, easing = FastOutSlowInEasing)) { -it / 4 }
                    },
                    exit = fadeOut(tween(if (reducedMotion) 0 else 160)),
                ) {
                    OnboardingWizardTopBar(
                        step = lastWizardStep,
                        backdrop = bodyBackdrop,
                        dark = dark,
                        onBack = {
                            applyState(retreatOnboardingStep(flowState))
                        },
                        onSkip = if (lastWizardStep.isSkippable && !staticOverlay) {
                            { applyState(skipOnboardingStep(flowState)) }
                        } else {
                            null
                        },
                        modifier = Modifier.onSizeChanged { size ->
                            val measured = with(density) { size.height.toDp() }
                            if (measured > 0.dp) topBarHeight = measured
                        },
                    )
                }
            }

            // Sibling layer 3: single persistent morphing COUI button area across all 8 steps.
            OnboardingSharedBottomArea(
                step = flowState.step,
                backdrop = bodyBackdrop,
                dark = dark,
                navBottom = navBottom,
                compactHeight = compactHeight,
                animate = animate,
                reducedMotion = reducedMotion,
                primaryLabel = primaryLabel,
                heroContentDescription = heroContentDescription,
                primaryEnabled = !staticOverlay,
                onPrimaryClick = { buttonCenter ->
                    if (staticOverlay) return@OnboardingSharedBottomArea
                    when (flowState.step) {
                        OnboardingStep.Welcome -> applyState(advanceOnboardingStep(flowState))
                        OnboardingStep.Consent -> applyState(acceptConsentAndAdvance(flowState))
                        OnboardingStep.Account -> {
                            if (canCompleteOnboarding(flowState)) {
                                onFinish(true, Offset.Unspecified)
                            }
                        }
                        OnboardingStep.Ready -> {
                            if (canCompleteOnboarding(flowState)) {
                                onFinish(false, buttonCenter)
                            }
                        }
                        else -> applyState(advanceOnboardingStep(flowState))
                    }
                },
                secondaryLabel = secondaryLabel,
                onSecondaryClick = when (lastWizardStep) {
                    OnboardingStep.Consent -> { { if (!staticOverlay) onDisagree() } }
                    OnboardingStep.Account -> { { applyState(advanceOnboardingStep(flowState)) } }
                    else -> null
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun OnboardingReadyStage(
    dark: Boolean,
    compactHeight: Boolean,
    statusTop: Dp,
    navBottom: Dp,
    iconModifier: Modifier = Modifier,
) {
    val titleColor = if (dark) Color(0xFFF3F6FF) else Color(0xFF121826)
    val subtitleColor = if (dark) Color(0xB8DDE6FF) else Color(0xB31F2937)
    val iconSize = if (compactHeight) 64.dp else 84.dp
    val iconCorner = if (compactHeight) 18.dp else 24.dp
    val heroButtonSpacer = (if (compactHeight) 80.dp * 0.78f else 80.dp) + 24.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = 28.dp,
                end = 28.dp,
                top = statusTop + 24.dp,
                bottom = navBottom + 44.dp,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Spacer(modifier = Modifier.height(if (compactHeight) 8.dp else 32.dp))

        Column(
            modifier = Modifier
                .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            OnboardingAppIconBadge(
                size = iconSize,
                cornerRadius = iconCorner,
                modifier = iconModifier,
            )

            Spacer(modifier = Modifier.height(if (compactHeight) 20.dp else 28.dp))

            BasicText(
                text = stringResource(R.string.onboarding_ready_title),
                style = TextStyle(
                    color = titleColor,
                    fontSize = if (compactHeight) 26.sp else 32.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                ),
            )

            Spacer(modifier = Modifier.height(if (compactHeight) 8.dp else 12.dp))

            BasicText(
                text = stringResource(R.string.onboarding_ready_subtitle),
                style = TextStyle(
                    color = subtitleColor,
                    fontSize = if (compactHeight) 14.sp else 15.5.sp,
                    lineHeight = if (compactHeight) 20.sp else 23.sp,
                    textAlign = TextAlign.Center,
                ),
            )
        }

        Spacer(modifier = Modifier.fillMaxWidth().height(heroButtonSpacer))
    }
}

@Composable
private fun OnboardingHeroStage(
    dark: Boolean,
    greetings: List<String>,
    animate: Boolean,
    reducedMotion: Boolean,
    compactHeight: Boolean,
    statusTop: Dp,
    navBottom: Dp,
) {
    val iconEntrance = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val brandEntrance = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            iconEntrance.snapTo(1f)
            brandEntrance.snapTo(1f)
            return@LaunchedEffect
        }
        iconEntrance.animateTo(1f, tween(durationMillis = 520, easing = FastOutSlowInEasing))
        delay(180L)
        brandEntrance.animateTo(1f, tween(durationMillis = 500, easing = FastOutSlowInEasing))
    }

    val titleColor = if (dark) Color(0xFFF3F6FF) else Color(0xFF121826)
    val subtitleColor = if (dark) Color(0xB8DDE6FF) else Color(0xB31F2937)
    val iconSize = if (compactHeight) 60.dp else 84.dp
    val iconCorner = if (compactHeight) 18.dp else 24.dp
    val typewriterConfig = remember(dark, compactHeight) {
        val fontSize = if (compactHeight) 36.sp else 46.sp
        if (dark) OnboardingTypewriterConfig.dark(fontSize) else OnboardingTypewriterConfig.light(fontSize)
    }
    val heroButtonSpacer = (if (compactHeight) 80.dp * 0.78f else 80.dp) + 24.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = 28.dp,
                end = 28.dp,
                top = statusTop + 24.dp,
                bottom = navBottom + 44.dp,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Spacer(modifier = Modifier.height(if (compactHeight) 8.dp else 32.dp))

        Column(
            modifier = Modifier
                .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            OnboardingAppIconBadge(
                size = iconSize,
                cornerRadius = iconCorner,
                modifier = Modifier.graphicsLayer {
                    alpha = iconEntrance.value
                    val s = 0.88f + 0.12f * iconEntrance.value
                    scaleX = s
                    scaleY = s
                    translationY = (1f - iconEntrance.value) * 18.dp.toPx()
                },
            )

            Spacer(modifier = Modifier.height(if (compactHeight) 16.dp else 28.dp))

            OnboardingTypewriterGreeting(
                greetings = greetings,
                modifier = Modifier.fillMaxWidth(),
                config = typewriterConfig,
                initialDelayMs = 400L,
                isPlaying = animate,
            )

            Spacer(modifier = Modifier.height(if (compactHeight) 8.dp else 14.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = brandEntrance.value
                        translationY = (1f - brandEntrance.value) * 14.dp.toPx()
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BasicText(
                    text = stringResource(R.string.app_name),
                    style = TextStyle(
                        color = titleColor,
                        fontSize = if (compactHeight) 22.sp else 26.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    ),
                )
                Spacer(modifier = Modifier.height(if (compactHeight) 6.dp else 8.dp))
                BasicText(
                    text = stringResource(R.string.welcome_subtitle),
                    style = TextStyle(
                        color = subtitleColor,
                        fontSize = if (compactHeight) 13.5.sp else 15.sp,
                        lineHeight = if (compactHeight) 19.sp else 22.sp,
                        textAlign = TextAlign.Center,
                    ),
                )
            }
        }

        Spacer(modifier = Modifier.fillMaxWidth().height(heroButtonSpacer))
    }
}
