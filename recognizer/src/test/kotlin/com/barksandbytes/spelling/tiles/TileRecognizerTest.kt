package com.barksandbytes.spelling.tiles

import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TileRecognizerTest {
    private val recognizer = TileRecognizer()

    private fun BufferedImage.toArgb(): ArgbImage =
        ArgbImage(width, height, getRGB(0, 0, width, height, null, 0, width))

    private fun BufferedImage.mirrored(): BufferedImage {
        val out = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until height) for (x in 0 until width) out.setRGB(width - 1 - x, y, getRGB(x, y))
        return out
    }

    private fun load(name: String): BufferedImage =
        ImageIO.read(javaClass.classLoader.getResourceAsStream(name) ?: error("Missing test image $name"))

    private fun report(label: String, reading: RackReading, millis: Long) {
        println("$label -> ${reading.word} (mirrored=${reading.mirrored}, ${millis} ms)")
        for (t in reading.tiles) {
            println("  %c score=%.2f margin=%.2f next=%c slant=%.0f box=%s".format(t.letter, t.score, t.margin, t.runnerUp, t.slantDegrees, t.box))
        }
    }

    private fun timed(label: String, img: BufferedImage, r: TileRecognizer = recognizer): RackReading {
        val argb = img.toArgb()
        val start = System.nanoTime()
        val reading = r.recognize(argb)
        report(label, reading, (System.nanoTime() - start) / 1_000_000)
        return reading
    }

    @Test
    fun `reads LINCOLN from Scott's rack photo`() {
        // Crop of the photo shared at project setup: 7 tiles plus an empty slot, letters back-to-front.
        val reading = timed("rack photo", load("rack_lincoln.jpg"))
        assertEquals("LINCOLN", reading.word)
        assertTrue(reading.mirrored, "Letters in this photo are printed back-to-front")
    }

    @Test
    fun `reads the same photo flipped, with letters the right way round`() {
        val reading = timed("rack photo flipped", load("rack_lincoln.jpg").mirrored())
        assertEquals("NLOCNIL", reading.word)
        assertFalse(reading.mirrored)
    }

    @Test
    fun `flipOrder reads right to left`() {
        val r = TileRecognizer(config = RecognizerConfig(flipOrder = true))
        val reading = timed("rack photo flipped, right to left", load("rack_lincoln.jpg").mirrored(), r)
        assertEquals("LINCOLN", reading.word)
    }

    @Test
    fun `optional full-size photo`() {
        // ./gradlew :recognizer:test -PtilePhoto=/path/to/photo.jpg -PtileWord=LINCOLN
        val path = System.getProperty("tilePhoto") ?: return
        val reading = timed("photo $path", ImageIO.read(File(path)))
        System.getProperty("tileWord")?.let { assertEquals(it, reading.word) }
    }

    /** Draws tiles like the real ones: lime rounded squares, black letter, blue rack, a bit of tilt and noise. */
    private fun synthRack(word: String, mirroredGlyphs: Boolean, seed: Int): BufferedImage {
        val tile = 90
        val gap = 24
        val img = BufferedImage(gap + word.length * (tile + gap), tile + 2 * gap, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color(60, 90, 160)
        g.fillRect(0, 0, img.width, img.height)
        val rnd = Random(seed)
        // A logical font, so the test does not reuse the exact template fonts.
        val font = Font(Font.SANS_SERIF, Font.BOLD, 62)
        word.forEachIndexed { i, ch ->
            if (ch == RackReading.GAP) return@forEachIndexed // empty slot
            val cx = gap + i * (tile + gap) + tile / 2.0
            val cy = gap + tile / 2.0
            val saved = g.transform
            g.rotate(Math.toRadians(rnd.nextDouble(-10.0, 10.0)), cx, cy)
            g.color = Color(140, 175, 85)
            g.fill(RoundRectangle2D.Double(cx - tile / 2, cy - tile / 2, tile.toDouble(), tile.toDouble(), 16.0, 16.0))
            g.color = Color(25, 30, 20)
            g.font = font
            val fm = g.fontMetrics
            val tx = AffineTransform(g.transform)
            if (mirroredGlyphs) { tx.translate(cx, 0.0); tx.scale(-1.0, 1.0); tx.translate(-cx, 0.0) }
            g.transform = tx
            g.drawString(ch.toString(), (cx - fm.charWidth(ch) / 2.0).toFloat(), (cy + fm.ascent * 0.36).toFloat())
            g.transform = saved
        }
        g.dispose()
        for (y in 0 until img.height) for (x in 0 until img.width) {
            val p = img.getRGB(x, y)
            val n = rnd.nextInt(-12, 13)
            fun c(v: Int) = (v + n).coerceIn(0, 255)
            img.setRGB(x, y, (c(p shr 16 and 0xFF) shl 16) or (c(p shr 8 and 0xFF) shl 8) or c(p and 0xFF))
        }
        return img
    }

    @Test
    fun `reads every letter on synthetic tiles, plain and mirrored`() {
        val words = listOf("ABCDEFGH", "IJKLMNOP", "QRSTUVWX", "YZ")
        val misses = mutableListOf<String>()
        for (mirror in listOf(false, true)) for ((k, word) in words.withIndex()) {
            val reading = timed("synthetic $word mirrored=$mirror", synthRack(word, mirror, seed = k))
            if (reading.word != word) misses += "$word read as ${reading.word} (mirrored=$mirror)"
            if (word.length > 2) assertEquals(mirror, reading.mirrored, "Mirror detection for $word")
        }
        assertTrue(misses.isEmpty(), misses.joinToString("\n"))
    }

    @Test
    fun `empty slots between tiles read as gaps`() {
        for ((k, word) in listOf("B_RD", "CA__T", "S_O_A_E", "A_______B").withIndex()) {
            val reading = timed("synthetic gaps $word", synthRack(word, mirroredGlyphs = true, seed = 40 + k))
            val expected = if (word == "A_______B") "A______B" else word // at most 6 empty slots in a row
            assertEquals(expected, reading.word)
            assertEquals(word.replace("_", ""), reading.letters)
        }
    }

    @Test
    fun `gaps follow the reading order`() {
        val r = TileRecognizer(config = RecognizerConfig(flipOrder = true))
        assertEquals("DR_B", r.recognize(synthRack("B_RD", mirroredGlyphs = false, seed = 7).toArgb()).word)
    }

    @Test
    fun `empty frame reads nothing`() {
        val img = BufferedImage(320, 240, BufferedImage.TYPE_INT_RGB)
        assertEquals("", recognizer.recognize(img.toArgb()).word)
    }
}
