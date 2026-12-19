package com.barksandbytes.spelling.core

/** The rack holds this many tiles, so no word can be longer. */
const val RACK_SLOTS = 8

/** Turns what a parent types, or what was read from a photo of the school sheet, into tile words. */
object WordCleaner {
    /** Capitals A to Z only: "can't" becomes "CANT", " Bird " becomes "BIRD". */
    fun clean(raw: String): String = buildString {
        for (c in raw) {
            val u = c.uppercaseChar()
            if (u in 'A'..'Z') append(u)
        }
    }

    /**
     * Splits a pasted or photographed list into words. Anything that isn't a letter or an
     * apostrophe separates words, so "1. cat, 2. dog" gives CAT and DOG. Apostrophes are
     * dropped inside a word (DONT), since there is no apostrophe tile. Duplicates are removed,
     * keeping the first, and words shorter than [minLength] are skipped (handy for photo noise).
     */
    fun parseList(text: String, minLength: Int = 1): List<String> {
        val seen = LinkedHashSet<String>()
        for (piece in text.split(Regex("[^A-Za-z'’]+"))) {
            val w = clean(piece)
            if (w.length >= minLength) seen += w
        }
        return seen.toList()
    }
}

sealed interface WordWarning {
    /** More letters than the rack has slots. Probably a typo. */
    data class TooLong(val length: Int) : WordWarning

    /** The word needs more copies of [letter] than the tile kit has. */
    data class NotEnoughTiles(val letter: Char, val needed: Int, val inKit: Int) : WordWarning

    /** The same word is already in the set. */
    data object Duplicate : WordWarning

    data object Empty : WordWarning
}

fun WordWarning.message(): String = when (this) {
    is WordWarning.TooLong -> "$length letters, but the rack only holds $RACK_SLOTS"
    is WordWarning.NotEnoughTiles -> "needs $needed × $letter, the tile kit has $inKit"
    WordWarning.Duplicate -> "already in this set"
    WordWarning.Empty -> "no letters"
}

/**
 * Warnings for one word. These never block saving: the parent knows the list best.
 * Tile counts are only checked for letters the parent has counted in [tileKit].
 */
fun wordWarnings(word: String, tileKit: Map<Char, Int>, others: List<String> = emptyList()): List<WordWarning> {
    if (word.isEmpty()) return listOf(WordWarning.Empty)
    val out = mutableListOf<WordWarning>()
    if (word.length > RACK_SLOTS) out += WordWarning.TooLong(word.length)
    for ((letter, needed) in word.groupingBy { it }.eachCount().toSortedMap()) {
        val inKit = tileKit[letter] ?: continue
        if (needed > inKit) out += WordWarning.NotEnoughTiles(letter, needed, inKit)
    }
    if (word in others) out += WordWarning.Duplicate
    return out
}
