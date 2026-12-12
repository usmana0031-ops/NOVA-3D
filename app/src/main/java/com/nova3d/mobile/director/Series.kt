package com.nova3d.mobile.director

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ceil

/** Stage 5 data model: Series -> Episode -> Scene -> Shot. Pure Kotlin, JSON-serialisable. */
data class CharacterProfile(val name: String, val description: String, val modelUri: String? = null)
data class Shot(val id: String, val description: String, val durationSec: Double, val commands: List<NovaCommand> = emptyList())
data class StoryScene(val id: String, val title: String, val shots: List<Shot>)
data class Episode(val number: Int, val title: String, val scenes: List<StoryScene>)
data class Series(
    val title: String,
    val style: String = "",
    val bible: String = "",
    val characters: List<CharacterProfile> = emptyList(),
    val episodes: List<Episode> = emptyList()
) {
    /** Compact "project memory" for the AI so story, characters and style stay consistent. */
    fun contextForAi(maxChars: Int = 4000): String {
        val sb = StringBuilder()
        sb.append("Series: ").append(title).append('\n')
        if (style.isNotBlank()) sb.append("Style: ").append(style).append('\n')
        if (bible.isNotBlank()) sb.append("Story bible: ").append(bible).append('\n')
        for (c in characters) sb.append("Character ").append(c.name).append(": ").append(c.description).append('\n')
        for (e in episodes) sb.append("Episode ").append(e.number).append(" '").append(e.title).append("': ")
            .append(e.scenes.joinToString("; ") { it.title }).append('\n')
        return if (sb.length <= maxChars) sb.toString() else sb.substring(0, maxChars)
    }
}

object SeriesJson {
    private fun cmdToJson(c: NovaCommand): JSONObject {
        val a = JSONObject()
        for ((k, v) in c.args) if (v != null) a.put(k, v)
        return JSONObject().put("name", c.name).put("args", a)
    }

    private fun jsonToCmd(o: JSONObject): NovaCommand {
        val args = LinkedHashMap<String, Any?>()
        val a = o.optJSONObject("args") ?: JSONObject()
        val keys = a.keys()
        while (keys.hasNext()) { val k = keys.next(); args[k] = a.get(k) }
        return NovaCommand(o.getString("name"), args)
    }

    fun toJson(s: Series): String = JSONObject()
        .put("format", "nova3d-series")
        .put("title", s.title).put("style", s.style).put("bible", s.bible)
        .put("characters", JSONArray().also { arr ->
            s.characters.forEach { c ->
                arr.put(JSONObject().put("name", c.name).put("description", c.description).apply { if (c.modelUri != null) put("modelUri", c.modelUri) })
            }
        })
        .put("episodes", JSONArray().also { eps ->
            s.episodes.forEach { e ->
                eps.put(JSONObject().put("number", e.number).put("title", e.title).put("scenes", JSONArray().also { scs ->
                    e.scenes.forEach { sc ->
                        scs.put(JSONObject().put("id", sc.id).put("title", sc.title).put("shots", JSONArray().also { shs ->
                            sc.shots.forEach { sh ->
                                shs.put(JSONObject().put("id", sh.id).put("description", sh.description)
                                    .put("durationSec", sh.durationSec)
                                    .put("commands", JSONArray().also { cs -> sh.commands.forEach { cs.put(cmdToJson(it)) } }))
                            }
                        }))
                    }
                }))
            }
        })
        .toString()

    fun fromJson(raw: String): Series {
        val o = JSONObject(raw)
        require(o.optString("format") == "nova3d-series") { "Not a NOVA series file" }
        val chars = o.optJSONArray("characters") ?: JSONArray()
        val eps = o.optJSONArray("episodes") ?: JSONArray()
        return Series(
            title = o.optString("title", ""), style = o.optString("style", ""), bible = o.optString("bible", ""),
            characters = (0 until chars.length()).map {
                val c = chars.getJSONObject(it)
                CharacterProfile(c.getString("name"), c.optString("description", ""), if (c.has("modelUri")) c.getString("modelUri") else null)
            },
            episodes = (0 until eps.length()).map { i ->
                val e = eps.getJSONObject(i)
                val scs = e.optJSONArray("scenes") ?: JSONArray()
                Episode(e.getInt("number"), e.optString("title", ""), (0 until scs.length()).map { j ->
                    val sc = scs.getJSONObject(j)
                    val shs = sc.optJSONArray("shots") ?: JSONArray()
                    StoryScene(sc.getString("id"), sc.optString("title", ""), (0 until shs.length()).map { k ->
                        val sh = shs.getJSONObject(k)
                        val cs = sh.optJSONArray("commands") ?: JSONArray()
                        Shot(sh.getString("id"), sh.optString("description", ""), sh.optDouble("durationSec", 4.0),
                            (0 until cs.length()).map { jsonToCmd(cs.getJSONObject(it)) })
                    })
                })
            }
        )
    }
}


/** Builds a production-aware brief when a storyboard shot is sent to the 3D Studio. */
object SeriesShotBrief {
    fun create(
        series: Series,
        episode: Episode,
        scene: StoryScene,
        shot: Shot,
        sceneNumber: Int,
        shotNumber: Int,
        maxChars: Int = 1800
    ): String {
        require(maxChars >= 300) { "maxChars must be at least 300" }
        val identity = buildString {
            append("Animated series: ").append(series.title.ifBlank { "Untitled series" }).append(". ")
            append("Episode ").append(episode.number).append(": ").append(episode.title).append(". ")
            append("Scene ").append(sceneNumber).append(": ").append(scene.title).append(". ")
            append("Shot ").append(shotNumber).append(", duration ").append(shot.durationSec).append(" seconds. ")
        }
        val visual = series.style.takeIf { it.isNotBlank() }?.let { "Visual direction: $it. " }.orEmpty()
        val continuity = buildString {
            if (series.characters.isNotEmpty()) {
                append("Character continuity: ")
                append(series.characters.joinToString("; ") { "${it.name}: ${it.description}" })
                append(". ")
            }
            if (series.bible.isNotBlank()) append("Story continuity: ").append(series.bible).append(". ")
        }
        val action = "Create an editable 3D scene for this exact animated-series shot. Preserve the described action, character identity, location and visual continuity. Shot description: ${shot.description}"
        val fixed = identity + visual + action
        if (fixed.length >= maxChars) return fixed.take(maxChars)
        return (fixed + continuity).take(maxChars)
    }
}

/** Splits a plain-text script into scenes and shots (a blank line separates shots). */
object ScriptSplitter {
    private val header = Regex("^\\s*(?:scene\\b\\s*\\d*\\s*[:\\-.]?|int\\.|ext\\.)", RegexOption.IGNORE_CASE)

    fun estimateDuration(text: String): Double {
        val words = text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
        val d = (2.0 + words / 3.0).coerceIn(2.0, 12.0)
        return Math.round(d * 2.0) / 2.0
    }

    fun split(script: String): List<StoryScene> {
        data class Draft(var title: String, val blocks: MutableList<String> = mutableListOf())
        val drafts = ArrayList<Draft>()
        var cur: Draft? = null
        val block = StringBuilder()
        fun flush() {
            if (block.isNotBlank()) {
                if (cur == null) { cur = Draft("Scene 1"); drafts += cur!! }
                cur!!.blocks += block.toString().trim()
            }
            block.setLength(0)
        }
        for (line in script.lines()) {
            if (header.containsMatchIn(line)) {
                flush()
                cur = Draft(line.trim()); drafts += cur!!
            } else if (line.isBlank()) flush()
            else { if (block.isNotEmpty()) block.append(' '); block.append(line.trim()) }
        }
        flush()
        return drafts.mapIndexed { i, d ->
            StoryScene("s${i + 1}", d.title, d.blocks.mapIndexed { j, b -> Shot("s${i + 1}-sh${j + 1}", b, estimateDuration(b)) })
        }
    }
}

data class ShotSpan(val sceneId: String, val shotId: String, val startFrame: Int, val endFrame: Int) {
    val frames: Int get() = endFrame - startFrame
}

data class VideoSettings(val width: Int = 1080, val height: Int = 1920, val fps: Int = 30, val bitrate: Int = 8_000_000)

/** Stage 4 planning (pure logic). The actual MediaCodec/MediaMuxer encoder is Android-side and still to do. */
object ExportPlanner {
    fun validate(v: VideoSettings): List<String> {
        val errors = ArrayList<String>()
        if (v.width % 2 != 0 || v.height % 2 != 0) errors += "width/height must be even (H.264)"
        if (v.width !in 128..3840 || v.height !in 128..3840) errors += "width/height must be between 128 and 3840"
        if (v.fps !in 12..60) errors += "fps must be between 12 and 60"
        if (v.bitrate !in 500_000..100_000_000) errors += "bitrate must be between 0.5 and 100 Mbit/s"
        return errors
    }

    fun timeline(ep: Episode, fps: Int): List<ShotSpan> {
        require(fps > 0) { "fps must be positive" }
        val spans = ArrayList<ShotSpan>()
        var frame = 0
        for (sc in ep.scenes) for (sh in sc.shots) {
            val n = maxOf(1, ceil(sh.durationSec * fps).toInt())
            spans += ShotSpan(sc.id, sh.id, frame, frame + n)
            frame += n
        }
        return spans
    }

    fun totalFrames(spans: List<ShotSpan>): Int = spans.lastOrNull()?.endFrame ?: 0
}
