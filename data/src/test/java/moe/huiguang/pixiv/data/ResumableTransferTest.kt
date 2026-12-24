package moe.huiguang.pixiv.data

import kotlinx.coroutines.runBlocking
import moe.huiguang.pixiv.data.media.ResumableTransfer
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CancellationException

class ResumableTransferTest {
    @get:Rule val temp = TemporaryFolder()
    private val url = "https://i.pximg.net/test.jpg"
    private val bytes = ByteArray(110000) { (it % 231).toByte() }
    private val tag = "\"original\""
    private fun transfer() = ResumableTransfer(temp.root, url, bytes.size.toLong())
    private fun client(reply: (Request) -> Response) = OkHttpClient.Builder().addInterceptor {
        reply(it.request())
    }.build()
    private fun Request.reply(code: Int, body: ByteArray, etag: String = tag, range: String? = null) =
        Response.Builder().request(this).protocol(Protocol.HTTP_1_1).code(code).message("test")
            .body(body.toResponseBody()).header("ETag", etag).apply {
                if (range != null) header("Content-Range", range)
            }.build()

    private suspend fun interrupt(etag: String = tag): Int {
        var count = 0
        val error = runCatching {
            transfer().fetch(client { it.reply(200, bytes, etag) }, { n, total, _ ->
                if (n > 0) {
                    count = total.toInt()
                    throw CancellationException()
                }
            })
        }.exceptionOrNull()
        assertTrue(error is CancellationException)
        assertTrue(count in 1 until bytes.size)
        return count
    }

    @Test fun resumedFileIncludesPrefixButSpeedDoesNot() = runBlocking {
        val start = interrupt()
        var transferred = 0L
        val http = client {
            assertEquals("identity", it.header("Accept-Encoding"))
            assertEquals("bytes=$start-", it.header("Range"))
            assertEquals(tag, it.header("If-Range"))
            it.reply(206, bytes.copyOfRange(start, bytes.size), range = "bytes $start-109999/110000")
        }
        transfer().publish(http, { n, _, _ -> transferred += n }) { assertArrayEquals(bytes, it.readBytes()) }
        assertEquals(bytes.size.toLong() - start, transferred)
        assertTrue(temp.root.listFiles()!!.isEmpty())
    }

    @Test fun invalidRangesAndChangedValidatorsNeverSpliceFiles() = runBlocking {
        for (mode in listOf("416", "offset", "tag", "length", "ignored", "weak")) {
            val start = interrupt(if (mode == "weak") "W/$tag" else tag)
            val replacement = ByteArray(bytes.size) { 31 }
            var calls = 0
            val http = client {
                calls++
                when {
                    it.header("Range") == null || mode == "ignored" -> it.reply(200, replacement)
                    mode == "416" -> it.reply(416, byteArrayOf())
                    else -> it.reply(206, replacement.copyOfRange(start, replacement.size),
                        if (mode == "tag") "\"new\"" else tag, when (mode) {
                            "offset" -> "bytes 0-109999/110000"
                            "length" -> "bytes $start-109999/120000"
                            else -> "bytes $start-109999/110000"
                        })
                }
            }
            transfer().publish(http, { _, _, _ -> }) { assertArrayEquals(replacement, it.readBytes()) }
            assertEquals(mode, if (mode in listOf("ignored", "weak")) 1 else 2, calls)
        }
    }

    @Test fun failedPublicationPreservesFullBodyForRevalidation() = runBlocking {
        val http = client { it.reply(200, bytes) }
        runCatching { transfer().publish(http, { _, _, _ -> }) { error("destination unavailable") } }
        transfer().publish(client {
            assertEquals(tag, it.header("If-None-Match"))
            it.reply(304, byteArrayOf())
        }, { _, _, _ -> }) { assertArrayEquals(bytes, it.readBytes()) }
    }
}
