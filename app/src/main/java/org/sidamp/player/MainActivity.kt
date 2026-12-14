package org.sidamp.player

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.launch
import org.sidamp.player.media.SidLibraryHub
import org.sidamp.player.media.SidMediaService
import org.sidamp.player.ui.SidAmpApp
import org.sidamp.player.ui.SidAmpTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is always dark: keep the status bar's clock and icons light, even when the phone is in
        // light mode (the default follows the phone and drew black icons on our black screen).
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        val repository = SidLibraryHub.get(this)

        setContent {
            val scope = rememberCoroutineScope()
            var mediaController by remember { mutableStateOf<MediaController?>(null) }

            DisposableEffect(Unit) {
                val sessionToken = SessionToken(
                    this@MainActivity,
                    ComponentName(this@MainActivity, SidMediaService::class.java)
                )
                val controllerFuture = MediaController.Builder(this@MainActivity, sessionToken).buildAsync()
                controllerFuture.addListener(
                    {
                        runCatching {
                            val ctrl = controllerFuture.get()
                            mediaController = ctrl
                            ctrl.prepare()
                            handleIncomingIntent(intent, ctrl)
                        }
                    },
                    MoreExecutors.directExecutor()
                )
                onDispose {
                    MediaController.releaseFuture(controllerFuture)
                }
            }

            val folderLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree()
            ) { treeUri ->
                if (treeUri != null) {
                    scope.launch {
                        val added = repository.scanFolderTree(treeUri, persist = true)
                        // Fill the queue only when nothing is queued yet; never interrupt a song that's playing.
                        if (added > 0 && (mediaController?.mediaItemCount ?: 0) == 0) {
                            val tracks = repository.tracks.value
                            val favs = repository.config.value.favorites
                            mediaController?.setMediaItems(
                                tracks.map { it.toMediaItem(packageName = packageName, isFavorite = it.id in favs) },
                                0,
                                0L
                            )
                        }
                    }
                }
            }

            val fileLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { fileUri ->
                if (fileUri != null) {
                    scope.launch {
                        val imported = repository.importSingleUri(fileUri)
                        if (imported != null) {
                            val tracks = repository.tracks.value
                            val favs = repository.config.value.favorites
                            val idx = tracks.indexOfFirst { it.id == imported.id }.coerceAtLeast(0)
                            mediaController?.let { ctrl ->
                                ctrl.setMediaItems(
                                    tracks.map { it.toMediaItem(packageName = packageName, isFavorite = it.id in favs) },
                                    idx,
                                    0L
                                )
                                ctrl.prepare()
                                ctrl.play()
                            }
                        }
                    }
                }
            }

            SidAmpTheme {
                SidAmpApp(
                    repository = repository,
                    controller = mediaController,
                    onPickFolder = { folderLauncher.launch(null) },
                    onPickFile = { fileLauncher.launch(arrayOf("*/*")) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Songs may have been added or deleted while the app was away: rescan if the last scan is a few minutes old.
        SidLibraryHub.get(this).rescanIfStale()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?, controller: MediaController) {
        val uri = intent?.data ?: return
        if (intent.action == Intent.ACTION_VIEW) {
            val repository = SidLibraryHub.get(this)
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                val track = repository.importSingleUri(uri) ?: return@launch
                val tracks = repository.tracks.value
                val favs = repository.config.value.favorites
                val idx = tracks.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                controller.setMediaItems(
                    tracks.map { it.toMediaItem(packageName = packageName, isFavorite = it.id in favs) },
                    idx,
                    0L
                )
                controller.prepare()
                controller.play()
            }
        }
    }
}
