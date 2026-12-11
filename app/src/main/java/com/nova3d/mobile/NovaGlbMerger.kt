package com.nova3d.mobile

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.io.ByteArrayOutputStream

/** Merges a NOVA-generated GLB chunk into an imported GLB without flattening the imported hierarchy. */
internal fun mergeGlbScenes(importedGlb: ByteArray, novaGlb: ByteArray): ByteArray {
    data class Glb(val json: JSONObject, val binary: ByteArray)
    fun parse(bytes: ByteArray): Glb {
        require(bytes.size >= 20) { "GLB file is too small." }
        val input = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(input.int == 0x46546C67) { "Imported model must be a binary GLB 2.0 file for full-scene export." }
        require(input.int == 2) { "Only GLB version 2.0 is supported." }
        val declaredLength = input.int
        require(declaredLength == bytes.size) { "GLB length header does not match the file size." }
        var json: JSONObject? = null
        var bin = ByteArray(0)
        while (input.remaining() >= 8) {
            val length = input.int
            val type = input.int
            require(length >= 0 && length <= input.remaining()) { "GLB chunk length is invalid." }
            val chunk = ByteArray(length)
            input.get(chunk)
            when (type) {
                0x4E4F534A -> json = JSONObject(String(chunk, Charsets.UTF_8).trimEnd(' ', '\u0000'))
                0x004E4942 -> bin = chunk
            }
        }
        return Glb(json ?: error("GLB JSON chunk is missing."), bin)
    }
    fun array(root: JSONObject, name: String): JSONArray = root.optJSONArray(name) ?: JSONArray()
    fun append(target: JSONArray, source: JSONArray, transform: (JSONObject) -> JSONObject = { it }) {
        for (i in 0 until source.length()) target.put(transform(source.getJSONObject(i)))
    }
    val base = parse(importedGlb)
    val addon = parse(novaGlb)
    val baseBuffers = array(base.json,"buffers")
    val addonBuffers = array(addon.json,"buffers")
    require(baseBuffers.length() <= 1 && addonBuffers.length() <= 1) { "Multi-buffer GLB files are not supported by the scene merger." }
    require(baseBuffers.length()==0 || !baseBuffers.getJSONObject(0).has("uri")) { "Imported GLB must contain an embedded binary buffer." }
    require(addonBuffers.length()==1) { "NOVA export has no binary buffer." }
    val baseViews=array(base.json,"bufferViews")
    val baseAccessors=array(base.json,"accessors")
    val baseMaterials=array(base.json,"materials")
    val baseMeshes=array(base.json,"meshes")
    val baseNodes=array(base.json,"nodes")
    val baseScenes=array(base.json,"scenes")
    val viewOffset=baseViews.length()
    val accessorOffset=baseAccessors.length()
    val materialOffset=baseMaterials.length()
    val meshOffset=baseMeshes.length()
    val nodeOffset=baseNodes.length()
    val addonViews=array(addon.json,"bufferViews")
    val addonAccessors=array(addon.json,"accessors")
    val addonMaterials=array(addon.json,"materials")
    val addonMeshes=array(addon.json,"meshes")
    val addonNodes=array(addon.json,"nodes")
    val addonScenes=array(addon.json,"scenes")
    append(baseViews,addonViews) { view ->
        view.put("byteOffset",view.optInt("byteOffset",0)+base.binary.size)
        view.put("buffer",0)
    }
    append(baseAccessors,addonAccessors) { accessor ->
        if(accessor.has("bufferView")) accessor.put("bufferView",accessor.getInt("bufferView")+viewOffset)
        accessor
    }
    append(baseMaterials,addonMaterials)
    append(baseMeshes,addonMeshes) { mesh ->
        val primitives=array(mesh,"primitives")
        for(i in 0 until primitives.length()) {
            val primitive=primitives.getJSONObject(i)
            val attributes=primitive.optJSONObject("attributes")
            if(attributes!=null) {
                val keys=attributes.keys()
                val pending=mutableMapOf<String,Int>()
                while(keys.hasNext()) {
                    val key=keys.next()
                    if(attributes.opt(key) is Int) pending[key]=attributes.getInt(key)+accessorOffset
                }
                pending.forEach{(key,value)->attributes.put(key,value)}
            }
            if(primitive.has("indices")) primitive.put("indices",primitive.getInt("indices")+accessorOffset)
            if(primitive.has("material")) primitive.put("material",primitive.getInt("material")+materialOffset)
        }
        mesh.put("primitives",primitives)
        mesh
    }
    append(baseNodes,addonNodes) { node ->
        if(node.has("mesh")) node.put("mesh",node.getInt("mesh")+meshOffset)
        val children=node.optJSONArray("children")
        if(children!=null) for(i in 0 until children.length()) children.put(i,children.getInt(i)+nodeOffset)
        node
    }
    if(baseScenes.length()==0) baseScenes.put(JSONObject().put("nodes",JSONArray()))
    val activeScene=base.json.optInt("scene",0).coerceIn(0,baseScenes.length()-1)
    val scene=baseScenes.getJSONObject(activeScene)
    val sceneNodeList=scene.optJSONArray("nodes") ?: JSONArray().also{scene.put("nodes",it)}
    val addonSceneIndex=addon.json.optInt("scene",0).coerceIn(0,(addonScenes.length()-1).coerceAtLeast(0))
    val addonRootNodes=addonScenes.optJSONObject(addonSceneIndex)?.optJSONArray("nodes") ?: JSONArray()
    for(i in 0 until addonRootNodes.length()) sceneNodeList.put(addonRootNodes.getInt(i)+nodeOffset)
    base.json.put("bufferViews",baseViews).put("accessors",baseAccessors).put("materials",baseMaterials)
        .put("meshes",baseMeshes).put("nodes",baseNodes).put("scenes",baseScenes)
    val combinedBinary=base.binary+addon.binary
    val buffer=baseBuffers.optJSONObject(0) ?: JSONObject()
    buffer.put("byteLength",combinedBinary.size)
    if(baseBuffers.length()==0) baseBuffers.put(buffer) else baseBuffers.put(0,buffer)
    base.json.put("buffers",baseBuffers)
    val raw=base.json.toString().toByteArray(Charsets.UTF_8)
    val jsonLength=(raw.size+3)/4*4
    val jsonChunk=ByteArray(jsonLength){0x20.toByte()}
    System.arraycopy(raw,0,jsonChunk,0,raw.size)
    val binaryLength=(combinedBinary.size+3)/4*4
    val binaryChunk=ByteArray(binaryLength)
    System.arraycopy(combinedBinary,0,binaryChunk,0,combinedBinary.size)
    val total=12+8+jsonChunk.size+8+binaryChunk.size
    val output=ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
    output.putInt(0x46546C67).putInt(2).putInt(total)
    output.putInt(jsonChunk.size).putInt(0x4E4F534A).put(jsonChunk)
    output.putInt(binaryChunk.size).putInt(0x004E4942).put(binaryChunk)
    return output.array()
}
