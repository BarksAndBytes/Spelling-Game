package com.barksandbytes.spelling.core

import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

fun newId(): String = UUID.randomUUID().toString()

val AppJson = Json {
    prettyPrint = true
    ignoreUnknownKeys = true
    encodeDefaults = true
}

fun AppData.toJson(): String = AppJson.encodeToString(AppData.serializer(), this)

fun appDataFromJson(text: String): AppData {
    val data = AppJson.decodeFromString(AppData.serializer(), text)
    require(data.formatVersion <= AppData.FORMAT_VERSION) {
        "This file was made by a newer version of the app (format ${data.formatVersion})"
    }
    return data
}

// ---- Queries ----

fun AppData.kid(id: String): Kid? = kids.firstOrNull { it.id == id }
fun AppData.set(id: String): WordSet? = sets.firstOrNull { it.id == id }

/** A kid's sets, newest first. */
fun AppData.setsFor(kidId: String, includeArchived: Boolean = true): List<WordSet> =
    sets.filter { it.kidId == kidId && (includeArchived || !it.archived) }.sortedByDescending { it.createdAt }

/** The set a kid practises: the one the parent picked, else the newest not archived. */
fun AppData.currentSet(kidId: String): WordSet? {
    val picked = kid(kidId)?.currentSetId?.let { set(it) }
    if (picked != null && !picked.archived) return picked
    return setsFor(kidId, includeArchived = false).firstOrNull()
}

fun AppData.stickersFor(kidId: String): List<Sticker> = stickers.filter { it.kidId == kidId }.sortedBy { it.at }

// ---- Changes (each returns a new AppData) ----

fun AppData.upsertKid(kid: Kid): AppData =
    copy(kids = if (kids.any { it.id == kid.id }) kids.map { if (it.id == kid.id) kid else it } else kids + kid)

/** Removes a kid with all their sets, progress and stickers. */
fun AppData.removeKid(kidId: String): AppData = copy(
    kids = kids.filterNot { it.id == kidId },
    sets = sets.filterNot { it.kidId == kidId },
    attempts = attempts.filterNot { it.kidId == kidId },
    stickers = stickers.filterNot { it.kidId == kidId },
)

/** Saves a set. A brand-new set becomes the kid's current set. */
fun AppData.upsertSet(set: WordSet): AppData {
    val isNew = sets.none { it.id == set.id }
    val withSet = copy(sets = if (isNew) sets + set else sets.map { if (it.id == set.id) set else it })
    return if (isNew) withSet.makeCurrent(set.kidId, set.id) else withSet
}

fun AppData.makeCurrent(kidId: String, setId: String?): AppData =
    copy(kids = kids.map { if (it.id == kidId) it.copy(currentSetId = setId) else it })

fun AppData.removeSet(setId: String): AppData = copy(
    sets = sets.filterNot { it.id == setId },
    attempts = attempts.filterNot { it.setId == setId },
    stickers = stickers.filterNot { it.setId == setId },
    kids = kids.map { if (it.currentSetId == setId) it.copy(currentSetId = null) else it },
)

/** Recording file names no word refers to any more, so they can be deleted. */
fun AppData.recordingsInUse(): Set<String> = sets.flatMap { s -> s.words.mapNotNull { it.recording } }.toSet()

/** Adds a finished game's attempts, and a sticker when every word was solved. */
fun AppData.recordGame(session: GameSession, stickerEmoji: String): AppData = copy(
    attempts = attempts + session.attempts,
    stickers = if (session.allSolved) {
        stickers + Sticker(session.kidId, session.set.id, session.mode, session.attempts.maxOf { it.at }, stickerEmoji)
    } else stickers,
)

// ---- Progress ----

data class WordProgress(
    val word: Word,
    val played: Int,
    val firstTryRight: Int,
    val neededHints: Int,
    val notSolved: Int,
) {
    /** Right first time less than half the times it was played, or ever needed a hint. */
    val tricky: Boolean get() = played > 0 && (firstTryRight * 2 < played || neededHints > 0 || notSolved > 0)
}

data class SetProgress(val set: WordSet, val words: List<WordProgress>, val lastPlayed: Long?) {
    val tricky: List<WordProgress> get() = words.filter { it.tricky }
}

fun AppData.progress(setId: String): SetProgress? {
    val set = set(setId) ?: return null
    val forSet = attempts.filter { it.setId == setId }
    val byWord = forSet.groupBy { it.wordId }
    val words = set.words.map { w ->
        val a = byWord[w.id].orEmpty()
        WordProgress(
            word = w,
            played = a.size,
            firstTryRight = a.count { it.firstTry },
            neededHints = a.count { it.hintLevel > 0 },
            notSolved = a.count { !it.solved },
        )
    }
    return SetProgress(set, words, forSet.maxOfOrNull { it.at })
}

// ---- Backup ----

/**
 * A backup is a zip with data.json and the parent's recordings under audio/.
 * [audio] gives the bytes of a recording by file name (null if missing).
 */
object Backup {
    const val DATA_ENTRY = "data.json"
    const val AUDIO_DIR = "audio/"

    fun write(data: AppData, audio: (String) -> ByteArray?, out: OutputStream) {
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(DATA_ENTRY))
            zip.write(data.toJson().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            for (name in data.recordingsInUse().sorted()) {
                val bytes = audio(name) ?: continue
                zip.putNextEntry(ZipEntry(AUDIO_DIR + name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }

    class Contents(val data: AppData, val audio: Map<String, ByteArray>)

    fun read(input: InputStream): Contents {
        var data: AppData? = null
        val audio = mutableMapOf<String, ByteArray>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                when {
                    name == DATA_ENTRY -> data = appDataFromJson(zip.readBytes().toString(Charsets.UTF_8))
                    name.startsWith(AUDIO_DIR) && isSafeFileName(name.removePrefix(AUDIO_DIR)) ->
                        audio[name.removePrefix(AUDIO_DIR)] = zip.readBytes()
                }
            }
        }
        return Contents(data ?: error("Not a spelling game backup: no $DATA_ENTRY inside"), audio)
    }

    /** Recording names are plain file names; anything with a path in it is ignored. */
    fun isSafeFileName(name: String): Boolean =
        name.isNotEmpty() && name.length <= 100 && name.all { it.isLetterOrDigit() || it in "-_." } && !name.startsWith(".")
}

/** What importing a backup would do, so the parent can confirm before anything is overwritten. */
data class ImportPlan(val newKids: Int, val newSets: Int, val replacedSets: Int, val replacedKids: Int)

fun AppData.planImport(incoming: AppData): ImportPlan {
    val kidIds = kids.map { it.id }.toSet()
    val setIds = sets.map { it.id }.toSet()
    return ImportPlan(
        newKids = incoming.kids.count { it.id !in kidIds },
        newSets = incoming.sets.count { it.id !in setIds },
        replacedSets = incoming.sets.count { it.id in setIds },
        replacedKids = incoming.kids.count { it.id in kidIds },
    )
}

/**
 * Merges a backup into this data by id: kids and sets in the backup replace ones with the
 * same id, others are added. Progress and stickers are combined without duplicates.
 * Tile kit and settings come from the backup only if this phone has none counted yet.
 */
fun AppData.mergeImport(incoming: AppData): AppData {
    var out = this
    for (k in incoming.kids) out = out.upsertKid(k)
    val inSetIds = incoming.sets.map { it.id }.toSet()
    out = out.copy(sets = out.sets.filterNot { it.id in inSetIds } + incoming.sets)
    out = out.copy(
        attempts = (out.attempts + incoming.attempts).distinct(),
        stickers = (out.stickers + incoming.stickers).distinct(),
        tileKit = out.tileKit.ifEmpty { incoming.tileKit },
    )
    return out
}
