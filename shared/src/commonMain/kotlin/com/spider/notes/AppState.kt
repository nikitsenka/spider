package com.spider.notes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

sealed interface Screen {
    data object List : Screen
    data class Read(val note: NoteInfo) : Screen
    data class Edit(val note: NoteInfo, val isNew: Boolean = false) : Screen
    data object GitHub : Screen
}

enum class ListMode { Recent, Folders }

class AppState {
    var screen by mutableStateOf<Screen>(Screen.List)
    var syncing by mutableStateOf(false)
    var notice by mutableStateOf<String?>(null)
    var listVersion by mutableIntStateOf(0)
    var listMode by mutableStateOf(ListMode.Recent)
    var currentFolder by mutableStateOf("")
    var backOverride: (() -> Unit)? = null

    val canGoBack: Boolean
        get() = screen != Screen.List || (listMode == ListMode.Folders && currentFolder.isNotEmpty())

    fun back() {
        backOverride?.let {
            it()
            return
        }
        when (val current = screen) {
            is Screen.Edit -> screen = Screen.Read(current.note)
            Screen.List -> currentFolder = currentFolder.substringBeforeLast('/', "")
            else -> screen = Screen.List
        }
    }
}
