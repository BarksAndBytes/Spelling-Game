package com.barksandbytes.spelling.tiles

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Turns a letter's ink pixels into a fixed-size grid so letters of any size and tilt
 * can be compared with the bundled templates. Templates are made with this same code
 * (see template-gen), so live tiles and templates are normalized identically.
 */
object Glyph {
    /** Grid side length. */
    const val SIZE = 24

    /** Empty cells kept around the glyph on its longer side. */
    private const val PAD = 2

    /** Sub-samples per cell side when resampling. */
    private const val SUPERSAMPLE = 3

    /**
     * @param isInk whether the pixel at (x, y) is part of the letter
     * @param points the ink pixels as packed (x, y) pairs: x at even indices, y at odd
     * @param deskew the tile's slant and tilt to undo
     * @return SIZE*SIZE coverage values in 0..1, row-major, or null if there is no ink
     */
    fun normalize(isInk: (Int, Int) -> Boolean, points: IntArray, deskew: Deskew = Deskew.NONE): FloatArray? {
        if (points.size < 2 * 8) return null

        // Map the ink into the upright frame (u, v) and find its bounds there.
        var minU = Double.MAX_VALUE; var maxU = -Double.MAX_VALUE
        var minV = Double.MAX_VALUE; var maxV = -Double.MAX_VALUE
        var i = 0
        while (i < points.size) {
            val x = points[i] + 0.5; val y = points[i + 1] + 0.5
            val u = deskew.u(x, y)
            val v = deskew.v(x, y)
            if (u < minU) minU = u; if (u > maxU) maxU = u
            if (v < minV) minV = v; if (v > maxV) maxV = v
            i += 2
        }
        // Pixel centres span one pixel less than the ink does.
        minU -= 0.5; maxU += 0.5; minV -= 0.5; maxV += 0.5
        val w = maxU - minU
        val h = maxV - minV
        val scale = max(w, h) / (SIZE - 2 * PAD) // upright units per grid cell
        val offU = minU - (SIZE * scale - w) / 2
        val offV = minV - (SIZE * scale - h) / 2

        val grid = FloatArray(SIZE * SIZE)
        val step = scale / SUPERSAMPLE
        val perCell = 1f / (SUPERSAMPLE * SUPERSAMPLE)
        for (gy in 0 until SIZE) for (gx in 0 until SIZE) {
            var hits = 0
            for (sy in 0 until SUPERSAMPLE) for (sx in 0 until SUPERSAMPLE) {
                val u = offU + gx * scale + (sx + 0.5) * step
                val v = offV + gy * scale + (sy + 0.5) * step
                // Back to image coordinates.
                if (isInk(floor(deskew.x(u, v)).toInt(), floor(deskew.y(u, v)).toInt())) hits++
            }
            grid[gy * SIZE + gx] = hits * perCell
        }
        return grid
    }

    /** Horizontal mirror of a grid, for reading back-to-front letters. */
    fun mirror(grid: FloatArray): FloatArray {
        val out = FloatArray(grid.size)
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            out[y * SIZE + x] = grid[y * SIZE + (SIZE - 1 - x)]
        }
        return out
    }

    /** 3x3 box blur, so a one-cell shift in stroke position still scores well. */
    fun blur(grid: FloatArray): FloatArray {
        val out = FloatArray(grid.size)
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            var sum = 0f
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until SIZE && yy in 0 until SIZE) sum += grid[yy * SIZE + xx]
            }
            out[y * SIZE + x] = sum / 9f
        }
        return out
    }

    /** Pearson correlation between two grids, -1..1. Insensitive to stroke weight and contrast. */
    fun correlation(a: FloatArray, b: FloatArray): Float {
        val n = a.size
        var ma = 0.0; var mb = 0.0
        for (k in 0 until n) { ma += a[k]; mb += b[k] }
        ma /= n; mb /= n
        var cov = 0.0; var va = 0.0; var vb = 0.0
        for (k in 0 until n) {
            val da = a[k] - ma; val db = b[k] - mb
            cov += da * db; va += da * da; vb += db * db
        }
        if (va == 0.0 || vb == 0.0) return 0f
        return (cov / sqrt(va * vb)).toFloat()
    }
}

/**
 * Undoes a tile's tilt and perspective slant with two shears:
 * u = x - y * slantX (straightens the tile's sides) and v = y - x * slantY (levels its top and bottom).
 * A plain rotation is covered too, as slantX = tan(angle) and slantY = -tan(angle).
 */
data class Deskew(val slantX: Double, val slantY: Double) {
    private val det = 1 - slantX * slantY

    fun u(x: Double, y: Double) = x - y * slantX
    fun v(x: Double, y: Double) = y - x * slantY
    fun x(u: Double, v: Double) = (u + slantX * v) / det
    fun y(u: Double, v: Double) = (v + slantY * u) / det

    companion object {
        val NONE = Deskew(0.0, 0.0)
    }
}
