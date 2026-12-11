package com.nova3d.mobile.ai.mesh

import com.nova3d.mobile.ScenePrimitive
import org.junit.Assert.*
import org.junit.Test

class NovaMeshLabTest {
    @Test fun primitiveConversionCreatesValidEditableTopology() {
        listOf("cube", "sphere", "cylinder", "cone").forEach { type ->
            val mesh = NovaMeshLabBridge.open(ScenePrimitive("id-$type", type, type))
            assertTrue("$type should be valid: ${mesh.validate()}", mesh.validate().isEmpty())
            assertTrue(mesh.vertices.isNotEmpty())
            assertTrue(mesh.faces.isNotEmpty())
        }
    }

    @Test fun movingVertexChangesOnlyRequestedVertexAndIncrementsRevision() {
        val mesh = NovaMeshDocument.fromPrimitive(ScenePrimitive("cube", "Cube", "cube"))
        val changed = mesh.moveVertex(0, NovaVec3(0f, 1f, 0f))
        assertEquals(mesh.vertices[0].y + 1f, changed.vertices[0].y, 0.0001f)
        assertEquals(mesh.vertices[1], changed.vertices[1])
        assertEquals(1, changed.revision)
    }

    @Test fun subdividingTriangleAddsThreeMidpointsAndThreeNetFaces() {
        val mesh = NovaMeshDocument("tri", "Triangle", listOf(NovaVec3(0f,0f,0f),NovaVec3(1f,0f,0f),NovaVec3(0f,0f,1f)), listOf(NovaMeshFace(listOf(0,1,2))))
        val changed = mesh.subdivideFace(0)
        assertEquals(6, changed.vertices.size)
        assertEquals(4, changed.faces.size)
        assertTrue(changed.validate().isEmpty())
    }

    @Test fun extrudeFaceCreatesTopAndSideWalls() {
        val mesh = NovaMeshDocument("tri", "Triangle", listOf(NovaVec3(0f,0f,0f),NovaVec3(1f,0f,0f),NovaVec3(0f,0f,1f)), listOf(NovaMeshFace(listOf(0,1,2))))
        val changed = mesh.extrudeFace(0, 0.75f)
        assertEquals(6, changed.vertices.size)
        assertEquals(4, changed.faces.size)
        assertTrue(changed.validate().isEmpty())
        assertEquals(0.75f, changed.vertices[3].y, 0.0001f)
    }

    @Test fun invalidIndicesAreReportedAndInvalidOperationsFailSafely() {
        val mesh = NovaMeshDocument("bad", "Bad", listOf(NovaVec3(0f,0f,0f)), listOf(NovaMeshFace(listOf(0,1,9))))
        assertTrue(mesh.validate().isNotEmpty())
        assertThrows(IllegalArgumentException::class.java) { mesh.moveVertex(9, NovaVec3(0f,0f,0f)) }
        assertThrows(IllegalArgumentException::class.java) { mesh.extrudeFace(0, Float.NaN) }
    }

    @Test fun objExportContainsVerticesAndFaces() {
        val mesh = NovaMeshDocument.fromPrimitive(ScenePrimitive("cube", "Cube", "cube"))
        val obj = mesh.toObj()
        assertTrue(obj.contains("\nv "))
        assertTrue(obj.contains("\nf "))
    }
}
