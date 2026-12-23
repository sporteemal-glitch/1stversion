package kr.putt.mvp

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kr.putt.mvp.ui.AnalyzingScreen
import kr.putt.mvp.ui.CameraScreen
import kr.putt.mvp.ui.HistoryScreen
import kr.putt.mvp.ui.HomeScreen
import kr.putt.mvp.ui.PracticeScreen
import kr.putt.mvp.ui.ResultScreen
import kr.putt.mvp.ui.SettingsScreen
import org.opencv.android.OpenCVLoader

sealed interface Screen {
    data object Home : Screen
    data object Camera : Screen
    data object Manual : Screen
    data class Analyzing(val uri: Uri, val label: String) : Screen
    data class Result(val sessionId: String) : Screen
    data object History : Screen
    data object Settings : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        OpenCVLoader.initLocal()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 1)
        }
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF1F7A4D), secondary = Color(0xFFE8590C))) {
                var screen by remember { mutableStateOf<Screen>(Screen.Home) }
                BackHandler(enabled = screen != Screen.Home) { screen = Screen.Home }
                when (val s = screen) {
                    Screen.Home -> HomeScreen(
                        onCamera = { screen = Screen.Camera },
                        onManual = { screen = Screen.Manual },
                        onImport = { uri -> screen = Screen.Analyzing(uri, "불러온 영상") },
                        onHistory = { screen = Screen.History },
                        onSettings = { screen = Screen.Settings },
                    )
                    Screen.Camera -> PracticeScreen(
                        onOpen = { id -> screen = Screen.Result(id) },
                        onBack = { screen = Screen.Home },
                    )
                    Screen.Manual -> CameraScreen(
                        onRecorded = { file -> screen = Screen.Analyzing(Uri.fromFile(file), file.name) },
                        onBack = { screen = Screen.Home },
                    )
                    is Screen.Analyzing -> AnalyzingScreen(
                        uri = s.uri, label = s.label,
                        onDone = { id -> screen = Screen.Result(id) },
                        onBack = { screen = Screen.Home },
                    )
                    is Screen.Result -> ResultScreen(
                        sessionId = s.sessionId,
                        onAgain = { screen = Screen.Camera },
                        onHome = { screen = Screen.Home },
                    )
                    Screen.History -> HistoryScreen(
                        onOpen = { id -> screen = Screen.Result(id) },
                        onBack = { screen = Screen.Home },
                    )
                    Screen.Settings -> SettingsScreen(onBack = { screen = Screen.Home })
                }
            }
        }
    }
}
