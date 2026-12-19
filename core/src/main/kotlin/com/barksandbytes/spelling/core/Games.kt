package com.barksandbytes.spelling.core

import kotlin.random.Random

/** How one slot of the kid's answer compares with the word. */
enum class LetterMark { RIGHT, WRONG, MISSING, EXTRA }

/**
 * Compares the tiles read from the rack with the word, slot by slot from the left.
 * The result has one mark per slot of whichever is longer, so a short answer shows
 * MISSING boxes and a long one shows EXTRA tiles. Never reveals the right letter.
 */
fun markAnswer(word: String, answer: String): List<LetterMark> =
    List(maxOf(word.length, answer.length)) { i ->
        when {
            i >= answer.length -> LetterMark.MISSING
            i >= word.length -> LetterMark.EXTRA
            answer[i] == word[i] -> LetterMark.RIGHT
            else -> LetterMark.WRONG
        }
    }

/** The word's letters in a mixed-up order that is never the word itself (unless it can't be). */
fun scramble(word: String, random: Random = Random.Default): String {
    if (word.toSet().size < 2) return word
    while (true) {
        val mixed = word.toList().shuffled(random).joinToString("")
        if (mixed != word) return mixed
    }
}

/**
 * Which letter positions to hide for Fill in the blank: 1 for short words,
 * 2 from four letters, 3 from seven. At least one letter always stays visible.
 */
fun blankPositions(word: String, random: Random = Random.Default): Set<Int> {
    val count = when {
        word.length <= 1 -> 0
        word.length <= 3 -> 1
        word.length <= 6 -> 2
        else -> 3
    }.coerceAtMost(word.length - 1)
    return word.indices.shuffled(random).take(count).toSet()
}

/** Shows the word with hidden letters as underscores, e.g. "B_R_". */
fun withBlanks(word: String, blanks: Set<Int>): String =
    word.mapIndexed { i, c -> if (i in blanks) '_' else c }.joinToString("")

/** Hangman for one word. A wrong guess pops one of the bear's balloons. */
class Hangman(val word: String, val maxWrong: Int = 6) {
    private val guessed = LinkedHashSet<Char>()

    enum class Guess { HIT, MISS, ALREADY_TRIED }

    val guesses: Set<Char> get() = guessed
    val wrongGuesses: Int get() = guessed.count { it !in word }
    val balloonsLeft: Int get() = maxWrong - wrongGuesses
    val solved: Boolean get() = word.all { it in guessed }
    val lost: Boolean get() = wrongGuesses >= maxWrong
    val over: Boolean get() = solved || lost

    /** The word with unguessed letters as underscores. */
    val revealed: String get() = word.map { if (it in guessed) it else '_' }.joinToString("")

    fun guess(letter: Char): Guess {
        val c = letter.uppercaseChar()
        require(c in 'A'..'Z') { "Not a letter: $letter" }
        check(!over) { "The game is over" }
        if (!guessed.add(c)) return Guess.ALREADY_TRIED
        return if (c in word) Guess.HIT else Guess.MISS
    }
}

/** Flash and spell: the word is shown once, then may be flashed again up to [extraFlashes] times. */
class FlashCounter(val extraFlashes: Int = 2) {
    var shown: Int = 0
        private set

    val canFlashAgain: Boolean get() = shown <= extraFlashes
    val flashesLeft: Int get() = (extraFlashes + 1 - shown).coerceAtLeast(0)

    /** Call each time the word is shown. Returns false if no flashes are left. */
    fun flash(): Boolean {
        if (!canFlashAgain) return false
        shown++
        return true
    }
}

/** What the screen should show for the current word's clue. */
sealed interface Clue {
    /** Play the parent's recording. */
    data class Listen(val recording: String) : Clue
    data class Flash(val word: String, val seconds: Int) : Clue
    data class Scrambled(val letters: String) : Clue
    data class Blanks(val pattern: String) : Clue
    /** Guess letters first, then build the word. */
    data class Hangman(val pattern: String, val balloonsLeft: Int) : Clue
}

/** Words that can be played in [mode]. Listen and spell needs a recording. */
fun playableWords(set: WordSet, mode: GameMode): List<Word> =
    set.words.filter { it.text.isNotEmpty() && (mode != GameMode.LISTEN || it.recording != null) }

/**
 * One run through a set in one game. Words come in a shuffled order.
 * The screen feeds it what the rack reads with [check]; wrong checks count towards hints.
 */
class GameSession(
    val kidId: String,
    val set: WordSet,
    val mode: GameMode,
    private val settings: Settings = Settings(),
    private val random: Random = Random.Default,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    val words: List<Word> = playableWords(set, mode).shuffled(random)
    private val done = mutableListOf<Attempt>()

    var index: Int = 0
        private set
    var tries: Int = 0
        private set
    var hintLevel: Int = 0
        private set

    /** Per-word game state, reset by [next]. */
    var scrambled: String = ""
        private set
    var blanks: Set<Int> = emptySet()
        private set
    var hangman: Hangman? = null
        private set
    var flash: FlashCounter = FlashCounter()
        private set

    val attempts: List<Attempt> get() = done
    val finished: Boolean get() = index >= words.size
    val current: Word? get() = words.getOrNull(index)

    /** Every word was solved: earns a sticker. */
    val allSolved: Boolean get() = finished && words.isNotEmpty() && done.size == words.size && done.all { it.solved }

    init {
        prepare()
    }

    private fun prepare() {
        val w = current ?: return
        tries = 0
        hintLevel = 0
        scrambled = scramble(w.text, random)
        blanks = blankPositions(w.text, random)
        hangman = if (mode == GameMode.HANGMAN) Hangman(w.text) else null
        flash = FlashCounter()
    }

    fun clue(): Clue? {
        val w = current ?: return null
        return when (mode) {
            GameMode.LISTEN -> Clue.Listen(w.recording!!)
            GameMode.FLASH -> Clue.Flash(w.text, settings.flashSeconds)
            GameMode.UNSCRAMBLE -> Clue.Scrambled(scrambled)
            GameMode.FILL_BLANK -> Clue.Blanks(withBlanks(w.text, blanks))
            GameMode.HANGMAN -> hangman!!.let { Clue.Hangman(it.revealed, it.balloonsLeft) }
        }
    }

    /** In hangman the kid guesses letters until the word is revealed, then builds it. */
    val guessing: Boolean get() = hangman?.over == false

    sealed interface Result {
        data object Right : Result
        data class Wrong(val marks: List<LetterMark>, val hintOffered: Boolean) : Result
    }

    /** Checks what the rack spells against the current word. */
    fun check(answer: String): Result {
        val w = current ?: error("No word to check")
        tries++
        if (answer == w.text) {
            done += Attempt(kidId, set.id, w.id, mode, firstTry = tries == 1, tries = tries, hintLevel = hintLevel, at = clock())
            return Result.Right
        }
        return Result.Wrong(markAnswer(w.text, answer), hintOffered = tries >= HINT_AFTER_TRIES && hintLevel < 2)
    }

    /** First hint shows the first letter, the second shows the whole word. */
    fun hint(): String {
        val w = current ?: error("No word")
        hintLevel = (hintLevel + 1).coerceAtMost(2)
        return if (hintLevel == 1) w.text.take(1) + "_".repeat(w.text.length - 1) else w.text
    }

    /** Hangman with every balloon gone: the word is shown and counted as not solved. */
    fun giveUp() {
        val w = current ?: return
        done += Attempt(kidId, set.id, w.id, mode, firstTry = false, tries = tries, hintLevel = 2, solved = false, at = clock())
    }

    /** Moves on after the word was solved or given up. */
    fun next() {
        index++
        prepare()
    }

    companion object {
        const val HINT_AFTER_TRIES = 3
    }
}

/**
 * Decides when to check the rack without a button press, from a stream of camera readings.
 * A reading that matches the word is accepted once it has been the same for a few frames.
 * Anything else is only checked when the rack has as many tiles as the word and has
 * stayed the same for [steadyMillis], so a kid still building isn't marked wrong.
 * Readings with an unsure tile never count; they just say "hold steady".
 */
class RackWatcher(private val steadyMillis: Long = 1000, private val matchFrames: Int = 3) {
    private var last: String? = null
    private var since = 0L
    private var frames = 0
    private var checked: String? = null

    sealed interface Action {
        data object Wait : Action
        data object Unsure : Action
        data class Check(val answer: String) : Action
    }

    /** Forget the last reading, e.g. after a check or a new word. */
    fun reset() {
        last = null; frames = 0; checked = null
    }

    fun feed(word: String, target: String, allTilesSure: Boolean, nowMillis: Long): Action {
        if (!allTilesSure) {
            last = null; frames = 0
            return Action.Unsure
        }
        if (word != last) {
            last = word; since = nowMillis; frames = 1
            if (word != checked) checked = null
            return Action.Wait
        }
        frames++
        if (word.isEmpty() || word == checked) return Action.Wait
        val ready = (word == target && frames >= matchFrames) ||
            (word.length >= target.length && nowMillis - since >= steadyMillis)
        if (!ready) return Action.Wait
        checked = word
        return Action.Check(word)
    }
}
