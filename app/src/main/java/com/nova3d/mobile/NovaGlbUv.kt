package com.nova3d.mobile

import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Applies a non-destructive affine UV transform to every supported TEXCOORD_0 accessor in a GLB. */
internal fun transformGlbUv0(
    glbBytes: ByteArray,
    scaleU: Float,
    scaleV: Float,
    offsetU: Float,
    offsetV: Float
): ByteArray {
    require(listOf(scaleU, scaleV, offsetU, offsetV).all { it.isFinite() }) { "UV transform values must be finite." }
    require(glbBytes.size >= 20) { "GLB file is too small." }
    val input = ByteBuffer.wrap(glbBytes).order(ByteOrder.LITTLE_ENDIAN)
    require(input.int == 0x46546C67 && input.int == 2) { "Only binary GLB 2.0 is supported." }
    require(input.int == glbBytes.size) { "GLB length header does not match the file size." }
    var root: JSONObject? = null
    var binary = ByteArray(0)
    while (input.remaining() >= 8) {
        val length = input.int
        val type = input.int
        require(length >= 0 && length <= input.remaining()) { "GLB chunk length is invalid." }
        val chunk = ByteArray(length)
        input.get(chunk)
        when (type) {
            0x4E4F534A -> root = JSONObject(String(chunk, Charsets.UTF_8).trimEnd(' ', '\u0000'))
            0x004E4942 -> binary = chunk
        }
    }
    val json = root ?: error("GLB JSON chunk is missing.")
    val views = json.optJSONArray("bufferViews") ?: error("GLB has no buffer views.")
    val accessors = json.optJSONArray("accessors") ?: error("GLB has no accessors.")
    val meshes = json.optJSONArray("meshes") ?: error("GLB has no meshes.")
    val touched = linkedSetOf<Int>()
    for (meshIndex in 0 until meshes.length()) {
        val primitives = meshes.getJSONObject(meshIndex).optJSONArray("primitives") ?: continue
        for (primitiveIndex in 0 until primitives.length()) {
            val attributes = primitives.getJSONObject(primitiveIndex).optJSONObject("attributes") ?: continue
            val accessorIndex = attributes.optInt("TEXCOORD_0", -1)
            if (accessorIndex < 0 || !touched.add(accessorIndex)) continue
            require(accessorIndex < accessors.length()) { "UV accessor index is invalid." }
            val accessor = accessors.getJSONObject(accessorIndex)
            require(accessor.optInt("componentType", -1) == 5126 && accessor.optString("type") == "VEC2") {
                "UV editing currently supports FLOAT VEC2 accessors only."
            }
            require(!accessor.has("sparse")) { "Sparse UV accessors are not supported yet." }
            val viewIndex = accessor.optInt("bufferView", -1)
            require(viewIndex in 0 until views.length()) { "UV accessor has no valid buffer view." }
            val view = views.getJSONObject(viewIndex)
            require(view.optInt("buffer", 0) == 0) { "Only the embedded GLB binary buffer is supported." }
            val stride = view.optInt("byteStride", 8)
            require(stride >= 8) { "UV buffer stride is invalid." }
            val start = view.optInt("byteOffset", 0) + accessor.optInt("byteOffset", 0)
            val count = accessor.optInt("count", 0)
            val viewStart = view.optInt("byteOffset", 0)
            val viewEnd = viewStart.toLong() + view.optInt("byteLength", 0).toLong()
            val dataEnd = start.toLong() + (count - 1L) * stride + 8L
            require(start >= viewStart && count > 0 && dataEnd <= viewEnd && dataEnd <= binary.size) {
                "UV accessor data exceeds its GLB buffer view."
            }
            val data = ByteBuffer.wrap(binary).order(ByteOrder.LITTLE_ENDIAN)
            repeat(count) { vertex ->
                val at = start + vertex * stride
                data.putFloat(at, data.getFloat(at) * scaleU + offsetU)
                data.putFloat(at + 4, data.getFloat(at + 4) * scaleV + offsetV)
            }
        }
    }
    require(touched.isNotEmpty()) { "Imported GLB has no editable TEXCOORD_0 UV data." }
    val raw = json.toString().toByteArray(Charsets.UTF_8)
    val jsonSize = (raw.size + 3) / 4 * 4
    val jsonChunk = ByteArray(jsonSize) { 0x20.toByte() }
    System.arraycopy(raw, 0, jsonChunk, 0, raw.size)
    val binSize = (binary.size + 3) / 4 * 4
    val binChunk = ByteArray(binSize)
    System.arraycopy(binary, 0, binChunk, 0, binary.size)
    val total = 12 + 8 + jsonChunk.size + 8 + binChunk.size
    return ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN).apply {
        putInt(0x46546C67).putInt(2).putInt(total)
        putInt(jsonChunk.size).putInt(0x4E4F534A).put(jsonChunk)
        putInt(binChunk.size).putInt(0x004E4942).put(binChunk)
    }.array()
}
