package com.nova3d.mobile

import com.nova3d.mobile.director.CameraState
import com.nova3d.mobile.director.LightState
import com.nova3d.mobile.director.SceneObject
import com.nova3d.mobile.director.SceneState
import com.nova3d.mobile.director.Vec3

/**
 * Lossless bridge for the scene fields currently editable by NOVA Director.
 * Studio-only fields (group id, X/Z rotation, non-uniform scale and visibility)
 * are preserved by merging the Director result back onto the original objects.
 */
internal object DirectorSceneAdapter {
    fun toDirectorState(
        objects: List<ScenePrimitive>,
        camera: CameraState = CameraState(),
        light: LightState = LightState()
    ): SceneState = SceneState(
        objects = objects.map { obj ->
            SceneObject(
                id = obj.id,
                name = obj.name,
                type = obj.type,
                position = Vec3(obj.x, obj.y, obj.z),
                rotation = Vec3(obj.rotationX, obj.rotation, obj.rotationZ),
                scale = Vec3(obj.scaleX * obj.scale, obj.scaleY * obj.scale, obj.scaleZ * obj.scale),
                colorHex = obj.colorHex,
                metallic = obj.metallic,
                roughness = obj.roughness,
                visible = obj.visible
            )
        },
        camera = camera,
        light = light,
        nextId = (objects.mapNotNull { it.id.removePrefix("obj").toIntOrNull() }.maxOrNull() ?: 0) + 1
    )

    /**
     * Merge a Director result without discarding Studio-only properties.
     * Existing objects retain every field not explicitly controlled by Director.
     * Newly-created Director objects receive collision-safe IDs.
     */
    fun mergeDirectorState(
        original: List<ScenePrimitive>,
        updated: SceneState
    ): List<ScenePrimitive> {
        val originalById = original.associateBy { it.id }
        val usedIds = original.mapTo(mutableSetOf()) { it.id }
        return updated.objects.map { item ->
            val previous = originalById[item.id]
            val outputId = if (previous != null) previous.id else {
                var candidate = "director-${item.id}"
                var suffix = 2
                while (candidate in usedIds) candidate = "director-${item.id}-${suffix++}"
                usedIds += candidate
                candidate
            }
            val uniform = item.scale.x
            val safeUniform = if (uniform.isFinite() && uniform > 0f) uniform else 1f
            val base = previous ?: ScenePrimitive(
                id = outputId,
                name = item.name,
                type = item.type
            )
            base.copy(
                id = outputId,
                name = item.name,
                type = item.type,
                x = item.position.x,
                y = item.position.y,
                z = item.position.z,
                rotationX = item.rotation.x,
                rotation = item.rotation.y,
                rotationZ = item.rotation.z,
                scale = safeUniform,
                scaleX = if (safeUniform == 0f) 1f else item.scale.x / safeUniform,
                scaleY = if (safeUniform == 0f) 1f else item.scale.y / safeUniform,
                scaleZ = if (safeUniform == 0f) 1f else item.scale.z / safeUniform,
                colorHex = item.colorHex,
                metallic = item.metallic,
                roughness = item.roughness,
                visible = item.visible
            )
        }
    }
}
