package com.barksandbytes.spelling.tiles

/**
 * A plain ARGB image (0xAARRGGBB per pixel, row-major), so the recognizer has no
 * dependency on Android or AWT. Callers convert camera frames or bitmaps into this.
 */
class ArgbImage(val width: Int, val height: Int, val pixels: IntArray) {
    init {
        require(width > 0 && height > 0) { "Image must not be empty" }
        require(pixels.size == width * height) { "Expected ${width * height} pixels, got ${pixels.size}" }
    }

    operator fun get(x: Int, y: Int): Int = pixels[y * width + x]
}

/** Axis-aligned box in the coordinates of the image that was passed to the recognizer. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
}

/** One tile found in the rack. */
data class RecognizedTile(
    /** Best letter, A to Z, or '?' when nothing looked like a letter. */
    val letter: Char,
    /** Template match score of the best letter, from -1 to 1. Around 0.8 and up is a clear read. */
    val score: Float,
    /** How far ahead of the next-best different letter the winner is. Small means unsure. */
    val margin: Float,
    /** Second-best letter, useful for debugging confusions such as O/C or N/Z. */
    val runnerUp: Char,
    val box: Box,
    /** How far the tile's sides lean from vertical, in degrees, from tilt or camera perspective. */
    val slantDegrees: Float,
)

/** Everything read from one frame. */
data class RackReading(
    /** Tiles from left to right as they appear in the image (after [RecognizerConfig.flipOrder]). */
    val tiles: List<RecognizedTile>,
    /** True when the letters were printed back-to-front in the image, as with a mirrored selfie. */
    val mirrored: Boolean,
    /**
     * The rack slots from the first tile to the last, in the same order as [tiles], with null
     * for an empty slot between two tiles. Empty slots before the first tile or after the last
     * aren't included.
     */
    val slots: List<RecognizedTile?> = tiles,
) {
    /** The letters read, with [GAP] for each empty slot between tiles, e.g. "B_RD". */
    val word: String get() = slots.joinToString("") { (it?.letter ?: GAP).toString() }

    /** Just the letters, ignoring empty slots. */
    val letters: String get() = tiles.joinToString("") { it.letter.toString() }

    companion object {
        /** Stands for an empty slot in [word], like the blanks in Fill in the blank. */
        const val GAP = '_'
    }
}

/** Tunable thresholds. The defaults were set from Scott's photo of the lime tiles in the blue rack. */
data class RecognizerConfig(
    /** The image is scaled down so its longer side is at most this many pixels before processing. */
    val maxWorkingSize: Int = 1000,
    /** A pixel counts as tile green when green beats red by this much... */
    val greenOverRed: Int = 12,
    /** ...and beats blue by this much... */
    val greenOverBlue: Int = 35,
    /** ...and green itself is at least this bright. */
    val minGreen: Int = 60,
    /** Smallest tile, as a fraction of the working image area. */
    val minTileAreaFraction: Double = 0.0015,
    /** Letter pixels must be darker than this fraction of the tile's average brightness. */
    val letterDarkness: Double = 0.62,
    /** Distance from one slot's centre to the next, in tile widths (about 1.35 in the blue rack). */
    val slotPitch: Float = 1.35f,
    /** Set when the camera looks at the rack from the far side, so the word reads right to left. */
    val flipOrder: Boolean = false,
    /** Force a mirroring decision instead of detecting it. Null means detect from the letters. */
    val forceMirrored: Boolean? = null,
)
