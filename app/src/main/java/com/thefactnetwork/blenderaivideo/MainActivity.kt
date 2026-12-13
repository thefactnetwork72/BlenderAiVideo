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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var script by remember { mutableStateOf("") }
                var fileName by remember { mutableStateOf("No script selected") }
                var plan by remember { mutableStateOf<ScenePlan?>(null) }
                var error by remember { mutableStateOf<String?>(null) }
                var status by remember { mutableStateOf<String?>(null) }

                val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
                    if (uri != null) try {
                        val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            ?: throw IllegalStateException("Could not open the selected file.")
                        require(text.isNotBlank()) { "The selected script file is empty." }
                        require(text.length <= 30000) { "Story is too large (maximum 30,000 characters)." }
                        script = text
                        fileName = uri.lastPathSegment ?: "story.txt"
                        plan = null
                        error = null
                        status = null
                    } catch (e: Exception) {
                        error = e.message ?: "Could not read the selected story."
                    }
                }

                val exportLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("application/json")
                ) { uri: Uri? ->
                    if (uri != null) try {
                        val currentPlan = plan ?: throw IllegalStateException("Generate scenes first.")
                        contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                            it.write(currentPlan.toJson().toString(2))
                        } ?: throw IllegalStateException("Could not create the JSON file.")
                        status = "Offline scene plan exported successfully."
                        error = null
                    } catch (e: Exception) {
                        error = e.message ?: "Could not export scene plan."
                    }
                }

                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("Story to 3D Video", style = MaterialTheme.typography.headlineMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(onClick = {}, label = { Text("100% Offline") })
                        AssistChip(onClick = {}, label = { Text("9:16 • 30 sec") })
                    }
                    OutlinedButton(onClick = { picker.launch(arrayOf("text/plain", "text/*")) }) {
                        Text("Import story.txt")
                    }
                    Text(fileName, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = script,
                        onValueChange = {
                            script = it
                            plan = null
                            error = null
                            status = null
                        },
                        label = { Text("Paste your story here") },
                        placeholder = { Text("Story yahan paste karein…") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp),
                        minLines = 7
                    )
                    Button(
                        enabled = script.isNotBlank(),
                        onClick = {
                            try {
                                error = null
                                status = null
                                plan = OfflineScenePlanner.generate(script)
                                status = "Scenes generated on this device. Internet and AI are not used."
                            } catch (e: Exception) {
                                plan = null
                                error = e.message ?: "Could not generate scenes."
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Generate Scene (Offline)") }

                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    status?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

                    plan?.let { scenePlan ->
                        Text(scenePlan.title, style = MaterialTheme.typography.titleLarge)
                        Text(scenePlan.visualStyle)
                        Text("${scenePlan.scenes.size} scenes • ${scenePlan.totalDurationSeconds}s • 9:16",
                            style = MaterialTheme.typography.labelLarge)
                        OutlinedButton(
                            onClick = {
                                val safeName = scenePlan.title.replace(Regex("[^A-Za-z0-9_-]+"), "_")
                                    .trim('_').take(48).ifBlank { "scene_plan" }
                                exportLauncher.launch("$safeName.json")
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Export scene plan JSON") }
                        scenePlan.scenes.forEachIndexed { index, scene ->
                            ElevatedCard(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Scene ${index + 1} • ${scene.durationSeconds}s",
                                        style = MaterialTheme.typography.titleMedium)
                                    Text("Environment: ${scene.environment}")
                                    if (scene.characters.isNotEmpty()) Text("Characters: ${scene.characters.joinToString()}")
                                    Text("Action: ${scene.action}")
                                    Text("Camera: ${scene.camera}")
                                    Text("Lighting: ${scene.lighting}")
                                    if (scene.dialogueOrVoiceover.isNotBlank()) Text("Story: ${scene.dialogueOrVoiceover}")
                                    if (scene.assetsNeeded.isNotEmpty()) Text("Assets: ${scene.assetsNeeded.joinToString()}")
                                }
                            }
                        }
                        Button(
                            onClick = {
                                status = "Scene plan ready. The offline Filament renderer and MP4 encoder are the next implementation stage; video rendering is not available yet."
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Generate Video") }
                        Text(
                            "Generate Scene is fully offline and rule-based. Generate Video is shown as the next-stage action; actual Filament animation and MP4 export still need to be connected.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }
    }
}
