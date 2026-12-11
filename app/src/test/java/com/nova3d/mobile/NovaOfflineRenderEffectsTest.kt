package com.nova3d.mobile

import org.junit.Assert.assertTrue
import org.junit.Test

class NovaOfflineRenderEffectsTest {
    @Test fun depthFogChangesDistantGeometryPixels() {
        val scene = listOf(ScenePrimitive("sphere", "Distant Sphere", "sphere", z = 2.0f, scale = 1.4f))
        val clear = renderNovaStill(scene, NovaRenderSettings(128, 128, ambient = 0.35f, shadowsEnabled = false))
        val foggy = renderNovaStill(scene, NovaRenderSettings(128, 128, ambient = 0.35f, fogDensity = 0.3f, shadowsEnabled = false))
        var changed = 0
        for (y in 0 until 128) for (x in 0 until 128) {
            if (clear.getPixel(x, y) != foggy.getPixel(x, y)) changed++
        }
        assertTrue("Depth fog should alter distant object pixels.", changed > 20)
        clear.recycle()
        foggy.recycle()
    }

    @Test fun projectedContactShadowAddsPixelsOutsideTheObject() {
        val scene = listOf(ScenePrimitive("cube", "Cube", "cube", y = 0.15f, z = 0.0f, scale = 1.1f))
        val noShadow = renderNovaStill(scene, NovaRenderSettings(128, 128, shadowsEnabled = false))
        val withShadow = renderNovaStill(scene, NovaRenderSettings(128, 128, shadowsEnabled = true))
        var changed = 0
        for (y in 0 until 128) for (x in 0 until 128) {
            if (noShadow.getPixel(x, y) != withShadow.getPixel(x, y)) changed++
        }
        assertTrue("Projected contact shadow should change the rendered image.", changed > 5)
        noShadow.recycle()
        withShadow.recycle()
    }
}
