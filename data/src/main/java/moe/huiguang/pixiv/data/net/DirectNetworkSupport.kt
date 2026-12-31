/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.lang.reflect.Method
import java.net.InetAddress
import java.net.Socket
import java.net.SocketAddress
import java.nio.channels.SocketChannel
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.function.BiFunction
import javax.net.ssl.HandshakeCompletedListener
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSession
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

data class DirectProbeResult(
    val host: String,
    val ok: Boolean,
    val httpCode: Int = -1,
    val latencyMs: Long = 0L,
    val resolvedIp: String = "",
    val error: String = "",
)

class DirectNetworkSupport(
    private val configProvider: () -> DirectNetworkConfig,
    private val isVpnActiveProvider: () -> Boolean,
) {
    constructor(configProvider: () -> DirectNetworkConfig) : this(
        configProvider = configProvider,
        isVpnActiveProvider = { false },
    )
    private val dnsCache = ConcurrentHashMap<String, DnsCacheEntry>()
    private val echCache = ConcurrentHashMap<String, EchCacheEntry>()

    private val dohClient: OkHttpClient by lazy {
        val dnsSbAddresses = listOf("185.222.222.222", "45.11.45.11").mapNotNull { ip ->
            parseIpLiteralBytes(ip)?.let { InetAddress.getByAddress("doh.dns.sb", it) }
        }
        val dohBootstrapDns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> =
                if (normalizeHost(hostname) == "doh.dns.sb" && dnsSbAddresses.isNotEmpty()) {
                    dnsSbAddresses
                } else {
                    Dns.SYSTEM.lookup(hostname)
                }
        }
        OkHttpClient.Builder()
            .dns(dohBootstrapDns)
            .connectTimeout(DOH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(DOH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(DOH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    fun currentConfig(): DirectNetworkConfig = configProvider()

    fun isVpnActive(): Boolean = runCatching { isVpnActiveProvider() }.getOrDefault(false)

    fun isYieldedToVpn(config: DirectNetworkConfig = configProvider()): Boolean =
        config.enabled && config.autoYieldOnVpn && isVpnActive()

    fun isEffectivelyEnabled(config: DirectNetworkConfig = configProvider()): Boolean =
        config.enabled && !isYieldedToVpn(config)

    val trustManager: X509TrustManager by lazy {
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(null as KeyStore?)
        tmf.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull()
            ?: error("System default X509TrustManager not found")
    }

    private val baseSslSocketFactory: SSLSocketFactory by lazy {
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(null, arrayOf(trustManager), null)
        ctx.socketFactory
    }

    val dns: Dns = DirectBypassDns()

    val sslSocketFactory: SSLSocketFactory by lazy {
        DirectBypassSocketFactory(
            delegate = baseSslSocketFactory,
            configProvider = configProvider,
            effectiveEnabledProvider = ::isEffectivelyEnabled,
            echConfigProvider = ::getOrFetchEchConfigList,
        )
    }

    val hostnameVerifier: HostnameVerifier = DirectHostnameVerifier(
        configProvider = configProvider,
        effectiveEnabledProvider = ::isEffectivelyEnabled,
    )

    val imageMirrorInterceptor: Interceptor = Interceptor { chain ->
        val request = chain.request()
        val config = configProvider()
        val mirror = config.normalizedImageMirrorHost
        if (isEffectivelyEnabled(config) &&
            mirror != null &&
            request.isHttps &&
            isImageMirrorSourceHost(request.url.host)
        ) {
            val rewrittenUrl = request.url.newBuilder()
                .host(mirror)
                .port(443)
                .build()
            val builder = request.newBuilder().url(rewrittenUrl)
            for (header in MIRROR_STRIPPED_HEADERS) {
                builder.removeHeader(header)
            }
            chain.proceed(builder.build())
        } else {
            chain.proceed(request)
        }
    }

    fun isAllowedImageMirrorHost(host: String): Boolean {
        val config = configProvider()
        if (!isEffectivelyEnabled(config)) return false
        val mirror = config.normalizedImageMirrorHost ?: return false
        return normalizeHost(host) == mirror
    }

    fun applyTo(builder: OkHttpClient.Builder, enableImageMirror: Boolean): OkHttpClient.Builder {
        builder
            .dns(dns)
            .sslSocketFactory(sslSocketFactory, trustManager)
            .hostnameVerifier(hostnameVerifier)
        if (enableImageMirror) {
            builder.addInterceptor(imageMirrorInterceptor)
        }
        return builder
    }

    fun clearDnsCache() {
        dnsCache.clear()
        echCache.clear()
    }

    suspend fun probeConnectivity(client: OkHttpClient): List<DirectProbeResult> =
        withContext(Dispatchers.IO) {
            clearDnsCache()
            val config = configProvider()
            val activeMirror = if (isEffectivelyEnabled(config)) config.normalizedImageMirrorHost else null
            val probeClient = client.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .connectTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .callTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build()

            coroutineScope {
                PROBE_HOSTS.map { host ->
                    async {
                        val mirrorForProbe = if (host == "i.pximg.net") activeMirror else null
                        val startNs = System.nanoTime()
                        try {
                            val resolvedIp = mirrorForProbe ?: runCatching {
                                dns.lookup(host).firstOrNull()?.hostAddress.orEmpty()
                            }.getOrDefault("")
                            val request = buildProbeRequest(host, mirrorForProbe)
                            val code = probeClient.newCall(request).execute().use { it.code }
                            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L)
                                .coerceAtLeast(0L)
                            val ok = isProbeStatusOk(host, code)
                            DirectProbeResult(
                                host = host,
                                ok = ok,
                                httpCode = code,
                                latencyMs = latencyMs,
                                resolvedIp = resolvedIp,
                                error = if (ok) "" else "HTTP $code",
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L)
                                .coerceAtLeast(0L)
                            DirectProbeResult(
                                host = host,
                                ok = false,
                                latencyMs = latencyMs,
                                resolvedIp = mirrorForProbe.orEmpty(),
                                error = sanitizeUserFacingError(e.message, e.javaClass.simpleName),
                            )
                        }
                    }
                }.awaitAll()
            }
        }

    private fun buildProbeRequest(host: String, activeMirror: String?): Request = when (host) {
        "app-api.pixiv.net" -> Request.Builder()
            .url("https://app-api.pixiv.net/v1/walkthrough/illusts")
            .header("User-Agent", PixivOAuthClient.APP_USER_AGENT)
            .header("App-OS", "android")
            .header("App-OS-Version", "14")
            .header("App-Version", PixivOAuthClient.APP_VERSION)
            .get()
            .build()
        "oauth.secure.pixiv.net" -> Request.Builder()
            .url("https://oauth.secure.pixiv.net/auth/token")
            .header("User-Agent", PixivOAuthClient.APP_USER_AGENT)
            .head()
            .build()
        "www.pixiv.net" -> Request.Builder()
            .url("https://www.pixiv.net/ajax/search/top/pixiv?lang=zh")
            .header("User-Agent", PROBE_MOBILE_UA)
            .header("Referer", PixivApi.REFERER)
            .get()
            .build()
        else -> {
            val targetHost = activeMirror ?: host
            val builder = Request.Builder()
                .url("https://$targetHost/")
                .head()
            if (activeMirror == null) {
                builder.header("Referer", PixivApi.REFERER)
            }
            builder.build()
        }
    }

    private fun isProbeStatusOk(host: String, code: Int): Boolean = when (host) {
        "app-api.pixiv.net", "www.pixiv.net" -> code == 200
        "oauth.secure.pixiv.net" -> code in 200..405 && code != 403
        else -> code in 200..404 && code != 403
    }

    private inner class DirectBypassDns : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val config = configProvider()
            if (!isEffectivelyEnabled(config)) {
                return Dns.SYSTEM.lookup(hostname)
            }
            val normalizedHost = normalizeHost(hostname)
            if (!isDirectTargetHost(normalizedHost)) {
                return Dns.SYSTEM.lookup(hostname)
            }

            // (1) User-configured custom hosts (no network)
            val customIps = config.parsedCustomHosts[normalizedHost]
            if (!customIps.isNullOrEmpty()) {
                val customAddrs = ipsToAddresses(normalizedHost, customIps)
                if (customAddrs.isNotEmpty()) return customAddrs
            }

            // (2) In-memory TTL cache
            val cacheKey = "${config.dohProvider.key}|${config.customDohUrl}|$normalizedHost"
            val nowMs = System.currentTimeMillis()
            val cached = dnsCache[cacheKey]
            if (cached != null && nowMs < cached.expiresAtMs && cached.addresses.isNotEmpty()) {
                return cached.addresses
            }

            // (3) DoH JSON lookup
            val dohResult = queryDoh(config, normalizedHost)
            if (dohResult != null && dohResult.first.isNotEmpty()) {
                val resolved = ipsToAddresses(normalizedHost, dohResult.first)
                if (resolved.isNotEmpty()) {
                    val ttlMs = (dohResult.second.coerceIn(MIN_CACHE_TTL_SECONDS, MAX_CACHE_TTL_SECONDS)) * 1000L
                    dnsCache[cacheKey] = DnsCacheEntry(resolved, nowMs + ttlMs)
                    return resolved
                }
            }

            // (4) Built-in Pixiv / pximg / pixivision fallback IPs
            val fallbackIps = fallbackIpsForHost(normalizedHost)
            if (fallbackIps.isNotEmpty()) {
                val fallbackAddrs = ipsToAddresses(normalizedHost, fallbackIps)
                if (fallbackAddrs.isNotEmpty()) return fallbackAddrs
            }

            // (5) System DNS fallback
            return Dns.SYSTEM.lookup(hostname)
        }
    }

    private fun queryDoh(config: DirectNetworkConfig, host: String): Pair<List<String>, Long>? {
        val candidateUrls = buildDohCandidateUrls(config, host)
        for (url in candidateUrls) {
            val result = executeDohAddressQuery(url)
            if (result != null && result.first.isNotEmpty()) {
                return result
            }
        }
        return null
    }

    internal fun buildDohCandidateUrls(config: DirectNetworkConfig, host: String): List<HttpUrl> {
        val primary = when (config.dohProvider) {
            DirectDohProvider.DNSPOD -> listOf(DNSPOD_PRIMARY_DOH_URL, DNSPOD_SECONDARY_DOH_URL)
            DirectDohProvider.ALIDNS -> listOf(ALIDNS_DOH_URL)
            DirectDohProvider.CLOUDFLARE_IP -> listOf(CLOUDFLARE_DOH_URL)
            DirectDohProvider.DNS_SB -> listOf(DNS_SB_DOH_URL)
            DirectDohProvider.CUSTOM -> listOfNotNull(
                DirectNetworkConfig.normalizeCustomDohUrl(config.customDohUrl),
            )
        }
        return primary.distinct().mapNotNull { base ->
            base.toHttpUrlOrNull()?.newBuilder()
                ?.setQueryParameter("name", host)
                ?.setQueryParameter("type", "A")
                ?.build()
        }
    }

    internal fun buildEchDohCandidateUrls(config: DirectNetworkConfig): List<HttpUrl> {
        val primary = when (config.dohProvider) {
            DirectDohProvider.DNSPOD -> listOf(DNSPOD_PRIMARY_DOH_URL, DNSPOD_SECONDARY_DOH_URL, ALIDNS_DOH_URL)
            DirectDohProvider.ALIDNS -> listOf(ALIDNS_DOH_URL)
            DirectDohProvider.CLOUDFLARE_IP -> listOf(CLOUDFLARE_DOH_URL)
            DirectDohProvider.DNS_SB -> listOf(DNS_SB_DOH_URL)
            DirectDohProvider.CUSTOM -> listOfNotNull(
                DirectNetworkConfig.normalizeCustomDohUrl(config.customDohUrl),
            )
        }
        return primary.distinct().mapNotNull { base ->
            base.toHttpUrlOrNull()?.newBuilder()
                ?.setQueryParameter("name", CLOUDFLARE_ECH_HOST)
                ?.setQueryParameter("type", "65")
                ?.build()
        }
    }

    private fun executeDohAddressQuery(url: HttpUrl): Pair<List<String>, Long>? {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/dns-json")
            .get()
            .build()
        return try {
            dohClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = readLimitedBody(response, MAX_DOH_RESPONSE_BYTES) ?: return null
                parseDohJsonAddresses(body)
            }
        } catch (_: Exception) {
            null
        }
    }

    internal fun getOrFetchEchConfigList(config: DirectNetworkConfig): ByteArray? {
        val cacheKey = "${config.dohProvider.key}|${config.customDohUrl}|$CLOUDFLARE_ECH_HOST"
        val nowMs = System.currentTimeMillis()
        val cached = echCache[cacheKey]
        if (cached != null && nowMs < cached.expiresAtMs) {
            return cached.echBytes
        }

        val candidateUrls = buildEchDohCandidateUrls(config)
        for (url in candidateUrls) {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/dns-json")
                .get()
                .build()
            val parsed = try {
                dohClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val body = readLimitedBody(response, MAX_DOH_RESPONSE_BYTES) ?: return@use null
                    parseDohEchConfigBase64(body)
                }
            } catch (_: Exception) {
                null
            }
            val bytes = parsed?.first
            if (bytes != null && bytes.isNotEmpty()) {
                val ttlMs = parsed.second.coerceIn(MIN_ECH_TTL_SECONDS, MAX_ECH_TTL_SECONDS) * 1000L
                echCache[cacheKey] = EchCacheEntry(bytes, nowMs + ttlMs)
                return bytes
            }
        }
        return cached?.echBytes
    }

    private fun ipsToAddresses(hostname: String, ips: List<String>): List<InetAddress> {
        val out = ArrayList<InetAddress>(ips.size)
        for (ip in ips) {
            val bytes = parseIpLiteralBytes(ip) ?: continue
            runCatching { InetAddress.getByAddress(hostname, bytes) }.getOrNull()?.let { out += it }
        }
        return out
    }

    private data class DnsCacheEntry(
        val addresses: List<InetAddress>,
        val expiresAtMs: Long,
    )

    private data class EchCacheEntry(
        val echBytes: ByteArray,
        val expiresAtMs: Long,
    )

    companion object {
        private const val DOH_TIMEOUT_SECONDS = 3L
        private const val MAX_DOH_RESPONSE_BYTES = 256L * 1024L
        private const val PROBE_TIMEOUT_SECONDS = 8L
        private const val MIN_CACHE_TTL_SECONDS = 60L
        private const val MAX_CACHE_TTL_SECONDS = 1_800L
        private const val MIN_ECH_TTL_SECONDS = 60L
        private const val MAX_ECH_TTL_SECONDS = 300L
        private const val DEFAULT_DOH_TTL_SECONDS = 300L
        private const val CLOUDFLARE_ECH_HOST = "cloudflare-ech.com"
        private const val DNSPOD_PRIMARY_DOH_URL = "https://1.12.12.12/dns-query"
        private const val DNSPOD_SECONDARY_DOH_URL = "https://120.53.53.53/dns-query"
        private const val ALIDNS_DOH_URL = "https://223.5.5.5/resolve"
        private const val CLOUDFLARE_DOH_URL = "https://1.0.0.1/dns-query"
        private const val DNS_SB_DOH_URL = "https://doh.dns.sb/dns-query"
        private const val PROBE_MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        private val ECH_PARAM_REGEX = Regex("""\bech=(?:"([^"]+)"|([A-Za-z0-9+/=_-]+))""")

        private val PROBE_HOSTS = listOf(
            "app-api.pixiv.net",
            "oauth.secure.pixiv.net",
            "www.pixiv.net",
            "i.pximg.net",
        )

        private val ECH_TARGET_HOSTS = setOf(
            "app-api.pixiv.net",
            "oauth.secure.pixiv.net",
            "www.pixiv.net",
            "touch.pixiv.net",
            "accounts.pixiv.net",
            "api.fanbox.cc",
            "www.fanbox.cc",
            "fanbox.cc",
            "downloads.fanbox.cc",
        )

        private val EMPTY_SNI_TARGET_HOSTS = setOf(
            "i.pximg.net",
            "s.pximg.net",
            "pixiv.net",
        )

        private val DIRECT_PASS_TLS_HOSTS = setOf(
            "www.pixivision.net",
            "pixivision.net",
        )

        private val DIRECT_TARGET_HOSTS =
            ECH_TARGET_HOSTS + EMPTY_SNI_TARGET_HOSTS + DIRECT_PASS_TLS_HOSTS

        private val IMAGE_MIRROR_SOURCE_HOSTS = setOf(
            "i.pximg.net",
            "s.pximg.net",
        )

        private val CLOUDFLARE_PIXIV_FALLBACK_IPS = listOf(
            "172.64.145.17",
            "104.18.42.239",
        )

        private val PXIMG_FALLBACK_IPS = listOf(
            "210.140.139.135",
            "210.140.139.137",
            "210.140.139.138",
            "210.140.139.136",
            "210.140.139.130",
            "210.140.139.129",
        )

        private val PIXIV_APEX_FALLBACK_IPS = listOf(
            "210.140.139.155",
            "210.140.139.152",
            "210.140.139.158",
            "210.140.139.161",
        )

        private val PIXIVISION_FALLBACK_IPS = listOf(
            "172.64.145.76",
            "104.18.42.180",
        )

        private val POISONED_EXACT_IPV4 = setOf(
            "59.24.3.173",
            "203.98.7.65",
            "93.46.8.89",
            "93.46.8.90",
            "37.61.54.158",
            "46.82.174.68",
            "78.16.49.15",
            "8.7.198.45",
            "159.106.121.75",
        )

        private val ALLOWED_PIXIV_BASE_DOMAINS = setOf(
            "pixiv.net",
            "pximg.net",
            "fanbox.cc",
            "pixiv.org",
            "pixivision.net",
            "booth.pm",
        )

        private val MIRROR_STRIPPED_HEADERS = listOf(
            "Cookie",
            "Authorization",
            "Referer",
            "Accept-Language",
            "X-Csrf-Token",
            "Origin",
            "X-Requested-With",
            "App-OS",
            "App-OS-Version",
            "App-Version",
        )

        private fun readLimitedBody(response: okhttp3.Response, maxBytes: Long): String? {
            val declared = response.body.contentLength()
            if (declared > maxBytes) return null
            val source = response.body.source()
            source.request(maxBytes + 1L)
            if (source.buffer.size > maxBytes) return null
            return source.buffer.readUtf8()
        }

        fun isDirectTargetHost(host: String): Boolean =
            normalizeHost(host) in DIRECT_TARGET_HOSTS

        fun isEchTargetHost(host: String): Boolean =
            normalizeHost(host) in ECH_TARGET_HOSTS

        fun isEmptySniTargetHost(host: String): Boolean =
            normalizeHost(host) in EMPTY_SNI_TARGET_HOSTS

        fun isImageMirrorSourceHost(host: String): Boolean =
            normalizeHost(host) in IMAGE_MIRROR_SOURCE_HOSTS

        fun isPoisonedOrBogonIp(ip: String): Boolean {
            val trimmed = ip.trim()
            val bytes = parseIpLiteralBytes(trimmed) ?: return true
            return when (bytes.size) {
                4 -> isPoisonedOrBogonIpv4(bytes, trimmed)
                16 -> isPoisonedOrBogonIpv6(bytes)
                else -> true
            }
        }

        private fun isPoisonedOrBogonIpv4(bytes: ByteArray, raw: String): Boolean {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            val b2 = bytes[2].toInt() and 0xFF
            // Bogon / non-routable / multicast / reserved
            if (b0 == 0) return true
            if (b0 == 10) return true
            if (b0 == 100 && b1 in 64..127) return true
            if (b0 == 127) return true
            if (b0 == 169 && b1 == 254) return true
            if (b0 == 172 && b1 in 16..31) return true
            if (b0 == 192 && b1 == 0 && b2 == 0) return true
            if (b0 == 192 && b1 == 0 && b2 == 2) return true
            if (b0 == 192 && b1 == 168) return true
            if (b0 == 198 && b1 in 18..19) return true
            if (b0 == 198 && b1 == 51 && b2 == 100) return true
            if (b0 == 203 && b1 == 0 && b2 == 113) return true
            if (b0 >= 224) return true
            // Known poisoned IP prefixes / exact addresses
            if (b0 == 31 && b1 == 13) return true
            if (b0 == 157 && b1 == 240) return true
            if (b0 == 104 && b1 == 244 && (b2 == 42 || b2 == 43)) return true
            if (b0 == 199 && b1 == 59 && b2 in 148..150) return true
            if (b0 == 103 && b1 == 42 && b2 == 176) return true
            if (b0 == 108 && b1 == 160 && b2 == 169) return true
            if (raw in POISONED_EXACT_IPV4) return true
            return false
        }

        private fun isPoisonedOrBogonIpv6(bytes: ByteArray): Boolean {
            val allZeroPrefix = (0 until 15).all { bytes[it].toInt() == 0 }
            val last = bytes[15].toInt() and 0xFF
            if (allZeroPrefix && (last == 0 || last == 1)) return true // :: and ::1
            // IPv4-mapped IPv6 (::ffff:a.b.c.d)
            val isV4Mapped = (0 until 10).all { bytes[it].toInt() == 0 } &&
                (bytes[10].toInt() and 0xFF) == 0xFF &&
                (bytes[11].toInt() and 0xFF) == 0xFF
            if (isV4Mapped) {
                val v4 = byteArrayOf(bytes[12], bytes[13], bytes[14], bytes[15])
                val v4Str = v4.joinToString(".") { (it.toInt() and 0xFF).toString() }
                return isPoisonedOrBogonIpv4(v4, v4Str)
            }
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if ((b0 and 0xFE) == 0xFC) return true // fc00::/7
            if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return true // fe80::/10
            if (b0 == 0xFF) return true // ff00::/8
            return false
        }

        fun verifyPixivCertificateSans(sanDnsNames: Collection<String>): Boolean {
            for (raw in sanDnsNames) {
                val san = raw.trim().trimEnd('.').lowercase(Locale.ROOT)
                if (san.isEmpty()) continue
                if (san in ALLOWED_PIXIV_BASE_DOMAINS) return true
                if (san.startsWith("*.")) {
                    val base = san.substring(2)
                    if (base in ALLOWED_PIXIV_BASE_DOMAINS) return true
                    if (ALLOWED_PIXIV_BASE_DOMAINS.any { domain ->
                            base.endsWith(".$domain") &&
                                base.length > domain.length + 1 &&
                                !base.contains('*')
                        }
                    ) {
                        return true
                    }
                }
            }
            return false
        }

        fun parseDohJsonAddresses(jsonBody: String): Pair<List<String>, Long> {
            val json = try {
                JSONObject(jsonBody)
            } catch (_: Exception) {
                return emptyList<String>() to 0L
            }
            val answers = json.optJSONArray("Answer") ?: return emptyList<String>() to 0L
            val addresses = ArrayList<String>()
            var minTtl: Long? = null
            for (i in 0 until answers.length()) {
                val answer = answers.optJSONObject(i) ?: continue
                if (answer.optInt("type", -1) != 1) continue
                val data = answer.optString("data").trim()
                if (data.isEmpty() || parseIpv4Bytes(data) == null) continue
                if (isPoisonedOrBogonIp(data)) continue
                if (data !in addresses) {
                    addresses += data
                }
                val ttl = answer.optLong("TTL", 0L)
                if (ttl > 0L) {
                    minTtl = if (minTtl == null) ttl else minOf(minTtl, ttl)
                }
            }
            if (addresses.isEmpty()) return emptyList<String>() to 0L
            return addresses to (minTtl ?: DEFAULT_DOH_TTL_SECONDS)
        }

        fun parseDohEchConfigBase64(jsonBody: String): Pair<ByteArray?, Long> {
            val json = try {
                JSONObject(jsonBody)
            } catch (_: Exception) {
                return null to 0L
            }
            val answers = json.optJSONArray("Answer") ?: return null to 0L
            for (i in 0 until answers.length()) {
                val answer = answers.optJSONObject(i) ?: continue
                if (answer.optInt("type", -1) != 65) continue
                val data = answer.optString("data")
                val match = ECH_PARAM_REGEX.find(data) ?: continue
                val encoded = (match.groupValues[1].ifEmpty { match.groupValues[2] }).trim()
                if (encoded.isEmpty()) continue
                val decoded = runCatching { Base64.getDecoder().decode(encoded) }.getOrNull()
                    ?.takeIf { it.isNotEmpty() } ?: continue
                val ttl = answer.optLong("TTL", 0L).takeIf { it > 0L } ?: DEFAULT_DOH_TTL_SECONDS
                return decoded to ttl
            }
            return null to 0L
        }

        private fun fallbackIpsForHost(normalizedHost: String): List<String> = when (normalizedHost) {
            "i.pximg.net", "s.pximg.net" -> PXIMG_FALLBACK_IPS
            "pixiv.net" -> PIXIV_APEX_FALLBACK_IPS
            "www.pixivision.net", "pixivision.net" -> PIXIVISION_FALLBACK_IPS
            in ECH_TARGET_HOSTS -> CLOUDFLARE_PIXIV_FALLBACK_IPS
            else -> emptyList()
        }
    }
}

private class DirectHostnameVerifier(
    private val configProvider: () -> DirectNetworkConfig,
    private val effectiveEnabledProvider: (DirectNetworkConfig) -> Boolean,
) : HostnameVerifier {
    private val defaultVerifier: HostnameVerifier = HttpsURLConnection.getDefaultHostnameVerifier()

    override fun verify(hostname: String?, session: SSLSession?): Boolean {
        if (hostname.isNullOrBlank() || session == null) return false
        if (defaultVerifier.verify(hostname, session)) return true
        val config = configProvider()
        if (!(effectiveEnabledProvider(config) && config.sniBypassEnabled && DirectNetworkSupport.isEmptySniTargetHost(hostname))) {
            return false
        }
        val leaf = runCatching {
            session.peerCertificates.firstOrNull() as? X509Certificate
        }.getOrNull() ?: return false
        val sanDnsNames = runCatching {
            leaf.subjectAlternativeNames
                ?.mapNotNull { entry ->
                    if (entry != null && entry.size >= 2 && (entry[0] as? Int) == 2) {
                        entry[1] as? String
                    } else {
                        null
                    }
                }
                .orEmpty()
        }.getOrDefault(emptyList())
        return DirectNetworkSupport.verifyPixivCertificateSans(sanDnsNames)
    }
}

private class DirectBypassSocketFactory(
    private val delegate: SSLSocketFactory,
    private val configProvider: () -> DirectNetworkConfig,
    private val effectiveEnabledProvider: (DirectNetworkConfig) -> Boolean,
    private val echConfigProvider: (DirectNetworkConfig) -> ByteArray?,
) : SSLSocketFactory() {

    override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites

    override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites

    override fun createSocket(): Socket = delegate.createSocket()

    override fun createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket {
        val config = configProvider()
        if (effectiveEnabledProvider(config) && config.sniBypassEnabled) {
            if (DirectNetworkSupport.isEchTargetHost(host)) {
                val rawSsl = delegate.createSocket(s, host, port, autoClose)
                if (rawSsl is SSLSocket) {
                    val echBytes = echConfigProvider(config)
                    if (echBytes != null && echBytes.isNotEmpty()) {
                        applyAndroidPlatformEch(rawSsl, echBytes)
                    }
                }
                return rawSsl
            }
            if (DirectNetworkSupport.isEmptySniTargetHost(host)) {
                val ipLiteral = s.inetAddress?.hostAddress.orEmpty()
                val rawSsl = delegate.createSocket(s, ipLiteral, port, autoClose)
                return if (rawSsl is SSLSocket) SniStripSslSocket(rawSsl) else rawSsl
            }
        }
        return delegate.createSocket(s, host, port, autoClose)
    }

    private companion object {
        private val sslSocketsClass by lazy {
            runCatching { Class.forName("android.net.ssl.SSLSockets") }.getOrNull()
        }
        private val echConfigListClass by lazy {
            runCatching { Class.forName("android.net.ssl.EchConfigList") }.getOrNull()
        }
        private val isSupportedSocketMethod by lazy {
            runCatching {
                sslSocketsClass?.getMethod("isSupportedSocket", SSLSocket::class.java)
            }.getOrNull()
        }
        private val fromBytesMethod by lazy {
            runCatching {
                echConfigListClass?.getMethod("fromBytes", ByteArray::class.java)
            }.getOrNull()
        }
        private val setEchConfigListMethod by lazy {
            runCatching {
                val listCls = echConfigListClass ?: return@runCatching null
                sslSocketsClass?.getMethod("setEchConfigList", SSLSocket::class.java, listCls)
            }.getOrNull()
        }

        private fun applyAndroidPlatformEch(socket: SSLSocket, echBytes: ByteArray): Boolean =
            runCatching {
                val supported = isSupportedSocketMethod?.invoke(null, socket) as? Boolean ?: false
                if (!supported) return false
                val echList = fromBytesMethod?.invoke(null, echBytes) ?: return false
                val setter = setEchConfigListMethod ?: return false
                setter.invoke(null, socket, echList)
                true
            }.getOrDefault(false)
    }

    override fun createSocket(host: String, port: Int): Socket =
        delegate.createSocket(host, port)

    override fun createSocket(
        host: String,
        port: Int,
        localHost: InetAddress,
        localPort: Int,
    ): Socket = delegate.createSocket(host, port, localHost, localPort)

    override fun createSocket(host: InetAddress, port: Int): Socket =
        delegate.createSocket(host, port)

    override fun createSocket(
        address: InetAddress,
        port: Int,
        localAddress: InetAddress,
        localPort: Int,
    ): Socket = delegate.createSocket(address, port, localAddress, localPort)
}

private class SniStripSslSocket(
    private val delegate: SSLSocket,
) : SSLSocket() {

    override fun setSSLParameters(params: SSLParameters?) {
        val effective = params ?: SSLParameters()
        effective.serverNames = emptyList()
        delegate.sslParameters = effective
    }

    override fun getSSLParameters(): SSLParameters = delegate.sslParameters

    override fun startHandshake() {
        runCatching {
            val params = delegate.sslParameters
            params.serverNames = emptyList()
            delegate.sslParameters = params
        }
        stripConscryptHostname(delegate)
        delegate.startHandshake()
    }

    override fun getApplicationProtocol(): String = delegate.applicationProtocol

    override fun getHandshakeApplicationProtocol(): String = delegate.handshakeApplicationProtocol

    override fun setHandshakeApplicationProtocolSelector(
        selector: BiFunction<SSLSocket, List<String>, String>?,
    ) {
        delegate.handshakeApplicationProtocolSelector = selector
    }

    override fun getHandshakeApplicationProtocolSelector():
        BiFunction<SSLSocket, List<String>, String>? =
        delegate.handshakeApplicationProtocolSelector

    override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites
    override fun getEnabledCipherSuites(): Array<String> = delegate.enabledCipherSuites
    override fun setEnabledCipherSuites(suites: Array<out String>?) {
        delegate.enabledCipherSuites = suites
    }

    override fun getSupportedProtocols(): Array<String> = delegate.supportedProtocols
    override fun getEnabledProtocols(): Array<String> = delegate.enabledProtocols
    override fun setEnabledProtocols(protocols: Array<out String>?) {
        delegate.enabledProtocols = protocols
    }

    override fun getSession(): SSLSession = delegate.session
    override fun getHandshakeSession(): SSLSession? = delegate.handshakeSession

    override fun addHandshakeCompletedListener(listener: HandshakeCompletedListener?) {
        delegate.addHandshakeCompletedListener(listener)
    }

    override fun removeHandshakeCompletedListener(listener: HandshakeCompletedListener?) {
        delegate.removeHandshakeCompletedListener(listener)
    }

    override fun setUseClientMode(mode: Boolean) {
        delegate.useClientMode = mode
    }

    override fun getUseClientMode(): Boolean = delegate.useClientMode

    override fun setNeedClientAuth(need: Boolean) {
        delegate.needClientAuth = need
    }

    override fun getNeedClientAuth(): Boolean = delegate.needClientAuth

    override fun setWantClientAuth(want: Boolean) {
        delegate.wantClientAuth = want
    }

    override fun getWantClientAuth(): Boolean = delegate.wantClientAuth

    override fun setEnableSessionCreation(flag: Boolean) {
        delegate.enableSessionCreation = flag
    }

    override fun getEnableSessionCreation(): Boolean = delegate.enableSessionCreation

    override fun connect(endpoint: SocketAddress?) {
        delegate.connect(endpoint)
    }

    override fun connect(endpoint: SocketAddress?, timeout: Int) {
        delegate.connect(endpoint, timeout)
    }

    override fun bind(bindpoint: SocketAddress?) {
        delegate.bind(bindpoint)
    }

    override fun getInetAddress(): InetAddress? = delegate.inetAddress
    override fun getLocalAddress(): InetAddress = delegate.localAddress
    override fun getPort(): Int = delegate.port
    override fun getLocalPort(): Int = delegate.localPort
    override fun getRemoteSocketAddress(): SocketAddress? = delegate.remoteSocketAddress
    override fun getLocalSocketAddress(): SocketAddress? = delegate.localSocketAddress
    override fun getChannel(): SocketChannel? = delegate.channel
    override fun getInputStream(): InputStream = delegate.inputStream
    override fun getOutputStream(): OutputStream = delegate.outputStream

    override fun setTcpNoDelay(on: Boolean) {
        delegate.tcpNoDelay = on
    }

    override fun getTcpNoDelay(): Boolean = delegate.tcpNoDelay

    override fun setSoLinger(on: Boolean, linger: Int) {
        delegate.setSoLinger(on, linger)
    }

    override fun getSoLinger(): Int = delegate.soLinger

    override fun sendUrgentData(data: Int) {
        delegate.sendUrgentData(data)
    }

    override fun setOOBInline(on: Boolean) {
        delegate.oobInline = on
    }

    override fun getOOBInline(): Boolean = delegate.oobInline

    override fun setSoTimeout(timeout: Int) {
        delegate.soTimeout = timeout
    }

    override fun getSoTimeout(): Int = delegate.soTimeout

    override fun setSendBufferSize(size: Int) {
        delegate.sendBufferSize = size
    }

    override fun getSendBufferSize(): Int = delegate.sendBufferSize

    override fun setReceiveBufferSize(size: Int) {
        delegate.receiveBufferSize = size
    }

    override fun getReceiveBufferSize(): Int = delegate.receiveBufferSize

    override fun setKeepAlive(on: Boolean) {
        delegate.keepAlive = on
    }

    override fun getKeepAlive(): Boolean = delegate.keepAlive

    override fun setTrafficClass(tc: Int) {
        delegate.trafficClass = tc
    }

    override fun getTrafficClass(): Int = delegate.trafficClass

    override fun setReuseAddress(on: Boolean) {
        delegate.reuseAddress = on
    }

    override fun getReuseAddress(): Boolean = delegate.reuseAddress

    override fun close() {
        delegate.close()
    }

    override fun shutdownInput() {
        delegate.shutdownInput()
    }

    override fun shutdownOutput() {
        delegate.shutdownOutput()
    }

    override fun isConnected(): Boolean = delegate.isConnected
    override fun isBound(): Boolean = delegate.isBound
    override fun isClosed(): Boolean = delegate.isClosed
    override fun isInputShutdown(): Boolean = delegate.isInputShutdown
    override fun isOutputShutdown(): Boolean = delegate.isOutputShutdown

    override fun setPerformancePreferences(connectionTime: Int, latency: Int, bandwidth: Int) {
        delegate.setPerformancePreferences(connectionTime, latency, bandwidth)
    }

    override fun toString(): String = delegate.toString()

    companion object {
        private val setHostnameMethodCache = ConcurrentHashMap<Class<*>, Method>()
        private val NO_SET_HOSTNAME_CLASSES = ConcurrentHashMap.newKeySet<Class<*>>()

        private fun stripConscryptHostname(socket: SSLSocket) {
            val clazz = socket.javaClass
            if (clazz in NO_SET_HOSTNAME_CLASSES) return
            val method = setHostnameMethodCache[clazz] ?: run {
                val found = runCatching {
                    clazz.getMethod("setHostname", String::class.java)
                }.getOrNull()
                if (found != null) {
                    setHostnameMethodCache[clazz] = found
                    found
                } else {
                    NO_SET_HOSTNAME_CLASSES += clazz
                    return
                }
            }
            try {
                method.invoke(socket, null as String?)
            } catch (_: Throwable) {
                // Best-effort only; standard SSLParameters serverNames stripping already ran.
            }
        }
    }
}
