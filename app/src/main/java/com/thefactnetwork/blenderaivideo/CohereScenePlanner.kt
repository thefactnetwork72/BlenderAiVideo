package com.thefactnetwork.blenderaivideo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class CohereScenePlanner(private val apiKey: String) {
    suspend fun analyze(script: String): String = withContext(Dispatchers.IO) {
        val instruction = """
            You are a film director and 3D scene planner. Convert the script below into a
            concise production plan for a 30-second vertical 9:16 3D animation.
            Return valid JSON only, with this shape:
            {
              "title": "string",
              "visual_style": "string",
              "scenes": [
                {
                  "duration_seconds": 0,
                  "environment": "string",
                  "characters": ["string"],
                  "action": "string",
                  "camera": "string",
                  "lighting": "string",
                  "dialogue_or_voiceover": "string",
                  "assets_needed": ["string"]
                }
              ]
            }
            Make scene durations add up to exactly 30 seconds. Keep actions visually clear
            and feasible for real-time mobile rendering. Do not invent dialogue not supported
            by the script.
            
            SCRIPT:
            $script
        """.trimIndent()

        val connection = (URL("https://api.cohere.com/v2/chat").openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20000
            connection.readTimeout = 60000
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer $apiKey")
            connection.setRequestProperty("Content-Type", "application/json")
            val body = JSONObject()
                .put("model", "command-r-08-2024")
                .put("messages", JSONArray().put(
                    JSONObject().put("role", "user").put("content", instruction)
                ))
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream.bufferedReader().use { it.readText() }
            if (status !in 200..299) {
                throw IllegalStateException("Cohere API error ($status): $response")
            }
            val root = JSONObject(response)
            val content = root.getJSONObject("message").getJSONArray("content")
            val text = (0 until content.length())
                .mapNotNull { content.optJSONObject(it)?.optString("text") }
                .firstOrNull { it.isNotBlank() }
                ?: throw IllegalStateException("Cohere returned an empty response")
            text
        } finally {
            connection.disconnect()
        }
    }
}
