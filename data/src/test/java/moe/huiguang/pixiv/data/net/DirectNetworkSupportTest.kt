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
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectNetworkSupportTest {

    @Test
    fun `DirectDohProvider fromKey maps known keys and falls back to DNSPOD`() {
        assertEquals(DirectDohProvider.DNSPOD, DirectDohProvider.fromKey("dnspod"))
        assertEquals(DirectDohProvider.CLOUDFLARE_IP, DirectDohProvider.fromKey("cloudflare_ip"))
        assertEquals(DirectDohProvider.DNS_SB, DirectDohProvider.fromKey("dns_sb"))
        assertEquals(DirectDohProvider.ALIDNS, DirectDohProvider.fromKey("alidns"))
        assertEquals(DirectDohProvider.CUSTOM, DirectDohProvider.fromKey("custom"))
        assertEquals(DirectDohProvider.DNSPOD, DirectDohProvider.fromKey("unknown"))
        assertEquals(DirectDohProvider.DNSPOD, DirectDohProvider.fromKey(null))
        assertEquals(DirectDohProvider.DNSPOD, DirectDohProvider.fromKey(""))
        assertEquals(DirectDohProvider.DNSPOD, DirectNetworkConfig().dohProvider)
    }

    @Test
    fun `normalizeMirrorHost accepts valid bare or https hosts and rejects invalid inputs`() {
        assertNull(DirectNetworkConfig.normalizeMirrorHost(""))
        assertNull(DirectNetworkConfig.normalizeMirrorHost("   "))
        assertEquals("i.pixiv.re", DirectNetworkConfig.normalizeMirrorHost("i.pixiv.re"))
        assertEquals("i.pixiv.cat", DirectNetworkConfig.normalizeMirrorHost("  HTTPS://I.PIXIV.CAT./  "))
        assertEquals("img.example.org", DirectNetworkConfig.normalizeMirrorHost("https://img.example.org/"))

        assertNull(DirectNetworkConfig.normalizeMirrorHost("http://i.pixiv.re"))
        assertNull(DirectNetworkConfig.normalizeMirrorHost("ftp://i.pixiv.re"))
        assertNull(DirectNetworkConfig.normalizeMirrorHost("https://i.pixiv.re/path"))
        assertNull(DirectNetworkConfig.normalizeMirrorHost("i.pixiv.re/img/1.jpg"))
        assertNull(DirectNetworkConfig.normalizeMirrorHost("i.pixiv.re?foo=1"))
        assertNull(DirectNetworkConfig.normalizeMirrorHost("i.pixiv.re#frag"))
        assertNull(DirectNetworkConfig.normalizeMirrorHost("user@i.pixiv.re"))
        assertNull(DirectNetworkConfig.normalizeMirrorHost("i.pixiv.re:8443"))
        assertNull(DirectNetworkConfig.normalizeMirrorHost("i pixiv.re"))
        assertNull(DirectNetworkConfig.normalizeMirrorHost("localhost"))
        assertNull(DirectNetworkConfig.normalizeMirrorHost("sub.localhost"))
        assertNull(DirectNetworkConfig.normalizeMirrorHost("1.2.3.4"))
        assertNull(DirectNetworkConfig.normalizeMirrorHost("::1"))
        assertNull(DirectNetworkConfig.normalizeMirrorHost("singlelabel"))
    }

    @Test
    fun `normalizeCustomDohUrl validates https URL without credentials`() {
        assertNull(DirectNetworkConfig.normalizeCustomDohUrl(""))
        assertNull(DirectNetworkConfig.normalizeCustomDohUrl("   "))
        assertEquals(
            "https://dns.example.com/dns-query",
            DirectNetworkConfig.normalizeCustomDohUrl("  https://dns.example.com/dns-query  "),
        )
        assertEquals(
            "https://1.1.1.1/dns-query",
            DirectNetworkConfig.normalizeCustomDohUrl("https://1.1.1.1/dns-query"),
        )

        assertNull(DirectNetworkConfig.normalizeCustomDohUrl("http://dns.example.com/dns-query"))
        assertNull(DirectNetworkConfig.normalizeCustomDohUrl("https://user:pass@dns.example.com/dns-query"))
        assertNull(DirectNetworkConfig.normalizeCustomDohUrl("https://user@dns.example.com/dns-query"))
        assertNull(DirectNetworkConfig.normalizeCustomDohUrl("not a url"))
    }

    @Test
    fun `parsedCustomHosts parses hosts-file and equals syntax and skips invalid entries`() {
        val raw = """
            # full-line comment

            210.140.139.137 app-api.pixiv.net WWW.PIXIV.NET. # inline comment
            210.140.139.138 app-api.pixiv.net
            i.pximg.net=210.140.92.142, 210.140.92.143, bad-ip, 210.140.92.142
            oauth.secure.pixiv.net=2001:db8::1
            invalid_line_without_host
            999.999.999.999 www.pixiv.net
            210.140.139.137 not_a_domain
            badhost=210.140.139.137
            empty.example.com=nope
        """.trimIndent()

        val parsed = DirectNetworkConfig(customHostsRaw = raw).parsedCustomHosts
        assertEquals(listOf("210.140.139.137", "210.140.139.138"), parsed["app-api.pixiv.net"])
        assertEquals(listOf("210.140.139.137"), parsed["www.pixiv.net"])
        assertEquals(listOf("210.140.92.142", "210.140.92.143"), parsed["i.pximg.net"])
        assertEquals(listOf("2001:db8::1"), parsed["oauth.secure.pixiv.net"])
        assertNull(parsed["not_a_domain"])
        assertNull(parsed["badhost"])
        assertNull(parsed["empty.example.com"])
    }

    @Test
    fun `isDirectTargetHost and isImageMirrorSourceHost match expected domains`() {
        assertTrue(DirectNetworkSupport.isDirectTargetHost("app-api.pixiv.net"))
        assertTrue(DirectNetworkSupport.isDirectTargetHost("OAUTH.SECURE.PIXIV.NET."))
        assertTrue(DirectNetworkSupport.isDirectTargetHost("www.pixiv.net"))
        assertTrue(DirectNetworkSupport.isDirectTargetHost("pixiv.net"))
        assertTrue(DirectNetworkSupport.isDirectTargetHost("touch.pixiv.net"))
        assertTrue(DirectNetworkSupport.isDirectTargetHost("i.pximg.net"))
        assertTrue(DirectNetworkSupport.isDirectTargetHost("s.pximg.net"))
        assertTrue(DirectNetworkSupport.isDirectTargetHost("www.pixivision.net"))
        assertTrue(DirectNetworkSupport.isDirectTargetHost("pixivision.net"))
        assertFalse(DirectNetworkSupport.isDirectTargetHost("example.com"))
        assertFalse(DirectNetworkSupport.isDirectTargetHost("pixiv.net.evil.com"))

        assertTrue(DirectNetworkSupport.isImageMirrorSourceHost("i.pximg.net"))
        assertTrue(DirectNetworkSupport.isImageMirrorSourceHost("S.PXIMG.NET."))
        assertFalse(DirectNetworkSupport.isImageMirrorSourceHost("app-api.pixiv.net"))
        assertFalse(DirectNetworkSupport.isImageMirrorSourceHost("www.pixiv.net"))

        assertTrue(DirectNetworkSupport.isEchTargetHost("app-api.pixiv.net"))
        assertTrue(DirectNetworkSupport.isEchTargetHost("oauth.secure.pixiv.net"))
        assertTrue(DirectNetworkSupport.isEchTargetHost("www.pixiv.net"))
        assertTrue(DirectNetworkSupport.isEchTargetHost("touch.pixiv.net"))
        assertTrue(DirectNetworkSupport.isEchTargetHost("accounts.pixiv.net"))
        assertFalse(DirectNetworkSupport.isEchTargetHost("i.pximg.net"))
        assertFalse(DirectNetworkSupport.isEchTargetHost("pixiv.net"))
        assertFalse(DirectNetworkSupport.isEchTargetHost("www.pixivision.net"))

        assertTrue(DirectNetworkSupport.isEmptySniTargetHost("i.pximg.net"))
        assertTrue(DirectNetworkSupport.isEmptySniTargetHost("s.pximg.net"))
        assertTrue(DirectNetworkSupport.isEmptySniTargetHost("pixiv.net"))
        assertFalse(DirectNetworkSupport.isEmptySniTargetHost("app-api.pixiv.net"))
        assertFalse(DirectNetworkSupport.isEmptySniTargetHost("www.pixivision.net"))
    }

    @Test
    fun `parseDohEchConfigBase64 extracts ECH bytes and TTL from HTTPS record`() {
        val sample = """
            {"Status":0,"TC":false,"RD":true,"RA":true,"AD":false,"CD":false,"Question":{"name":"cloudflare-ech.com.","type":65},"Answer":[{"name":"cloudflare-ech.com.","TTL":57,"type":65,"data":"1 . alpn=\"h3,h2\" ipv4hint=\"104.18.10.118,104.18.11.118\" ech=\"AEX+DQBBEwAgACACuLSr7NAk+b4UvGIPoDRjY+SxXT18fuFMOzHjqPN4fwAEAAEAAQASY2xvdWRmbGFyZS1lY2guY29tAAA=\" ipv6hint=\"2606:4700::6812:a76,2606:4700::6812:b76\""}]}
        """.trimIndent()

        val (bytes, ttl) = DirectNetworkSupport.parseDohEchConfigBase64(sample)
        assertNotNull(bytes)
        assertTrue(bytes!!.isNotEmpty())
        assertEquals(57L, ttl)

        val (missing, missingTtl) = DirectNetworkSupport.parseDohEchConfigBase64(
            """{"Status":0,"Answer":[{"name":"example.com.","TTL":120,"type":1,"data":"1.2.3.4"}]}""",
        )
        assertNull(missing)
        assertEquals(0L, missingTtl)
    }

    @Test
    fun `isPoisonedOrBogonIp filters bogon and poisoned addresses while allowing Pixiv IPs`() {
        assertFalse(DirectNetworkSupport.isPoisonedOrBogonIp("210.140.139.137"))
        assertFalse(DirectNetworkSupport.isPoisonedOrBogonIp("210.140.92.142"))
        assertFalse(DirectNetworkSupport.isPoisonedOrBogonIp("1.0.0.1"))

        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("not-an-ip"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("0.0.0.0"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("10.0.0.1"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("100.64.0.1"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("127.0.0.1"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("169.254.1.1"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("172.16.0.1"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("192.168.1.1"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("198.18.0.1"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("203.0.113.5"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("224.0.0.1"))

        // Known GFW poisoned IPs
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("31.13.64.1"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("157.240.1.2"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("104.244.42.193"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("104.244.43.131"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("59.24.3.173"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("203.98.7.65"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("199.59.148.10"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("93.46.8.89"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("37.61.54.158"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("46.82.174.68"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("78.16.49.15"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("8.7.198.45"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("159.106.121.75"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("103.42.176.244"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("108.160.169.179"))

        // Bogon IPv6
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("::"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("::1"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("fc00::1"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("fd12::1"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("fe80::1"))
        assertTrue(DirectNetworkSupport.isPoisonedOrBogonIp("ff02::1"))
    }

    @Test
    fun `verifyPixivCertificateSans accepts Pixiv ecosystem SANs and rejects unrelated ones`() {
        assertTrue(DirectNetworkSupport.verifyPixivCertificateSans(listOf("*.pixiv.net")))
        assertTrue(DirectNetworkSupport.verifyPixivCertificateSans(listOf("  *.PXIMG.NET.  ")))
        assertTrue(DirectNetworkSupport.verifyPixivCertificateSans(listOf("pixiv.net")))
        assertTrue(DirectNetworkSupport.verifyPixivCertificateSans(listOf("*.secure.pixiv.net")))
        assertTrue(DirectNetworkSupport.verifyPixivCertificateSans(listOf("*.fanbox.cc")))
        assertTrue(DirectNetworkSupport.verifyPixivCertificateSans(listOf("*.pixivision.net")))
        assertTrue(DirectNetworkSupport.verifyPixivCertificateSans(listOf("booth.pm")))
        assertTrue(DirectNetworkSupport.verifyPixivCertificateSans(listOf("evil.com", "*.pixiv.org")))

        assertFalse(DirectNetworkSupport.verifyPixivCertificateSans(emptyList()))
        assertFalse(DirectNetworkSupport.verifyPixivCertificateSans(listOf("evil.com")))
        assertFalse(DirectNetworkSupport.verifyPixivCertificateSans(listOf("pixiv.net.evil.com")))
        assertFalse(DirectNetworkSupport.verifyPixivCertificateSans(listOf("*.pixiv.net.evil.com")))
        assertFalse(DirectNetworkSupport.verifyPixivCertificateSans(listOf("notpixiv.net")))
        assertFalse(DirectNetworkSupport.verifyPixivCertificateSans(listOf("*")))
        assertFalse(DirectNetworkSupport.verifyPixivCertificateSans(listOf("*.a*.pixiv.net")))
    }

    @Test
    fun `parseDohJsonAddresses keeps valid A records, ignores CNAME and AAAA, and filters poisoned IPs`() {
        val json = """
            {
              "Status": 0,
              "Answer": [
                {"name": "app-api.pixiv.net", "type": 5, "TTL": 60, "data": "edge.pixiv.net."},
                {"name": "app-api.pixiv.net", "type": 28, "TTL": 120, "data": "2001:db8::1"},
                {"name": "app-api.pixiv.net", "type": 1, "TTL": 30, "data": "31.13.64.5"},
                {"name": "app-api.pixiv.net", "type": 1, "TTL": 180, "data": "210.140.139.137"},
                {"name": "app-api.pixiv.net", "type": 1, "TTL": 120, "data": "210.140.139.138"},
                {"name": "app-api.pixiv.net", "type": 1, "TTL": 300, "data": "210.140.139.137"}
              ]
            }
        """.trimIndent()

        val (ips, ttl) = DirectNetworkSupport.parseDohJsonAddresses(json)
        assertEquals(listOf("210.140.139.137", "210.140.139.138"), ips)
        assertEquals(120L, ttl)

        val (emptyIps, emptyTtl) = DirectNetworkSupport.parseDohJsonAddresses("not json")
        assertTrue(emptyIps.isEmpty())
        assertEquals(0L, emptyTtl)
    }

    @Test
    fun `doh and ech candidate urls strictly respect selected provider without leaking to domestic resolvers`() {
        val support = DirectNetworkSupport { DirectNetworkConfig() }

        val cf = DirectNetworkConfig(dohProvider = DirectDohProvider.CLOUDFLARE_IP)
        val cfA = support.buildDohCandidateUrls(cf, "app-api.pixiv.net").map { it.host }
        val cfEch = support.buildEchDohCandidateUrls(cf).map { it.host }
        assertEquals(listOf("1.0.0.1"), cfA)
        assertEquals(listOf("1.0.0.1"), cfEch)

        val sb = DirectNetworkConfig(dohProvider = DirectDohProvider.DNS_SB)
        assertEquals(listOf("doh.dns.sb"), support.buildDohCandidateUrls(sb, "app-api.pixiv.net").map { it.host })
        assertEquals(listOf("doh.dns.sb"), support.buildEchDohCandidateUrls(sb).map { it.host })

        val ali = DirectNetworkConfig(dohProvider = DirectDohProvider.ALIDNS)
        assertEquals(listOf("223.5.5.5"), support.buildDohCandidateUrls(ali, "app-api.pixiv.net").map { it.host })
        assertEquals(listOf("223.5.5.5"), support.buildEchDohCandidateUrls(ali).map { it.host })

        val custom = DirectNetworkConfig(
            dohProvider = DirectDohProvider.CUSTOM,
            customDohUrl = "https://dns.example.org/dns-query",
        )
        assertEquals(listOf("dns.example.org"), support.buildDohCandidateUrls(custom, "i.pximg.net").map { it.host })
        assertEquals(listOf("dns.example.org"), support.buildEchDohCandidateUrls(custom).map { it.host })
    }

    @Test
    fun `dnspod uses dnspod endpoints for A records and falls back to alidns for ECH type 65`() {
        val support = DirectNetworkSupport { DirectNetworkConfig() }
        val dnspod = DirectNetworkConfig(dohProvider = DirectDohProvider.DNSPOD)
        assertEquals(
            listOf("1.12.12.12", "120.53.53.53"),
            support.buildDohCandidateUrls(dnspod, "app-api.pixiv.net").map { it.host },
        )
        assertEquals(
            listOf("1.12.12.12", "120.53.53.53", "223.5.5.5"),
            support.buildEchDohCandidateUrls(dnspod).map { it.host },
        )
    }

    @Test
    fun `imageMirrorInterceptor rewrites only pximg hosts when enabled and strips sensitive headers`() {
        var config = DirectNetworkConfig(enabled = false, imageMirrorHost = "i.pixiv.re")
        val support = DirectNetworkSupport { config }
        var captured: Request? = null
        val stubNetwork = Interceptor { chain ->
            captured = chain.request()
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("ok".toResponseBody("text/plain".toMediaType()))
                .build()
        }
        val client = OkHttpClient.Builder()
            .addInterceptor(support.imageMirrorInterceptor)
            .addInterceptor(stubNetwork)
            .build()

        fun exec(url: String): Request {
            captured = null
            val req = Request.Builder()
                .url(url)
                .header("Cookie", "PHPSESSID=secret")
                .header("Authorization", "Bearer tok")
                .header("X-Csrf-Token", "csrf")
                .header("Origin", "https://www.pixiv.net")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("App-OS", "android")
                .header("App-OS-Version", "14")
                .header("App-Version", "6.0.0")
                .header("Referer", "https://www.pixiv.net/")
                .header("Accept-Language", "zh-CN,zh;q=0.9")
                .build()
            client.newCall(req).execute().close()
            assertNotNull(captured)
            return captured!!
        }

        // Disabled -> unchanged
        val disabledReq = exec("https://i.pximg.net/img-original/test.jpg")
        assertEquals("i.pximg.net", disabledReq.url.host)
        assertEquals("PHPSESSID=secret", disabledReq.header("Cookie"))
        assertFalse(support.isAllowedImageMirrorHost("i.pixiv.re"))

        // Enabled without mirror -> unchanged
        config = DirectNetworkConfig(enabled = true, imageMirrorHost = "")
        val noMirrorReq = exec("https://i.pximg.net/img-original/test.jpg")
        assertEquals("i.pximg.net", noMirrorReq.url.host)
        assertEquals("Bearer tok", noMirrorReq.header("Authorization"))
        assertFalse(support.isAllowedImageMirrorHost("i.pixiv.re"))

        // Enabled with mirror -> pximg rewritten & sensitive headers stripped
        config = DirectNetworkConfig(enabled = true, imageMirrorHost = "i.pixiv.re")
        assertTrue(support.isAllowedImageMirrorHost("I.PIXIV.RE."))
        val mirroredReq = exec("https://i.pximg.net/img-original/test.jpg")
        assertEquals("i.pixiv.re", mirroredReq.url.host)
        assertEquals(443, mirroredReq.url.port)
        assertNull(mirroredReq.header("Cookie"))
        assertNull(mirroredReq.header("Authorization"))
        assertNull(mirroredReq.header("X-Csrf-Token"))
        assertNull(mirroredReq.header("Origin"))
        assertNull(mirroredReq.header("X-Requested-With"))
        assertNull(mirroredReq.header("App-OS"))
        assertNull(mirroredReq.header("App-OS-Version"))
        assertNull(mirroredReq.header("App-Version"))
        assertNull(mirroredReq.header("Referer"))
        assertNull(mirroredReq.header("Accept-Language"))

        // API host must never be rewritten
        val apiReq = exec("https://app-api.pixiv.net/v1/illust/detail")
        assertEquals("app-api.pixiv.net", apiReq.url.host)
        assertEquals("Bearer tok", apiReq.header("Authorization"))
    }

    @Test
    fun `DirectBypassDns returns exact custom host IP without network when enabled`() {
        var config = DirectNetworkConfig(
            enabled = true,
            customHostsRaw = "210.140.139.137 app-api.pixiv.net\n210.140.92.142 i.pximg.net",
        )
        val support = DirectNetworkSupport { config }

        val apiAddrs = support.dns.lookup("app-api.pixiv.net")
        assertEquals(listOf("210.140.139.137"), apiAddrs.map { it.hostAddress })

        val imgAddrs = support.dns.lookup("I.PXIMG.NET.")
        assertEquals(listOf("210.140.92.142"), imgAddrs.map { it.hostAddress })

        // Verify disabled state delegates to system DNS (numeric literal resolves cleanly offline).
        config = DirectNetworkConfig(enabled = false)
        val localAddrs = support.dns.lookup("127.0.0.1")
        assertEquals(listOf("127.0.0.1"), localAddrs.map { it.hostAddress })
    }

    @Test
    fun `autoYieldOnVpn defaults on and bypasses direct overrides when VPN is active`() {
        assertTrue(DirectNetworkConfig().autoYieldOnVpn)

        var vpnActive = true
        var config = DirectNetworkConfig(
            enabled = true,
            autoYieldOnVpn = true,
            imageMirrorHost = "i.pixiv.re",
        )
        val support = DirectNetworkSupport(
            configProvider = { config },
            isVpnActiveProvider = { vpnActive },
        )
        var captured: Request? = null
        val client = OkHttpClient.Builder()
            .addInterceptor(support.imageMirrorInterceptor)
            .addInterceptor { chain ->
                captured = chain.request()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("ok".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        // Active VPN + autoYieldOnVpn=true -> yields
        assertTrue(support.isYieldedToVpn())
        assertFalse(support.isEffectivelyEnabled())
        assertFalse(support.isAllowedImageMirrorHost("i.pixiv.re"))
        client.newCall(Request.Builder().url("https://i.pximg.net/test.jpg").build()).execute().close()
        assertEquals("i.pximg.net", captured?.url?.host)

        // Active VPN + autoYieldOnVpn=false -> stays enabled
        config = config.copy(autoYieldOnVpn = false)
        assertFalse(support.isYieldedToVpn())
        assertTrue(support.isEffectivelyEnabled())
        assertTrue(support.isAllowedImageMirrorHost("i.pixiv.re"))
        client.newCall(Request.Builder().url("https://i.pximg.net/test.jpg").build()).execute().close()
        assertEquals("i.pixiv.re", captured?.url?.host)

        // Inactive VPN + autoYieldOnVpn=true -> stays enabled
        config = config.copy(autoYieldOnVpn = true)
        vpnActive = false
        assertFalse(support.isYieldedToVpn())
        assertTrue(support.isEffectivelyEnabled())
    }
}
