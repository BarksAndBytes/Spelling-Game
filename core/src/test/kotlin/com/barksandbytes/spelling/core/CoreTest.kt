package com.barksandbytes.spelling.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WordsTest {
    @Test fun cleansToCapitals() {
        assertEquals("CANT", WordCleaner.clean(" can't "))
        assertEquals("BIRD", WordCleaner.clean("Bird!"))
    }

    @Test fun parsesNumberedSchoolList() {
        val text = "Spelling words week 12\n1. cat\n2) Dog, 3. don't\n4. cat\n"
        assertEquals(listOf("SPELLING", "WORDS", "WEEK", "CAT", "DOG", "DONT"), WordCleaner.parseList(text))
        assertEquals(listOf("SPELLING", "WORDS", "WEEK", "CAT", "DOG", "DONT"), WordCleaner.parseList(text, minLength = 3))
    }

    @Test fun warnsButNeverEmpty() {
        assertEquals(listOf(WordWarning.TooLong(9)), wordWarnings("ELEPHANTS", emptyMap()))
        assertEquals(
            listOf(WordWarning.NotEnoughTiles('T', 2, 1)),
            wordWarnings("LITTLE", mapOf('T' to 1, 'L' to 2)),
        )
        assertEquals(listOf(WordWarning.Duplicate), wordWarnings("CAT", emptyMap(), listOf("CAT")))
        assertEquals(listOf(WordWarning.Empty), wordWarnings("", emptyMap()))
    }
}

class GamesTest {
    @Test fun marksSlots() {
        val r = LetterMark.RIGHT
        assertEquals(listOf(r, LetterMark.WRONG, r), markAnswer("CAT", "COT"))
        assertEquals(listOf(r, r, LetterMark.MISSING), markAnswer("CAT", "CA"))
        assertEquals(listOf(r, r, r, LetterMark.EXTRA), markAnswer("CAT", "CATS"))
    }

    @Test fun scrambleNeverReturnsTheWord() {
        val rnd = Random(1)
        repeat(200) { assertNotEquals("NO", scramble("NO", rnd)) }
        assertEquals("AAA", scramble("AAA", rnd))
        val s = scramble("LINCOLN", rnd)
        assertEquals("LINCOLN".toList().sorted(), s.toList().sorted())
    }

    @Test fun blanksLeaveALetter() {
        val rnd = Random(2)
        assertEquals(1, blankPositions("AT", rnd).size)
        assertEquals(2, blankPositions("BIRD", rnd).size)
        assertEquals(3, blankPositions("LINCOLN", rnd).size)
        assertEquals("B_R_", withBlanks("BIRD", setOf(1, 3)))
    }

    @Test fun hangman() {
        val h = Hangman("CAT", maxWrong = 2)
        assertEquals(Hangman.Guess.HIT, h.guess('c'))
        assertEquals(Hangman.Guess.ALREADY_TRIED, h.guess('C'))
        assertEquals("C__", h.revealed)
        assertEquals(Hangman.Guess.MISS, h.guess('Z'))
        assertEquals(1, h.balloonsLeft)
        h.guess('A'); h.guess('T')
        assertTrue(h.solved)
        val lost = Hangman("CAT", maxWrong = 2)
        lost.guess('X'); lost.guess('Y')
        assertTrue(lost.lost)
    }

    @Test fun flashThreeTimesInAll() {
        val f = FlashCounter()
        assertTrue(f.flash()); assertTrue(f.flash()); assertTrue(f.flash())
        assertFalse(f.flash())
        assertEquals(0, f.flashesLeft)
    }

    private fun set() = WordSet(
        "s1", "k1", "Week 1", 0,
        words = listOf(Word("w1", "CAT", recording = "w1.m4a"), Word("w2", "DOG"), Word("w3", "BIRD")),
    )

    @Test fun listenOnlyUsesRecordedWords() {
        assertEquals(listOf("w1"), playableWords(set(), GameMode.LISTEN).map { it.id })
        assertEquals(3, playableWords(set(), GameMode.UNSCRAMBLE).size)
    }

    @Test fun sessionCountsTriesAndEarnsSticker() {
        val s = GameSession("k1", set(), GameMode.FILL_BLANK, random = Random(3), clock = { 5L })
        val first = s.current!!.text
        assertIs<GameSession.Result.Wrong>(s.check("XX"))
        assertIs<GameSession.Result.Wrong>(s.check("XX"))
        val third = s.check("XX")
        assertTrue((third as GameSession.Result.Wrong).hintOffered)
        assertEquals(first.take(1), s.hint().take(1))
        assertEquals(GameSession.Result.Right, s.check(first))
        s.next()
        while (!s.finished) { s.check(s.current!!.text); s.next() }
        assertTrue(s.allSolved)
        val a = s.attempts.first()
        assertEquals(4, a.tries); assertFalse(a.firstTry); assertEquals(1, a.hintLevel)
        val data = AppData(kids = listOf(Kid("k1", "Sam")), sets = listOf(set())).recordGame(s, "⭐")
        assertEquals(1, data.stickersFor("k1").size)
        assertEquals(3, data.attempts.size)
        assertTrue(data.progress("s1")!!.tricky.any { it.word.text == first })
    }

    @Test fun hangmanGiveUpIsNotSolved() {
        val s = GameSession("k1", set(), GameMode.HANGMAN, random = Random(4))
        assertTrue(s.guessing)
        assertIs<Clue.Hangman>(s.clue())
        s.giveUp(); s.next()
        while (!s.finished) { s.check(s.current!!.text); s.next() }
        assertFalse(s.allSolved)
    }

    @Test fun watcherWaitsForAFullSteadyRack() {
        val w = RackWatcher(steadyMillis = 1000, matchFrames = 3)
        assertEquals(RackWatcher.Action.Wait, w.feed("CA", "CAT", true, 0))
        assertEquals(RackWatcher.Action.Wait, w.feed("CA", "CAT", true, 2000)) // too short: never checked
        assertEquals(RackWatcher.Action.Unsure, w.feed("CAT", "CAT", false, 2100))
        w.feed("CAT", "CAT", true, 2200)
        w.feed("CAT", "CAT", true, 2230)
        assertEquals(RackWatcher.Action.Check("CAT"), w.feed("CAT", "CAT", true, 2260))
        assertEquals(RackWatcher.Action.Wait, w.feed("CAT", "CAT", true, 2300)) // already checked
        w.feed("COT", "CAT", true, 3000)
        assertEquals(RackWatcher.Action.Wait, w.feed("COT", "CAT", true, 3500))
        assertEquals(RackWatcher.Action.Check("COT"), w.feed("COT", "CAT", true, 4000))
    }
}

class DataTest {
    private fun sample(): AppData {
        val kid = Kid("k1", "Sam", icon = "🦊")
        val old = WordSet("s0", "k1", "Old", 1, words = listOf(Word("a", "AT")))
        val new = WordSet("s1", "k1", "New", 2, words = listOf(Word("b", "BIRD", recording = "b.m4a")))
        return AppData(kids = listOf(kid), tileKit = mapOf('A' to 2)).upsertSet(old).upsertSet(new)
    }

    @Test fun newSetBecomesCurrent() {
        val d = sample()
        assertEquals("s1", d.currentSet("k1")!!.id)
        assertEquals("s0", d.makeCurrent("k1", "s0").currentSet("k1")!!.id)
        val archived = d.upsertSet(d.set("s1")!!.copy(archived = true))
        assertEquals("s0", archived.currentSet("k1")!!.id)
        assertNull(d.removeKid("k1").currentSet("k1"))
    }

    @Test fun jsonRoundTrip() {
        val d = sample()
        assertEquals(d, appDataFromJson(d.toJson()))
    }

    @Test fun backupRoundTripAndMerge() {
        val d = sample()
        val out = ByteArrayOutputStream()
        Backup.write(d, { name -> if (name == "b.m4a") byteArrayOf(1, 2, 3) else null }, out)
        val back = Backup.read(ByteArrayInputStream(out.toByteArray()))
        assertEquals(d, back.data)
        assertContentEquals(byteArrayOf(1, 2, 3), back.audio["b.m4a"])

        val other = AppData(kids = listOf(Kid("k2", "Alex")))
        val plan = other.planImport(back.data)
        assertEquals(ImportPlan(newKids = 1, newSets = 2, replacedSets = 0, replacedKids = 0), plan)
        val merged = other.mergeImport(back.data)
        assertEquals(2, merged.kids.size)
        assertEquals(mapOf('A' to 2), merged.tileKit)
        assertEquals(2, merged.mergeImport(back.data).sets.size)
    }

    @Test fun rejectsUnsafeNames() {
        assertTrue(Backup.isSafeFileName("abc-1.m4a"))
        assertFalse(Backup.isSafeFileName("../x"))
        assertFalse(Backup.isSafeFileName(".hidden"))
    }
}
