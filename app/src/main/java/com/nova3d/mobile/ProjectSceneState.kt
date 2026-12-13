package com.nova3d.mobile

import org.json.JSONObject

/**
 * A single validated representation of the editor state restored from a project.
 * Startup hydration and manual project switching both consume this parser so
 * defaults and numeric bounds cannot drift apart.
 */
internal data class ProjectSceneState(
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f,
    val rx: Float = 0f,
    val ry: Float = 0f,
    val rz: Float = 0f,
    val scale: Float = 1f,
    val cameraEyeX: Float = 0f,
    val cameraEyeY: Float = 0.4f,
    val cameraEyeZ: Float = 2.75f,
    val savedCameraEyeX: Float = 0f,
    val savedCameraEyeY: Float = 0.4f,
    val savedCameraEyeZ: Float = 2.75f,
    val lightPower: Float = 12000f,
    val lightEnabled: Boolean = false,
    val modelUri: String? = null,
    val objectsJson: String = "[]",
    val animationJson: String = "[]",
    val cameraAnimationJson: String = "[]",
    val animationEasing: String = "Linear",
    val importedNodeEdits: String = "[]"
)

internal fun parseProjectSceneState(rawSnapshot: String): ProjectSceneState? = runCatching {
    val snapshot = JSONObject(rawSnapshot)
    fun number(key: String, fallback: Double): Float {
        val raw = snapshot.opt(key)
        val parsed = when (raw) {
            null, JSONObject.NULL -> fallback
            is Number -> raw.toDouble()
            is String -> raw.toDoubleOrNull() ?: fallback
            else -> fallback
        }
        require(parsed.isFinite()) { "Project scene field '$key' must be finite." }
        val value = parsed.toFloat()
        require(value.isFinite()) { "Project scene field '$key' is outside the supported range." }
        return value
    }
    ProjectSceneState(
        x = number("x", 0.0),
        y = number("y", 0.0),
        z = number("z", 0.0),
        rx = number("rx", 0.0),
        ry = number("ry", 0.0),
        rz = number("rz", 0.0),
        scale = number("scale", 1.0).coerceIn(0.01f, 100f),
        cameraEyeX = number("camera_eye_x", 0.0),
        cameraEyeY = number("camera_eye_y", 0.4),
        cameraEyeZ = number("camera_eye_z", 2.75),
        savedCameraEyeX = number("saved_camera_eye_x", 0.0),
        savedCameraEyeY = number("saved_camera_eye_y", 0.4),
        savedCameraEyeZ = number("saved_camera_eye_z", 2.75),
        lightPower = number("light_power", 12000.0).coerceIn(1000f, 50000f),
        lightEnabled = snapshot.optBoolean("light_enabled", false),
        modelUri = snapshot.optString("model_uri").takeIf { it.isNotBlank() },
        objectsJson = snapshot.optString("objects_json", "[]"),
        animationJson = snapshot.optString("animation_json", "[]"),
        cameraAnimationJson = cameraAnimationJsonFromProjectSnapshot(snapshot),
        animationEasing = snapshot.optString("animation_easing", "Linear"),
        importedNodeEdits = snapshot.optString("imported_node_edits", "[]")
    )
}.getOrNull()
