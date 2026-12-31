/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.comments

import coil3.Uri
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale

/**
 * Dedicated disk cache for Pixiv comment emoji and stamp images so small,
 * frequently reused comment stickers are never evicted by the main artwork cache.
 */
class CommentMediaDiskCache(
    private val cacheDir: File,
    private val client: OkHttpClient,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
) {
    private val lock = Any()

    fun isCommentMediaUrl(rawUrl: String): Boolean {
        val lower = rawUrl.lowercase(Locale.ROOT)
        if (!lower.startsWith("https://")) return false
        val afterScheme = lower.substring(8)
        val host = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        if (host != "s.pximg.net" && host != "i.pximg.net") return false
        val path = "/" + afterScheme.substringAfter('/', missingDelimiterValue = "")
        return path.contains("/common/images/emoji/") || path.contains("/common/images/stamp/")
    }

    fun clear() = synchronized(lock) {
        runCatching { cacheDir.deleteRecursively() }
    }

    fun fetcherFactory(): Fetcher.Factory<Uri> = Fetcher.Factory { data, options, _ ->
        val rawUrl = data.toString()
        if (!isCommentMediaUrl(rawUrl)) return@Factory null
        CommentMediaFetcher(rawUrl, options)
    }

    private inner class CommentMediaFetcher(
        private val url: String,
        private val options: Options,
    ) : Fetcher {
        override suspend fun fetch(): FetchResult = withContext(Dispatchers.IO) {
            val file = fileForUrl(url)
            if (file.exists() && file.length() > 0L) {
                runCatching { file.setLastModified(System.currentTimeMillis()) }
                return@withContext SourceFetchResult(
                    source = ImageSource(
                        file = file.toOkioPath(),
                        fileSystem = FileSystem.SYSTEM,
                        diskCacheKey = file.name,
                    ),
                    mimeType = mimeTypeForUrl(url),
                    dataSource = DataSource.DISK,
                )
            }
            val request = Request.Builder().url(url).get().build()
            val bytes = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Comment media HTTP ${response.code}")
                }
                response.body.bytes()
            }
            if (bytes.isEmpty()) {
                throw IOException("Comment media empty body")
            }
            synchronized(lock) {
                cacheDir.mkdirs()
                val tmp = File(cacheDir, "${file.name}.tmp")
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(file)) {
                    file.writeBytes(bytes)
                    tmp.delete()
                }
                pruneIfNeededLocked()
            }
            SourceFetchResult(
                source = ImageSource(
                    file = file.toOkioPath(),
                    fileSystem = FileSystem.SYSTEM,
                    diskCacheKey = file.name,
                ),
                mimeType = mimeTypeForUrl(url),
                dataSource = DataSource.NETWORK,
            )
        }
    }

    private fun fileForUrl(url: String): File {
        val ext = url.substringBefore('?').substringBefore('#').substringAfterLast('.', missingDelimiterValue = "")
            .lowercase(Locale.ROOT)
            .takeIf { it in ALLOWED_EXTENSIONS }
            ?: "bin"
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        val hex = buildString(digest.size * 2) {
            for (b in digest) {
                val v = b.toInt() and 0xFF
                append(HEX[v ushr 4])
                append(HEX[v and 0x0F])
            }
        }
        return File(cacheDir, "$hex.$ext")
    }

    private fun pruneIfNeededLocked() {
        val files = cacheDir.listFiles() ?: return
        var total = 0L
        val entries = ArrayList<File>(files.size)
        for (f in files) {
            if (!f.isFile) continue
            if (f.name.endsWith(".tmp")) continue
            total += f.length()
            entries += f
        }
        if (total <= maxBytes) return
        entries.sortBy { it.lastModified() }
        for (f in entries) {
            if (total <= maxBytes * 3 / 4) break
            val len = f.length()
            if (f.delete()) total -= len
        }
    }

    private fun mimeTypeForUrl(url: String): String? {
        val clean = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        return when {
            clean.endsWith(".png") -> "image/png"
            clean.endsWith(".jpg") || clean.endsWith(".jpeg") -> "image/jpeg"
            clean.endsWith(".webp") -> "image/webp"
            clean.endsWith(".gif") -> "image/gif"
            else -> null
        }
    }

    companion object {
        const val DEFAULT_MAX_BYTES = 24L * 1024L * 1024L
        private val ALLOWED_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif")
        private val HEX = "0123456789abcdef".toCharArray()
    }
}
