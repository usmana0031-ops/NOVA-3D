package com.nova3d.mobile.director

import java.util.Locale

/** Pure-Kotlin scene model used by the Director (no Android dependencies, fully unit-testable). */
data class Vec3(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f) {
    fun fmt(): String = "(${fmtNum(x)}, ${fmtNum(y)}, ${fmtNum(z)})"
}

internal fun fmtNum(v: Float): String =
    String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.').ifEmpty { "0" }

val SHAPES: List<String> = listOf("cube", "sphere", "cylinder", "cone")
const val MAX_FRAME = 119 // 120 frames @ 30 FPS, same as the NOVA timeline

data class SceneObject(
    val id: String,
    val name: String,
    val type: String,
    val position: Vec3 = Vec3(),
    val rotation: Vec3 = Vec3(),
    val scale: Vec3 = Vec3(1f, 1f, 1f),
    val colorHex: String = "#9274FF",
    val metallic: Float = 0.2f,
    val roughness: Float = 0.6f,
    val visible: Boolean = true
)

data class CameraState(
    val eye: Vec3 = Vec3(0f, 0.4f, 2.75f),
    val target: Vec3 = Vec3(0f, 0f, 0f)
)

data class LightState(val enabled: Boolean = true, val intensity: Float = 12000f)

data class KeyframeData(
    val objectId: String,
    val frame: Int,
    val position: Vec3,
    val rotation: Vec3,
    val scale: Vec3
)

data class SceneState(
    val objects: List<SceneObject> = emptyList(),
    val camera: CameraState = CameraState(),
    val light: LightState = LightState(),
    val keyframes: List<KeyframeData> = emptyList(),
    val nextId: Int = 1
) {
    /** Text observation sent back to the AI after every round. */
    fun summary(): String {
        val sb = StringBuilder()
        sb.append("Objects (").append(objects.size).append("):\n")
        if (objects.isEmpty()) sb.append("- (empty scene)\n")
        for (o in objects) {
            sb.append("- ").append(o.id).append(" '").append(o.name).append("' ").append(o.type)
                .append(" pos").append(o.position.fmt())
                .append(" rot").append(o.rotation.fmt())
                .append(" scale").append(o.scale.fmt())
                .append(" color ").append(o.colorHex)
                .append(" metallic ").append(fmtNum(o.metallic))
                .append(" roughness ").append(fmtNum(o.roughness))
                .append(if (o.visible) " visible" else " hidden")
            val keys = keyframes.count { it.objectId == o.id }
            if (keys > 0) sb.append(" keyframes ").append(keys)
            sb.append('\n')
        }
        sb.append("Camera eye").append(camera.eye.fmt()).append(" target").append(camera.target.fmt()).append('\n')
        sb.append("Light ").append(if (light.enabled) "on" else "off").append(" intensity ").append(fmtNum(light.intensity))
        return sb.toString()
    }
}
