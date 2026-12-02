package com.spider.notes.android

import android.content.Context
import android.net.Uri
import com.spider.notes.NoteSync
import com.spider.notes.SyncException
import com.spider.notes.SyncResult
import com.spider.notes.SyncSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

class GitHubNoteSync(context: Context, private val treeUri: Uri) : NoteSync {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("spider-sync", Context.MODE_PRIVATE)
    private val tokens = TokenStore(appContext)
    private val stateFile = File(appContext.filesDir, "sync-state.json")

    override fun settings(): SyncSettings? {
        val repository = prefs.getString(KEY_REPOSITORY, null) ?: return null
        return SyncSettings(
            repository = repository,
            branch = prefs.getString(KEY_BRANCH, null).orEmpty(),
            folder = prefs.getString(KEY_FOLDER, null).orEmpty(),
            lastSynced = formatLastSynced(prefs.getLong(KEY_LAST_SYNCED, 0L)),
        )
    }

    override suspend fun connect(repository: String, branch: String, folder: String, token: String?) =
        withContext(Dispatchers.IO) {
            val repo = normalizeRepository(repository)
            val useToken = token?.takeIf { it.isNotBlank() } ?: tokens.load()
                ?: throw SyncException("Paste your GitHub token.")
            val api = GitHubApi(useToken)
            val resolvedBranch = translate {
                val info = api.get("/repos/$repo")
                val canPush = info.optJSONObject("permissions")?.optBoolean("push", false) ?: false
                if (!canPush) throw SyncException("This token can't write to $repo. Give it Contents: Read and write.")
                val name = branch.ifBlank { info.getString("default_branch") }
                try {
                    api.get("/repos/$repo/git/ref/heads/$name")
                } catch (e: GitHubHttpException) {
                    if (e.code == 404 || e.code == 409) {
                        throw SyncException("Branch \"$name\" not found. If the repo is empty, add a README on GitHub first.")
                    }
                    throw e
                }
                name
            }
            if (token != null && token.isNotBlank()) tokens.save(token.trim())
            prefs.edit()
                .putString(KEY_REPOSITORY, repo)
                .putString(KEY_BRANCH, resolvedBranch)
                .putString(KEY_FOLDER, folder.trim('/', ' '))
                .apply()
        }

    override fun disconnect() {
        tokens.clear()
        prefs.edit().clear().apply()
        stateFile.delete()
    }

    override suspend fun sync(): SyncResult = withContext(Dispatchers.IO) {
        val settings = settings() ?: throw SyncException("Connect a GitHub repository first.")
        val token = tokens.load() ?: throw SyncException("Your GitHub token is missing. Add it again in GitHub settings.")
        val result = translate { runSync(GitHubApi(token), settings) }
        prefs.edit().putLong(KEY_LAST_SYNCED, System.currentTimeMillis()).apply()
        result
    }

    private fun runSync(api: GitHubApi, settings: SyncSettings): SyncResult {
        val repo = settings.repository
        val branch = settings.branch
        val prefix = if (settings.folder.isEmpty()) "" else settings.folder + "/"
        val stateKey = listOf(treeUri.toString(), repo, branch, prefix).joinToString("|")

        val head = api.get("/repos/$repo/git/ref/heads/$branch").getJSONObject("object").getString("sha")
        val baseTree = api.get("/repos/$repo/git/commits/$head").getJSONObject("tree").getString("sha")
        val treeJson = api.get("/repos/$repo/git/trees/$baseTree?recursive=1")
        if (treeJson.optBoolean("truncated")) throw SyncException("The repository is too large to sync.")

        val remote = mutableMapOf<String, String>()
        val entries = treeJson.getJSONArray("tree")
        for (i in 0 until entries.length()) {
            val entry = entries.getJSONObject(i)
            if (entry.getString("type") != "blob") continue
            val path = entry.getString("path")
            if (!path.startsWith(prefix)) continue
            val relative = path.removePrefix(prefix)
            if (isNotePath(relative)) remote[relative] = entry.getString("sha")
        }

        val folder = SafFolder(appContext, treeUri)
        val localBytes = folder.listNotes().mapValues { folder.read(it.value) }
        val local = localBytes.mapValues { blobSha(it.value) }
        val base = loadState(stateKey)

        val uploads = linkedMapOf<String, ByteArray>()
        val remoteDeletes = mutableListOf<String>()
        val synced = mutableMapOf<String, String>()
        val conflicts = mutableListOf<String>()
        var downloaded = 0
        var deletedLocally = 0
        val taken = (local.keys + remote.keys).toMutableSet()

        for (path in (local.keys + remote.keys + base.keys).toSortedSet()) {
            val l = local[path]
            val r = remote[path]
            val b = base[path]
            when {
                l == r -> if (l != null) synced[path] = l
                l == b -> if (r == null) {
                    folder.delete(path)
                    deletedLocally++
                } else {
                    folder.write(path, api.blob(repo, r))
                    downloaded++
                    synced[path] = r
                }
                r == b -> if (l == null) {
                    remoteDeletes += path
                } else {
                    uploads[path] = localBytes.getValue(path)
                    synced[path] = l
                }
                l == null -> {
                    folder.write(path, api.blob(repo, r!!))
                    downloaded++
                    synced[path] = r
                }
                r == null -> {
                    uploads[path] = localBytes.getValue(path)
                    synced[path] = l
                }
                else -> {
                    val copyPath = conflictPath(path, taken)
                    taken += copyPath
                    val remoteBytes = api.blob(repo, r)
                    folder.write(copyPath, remoteBytes)
                    uploads[copyPath] = remoteBytes
                    synced[copyPath] = r
                    uploads[path] = localBytes.getValue(path)
                    synced[path] = l
                    conflicts += path
                }
            }
        }

        var newHead = head
        if (uploads.isNotEmpty() || remoteDeletes.isNotEmpty()) {
            val tree = JSONArray()
            for ((path, bytes) in uploads) {
                tree.put(treeEntry(prefix + path).put("sha", api.createBlob(repo, bytes)))
            }
            for (path in remoteDeletes) {
                tree.put(treeEntry(prefix + path).put("sha", JSONObject.NULL))
            }
            val treeSha = api.post(
                "/repos/$repo/git/trees",
                JSONObject().put("base_tree", baseTree).put("tree", tree),
            ).getString("sha")
            val commitSha = api.post(
                "/repos/$repo/git/commits",
                JSONObject()
                    .put("message", commitMessage(uploads.keys, remoteDeletes))
                    .put("tree", treeSha)
                    .put("parents", JSONArray().put(head)),
            ).getString("sha")
            try {
                api.patch("/repos/$repo/git/refs/heads/$branch", JSONObject().put("sha", commitSha).put("force", false))
            } catch (e: GitHubHttpException) {
                if (e.code == 422) throw SyncException("The repository changed while syncing. Tap sync again.")
                throw e
            }
            newHead = commitSha
        }

        saveState(stateKey, newHead, synced)
        return SyncResult(
            downloaded = downloaded,
            uploaded = uploads.size,
            deleted = deletedLocally + remoteDeletes.size,
            conflicts = conflicts,
        )
    }

    private fun treeEntry(path: String) = JSONObject().put("path", path).put("mode", "100644").put("type", "blob")

    private fun commitMessage(changed: Collection<String>, deleted: Collection<String>): String {
        val summary = buildList {
            if (changed.isNotEmpty()) add("update ${changed.size}")
            if (deleted.isNotEmpty()) add("delete ${deleted.size}")
        }.joinToString(", ")
        val details = (changed.map { "M $it" } + deleted.map { "D $it" }).joinToString("\n")
        return "Sync notes from Spider on Android ($summary)\n\n$details"
    }

    private fun conflictPath(path: String, taken: Set<String>): String {
        val stem = path.substringBeforeLast('.')
        val extension = path.substringAfterLast('.', "md")
        var candidate = "$stem (conflict).$extension"
        var n = 2
        while (candidate in taken) {
            candidate = "$stem (conflict $n).$extension"
            n++
        }
        return candidate
    }

    private fun isNotePath(path: String) =
        path.endsWith(".md", ignoreCase = true) && path.split('/').none { it.startsWith(".") }

    private fun blobSha(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-1")
        digest.update("blob ${bytes.size}\u0000".encodeToByteArray())
        digest.update(bytes)
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun loadState(key: String): Map<String, String> = runCatching {
        val json = JSONObject(stateFile.readText())
        if (json.getString("key") != key) return emptyMap()
        val files = json.getJSONObject("files")
        files.keys().asSequence().associateWith { files.getString(it) }
    }.getOrDefault(emptyMap())

    private fun saveState(key: String, head: String, files: Map<String, String>) {
        val json = JSONObject()
            .put("key", key)
            .put("head", head)
            .put("files", JSONObject(files as Map<*, *>))
        stateFile.writeText(json.toString())
    }

    private fun normalizeRepository(input: String): String {
        val cleaned = input.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("github.com/")
            .removeSuffix("/")
            .removeSuffix(".git")
        if (!Regex("""^[\w.-]+/[\w.-]+$""").matches(cleaned)) {
            throw SyncException("Enter the repository as owner/name.")
        }
        return cleaned
    }

    private fun <T> translate(block: () -> T): T = try {
        block()
    } catch (e: SyncException) {
        throw e
    } catch (e: GitHubHttpException) {
        throw SyncException(
            when (e.code) {
                401 -> "GitHub rejected the token. Check it hasn't expired."
                403 -> "GitHub refused the request: ${e.message}"
                404 -> "Repository not found, or the token can't access it."
                409 -> "The repository is empty. Add a README on GitHub first."
                else -> "GitHub error ${e.code}: ${e.message}"
            },
        )
    } catch (e: IOException) {
        throw SyncException("Couldn't reach GitHub. Check your connection.")
    }

    private fun formatLastSynced(millis: Long): String {
        if (millis <= 0) return "Not synced yet"
        val zone = ZoneId.systemDefault()
        val time = Instant.ofEpochMilli(millis).atZone(zone)
        val today = LocalDate.now(zone)
        val label = when (time.toLocalDate()) {
            today -> time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
            today.minusDays(1) -> "yesterday"
            else -> time.format(DateTimeFormatter.ofPattern("d MMM"))
        }
        return "Last synced $label"
    }

    private companion object {
        const val KEY_REPOSITORY = "repository"
        const val KEY_BRANCH = "branch"
        const val KEY_FOLDER = "folder"
        const val KEY_LAST_SYNCED = "last_synced"
    }
}
