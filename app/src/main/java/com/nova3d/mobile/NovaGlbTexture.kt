package com.nova3d.mobile

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Embeds a PNG as a glTF image/texture/material and assigns it to every mesh primitive. */
internal fun embedPngTextureInGlb(glbBytes: ByteArray, pngBytes: ByteArray): ByteArray {
    require(pngBytes.size >= 8 && pngBytes[0] == 0x89.toByte() && pngBytes[1] == 0x50.toByte() &&
        pngBytes[2] == 0x4E.toByte() && pngBytes[3] == 0x47.toByte()) { "Texture file must be a PNG image." }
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
    val buffers = json.optJSONArray("buffers") ?: JSONArray()
    require(buffers.length() <= 1 && (buffers.length() == 0 || !buffers.getJSONObject(0).has("uri"))) {
        "Only a single embedded GLB binary buffer is supported."
    }
    val views = json.optJSONArray("bufferViews") ?: JSONArray()
    val images = json.optJSONArray("images") ?: JSONArray()
    val samplers = json.optJSONArray("samplers") ?: JSONArray()
    val textures = json.optJSONArray("textures") ?: JSONArray()
    val materials = json.optJSONArray("materials") ?: JSONArray()
    val meshes = json.optJSONArray("meshes") ?: error("GLB has no meshes to texture.")
    require(meshes.length() > 0) { "GLB has no meshes to texture." }
    val offset = (binary.size + 3) / 4 * 4
    val imageViewIndex = views.length()
    views.put(JSONObject().put("buffer", 0).put("byteOffset", offset).put("byteLength", pngBytes.size))
    val imageIndex = images.length()
    images.put(JSONObject().put("bufferView", imageViewIndex).put("mimeType", "image/png"))
    val samplerIndex = samplers.length()
    samplers.put(JSONObject().put("magFilter", 9729).put("minFilter", 9987)
        .put("wrapS", 10497).put("wrapT", 10497))
    val textureIndex = textures.length()
    textures.put(JSONObject().put("sampler", samplerIndex).put("source", imageIndex))
    val materialIndex = materials.length()
    materials.put(JSONObject().put("name", "NOVA Embedded Checker Texture")
        .put("pbrMetallicRoughness", JSONObject()
            .put("baseColorTexture", JSONObject().put("index", textureIndex))
            .put("metallicFactor", 0.0).put("roughnessFactor", 0.82)))
    var assigned = 0
    for (meshIndex in 0 until meshes.length()) {
        val primitives = meshes.getJSONObject(meshIndex).optJSONArray("primitives") ?: continue
        for (primitiveIndex in 0 until primitives.length()) {
            primitives.getJSONObject(primitiveIndex).put("material", materialIndex)
            assigned++
        }
    }
    require(assigned > 0) { "GLB contains no mesh primitives to texture." }
    val combined = ByteArray(offset + pngBytes.size)
    System.arraycopy(binary, 0, combined, 0, binary.size)
    System.arraycopy(pngBytes, 0, combined, offset, pngBytes.size)
    if (buffers.length() == 0) buffers.put(JSONObject())
    buffers.getJSONObject(0).put("byteLength", combined.size)
    json.put("buffers", buffers).put("bufferViews", views).put("images", images)
        .put("samplers", samplers).put("textures", textures).put("materials", materials)
    val raw = json.toString().toByteArray(Charsets.UTF_8)
    val jsonSize = (raw.size + 3) / 4 * 4
    val jsonChunk = ByteArray(jsonSize) { 0x20.toByte() }
    System.arraycopy(raw, 0, jsonChunk, 0, raw.size)
    val binSize = (combined.size + 3) / 4 * 4
    val binChunk = ByteArray(binSize)
    System.arraycopy(combined, 0, binChunk, 0, combined.size)
    val total = 12 + 8 + jsonChunk.size + 8 + binChunk.size
    return ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN).apply {
        putInt(0x46546C67).putInt(2).putInt(total)
        putInt(jsonChunk.size).putInt(0x4E4F534A).put(jsonChunk)
        putInt(binChunk.size).putInt(0x004E4942).put(binChunk)
    }.array()
}
