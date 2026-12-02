package com.spider.notes.android

import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class GitHubHttpException(val code: Int, message: String) : Exception(message)

class GitHubApi(private val token: String) {

    fun get(path: String): JSONObject = request("GET", path, null)

    fun post(path: String, body: JSONObject): JSONObject = request("POST", path, body)

    fun patch(path: String, body: JSONObject): JSONObject = request("PATCH", path, body)

    fun blob(repository: String, sha: String): ByteArray {
        val json = get("/repos/$repository/git/blobs/$sha")
        return Base64.decode(json.getString("content"), Base64.DEFAULT)
    }

    fun createBlob(repository: String, bytes: ByteArray): String {
        val body = JSONObject()
            .put("content", Base64.encodeToString(bytes, Base64.NO_WRAP))
            .put("encoding", "base64")
        return post("/repos/$repository/git/blobs", body).getString("sha")
    }

    private fun request(method: String, path: String, body: JSONObject?): JSONObject {
        val connection = URL("https://api.github.com$path").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            connection.setRequestProperty("User-Agent", "Spider-Notes")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().encodeToByteArray()) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.use { it.readBytes().decodeToString() }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching { JSONObject(text).optString("message") }.getOrNull().orEmpty()
                throw GitHubHttpException(code, message.ifEmpty { "HTTP $code" })
            }
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            connection.disconnect()
        }
    }
}
