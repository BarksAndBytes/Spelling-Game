package com.barksandbytes.spelling

import android.app.Application
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barksandbytes.spelling.core.GameMode
import com.barksandbytes.spelling.ui.CameraTestScreen
import com.barksandbytes.spelling.ui.GameScreen
import com.barksandbytes.spelling.ui.KidHomeScreen
import com.barksandbytes.spelling.ui.KidPickerScreen
import com.barksandbytes.spelling.ui.ParentGateScreen
import com.barksandbytes.spelling.ui.ParentHomeScreen
import com.barksandbytes.spelling.ui.ProgressScreen
import com.barksandbytes.spelling.ui.SetEditorScreen
import com.barksandbytes.spelling.ui.SettingsScreen
import com.barksandbytes.spelling.ui.SpellingTheme
import com.barksandbytes.spelling.ui.TileKitScreen

/** Where the app is. Kid screens first, then the parent area behind the lock. */
sealed interface Screen {
    data object Kids : Screen
    data class KidHome(val kidId: String) : Screen
    data class Game(val kidId: String, val setId: String, val mode: GameMode) : Screen
    data object Gate : Screen
    data class Parent(val kidId: String? = null) : Screen
    data class SetEditor(val kidId: String, val setId: String?) : Screen
    data class Progress(val kidId: String, val setId: String) : Screen
    data object TileKit : Screen
    data object Settings : Screen
    data object CameraTest : Screen
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val store = AppStore(app)
    var screen: Screen by mutableStateOf(Screen.Kids)
        private set

    fun go(to: Screen) {
        screen = to
    }

    /** The system back gesture: one step up towards the kid picker. */
    fun back(): Boolean {
        val up = when (val s = screen) {
            Screen.Kids -> return false
            is Screen.KidHome, Screen.Gate -> Screen.Kids
            is Screen.Game -> Screen.KidHome(s.kidId)
            is Screen.Parent -> Screen.Kids
            is Screen.SetEditor -> Screen.Parent(s.kidId)
            is Screen.Progress -> Screen.Parent(s.kidId)
            Screen.TileKit, Screen.Settings, Screen.CameraTest -> Screen.Parent()
        }
        screen = up
        return true
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The device sits in a stand while kids play: keep the screen on.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()
        setContent {
            SpellingTheme {
                App()
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Dialogs, the keyboard and swipes can bring the bars back; hide them again.
        if (hasFocus) hideSystemBars()
    }

    /** Full screen: navigation and status bars hidden. A swipe from the edge shows them briefly. */
    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@Composable
private fun App(vm: AppViewModel = viewModel()) {
    val data by vm.store.data.collectAsStateWithLifecycle()
    BackHandler(enabled = vm.screen != Screen.Kids) { vm.back() }
    when (val s = vm.screen) {
        Screen.Kids -> KidPickerScreen(data, vm::go)
        is Screen.KidHome -> KidHomeScreen(data, s.kidId, vm::go)
        is Screen.Game -> GameScreen(vm.store, data, s, vm::go)
        Screen.Gate -> ParentGateScreen(vm::go)
        is Screen.Parent -> ParentHomeScreen(vm.store, data, s.kidId, vm::go)
        is Screen.SetEditor -> SetEditorScreen(vm.store, data, s, vm::go)
        is Screen.Progress -> ProgressScreen(data, s, vm::go)
        Screen.TileKit -> TileKitScreen(vm.store, data, vm::go)
        Screen.Settings -> SettingsScreen(vm.store, data, vm::go)
        Screen.CameraTest -> CameraTestScreen(data, vm::go)
    }
}
