package com.nova3d.mobile

import org.junit.Assert.assertEquals
import org.junit.Test
import org.json.JSONObject

class ProjectOpenStateTest {
    @Test
    fun switchingBetweenProjectsRestoresEachProjectsOwnSnapshot() {
        val projectA = NovaProject("a", "A", JSONObject()
            .put("x", 12.5).put("model_uri", "file:///a.glb")
            .put("objects_json", "[{\"id\":\"a-object\"}]").toString())
        val projectB = NovaProject("b", "B", JSONObject()
            .put("x", -4.0).put("model_uri", "file:///b.glb")
            .put("objects_json", "[{\"id\":\"b-object\"}]").toString())

        val stateAFirst = projectSceneStateForOpen(projectA)
        val stateB = projectSceneStateForOpen(projectB)
        val stateAAfterReturn = projectSceneStateForOpen(projectA)

        assertEquals(12.5f, stateAFirst.x, 0.0001f)
        assertEquals("file:///a.glb", stateAFirst.modelUri)
        assertEquals(-4.0f, stateB.x, 0.0001f)
        assertEquals("file:///b.glb", stateB.modelUri)
        assertEquals(stateAFirst, stateAAfterReturn)
    }

    @Test
    fun missingOrInvalidProjectSnapshotUsesCleanDefaults() {
        assertEquals(ProjectSceneState(), projectSceneStateForOpen(NovaProject("new", "New")))
        assertEquals(ProjectSceneState(), projectSceneStateForOpen(NovaProject("bad", "Bad", "{broken")))
    }
}
