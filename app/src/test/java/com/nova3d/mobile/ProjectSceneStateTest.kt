package com.nova3d.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.json.JSONObject

class ProjectSceneStateTest {
    @Test
    fun restoresProjectFieldsAndDefaultsFromOneSnapshot() {
        val state = parseProjectSceneState(
            JSONObject()
                .put("x", 1.25)
                .put("scale", 2.5)
                .put("camera_eye_y", 1.1)
                .put("light_power", 24000.0)
                .put("light_enabled", true)
                .put("model_uri", "content://models/hero.glb")
                .put("objects_json", "[{\"id\":\"cube\"}]")
                .put("animation_json", "[{\"frame\":1}]")
                .put("animation_easing", "EaseIn")
                .put("imported_node_edits", "[{\"node\":\"Root\"}]")
                .toString()
        )

        assertNotNull(state)
        assertEquals(1.25f, state!!.x, 0.0001f)
        assertEquals(2.5f, state.scale, 0.0001f)
        assertEquals(1.1f, state.cameraEyeY, 0.0001f)
        assertEquals(24000f, state.lightPower, 0.0001f)
        assertEquals(true, state.lightEnabled)
        assertEquals("content://models/hero.glb", state.modelUri)
        assertEquals("[{\"id\":\"cube\"}]", state.objectsJson)
        assertEquals("[{\"frame\":1}]", state.animationJson)
        assertEquals("EaseIn", state.animationEasing)
        assertEquals("[{\"node\":\"Root\"}]", state.importedNodeEdits)
    }

    @Test
    fun missingLegacyFieldsUseStableEditorDefaults() {
        val state = parseProjectSceneState("{}")
        assertNotNull(state)
        assertEquals(ProjectSceneState(), state)
    }

    @Test
    fun invalidJsonIsRejectedWithoutPartialRestore() {
        assertNull(parseProjectSceneState("{not-json"))
    }

    @Test
    fun nonFiniteNumericFieldsAreRejected() {
        assertNull(parseProjectSceneState(JSONObject().put("x", Double.NaN).toString()))
    }

    @Test
    fun outOfRangeScaleAndLightPowerAreClamped() {
        val state = parseProjectSceneState(JSONObject().put("scale", 1000).put("light_power", 999999).toString())
        assertNotNull(state)
        assertEquals(100f, state!!.scale, 0.0001f)
        assertEquals(50000f, state.lightPower, 0.0001f)
    }
}
