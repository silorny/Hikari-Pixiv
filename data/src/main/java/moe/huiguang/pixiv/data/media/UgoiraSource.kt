/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.PixivException
import moe.huiguang.pixiv.data.net.UgoiraMetadata
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipFile

private const val MAX_ARCHIVE = 192L * 1024 * 1024

class UgoiraFrames internal constructor(private val zip: ZipFile, metadata: UgoiraMetadata) {
    private val frames = metadata.frames
    val count = frames.size
    fun delayMs(index: Int) = frames[index].delayMs

    init {
        require(zip.size() == count)
        val names = zip.entries().asSequence().map { it.name }.toSet()
        require(names.size == count && frames.all { it.name in names })
        val size = frames.sumOf { frame ->
            zip.getEntry(frame.name).size.also { require(it in 1..16L * 1024 * 1024) }
        }
        require(size <= MAX_ARCHIVE * 2)
    }

    internal fun bytes(index: Int): ByteArray {
        val entry = zip.getEntry(frames[index].name)
        return zip.getInputStream(entry).buffered().use {
            val data = it.readNBytes(entry.size.toInt())
            require(data.size.toLong() == entry.size && it.read() == -1)
            data
        }
    }

    /** Called on the player's or exporter's worker thread. Never retain a whole decoded movie. */
    fun decode(index: Int): Bitmap {
        val data = bytes(index)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, options)
        require(options.outWidth in 1..16384 && options.outHeight in 1..16384)
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while ((options.outWidth.toLong() * options.outHeight) / options.inSampleSize / options.inSampleSize > 4_194_304L) {
            options.inSampleSize *= 2
        }
        return BitmapFactory.decodeByteArray(data, 0, data.size, options)
            ?: throw PixivException("Invalid animation frame")
    }
}

/** Concurrent playback and export share a temporary archive, never an open ZipFile. */
class UgoiraSource internal constructor(
    private val client: okhttp3.OkHttpClient,
    private val partsProvider: (() -> File)?,
    private val metadata: suspend (String) -> UgoiraMetadata,
) {
    constructor(api: PixivApi, partsProvider: (() -> File)? = null) :
        this(api.client, partsProvider, api::ugoiraMetadata)

    private class Consumer(val paused: () -> Boolean, val progress: (Long, Float) -> Unit)
    private class Lease(val directory: File, val transfer: ResumableTransfer) {
        var retain = false
        val mutex = Mutex()
        val consumers = CopyOnWriteArrayList<Consumer>()
        var file: File? = null
        @Volatile var fraction = 0f
    }
    private val active = mutableMapOf<String, Lease>()
    private fun folder(parts: File, workId: String) =
        File(parts, "ugoira-" + DownloadSecurity.computeSha256Hex(workId.toByteArray()))

    internal fun discard(parts: File, workId: String) = synchronized(active) {
        val dir = folder(parts, workId)
        val readers = active.values.filter { it.directory == dir }
        if (readers.isEmpty()) {
            dir.listFiles()?.forEach { it.delete() }
            dir.delete()
        } else readers.forEach { it.retain = false }
    }

    suspend fun <T> withFrames(
        cacheDir: File,
        workId: String,
        progress: (delta: Long, fraction: Float) -> Unit = { _, _ -> },
        paused: () -> Boolean = { false },
        exportParts: File? = null,
        block: suspend (UgoiraFrames) -> T,
    ): T = withContext(Dispatchers.IO) {
        val dir = folder(exportParts ?: partsProvider?.invoke() ?: cacheDir, workId)
        val meta = metadata(workId)
        val url = meta.url.toString()
        val key = dir.path + ":" + url
        val consumer = Consumer(paused, progress)
        val lease = synchronized(active) {
            active.getOrPut(key) { Lease(dir, ResumableTransfer(dir, url, MAX_ARCHIVE)) }.also {
                it.consumers.add(consumer)
                if (exportParts != null) it.retain = true
            }
        }
        try {
            progress(0, lease.fraction)
            val file = lease.mutex.withLock {
                lease.file ?: lease.transfer.fetch(client, { delta, total, length ->
                    lease.fraction = if (length > 0) total.toFloat() / length else 0f
                    lease.consumers.forEach { it.progress(delta, lease.fraction) }
                }) {
                    // A paused export must not stall an active detail or viewer playback.
                    while (lease.consumers.all { it.paused() }) delay(150)
                }.also { lease.file = it }
            }
            while (paused()) delay(150)
            progress(0, 1f)
            ZipFile(file).use { block(UgoiraFrames(it, meta)) }.also {
                if (exportParts != null) synchronized(active) { lease.retain = false }
            }
        } catch (e: Exception) {
            if (e is java.util.zip.ZipException || e is IllegalArgumentException) {
                synchronized(active) { lease.retain = false }
            }
            throw e
        } finally {
            synchronized(active) {
                lease.consumers.remove(consumer)
                if (lease.consumers.isEmpty()) {
                    active.remove(key)
                    if (!lease.retain) {
                        lease.transfer.clear()
                        dir.delete()
                    }
                }
            }
        }
    }
}
