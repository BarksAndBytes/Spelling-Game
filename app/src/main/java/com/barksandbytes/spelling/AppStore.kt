package com.barksandbytes.spelling

import android.content.Context
import android.net.Uri
import android.util.Log
import com.barksandbytes.spelling.core.AppData
import com.barksandbytes.spelling.core.Backup
import com.barksandbytes.spelling.core.appDataFromJson
import com.barksandbytes.spelling.core.mergeImport
import com.barksandbytes.spelling.core.recordingsInUse
import com.barksandbytes.spelling.core.toJson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.Executors

/**
 * Keeps everything in one JSON file in the app's private storage, plus the parent's
 * recordings in an audio folder. The data is small (a few kids, a few hundred words),
 * so the whole file is rewritten on each change, atomically, off the main thread.
 */
class AppStore(context: Context) {
    private val dir: File = context.filesDir
    private val dataFile = File(dir, "data.json")
    val audioDir: File = File(dir, "audio").apply { mkdirs() }
    private val writer = Executors.newSingleThreadExecutor()

    private val state = MutableStateFlow(load())
    val data: StateFlow<AppData> = state.asStateFlow()

    init {
        removeUnusedRecordings()
    }

    fun update(change: (AppData) -> AppData) {
        val next = change(state.value)
        if (next == state.value) return
        state.value = next
        val json = next.toJson()
        writer.execute { writeAtomically(json) }
    }

    fun audioFile(name: String): File = File(audioDir, name)

    /** A file name for a new recording of a word. Old recordings are tidied up on the next start. */
    fun newRecordingName(wordId: String): String = "$wordId-${System.currentTimeMillis()}.m4a"

    fun exportTo(context: Context, uri: Uri) {
        val out = context.contentResolver.openOutputStream(uri) ?: error("Couldn't open the file to write")
        out.use { Backup.write(state.value, { name -> audioFile(name).takeIf { it.exists() }?.readBytes() }, it) }
    }

    fun readBackup(context: Context, uri: Uri): Backup.Contents {
        val input = context.contentResolver.openInputStream(uri) ?: error("Couldn't open the file")
        return input.use { Backup.read(it) }
    }

    fun applyBackup(contents: Backup.Contents) {
        for ((name, bytes) in contents.audio) {
            if (Backup.isSafeFileName(name)) audioFile(name).writeBytes(bytes)
        }
        update { it.mergeImport(contents.data) }
    }

    private fun load(): AppData {
        if (!dataFile.exists()) return AppData()
        return try {
            appDataFromJson(dataFile.readText())
        } catch (e: Exception) {
            // Keep the unreadable file rather than overwrite it, so nothing is lost for good.
            Log.e(TAG, "Couldn't read saved data", e)
            dataFile.renameTo(File(dir, "data-unreadable-${System.currentTimeMillis()}.json"))
            AppData()
        }
    }

    private fun writeAtomically(json: String) {
        val tmp = File(dir, "data.json.tmp")
        tmp.writeText(json)
        if (!tmp.renameTo(dataFile)) {
            dataFile.delete()
            tmp.renameTo(dataFile)
        }
    }

    private fun removeUnusedRecordings() {
        val inUse = state.value.recordingsInUse()
        audioDir.listFiles()?.filter { it.name !in inUse }?.forEach { it.delete() }
    }

    private companion object {
        const val TAG = "AppStore"
    }
}
