package com.nova3d.mobile.ai.mesh

import com.nova3d.mobile.ScenePrimitive
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.PI

internal data class NovaVec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(other: NovaVec3) = NovaVec3(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: NovaVec3) = NovaVec3(x - other.x, y - other.y, z - other.z)
    operator fun times(value: Float) = NovaVec3(x * value, y * value, z * value)
    fun midpoint(other: NovaVec3) = (this + other) * 0.5f
    fun finite() = x.isFinite() && y.isFinite() && z.isFinite()
}

internal data class NovaMeshFace(val indices: List<Int>, val materialSlot: Int = 0) {
    init { require(indices.size >= 3) }
}

internal data class NovaMeshDocument(
    val objectId: String,
    val objectName: String,
    val vertices: List<NovaVec3>,
    val faces: List<NovaMeshFace>,
    val revision: Int = 0
) {
    fun validate(): List<String> = buildList {
        if (vertices.isEmpty()) add("Mesh has no vertices.")
        if (faces.isEmpty()) add("Mesh has no faces.")
        if (vertices.any { !it.finite() }) add("Mesh contains a non-finite vertex.")
        faces.forEachIndexed { faceIndex, face ->
            if (face.indices.distinct().size < 3) add("Face $faceIndex has fewer than three unique vertices.")
            if (face.indices.any { it !in vertices.indices }) add("Face $faceIndex contains an invalid vertex index.")
        }
    }

    fun moveVertex(index: Int, delta: NovaVec3): NovaMeshDocument {
        require(index in vertices.indices) { "Vertex index is outside the mesh." }
        require(delta.finite()) { "Vertex movement must be finite." }
        return copy(vertices = vertices.mapIndexed { i, v -> if (i == index) v + delta else v }, revision = revision + 1)
    }

    fun subdivideFace(faceIndex: Int): NovaMeshDocument {
        require(faceIndex in faces.indices) { "Face index is outside the mesh." }
        val face = faces[faceIndex]
        require(face.indices.size == 3) { "Only triangular faces can be subdivided in this operation." }
        val (a, b, c) = face.indices
        val ab = vertices[a].midpoint(vertices[b])
        val bc = vertices[b].midpoint(vertices[c])
        val ca = vertices[c].midpoint(vertices[a])
        val start = vertices.size
        val nextVertices = vertices + listOf(ab, bc, ca)
        val replacements = listOf(
            NovaMeshFace(listOf(a, start, start + 2), face.materialSlot),
            NovaMeshFace(listOf(start, b, start + 1), face.materialSlot),
            NovaMeshFace(listOf(start + 2, start + 1, c), face.materialSlot),
            NovaMeshFace(listOf(start, start + 1, start + 2), face.materialSlot)
        )
        val nextFaces = faces.toMutableList().also { it.removeAt(faceIndex); it.addAll(faceIndex, replacements) }
        return copy(vertices = nextVertices, faces = nextFaces, revision = revision + 1)
    }

    fun extrudeFace(faceIndex: Int, distance: Float): NovaMeshDocument {
        require(faceIndex in faces.indices) { "Face index is outside the mesh." }
        require(distance.isFinite() && distance in -10f..10f) { "Extrusion distance must be finite and between -10 and 10." }
        val face = faces[faceIndex]
        val points = face.indices.map { vertices[it] }
        val center = points.reduce(NovaVec3::plus) * (1f / points.size)
        val raised = points.map { center + (it - center) + NovaVec3(0f, distance, 0f) }
        val start = vertices.size
        val nextVertices = vertices + raised
        val top = NovaMeshFace((start until start + raised.size).toList(), face.materialSlot)
        val sides = face.indices.indices.map { i ->
            val j = (i + 1) % face.indices.size
            NovaMeshFace(listOf(face.indices[i], face.indices[j], start + j, start + i), face.materialSlot)
        }
        val nextFaces = faces.toMutableList().also { it[faceIndex] = top; it.addAll(sides) }
        return copy(vertices = nextVertices, faces = nextFaces, revision = revision + 1)
    }

    fun toObj(): String = buildString {
        append("# NOVA Mesh Lab • ").append(objectName).append('\n')
        append("o ").append(objectName.replace(Regex("[^A-Za-z0-9_-]"), "_")).append('\n')
        vertices.forEach { append("v ").append(it.x).append(' ').append(it.y).append(' ').append(it.z).append('\n') }
        faces.forEach { face -> append("f"); face.indices.forEach { append(' ').append(it + 1) }; append('\n') }
    }

    companion object {
        fun fromPrimitive(obj: ScenePrimitive, segments: Int = 16): NovaMeshDocument {
            val mesh = when (obj.type.lowercase()) {
                "sphere" -> sphere(segments)
                "cylinder" -> cylinder(segments, false)
                "cone" -> cylinder(segments, true)
                else -> cube()
            }
            val rx = obj.rotationX * PI.toFloat() / 180f
            val ry = obj.rotation * PI.toFloat() / 180f
            val rz = obj.rotationZ * PI.toFloat() / 180f
            val transformed = mesh.first.map { p ->
                var x = p.x * obj.scale * obj.scaleX
                var y = p.y * obj.scale * obj.scaleY
                var z = p.z * obj.scale * obj.scaleZ
                val y1 = y * cos(rx) - z * sin(rx); val z1 = y * sin(rx) + z * cos(rx); y = y1; z = z1
                val x2 = x * cos(ry) + z * sin(ry); val z2 = -x * sin(ry) + z * cos(ry); x = x2; z = z2
                val x3 = x * cos(rz) - y * sin(rz); val y3 = x * sin(rz) + y * cos(rz)
                NovaVec3(obj.x + x3, obj.y + y3, obj.z + z)
            }
            return NovaMeshDocument(obj.id, obj.name, transformed, mesh.second)
        }

        private fun cube(): Pair<List<NovaVec3>, List<NovaMeshFace>> = listOf(
            NovaVec3(-.5f,-.5f,-.5f), NovaVec3(.5f,-.5f,-.5f), NovaVec3(.5f,.5f,-.5f), NovaVec3(-.5f,.5f,-.5f),
            NovaVec3(-.5f,-.5f,.5f), NovaVec3(.5f,-.5f,.5f), NovaVec3(.5f,.5f,.5f), NovaVec3(-.5f,.5f,.5f)
        ) to listOf(listOf(0,3,2,1), listOf(4,5,6,7), listOf(0,1,5,4), listOf(3,7,6,2), listOf(0,4,7,3), listOf(1,2,6,5)).map(::NovaMeshFace)

        private fun cylinder(segments: Int, cone: Boolean): Pair<List<NovaVec3>, List<NovaMeshFace>> {
            val vertices = mutableListOf<NovaVec3>()
            repeat(segments) { i -> val a = 2f * PI.toFloat() * i / segments; vertices += NovaVec3(.5f*cos(a), -.5f, .5f*sin(a)) }
            if (cone) vertices += NovaVec3(0f,.5f,0f) else repeat(segments) { i -> val a = 2f*PI.toFloat()*i/segments; vertices += NovaVec3(.5f*cos(a),.5f,.5f*sin(a)) }
            val bottom = vertices.size; vertices += NovaVec3(0f,-.5f,0f)
            val top = if (cone) segments else vertices.size.also { vertices += NovaVec3(0f,.5f,0f) }
            val faces = mutableListOf<NovaMeshFace>()
            repeat(segments) { i ->
                val n=(i+1)%segments
                faces += NovaMeshFace(listOf(i,n,bottom))
                if (cone) faces += NovaMeshFace(listOf(i,segments,n)) else {
                    faces += NovaMeshFace(listOf(segments+i,top,segments+n))
                    faces += NovaMeshFace(listOf(i,segments+i,segments+n,n))
                }
            }
            return vertices to faces
        }

        private fun sphere(segments: Int): Pair<List<NovaVec3>, List<NovaMeshFace>> {
            val rings=8
            val vertices=mutableListOf<NovaVec3>()
            for (r in 0..rings) { val phi=PI.toFloat()*r/rings; for (s in 0 until segments) { val theta=2f*PI.toFloat()*s/segments; vertices += NovaVec3(.5f*kotlin.math.sin(phi)*cos(theta), .5f*cos(phi), .5f*kotlin.math.sin(phi)*sin(theta)) } }
            val faces=mutableListOf<NovaMeshFace>()
            for (r in 0 until rings) for (s in 0 until segments) { val n=(s+1)%segments; val a=r*segments+s; val b=(r+1)*segments+s; val an=r*segments+n; val bn=(r+1)*segments+n; if(r>0) faces+=NovaMeshFace(listOf(a,b,bn)); if(r<rings-1) faces+=NovaMeshFace(listOf(a,bn,an)) }
            return vertices to faces
        }
    }
}
