package com.nova3d.mobile

import org.json.JSONArray
import org.json.JSONObject

internal data class NovaCameraKeyframe(val frame: Int, val x: Float, val y: Float, val z: Float)

internal fun interpolateCameraKeyframes(keys: List<NovaCameraKeyframe>, frame: Int, easing: String = "Linear"): Triple<Float, Float, Float>? {
    if (keys.isEmpty()) return null
    val sorted = keys.sortedBy { it.frame }
    val before = sorted.lastOrNull { it.frame <= frame }
    val after = sorted.firstOrNull { it.frame >= frame }
    if (before == null) return Triple(after!!.x, after.y, after.z)
    if (after == null) return Triple(before.x, before.y, before.z)
    if (before.frame == after.frame) return Triple(before.x, before.y, before.z)
    val raw = ((frame - before.frame).toFloat() / (after.frame - before.frame)).coerceIn(0f, 1f)
    val t = when (easing) {
        "Ease In" -> raw * raw
        "Ease Out" -> 1f - (1f - raw) * (1f - raw)
        "Ease In-Out" -> if (raw < .5f) 2f * raw * raw else 1f - ((-2f * raw + 2f) * (-2f * raw + 2f)) / 2f
        else -> raw
    }
    fun mix(a: Float, b: Float) = a + (b - a) * t
    return Triple(mix(before.x, after.x), mix(before.y, after.y), mix(before.z, after.z))
}

internal fun saveCameraKeyframes(keys: List<NovaCameraKeyframe>): String = JSONArray().apply {
    keys.sortedBy { it.frame }.forEach { key -> put(JSONObject().apply {
        put("frame", key.frame.coerceIn(0, 120)); put("x", key.x); put("y", key.y); put("z", key.z)
    }) }
}.toString()

internal fun loadCameraKeyframes(raw: String?): List<NovaCameraKeyframe> = runCatching {
    if (raw.isNullOrBlank()) emptyList() else {
        val array = JSONArray(raw)
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            NovaCameraKeyframe(o.optInt("frame", 0).coerceIn(0, 120),
                o.optDouble("x", 0.0).toFloat(), o.optDouble("y", 0.4).toFloat(),
                o.optDouble("z", 2.75).toFloat())
        }.distinctBy { it.frame }.sortedBy { it.frame }
    }
}.getOrDefault(emptyList())

/** Reads the camera animation payload stored inside a NOVA project snapshot. */
internal fun cameraAnimationJsonFromProjectSnapshot(snapshot: JSONObject?): String =
    snapshot?.optString("camera_animation_json", "[]")?.takeIf { it.isNotBlank() } ?: "[]"
