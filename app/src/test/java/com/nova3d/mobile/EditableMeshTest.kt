package com.nova3d.mobile

import org.junit.Assert.*
import org.junit.Test

class EditableMeshTest {
    @Test fun cubeStartsValid() {
        val mesh=EditableMesh.cube()
        assertTrue(mesh.validate().isEmpty())
        assertEquals(8,mesh.vertices.size)
        assertEquals(6,mesh.faces.size)
    }
    @Test fun extrusionCreatesTopAndSideFaces() {
        val mesh=EditableMesh.cube().extrudeFace(1,.5f)
        assertTrue(mesh.validate().isEmpty())
        assertEquals(12,mesh.vertices.size)
        assertEquals(11,mesh.faces.size)
    }
    @Test fun insetCreatesInnerFaceAndRing() {
        val mesh=EditableMesh.cube().insetFace(1,.2f)
        assertTrue(mesh.validate().isEmpty())
        assertEquals(12,mesh.vertices.size)
        assertEquals(11,mesh.faces.size)
    }
    @Test fun subdivisionReplacesSelectedPolygonWithTriangles() {
        val mesh=EditableMesh.cube().subdivideFace(1)
        assertTrue(mesh.validate().isEmpty())
        assertEquals(9,mesh.vertices.size)
        assertEquals(9,mesh.faces.size)
    }
    @Test fun smoothingPreservesTopology() {
        val source=EditableMesh.cube()
        val smooth=source.smooth(2,.2f)
        assertTrue(smooth.validate().isEmpty())
        assertEquals(source.faces,smooth.faces)
        assertEquals(source.vertices.size,smooth.vertices.size)
    }
    @Test fun objExportHasVerticesAndFaces() {
        val obj=EditableMesh.cube().toObj()
        assertTrue(obj.contains("v "))
        assertTrue(obj.contains("f "))
    }
}
