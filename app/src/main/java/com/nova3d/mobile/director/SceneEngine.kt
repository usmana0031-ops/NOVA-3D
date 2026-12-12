package com.nova3d.mobile.director

import java.util.Locale

data class BatchResult(val ok: Boolean, val messages: List<String>, val error: String?, val failedIndex: Int)

private data class Step(val state: SceneState, val message: String = "", val error: String? = null)

/** Applies validated commands to a SceneState. Batches are atomic; undo/redo keeps up to 100 snapshots. */
class SceneEngine(initial: SceneState = SceneState()) {
    var state: SceneState = initial
        private set
    private val undoStack = ArrayDeque<SceneState>()
    private val redoStack = ArrayDeque<SceneState>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun apply(cmd: NovaCommand): BatchResult = applyAll(listOf(cmd))

    fun applyAll(cmds: List<NovaCommand>): BatchResult {
        var working = state
        val msgs = ArrayList<String>()
        for ((i, c) in cmds.withIndex()) {
            val step = execute(working, c)
            if (step.error != null) return BatchResult(false, emptyList(), "Command ${i + 1} (${c.name}): ${step.error}", i)
            working = step.state
            msgs += step.message
        }
        if (cmds.isNotEmpty()) {
            undoStack.addLast(state)
            if (undoStack.size > 100) undoStack.removeFirst()
            redoStack.clear()
            state = working
        }
        return BatchResult(true, msgs, null, -1)
    }

    fun undo(): Boolean {
        val prev = undoStack.removeLastOrNull() ?: return false
        redoStack.addLast(state); state = prev; return true
    }

    fun redo(): Boolean {
        val next = redoStack.removeLastOrNull() ?: return false
        undoStack.addLast(state); state = next; return true
    }

    private fun resolve(s: SceneState, target: String): Pair<SceneObject?, String?> {
        s.objects.firstOrNull { it.id == target }?.let { return it to null }
        val byName = s.objects.filter { it.name.equals(target, ignoreCase = true) }
        return when {
            byName.size == 1 -> byName[0] to null
            byName.size > 1 -> null to "name '$target' is ambiguous (${byName.joinToString { it.id }}); use an id"
            else -> null to "no object '$target'. Existing: ${s.objects.joinToString { it.id + "='" + it.name + "'" }.ifEmpty { "(none)" }}"
        }
    }

    private fun replace(s: SceneState, o: SceneObject) = s.copy(objects = s.objects.map { if (it.id == o.id) o else it })

    private fun execute(s: SceneState, c: NovaCommand): Step {
        fun v3(): Vec3 = Vec3(c.num("x")!!.toFloat(), c.num("y")!!.toFloat(), c.num("z")!!.toFloat())
        if (c.name == "add_object") {
            val type = c.str("type")!!
            val id = "obj${s.nextId}"
            val o = SceneObject(
                id = id,
                name = c.str("name") ?: (type.replaceFirstChar { it.titlecase(Locale.ROOT) } + " " + s.nextId),
                type = type,
                position = Vec3(c.num("x")?.toFloat() ?: 0f, c.num("y")?.toFloat() ?: 0f, c.num("z")?.toFloat() ?: 0f),
                colorHex = c.str("color") ?: "#9274FF"
            )
            return Step(s.copy(objects = s.objects + o, nextId = s.nextId + 1), "Added $type $id '${o.name}'")
        }
        when (c.name) {
            "set_camera" -> return Step(
                s.copy(camera = CameraState(
                    Vec3(c.num("ex")!!.toFloat(), c.num("ey")!!.toFloat(), c.num("ez")!!.toFloat()),
                    Vec3(c.num("tx")?.toFloat() ?: 0f, c.num("ty")?.toFloat() ?: 0f, c.num("tz")?.toFloat() ?: 0f)
                )), "Camera moved"
            )
            "set_light" -> return Step(
                s.copy(light = LightState(c.bool("enabled") ?: s.light.enabled, c.num("intensity")?.toFloat() ?: s.light.intensity)),
                "Light updated"
            )
            "clear_scene" -> return Step(s.copy(objects = emptyList(), keyframes = emptyList()), "Scene cleared")
        }
        val (obj, err) = resolve(s, c.str("target")!!)
        if (obj == null) return Step(s, error = err)
        return when (c.name) {
            "set_material" -> Step(replace(s, obj.copy(
                colorHex = c.str("color") ?: obj.colorHex,
                metallic = c.num("metallic")?.toFloat() ?: obj.metallic,
                roughness = c.num("roughness")?.toFloat() ?: obj.roughness
            )), "Material of ${obj.id} updated")
            "move" -> Step(replace(s, obj.copy(position = v3())), "Moved ${obj.id}")
            "rotate" -> Step(replace(s, obj.copy(rotation = v3())), "Rotated ${obj.id}")
            "scale" -> Step(replace(s, obj.copy(scale = v3())), "Scaled ${obj.id}")
            "rename" -> Step(replace(s, obj.copy(name = c.str("name")!!)), "Renamed ${obj.id}")
            "set_visible" -> Step(replace(s, obj.copy(visible = c.bool("visible")!!)), "Visibility of ${obj.id} set")
            "delete" -> Step(s.copy(
                objects = s.objects.filter { it.id != obj.id },
                keyframes = s.keyframes.filter { it.objectId != obj.id }
            ), "Deleted ${obj.id}")
            "duplicate" -> {
                val id = "obj${s.nextId}"
                val copy = obj.copy(id = id, name = obj.name + " copy", position = obj.position.copy(x = obj.position.x + 0.5f))
                Step(s.copy(objects = s.objects + copy, nextId = s.nextId + 1), "Duplicated ${obj.id} as $id")
            }
            "add_keyframe" -> {
                val frame = c.int("frame")!!
                val k = KeyframeData(obj.id, frame, obj.position, obj.rotation, obj.scale)
                Step(s.copy(keyframes = s.keyframes.filterNot { it.objectId == obj.id && it.frame == frame } + k), "Keyframe ${obj.id}@$frame")
            }
            "clear_keyframes" -> Step(s.copy(keyframes = s.keyframes.filter { it.objectId != obj.id }), "Keyframes of ${obj.id} cleared")
            else -> Step(s, error = "not implemented: ${c.name}")
        }
    }
}
