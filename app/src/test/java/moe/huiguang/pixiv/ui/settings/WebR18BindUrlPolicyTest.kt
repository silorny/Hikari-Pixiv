/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebR18BindUrlPolicyTest {

    @Test
    fun `allows official Pixiv HTTPS login and web hosts`() {
        assertTrue(isAllowedPixivWebLoginUrl("https://accounts.pixiv.net/login?lang=zh"))
        assertTrue(isAllowedPixivWebLoginUrl("https://www.pixiv.net/"))
        assertTrue(isAllowedPixivWebLoginUrl("https://pixiv.net/"))
        assertTrue(isAllowedPixivWebLoginUrl("https://touch.pixiv.net/"))
        assertTrue(isAllowedPixivWebLoginUrl("https://oauth.secure.pixiv.net/auth/token"))
        assertTrue(isAllowedPixivWebLoginUrl("https://ACCOUNTS.PIXIV.NET./login"))
    }

    @Test
    fun `allows captcha and federated IdP hosts used by Pixiv login`() {
        assertTrue(isAllowedPixivWebLoginUrl("https://www.recaptcha.net/recaptcha/api2/anchor"))
        assertTrue(isAllowedPixivWebLoginUrl("https://recaptcha.net/recaptcha/api.js"))
        assertTrue(isAllowedPixivWebLoginUrl("https://www.google.com/recaptcha/api2/reload"))
        assertTrue(isAllowedPixivWebLoginUrl("https://google.com/recaptcha/enterprise.js"))
        assertTrue(isAllowedPixivWebLoginUrl("https://www.gstatic.com/recaptcha/releases/abc/styles.css"))
        assertTrue(isAllowedPixivWebLoginUrl("https://challenges.cloudflare.com/turnstile/v0/api.js"))
        assertTrue(isAllowedPixivWebLoginUrl("https://js.hcaptcha.com/1/api.js"))
        assertTrue(isAllowedPixivWebLoginUrl("https://hcaptcha.com/1/api.js"))
        assertTrue(isAllowedPixivWebLoginUrl("https://accounts.google.com/o/oauth2/v2/auth"))
        assertTrue(isAllowedPixivWebLoginUrl("https://appleid.apple.com/auth/authorize"))
    }

    @Test
    fun `rejects non-HTTPS schemes and malformed inputs`() {
        assertFalse(isAllowedPixivWebLoginUrl(null))
        assertFalse(isAllowedPixivWebLoginUrl(""))
        assertFalse(isAllowedPixivWebLoginUrl("   "))
        assertFalse(isAllowedPixivWebLoginUrl("http://accounts.pixiv.net/login"))
        assertFalse(isAllowedPixivWebLoginUrl("file:///data/data/moe.huiguang.pixiv/shared_prefs/a.xml"))
        assertFalse(isAllowedPixivWebLoginUrl("content://com.android.providers.media/external/images"))
        assertFalse(isAllowedPixivWebLoginUrl("javascript:alert(1)"))
        assertFalse(isAllowedPixivWebLoginUrl("intent://accounts.pixiv.net/#Intent;scheme=https;end"))
        assertFalse(isAllowedPixivWebLoginUrl("data:text/html,<script>alert(1)</script>"))
        assertFalse(isAllowedPixivWebLoginUrl("about:blank"))
        assertFalse(isAllowedPixivWebLoginUrl("not a valid url"))
    }

    @Test
    fun `rejects userinfo spoofs suffix spoofs and non-allowlisted hosts`() {
        assertFalse(isAllowedPixivWebLoginUrl("https://user:pass@accounts.pixiv.net/login"))
        assertFalse(isAllowedPixivWebLoginUrl("https://accounts.pixiv.net@evil.example/login"))
        assertFalse(isAllowedPixivWebLoginUrl("https://accounts.pixiv.net.evil.com/login"))
        assertFalse(isAllowedPixivWebLoginUrl("https://fakepixiv.net/login"))
        assertFalse(isAllowedPixivWebLoginUrl("https://www.google.com/search?q=pixiv"))
        assertFalse(isAllowedPixivWebLoginUrl("https://www.google.com/"))
        assertFalse(isAllowedPixivWebLoginUrl("https://evil.example/"))
        assertFalse(isAllowedPixivWebLoginUrl("https://evil.recaptcha.net.attacker.com/"))
    }
}
