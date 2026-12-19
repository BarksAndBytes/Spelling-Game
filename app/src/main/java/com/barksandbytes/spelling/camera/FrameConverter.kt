package com.barksandbytes.spelling.camera

import androidx.camera.core.ImageProxy
import com.barksandbytes.spelling.tiles.ArgbImage

/**
 * Copies an RGBA_8888 camera frame into an [ArgbImage], turned upright and,
 * for the front camera, mirrored so it matches what the preview shows on screen.
 */
fun ImageProxy.toUprightArgb(mirror: Boolean): ArgbImage {
    val plane = planes[0]
    val buffer = plane.buffer.duplicate().apply { rewind() }
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    val w = width
    val h = height
    val rotation = imageInfo.rotationDegrees
    val outW = if (rotation == 90 || rotation == 270) h else w
    val outH = if (rotation == 90 || rotation == 270) w else h
    val out = IntArray(outW * outH)

    val row = ByteArray(rowStride)
    for (y in 0 until h) {
        buffer.position(y * rowStride)
        buffer.get(row, 0, minOf(rowStride, buffer.remaining()))
        for (x in 0 until w) {
            val o = x * pixelStride
            val r = row[o].toInt() and 0xFF
            val g = row[o + 1].toInt() and 0xFF
            val b = row[o + 2].toInt() and 0xFF
            var dx: Int
            val dy: Int
            when (rotation) {
                90 -> { dx = h - 1 - y; dy = x }
                180 -> { dx = w - 1 - x; dy = h - 1 - y }
                270 -> { dx = y; dy = w - 1 - x }
                else -> { dx = x; dy = y }
            }
            if (mirror) dx = outW - 1 - dx
            out[dy * outW + dx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
    return ArgbImage(outW, outH, out)
}
