package com.thefactnetwork.blenderaivideo

/**
 * Deterministic, on-device story-to-scene planner.
 * It uses sentence segmentation and keyword rules only; no network or AI model.
 */
object OfflineScenePlanner {
    private val sentenceBoundary = Regex("(?<=[.!?।])\\s+|\\n+")

    fun generate(story: String): ScenePlan {
        val cleaned = story.trim()
        require(cleaned.isNotEmpty()) { "Please paste a story first." }
        require(cleaned.length <= 30000) { "Story is too long. Maximum 30,000 characters." }

        val sentences = cleaned.split(sentenceBoundary)
            .map { it.trim() }
            .filter { it.length >= 2 }
            .ifEmpty { listOf(cleaned) }

        val groups = sentences.chunked(kotlin.math.ceil(sentences.size / 6.0).toInt().coerceAtLeast(1))
            .take(6)
        val durations = distributeDuration(groups.size, 30)
        val scenes = groups.mapIndexed { index, lines ->
            val text = lines.joinToString(" ")
            val lower = text.lowercase()
            val environment = detectEnvironment(lower)
            val action = detectAction(lower)
            val camera = when {
                containsAny(lower, "दूर", "पहाड़", "गाँव", "गांव", "शहर", "समुद्र", "landscape", "village", "city", "mountain") -> "Wide establishing shot, slow cinematic push-in"
                containsAny(lower, "चेहरा", "आँख", "आंख", "मुस्कुर", "रोया", "कहा", "बोला", "face", "smile", "said", "whisper") -> "Medium close-up with gentle camera movement"
                else -> "Medium shot, smooth tracking camera"
            }
            val lighting = when {
                containsAny(lower, "रात", "अंधेरा", "चाँद", "चांद", "तारा", "night", "dark", "moon") -> "Cool moonlight with soft shadows"
                containsAny(lower, "सुबह", "सूरज", "सूर्योदय", "sunrise", "morning", "sun") -> "Warm sunrise lighting"
                containsAny(lower, "शाम", "सूर्यास्त", "sunset", "evening") -> "Golden-hour warm lighting"
                else -> "Soft cinematic daylight"
            }
            ScenePlanItem(
                durationSeconds = durations[index],
                environment = environment,
                characters = detectCharacters(lower),
                action = action,
                camera = camera,
                lighting = lighting,
                dialogueOrVoiceover = text,
                assetsNeeded = buildList {
                    add(environment)
                    if (detectCharacters(lower).isNotEmpty()) add("Rigged human character")
                    if (containsAny(lower, "पेड़", "जंगल", "forest", "tree")) add("Trees and foliage")
                    if (containsAny(lower, "कार", "गाड़ी", "vehicle", "car")) add("Vehicle")
                }.distinct()
            )
        }
        val title = cleaned.split(Regex("\\s+")).take(7).joinToString(" ")
            .trimEnd('.', '!', '?', '।').ifBlank { "My Story" }
        return ScenePlan(title, "Offline rule-based cinematic 3D", scenes)
    }

    private fun distributeDuration(count: Int, total: Int): List<Int> {
        val base = total / count
        val remainder = total % count
        return List(count) { base + if (it < remainder) 1 else 0 }
    }

    private fun detectEnvironment(s: String): String = when {
        containsAny(s, "समुद्र", "नदी", "झील", "बारिश", "beach", "sea", "river", "lake", "rain") -> "Waterfront / rainy outdoor environment"
        containsAny(s, "जंगल", "पेड़", "वन", "forest", "tree", "woods") -> "Forest environment"
        containsAny(s, "महल", "राजा", "रानी", "किला", "castle", "palace", "king", "queen") -> "Royal palace environment"
        containsAny(s, "घर", "कमरा", "रसोई", "घर में", "home", "room", "kitchen") -> "House interior"
        containsAny(s, "गाँव", "गांव", "खेत", "village", "farm", "field") -> "Rural village environment"
        containsAny(s, "शहर", "सड़क", "बाजार", "बाज़ार", "city", "street", "market") -> "City street environment"
        containsAny(s, "पहाड़", "पर्वत", "बर्फ", "mountain", "snow", "hill") -> "Mountain environment"
        else -> "Cinematic outdoor environment"
    }

    private fun detectAction(s: String): String = when {
        containsAny(s, "दौड़", "भाग", "chase", "run", "running") -> "Character runs through the environment"
        containsAny(s, "चल", "गया", "गई", "आया", "आई", "walk", "went", "walked", "arrived") -> "Character walks through the scene"
        containsAny(s, "लड़", "युद्ध", "हमला", "fight", "battle", "attack") -> "Characters perform a staged action sequence"
        containsAny(s, "बोला", "बोली", "कहा", "बताया", "said", "spoke", "talk") -> "Character speaks; use subtle body and head gestures"
        containsAny(s, "देख", "निहार", "found", "saw", "look") -> "Character looks toward an important object or location"
        containsAny(s, "बैठ", "सोया", "सोई", "sit", "sleep") -> "Character performs a seated or resting animation"
        else -> "Character performs a gentle idle animation while the story moment is shown"
    }

    private fun detectCharacters(s: String): List<String> {
        val result = mutableListOf<String>()
        if (containsAny(s, "राजा", "रानी", "लड़का", "लड़की", "आदमी", "औरत", "बच्चा", "किसान", "king", "queen", "boy", "girl", "man", "woman", "child", "farmer")) {
            result += "Main human character"
        }
        if (containsAny(s, "कुत्ता", "कुत्ते", "बिल्ली", "घोड़ा", "शेर", "dog", "cat", "horse", "lion")) {
            result += "Animal character"
        }
        return result
    }

    private fun containsAny(text: String, vararg terms: String): Boolean =
        terms.any { text.contains(it.lowercase()) }
}
