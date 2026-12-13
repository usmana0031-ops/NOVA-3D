package com.nova3d.mobile

import org.json.JSONArray
import org.json.JSONObject

/** Versioned, portable Mesh Lab document that preserves polygon topology. */
internal fun serializeEditableMeshProject(mesh: EditableMesh): String {
    val errors = mesh.validate()
    require(errors.isEmpty()) { errors.first() }
    require(mesh.vertices.size <= 1_000_000 && mesh.faces.size <= 1_000_000) {
        "Mesh project exceeds the one-million element safety limit."
    }
    require(mesh.faces.all { it.vertices.size in 3..100_000 }) {
        "Mesh project faces must contain between 3 and 100,000 corners."
    }
    val root = JSONObject()
        .put("format", "nova-mesh-project")
        .put("version", 1)
        .put("vertices", JSONArray().apply {
            mesh.vertices.forEach { point -> put(JSONArray().put(point.x.toDouble()).put(point.y.toDouble()).put(point.z.toDouble())) }
        })
        .put("faces", JSONArray().apply {
            mesh.faces.forEach { face -> put(JSONArray().apply { face.vertices.forEach(::put) }) }
        })
    return root.toString(2)
}

internal fun parseEditableMeshProject(raw: String): EditableMesh {
    require(raw.length <= 64 * 1024 * 1024) { "Mesh project exceeds the 64 MB import safety limit." }
    val root = JSONObject(raw)
    require(root.optString("format") == "nova-mesh-project") { "File is not a NOVA Mesh Lab project." }
    require(root.optInt("version", -1) == 1) { "Unsupported NOVA mesh project version." }
    val verticesJson = root.optJSONArray("vertices") ?: error("Mesh project has no vertices array.")
    val facesJson = root.optJSONArray("faces") ?: error("Mesh project has no faces array.")
    require(verticesJson.length() in 1..1_000_000) { "Mesh project vertex count is invalid." }
    require(facesJson.length() in 1..1_000_000) { "Mesh project face count is invalid." }
    val vertices = (0 until verticesJson.length()).map { index ->
        val point = verticesJson.optJSONArray(index) ?: error("Vertex ${index + 1} is malformed.")
        require(point.length() == 3) { "Vertex ${index + 1} must contain X, Y and Z." }
        val values = (0..2).map { axis -> point.getDouble(axis).toFloat() }
        require(values.all(Float::isFinite)) { "Vertex ${index + 1} contains a non-finite coordinate." }
        MeshPoint(values[0], values[1], values[2])
    }
    val faces = (0 until facesJson.length()).map { index ->
        val face = facesJson.optJSONArray(index) ?: error("Face ${index + 1} is malformed.")
        require(face.length() in 3..100_000) { "Face ${index + 1} has an invalid corner count." }
        MeshPolygon((0 until face.length()).map { corner ->
            val rawIndex = face.opt(corner)
            require(rawIndex is Number) { "Face ${index + 1} contains a non-numeric vertex index." }
            val numericIndex = rawIndex.toDouble()
            require(numericIndex.isFinite() && numericIndex % 1.0 == 0.0 &&
                numericIndex >= Int.MIN_VALUE.toDouble() && numericIndex <= Int.MAX_VALUE.toDouble()) {
                "Face ${index + 1} contains a non-integer vertex index."
            }
            numericIndex.toInt()
        })
    }
    val mesh = EditableMesh(vertices, faces)
    val errors = mesh.validate()
    require(errors.isEmpty()) { errors.first() }
    return mesh
}
