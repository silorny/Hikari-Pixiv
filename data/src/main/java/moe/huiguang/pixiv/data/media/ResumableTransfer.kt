/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.media

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.huiguang.pixiv.data.net.PixivException
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

internal fun File.replaceAtomically(text: String) {
    val tmp = File(parentFile, "$name.tmp")
    tmp.outputStream().use { it.write(text.toByteArray()); it.fd.sync() }
    Files.move(tmp.toPath(), toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
}

internal class TransportFailure(cause: IOException) : IOException("Interrupted download", cause)

/** One private partial per resource. Never append unless both representation and offset match. */
internal class ResumableTransfer(private val dir: File, private val url: String, private val limit: Long) {
    private val key = DownloadSecurity.computeSha256Hex(url.toByteArray())
    private val part = File(dir, "$key.part")
    private val info = File(dir, "$key.json")
    private val lock = locks[key.take(2).toInt(16)]

    fun clear() {
        info.delete()
        part.delete()
    }

    suspend fun discard() = lock.withLock { clear() }

    suspend fun <T> publish(
        client: OkHttpClient,
        progress: (Long, Long, Long) -> Unit,
        allowMediaUrl: (String) -> Boolean = ImageDownloader::isAllowedMediaUrl,
        save: suspend (File) -> T,
    ): T = lock.withLock {
        val file = fetch(client, progress, allowMediaUrl = allowMediaUrl)
        save(file).also { clear() }
    }

    // ZIP consumers own an exclusive lease until the last reader closes the archive.
    suspend fun fetch(
        client: OkHttpClient,
        progress: (Long, Long, Long) -> Unit,
        allowMediaUrl: (String) -> Boolean = ImageDownloader::isAllowedMediaUrl,
        beforeRead: suspend () -> Unit = {},
    ): File {
        dir.mkdirs()
        if (!allowMediaUrl(url)) throw PixivException("Blocked untrusted media URL")
        val http = client.newBuilder().followRedirects(false).readTimeout(90, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS).build()
        val length = part.length()
        val prior = runCatching { JSONObject(info.readText()) }.getOrNull()
        val total = prior?.optLong("size", -1) ?: -1L
        val token = prior?.optString("validator").orEmpty()
        val resume = token.isNotEmpty() && length in 1..total && total <= limit
        if (resume) {
            val request = request().apply {
                if (length == total) {
                    header(if (token.startsWith('"')) "If-None-Match" else "If-Modified-Since", token)
                } else {
                    header("Range", "bytes=$length-")
                    header("If-Range", token)
                }
            }.build()
            val ok = execute(http, request) { response ->
                when (response.code) {
                    304 -> length == total && (response.validator().let { it.isEmpty() || it == token })
                    200 -> receive(response, 0, -1, progress, beforeRead)
                    206 -> {
                        val range = response.header("Content-Range")
                        val count = response.body.contentLength()
                        val valid = length < total && range == "bytes $length-${total - 1}/$total" &&
                            (count == -1L || count == total - length) && response.validator() == token
                        valid && receive(response, length, total, progress, beforeRead)
                    }
                    412, 416 -> false
                    else -> throw PixivException("HTTP ${response.code}", response.code)
                }
            }
            if (ok) {
                progress(0L, part.length(), part.length())
                return part
            }
        }
        clear()
        execute(http, request().build()) { response ->
            if (response.code != 200) throw PixivException("HTTP ${response.code}", response.code)
            receive(response, 0, -1, progress, beforeRead)
        }
        return part
    }

    private fun request() = Request.Builder().url(url).header("Accept-Encoding", "identity")

    private fun Response.validator(): String {
        val tag = header("ETag")
        if (tag != null) return tag.takeIf { it.matches(strongEtag) }.orEmpty()
        // Only use a modification date old enough to be a strong validator.
        return runCatching {
            val modified = requireNotNull(header("Last-Modified"))
            val fmt = DateTimeFormatter.RFC_1123_DATE_TIME
            val age = ZonedDateTime.parse(header("Date"), fmt).toEpochSecond() -
                ZonedDateTime.parse(modified, fmt).toEpochSecond()
            modified.takeIf { age >= 60 }.orEmpty()
        }.getOrNull().orEmpty()
    }

    private suspend fun execute(http: OkHttpClient, request: Request, consume: suspend (Response) -> Boolean) =
        coroutineScope {
            val call = http.newCall(request)
            // Close the socket even when the IO thread is blocked in execute/read.
            val watch = launch(start = CoroutineStart.UNDISPATCHED) {
                try { awaitCancellation() } finally { call.cancel() }
            }
            try {
                val response = try { call.execute() } catch (e: IOException) {
                    ensureActive()
                    throw TransportFailure(e)
                }
                response.use { ensureActive(); consume(it) }
            } finally {
                watch.cancel()
            }
        }

    private suspend fun receive(
        response: Response, offset: Long, knownLength: Long,
        progress: (Long, Long, Long) -> Unit, beforeRead: suspend () -> Unit,
    ): Boolean {
        val expected = if (offset == 0L) response.body.contentLength() else knownLength
        if (expected > limit || !response.header("Content-Encoding", "identity").equals("identity", true)) {
            throw PixivException("Invalid media size or encoding")
        }
        var downloaded = offset
        val input = response.body.byteStream()
        FileOutputStream(part, offset > 0L).use { output ->
            if (offset == 0L) {
                info.replaceAtomically(JSONObject().put("size", expected).put("validator", response.validator()).toString())
            }
            progress(0, downloaded, expected)
            val buffer = ByteArray(32768)
            while (true) {
                currentCoroutineContext().ensureActive()
                beforeRead()
                val n = try { input.read(buffer) } catch (e: IOException) {
                    currentCoroutineContext().ensureActive()
                    throw TransportFailure(e)
                }
                if (n < 0) break
                downloaded += n
                if (downloaded > limit || (expected >= 0 && downloaded > expected)) {
                    info.delete()
                    throw PixivException("Invalid media length")
                }
                output.write(buffer, 0, n)
                progress(n.toLong(), downloaded, expected)
            }
            if (downloaded == 0L || (expected >= 0 && downloaded != expected)) throw EOFException("Incomplete body")
        }
        return true
    }

    private companion object {
        val locks = Array(256) { Mutex() }
        val strongEtag = Regex(""""[!#-~]*"""")
    }
}
