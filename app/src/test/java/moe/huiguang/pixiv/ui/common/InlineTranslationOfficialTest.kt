/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.common

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import moe.huiguang.pixiv.data.model.OfficialTextTranslation
import moe.huiguang.pixiv.data.model.OfficialTranslationKind
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationProvider
import moe.huiguang.pixiv.data.net.TranslationService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InlineTranslationOfficialTest {

    private val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @Test
    fun manualOfficialTranslationIsActiveEvenWhenServiceIsOff() {
        val controller = InlineTranslationController(
            sourceText = "星屑の夜",
            service = null,
            config = TranslationConfig(provider = TranslationProvider.OFF),
            appLocaleTag = "zh-CN",
            scope = testScope,
            officialTranslation = OfficialTextTranslation("星尘之夜", OfficialTranslationKind.MANUAL),
        )
        assertTrue(controller.available)
        assertTrue(controller.hasOfficialTranslation)
        assertTrue(controller.isOfficialManual)
        assertTrue(controller.showingTranslated)
        assertEquals("星尘之夜", controller.translatedText)
        assertEquals(TranslationOrigin.PIXIV_MANUAL, controller.origin)

        controller.toggle()
        assertFalse(controller.showingTranslated)
        controller.toggle()
        assertTrue(controller.showingTranslated)
    }

    @Test
    fun autoOfficialTranslationPreferredWithoutCallingExternalService() {
        val controller = InlineTranslationController(
            sourceText = "こんばんは",
            service = TranslationService(),
            config = TranslationConfig(
                provider = TranslationProvider.GOOGLE,
                preferPixivOfficial = true,
                autoTranslate = false,
            ),
            appLocaleTag = "zh-CN",
            scope = testScope,
            officialTranslation = OfficialTextTranslation("晚上好", OfficialTranslationKind.AUTO),
        )
        assertTrue(controller.available)
        assertEquals(TranslationOrigin.PIXIV_AUTO, controller.origin)
        assertFalse(controller.showingTranslated)
        controller.toggle()
        assertTrue(controller.showingTranslated)
        assertEquals("晚上好", controller.translatedText)
        assertFalse(controller.loading)
    }

    @Test
    fun autoOfficialTranslationIgnoredWhenPreferenceDisabled() {
        val cfg = TranslationConfig(
            provider = TranslationProvider.GOOGLE,
            preferPixivOfficial = false,
        )
        val usable = resolveUsableOfficialTranslation(
            sourceText = "こんばんは",
            official = OfficialTextTranslation("晚上好", OfficialTranslationKind.AUTO),
            config = cfg,
        )
        assertNull(usable)

        val manualStillUsable = resolveUsableOfficialTranslation(
            sourceText = "こんばんは",
            official = OfficialTextTranslation("晚上好", OfficialTranslationKind.MANUAL),
            config = cfg,
        )
        assertEquals("晚上好", manualStillUsable?.text)
    }
}
