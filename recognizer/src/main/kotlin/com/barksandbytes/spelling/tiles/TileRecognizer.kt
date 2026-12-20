package com.barksandbytes.spelling.tiles

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

/**
 * Finds the lime-green letter tiles in a photo of the rack and reads the letter on each.
 *
 * Everything runs locally with plain arithmetic: no network, no ML runtime, no OpenCV.
 *
 * 1. Shrink the image and mark pixels that are tile green.
 * 2. Group green pixels into blobs; tile-sized, roughly square blobs are tiles.
 * 3. Inside each tile, dark pixels are the letter. Estimate the tile's tilt and slant and undo them.
 * 4. Compare the letter with A to Z templates, both as-is and mirrored. Whichever way
 *    fits all the tiles better decides whether the picture is mirrored.
 */
class TileRecognizer(
    private val templates: LetterTemplates = LetterTemplates.bundled(),
    private val config: RecognizerConfig = RecognizerConfig(),
) {
    fun recognize(image: ArgbImage): RackReading {
        val work = Working.from(image, config.maxWorkingSize)
        val green = greenMask(work)
        val tiles = findTiles(work, green)

        val reads = tiles.map { readTile(work, it) }
        val mirrored = config.forceMirrored ?: run {
            // Symmetric letters (O, I, H...) score the same either way, so the
            // asymmetric ones decide. Sum over the rack for a stable answer.
            reads.sumOf { it.bestPlain.toDouble() } < reads.sumOf { it.bestMirrored.toDouble() }
        }

        val result = reads.map { read ->
            val scores = if (mirrored) read.mirroredScores else read.plainScores
            val ranked = scores.entries.sortedByDescending { it.value }
            val best = ranked.firstOrNull()
            val second = ranked.getOrNull(1)
            val s = work.scale
            RecognizedTile(
                letter = best?.key ?: '?',
                score = best?.value ?: 0f,
                margin = if (best != null && second != null) best.value - second.value else 0f,
                runnerUp = second?.key ?: '?',
                box = Box(read.blob.minX * s, read.blob.minY * s, (read.blob.maxX + 1) * s, (read.blob.maxY + 1) * s),
                slantDegrees = (atan(read.deskew.slantX) * 180 / PI).toFloat(),
            )
        }.sortedBy { it.box.centerX }

        val slots = withGaps(result)
        return if (config.flipOrder) {
            RackReading(result.reversed(), mirrored, slots.reversed())
        } else {
            RackReading(result, mirrored, slots)
        }
    }

    /**
     * Puts a null between two tiles for each empty rack slot between them. The slot pitch is
     * the closest spacing between neighbouring tiles; with no neighbours to measure, it comes
     * from the tile width and the rack's spacing.
     */
    private fun withGaps(tiles: List<RecognizedTile>): List<RecognizedTile?> {
        if (tiles.size < 2) return tiles
        val widths = tiles.map { it.box.width }.sorted()
        val tileWidth = widths[widths.size / 2].toFloat()
        val steps = tiles.zipWithNext { a, b -> b.box.centerX - a.box.centerX }
        val closest = steps.filter { it >= tileWidth * 0.8f }.minOrNull()
        val pitch = if (closest != null && closest < tileWidth * config.slotPitch * 1.6f) closest else tileWidth * config.slotPitch
        val out = ArrayList<RecognizedTile?>()
        tiles.forEachIndexed { i, tile ->
            if (i > 0) {
                val empty = Math.round(steps[i - 1] / pitch) - 1
                repeat(empty.coerceIn(0, MAX_GAP)) { out.add(null) }
            }
            out.add(tile)
        }
        return out
    }

    /** The image after shrinking, as separate channels. */
    private class Working(val width: Int, val height: Int, val scale: Int, val r: IntArray, val g: IntArray, val b: IntArray) {
        fun luma(i: Int) = (r[i] * 299 + g[i] * 587 + b[i] * 114) / 1000

        companion object {
            /** Box-average shrink by a whole factor so the longer side is at most [maxSize]. */
            fun from(img: ArgbImage, maxSize: Int): Working {
                val scale = max(1, (max(img.width, img.height) + maxSize - 1) / maxSize)
                val w = img.width / scale
                val h = img.height / scale
                val r = IntArray(w * h); val g = IntArray(w * h); val b = IntArray(w * h)
                val n = scale * scale
                for (y in 0 until h) for (x in 0 until w) {
                    var sr = 0; var sg = 0; var sb = 0
                    for (dy in 0 until scale) {
                        val row = (y * scale + dy) * img.width
                        for (dx in 0 until scale) {
                            val p = img.pixels[row + x * scale + dx]
                            sr += (p shr 16) and 0xFF; sg += (p shr 8) and 0xFF; sb += p and 0xFF
                        }
                    }
                    val i = y * w + x
                    r[i] = sr / n; g[i] = sg / n; b[i] = sb / n
                }
                return Working(w, h, scale, r, g, b)
            }
        }
    }

    private class Blob(val pixels: IntArray, val minX: Int, val minY: Int, val maxX: Int, val maxY: Int) {
        val area get() = pixels.size
        val w get() = maxX - minX + 1
        val h get() = maxY - minY + 1

        fun contains(o: Blob) = o.minX >= minX && o.maxX <= maxX && o.minY >= minY && o.maxY <= maxY
    }

    private class TileRead(
        val blob: Blob,
        val deskew: Deskew,
        val plainScores: Map<Char, Float>,
        val mirroredScores: Map<Char, Float>,
    ) {
        val bestPlain get() = plainScores.values.maxOrNull() ?: 0f
        val bestMirrored get() = mirroredScores.values.maxOrNull() ?: 0f
    }

    private fun greenMask(work: Working): BooleanArray = BooleanArray(work.width * work.height) { i ->
        val g = work.g[i]
        g >= config.minGreen && g - work.r[i] >= config.greenOverRed && g - work.b[i] >= config.greenOverBlue
    }

    /** Connected groups of true pixels in [mask]. */
    private fun blobs(mask: BooleanArray, w: Int, h: Int, eightWay: Boolean): List<Blob> {
        val seen = BooleanArray(mask.size)
        val stack = IntArray(mask.size)
        val out = ArrayList<Blob>()
        val members = IntArrayList()
        for (start in mask.indices) {
            if (!mask[start] || seen[start]) continue
            members.clear()
            var top = 0
            stack[top++] = start
            seen[start] = true
            var minX = w; var minY = h; var maxX = -1; var maxY = -1
            while (top > 0) {
                val p = stack[--top]
                members.add(p)
                val x = p % w; val y = p / w
                minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y)
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    if (!eightWay && dx != 0 && dy != 0) continue
                    val nx = x + dx; val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val q = ny * w + nx
                    if (mask[q] && !seen[q]) { seen[q] = true; stack[top++] = q }
                }
            }
            out.add(Blob(members.toArray(), minX, minY, maxX, maxY))
        }
        return out
    }

    private fun findTiles(work: Working, green: BooleanArray): List<Blob> {
        val minArea = config.minTileAreaFraction * work.width * work.height
        val candidates = blobs(green, work.width, work.height, eightWay = false).filter { b ->
            val aspect = b.w.toDouble() / b.h
            val fill = b.area.toDouble() / (b.w * b.h)
            b.area >= minArea && aspect in 0.5..2.0 && fill >= 0.35
        }
            .let { all ->
                // Green showing through a letter's loop (in B, D, O...) is a blob of its own;
                // drop blobs that sit inside another blob's box so they can't pass as tiles.
                all.filter { b -> all.none { o -> o !== b && o.contains(b) } }
            }
        if (candidates.isEmpty()) return emptyList()
        // Tiles are all the same size; drop odd-sized green things (a shirt, a toy...).
        val median = candidates.map { it.area }.sorted()[candidates.size / 2]
        return candidates.filter { it.area >= median * 0.35 && it.area <= median * 3.0 }
    }

    /**
     * Slant that makes the tile's sides vertical and its top and bottom level. Each is the
     * shear that makes the tile narrowest (or shortest), searched from -35 to 35 degrees.
     */
    private fun tileDeskew(blob: Blob, w: Int): Deskew {
        val stride = max(1, blob.area / 2000)
        val n = (blob.area + stride - 1) / stride
        val xs = DoubleArray(n); val ys = DoubleArray(n)
        for (k in 0 until n) {
            val p = blob.pixels[k * stride]
            xs[k] = (p % w).toDouble(); ys[k] = (p / w).toDouble()
        }
        return Deskew(slantX = narrowestShear(xs, ys), slantY = narrowestShear(ys, xs))
    }

    /** The t that minimizes the spread of (a - b * t). */
    private fun narrowestShear(a: DoubleArray, b: DoubleArray): Double {
        var bestT = 0.0
        var bestSpread = Double.MAX_VALUE
        for (deg in -35..35) {
            val t = tan(deg * PI / 180)
            var lo = Double.MAX_VALUE; var hi = -Double.MAX_VALUE
            for (k in a.indices) {
                val v = a[k] - b[k] * t
                if (v < lo) lo = v; if (v > hi) hi = v
            }
            val spread = hi - lo
            // Prefer the smaller slant when two are about equally narrow.
            if (spread < bestSpread - 0.5 || (spread <= bestSpread + 0.5 && abs(t) < abs(bestT))) {
                if (spread < bestSpread) bestSpread = spread
                bestT = t
            }
        }
        return bestT
    }

    private fun readTile(work: Working, blob: Blob): TileRead {
        val w = work.width
        val bw = blob.w; val bh = blob.h
        val deskew = tileDeskew(blob, w)

        // Row and column extents of the tile, so holes (the letter) count as inside.
        val rowMin = IntArray(bh) { Int.MAX_VALUE }; val rowMax = IntArray(bh) { Int.MIN_VALUE }
        val colMin = IntArray(bw) { Int.MAX_VALUE }; val colMax = IntArray(bw) { Int.MIN_VALUE }
        var lumaSum = 0L
        for (p in blob.pixels) {
            val x = p % w - blob.minX; val y = p / w - blob.minY
            rowMin[y] = min(rowMin[y], x); rowMax[y] = max(rowMax[y], x)
            colMin[x] = min(colMin[x], y); colMax[x] = max(colMax[x], y)
            lumaSum += work.luma(p)
        }
        val threshold = lumaSum / blob.area * config.letterDarkness
        // Stay off the tile's shaded rim.
        val margin = max(1, (min(bw, bh) * 0.06).toInt())

        val ink = BooleanArray(bw * bh)
        for (y in 0 until bh) for (x in 0 until bw) {
            val inside = rowMin[y] != Int.MAX_VALUE && colMin[x] != Int.MAX_VALUE &&
                x >= rowMin[y] + margin && x <= rowMax[y] - margin &&
                y >= colMin[x] + margin && y <= colMax[x] - margin
            if (inside && work.luma((y + blob.minY) * w + x + blob.minX) < threshold) ink[y * bw + x] = true
        }

        // Keep the letter's strokes, drop specks of dirt or shadow.
        val parts = blobs(ink, bw, bh, eightWay = true).sortedByDescending { it.area }
        val largest = parts.firstOrNull()
        val minInk = bw * bh * 0.01
        if (largest == null || largest.area < minInk) {
            return TileRead(blob, deskew, emptyMap(), emptyMap())
        }
        val keep = BooleanArray(bw * bh)
        val pts = IntArrayList()
        for (part in parts) {
            if (part.area < largest.area * 0.25) break
            for (p in part.pixels) { keep[p] = true; pts.add(p % bw); pts.add(p / bw) }
        }

        val grid = Glyph.normalize({ x, y -> x in 0 until bw && y in 0 until bh && keep[y * bw + x] }, pts.toArray(), deskew)
            ?: return TileRead(blob, deskew, emptyMap(), emptyMap())
        val plain = Glyph.blur(grid)
        val mirrored = Glyph.blur(Glyph.mirror(grid))
        return TileRead(blob, deskew, bestPerLetter(plain), bestPerLetter(mirrored))
    }

    private fun bestPerLetter(sample: FloatArray): Map<Char, Float> {
        val best = HashMap<Char, Float>()
        for (t in templates.templates) {
            val s = Glyph.correlation(sample, t.blurred)
            if (s > (best[t.letter] ?: -2f)) best[t.letter] = s
        }
        return best
    }
}

/** More empty slots than this in a row means the tiles aren't really in one rack. */
private const val MAX_GAP = 6

/** Minimal growable int list, to avoid boxing in the pixel loops. */
class IntArrayList {
    private var data = IntArray(256)
    var size = 0
        private set

    fun add(v: Int) {
        if (size == data.size) data = data.copyOf(size * 2)
        data[size++] = v
    }

    fun clear() { size = 0 }

    fun toArray(): IntArray = data.copyOf(size)
}
