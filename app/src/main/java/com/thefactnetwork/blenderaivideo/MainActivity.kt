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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("blender_ai_video", MODE_PRIVATE)
        setContent {
            MaterialTheme {
                var apiKey by remember { mutableStateOf(prefs.getString("cohere_key", "") ?: "") }
                var script by remember { mutableStateOf("") }
                var fileName by remember { mutableStateOf("No script selected") }
                var result by remember { mutableStateOf("") }
                var busy by remember { mutableStateOf(false) }
                var error by remember { mutableStateOf<String?>(null) }

                val picker = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri: Uri? ->
                    if (uri != null) {
                        contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                            script = it.readText()
                        }
                        fileName = uri.lastPathSegment ?: "script.txt"
                        result = ""
                        error = null
                    }
                }

                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("Blender AI Video", style = MaterialTheme.typography.headlineMedium)
                    Text("Turn a written script into a 30-second vertical 3D video.")
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it; prefs.edit().putString("cohere_key", it).apply() },
                        label = { Text("Cohere API key") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Button(onClick = { picker.launch(arrayOf("text/plain")) }) {
                        Text("Choose script.txt")
                    }
                    Text(fileName, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = script,
                        onValueChange = { script = it },
                        label = { Text("Script") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
                        minLines = 5
                    )
                    Button(
                        enabled = !busy && apiKey.isNotBlank() && script.isNotBlank(),
                        onClick = {
                            busy = true
                            error = null
                            result = ""
                            lifecycleScope.launch {
                                try {
                                    result = CohereScenePlanner(apiKey).analyze(script)
                                } catch (e: Exception) {
                                    error = e.message ?: "Scene analysis failed"
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (busy) "Analyzing script…" else "Analyze scenes with Cohere") }

                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (result.isNotBlank()) {
                        Text("Scene plan", style = MaterialTheme.typography.titleLarge)
                        SelectionContainer { Text(result) }
                        Text(
                            "Next stage: generate and render the scene plan with Filament, then export MP4.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}
