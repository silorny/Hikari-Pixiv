/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class DirectNetworkIntegrationTest {

    @Test
    fun `enabled image mirror host is not treated as pixiv or cookie host`() {
        val config = DirectNetworkConfig(enabled = true, imageMirrorHost = "i.pixiv.re")
        val directNetwork = DirectNetworkSupport { config }
        val api = PixivApi(directNetwork = directNetwork)

        val mirrorRequest = Request.Builder()
            .url("https://i.pixiv.re/img-original/test.jpg")
            .build()

        assertFalse(api.isCookieAllowed(mirrorRequest))
        assertFalse(api.isAllowedPixivHost(mirrorRequest))
        assertTrue(directNetwork.isAllowedImageMirrorHost("i.pixiv.re"))
        assertFalse(directNetwork.isAllowedImageMirrorHost("evil.example.com"))
    }

    @Test
    fun `disabled config rejects configured image mirror host`() {
        val config = DirectNetworkConfig(enabled = false, imageMirrorHost = "i.pixiv.re")
        val directNetwork = DirectNetworkSupport { config }

        assertFalse(directNetwork.isAllowedImageMirrorHost("i.pixiv.re"))
    }

    @Test
    fun `hot config change updates allowed mirror host and evictConnections succeeds`() {
        var config = DirectNetworkConfig(enabled = false, imageMirrorHost = "i.pixiv.re")
        val directNetwork = DirectNetworkSupport { config }
        val oauthClient = PixivOAuthClient(directNetwork = directNetwork)
        val api = PixivApi(oauthClient = oauthClient, directNetwork = directNetwork)

        assertFalse(directNetwork.isAllowedImageMirrorHost("i.pixiv.re"))

        config = DirectNetworkConfig(enabled = true, imageMirrorHost = "i.pixiv.re")
        assertTrue(directNetwork.isAllowedImageMirrorHost("i.pixiv.re"))

        config = DirectNetworkConfig(enabled = true, imageMirrorHost = "i.pixiv.cat")
        assertFalse(directNetwork.isAllowedImageMirrorHost("i.pixiv.re"))
        assertTrue(directNetwork.isAllowedImageMirrorHost("i.pixiv.cat"))

        directNetwork.clearDnsCache()
        api.evictConnections()
        oauthClient.evictConnections()
    }

    @Test
    fun `PixivOAuthClient applies directNetwork without image mirror interceptor`() {
        val directNetwork = DirectNetworkSupport {
            DirectNetworkConfig(enabled = true, imageMirrorHost = "i.pixiv.re")
        }
        val oauthClient = PixivOAuthClient(directNetwork = directNetwork)

        assertSame(directNetwork.dns, oauthClient.httpClient.dns)
        assertSame(directNetwork.hostnameVerifier, oauthClient.httpClient.hostnameVerifier)
        assertFalse(oauthClient.httpClient.interceptors.contains(directNetwork.imageMirrorInterceptor))
        assertFalse(oauthClient.httpClient.followRedirects)
        assertFalse(oauthClient.httpClient.followSslRedirects)
        oauthClient.evictConnections()
    }

    @Test
    fun `PixivApi client installs directNetwork and image mirror interceptor`() {
        val directNetwork = DirectNetworkSupport {
            DirectNetworkConfig(enabled = true, imageMirrorHost = "i.pixiv.re")
        }
        val api = PixivApi(directNetwork = directNetwork)

        assertSame(directNetwork.dns, api.client.dns)
        assertSame(directNetwork.hostnameVerifier, api.client.hostnameVerifier)
        assertTrue(api.client.interceptors.contains(directNetwork.imageMirrorInterceptor))
    }

    @Test
    fun `PixivApi network interceptor blocks non-official hosts even when mirror is enabled`() {
        var config = DirectNetworkConfig(enabled = true, imageMirrorHost = "i.pixiv.re")
        val directNetwork = DirectNetworkSupport { config }
        val api = PixivApi(directNetwork = directNetwork)
        val harness = OkHttpClient.Builder()
            .addInterceptor(api.client.networkInterceptors.first())
            .addInterceptor(stubOkInterceptor())
            .build()

        val evilRequest = Request.Builder()
            .url("https://evil.example.com/foo")
            .build()
        try {
            harness.newCall(evilRequest).execute().close()
            fail("Expected IOException for blocked non-official host")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("evil.example.com"))
        }

        val cleartextMirrorRequest = Request.Builder()
            .url("http://i.pixiv.re/img-original/test.jpg")
            .build()
        try {
            harness.newCall(cleartextMirrorRequest).execute().close()
            fail("Expected IOException for cleartext HTTP request")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("cleartext", ignoreCase = true))
        }

        config = DirectNetworkConfig(enabled = false, imageMirrorHost = "i.pixiv.re")
        val disabledMirrorRequest = Request.Builder()
            .url("https://i.pixiv.re/img-original/test.jpg")
            .build()
        try {
            harness.newCall(disabledMirrorRequest).execute().close()
            fail("Expected IOException when mirror host is disabled")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("i.pixiv.re"))
        }
    }

    @Test
    fun `PixivApi network interceptor allows enabled mirror host and strips sensitive headers`() {
        val directNetwork = DirectNetworkSupport {
            DirectNetworkConfig(enabled = true, imageMirrorHost = "i.pixiv.re")
        }
        val api = PixivApi(
            cookieProvider = { "PHPSESSID=secret-session" },
            directNetwork = directNetwork,
        )
        var captured: Request? = null
        val harness = OkHttpClient.Builder()
            .addInterceptor(api.client.networkInterceptors.first())
            .addInterceptor(stubOkInterceptor { captured = it })
            .build()

        val request = Request.Builder()
            .url("https://i.pixiv.re/img-original/test.jpg")
            .header("Cookie", "PHPSESSID=secret-session")
            .header("Authorization", "Bearer secret-token")
            .header("Referer", "https://www.pixiv.net/")
            .header("Accept-Language", "zh-CN")
            .header("Origin", "https://www.pixiv.net")
            .header("X-Csrf-Token", "csrf-secret")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("App-OS", "android")
            .header("App-OS-Version", "14")
            .header("App-Version", "6.208.0")
            .header("User-Agent", "TestAgent/1.0")
            .build()

        harness.newCall(request).execute().use { response ->
            assertEquals(200, response.code)
        }

        val forwarded = captured
        assertNotNull(forwarded)
        assertEquals("i.pixiv.re", forwarded!!.url.host)
        assertNull(forwarded.header("Cookie"))
        assertNull(forwarded.header("Authorization"))
        assertNull(forwarded.header("Referer"))
        assertNull(forwarded.header("Accept-Language"))
        assertNull(forwarded.header("Origin"))
        assertNull(forwarded.header("X-Csrf-Token"))
        assertNull(forwarded.header("X-Requested-With"))
        assertNull(forwarded.header("App-OS"))
        assertNull(forwarded.header("App-OS-Version"))
        assertNull(forwarded.header("App-Version"))
        assertEquals("TestAgent/1.0", forwarded.header("User-Agent"))
    }

    private fun stubOkInterceptor(onRequest: (Request) -> Unit = {}): Interceptor = Interceptor { chain ->
        val req = chain.request()
        onRequest(req)
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body("ok".toResponseBody("text/plain".toMediaType()))
            .build()
    }
}
