package com.thefactnetwork.blenderaivideo

import android.content.Context
import android.graphics.Color
import android.view.Choreographer
import android.view.SurfaceView
import com.google.android.filament.Filament
import com.google.android.filament.utils.ModelViewer
import java.io.File
import java.nio.ByteBuffer

/**
 * Small lifecycle-aware Filament GLB preview surface.
 * ModelViewer owns the Filament engine and destroys it when the surface detaches.
 */
class FilamentModelSurfaceView(context: Context) : SurfaceView(context) {
    private var modelViewer: ModelViewer? = null
    private var requestedFile: String? = null
    private var loadingFile: String? = null
    private var loadedFile: String? = null
    private var framePosted = false
    private var selectedAnimationIndex = 0
    private var animationStartTimeNanos = 0L
    var onAnimationsChanged: ((List<String>) -> Unit)? = null

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            val viewer = modelViewer ?: return
            viewer.animator?.let { animator ->
                if (animator.animationCount > 0) {
                    val index = selectedAnimationIndex.coerceIn(0, animator.animationCount - 1)
                    val duration = animator.getAnimationDuration(index).coerceAtLeast(0.001f)
                    if (animationStartTimeNanos == 0L) animationStartTimeNanos = frameTimeNanos
                    val elapsed = ((frameTimeNanos - animationStartTimeNanos).coerceAtLeast(0L) / 1_000_000_000f) % duration
                    animator.applyAnimation(index, elapsed)
                    animator.updateBoneMatrices()
                }
            }
            // A SurfaceView can be attached before Android has created its native surface.
            // Never ask Filament to render against an unavailable swap chain.
            if (holder.surface.isValid) {
                try {
                    viewer.render(frameTimeNanos)
                } catch (error: Exception) {
                    android.util.Log.e("FilamentPreview", "Preview frame failed", error)
                }
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    init {
        setBackgroundColor(Color.rgb(18, 20, 26))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (modelViewer == null) {
            Filament.init()
            modelViewer = ModelViewer(this)
            setOnTouchListener(modelViewer)
        }
        if (!framePosted) {
            framePosted = true
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
        requestedFile?.let { loadModel(it) }
    }

    fun loadModel(path: String) {
        if (loadingFile == path || loadedFile == path) return
        requestedFile = path
        if (modelViewer == null) return
        loadingFile = path
        Thread {
            try {
                val bytes = File(path).readBytes()
                require(bytes.size >= 12) { "GLB file is too small." }
                val header = bytes.copyOfRange(0, 4)
                require(header.contentEquals(byteArrayOf(0x67, 0x6C, 0x54, 0x46))) {
                    "Invalid GLB header."
                }
                val buffer = ByteBuffer.allocateDirect(bytes.size)
                buffer.put(bytes)
                buffer.flip()
                post {
                    val activeViewer = modelViewer
                    if (activeViewer == null) {
                        loadingFile = null
                        return@post
                    }
                    try {
                        activeViewer.loadModelGlb(buffer)
                        activeViewer.transformToUnitCube()
                        loadedFile = path
                        val animator = activeViewer.animator
                        val names = animator?.let { current ->
                            List(current.animationCount) { index ->
                                current.getAnimationName(index).ifBlank { "Animation ${index + 1}" }
                            }
                        }.orEmpty()
                        selectedAnimationIndex = 0
                        animationStartTimeNanos = 0L
                        onAnimationsChanged?.invoke(names)
                    } catch (error: Exception) {
                        requestedFile = null
                        loadedFile = null
                        android.util.Log.e("FilamentPreview", "Could not load GLB", error)
                    } finally {
                        loadingFile = null
                    }
                }
            } catch (error: Exception) {
                post {
                    requestedFile = null
                    loadedFile = null
                    loadingFile = null
                }
                android.util.Log.e("FilamentPreview", "Could not read GLB file", error)
            }
        }.start()
    }

    fun selectAnimation(index: Int) {
        val viewer = modelViewer ?: return
        val count = viewer.animator?.animationCount ?: 0
        if (index in 0 until count) {
            selectedAnimationIndex = index
            animationStartTimeNanos = 0L
        }
    }

    override fun onDetachedFromWindow() {
        if (framePosted) {
            Choreographer.getInstance().removeFrameCallback(frameCallback)
            framePosted = false
        }
        setOnTouchListener(null)
        loadedFile = null
        // ModelViewer 1.56 releases its Filament engine from its own detach listener.
        modelViewer = null
        super.onDetachedFromWindow()
    }
}
