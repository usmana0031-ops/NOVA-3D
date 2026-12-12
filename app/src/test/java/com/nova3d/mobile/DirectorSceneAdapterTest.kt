package com.nova3d.mobile

import com.nova3d.mobile.director.SceneObject
import com.nova3d.mobile.director.SceneEngine
import com.nova3d.mobile.director.SceneState
import com.nova3d.mobile.director.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectorSceneAdapterTest {
    @Test fun roundTripPreservesStudioOnlyFieldsAndEffectiveScale() {
        val source = ScenePrimitive(
            id = "existing-1", name = "Hero", type = "cube",
            x = 1f, y = 2f, z = 3f, rotationX = 12f, rotation = 25f, rotationZ = 7f,
            scale = 2f, scaleX = 1.5f, scaleY = 0.75f, scaleZ = 1.25f,
            groupId = "group-a", visible = false, colorHex = "#112233",
            metallic = 0.8f, roughness = 0.2f
        )
        val director = DirectorSceneAdapter.toDirectorState(listOf(source))
        val merged = DirectorSceneAdapter.mergeDirectorState(listOf(source), director).single()
        assertEquals(source.id, merged.id)
        assertEquals(source.groupId, merged.groupId)
        assertEquals(source.rotationX, merged.rotationX)
        assertEquals(source.rotation, merged.rotation)
        assertEquals(source.rotationZ, merged.rotationZ)
        assertEquals(source.scale * source.scaleX, merged.scale * merged.scaleX, 0.0001f)
        assertEquals(source.scale * source.scaleY, merged.scale * merged.scaleY, 0.0001f)
        assertEquals(source.scale * source.scaleZ, merged.scale * merged.scaleZ, 0.0001f)
        assertEquals(source.visible, merged.visible)
    }

    @Test fun directorStartsNewObjectIdsAfterExistingStudioIds() {
        val source = listOf(
            ScenePrimitive(id = "obj1", name = "Existing 1", type = "cube"),
            ScenePrimitive(id = "obj4", name = "Existing 4", type = "sphere")
        )
        val engine = SceneEngine(DirectorSceneAdapter.toDirectorState(source))
        val command = com.nova3d.mobile.director.NovaCommand(
            "add_object", mapOf("type" to "cube")
        )
        val result = engine.apply(command)
        assertTrue(result.ok)
        assertEquals("obj5", engine.state.objects.last().id)
    }

    @Test fun directorChangesMergeOntoOriginalAndNewObjectsGetSafeIds() {
        val source = ScenePrimitive(
            id = "existing-1", name = "Hero", type = "cube",
            groupId = "group-a", rotationX = 17f, scale = 2f, scaleX = 1.5f
        )
        val updated = SceneState(objects = listOf(
            SceneObject(
                id = "existing-1", name = "Hero Updated", type = "cube",
                position = Vec3(4f, 5f, 6f), rotation = Vec3(17f, 0f, 0f), scale = Vec3(2f, 2f, 2f)
            ),
            SceneObject(id = "obj1", name = "New", type = "sphere")
        ))
        val merged = DirectorSceneAdapter.mergeDirectorState(listOf(source), updated)
        assertEquals("Hero Updated", merged[0].name)
        assertEquals("group-a", merged[0].groupId)
        assertEquals(17f, merged[0].rotationX)
        assertEquals(4f, merged[0].x)
        assertTrue(merged[1].id.startsWith("director-"))
        assertEquals(2, merged.map { it.id }.distinct().size)
    }
}
