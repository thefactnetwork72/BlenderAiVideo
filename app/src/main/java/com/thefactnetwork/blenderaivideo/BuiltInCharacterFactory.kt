package com.thefactnetwork.blenderaivideo

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Offline stylized low-poly character library with embedded Idle, Walk and Talk clips. */
object BuiltInCharacterFactory {
    data class Preset(
        val name: String,
        val skin: FloatArray,
        val outfit: FloatArray,
        val hair: FloatArray,
        val trousers: FloatArray
    )

    val presets = listOf(
        Preset("Asha", floatArrayOf(0.72f,0.43f,0.29f,1f), floatArrayOf(0.42f,0.16f,0.28f,1f), floatArrayOf(0.08f,0.045f,0.025f,1f), floatArrayOf(0.16f,0.12f,0.12f,1f)),
        Preset("Meera", floatArrayOf(0.88f,0.65f,0.48f,1f), floatArrayOf(0.12f,0.36f,0.52f,1f), floatArrayOf(0.12f,0.07f,0.04f,1f), floatArrayOf(0.12f,0.12f,0.18f,1f)),
        Preset("Tara", floatArrayOf(0.55f,0.31f,0.20f,1f), floatArrayOf(0.50f,0.31f,0.12f,1f), floatArrayOf(0.035f,0.025f,0.02f,1f), floatArrayOf(0.22f,0.13f,0.08f,1f)),
        Preset("Riya", floatArrayOf(0.80f,0.56f,0.40f,1f), floatArrayOf(0.20f,0.42f,0.26f,1f), floatArrayOf(0.10f,0.055f,0.03f,1f), floatArrayOf(0.10f,0.10f,0.12f,1f)),
        Preset("Arjun", floatArrayOf(0.65f,0.39f,0.25f,1f), floatArrayOf(0.18f,0.30f,0.58f,1f), floatArrayOf(0.045f,0.035f,0.025f,1f), floatArrayOf(0.12f,0.14f,0.18f,1f)),
        Preset("Kabir", floatArrayOf(0.82f,0.59f,0.42f,1f), floatArrayOf(0.48f,0.22f,0.10f,1f), floatArrayOf(0.12f,0.08f,0.045f,1f), floatArrayOf(0.18f,0.16f,0.13f,1f)),
        Preset("Dev", floatArrayOf(0.48f,0.27f,0.18f,1f), floatArrayOf(0.20f,0.38f,0.36f,1f), floatArrayOf(0.025f,0.02f,0.018f,1f), floatArrayOf(0.10f,0.10f,0.10f,1f)),
        Preset("Ishan", floatArrayOf(0.90f,0.70f,0.55f,1f), floatArrayOf(0.36f,0.22f,0.48f,1f), floatArrayOf(0.16f,0.09f,0.04f,1f), floatArrayOf(0.12f,0.13f,0.20f,1f)),
        Preset("Naina", floatArrayOf(0.68f,0.40f,0.27f,1f), floatArrayOf(0.58f,0.24f,0.20f,1f), floatArrayOf(0.055f,0.035f,0.02f,1f), floatArrayOf(0.14f,0.11f,0.10f,1f)),
        Preset("Zoya", floatArrayOf(0.76f,0.52f,0.37f,1f), floatArrayOf(0.18f,0.28f,0.48f,1f), floatArrayOf(0.035f,0.025f,0.02f,1f), floatArrayOf(0.10f,0.10f,0.14f,1f))
    )

    private data class Part(val center: FloatArray, val size: FloatArray, val material: Int, val pivot: FloatArray? = null)

    fun create(context: Context, index: Int): File {
        val preset = presets[index.coerceIn(presets.indices)]
        val directory = File(context.filesDir, "built_in_characters").apply { mkdirs() }
        val output = File(directory, "character_${index}_animated_v2.glb")
        if (output.isFile && output.length() > 100) return output

        val parts = listOf(
            Part(floatArrayOf(0f, 0.62f, 0f), floatArrayOf(0.58f, 0.78f, 0.30f), 1), // torso
            Part(floatArrayOf(0f, 1.25f, 0f), floatArrayOf(0.40f, 0.43f, 0.36f), 0), // head
            Part(floatArrayOf(-0.39f, 0.62f, 0f), floatArrayOf(0.19f, 0.76f, 0.21f), 0, floatArrayOf(-0.39f, 0.98f, 0f)),
            Part(floatArrayOf(0.39f, 0.62f, 0f), floatArrayOf(0.19f, 0.76f, 0.21f), 0, floatArrayOf(0.39f, 0.98f, 0f)),
            Part(floatArrayOf(-0.17f, -0.18f, 0f), floatArrayOf(0.23f, 0.82f, 0.25f), 3, floatArrayOf(-0.17f, 0.20f, 0f)),
            Part(floatArrayOf(0.17f, -0.18f, 0f), floatArrayOf(0.23f, 0.82f, 0.25f), 3, floatArrayOf(0.17f, 0.20f, 0f)),
            Part(floatArrayOf(0f, 1.48f, -0.015f), floatArrayOf(0.43f, 0.16f, 0.39f), 2),
            Part(floatArrayOf(0f, -0.64f, 0.09f), floatArrayOf(0.58f, 0.18f, 0.38f), 3),
            Part(floatArrayOf(-0.09f, 1.29f, 0.187f), floatArrayOf(0.055f, 0.045f, 0.025f), 2), // left eye
            Part(floatArrayOf(0.09f, 1.29f, 0.187f), floatArrayOf(0.055f, 0.045f, 0.025f), 2), // right eye
            Part(floatArrayOf(0f, 1.17f, 0.187f), floatArrayOf(0.105f, 0.025f, 0.025f), 2) // mouth
        )
        val materials = listOf(preset.skin, preset.outfit, preset.hair, preset.trousers)
        val binary = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN)
        val bufferViews = JSONArray()
        val accessors = JSONArray()
        val meshes = JSONArray()
        val nodes = JSONArray()

        fun align4() { while (binary.position() % 4 != 0) binary.put(0) }
        parts.forEachIndexed { partIndex, part ->
            val x = part.size[0] / 2f; val y = part.size[1] / 2f; val z = part.size[2] / 2f
            val pivot = part.pivot ?: part.center
            val cx = part.center[0] - pivot[0]; val cy = part.center[1] - pivot[1]; val cz = part.center[2] - pivot[2]
            val vertices = floatArrayOf(
                cx-x,cy-y,cz+z, cx+x,cy-y,cz+z, cx+x,cy+y,cz+z, cx-x,cy+y,cz+z,
                cx+x,cy-y,cz-z, cx-x,cy-y,cz-z, cx-x,cy+y,cz-z, cx+x,cy+y,cz-z,
                cx-x,cy-y,cz-z, cx-x,cy-y,cz+z, cx-x,cy+y,cz+z, cx-x,cy+y,cz-z,
                cx+x,cy-y,cz+z, cx+x,cy-y,cz-z, cx+x,cy+y,cz-z, cx+x,cy+y,cz+z,
                cx-x,cy+y,cz+z, cx+x,cy+y,cz+z, cx+x,cy+y,cz-z, cx-x,cy+y,cz-z,
                cx-x,cy-y,cz-z, cx+x,cy-y,cz-z, cx+x,cy-y,cz+z, cx-x,cy-y,cz+z
            )
            val min = floatArrayOf(cx-x, cy-y, cz-z)
            val max = floatArrayOf(cx+x, cy+y, cz+z)
            align4()
            val positionOffset = binary.position()
            vertices.forEach(binary::putFloat)
            val positionLength = binary.position() - positionOffset
            val positionView = bufferViews.length()
            bufferViews.put(JSONObject().put("buffer",0).put("byteOffset",positionOffset).put("byteLength",positionLength).put("target",34962))
            val positionAccessor = accessors.length()
            accessors.put(JSONObject().put("bufferView",positionView).put("componentType",5126).put("count",24).put("type","VEC3").put("min",JSONArray(min.toList())).put("max",JSONArray(max.toList())))

            val indices = intArrayOf(
                0,1,2,0,2,3, 4,5,6,4,6,7, 8,9,10,8,10,11,
                12,13,14,12,14,15, 16,17,18,16,18,19, 20,21,22,20,22,23
            )
            align4()
            val indexOffset = binary.position()
            indices.forEach { binary.putShort(it.toShort()) }
            val indexLength = binary.position() - indexOffset
            val indexView = bufferViews.length()
            bufferViews.put(JSONObject().put("buffer",0).put("byteOffset",indexOffset).put("byteLength",indexLength).put("target",34963))
            val indexAccessor = accessors.length()
            accessors.put(JSONObject().put("bufferView",indexView).put("componentType",5123).put("count",36).put("type","SCALAR"))
            val primitive = JSONObject()
                .put("attributes", JSONObject().put("POSITION",positionAccessor))
                .put("indices",indexAccessor)
                .put("material",part.material)
                .put("mode",4)
            meshes.put(JSONObject().put("name","Part_$partIndex").put("primitives",JSONArray().put(primitive)))
            nodes.put(JSONObject().put("name","CharacterPart_$partIndex").put("mesh",partIndex).put("translation",JSONArray(pivot.toList())))
        }
        val materialJson = JSONArray()
        materials.forEachIndexed { i, color ->
            materialJson.put(JSONObject().put("name", listOf("Skin","Outfit","Hair","Lower clothing")[i])
                .put("pbrMetallicRoughness", JSONObject()
                    .put("baseColorFactor", JSONArray(color.toList()))
                    .put("metallicFactor",0.0).put("roughnessFactor",0.82)))
        }

        // Embed three small glTF animation clips. The built-in models use rigid-part
        // pivots, so these clips animate limbs/head without a weighted skin mesh.
        fun addAnimationAccessor(values: FloatArray, count: Int, type: String, min: FloatArray? = null, max: FloatArray? = null): Int {
            align4()
            val offset = binary.position()
            values.forEach(binary::putFloat)
            val viewIndex = bufferViews.length()
            bufferViews.put(JSONObject().put("buffer",0).put("byteOffset",offset)
                .put("byteLength",binary.position()-offset))
            val accessor = JSONObject().put("bufferView",viewIndex).put("componentType",5126)
                .put("count",count).put("type",type)
            if (min != null) accessor.put("min",JSONArray(min.toList()))
            if (max != null) accessor.put("max",JSONArray(max.toList()))
            val index = accessors.length()
            accessors.put(accessor)
            return index
        }
        val keyTimes = floatArrayOf(0f,0.5f,1f,1.5f,2f)
        val timeAccessor = addAnimationAccessor(keyTimes,keyTimes.size,"SCALAR",floatArrayOf(0f),floatArrayOf(2f))
        fun rotationAccessor(amplitude: Float, phase: Float): Int {
            val values = FloatArray(keyTimes.size*4)
            keyTimes.forEachIndexed { i, time ->
                val angle = kotlin.math.sin((time / 2f * (Math.PI * 2.0)).toFloat() + phase) * amplitude
                val half = angle / 2f
                values[i*4] = 0f
                values[i*4+1] = 0f
                values[i*4+2] = kotlin.math.sin(half)
                values[i*4+3] = kotlin.math.cos(half)
            }
            return addAnimationAccessor(values,keyTimes.size,"VEC4")
        }
        fun makeClip(name: String, motions: List<Triple<Int,Float,Float>>): JSONObject {
            val samplers = JSONArray()
            val channels = JSONArray()
            motions.forEach { (nodeIndex, amplitude, phase) ->
                val samplerIndex = samplers.length()
                samplers.put(JSONObject().put("input",timeAccessor)
                    .put("output",rotationAccessor(amplitude,phase)).put("interpolation","LINEAR"))
                channels.put(JSONObject().put("sampler",samplerIndex)
                    .put("target",JSONObject().put("node",nodeIndex).put("path","rotation")))
            }
            return JSONObject().put("name",name).put("samplers",samplers).put("channels",channels)
        }
        val idleClip = makeClip("Idle", listOf(
            Triple(2,0.025f,0f), Triple(3,0.025f,Math.PI.toFloat()),
            Triple(1,0.018f,0.5f)
        ))
        val walkClip = makeClip("Walk", listOf(
            Triple(2,0.48f,0f), Triple(3,0.48f,Math.PI.toFloat()),
            Triple(4,0.58f,Math.PI.toFloat()), Triple(5,0.58f,0f)
        ))
        val talkClip = makeClip("Talk", listOf(
            Triple(1,0.11f,0f), Triple(2,0.22f,0f),
            Triple(3,0.30f,1.1f)
        ))
        // The small mouth mesh opens/closes while the Talk clip plays.
        val mouthScale = FloatArray(keyTimes.size * 3)
        keyTimes.forEachIndexed { i, time ->
            val open = (kotlin.math.sin((time * Math.PI * 2.0).toFloat()) + 1f) / 2f
            mouthScale[i*3] = 1f
            mouthScale[i*3+1] = 1f + open * 2.8f
            mouthScale[i*3+2] = 1f
        }
        val mouthScaleAccessor = addAnimationAccessor(mouthScale,keyTimes.size,"VEC3")
        val talkSamplers = talkClip.getJSONArray("samplers")
        val mouthSamplerIndex = talkSamplers.length()
        talkSamplers.put(JSONObject().put("input",timeAccessor)
            .put("output",mouthScaleAccessor).put("interpolation","LINEAR"))
        talkClip.getJSONArray("channels").put(JSONObject().put("sampler",mouthSamplerIndex)
            .put("target",JSONObject().put("node",10).put("path","scale")))

        align4()
        val binaryBytes = ByteArray(binary.position()).also { binary.position(0); binary.get(it) }
        val root = JSONObject()
            .put("asset",JSONObject().put("version","2.0").put("generator","BlenderAiVideo Offline Character Library"))
            .put("scene",0)
            .put("scenes",JSONArray().put(JSONObject().put("nodes",JSONArray((0 until parts.size).toList()))))
            .put("nodes",nodes).put("meshes",meshes).put("materials",materialJson)
            .put("animations",JSONArray().put(idleClip).put(walkClip).put(talkClip))
            .put("buffers",JSONArray().put(JSONObject().put("byteLength",binaryBytes.size)))
            .put("bufferViews",bufferViews).put("accessors",accessors)

        val jsonBytesRaw = root.toString().toByteArray(Charsets.UTF_8)
        val jsonLength = (jsonBytesRaw.size + 3) and 3.inv()
        val binLength = (binaryBytes.size + 3) and 3.inv()
        val totalLength = 12 + 8 + jsonLength + 8 + binLength
        val glb = ByteBuffer.allocate(totalLength).order(ByteOrder.LITTLE_ENDIAN)
        glb.putInt(0x46546C67); glb.putInt(2); glb.putInt(totalLength)
        glb.putInt(jsonLength); glb.putInt(0x4E4F534A)
        glb.put(jsonBytesRaw); repeat(jsonLength - jsonBytesRaw.size) { glb.put(0x20) }
        glb.putInt(binLength); glb.putInt(0x004E4942)
        glb.put(binaryBytes); repeat(binLength - binaryBytes.size) { glb.put(0) }
        output.writeBytes(glb.array())
        return output
    }
}
