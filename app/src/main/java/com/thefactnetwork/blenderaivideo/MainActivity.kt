package com.thefactnetwork.blenderaivideo

import android.net.Uri
import java.io.File
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var script by remember { mutableStateOf("") }
                var fileName by remember { mutableStateOf("No script selected") }
                var modelPath by remember { mutableStateOf<String?>(null) }
                var previewEnabled by remember { mutableStateOf(false) }
                var modelName by remember { mutableStateOf<String?>(null) }
                var selectedBuiltInCharacter by remember { mutableIntStateOf(0) }
                var characterMenuExpanded by remember { mutableStateOf(false) }
                var voiceoverPath by remember { mutableStateOf<String?>(null) }
                var voiceoverName by remember { mutableStateOf<String?>(null) }
                var plan by remember { mutableStateOf<ScenePlan?>(null) }
                var error by remember { mutableStateOf<String?>(null) }
                var status by remember { mutableStateOf<String?>(null) }
                var animationNames by remember { mutableStateOf(emptyList<String>()) }
                var selectedAnimationIndex by remember { mutableIntStateOf(0) }
                var animationMenuExpanded by remember { mutableStateOf(false) }
                var filamentSurface by remember { mutableStateOf<FilamentModelSurfaceView?>(null) }
                var timelineJob by remember { mutableStateOf<Job?>(null) }
                var currentSceneIndex by remember { mutableIntStateOf(-1) }
                var videoGenerating by remember { mutableStateOf(false) }
                var videoProgress by remember { mutableIntStateOf(0) }
                var renderServerUrl by remember { mutableStateOf("") }
                var renderApiKey by remember { mutableStateOf("") }
                var onlineGenerating by remember { mutableStateOf(false) }
                var onlineProgress by remember { mutableIntStateOf(0) }
                val timelineScope = rememberCoroutineScope()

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

                val glbPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
                    if (uri != null) try {
                        val destination = File(cacheDir, "story_character_" + System.currentTimeMillis() + ".glb")
                        contentResolver.openInputStream(uri)?.use { input ->
                            destination.outputStream().use { output -> input.copyTo(output) }
                        } ?: throw IllegalStateException("Could not open the selected GLB.")
                        require(destination.length() in 12..(100L * 1024L * 1024L)) {
                            "GLB must be between 12 bytes and 100 MB."
                        }
                        val header = ByteArray(4)
                        destination.inputStream().use { input -> require(input.read(header) == 4) { "GLB header is incomplete." } }
                        require(header.contentEquals(byteArrayOf(0x67, 0x6C, 0x54, 0x46))) {
                            "Invalid GLB file. Choose a binary .glb model."
                        }
                        modelPath = destination.absolutePath
                        previewEnabled = false
                        modelName = uri.lastPathSegment ?: "character.glb"
                        status = "GLB imported. Filament preview is ready."
                        error = null
                    } catch (e: Exception) {
                        modelPath = null
                        modelName = null
                        error = e.message ?: "Could not import GLB."
                    }
                }
                val voiceoverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
                    if (uri != null) try {
                        val destination = File(cacheDir, "voiceover_" + System.currentTimeMillis() + ".m4a")
                        contentResolver.openInputStream(uri)?.use { input ->
                            destination.outputStream().use { output -> input.copyTo(output) }
                        } ?: throw IllegalStateException("Could not open the selected voiceover.")
                        require(destination.length() in 16..(20L * 1024L * 1024L)) {
                            "AAC voiceover must be between 16 bytes and 20 MB."
                        }
                        voiceoverPath = destination.absolutePath
                        voiceoverName = uri.lastPathSegment ?: "voiceover.m4a"
                        status = "AAC voiceover selected. It will be included in the MP4."
                        error = null
                    } catch (e: Exception) {
                        voiceoverPath = null
                        voiceoverName = null
                        error = e.message ?: "Could not import voiceover audio."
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

                val videoExportLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("video/mp4")
                ) { uri: Uri? ->
                    if (uri != null) {
                        val currentPlan = plan
                        val currentModelPath = modelPath
                        if (currentPlan == null || currentModelPath == null) {
                            error = "Generate scenes and choose one of the built-in characters before exporting."
                        } else {
                            timelineJob?.cancel()
                            videoGenerating = true
                            videoProgress = 0
                            error = null
                            status = "Preparing native 720p video export…"
                            timelineScope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        FilamentMp4Exporter.export(
                                            this@MainActivity,
                                            currentModelPath,
                                            currentPlan,
                                            uri,
                                            audioPath = voiceoverPath
                                        ) { progress ->
                                            runOnUiThread { videoProgress = progress }
                                        }
                                    }
                                    status = if (voiceoverPath == null) {
                                        "MP4 video exported successfully (720p, 9:16, 30 fps, no voiceover)."
                                    } else {
                                        "MP4 video with AAC voiceover exported successfully."
                                    }
                                } catch (e: Exception) {
                                    error = e.message ?: "MP4 export failed."
                                } finally {
                                    videoGenerating = false
                                }
                            }
                        }
                    }
                }

                val onlineVideoExportLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("video/mp4")
                ) { uri: Uri? ->
                    if (uri != null) {
                        val currentPlan = plan
                        if (currentPlan == null) {
                            error = "Generate scenes first."
                        } else {
                            onlineGenerating = true
                            onlineProgress = 0
                            error = null
                            status = "Sending scene plan to online Blender server…"
                            timelineScope.launch {
                                try {
                                    CloudBlenderClient.renderToUri(
                                        renderServerUrl,
                                        renderApiKey,
                                        currentPlan,
                                        contentResolver,
                                        uri
                                    ) { progress, message ->
                                        runOnUiThread {
                                            onlineProgress = progress
                                            status = message
                                        }
                                    }
                                    status = "Online Blender MP4 saved (720p, 9:16, 30 fps)."
                                } catch (e: Exception) {
                                    error = e.message ?: "Online Blender render failed."
                                } finally {
                                    onlineGenerating = false
                                }
                            }
                        }
                    }
                }

                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("Story to 3D Video", style = MaterialTheme.typography.headlineMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(onClick = {}, label = { Text("Offline Preview") })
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
                    Text("Built-in 3D Characters", style = MaterialTheme.typography.titleMedium)
                    Text("10 offline characters include Idle, Walk and Talk animation clips. No model download or import is needed.",
                        style = MaterialTheme.typography.bodySmall)
                    Box(Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { characterMenuExpanded = true },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Character: ${BuiltInCharacterFactory.presets[selectedBuiltInCharacter].name}") }
                        DropdownMenu(
                            expanded = characterMenuExpanded,
                            onDismissRequest = { characterMenuExpanded = false }
                        ) {
                            BuiltInCharacterFactory.presets.forEachIndexed { index, preset ->
                                DropdownMenuItem(
                                    text = { Text(preset.name) },
                                    onClick = {
                                        selectedBuiltInCharacter = index
                                        characterMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    Button(
                        onClick = {
                            timelineJob?.cancel()
                            status = "Preparing ${BuiltInCharacterFactory.presets[selectedBuiltInCharacter].name} offline…"
                            error = null
                            timelineScope.launch {
                                try {
                                    val selected = selectedBuiltInCharacter
                                    val file = withContext(Dispatchers.IO) {
                                        BuiltInCharacterFactory.create(this@MainActivity, selected)
                                    }
                                    modelPath = file.absolutePath
                                    previewEnabled = false
                                    modelName = "${BuiltInCharacterFactory.presets[selected].name} (Built-in)"
                                    animationNames = emptyList()
                                    selectedAnimationIndex = 0
                                    status = "Built-in character ready. No import or internet required."
                                } catch (e: Exception) {
                                    error = e.message ?: "Could not prepare built-in character."
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Use Selected Character") }
                    OutlinedButton(
                        onClick = { glbPicker.launch(arrayOf("model/gltf-binary", "application/octet-stream", "*/*")) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Or import your own GLB (optional)") }
                    Text(modelName ?: "No character selected yet", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(
                        onClick = { voiceoverPicker.launch(arrayOf("audio/mp4", "audio/aac", "audio/x-aac", "audio/*")) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (voiceoverName == null) "Import Voiceover Audio (AAC / M4A)" else "Change Voiceover Audio") }
                    Text(
                        voiceoverName ?: "Optional: add an AAC/M4A voiceover track (up to 30 seconds).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Live 3D Preview", style = MaterialTheme.typography.titleMedium)
                            if (modelPath == null) {
                                Box(
                                    Modifier.fillMaxWidth().height(220.dp),
                                    contentAlignment = androidx.compose.ui.Alignment.Center
                                ) {
                                    Text("Select a character first. Preview starts separately.")
                                }
                            } else if (!previewEnabled) {
                                Column(
                                    Modifier.fillMaxWidth().height(220.dp),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
                                ) {
                                    Text("Character is ready. 3D rendering has not started yet.",
                                        style = MaterialTheme.typography.bodyMedium)
                                    Spacer(Modifier.height(10.dp))
                                    Button(onClick = { previewEnabled = true }) {
                                        Text("Load 3D Preview")
                                    }
                                }
                            } else {
                                Column {
                                    AndroidView(
                                    factory = { context ->
                                        FilamentModelSurfaceView(context).also { surface ->
                                            filamentSurface = surface
                                            surface.onAnimationsChanged = { names ->
                                                animationNames = names
                                                selectedAnimationIndex = 0
                                            }
                                            modelPath?.let(surface::loadModel)
                                        }
                                    },
                                    update = { surface ->
                                        filamentSurface = surface
                                        surface.onAnimationsChanged = { names ->
                                            animationNames = names
                                            selectedAnimationIndex = 0
                                        }
                                        modelPath?.let(surface::loadModel)
                                    },
                                    onRelease = { surface ->
                                        if (filamentSurface === surface) filamentSurface = null
                                    },
                                    modifier = Modifier.fillMaxWidth().height(320.dp)
                                    )
                                    TextButton(onClick = {
                                        previewEnabled = false
                                        filamentSurface = null
                                        animationNames = emptyList()
                                    }) { Text("Unload 3D Preview") }
                                }
                            }
                            if (animationNames.isNotEmpty()) {
                                Box {
                                    OutlinedButton(onClick = { animationMenuExpanded = true }) {
                                        Text("Animation: ${animationNames.getOrElse(selectedAnimationIndex) { animationNames.first() }}")
                                    }
                                    DropdownMenu(
                                        expanded = animationMenuExpanded,
                                        onDismissRequest = { animationMenuExpanded = false }
                                    ) {
                                        animationNames.forEachIndexed { index, name ->
                                            DropdownMenuItem(
                                                text = { Text(name) },
                                                onClick = {
                                                    selectedAnimationIndex = index
                                                    filamentSurface?.selectAnimation(index)
                                                    animationMenuExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            } else if (modelName != null) {
                                Text("This GLB has no embedded animation clips.", style = MaterialTheme.typography.bodySmall)
                            }
                            Text("Drag to orbit • Pinch to zoom", style = MaterialTheme.typography.bodySmall)
                        }
                    }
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
                        Text("Scene Timeline Preview", style = MaterialTheme.typography.titleMedium)
                        if (currentSceneIndex >= 0) {
                            Text(
                                "Playing scene ${currentSceneIndex + 1}/${scenePlan.scenes.size}: ${scenePlan.scenes[currentSceneIndex].durationSeconds}s",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Text("Preview the complete ${scenePlan.totalDurationSeconds}-second scene sequence.")
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = timelineJob?.isActive != true,
                                onClick = {
                                    if (scenePlan.scenes.isEmpty()) return@Button
                                    timelineJob = timelineScope.launch {
                                        try {
                                            for ((index, scene) in scenePlan.scenes.withIndex()) {
                                                currentSceneIndex = index
                                                if (animationNames.isNotEmpty()) {
                                                    filamentSurface?.selectAnimation(index % animationNames.size)
                                                    selectedAnimationIndex = index % animationNames.size
                                                }
                                                delay(scene.durationSeconds * 1000L)
                                            }
                                        } finally {
                                            currentSceneIndex = -1
                                            timelineJob = null
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Play Timeline") }
                            OutlinedButton(
                                enabled = timelineJob?.isActive == true,
                                onClick = {
                                    timelineJob?.cancel()
                                    timelineJob = null
                                    currentSceneIndex = -1
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Stop") }
                        }
                        Button(
                            enabled = modelPath != null && !videoGenerating,
                            onClick = {
                                val safeName = scenePlan.title.replace(Regex("[^A-Za-z0-9_-]+"), "_")
                                    .trim('_').take(48).ifBlank { "story_video" }
                                videoExportLauncher.launch("$safeName.mp4")
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (videoGenerating) "Rendering video… $videoProgress%" else "Export MP4 (720p • 9:16)")
                        }
                        if (videoGenerating) {
                            LinearProgressIndicator(
                                progress = { videoProgress / 100f },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Text(
                            "Exports a 30-second 720p vertical MP4 with scene-timed animation, environment color, lighting and camera motion. Optional AAC/M4A voiceover is muxed into the video. Backgrounds are color-based, not full 3D environment assets; no automatic speech generation is included.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )

                        Card(Modifier.fillMaxWidth()) {
                            Column(
                                Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Hybrid Online Blender Render", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Use an Oracle Cloud Always Free ARM server for remote Blender CPU rendering. Scene planning and Filament preview stay offline on this phone.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                OutlinedTextField(
                                    value = renderServerUrl,
                                    onValueChange = { renderServerUrl = it.trim(); error = null },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    label = { Text("Oracle render server HTTPS URL") },
                                    placeholder = { Text("https://your-domain.example") }
                                )
                                OutlinedTextField(
                                    value = renderApiKey,
                                    onValueChange = { renderApiKey = it; error = null },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    label = { Text("Oracle server API key") }
                                )
                                Button(
                                    enabled = !onlineGenerating && scenePlan.scenes.isNotEmpty() && renderServerUrl.isNotBlank(),
                                    onClick = {
                                        val safeName = scenePlan.title.replace(Regex("[^A-Za-z0-9_-]+"), "_")
                                            .trim('_').take(48).ifBlank { "blender_story_video" }
                                        onlineVideoExportLauncher.launch("${safeName}_online.mp4")
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (onlineGenerating) "Blender Rendering… $onlineProgress%" else "Render with Online Blender")
                                }
                                if (onlineGenerating) {
                                    LinearProgressIndicator(
                                        progress = { onlineProgress / 100f },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                Text(
                                    "First create an Oracle Cloud Always Free Ampere A1 VM (2 OCPU / 12 GB RAM), then follow backend/ORACLE_FREE_TIER.md. Add a domain with HTTPS and paste the generated API key here. CPU rendering is slower than GPU; no paid resources are required. Keep the VM within Always Free limits.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
