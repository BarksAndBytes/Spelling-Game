package com.barksandbytes.spelling.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barksandbytes.spelling.AppStore
import com.barksandbytes.spelling.Screen
import com.barksandbytes.spelling.camera.RackCamera
import com.barksandbytes.spelling.core.AppData
import com.barksandbytes.spelling.core.Backup
import com.barksandbytes.spelling.core.ImportPlan
import com.barksandbytes.spelling.core.Kid
import com.barksandbytes.spelling.core.WordSet
import com.barksandbytes.spelling.core.currentSet
import com.barksandbytes.spelling.core.kid
import com.barksandbytes.spelling.core.makeCurrent
import com.barksandbytes.spelling.core.newId
import com.barksandbytes.spelling.core.planImport
import com.barksandbytes.spelling.core.progress
import com.barksandbytes.spelling.core.removeKid
import com.barksandbytes.spelling.core.removeSet
import com.barksandbytes.spelling.core.set
import com.barksandbytes.spelling.core.setsFor
import com.barksandbytes.spelling.core.upsertKid
import com.barksandbytes.spelling.core.upsertSet
import com.barksandbytes.spelling.tiles.RackReading
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/** A sum only a grown-up is likely to answer, with four big choices. */
@Composable
fun ParentGateScreen(go: (Screen) -> Unit) {
    val a = remember { Random.nextInt(6, 13) }
    val b = remember { Random.nextInt(6, 13) }
    val choices = remember {
        (setOf(a + b) + generateSequence { a + b + Random.nextInt(-6, 7) }.filter { it != a + b && it > 0 }.take(10).toSet())
            .take(4).shuffled()
    }
    var wrong by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Header("Grown-ups only", onBack = { go(Screen.Kids) })
        Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("What is $a + $b?", fontSize = 40.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                for (c in choices) {
                    Button(onClick = { if (c == a + b) go(Screen.Parent()) else wrong = true }, modifier = Modifier.size(120.dp, 80.dp)) {
                        Text("$c", fontSize = 32.sp)
                    }
                }
            }
            if (wrong) {
                Spacer(Modifier.height(16.dp))
                Text("Not quite.", fontSize = 22.sp, color = WrongRed)
            }
        }
    }
}

@Composable
fun ParentHomeScreen(store: AppStore, data: AppData, selectedKidId: String?, go: (Screen) -> Unit) {
    val context = LocalContext.current
    val selected = data.kid(selectedKidId ?: "") ?: data.kids.firstOrNull()
    var editingKid by remember { mutableStateOf<Kid?>(null) }
    var deletingSet by remember { mutableStateOf<WordSet?>(null) }
    var pendingImport by remember { mutableStateOf<Pair<Backup.Contents, ImportPlan>?>(null) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            val msg = try {
                store.exportTo(context, uri); "Backup saved"
            } catch (e: Exception) {
                "Backup failed: ${e.message}"
            }
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val contents = store.readBackup(context, uri)
                pendingImport = contents to data.planImport(contents.data)
            } catch (e: Exception) {
                Toast.makeText(context, "Couldn't read that backup: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Header("Grown-ups", onBack = { go(Screen.Kids) }) {
            TextButton(onClick = { go(Screen.TileKit) }) { Text("Tile kit", color = Color.White) }
            TextButton(onClick = { go(Screen.Settings) }) { Text("Settings", color = Color.White) }
            TextButton(onClick = {
                val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                exporter.launch("spelling-backup-$stamp.zip")
            }) { Text("Back up", color = Color.White) }
            TextButton(onClick = { importer.launch(arrayOf("application/zip", "application/octet-stream")) }) {
                Text("Restore", color = Color.White)
            }
        }
        Row(Modifier.fillMaxSize()) {
            // Kids
            Column(Modifier.width(240.dp).fillMaxHeight().background(Color(0x0F000000)).padding(12.dp)) {
                Text("Kids", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(data.kids, key = { it.id }) { kid ->
                        val isSelected = kid.id == selected?.id
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(if (isSelected) kidColor(kid.colorIndex).copy(alpha = 0.25f) else Color.Transparent, RoundedCornerShape(12.dp))
                                .clickable { go(Screen.Parent(kid.id)) }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(44.dp).background(kidColor(kid.colorIndex), CircleShape), contentAlignment = Alignment.Center) {
                                Text(kid.icon, fontSize = 26.sp)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(kid.name, fontSize = 20.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = { editingKid = kid }) { Text("Edit") }
                        }
                    }
                }
                Button(onClick = { editingKid = Kid(newId(), "", colorIndex = data.kids.size, icon = KidIcons[data.kids.size % KidIcons.size]) }, modifier = Modifier.fillMaxWidth()) {
                    Text("+ Add a kid")
                }
            }
            // Sets of the selected kid
            Column(Modifier.weight(1f).fillMaxHeight().padding(16.dp)) {
                if (selected == null) {
                    Text("Add a kid first, then add their school word lists.", fontSize = 22.sp)
                    return@Column
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${selected.name}'s word sets", fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Button(onClick = { go(Screen.SetEditor(selected.id, null)) }) { Text("+ New word set", fontSize = 18.sp) }
                }
                Spacer(Modifier.height(8.dp))
                val sets = data.setsFor(selected.id)
                val current = data.currentSet(selected.id)
                if (sets.isEmpty()) Text("No word sets yet. Add this week's list from school.", fontSize = 18.sp)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(sets, key = { it.id }) { set ->
                        SetCard(
                            set = set,
                            isCurrent = set.id == current?.id,
                            lastPlayed = data.progress(set.id)?.lastPlayed,
                            onEdit = { go(Screen.SetEditor(selected.id, set.id)) },
                            onCurrent = { store.update { it.makeCurrent(selected.id, set.id) } },
                            onProgress = { go(Screen.Progress(selected.id, set.id)) },
                            onArchive = { store.update { it.upsertSet(set.copy(archived = !set.archived)) } },
                            onDelete = { deletingSet = set },
                        )
                    }
                }
            }
        }
    }

    editingKid?.let { kid ->
        KidEditorDialog(
            kid = kid,
            isNew = data.kid(kid.id) == null,
            onSave = { store.update { d -> d.upsertKid(it) }; editingKid = null; go(Screen.Parent(it.id)) },
            onDelete = { store.update { d -> d.removeKid(kid.id) }; editingKid = null; go(Screen.Parent()) },
            onDismiss = { editingKid = null },
        )
    }
    deletingSet?.let { set ->
        AlertDialog(
            onDismissRequest = { deletingSet = null },
            title = { Text("Delete \"${set.name}\"?") },
            text = { Text("Its ${set.words.size} words, recordings and progress will be removed. Archive it instead to keep them.") },
            confirmButton = { TextButton(onClick = { store.update { it.removeSet(set.id) }; deletingSet = null }) { Text("Delete", color = WrongRed) } },
            dismissButton = { TextButton(onClick = { deletingSet = null }) { Text("Cancel") } },
        )
    }
    pendingImport?.let { (contents, plan) ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("Restore this backup?") },
            text = {
                Text(
                    "Adds ${plan.newKids} kids and ${plan.newSets} word sets." +
                        if (plan.replacedSets + plan.replacedKids > 0) {
                            " Replaces ${plan.replacedSets} word sets and ${plan.replacedKids} kids that are already on this phone with the backup's copy."
                        } else ""
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    store.applyBackup(contents)
                    pendingImport = null
                    Toast.makeText(context, "Backup restored", Toast.LENGTH_LONG).show()
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SetCard(
    set: WordSet,
    isCurrent: Boolean,
    lastPlayed: Long?,
    onEdit: () -> Unit,
    onCurrent: () -> Unit,
    onProgress: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(set.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                if (isCurrent) Text("  • practising now", color = RightGreen, fontSize = 16.sp)
                if (set.archived) Text("  • archived", color = Color.Gray, fontSize = 16.sp)
                Spacer(Modifier.weight(1f))
                Text(formatDate(set.createdAt), fontSize = 14.sp, color = Color.Gray)
            }
            Text(
                set.words.joinToString("  ") { it.text } + "   (${set.words.size} words" +
                    (lastPlayed?.let { ", last played ${formatDate(it)}" } ?: "") + ")",
                fontSize = 15.sp,
                maxLines = 2,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onEdit) { Text("Edit") }
                if (!isCurrent && !set.archived) TextButton(onClick = onCurrent) { Text("Practise this one") }
                TextButton(onClick = onProgress) { Text("Progress") }
                TextButton(onClick = onArchive) { Text(if (set.archived) "Unarchive" else "Archive") }
                TextButton(onClick = onDelete) { Text("Delete", color = WrongRed) }
            }
        }
    }
}

@Composable
private fun KidEditorDialog(kid: Kid, isNew: Boolean, onSave: (Kid) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(kid.name) }
    var color by remember { mutableStateOf(kid.colorIndex) }
    var icon by remember { mutableStateOf(kid.icon) }
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Add a kid" else "Edit ${kid.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                Text("Colour")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    KidColors.forEachIndexed { i, c ->
                        Box(
                            Modifier.size(if (i == color) 40.dp else 32.dp).background(c, CircleShape).clickable { color = i }
                        )
                    }
                }
                Text("Picture")
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (e in KidIcons) {
                        Text(
                            e, fontSize = if (e == icon) 34.sp else 26.sp,
                            modifier = Modifier.clickable { icon = e },
                        )
                    }
                }
                if (!isNew) {
                    if (confirmDelete) {
                        Text("This removes ${kid.name}'s word sets, recordings, progress and stickers.", color = WrongRed)
                        Button(onClick = onDelete) { Text("Yes, remove ${kid.name}") }
                    } else {
                        TextButton(onClick = { confirmDelete = true }) { Text("Remove this kid", color = WrongRed) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onSave(kid.copy(name = name.trim(), colorIndex = color, icon = icon)) }) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun ProgressScreen(data: AppData, screen: Screen.Progress, go: (Screen) -> Unit) {
    val progress = data.progress(screen.setId)
    if (progress == null) {
        LaunchedEffect(Unit) { go(Screen.Parent(screen.kidId)) }
        return
    }
    Column(Modifier.fillMaxSize()) {
        Header("Progress: ${progress.set.name}", onBack = { go(Screen.Parent(screen.kidId)) })
        Column(Modifier.padding(16.dp)) {
            Text(
                progress.lastPlayed?.let { "Last played ${formatDate(it)}." } ?: "Not played yet.",
                fontSize = 18.sp,
            )
            if (progress.tricky.isNotEmpty()) {
                Text("Tricky words: " + progress.tricky.joinToString(", ") { it.word.text }, fontSize = 18.sp, color = WrongRed)
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                for (h in listOf("Word", "Played", "Right first time", "Needed a hint", "Not finished")) {
                    Text(h, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                }
            }
            HorizontalDivider()
            LazyColumn {
                items(progress.words, key = { it.word.id }) { w ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text(w.word.text + if (w.tricky) " ⚠" else "", modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        Text("${w.played}", modifier = Modifier.weight(1f))
                        Text("${w.firstTryRight}", modifier = Modifier.weight(1f))
                        Text("${w.neededHints}", modifier = Modifier.weight(1f))
                        Text("${w.notSolved}", modifier = Modifier.weight(1f))
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
fun TileKitScreen(store: AppStore, data: AppData, go: (Screen) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Header("Tile kit", onBack = { go(Screen.Parent()) }) {
            TextButton(onClick = { store.update { it.copy(tileKit = emptyMap()) } }) { Text("Clear", color = Color.White) }
        }
        Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
            Text(
                "Optional: how many tiles of each letter you have. The word set editor warns when a word needs more. " +
                    "Letters left at – aren't checked.",
                fontSize = 16.sp,
            )
            Spacer(Modifier.height(12.dp))
            for (row in ('A'..'Z').toList().chunked(7)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    for (c in row) {
                        val n = data.tileKit[c]
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            LetterTile(c, size = 44.dp)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = {
                                    store.update { d ->
                                        val next = (n ?: 0) - 1
                                        d.copy(tileKit = if (next < 0) d.tileKit - c else d.tileKit + (c to next))
                                    }
                                }) { Text("−", fontSize = 20.sp) }
                                Text(n?.toString() ?: "–", fontSize = 20.sp)
                                TextButton(onClick = { store.update { d -> d.copy(tileKit = d.tileKit + (c to (n ?: 0) + 1)) } }) {
                                    Text("+", fontSize = 20.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(store: AppStore, data: AppData, go: (Screen) -> Unit) {
    val s = data.settings
    fun change(f: (com.barksandbytes.spelling.core.Settings) -> com.barksandbytes.spelling.core.Settings) =
        store.update { it.copy(settings = f(it.settings)) }
    Column(Modifier.fillMaxSize()) {
        Header("Settings", onBack = { go(Screen.Parent()) })
        Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Flash and spell shows the word for", fontSize = 18.sp, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { change { it.copy(flashSeconds = (it.flashSeconds - 1).coerceAtLeast(1)) } }) { Text("−") }
                Text("  ${s.flashSeconds} s  ", fontSize = 20.sp)
                OutlinedButton(onClick = { change { it.copy(flashSeconds = (it.flashSeconds + 1).coerceAtMost(10)) } }) { Text("+") }
            }
            SettingSwitch("Check the rack by itself when it's held still", s.autoCheck) { v -> change { it.copy(autoCheck = v) } }
            SettingSwitch("Use the front camera (screen faces the kid)", s.frontCamera) { v -> change { it.copy(frontCamera = v) } }
            SettingSwitch("Read tiles right to left (if words come out backwards)", s.readRightToLeft) { v -> change { it.copy(readRightToLeft = v) } }
            Button(onClick = { go(Screen.CameraTest) }) { Text("Test the camera and tiles") }
        }
    }
}

@Composable
private fun SettingSwitch(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 18.sp, modifier = Modifier.weight(1f))
        Switch(checked = value, onCheckedChange = onChange)
    }
}

/** Shows exactly what the tile reader sees, with a score per tile, for setting up the stand. */
@Composable
fun CameraTestScreen(data: AppData, go: (Screen) -> Unit) {
    val camera = rememberPermission(CAMERA)
    LaunchedEffect(Unit) { if (!camera.granted) camera.ask {} }
    var reading by remember { mutableStateOf<RackReading?>(null) }
    Column(Modifier.fillMaxSize()) {
        Header("Camera test", onBack = { go(Screen.Settings) })
        Row(Modifier.fillMaxSize().padding(12.dp)) {
            Box(Modifier.weight(1f).fillMaxHeight().background(Color.Black)) {
                if (camera.granted) {
                    RackCamera(data.settings.frontCamera, data.settings.readRightToLeft, Modifier.fillMaxSize()) { reading = it }
                }
            }
            Column(Modifier.weight(1f).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val r = reading
                Text(if (r == null || r.word.isEmpty()) "No tiles found" else r.word, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                if (r != null) {
                    Text("Mirrored letters: ${if (r.mirrored) "yes" else "no"}", fontSize = 16.sp)
                    for (t in r.tiles) {
                        val sure = t.score >= data.settings.minTileScore
                        Text(
                            "%c   score %.2f   next best %c%s".format(t.letter, t.score, t.runnerUp, if (sure) "" else "   (unsure)"),
                            fontSize = 16.sp,
                            color = if (sure) Color.Unspecified else WrongRed,
                        )
                    }
                }
            }
        }
    }
}
