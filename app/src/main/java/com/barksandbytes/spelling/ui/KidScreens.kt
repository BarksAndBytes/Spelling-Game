package com.barksandbytes.spelling.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barksandbytes.spelling.Screen
import com.barksandbytes.spelling.core.AppData
import com.barksandbytes.spelling.core.GameMode
import com.barksandbytes.spelling.core.currentSet
import com.barksandbytes.spelling.core.kid
import com.barksandbytes.spelling.core.playableWords
import com.barksandbytes.spelling.core.stickersFor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long the grown-up holds the gear before the parent check appears. */
private const val PARENT_HOLD_MILLIS = 3000L

@Composable
fun KidPickerScreen(data: AppData, go: (Screen) -> Unit) {
    Box(Modifier.fillMaxSize().background(BearYellow.copy(alpha = 0.25f))) {
        Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Who's spelling today?", fontSize = 40.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(32.dp))
            if (data.kids.isEmpty()) {
                Text(
                    "Ask a grown-up to hold the ⚙ button for 3 seconds and add you.",
                    fontSize = 24.sp, textAlign = TextAlign.Center,
                )
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(32.dp),
            ) {
                for (kid in data.kids) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable { go(Screen.KidHome(kid.id)) }.padding(8.dp),
                    ) {
                        Box(
                            Modifier.size(150.dp).background(kidColor(kid.colorIndex), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { Text(kid.icon, fontSize = 84.sp) }
                        Spacer(Modifier.height(8.dp))
                        Text(kid.name, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        HoldToOpenGear(Modifier.align(Alignment.TopEnd).padding(12.dp)) { go(Screen.Gate) }
    }
}

/** A gear that opens the parent area only after a 3-second hold, filling up as it is held. */
@Composable
private fun HoldToOpenGear(modifier: Modifier, onOpen: () -> Unit) {
    var progress by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    Box(
        modifier
            .size(64.dp)
            .background(Color.White.copy(alpha = 0.6f + 0.4f * progress), CircleShape)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val started = System.currentTimeMillis()
                    val ticker = scope.launch {
                        while (true) {
                            progress = ((System.currentTimeMillis() - started) / PARENT_HOLD_MILLIS.toFloat()).coerceIn(0f, 1f)
                            if (progress >= 1f) {
                                onOpen()
                                break
                            }
                            delay(50)
                        }
                    }
                    tryAwaitRelease()
                    ticker.cancel()
                    progress = 0f
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Text("⚙", fontSize = 36.sp, modifier = Modifier.alpha(0.5f + 0.5f * progress))
    }
}

private fun gameIcon(mode: GameMode) = when (mode) {
    GameMode.LISTEN -> "👂"
    GameMode.FLASH -> "⚡"
    GameMode.UNSCRAMBLE -> "🔀"
    GameMode.HANGMAN -> "🎈"
    GameMode.FILL_BLANK -> "✏️"
}

@Composable
fun KidHomeScreen(data: AppData, kidId: String, go: (Screen) -> Unit) {
    val kid = data.kid(kidId)
    if (kid == null) {
        LaunchedEffect(Unit) { go(Screen.Kids) }
        return
    }
    val set = data.currentSet(kidId)
    Column(Modifier.fillMaxSize().background(kidColor(kid.colorIndex).copy(alpha = 0.15f))) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { go(Screen.Kids) }) { Text("←", fontSize = 28.sp) }
            Spacer(Modifier.width(16.dp))
            Text("${kid.icon} ${kid.name}", fontSize = 36.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            if (set != null) Text(set.name, fontSize = 22.sp)
        }
        if (set == null || set.words.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Ask a grown-up to add your spelling words.", fontSize = 28.sp)
            }
            return@Column
        }
        Row(
            Modifier.fillMaxWidth().weight(1f).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (mode in GameMode.entries) {
                val enabled = playableWords(set, mode).isNotEmpty()
                Button(
                    onClick = { go(Screen.Game(kidId, set.id, mode)) },
                    enabled = enabled,
                    modifier = Modifier.weight(1f).height(200.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = kidColor(kid.colorIndex)),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(gameIcon(mode), fontSize = 60.sp)
                        Text(mode.title, fontSize = 18.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
                        if (!enabled) Text("Needs recordings", fontSize = 13.sp, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        val stickers = data.stickersFor(kidId)
        Row(
            Modifier.fillMaxWidth().padding(16.dp).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (stickers.isEmpty()) "Finish a game to win a sticker!" else "Stickers: ", fontSize = 22.sp)
            for (s in stickers) Text(s.emoji, fontSize = 36.sp, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
}
