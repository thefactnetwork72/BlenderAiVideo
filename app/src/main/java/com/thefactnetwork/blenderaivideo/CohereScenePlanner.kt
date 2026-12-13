package com.thefactnetwork.blenderaivideo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class CohereScenePlanner(private val apiKey: String) {
    suspend fun analyze(script: String): ScenePlan = withContext(Dispatchers.IO) {
        require(apiKey.isNotBlank()) { "Cohere API key is required." }
        require(script.isNotBlank()) { "Please select or enter a script." }
        require(script.length <= 30000) { "Script is too long. Keep it under 30,000 characters." }

        val instruction = """
            You are a film director and 3D scene planner. Convert the supplied script into
            a production plan for a 30-second vertical 9:16 3D animation.
            Return valid JSON only, with exactly this shape:
            {
              "title": "string",
              "visual_style": "string",
              "scenes": [{
                "duration_seconds": 5,
                "environment": "string",
                "characters": ["string"],
                "action": "string",
                "camera": "string",
                "lighting": "string",
                "dialogue_or_voiceover": "string",
                "assets_needed": ["string"]
              }]
            }
            Use 1 to 12 scenes. Every duration must be a positive integer and all durations
            must total exactly 30 seconds. Keep actions visually clear and feasible for
            real-time mobile rendering. Do not invent dialogue not supported by the script.
            Escape JSON strings correctly. Do not use markdown fences.

            SCRIPT:
            $script
        """.trimIndent()

        val connection = URL("https://api.cohere.com/v2/chat")
            .openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20000
            connection.readTimeout = 60000
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json")
            val body = JSONObject()
                .put("model", "command-r-08-2024")
                .put("messages", JSONArray().put(
                    JSONObject().put("role", "user").put("content", instruction)
                ))
            connection.outputStream.use {
                it.write(body.toString().toByteArray(Charsets.UTF_8))
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = runCatching {
                    JSONObject(response).optString("message").take(300)
                }.getOrDefault("")
                throw IllegalStateException(
                    if (detail.isNotBlank()) "Cohere API error ($status): $detail"
                    else "Cohere API error ($status). Check the API key and connection."
                )
            }
            val content = JSONObject(response).getJSONObject("message")
                .getJSONArray("content")
            val text = (0 until content.length())
                .mapNotNull { content.optJSONObject(it)?.optString("text") }
                .filter { it.isNotBlank() }
                .joinToString("\n")
            if (text.isBlank()) throw IllegalStateException("Cohere returned an empty response.")
            ScenePlan.parse(text)
        } finally {
            connection.disconnect()
        }
    }
}
