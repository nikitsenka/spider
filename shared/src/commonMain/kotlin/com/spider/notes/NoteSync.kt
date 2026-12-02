package com.spider.notes

data class SyncSettings(
    val repository: String,
    val branch: String,
    val folder: String,
    val lastSynced: String,
)

data class SyncResult(
    val downloaded: Int,
    val uploaded: Int,
    val deleted: Int,
    val conflicts: List<String>,
) {
    fun summary(): String {
        if (downloaded == 0 && uploaded == 0 && deleted == 0 && conflicts.isEmpty()) return "Everything is up to date."
        val parts = buildList {
            if (downloaded > 0) add("$downloaded pulled")
            if (uploaded > 0) add("$uploaded pushed")
            if (deleted > 0) add("$deleted removed")
            if (conflicts.isNotEmpty()) {
                add("${conflicts.size} ${if (conflicts.size == 1) "conflict" else "conflicts"}, both copies kept")
            }
        }
        return "Synced: " + parts.joinToString(", ") + "."
    }
}

class SyncException(message: String) : Exception(message)

interface NoteSync {
    fun settings(): SyncSettings?
    suspend fun connect(repository: String, branch: String, folder: String, token: String?)
    fun disconnect()
    suspend fun sync(): SyncResult
}
