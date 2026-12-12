package com.nova3d.mobile.director

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class ScriptedProvider(
    private val replies: List<String>,
    override val requiresInternet: Boolean = false,
    override val name: String = "Fake"
) : AiProvider {
    val requests = ArrayList<AiRequest>()
    override fun plan(req: AiRequest): String { requests += req; return replies[minOf(requests.size - 1, replies.size - 1)] }
}

internal class TestGate(var online: Boolean = true, var answer: String? = null) : UserGate {
    val asked = ArrayList<String>()
    var onlineAsked = 0
    override fun allowOnline(providerName: String, reason: String): Boolean { onlineAsked++; return online }
    override fun answer(question: String): String? { asked += question; return answer }
}

class AgentAndSeriesTest {
    private val addHero = """{"commands":[{"name":"add_object","args":{"type":"cube","name":"Hero"}}],"done":true}"""

    @Test fun agent_fixes_invalid_commands_using_feedback() {
        val e = SceneEngine()
        val p = ScriptedProvider(listOf("""{"commands":[{"name":"explode","args":{}}],"done":false}""", addHero))
        val r = DirectorAgent(e, p, null, TestGate()).run("hero")
        assertEquals(AgentStatus.DONE, r.status)
        assertEquals(1, r.appliedCommands)
        assertEquals(2, r.rounds)
        assertTrue(p.requests[1].feedback.joinToString().contains("Unknown command"))
        assertEquals(1, e.state.objects.size)
    }

    @Test fun agent_retries_unparseable_reply() {
        val p = ScriptedProvider(listOf("sorry I cannot", addHero))
        val r = DirectorAgent(SceneEngine(), p, null, TestGate()).run("hero")
        assertEquals(AgentStatus.DONE, r.status)
        assertTrue(p.requests[1].feedback.joinToString().contains("could not be parsed"))
    }

    @Test fun agent_batch_failure_applies_nothing_then_recovers() {
        val bad = """{"commands":[{"name":"add_object","args":{"type":"cube"}},{"name":"move","args":{"target":"ghost","x":0,"y":0,"z":0}}],"done":true}"""
        val e = SceneEngine()
        val p = ScriptedProvider(listOf(bad, addHero))
        val r = DirectorAgent(e, p, null, TestGate()).run("x")
        assertEquals(AgentStatus.DONE, r.status)
        assertEquals(listOf("Hero"), e.state.objects.map { it.name })
        assertTrue(p.requests[1].feedback.joinToString().contains("Nothing was applied"))
    }

    @Test fun agent_asks_user_and_continues_with_answer() {
        val e = SceneEngine()
        val p = ScriptedProvider(listOf("""{"commands":[],"ask_user":"Kaunsa rang?","done":false}""", addHero))
        val gate = TestGate(answer = "blue")
        val r = DirectorAgent(e, p, null, gate).run("add something")
        assertEquals(AgentStatus.DONE, r.status)
        assertEquals(listOf("Kaunsa rang?"), gate.asked)
        assertTrue(p.requests[1].brief.contains("blue"))
    }

    @Test fun agent_stops_when_user_does_not_answer() {
        val p = ScriptedProvider(listOf("""{"commands":[],"ask_user":"Kaunsa rang?"}"""))
        val r = DirectorAgent(SceneEngine(), p, null, TestGate(answer = null)).run("x")
        assertEquals(AgentStatus.NEEDS_USER, r.status)
        assertEquals("Kaunsa rang?", r.question)
    }

    @Test fun online_needs_permission_otherwise_offline_is_used() {
        val e = SceneEngine()
        val online = ScriptedProvider(listOf(addHero), requiresInternet = true, name = "Gemini")
        val gate = TestGate(online = false)
        val r = DirectorAgent(e, online, OfflineRuleProvider(), gate).run("add red cube at 0 1 0")
        assertEquals(AgentStatus.DONE, r.status)
        assertEquals(1, gate.onlineAsked)
        assertTrue("online provider must not be called", online.requests.isEmpty())
        assertTrue(r.log.first().contains("offline"))
        assertEquals(1, e.state.objects.size)

        val cancelled = DirectorAgent(SceneEngine(), online, null, gate).run("x")
        assertEquals(AgentStatus.CANCELLED, cancelled.status)

        val allowed = DirectorAgent(SceneEngine(), online, null, TestGate(online = true)).run("x")
        assertEquals(AgentStatus.DONE, allowed.status)
        assertEquals(1, online.requests.size)
    }

    @Test fun agent_reports_provider_errors_and_gives_up() {
        val boom = object : AiProvider {
            override val name = "Boom"; override val requiresInternet = false
            override fun plan(req: AiRequest): String = throw AiException("network down")
        }
        val r = DirectorAgent(SceneEngine(), boom, null, TestGate()).run("x")
        assertEquals(AgentStatus.FAILED, r.status)
        assertTrue(r.log.joinToString().contains("network down"))

        val junk = ScriptedProvider(listOf("""{"commands":[{"name":"explode"}]}"""))
        assertEquals(AgentStatus.FAILED, DirectorAgent(SceneEngine(), junk, null, TestGate(), maxRounds = 3).run("x").status)
        assertEquals(3, junk.requests.size)

        val endless = ScriptedProvider(listOf("""{"commands":[{"name":"add_object","args":{"type":"cube"}}],"done":false}"""))
        val e = SceneEngine()
        val r3 = DirectorAgent(e, endless, null, TestGate(), maxRounds = 3).run("x")
        assertEquals(AgentStatus.DONE, r3.status); assertEquals(3, e.state.objects.size)
        assertTrue(endless.requests[2].sceneSummary.contains("obj2"))
    }

    private val script = """
INT. ALLEY - NIGHT

Hero stands in the rain.

He looks up at the dark sky and clenches his fist while the thunder rolls across the whole city.

Scene 2: Rooftop
The villain waits.
""".trimIndent()

    @Test fun script_splitter_makes_scenes_and_shots() {
        val scenes = ScriptSplitter.split(script)
        assertEquals(2, scenes.size)
        assertEquals("INT. ALLEY - NIGHT", scenes[0].title)
        assertEquals(2, scenes[0].shots.size)
        assertEquals("Scene 2: Rooftop", scenes[1].title)
        assertEquals("The villain waits.", scenes[1].shots.single().description)
        assertEquals("s1-sh2", scenes[0].shots[1].id)
        for (s in scenes) for (sh in s.shots) assertTrue(sh.durationSec in 2.0..12.0)
        assertTrue(scenes[0].shots[1].durationSec > scenes[0].shots[0].durationSec)
        assertEquals("Scene 1", ScriptSplitter.split("Just text without header").single().title)
        assertTrue(ScriptSplitter.split("  \n\n ").isEmpty())
    }

    @Test fun series_json_round_trip_and_context() {
        val cmd = (CommandRegistry.validate("add_object", mapOf("type" to "cone", "x" to 1.5)) as ValidationResult.Ok).command
        val s = Series("Neo Karachi", "dark anime", "Weak hero grows strong",
            listOf(CharacterProfile("Hero", "weak at first", "content://x"), CharacterProfile("Villain", "tall")),
            listOf(Episode(1, "Pilot", listOf(StoryScene("s1", "Alley", listOf(Shot("s1-sh1", "rain", 3.5, listOf(cmd))))))))
        val back = SeriesJson.fromJson(SeriesJson.toJson(s))
        assertEquals("Neo Karachi", back.title)
        assertEquals("content://x", back.characters[0].modelUri)
        assertNull(back.characters[1].modelUri)
        val c = back.episodes[0].scenes[0].shots[0].commands[0]
        assertEquals("add_object", c.name); assertEquals(1.5, c.num("x")!!, 1e-9); assertEquals("cone", c.str("type"))
        assertEquals(3.5, back.episodes[0].scenes[0].shots[0].durationSec, 1e-9)
        val ctx = s.contextForAi()
        assertTrue(ctx.contains("Weak hero grows strong") && ctx.contains("Character Hero") && ctx.contains("Alley"))
        assertEquals(50, s.contextForAi(50).length)
        val bad = try { SeriesJson.fromJson("""{"format":"other"}"""); false } catch (e: IllegalArgumentException) { true }
        assertTrue(bad)
    }


    @Test fun series_shot_brief_includes_episode_scene_duration_and_continuity() {
        val series = Series(
            "Skyline Saga", "cinematic 3D anime",
            "The hero never removes the silver pendant.",
            listOf(CharacterProfile("Ari", "silver hair, red jacket"))
        )
        val shot = Shot("s1-sh1", "Ari runs across the rooftop in heavy rain.", 6.5)
        val episode = Episode(3, "The Storm", listOf(StoryScene("s1", "Rooftop Chase", listOf(shot))))
        val brief = SeriesShotBrief.create(series, episode, episode.scenes[0], shot, 1, 1)
        assertTrue(brief.contains("Skyline Saga"))
        assertTrue(brief.contains("Episode 3: The Storm"))
        assertTrue(brief.contains("Scene 1: Rooftop Chase"))
        assertTrue(brief.contains("Shot 1, duration 6.5 seconds"))
        assertTrue(brief.contains("Ari: silver hair, red jacket"))
        assertTrue(brief.contains("silver pendant"))
        assertTrue(brief.contains("Ari runs across the rooftop"))
    }

    @Test fun series_shot_brief_respects_maximum_length() {
        val longSeries = Series("Long", "style".repeat(200), "bible".repeat(200),
            listOf(CharacterProfile("Hero", "description".repeat(200))))
        val shot = Shot("s1-sh1", "Main action", 4.0)
        val ep = Episode(1, "Pilot", listOf(StoryScene("s1", "Opening", listOf(shot))))
        val brief = SeriesShotBrief.create(longSeries, ep, ep.scenes[0], shot, 1, 1, 420)
        assertEquals(420, brief.length)
    }

    @Test fun export_planner_timeline_and_validation() {
        val ep = Episode(1, "E", listOf(StoryScene("s1", "A", listOf(Shot("a", "", 2.0), Shot("b", "", 0.01))), StoryScene("s2", "B", listOf(Shot("c", "", 1.5)))))
        val spans = ExportPlanner.timeline(ep, 30)
        assertEquals(listOf(0 to 60, 60 to 61, 61 to 106), spans.map { it.startFrame to it.endFrame })
        assertEquals(106, ExportPlanner.totalFrames(spans))
        assertEquals(60, spans[0].frames)
        assertEquals(0, ExportPlanner.totalFrames(emptyList()))
        assertTrue(ExportPlanner.validate(VideoSettings()).isEmpty())
        assertEquals(1, ExportPlanner.validate(VideoSettings(width = 1081)).size)
        assertFalse(ExportPlanner.validate(VideoSettings(fps = 120, bitrate = 1)).isEmpty())
    }
}
