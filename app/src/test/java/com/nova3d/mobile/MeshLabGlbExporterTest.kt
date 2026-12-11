package com.nova3d.mobile

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MeshLabGlbExporterTest {
    private fun jsonChunk(glb: ByteArray): JSONObject {
        val buffer = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x46546C67, buffer.int)
        assertEquals(2, buffer.int)
        assertEquals(glb.size, buffer.int)
        val jsonLength = buffer.int
        assertEquals(0x4E4F534A, buffer.int)
        val bytes = ByteArray(jsonLength)
        buffer.get(bytes)
        return JSONObject(String(bytes, Charsets.UTF_8).trimEnd(' ', '\u0000'))
    }

    @Test fun cubeExportsAsValidGlbWithPositionsNormalsAndTriangulatedIndices() {
        val glb = exportEditableMeshToGlb(EditableMesh.cube())
        val json = jsonChunk(glb)
        assertEquals("2.0", json.getJSONObject("asset").getString("version"))
        assertEquals("NOVA Mesh Lab", json.getJSONArray("nodes").getJSONObject(0).getString("name"))
        val primitive = json.getJSONArray("meshes").getJSONObject(0).getJSONArray("primitives").getJSONObject(0)
        val attributes = primitive.getJSONObject("attributes")
        assertEquals(0, attributes.getInt("POSITION"))
        assertEquals(1, attributes.getInt("NORMAL"))
        assertEquals(2, primitive.getInt("indices"))
        assertEquals(8, json.getJSONArray("accessors").getJSONObject(0).getInt("count"))
        assertEquals(8, json.getJSONArray("accessors").getJSONObject(1).getInt("count"))
        assertEquals(36, json.getJSONArray("accessors").getJSONObject(2).getInt("count"))
        assertEquals(5125, json.getJSONArray("accessors").getJSONObject(2).getInt("componentType"))
        assertEquals(8 * 12 + 8 * 12 + 36 * 4, json.getJSONArray("buffers").getJSONObject(0).getInt("byteLength"))
    }

    @Test fun glbBinaryChunkContainsFiniteVertexAndNormalData() {
        val glb = exportEditableMeshToGlb(EditableMesh.cube())
        val buffer = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN)
        buffer.position(12)
        val jsonLength = buffer.int
        buffer.int
        buffer.position(buffer.position() + jsonLength)
        val binaryLength = buffer.int
        assertEquals(0x004E4942, buffer.int)
        val binary = ByteArray(binaryLength)
        buffer.get(binary)
        val values = ByteBuffer.wrap(binary).order(ByteOrder.LITTLE_ENDIAN)
        repeat(8 * 3 * 2) { assertTrue(values.float.isFinite()) }
    }

    @Test fun exporterRejectsInvalidMeshWithoutMutatingIt() {
        val invalid = EditableMesh(listOf(MeshPoint(0f, 0f, 0f)), listOf(MeshPolygon(listOf(0, 1, 2))))
        assertTrue(runCatching { exportEditableMeshToGlb(invalid) }.isFailure)
        assertEquals(1, invalid.vertices.size)
    }
}
