package moe.huiguang.pixiv.data

import kotlinx.coroutines.runBlocking
import moe.huiguang.pixiv.data.net.PixivException
import moe.huiguang.pixiv.data.media.retryDownload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.net.SocketTimeoutException

class DownloadRetryTest {
    @Test fun intermittentErrorsRecoverWithoutUnboundedRetries() = runBlocking {
        val waits = mutableListOf<Long>()
        val value = retryDownload({ waits.add(it) }) {
            when (waits.size) {
                0 -> throw SocketTimeoutException()
                1 -> throw PixivException("unavailable", 503)
                else -> 42
            }
        }
        assertEquals(42, value)
        assertEquals(listOf(1000L, 2000L), waits)
    }

    @Test fun retryBudgetDependsOnFailure() = runBlocking {
        for ((error, retries) in listOf(PixivException("busy", 429) to 2,
            PixivException("forbidden", 403) to 0, PixivException("invalid") to 0,
            java.util.concurrent.CancellationException() to 0, java.io.IOException("disk full") to 0)) {
            var waits = 0
            val thrown = runCatching { retryDownload<Unit>({ waits++ }) { throw error } }.exceptionOrNull()
            assertSame(error, thrown)
            assertEquals(retries, waits)
        }
    }
}
