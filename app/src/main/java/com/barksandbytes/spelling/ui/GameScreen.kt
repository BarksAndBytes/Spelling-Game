package com.barksandbytes.spelling.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barksandbytes.spelling.AppStore
import com.barksandbytes.spelling.Screen
import com.barksandbytes.spelling.audio.VoicePlayer
import com.barksandbytes.spelling.camera.RackCamera
import com.barksandbytes.spelling.core.AppData
import com.barksandbytes.spelling.core.Clue
import com.barksandbytes.spelling.core.GameMode
import com.barksandbytes.spelling.core.GameSession
import com.barksandbytes.spelling.core.Hangman
import com.barksandbytes.spelling.core.LetterMark
import com.barksandbytes.spelling.core.RACK_SLOTS
import com.barksandbytes.spelling.core.RackWatcher
import com.barksandbytes.spelling.core.kid
import com.barksandbytes.spelling.core.recordGame
import com.barksandbytes.spelling.core.set
import com.barksandbytes.spelling.tiles.RackReading
import kotlinx.coroutines.delay

/** What the kid is told after a check or a guess. */
private sealed interface Feedback {
    data object None : Feedback
    data object Right : Feedback
    data class Wrong(val answer: String, val marks: List<LetterMark>, val hintOffered: Boolean) : Feedback
    data object Unsure : Feedback
    data class Guess(val letter: Char, val result: Hangman.Guess) : Feedback
    data object Lost : Feedback
}

/** How many camera frames a single hangman tile must be seen in a row to count as a guess. */
private const val GUESS_FRAMES = 3

@Composable
fun GameScreen(store: AppStore, data: AppData, screen: Screen.Game, go: (Screen) -> Unit) {
    val kid = data.kid(screen.kidId)
    val set = data.set(screen.setId)
    if (kid == null || set == null) {
        LaunchedEffect(Unit) { go(Screen.Kids) }
        return
    }
    val settings = data.settings
    var round by remember { mutableIntStateOf(0) }
    val session = remember(screen, round) { GameSession(kid.id, set, screen.mode, settings) }
    val watcher = remember(screen, round) { RackWatcher() }
    val player = remember { VoicePlayer() }
    DisposableEffect(Unit) { onDispose { player.release() } }

    // GameSession isn't observable, so this is bumped whenever it changes.
    var tick by remember { mutableIntStateOf(0) }
    var wordIndex by remember(session) { mutableIntStateOf(0) }
    var feedback by remember(session) { mutableStateOf<Feedback>(Feedback.None) }
    var seen by remember { mutableStateOf<RackReading?>(null) }
    var hint by remember(session) { mutableStateOf<String?>(null) }
    var flashKey by remember(session) { mutableIntStateOf(0) }
    var flashShowing by remember(session) { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    var typed by remember(session) { mutableStateOf("") }
    var saved by remember(session) { mutableStateOf(false) }
    // Hangman: the single tile being held up, and for how many frames.
    var guessCandidate by remember(session) { mutableStateOf<Char?>(null) }
    var guessFrames by remember(session) { mutableIntStateOf(0) }
    var lastGuess by remember(session) { mutableStateOf<Char?>(null) }

    val camera = rememberPermission(CAMERA)
    LaunchedEffect(Unit) { if (!camera.granted) camera.ask {} }

    fun save() {
        if (saved || session.attempts.isEmpty()) return
        saved = true
        store.update { it.recordGame(session, StickerEmoji.random()) }
    }

    fun exit() {
        save()
        go(Screen.KidHome(kid.id))
    }
    BackHandler { exit() }

    fun check(answer: String) {
        if (session.finished || feedback == Feedback.Right || feedback == Feedback.Lost) return
        if (session.guessing) return
        if (answer.isEmpty()) return
        when (val r = session.check(answer)) {
            GameSession.Result.Right -> feedback = Feedback.Right
            is GameSession.Result.Wrong -> {
                feedback = Feedback.Wrong(answer, r.marks, r.hintOffered)
                player.oops()
            }
        }
        tick++
    }

    fun guess(letter: Char) {
        val h = session.hangman ?: return
        if (h.over) return
        val result = h.guess(letter)
        feedback = if (h.lost) Feedback.Lost else Feedback.Guess(letter, result)
        if (result == Hangman.Guess.MISS) player.oops()
        if (h.lost) session.giveUp()
        tick++
    }

    fun nextWord() {
        session.next()
        wordIndex = session.index
        tick++
        if (session.finished) save()
    }

    fun onReading(reading: RackReading) {
        seen = reading
        if (session.finished || typing || feedback == Feedback.Right || feedback == Feedback.Lost) return
        val sure = reading.tiles.all { it.score >= settings.minTileScore }
        val word = reading.word
        if (session.guessing) {
            if (reading.tiles.isEmpty()) {
                lastGuess = null; guessCandidate = null; guessFrames = 0
                return
            }
            val letter = word.singleOrNull()
            if (letter == null || !sure) {
                guessCandidate = null; guessFrames = 0
                return
            }
            if (letter == guessCandidate) guessFrames++ else { guessCandidate = letter; guessFrames = 1 }
            if (guessFrames == GUESS_FRAMES && letter != lastGuess) {
                lastGuess = letter
                guess(letter)
            }
            return
        }
        if (!settings.autoCheck) return
        val target = session.current?.text ?: return
        when (val a = watcher.feed(word, target, sure, System.currentTimeMillis())) {
            is RackWatcher.Action.Check -> check(a.answer)
            RackWatcher.Action.Unsure -> if (feedback == Feedback.None) feedback = Feedback.Unsure
            RackWatcher.Action.Wait -> if (feedback == Feedback.Unsure) feedback = Feedback.None
        }
    }

    // A new word: reset, then play the recording or flash the word.
    LaunchedEffect(session, wordIndex) {
        watcher.reset()
        feedback = Feedback.None
        hint = null
        typed = ""
        guessCandidate = null; guessFrames = 0; lastGuess = null
        val w = session.current ?: return@LaunchedEffect
        when (screen.mode) {
            GameMode.LISTEN -> w.recording?.let { player.play(store.audioFile(it)) }
            GameMode.FLASH -> flashKey++
            else -> Unit
        }
    }

    LaunchedEffect(session, flashKey) {
        if (flashKey == 0 || session.current == null) return@LaunchedEffect
        if (!session.flash.flash()) return@LaunchedEffect
        tick++
        flashShowing = true
        delay(settings.flashSeconds * 1000L)
        flashShowing = false
    }

    LaunchedEffect(feedback) {
        if (feedback == Feedback.Right) {
            player.cheer()
            delay(1500)
            nextWord()
        }
    }

    tick.let { } // read so the screen redraws when the session changes

    Row(Modifier.fillMaxSize().background(kidColor(kid.colorIndex).copy(alpha = 0.10f))) {
        // Left: the letters the camera reads from the rack (the camera picture itself is hidden).
        Column(Modifier.weight(1f).fillMaxHeight().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { exit() }) { Text("✕", fontSize = 24.sp) }
                Spacer(Modifier.width(12.dp))
                Text(screen.mode.title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                if (!session.finished) Text("${session.index + 1} of ${session.words.size}", fontSize = 20.sp)
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().weight(1f).background(Color.White.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                if (camera.granted && !session.finished) {
                    RackCamera(
                        front = settings.frontCamera,
                        rightToLeft = settings.readRightToLeft,
                        showPreview = false,
                        onReading = ::onReading,
                    )
                    // Empty slots between tiles show as blank tiles, like in Fill in the blank.
                    val w = seen?.word.orEmpty()
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (w.isEmpty()) {
                            Text("I can't see any tiles yet", fontSize = 24.sp, textAlign = TextAlign.Center)
                        } else {
                            Text("I see", fontSize = 22.sp)
                            TileRow(w, size = seenTileSize(w.length))
                        }
                    }
                } else if (!camera.granted) {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("The camera is needed to see your tiles.", fontSize = 20.sp)
                        Button(onClick = { camera.ask {} }) { Text("Allow camera") }
                    }
                }
            }
        }

        // Right: the clue, what happened, and the buttons.
        Column(
            Modifier.weight(1.2f).fillMaxHeight().padding(16.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (session.finished) {
                Finished(session, onAgain = { round++ }, onDone = { exit() })
                return@Column
            }
            val word = session.current!!.text
            ClueView(session, flashShowing, onReplay = {
                session.current?.recording?.let { player.play(store.audioFile(it)) }
            }, onFlashAgain = { flashKey++ })

            hint?.let {
                Text("Hint", fontSize = 18.sp)
                TileRow(it, size = 44.dp)
            }

            FeedbackView(feedback, word)

            if (session.guessing) {
                Text("Hold up one tile to guess a letter, or tap one.", fontSize = 18.sp, textAlign = TextAlign.Center)
                LetterKeyboard(disabled = session.hangman?.guesses.orEmpty(), onLetter = { guess(it) })
            } else if (feedback == Feedback.Lost) {
                Button(onClick = { nextWord() }) { Text("Next word →", fontSize = 22.sp) }
            } else if (feedback != Feedback.Right) {
                if (typing) {
                    TileRow(typed.padEnd(word.length.coerceAtLeast(typed.length), '_'), size = 48.dp)
                    LetterKeyboard(onLetter = { if (typed.length < RACK_SLOTS) typed += it }, onDelete = { typed = typed.dropLast(1) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = {
                            if (typing) check(typed) else {
                                val r = seen
                                when {
                                    r == null || r.tiles.isEmpty() -> feedback = Feedback.Unsure
                                    r.tiles.any { it.score < settings.minTileScore } -> feedback = Feedback.Unsure
                                    else -> check(r.word)
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = RightGreen),
                        modifier = Modifier.height(72.dp),
                    ) { Text("✓ Check", fontSize = 28.sp) }
                    OutlinedButton(onClick = { typing = !typing; typed = "" }, modifier = Modifier.height(72.dp)) {
                        Text(if (typing) "📷 Use tiles" else "⌨ Type instead", fontSize = 18.sp)
                    }
                    if (session.tries >= GameSession.HINT_AFTER_TRIES && session.hintLevel < 2) {
                        OutlinedButton(onClick = { hint = session.hint(); tick++ }, modifier = Modifier.height(72.dp)) {
                            Text("💡 Hint", fontSize = 18.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClueView(session: GameSession, flashShowing: Boolean, onReplay: () -> Unit, onFlashAgain: () -> Unit) {
    when (val clue = session.clue()) {
        is Clue.Listen -> {
            Text("Listen, then build the word.", fontSize = 22.sp)
            Button(onClick = onReplay, modifier = Modifier.height(96.dp)) { Text("🔊 Hear it again", fontSize = 28.sp) }
        }
        is Clue.Flash -> {
            Text(if (flashShowing) "Look carefully…" else "Now build it from memory!", fontSize = 22.sp)
            TileRow(if (flashShowing) clue.word else "_".repeat(clue.word.length), size = tileSizeFor(clue.word.length))
            OutlinedButton(onClick = onFlashAgain, enabled = !flashShowing && session.flash.canFlashAgain) {
                Text("⚡ Show again (${session.flash.flashesLeft} left)", fontSize = 18.sp)
            }
        }
        is Clue.Scrambled -> {
            Text("Put these letters in the right order.", fontSize = 22.sp)
            TileRow(clue.letters, size = tileSizeFor(clue.letters.length))
        }
        is Clue.Blanks -> {
            Text("Fill in the missing letters, then build the whole word.", fontSize = 22.sp, textAlign = TextAlign.Center)
            TileRow(clue.pattern, size = tileSizeFor(clue.pattern.length))
        }
        is Clue.Hangman -> {
            val h = session.hangman!!
            Text("🎈".repeat(clue.balloonsLeft) + "💥".repeat(h.maxWrong - clue.balloonsLeft), fontSize = 36.sp)
            TileRow(clue.pattern, size = tileSizeFor(clue.pattern.length))
            if (h.guesses.isNotEmpty()) Text("Tried: " + h.guesses.joinToString(" "), fontSize = 18.sp)
            if (h.solved) Text("You found it! Now build the whole word.", fontSize = 22.sp, color = RightGreen)
        }
        null -> Unit
    }
}

private fun tileSizeFor(letters: Int): Dp = if (letters <= 6) 64.dp else 52.dp

/** Tiles for what the camera reads, sized so a full rack fits the left-hand panel. */
private fun seenTileSize(slots: Int): Dp = when {
    slots <= 5 -> 56.dp
    slots <= 7 -> 44.dp
    else -> 36.dp
}

@Composable
private fun FeedbackView(feedback: Feedback, word: String) {
    when (feedback) {
        Feedback.None -> Unit
        Feedback.Right -> {
            Text("🎉 Yes! Well done!", fontSize = 34.sp, color = RightGreen, fontWeight = FontWeight.Bold)
            TileRow(word, size = tileSizeFor(word.length), borders = List(word.length) { RightGreen })
        }
        is Feedback.Wrong -> {
            Text("Not quite. Look at the red tiles and try again.", fontSize = 22.sp, color = WrongRed, textAlign = TextAlign.Center)
            val shown = feedback.answer.padEnd(feedback.marks.size, '_')
            TileRow(
                shown,
                size = tileSizeFor(shown.length),
                borders = feedback.marks.map { if (it == LetterMark.RIGHT) RightGreen else WrongRed },
            )
        }
        Feedback.Unsure -> Text("Hold the rack still so I can see every tile.", fontSize = 22.sp, textAlign = TextAlign.Center)
        is Feedback.Guess -> Text(
            when (feedback.result) {
                Hangman.Guess.HIT -> "Yes, ${feedback.letter} is in the word!"
                Hangman.Guess.MISS -> "No ${feedback.letter}. Pop!"
                Hangman.Guess.ALREADY_TRIED -> "You already tried ${feedback.letter}."
            },
            fontSize = 24.sp,
            color = if (feedback.result == Hangman.Guess.HIT) RightGreen else Color.Unspecified,
        )
        Feedback.Lost -> {
            Text("All the balloons popped! The word was:", fontSize = 22.sp)
            TileRow(word, size = tileSizeFor(word.length))
        }
    }
}

@Composable
private fun Finished(session: GameSession, onAgain: () -> Unit, onDone: () -> Unit) {
    Spacer(Modifier.height(24.dp))
    if (session.words.isEmpty()) {
        Text("There are no words for this game yet.", fontSize = 26.sp)
    } else if (session.allSolved) {
        Text("🏆", fontSize = 96.sp)
        Text("You spelled every word! You won a sticker!", fontSize = 28.sp, textAlign = TextAlign.Center)
    } else {
        Text("⭐", fontSize = 96.sp)
        Text("Great practice! Play again to win a sticker.", fontSize = 28.sp, textAlign = TextAlign.Center)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Button(onClick = onAgain, modifier = Modifier.height(72.dp)) { Text("Play again", fontSize = 24.sp) }
        OutlinedButton(onClick = onDone, modifier = Modifier.height(72.dp)) { Text("Done", fontSize = 24.sp) }
    }
}

/** A–Z buttons for hangman guesses and for typing when the tiles aren't handy. */
@Composable
fun LetterKeyboard(disabled: Set<Char> = emptySet(), onLetter: (Char) -> Unit, onDelete: (() -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        for (row in ('A'..'Z').toList().chunked(9)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in row) {
                    Button(
                        onClick = { onLetter(c) },
                        enabled = c !in disabled,
                        modifier = Modifier.size(48.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TileGreen, contentColor = Color.Black),
                    ) { Text(c.toString(), fontSize = 22.sp, fontWeight = FontWeight.Bold) }
                }
                if (onDelete != null && row.last() == 'Z') {
                    Button(onClick = onDelete, modifier = Modifier.height(48.dp)) { Text("⌫", fontSize = 22.sp) }
                }
            }
        }
    }
}
