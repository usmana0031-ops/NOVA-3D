package com.nova3d.mobile

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class CameraAnimationTest {
    @Test
    fun cameraAnimationSnapshotPayloadIsRestored() {
        val keys = listOf(
            NovaCameraKeyframe(frame = 0, x = 0f, y = 0.4f, z = 2.75f),
            NovaCameraKeyframe(frame = 60, x = 3f, y = 2f, z = 3f)
        )
        val snapshot = JSONObject().put("camera_animation_json", saveCameraKeyframes(keys))

        val restored = loadCameraKeyframes(cameraAnimationJsonFromProjectSnapshot(snapshot))

        assertEquals(keys, restored)
    }

    @Test
    fun olderProjectWithoutCameraAnimationRestoresEmptyTimeline() {
        assertEquals("[]", cameraAnimationJsonFromProjectSnapshot(JSONObject().put("objects_json", "[]")))
        assertEquals("[]", cameraAnimationJsonFromProjectSnapshot(null))
    }

    @Test
    fun blankCameraAnimationPayloadRestoresEmptyTimeline() {
        assertEquals("[]", cameraAnimationJsonFromProjectSnapshot(JSONObject().put("camera_animation_json", " ")))
    }
}
