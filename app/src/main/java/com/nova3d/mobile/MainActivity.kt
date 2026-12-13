package com.nova3d.mobile

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.google.android.filament.LightManager
import com.nova3d.mobile.director.AiRequest
import com.nova3d.mobile.director.OfflineRuleProvider
import com.nova3d.mobile.director.PlanParser
import com.nova3d.mobile.director.SceneEngine
import com.nova3d.mobile.director.GeminiProvider
import com.nova3d.mobile.director.Series as NovaSeries
import com.nova3d.mobile.director.SeriesJson
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import io.github.sceneview.node.ModelNode as SceneModelNode
import io.github.sceneview.node.Node as SceneNode
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale

private val Ink = Color(0xFF090B13)
private val Panel = Color(0xFF141927)
private val Violet = Color(0xFF9274FF)
private val Cyan = Color(0xFF56D9E8)
private val Muted = Color(0xFF929AAF)
private val NovaMaterialPalette = listOf("#56D9E8", "#9274FF", "#FF6677", "#65D68A", "#FFC66D", "#E8EDF7", "#53657F", "#252B3B")
private fun novaColor(hex: String): Color = runCatching {
    Color(android.graphics.Color.parseColor(hex))
}.getOrDefault(Cyan)
private fun novaDisplayColor(hex: String, selected: Boolean): Color {
    val base = novaColor(hex)
    return if (selected) Color((base.red + 1f) * 0.5f, (base.green + 1f) * 0.5f, (base.blue + 1f) * 0.5f, base.alpha) else base
}

internal fun applyMaterialPreset(obj: ScenePrimitive, preset: String): ScenePrimitive = when (preset.lowercase()) {
    "metal" -> obj.copy(metallic = 0.92f, roughness = 0.22f)
    "plastic" -> obj.copy(metallic = 0.08f, roughness = 0.24f)
    "matte" -> obj.copy(metallic = 0.02f, roughness = 0.88f)
    "ceramic" -> obj.copy(metallic = 0.12f, roughness = 0.18f)
    "rubber" -> obj.copy(metallic = 0f, roughness = 0.96f)
    "glossy" -> obj.copy(metallic = 0.05f, roughness = 0.06f)
    else -> obj
}

private fun serializeImportedModelNodeEdits(root: SceneModelNode?): String = JSONArray().apply {
    root?.nodes?.forEachIndexed { index, node ->
        put(JSONObject().apply {
            put("index", index)
            put("name", node.name ?: "")
            put("visible", node.isVisible)
            put("px", node.position.x); put("py", node.position.y); put("pz", node.position.z)
            put("rx", node.rotation.x); put("ry", node.rotation.y); put("rz", node.rotation.z)
            put("sx", node.scale.x); put("sy", node.scale.y); put("sz", node.scale.z)
        })
    }
}.toString()

private fun restoreImportedModelNodeEdits(root: SceneModelNode?, raw: String?) {
    if (root == null || raw.isNullOrBlank()) return
    val entries = runCatching { JSONArray(raw) }.getOrNull() ?: return
    for (entryIndex in 0 until entries.length()) {
        val item = entries.optJSONObject(entryIndex) ?: continue
        val nodeIndex = item.optInt("index", -1)
        val node = root.nodes.getOrNull(nodeIndex) ?: continue
        val expectedName = item.optString("name")
        if (expectedName.isNotBlank() && node.name != expectedName) continue
        node.isVisible = item.optBoolean("visible", true)
        node.position = Position(
            item.optDouble("px", node.position.x.toDouble()).toFloat(),
            item.optDouble("py", node.position.y.toDouble()).toFloat(),
            item.optDouble("pz", node.position.z.toDouble()).toFloat()
        )
        node.rotation = Rotation(
            item.optDouble("rx", node.rotation.x.toDouble()).toFloat(),
            item.optDouble("ry", node.rotation.y.toDouble()).toFloat(),
            item.optDouble("rz", node.rotation.z.toDouble()).toFloat()
        )
        node.scale = Scale(
            item.optDouble("sx", node.scale.x.toDouble()).toFloat(),
            item.optDouble("sy", node.scale.y.toDouble()).toFloat(),
            item.optDouble("sz", node.scale.z.toDouble()).toFloat()
        )
    }
}



internal data class ScenePrimitive(
    val id: String, val name: String, val type: String,
    val x: Float = 0f, val y: Float = 0f, val z: Float = 0f,
    val rotation: Float = 0f, val scale: Float = 1f, val groupId: String? = null,
    val rotationX: Float = 0f, val rotationZ: Float = 0f,
    val scaleX: Float = 1f, val scaleY: Float = 1f, val scaleZ: Float = 1f,
    val colorHex: String = "#56D9E8",
    val metallic: Float = 0.12f,
    val roughness: Float = 0.48f,
    val visible: Boolean = true
)

internal data class NovaKeyframe(
    val objectId: String, val frame: Int,
    val x: Float, val y: Float, val z: Float,
    val rotationX: Float, val rotationY: Float, val rotationZ: Float,
    val scale: Float, val scaleX: Float, val scaleY: Float, val scaleZ: Float
) {
    fun applyTo(obj: ScenePrimitive) = obj.copy(
        x = x, y = y, z = z, rotationX = rotationX, rotation = rotationY, rotationZ = rotationZ,
        scale = scale, scaleX = scaleX, scaleY = scaleY, scaleZ = scaleZ
    )
    companion object {
        fun capture(obj: ScenePrimitive, frame: Int) = NovaKeyframe(
            obj.id, frame, obj.x, obj.y, obj.z, obj.rotationX, obj.rotation, obj.rotationZ,
            obj.scale, obj.scaleX, obj.scaleY, obj.scaleZ
        )
    }
}

internal fun interpolateKeyframes(obj: ScenePrimitive, keys: List<NovaKeyframe>, frame: Int, easing: String = "Linear"): ScenePrimitive {
    val sorted = keys.sortedBy { it.frame }
    val before = sorted.lastOrNull { it.frame <= frame }
    val after = sorted.firstOrNull { it.frame >= frame }
    if (before == null) return after?.applyTo(obj) ?: obj
    if (after == null) return before.applyTo(obj)
    if (before.frame == after.frame) return before.applyTo(obj)
    val rawT = ((frame - before.frame).toFloat() / (after.frame - before.frame)).coerceIn(0f, 1f)
    val t = when (easing) {
        "Ease In" -> rawT * rawT
        "Ease Out" -> 1f - (1f - rawT) * (1f - rawT)
        "Ease In-Out" -> if (rawT < 0.5f) 2f * rawT * rawT else 1f - ((-2f * rawT + 2f) * (-2f * rawT + 2f)) / 2f
        else -> rawT
    }
    fun mix(a: Float, b: Float) = a + (b - a) * t
    fun mixAngle(a: Float, b: Float): Float {
        val delta = ((b - a + 540f) % 360f) - 180f
        return ((a + delta * t + 180f) % 360f + 360f) % 360f - 180f
    }
    return obj.copy(
        x = mix(before.x, after.x), y = mix(before.y, after.y), z = mix(before.z, after.z),
        rotationX = mixAngle(before.rotationX, after.rotationX), rotation = mixAngle(before.rotationY, after.rotationY),
        rotationZ = mixAngle(before.rotationZ, after.rotationZ), scale = mix(before.scale, after.scale),
        scaleX = mix(before.scaleX, after.scaleX), scaleY = mix(before.scaleY, after.scaleY),
        scaleZ = mix(before.scaleZ, after.scaleZ)
    )
}

private fun loadAnimationKeyframes(raw: String?): List<NovaKeyframe> = runCatching {
    if (raw.isNullOrBlank()) emptyList() else {
        val array = JSONArray(raw)
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            NovaKeyframe(o.getString("objectId"), o.optInt("frame", 0).coerceIn(0, 120),
                o.optDouble("x", 0.0).toFloat(), o.optDouble("y", 0.0).toFloat(), o.optDouble("z", 0.0).toFloat(),
                o.optDouble("rotationX", 0.0).toFloat(), o.optDouble("rotationY", 0.0).toFloat(), o.optDouble("rotationZ", 0.0).toFloat(),
                o.optDouble("scale", 1.0).toFloat(), o.optDouble("scaleX", 1.0).toFloat(),
                o.optDouble("scaleY", 1.0).toFloat(), o.optDouble("scaleZ", 1.0).toFloat())
        }
    }
}.getOrDefault(emptyList())

private fun saveAnimationKeyframes(keys: List<NovaKeyframe>): String = JSONArray().apply {
    keys.forEach { key -> put(JSONObject().apply {
        put("objectId", key.objectId); put("frame", key.frame)
        put("x", key.x); put("y", key.y); put("z", key.z)
        put("rotationX", key.rotationX); put("rotationY", key.rotationY); put("rotationZ", key.rotationZ)
        put("scale", key.scale); put("scaleX", key.scaleX); put("scaleY", key.scaleY); put("scaleZ", key.scaleZ)
    }) }
}.toString()


private data class NovaObjMesh(val vertices: List<Triple<Float, Float, Float>>, val faces: List<List<Int>>)

private fun novaPrimitiveMesh(type: String, segments: Int = 24): NovaObjMesh {
    return when (type) {
        "sphere" -> {
            val rings = 12
            val vertices = buildList {
                for (ring in 0..rings) {
                    val phi = Math.PI * ring / rings
                    for (segment in 0..segments) {
                        val theta = 2.0 * Math.PI * segment / segments
                        add(Triple((0.5 * kotlin.math.sin(phi) * kotlin.math.cos(theta)).toFloat(),
                            (0.5 * kotlin.math.cos(phi)).toFloat(),
                            (0.5 * kotlin.math.sin(phi) * kotlin.math.sin(theta)).toFloat()))
                    }
                }
            }
            val faces = buildList {
                for (ring in 0 until rings) for (segment in 0 until segments) {
                    val a = ring * (segments + 1) + segment
                    val b = a + segments + 1
                    add(listOf(a, b, b + 1)); add(listOf(a, b + 1, a + 1))
                }
            }
            NovaObjMesh(vertices, faces)
        }
        "cylinder", "cone" -> {
            val vertices = buildList {
                for (segment in 0 until segments) {
                    val angle = 2.0 * Math.PI * segment / segments
                    add(Triple((0.5 * kotlin.math.cos(angle)).toFloat(), -0.5f, (0.5 * kotlin.math.sin(angle)).toFloat()))
                }
                if (type == "cylinder") {
                    for (segment in 0 until segments) {
                        val angle = 2.0 * Math.PI * segment / segments
                        add(Triple((0.5 * kotlin.math.cos(angle)).toFloat(), 0.5f, (0.5 * kotlin.math.sin(angle)).toFloat()))
                    }
                } else add(Triple(0f, 0.5f, 0f))
                add(Triple(0f, -0.5f, 0f))
                if (type == "cylinder") add(Triple(0f, 0.5f, 0f))
            }
            val faces = buildList {
                val topStart = if (type == "cylinder") segments else -1
                val bottomCenter = if (type == "cylinder") segments * 2 else segments + 1
                val topCenter = bottomCenter + 1
                for (i in 0 until segments) {
                    val next = (i + 1) % segments
                    add(listOf(i, next, bottomCenter))
                    if (type == "cylinder") {
                        add(listOf(topStart + i, topCenter, topStart + next))
                        add(listOf(i, topStart + i, topStart + next, next))
                    } else add(listOf(i, segments, next))
                }
            }
            NovaObjMesh(vertices, faces)
        }
        else -> NovaObjMesh(
            listOf(
                Triple(-0.5f,-0.5f,-0.5f), Triple(0.5f,-0.5f,-0.5f),
                Triple(0.5f,0.5f,-0.5f), Triple(-0.5f,0.5f,-0.5f),
                Triple(-0.5f,-0.5f,0.5f), Triple(0.5f,-0.5f,0.5f),
                Triple(0.5f,0.5f,0.5f), Triple(-0.5f,0.5f,0.5f)
            ),
            listOf(listOf(0,3,2,1), listOf(4,5,6,7), listOf(0,1,5,4),
                listOf(3,7,6,2), listOf(0,4,7,3), listOf(1,2,6,5))
        )
    }
}

private fun exportNovaPrimitivesToObj(objects: List<ScenePrimitive>): String {
    val out = StringBuilder("# NOVA 3D mesh export\n# Visible NOVA primitive objects only\n")
    var vertexOffset = 1
    objects.filter { it.visible }.forEach { obj ->
        val mesh = novaPrimitiveMesh(obj.type)
        out.append("\no ").append(obj.name.replace(Regex("[^A-Za-z0-9_-]"), "_")).append('\n')
        mesh.vertices.forEach { (vx, vy, vz) ->
            var px = vx * obj.scale * obj.scaleX
            var py = vy * obj.scale * obj.scaleY
            var pz = vz * obj.scale * obj.scaleZ
            val rx = Math.toRadians(obj.rotationX.toDouble())
            val ry = Math.toRadians(obj.rotation.toDouble())
            val rz = Math.toRadians(obj.rotationZ.toDouble())
            val y1 = py * kotlin.math.cos(rx).toFloat() - pz * kotlin.math.sin(rx).toFloat()
            val z1 = py * kotlin.math.sin(rx).toFloat() + pz * kotlin.math.cos(rx).toFloat()
            py = y1; pz = z1
            val x2 = px * kotlin.math.cos(ry).toFloat() + pz * kotlin.math.sin(ry).toFloat()
            val z2 = -px * kotlin.math.sin(ry).toFloat() + pz * kotlin.math.cos(ry).toFloat()
            px = x2; pz = z2
            val x3 = px * kotlin.math.cos(rz).toFloat() - py * kotlin.math.sin(rz).toFloat()
            val y3 = px * kotlin.math.sin(rz).toFloat() + py * kotlin.math.cos(rz).toFloat()
            out.append("v ").append(obj.x + x3).append(' ').append(obj.y + y3).append(' ').append(obj.z + pz).append('\n')
        }
        mesh.faces.forEach { face ->
            out.append("f")
            face.forEach { index -> out.append(' ').append(vertexOffset + index) }
            out.append('\n')
        }
        vertexOffset += mesh.vertices.size
    }
    return out.toString()
}

internal fun generateDirectorScene(prompt: String): List<ScenePrimitive> {
    val text = prompt.lowercase()
    val result = mutableListOf<ScenePrimitive>()
    fun add(name: String, type: String, x: Float, y: Float, z: Float,
            sx: Float = 1f, sy: Float = 1f, sz: Float = 1f, color: String = "#56D9E8",
            metallic: Float = 0.12f, roughness: Float = 0.48f) {
        result += ScenePrimitive(
            id = java.util.UUID.randomUUID().toString(), name = name, type = type,
            x = x, y = y, z = z, scaleX = sx, scaleY = sy, scaleZ = sz,
            colorHex = color, metallic = metallic, roughness = roughness
        )
    }
    when {
        listOf("robot", "android", "mech", "character", "person", "human").any(text::contains) -> {
            // Offline articulated-style character assembled from editable NOVA primitives.
            val accent = if (text.contains("red")) "#FF6677" else "#56D9E8"
            add("Character Torso", "cube", 0f, 0.25f, 0f, 0.48f, 0.68f, 0.28f, "#53657F", 0.42f, 0.34f)
            add("Character Head", "sphere", 0f, 0.92f, 0f, 0.34f, 0.38f, 0.32f, "#E8EDF7", 0.12f, 0.52f)
            add("Character Visor", "cube", 0f, 0.96f, 0.275f, 0.42f, 0.12f, 0.035f, accent, 0.72f, 0.18f)
            for (side in listOf(-1, 1)) {
                val x = side * 0.38f
                add(if (side < 0) "Left Shoulder" else "Right Shoulder", "sphere", x, 0.52f, 0f, 0.2f, 0.2f, 0.2f, accent, 0.38f, 0.3f)
                add(if (side < 0) "Left Arm" else "Right Arm", "cylinder", x * 1.35f, 0.12f, 0f, 0.13f, 0.48f, 0.13f, "#929AAF", 0.55f, 0.3f)
                add(if (side < 0) "Left Hand" else "Right Hand", "sphere", x * 1.45f, -0.18f, 0f, 0.15f, 0.15f, 0.15f, accent)
                add(if (side < 0) "Left Leg" else "Right Leg", "cylinder", side * 0.17f, -0.48f, 0f, 0.16f, 0.5f, 0.16f, "#252B3B", 0.32f, 0.4f)
                add(if (side < 0) "Left Boot" else "Right Boot", "cube", side * 0.17f, -0.78f, 0.08f, 0.2f, 0.12f, 0.32f, "#FFC66D", 0.55f, 0.26f)
            }
            add("Character Chest Core", "sphere", 0f, 0.3f, 0.29f, 0.12f, 0.12f, 0.08f, "#FFC66D", 0.8f, 0.18f)
        }
        listOf("space", "planet", "moon", "galaxy", "solar").any(text::contains) -> {
            add("Space Display Base", "cylinder", 0f, -0.55f, 0f, 2.2f, 0.14f, 2.2f, "#252B3B", 0.68f, 0.22f)
            add("Hero Planet", "sphere", 0f, 0.35f, 0f, 0.88f, 0.88f, 0.88f, "#53657F", 0.18f, 0.72f)
            add("Planet Atmosphere", "sphere", 0f, 0.35f, 0f, 0.94f, 0.94f, 0.94f, "#56D9E8", 0.05f, 0.22f)
            add("Orbit Ring", "cylinder", 0f, 0.35f, 0f, 1.42f, 0.035f, 1.42f, "#FFC66D", 0.8f, 0.2f)
            for (i in 0..5) {
                val angle = i * (Math.PI / 3.0)
                val px = (1.65 * kotlin.math.cos(angle)).toFloat()
                val pz = (1.65 * kotlin.math.sin(angle)).toFloat()
                add("Orbit Moon ${i + 1}", "sphere", px, 0.35f + (i % 2) * 0.2f, pz, 0.12f + (i % 3) * 0.035f, 0.12f + (i % 3) * 0.035f, 0.12f + (i % 3) * 0.035f, if (i % 2 == 0) "#9274FF" else "#E8EDF7")
            }
            add("Distant Star Cluster", "sphere", -1.8f, 1.45f, -1.2f, 0.18f, 0.18f, 0.18f, "#FFC66D", 0.7f, 0.2f)
        }
        listOf("vehicle", "car", "truck", "race car", "automobile").any(text::contains) -> {
            val bodyColor = if (text.contains("blue")) "#56D9E8" else if (text.contains("red")) "#FF6677" else "#9274FF"
            add("Vehicle Chassis", "cube", 0f, -0.02f, 0f, 1.9f, 0.32f, 0.78f, bodyColor, 0.62f, 0.24f)
            add("Vehicle Cabin", "cube", -0.12f, 0.34f, 0f, 0.92f, 0.48f, 0.68f, "#53657F", 0.38f, 0.2f)
            add("Front Windscreen", "cube", 0.36f, 0.4f, 0f, 0.06f, 0.3f, 0.55f, "#56D9E8", 0.12f, 0.12f)
            for (side in listOf(-1, 1)) for (axle in listOf(-0.62f, 0.62f)) {
                add(if (side < 0) "Near Wheel" else "Far Wheel", "cylinder", axle, -0.28f, side * 0.42f, 0.22f, 0.14f, 0.22f, "#090B13", 0.18f, 0.68f)
                add("Wheel Hub", "cylinder", axle, -0.28f, side * 0.43f, 0.1f, 0.15f, 0.1f, "#FFC66D", 0.82f, 0.2f)
            }
            add("Front Headlight L", "sphere", 0.98f, 0.02f, -0.23f, 0.08f, 0.08f, 0.08f, "#FFC66D", 0.35f, 0.2f)
            add("Front Headlight R", "sphere", 0.98f, 0.02f, 0.23f, 0.08f, 0.08f, 0.08f, "#FFC66D", 0.35f, 0.2f)
        }
        listOf("house", "home", "cottage", "building house").any(text::contains) -> {
            add("House Foundation", "cube", 0f, -0.12f, 0f, 1.7f, 0.22f, 1.35f, "#53657F")
            add("House Walls", "cube", 0f, 0.48f, 0f, 1.5f, 1.05f, 1.2f, "#E8EDF7", 0.05f, 0.72f)
            add("Roof", "cone", 0f, 1.32f, 0f, 1.08f, 0.72f, 1.08f, "#FF6677", 0.18f, 0.48f)
            add("Front Door", "cube", 0f, 0.25f, 0.62f, 0.32f, 0.62f, 0.06f, "#9274FF")
            for (side in listOf(-1, 1)) {
                add("Front Window", "cube", side * 0.48f, 0.62f, 0.625f, 0.3f, 0.3f, 0.045f, "#56D9E8", 0.18f, 0.18f)
            }
            add("Chimney", "cube", 0.48f, 1.48f, -0.28f, 0.18f, 0.62f, 0.18f, "#929AAF")
            add("Path", "cube", 0f, -0.48f, 1.1f, 0.36f, 0.06f, 0.8f, "#929AAF")
        }
        listOf("city", "cityscape", "skyscraper", "buildings").any(text::contains) -> {
            add("City Ground", "cube", 0f, -0.58f, 0f, 4.8f, 0.12f, 4.8f, "#252B3B")
            val palette = listOf("#53657F", "#53657F", "#9274FF", "#56D9E8", "#252B3B")
            for (row in 0..2) for (col in 0..2) {
                val height = 0.8f + ((row * 3 + col) % 4) * 0.34f
                add("Tower ${row * 3 + col + 1}", "cube", (col - 1) * 1.25f, -0.5f + height / 2f, (row - 1) * 1.25f,
                    0.72f, height, 0.72f, palette[(row + col) % palette.size], 0.32f, 0.38f)
            }
            for (i in 0..5) add("Street Light ${i + 1}", "cylinder", -2.1f + i * 0.84f, -0.05f, 2.05f, 0.045f, 0.55f, 0.045f, "#FFC66D", 0.65f, 0.25f)
        }
        listOf("room", "interior", "bedroom", "office", "studio").any(text::contains) -> {
            add("Floor", "cube", 0f, -0.62f, 0f, 4.2f, 0.12f, 4.2f, "#53657F")
            add("Back Wall", "cube", 0f, 0.65f, -2.02f, 4.2f, 2.5f, 0.12f, "#252B3B")
            add("Left Wall", "cube", -2.02f, 0.65f, 0f, 0.12f, 2.5f, 4.2f, "#343D52")
            add("Desk Top", "cube", 0f, -0.02f, -0.72f, 1.8f, 0.12f, 0.82f, "#9274FF", 0.25f, 0.42f)
            for (x in listOf(-0.76f, 0.76f)) for (z in listOf(-1.02f, -0.42f))
                add("Desk Leg", "cube", x, -0.34f, z, 0.09f, 0.58f, 0.09f, "#53657F", 0.55f, 0.3f)
            add("Display", "cube", 0f, 0.48f, -1.15f, 0.9f, 0.58f, 0.08f, "#090B13", 0.35f, 0.2f)
            add("Chair Seat", "cube", 0f, -0.18f, 0.55f, 0.82f, 0.12f, 0.72f, "#FF6677")
            add("Chair Back", "cube", 0f, 0.32f, 0.88f, 0.82f, 0.72f, 0.12f, "#FF6677")
        }
        listOf("nature", "forest", "garden", "tree", "park").any(text::contains) -> {
            add("Terrain", "cube", 0f, -0.62f, 0f, 4.8f, 0.12f, 4.8f, "#65D68A")
            for (i in 0..4) {
                val x = (i - 2) * 0.82f
                val z = if (i % 2 == 0) -0.7f else 0.65f
                add("Tree Trunk ${i + 1}", "cylinder", x, -0.05f, z, 0.16f, 1.05f, 0.16f, "#A8754F")
                add("Tree Crown ${i + 1}", "sphere", x, 0.68f, z, 0.72f, 0.78f, 0.72f, if (i % 2 == 0) "#65D68A" else "#3EAE79")
            }
            for (i in 0..3) add("Garden Rock ${i + 1}", "sphere", -1.5f + i, -0.43f, 1.45f, 0.28f, 0.18f, 0.24f, "#929AAF")
        }
        listOf("product", "product shot", "showcase", "bottle", "phone").any(text::contains) -> {
            add("Display Plinth", "cylinder", 0f, -0.42f, 0f, 1.15f, 0.22f, 1.15f, "#53657F", 0.7f, 0.22f)
            if (text.contains("bottle")) {
                add("Bottle Body", "cylinder", 0f, 0.35f, 0f, 0.48f, 1.25f, 0.48f, "#56D9E8", 0.72f, 0.18f)
                add("Bottle Neck", "cylinder", 0f, 1.08f, 0f, 0.2f, 0.28f, 0.2f, "#E8EDF7", 0.8f, 0.15f)
            } else {
                add("Hero Product", "cube", 0f, 0.45f, 0f, 0.9f, 1.35f, 0.34f, "#252B3B", 0.68f, 0.2f)
                add("Product Screen", "cube", 0f, 0.48f, 0.19f, 0.72f, 1.05f, 0.035f, "#56D9E8", 0.35f, 0.18f)
            }
            add("Accent Sphere", "sphere", 1.1f, 0.25f, 0.25f, 0.28f, 0.28f, 0.28f, "#FFC66D", 0.7f, 0.2f)
        }
        else -> {
            add("Stage Base", "cube", 0f, -0.58f, 0f, 3.8f, 0.14f, 3.8f, "#252B3B")
            for (i in 0..3) {
                val angle = i * (Math.PI / 2.0)
                val px = (1.05 * kotlin.math.cos(angle)).toFloat()
                val pz = (1.05 * kotlin.math.sin(angle)).toFloat()
                add("Floating Form ${i + 1}", if (i % 2 == 0) "cube" else "sphere",
                    px, 0.1f + i * 0.18f, pz, 0.58f, 0.58f + i * 0.12f, 0.58f,
                    listOf("#56D9E8", "#9274FF", "#FF6677", "#FFC66D")[i], 0.42f, 0.28f)
            }
            add("Center Column", "cylinder", 0f, 0.12f, 0f, 0.28f, 1.2f, 0.28f, "#E8EDF7", 0.55f, 0.22f)
            add("Top Accent", "cone", 0f, 0.88f, 0f, 0.52f, 0.6f, 0.52f, "#9274FF", 0.4f, 0.25f)
        }
    }
    return result
}

internal fun directorCommandsFromPrimitives(
    primitives: List<ScenePrimitive>,
    firstId: Int
): List<com.nova3d.mobile.director.NovaCommand> = buildList {
    fun validated(name: String, args: Map<String, Any?>) {
        when (val result = com.nova3d.mobile.director.CommandRegistry.validate(name, args)) {
            is com.nova3d.mobile.director.ValidationResult.Ok -> add(result.command)
            is com.nova3d.mobile.director.ValidationResult.Error -> error(result.message)
        }
    }
    primitives.forEachIndexed { index, obj ->
        val id = "obj${firstId + index}"
        validated("add_object", mapOf(
            "type" to obj.type, "name" to obj.name, "color" to obj.colorHex,
            "x" to obj.x, "y" to obj.y, "z" to obj.z
        ))
        validated("scale", mapOf(
            "target" to id, "x" to obj.scale * obj.scaleX,
            "y" to obj.scale * obj.scaleY, "z" to obj.scale * obj.scaleZ
        ))
        validated("set_material", mapOf(
            "target" to id, "metallic" to obj.metallic, "roughness" to obj.roughness
        ))
    }
}

private fun exportNovaPrimitivesToGlb(objects: List<ScenePrimitive>): ByteArray {
    val visible = objects.filter { it.visible }
    require(visible.isNotEmpty()) { "There are no visible NOVA primitives to export." }
    val binary = java.io.ByteArrayOutputStream()
    val bufferViews = JSONArray()
    val accessors = JSONArray()
    val materials = JSONArray()
    val meshes = JSONArray()
    val nodes = JSONArray()
    val sceneNodes = JSONArray()
    fun alignBinary() {
        while (binary.size() % 4 != 0) binary.write(0)
    }
    fun addFloatAccessor(values: List<Float>, type: String, count: Int, target: Int?, min: List<Float>? = null, max: List<Float>? = null): Int {
        alignBinary()
        val offset = binary.size()
        val bytes = java.nio.ByteBuffer.allocate(values.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        values.forEach { bytes.putFloat(it) }
        binary.write(bytes.array())
        val viewIndex = bufferViews.length()
        val view = JSONObject().put("buffer", 0).put("byteOffset", offset).put("byteLength", values.size * 4)
        if (target != null) view.put("target", target)
        bufferViews.put(view)
        val accessor = JSONObject().put("bufferView", viewIndex).put("componentType", 5126).put("count", count).put("type", type)
        if (min != null) accessor.put("min", JSONArray(min))
        if (max != null) accessor.put("max", JSONArray(max))
        val index = accessors.length()
        accessors.put(accessor)
        return index
    }
    fun addIndexAccessor(values: List<Int>): Int {
        alignBinary()
        val offset = binary.size()
        val bytes = java.nio.ByteBuffer.allocate(values.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        values.forEach { bytes.putInt(it) }
        binary.write(bytes.array())
        val viewIndex = bufferViews.length()
        bufferViews.put(JSONObject().put("buffer", 0).put("byteOffset", offset).put("byteLength", values.size * 4).put("target", 34963))
        val index = accessors.length()
        accessors.put(JSONObject().put("bufferView", viewIndex).put("componentType", 5125).put("count", values.size).put("type", "SCALAR")
            .put("min", JSONArray(listOf(values.minOrNull() ?: 0))).put("max", JSONArray(listOf(values.maxOrNull() ?: 0))))
        return index
    }
    visible.forEach { obj ->
        val source = novaPrimitiveMesh(obj.type)
        val positions = mutableListOf<Float>()
        val normals = mutableListOf<Float>()
        val indices = mutableListOf<Int>()
        fun transform(vertex: Triple<Float, Float, Float>): Triple<Float, Float, Float> {
            var px = vertex.first * obj.scale * obj.scaleX
            var py = vertex.second * obj.scale * obj.scaleY
            var pz = vertex.third * obj.scale * obj.scaleZ
            val rx = Math.toRadians(obj.rotationX.toDouble())
            val ry = Math.toRadians(obj.rotation.toDouble())
            val rz = Math.toRadians(obj.rotationZ.toDouble())
            val y1 = py * kotlin.math.cos(rx).toFloat() - pz * kotlin.math.sin(rx).toFloat()
            val z1 = py * kotlin.math.sin(rx).toFloat() + pz * kotlin.math.cos(rx).toFloat()
            py = y1; pz = z1
            val x2 = px * kotlin.math.cos(ry).toFloat() + pz * kotlin.math.sin(ry).toFloat()
            val z2 = -px * kotlin.math.sin(ry).toFloat() + pz * kotlin.math.cos(ry).toFloat()
            px = x2; pz = z2
            val x3 = px * kotlin.math.cos(rz).toFloat() - py * kotlin.math.sin(rz).toFloat()
            val y3 = px * kotlin.math.sin(rz).toFloat() + py * kotlin.math.cos(rz).toFloat()
            return Triple(obj.x + x3, obj.y + y3, obj.z + pz)
        }
        source.faces.forEach { face ->
            if (face.size >= 3) for (corner in 1 until face.lastIndex) {
                val a = transform(source.vertices[face[0]])
                val b = transform(source.vertices[face[corner]])
                val c = transform(source.vertices[face[corner + 1]])
                val abx = b.first - a.first; val aby = b.second - a.second; val abz = b.third - a.third
                val acx = c.first - a.first; val acy = c.second - a.second; val acz = c.third - a.third
                var nx = aby * acz - abz * acy
                var ny = abz * acx - abx * acz
                var nz = abx * acy - aby * acx
                val length = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(0.000001f)
                nx /= length; ny /= length; nz /= length
                listOf(a, b, c).forEach { p ->
                    positions.add(p.first); positions.add(p.second); positions.add(p.third)
                    normals.add(nx); normals.add(ny); normals.add(nz)
                    indices.add(indices.size)
                }
            }
        }
        if (positions.isEmpty()) return@forEach
        val count = positions.size / 3
        val min = listOf(positions.filterIndexed { i, _ -> i % 3 == 0 }.minOrNull() ?: 0f,
            positions.filterIndexed { i, _ -> i % 3 == 1 }.minOrNull() ?: 0f,
            positions.filterIndexed { i, _ -> i % 3 == 2 }.minOrNull() ?: 0f)
        val max = listOf(positions.filterIndexed { i, _ -> i % 3 == 0 }.maxOrNull() ?: 0f,
            positions.filterIndexed { i, _ -> i % 3 == 1 }.maxOrNull() ?: 0f,
            positions.filterIndexed { i, _ -> i % 3 == 2 }.maxOrNull() ?: 0f)
        val positionAccessor = addFloatAccessor(positions, "VEC3", count, 34962, min, max)
        val normalAccessor = addFloatAccessor(normals, "VEC3", count, 34962)
        val indexAccessor = addIndexAccessor(indices)
        val parsed = android.graphics.Color.parseColor(obj.colorHex)
        val baseColor = JSONArray(listOf(
            android.graphics.Color.red(parsed) / 255f,
            android.graphics.Color.green(parsed) / 255f,
            android.graphics.Color.blue(parsed) / 255f, 1f
        ))
        val materialIndex = materials.length()
        materials.put(JSONObject().put("name", obj.name + " Material").put("pbrMetallicRoughness",
            JSONObject().put("baseColorFactor", baseColor)
                .put("metallicFactor", obj.metallic.coerceIn(0f, 1f))
                .put("roughnessFactor", obj.roughness.coerceIn(0.04f, 1f))))
        val meshIndex = meshes.length()
        meshes.put(JSONObject().put("name", obj.name).put("primitives", JSONArray().put(
            JSONObject().put("attributes", JSONObject().put("POSITION", positionAccessor).put("NORMAL", normalAccessor))
                .put("indices", indexAccessor).put("material", materialIndex).put("mode", 4)
        )))
        val nodeIndex = nodes.length()
        nodes.put(JSONObject().put("name", obj.name).put("mesh", meshIndex))
        sceneNodes.put(nodeIndex)
    }
    alignBinary()
    val bin = binary.toByteArray()
    val root = JSONObject().put("asset", JSONObject().put("version", "2.0").put("generator", "NOVA 3D"))
        .put("scene", 0)
        .put("scenes", JSONArray().put(JSONObject().put("nodes", sceneNodes)))
        .put("nodes", nodes).put("meshes", meshes).put("materials", materials)
        .put("bufferViews", bufferViews).put("accessors", accessors)
        .put("buffers", JSONArray().put(JSONObject().put("byteLength", bin.size)))
    val jsonRaw = root.toString().toByteArray(Charsets.UTF_8)
    val jsonLength = ((jsonRaw.size + 3) / 4) * 4
    val jsonChunk = ByteArray(jsonLength) { 0x20.toByte() }
    System.arraycopy(jsonRaw, 0, jsonChunk, 0, jsonRaw.size)
    val totalLength = 12 + 8 + jsonChunk.size + 8 + bin.size
    val output = java.nio.ByteBuffer.allocate(totalLength).order(java.nio.ByteOrder.LITTLE_ENDIAN)
    output.putInt(0x46546C67); output.putInt(2); output.putInt(totalLength)
    output.putInt(jsonChunk.size); output.putInt(0x4E4F534A); output.put(jsonChunk)
    output.putInt(bin.size); output.putInt(0x004E4942); output.put(bin)
    return output.array()
}

private data class SceneHistorySnapshot(
    val x: Float, val y: Float, val z: Float,
    val rx: Float, val ry: Float, val rz: Float,
    val uniformScale: Float,
    val objects: List<ScenePrimitive>,
    val lightEnabled: Boolean,
    val lightPower: Float,
    val animationFrames: List<NovaKeyframe>,
    val cameraKeyframes: List<NovaCameraKeyframe>,
    val animationEasing: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { Nova3DApp() }
    }
}

@Composable
private fun Nova3DApp() {
    var selected by remember { mutableStateOf("Studio") }
    val context = androidx.compose.ui.platform.LocalContext.current
    val projectPrefs = remember { context.getSharedPreferences("nova3d_project", android.content.Context.MODE_PRIVATE) }
    var geminiApiKey by remember { mutableStateOf(GeminiKeyVault.load(context).orEmpty()) }
    val previewScope = rememberCoroutineScope()
    var projects by remember { mutableStateOf(loadProjects(projectPrefs.getString("projects_json", null))) }
    var activeProjectId by remember { mutableStateOf(projectPrefs.getString("active_project_id", "default") ?: "default") }
    val activeScenePrefs = remember(activeProjectId) {
        val scoped = context.getSharedPreferences(projectScenePreferencesName(activeProjectId), android.content.Context.MODE_PRIVATE)
        if (!scoped.getBoolean("_scene_initialized", false)) {
            val editor = scoped.edit()
            if (activeProjectId == "default") {
                val legacy = context.getSharedPreferences("nova3d_project", android.content.Context.MODE_PRIVATE)
                legacy.all.forEach { (key, value) ->
                    when (value) {
                        is String -> editor.putString(key, value)
                        is Boolean -> editor.putBoolean(key, value)
                        is Int -> editor.putInt(key, value)
                        is Long -> editor.putLong(key, value)
                        is Float -> editor.putFloat(key, value)
                        is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                    }
                }
            } else {
                val saved = projects.firstOrNull { it.id == activeProjectId }
                val snapshot = saved?.let { runCatching { JSONObject(it.snapshot) }.getOrNull() }
                if (snapshot != null) {
                    editor.putFloat("x", snapshot.optDouble("x", 0.0).toFloat())
                        .putFloat("y", snapshot.optDouble("y", 0.0).toFloat())
                        .putFloat("z", snapshot.optDouble("z", 0.0).toFloat())
                        .putFloat("rx", snapshot.optDouble("rx", 0.0).toFloat())
                        .putFloat("ry", snapshot.optDouble("ry", 0.0).toFloat())
                        .putFloat("rz", snapshot.optDouble("rz", 0.0).toFloat())
                        .putFloat("scale", snapshot.optDouble("scale", 1.0).toFloat())
                        .putFloat("camera_eye_x", snapshot.optDouble("camera_eye_x", 0.0).toFloat())
                        .putFloat("camera_eye_y", snapshot.optDouble("camera_eye_y", 0.4).toFloat())
                        .putFloat("camera_eye_z", snapshot.optDouble("camera_eye_z", 2.75).toFloat())
                        .putFloat("saved_camera_eye_x", snapshot.optDouble("saved_camera_eye_x", 0.0).toFloat())
                        .putFloat("saved_camera_eye_y", snapshot.optDouble("saved_camera_eye_y", 0.4).toFloat())
                        .putFloat("saved_camera_eye_z", snapshot.optDouble("saved_camera_eye_z", 2.75).toFloat())
                        .putFloat("light_power", snapshot.optDouble("light_power", 12000.0).toFloat().coerceIn(1000f, 50000f))
                        .putBoolean("light_enabled", snapshot.optBoolean("light_enabled", false))
                        .putString("model_uri", snapshot.optString("model_uri").takeIf { it.isNotBlank() })
                        .putString("objects_json", snapshot.optString("objects_json", "[]"))
                        .putString("animation_json", snapshot.optString("animation_json", "[]"))
                        .putString("camera_animation_json", cameraAnimationJsonFromProjectSnapshot(snapshot))
                        .putString("animation_easing", snapshot.optString("animation_easing", "Linear"))
                        .putString("imported_node_edits", snapshot.optString("imported_node_edits", "[]"))
                }
            }
            editor.putBoolean("_scene_initialized", true).apply()
        }
        scoped
    }
    var modelUri by remember(activeProjectId) {
        mutableStateOf(activeScenePrefs.getString("model_uri", if (activeProjectId == "default") projectPrefs.getString("model_uri", null) else null))
    }
    var rigPreviewUri by remember { mutableStateOf<String?>(null) }
    var activeProjectName by remember { mutableStateOf(projectPrefs.getString("active_project_name", "Untitled Scene") ?: "Untitled Scene") }
    var seriesProject by remember(activeProjectId) {
        mutableStateOf(
            runCatching {
                val raw = projectPrefs.getString("series_$activeProjectId", null)
                if (raw.isNullOrBlank()) NovaSeries(title = activeProjectName) else SeriesJson.fromJson(raw)
            }.getOrElse { NovaSeries(title = activeProjectName) }
        )
    }
    fun persistSeriesProject(next: NovaSeries) {
        seriesProject = next
        projectPrefs.edit().putString("series_$activeProjectId", SeriesJson.toJson(next)).apply()
    }
    fun persistProjects(next: List<NovaProject>) {
        projects = next
        projectPrefs.edit().putString("projects_json", saveProjects(next)).apply()
    }
    fun openProject(project: NovaProject) {
        // Each project owns an independent scene preference file.
        val scenePrefs = context.getSharedPreferences(projectScenePreferencesName(project.id), android.content.Context.MODE_PRIVATE)
        scenePrefs.edit()
            .putFloat("x", 0f).putFloat("y", 0f).putFloat("z", 0f)
            .putFloat("rx", 0f).putFloat("ry", 0f).putFloat("rz", 0f)
            .putFloat("scale", 1f)
            .putFloat("camera_eye_x", 0f).putFloat("camera_eye_y", 0.4f).putFloat("camera_eye_z", 2.75f)
            .putFloat("saved_camera_eye_x", 0f).putFloat("saved_camera_eye_y", 0.4f).putFloat("saved_camera_eye_z", 2.75f)
            .putFloat("light_power", 12000f)
            .putBoolean("light_enabled", false)
            .remove("model_uri")
            .putString("objects_json", "[]")
            .putString("animation_json", "[]")
            .putString("camera_animation_json", "[]")
            .putString("animation_easing", "Linear")
            .putString("imported_node_edits", "[]")
            .putBoolean("_scene_initialized", true)
            .apply()
        modelUri = null
        rigPreviewUri = null

        val snapshot = runCatching { JSONObject(project.snapshot) }.getOrNull()
        if (snapshot != null) {
            val uri = snapshot.optString("model_uri").takeIf { it.isNotBlank() }
            scenePrefs.edit()
                .putFloat("x", snapshot.optDouble("x", 0.0).toFloat())
                .putFloat("y", snapshot.optDouble("y", 0.0).toFloat())
                .putFloat("z", snapshot.optDouble("z", 0.0).toFloat())
                .putFloat("rx", snapshot.optDouble("rx", 0.0).toFloat())
                .putFloat("ry", snapshot.optDouble("ry", 0.0).toFloat())
                .putFloat("rz", snapshot.optDouble("rz", 0.0).toFloat())
                .putFloat("scale", snapshot.optDouble("scale", 1.0).toFloat())
                .putFloat("camera_eye_x", snapshot.optDouble("camera_eye_x", 0.0).toFloat())
                .putFloat("camera_eye_y", snapshot.optDouble("camera_eye_y", 0.4).toFloat())
                .putFloat("camera_eye_z", snapshot.optDouble("camera_eye_z", 2.75).toFloat())
                .putFloat("saved_camera_eye_x", snapshot.optDouble("saved_camera_eye_x", 0.0).toFloat())
                .putFloat("saved_camera_eye_y", snapshot.optDouble("saved_camera_eye_y", 0.4).toFloat())
                .putFloat("saved_camera_eye_z", snapshot.optDouble("saved_camera_eye_z", 2.75).toFloat())
                .putFloat("light_power", snapshot.optDouble("light_power", 12000.0).toFloat().coerceIn(1000f, 50000f))
                .putBoolean("light_enabled", snapshot.optBoolean("light_enabled", false))
                .putString("model_uri", uri)
                .putString("objects_json", snapshot.optString("objects_json", "[]"))
                .putString("animation_json", snapshot.optString("animation_json", "[]"))
                .putString("camera_animation_json", cameraAnimationJsonFromProjectSnapshot(snapshot))
                .putString("animation_easing", snapshot.optString("animation_easing", "Linear"))
                .putString("imported_node_edits", snapshot.optString("imported_node_edits", "[]"))
                .apply()
            modelUri = uri
        }
        activeProjectId = project.id
        activeProjectName = project.name
        projectPrefs.edit()
            .putString("active_project_id", project.id)
            .putString("active_project_name", project.name)
            .apply()
        selected = "Studio"
    }
    var importWarning by remember { mutableStateOf<String?>(null) }
    var projectIoMessage by remember { mutableStateOf<String?>(null) }
    var pendingProjectExport by remember { mutableStateOf<ByteArray?>(null) }
    var pendingObjExport by remember { mutableStateOf<String?>(null) }
    var pendingGlbExport by remember { mutableStateOf<ByteArray?>(null) }
    var directorPrompt by remember { mutableStateOf("") }
    var directorRequestId by remember { mutableIntStateOf(0) }
    var directorUseOnline by remember { mutableStateOf(false) }
    var pendingOnlinePrompt by remember { mutableStateOf<String?>(null) }
    val exportObj = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("model/obj")) { uri: Uri? ->
        if (uri != null) {
            val result = runCatching {
                val output = context.contentResolver.openOutputStream(uri)
                    ?: error("Android could not open the selected OBJ destination.")
                output.use { it.write((pendingObjExport ?: error("No mesh data to export.")).toByteArray(Charsets.UTF_8)) }
            }
            projectIoMessage = if (result.isSuccess) "OBJ mesh exported. Only visible NOVA primitives are included." else "OBJ export failed: ${result.exceptionOrNull()?.message ?: "unknown error"}"
        }
        pendingObjExport = null
    }
    val exportGlb = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("model/gltf-binary")) { uri: Uri? ->
        if (uri != null) {
            val result = runCatching {
                val output = context.contentResolver.openOutputStream(uri) ?: error("Android could not open the selected GLB destination.")
                output.use { it.write(pendingGlbExport ?: error("No GLB data to export.")) }
            }
            projectIoMessage = if (result.isSuccess) "GLB 2.0 scene exported with visible NOVA primitives and PBR base materials." else "GLB export failed: ${result.exceptionOrNull()?.message ?: "unknown error"}"
        }
        pendingGlbExport = null
    }
    val exportProject = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null) {
            val result = runCatching {
                val output = context.contentResolver.openOutputStream(uri)
                    ?: error("Android could not open the selected destination.")
                output.use { it.write(pendingProjectExport ?: error("No project data to export.")) }
            }
            projectIoMessage = if (result.isSuccess) "Portable NOVA project exported with embedded model assets." else "Export failed: ${result.exceptionOrNull()?.message ?: "unknown error"}"
        }
        pendingProjectExport = null
    }
    val importProject = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { selectedUri ->
            val result = runCatching {
                val bytes = context.contentResolver.openInputStream(selectedUri)?.use { it.readBytes() }
                    ?: error("Could not read the selected file.")
                val isZip = bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()
                val bundle = if (isZip) ProjectBundle.unpack(bytes) else null
                val document = bundle?.manifest ?: JSONObject(bytes.toString(Charsets.UTF_8))
                require(document.optString("format") == "nova3d") { "This is not a NOVA 3D project file." }
                val snapshotObject = document.optJSONObject("snapshot")
                    ?: error("Project snapshot is missing.")
                val projectId = java.util.UUID.randomUUID().toString()
                bundle?.modelGlb?.let { modelBytes ->
                    val restoredUri = ProjectAssetStorage.storeImportedGlbBytes(context, projectId, modelBytes)
                    snapshotObject.put("model_uri", restoredUri.toString()).remove("model_asset")
                }
                val name = document.optString("project_name", "Imported Project").ifBlank { "Imported Project" }.take(48)
                NovaProject(projectId, name, snapshotObject.toString())
            }
            result.onSuccess { project ->
                persistProjects(projects + project)
                openProject(project)
                projectIoMessage = "Project '${project.name}' imported successfully."
            }.onFailure {
                projectIoMessage = "Import failed: ${it.message ?: "invalid project file"}"
            }
        }
    }
    val importModel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { selectedUri ->
            val durableGlbUri = runCatching {
                ProjectAssetStorage.persistGlbIfApplicable(context, selectedUri, activeProjectId)
            }.getOrElse { error ->
                importWarning = "The GLB could not be copied into NOVA 3D storage: ${error.message ?: "unknown error"}"
                null
            }
            val permissionResult = if (durableGlbUri == null) runCatching {
                context.contentResolver.takePersistableUriPermission(
                    selectedUri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } else Result.success(Unit)
            val resolvedUri = durableGlbUri ?: selectedUri
            modelUri = resolvedUri.toString()
            rigPreviewUri = null
            activeScenePrefs.edit().putString("model_uri", resolvedUri.toString()).putString("imported_node_edits", "[]").apply()
            selected = "Studio"
            if (durableGlbUri != null) {
                projectIoMessage = "GLB copied into NOVA 3D's private project storage."
            } else if (permissionResult.isFailure) {
                importWarning = "This file provider did not grant permanent access. The model may need to be imported again after restarting NOVA 3D."
            }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        background = Ink, surface = Panel, primary = Violet,
        secondary = Cyan, onBackground = Color.White, onSurface = Color.White
    )) {
        Scaffold(
            containerColor = Ink,
            bottomBar = {
                NavigationBar(containerColor = Panel, contentColor = Muted) {
                    listOf(
                        "Studio" to Icons.Default.ViewInAr,
                        "Projects" to Icons.Default.FolderOpen,
                        "Assets" to Icons.Default.Category,
                        "Mesh Lab" to Icons.Default.Build,
                        "Director" to Icons.Default.AutoAwesome,
                        "Advanced" to Icons.Default.Tune
                    ).forEach { (name, icon) ->
                        NavigationBarItem(
                            selected = selected == name,
                            onClick = { selected = name },
                            icon = { Icon(icon, contentDescription = name) },
                            label = { Text(name, fontSize = 10.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Cyan,
                                selectedTextColor = Color.White,
                                indicatorColor = Violet.copy(alpha = 0.18f),
                                unselectedIconColor = Muted,
                                unselectedTextColor = Muted
                            )
                        )
                    }
                }
            }
        ) { padding ->
            Column(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color(0xFF11182A), Ink))
                ).padding(padding).padding(horizontal = 18.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("NOVA", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                        Text("3D  /  CREATIVE STUDIO", color = Cyan, fontSize = 9.sp, letterSpacing = 2.sp)
                    }
                    Surface(shape = RoundedCornerShape(50), color = Violet.copy(alpha = .16f)) {
                        Row(Modifier.padding(horizontal = 11.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.OfflineBolt, null, tint = Cyan, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("NATIVE 3D", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                when (selected) {
                    "Studio" -> key(activeProjectId) {
                        StudioScreen(projectId = activeProjectId, modelUri = modelUri, rigPreviewUri = rigPreviewUri, onClearRigPreview = { rigPreviewUri = null }, projectName = activeProjectName,
                            geminiApiKey = geminiApiKey, sceneUseOnline = directorUseOnline,
                            onSaveProject = { projectId, projectName, snapshot ->
                                persistProjects(upsertProjectSnapshot(projects, projectId, projectName, snapshot))
                            },
                            onExportProject = { snapshot ->
                                val manifest = JSONObject().apply {
                                    put("format", "nova3d")
                                    put("version", 2)
                                    put("project_name", activeProjectName)
                                    put("exported_at", System.currentTimeMillis())
                                    put("snapshot", JSONObject(snapshot))
                                }
                                val modelBytes = modelUri?.let { rawUri ->
                                    runCatching {
                                        context.contentResolver.openInputStream(Uri.parse(rawUri))?.use { it.readBytes() }
                                    }.getOrNull()
                                }
                                val assetCheck = if (modelUri != null) runCatching {
                                    require(modelBytes != null && ProjectAssetStorage.isValidGlbV2Container(modelBytes.inputStream(), modelBytes.size.toLong())) {
                                        "Portable project bundles currently support single-file GLB 2.0 models. Reimport this model as GLB before exporting."
                                    }
                                } else Result.success(Unit)
                                assetCheck.onFailure { projectIoMessage = "Project export failed: ${it.message ?: "model asset unavailable"}" }
                                if (assetCheck.isSuccess) runCatching { ProjectBundle.pack(manifest, modelBytes) }
                                    .onSuccess { bytes ->
                                        pendingProjectExport = bytes
                                        exportProject.launch("${activeProjectName.replace(Regex("[^A-Za-z0-9_-]"), "_")}.nova3d")
                                    }
                                    .onFailure { projectIoMessage = "Project export failed: ${it.message ?: "unknown error"}" }
                            },
                            onImportProject = { importProject.launch(arrayOf("application/zip", "application/json", "text/json", "application/octet-stream")) },
                            sceneRequestId = directorRequestId,
                            scenePrompt = directorPrompt,
                            onSceneGenerated = { directorRequestId = 0; directorUseOnline = false },
                            onExportObj = { content ->
                                pendingObjExport = content
                                exportObj.launch("${activeProjectName.replace(Regex("[^A-Za-z0-9_-]"), "_")}.obj")
                            },
                            onExportGlb = { result ->
                                result.onSuccess { content ->
                                    pendingGlbExport = content
                                    exportGlb.launch("${activeProjectName.replace(Regex("[^A-Za-z0-9_-]"), "_")}.glb")
                                }.onFailure { projectIoMessage = "GLB export failed: ${it.message ?: "unknown error"}" }
                            },
                            onImport = { rigPreviewUri = null; importModel.launch(arrayOf("model/gltf-binary", "model/gltf+json", "application/octet-stream")) })
                    }
                    "Projects" -> ProjectsScreen(projects, activeProjectId,
                        onCreate = { name ->
                            val p = NovaProject(java.util.UUID.randomUUID().toString(), name)
                            persistProjects(projects + p)
                            openProject(p)
                        },
                        onOpen = { openProject(it) },
                        onDelete = { id ->
                            val remaining = projects.filterNot { it.id == id }
                            persistProjects(remaining)
                            if (id == activeProjectId) {
                                val nextProject = remaining.firstOrNull()
                                    ?: NovaProject("default", "Untitled Scene")
                                if (remaining.isEmpty()) persistProjects(listOf(nextProject))
                                openProject(nextProject)
                            }
                        })
                    "Assets" -> AssetsScreen(modelUri = modelUri, onImport = { rigPreviewUri = null; importModel.launch(arrayOf("model/gltf-binary", "model/gltf+json", "application/octet-stream")) }, onClear = { modelUri = null; rigPreviewUri = null; activeScenePrefs.edit().remove("model_uri").putString("imported_node_edits", "[]").apply() })
                    "Mesh Lab" -> MeshWorkbenchScreen()
                    "Advanced" -> AdvancedToolsScreen(loadSceneObjects(activeScenePrefs.getString("objects_json", null)), onPreviewInFilament = { bytes ->
                        previewScope.launch {
                            val previewFile = withContext(Dispatchers.IO) {
                                java.io.File(context.cacheDir, "nova_rig_preview_${System.nanoTime()}.glb").apply { writeBytes(bytes) }
                            }
                            rigPreviewUri = Uri.fromFile(previewFile).toString()
                            selected = "Studio"
                        }
                    })
                    else -> key(activeProjectId) { DirectorScreen(
                        series = seriesProject,
                        onSeriesChange = { persistSeriesProject(it) },
                        onBuildShot = { prompt ->
                            directorUseOnline = false
                            directorPrompt = prompt
                            directorRequestId++
                            selected = "Studio"
                        },
                        onGenerate = { prompt, useOnline ->
                            if (useOnline) {
                                if (geminiApiKey.isBlank()) projectIoMessage = "Pehle Gemini API key save karein. Key encrypted form mein sirf is device par store hoti hai."
                                else pendingOnlinePrompt = prompt
                            } else {
                                directorUseOnline = false
                                directorPrompt = prompt
                                directorRequestId++
                                selected = "Studio"
                            }
                        },
                        geminiKeySaved = geminiApiKey.isNotBlank(),
                        onSaveGeminiKey = { value ->
                            if (value == null) {
                                GeminiKeyVault.clear(context)
                                geminiApiKey = ""
                            } else {
                                runCatching { GeminiKeyVault.save(context, value); geminiApiKey = value.trim() }
                                    .onFailure { projectIoMessage = "API key save nahi hui: ${it.message ?: "unknown error"}" }
                            }
                        }
                    ) }
                }
            }
        }
        if (projectIoMessage != null) {
            AlertDialog(
                onDismissRequest = { projectIoMessage = null },
                title = { Text("NOVA 3D Project") },
                text = { Text(projectIoMessage!!) },
                confirmButton = { TextButton(onClick = { projectIoMessage = null }) { Text("OK") } },
                containerColor = Panel
            )
        }
        if (pendingOnlinePrompt != null) {
            AlertDialog(
                onDismissRequest = { pendingOnlinePrompt = null },
                title = { Text("Allow Gemini online?") },
                text = { Text("Is request ka scene brief aur current scene summary Google Gemini ko internet par bheja jayega. Request tabhi send hogi jab aap Continue dabayenge. Offline mode default rahega.", color = Muted) },
                confirmButton = {
                    TextButton(onClick = {
                        directorUseOnline = true
                        directorPrompt = pendingOnlinePrompt ?: ""
                        directorRequestId++
                        selected = "Studio"
                        pendingOnlinePrompt = null
                    }) { Text("Continue", color = Cyan) }
                },
                dismissButton = { TextButton(onClick = { pendingOnlinePrompt = null }) { Text("Cancel") } },
                containerColor = Panel
            )
        }
        if (importWarning != null) {
            AlertDialog(
                onDismissRequest = { importWarning = null },
                title = { Text("Import access warning") },
                text = { Text(importWarning!!) },
                confirmButton = { TextButton(onClick = { importWarning = null }) { Text("OK") } },
                containerColor = Panel
            )
        }
    }
}

@Composable
private fun StudioScreen(projectId: String, modelUri: String?, rigPreviewUri: String?, onClearRigPreview: () -> Unit, projectName: String, geminiApiKey: String, sceneUseOnline: Boolean, sceneRequestId: Int, scenePrompt: String, onSceneGenerated: () -> Unit, onSaveProject: (String, String, String) -> Unit, onExportProject: (String) -> Unit, onImportProject: () -> Unit, onExportObj: (String) -> Unit, onExportGlb: (Result<ByteArray>) -> Unit, onImport: () -> Unit) {
    var tool by remember { mutableStateOf("Move") }
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(projectId) {
        val scoped = context.getSharedPreferences(projectScenePreferencesName(projectId), android.content.Context.MODE_PRIVATE)
        if (!scoped.getBoolean("_scene_initialized", false)) {
            if (projectId == "default") {
                val legacy = context.getSharedPreferences("nova3d_project", android.content.Context.MODE_PRIVATE)
                val editor = scoped.edit()
                legacy.all.forEach { (key, value) ->
                    when (value) {
                        is String -> editor.putString(key, value)
                        is Boolean -> editor.putBoolean(key, value)
                        is Int -> editor.putInt(key, value)
                        is Long -> editor.putLong(key, value)
                        is Float -> editor.putFloat(key, value)
                        is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                    }
                }
                editor.putBoolean("_scene_initialized", true).apply()
            } else {
                scoped.edit().putBoolean("_scene_initialized", true).apply()
            }
        }
        scoped
    }
    // Camera orbit home pose and user-saved view are stored per project.
    var cameraEyeX by remember { mutableFloatStateOf(prefs.getFloat("camera_eye_x", 0f)) }
    var cameraEyeY by remember { mutableFloatStateOf(prefs.getFloat("camera_eye_y", 0.4f)) }
    var cameraEyeZ by remember { mutableFloatStateOf(prefs.getFloat("camera_eye_z", 2.75f)) }
    var savedCameraEyeX by remember { mutableFloatStateOf(prefs.getFloat("saved_camera_eye_x", 0f)) }
    var savedCameraEyeY by remember { mutableFloatStateOf(prefs.getFloat("saved_camera_eye_y", 0.4f)) }
    var savedCameraEyeZ by remember { mutableFloatStateOf(prefs.getFloat("saved_camera_eye_z", 2.75f)) }
    var cameraPresetVersion by remember { mutableIntStateOf(0) }
    fun applyCameraPreset(preset: String) {
        val eye = when (preset) {
            "Front" -> Triple(0f, 0f, 3.5f)
            "Back" -> Triple(0f, 0f, -3.5f)
            "Left" -> Triple(-3.5f, 0f, 0f)
            "Right" -> Triple(3.5f, 0f, 0f)
            "Top" -> Triple(0f, 3.5f, 0.001f)
            "Iso" -> Triple(3f, 2.4f, 3f)
            else -> Triple(0f, 0.4f, 2.75f)
        }
        cameraEyeX = eye.first; cameraEyeY = eye.second; cameraEyeZ = eye.third
        cameraPresetVersion++
        prefs.edit().putFloat("camera_eye_x", cameraEyeX)
            .putFloat("camera_eye_y", cameraEyeY).putFloat("camera_eye_z", cameraEyeZ).apply()
    }
    var x by remember { mutableFloatStateOf(prefs.getFloat("x", 0f)) }
    var y by remember { mutableFloatStateOf(prefs.getFloat("y", 0f)) }
    var z by remember { mutableFloatStateOf(prefs.getFloat("z", 0f)) }
    var rx by remember { mutableFloatStateOf(prefs.getFloat("rx", 0f)) }
    var ry by remember { mutableFloatStateOf(prefs.getFloat("ry", 0f)) }
    var rz by remember { mutableFloatStateOf(prefs.getFloat("rz", 0f)) }
    var uniformScale by remember { mutableFloatStateOf(prefs.getFloat("scale", 1f)) }
    var lightEnabled by remember { mutableStateOf(prefs.getBoolean("light_enabled", false)) }
    var lightPower by remember { mutableFloatStateOf(prefs.getFloat("light_power", 12000f).coerceIn(1000f, 50000f)) }
    var fillLightEnabled by remember { mutableStateOf(prefs.getBoolean("fill_light_enabled", true)) }
    var rimLightEnabled by remember { mutableStateOf(prefs.getBoolean("rim_light_enabled", false)) }
    var projectSaved by remember { mutableStateOf(false) }
    var autoSaveStatus by remember { mutableStateOf("Auto-save ready") }
    var objects by remember { mutableStateOf(loadSceneObjects(prefs.getString("objects_json", null))) }
    var animationFrames by remember { mutableStateOf(loadAnimationKeyframes(prefs.getString("animation_json", null))) }
    var cameraKeyframes by remember { mutableStateOf(loadCameraKeyframes(prefs.getString("camera_animation_json", null))) }
    var animationEasing by remember { mutableStateOf(prefs.getString("animation_easing", "Linear") ?: "Linear") }
    var timelineFrame by remember { mutableIntStateOf(0) }
    var animationPlaying by remember { mutableStateOf(false) }
    var animationStatus by remember { mutableStateOf("Ready • 30 FPS • 4 seconds") }
    var undoHistory by remember { mutableStateOf<List<SceneHistorySnapshot>>(emptyList()) }
    var redoHistory by remember { mutableStateOf<List<SceneHistorySnapshot>>(emptyList()) }
    var historyApplying by remember { mutableStateOf(false) }
    fun currentHistorySnapshot() = SceneHistorySnapshot(
        x, y, z, rx, ry, rz, uniformScale, objects.toList(),
        lightEnabled, lightPower, animationFrames.toList(),
        cameraKeyframes.toList(), animationEasing
    )
    var lastHistorySnapshot by remember { mutableStateOf(currentHistorySnapshot()) }

    // Capture completed edits after a short debounce so slider drags become one history step.
    LaunchedEffect(x, y, z, rx, ry, rz, uniformScale, objects, lightEnabled, lightPower, animationFrames, cameraKeyframes, animationEasing) {
        val current = currentHistorySnapshot()
        delay(450)
        if (!historyApplying && current != lastHistorySnapshot) {
            undoHistory = (undoHistory + lastHistorySnapshot).takeLast(40)
            redoHistory = emptyList()
            lastHistorySnapshot = current
        }
    }
    LaunchedEffect(historyApplying) {
        if (historyApplying) {
            delay(550)
            historyApplying = false
        }
    }
    fun applyHistorySnapshot(snapshot: SceneHistorySnapshot) {
        historyApplying = true
        x = snapshot.x; y = snapshot.y; z = snapshot.z
        rx = snapshot.rx; ry = snapshot.ry; rz = snapshot.rz
        uniformScale = snapshot.uniformScale
        objects = snapshot.objects
        lightEnabled = snapshot.lightEnabled
        lightPower = snapshot.lightPower
        animationFrames = snapshot.animationFrames
        cameraKeyframes = snapshot.cameraKeyframes
        animationEasing = snapshot.animationEasing
        lastHistorySnapshot = snapshot
    }
    fun undoScene() {
        if (undoHistory.isEmpty()) return
        val current = currentHistorySnapshot()
        val target = undoHistory.last()
        redoHistory = (redoHistory + current).takeLast(40)
        undoHistory = undoHistory.dropLast(1)
        applyHistorySnapshot(target)
    }
    fun redoScene() {
        if (redoHistory.isEmpty()) return
        val current = currentHistorySnapshot()
        val target = redoHistory.last()
        undoHistory = (undoHistory + current).takeLast(40)
        redoHistory = redoHistory.dropLast(1)
        applyHistorySnapshot(target)
    }

    var importedNodeEditsJson by remember { mutableStateOf(prefs.getString("imported_node_edits", "[]") ?: "[]") }
    // Debounced auto-save: persist the current scene and project snapshot after edits settle.
    LaunchedEffect(x, y, z, rx, ry, rz, uniformScale, cameraEyeX, cameraEyeY, cameraEyeZ, savedCameraEyeX, savedCameraEyeY, savedCameraEyeZ, modelUri, objects, projectName, lightEnabled, lightPower, animationFrames, animationEasing, cameraKeyframes, importedNodeEditsJson) {
        autoSaveStatus = "Unsaved changes…"
        delay(800)
        val objectsJson = saveSceneObjects(objects)
        prefs.edit()
            .putFloat("x", x).putFloat("y", y).putFloat("z", z)
            .putFloat("rx", rx).putFloat("ry", ry).putFloat("rz", rz)
            .putFloat("scale", uniformScale)
            .putFloat("camera_eye_x", cameraEyeX).putFloat("camera_eye_y", cameraEyeY).putFloat("camera_eye_z", cameraEyeZ)
            .putFloat("saved_camera_eye_x", savedCameraEyeX).putFloat("saved_camera_eye_y", savedCameraEyeY).putFloat("saved_camera_eye_z", savedCameraEyeZ)
            .putBoolean("light_enabled", lightEnabled)
            .putFloat("light_power", lightPower)
            .putString("model_uri", modelUri)
            .putString("objects_json", objectsJson)
            .putString("animation_json", saveAnimationKeyframes(animationFrames))
            .putString("animation_easing", animationEasing)
            .putString("camera_animation_json", saveCameraKeyframes(cameraKeyframes))
            .putString("imported_node_edits", importedNodeEditsJson)
            .apply()
        val snapshot = JSONObject().apply {
            put("x", x); put("y", y); put("z", z)
            put("rx", rx); put("ry", ry); put("rz", rz)
            put("scale", uniformScale)
            put("camera_eye_x", cameraEyeX); put("camera_eye_y", cameraEyeY); put("camera_eye_z", cameraEyeZ)
            put("saved_camera_eye_x", savedCameraEyeX); put("saved_camera_eye_y", savedCameraEyeY); put("saved_camera_eye_z", savedCameraEyeZ)
            put("light_enabled", lightEnabled)
            put("light_power", lightPower)
            put("model_uri", modelUri ?: "")
            put("objects_json", objectsJson)
            put("animation_json", saveAnimationKeyframes(animationFrames))
            put("animation_easing", animationEasing)
            put("camera_animation_json", saveCameraKeyframes(cameraKeyframes))
            put("imported_node_edits", importedNodeEditsJson)
        }.toString()
        onSaveProject(projectId, projectName, snapshot)
        autoSaveStatus = "Auto-saved"
    }
    var selectedObjectId by remember { mutableStateOf<String?>(null) }
    var selectedObjectIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var importedModelRoot by remember { mutableStateOf<SceneModelNode?>(null) }
    var selectedImportedNode by remember { mutableStateOf<SceneNode?>(null) }
    var importedAnimationSpeed by remember { mutableFloatStateOf(1f) }
    var importedAnimationLoop by remember { mutableStateOf(true) }
    var importedNodeRevision by remember { mutableIntStateOf(0) }
    LaunchedEffect(importedModelRoot, importedNodeEditsJson) {
        restoreImportedModelNodeEdits(importedModelRoot, importedNodeEditsJson)
    }
    LaunchedEffect(importedModelRoot, rigPreviewUri) {
        if (rigPreviewUri != null) {
            importedModelRoot?.takeIf { it.animationCount > 0 }?.let { model -> model.playAnimation(model.animationCount - 1, speed = 1f, loop = true) }
        }
    }
    LaunchedEffect(modelUri, projectName) {
        importedNodeEditsJson = prefs.getString("imported_node_edits", "[]") ?: "[]"
    }
    fun persistImportedNodeEdits() {
        importedNodeEditsJson = serializeImportedModelNodeEdits(importedModelRoot)
        prefs.edit().putString("imported_node_edits", importedNodeEditsJson).apply()
    }
    var directorPreview by remember { mutableStateOf<List<com.nova3d.mobile.director.NovaCommand>?>(null) }
    var directorPreviewText by remember { mutableStateOf("") }
    var directorPreviewError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(sceneRequestId) {
        if (sceneRequestId > 0) {
            val planned = runCatching {
                withContext(Dispatchers.Default) {
                    val state = DirectorSceneAdapter.toDirectorState(objects)
                    val request = AiRequest(scenePrompt, state.summary())
                    val raw = if (sceneUseOnline && geminiApiKey.isNotBlank()) {
                        GeminiProvider(geminiApiKey).plan(request)
                    } else {
                        OfflineRuleProvider().plan(request)
                    }
                    val parsed = PlanParser.parse(raw)
                    if (!sceneUseOnline && parsed.askUser != null && parsed.parseError == null) {
                        // Reuse the existing procedural scene generator as an offline fallback,
                        // then route its output through the same validated command/approval path.
                        val generated = generateDirectorScene(scenePrompt)
                        val commands = directorCommandsFromPrimitives(generated, state.nextId)
                        if (commands.isNotEmpty()) parsed.copy(commands = commands, askUser = null, done = true) else parsed
                    } else parsed
                }
            }.getOrElse {
                directorPreviewError = if (sceneUseOnline) "Gemini request failed: ${it.message ?: "network or API error"}" else "Director error: ${it.message ?: "unknown error"}"
                onSceneGenerated()
                return@LaunchedEffect
            }
            when {
                planned.parseError != null -> directorPreviewError = "Plan parse nahi ho saka: ${planned.parseError}"
                planned.invalid.isNotEmpty() -> directorPreviewError = planned.invalid.joinToString("\\n")
                planned.askUser != null -> directorPreviewError = planned.askUser
                planned.commands.isEmpty() -> directorPreviewError = "Offline Director ne koi valid command nahi banayi. Simple supported brief try karein."
                planned.commands.any { it.name in setOf("set_camera", "add_keyframe", "clear_keyframes") } -> directorPreviewError = "Camera aur timeline commands abhi is approval bridge mein supported nahi; object-scene commands use karein."
                else -> {
                    directorPreview = planned.commands
                    directorPreviewText = planned.commands.joinToString("\\n") { command ->
                        command.name + if (command.args.isEmpty()) "" else "  " + command.args.entries.joinToString { "${it.key}=${it.value}" }
                    }
                }
            }
            onSceneGenerated()
        }
    }
    var gizmoLastX by remember { mutableFloatStateOf(0f) }
    var gizmoLastY by remember { mutableFloatStateOf(0f) }
    // Preserve sub-step drag movement so snapped transforms respond to slow gestures.
    var gizmoRotateRemainder by remember { mutableFloatStateOf(0f) }
    var gizmoScaleRemainder by remember { mutableFloatStateOf(0f) }
    var transformSnapEnabled by remember { mutableStateOf(true) }
    val transformSnapStep = 0.1f
    fun snapped(value: Float): Float = if (transformSnapEnabled) kotlin.math.round(value / transformSnapStep) * transformSnapStep else value
    var showRename by remember { mutableStateOf(false) }
    var renameValue by remember { mutableStateOf("") }
    val selectedObject = objects.firstOrNull { it.id == selectedObjectId }
    fun updateSelected(change: (ScenePrimitive) -> ScenePrimitive) {
        val index = objects.indexOfFirst { it.id == selectedObjectId }
        if (index >= 0) objects = objects.toMutableList().also { it[index] = change(it[index]) }
    }
    fun expandedSelection(): Set<String> {
        val selectedGroups = objects.filter { it.id in selectedObjectIds }
            .mapNotNull { it.groupId }.toSet()
        return selectedObjectIds + objects.filter { it.groupId != null && it.groupId in selectedGroups }.map { it.id }
    }
    fun updateSelectedMany(change: (ScenePrimitive) -> ScenePrimitive) {
        val targets = expandedSelection()
        if (targets.isEmpty()) return
        objects = objects.map { if (it.id in targets) change(it) else it }
    }
    fun applyAnimationFrame(frame: Int) {
        val keysByObject = animationFrames.groupBy { it.objectId }
        objects = objects.map { obj ->
            val keys = keysByObject[obj.id].orEmpty()
            if (keys.isEmpty()) obj else interpolateKeyframes(obj, keys, frame, animationEasing)
        }
    }
    fun applyCameraAnimationFrame(frame: Int) {
        val pose = interpolateCameraKeyframes(cameraKeyframes, frame, animationEasing) ?: return
        cameraEyeX = pose.first; cameraEyeY = pose.second; cameraEyeZ = pose.third
        cameraPresetVersion++
    }
    fun addCameraKeyframe() {
        val key = NovaCameraKeyframe(timelineFrame, cameraEyeX, cameraEyeY, cameraEyeZ)
        cameraKeyframes = (cameraKeyframes.filterNot { it.frame == timelineFrame } + key).sortedBy { it.frame }
        animationStatus = "Camera view saved at frame $timelineFrame."
    }
    fun addAnimationKeyframe() {
        val targets = expandedSelection()
        if (targets.isEmpty()) {
            animationStatus = "Select one or more NOVA objects first."
            return
        }
        val captured = objects.filter { it.id in targets }.map { NovaKeyframe.capture(it, timelineFrame) }
        animationFrames = (animationFrames.filterNot { old -> captured.any { it.objectId == old.objectId && it.frame == old.frame } } + captured)
            .sortedWith(compareBy<NovaKeyframe> { it.frame }.thenBy { it.objectId })
        animationStatus = "Saved ${captured.size} object keyframe(s) at frame $timelineFrame."
    }

    // Real-time timeline playback: 30 FPS, advances one frame per tick and stops cleanly at frame 120.
    LaunchedEffect(animationPlaying, animationFrames, animationEasing) {
        if (animationPlaying && animationFrames.isNotEmpty()) {
            while (animationPlaying) {
                delay(33L)
                if (timelineFrame >= 120) {
                    animationPlaying = false
                    timelineFrame = 0
                    applyAnimationFrame(0)
                    animationStatus = "Playback completed • returned to frame 0."
                } else {
                    timelineFrame = (timelineFrame + 1).coerceAtMost(120)
                    applyAnimationFrame(timelineFrame)
                    applyCameraAnimationFrame(timelineFrame)
                }
            }
        }
    }
    // Use the geometric center of the full selection as the transform pivot.
    val selectedPivot = objects.filter { it.id in expandedSelection() }.takeIf { it.isNotEmpty() }?.let { group ->
        Triple(group.map { it.x }.average().toFloat(), group.map { it.y }.average().toFloat(), group.map { it.z }.average().toFloat())
    }
    val pivotX = selectedPivot?.first ?: selectedObject?.x ?: 0f
    val pivotY = selectedPivot?.second ?: selectedObject?.y ?: 0f
    val pivotZ = selectedPivot?.third ?: selectedObject?.z ?: 0f
    fun selectObjectGroup(id: String) {
        val tapped = objects.firstOrNull { it.id == id } ?: return
        val linkedIds = if (tapped.groupId == null) setOf(id)
            else objects.filter { it.groupId == tapped.groupId }.map { it.id }.toSet()
        selectedObjectIds = linkedIds
        selectedObjectId = id
    }
    fun toggleObjectSelection(id: String) {
        val tapped = objects.firstOrNull { it.id == id } ?: return
        val linkedIds = if (tapped.groupId == null) setOf(id)
            else objects.filter { it.groupId == tapped.groupId }.map { it.id }.toSet()
        val next = if (linkedIds.any { it in selectedObjectIds }) selectedObjectIds - linkedIds
            else selectedObjectIds + linkedIds
        selectedObjectIds = next
        selectedObjectId = if (id in next) id else next.firstOrNull()
    }


    Text("PROJECT  /  $projectName", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("Scene Editor", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { undoScene() }, enabled = undoHistory.isNotEmpty()) {
                Icon(Icons.Default.Undo, contentDescription = "Undo", tint = if (undoHistory.isNotEmpty()) Cyan else Muted)
            }
            IconButton(onClick = { redoScene() }, enabled = redoHistory.isNotEmpty()) {
                Icon(Icons.Default.Redo, contentDescription = "Redo", tint = if (redoHistory.isNotEmpty()) Cyan else Muted)
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("UNDO ${undoHistory.size}/40  •  REDO ${redoHistory.size}", color = Muted, fontSize = 9.sp)
        Column(horizontalAlignment = Alignment.End) {
            Text("ORBIT • PINCH ZOOM", color = Cyan, fontSize = 9.sp)
            Text(autoSaveStatus, color = if (autoSaveStatus == "Auto-saved") Cyan else Muted, fontSize = 9.sp)
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
        Text(if (transformSnapEnabled) "GRID SNAP  •  0.10" else "GRID SNAP OFF", color = if (transformSnapEnabled) Cyan else Muted, fontSize = 10.sp)
        Spacer(Modifier.width(8.dp))
        Switch(checked = transformSnapEnabled, onCheckedChange = { transformSnapEnabled = it })
    }
    Spacer(Modifier.height(8.dp))

    Box(Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xFF111827))) {
        val engine = rememberEngine()
        val engineModelLoader = rememberModelLoader(engine)
        val materialLoader = rememberMaterialLoader(engine)
        val selectedMaterial = remember(engine, materialLoader) {
            materialLoader.createColorInstance(Cyan, metallic = 0f, roughness = 0.35f)
        }
        val location = rigPreviewUri ?: modelUri ?: "models/nova_starter.gltf"
        val cameraNode = rememberCameraNode(engine)
        val cameraManipulator = remember(cameraPresetVersion) {
            CameraGestureDetector.DefaultCameraManipulator(
                orbitHomePosition = Position(cameraEyeX, cameraEyeY, cameraEyeZ)
            )
        }
        key(location) {
            val instance = rememberModelInstance(engineModelLoader, location)
            val nodePosition = remember(x, y, z) { Position(x, y, z) }
            val nodeRotation = remember(rx, ry, rz) { Rotation(rx, ry, rz) }
            val nodeScale = remember(uniformScale) { Scale(uniformScale) }
            SceneView(
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                modelLoader = engineModelLoader,
                materialLoader = materialLoader,
                cameraNode = cameraNode,
                cameraManipulator = cameraManipulator,
                onGestureListener = rememberOnGestureListener(
                    onSingleTapConfirmed = { _, node ->
                        val tappedId = node?.name
                        val match = objects.firstOrNull { it.id == tappedId }
                        if (match != null) {
                            selectedImportedNode = null
                            selectObjectGroup(match.id)
                        } else if (node != null) {
                            selectedObjectIds = emptySet()
                            selectedObjectId = null
                            selectedImportedNode = importedModelRoot?.nodes?.firstOrNull { it.entity == node.entity }
                        } else {
                            selectedObjectIds = emptySet()
                            selectedObjectId = null
                            selectedImportedNode = null
                        }
                    },
                    onMoveBegin = { _, _, node ->
                        if (node?.name?.startsWith("nova_gizmo_") == true) {
                            gizmoLastX = 0f
                            gizmoLastY = 0f
                            gizmoRotateRemainder = 0f
                            gizmoScaleRemainder = 0f
                        }
                    },
                    onMove = { detector, _, node ->
                        val handle = node?.name.orEmpty()
                        val axis = handle.substringAfterLast("_")
                        val mode = when {
                            handle.startsWith("nova_gizmo_rotate_") -> "Rotate"
                            handle.startsWith("nova_gizmo_scale_") -> "Scale"
                            handle.startsWith("nova_gizmo_") -> "Move"
                            else -> ""
                        }
                        if (axis in setOf("x", "y", "z") && mode == tool) {
                            val totalX = detector.lastDistanceX ?: 0f
                            val totalY = detector.lastDistanceY ?: 0f
                            val deltaX = totalX - gizmoLastX
                            val deltaY = totalY - gizmoLastY
                            gizmoLastX = totalX
                            gizmoLastY = totalY
                            val amount = when (axis) {
                                "x" -> (deltaX - deltaY * 0.25f) / 150f
                                "y" -> (-deltaY) / 150f
                                else -> (deltaX + deltaY * 0.25f) / 150f
                            }
                            updateSelectedMany { obj ->
                                when (mode) {
                                    "Move" -> when (axis) {
                                        "x" -> obj.copy(x = snapped((obj.x + amount).coerceIn(-3f, 3f)))
                                        "y" -> obj.copy(y = snapped((obj.y + amount).coerceIn(-3f, 3f)))
                                        else -> obj.copy(z = snapped((obj.z + amount).coerceIn(-3f, 3f)))
                                    }
                                    "Rotate" -> {
                                        val degrees = amount * 180f + gizmoRotateRemainder
                                        val step = if (transformSnapEnabled) 5f else 1f
                                        val turn = kotlin.math.round(degrees / step) * step
                                        gizmoRotateRemainder = degrees - turn
                                        val radians = Math.toRadians(turn.toDouble())
                                        val cosA = kotlin.math.cos(radians).toFloat()
                                        val sinA = kotlin.math.sin(radians).toFloat()
                                        val dx = obj.x - pivotX
                                        val dy = obj.y - pivotY
                                        val dz = obj.z - pivotZ
                                        val rotated = when (axis) {
                                            "x" -> obj.copy(
                                                x = obj.x,
                                                y = pivotY + dy * cosA - dz * sinA,
                                                z = pivotZ + dy * sinA + dz * cosA,
                                                rotationX = (obj.rotationX + turn).coerceIn(-180f, 180f)
                                            )
                                            "y" -> obj.copy(
                                                x = pivotX + dx * cosA + dz * sinA,
                                                y = obj.y,
                                                z = pivotZ - dx * sinA + dz * cosA,
                                                rotation = (obj.rotation + turn).coerceIn(-180f, 180f)
                                            )
                                            else -> obj.copy(
                                                x = pivotX + dx * cosA - dy * sinA,
                                                y = pivotY + dx * sinA + dy * cosA,
                                                z = obj.z,
                                                rotationZ = (obj.rotationZ + turn).coerceIn(-180f, 180f)
                                            )
                                        }
                                        rotated
                                    }
                                    "Scale" -> {
                                        val accumulated = amount + gizmoScaleRemainder
                                        val step = if (transformSnapEnabled) 0.1f else 0.01f
                                        val delta = kotlin.math.round(accumulated / step) * step
                                        gizmoScaleRemainder = accumulated - delta
                                        val factor = (1f + delta).coerceIn(0.2f, 3f)
                                        when (axis) {
                                            "x" -> obj.copy(
                                                x = (pivotX + (obj.x - pivotX) * factor).coerceIn(-3f, 3f),
                                                scaleX = (obj.scaleX * factor).coerceIn(0.2f, 3f)
                                            )
                                            "y" -> obj.copy(
                                                y = (pivotY + (obj.y - pivotY) * factor).coerceIn(-3f, 3f),
                                                scaleY = (obj.scaleY * factor).coerceIn(0.2f, 3f)
                                            )
                                            else -> obj.copy(
                                                z = (pivotZ + (obj.z - pivotZ) * factor).coerceIn(-3f, 3f),
                                                scaleZ = (obj.scaleZ * factor).coerceIn(0.2f, 3f)
                                            )
                                        }
                                    }
                                    else -> obj
                                }
                            }
                        }
                    },
                    onMoveEnd = { _, _, node ->
                        if (node?.name?.startsWith("nova_gizmo_") == true) {
                            gizmoLastX = 0f
                            gizmoLastY = 0f
                            gizmoRotateRemainder = 0f
                            gizmoScaleRemainder = 0f
                        }
                    }
                )
            ) {
                if (lightEnabled) {
                    LightNode(
                        type = LightManager.Type.POINT,
                        intensity = lightPower,
                        position = Position(2.2f, 2.4f, 2.0f),
                        apply = { color(1f, 0.88f, 0.72f); falloff(9f) }
                    )
                }
                if (fillLightEnabled) {
                    LightNode(
                        type = LightManager.Type.POINT,
                        intensity = 6500f,
                        position = Position(-2.4f, 1.2f, 1.6f),
                        apply = { color(0.55f, 0.72f, 1f); falloff(8f) }
                    )
                }
                if (rimLightEnabled) {
                    LightNode(
                        type = LightManager.Type.POINT,
                        intensity = 9000f,
                        position = Position(0.4f, 2.8f, -2.5f),
                        apply = { color(0.68f, 0.48f, 1f); falloff(7f) }
                    )
                }
                instance?.let { modelInstance ->
                    val rootHolder = remember(modelInstance) { arrayOfNulls<SceneModelNode>(1) }
                    ModelNode(
                        modelInstance = modelInstance,
                        autoAnimate = false,
                        position = nodePosition,
                        rotation = nodeRotation,
                        scale = nodeScale,
                        isEditable = true,
                        apply = { rootHolder[0] = this }
                    )
                    SideEffect {
                        val root = rootHolder[0]
                        if (importedModelRoot !== root) {
                            importedModelRoot = root
                            selectedImportedNode = null
                        }
                    }
                }
                if (selectedObject != null && tool == "Rotate") {
                    val ringRadius = 0.78f
                    val ringSegments = 40
                    val ringDotRadius = 0.026f
                    val axisXMaterial = remember(engine, materialLoader) { materialLoader.createColorInstance(Color(0xFFFF6677), metallic = 0.15f, roughness = 0.3f) }
                    val axisYMaterial = remember(engine, materialLoader) { materialLoader.createColorInstance(Color(0xFF65D68A), metallic = 0.15f, roughness = 0.3f) }
                    val axisZMaterial = remember(engine, materialLoader) { materialLoader.createColorInstance(Color(0xFF63A8FF), metallic = 0.15f, roughness = 0.3f) }
                    // Build each rotation ring from closely spaced 3D segments. Every segment
                    // carries the same axis handle name so dragging anywhere on a ring works.
                    for (segment in 0 until ringSegments) {
                        val angle = (2.0 * Math.PI * segment / ringSegments)
                        val a = kotlin.math.cos(angle).toFloat() * ringRadius
                        val b = kotlin.math.sin(angle).toFloat() * ringRadius
                        key("rotate_x_$segment") {
                            SphereNode(radius = ringDotRadius, materialInstance = axisXMaterial,
                                position = Position(pivotX, pivotY + a, pivotZ + b),
                                apply = { name = "nova_gizmo_rotate_x"; isEditable = true })
                        }
                        key("rotate_y_$segment") {
                            SphereNode(radius = ringDotRadius, materialInstance = axisYMaterial,
                                position = Position(pivotX + a, pivotY, pivotZ + b),
                                apply = { name = "nova_gizmo_rotate_y"; isEditable = true })
                        }
                        key("rotate_z_$segment") {
                            SphereNode(radius = ringDotRadius, materialInstance = axisZMaterial,
                                position = Position(pivotX + a, pivotY + b, pivotZ),
                                apply = { name = "nova_gizmo_rotate_z"; isEditable = true })
                        }
                    }
                }
                if (selectedObject != null && tool == "Scale") {
                    val obj = selectedObject
                    val axisXMaterial = remember(engine, materialLoader) { materialLoader.createColorInstance(Color(0xFFFF6677)) }
                    val axisYMaterial = remember(engine, materialLoader) { materialLoader.createColorInstance(Color(0xFF65D68A)) }
                    val axisZMaterial = remember(engine, materialLoader) { materialLoader.createColorInstance(Color(0xFF63A8FF)) }
                    CubeNode(position = Position(pivotX + 0.72f, pivotY, pivotZ), scale = Scale(0.16f), materialInstance = axisXMaterial, apply = { name = "nova_gizmo_scale_x"; isEditable = true })
                    CubeNode(position = Position(pivotX, pivotY + 0.72f, pivotZ), scale = Scale(0.16f), materialInstance = axisYMaterial, apply = { name = "nova_gizmo_scale_y"; isEditable = true })
                    CubeNode(position = Position(pivotX, pivotY, pivotZ + 0.72f), scale = Scale(0.16f), materialInstance = axisZMaterial, apply = { name = "nova_gizmo_scale_z"; isEditable = true })
                }
                if (selectedObject != null && tool == "Move") {
                    val obj = selectedObject
                    val axisXMaterial = remember(engine, materialLoader) { materialLoader.createColorInstance(Color(0xFFFF6677)) }
                    val axisYMaterial = remember(engine, materialLoader) { materialLoader.createColorInstance(Color(0xFF65D68A)) }
                    val axisZMaterial = remember(engine, materialLoader) { materialLoader.createColorInstance(Color(0xFF63A8FF)) }
                    CylinderNode(radius = 0.018f, height = 0.62f, materialInstance = axisXMaterial,
                        position = Position(pivotX + 0.32f, pivotY, pivotZ), rotation = Rotation(0f, 0f, 90f),
                        apply = { name = "nova_gizmo_x"; isEditable = true })
                    ConeNode(radius = 0.055f, height = 0.16f, materialInstance = axisXMaterial,
                        position = Position(pivotX + 0.72f, pivotY, pivotZ), rotation = Rotation(0f, 0f, -90f),
                        apply = { name = "nova_gizmo_x"; isEditable = true })
                    CylinderNode(radius = 0.018f, height = 0.62f, materialInstance = axisYMaterial,
                        position = Position(pivotX, pivotY + 0.32f, pivotZ),
                        apply = { name = "nova_gizmo_y"; isEditable = true })
                    ConeNode(radius = 0.055f, height = 0.16f, materialInstance = axisYMaterial,
                        position = Position(pivotX, pivotY + 0.72f, pivotZ),
                        apply = { name = "nova_gizmo_y"; isEditable = true })
                    CylinderNode(radius = 0.018f, height = 0.62f, materialInstance = axisZMaterial,
                        position = Position(pivotX, pivotY, pivotZ + 0.32f), rotation = Rotation(90f, 0f, 0f),
                        apply = { name = "nova_gizmo_z"; isEditable = true })
                    ConeNode(radius = 0.055f, height = 0.16f, materialInstance = axisZMaterial,
                        position = Position(pivotX, pivotY, pivotZ + 0.72f), rotation = Rotation(90f, 0f, 0f),
                        apply = { name = "nova_gizmo_z"; isEditable = true })
                }
                objects.forEach { obj ->
                    if (obj.visible) {
                        val isSelected = obj.id in selectedObjectIds
                        key(obj.id, isSelected) {
                            val p = Position(obj.x, obj.y, obj.z)
                            val r = Rotation(obj.rotationX, obj.rotation, obj.rotationZ)
                            val sc = Scale(obj.scale * obj.scaleX, obj.scale * obj.scaleY, obj.scale * obj.scaleZ)
                            val material = remember(engine, materialLoader, obj.colorHex, obj.metallic, obj.roughness, isSelected) {
                                materialLoader.createColorInstance(novaDisplayColor(obj.colorHex, isSelected), metallic = obj.metallic.coerceIn(0f, 1f), roughness = obj.roughness.coerceIn(0.04f, 1f))
                            }
                            when (obj.type) {
                                "sphere" -> SphereNode(position = p, rotation = r, scale = sc, materialInstance = material, apply = { name = obj.id })
                                "cylinder" -> CylinderNode(radius = 0.5f, height = 1f, position = p, rotation = r, scale = sc, materialInstance = material, apply = { name = obj.id })
                                "cone" -> ConeNode(radius = 0.5f, height = 1f, position = p, rotation = r, scale = sc, materialInstance = material, apply = { name = obj.id })
                                else -> CubeNode(position = p, rotation = r, scale = sc, materialInstance = material, apply = { name = obj.id })
                            }
                        }
                    }
                }
            }
            if (instance == null) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Cyan, strokeWidth = 2.dp, modifier = Modifier.size(25.dp))
                    Spacer(Modifier.height(9.dp))
                    Text(if (rigPreviewUri != null) "Loading baked rig pose…" else if (modelUri == null) "Loading NOVA starter scene…" else "Loading imported model…", color = Color.White, fontSize = 11.sp)
                }
            }
        }
        Surface(Modifier.align(Alignment.TopStart).padding(10.dp), color = Color(0xAA090B13), shape = RoundedCornerShape(8.dp)) {
            Column(Modifier.padding(horizontal = 9.dp, vertical = 6.dp)) {
                Text("LIVE VIEWPORT • TAP TO SELECT", color = Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                selectedObject?.let {
                    Text("ACTIVE: ${it.name}", color = Color.White, fontSize = 9.sp)
                }
            }
        }
        if (rigPreviewUri != null) {
            Surface(Modifier.align(Alignment.TopEnd).padding(10.dp), color = Color(0xDD171D2B), shape = RoundedCornerShape(10.dp)) {
                Column(Modifier.padding(horizontal = 9.dp, vertical = 6.dp), horizontalAlignment = Alignment.End) {
                    Text("RIG PREVIEW IN FILAMENT", color = Cyan, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                    TextButton(onClick = onClearRigPreview, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                        Text("Restore source model", color = Color.White, fontSize = 9.sp)
                    }
                }
            }
        }
        if (selectedObject != null) {
            Column(
                Modifier.align(Alignment.BottomEnd).padding(10.dp)
                    .background(Color(0xDD090B13), RoundedCornerShape(12.dp)).padding(9.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("$tool GIZMO • DRAG AXES", color = Cyan, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                listOf("X", "Y", "Z").forEach { axis ->
                    GizmoHandle(axis, tool) { dx, dy ->
                        val amount = when (tool) {
                            "Move" -> if (axis == "Y") -dy / 90f else dx / 90f
                            "Rotate" -> if (axis == "X") dy * 1.2f else dx * 1.2f
                            else -> dx / 100f
                        }
                        updateSelectedMany { obj ->
                            when (tool) {
                                "Move" -> when (axis) {
                                    "X" -> obj.copy(x = (obj.x + amount).coerceIn(-3f, 3f))
                                    "Y" -> obj.copy(y = (obj.y + amount).coerceIn(-3f, 3f))
                                    else -> obj.copy(z = (obj.z + amount).coerceIn(-3f, 3f))
                                }
                                "Rotate" -> when (axis) {
                                    "X" -> obj.copy(rotationX = (obj.rotationX + amount).coerceIn(-180f, 180f))
                                    "Y" -> obj.copy(rotation = (obj.rotation + amount).coerceIn(-180f, 180f))
                                    else -> obj.copy(rotationZ = (obj.rotationZ + amount).coerceIn(-180f, 180f))
                                }
                                else -> when (axis) {
                                    "X" -> obj.copy(scaleX = (obj.scaleX + amount).coerceIn(0.2f, 3f))
                                    "Y" -> obj.copy(scaleY = (obj.scaleY + amount).coerceIn(0.2f, 3f))
                                    else -> obj.copy(scaleZ = (obj.scaleZ + amount).coerceIn(0.2f, 3f))
                                }
                            }
                        }
                    }
                }
            }
        }
        // Preset views rebuild the orbit manipulator around the scene origin.
        Surface(
            Modifier.align(Alignment.BottomStart).padding(8.dp).fillMaxWidth(0.82f),
            color = Color(0xDD090B13), shape = RoundedCornerShape(12.dp)
        ) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                listOf("Home", "Front", "Back", "Left", "Right", "Top", "Iso").forEach { preset ->
                    TextButton(
                        onClick = { applyCameraPreset(preset) },
                        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 4.dp)
                    ) {
                        Text(preset, color = if (preset == "Iso") Cyan else Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                }
                TextButton(
                    onClick = {
                        val eye = cameraNode.worldPosition
                        savedCameraEyeX = eye.x; savedCameraEyeY = eye.y; savedCameraEyeZ = eye.z
                        prefs.edit().putFloat("saved_camera_eye_x", savedCameraEyeX)
                            .putFloat("saved_camera_eye_y", savedCameraEyeY)
                            .putFloat("saved_camera_eye_z", savedCameraEyeZ).apply()
                    },
                    contentPadding = PaddingValues(horizontal = 7.dp, vertical = 4.dp)
                ) { Text("Save", color = Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold) }
                TextButton(
                    onClick = {
                        cameraEyeX = savedCameraEyeX; cameraEyeY = savedCameraEyeY; cameraEyeZ = savedCameraEyeZ
                        cameraPresetVersion++
                        prefs.edit().putFloat("camera_eye_x", cameraEyeX)
                            .putFloat("camera_eye_y", cameraEyeY).putFloat("camera_eye_z", cameraEyeZ).apply()
                    },
                    contentPadding = PaddingValues(horizontal = 7.dp, vertical = 4.dp)
                ) { Text("Restore", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }

    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        listOf("Move" to Icons.Default.OpenWith, "Rotate" to Icons.Default.Refresh, "Scale" to Icons.Default.AspectRatio).forEach { (name, icon) ->
            Surface(
                modifier = Modifier.weight(1f),
                onClick = { tool = name },
                color = if (tool == name) Violet.copy(alpha = .24f) else Panel,
                shape = RoundedCornerShape(11.dp)
            ) {
                Column(Modifier.padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(icon, null, tint = if (tool == name) Cyan else Muted, modifier = Modifier.size(19.dp))
                    Text(name, color = if (tool == name) Color.White else Muted, fontSize = 10.sp)
                }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("ANIMATION TIMELINE", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text("30 FPS • 4s • ${animationFrames.size} object + ${cameraKeyframes.size} camera keys", color = Muted, fontSize = 9.sp)
                }
                Text("FRAME $timelineFrame / 120", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("EASING", color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 8.dp))
                listOf("Linear", "Ease In", "Ease Out", "Ease In-Out").forEach { mode ->
                    val active = animationEasing == mode
                    Surface(
                        onClick = { animationEasing = mode },
                        color = if (active) Violet.copy(alpha = 0.28f) else Color(0xFF20283A),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).padding(horizontal = 2.dp)
                    ) {
                        Text(mode, color = if (active) Cyan else Muted, fontSize = 8.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 3.dp, vertical = 8.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
            Slider(
                value = timelineFrame.toFloat(),
                onValueChange = { value ->
                    animationPlaying = false
                    timelineFrame = value.toInt().coerceIn(0, 120)
                    applyAnimationFrame(timelineFrame)
                    applyCameraAnimationFrame(timelineFrame)
                },
                valueRange = 0f..120f,
                colors = SliderDefaults.colors(thumbColor = Cyan, activeTrackColor = Violet)
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                OutlinedButton(onClick = { addCameraKeyframe() }) {
                    Icon(Icons.Default.Videocam, null, modifier = Modifier.size(15.dp)); Text("Camera", fontSize = 10.sp)
                }
                Button(onClick = { addAnimationKeyframe() }, enabled = selectedObjectIds.isNotEmpty(),
                    modifier = Modifier.weight(1.2f), colors = ButtonDefaults.buttonColors(containerColor = Violet)) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(15.dp)); Text("Keyframe", fontSize = 10.sp)
                }
                OutlinedButton(onClick = {
                    if (animationPlaying) {
                        animationPlaying = false
                        animationStatus = "Playback paused at frame $timelineFrame."
                    } else {
                        if (timelineFrame >= 120) timelineFrame = 0
                        if (animationFrames.isEmpty()) animationStatus = "Add keyframes to animate selected objects."
                        else { animationPlaying = true; animationStatus = "Playing • 30 FPS" }
                    }
                }, modifier = Modifier.weight(1f)) {
                    Icon(if (animationPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, modifier = Modifier.size(15.dp)); Text(if (animationPlaying) "Pause" else "Play", fontSize = 10.sp)
                }
                OutlinedButton(onClick = {
                    animationPlaying = false; timelineFrame = 0; applyAnimationFrame(0); animationStatus = "Stopped at frame 0."
                }, modifier = Modifier.weight(.8f)) {
                    Icon(Icons.Default.Stop, null, modifier = Modifier.size(15.dp)); Text("Stop", fontSize = 10.sp)
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(animationStatus, color = Muted, fontSize = 9.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    val targets = selectedObjectIds
                    val before = animationFrames.size
                    animationFrames = animationFrames.filterNot { it.frame == timelineFrame && (targets.isEmpty() || it.objectId in targets) }
                    animationStatus = "Removed ${before - animationFrames.size} keyframe(s) at frame $timelineFrame."
                }, enabled = animationFrames.any { it.frame == timelineFrame && (selectedObjectIds.isEmpty() || it.objectId in selectedObjectIds) }) {
                    Text("Delete key", color = Color(0xFFFFC66D), fontSize = 9.sp)
                }
                TextButton(onClick = {
                    animationPlaying = false; animationFrames = emptyList(); timelineFrame = 0
                    animationStatus = "All keyframes cleared."
                }, enabled = animationFrames.isNotEmpty()) { Text("Clear keys", color = Color(0xFFFF7B86), fontSize = 9.sp) }
            }
            if (animationFrames.isNotEmpty()) {
                Text("KEYFRAME MARKERS • TAP TO SCRUB", color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    animationFrames.groupBy { it.frame }.toSortedMap().forEach { (frame, keys) ->
                        Surface(
                            onClick = { animationPlaying = false; timelineFrame = frame; applyAnimationFrame(frame) },
                            color = if (timelineFrame == frame) Violet.copy(alpha = 0.32f) else Color(0xFF20283A),
                            shape = RoundedCornerShape(7.dp)
                        ) {
                            Text("$frame • ${keys.size}", color = if (timelineFrame == frame) Cyan else Color.White,
                                fontSize = 9.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp))
                        }
                    }
                }
                animationFrames.groupBy { it.objectId }.forEach { (objectId, keys) ->
                    val objectName = objects.firstOrNull { it.id == objectId }?.name ?: "Removed object"
                    Text("$objectName • ${keys.size} key(s)", color = Muted, fontSize = 8.sp)
                }
            }
            Text("Object and camera keyframes share one timeline. Imported GLB skeleton keyframe editing is not yet supported.", color = Muted, fontSize = 9.sp)
        }
    }
    Spacer(Modifier.height(10.dp))
    Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("SCENE LIGHTING", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (lightEnabled) "Warm point light enabled" else "Default studio lighting", color = Color.White, fontSize = 10.sp, modifier = Modifier.weight(1f))
                Switch(checked = lightEnabled, onCheckedChange = { lightEnabled = it })
            }
            if (lightEnabled) AxisSlider("Key power", lightPower, 1000f, 50000f) { lightPower = it }
            Divider(color = Color(0xFF30394D))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Cool fill light", color = Color.White, fontSize = 11.sp)
                    Text("Soft side illumination", color = Muted, fontSize = 9.sp)
                }
                Switch(checked = fillLightEnabled, onCheckedChange = {
                    fillLightEnabled = it
                    prefs.edit().putBoolean("fill_light_enabled", it).apply()
                })
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Violet rim light", color = Color.White, fontSize = 11.sp)
                    Text("Back-edge separation", color = Muted, fontSize = 9.sp)
                }
                Switch(checked = rimLightEnabled, onCheckedChange = {
                    rimLightEnabled = it
                    prefs.edit().putBoolean("rim_light_enabled", it).apply()
                })
            }
            Text("Three-point studio rig • key, fill and rim lights", color = Muted, fontSize = 9.sp)
        }
    }
    Spacer(Modifier.height(8.dp))
    Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("$tool TRANSFORM", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                TextButton(onClick = {
                    if (selectedObjectIds.isNotEmpty()) updateSelectedMany { it.copy(x=0f, y=0f, z=0f, rotation=0f, rotationX=0f, rotationZ=0f, scale=1f, scaleX=1f, scaleY=1f, scaleZ=1f) }
                    else { x=0f; y=0f; z=0f; rx=0f; ry=0f; rz=0f; uniformScale=1f }
                }) { Text("Reset", color = Violet, fontSize = 11.sp) }
            }
            if (selectedObject != null) {
                Text("Editing ${selectedObjectIds.size} selected object(s) • ${selectedObject.name} is the reference", color = Color.White, fontSize = 11.sp)
                Text("MATERIAL COLOR", color = Muted, fontSize = 9.sp, letterSpacing = 1.2.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    NovaMaterialPalette.forEach { hex ->
                        Surface(
                            onClick = { updateSelectedMany { it.copy(colorHex = hex) } },
                            color = novaColor(hex),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.size(27.dp),
                            border = if (selectedObject.colorHex.equals(hex, ignoreCase = true)) androidx.compose.foundation.BorderStroke(2.dp, Color.White) else null
                        ) {}
                    }
                }
                Text(selectedObject.colorHex.uppercase() + "  •  applies to selected objects", color = Muted, fontSize = 9.sp)
                Text("PBR MATERIAL PRESETS", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("Metal", "Plastic", "Matte", "Ceramic", "Rubber", "Glossy").forEach { preset ->
                        OutlinedButton(
                            onClick = { updateSelectedMany { applyMaterialPreset(it, preset) } },
                            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp)
                        ) { Text(preset, fontSize = 9.sp, color = Cyan) }
                    }
                }
                AxisSlider("Metal", selectedObject.metallic, 0f, 1f) { value ->
                    val delta = value - selectedObject.metallic
                    updateSelectedMany { it.copy(metallic = (it.metallic + delta).coerceIn(0f, 1f)) }
                }
                AxisSlider("Rough", selectedObject.roughness, 0.04f, 1f) { value ->
                    val delta = value - selectedObject.roughness
                    updateSelectedMany { it.copy(roughness = (it.roughness + delta).coerceIn(0.04f, 1f)) }
                }
                when (tool) {
                    "Move" -> {
                        AxisSlider("X", selectedObject.x, -3f, 3f) { v -> val d=v-selectedObject.x; updateSelectedMany { it.copy(x=(it.x+d).coerceIn(-3f,3f)) } }
                        AxisSlider("Y", selectedObject.y, -3f, 3f) { v -> val d=v-selectedObject.y; updateSelectedMany { it.copy(y=(it.y+d).coerceIn(-3f,3f)) } }
                        AxisSlider("Z", selectedObject.z, -3f, 3f) { v -> val d=v-selectedObject.z; updateSelectedMany { it.copy(z=(it.z+d).coerceIn(-3f,3f)) } }
                    }
                    "Rotate" -> {
                        AxisSlider("X°", selectedObject.rotationX, -180f, 180f) { v -> val d=v-selectedObject.rotationX; updateSelectedMany { it.copy(rotationX=(it.rotationX+d).coerceIn(-180f,180f)) } }
                        AxisSlider("Y°", selectedObject.rotation, -180f, 180f) { v -> val d=v-selectedObject.rotation; updateSelectedMany { it.copy(rotation=(it.rotation+d).coerceIn(-180f,180f)) } }
                        AxisSlider("Z°", selectedObject.rotationZ, -180f, 180f) { v -> val d=v-selectedObject.rotationZ; updateSelectedMany { it.copy(rotationZ=(it.rotationZ+d).coerceIn(-180f,180f)) } }
                    }
                    else -> {
                        AxisSlider("Uniform", selectedObject.scale, 0.2f, 4f) { v -> val ratio=v/selectedObject.scale.coerceAtLeast(0.001f); updateSelectedMany { it.copy(scale=(it.scale*ratio).coerceIn(0.2f,4f)) } }
                        AxisSlider("Scale X", selectedObject.scaleX, 0.2f, 3f) { v -> val ratio=v/selectedObject.scaleX.coerceAtLeast(0.001f); updateSelectedMany { it.copy(scaleX=(it.scaleX*ratio).coerceIn(0.2f,3f)) } }
                        AxisSlider("Scale Y", selectedObject.scaleY, 0.2f, 3f) { v -> val ratio=v/selectedObject.scaleY.coerceAtLeast(0.001f); updateSelectedMany { it.copy(scaleY=(it.scaleY*ratio).coerceIn(0.2f,3f)) } }
                        AxisSlider("Scale Z", selectedObject.scaleZ, 0.2f, 3f) { v -> val ratio=v/selectedObject.scaleZ.coerceAtLeast(0.001f); updateSelectedMany { it.copy(scaleZ=(it.scaleZ*ratio).coerceIn(0.2f,3f)) } }
                    }
                }
            } else when (tool) {
                "Move" -> { AxisSlider("X", x, -3f, 3f) { x=it }; AxisSlider("Y", y, -3f, 3f) { y=it }; AxisSlider("Z", z, -3f, 3f) { z=it } }
                "Rotate" -> { AxisSlider("X°", rx, -180f, 180f) { rx=it }; AxisSlider("Y°", ry, -180f, 180f) { ry=it }; AxisSlider("Z°", rz, -180f, 180f) { rz=it } }
                else -> AxisSlider("Uniform", uniformScale, 0.2f, 4f) { uniformScale=it }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onImport, modifier = Modifier.weight(1.25f).height(48.dp), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Violet)) {
            Icon(Icons.Default.FileOpen, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Import Model", fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
        OutlinedButton(
            onClick = {
                prefs.edit()
                    .putFloat("x", x).putFloat("y", y).putFloat("z", z)
                    .putFloat("rx", rx).putFloat("ry", ry).putFloat("rz", rz)
                    .putFloat("scale", uniformScale)
                    .putFloat("camera_eye_x", cameraEyeX).putFloat("camera_eye_y", cameraEyeY).putFloat("camera_eye_z", cameraEyeZ)
                    .putFloat("saved_camera_eye_x", savedCameraEyeX).putFloat("saved_camera_eye_y", savedCameraEyeY).putFloat("saved_camera_eye_z", savedCameraEyeZ)
                    .putBoolean("light_enabled", lightEnabled)
                    .putFloat("light_power", lightPower)
                    .putString("model_uri", modelUri)
                    .putString("objects_json", saveSceneObjects(objects))
                    .putString("animation_json", saveAnimationKeyframes(animationFrames))
                    .putString("animation_easing", animationEasing)
                    .putString("camera_animation_json", saveCameraKeyframes(cameraKeyframes))
                    .putString("imported_node_edits", importedNodeEditsJson)
                    .apply()
                val snapshot = JSONObject().apply {
                    put("x",x); put("y",y); put("z",z); put("rx",rx); put("ry",ry); put("rz",rz)
                    put("scale",uniformScale)
                    put("camera_eye_x", cameraEyeX); put("camera_eye_y", cameraEyeY); put("camera_eye_z", cameraEyeZ)
                    put("saved_camera_eye_x", savedCameraEyeX); put("saved_camera_eye_y", savedCameraEyeY); put("saved_camera_eye_z", savedCameraEyeZ)
                    put("light_enabled",lightEnabled); put("light_power",lightPower)
                    put("model_uri",modelUri ?: ""); put("objects_json",saveSceneObjects(objects))
                    put("animation_json", saveAnimationKeyframes(animationFrames))
                    put("animation_easing", animationEasing)
                    put("camera_animation_json", saveCameraKeyframes(cameraKeyframes))
                    put("imported_node_edits", importedNodeEditsJson)
                }.toString()
                onSaveProject(projectId, projectName, snapshot)
                projectSaved = true
            },
            modifier = Modifier.weight(1f).height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Cyan)
        ) {
            Icon(Icons.Default.Save, null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(5.dp))
            Text(if (projectSaved) "Saved" else "Save Scene", fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
    Spacer(Modifier.height(8.dp))
    OutlinedButton(
        onClick = onImportProject,
        modifier = Modifier.fillMaxWidth().height(44.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Violet)
    ) {
        Icon(Icons.Default.FileDownload, null, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(7.dp))
        Text("Import NOVA 3D Project File", fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
    Spacer(Modifier.height(6.dp))
    OutlinedButton(
        onClick = { onExportObj(exportNovaPrimitivesToObj(objects)) },
        enabled = objects.any { it.visible },
        modifier = Modifier.fillMaxWidth().height(44.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Violet)
    ) {
        Icon(Icons.Default.FileDownload, null, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(7.dp))
        Text("Export Visible 3D Primitives (.OBJ)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
    Spacer(Modifier.height(6.dp))
    OutlinedButton(
        onClick = {
            onExportGlb(runCatching {
                val novaScene = exportNovaPrimitivesToGlb(objects)
                if (modelUri.isNullOrBlank()) novaScene else {
                    val importedBytes = context.contentResolver.openInputStream(Uri.parse(modelUri))
                        ?.use { it.readBytes() } ?: error("Could not read the imported model for scene export.")
                    val editedImportedBytes = applyImportedNodeEditsToGlb(importedBytes, importedNodeEditsJson)
                    mergeGlbScenes(editedImportedBytes, novaScene)
                }
            })
        },
        enabled = modelUri != null || objects.any { it.visible },
        modifier = Modifier.fillMaxWidth().height(44.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Cyan)
    ) {
        Icon(Icons.Default.FileDownload, null, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(7.dp))
        Text("Export Visible Scene (.GLB)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
    Spacer(Modifier.height(6.dp))
    OutlinedButton(
        onClick = {
            val objectsJson = saveSceneObjects(objects)
            val snapshot = JSONObject().apply {
                put("x", x); put("y", y); put("z", z)
                put("rx", rx); put("ry", ry); put("rz", rz)
                put("scale", uniformScale)
                put("camera_eye_x", cameraEyeX); put("camera_eye_y", cameraEyeY); put("camera_eye_z", cameraEyeZ)
                put("saved_camera_eye_x", savedCameraEyeX); put("saved_camera_eye_y", savedCameraEyeY); put("saved_camera_eye_z", savedCameraEyeZ)
                put("light_enabled", lightEnabled)
                put("light_power", lightPower)
                put("model_uri", modelUri ?: "")
                put("objects_json", objectsJson)
                put("animation_json", saveAnimationKeyframes(animationFrames))
                put("animation_easing", animationEasing)
                put("imported_node_edits", importedNodeEditsJson)
            }.toString()
            onExportProject(snapshot)
        },
        modifier = Modifier.fillMaxWidth().height(44.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Cyan)
    ) {
        Icon(Icons.Default.FileUpload, null, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(7.dp))
        Text("Export Project File (.nova3d.json)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
    Spacer(Modifier.height(10.dp))
    if (importedModelRoot != null && importedModelRoot!!.nodes.isNotEmpty()) {
        Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("IMPORTED MODEL HIERARCHY • ${importedModelRoot!!.nodes.size} NODES" + if (importedNodeRevision > 0) " • EDITED" else "", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                importedModelRoot!!.nodes.forEachIndexed { index, node ->
                    val nodeName = node.name?.takeIf { it.isNotBlank() } ?: "Model Node ${index + 1}"
                    Surface(
                        onClick = { selectedObjectIds = emptySet(); selectedObjectId = null; selectedImportedNode = node },
                        color = if (selectedImportedNode?.entity == node.entity) Violet.copy(alpha = .24f) else Color.Transparent,
                        shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(Modifier.padding(horizontal = 7.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AccountTree, null, tint = if (selectedImportedNode?.entity == node.entity) Cyan else Muted, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(7.dp))
                            Text(nodeName, color = Color.White, fontSize = 10.sp, modifier = Modifier.weight(1f))
                            Text(if (node.isVisible) "VISIBLE" else "HIDDEN", color = if (node.isVisible) Cyan else Muted, fontSize = 8.sp)
                            IconButton(onClick = { node.isVisible = !node.isVisible; importedNodeRevision++; persistImportedNodeEdits() }, modifier = Modifier.size(30.dp)) {
                                Icon(if (node.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff, null, tint = Cyan, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }
                selectedImportedNode?.let { node ->
                    Text("NODE TRANSFORM • ${node.name ?: "Selected node"}", color = Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    AxisSlider("Node X", node.position.x, -5f, 5f) { value -> val p = node.position; node.position = Position(value, p.y, p.z); importedNodeRevision++; persistImportedNodeEdits() }
                    AxisSlider("Node Y", node.position.y, -5f, 5f) { value -> val p = node.position; node.position = Position(p.x, value, p.z); importedNodeRevision++; persistImportedNodeEdits() }
                    AxisSlider("Node Z", node.position.z, -5f, 5f) { value -> val p = node.position; node.position = Position(p.x, p.y, value); importedNodeRevision++; persistImportedNodeEdits() }
                    AxisSlider("Rotate X°", node.rotation.x, -180f, 180f) { value -> val r = node.rotation; node.rotation = Rotation(value, r.y, r.z); importedNodeRevision++; persistImportedNodeEdits() }
                    AxisSlider("Rotate Y°", node.rotation.y, -180f, 180f) { value -> val r = node.rotation; node.rotation = Rotation(r.x, value, r.z); importedNodeRevision++; persistImportedNodeEdits() }
                    AxisSlider("Rotate Z°", node.rotation.z, -180f, 180f) { value -> val r = node.rotation; node.rotation = Rotation(r.x, r.y, value); importedNodeRevision++; persistImportedNodeEdits() }
                    AxisSlider("Scale X", node.scale.x, 0.1f, 4f) { value -> val s = node.scale; node.scale = Scale(value, s.y, s.z); importedNodeRevision++; persistImportedNodeEdits() }
                    AxisSlider("Scale Y", node.scale.y, 0.1f, 4f) { value -> val s = node.scale; node.scale = Scale(s.x, value, s.z); importedNodeRevision++; persistImportedNodeEdits() }
                    AxisSlider("Scale Z", node.scale.z, 0.1f, 4f) { value -> val s = node.scale; node.scale = Scale(s.x, s.y, value); importedNodeRevision++; persistImportedNodeEdits() }
                    OutlinedButton(
                        onClick = {
                            node.position = Position(0f, 0f, 0f)
                            node.rotation = Rotation(0f, 0f, 0f)
                            node.scale = Scale(1f, 1f, 1f)
                            importedNodeRevision++
                            persistImportedNodeEdits()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.RestartAlt, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reset selected node transform", fontSize = 10.sp)
                    }
                }
                if (importedModelRoot!!.materialVariantNames.isNotEmpty()) {
                    Divider(color = Color(0xFF30394D))
                    Text("GLTF MATERIAL VARIANTS", color = Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        importedModelRoot!!.materialVariantNames.forEachIndexed { variantIndex, variantName ->
                            OutlinedButton(
                                onClick = { importedModelRoot?.modelInstance?.applyMaterialVariant(variantIndex) },
                                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp)
                            ) { Text(variantName, fontSize = 9.sp, color = Cyan) }
                        }
                    }
                }
                if (importedModelRoot!!.animationCount > 0) {
                    Divider(color = Color(0xFF30394D))
                    Text("IMPORTED GLTF ANIMATION CLIPS • ${importedModelRoot!!.animationCount}", color = Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    AxisSlider("Clip speed", importedAnimationSpeed, 0.1f, 2.5f) { importedAnimationSpeed = it }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Loop imported animation", color = Color.White, fontSize = 10.sp, modifier = Modifier.weight(1f))
                        Switch(checked = importedAnimationLoop, onCheckedChange = { importedAnimationLoop = it })
                    }
                    importedModelRoot!!.animationCount.let { count ->
                        (0 until count).forEach { clipIndex ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(
                                    onClick = { importedModelRoot?.playAnimation(clipIndex, speed = importedAnimationSpeed, loop = importedAnimationLoop) },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = Violet)
                                ) { Text("Play Clip ${clipIndex + 1}", fontSize = 9.sp) }
                                OutlinedButton(
                                    onClick = { importedModelRoot?.stopAnimation(clipIndex) },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Stop Clip", fontSize = 9.sp) }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    Text("SCENE HIERARCHY", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Button(onClick = { objects = objects + ScenePrimitive(java.util.UUID.randomUUID().toString(), "Cube ${objects.count { it.type == "cube" } + 1}", "cube", x = (objects.size % 3 - 1) * 0.55f) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Violet)) {
            Icon(Icons.Default.AddBox, null); Spacer(Modifier.width(4.dp)); Text("Add Cube", fontSize = 11.sp)
        }
        Button(onClick = { objects = objects + ScenePrimitive(java.util.UUID.randomUUID().toString(), "Sphere ${objects.count { it.type == "sphere" } + 1}", "sphere", x = (objects.size % 3 - 1) * 0.55f) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Panel)) {
            Icon(Icons.Default.Circle, null); Spacer(Modifier.width(4.dp)); Text("Add Sphere", fontSize = 11.sp)
        }
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Button(onClick = { objects = objects + ScenePrimitive(java.util.UUID.randomUUID().toString(), "Cylinder ${objects.count { it.type == "cylinder" } + 1}", "cylinder", x = (objects.size % 3 - 1) * 0.55f) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Panel)) {
            Icon(Icons.Default.Circle, null); Spacer(Modifier.width(4.dp)); Text("Add Cylinder", fontSize = 10.sp)
        }
        Button(onClick = { objects = objects + ScenePrimitive(java.util.UUID.randomUUID().toString(), "Cone ${objects.count { it.type == "cone" } + 1}", "cone", x = (objects.size % 3 - 1) * 0.55f) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Panel)) {
            Icon(Icons.Default.ChangeHistory, null); Spacer(Modifier.width(4.dp)); Text("Add Cone", fontSize = 10.sp)
        }
    }

    if (selectedObject != null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { renameValue = selectedObject.name; showRename = true }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Edit, null, modifier = Modifier.size(15.dp)); Text("Rename", fontSize = 10.sp)
            }
            OutlinedButton(onClick = {
                val copy = selectedObject.copy(id = java.util.UUID.randomUUID().toString(), name = selectedObject.name + " Copy", x = selectedObject.x + 0.45f, groupId = null)
                objects = objects + copy
                selectedObjectId = copy.id
                selectedObjectIds = setOf(copy.id)
            }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(15.dp)); Text("Duplicate", fontSize = 10.sp)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = {
                val targets = expandedSelection()
                if (targets.size >= 2) {
                    val group = java.util.UUID.randomUUID().toString()
                    objects = objects.map { if (it.id in targets) it.copy(groupId = group) else it }
                    selectedObjectIds = targets
                    selectedObjectId = targets.firstOrNull()
                }
            }, enabled = expandedSelection().size >= 2,
                modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Panel)) {
                Icon(Icons.Default.Folder, null, modifier = Modifier.size(15.dp)); Text("Group selected", fontSize = 10.sp)
            }
            OutlinedButton(onClick = {
                val targets = expandedSelection()
                objects = objects.map { if (it.id in targets) it.copy(groupId = null) else it }
            }, enabled = objects.any { it.id in expandedSelection() && it.groupId != null },
                modifier = Modifier.weight(1f)) {
                Text("Ungroup selected", fontSize = 10.sp)
            }
        }
    }
    if (showRename && selectedObject != null) {
        AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("Rename object") },
            text = { OutlinedTextField(value = renameValue, onValueChange = { renameValue = it.take(40) }, singleLine = true, label = { Text("Object name") }) },
            confirmButton = { TextButton(onClick = { val name = renameValue.trim(); if (name.isNotEmpty()) updateSelected { it.copy(name = name) }; showRename = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { showRename = false }) { Text("Cancel") } },
            containerColor = Panel
        )
    }
    Spacer(Modifier.height(6.dp))
    Surface(color = Panel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("OBJECTS (${objects.size + 1}) • SELECTED ${selectedObjectIds.size}", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (selectedObjectIds.isNotEmpty()) TextButton(onClick = {
                    val targets = expandedSelection()
                    objects = objects.filterNot { it.id in targets }
                    animationFrames = animationFrames.filterNot { it.objectId in targets }
                    selectedObjectIds = emptySet()
                    selectedObjectId = null
                }) { Text("Delete selected", color = Color(0xFFFF7B86), fontSize = 10.sp) }
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (selectedObjectId == null) Violet.copy(alpha=.18f) else Color.Transparent).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ViewInAr, tint = Violet, contentDescription = null); Spacer(Modifier.width(8.dp))
                Text(if (modelUri == null) "NOVA Starter / Imported Model" else "Imported Model", color = Color.White, fontSize = 11.sp, modifier = Modifier.weight(1f)); Text("MODEL", color = Muted, fontSize = 9.sp)
            }
            objects.forEach { obj ->
                val isSelected = obj.id in selectedObjectIds
                Surface(onClick = { toggleObjectSelection(obj.id) }, color = if (isSelected) Violet.copy(alpha=.22f) else Color.Transparent, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (isSelected) Icons.Default.CheckCircle else when (obj.type) { "sphere" -> Icons.Default.Circle; "cylinder" -> Icons.Default.Circle; "cone" -> Icons.Default.ChangeHistory; else -> Icons.Default.ViewInAr }, tint = if (isSelected) Cyan else Muted, modifier = Modifier.size(18.dp), contentDescription = null)
                        Spacer(Modifier.width(8.dp)); Text(obj.name, color = if (obj.visible) Color.White else Muted, fontSize = 11.sp, modifier = Modifier.weight(1f)); if (!obj.visible) Text("HIDDEN", color = Color(0xFFFFC66D), fontSize = 8.sp); if (obj.groupId != null) Text("GROUP", color = Cyan, fontSize = 8.sp); Text(obj.type.uppercase(), color = Muted, fontSize = 9.sp)
                        IconButton(onClick = { objects = objects.map { item -> if (item.id == obj.id) item.copy(visible = !item.visible) else item } }, modifier = Modifier.size(30.dp)) {
                            Icon(if (obj.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff, contentDescription = if (obj.visible) "Hide object" else "Show object", tint = if (obj.visible) Cyan else Muted, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            if (objects.isEmpty()) Text("Add a cube or sphere to start a multi-object scene.", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(8.dp))
        }
    }
    Spacer(Modifier.height(6.dp))
    Text("Tap any grouped object to select its entire group • Transform, reset and delete apply to the whole selected group", color = Muted, fontSize = 10.sp)
    if (directorPreview != null) {
        val previewCommands = directorPreview!!
        AlertDialog(
            onDismissRequest = { directorPreview = null },
            title = { Text("Review Director plan") },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    Text("Offline plan • ${previewCommands.size} command(s). Nothing changes until you approve.", color = Muted, fontSize = 11.sp)
                    Spacer(Modifier.height(10.dp))
                    Text(directorPreviewText, color = Color.White, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val before = objects.toList()
                    val engine = SceneEngine(DirectorSceneAdapter.toDirectorState(before))
                    val result = engine.applyAll(previewCommands)
                    if (result.ok) {
                        val merged = DirectorSceneAdapter.mergeDirectorState(before, engine.state)
                        objects = merged
                        animationFrames = animationFrames.filter { frame -> merged.any { it.id == frame.objectId } }
                        selectedObjectId = merged.lastOrNull()?.id
                        selectedObjectIds = merged.takeLast((merged.size - before.size).coerceAtLeast(0)).map { it.id }.toSet()
                        lightEnabled = engine.state.light.enabled
                        lightPower = engine.state.light.intensity.coerceIn(1000f, 50000f)
                        animationPlaying = false
                        timelineFrame = 0
                        animationStatus = "Director applied ${previewCommands.size} approved command(s). Undo is available."
                    } else {
                        animationStatus = "Director apply cancelled: ${result.error ?: "unknown error"}"
                    }
                    directorPreview = null
                }) { Text("Approve & Apply", color = Cyan) }
            },
            dismissButton = {
                TextButton(onClick = { directorPreview = null }) { Text("Discard") }
            },
            containerColor = Panel
        )
    }
    if (directorPreviewError != null) {
        AlertDialog(
            onDismissRequest = { directorPreviewError = null },
            title = { Text("Director could not prepare a plan") },
            text = { Text(directorPreviewError!!, color = Muted) },
            confirmButton = { TextButton(onClick = { directorPreviewError = null }) { Text("OK") } },
            containerColor = Panel
        )
    }
}

@Composable
private fun GizmoHandle(axis: String, tool: String, onDrag: (Float, Float) -> Unit) {
    val tint = when (axis) { "X" -> Color(0xFFFF6677); "Y" -> Color(0xFF65D68A); else -> Color(0xFF63A8FF) }
    Surface(
        color = tint.copy(alpha = 0.20f),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.width(112.dp).height(32.dp)
            .pointerInput(axis, tool) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            }
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(axis, color = tint, fontWeight = FontWeight.Black, fontSize = 12.sp)
            Spacer(Modifier.width(8.dp))
            Text("DRAG", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Icon(Icons.Default.OpenWith, null, tint = tint, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun AxisSlider(label: String, value: Float, min: Float, max: Float, onValue: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Muted, fontSize = 11.sp, modifier = Modifier.width(38.dp))
        Slider(
            value = value.coerceIn(min, max),
            onValueChange = onValue,
            valueRange = min..max,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = Cyan, activeTrackColor = Violet, inactiveTrackColor = Color(0xFF343B4E))
        )
        Text(String.format(java.util.Locale.US, "%.2f", value), color = Color.White, fontSize = 10.sp, modifier = Modifier.width(43.dp))
    }
}

private fun loadSceneObjects(raw: String?): List<ScenePrimitive> = runCatching {
    if (raw.isNullOrBlank()) emptyList() else {
        val array = JSONArray(raw)
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            ScenePrimitive(o.getString("id"), o.getString("name"), o.getString("type"),
                o.optDouble("x",0.0).toFloat(), o.optDouble("y",0.0).toFloat(), o.optDouble("z",0.0).toFloat(),
                o.optDouble("rotation",0.0).toFloat(), o.optDouble("scale",1.0).toFloat(), o.optString("groupId").takeIf { it.isNotBlank() },
                o.optDouble("rotationX",0.0).toFloat(), o.optDouble("rotationZ",0.0).toFloat(),
                o.optDouble("scaleX",1.0).toFloat(), o.optDouble("scaleY",1.0).toFloat(), o.optDouble("scaleZ",1.0).toFloat(),
                o.optString("colorHex", "#56D9E8").takeIf { it.matches(Regex("#[0-9A-Fa-f]{6}")) } ?: "#56D9E8",
                o.optDouble("metallic", 0.12).toFloat().coerceIn(0f, 1f),
                o.optDouble("roughness", 0.48).toFloat().coerceIn(0.04f, 1f),
                o.optBoolean("visible", true))
        }
    }
}.getOrDefault(emptyList())

private fun saveSceneObjects(objects: List<ScenePrimitive>): String = JSONArray().apply {
    objects.forEach { obj -> put(JSONObject().apply {
        put("id",obj.id); put("name",obj.name); put("type",obj.type)
        put("x",obj.x); put("y",obj.y); put("z",obj.z); put("rotation",obj.rotation); put("scale",obj.scale); put("groupId",obj.groupId ?: "")
        put("rotationX",obj.rotationX); put("rotationZ",obj.rotationZ)
        put("scaleX",obj.scaleX); put("scaleY",obj.scaleY); put("scaleZ",obj.scaleZ)
        put("colorHex",obj.colorHex)
        put("metallic",obj.metallic); put("roughness",obj.roughness); put("visible",obj.visible)
    }) }
}.toString()


private fun loadProjects(raw: String?): List<NovaProject> = runCatching {
    if (raw.isNullOrBlank()) emptyList() else {
        val a = JSONArray(raw)
        (0 until a.length()).map { i -> val o = a.getJSONObject(i); NovaProject(o.getString("id"),o.getString("name"),o.optString("snapshot",""),o.optLong("updatedAt",0L)) }
    }
}.getOrDefault(emptyList())

private fun saveProjects(items: List<NovaProject>): String = JSONArray().apply {
    items.forEach { p -> put(JSONObject().apply { put("id",p.id); put("name",p.name); put("snapshot",p.snapshot); put("updatedAt",p.updatedAt) }) }
}.toString()

@Composable
private fun ProjectsScreen(projects: List<NovaProject>, activeProjectId: String, onCreate: (String) -> Unit, onOpen: (NovaProject) -> Unit, onDelete: (String) -> Unit) {
    var showCreate by remember { mutableStateOf(false) }
    var projectPendingDelete by remember { mutableStateOf<NovaProject?>(null) }
    var name by remember { mutableStateOf("My Project") }
    Text("PROJECT LIBRARY", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Your Projects", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Button(onClick = { name = "My Project"; showCreate = true }, colors = ButtonDefaults.buttonColors(containerColor = Violet)) { Icon(Icons.Default.Add,null); Text("New") }
    }
    Spacer(Modifier.height(12.dp))
    if (projects.isEmpty()) {
        Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.FolderOpen,null,tint=Cyan,modifier=Modifier.size(36.dp))
                Text("No projects yet",color=Color.White,fontWeight=FontWeight.Bold)
                Text("Create a project, edit the scene, then tap Save Scene.",color=Muted,fontSize=11.sp)
            }
        }
    }
    projects.sortedByDescending { it.updatedAt }.forEach { p ->
        Surface(color=Panel,shape=RoundedCornerShape(14.dp),modifier=Modifier.fillMaxWidth().padding(bottom=8.dp)) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Icon(Icons.Default.Folder,null,tint=Cyan)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name,color=Color.White,fontWeight=FontWeight.Bold)
                        Text(if (p.id==activeProjectId) "CURRENT PROJECT" else "NOVA 3D PROJECT",color=if(p.id==activeProjectId) Cyan else Muted,fontSize=9.sp)
                    }
                    IconButton(onClick={projectPendingDelete = p}) { Icon(Icons.Default.DeleteOutline,null,tint=Color(0xFFFF7B86)) }
                }
                Button(onClick={ { onOpen(p) } },modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Violet)) {
                    Icon(Icons.Default.FolderOpen,null); Spacer(Modifier.width(6.dp)); Text("Open Project")
                }
            }
        }
    }
    projectPendingDelete?.let { pending ->
        AlertDialog(
            onDismissRequest = { projectPendingDelete = null },
            title = { Text("Delete project?") },
            text = { Text("Delete ${pending.name}? Its saved scene and project snapshot will be removed from this device.") },
            confirmButton = {
                TextButton(onClick = { onDelete(pending.id); projectPendingDelete = null }) {
                    Text("Delete", color = Color(0xFFFF7B86))
                }
            },
            dismissButton = { TextButton(onClick = { projectPendingDelete = null }) { Text("Cancel") } },
            containerColor = Panel
        )
    }
    if (showCreate) AlertDialog(onDismissRequest={showCreate=false},title={Text("Create project")},
        text={OutlinedTextField(value=name,onValueChange={name=it.take(32)},singleLine=true,label={Text("Project name")})},
        confirmButton={TextButton(onClick={val n=name.trim(); if(n.isNotEmpty()) onCreate(n); showCreate=false}){Text("Create")}},
        dismissButton={TextButton(onClick={showCreate=false}){Text("Cancel")}},containerColor=Panel)
}


@Composable
private fun AssetsScreen(modelUri: String?, onImport: () -> Unit, onClear: () -> Unit) {
    Text("ASSET LIBRARY", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
    Text("Your 3D assets", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(10.dp))
    Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Icon(Icons.Default.ViewInAr, null, tint = Cyan, modifier = Modifier.size(32.dp))
            Spacer(Modifier.height(8.dp))
            Text("Imported model", color = Color.White, fontWeight = FontWeight.Bold)
            if (modelUri.isNullOrBlank()) {
                Text("No external model is linked to this project yet.", color = Muted, fontSize = 12.sp)
            } else {
                val displayName = runCatching { Uri.parse(modelUri).lastPathSegment ?: "Imported 3D model" }.getOrDefault("Imported 3D model")
                Text(displayName, color = Cyan, fontSize = 12.sp)
                Text("The source file remains on this device. Keep it available when reopening or moving the project.", color = Muted, fontSize = 10.sp)
                TextButton(onClick = onClear) { Text("Remove model link", color = Color(0xFFFF7B86)) }
            }
            Button(onClick = onImport, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Violet)) {
                Icon(Icons.Default.FileOpen, null); Spacer(Modifier.width(7.dp)); Text(if (modelUri.isNullOrBlank()) "Import GLB / glTF" else "Import another model")
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("BUILT-IN PRIMITIVES", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text("Cube • Sphere • Cylinder • Cone", color = Color.White, fontSize = 13.sp)
            Text("Add and edit these from Studio. Each primitive supports transform, visibility, grouping and material colour/metallic/roughness controls.", color = Muted, fontSize = 11.sp)
        }
    }
    Spacer(Modifier.height(10.dp))
    Text("Supported imports: GLB and glTF. Imported model node editing, texture/UV editing and a multi-asset browser are still under development.", color = Muted, fontSize = 10.sp)
}

@Composable
private fun DirectorScreen(
    series: NovaSeries,
    onSeriesChange: (NovaSeries) -> Unit,
    onBuildShot: (String) -> Unit,
    onGenerate: (String, Boolean) -> Unit,
    geminiKeySaved: Boolean,
    onSaveGeminiKey: (String?) -> Unit
) {
    var showSeriesStudio by remember { mutableStateOf(false) }
    if (showSeriesStudio) {
        TextButton(onClick = { showSeriesStudio = false }) {
            Icon(Icons.Default.ArrowBack, null, tint = Cyan)
            Spacer(Modifier.width(6.dp))
            Text("Back to Director", color = Cyan)
        }
        SeriesStudioScreen(series = series, onSeriesChange = onSeriesChange, onBuildShot = onBuildShot)
        return
    }
    var prompt by remember { mutableStateOf("Create a futuristic neon city with tall buildings") }
    var apiKeyInput by remember { mutableStateOf("") }
    var useGemini by remember { mutableStateOf(false) }
    val presets = listOf(
        "Futuristic city" to "Create a futuristic neon city with tall buildings",
        "Modern office" to "Create a modern office room interior with a desk and display",
        "Green forest" to "Create a green nature forest with trees and rocks",
        "Product showcase" to "Create a premium product showcase with a bottle on a plinth",
        "Robot character" to "Create a futuristic red robot character",
        "Space planet" to "Create a solar system planet display with orbit moons",
        "Race car" to "Create a blue race car",
        "Modern house" to "Create a small modern house",
        "Abstract art" to "Create an abstract geometric art installation"
    )
    Text("NOVA DIRECTOR", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Scene generator", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        TextButton(onClick = { showSeriesStudio = true }) {
            Icon(Icons.Default.Movie, null, tint = Cyan)
            Spacer(Modifier.width(4.dp))
            Text("Series Studio", color = Cyan)
        }
    }
    Spacer(Modifier.height(6.dp))
    Text("Turn a short brief into editable 3D primitive objects. This generator runs locally and works offline; it is not a connected generative-AI model.", color = Muted, fontSize = 11.sp)
    Spacer(Modifier.height(14.dp))
    Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("SCENE BRIEF", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Spacer(Modifier.height(10.dp))
            Text("AI PROVIDER", color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = useGemini, onCheckedChange = { useGemini = it })
                Column(Modifier.weight(1f)) {
                    Text("Use Gemini online", color = Color.White, fontSize = 12.sp)
                    Text("Requires saved key and your confirmation before sending", color = Muted, fontSize = 9.sp)
                }
            }
            Text(if (geminiKeySaved) "Gemini API key saved securely on this device." else "No Gemini API key saved. Offline mode is ready.", color = if (geminiKeySaved) Cyan else Muted, fontSize = 10.sp)
            OutlinedTextField(
                value = apiKeyInput, onValueChange = { apiKeyInput = it.take(300) },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Gemini API key") },
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation()
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    if (apiKeyInput.isNotBlank()) {
                        onSaveGeminiKey(apiKeyInput.trim())
                        apiKeyInput = ""
                    }
                }, enabled = apiKeyInput.isNotBlank()) { Text("Save key securely", color = Cyan) }
                if (geminiKeySaved) TextButton(onClick = { onSaveGeminiKey(null) }) { Text("Remove key", color = Color(0xFFFF7B86)) }
            }
            Spacer(Modifier.height(8.dp))
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = prompt, onValueChange = { prompt = it.take(240) },
                modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 5,
                label = { Text("Describe the 3D scene") },
                placeholder = { Text("Example: a forest with five trees and rocks") }
            )
            Spacer(Modifier.height(10.dp))
            Text("QUICK START", color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            presets.forEach { (label, value) ->
                TextButton(onClick = { prompt = value }, modifier = Modifier.fillMaxWidth()) {
                    Text(label, color = Color.White, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.ArrowForward, null, tint = Cyan)
                }
            }
            Button(
                onClick = { if (prompt.isNotBlank()) onGenerate(prompt.trim(), useGemini) },
                enabled = prompt.isNotBlank(), modifier = Modifier.fillMaxWidth().height(48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Violet)
            ) {
                Icon(Icons.Default.AutoAwesome, null); Spacer(Modifier.width(8.dp)); Text(if (useGemini) "Request Gemini scene plan" else "Preview offline scene")
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Text("Generated objects are added to the current project. You can select, rename, duplicate, group, transform and recolour them in Studio.", color = Muted, fontSize = 10.sp)
}

@Composable
private fun SimpleScreen(title: String, description: String) {
    Text(title, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    Text(description, color = Muted, fontSize = 13.sp)
}
