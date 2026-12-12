package com.nova3d.mobile.director

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandsAndEngineTest {
    private fun ok(name: String, args: Map<String, Any?>): NovaCommand {
        val r = CommandRegistry.validate(name, args)
        assertTrue("expected Ok but got $r", r is ValidationResult.Ok)
        return (r as ValidationResult.Ok).command
    }
    private fun err(name: String, args: Map<String, Any?>): String {
        val r = CommandRegistry.validate(name, args)
        assertTrue("expected Error but got $r", r is ValidationResult.Error)
        return (r as ValidationResult.Error).message
    }
    private fun add(type: String = "cube", name: String? = null, x: Double = 0.0, y: Double = 0.0, z: Double = 0.0) =
        ok("add_object", buildMap { put("type", type); if (name != null) put("name", name); put("x", x); put("y", y); put("z", z) })

    @Test fun validate_normalizes_color_and_numeric_strings() {
        val c = ok("add_object", mapOf("type" to "CUBE", "color" to "Red", "x" to "1.5"))
        assertEquals("cube", c.str("type"))
        assertEquals("#E53935", c.str("color"))
        assertEquals(1.5, c.num("x")!!, 1e-9)
        assertEquals("#AABBCC", ok("set_material", mapOf("target" to "a", "color" to "aabbcc")).str("color"))
    }

    @Test fun validate_rejects_bad_input() {
        assertTrue(err("explode", emptyMap()).contains("Unknown command"))
        assertTrue(err("move", mapOf("target" to "a", "x" to 1, "y" to 2, "z" to 3, "w" to 4)).contains("unknown argument"))
        assertTrue(err("move", mapOf("target" to "a", "x" to 1, "y" to 2)).contains("missing 'z'"))
        assertTrue(err("move", mapOf("target" to "a", "x" to 5000, "y" to 0, "z" to 0)).contains("out of range"))
        assertTrue(err("scale", mapOf("target" to "a", "x" to 0, "y" to 1, "z" to 1)).contains("out of range"))
        assertTrue(err("add_object", mapOf("type" to "pyramid")).contains("must be one of"))
        assertTrue(err("add_object", mapOf("type" to "cube", "color" to "notacolor")).contains("not a colour"))
        assertTrue(err("add_keyframe", mapOf("target" to "a", "frame" to 120)).contains("out of range"))
        assertTrue(err("add_keyframe", mapOf("target" to "a", "frame" to 3.5)).contains("whole number"))
        assertTrue(err("set_material", mapOf("target" to "a")).contains("at least one"))
        assertTrue(err("set_light", emptyMap()).contains("enabled"))
        assertTrue(err("set_visible", mapOf("target" to "a", "visible" to "maybe")).contains("true/false"))
        assertTrue(err("move", mapOf("target" to "a", "x" to Double.NaN, "y" to 0, "z" to 0)).contains("not finite"))
    }

    @Test fun prompt_lists_every_command() {
        val text = CommandRegistry.describeForPrompt()
        for (s in CommandRegistry.specs) assertTrue(s.name, text.contains("- ${s.name}("))
    }

    @Test fun engine_add_move_material() {
        val e = SceneEngine()
        assertTrue(e.applyAll(listOf(add(name = "Hero", y = 1.0))).ok)
        val o = e.state.objects.single()
        assertEquals("obj1", o.id); assertEquals("Hero", o.name); assertEquals(1.0, o.position.y.toDouble(), 1e-6)
        assertTrue(e.apply(ok("move", mapOf("target" to "hero", "x" to 2, "y" to 3, "z" to 4))).ok)
        assertTrue(e.apply(ok("set_material", mapOf("target" to "obj1", "color" to "blue", "metallic" to 0.9))).ok)
        val m = e.state.objects.single()
        assertEquals(2.0, m.position.x.toDouble(), 1e-6)
        assertEquals("#1E88E5", m.colorHex)
        assertEquals(0.9, m.metallic.toDouble(), 1e-6)
        assertEquals(0.6, m.roughness.toDouble(), 1e-6) // untouched
        assertEquals("Cube 2", run { e.apply(add()); e.state.objects[1].name })
    }

    @Test fun engine_batch_is_atomic() {
        val e = SceneEngine()
        e.apply(add(name = "A"))
        val before = e.state
        val r = e.applyAll(listOf(add(name = "B"), ok("move", mapOf("target" to "ghost", "x" to 0, "y" to 0, "z" to 0))))
        assertFalse(r.ok)
        assertEquals(1, r.failedIndex)
        assertTrue(r.error!!.contains("no object 'ghost'"))
        assertEquals(before, e.state)
        assertTrue(e.undo()) // only the first add is on the stack
        assertTrue(e.state.objects.isEmpty())
        assertFalse(e.undo())
    }

    @Test fun engine_undo_redo() {
        val e = SceneEngine()
        e.apply(add(name = "A")); e.apply(add(name = "B"))
        assertEquals(2, e.state.objects.size)
        assertTrue(e.undo()); assertEquals(1, e.state.objects.size)
        assertTrue(e.canRedo)
        assertTrue(e.redo()); assertEquals(2, e.state.objects.size)
        e.undo(); e.apply(add(name = "C"))
        assertFalse("new action clears redo", e.canRedo)
    }

    @Test fun engine_names_and_ambiguity() {
        val e = SceneEngine()
        e.applyAll(listOf(add(name = "Rock"), add(name = "rock")))
        val r = e.apply(ok("delete", mapOf("target" to "ROCK")))
        assertFalse(r.ok); assertTrue(r.error!!.contains("ambiguous"))
        assertTrue(e.apply(ok("delete", mapOf("target" to "obj2"))).ok)
        assertEquals(listOf("obj1"), e.state.objects.map { it.id })
    }

    @Test fun engine_duplicate_keyframes_and_delete_cleanup() {
        val e = SceneEngine()
        e.apply(add(name = "A"))
        e.apply(ok("add_keyframe", mapOf("target" to "A", "frame" to 0)))
        e.apply(ok("move", mapOf("target" to "A", "x" to 5, "y" to 0, "z" to 0)))
        e.apply(ok("add_keyframe", mapOf("target" to "A", "frame" to 30)))
        e.apply(ok("add_keyframe", mapOf("target" to "A", "frame" to 30))) // replaces, not duplicates
        assertEquals(2, e.state.keyframes.size)
        assertEquals(5.0, e.state.keyframes.first { it.frame == 30 }.position.x.toDouble(), 1e-6)
        assertTrue(e.apply(ok("duplicate", mapOf("target" to "A"))).ok)
        assertEquals("A copy", e.state.objects[1].name)
        assertEquals(5.5, e.state.objects[1].position.x.toDouble(), 1e-6)
        e.apply(ok("delete", mapOf("target" to "obj1")))
        assertTrue(e.state.keyframes.isEmpty())
    }

    @Test fun engine_camera_light_clear_and_summary() {
        val e = SceneEngine()
        e.apply(ok("set_camera", mapOf("ex" to 1, "ey" to 2, "ez" to 3, "ty" to 1)))
        e.apply(ok("set_light", mapOf("enabled" to false, "intensity" to 500)))
        e.apply(add(name = "Hero"))
        val s = e.state.summary()
        assertTrue(s.contains("obj1 'Hero' cube"))
        assertTrue(s.contains("Camera eye(1, 2, 3) target(0, 1, 0)"))
        assertTrue(s.contains("Light off intensity 500"))
        e.apply(ok("clear_scene", emptyMap()))
        assertTrue(e.state.summary().contains("(empty scene)"))
        assertNotNull(e.state.camera)
    }
}
