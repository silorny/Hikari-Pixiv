/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.huiguang.pixiv.data.model.FanboxCurrency
import moe.huiguang.pixiv.data.model.FanboxExchangeRates
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response

/**
 * Zero-cookie, zero-auth HTTP client for fetching daily JPY foreign exchange rates.
 *
 * Strictly isolated from `PixivApi` and `FanboxApi` so no session cookie, OAuth token,
 * or account identifier ever leaves to third-party FX endpoints.
 *
 * Primary source: `https://open.er-api.com/v6/latest/JPY` (includes CNY/HKD/TWD/USD/EUR).
 * Fallback source: `https://api.frankfurter.dev/v1/latest?base=JPY&symbols=CNY,HKD,USD,EUR`
 * (ECB feed; omits TWD).
 */
class FanboxExchangeRateClient private constructor(
    private val primaryUrl: String,
    private val fallbackUrl: String,
    private val allowLoopbackForTest: Boolean,
) {
    constructor() : this(
        primaryUrl = DEFAULT_PRIMARY_URL,
        fallbackUrl = DEFAULT_FALLBACK_URL,
        allowLoopbackForTest = false,
    )

    internal constructor(
        primaryUrl: String,
        fallbackUrl: String,
    ) : this(
        primaryUrl = primaryUrl,
        fallbackUrl = fallbackUrl,
        allowLoopbackForTest = isLoopbackUrl(primaryUrl) || isLoopbackUrl(fallbackUrl),
    )

    internal var clockMillis: () -> Long = System::currentTimeMillis

    val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(CookieJar.NO_COOKIES)
        .followRedirects(false)
        .followSslRedirects(false)
        .addNetworkInterceptor { chain ->
            val req = chain.request()
            if (!isAllowedFxUrl(req.url, allowLoopbackForTest)) {
                throw IOException("Blocked disallowed FX endpoint: ${req.url.host}")
            }
            val clean = req.newBuilder()
                .removeHeader("Cookie")
                .removeHeader("Authorization")
                .removeHeader("Referer")
                .removeHeader("Origin")
                .removeHeader("X-Csrf-Token")
                .build()
            chain.proceed(clean)
        }
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun fetchLatestJpyRates(): FanboxExchangeRates = withContext(Dispatchers.IO) {
        val primaryError = try {
            val resp = executeGet(primaryUrl)
            if (resp.code == 200) {
                return@withContext parseOpenErApi(resp.body, clockMillis())
            }
            IOException("open.er-api HTTP ${resp.code}")
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            e
        }

        val fallbackError = try {
            val resp = executeGet(fallbackUrl)
            if (resp.code == 200) {
                return@withContext parseFrankfurter(resp.body, clockMillis())
            }
            IOException("frankfurter HTTP ${resp.code}")
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            e
        }

        throw IOException(
            "Failed to fetch JPY FX rates (${primaryError.message}; ${fallbackError.message})",
            fallbackError,
        )
    }

    private suspend fun executeGet(url: String): HttpTextResponse {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .get()
            .build()
        return suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use { resp ->
                            val source = resp.body.source()
                            source.request(MAX_FX_RESPONSE_BYTES + 1L)
                            if (source.buffer.size > MAX_FX_RESPONSE_BYTES) {
                                throw IOException("FX response exceeded max allowed size (${MAX_FX_RESPONSE_BYTES}B)")
                            }
                            val bodyText = resp.body.string()
                            if (cont.isActive) cont.resume(HttpTextResponse(resp.code, bodyText))
                        }
                    } catch (e: Exception) {
                        if (cont.isActive) cont.resumeWithException(e)
                    }
                }
            })
        }
    }

    internal fun parseOpenErApi(rawJson: String, nowMs: Long): FanboxExchangeRates {
        val root = JSONObject(rawJson)
        val ratesObj = root.optJSONObject("rates")
            ?: throw IOException("Missing rates in open.er-api response")
        val extracted = LinkedHashMap<String, Double>()
        for (currency in FanboxCurrency.entries) {
            val value = ratesObj.optDouble(currency.code, Double.NaN)
            if (value.isFinite() && value > 0.0) {
                extracted[currency.code] = value
            }
        }
        if (extracted.isEmpty()) {
            throw IOException("No supported currencies in open.er-api response")
        }
        val dateLabel = formatDateLabel(
            unixSeconds = root.optLong("time_last_update_unix", 0L),
            fallbackRaw = root.optString("time_last_update_utc", "").trim(),
            nowMs = nowMs,
        )
        return FanboxExchangeRates(
            base = "JPY",
            rates = extracted,
            dateLabel = dateLabel,
            fetchedAtMs = nowMs,
            source = "open.er-api.com",
        )
    }

    internal fun parseFrankfurter(rawJson: String, nowMs: Long): FanboxExchangeRates {
        val root = JSONObject(rawJson)
        val ratesObj = root.optJSONObject("rates")
            ?: throw IOException("Missing rates in frankfurter response")
        val extracted = LinkedHashMap<String, Double>()
        for (currency in FanboxCurrency.entries) {
            val value = ratesObj.optDouble(currency.code, Double.NaN)
            if (value.isFinite() && value > 0.0) {
                extracted[currency.code] = value
            }
        }
        if (extracted.isEmpty()) {
            throw IOException("No supported currencies in frankfurter response")
        }
        val dateLabel = root.optString("date", "").trim().ifBlank { todayIso(nowMs) }
        return FanboxExchangeRates(
            base = "JPY",
            rates = extracted,
            dateLabel = dateLabel,
            fetchedAtMs = nowMs,
            source = "api.frankfurter.dev",
        )
    }

    companion object {
        const val DEFAULT_PRIMARY_URL = "https://open.er-api.com/v6/latest/JPY"
        const val DEFAULT_FALLBACK_URL =
            "https://api.frankfurter.dev/v1/latest?base=JPY&symbols=CNY,HKD,USD,EUR"
        const val CACHE_TTL_MS = 24L * 60L * 60L * 1000L
        const val MAX_FX_RESPONSE_BYTES = 256L * 1024L
        private val ALLOWED_FX_HOSTS = setOf("open.er-api.com", "api.frankfurter.dev")

        private fun isLoopbackUrl(rawUrl: String): Boolean {
            val host = rawUrl.toHttpUrlOrNull()?.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
            return host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "[::1]"
        }

        private fun isAllowedFxUrl(url: HttpUrl, allowLoopback: Boolean): Boolean {
            val host = url.host.lowercase(Locale.ROOT).trimEnd('.')
            if (allowLoopback && (host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "[::1]")) {
                return true
            }
            return url.isHttps && host in ALLOWED_FX_HOSTS
        }

        fun formatConvertedAmount(jpy: Int, currency: FanboxCurrency, rates: FanboxExchangeRates?): String? {
            val amount = rates?.convertJpy(jpy, currency) ?: return null
            val formatted = if (currency == FanboxCurrency.TWD) {
                String.format(Locale.US, "%.0f", amount)
            } else if (amount >= 100.0) {
                String.format(Locale.US, "%.1f", amount)
            } else {
                String.format(Locale.US, "%.2f", amount)
            }
            return "≈ ${currency.symbol}$formatted"
        }

        fun encodeRatesJson(rates: FanboxExchangeRates): String {
            val obj = JSONObject()
            for ((code, value) in rates.rates) {
                if (value.isFinite() && value > 0.0) {
                    obj.put(code, value)
                }
            }
            return obj.toString()
        }

        fun decodeRatesJson(
            rawJson: String,
            dateLabel: String,
            fetchedAtMs: Long,
            source: String = "",
        ): FanboxExchangeRates? {
            if (rawJson.isBlank()) return null
            return runCatching {
                val obj = JSONObject(rawJson)
                val map = LinkedHashMap<String, Double>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val v = obj.optDouble(key, Double.NaN)
                    if (v.isFinite() && v > 0.0) {
                        map[key.uppercase(Locale.ROOT)] = v
                    }
                }
                if (map.isEmpty()) return null
                FanboxExchangeRates(
                    base = "JPY",
                    rates = map,
                    dateLabel = dateLabel,
                    fetchedAtMs = fetchedAtMs,
                    source = source,
                )
            }.getOrNull()
        }

        private fun formatDateLabel(unixSeconds: Long, fallbackRaw: String, nowMs: Long): String {
            if (unixSeconds > 0L) {
                return todayIso(unixSeconds * 1000L)
            }
            if (fallbackRaw.isNotBlank()) return fallbackRaw.take(16)
            return todayIso(nowMs)
        }

        private fun todayIso(ms: Long): String {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            fmt.timeZone = TimeZone.getTimeZone("UTC")
            return fmt.format(Date(ms))
        }
    }
}
