package com.thefactnetwork.blenderaivideo

import android.content.ContentResolver
import android.net.Uri
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

/**
 * Client for the optional remote Blender worker. All network and file I/O stays off the UI thread.
 */
object CloudBlenderClient {
    suspend fun renderToUri(
        baseUrl: String,
        apiKey: String,
        plan: ScenePlan,
        resolver: ContentResolver,
        destination: Uri,
        onProgress: (Int, String) -> Unit
    ) {
        val normalized = baseUrl.trim().trimEnd('/')
        require(normalized.startsWith("https://", ignoreCase = true) ||
            normalized.startsWith("http://10.0.2.2", ignoreCase = true) ||
            normalized.startsWith("http://localhost", ignoreCase = true) ||
            normalized.startsWith("http://127.0.0.1", ignoreCase = true)) {
            "Use an HTTPS render server URL. HTTP is allowed only for localhost testing."
        }

        val job = withContext(Dispatchers.IO) {
            val body = JSONObject().apply {
                put("plan", plan.toJson())
                put("width", 720)
                put("height", 1280)
                put("fps", 30)
                put("duration_seconds", 30)
            }.toString().toByteArray(Charsets.UTF_8)
            val connection = (URL("$normalized/api/v1/jobs").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 60_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                if (apiKey.isNotBlank()) setRequestProperty("X-API-Key", apiKey)
            }
            try {
                connection.outputStream.use { it.write(body) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                check(code in 200..299) {
                    runCatching { JSONObject(response).optString("detail", "Server returned HTTP $code") }
                        .getOrDefault("Server returned HTTP $code")
                }
                JSONObject(response)
            } finally {
                connection.disconnect()
            }
        }
        val jobId = job.optString("id")
        require(jobId.isNotBlank()) { "Render server did not return a job ID." }
        onProgress(2, "Render job queued on Blender server")

        val deadline = System.currentTimeMillis() + 45L * 60L * 1000L
        var completed = false
        while (System.currentTimeMillis() < deadline) {
            val state = withContext(Dispatchers.IO) {
                val connection = (URL("$normalized/api/v1/jobs/$jobId").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    if (apiKey.isNotBlank()) setRequestProperty("X-API-Key", apiKey)
                }
                try {
                    val code = connection.responseCode
                    val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                    val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    check(code in 200..299) { "Could not check render status (HTTP $code)." }
                    JSONObject(response)
                } finally {
                    connection.disconnect()
                }
            }
            val status = state.optString("status")
            val progress = state.optInt("progress", 0).coerceIn(0, 95)
            val message = state.optString("message", "Rendering with Blender…")
            onProgress(progress, message)
            when (status) {
                "completed" -> {
                    completed = true
                    break
                }
                "failed" -> throw IllegalStateException(
                    state.optString("error").ifBlank { "Blender render failed on the server." }
                )
                "queued", "rendering" -> delay(2500)
                else -> throw IllegalStateException("Unknown render job state: $status")
            }
        }
        check(completed) { "Blender render timed out after 45 minutes." }

        onProgress(96, "Downloading rendered MP4 to this device…")
        withContext(Dispatchers.IO) {
            val connection = (URL("$normalized/api/v1/jobs/$jobId/video").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 20_000
                readTimeout = 120_000
                if (apiKey.isNotBlank()) setRequestProperty("X-API-Key", apiKey)
            }
            try {
                val code = connection.responseCode
                check(code in 200..299) { "Could not download MP4 (HTTP $code)." }
                val output = resolver.openOutputStream(destination)
                    ?: throw IllegalStateException("Could not open the selected MP4 destination.")
                BufferedInputStream(connection.inputStream).use { input ->
                    BufferedOutputStream(output).use { target -> input.copyTo(target) }
                }
            } finally {
                connection.disconnect()
            }
        }
        onProgress(100, "Online Blender MP4 saved to your device.")
    }
}
