package com.thefactnetwork.blenderaivideo

import org.json.JSONArray
import org.json.JSONObject

data class ScenePlan(
    val title: String,
    val visualStyle: String,
    val scenes: List<ScenePlanItem>
) {
    val totalDurationSeconds: Int get() = scenes.sumOf { it.durationSeconds }

    fun toJson(): JSONObject = JSONObject().apply {
        put("title", title)
        put("visual_style", visualStyle)
        put("total_duration_seconds", totalDurationSeconds)
        put("aspect_ratio", "9:16")
        put("scenes", JSONArray().apply {
            scenes.forEach { scene ->
                put(JSONObject().apply {
                    put("duration_seconds", scene.durationSeconds)
                    put("environment", scene.environment)
                    put("characters", JSONArray(scene.characters))
                    put("action", scene.action)
                    put("camera", scene.camera)
                    put("lighting", scene.lighting)
                    put("dialogue_or_voiceover", scene.dialogueOrVoiceover)
                    put("assets_needed", JSONArray(scene.assetsNeeded))
                })
            }
        })
    }

    companion object {
        fun parse(raw: String): ScenePlan {
            val cleaned = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            require(start >= 0 && end > start) { "AI response did not contain a JSON object." }
            val root = JSONObject(cleaned.substring(start, end + 1))
            val array = root.optJSONArray("scenes")
                ?: throw IllegalArgumentException("Scene plan is missing the scenes array.")
            require(array.length() in 1..12) { "Plan must contain between 1 and 12 scenes." }
            val items = (0 until array.length()).map { index ->
                val item = array.optJSONObject(index)
                    ?: throw IllegalArgumentException("Scene ${index + 1} is not a JSON object.")
                val duration = item.optInt("duration_seconds", 0)
                require(duration in 1..30) { "Scene ${index + 1} has an invalid duration." }
                ScenePlanItem(
                    durationSeconds = duration,
                    environment = item.requiredText("environment", index),
                    characters = item.stringList("characters"),
                    action = item.requiredText("action", index),
                    camera = item.requiredText("camera", index),
                    lighting = item.requiredText("lighting", index),
                    dialogueOrVoiceover = item.optString("dialogue_or_voiceover", ""),
                    assetsNeeded = item.stringList("assets_needed")
                )
            }
            val plan = ScenePlan(
                title = root.optString("title", "Untitled video").ifBlank { "Untitled video" },
                visualStyle = root.optString("visual_style", "Cinematic 3D"),
                scenes = items
            )
            require(plan.totalDurationSeconds == 30) {
                "Scene durations total ${plan.totalDurationSeconds}s; the video must be exactly 30s."
            }
            return plan
        }

        private fun JSONObject.requiredText(key: String, sceneIndex: Int): String {
            val value = optString(key, "").trim()
            require(value.isNotEmpty()) { "Scene ${sceneIndex + 1} is missing '$key'." }
            return value
        }

        private fun JSONObject.stringList(key: String): List<String> {
            val values = optJSONArray(key) ?: return emptyList()
            return (0 until values.length()).mapNotNull { values.optString(it).trim().takeIf(String::isNotEmpty) }
        }
    }
}

data class ScenePlanItem(
    val durationSeconds: Int,
    val environment: String,
    val characters: List<String>,
    val action: String,
    val camera: String,
    val lighting: String,
    val dialogueOrVoiceover: String,
    val assetsNeeded: List<String>
)
