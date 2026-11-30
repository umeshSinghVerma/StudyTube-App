package com.example

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.NoteBookApp
import com.example.ui.extractYoutubeVideoId
import com.example.ui.extractYoutubePlaylistId
import com.example.ui.viewmodel.VideoViewModel
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: VideoViewModel by lazy {
        ViewModelProvider(this, VideoViewModel.Factory(applicationContext))[VideoViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Proactively ensure WebView cache directories exist to prevent opendir/chromium crashes in some environments
        ensureWebViewCacheDirs(applicationContext)
        
        enableEdgeToEdge()

        // Handle incoming share intent on fresh launch
        handleIncomingShareIntent(intent)

        setContent {
            MyApplicationTheme {
                NoteBookApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Handle incoming share intent when app is already running/resumed
        handleIncomingShareIntent(intent)
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (sharedText != null) {
                val playlistId = extractYoutubePlaylistId(sharedText)
                if (playlistId != null) {
                    viewModel.loadPlaylist(playlistId, sharedText)
                } else {
                    val videoId = extractYoutubeVideoId(sharedText)
                    if (videoId != null) {
                        viewModel.setActiveVideo(videoId, sharedText, "Shared Lecture: $videoId")
                    }
                }
            }
        }
    }

    private fun ensureWebViewCacheDirs(context: Context) {
        try {
            val cacheDir = context.cacheDir
            val wasmDir = File(cacheDir, "WebView/Default/HTTP Cache/Code Cache/wasm")
            val jsDir = File(cacheDir, "WebView/Default/HTTP Cache/Code Cache/js")
            if (!wasmDir.exists()) {
                wasmDir.mkdirs()
            }
            if (!jsDir.exists()) {
                jsDir.mkdirs()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
