/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import java.net.InetAddress
import okhttp3.Dns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalNetworkAddressTest {

    @Test
    fun `classifies RFC1918 link-local CGNAT multicast and broadcast IPv4 as local`() {
        val localUrls = listOf(
            "http://10.0.0.1:8080/v1",
            "http://10.255.255.254/v1",
            "http://172.16.0.1:11434/v1",
            "http://172.31.255.255:8080/v1",
            "http://192.168.50.5:8080/v1",
            "https://192.168.1.10:5006/dav",
            "http://169.254.10.20/v1",
            "http://100.64.0.1:8080/v1",
            "http://100.127.255.254/v1",
            "http://224.0.0.1/v1",
            "http://255.255.255.255/v1",
        )
        localUrls.forEach { url ->
            assertTrue("expected LAN URL: $url", LocalNetworkAddress.isLikelyLocalNetworkUrl(url))
        }
    }

    @Test
    fun `classifies IPv6 link-local ULA and IPv4-mapped private addresses accurately`() {
        assertTrue(LocalNetworkAddress.isLikelyLocalNetworkHost("fe80::1"))
        assertTrue(LocalNetworkAddress.isLikelyLocalNetworkHost("[fe80::abcd:1234]"))
        assertTrue(LocalNetworkAddress.isLikelyLocalNetworkHost("fc00::1"))
        assertTrue(LocalNetworkAddress.isLikelyLocalNetworkHost("fd12:3456:789a::1"))
        assertTrue(LocalNetworkAddress.isLikelyLocalNetworkHost("ff02::1"))
        assertTrue(
            LocalNetworkAddress.isLocalNetworkAddress(
                InetAddress.getByAddress(
                    byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, -1, -1, -64, -88, 50, 5), // ::ffff:192.168.50.5
                ),
            ),
        )
        assertFalse(
            LocalNetworkAddress.isLocalNetworkAddress(
                InetAddress.getByAddress(
                    byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, -1, -1, 127, 0, 0, 1), // ::ffff:127.0.0.1
                ),
            ),
        )
        assertFalse(LocalNetworkAddress.isLikelyLocalNetworkHost("2001:4860:4860::8888"))
    }

    @Test
    fun `classifies local suffixes and single-label hosts as local`() {
        assertTrue(LocalNetworkAddress.isLikelyLocalNetworkUrl("http://nas.local:8080/v1"))
        assertTrue(LocalNetworkAddress.isLikelyLocalNetworkUrl("http://router.lan/v1"))
        assertTrue(LocalNetworkAddress.isLikelyLocalNetworkUrl("https://llm.home.arpa/v1"))
        assertTrue(LocalNetworkAddress.isLikelyLocalNetworkUrl("https://srv.localdomain/v1"))
        assertTrue(LocalNetworkAddress.isLikelyLocalNetworkUrl("https://vllm.internal/v1"))
        assertTrue(LocalNetworkAddress.isLikelyLocalNetworkUrl("http://ollama:11434/v1"))
        assertTrue(LocalNetworkAddress.isLikelyLocalNetworkUrl("https://nas:5006/dav"))
    }

    @Test
    fun `excludes loopback and public endpoints`() {
        val nonLocalUrls = listOf(
            "http://127.0.0.1:8080/v1",
            "http://127.0.1.1:8080/v1",
            "http://localhost:11434/v1",
            "http://app.localhost:8080/v1",
            "http://[::1]:8080/v1",
            "https://api.openai.com/v1",
            "https://api.deepseek.com/v1",
            "https://1.1.1.1/v1",
            "https://8.8.8.8/v1",
            "https://172.15.255.255/v1",
            "https://172.32.0.1/v1",
            "https://100.63.255.255/v1",
            "https://100.128.0.1/v1",
        )
        nonLocalUrls.forEach { url ->
            assertFalse("expected non-LAN URL: $url", LocalNetworkAddress.isLikelyLocalNetworkUrl(url))
        }
        assertTrue(LocalNetworkAddress.isLoopbackUrl("http://127.0.0.1:11434/v1"))
        assertTrue(LocalNetworkAddress.isLoopbackUrl("http://localhost:8080/v1"))
        assertTrue(LocalNetworkAddress.isLoopbackUrl("http://[::1]:8080/v1"))
    }

    @Test
    fun `guarded DNS fails fast for literal LAN host and split-DNS private IP`() {
        var delegateCalls = 0
        val delegate = Dns { host ->
            delegateCalls++
            when (host) {
                "split.example.com" -> listOf(InetAddress.getByAddress(byteArrayOf(-64, -88, 50, 5))) // 192.168.50.5
                "public.example.com" -> listOf(InetAddress.getByAddress(byteArrayOf(93, -72, -40, 34))) // 93.184.216.34
                else -> listOf(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)))
            }
        }
        val deniedDns = LocalNetworkAddress.createGuardedDns(delegate = delegate, isGranted = { false })

        // Literal LAN IP fails before hitting delegate DNS.
        assertThrows(LocalNetworkPermissionDeniedException::class.java) {
            deniedDns.lookup("192.168.50.5")
        }
        assertEquals(0, delegateCalls)

        // Split-DNS domain resolves then fails fast before socket connect.
        val splitErr = assertThrows(LocalNetworkPermissionDeniedException::class.java) {
            deniedDns.lookup("split.example.com")
        }
        assertTrue(splitErr.isLocalNetworkPermissionRequired())
        assertEquals(1, delegateCalls)

        // Public domain & loopback proceed normally.
        assertEquals(1, deniedDns.lookup("public.example.com").size)
        assertEquals(1, deniedDns.lookup("localhost").size)

        // When granted, LAN & split-DNS both succeed.
        val allowedDns = LocalNetworkAddress.createGuardedDns(delegate = delegate, isGranted = { true })
        assertEquals(1, allowedDns.lookup("split.example.com").size)
    }
}
