package com.nova3d.mobile.director

import org.json.JSONObject

data class ParsedPlan(
    val commands: List<NovaCommand>,
    val thought: String,
    val askUser: String?,
    val done: Boolean,
    val parseError: String?,
    val invalid: List<String>
)

/** Turns the AI's raw text into validated commands. Accepts ```json fences and surrounding chatter. */
object PlanParser {
    const val MAX_COMMANDS = 60

    private fun fail(msg: String) = ParsedPlan(emptyList(), "", null, false, msg, emptyList())

    private fun cleanStr(o: JSONObject, key: String): String? {
        if (!o.has(key) || o.isNull(key)) return null
        val s = o.optString(key, "").trim()
        return if (s.isEmpty() || s.equals("null", ignoreCase = true)) null else s
    }

    fun parse(raw: String): ParsedPlan {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return fail("no JSON object found in the reply")
        val obj = try {
            JSONObject(raw.substring(start, end + 1))
        } catch (e: Exception) {
            return fail("invalid JSON: ${e.message}")
        }
        val arr = obj.optJSONArray("commands")
        if (arr != null && arr.length() > MAX_COMMANDS) return fail("too many commands (${arr.length()}), max $MAX_COMMANDS per reply")

        val commands = ArrayList<NovaCommand>()
        val invalid = ArrayList<String>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i)
                if (item == null) { invalid += "command ${i + 1}: not an object"; continue }
                val name = cleanStr(item, "name") ?: cleanStr(item, "command") ?: ""
                val argsObj = item.optJSONObject("args") ?: item.optJSONObject("params") ?: JSONObject()
                val args = LinkedHashMap<String, Any?>()
                val keys = argsObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = argsObj.get(k)
                    args[k] = when {
                        v == JSONObject.NULL -> null
                        v is Number || v is String || v is Boolean -> v
                        else -> v.toString()
                    }
                }
                when (val r = CommandRegistry.validate(name, args)) {
                    is ValidationResult.Ok -> commands += r.command
                    is ValidationResult.Error -> invalid += "command ${i + 1}: ${r.message}"
                }
            }
        }
        return ParsedPlan(
            commands = if (invalid.isEmpty()) commands else emptyList(),
            thought = cleanStr(obj, "thought") ?: "",
            askUser = cleanStr(obj, "ask_user"),
            done = obj.optBoolean("done", false),
            parseError = null,
            invalid = invalid
        )
    }
}
