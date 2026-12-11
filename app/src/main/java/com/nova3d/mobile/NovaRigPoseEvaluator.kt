package com.nova3d.mobile

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.sin

internal fun evaluateNovaRigDocumentAtFrame(rig: NovaRigDocument, keyframes: List<NovaRigKeyframe>, frame: Int): NovaRigDocument {
    require(rig.validate().isEmpty()) { rig.validate().joinToString() }
    require(frame in 0..120) { "Rig timeline frame must be between 0 and 120." }
    val ids = rig.bones.map { it.id }.toSet()
    require(keyframes.all { it.boneId in ids && it.frame in 0..120 && it.rotation.isFinite() }) { "Rig animation contains an invalid bone, frame or rotation." }
    require(keyframes.groupBy { it.boneId }.values.all { keys -> keys.map { it.frame }.distinct().size == keys.size }) { "A bone can have only one keyframe per frame." }
    return rig.copy(bones = rig.bones.map { bone -> bone.copy(rotation = evaluateNovaRigRotation(bone.id, keyframes, frame) ?: bone.rotation) })
}

/** Apply one NOVA timeline frame to a previously rig-bound GLB without mutating the input bytes. */
internal fun applyNovaRigAnimationFrameToGlb(glbBytes: ByteArray, rig: NovaRigDocument, keyframes: List<NovaRigKeyframe>, frame: Int): ByteArray {
    val posedRig = evaluateNovaRigDocumentAtFrame(rig, keyframes, frame)
    require(glbBytes.size >= 20) { "GLB file is too small." }
    val input = ByteBuffer.wrap(glbBytes).order(ByteOrder.LITTLE_ENDIAN)
    require(input.int == 0x46546C67 && input.int == 2) { "Only binary GLB 2.0 is supported." }
    require(input.int == glbBytes.size) { "GLB length header does not match the file size." }
    var json: JSONObject? = null
    var binary = ByteArray(0)
    val extraChunks = mutableListOf<Pair<Int, ByteArray>>()
    while (input.remaining() >= 8) {
        val length = input.int
        val type = input.int
        require(length >= 0 && length <= input.remaining()) { "GLB chunk length is invalid." }
        val chunk = ByteArray(length)
        input.get(chunk)
        when (type) {
            0x4E4F534A -> json = JSONObject(String(chunk, Charsets.UTF_8).trimEnd(' ', '\u0000'))
            0x004E4942 -> binary = chunk
            else -> extraChunks += type to chunk
        }
    }
    val document = json ?: error("GLB JSON chunk is missing.")
    val nodes = document.optJSONArray("nodes") ?: error("Rig-bound GLB has no nodes.")
    val skins = document.optJSONArray("skins") ?: error("GLB has no skin bindings.")
    require(skins.length() > 0) { "GLB has no skin binding to pose." }
    // attachNovaRigToGlb appends its NOVA skin after any source-model skins.
    // Restrict matching to that last skin so duplicate source bone names cannot redirect a pose.
    val joints = skins.getJSONObject(skins.length() - 1).optJSONArray("joints")
        ?: error("NOVA skin has no joint list.")
    val jointNodeIndices = (0 until joints.length()).map { i ->
        joints.getInt(i).also { require(it in 0 until nodes.length()) { "Skin references an invalid joint node." } }
    }
    posedRig.bones.forEach { bone ->
        val matches = jointNodeIndices.filter { nodes.getJSONObject(it).optString("name") == bone.name }
        require(matches.size == 1) { "Cannot uniquely locate NOVA bone '${bone.name}' in the GLB skin joint list." }
        val node = nodes.getJSONObject(matches.single())
        require(!node.has("matrix")) { "NOVA joint '${bone.name}' uses a matrix transform and cannot be pose-updated safely." }
        val half = Math.toRadians(bone.rotation.toDouble()) / 2.0
        node.put("rotation", JSONArray().put(0.0).put(0.0).put(sin(half)).put(cos(half)))
    }
    val rawJson = document.toString().toByteArray(Charsets.UTF_8)
    val jsonChunk = ByteArray((rawJson.size + 3) / 4 * 4) { 0x20.toByte() }
    System.arraycopy(rawJson, 0, jsonChunk, 0, rawJson.size)
    val binaryChunk = ByteArray((binary.size + 3) / 4 * 4)
    System.arraycopy(binary, 0, binaryChunk, 0, binary.size)
    val extraSize = extraChunks.sumOf { 8 + it.second.size }
    val total = 12 + 8 + jsonChunk.size + (if (binary.isNotEmpty()) 8 + binaryChunk.size else 0) + extraSize
    return ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN).apply {
        putInt(0x46546C67).putInt(2).putInt(total)
        putInt(jsonChunk.size).putInt(0x4E4F534A).put(jsonChunk)
        if (binary.isNotEmpty()) putInt(binaryChunk.size).putInt(0x004E4942).put(binaryChunk)
        extraChunks.forEach { (type, chunk) -> putInt(chunk.size).putInt(type).put(chunk) }
    }.array()
}
