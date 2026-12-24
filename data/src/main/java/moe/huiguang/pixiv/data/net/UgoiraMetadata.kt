/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject

internal data class UgoiraFrame(val name: String, val delayMs: Int)
internal data class UgoiraMetadata(val url: HttpUrl, val frames: List<UgoiraFrame>)

internal fun parseUgoiraMetadata(body: JSONObject): UgoiraMetadata {
    val url = sequenceOf(body.optString("originalSrc"), body.optString("src"),
        body.optJSONObject("zip_urls")?.optString("medium").orEmpty())
        .first { it.isNotBlank() && it != "null" }.toHttpUrl()
    require(url.isHttps && url.port == 443 && url.host.endsWith(".pximg.net") &&
        url.username.isEmpty() && url.password.isEmpty() && url.encodedPath.endsWith(".zip"))
    val frames = body.getJSONArray("frames")
    require(frames.length() in 1..3000)
    val names = mutableSetOf<String>()
    val pattern = Regex("""[a-zA-Z0-9_-]{1,100}\.(?:jpe?g|png|webp)""", RegexOption.IGNORE_CASE)
    return UgoiraMetadata(url, List(frames.length()) { i ->
        val item = frames.getJSONObject(i)
        val name = item.getString("file")
        val delay = item.getLong("delay")
        require(pattern.matches(name) && names.add(name) && delay in 1..655350L)
        UgoiraFrame(name, delay.toInt())
    })
}
