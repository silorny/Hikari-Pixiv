/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.onboarding

import androidx.compose.ui.unit.dp
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingAnimationsTest {

    @Test
    fun splitGraphemeClustersHandlesEmptyCjkAsciiCombiningAndEmoji() {
        assertEquals(emptyList<String>(), splitGraphemeClusters(""))
        assertEquals(listOf("你", "好"), splitGraphemeClusters("你好"))
        assertEquals(listOf("H", "e", "l", "l", "o"), splitGraphemeClusters("Hello"))
        assertEquals(listOf("e\u0301", "x"), splitGraphemeClusters("e\u0301x"))

        // Desktop JDK 17 java.text.BreakIterator keeps surrogate pairs intact (Android ICU also groups modifiers).
        val emojiClusters = splitGraphemeClusters("A👋B")
        assertEquals(listOf("A", "👋", "B"), emojiClusters)
        val skinToneRoundTrip = splitGraphemeClusters("A👋🏽B")
        assertEquals("A👋🏽B", skinToneRoundTrip.joinToString(""))
        assertEquals("A", skinToneRoundTrip.first())
        assertEquals("B", skinToneRoundTrip.last())
    }

    @Test
    fun resolveOnboardingGreetingsPrioritizesLocaleAndAvoidsBrokenArabic() {
        val zh = resolveOnboardingGreetings("zh-CN")
        assertEquals("你好", zh.first())
        assertEquals(zh.size, zh.distinct().size)

        val ja = resolveOnboardingGreetings("ja-JP")
        assertEquals("こんにちは", ja.first())
        assertEquals(ja.size, ja.distinct().size)

        val en = resolveOnboardingGreetings("en-US")
        assertEquals("Hello", en.first())
        assertEquals(en.size, en.distinct().size)

        val ar = resolveOnboardingGreetings("ar")
        assertEquals("Hello", ar.first())
        assertFalse(ar.any { greeting -> greeting.any { ch -> ch in '\u0600'..'\u06FF' } })
    }

    @Test
    fun computeOnboardingMorphMetricsMatchesFactoryKeyframesAndClamps() {
        val config = OnboardingFluidButtonConfig()

        val start = computeOnboardingMorphMetrics(0f, config)
        assertEquals(255f, start.width.value, 0.01f)
        assertEquals(255f, start.height.value, 0.01f)
        assertEquals(140f, start.riseOffset.value, 0.01f)

        val overshoot = computeOnboardingMorphMetrics(2f / 3f, config)
        assertEquals(200f, overshoot.width.value, 0.05f)
        assertEquals(95f, overshoot.height.value, 0.05f)
        assertEquals(24f, overshoot.riseOffset.value, 0.05f)

        val end = computeOnboardingMorphMetrics(1f, config)
        assertEquals(160f, end.width.value, 0.01f)
        assertEquals(80f, end.height.value, 0.01f)
        assertEquals(0f, end.riseOffset.value, 0.01f)

        assertEquals(start, computeOnboardingMorphMetrics(-0.5f, config))
        assertEquals(end, computeOnboardingMorphMetrics(1.5f, config))

        val scaled = config.scaled(0.8f)
        assertEquals(204.dp.value, scaled.startCircleSize.value, 0.01f)
        assertEquals(128.dp.value, scaled.finalWidth.value, 0.01f)
    }

    @Test
    fun generateSeamlessFluidNoisePixelsMatchesChannelRangesAndWrapsSmoothly() {
        val size = 64
        val pixels = generateSeamlessFluidNoisePixels(size = size, seed = 170300)
        assertEquals(size * size, pixels.size)

        var maxHorizontalDiff = 0
        var maxVerticalDiff = 0
        for (y in 0 until size) {
            for (x in 0 until size) {
                val argb = pixels[y * size + x]
                val a = (argb ushr 24) and 0xFF
                val r = (argb ushr 16) and 0xFF
                val g = (argb ushr 8) and 0xFF
                val b = argb and 0xFF
                assertEquals(0xFF, a)
                assertTrue("R=$r out of [8..145]", r in 8..145)
                assertTrue("G=$g out of [29..232]", g in 29..232)
                assertEquals(3, b)
            }
            val left = pixels[y * size]
            val right = pixels[y * size + size - 1]
            maxHorizontalDiff = maxOf(
                maxHorizontalDiff,
                abs(((left ushr 16) and 0xFF) - ((right ushr 16) and 0xFF)),
                abs(((left ushr 8) and 0xFF) - ((right ushr 8) and 0xFF)),
            )
        }
        for (x in 0 until size) {
            val top = pixels[x]
            val bottom = pixels[(size - 1) * size + x]
            maxVerticalDiff = maxOf(
                maxVerticalDiff,
                abs(((top ushr 16) and 0xFF) - ((bottom ushr 16) and 0xFF)),
                abs(((top ushr 8) and 0xFF) - ((bottom ushr 8) and 0xFF)),
            )
        }

        // Periodic FBM guarantees adjacent wrapped edges vary gently without hard seams.
        assertTrue("Horizontal edge seam too large: $maxHorizontalDiff", maxHorizontalDiff <= 45)
        assertTrue("Vertical edge seam too large: $maxVerticalDiff", maxVerticalDiff <= 45)
    }

    @Test
    fun onboardingStepOrderAndFlagsMatchEightStepFlow() {
        val expectedOrder = listOf(
            OnboardingStep.Welcome,
            OnboardingStep.Language,
            OnboardingStep.Consent,
            OnboardingStep.DirectNetwork,
            OnboardingStep.Preferences,
            OnboardingStep.WebDav,
            OnboardingStep.Account,
            OnboardingStep.Ready,
        )
        assertEquals(expectedOrder, OnboardingStep.entries)
        assertEquals(6, WIZARD_PROGRESS_STEPS)

        assertFalse(OnboardingStep.Welcome.isWizardStep)
        assertTrue(OnboardingStep.Language.isWizardStep)
        assertTrue(OnboardingStep.Consent.isWizardStep)
        assertTrue(OnboardingStep.DirectNetwork.isWizardStep)
        assertTrue(OnboardingStep.Preferences.isWizardStep)
        assertTrue(OnboardingStep.WebDav.isWizardStep)
        assertTrue(OnboardingStep.Account.isWizardStep)
        assertFalse(OnboardingStep.Ready.isWizardStep)

        assertFalse(OnboardingStep.Welcome.requiresConsent)
        assertFalse(OnboardingStep.Language.requiresConsent)
        assertFalse(OnboardingStep.Consent.requiresConsent)
        assertTrue(OnboardingStep.DirectNetwork.requiresConsent)
        assertTrue(OnboardingStep.Preferences.requiresConsent)
        assertTrue(OnboardingStep.WebDav.requiresConsent)
        assertTrue(OnboardingStep.Account.requiresConsent)
        assertTrue(OnboardingStep.Ready.requiresConsent)

        assertFalse(OnboardingStep.Welcome.isSkippable)
        assertFalse(OnboardingStep.Language.isSkippable)
        assertFalse(OnboardingStep.Consent.isSkippable)
        assertTrue(OnboardingStep.DirectNetwork.isSkippable)
        assertTrue(OnboardingStep.Preferences.isSkippable)
        assertTrue(OnboardingStep.WebDav.isSkippable)
        assertFalse(OnboardingStep.Account.isSkippable)
        assertFalse(OnboardingStep.Ready.isSkippable)
    }

    @Test
    fun complianceGateBlocksSteppingPastConsentBeforeAcceptance() {
        val welcome = OnboardingFlowState()
        val language = advanceOnboardingStep(welcome)
        assertEquals(OnboardingStep.Language, language.step)
        val consentUnaccepted = advanceOnboardingStep(language)
        assertEquals(OnboardingStep.Consent, consentUnaccepted.step)
        assertEquals(consentUnaccepted, advanceOnboardingStep(consentUnaccepted))

        for (protectedStep in listOf(
            OnboardingStep.DirectNetwork,
            OnboardingStep.Preferences,
            OnboardingStep.WebDav,
            OnboardingStep.Account,
            OnboardingStep.Ready,
        )) {
            assertFalse(canEnterOnboardingStep(protectedStep, consentAccepted = false))
            assertEquals(consentUnaccepted, transitionOnboardingStep(consentUnaccepted, protectedStep))
            assertTrue(canEnterOnboardingStep(protectedStep, consentAccepted = true))
        }
    }

    @Test
    fun acceptConsentOnlyGrantsFromConsentStep() {
        val welcome = OnboardingFlowState(step = OnboardingStep.Welcome, consentAccepted = false)
        assertEquals(welcome, acceptConsentAndAdvance(welcome))

        val language = OnboardingFlowState(step = OnboardingStep.Language, consentAccepted = false)
        assertEquals(language, acceptConsentAndAdvance(language))

        val consent = OnboardingFlowState(step = OnboardingStep.Consent, consentAccepted = false)
        val granted = acceptConsentAndAdvance(consent)
        assertEquals(OnboardingStep.DirectNetwork, granted.step)
        assertTrue(granted.consentAccepted)

        val prefs = OnboardingFlowState(step = OnboardingStep.Preferences, consentAccepted = true)
        assertEquals(prefs, acceptConsentAndAdvance(prefs))
    }

    @Test
    fun skipRetreatAndCompletionGateBehaveStrictly() {
        val welcome = OnboardingFlowState(step = OnboardingStep.Welcome, consentAccepted = false)
        assertEquals(welcome, skipOnboardingStep(welcome))
        assertEquals(welcome, retreatOnboardingStep(welcome))
        assertFalse(canCompleteOnboarding(welcome))

        val language = advanceOnboardingStep(welcome)
        assertEquals(language, skipOnboardingStep(language))
        assertEquals(welcome, retreatOnboardingStep(language))
        assertFalse(canCompleteOnboarding(language))

        val consent = advanceOnboardingStep(language)
        assertEquals(consent, skipOnboardingStep(consent))
        assertEquals(language, retreatOnboardingStep(consent))
        assertFalse(canCompleteOnboarding(consent))

        val direct = acceptConsentAndAdvance(consent)
        val prefs = skipOnboardingStep(direct)
        assertEquals(OnboardingStep.Preferences, prefs.step)
        assertTrue(prefs.consentAccepted)
        assertFalse(canCompleteOnboarding(prefs))

        val webDav = skipOnboardingStep(prefs)
        assertEquals(OnboardingStep.WebDav, webDav.step)

        val account = skipOnboardingStep(webDav)
        assertEquals(OnboardingStep.Account, account.step)
        assertTrue(canCompleteOnboarding(account))
        assertEquals(account, skipOnboardingStep(account))

        val ready = advanceOnboardingStep(account)
        assertEquals(OnboardingStep.Ready, ready.step)
        assertTrue(canCompleteOnboarding(ready))
        assertEquals(ready, skipOnboardingStep(ready))
        assertEquals(ready, advanceOnboardingStep(ready))

        assertEquals(account, retreatOnboardingStep(ready))
        assertEquals(webDav, retreatOnboardingStep(account))
        assertFalse(canCompleteOnboarding(OnboardingFlowState(step = OnboardingStep.Account, consentAccepted = false)))
        assertFalse(canCompleteOnboarding(OnboardingFlowState(step = OnboardingStep.Ready, consentAccepted = false)))
    }
}
