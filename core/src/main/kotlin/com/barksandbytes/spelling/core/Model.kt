package com.barksandbytes.spelling.core

import kotlinx.serialization.Serializable

/** The five games. Every one works with any word in any set. */
@Serializable
enum class GameMode(val title: String) {
    LISTEN("Listen and spell"),
    FLASH("Flash and spell"),
    UNSCRAMBLE("Unscramble"),
    HANGMAN("Hangman"),
    FILL_BLANK("Fill in the blank"),
}

/** One child. Each kid has their own word sets, current set, progress and stickers. */
@Serializable
data class Kid(
    val id: String,
    val name: String,
    /** Index into the app's kid colour palette. */
    val colorIndex: Int = 0,
    /** A picture the kid can recognise without reading, stored as an emoji. */
    val icon: String = "🐻",
    /** The set practice opens with. Null means the newest set. */
    val currentSetId: String? = null,
)

/** One spelling word: capitals A to Z only. */
@Serializable
data class Word(
    val id: String,
    val text: String,
    /** Optional example sentence for words that sound alike. */
    val note: String = "",
    /** File name of the parent's recording in the app's audio folder, if there is one. */
    val recording: String? = null,
)

/** One school list for one kid. */
@Serializable
data class WordSet(
    val id: String,
    val kidId: String,
    val name: String,
    val createdAt: Long,
    val archived: Boolean = false,
    val words: List<Word> = emptyList(),
)

/** One word played in one game, kept for the parent's progress view. */
@Serializable
data class Attempt(
    val kidId: String,
    val setId: String,
    val wordId: String,
    val mode: GameMode,
    /** Right on the first check of the rack. */
    val firstTry: Boolean,
    /** Checks of the rack it took, including the right one. */
    val tries: Int,
    /** 0 = no hint, 1 = first letter shown, 2 = whole word shown. */
    val hintLevel: Int,
    /** The word was finished (false when the kid left mid-word or lost at hangman). */
    val solved: Boolean = true,
    val at: Long,
)

/** A sticker for finishing every word of a set in one game. */
@Serializable
data class Sticker(val kidId: String, val setId: String, val mode: GameMode, val at: Long, val emoji: String)

@Serializable
data class Settings(
    /** How long Flash and spell shows the word, in seconds. */
    val flashSeconds: Int = 3,
    /** Check the rack by itself once it is held steady, as well as with the button. */
    val autoCheck: Boolean = true,
    /** Tiles scoring below this are treated as unreadable rather than wrong. */
    val minTileScore: Float = 0.6f,
    /** True when the camera sees the rack from the far side and reads the word backwards. */
    val readRightToLeft: Boolean = false,
    /** Use the front camera (the screen faces the kid from behind the rack). */
    val frontCamera: Boolean = true,
)

/** Everything the app keeps. Saved as JSON on the phone and inside backup files. */
@Serializable
data class AppData(
    val formatVersion: Int = FORMAT_VERSION,
    val kids: List<Kid> = emptyList(),
    val sets: List<WordSet> = emptyList(),
    val attempts: List<Attempt> = emptyList(),
    val stickers: List<Sticker> = emptyList(),
    /** How many tiles of each letter the kit has. Empty means not counted yet. */
    val tileKit: Map<Char, Int> = emptyMap(),
    val settings: Settings = Settings(),
) {
    companion object {
        const val FORMAT_VERSION = 1
    }
}
