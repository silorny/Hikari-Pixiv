/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.reader

import kotlinx.coroutines.runBlocking
import moe.huiguang.pixiv.data.model.NovelBlock
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationProvider
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.net.TranslationTargetLanguage
import moe.huiguang.pixiv.data.text.NovelLanguage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NovelTranslationControllerTest {
    @Test
    fun chineseTargetsLeaveChineseTextToTheScriptMenu() = runBlocking {
        for (target in listOf(TranslationTargetLanguage.ZH_CN, TranslationTargetLanguage.ZH_TW, TranslationTargetLanguage.FOLLOW_APP)) {
            val controller = NovelTranslationController(
                title = "A title",
                sourceBlocks = listOf(NovelBlock.Paragraph("简体中文和繁體中文。", first = true)),
                novelLanguage = NovelLanguage.CHINESE,
                service = TranslationService(),
                config = TranslationConfig(provider = TranslationProvider.GOOGLE, targetLanguage = target, autoTranslate = true),
                appLocaleTag = "zh-HK",
                scope = this,
            )
            controller.triggerAutoTranslateIfNeeded(0)
            assertFalse(controller.available)
            assertFalse(controller.translating)
            assertTrue(controller.mode == NovelTranslationMode.OFF)
            controller.dispose()
        }
    }

    @Test
    fun stoppedTranslationRequiresExplicitResume() = runBlocking {
        val controller = NovelTranslationController(
            title = "",
            sourceBlocks = listOf(NovelBlock.Paragraph("これはテストです。", first = true)),
            novelLanguage = NovelLanguage.JAPANESE,
            service = TranslationService(),
            config = TranslationConfig(provider = TranslationProvider.GOOGLE, autoTranslate = true),
            appLocaleTag = "zh-CN",
            scope = this,
        )
        try {
            controller.triggerAutoTranslateIfNeeded(0)
            assertTrue(controller.translating)
            controller.cancel()
            for (mode in listOf(NovelTranslationMode.BILINGUAL, NovelTranslationMode.OFF, NovelTranslationMode.TRANSLATED)) {
                controller.setMode(mode)
                controller.triggerAutoTranslateIfNeeded(0)
                assertFalse(controller.translating)
                assertTrue(controller.canStart)
            }
            controller.retry(0)
            assertTrue(controller.translating)
            assertFalse(controller.canStart)
        } finally {
            // Cancel before yielding to the worker: this test never sends a network request.
            controller.dispose()
        }
    }
}
