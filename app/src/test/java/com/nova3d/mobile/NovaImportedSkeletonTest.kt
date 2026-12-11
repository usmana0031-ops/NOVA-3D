package com.nova3d.mobile

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class NovaImportedSkeletonTest {
    @Test fun extractsExistingSkinJointHierarchyAndParentLinks() {
        val imported = extractNovaImportedSkeleton(skinnedFixture())
        assertEquals(2, imported.rig.bones.size)
        val root = imported.rig.bones.first { it.id == "glb_node_0" }
        val child = imported.rig.bones.first { it.id == "glb_node_1" }
        assertTrue(root.parentId == null)
        assertEquals(root.id, child.parentId)
        assertEquals(1, imported.jointNodeByBoneId.getValue(child.id))
    }

    @Test fun editedImportedJointPoseIsWrittenBackToOriginalGlbNode() {
        val source = skinnedFixture()
        val imported = extractNovaImportedSkeleton(source)
        val child = imported.rig.bones.first { it.id == "glb_node_1" }
        val keys = listOf(NovaRigKeyframe(child.id, 0, 0f), NovaRigKeyframe(child.id, 10, 90f))
        val posed = applyNovaImportedSkeletonFrame(source, imported.rig, imported.jointNodeByBoneId, keys, 5)
        val node = readJson(posed).getJSONArray("nodes").getJSONObject(1)
        val rotation = node.getJSONArray("rotation")
        assertEquals(kotlin.math.sin(Math.toRadians(22.5)), rotation.getDouble(2), 0.00001)
        assertEquals(kotlin.math.cos(Math.toRadians(22.5)), rotation.getDouble(3), 0.00001)
        assertEquals(0.25, node.getJSONArray("translation").getDouble(1), 0.00001)
    }

    @Test fun exportsTimelineTracksAgainstOriginalImportedJointNodes() {
        val source = skinnedFixture()
        val imported = extractNovaImportedSkeleton(source)
        val child = imported.rig.bones.first { it.id == "glb_node_1" }
        val keys = listOf(NovaRigKeyframe(child.id, 0, 0f), NovaRigKeyframe(child.id, 30, 90f))
        val animated = appendNovaImportedSkeletonAnimationToGlb(source, imported.rig, imported.jointNodeByBoneId, keys)
        val json = readJson(animated)
        val animation = json.getJSONArray("animations").getJSONObject(0)
        assertEquals("NOVA Imported Skeleton Animation", animation.getString("name"))
        assertEquals(1, animation.getJSONArray("channels").length())
        assertEquals(1, animation.getJSONArray("channels").getJSONObject(0).getJSONObject("target").getInt("node"))
        assertEquals("rotation", animation.getJSONArray("channels").getJSONObject(0).getJSONObject("target").getString("path"))
        assertEquals("LINEAR", animation.getJSONArray("samplers").getJSONObject(0).getString("interpolation"))
        assertTrue(json.getJSONArray("buffers").getJSONObject(0).getInt("byteLength") > 0)
    }

    @Test fun rejectsNonPlanarJointRotationInsteadOfFlatteningIt() {
        val source = skinnedFixture(tiltedChild = true)
        assertTrue(runCatching { extractNovaImportedSkeleton(source) }.isFailure)
    }

    private fun skinnedFixture(tiltedChild: Boolean = false): ByteArray {
        val childRotation = if (tiltedChild) "[0.1,0,0,0.994987]" else "[0,0,0,1]"
        val json = """{"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"name":"Root","children":[1]},{"name":"Spine","translation":[0,0.25,0],"rotation":$childRotation}],"skins":[{"joints":[0,1],"skeleton":0}],"buffers":[{"byteLength":0}]}"""
        val raw = json.toByteArray(Charsets.UTF_8)
        val jsonChunk = ByteArray((raw.size + 3) / 4 * 4) { 0x20.toByte() }
        System.arraycopy(raw, 0, jsonChunk, 0, raw.size)
        val total = 12 + 8 + jsonChunk.size
        return ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67).putInt(2).putInt(total)
            putInt(jsonChunk.size).putInt(0x4E4F534A).put(jsonChunk)
        }.array()
    }

    private fun readJson(bytes: ByteArray): JSONObject {
        val input = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        input.position(12)
        val length = input.int
        assertEquals(0x4E4F534A, input.int)
        val raw = ByteArray(length)
        input.get(raw)
        return JSONObject(String(raw, Charsets.UTF_8).trimEnd(' ', '\u0000'))
    }
}
