/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data

import kotlinx.coroutines.runBlocking
import moe.huiguang.pixiv.data.media.UgoiraSource
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import moe.huiguang.pixiv.data.media.UgoiraFrames
import moe.huiguang.pixiv.data.net.parseUgoiraMetadata
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class UgoiraSourceTest {
    private val json = """{"zip_urls":{"medium":"https://i.pximg.net/img-zip-ugoira/test.zip"},
        "frames":[{"file":"2.jpg","delay":110},{"file":"1.jpg","delay":30}]}"""

    @Test fun respectsManifestOrderAndTiming() {
        val app = parseUgoiraMetadata(JSONObject(json))
        val web = JSONObject(json).apply {
            remove("zip_urls")
            put("src", "https://i.pximg.net/preview.zip")
            put("originalSrc", app.url.toString())
        }
        assertEquals(app, parseUgoiraMetadata(web))
        val file = File.createTempFile("frames", ".zip")
        try {
            ZipOutputStream(file.outputStream()).use { stream ->
                for (i in 1..2) {
                    stream.putNextEntry(ZipEntry("$i.jpg"))
                    stream.write(i)
                }
            }
            ZipFile(file).use { zip ->
                val frames = UgoiraFrames(zip, app)
                assertEquals(2, frames.bytes(0).single().toInt())
                assertEquals(30, frames.delayMs(1))
                assertTrue(runCatching { UgoiraFrames(zip, app.copy(frames = app.frames.take(1))) }.isFailure)
            }
        } finally {
            file.delete()
        }
    }

    @Test fun rejectsUntrustedOrInvalidMetadata() {
        listOf("https" to "http", "pximg.net" to "pximg.net.example.com", "1.jpg" to "../1.jpg",
            "1.jpg" to "2.jpg", "110" to "-1").forEach { (from, to) ->
            assertTrue(runCatching { parseUgoiraMetadata(JSONObject(json.replace(from, to))) }.isFailure)
        }
    }

    @get:Rule val temp = TemporaryFolder()

    @Test fun interruptedExportUsesRangeAfterRecreationAndSharesArchiveWithPlayback() = runBlocking {
        val bytes = java.io.ByteArrayOutputStream().also { output ->
            ZipOutputStream(output).use { zip ->
                for (i in 1..2) {
                    zip.putNextEntry(ZipEntry("$i.jpg"))
                    zip.write(kotlin.random.Random(i).nextBytes(65000))
                }
            }
        }.toByteArray()
        var requests = 0
        var prefix = 0L
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val start = prefix.toInt()
            if (++requests == 2) assertEquals("bytes=$start-", request.header("Range"))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(if (start == 0) 200 else 206)
                .message("test").header("ETag", "\"zip\"").apply {
                    if (start > 0) header("Content-Range", "bytes $start-${bytes.lastIndex}/${bytes.size}")
                }.body(bytes.copyOfRange(start, bytes.size).toResponseBody()).build()
        }.build()
        val dir = temp.root
        fun source() = UgoiraSource(http, { dir }) { parseUgoiraMetadata(JSONObject(json)) }
        val failure = runCatching {
            source().withFrames(dir, "1", progress = { n, _ ->
                if (n > 0) { prefix = n; throw java.io.EOFException() }
            }, exportParts = dir) { error("incomplete") }
        }.exceptionOrNull()
        assertTrue(failure is java.io.EOFException)
        val restored = source()
        restored.withFrames(dir, "1", exportParts = dir) { frames ->
            assertEquals(2, frames.count)
            restored.withFrames(dir, "1") { assertTrue(frames.bytes(0).contentEquals(it.bytes(0))) }
        }
        assertEquals(2, requests)
        assertTrue(dir.listFiles()!!.isEmpty())
    }
}
