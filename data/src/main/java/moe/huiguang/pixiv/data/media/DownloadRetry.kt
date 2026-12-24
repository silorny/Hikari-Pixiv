/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.media

import kotlinx.coroutines.delay
import moe.huiguang.pixiv.data.net.PixivException
import java.io.EOFException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

internal suspend fun <T> retryDownload(
    wait: suspend (Long) -> Unit = { delay(it) },
    attempt: suspend () -> T,
): T {
    var retries = 0
    while (true) {
        try {
            return attempt()
        } catch (e: java.io.IOException) {
            val transient = when (e) {
                is PixivException -> e.code == 408 || e.code == 429 || e.code in 500..599
                is TransportFailure, is SocketException, is SocketTimeoutException, is UnknownHostException, is EOFException -> true
                else -> false
            }
            if (!transient || retries == 2) throw e
            wait(1000L shl retries++)
        }
    }
}
