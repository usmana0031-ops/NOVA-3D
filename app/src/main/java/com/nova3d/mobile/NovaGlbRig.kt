package com.nova3d.mobile

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.sin

/** Returns the shared vertex count expected by NOVA's imported-model skin editor. */
internal fun glbSharedMeshVertexCount(glbBytes: ByteArray): Int {
    val parsed = parseNovaRigGlb(glbBytes)
    val meshes = parsed.json.optJSONArray("meshes") ?: error("GLB has no meshes.")
    val counts = linkedSetOf<Int>()
    for (meshIndex in 0 until meshes.length()) {
        val primitives = meshes.getJSONObject(meshIndex).optJSONArray("primitives") ?: continue
        for (primitiveIndex in 0 until primitives.length()) {
            val attributes = primitives.getJSONObject(primitiveIndex).optJSONObject("attributes") ?: continue
            val positionIndex = attributes.optInt("POSITION", -1)
            val accessors = parsed.json.optJSONArray("accessors") ?: error("GLB has no accessors.")
            require(positionIndex in 0 until accessors.length()) { "Mesh primitive has no valid POSITION accessor." }
            counts += accessors.getJSONObject(positionIndex).optInt("count", 0)
        }
    }
    require(counts.size == 1 && counts.first() > 0) { "All mesh primitives must share one supported vertex count." }
    return counts.first()
}

private data class NovaRigGlb(val json: JSONObject, val binary: ByteArray)

private fun parseNovaRigGlb(bytes: ByteArray): NovaRigGlb {
    require(bytes.size >= 20) { "GLB file is too small." }
    val input = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    require(input.int == 0x46546C67 && input.int == 2) { "Only binary GLB 2.0 is supported." }
    require(input.int == bytes.size) { "GLB length header does not match the file size." }
    var json: JSONObject? = null
    var binary = ByteArray(0)
    while (input.remaining() >= 8) {
        val length = input.int
        val type = input.int
        require(length >= 0 && length <= input.remaining()) { "GLB chunk length is invalid." }
        val chunk = ByteArray(length)
        input.get(chunk)
        when (type) {
            0x4E4F534A -> json = JSONObject(String(chunk, Charsets.UTF_8).trimEnd(' ', '\u0000'))
            0x004E4942 -> binary = chunk
        }
    }
    return NovaRigGlb(json ?: error("GLB JSON chunk is missing."), binary)
}

internal fun attachNovaRigToGlb(glbBytes: ByteArray, rig: NovaRigDocument, keyframes: List<NovaRigKeyframe> = emptyList()): ByteArray {
    val errors = rig.validate()
    require(errors.isEmpty()) { errors.joinToString() }
    require(rig.bones.isNotEmpty()) { "Rig must contain at least one bone." }
    require(keyframes.all { it.boneId in rig.bones.map { bone -> bone.id } && it.frame >= 0 && it.rotation.isFinite() }) {
        "Rig animation contains an invalid bone, frame or rotation."
    }
    require(keyframes.groupBy { it.boneId }.values.all { keys -> keys.map { it.frame }.distinct().size == keys.size }) {
        "A bone can have only one keyframe per frame."
    }
    val parsed = parseNovaRigGlb(glbBytes)
    val json = parsed.json
    val meshes = json.optJSONArray("meshes") ?: error("GLB has no meshes.")
    val nodes = json.optJSONArray("nodes") ?: JSONArray()
    val scenes = json.optJSONArray("scenes") ?: JSONArray().also { json.put("scenes", it) }
    val accessors = json.optJSONArray("accessors") ?: error("GLB has no accessors.")
    val views = json.optJSONArray("bufferViews") ?: error("GLB has no buffer views.")
    val buffers = json.optJSONArray("buffers") ?: error("GLB has no binary buffer.")
    require(buffers.length() == 1 && !buffers.getJSONObject(0).has("uri")) {
        "Rig binding requires one embedded GLB binary buffer."
    }
    val vertexCount = glbSharedMeshVertexCount(glbBytes)
    require(rig.weights.keys.all { it in 0 until vertexCount }) { "Rig contains weights outside the imported mesh vertex range." }
    val meshNodes = mutableListOf<Int>()
    val primitiveRefs = mutableListOf<JSONObject>()
    for (meshIndex in 0 until meshes.length()) {
        val primitives = meshes.getJSONObject(meshIndex).optJSONArray("primitives") ?: continue
        for (primitiveIndex in 0 until primitives.length()) {
            val primitive = primitives.getJSONObject(primitiveIndex)
            val attributes = primitive.optJSONObject("attributes") ?: error("Mesh primitive has no attributes.")
            val positionIndex = attributes.optInt("POSITION", -1)
            require(positionIndex in 0 until accessors.length()) { "Mesh primitive has no valid POSITION accessor." }
            val positionAccessor=accessors.getJSONObject(positionIndex)
            require(positionAccessor.optInt("componentType")==5126 && positionAccessor.optString("type")=="VEC3" && positionAccessor.optInt("count")==vertexCount) {
                "Rig binding requires matching FLOAT/VEC3 POSITION accessors for every primitive."
            }
            primitiveRefs += primitive
        }
    }
    require(primitiveRefs.isNotEmpty()) { "GLB has no mesh primitives to bind." }
    for (i in 0 until nodes.length()) if (nodes.getJSONObject(i).has("mesh")) meshNodes += i
    require(meshNodes.isNotEmpty()) { "GLB has no mesh nodes." }

    val output = ByteArrayOutputStream()
    output.write(parsed.binary)
    fun appendAligned(bytes: ByteArray): Pair<Int, Int> {
        while (output.size() % 4 != 0) output.write(0)
        val offset = output.size()
        output.write(bytes)
        return offset to bytes.size
    }
    fun addView(bytes: ByteArray, target: Int? = 34962): Int {
        val (offset, length) = appendAligned(bytes)
        val index = views.length()
        val view = JSONObject().put("buffer", 0).put("byteOffset", offset).put("byteLength", length)
        if (target != null) view.put("target", target)
        views.put(view)
        return index
    }
    fun addAccessor(viewIndex: Int, componentType: Int, count: Int, type: String): Int {
        val index = accessors.length()
        accessors.put(JSONObject().put("bufferView", viewIndex).put("componentType", componentType).put("count", count).put("type", type))
        return index
    }

    val boneNodeStart = nodes.length()
    val boneIndexById = rig.bones.mapIndexed { index, bone -> bone.id to index }.toMap()
    val childrenByParent = rig.bones.filter { it.parentId != null }.groupBy { it.parentId!! }
    rig.bones.forEach { bone ->
        val children = childrenByParent[bone.id].orEmpty().map { boneNodeStart + boneIndexById.getValue(it.id) }
        val half = Math.toRadians(bone.rotation.toDouble()) / 2.0
        val node = JSONObject().put("name", bone.name)
            .put("translation", JSONArray().put(bone.x).put(bone.y).put(bone.z))
            .put("rotation", JSONArray().put(0).put(0).put(sin(half)).put(cos(half)))
        if (children.isNotEmpty()) node.put("children", JSONArray(children))
        nodes.put(node)
    }
    val rootBoneIndices = rig.bones.filter { it.parentId == null }.map { boneNodeStart + boneIndexById.getValue(it.id) }
    require(rootBoneIndices.isNotEmpty()) { "Rig hierarchy has no root bone." }
    val activeScene = json.optInt("scene", 0).coerceIn(0, (scenes.length() - 1).coerceAtLeast(0))
    if (scenes.length() == 0) scenes.put(JSONObject().put("nodes", JSONArray()))
    val scene = scenes.getJSONObject(activeScene)
    val sceneRoots = scene.optJSONArray("nodes") ?: JSONArray().also { scene.put("nodes", it) }
    rootBoneIndices.forEach { sceneRoots.put(it) }

    val inverseBind = ByteBuffer.allocate(rig.bones.size * 64).order(ByteOrder.LITTLE_ENDIAN)
    data class BoneWorld(val x:Float,val y:Float,val z:Float,val angle:Double)
    val worldTransforms = mutableMapOf<String,BoneWorld>()
    fun worldTransform(bone:NovaBone):BoneWorld {
        worldTransforms[bone.id]?.let{return it}
        val parent=bone.parentId?.let{id->rig.bones.first{it.id==id}}
        val parentWorld=parent?.let{worldTransform(it)} ?: BoneWorld(0f,0f,0f,0.0)
        val pc=cos(parentWorld.angle).toFloat();val ps=sin(parentWorld.angle).toFloat()
        return BoneWorld(
            parentWorld.x+pc*bone.x-ps*bone.y,
            parentWorld.y+ps*bone.x+pc*bone.y,
            parentWorld.z+bone.z,
            parentWorld.angle+Math.toRadians(bone.rotation.toDouble())
        ).also{worldTransforms[bone.id]=it}
    }
    rig.bones.forEach { bone ->
        val p=worldTransform(bone)
        val c=cos(p.angle).toFloat();val s=sin(p.angle).toFloat()
        val matrix=FloatArray(16)
        matrix[0]=c;matrix[1]=-s;matrix[4]=s;matrix[5]=c;matrix[10]=1f;matrix[15]=1f
        matrix[12]=-c*p.x-s*p.y
        matrix[13]=s*p.x-c*p.y
        matrix[14]=-p.z
        matrix.forEach{inverseBind.putFloat(it)}
    }
    val inverseView = addView(inverseBind.array())
    val inverseAccessor = addAccessor(inverseView, 5126, rig.bones.size, "MAT4")

    val jointBytes = ByteBuffer.allocate(vertexCount * 8).order(ByteOrder.LITTLE_ENDIAN)
    val weightBytes = ByteBuffer.allocate(vertexCount * 16).order(ByteOrder.LITTLE_ENDIAN)
    repeat(vertexCount) { vertex ->
        val influences = rig.normalizedWeights(vertex).sortedByDescending { it.weight }.take(4)
            .ifEmpty { listOf(NovaInfluence(rig.bones.first().id, 1f)) }
        val sum = influences.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1e-8f)
        repeat(4) { slot ->
            val influence = influences.getOrNull(slot)
            jointBytes.putShort((influence?.let { boneIndexById[it.boneId] } ?: 0).toShort())
            weightBytes.putFloat((influence?.weight ?: 0f) / sum)
        }
    }
    val jointView = addView(jointBytes.array())
    val weightView = addView(weightBytes.array())
    val jointAccessor = addAccessor(jointView, 5123, vertexCount, "VEC4")
    val weightAccessor = addAccessor(weightView, 5126, vertexCount, "VEC4")
    primitiveRefs.forEach { primitive ->
        val attributes = primitive.getJSONObject("attributes")
        attributes.put("JOINTS_0", jointAccessor).put("WEIGHTS_0", weightAccessor)
    }
    val skins = json.optJSONArray("skins") ?: JSONArray()
    val skinIndex = skins.length()
    skins.put(JSONObject()
        .put("name", "NOVA Imported Rig")
        .put("joints", JSONArray().apply { repeat(rig.bones.size) { put(boneNodeStart + it) } })
        .put("skeleton", rootBoneIndices.first())
        .put("inverseBindMatrices", inverseAccessor))
    json.put("skins", skins)
    meshNodes.forEach { nodes.getJSONObject(it).put("skin", skinIndex) }

    if (keyframes.isNotEmpty()) {
        val animations = json.optJSONArray("animations") ?: JSONArray()
        val samplers = JSONArray()
        val channels = JSONArray()
        keyframes.groupBy { it.boneId }.forEach { (boneId, track) ->
            val ordered = track.sortedBy { it.frame }
            val timeBuffer = ByteBuffer.allocate(ordered.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            val rotationBuffer = ByteBuffer.allocate(ordered.size * 16).order(ByteOrder.LITTLE_ENDIAN)
            ordered.forEach { key ->
                timeBuffer.putFloat(key.frame / 30f)
                val half = Math.toRadians(key.rotation.toDouble()) / 2.0
                rotationBuffer.putFloat(0f).putFloat(0f).putFloat(sin(half).toFloat()).putFloat(cos(half).toFloat())
            }
            val inputView = addView(timeBuffer.array(), null)
            val outputView = addView(rotationBuffer.array(), null)
            val inputAccessor = addAccessor(inputView, 5126, ordered.size, "SCALAR")
            val outputAccessor = addAccessor(outputView, 5126, ordered.size, "VEC4")
            val samplerIndex = samplers.length()
            samplers.put(JSONObject().put("input", inputAccessor).put("output", outputAccessor).put("interpolation", "LINEAR"))
            channels.put(JSONObject()
                .put("sampler", samplerIndex)
                .put("target", JSONObject().put("node", boneNodeStart + boneIndexById.getValue(boneId)).put("path", "rotation")))
        }
        animations.put(JSONObject().put("name", "NOVA Rig Animation").put("samplers", samplers).put("channels", channels))
        json.put("animations", animations)
    }
    buffers.getJSONObject(0).put("byteLength", output.size())
    json.put("nodes", nodes).put("scenes", scenes).put("accessors", accessors).put("bufferViews", views).put("buffers", buffers)
    val raw = json.toString().toByteArray(Charsets.UTF_8)
    val jsonSize = (raw.size + 3) / 4 * 4
    val jsonChunk = ByteArray(jsonSize) { 0x20.toByte() }
    System.arraycopy(raw, 0, jsonChunk, 0, raw.size)
    val binary = output.toByteArray()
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
