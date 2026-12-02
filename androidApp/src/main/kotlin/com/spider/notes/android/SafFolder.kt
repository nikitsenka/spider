package com.spider.notes.android

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document

class SafFolder(context: Context, private val treeUri: Uri) {
    private val resolver = context.contentResolver
    private val rootId = DocumentsContract.getTreeDocumentId(treeUri)
    private val directories = mutableMapOf("" to rootId)
    private val files = mutableMapOf<String, Uri>()

    fun listNotes(): Map<String, Uri> {
        directories.clear()
        directories[""] = rootId
        files.clear()
        walk(rootId, "", depth = 0)
        return files.toMap()
    }

    fun read(uri: Uri): ByteArray =
        resolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Can't read $uri")

    fun write(path: String, bytes: ByteArray) {
        val uri = files[path] ?: create(path)
        val stream = runCatching { resolver.openOutputStream(uri, "wt") }.getOrNull()
            ?: resolver.openOutputStream(uri, "rwt")
            ?: error("Can't write $path")
        stream.use { it.write(bytes) }
    }

    fun delete(path: String) {
        val uri = files.remove(path) ?: return
        DocumentsContract.deleteDocument(resolver, uri)
    }

    private fun create(path: String): Uri {
        val parentPath = path.substringBeforeLast('/', "")
        val name = path.substringAfterLast('/')
        val parentId = ensureDirectory(parentPath)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId)
        val uri = DocumentsContract.createDocument(resolver, parentUri, "application/octet-stream", name)
            ?: error("Can't create $path")
        files[path] = uri
        return uri
    }

    private fun ensureDirectory(path: String): String {
        directories[path]?.let { return it }
        val parentPath = path.substringBeforeLast('/', "")
        val name = path.substringAfterLast('/')
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, ensureDirectory(parentPath))
        val uri = DocumentsContract.createDocument(resolver, parentUri, Document.MIME_TYPE_DIR, name)
            ?: error("Can't create folder $path")
        val id = DocumentsContract.getDocumentId(uri)
        directories[path] = id
        return id
    }

    private fun walk(documentId: String, prefix: String, depth: Int) {
        if (depth > 8) return
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val projection = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
        resolver.query(children, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0) ?: continue
                val name = cursor.getString(1) ?: continue
                if (name.startsWith(".")) continue
                val path = prefix + name
                if (cursor.getString(2) == Document.MIME_TYPE_DIR) {
                    directories[path] = id
                    walk(id, "$path/", depth + 1)
                } else if (name.endsWith(".md", ignoreCase = true)) {
                    files[path] = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                }
            }
        }
    }
}
