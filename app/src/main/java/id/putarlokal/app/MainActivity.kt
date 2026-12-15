package id.putarlokal.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val Accent = Color(0xFF2DD4BF)

class MainActivity : ComponentActivity() {
    private val state: AppState by viewModels()

    private val permissions: Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private var granted by mutableStateOf(false)

    private fun allowed() =
        permissions.any { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Color(0xFF101214), surface = Color(0xFF101214))) {
                Surface(Modifier.fillMaxSize()) {
                    val ask = rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestMultiplePermissions()
                    ) {
                        granted = allowed()
                        if (granted) state.refresh()
                    }
                    LaunchedEffect(Unit) { if (!allowed()) ask.launch(permissions) }
                    if (granted) App(state) else Column(
                        Modifier.fillMaxSize().padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Izinkan akses video agar aplikasi bisa membaca file di HP.")
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = { ask.launch(permissions) }) { Text("Izinkan") }
                        Text("Jika tombol tidak merespons, aktifkan izin lewat Pengaturan HP.")
                    }
                }
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (state.current != null && state.player.isPlaying) runCatching {
            enterPictureInPictureMode(
                android.app.PictureInPictureParams.Builder()
                    .setAspectRatio(android.util.Rational(16, 9)).build()
            )
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        state.inPip = isInPictureInPictureMode
    }

    override fun onStart() {
        super.onStart()
        state.foreground = true
        granted = allowed()
        if (granted) state.refresh()
    }

    override fun onStop() {
        super.onStop()
        state.foreground = false
        state.player.pause()
    }
}
