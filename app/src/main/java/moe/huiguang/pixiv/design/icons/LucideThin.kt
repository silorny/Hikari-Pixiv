/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 * (Applies to Hikari's Kotlin wrapper code below; derived icon geometry remains
 * subject to the Lucide ISC and Feather MIT licenses below.)
 *
 * Contains modified vector path definitions derived from Lucide Icons and Feather Icons.
 *
 * ISC License (Lucide Icons)
 * Copyright (c) 2026 Lucide Icons and Contributors
 * Permission to use, copy, modify, and/or distribute this software for any purpose with or
 * without fee is hereby granted, provided that the above copyright notice and this permission
 * notice appear in all copies.
 *
 * MIT License (Feather Icons)
 * Copyright (c) 2013-present Cole Bemis
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software
 * and associated documentation files (the "Software"), to deal in the Software without
 * restriction, including without limitation the rights to use, copy, modify, merge, publish,
 * distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the
 * Software is furnished to do so, subject to the following conditions:
 * The above copyright notice and this permission notice shall be included in all copies or
 * substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING
 * BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
 * NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM,
 * DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
package moe.huiguang.pixiv.design.icons

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath
import com.composables.icons.lucide.ArrowDown
import com.composables.icons.lucide.ArrowUp
import com.composables.icons.lucide.ArrowUpToLine
import com.composables.icons.lucide.Bell
import com.composables.icons.lucide.Bookmark
import com.composables.icons.lucide.BookmarkCheck
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.ChevronUp
import com.composables.icons.lucide.CircleUserRound
import com.composables.icons.lucide.Cloud
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.Download
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.Eye
import com.composables.icons.lucide.EyeOff
import com.composables.icons.lucide.FileOutput
import com.composables.icons.lucide.FileText
import com.composables.icons.lucide.Folder
import com.composables.icons.lucide.Globe
import com.composables.icons.lucide.GripVertical
import com.composables.icons.lucide.Hand
import com.composables.icons.lucide.HardDrive
import com.composables.icons.lucide.Hash
import com.composables.icons.lucide.History
import com.composables.icons.lucide.IdCard
import com.composables.icons.lucide.Image
import com.composables.icons.lucide.Info
import com.composables.icons.lucide.Keyboard
import com.composables.icons.lucide.Languages
import com.composables.icons.lucide.Layers
import com.composables.icons.lucide.LayoutGrid
import com.composables.icons.lucide.LayoutList
import com.composables.icons.lucide.Link2
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Maximize2
import com.composables.icons.lucide.MessageCircle
import com.composables.icons.lucide.Minus
import com.composables.icons.lucide.Moon
import com.composables.icons.lucide.Palette
import com.composables.icons.lucide.Paperclip
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.RotateCcw
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.Share2
import com.composables.icons.lucide.ShieldCheck
import com.composables.icons.lucide.SlidersHorizontal
import com.composables.icons.lucide.Smile
import com.composables.icons.lucide.Sparkles
import com.composables.icons.lucide.Sun
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.Users
import com.composables.icons.lucide.X
import com.composables.icons.lucide.Zap

/**
 * Lucide glyphs normalized to COUI's optical stroke weight.
 *
 * COUI system icons use ~1.4dp strokes at a 24dp box (`coui_back_filled` is
 * 1.4), while Lucide ships 2f. Rendering Lucide at its default weight next to
 * `CouiIcons` makes downloads / external links look heavier than the heart or
 * the bottom-bar icons. This object rebuilds the selected Lucide vectors with
 * a 1.4f stroke, keeping the Lucide path data and license.
 */
object LucideThin {
    private const val STROKE_WIDTH = 1.4f

    val ArrowDown: ImageVector = Lucide.ArrowDown.withStrokeWidth(STROKE_WIDTH)
    val ArrowUp: ImageVector = Lucide.ArrowUp.withStrokeWidth(STROKE_WIDTH)
    val ArrowUpToLine: ImageVector = Lucide.ArrowUpToLine.withStrokeWidth(STROKE_WIDTH)
    val Bell: ImageVector = Lucide.Bell.withStrokeWidth(STROKE_WIDTH)
    val Bookmark: ImageVector = Lucide.Bookmark.withStrokeWidth(STROKE_WIDTH)
    val BookmarkCheck: ImageVector = Lucide.BookmarkCheck.withStrokeWidth(STROKE_WIDTH)
    val Check: ImageVector = Lucide.Check.withStrokeWidth(STROKE_WIDTH)
    val ChevronDown: ImageVector = Lucide.ChevronDown.withStrokeWidth(STROKE_WIDTH)
    val ChevronLeft: ImageVector = Lucide.ChevronLeft.withStrokeWidth(STROKE_WIDTH)
    val ChevronRight: ImageVector = Lucide.ChevronRight.withStrokeWidth(STROKE_WIDTH)
    val ChevronUp: ImageVector = Lucide.ChevronUp.withStrokeWidth(STROKE_WIDTH)
    val CircleUserRound: ImageVector = Lucide.CircleUserRound.withStrokeWidth(STROKE_WIDTH)
    val Cloud: ImageVector = Lucide.Cloud.withStrokeWidth(STROKE_WIDTH)
    val Copy: ImageVector = Lucide.Copy.withStrokeWidth(STROKE_WIDTH)
    val Download: ImageVector = Lucide.Download.withStrokeWidth(STROKE_WIDTH)
    val ExternalLink: ImageVector = Lucide.ExternalLink.withStrokeWidth(STROKE_WIDTH, autoMirror = true)
    val Eye: ImageVector = Lucide.Eye.withStrokeWidth(STROKE_WIDTH)
    val EyeOff: ImageVector = Lucide.EyeOff.withStrokeWidth(STROKE_WIDTH)
    val FileOutput: ImageVector = Lucide.FileOutput.withStrokeWidth(STROKE_WIDTH, autoMirror = true)
    val FileText: ImageVector = Lucide.FileText.withStrokeWidth(STROKE_WIDTH)
    val Folder: ImageVector = Lucide.Folder.withStrokeWidth(STROKE_WIDTH)
    val Globe: ImageVector = Lucide.Globe.withStrokeWidth(STROKE_WIDTH)
    val GripVertical: ImageVector = Lucide.GripVertical.withStrokeWidth(STROKE_WIDTH)
    val Hand: ImageVector = Lucide.Hand.withStrokeWidth(STROKE_WIDTH)
    val HardDrive: ImageVector = Lucide.HardDrive.withStrokeWidth(STROKE_WIDTH)
    val Hash: ImageVector = Lucide.Hash.withStrokeWidth(STROKE_WIDTH)
    val History: ImageVector = Lucide.History.withStrokeWidth(STROKE_WIDTH)
    val IdCard: ImageVector = Lucide.IdCard.withStrokeWidth(STROKE_WIDTH)
    val Image: ImageVector = Lucide.Image.withStrokeWidth(STROKE_WIDTH)
    val Info: ImageVector = Lucide.Info.withStrokeWidth(STROKE_WIDTH)
    val Keyboard: ImageVector = Lucide.Keyboard.withStrokeWidth(STROKE_WIDTH)
    val Languages: ImageVector = Lucide.Languages.withStrokeWidth(STROKE_WIDTH)
    val Layers: ImageVector = Lucide.Layers.withStrokeWidth(STROKE_WIDTH)
    val LayoutGrid: ImageVector = Lucide.LayoutGrid.withStrokeWidth(STROKE_WIDTH)
    val LayoutList: ImageVector = Lucide.LayoutList.withStrokeWidth(STROKE_WIDTH, autoMirror = true)
    val Link2: ImageVector = Lucide.Link2.withStrokeWidth(STROKE_WIDTH)
    val Maximize2: ImageVector = Lucide.Maximize2.withStrokeWidth(STROKE_WIDTH)
    val MessageCircle: ImageVector = Lucide.MessageCircle.withStrokeWidth(STROKE_WIDTH)
    val Minus: ImageVector = Lucide.Minus.withStrokeWidth(STROKE_WIDTH)
    val Moon: ImageVector = Lucide.Moon.withStrokeWidth(STROKE_WIDTH)
    val Palette: ImageVector = Lucide.Palette.withStrokeWidth(STROKE_WIDTH)
    val Paperclip: ImageVector = Lucide.Paperclip.withStrokeWidth(STROKE_WIDTH)
    val Pause: ImageVector = Lucide.Pause.withStrokeWidth(STROKE_WIDTH)
    val Play: ImageVector = Lucide.Play.withStrokeWidth(STROKE_WIDTH)
    val Plus: ImageVector = Lucide.Plus.withStrokeWidth(STROKE_WIDTH)
    val RotateCcw: ImageVector = Lucide.RotateCcw.withStrokeWidth(STROKE_WIDTH)
    val Search: ImageVector = Lucide.Search.withStrokeWidth(STROKE_WIDTH)
    val Share2: ImageVector = Lucide.Share2.withStrokeWidth(STROKE_WIDTH)
    val ShieldCheck: ImageVector = Lucide.ShieldCheck.withStrokeWidth(STROKE_WIDTH)
    val SlidersHorizontal: ImageVector = Lucide.SlidersHorizontal.withStrokeWidth(STROKE_WIDTH)
    val Smile: ImageVector = Lucide.Smile.withStrokeWidth(STROKE_WIDTH)
    val Sparkles: ImageVector = Lucide.Sparkles.withStrokeWidth(STROKE_WIDTH)
    val Sun: ImageVector = Lucide.Sun.withStrokeWidth(STROKE_WIDTH)
    val Trash2: ImageVector = Lucide.Trash2.withStrokeWidth(STROKE_WIDTH)
    val Users: ImageVector = Lucide.Users.withStrokeWidth(STROKE_WIDTH)
    val X: ImageVector = Lucide.X.withStrokeWidth(STROKE_WIDTH)
    val Zap: ImageVector = Lucide.Zap.withStrokeWidth(STROKE_WIDTH)
}

private fun ImageVector.withStrokeWidth(
    width: Float,
    autoMirror: Boolean = this.autoMirror,
): ImageVector {
    val builder = ImageVector.Builder(
        name = name,
        defaultWidth = defaultWidth,
        defaultHeight = defaultHeight,
        viewportWidth = viewportWidth,
        viewportHeight = viewportHeight,
        autoMirror = autoMirror,
    )

    fun addNode(node: VectorNode) {
        when (node) {
            is VectorPath -> builder.addPath(
                pathData = node.pathData,
                pathFillType = node.pathFillType,
                name = node.name,
                fill = node.fill,
                fillAlpha = node.fillAlpha,
                stroke = node.stroke,
                strokeAlpha = node.strokeAlpha,
                strokeLineWidth = width,
                strokeLineCap = node.strokeLineCap,
                strokeLineJoin = node.strokeLineJoin,
                strokeLineMiter = node.strokeLineMiter,
                trimPathStart = node.trimPathStart,
                trimPathEnd = node.trimPathEnd,
                trimPathOffset = node.trimPathOffset,
            )

            is VectorGroup -> {
                builder.addGroup(
                    name = node.name,
                    rotate = node.rotation,
                    pivotX = node.pivotX,
                    pivotY = node.pivotY,
                    scaleX = node.scaleX,
                    scaleY = node.scaleY,
                    translationX = node.translationX,
                    translationY = node.translationY,
                    clipPathData = node.clipPathData,
                )
                node.forEach(::addNode)
                builder.clearGroup()
            }
        }
    }

    root.forEach(::addNode)
    return builder.build()
}
