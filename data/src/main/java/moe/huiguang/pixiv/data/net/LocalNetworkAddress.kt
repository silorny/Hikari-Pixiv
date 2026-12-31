/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import java.io.IOException
import java.net.InetAddress
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor

/**
 * Raised before opening a socket when an endpoint resolves to a local-network address
 * while Android 17+'s `ACCESS_LOCAL_NETWORK` permission has not been granted.
 */
class LocalNetworkPermissionDeniedException(
    val host: String,
    message: String = "Local network permission required to connect to $host",
) : IOException(message)

/** Returns `true` if this throwable or any cause signals a missing local-network permission. */
fun Throwable.isLocalNetworkPermissionRequired(): Boolean {
    val visited = HashSet<Throwable>(8)
    var current: Throwable? = this
    var depth = 0
    while (current != null && depth < 16 && visited.add(current)) {
        if (current is LocalNetworkPermissionDeniedException ||
            current is LocalNetworkPermissionRequiredException
        ) {
            return true
        }
        current = current.cause
        depth++
    }
    return false
}

/**
 * Pure-JVM classifier and OkHttp DNS guard matching Android 17 (API 37+)
 * Local Network Protection address ranges while exempting intra-profile loopback.
 */
object LocalNetworkAddress {

    private val LOCAL_HOST_SUFFIXES = arrayOf(
        ".local",
        ".lan",
        ".home.arpa",
        ".localdomain",
        ".internal",
    )

    private fun normalizeHost(rawHost: String): String {
        val trimmed = rawHost.trim()
        if (trimmed.isEmpty()) return ""
        val unbracketed = if (trimmed.startsWith('[') && trimmed.endsWith(']')) {
            trimmed.substring(1, trimmed.length - 1)
        } else {
            trimmed
        }
        return unbracketed.trimEnd('.').lowercase()
    }

    private fun parseIpv4Literal(host: String): IntArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val out = IntArray(4)
        for (i in 0 until 4) {
            val part = parts[i]
            if (part.isEmpty() || part.length > 3 || !part.all { it in '0'..'9' }) return null
            val value = part.toIntOrNull() ?: return null
            if (value !in 0..255) return null
            out[i] = value
        }
        return out
    }

    private fun isLoopbackIpv4(b0: Int): Boolean = b0 == 127

    private fun isLocalNetworkIpv4(b0: Int, b1: Int, b2: Int, b3: Int): Boolean = when {
        isLoopbackIpv4(b0) -> false
        b0 == 10 -> true // 10.0.0.0/8 (RFC 1918)
        b0 == 172 && b1 in 16..31 -> true // 172.16.0.0/12 (RFC 1918)
        b0 == 192 && b1 == 168 -> true // 192.168.0.0/16 (RFC 1918)
        b0 == 169 && b1 == 254 -> true // 169.254.0.0/16 (Link-Local)
        b0 == 100 && b1 in 64..127 -> true // 100.64.0.0/10 (CGNAT)
        b0 in 224..239 -> true // 224.0.0.0/4 (Multicast)
        b0 == 255 && b1 == 255 && b2 == 255 && b3 == 255 -> true // 255.255.255.255 (Broadcast)
        else -> false
    }

    private fun isIpv4MappedIpv6(bytes: ByteArray): Boolean {
        if (bytes.size != 16) return false
        for (i in 0 until 10) {
            if (bytes[i].toInt() != 0) return false
        }
        return (bytes[10].toInt() and 0xFF) == 0xFF && (bytes[11].toInt() and 0xFF) == 0xFF
    }

    fun isLoopbackHost(rawHost: String): Boolean {
        val host = normalizeHost(rawHost)
        if (host.isEmpty()) return false
        if (host == "localhost" || host.endsWith(".localhost")) return true
        parseIpv4Literal(host)?.let { return isLoopbackIpv4(it[0]) }
        if (':' in host) {
            val addr = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return false
            return addr.isLoopbackAddress
        }
        return false
    }

    fun isLoopbackUrl(rawUrl: String): Boolean =
        rawUrl.trim().toHttpUrlOrNull()?.host?.let(::isLoopbackHost) ?: false

    fun isLikelyLocalNetworkHost(rawHost: String): Boolean {
        val host = normalizeHost(rawHost)
        if (host.isEmpty() || isLoopbackHost(host)) return false
        parseIpv4Literal(host)?.let { return isLocalNetworkIpv4(it[0], it[1], it[2], it[3]) }
        if (':' in host) {
            val addr = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return false
            return isLocalNetworkAddress(addr)
        }
        if (LOCAL_HOST_SUFFIXES.any { host.endsWith(it) }) return true
        return '.' !in host
    }

    fun isLikelyLocalNetworkUrl(rawUrl: String): Boolean =
        rawUrl.trim().toHttpUrlOrNull()?.host?.let(::isLikelyLocalNetworkHost) ?: false

    fun isLocalNetworkAddress(address: InetAddress): Boolean {
        if (address.isLoopbackAddress) return false
        val bytes = address.address
        return when (bytes.size) {
            4 -> isLocalNetworkIpv4(
                bytes[0].toInt() and 0xFF,
                bytes[1].toInt() and 0xFF,
                bytes[2].toInt() and 0xFF,
                bytes[3].toInt() and 0xFF,
            )
            16 -> {
                if (isIpv4MappedIpv6(bytes)) {
                    isLocalNetworkIpv4(
                        bytes[12].toInt() and 0xFF,
                        bytes[13].toInt() and 0xFF,
                        bytes[14].toInt() and 0xFF,
                        bytes[15].toInt() and 0xFF,
                    )
                } else {
                    val b0 = bytes[0].toInt() and 0xFF
                    val b1 = bytes[1].toInt() and 0xFF
                    val isLinkLocal = b0 == 0xFE && (b1 and 0xC0) == 0x80 // fe80::/10
                    val isUla = (b0 and 0xFE) == 0xFC // fc00::/7
                    val isMulticast = b0 == 0xFF // ff00::/8
                    isLinkLocal || isUla || isMulticast
                }
            }
            else -> false
        }
    }

    /**
     * Application interceptor required because OkHttp skips [Dns.lookup] for literal IP
     * addresses (such as `192.168.50.5` or `[fe80::1]`). Must be registered via
     * `addInterceptor` so it runs before socket connection.
     */
    fun createGuardInterceptor(
        isGranted: () -> Boolean,
    ): Interceptor = Interceptor { chain ->
        val host = chain.request().url.host
        if (!isGranted() && isLikelyLocalNetworkHost(host)) {
            throw LocalNetworkPermissionDeniedException(host)
        }
        chain.proceed(chain.request())
    }

    fun createGuardedDns(
        delegate: Dns = Dns.SYSTEM,
        isGranted: () -> Boolean,
    ): Dns = Dns { hostname ->
        if (!isGranted() && isLikelyLocalNetworkHost(hostname)) {
            throw LocalNetworkPermissionDeniedException(hostname)
        }
        val addresses = delegate.lookup(hostname)
        if (!isGranted() && addresses.any(::isLocalNetworkAddress)) {
            throw LocalNetworkPermissionDeniedException(hostname)
        }
        addresses
    }
}
