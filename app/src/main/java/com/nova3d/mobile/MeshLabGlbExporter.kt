package com.nova3d.mobile

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Converts the Mesh Lab's editable polygon mesh into a standards-compliant GLB 2.0
 * triangle mesh. This is the hand-off format consumed by Studio's existing GLB
 * importer and Filament viewport.
 */
internal fun exportEditableMeshToGlb(mesh: EditableMesh, meshName: String = "NOVA Mesh Lab"): ByteArray {
    val errors = mesh.validate()
    require(errors.isEmpty()) { errors.first() }
    require(mesh.vertices.size <= 1_000_000) { "Mesh exceeds the one-million-vertex export safety limit." }

    val triangles = buildList {
        mesh.faces.forEachIndexed { faceIndex, face ->
            require(face.vertices.size >= 3 && face.vertices.all { it in mesh.vertices.indices }) {
                "Face ${faceIndex + 1} contains invalid vertex indices."
            }
            for (corner in 1 until face.vertices.lastIndex) {
                add(intArrayOf(face.vertices[0], face.vertices[corner], face.vertices[corner + 1]))
            }
        }
    }
    require(triangles.isNotEmpty()) { "Mesh has no triangles to export." }
    require(triangles.size <= 3_000_000) { "Mesh exceeds the three-million-triangle export safety limit." }

    val normals = MutableList(mesh.vertices.size) { MeshPoint(0f, 0f, 0f) }
    mesh.faces.forEachIndexed { faceIndex, face ->
        val normal = mesh.faceNormal(faceIndex)
        face.vertices.forEach { index -> normals[index] = normals[index] + normal }
    }
    val normalizedNormals = normals.map { it.normalized() }

    val vertexCount = mesh.vertices.size
    val indexCount = triangles.size * 3
    val positionBytes = vertexCount * 12
    val normalOffset = positionBytes
    val normalBytes = vertexCount * 12
    val indexOffset = normalOffset + normalBytes
    val indexBytes = indexCount * 4
    val binaryLength = indexOffset + indexBytes
    val binary = ByteBuffer.allocate(binaryLength).order(ByteOrder.LITTLE_ENDIAN)

    mesh.vertices.forEach { p -> binary.putFloat(p.x).putFloat(p.y).putFloat(p.z) }
    normalizedNormals.forEach { n -> binary.putFloat(n.x).putFloat(n.y).putFloat(n.z) }
    triangles.forEach { tri -> tri.forEach(binary::putInt) }

    val minX = mesh.vertices.minOf { it.x }; val maxX = mesh.vertices.maxOf { it.x }
    val minY = mesh.vertices.minOf { it.y }; val maxY = mesh.vertices.maxOf { it.y }
    val minZ = mesh.vertices.minOf { it.z }; val maxZ = mesh.vertices.maxOf { it.z }

    val safeName = meshName.take(128).ifBlank { "NOVA Mesh Lab" }
    val root = JSONObject()
        .put("asset", JSONObject().put("version", "2.0").put("generator", "NOVA 3D Mesh Lab"))
        .put("scene", 0)
        .put("scenes", JSONArray().put(JSONObject().put("nodes", JSONArray().put(0))))
        .put("nodes", JSONArray().put(JSONObject().put("name", safeName).put("mesh", 0)))
        .put("meshes", JSONArray().put(JSONObject().put("name", safeName).put("primitives",
            JSONArray().put(JSONObject()
                .put("attributes", JSONObject().put("POSITION", 0).put("NORMAL", 1))
                .put("indices", 2)
                .put("mode", 4)
        )))
        .put("buffers", JSONArray().put(JSONObject().put("byteLength", binaryLength)))
        .put("bufferViews", JSONArray()
            .put(JSONObject().put("buffer", 0).put("byteOffset", 0).put("byteLength", positionBytes).put("target", 34962))
            .put(JSONObject().put("buffer", 0).put("byteOffset", normalOffset).put("byteLength", normalBytes).put("target", 34962))
            .put(JSONObject().put("buffer", 0).put("byteOffset", indexOffset).put("byteLength", indexBytes).put("target", 34963))
        )
        .put("accessors", JSONArray()
            .put(JSONObject().put("bufferView", 0).put("componentType", 5126).put("count", vertexCount).put("type", "VEC3")
                .put("min", JSONArray().put(minX).put(minY).put(minZ))
                .put("max", JSONArray().put(maxX).put(maxY).put(maxZ)))
            .put(JSONObject().put("bufferView", 1).put("componentType", 5126).put("count", vertexCount).put("type", "VEC3"))
            .put(JSONObject().put("bufferView", 2).put("componentType", 5125).put("count", indexCount).put("type", "SCALAR")
                .put("min", JSONArray().put(0))
                .put("max", JSONArray().put(vertexCount - 1)))
        )

    val jsonRaw = root.toString().toByteArray(Charsets.UTF_8)
    val jsonLength = (jsonRaw.size + 3) and -4
    val binLength = (binaryLength + 3) and -4
    val totalLength = 12 + 8 + jsonLength + 8 + binLength
    val output = ByteBuffer.allocate(totalLength).order(ByteOrder.LITTLE_ENDIAN)
    output.putInt(0x46546C67).putInt(2).putInt(totalLength)
    output.putInt(jsonLength).putInt(0x4E4F534A).put(jsonRaw)
    repeat(jsonLength - jsonRaw.size) { output.put(0x20) }
    output.putInt(binLength).putInt(0x004E4942).put(binary.array())
    repeat(binLength - binaryLength) { output.put(0) }
    return output.array()
}
