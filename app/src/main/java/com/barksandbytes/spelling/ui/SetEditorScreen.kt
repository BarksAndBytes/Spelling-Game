package com.barksandbytes.spelling.ui

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.barksandbytes.spelling.AppStore
import com.barksandbytes.spelling.Screen
import com.barksandbytes.spelling.audio.VoicePlayer
import com.barksandbytes.spelling.audio.VoiceRecorder
import com.barksandbytes.spelling.core.AppData
import com.barksandbytes.spelling.core.Word
import com.barksandbytes.spelling.core.WordCleaner
import com.barksandbytes.spelling.core.WordSet
import com.barksandbytes.spelling.core.kid
import com.barksandbytes.spelling.core.message
import com.barksandbytes.spelling.core.newId
import com.barksandbytes.spelling.core.set
import com.barksandbytes.spelling.core.upsertSet
import com.barksandbytes.spelling.core.wordWarnings
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SetEditorScreen(store: AppStore, data: AppData, screen: Screen.SetEditor, go: (Screen) -> Unit) {
    val context = LocalContext.current
    val kid = data.kid(screen.kidId)
    if (kid == null) {
        LaunchedEffect(Unit) { go(Screen.Parent()) }
        return
    }
    val existing = screen.setId?.let { data.set(it) }
    var name by remember { mutableStateOf(existing?.name ?: defaultSetName()) }
    val words = remember { (existing?.words ?: emptyList()).toMutableStateList() }
    var pasted by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<String>?>(null) }
    var reading by remember { mutableStateOf(false) }
    var recordingId by remember { mutableStateOf<String?>(null) }
    var recordingFileName by remember { mutableStateOf<String?>(null) }

    val recorder = remember { VoiceRecorder(context) }
    val player = remember { VoicePlayer() }
    DisposableEffect(Unit) {
        onDispose {
            recorder.stop()
            player.release()
        }
    }
    val mic = rememberPermission(MICROPHONE)
    val camera = rememberPermission(CAMERA)

    fun addWords(list: List<String>) {
        val have = words.map { it.text }.toSet()
        for (w in list) if (w.isNotEmpty() && w !in have) words += Word(newId(), w)
    }

    fun onPhoto(uri: Uri) {
        reading = true
        readSheet(context, uri,
            onWords = { reading = false; found = it },
            onError = { reading = false; Toast.makeText(context, "Couldn't read the photo: ${it.message}", Toast.LENGTH_LONG).show() },
        )
    }

    val photoFile = remember { File(context.cacheDir, "photos/sheet.jpg").apply { parentFile?.mkdirs() } }
    val photoUri = remember { FileProvider.getUriForFile(context, "${context.packageName}.files", photoFile) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) onPhoto(photoUri) }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) onPhoto(uri) }

    fun toggleRecording(index: Int) {
        val w = words[index]
        if (recordingId == w.id) {
            val fileName = recordingFileName
            val ok = recorder.stop()
            recordingId = null
            if (ok && fileName != null) words[index] = w.copy(recording = fileName)
            recordingFileName = null
            return
        }
        mic.ask { granted ->
            if (!granted) return@ask
            player.stop()
            val fileName = store.newRecordingName(w.id)
            try {
                recorder.start(store.audioFile(fileName))
                recordingId = w.id
                recordingFileName = fileName
            } catch (e: Exception) {
                Toast.makeText(context, "Couldn't start recording: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun save() {
        if (recordingId != null) recorder.stop()
        val cleaned = words.map { it.copy(text = WordCleaner.clean(it.text)) }.filter { it.text.isNotEmpty() }.distinctBy { it.text }
        val set = WordSet(
            id = existing?.id ?: newId(),
            kidId = kid.id,
            name = name.trim().ifEmpty { defaultSetName() },
            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
            archived = existing?.archived ?: false,
            words = cleaned,
        )
        store.update { it.upsertSet(set) }
        go(Screen.Parent(kid.id))
    }

    Column(Modifier.fillMaxSize()) {
        Header(if (existing == null) "New word set for ${kid.name}" else "Edit ${existing.name}", onBack = { go(Screen.Parent(kid.id)) }) {
            Button(
                onClick = { save() },
                enabled = words.any { WordCleaner.clean(it.text).isNotEmpty() },
                colors = ButtonDefaults.buttonColors(containerColor = TileGreen, contentColor = Color.Black),
            ) { Text("Save", fontSize = 18.sp) }
        }
        Row(Modifier.fillMaxSize()) {
            // Left: name and ways to add words.
            Column(
                Modifier.width(340.dp).fillMaxHeight().padding(12.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(name, { name = it }, label = { Text("Name of this list") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    pasted, { pasted = it },
                    label = { Text("Type or paste words") },
                    placeholder = { Text("One per line, or separated by commas") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = { addWords(WordCleaner.parseList(pasted)); pasted = "" }, enabled = pasted.isNotBlank()) {
                    Text("Add these words")
                }
                Text("Or read the school sheet", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { camera.ask { if (it) takePhoto.launch(photoUri) } }) { Text("📷 Take photo") }
                    OutlinedButton(onClick = {
                        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Text("🖼 Choose photo") }
                }
                if (reading) Text("Reading the photo…")
                Text(
                    "Words are saved in capitals, letters only. Tap 🎤 to record yourself saying each word " +
                        "for Listen and spell; tap again to stop.",
                    fontSize = 14.sp, color = Color.Gray,
                )
            }
            // Right: the words.
            Column(Modifier.weight(1f).fillMaxHeight().padding(12.dp)) {
                val missing = words.count { it.recording == null }
                Text(
                    "${words.size} words" + if (words.isNotEmpty() && missing > 0) ", $missing still to record" else "",
                    fontSize = 18.sp, fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(words, key = { _, w -> w.id }) { index, w ->
                        val others = words.filterIndexed { i, _ -> i != index }.map { WordCleaner.clean(it.text) }
                        val warnings = wordWarnings(WordCleaner.clean(w.text), data.tileKit, others)
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("${index + 1}.", modifier = Modifier.width(32.dp))
                                    OutlinedTextField(
                                        w.text,
                                        { words[index] = w.copy(text = WordCleaner.clean(it)) },
                                        singleLine = true,
                                        modifier = Modifier.width(180.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    val isRecording = recordingId == w.id
                                    Button(
                                        onClick = { toggleRecording(index) },
                                        enabled = recordingId == null || isRecording,
                                        colors = ButtonDefaults.buttonColors(containerColor = if (isRecording) WrongRed else RackBlue),
                                    ) { Text(if (isRecording) "⏹ Stop" else if (w.recording == null) "🎤 Record" else "🎤 Redo") }
                                    Spacer(Modifier.width(4.dp))
                                    if (w.recording != null) {
                                        TextButton(onClick = { w.recording?.let { player.play(store.audioFile(it)) } }, enabled = recordingId == null) { Text("▶ Play") }
                                    }
                                    Spacer(Modifier.weight(1f))
                                    TextButton(onClick = { words.removeAt(index) }, enabled = recordingId == null) { Text("Remove", color = WrongRed) }
                                }
                                OutlinedTextField(
                                    w.note, { words[index] = w.copy(note = it) },
                                    placeholder = { Text("Optional note, e.g. a sentence that uses it") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().padding(start = 32.dp, top = 4.dp),
                                )
                                for (warning in warnings) {
                                    Text("⚠ ${warning.message()}", color = WrongRed, fontSize = 14.sp, modifier = Modifier.padding(start = 32.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    found?.let { list ->
        FoundWordsDialog(list, onAdd = { addWords(it); found = null }, onDismiss = { found = null })
    }
}

@Composable
private fun FoundWordsDialog(list: List<String>, onAdd: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val picked = remember { mutableStateListOf<String>().apply { addAll(list) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (list.isEmpty()) "No words found" else "Words found in the photo") },
        text = {
            if (list.isEmpty()) {
                Text("Try again with the sheet flat, well lit and filling the photo.")
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Untick anything that isn't a spelling word, like headings.")
                    for (w in list) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { if (w in picked) picked.remove(w) else picked.add(w) },
                        ) {
                            Checkbox(checked = w in picked, onCheckedChange = { if (it) picked.add(w) else picked.remove(w) })
                            Text(w, fontSize = 18.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(list.filter { it in picked }) }, enabled = picked.isNotEmpty()) { Text("Add ${picked.size} words") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun defaultSetName(): String = "Week of " + SimpleDateFormat("d MMM", Locale.getDefault()).format(Date())

/** Reads the words on a photo of the school list with ML Kit's bundled, offline text model. */
private fun readSheet(context: Context, uri: Uri, onWords: (List<String>) -> Unit, onError: (Exception) -> Unit) {
    val image = try {
        InputImage.fromFilePath(context, uri)
    } catch (e: Exception) {
        onError(e); return
    }
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    recognizer.process(image)
        .addOnSuccessListener { onWords(WordCleaner.parseList(it.text, minLength = 2)) }
        .addOnFailureListener { onError(it) }
        .addOnCompleteListener { recognizer.close() }
}
