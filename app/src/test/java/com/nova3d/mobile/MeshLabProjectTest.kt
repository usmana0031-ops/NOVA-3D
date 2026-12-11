package com.nova3d.mobile

import org.junit.Assert.*
import org.junit.Test

class MeshLabProjectTest {
    @Test fun projectRoundTripsPolygonTopologyAndCoordinates() {
        val original = EditableMesh.cube().extrudeFace(0, 0.35f)
        val restored = parseEditableMeshProject(serializeEditableMeshProject(original))
        assertEquals(original.vertices, restored.vertices)
        assertEquals(original.faces, restored.faces)
        assertTrue(restored.validate().isEmpty())
    }

    @Test fun projectRejectsWrongFormatAndUnsupportedVersion() {
        assertTrue(runCatching { parseEditableMeshProject("""{"format":"other","version":1}""") }.isFailure)
        assertTrue(runCatching { parseEditableMeshProject("""{"format":"nova-mesh-project","version":2,"vertices":[],"faces":[]}""") }.isFailure)
    }

    @Test fun projectRejectsInvalidVertexReferencesAndNonFiniteCoordinates() {
        val badIndex = """{"format":"nova-mesh-project","version":1,"vertices":[[0,0,0],[1,0,0],[0,1,0]],"faces":[[0,1,9]]}"""
        val badCoordinate = """{"format":"nova-mesh-project","version":1,"vertices":[[0,0,0],[1,0,0],[0,1,0],[NaN,0,0]],"faces":[[0,1,2]]}"""
        assertTrue(runCatching { parseEditableMeshProject(badIndex) }.isFailure)
        assertTrue(runCatching { parseEditableMeshProject(badCoordinate) }.isFailure)
    }
}
