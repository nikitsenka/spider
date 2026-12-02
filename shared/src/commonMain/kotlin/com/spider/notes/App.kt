package com.spider.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun App(repository: NoteRepository?, sync: NoteSync?, state: AppState, onPickFolder: () -> Unit) {
    ObsidianTheme {
        val appScope = rememberCoroutineScope()
        var syncSettings by remember(sync) { mutableStateOf(sync?.settings()) }
        val runSync: () -> Unit = {
            when {
                sync == null || state.syncing -> Unit
                syncSettings == null -> state.screen = Screen.GitHub
                else -> {
                    state.syncing = true
                    state.notice = null
                    appScope.launch {
                        try {
                            state.notice = sync.sync().summary()
                        } catch (e: SyncException) {
                            state.notice = e.message
                        } catch (e: Exception) {
                            state.notice = "Sync failed: ${e.message ?: e::class.simpleName}"
                        } finally {
                            state.syncing = false
                            syncSettings = sync.settings()
                            state.listVersion++
                        }
                    }
                }
            }
        }
        val createNote: () -> Unit = {
            if (repository != null) {
                val folder = if (state.listMode == ListMode.Folders) state.currentFolder else ""
                appScope.launch {
                    runCatching { repository.create(folder) }
                        .onSuccess { state.screen = Screen.Edit(it, isNew = true) }
                        .onFailure { state.notice = "Couldn't create a note here." }
                }
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .background(Obsidian.Background)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            if (repository == null) {
                PickFolderScreen(onPickFolder)
            } else {
                key(repository) {
                    when (val screen = state.screen) {
                        Screen.List -> NotesListScreen(
                            repository = repository,
                            state = state,
                            syncSettings = syncSettings,
                            onOpen = { state.screen = Screen.Read(it) },
                            onPickFolder = onPickFolder,
                            onSync = runSync,
                            onOpenGitHub = { state.screen = Screen.GitHub },
                            onNewNote = createNote,
                        )
                        is Screen.Read -> NoteReadScreen(
                            repository = repository,
                            note = screen.note,
                            state = state,
                            appScope = appScope,
                            onBack = { state.screen = Screen.List },
                            onEdit = { state.screen = Screen.Edit(screen.note) },
                        )
                        is Screen.Edit -> NoteEditScreen(
                            repository = repository,
                            note = screen.note,
                            isNew = screen.isNew,
                            state = state,
                            appScope = appScope,
                        )
                        Screen.GitHub -> if (sync != null) {
                            GitHubScreen(
                                sync = sync,
                                settings = syncSettings,
                                onBack = { state.screen = Screen.List },
                                onChanged = {
                                    syncSettings = sync.settings()
                                    state.notice = null
                                    state.screen = Screen.List
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickFolderScreen(onPickFolder: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Spider", fontSize = 36.sp, fontWeight = FontWeight.Bold, color = Obsidian.TextBright)
        Spacer(Modifier.height(12.dp))
        Text(
            "Choose the folder that holds your Markdown notes. Spider lists the .md files in it and lets you read and edit them.",
            fontSize = 16.sp,
            lineHeight = 24.sp,
            color = Obsidian.TextMuted,
        )
        Spacer(Modifier.height(28.dp))
        PillButton("Choose folder", NoteIcons.Folder, onPickFolder)
    }
}

@Composable
private fun NotesListScreen(
    repository: NoteRepository,
    state: AppState,
    syncSettings: SyncSettings?,
    onOpen: (NoteInfo) -> Unit,
    onPickFolder: () -> Unit,
    onSync: () -> Unit,
    onOpenGitHub: () -> Unit,
    onNewNote: () -> Unit,
) {
    var listing by remember { mutableStateOf(repository.cachedListing()) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(repository, state.listVersion) {
        runCatching { repository.list() }
            .onSuccess {
                listing = it
                error = null
            }
            .onFailure { if (listing == null) error = "Couldn't read the folder. Choose it again with the folder button." }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    repository.folderName,
                    modifier = Modifier.weight(1f),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Obsidian.TextBright,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state.syncing) {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = Obsidian.AccentText, strokeWidth = 2.dp)
                    }
                } else {
                    IconButton(onClick = onSync) {
                        Icon(NoteIcons.Sync, contentDescription = "Sync with GitHub", tint = Obsidian.TextMuted)
                    }
                }
                IconButton(onClick = onPickFolder) {
                    Icon(NoteIcons.Folder, contentDescription = "Change notes folder", tint = Obsidian.TextMuted)
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ModeTab("Recent", state.listMode == ListMode.Recent) { state.listMode = ListMode.Recent }
                ModeTab("Folders", state.listMode == ListMode.Folders) { state.listMode = ListMode.Folders }
                Spacer(Modifier.weight(1f))
                Text(
                    when {
                        syncSettings == null -> "Connect GitHub"
                        else -> syncSettings.lastSynced
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onOpenGitHub)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    fontSize = 12.sp,
                    color = if (syncSettings == null) Obsidian.AccentText else Obsidian.TextDim,
                    maxLines = 1,
                )
            }
            state.notice?.let {
                Text(
                    it,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = Obsidian.TextMuted,
                )
            }
            HorizontalDivider(color = Obsidian.Border)

            val loaded = listing
            when {
                error != null -> Message(error!!)
                loaded == null -> Loading()
                state.listMode == ListMode.Recent -> RecentList(repository, loaded, onOpen)
                else -> FolderList(repository, loaded, state, onOpen)
            }
        }

        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Obsidian.Accent)
                .clickable(role = Role.Button, onClick = onNewNote)
                .semantics { contentDescription = "New note" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(NoteIcons.Plus, contentDescription = null, tint = Obsidian.TextBright, modifier = Modifier.size(26.dp))
        }
    }
}

private val listPadding = PaddingValues(bottom = 96.dp)

@Composable
private fun RecentList(repository: NoteRepository, listing: NoteListing, onOpen: (NoteInfo) -> Unit) {
    if (listing.notes.isEmpty()) {
        Message("No Markdown notes in this folder yet. Tap + to create one.")
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding) {
        items(listing.notes, key = { it.id }) { note ->
            NoteRow(repository, note, showFolder = true) { onOpen(note) }
        }
    }
}

@Composable
private fun FolderList(repository: NoteRepository, listing: NoteListing, state: AppState, onOpen: (NoteInfo) -> Unit) {
    val current = state.currentFolder
    val subfolders = remember(listing, current) {
        listing.folders.filter { it.substringBeforeLast('/', "") == current && it != current }
    }
    val notes = remember(listing, current) {
        listing.notes.filter { it.folder == current }.sortedBy { it.title.lowercase() }
    }
    val counts = remember(listing) {
        listing.folders.associateWith { folder -> listing.notes.count { it.folder == folder || it.folder.startsWith("$folder/") } }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding) {
        if (current.isNotEmpty()) {
            item(key = "up") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { state.currentFolder = current.substringBeforeLast('/', "") }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(NoteIcons.Back, contentDescription = null, tint = Obsidian.TextMuted, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        current.replace("/", " / "),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Obsidian.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                HorizontalDivider(color = Obsidian.Border)
            }
        }
        items(subfolders, key = { "dir:$it" }) { folder ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { state.currentFolder = folder }
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(NoteIcons.Folder, contentDescription = null, tint = Obsidian.TextMuted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text(
                    folder.substringAfterLast('/'),
                    modifier = Modifier.weight(1f),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Obsidian.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text("${counts[folder] ?: 0}", fontSize = 12.sp, color = Obsidian.TextDim)
                Spacer(Modifier.width(6.dp))
                Icon(NoteIcons.Chevron, contentDescription = null, tint = Obsidian.TextFaint, modifier = Modifier.size(16.dp))
            }
            HorizontalDivider(color = Obsidian.Border)
        }
        items(notes, key = { it.id }) { note ->
            NoteRow(repository, note, showFolder = false) { onOpen(note) }
        }
        if (subfolders.isEmpty() && notes.isEmpty()) {
            item(key = "empty") { Message("This folder is empty. Tap + to create a note here.") }
        }
    }
}

@Composable
private fun ModeTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Obsidian.BackgroundSecondary else Obsidian.Background)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        fontSize = 14.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        color = if (selected) Obsidian.TextBright else Obsidian.TextMuted,
    )
}

@Composable
private fun NoteRow(repository: NoteRepository, note: NoteInfo, showFolder: Boolean, onClick: () -> Unit) {
    val preview by produceState(repository.cachedPreview(note).orEmpty(), note.id, note.modified) {
        value = runCatching { repository.preview(note) }.getOrDefault(value)
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                note.title,
                modifier = Modifier.weight(1f),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = Obsidian.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(12.dp))
            Text(note.modifiedLabel, fontSize = 12.sp, color = Obsidian.TextDim, maxLines = 1)
        }
        val secondLine = listOf(if (showFolder) note.folder else "", preview).filter { it.isNotBlank() }.joinToString(" · ")
        if (secondLine.isNotEmpty()) {
            Spacer(Modifier.height(2.dp))
            Text(
                secondLine,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = Obsidian.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    HorizontalDivider(color = Obsidian.Border)
}

@Composable
private fun NoteReadScreen(
    repository: NoteRepository,
    note: NoteInfo,
    state: AppState,
    appScope: CoroutineScope,
    onBack: () -> Unit,
    onEdit: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(note.id) {
        runCatching { repository.read(note.id) }
            .onSuccess { text = it }
            .onFailure { error = "Couldn't open this note." }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(NoteIcons.Back, contentDescription = "Back to notes", tint = Obsidian.Text)
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { confirmDelete = true }) {
                Icon(NoteIcons.Trash, contentDescription = "Delete note", tint = Obsidian.TextMuted)
            }
            Spacer(Modifier.width(4.dp))
            PillButton("Edit", NoteIcons.Pencil, onEdit)
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 32.dp),
        ) {
            Text(
                note.title,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.Bold,
                color = Obsidian.TextBright,
            )
            if (note.folder.isNotEmpty()) {
                Text(note.folder, fontSize = 12.sp, color = Obsidian.TextDim)
            }
            Spacer(Modifier.height(16.dp))
            val current = text
            when {
                error != null -> Text(error!!, fontSize = 15.sp, color = Obsidian.TextMuted)
                current == null -> CircularProgressIndicator(Modifier.size(24.dp), color = Obsidian.Accent, strokeWidth = 2.dp)
                current.isBlank() -> Text("This note is empty. Tap Edit to start writing.", fontSize = 15.sp, color = Obsidian.TextMuted)
                else -> MarkdownView(
                    source = current,
                    onToggleTask = { line ->
                        val updated = toggleTask(current, line)
                        text = updated
                        scope.launch { runCatching { repository.write(note.id, updated) } }
                    },
                )
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Obsidian.BackgroundSecondary,
            title = { Text("Delete “${note.title}”?", color = Obsidian.TextBright) },
            text = {
                Text(
                    "The file is removed from this folder. If the folder syncs with GitHub, the next sync deletes it there too.",
                    color = Obsidian.TextMuted,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    appScope.launch {
                        runCatching { repository.delete(note) }
                            .onSuccess {
                                state.notice = "Deleted “${note.title}”."
                                state.listVersion++
                                state.screen = Screen.List
                            }
                            .onFailure { state.notice = "Couldn't delete “${note.title}”." }
                    }
                }) { Text("Delete", color = Obsidian.AccentText, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = Obsidian.TextMuted) }
            },
        )
    }
}

private enum class SaveStatus(val label: String) { Saved("Saved"), Saving("Saving…"), Failed("Couldn't save") }

@Composable
private fun NoteEditScreen(
    repository: NoteRepository,
    note: NoteInfo,
    isNew: Boolean,
    state: AppState,
    appScope: CoroutineScope,
) {
    var value by remember { mutableStateOf<TextFieldValue?>(null) }
    var savedText by remember { mutableStateOf<String?>(null) }
    var title by remember {
        mutableStateOf(TextFieldValue(note.title, if (isNew) TextRange(0, note.title.length) else TextRange(note.title.length)))
    }
    var status by remember { mutableStateOf(SaveStatus.Saved) }
    var error by remember { mutableStateOf<String?>(null) }
    var leaving by remember { mutableStateOf(false) }
    val titleFocus = remember { FocusRequester() }
    val bodyFocus = remember { FocusRequester() }

    LaunchedEffect(note.id) {
        runCatching { repository.read(note.id) }
            .onSuccess {
                savedText = it
                value = TextFieldValue(it)
            }
            .onFailure { error = "Couldn't open this note." }
    }

    val currentText = value?.text
    LaunchedEffect(currentText) {
        if (currentText == null || currentText == savedText) return@LaunchedEffect
        status = SaveStatus.Saving
        delay(600)
        if (leaving) return@LaunchedEffect
        runCatching { repository.write(note.id, currentText) }
            .onSuccess {
                savedText = currentText
                status = SaveStatus.Saved
            }
            .onFailure { status = SaveStatus.Failed }
    }

    fun leave(target: (NoteInfo) -> Screen) {
        if (leaving) return
        leaving = true
        val text = value?.text
        val pendingSave = text != null && text != savedText
        savedText = text
        val newTitle = title.text
        appScope.launch {
            if (pendingSave) {
                runCatching { repository.write(note.id, text!!) }
                    .onFailure { state.notice = "Couldn't save “${note.title}”." }
            }
            var result = note
            if (newTitle.trim() != note.title) {
                runCatching { repository.rename(note, newTitle) }
                    .onSuccess { result = it }
                    .onFailure { state.notice = "Couldn't rename “${note.title}”." }
            }
            state.listVersion++
            state.screen = target(result)
        }
    }

    val latestText by rememberUpdatedState(currentText)
    val latestSaved by rememberUpdatedState(savedText)
    DisposableEffect(note.id) {
        state.backOverride = { leave { Screen.Read(it) } }
        onDispose {
            state.backOverride = null
            val pending = latestText
            if (pending != null && pending != latestSaved) {
                appScope.launch { runCatching { repository.write(note.id, pending) } }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { leave { Screen.List } }) {
                Icon(NoteIcons.Back, contentDescription = "Back to notes", tint = Obsidian.Text)
            }
            Text(
                listOf(note.folder, status.label).filter { it.isNotEmpty() }.joinToString(" · "),
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                fontSize = 12.sp,
                color = Obsidian.TextDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            PillButton("Done", NoteIcons.Check) { leave { Screen.Read(it) } }
        }

        BasicTextField(
            value = title,
            onValueChange = { title = it.copy(text = it.text.replace("\n", "")) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 4.dp)
                .focusRequester(titleFocus)
                .semantics { contentDescription = "Note name" },
            textStyle = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, color = Obsidian.TextBright),
            cursorBrush = SolidColor(Obsidian.AccentText),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(onNext = { bodyFocus.requestFocus() }),
            decorationBox = { inner ->
                Box {
                    if (title.text.isEmpty()) {
                        Text("Untitled", fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, color = Obsidian.TextFaint)
                    }
                    inner()
                }
            },
        )
        HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = Obsidian.Border)

        val current = value
        when {
            error != null -> Box(Modifier.weight(1f)) { Message(error!!) }
            current == null -> Box(Modifier.weight(1f)) { Loading() }
            else -> {
                LaunchedEffect(Unit) { if (isNew) titleFocus.requestFocus() else bodyFocus.requestFocus() }
                BasicTextField(
                    value = current,
                    onValueChange = { value = it },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 12.dp)
                        .focusRequester(bodyFocus)
                        .semantics { contentDescription = "Note text" },
                    textStyle = TextStyle(fontSize = 16.sp, lineHeight = 27.sp, color = Obsidian.Text),
                    cursorBrush = SolidColor(Obsidian.AccentText),
                    visualTransformation = MarkdownHighlight,
                )
            }
        }

        HorizontalDivider(color = Obsidian.Border)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            fun apply(edit: TextFieldValue.() -> TextFieldValue) {
                value = value?.edit()
            }
            ToolButton("Heading", { apply { cycleHeading() } }) { ToolLabel("H", FontWeight.Bold) }
            ToolButton("Bold", { apply { wrapSelection("**") } }) { ToolLabel("B", FontWeight.Bold) }
            ToolButton("Italic", { apply { wrapSelection("*") } }) { ToolLabel("I", FontWeight.Normal, FontStyle.Italic) }
            ToolButton("Bulleted list", { apply { toggleBullet() } }) { ToolIcon(NoteIcons.BulletList) }
            ToolButton("Checklist item", { apply { toggleTaskItem() } }) { ToolIcon(NoteIcons.Checklist) }
            ToolButton("Link", { apply { insertLink() } }) { ToolIcon(NoteIcons.Link) }
            ToolButton("Code", { apply { wrapSelection("`") } }) { ToolIcon(NoteIcons.Code) }
        }
    }
}

@Composable
private fun ToolButton(label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun ToolLabel(text: String, weight: FontWeight, style: FontStyle = FontStyle.Normal) {
    Text(text, fontSize = 17.sp, fontWeight = weight, fontStyle = style, color = Obsidian.Text)
}

@Composable
private fun ToolIcon(icon: ImageVector) {
    Icon(icon, contentDescription = null, tint = Obsidian.Text, modifier = Modifier.size(22.dp))
}

@Composable
internal fun PillButton(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Obsidian.Accent)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Obsidian.TextBright, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.TextBright)
    }
}

@Composable
private fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = Obsidian.Accent)
    }
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 15.sp, lineHeight = 22.sp, color = Obsidian.TextMuted)
    }
}
