/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.common

import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationProvider
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationTargetLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PixivisionTranslationPolicyTest {

    private fun enabledConfig(
        target: TranslationTargetLanguage = TranslationTargetLanguage.FOLLOW_APP,
        titleEngine: TranslationProvider = TranslationProvider.GOOGLE,
        captionEngine: TranslationProvider = TranslationProvider.GOOGLE,
        llmConfigured: Boolean = false,
    ) = TranslationConfig(
        provider = TranslationProvider.GOOGLE,
        targetLanguage = target,
        titleEngine = titleEngine,
        captionEngine = captionEngine,
        llmBaseUrl = if (llmConfigured) "https://api.example.com/v1" else "",
        llmApiKey = if (llmConfigured) "test-key" else "",
        llmModel = if (llmConfigured) "test-model" else "",
    )

    @Test
    fun `disabled when config is null or provider is off`() {
        assertFalse(isPixivisionTranslationEnabled("ar", null))
        assertFalse(isPixivisionTranslationEnabled("ar-SA", TranslationConfig(provider = TranslationProvider.OFF)))
        assertFalse(
            isPixivisionTranslationEnabled(
                "zh-CN",
                TranslationConfig(
                    provider = TranslationProvider.OFF,
                    targetLanguage = TranslationTargetLanguage.AR,
                ),
            ),
        )
    }

    @Test
    fun `disabled for native pixivision languages when following app locale`() {
        val cfg = enabledConfig(target = TranslationTargetLanguage.FOLLOW_APP)
        assertFalse(isPixivisionTranslationEnabled("zh-CN", cfg))
        assertFalse(isPixivisionTranslationEnabled("zh-HK", cfg))
        assertFalse(isPixivisionTranslationEnabled("en", cfg))
        assertFalse(isPixivisionTranslationEnabled("en-US", cfg))
        assertFalse(isPixivisionTranslationEnabled("ja", cfg))
    }

    @Test
    fun `enabled for arabic app locales regardless of explicit target language`() {
        assertTrue(isPixivisionTranslationEnabled("ar", enabledConfig(TranslationTargetLanguage.FOLLOW_APP)))
        assertTrue(isPixivisionTranslationEnabled("ar-SA", enabledConfig(TranslationTargetLanguage.AR)))
        assertTrue(isPixivisionTranslationEnabled("ar-EG", enabledConfig(TranslationTargetLanguage.ZH_CN)))
    }

    @Test
    fun `enabled for non-arabic app locale when target language is arabic`() {
        val cfg = enabledConfig(target = TranslationTargetLanguage.AR)
        assertTrue(isPixivisionTranslationEnabled("zh-CN", cfg))
        assertTrue(isPixivisionTranslationEnabled("en", cfg))
    }

    @Test
    fun `title config returns null when null or disabled`() {
        assertNull(pixivisionTitleTranslationConfig(null))
        assertNull(pixivisionTitleTranslationConfig(TranslationConfig(provider = TranslationProvider.OFF)))
    }

    @Test
    fun `title config preserves active title engine`() {
        val googleCfg = enabledConfig(
            titleEngine = TranslationProvider.GOOGLE,
            captionEngine = TranslationProvider.OFF,
        )
        assertEquals(
            TranslationProvider.GOOGLE,
            pixivisionTitleTranslationConfig(googleCfg)?.resolveProvider(TranslationScope.TITLE),
        )

        val llmCfg = enabledConfig(
            titleEngine = TranslationProvider.CUSTOM_LLM,
            captionEngine = TranslationProvider.GOOGLE,
            llmConfigured = true,
        )
        assertEquals(
            TranslationProvider.CUSTOM_LLM,
            pixivisionTitleTranslationConfig(llmCfg)?.resolveProvider(TranslationScope.TITLE),
        )
    }

    @Test
    fun `title config falls back to caption engine when title engine is off`() {
        val fallbackCfg = enabledConfig(
            titleEngine = TranslationProvider.OFF,
            captionEngine = TranslationProvider.GOOGLE,
        )
        assertEquals(
            TranslationProvider.GOOGLE,
            pixivisionTitleTranslationConfig(fallbackCfg)?.resolveProvider(TranslationScope.TITLE),
        )

        val bothOffCfg = enabledConfig(
            titleEngine = TranslationProvider.OFF,
            captionEngine = TranslationProvider.OFF,
        )
        assertEquals(
            TranslationProvider.OFF,
            pixivisionTitleTranslationConfig(bothOffCfg)?.resolveProvider(TranslationScope.TITLE),
        )
    }
}
