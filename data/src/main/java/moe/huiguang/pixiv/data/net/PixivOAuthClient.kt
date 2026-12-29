/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.huiguang.pixiv.data.search.ExternalPixivLinkParser
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.concurrent.TimeUnit

/** OAuth2 token payload returned by Pixiv's `/auth/token` endpoint. */
data class OAuthTokenResponse(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Long,
    val expiresAtMillis: Long,
    val userId: String,
    val userName: String = "",
    val userAccount: String = "",
    val mailAddress: String = "",
    val avatarUrl: String = "",
    val isPremium: Boolean = false,
    val xRestrict: Int = 0,
    val isMailAuthorized: Boolean = false,
    val hasUserMetadata: Boolean = false,
)

/** Raised when Pixiv OAuth2 code exchange or token refresh fails. */
class OAuthException(
    message: String,
    val code: Int = -1,
    val invalidGrant: Boolean = false,
) : IOException(message)

/**
 * Pixiv OAuth2 PKCE + Refresh Token client targeting `app-api.pixiv.net` and
 * `oauth.secure.pixiv.net`.
 *
 * Uses pure JVM / OkHttp primitives so all PKCE, header signing, callback
 * parsing, and `/auth/token` exchanges are unit-testable offline.
 */
class PixivOAuthClient(
    private val tokenUrl: String = DEFAULT_TOKEN_URL,
    private val client: OkHttpClient = defaultHttpClient(
        allowLoopbackForTest = tokenUrl.startsWith("http://127.0.0.1") || tokenUrl.startsWith("http://localhost"),
    ),
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val directNetwork: DirectNetworkSupport? = null,
) {
    internal val httpClient: OkHttpClient = if (directNetwork != null) {
        directNetwork.applyTo(client.newBuilder(), enableImageMirror = false).build()
    } else {
        client
    }

    fun evictConnections() {
        httpClient.connectionPool.evictAll()
    }

    private val allowLoopbackTestHost: Boolean =
        tokenUrl.startsWith("http://127.0.0.1") || tokenUrl.startsWith("http://localhost")

    /**
     * Exchanges an OAuth2 authorization [code] + PKCE [codeVerifier] for
     * `access_token` and `refresh_token`.
     */
    suspend fun exchangeCode(
        code: String,
        codeVerifier: String,
    ): OAuthTokenResponse = withContext(Dispatchers.IO) {
        val cleanCode = code.trim()
        val cleanVerifier = codeVerifier.trim()
        if (cleanCode.isEmpty() || cleanVerifier.isEmpty()) {
            throw OAuthException("Missing authorization code or code_verifier")
        }
        val body = FormBody.Builder()
            .add("client_id", CLIENT_ID)
            .add("client_secret", CLIENT_SECRET)
            .add("code", cleanCode)
            .add("code_verifier", cleanVerifier)
            .add("grant_type", "authorization_code")
            .add("include_policy", "true")
            .add("redirect_uri", REDIRECT_URI)
            .build()
        postTokenRequest(body)
    }

    /** Exchanges a [refreshToken] for a fresh `access_token` and `refresh_token`. */
    suspend fun refresh(refreshToken: String): OAuthTokenResponse = withContext(Dispatchers.IO) {
        val cleanToken = normalizeRefreshToken(refreshToken)
            ?: throw OAuthException("Invalid refresh token format")
        val body = FormBody.Builder()
            .add("client_id", CLIENT_ID)
            .add("client_secret", CLIENT_SECRET)
            .add("grant_type", "refresh_token")
            .add("include_policy", "true")
            .add("refresh_token", cleanToken)
            .build()
        postTokenRequest(body)
    }

    private suspend fun postTokenRequest(formBody: FormBody): OAuthTokenResponse {
        val parsedUrl = tokenUrl.toHttpUrlOrNull()
            ?: throw OAuthException("Invalid token endpoint")
        val host = parsedUrl.host.lowercase()
        val isOfficial = host == "oauth.secure.pixiv.net" && parsedUrl.isHttps
        val isAllowedLoopback = allowLoopbackTestHost && (host == "127.0.0.1" || host == "localhost")
        if (!isOfficial && !isAllowedLoopback) {
            throw OAuthException("Blocked non-official OAuth token endpoint: $host")
        }

        val nowMillis = clockMillis()
        val clientTime = formatClientTime(nowMillis)
        val clientHash = computeClientHash(clientTime)

        val request = Request.Builder()
            .url(parsedUrl)
            .header("User-Agent", APP_USER_AGENT)
            .header("App-OS", "android")
            .header("App-OS-Version", "14")
            .header("App-Version", APP_VERSION)
            .header("Accept-Language", "zh-CN")
            .header("X-Client-Time", clientTime)
            .header("X-Client-Hash", clientHash)
            .post(formBody)
            .build()

        val (statusCode, rawBody) = try {
            httpClient.newCall(request).awaitResponseText()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw OAuthException(sanitizeUserFacingError(e.message, "Network error"), code = -1)
        }

        if (statusCode !in 200..299) {
            val (msg, invalidGrant) = parseError(rawBody, statusCode)
            throw OAuthException(msg, code = statusCode, invalidGrant = invalidGrant)
        }

        return parseTokenResponse(rawBody, clockMillis())
    }

    private fun parseTokenResponse(rawBody: String, nowMillis: Long): OAuthTokenResponse {
        val root = runCatching { JSONObject(rawBody) }.getOrNull()
            ?: throw OAuthException("Malformed OAuth token response")
        if (root.optBoolean("has_error")) {
            val (msg, invalidGrant) = parseError(rawBody, 400)
            throw OAuthException(msg, code = 400, invalidGrant = invalidGrant)
        }
        val payload = root.optJSONObject("response") ?: root
        val accessToken = payload.optString("access_token").trim()
        val refreshToken = payload.optString("refresh_token").trim()
        val expiresIn = payload.optLong("expires_in", 3600L).coerceAtLeast(60L)
        val user = payload.optJSONObject("user")
        val userId = user?.optString("id")?.trim().orEmpty()
        if (accessToken.isEmpty() || refreshToken.isEmpty() || userId.isEmpty()) {
            throw OAuthException("Incomplete OAuth token payload")
        }
        val profileImages = user?.optJSONObject("profile_image_urls")
        val avatarUrl = listOf("px_170x170", "px_50x50", "px_16x16")
            .firstNotNullOfOrNull { key ->
                profileImages?.optString(key)?.trim()?.takeIf { it.isNotEmpty() }
            }.orEmpty()
        val hasMetadata = user != null && (
            user.has("mail_address") ||
                user.has("is_premium") ||
                user.has("x_restrict") ||
                user.has("is_mail_authorized")
            )
        return OAuthTokenResponse(
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresInSeconds = expiresIn,
            expiresAtMillis = nowMillis + expiresIn * 1000L,
            userId = userId,
            userName = user?.optString("name")?.trim().orEmpty(),
            userAccount = user?.optString("account")?.trim().orEmpty(),
            mailAddress = user?.optString("mail_address")?.trim().orEmpty(),
            avatarUrl = avatarUrl,
            isPremium = user?.optBoolean("is_premium", false) ?: false,
            xRestrict = user?.optInt("x_restrict", 0) ?: 0,
            isMailAuthorized = user?.optBoolean("is_mail_authorized", false) ?: false,
            hasUserMetadata = hasMetadata,
        )
    }

    private fun parseError(rawBody: String, statusCode: Int): Pair<String, Boolean> {
        val json = runCatching { JSONObject(rawBody) }.getOrNull()
        val systemMsg = json?.optJSONObject("errors")
            ?.optJSONObject("system")
            ?.optString("message")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val errorDesc = json?.optString("error_description")?.trim()?.takeIf { it.isNotEmpty() }
        val errorCode = json?.optString("error")?.trim()?.takeIf { it.isNotEmpty() }
        val message = systemMsg ?: errorDesc ?: errorCode ?: "HTTP $statusCode"
        val combined = "$message ${errorCode.orEmpty()} $rawBody".lowercase()
        val invalidGrant = combined.contains("invalid_grant") ||
            combined.contains("invalid refresh token") ||
            combined.contains("invalid_request") && combined.contains("refresh") ||
            combined.contains("invalid_token")
        return message to invalidGrant
    }

    companion object {
        const val CLIENT_ID = "MOBrBDS8blbauoSck0ZfDbtuzpyT"
        const val CLIENT_SECRET = "lsACyCD94FhDUtGTXi3QzcFE2uU1hqtDaKeqrdwj"
        const val HASH_SECRET = "28c1fdd170a5204386cb1313c7077b34f83e4aaf4aa829ce78c231e05b0bae2c"
        const val LOGIN_URL = "https://app-api.pixiv.net/web/v1/login"
        const val REDIRECT_URI = "https://app-api.pixiv.net/web/v1/users/auth/pixiv/callback"
        const val DEFAULT_TOKEN_URL = "https://oauth.secure.pixiv.net/auth/token"
        const val APP_VERSION = "6.208.0"
        const val APP_USER_AGENT = "PixivAndroidApp/$APP_VERSION (Android 14; Pixel 7)"

        private val CLIENT_TIME_FORMATTER = DateTimeFormatter
            .ofPattern("yyyy-MM-dd'T'HH:mm:ss'+00:00'")
            .withZone(ZoneOffset.UTC)

        private val RAW_CODE_REGEX = Regex("^[A-Za-z0-9._~-]{16,256}$")

        fun defaultHttpClient(allowLoopbackForTest: Boolean = false): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addNetworkInterceptor { chain ->
                val req = chain.request()
                val host = req.url.host.lowercase()
                val isOfficial = host == "oauth.secure.pixiv.net" && req.isHttps
                val isAllowedLoopback = allowLoopbackForTest &&
                    (host == "127.0.0.1" || host == "localhost")
                if (!isOfficial && !isAllowedLoopback) {
                    throw IOException("Blocked non-official OAuth token endpoint: $host")
                }
                chain.proceed(req)
            }
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .build()

        /** Generates a 43-character URL-safe PKCE `code_verifier`. */
        fun generateCodeVerifier(random: SecureRandom = SecureRandom()): String {
            val bytes = ByteArray(32)
            random.nextBytes(bytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        /** Computes the S256 PKCE `code_challenge` for [codeVerifier]. */
        fun computeCodeChallenge(codeVerifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
        }

        /** Builds the Pixiv OAuth2 PKCE login URL to open in Chrome Custom Tabs. */
        fun buildAuthorizeUrl(codeChallenge: String): String =
            "$LOGIN_URL?code_challenge=$codeChallenge&code_challenge_method=S256&client=pixiv-android"

        fun formatClientTime(epochMillis: Long): String =
            CLIENT_TIME_FORMATTER.format(Instant.ofEpochMilli(epochMillis))

        fun computeClientHash(clientTime: String): String {
            val digest = MessageDigest.getInstance("MD5")
                .digest((clientTime + HASH_SECRET).toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        /**
         * Extracts an authorization `code` from a `pixiv://account/login?code=...`
         * callback link, an `https://app-api.pixiv.net/.../callback?code=...` URL,
         * or a raw pasted authorization code.
         */
        fun extractAuthCode(input: String?): String? {
            val trimmed = input?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            ExternalPixivLinkParser.parseOAuthCallback(trimmed)?.code?.let { return it }

            val uri = runCatching { URI(trimmed) }.getOrNull()
            val scheme = uri?.scheme?.lowercase()
            if (scheme == "pixiv" || scheme == "https" || scheme == "http") {
                val query = uri.rawQuery ?: return null
                for (pair in query.split('&')) {
                    val eq = pair.indexOf('=')
                    if (eq <= 0) continue
                    val key = runCatching {
                        URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8.name())
                    }.getOrNull()
                    if (key == "code") {
                        val value = runCatching {
                            URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8.name())
                        }.getOrNull()?.trim()
                        if (!value.isNullOrEmpty()) return value
                    }
                }
                return null
            }

            return trimmed.takeIf { RAW_CODE_REGEX.matches(it) }
        }

        /** Validates and trims a pasted Pixiv `refresh_token`. */
        fun normalizeRefreshToken(input: String?): String? {
            val trimmed = input?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            if (trimmed.contains("://") || trimmed.any { it.isWhitespace() }) return null
            if (trimmed.length < 16 || trimmed.length > 512) return null
            return trimmed
        }
    }
}
