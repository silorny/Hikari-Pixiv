/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data

import moe.huiguang.pixiv.data.media.GifWriter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import javax.imageio.metadata.IIOMetadataNode
import kotlin.random.Random

class GifWriterTest {
    @Test fun independentDecoderReadsDictionaryResetsLocalPalettesAndLoop() {
        val random = Random(74)
        val output = ByteArrayOutputStream()
        val writer = GifWriter(output, 320, 200)
        val pixels = IntArray(64000) {
            val n = random.nextInt(256)
            0xff000000.toInt() or ((n shr 4) shl 20) or ((n and 15) shl 12)
        }
        writer.frame(pixels, 35)
        writer.frame(IntArray(64000) { 0xff123456.toInt() }, 35)
        writer.frame(IntArray(64000) { random.nextInt() }, 150)
        writer.finish()
        val decoder = ImageIO.getImageReadersByFormatName("gif").next()
        ImageIO.createImageInputStream(output.toByteArray().inputStream()).use {
            decoder.input = it
            assertEquals(3, decoder.getNumImages(true))
            assertArrayEquals(pixels, decoder.read(0).getRGB(0, 0, 320, 200, null, 0, 320))
            assertEquals(0xff123456.toInt(), decoder.read(1).getRGB(319, 199))
            assertEquals(320, decoder.read(2).width)
            listOf("4", "3", "15").forEachIndexed { i, ticks ->
                val tree = decoder.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0") as IIOMetadataNode
                val control = tree.getElementsByTagName("GraphicControlExtension").item(0) as IIOMetadataNode
                assertEquals(ticks, control.getAttribute("delayTime"))
                if (i == 0) {
                    val loop = tree.getElementsByTagName("ApplicationExtension").item(0) as IIOMetadataNode
                    assertEquals("NETSCAPE", loop.getAttribute("applicationID"))
                    assertArrayEquals(byteArrayOf(1, 0, 0), loop.userObject as ByteArray)
                }
            }
        }
        decoder.dispose()
    }
}
