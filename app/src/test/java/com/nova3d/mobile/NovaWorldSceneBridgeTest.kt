package com.nova3d.mobile

import org.junit.Assert.*
import org.junit.Test

class NovaWorldSceneBridgeTest {
    @Test fun directorCityRequestReturnsFullEditableRoadAndBuildingScene() {
        val scene = generateNovaDirectorScene("Create a city with 12 buildings, roads and parks")
        assertTrue(scene.size > 30)
        assertTrue(scene.any { it.name.contains("Road") })
        assertTrue(scene.any { it.name.contains("Building") || it.name.contains("Shop") })
        assertTrue(scene.any { it.name.contains("Park") })
    }

    @Test fun existingCharacterPresetStillUsesOriginalSceneGenerator() {
        val scene = generateNovaDirectorScene("Create a futuristic red robot character")
        assertTrue(scene.any { it.name.contains("Character", ignoreCase = true) })
    }

    @Test fun rainAndSnowParticlesMoveAcrossViewportFrames() {
        val rain = ScenePrimitive("rain", "Rain drop 1", "cylinder", y = 2f, groupId = "atmosphere")
        val snow = ScenePrimitive("snow", "Snow flake 1", "sphere", y = 3f, groupId = "atmosphere")
        assertTrue(animateAtmospherePrimitive(rain, 10).y < rain.y)
        assertTrue(animateAtmospherePrimitive(snow, 10).y < snow.y)
        assertNotEquals(rain.y, animateAtmospherePrimitive(rain, 1000).y)
    }

    @Test fun normalSceneObjectsAreNotChangedByWeatherAnimation() {
        val objectInScene = ScenePrimitive("cube", "Cube", "cube", y = 1f)
        assertEquals(objectInScene, animateAtmospherePrimitive(objectInScene, 100))
    }
}
