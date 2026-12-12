package com.nova3d.mobile.director

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanAndProvidersTest {
    private val validAdd = """{"thought":"x","commands":[{"name":"add_object","args":{"type":"cube","name":"Hero","y":1,"color":"red"}}],"ask_user":null,"done":true}"""

    @Test fun parser_handles_fences_and_chatter() {
        val p = PlanParser.parse("Sure!\n```json\n$validAdd\n```\nHope that helps")
        assertNull(p.parseError)
        assertEquals(1, p.commands.size)
        assertEquals("#E53935", p.commands[0].str("color"))
        assertTrue(p.done)
        assertNull(p.askUser)
        assertEquals("x", p.thought)
    }

    @Test fun parser_accepts_aliases_and_null_like_values() {
        val p = PlanParser.parse("""{"commands":[{"command":"delete","params":{"target":"a"}}],"ask_user":"null","done":false}""")
        assertEquals("delete", p.commands.single().name)
        assertNull(p.askUser)
        assertEquals("Kaunsa rang?", PlanParser.parse("""{"commands":[],"ask_user":"Kaunsa rang?"}""").askUser)
    }

    @Test fun parser_reports_problems() {
        assertNotNull(PlanParser.parse("no json here").parseError)
        assertNotNull(PlanParser.parse("{ not valid json }").parseError)
        val bad = PlanParser.parse("""{"commands":[{"name":"explode","args":{}},{"name":"delete","args":{"target":"a"}}]}""")
        assertEquals(1, bad.invalid.size)
        assertTrue("nothing is applied if any command is invalid", bad.commands.isEmpty())
        val many = "{\"commands\":[" + (1..61).joinToString(",") { """{"name":"clear_scene"}""" } + "]}"
        assertTrue(PlanParser.parse(many).parseError!!.contains("too many"))
    }

    @Test fun offline_understands_basic_commands() {
        val e = SceneEngine()
        val gate = TestGate()
        val agent = DirectorAgent(e, OfflineRuleProvider(), null, gate)
        val r = agent.run("Add red cube named Hero at 0 1 0. Add a blue sphere. camera top")
        assertEquals(AgentStatus.DONE, r.status)
        assertEquals(2, e.state.objects.size)
        val hero = e.state.objects[0]
        assertEquals("Hero", hero.name); assertEquals("#E53935", hero.colorHex); assertEquals(1.0, hero.position.y.toDouble(), 1e-6)
        assertEquals("sphere", e.state.objects[1].type)
        assertEquals(4.0, e.state.camera.eye.y.toDouble(), 1e-6)
    }

    @Test fun offline_decimals_move_color_scale_delete() {
        val e = SceneEngine()
        val agent = DirectorAgent(e, OfflineRuleProvider(), null, TestGate())
        agent.run("add cube named box1 at 0.5 1.25 -2")
        assertEquals(1.25, e.state.objects[0].position.y.toDouble(), 1e-6)
        assertEquals(-2.0, e.state.objects[0].position.z.toDouble(), 1e-6)
        agent.run("move box1 to 3 3 3 then colour box1 #00ff00 then scale box1 by 2")
        val o = e.state.objects[0]
        assertEquals(3.0, o.position.x.toDouble(), 1e-6); assertEquals("#00FF00", o.colorHex); assertEquals(2.0, o.scale.z.toDouble(), 1e-6)
        agent.run("delete BOX1")
        assertTrue(e.state.objects.isEmpty())
    }

    @Test fun offline_asks_when_it_does_not_understand() {
        val raw = OfflineRuleProvider().plan(AiRequest("make it epic", "", emptyList()))
        val p = PlanParser.parse(raw)
        assertTrue(p.askUser!!.contains("make it epic"))
        assertTrue(p.commands.isEmpty())
    }

    private class FakeTransport(val replies: List<HttpResponse>) : HttpTransport {
        val urls = ArrayList<String>(); val headers = ArrayList<Map<String, String>>(); val bodies = ArrayList<String>()
        override fun post(url: String, headers: Map<String, String>, body: String): HttpResponse {
            urls += url; this.headers += headers; bodies += body
            return replies[minOf(urls.size - 1, replies.size - 1)]
        }
    }
    private fun okBody(text: String) = HttpResponse(200, JSONObject().put("candidates", org.json.JSONArray().put(
        JSONObject().put("content", JSONObject().put("parts", org.json.JSONArray().put(JSONObject().put("text", text)))))).toString())
    private val req = AiRequest("add a cube", "Objects (0):", listOf("fix x"), "Series: Test")

    @Test fun gemini_request_shape_and_success() {
        val t = FakeTransport(listOf(okBody(validAdd)))
        val out = GeminiProvider("KEY123", listOf("m1", "m2"), t).plan(req)
        assertEquals(validAdd, out)
        assertEquals(GeminiProvider.BASE + "m1:generateContent", t.urls[0])
        assertEquals("KEY123", t.headers[0]["x-goog-api-key"])
        assertFalse("key must not be in the URL", t.urls[0].contains("KEY123"))
        val body = JSONObject(t.bodies[0])
        assertFalse("sampling params are rejected by new models", t.bodies[0].contains("temperature"))
        assertEquals("user", body.getJSONArray("contents").getJSONObject(0).getString("role"))
        val userText = body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
        assertTrue(userText.contains("BRIEF:\nadd a cube") && userText.contains("fix x") && userText.contains("PROJECT MEMORY"))
        assertTrue(body.getJSONObject("systemInstruction").toString().contains("add_object"))
        assertEquals("application/json", body.getJSONObject("generationConfig").getString("responseMimeType"))
    }

    @Test fun gemini_falls_back_on_missing_model_and_maps_errors() {
        val t = FakeTransport(listOf(HttpResponse(404, "{}"), okBody("{}")))
        GeminiProvider("k", listOf("old", "new"), t).plan(req)
        assertEquals(listOf(GeminiProvider.BASE + "old:generateContent", GeminiProvider.BASE + "new:generateContent"), t.urls)

        fun failure(code: Int, body: String = "{}"): String =
            try { GeminiProvider("k", listOf("m"), FakeTransport(listOf(HttpResponse(code, body)))).plan(req); "no exception" }
            catch (e: AiException) { e.message ?: "" }
        assertTrue(failure(401).contains("API key"))
        assertTrue(failure(429).contains("429"))
        assertTrue(failure(500, "boom").contains("500"))
        assertTrue(failure(404).contains("model"))
        assertTrue(failure(200, """{"promptFeedback":{"blockReason":"SAFETY"}}""").contains("SAFETY"))
        assertTrue(failure(200, """{"candidates":[]}""").contains("jawab"))
        assertTrue(failure(200, "not json").contains("JSON"))
        val blank = try { GeminiProvider(" ", transport = FakeTransport(emptyList())).plan(req); "" } catch (e: AiException) { e.message ?: "" }
        assertTrue(blank.contains("key"))
    }
}
