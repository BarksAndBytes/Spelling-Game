package com.barksandbytes.spelling.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.text.DateFormat
import java.util.Date

/** The lime green of the physical tiles. */
val TileGreen = Color(0xFFB5D334)
val RackBlue = Color(0xFF2F6FD6)
val BearYellow = Color(0xFFFFD54A)
val RightGreen = Color(0xFF2E9E4F)
val WrongRed = Color(0xFFD9483B)

/** Colours a kid can pick for their button. */
val KidColors = listOf(
    Color(0xFF2F6FD6), Color(0xFFE5544B), Color(0xFF8E5BD8), Color(0xFFF08A24),
    Color(0xFF1FA59A), Color(0xFFE0569B), Color(0xFF5D8F2F), Color(0xFF6D6D6D),
)
fun kidColor(index: Int): Color = KidColors[Math.floorMod(index, KidColors.size)]

/** Pictures a kid can pick, so they can find their own button without reading. */
val KidIcons = listOf("🐻", "🦊", "🐼", "🐯", "🦁", "🐸", "🐵", "🐰", "🦄", "🐶", "🐱", "🐨")
val StickerEmoji = listOf("⭐", "🏆", "🌈", "🚀", "🎉", "🦖", "🍦", "🌟", "🎈", "🐝")

@Composable
fun SpellingTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = RackBlue,
            secondary = TileGreen,
            tertiary = BearYellow,
            background = Color(0xFFFFFBEF),
            surface = Color(0xFFFFFBEF),
        ),
        content = content,
    )
}

/** One letter drawn like a physical tile: lime green, rounded, black capital. */
@Composable
fun LetterTile(letter: Char?, size: Dp = 64.dp, border: Color? = null, fill: Color = TileGreen) {
    Box(
        Modifier
            .size(size)
            .background(if (letter == null) Color(0x22000000) else fill, RoundedCornerShape(size / 6))
            .then(if (border != null) Modifier.border(4.dp, border, RoundedCornerShape(size / 6)) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (letter != null && letter != '_') {
            Text(letter.toString(), fontSize = (size.value * 0.55f).sp, fontWeight = FontWeight.Bold, color = Color.Black)
        }
    }
}

/** A row of letter tiles; '_' draws an empty slot. */
@Composable
fun TileRow(letters: String, size: Dp = 64.dp, borders: List<Color?> = emptyList()) {
    Row(horizontalArrangement = Arrangement.spacedBy(size / 8)) {
        letters.forEachIndexed { i, c -> LetterTile(if (c == '_') null else c, size, borders.getOrNull(i)) }
    }
}

/** A simple header row with a back button, used across the parent screens. */
@Composable
fun Header(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            TextButton(onClick = onBack) { Text("← Back", color = Color.White, fontSize = 18.sp) }
        }
        Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(8.dp))
        actions()
    }
}

fun formatDate(millis: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))

fun hasPermission(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

/**
 * Remembers whether [permission] is granted and gives a function that asks for it,
 * then runs the callback with the answer.
 */
class PermissionAsker(val granted: Boolean, val ask: (onResult: (Boolean) -> Unit) -> Unit)

@Composable
fun rememberPermission(permission: String): PermissionAsker {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasPermission(context, permission)) }
    var pending by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        pending?.invoke(ok)
        pending = null
    }
    return PermissionAsker(granted) { onResult ->
        if (hasPermission(context, permission)) {
            granted = true
            onResult(true)
        } else {
            pending = onResult
            launcher.launch(permission)
        }
    }
}

const val CAMERA = Manifest.permission.CAMERA
const val MICROPHONE = Manifest.permission.RECORD_AUDIO
