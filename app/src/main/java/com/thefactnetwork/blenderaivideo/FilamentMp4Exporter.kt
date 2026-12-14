package com.thefactnetwork.blenderaivideo

import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaExtractor
import android.media.MediaMuxer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.Surface
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Skybox
import com.google.android.filament.Viewport
import com.google.android.filament.Filament
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.MaterialProvider
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.io.File
import java.nio.ByteBuffer

/**
 * Offline Filament -> MediaCodec surface -> MP4 pipeline.
 * Renders the imported GLB, scene-timed animation/camera/lighting and an optional AAC voice track.
 */
object FilamentMp4Exporter {
    const val WIDTH = 720
    const val HEIGHT = 1280
    const val FPS = 30
    const val DURATION_SECONDS = 30
    private const val BIT_RATE = 6_000_000

    fun export(
        context: Context,
        modelPath: String,
        plan: ScenePlan,
        outputUri: Uri,
        audioPath: String? = null,
        onProgress: (Int) -> Unit
    ) {
        require(File(modelPath).isFile) { "Imported character file is no longer available." }
        require(plan.scenes.isNotEmpty() && plan.totalDurationSeconds == DURATION_SECONDS) {
            "The scene plan must be exactly 30 seconds."
        }
        val totalFrames = FPS * DURATION_SECONDS
        var codec: MediaCodec? = null
        var encoderSurface: Surface? = null
        var muxer: MediaMuxer? = null
        var descriptor: ParcelFileDescriptor? = null
        var engine: Engine? = null
        var renderer: Renderer? = null
        var swapChain: com.google.android.filament.SwapChain? = null
        var assetLoader: AssetLoader? = null
        var resourceLoader: ResourceLoader? = null
        var materialProvider: MaterialProvider? = null
        var asset: FilamentAsset? = null
        var scene: com.google.android.filament.Scene? = null
        var view: com.google.android.filament.View? = null
        var skybox: Skybox? = null
        var cameraEntity = 0
        var lightEntity = 0
        var muxerStarted = false
        var videoTrack = -1
        var audioTrack = -1
        var audioSamples: List<AudioSample> = emptyList()
        var outputEos = false

        try {
            Filament.init()
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, WIDTH, HEIGHT).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfoColorFormat.SURFACE)
                setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
                setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val activeCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec = activeCodec
            activeCodec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val activeEncoderSurface = activeCodec.createInputSurface()
            encoderSurface = activeEncoderSurface
            activeCodec.start()

            val activeDescriptor = context.contentResolver.openFileDescriptor(outputUri, "w")
                ?: throw IllegalStateException("Cannot open the selected MP4 destination.")
            descriptor = activeDescriptor
            val activeMuxer = MediaMuxer(activeDescriptor.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = activeMuxer
            if (audioPath != null) {
                audioSamples = readAacSamples(audioPath)
                val audioFormat = readAacFormat(audioPath)
                audioTrack = activeMuxer.addTrack(audioFormat)
            }

            val activeEngine = Engine.create()
            engine = activeEngine
            val activeRenderer = activeEngine.createRenderer()
            renderer = activeRenderer
            val activeScene = activeEngine.createScene()
            scene = activeScene
            val activeView = activeEngine.createView()
            view = activeView
            cameraEntity = EntityManager.get().create()
            val camera = activeEngine.createCamera(cameraEntity)
            camera.setExposure(16.0f, 1.0f / 125.0f, 100.0f)
            camera.setProjection(32.0, WIDTH.toDouble() / HEIGHT, 0.1, 1000.0, Camera.Fov.VERTICAL)
            camera.lookAt(0.0, 0.0, 4.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0)
            activeView.camera = camera
            activeView.scene = activeScene
            val activeSkybox = Skybox.Builder().color(0.055f, 0.065f, 0.09f, 1.0f).build(activeEngine)
            skybox = activeSkybox
            activeScene.setSkybox(activeSkybox)
            activeView.viewport = Viewport(0, 0, WIDTH, HEIGHT)
            activeView.renderQuality = activeView.renderQuality.apply { hdrColorBuffer = com.google.android.filament.View.QualityLevel.MEDIUM }

            lightEntity = EntityManager.get().create()
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(1.0f, 0.96f, 0.90f)
                .intensity(100_000.0f)
                .direction(0.0f, -1.0f, -0.4f)
                .castShadows(true)
                .build(activeEngine, lightEntity)
            activeScene.addEntity(lightEntity)

            val activeMaterialProvider = UbershaderProvider(activeEngine)
            materialProvider = activeMaterialProvider
            val activeAssetLoader = AssetLoader(activeEngine, activeMaterialProvider, EntityManager.get())
            assetLoader = activeAssetLoader
            val activeResourceLoader = ResourceLoader(activeEngine, true)
            resourceLoader = activeResourceLoader
            val bytes = File(modelPath).readBytes()
            require(bytes.size >= 12 && bytes.copyOfRange(0, 4).contentEquals(byteArrayOf(0x67, 0x6C, 0x54, 0x46))) {
                "The selected character is not a valid binary GLB."
            }
            val glbBuffer = ByteBuffer.allocateDirect(bytes.size).apply { put(bytes); flip() }
            val activeAsset = activeAssetLoader.createAsset(glbBuffer)
                ?: throw IllegalArgumentException("Filament could not load this GLB character.")
            asset = activeAsset
            activeResourceLoader.loadResources(activeAsset)
            activeAsset.releaseSourceData()
            activeScene.addEntities(activeAsset.entities)

            // Frame each model using its own glTF bounds, without changing its source asset.
            val bounds = activeAsset.boundingBox
            val center = bounds.center
            val half = bounds.halfExtent
            val verticalExtent = (half[1] * 2.0f).coerceAtLeast(0.1f)
            val distance = (verticalExtent / (2.0f * kotlin.math.tan(Math.toRadians(16.0)).toFloat())) * 1.25f
            camera.lookAt(
                center[0].toDouble(), (center[1] + verticalExtent * 0.04f).toDouble(), (center[2] + distance).toDouble(),
                center[0].toDouble(), center[1].toDouble(), center[2].toDouble(),
                0.0, 1.0, 0.0
            )

            val activeSwapChain = activeEngine.createSwapChain(activeEncoderSurface)
            swapChain = activeSwapChain
            val animator = activeAsset.instance.animator
            val lightManager = activeEngine.lightManager
            val clipCount = animator.animationCount
            val sceneEndFrames = IntArray(plan.scenes.size)
            var cumulativeSeconds = 0
            plan.scenes.forEachIndexed { index, item ->
                cumulativeSeconds += item.durationSeconds
                sceneEndFrames[index] = cumulativeSeconds * FPS
            }

            val info = MediaCodec.BufferInfo()
            fun drainEncoder(endOfStream: Boolean) {
                if (endOfStream) activeCodec.signalEndOfInputStream()
                val timeoutUs = if (endOfStream) 10_000L else 0L
                var idleLoops = 0
                while (!outputEos && idleLoops < if (endOfStream) 1500 else 1) {
                    val index = activeCodec.dequeueOutputBuffer(info, timeoutUs)
                    when {
                        index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            idleLoops++
                            if (!endOfStream) return
                        }
                        index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            check(!muxerStarted) { "Encoder changed its output format twice." }
                            videoTrack = activeMuxer.addTrack(activeCodec.outputFormat)
                            activeMuxer.start()
                            muxerStarted = true
                        }
                        index >= 0 -> {
                            val output = activeCodec.getOutputBuffer(index)
                            if (output != null && info.size > 0 && muxerStarted &&
                                (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                output.position(info.offset)
                                output.limit(info.offset + info.size)
                                activeMuxer.writeSampleData(videoTrack, output, info)
                            }
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputEos = true
                            activeCodec.releaseOutputBuffer(index, false)
                            idleLoops = 0
                        }
                    }
                }
                if (endOfStream) check(outputEos) { "Video encoder did not finish writing the MP4." }
            }

            var sceneIndex = 0
            var sceneStartFrame = 0
            val renderStartTimeNanos = System.nanoTime()
            for (frame in 0 until totalFrames) {
                val frameTimeNanos = renderStartTimeNanos + frame * 1_000_000_000L / FPS
                while (System.nanoTime() < frameTimeNanos) {
                    Thread.sleep(1L)
                }
                while (sceneIndex < sceneEndFrames.lastIndex && frame >= sceneEndFrames[sceneIndex]) {
                    sceneStartFrame = sceneEndFrames[sceneIndex]
                    sceneIndex++
                }
                val scenePlan = plan.scenes[sceneIndex]
                val sceneLocalSeconds = (frame - sceneStartFrame).toFloat() / FPS
                val sceneProgress = (sceneLocalSeconds / scenePlan.durationSeconds.coerceAtLeast(1)).coerceIn(0f, 1f)
                applySceneLook(
                    scenePlan,
                    sceneProgress,
                    center,
                    verticalExtent,
                    camera,
                    activeSkybox,
                    lightManager,
                    lightEntity
                )
                if (clipCount > 0) {
                    val clipIndex = sceneIndex % clipCount
                    val clipDuration = animator.getAnimationDuration(clipIndex).coerceAtLeast(0.001f)
                    val elapsed = ((frame - sceneStartFrame).toFloat() / FPS) % clipDuration
                    animator.applyAnimation(clipIndex, elapsed)
                    animator.updateBoneMatrices()
                }
                // Filament expects System.nanoTime() timebase here. If its frame pacer asks
                // us to skip, explicitly render anyway: this is an offline encoder surface.
                activeRenderer.beginFrame(activeSwapChain, frameTimeNanos)
                activeRenderer.render(activeView)
                activeRenderer.endFrame()
                drainEncoder(false)
                if (frame % FPS == 0 || frame == totalFrames - 1) {
                    onProgress(((frame + 1) * 100) / totalFrames)
                }
            }
            drainEncoder(true)
            if (audioTrack >= 0 && audioSamples.isNotEmpty()) {
                val audioInfo = MediaCodec.BufferInfo()
                audioSamples.forEach { sample ->
                    val buffer = ByteBuffer.wrap(sample.data)
                    audioInfo.set(0, sample.data.size, sample.presentationTimeUs, sample.flags)
                    activeMuxer.writeSampleData(audioTrack, buffer, audioInfo)
                }
            }
            check(muxerStarted) { "The encoder produced no MP4 video track." }
        } finally {
            try { swapChain?.let { engine?.destroySwapChain(it); engine?.flushAndWait() } } catch (_: Exception) {}
            try { asset?.let { assetLoader?.destroyAsset(it) } } catch (_: Exception) {}
            try { resourceLoader?.destroy() } catch (_: Exception) {}
            try { assetLoader?.destroy() } catch (_: Exception) {}
            try { materialProvider?.destroyMaterials(); materialProvider?.destroy() } catch (_: Exception) {}
            try { lightEntity.takeIf { it != 0 }?.let { engine?.destroyEntity(it); EntityManager.get().destroy(it) } } catch (_: Exception) {}
            try { cameraEntity.takeIf { it != 0 }?.let { engine?.destroyCameraComponent(it); EntityManager.get().destroy(it) } } catch (_: Exception) {}
            try { view?.let { engine?.destroyView(it) } } catch (_: Exception) {}
            try { skybox?.let { engine?.destroySkybox(it) } } catch (_: Exception) {}
            try { scene?.let { engine?.destroyScene(it) } } catch (_: Exception) {}
            try { renderer?.let { engine?.destroyRenderer(it) } } catch (_: Exception) {}
            try { engine?.destroy() } catch (_: Exception) {}
            try { if (codec != null) { codec!!.stop(); codec!!.release() } } catch (_: Exception) {}
            try { encoderSurface?.release() } catch (_: Exception) {}
            try { if (muxerStarted) muxer?.stop() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
            try { descriptor?.close() } catch (_: Exception) {}
        }
    }

    private data class AudioSample(
        val data: ByteArray,
        val presentationTimeUs: Long,
        val flags: Int
    )

    private fun readAacFormat(path: String): MediaFormat {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(path)
            val index = (0 until extractor.trackCount).firstOrNull { track ->
                extractor.getTrackFormat(track).getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC
            } ?: throw IllegalArgumentException("Voiceover must be an AAC .m4a/.aac file.")
            return extractor.getTrackFormat(index)
        } finally {
            extractor.release()
        }
    }

    private fun readAacSamples(path: String): List<AudioSample> {
        val extractor = MediaExtractor()
        val samples = ArrayList<AudioSample>()
        var totalBytes = 0L
        try {
            extractor.setDataSource(path)
            val track = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC
            } ?: throw IllegalArgumentException("Voiceover must be an AAC .m4a/.aac file.")
            extractor.selectTrack(track)
            val buffer = ByteBuffer.allocate(256 * 1024)
            while (true) {
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val timeUs = extractor.sampleTime
                if (timeUs >= DURATION_SECONDS * 1_000_000L) break
                require(size <= buffer.capacity()) { "An audio sample is too large to process." }
                totalBytes += size
                require(totalBytes <= 20L * 1024L * 1024L) { "Voiceover audio is too large (maximum 20 MB)." }
                val bytes = ByteArray(size)
                buffer.position(0)
                buffer.get(bytes, 0, size)
                samples.add(AudioSample(bytes, timeUs, extractor.sampleFlags))
                if (!extractor.advance()) break
            }
            require(samples.isNotEmpty()) { "The selected AAC voiceover contains no audio samples." }
            return samples
        } finally {
            extractor.release()
        }
    }

    private fun applySceneLook(
        scene: ScenePlanItem,
        progress: Float,
        center: FloatArray,
        height: Float,
        camera: Camera,
        skybox: Skybox,
        lights: LightManager,
        lightEntity: Int
    ) {
        val environment = scene.environment.lowercase()
        val lighting = scene.lighting.lowercase()
        val night = listOf("night", "dark", "रात", "अंधेरा").any(environment::contains) ||
            listOf("night", "dark", "रात", "अंधेरा").any(lighting::contains)
        val warm = listOf("sunset", "sunrise", "desert", "warm", "sun", "sunlight", "sunset", "sunrise", "sunset", "sunrise", "sunset", "sunrise", "sunset", "sunrise", "sunset", "sunrise", "सूरज", "धूप", "रेगिस्तान").any(environment::contains) ||
            listOf("warm", "golden", "sunset", "sunrise", "गर्म", "सुनहरी").any(lighting::contains)
        val forest = listOf("forest", "jungle", "garden", "wood", "पेड़", "जंगल", "वन", "बगीचा").any(environment::contains)
        val water = listOf("sea", "ocean", "river", "lake", "beach", "समुद्र", "नदी", "झील", "समुद्र तट").any(environment::contains)
        when {
            night -> skybox.setColor(0.012f, 0.018f, 0.055f, 1.0f)
            forest -> skybox.setColor(0.025f, 0.12f, 0.075f, 1.0f)
            water -> skybox.setColor(0.025f, 0.12f, 0.22f, 1.0f)
            warm -> skybox.setColor(0.28f, 0.105f, 0.035f, 1.0f)
            else -> skybox.setColor(0.16f, 0.20f, 0.28f, 1.0f)
        }
        when {
            night -> {
                lights.setColor(lightEntity, 0.58f, 0.68f, 1.0f)
                lights.setIntensity(lightEntity, 38_000.0f)
            }
            warm -> {
                lights.setColor(lightEntity, 1.0f, 0.72f, 0.43f)
                lights.setIntensity(lightEntity, 115_000.0f)
            }
            else -> {
                lights.setColor(lightEntity, 0.78f, 0.86f, 1.0f)
                lights.setIntensity(lightEntity, 92_000.0f)
            }
        }

        val cameraHint = scene.camera.lowercase()
        val close = listOf("close", "portrait", "face", "क्लोज", "चेहरा").any(cameraHint::contains)
        val wide = listOf("wide", "establish", "long", "वाइड", "दूर").any(cameraHint::contains)
        val low = listOf("low", "worm", "नीचे", "लो एंगल").any(cameraHint::contains)
        val baseDistance = if (wide) height * 3.1f else if (close) height * 1.75f else height * 2.35f
        val distance = baseDistance.coerceAtLeast(0.8f)
        val sway = kotlin.math.sin(progress * Math.PI.toFloat() * 2f) * if (wide) 0.12f else 0.055f
        val eyeY = center[1] + if (low) -height * 0.12f else height * if (close) 0.62f else 0.48f
        val targetY = center[1] + height * if (close) 0.68f else 0.48f
        camera.lookAt(
            (center[0] + sway).toDouble(),
            eyeY.toDouble(),
            (center[2] + distance).toDouble(),
            center[0].toDouble(),
            targetY.toDouble(),
            center[2].toDouble(),
            0.0, 1.0, 0.0
        )
    }

    private object MediaCodecInfoColorFormat {
        const val SURFACE = 0x7F000789
    }
}
