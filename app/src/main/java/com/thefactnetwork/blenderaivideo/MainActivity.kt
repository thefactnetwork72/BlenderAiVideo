package com.thefactnetwork.blenderaivideo

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val secureKeys = SecureKeyStore(this)
        setContent {
            MaterialTheme {
                var apiKey by remember { mutableStateOf(secureKeys.read()) }
                var script by remember { mutableStateOf("") }
                var fileName by remember { mutableStateOf("No script selected") }
                var plan by remember { mutableStateOf<ScenePlan?>(null) }
                var busy by remember { mutableStateOf(false) }
                var error by remember { mutableStateOf<String?>(null) }

                val picker = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri: Uri? ->
                    if (uri != null) {
                        try {
                            val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                                it.readText()
                            } ?: throw IllegalStateException("Could not open the selected file.")
                            require(text.isNotBlank()) { "The selected script file is empty." }
                            require(text.length <= 30000) { "Script is too large (maximum 30,000 characters)." }
                            script = text
                            fileName = uri.lastPathSegment ?: "script.txt"
                            plan = null
                            error = null
                        } catch (e: Exception) {
                            error = e.message ?: "Could not read the selected script."
                        }
                    }
                }

                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("Blender AI Video", style = MaterialTheme.typography.headlineMedium)
                    Text("Create a 30-second, vertical 9:16 3D video from a script.")
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = {
                            apiKey = it
                            runCatching { secureKeys.save(it) }
                                .onFailure { e -> error = e.message ?: "Could not secure API key." }
                        },
                        label = { Text("Cohere API key") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Button(onClick = { picker.launch(arrayOf("text/plain", "text/*")) }) {
                        Text("Choose script.txt")
                    }
                    Text(fileName, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = script,
                        onValueChange = { script = it; plan = null },
                        label = { Text("Script") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
                        minLines = 5
                    )
                    Button(
                        enabled = !busy && apiKey.isNotBlank() && script.isNotBlank(),
                        onClick = {
                            busy = true
                            error = null
                            plan = null
                            lifecycleScope.launch {
                                try {
                                    plan = CohereScenePlanner(apiKey).analyze(script)
                                } catch (e: Exception) {
                                    error = e.message ?: "Scene analysis failed."
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (busy) "Analyzing script…" else "Analyze scenes with Cohere") }

                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    plan?.let { scenePlan ->
                        Text(scenePlan.title, style = MaterialTheme.typography.titleLarge)
                        Text(scenePlan.visualStyle, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${scenePlan.scenes.size} scenes • ${scenePlan.totalDurationSeconds}s • 9:16",
                            style = MaterialTheme.typography.labelLarge
                        )
                        scenePlan.scenes.forEachIndexed { index, scene ->
                            ElevatedCard(Modifier.fillMaxWidth()) {
                                Column(
                                    Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        "Scene ${index + 1} • ${scene.durationSeconds}s",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text("Environment: ${scene.environment}")
                                    if (scene.characters.isNotEmpty()) {
                                        Text("Characters: ${scene.characters.joinToString()}")
                                    }
                                    Text("Action: ${scene.action}")
                                    Text("Camera: ${scene.camera}")
                                    Text("Lighting: ${scene.lighting}")
                                    if (scene.dialogueOrVoiceover.isNotBlank()) {
                                        Text("Voice: ${scene.dialogueOrVoiceover}")
                                    }
                                    if (scene.assetsNeeded.isNotEmpty()) {
                                        Text("Assets: ${scene.assetsNeeded.joinToString()}")
                                    }
                                }
                            }
                        }
                        Text(
                            "Scene planning is ready. 3D asset loading, animation playback, audio mixing and MP4 export are not yet connected.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }
    }
}
