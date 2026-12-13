package com.nova3d.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshLabStudioHandoffTest {
    @Test
    fun sendsStoredModelToStudioAndClearsStaleModelEditsAndRigPreview() {
        val handoff = createMeshLabStudioHandoff("file:///data/user/0/com.nova3d.mobile/files/projects/p1/assets/model_test.glb")

        assertEquals("file:///data/user/0/com.nova3d.mobile/files/projects/p1/assets/model_test.glb", handoff.modelUri)
        assertEquals("[]", handoff.importedNodeEditsJson)
        assertTrue(handoff.clearRigPreview)
        assertEquals("Studio", handoff.destination)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsBlankStoredModelUri() {
        createMeshLabStudioHandoff("  ")
    }
}
