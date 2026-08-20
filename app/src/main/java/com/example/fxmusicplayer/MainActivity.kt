package com.example.fxmusicplayer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.fxmusicplayer.playback.PlaybackConnection
import com.example.fxmusicplayer.ui.player.MusicPlayerApp
import com.example.fxmusicplayer.ui.player.MusicViewModel
import com.example.fxmusicplayer.ui.theme.FXMusicPlayerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var searchRequestToken by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch(Dispatchers.IO) {
            AppShortcutManager.refreshPinnedShortcut(this@MainActivity)
        }
        if (intent?.action == AppShortcutManager.ACTION_OPEN_SEARCH) searchRequestToken++
        enableEdgeToEdge()
        setContent {
            FXMusicPlayerTheme {
                PlayerPermissionGate(
                    activity = this@MainActivity,
                    searchRequestToken = searchRequestToken,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == AppShortcutManager.ACTION_OPEN_SEARCH) searchRequestToken++
    }
}

@Composable
private fun PlayerPermissionGate(
    activity: MainActivity,
    searchRequestToken: Int,
    viewModel: MusicViewModel = viewModel(),
) {
    val context = LocalContext.current
    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasAudioPermission = granted
        if (!granted) viewModel.clearLibraryForMissingPermission()
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    var hasSpectrumPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val spectrumPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> hasSpectrumPermission = granted }
    var shortcutPinned by remember { mutableStateOf(false) }
    var shortcutPinningSupported by remember { mutableStateOf(false) }
    var shortcutRequestPending by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                activity.lifecycleScope.launch {
                    shortcutPinned = withContext(Dispatchers.IO) {
                        AppShortcutManager.isPinned(activity)
                    }
                    if (!shortcutPinned) shortcutRequestPending = false
                }
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        shortcutPinningSupported = withContext(Dispatchers.IO) {
            AppShortcutManager.isPinningSupported(activity)
        }
        if (!hasAudioPermission) audioPermissionLauncher.launch(audioPermission)
    }
    LaunchedEffect(hasAudioPermission) {
        if (
            hasAudioPermission &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    if (hasAudioPermission) {
        val playbackConnection = remember(context) { PlaybackConnection(context) }
        DisposableEffect(playbackConnection) {
            onDispose(playbackConnection::release)
        }
        MusicPlayerApp(
            viewModel = viewModel,
            playbackConnection = playbackConnection,
            searchRequestToken = searchRequestToken,
            shortcutPinningSupported = shortcutPinningSupported,
            shortcutPinned = shortcutPinned,
            shortcutRequestPending = shortcutRequestPending,
            spectrumPermissionGranted = hasSpectrumPermission,
            onRequestSpectrumPermission = {
                spectrumPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            onPinShortcut = {
                shortcutRequestPending = AppShortcutManager.requestPinnedShortcut(activity)
            },
        )
    } else {
        PermissionScreen(onRequestPermission = { audioPermissionLauncher.launch(audioPermission) })
    }
}

@Composable
private fun PermissionScreen(onRequestPermission: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                Icons.Rounded.LibraryMusic,
                contentDescription = null,
                modifier = Modifier.height(84.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(24.dp))
            Text(
                "Acesse sua biblioteca",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "O FX Música precisa ler apenas os arquivos de áudio do aparelho. " +
                    "A reprodução é local e funciona sem internet.",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = onRequestPermission) {
                Text("Permitir acesso às músicas")
            }
        }
    }
}
