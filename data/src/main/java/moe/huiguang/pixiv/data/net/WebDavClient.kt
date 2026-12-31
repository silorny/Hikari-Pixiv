/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.util.concurrent.TimeUnit
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.w3c.dom.Element

data class WebDavCredentials(
    val serverUrl: String,
    val username: String,
    val password: String,
    val remoteDir: String = "huiguang",
)

data class WebDavFileContent(
    val text: String,
    val etag: String? = null,
)

data class WebDavRemoteEntry(
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
    val lastModified: String = "",
)

open class WebDavException(
    message: String,
    val statusCode: Int? = null,
    cause: Throwable? = null,
) : IOException(message, cause)

/** Raised before socket connection when Android 17+ local-network access is not granted. */
class WebDavLocalNetworkPermissionException(
    val host: String,
    message: String = "Local network permission required to connect to $host",
    cause: Throwable? = null,
) : WebDavException(message, statusCode = null, cause = cause)

/**
 * Isolated WebDAV HTTP client with zero Pixiv headers or cookies.
 *
 * Enforces HTTPS for all non-loopback hosts, disables automatic redirects so
 * Basic Auth credentials are never forwarded across origins, and hardens XML
 * parsing against XXE/entity-expansion attacks.
 */
class WebDavClient(
    private val httpClient: OkHttpClient = defaultClient(),
) {
    constructor(isLocalNetworkAccessGranted: () -> Boolean) :
        this(defaultClient(isLocalNetworkAccessGranted))

    suspend fun testConnection(creds: WebDavCredentials): Unit = withContext(Dispatchers.IO) {
        val baseUrl = validateServerUrl(creds.serverUrl)
        val req = newRequestBuilder(baseUrl, creds)
            .method("PROPFIND", PROPFIND_MINIMAL.toRequestBody(XML_MEDIA_TYPE))
            .header("Depth", "0")
            .build()
        execute(req, creds) { resp ->
            when {
                resp.isSuccessful || resp.code == 207 -> Unit
                resp.code == 405 -> {
                    // Fallback to OPTIONS if PROPFIND is restricted on root.
                    val optReq = newRequestBuilder(baseUrl, creds)
                        .method("OPTIONS", null)
                        .build()
                    execute(optReq, creds) { optResp ->
                        if (!optResp.isSuccessful && optResp.code != 207) {
                            throw statusException("WebDAV OPTIONS", optResp.code)
                        }
                    }
                }
                else -> throw statusException("WebDAV connection test", resp.code)
            }
        }
    }

    suspend fun ensureDirectory(creds: WebDavCredentials, relativeDir: String): Unit =
        withContext(Dispatchers.IO) {
            val baseUrl = validateServerUrl(creds.serverUrl)
            val segments = normalizeSegments(relativeDir)
            var current = baseUrl
            for (seg in segments) {
                current = "$current${encodeSegment(seg)}/"
                val req = newRequestBuilder(current, creds)
                    .method("MKCOL", null)
                    .build()
                execute(req, creds) { resp ->
                    when (resp.code) {
                        in 200..299, 405, 301, 302 -> Unit
                        else -> throw statusException("WebDAV MKCOL '$seg'", resp.code)
                    }
                }
            }
        }

    suspend fun getFile(creds: WebDavCredentials, relativePath: String): WebDavFileContent? =
        withContext(Dispatchers.IO) {
            val url = resolveUrl(creds.serverUrl, relativePath)
            val req = newRequestBuilder(url, creds)
                .get()
                .build()
            execute(req, creds) { resp ->
                when {
                    resp.code == 404 -> null
                    resp.isSuccessful -> WebDavFileContent(
                        text = readLimitedBody(resp, MAX_FILE_BYTES),
                        etag = resp.header("ETag"),
                    )
                    else -> throw statusException("WebDAV GET '$relativePath'", resp.code)
                }
            }
        }

    suspend fun putFile(
        creds: WebDavCredentials,
        relativePath: String,
        content: String,
        contentType: String = "application/json; charset=utf-8",
    ): Unit = withContext(Dispatchers.IO) {
        val url = resolveUrl(creds.serverUrl, relativePath)
        val body = content.toRequestBody(contentType.toMediaType())
        val req = newRequestBuilder(url, creds)
            .put(body)
            .build()
        execute(req, creds) { resp ->
            if (!resp.isSuccessful && resp.code != 201 && resp.code != 204) {
                throw statusException("WebDAV PUT '$relativePath'", resp.code)
            }
        }
    }

    suspend fun deleteFile(creds: WebDavCredentials, relativePath: String): Unit =
        withContext(Dispatchers.IO) {
            val url = resolveUrl(creds.serverUrl, relativePath)
            val req = newRequestBuilder(url, creds)
                .delete()
                .build()
            execute(req, creds) { resp ->
                if (!resp.isSuccessful && resp.code != 404 && resp.code != 204) {
                    throw statusException("WebDAV DELETE '$relativePath'", resp.code)
                }
            }
        }

    suspend fun listFiles(creds: WebDavCredentials, relativeDir: String): List<WebDavRemoteEntry> =
        withContext(Dispatchers.IO) {
            val baseUrl = resolveUrl(creds.serverUrl, relativeDir).let {
                if (it.endsWith('/')) it else "$it/"
            }
            val req = newRequestBuilder(baseUrl, creds)
                .method("PROPFIND", PROPFIND_LIST.toRequestBody(XML_MEDIA_TYPE))
                .header("Depth", "1")
                .build()
            execute(req, creds) { resp ->
                when {
                    resp.code == 404 -> emptyList()
                    resp.isSuccessful || resp.code == 207 -> {
                        val xml = readLimitedBody(resp, MAX_XML_BYTES)
                        parsePropfindEntries(xml, baseUrl)
                    }
                    else -> throw statusException("WebDAV PROPFIND '$relativeDir'", resp.code)
                }
            }
        }

    internal fun parsePropfindEntries(xml: String, requestedDirUrl: String): List<WebDavRemoteEntry> {
        if (xml.isBlank()) return emptyList()
        // Android's factory rejects setXIncludeAware even for false. XInclude defaults to off.
        // Reject DTDs before parsing on runtimes without the optional SAX security features.
        if (xml.contains("<!DOCTYPE", ignoreCase = true)) throw WebDavException("Unexpected WebDAV XML DTD")
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        }
        val doc = runCatching {
            factory.newDocumentBuilder().apply {
                setEntityResolver { _, _ -> throw WebDavException("External WebDAV XML entity") }
            }.parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        }.getOrElse {
            throw WebDavException("Invalid WebDAV PROPFIND XML response", cause = it)
        }
        val requestedPath = runCatching { URI(requestedDirUrl).rawPath }.getOrDefault("")
            .let { decodePathSafe(it).trimEnd('/') }
        val responses = doc.getElementsByTagNameNS("*", "response")
        val entries = ArrayList<WebDavRemoteEntry>(responses.length)
        for (i in 0 until responses.length) {
            val node = responses.item(i) as? Element ?: continue
            val hrefRaw = firstChildText(node, "href").trim()
            if (hrefRaw.isEmpty()) continue
            val hrefPathRaw = if (hrefRaw.startsWith("http://") || hrefRaw.startsWith("https://")) {
                runCatching { URI(hrefRaw).rawPath }.getOrDefault(hrefRaw)
            } else {
                hrefRaw
            }
            val decodedPath = decodePathSafe(hrefPathRaw).trimEnd('/')
            if (decodedPath == requestedPath) continue
            val isDir = hrefPathRaw.endsWith('/') || hasCollectionResourceType(node)
            val name = decodedPath.substringAfterLast('/')
            if (name.isEmpty()) continue
            val size = firstChildText(node, "getcontentlength").toLongOrNull() ?: 0L
            val lastMod = firstChildText(node, "getlastmodified").trim()
            entries.add(
                WebDavRemoteEntry(
                    name = name,
                    isDirectory = isDir,
                    sizeBytes = size,
                    lastModified = lastMod,
                ),
            )
        }
        return entries
    }

    private fun firstChildText(parent: Element, localName: String): String {
        val list = parent.getElementsByTagNameNS("*", localName)
        return if (list.length > 0) list.item(0)?.textContent.orEmpty() else ""
    }

    private fun hasCollectionResourceType(response: Element): Boolean {
        val types = response.getElementsByTagNameNS("*", "resourcetype")
        for (i in 0 until types.length) {
            val rt = types.item(i) as? Element ?: continue
            if (rt.getElementsByTagNameNS("*", "collection").length > 0) return true
        }
        return false
    }

    private fun decodePathSafe(raw: String): String =
        runCatching { URLDecoder.decode(raw.replace("+", "%2B"), Charsets.UTF_8.name()) }.getOrDefault(raw)

    private fun <T> execute(
        request: Request,
        creds: WebDavCredentials,
        block: (okhttp3.Response) -> T,
    ): T {
        return try {
            httpClient.newCall(request).execute().use(block)
        } catch (e: WebDavException) {
            throw e
        } catch (e: LocalNetworkPermissionDeniedException) {
            throw WebDavLocalNetworkPermissionException(
                host = e.host,
                message = e.message ?: "Local network permission required",
                cause = e,
            )
        } catch (e: Exception) {
            throw WebDavException(redact(e.message ?: "WebDAV network error", creds), cause = e)
        }
    }

    private fun newRequestBuilder(url: String, creds: WebDavCredentials): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", "HuiguangWebDAV/1.0")
        if (creds.username.isNotEmpty() || creds.password.isNotEmpty()) {
            builder.header("Authorization", Credentials.basic(creds.username, creds.password, Charsets.UTF_8))
        }
        return builder
    }

    private fun validateServerUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) throw WebDavException("WebDAV server URL is empty")
        val httpUrl = trimmed.toHttpUrlOrNull()
            ?: throw WebDavException("Invalid WebDAV server URL")
        val host = httpUrl.host.lowercase()
        val isLoopback = host == "127.0.0.1" || host == "localhost" || host == "::1" || host == "[::1]"
        if (httpUrl.scheme != "https" && !(httpUrl.scheme == "http" && isLoopback)) {
            throw WebDavException("WebDAV server URL must use HTTPS")
        }
        if (httpUrl.username.isNotEmpty() || httpUrl.password.isNotEmpty()) {
            throw WebDavException("WebDAV server URL must not contain embedded credentials")
        }
        if (httpUrl.query != null || httpUrl.fragment != null) {
            throw WebDavException("WebDAV server URL must not contain query parameters or fragments")
        }
        return if (trimmed.endsWith('/')) trimmed else "$trimmed/"
    }

    private fun readLimitedBody(response: okhttp3.Response, maxBytes: Long): String {
        val declared = response.body.contentLength()
        if (declared > maxBytes) {
            throw WebDavException("WebDAV response exceeds maximum allowed size")
        }
        val source = response.body.source()
        source.request(maxBytes + 1)
        if (source.buffer.size > maxBytes) {
            throw WebDavException("WebDAV response exceeds maximum allowed size")
        }
        return source.buffer.readUtf8()
    }

    private fun resolveUrl(serverUrl: String, relativePath: String): String {
        val base = validateServerUrl(serverUrl)
        val encoded = normalizeSegments(relativePath).joinToString("/") { encodeSegment(it) }
        return if (encoded.isEmpty()) base else "$base$encoded"
    }

    private fun normalizeSegments(path: String): List<String> =
        path.split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "." && it != ".." }

    private fun encodeSegment(segment: String): String =
        java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")

    private fun statusException(op: String, code: Int): WebDavException {
        val hint = when (code) {
            401 -> "Authentication failed (HTTP 401)"
            403 -> "Access denied (HTTP 403)"
            404 -> "Remote path not found (HTTP 404)"
            409 -> "Remote parent directory missing (HTTP 409)"
            507 -> "Insufficient remote storage (HTTP 507)"
            else -> "$op failed (HTTP $code)"
        }
        return WebDavException(hint, statusCode = code)
    }

    private fun redact(message: String, creds: WebDavCredentials): String {
        var safe = message
        if (creds.password.isNotEmpty()) {
            safe = safe.replace(creds.password, "***")
        }
        safe = safe.replace(Regex("Basic\\s+[A-Za-z0-9+/=]+", RegexOption.IGNORE_CASE), "Basic ***")
        return safe
    }

    companion object {
        private const val MAX_FILE_BYTES = 16L * 1024 * 1024
        private const val MAX_XML_BYTES = 2L * 1024 * 1024
        private val XML_MEDIA_TYPE = "application/xml; charset=utf-8".toMediaType()
        private const val PROPFIND_MINIMAL =
            """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/></d:prop></d:propfind>"""
        private const val PROPFIND_LIST =
            """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/><d:getlastmodified/></d:prop></d:propfind>"""

        fun defaultClient(
            isLocalNetworkAccessGranted: () -> Boolean = { true },
        ): OkHttpClient = OkHttpClient.Builder()
            .cookieJar(CookieJar.NO_COOKIES)
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(LocalNetworkAddress.createGuardInterceptor(isGranted = isLocalNetworkAccessGranted))
            .dns(LocalNetworkAddress.createGuardedDns(isGranted = isLocalNetworkAccessGranted))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
