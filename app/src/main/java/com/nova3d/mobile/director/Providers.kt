package com.nova3d.mobile.director

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class AiRequest(
    val brief: String,
    val sceneSummary: String,
    val feedback: List<String> = emptyList(),
    val context: String = ""
)

class AiException(message: String) : Exception(message)

/** A source of plans. plan() returns the raw reply text (JSON). Blocking: call it off the main thread. */
interface AiProvider {
    val name: String
    val requiresInternet: Boolean
    fun plan(req: AiRequest): String
}

object PromptBuilder {
    fun system(): String = """
You are NOVA Director, the scene-building agent inside the NOVA 3D Android editor.
Reply with ONE JSON object only (no markdown, no extra text):
{"thought": "short note", "commands": [{"name": "...", "args": {...}}], "ask_user": null, "done": false}
Rules:
- Y axis is up, 1 unit is about 1 metre. Primitives: ${SHAPES.joinToString()}.
- Use ONLY these commands:
${CommandRegistry.describeForPrompt()}
- target = an object id (obj1) or its name. Max ${PlanParser.MAX_COMMANDS} commands per reply.
- If the brief is unclear, or you need a tool, asset or online resource you do not have, put ONE short question in ask_user and leave commands empty.
- Set done=true when the brief is fully satisfied. If FEEDBACK lists errors, fix them.
- Answer in the user's language for thought/ask_user (Roman Urdu is fine).
""".trim()

    fun user(req: AiRequest): String = buildString {
        if (req.context.isNotBlank()) append("PROJECT MEMORY:\n").append(req.context.trim()).append("\n\n")
        append("CURRENT SCENE:\n").append(req.sceneSummary).append("\n\n")
        append("BRIEF:\n").append(req.brief.trim())
        if (req.feedback.isNotEmpty()) append("\n\nFEEDBACK (fix these):\n").append(req.feedback.joinToString("\n") { "- $it" })
    }
}

/** Simple rule-based planner that works with no internet. Understands a small English command set. */
class OfflineRuleProvider : AiProvider {
    override val name = "Offline"
    override val requiresInternet = false

    private val num = "-?\\d+(?:\\.\\d+)?"
    private val colors = CommandRegistry.namedColors.keys.joinToString("|")
    private val opts = setOf(RegexOption.IGNORE_CASE)
    private val addRe = Regex("^(?:add|create|make|spawn|put)\\s+(?:an?\\s+|the\\s+)?(?:($colors)\\s+)?(cube|box|sphere|ball|cylinder|cone)(?:\\s+(?:named|called)\\s+([\\w-]+))?(?:\\s+at\\s+($num)[ ,]+($num)[ ,]+($num))?$", opts)
    private val deleteRe = Regex("^(?:delete|remove)\\s+(.+)$", opts)
    private val moveRe = Regex("^move\\s+(.+?)\\s+to\\s+($num)[ ,]+($num)[ ,]+($num)$", opts)
    private val colorRe = Regex("^(?:color|colour|paint)\\s+(.+?)\\s+($colors|#[0-9a-f]{6})$", opts)
    private val scaleRe = Regex("^scale\\s+(.+?)\\s+(?:to|by)\\s+($num)$", opts)
    private val cameraRe = Regex("^camera\\s+(front|back|top|left|right)$", opts)
    private val clearRe = Regex("^clear(?:\\s+the)?\\s+scene$", opts)

    private val presets = mapOf(
        "front" to doubleArrayOf(0.0, 0.4, 2.75), "back" to doubleArrayOf(0.0, 0.4, -2.75),
        "top" to doubleArrayOf(0.0, 4.0, 0.01), "left" to doubleArrayOf(-2.75, 0.4, 0.0),
        "right" to doubleArrayOf(2.75, 0.4, 0.0)
    )

    private fun cmd(name: String, vararg pairs: Pair<String, Any?>): JSONObject {
        val args = JSONObject()
        for ((k, v) in pairs) if (v != null) args.put(k, v)
        return JSONObject().put("name", name).put("args", args)
    }

    override fun plan(req: AiRequest): String {
        val commands = JSONArray()
        val unknown = ArrayList<String>()
        val parts = req.brief.split(Regex("\\.(?=\\s|$)|[;\\n]|\\bthen\\b", RegexOption.IGNORE_CASE)).map { it.trim() }.filter { it.isNotEmpty() }
        for (p in parts) {
            var m = addRe.matchEntire(p)
            if (m != null) {
                val g = m.groupValues
                val type = when (g[2].lowercase()) { "box" -> "cube"; "ball" -> "sphere"; else -> g[2].lowercase() }
                commands.put(cmd("add_object", "type" to type,
                    "name" to g[3].ifEmpty { null }, "color" to g[1].ifEmpty { null }?.lowercase(),
                    "x" to g[4].toDoubleOrNull(), "y" to g[5].toDoubleOrNull(), "z" to g[6].toDoubleOrNull()))
                continue
            }
            m = moveRe.matchEntire(p)
            if (m != null) {
                val g = m.groupValues
                commands.put(cmd("move", "target" to g[1], "x" to g[2].toDouble(), "y" to g[3].toDouble(), "z" to g[4].toDouble()))
                continue
            }
            m = colorRe.matchEntire(p)
            if (m != null) { commands.put(cmd("set_material", "target" to m.groupValues[1], "color" to m.groupValues[2])); continue }
            m = scaleRe.matchEntire(p)
            if (m != null) {
                val s = m.groupValues[2].toDouble()
                commands.put(cmd("scale", "target" to m.groupValues[1], "x" to s, "y" to s, "z" to s)); continue
            }
            m = cameraRe.matchEntire(p)
            if (m != null) {
                val e = presets.getValue(m.groupValues[1].lowercase())
                commands.put(cmd("set_camera", "ex" to e[0], "ey" to e[1], "ez" to e[2])); continue
            }
            if (clearRe.matches(p)) { commands.put(cmd("clear_scene")); continue }
            m = deleteRe.matchEntire(p)
            if (m != null) { commands.put(cmd("delete", "target" to m.groupValues[1].trim())); continue }
            unknown += p
        }
        val out = JSONObject()
        if (unknown.isNotEmpty() || commands.length() == 0) {
            out.put("thought", "offline: samajh nahi aaya")
            out.put("commands", JSONArray())
            out.put("ask_user", "Offline mode ye samajh nahi saka: \"${unknown.ifEmpty { listOf(req.brief.trim()) }.joinToString(" | ")}\". " +
                "Simple command likho (jaise \"add red cube at 0 1 0\") ya online AI ki ijazat do.")
            out.put("done", false)
        } else {
            out.put("thought", "offline rules")
            out.put("commands", commands)
            out.put("ask_user", JSONObject.NULL)
            out.put("done", true)
        }
        return out.toString()
    }
}

data class HttpResponse(val code: Int, val body: String)

interface HttpTransport {
    fun post(url: String, headers: Map<String, String>, body: String): HttpResponse
}

class UrlConnectionTransport(
    private val connectTimeoutMs: Int = 15000,
    private val readTimeoutMs: Int = 90000
) : HttpTransport {
    override fun post(url: String, headers: Map<String, String>, body: String): HttpResponse {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = connectTimeoutMs
            conn.readTimeout = readTimeoutMs
            conn.doOutput = true
            for ((k, v) in headers) conn.setRequestProperty(k, v)
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code >= 400) conn.errorStream else conn.inputStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return HttpResponse(code, text)
        } finally {
            conn.disconnect()
        }
    }
}

/**
 * Google Gemini via the REST generateContent endpoint. The API key goes in a header (never in the URL)
 * and must never be committed to Git. Model ids change often, so several are tried in order on 404.
 * NOTE: not tested against the live API in this repo's unit tests (needs a real key + internet).
 */
class GeminiProvider(
    private val apiKey: String,
    private val models: List<String> = DEFAULT_MODELS,
    private val transport: HttpTransport = UrlConnectionTransport()
) : AiProvider {
    override val name = "Gemini"
    override val requiresInternet = true

    companion object {
        val DEFAULT_MODELS = listOf("gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash")
        const val BASE = "https://generativelanguage.googleapis.com/v1beta/models/"
    }

    internal fun buildBody(req: AiRequest): String = JSONObject()
        .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", PromptBuilder.system()))))
        .put("contents", JSONArray().put(JSONObject().put("role", "user")
            .put("parts", JSONArray().put(JSONObject().put("text", PromptBuilder.user(req))))))
        .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        .toString()

    override fun plan(req: AiRequest): String {
        if (apiKey.isBlank()) throw AiException("Gemini API key set nahi hai.")
        val body = buildBody(req)
        val headers = mapOf("x-goog-api-key" to apiKey, "Content-Type" to "application/json")
        var lastError = "no models configured"
        for (model in models) {
            val resp = transport.post("$BASE$model:generateContent", headers, body)
            val notFound = resp.code == 404 || (resp.code == 400 && resp.body.contains("is not found", ignoreCase = true))
            when {
                resp.code in 200..299 -> return extractText(resp.body)
                notFound -> { lastError = "model '$model' nahi mila (${resp.code})"; continue }
                resp.code == 401 || resp.code == 403 -> throw AiException("API key galat hai ya permission nahi (${resp.code}).")
                resp.code == 429 -> throw AiException("Limit/quota khatam (429). Thori der baad try karo.")
                else -> throw AiException("Gemini error ${resp.code}: ${resp.body.take(200)}")
            }
        }
        throw AiException("Koi Gemini model nahi chala: $lastError. Model name settings mein check karo.")
    }

    internal fun extractText(body: String): String {
        val root = try { JSONObject(body) } catch (e: Exception) { throw AiException("Gemini ka jawab JSON nahi tha.") }
        val block = root.optJSONObject("promptFeedback")?.optString("blockReason", "") ?: ""
        if (block.isNotEmpty() && block != "null") throw AiException("Gemini ne request block ki: $block")
        val parts = root.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            ?: throw AiException("Gemini ne koi jawab nahi diya.")
        val text = StringBuilder()
        for (i in 0 until parts.length()) text.append(parts.optJSONObject(i)?.optString("text", "") ?: "")
        if (text.isBlank()) throw AiException("Gemini ka jawab khali tha.")
        return text.toString()
    }
}
