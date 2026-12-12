package com.nova3d.mobile.director

import java.util.Locale

enum class ParamType { STRING, NUMBER, INT, BOOL, COLOR, ENUM }

data class ParamSpec(
    val name: String,
    val type: ParamType,
    val required: Boolean = true,
    val min: Double? = null,
    val max: Double? = null,
    val options: List<String> = emptyList()
)

data class CommandSpec(val name: String, val description: String, val params: List<ParamSpec>)

/** A validated command: name + normalised args (Double / Int / String / Boolean). */
data class NovaCommand(val name: String, val args: Map<String, Any?>) {
    fun num(key: String): Double? = (args[key] as? Number)?.toDouble()
    fun int(key: String): Int? = (args[key] as? Number)?.toInt()
    fun str(key: String): String? = args[key] as? String
    fun bool(key: String): Boolean? = args[key] as? Boolean
}

sealed class ValidationResult {
    data class Ok(val command: NovaCommand) : ValidationResult()
    data class Error(val message: String) : ValidationResult()
}

object CommandRegistry {
    private const val POS = 1000.0
    private fun xyz(required: Boolean, min: Double = -POS, max: Double = POS) = listOf(
        ParamSpec("x", ParamType.NUMBER, required, min, max),
        ParamSpec("y", ParamType.NUMBER, required, min, max),
        ParamSpec("z", ParamType.NUMBER, required, min, max)
    )
    private val target = ParamSpec("target", ParamType.STRING)

    val specs: List<CommandSpec> = listOf(
        CommandSpec("add_object", "Add a primitive to the scene.", listOf(
            ParamSpec("type", ParamType.ENUM, options = SHAPES),
            ParamSpec("name", ParamType.STRING, required = false),
            ParamSpec("color", ParamType.COLOR, required = false)
        ) + xyz(false)),
        CommandSpec("set_material", "Change colour / metallic / roughness.", listOf(
            target,
            ParamSpec("color", ParamType.COLOR, false),
            ParamSpec("metallic", ParamType.NUMBER, false, 0.0, 1.0),
            ParamSpec("roughness", ParamType.NUMBER, false, 0.0, 1.0)
        )),
        CommandSpec("move", "Set the position of an object.", listOf(target) + xyz(true)),
        CommandSpec("rotate", "Set the rotation (degrees) of an object.", listOf(target) + xyz(true, -3600.0, 3600.0)),
        CommandSpec("scale", "Set the scale of an object.", listOf(target) + xyz(true, 0.001, POS)),
        CommandSpec("rename", "Rename an object.", listOf(target, ParamSpec("name", ParamType.STRING))),
        CommandSpec("delete", "Delete an object.", listOf(target)),
        CommandSpec("duplicate", "Duplicate an object (offset 0.5 on X).", listOf(target)),
        CommandSpec("set_visible", "Show or hide an object.", listOf(target, ParamSpec("visible", ParamType.BOOL))),
        CommandSpec("set_camera", "Place the camera. ex,ey,ez = eye; tx,ty,tz = look-at target (default 0).", listOf(
            ParamSpec("ex", ParamType.NUMBER, true, -POS, POS),
            ParamSpec("ey", ParamType.NUMBER, true, -POS, POS),
            ParamSpec("ez", ParamType.NUMBER, true, -POS, POS),
            ParamSpec("tx", ParamType.NUMBER, false, -POS, POS),
            ParamSpec("ty", ParamType.NUMBER, false, -POS, POS),
            ParamSpec("tz", ParamType.NUMBER, false, -POS, POS)
        )),
        CommandSpec("set_light", "Key light on/off and intensity.", listOf(
            ParamSpec("enabled", ParamType.BOOL, false),
            ParamSpec("intensity", ParamType.NUMBER, false, 0.0, 200000.0)
        )),
        CommandSpec("add_keyframe", "Record the object's CURRENT transform at a frame (0..$MAX_FRAME, 30 FPS).", listOf(
            target, ParamSpec("frame", ParamType.INT, true, 0.0, MAX_FRAME.toDouble())
        )),
        CommandSpec("clear_keyframes", "Remove all keyframes of an object.", listOf(target)),
        CommandSpec("clear_scene", "Remove every object and keyframe.", emptyList())
    )

    private val byName = specs.associateBy { it.name }
    fun spec(name: String): CommandSpec? = byName[name.trim().lowercase(Locale.ROOT)]

    val namedColors: Map<String, String> = mapOf(
        "red" to "#E53935", "green" to "#43A047", "blue" to "#1E88E5", "white" to "#FFFFFF",
        "black" to "#111111", "yellow" to "#FDD835", "orange" to "#FB8C00", "purple" to "#8E24AA",
        "violet" to "#9274FF", "cyan" to "#56D9E8", "pink" to "#EC407A", "gray" to "#9E9E9E",
        "grey" to "#9E9E9E", "brown" to "#6D4C41"
    )

    fun normalizeColor(raw: String): String? {
        val s = raw.trim().lowercase(Locale.ROOT)
        namedColors[s]?.let { return it }
        val hex = s.removePrefix("#")
        return if (hex.length == 6 && hex.all { it in '0'..'9' || it in 'a'..'f' }) "#" + hex.uppercase(Locale.ROOT) else null
    }

    fun validate(rawName: String, rawArgs: Map<String, Any?>): ValidationResult {
        val spec = spec(rawName) ?: return ValidationResult.Error(
            "Unknown command '$rawName'. Allowed: ${specs.joinToString { it.name }}"
        )
        val known = spec.params.map { it.name }.toSet()
        val unknown = rawArgs.keys.filter { it !in known }
        if (unknown.isNotEmpty()) return ValidationResult.Error(
            "${spec.name}: unknown argument(s) ${unknown.joinToString()}. Allowed: ${known.joinToString().ifEmpty { "(none)" }}"
        )
        val out = LinkedHashMap<String, Any?>()
        for (p in spec.params) {
            val v = rawArgs[p.name]
            if (v == null) {
                if (p.required) return ValidationResult.Error("${spec.name}: missing '${p.name}'")
                continue
            }
            when (p.type) {
                ParamType.STRING -> {
                    val s = v.toString().trim()
                    if (s.isEmpty()) return ValidationResult.Error("${spec.name}: '${p.name}' is empty")
                    out[p.name] = s.take(80)
                }
                ParamType.NUMBER, ParamType.INT -> {
                    val d = (v as? Number)?.toDouble() ?: (v as? String)?.trim()?.toDoubleOrNull()
                        ?: return ValidationResult.Error("${spec.name}: '${p.name}' must be a number")
                    if (d.isNaN() || d.isInfinite()) return ValidationResult.Error("${spec.name}: '${p.name}' is not finite")
                    if (p.min != null && d < p.min || p.max != null && d > p.max)
                        return ValidationResult.Error("${spec.name}: '${p.name}' = $d out of range [${p.min}..${p.max}]")
                    if (p.type == ParamType.INT) {
                        if (d != Math.floor(d)) return ValidationResult.Error("${spec.name}: '${p.name}' must be a whole number")
                        out[p.name] = d.toInt()
                    } else out[p.name] = d
                }
                ParamType.BOOL -> {
                    val b = v as? Boolean ?: when ((v as? String)?.trim()?.lowercase(Locale.ROOT)) {
                        "true", "yes", "on" -> true
                        "false", "no", "off" -> false
                        else -> return ValidationResult.Error("${spec.name}: '${p.name}' must be true/false")
                    }
                    out[p.name] = b
                }
                ParamType.COLOR -> out[p.name] = normalizeColor(v.toString())
                    ?: return ValidationResult.Error("${spec.name}: '${p.name}' = '$v' is not a colour (#RRGGBB or a basic colour name)")
                ParamType.ENUM -> {
                    val s = v.toString().trim().lowercase(Locale.ROOT)
                    if (s !in p.options) return ValidationResult.Error("${spec.name}: '${p.name}' must be one of ${p.options.joinToString()}")
                    out[p.name] = s
                }
            }
        }
        if (spec.name == "set_material" && out.keys.none { it != "target" })
            return ValidationResult.Error("set_material: give at least one of color, metallic, roughness")
        if (spec.name == "set_light" && out.isEmpty())
            return ValidationResult.Error("set_light: give enabled and/or intensity")
        return ValidationResult.Ok(NovaCommand(spec.name, out))
    }

    /** Command reference placed into the AI system prompt. */
    fun describeForPrompt(): String = specs.joinToString("\n") { s ->
        val ps = s.params.joinToString(", ") { p ->
            val t = when (p.type) {
                ParamType.ENUM -> p.options.joinToString("|")
                ParamType.COLOR -> "#RRGGBB or colour name"
                ParamType.INT -> "int"
                ParamType.NUMBER -> "number"
                ParamType.BOOL -> "bool"
                ParamType.STRING -> "string"
            }
            p.name + (if (p.required) "" else "?") + ": " + t
        }
        "- ${s.name}($ps): ${s.description}"
    }
}
