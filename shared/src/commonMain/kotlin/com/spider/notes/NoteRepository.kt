package com.spider.notes

data class NoteInfo(
    val id: String,
    val path: String,
    val title: String,
    val modified: Long,
    val modifiedLabel: String,
) {
    val folder: String
        get() = path.substringBeforeLast('/', "")
}

data class NoteListing(
    val notes: List<NoteInfo>,
    val folders: List<String>,
)

interface NoteRepository {
    val folderName: String
    fun cachedListing(): NoteListing?
    fun cachedPreview(note: NoteInfo): String?
    suspend fun list(): NoteListing
    suspend fun preview(note: NoteInfo): String
    suspend fun read(id: String): String
    suspend fun write(id: String, text: String)
    suspend fun create(folder: String): NoteInfo
    suspend fun rename(note: NoteInfo, newTitle: String): NoteInfo
    suspend fun delete(note: NoteInfo)
}
