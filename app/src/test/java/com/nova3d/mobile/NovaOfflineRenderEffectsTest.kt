package com.nova3d.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NovaOfflineRenderEffectsTest {
    @Test fun depthFogIsDisabledForNearObjectsAndIncreasesWithDistance() {
        assertEquals(0f, novaDepthFogAmount(0.3f, 4f), 0.0001f)
        assertEquals(0f, novaDepthFogAmount(0f, 12f), 0.0001f)
        val near = novaDepthFogAmount(0.2f, 6f)
        val far = novaDepthFogAmount(0.2f, 10f)
        assertTrue(near > 0f)
        assertTrue(far > near)
    }

    @Test fun projectedShadowMovesAwayFromDirectionalLightAndStaysOnGroundPlane() {
        val objectPrimitive = ScenePrimitive("cube", "Cube", "cube", x = 0f, y = 1f, z = 0f, scale = 1f)
        val footprint = novaProjectedShadowFootprint(objectPrimitive, lx = -0.4f, ly = 0.8f, lz = 0.5f)
        assertTrue("Shadow should move away from the light on the X axis.", footprint.center.first > objectPrimitive.x)
        assertTrue("Shadow should move away from the light on the Z axis.", footprint.center.third < objectPrimitive.z)
        assertEquals(17, footprint.ring.size)
        assertTrue(footprint.ring.all { it.second == -0.62f })
        assertEquals(footprint.ring.first().first, footprint.ring.last().first, 0.0001f)
        assertEquals(footprint.ring.first().third, footprint.ring.last().third, 0.0001f)
    }

    @Test fun projectedShadowRejectsInvalidLightAndSegmentInputs() {
        val objectPrimitive = ScenePrimitive("cube", "Cube", "cube")
        assertTrue(runCatching { novaProjectedShadowFootprint(objectPrimitive, 0f, 0f, 1f) }.isFailure)
        assertTrue(runCatching { novaProjectedShadowFootprint(objectPrimitive, 0f, 1f, 0f, segments = 4) }.isFailure)
    }
}
