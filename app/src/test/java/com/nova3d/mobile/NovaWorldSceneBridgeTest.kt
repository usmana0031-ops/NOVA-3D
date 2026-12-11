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
}
