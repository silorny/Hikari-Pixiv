/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.nav

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View.MeasureSpec
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.IntRect
import androidx.core.graphics.createBitmap
import com.itos.coui.layout.CouiPageDefaults
import moe.huiguang.pixiv.App
import moe.huiguang.pixiv.data.store.ThemeMode
import moe.huiguang.pixiv.design.HikariTheme
import moe.huiguang.pixiv.ui.settings.SettingsEntry

internal data class SettingsEntryState(
    val dark: Boolean,
    val summary: ThemeMode?,
    val legacy: Boolean = false,
) {
    companion object {
        fun read(activity: Activity, appearance: Boolean): SettingsEntryState {
            val settings = (activity.application as App).container.settings.state.value
            val mode = settings.themeMode
            val dark = when (mode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> activity.resources.configuration.uiMode and
                    Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            }
            return SettingsEntryState(dark, mode.takeIf { appearance }, legacy = settings.legacySettingsLayout)
        }
    }

    // The source Activity is stopped. Render only the changed row in the foreground
    // Activity, with the same measured size and visible crop as its original capture.
    fun render(activity: Activity, full: IntRect, crop: IntRect): Pair<Bitmap, Int> {
        val parent = activity.findViewById<ViewGroup>(android.R.id.content)
        val view = ComposeView(activity)
        var color = 0
        view.setContent {
            HikariTheme(darkTheme = dark) {
                // The dark card is translucent. Match PixelCopy's opaque, composited pixels.
                val colors = CouiPageDefaults.themeColors()
                val card = colors.card.compositeOver(colors.background)
                color = card.toArgb()
                Box(Modifier.background(card)) { SettingsEntry(summary, showIcon = !legacy) {} }
            }
        }
        val bitmap = createBitmap(crop.width, crop.height)
        try {
            parent.addView(view)
            view.measure(MeasureSpec.makeMeasureSpec(full.width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(full.height, MeasureSpec.EXACTLY))
            view.layout(0, 0, full.width, full.height)
            val canvas = Canvas(bitmap)
            canvas.translate(-crop.left.toFloat(), -crop.top.toFloat())
            view.draw(canvas)
        } finally {
            parent.removeView(view)
            view.disposeComposition()
        }
        return bitmap to color
    }
}
