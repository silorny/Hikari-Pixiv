/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.reader

import android.graphics.Typeface
import android.os.Environment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.huiguang.pixiv.data.store.ReaderFontFamily
import java.io.File
import java.util.Locale

// Some ROMs map both generic families to the same CJK fallback. Only explicitly
// selected faces opt into Noto's regional collection; System follows the ROM.
@Composable
internal fun readerTypeface(choice: ReaderFontFamily, languageTag: String): FontFamily {
    if (choice == ReaderFontFamily.SYSTEM) return FontFamily.Default
    val locale = Locale.forLanguageTag(languageTag)
    val index = when (locale.language) {
        "ja" -> 0
        "ko" -> 1
        "zh" -> when {
            locale.script == "Hans" -> 2
            locale.country == "HK" || locale.country == "MO" -> 4
            locale.country == "TW" || locale.script == "Hant" -> 3
            else -> 2
        }
        else -> 2
    }
    val serif = choice == ReaderFontFamily.SERIF
    val fallback = if (serif) FontFamily.Serif else FontFamily.SansSerif
    val family by produceState<FontFamily>(fallback, choice, index) {
        value = withContext(Dispatchers.IO) {
            val file = File(Environment.getRootDirectory(), if (serif) {
                "fonts/NotoSerifCJK-Regular.ttc"
            } else {
                "fonts/NotoSansCJK-Regular.ttc"
            })
            runCatching {
                if (!file.isFile) return@runCatching null
                Typeface.Builder(file).setTtcIndex(index).build()?.let { FontFamily(it) }
            }.getOrNull() ?: fallback
        }
    }
    return family
}
