/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.Inet6Address
import java.net.InetAddress
import java.util.Locale

enum class DirectDohProvider(val key: String) {
    DNSPOD("dnspod"),
    ALIDNS("alidns"),
    CLOUDFLARE_IP("cloudflare_ip"),
    DNS_SB("dns_sb"),
    CUSTOM("custom"),
    ;

    companion object {
        fun fromKey(key: String?): DirectDohProvider =
            entries.firstOrNull { it.key == key } ?: DNSPOD
    }
}

data class DirectNetworkConfig(
    val enabled: Boolean = false,
    val autoYieldOnVpn: Boolean = true,
    val sniBypassEnabled: Boolean = true,
    val dohProvider: DirectDohProvider = DirectDohProvider.DNSPOD,
    val customDohUrl: String = "",
    val imageMirrorHost: String = "",
    val customHostsRaw: String = "",
) {
    val normalizedImageMirrorHost: String?
        get() = normalizeMirrorHost(imageMirrorHost)

    val parsedCustomHosts: Map<String, List<String>>
        get() = parseCustomHosts(customHostsRaw)

    companion object {
        val IMAGE_MIRROR_PRESETS: List<String> = listOf("", "i.pixiv.re", "i.pixiv.cat")

        fun normalizeMirrorHost(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val withoutScheme = when {
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed.substring(8)
                trimmed.contains("://") -> return null
                else -> trimmed
            }
            val host = withoutScheme.trimEnd('/').trimEnd('.').lowercase(Locale.ROOT)
            if (host.isEmpty() || host.length > 253) return null
            if (host.any { it.isWhitespace() || it in FORBIDDEN_MIRROR_HOST_CHARS }) return null
            if (!host.contains('.')) return null
            if (host == "localhost" || host.endsWith(".localhost")) return null
            if (parseIpLiteralBytes(host) != null) return null
            if (!isValidDomainName(host)) return null
            return host
        }

        fun normalizeCustomDohUrl(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val parsed = trimmed.toHttpUrlOrNull() ?: return null
            if (!parsed.isHttps) return null
            if (parsed.host.isBlank()) return null
            if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null
            if (parsed.port !in 1..65535) return null
            return parsed.toString()
        }
    }
}

private val FORBIDDEN_MIRROR_HOST_CHARS = charArrayOf('/', '?', '#', '@', ':', '[', ']', '\\')
private val HOST_LABEL_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")
private val ALL_DIGITS_REGEX = Regex("^[0-9]+$")
private val IPV6_CHARS_REGEX = Regex("^[0-9a-fA-F:.]+$")
private val WHITESPACE_SPLIT_REGEX = Regex("\\s+")

internal fun normalizeHost(host: String): String =
    host.trim().trimEnd('.').lowercase(Locale.ROOT)

private fun isValidDomainName(host: String): Boolean {
    if (host.isEmpty() || host.length > 253 || !host.contains('.')) return false
    val labels = host.split('.')
    if (labels.size < 2) return false
    for (label in labels) {
        if (label.isEmpty() || label.length > 63 || !HOST_LABEL_REGEX.matches(label)) {
            return false
        }
    }
    if (ALL_DIGITS_REGEX.matches(labels.last())) return false
    return true
}

/**
 * Parses a strict IPv4 or IPv6 literal into raw network-order bytes without performing DNS lookups.
 * Returns `null` for hostnames, malformed addresses, or strings containing extra characters.
 */
internal fun parseIpLiteralBytes(raw: String): ByteArray? {
    val value = raw.trim()
    if (value.isEmpty()) return null
    if (value.contains(':')) {
        if (!IPV6_CHARS_REGEX.matches(value)) return null
        return try {
            val addr = InetAddress.getByName(value)
            if (addr is Inet6Address) addr.address else null
        } catch (_: Exception) {
            null
        }
    }
    return parseIpv4Bytes(value)
}

internal fun parseIpv4Bytes(raw: String): ByteArray? {
    val parts = raw.split('.')
    if (parts.size != 4) return null
    val bytes = ByteArray(4)
    for (i in 0 until 4) {
        val part = parts[i]
        if (part.isEmpty() || part.length > 3) return null
        if (part.length > 1 && part[0] == '0') return null
        var acc = 0
        for (ch in part) {
            if (ch !in '0'..'9') return null
            acc = acc * 10 + (ch - '0')
        }
        if (acc > 255) return null
        bytes[i] = acc.toByte()
    }
    return bytes
}

private fun parseCustomHosts(raw: String): Map<String, List<String>> {
    if (raw.isBlank()) return emptyMap()
    val result = LinkedHashMap<String, MutableList<String>>()
    for (line in raw.lineSequence()) {
        val cleaned = line.substringBefore('#').trim()
        if (cleaned.isEmpty()) continue
        val eqIdx = cleaned.indexOf('=')
        if (eqIdx >= 0) {
            val host = normalizeHost(cleaned.substring(0, eqIdx))
            if (!isValidDomainName(host)) continue
            val ipsRaw = cleaned.substring(eqIdx + 1)
            val target = result.getOrPut(host) { mutableListOf() }
            for (token in ipsRaw.split(',')) {
                val ip = token.trim()
                if (parseIpLiteralBytes(ip) != null && ip !in target) {
                    target += ip
                }
            }
            if (target.isEmpty()) result.remove(host)
        } else {
            val tokens = cleaned.split(WHITESPACE_SPLIT_REGEX)
            if (tokens.size < 2) continue
            val ip = tokens[0]
            if (parseIpLiteralBytes(ip) == null) continue
            for (i in 1 until tokens.size) {
                val host = normalizeHost(tokens[i])
                if (!isValidDomainName(host)) continue
                val target = result.getOrPut(host) { mutableListOf() }
                if (ip !in target) {
                    target += ip
                }
            }
        }
    }
    return result
}
