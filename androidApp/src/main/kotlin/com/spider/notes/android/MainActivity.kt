package com.spider.notes.android

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.spider.notes.App
import com.spider.notes.AppState
import com.spider.notes.NoteRepository
import com.spider.notes.NoteSync
import com.spider.notes.Screen

class MainActivity : ComponentActivity() {
    private val state = AppState()
    private var repository by mutableStateOf<NoteRepository?>(null)
    private var sync by mutableStateOf<NoteSync?>(null)
    private val prefs by lazy { getSharedPreferences("spider", MODE_PRIVATE) }

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            prefs.edit().putString(KEY_FOLDER, uri.toString()).apply()
            state.screen = Screen.List
            openFolder(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        savedFolder()?.let(::openFolder)
        setContent {
            BackHandler(enabled = state.canGoBack) { state.back() }
            App(repository = repository, sync = sync, state = state, onPickFolder = { pickFolder.launch(null) })
        }
    }

    private fun openFolder(uri: Uri) {
        repository = SafNoteRepository(applicationContext, uri)
        sync = GitHubNoteSync(applicationContext, uri)
    }

    private fun savedFolder(): Uri? {
        val saved = prefs.getString(KEY_FOLDER, null) ?: return null
        val uri = Uri.parse(saved)
        val granted = contentResolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
        return uri.takeIf { granted }
    }

    private companion object {
        const val KEY_FOLDER = "notes_folder"
    }
}
