package com.spider.notes.android

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.spider.notes.NoteInfo
import com.spider.notes.NoteListing
import com.spider.notes.NoteRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.concurrent.ConcurrentHashMap

class SafNoteRepository(context: Context, private val treeUri: Uri) : NoteRepository {
    private val resolver = context.contentResolver
    private val writeLock = Mutex()
    private val rootId = DocumentsContract.getTreeDocumentId(treeUri)
    private val cacheFile = File(context.filesDir, "list-cache.json")
    private val previews = ConcurrentHashMap<String, Pair<Long, String>>()
    private val directoryIds = ConcurrentHashMap<String, String>().apply { put("", rootId) }

    @Volatile
    private var cache: NoteListing? = loadCache()

    override val folderName: String = queryName(DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId)) ?: "Notes"

    override fun cachedListing(): NoteListing? = cache

    override fun cachedPreview(note: NoteInfo): String? =
        previews[note.id]?.takeIf { it.first == note.modified }?.second

    override suspend fun list(): NoteListing = withContext(Dispatchers.IO) {
        val notes = mutableListOf<NoteInfo>()
        val folders = mutableListOf<String>()
        collect(rootId, "", notes, folders, depth = 0)
        val listing = NoteListing(
            notes = notes.sortedByDescending { it.modified },
            folders = folders.sortedBy { it.lowercase() },
        )
        cache = listing
        runCatching { saveCache(listing) }
        listing
    }

    override suspend fun preview(note: NoteInfo): String = withContext(Dispatchers.IO) {
        cachedPreview(note) ?: computePreview(Uri.parse(note.id)).also { previews[note.id] = note.modified to it }
    }

    override suspend fun read(id: String): String = withContext(Dispatchers.IO) {
        resolver.openInputStream(Uri.parse(id))?.use { it.readBytes().decodeToString() }
            ?: error("Can't open $id")
    }

    override suspend fun write(id: String, text: String) = writeLock.withLock {
        withContext(Dispatchers.IO) {
            val uri = Uri.parse(id)
            val stream = runCatching { resolver.openOutputStream(uri, "wt") }.getOrNull()
                ?: resolver.openOutputStream(uri, "rwt")
                ?: error("Can't write $id")
            stream.use { it.write(text.encodeToByteArray()) }
        }
    }

    override suspend fun create(folder: String): NoteInfo = writeLock.withLock {
        withContext(Dispatchers.IO) {
            val parentId = directoryIds[folder] ?: rootId
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId)
            val uri = DocumentsContract.createDocument(resolver, parentUri, "application/octet-stream", "Untitled.md")
                ?: error("Can't create a note in $folder")
            noteFor(uri, if (parentId == rootId) "" else folder)
        }
    }

    override suspend fun rename(note: NoteInfo, newTitle: String): NoteInfo = writeLock.withLock {
        withContext(Dispatchers.IO) {
            val clean = newTitle.replace(Regex("""[\\/:*?"<>|\n\r\t]"""), " ").trim().trimStart('.')
            if (clean.isEmpty() || clean == note.title) return@withContext note
            val uri = DocumentsContract.renameDocument(resolver, Uri.parse(note.id), "$clean.md")
                ?: Uri.parse(note.id)
            noteFor(uri, note.folder)
        }
    }

    override suspend fun delete(note: NoteInfo) = writeLock.withLock {
        withContext(Dispatchers.IO) {
            if (!DocumentsContract.deleteDocument(resolver, Uri.parse(note.id))) error("Can't delete ${note.path}")
            previews.remove(note.id)
            Unit
        }
    }

    private fun noteFor(uri: Uri, folder: String): NoteInfo {
        val name = queryName(uri) ?: "Untitled.md"
        val modified = System.currentTimeMillis()
        return NoteInfo(
            id = uri.toString(),
            path = if (folder.isEmpty()) name else "$folder/$name",
            title = name.substringBeforeLast('.'),
            modified = modified,
            modifiedLabel = formatModified(modified),
        )
    }

    private fun queryName(uri: Uri): String? =
        resolver.query(uri, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    private fun collect(
        documentId: String,
        prefix: String,
        notes: MutableList<NoteInfo>,
        folders: MutableList<String>,
        depth: Int,
    ) {
        if (depth > 8) return
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val projection = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_LAST_MODIFIED,
        )
        resolver.query(children, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0) ?: continue
                val name = cursor.getString(1) ?: continue
                if (name.startsWith(".")) continue
                val path = prefix + name
                val modified = if (cursor.isNull(3)) 0L else cursor.getLong(3)
                when {
                    cursor.getString(2) == Document.MIME_TYPE_DIR -> {
                        directoryIds[path] = id
                        folders += path
                        collect(id, "$path/", notes, folders, depth + 1)
                    }
                    name.endsWith(".md", ignoreCase = true) -> notes += NoteInfo(
                        id = DocumentsContract.buildDocumentUriUsingTree(treeUri, id).toString(),
                        path = path,
                        title = name.substringBeforeLast('.'),
                        modified = modified,
                        modifiedLabel = formatModified(modified),
                    )
                }
            }
        }
    }

    private fun computePreview(uri: Uri): String = runCatching {
        val head = resolver.openInputStream(uri)?.use { stream ->
            val buffer = ByteArray(2048)
            val read = stream.read(buffer)
            if (read <= 0) "" else buffer.decodeToString(0, read)
        } ?: ""
        var inFrontMatter = false
        head.lineSequence()
            .map { it.trim() }
            .filterIndexed { index, line ->
                if (index == 0 && line == "---") inFrontMatter = true
                else if (inFrontMatter && line == "---") {
                    inFrontMatter = false
                    return@filterIndexed false
                }
                !inFrontMatter
            }
            .firstOrNull { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("```") && !it.startsWith("---") }
            ?.let(::plainText)
            ?: ""
    }.getOrDefault("")

    private fun plainText(line: String): String = line
        .replace(Regex("""^([-*+>]|\d+[.)])\s+"""), "")
        .replace(Regex("""^\[[ xX]]\s+"""), "")
        .replace(Regex("""\[([^\]]+)]\([^)]*\)"""), "$1")
        .replace(Regex("""[*_`~]{1,3}"""), "")

    private fun loadCache(): NoteListing? = runCatching {
        val json = JSONObject(cacheFile.readText())
        if (json.getString("tree") != treeUri.toString()) return null
        val notesJson = json.getJSONArray("notes")
        val notes = (0 until notesJson.length()).map { i ->
            val item = notesJson.getJSONObject(i)
            val modified = item.getLong("modified")
            val note = NoteInfo(
                id = item.getString("id"),
                path = item.getString("path"),
                title = item.getString("title"),
                modified = modified,
                modifiedLabel = formatModified(modified),
            )
            if (item.has("preview")) previews[note.id] = modified to item.getString("preview")
            note
        }
        val foldersJson = json.getJSONArray("folders")
        NoteListing(notes, (0 until foldersJson.length()).map { foldersJson.getString(it) })
    }.getOrNull()

    private fun saveCache(listing: NoteListing) {
        val notes = JSONArray()
        for (note in listing.notes) {
            val item = JSONObject()
                .put("id", note.id)
                .put("path", note.path)
                .put("title", note.title)
                .put("modified", note.modified)
            cachedPreview(note)?.let { item.put("preview", it) }
            notes.put(item)
        }
        val json = JSONObject()
            .put("tree", treeUri.toString())
            .put("notes", notes)
            .put("folders", JSONArray(listing.folders))
        cacheFile.writeText(json.toString())
    }

    private fun formatModified(millis: Long): String {
        if (millis <= 0) return ""
        val zone = ZoneId.systemDefault()
        val time = Instant.ofEpochMilli(millis).atZone(zone)
        val today = LocalDate.now(zone)
        val date = time.toLocalDate()
        return when {
            date == today -> time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
            date == today.minusDays(1) -> "Yesterday"
            date.isAfter(today.minusDays(7)) -> time.format(DateTimeFormatter.ofPattern("EEE"))
            date.year == today.year -> time.format(DateTimeFormatter.ofPattern("d MMM"))
            else -> time.format(DateTimeFormatter.ofPattern("d MMM yyyy"))
        }
    }
}
