package com.nova3d.mobile

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class NovaRigPoseEvaluatorTest {
    @Test fun frameEvaluationReturnsCopyAndInterpolatesShortestPath() {
        val rig = NovaRigDocument.humanoid()
        val keys = listOf(NovaRigKeyframe("arm_l", 0, 170f), NovaRigKeyframe("arm_l", 10, -170f))
        val posed = evaluateNovaRigDocumentAtFrame(rig, keys, 5)
        assertNotSame(rig, posed)
        assertEquals(180f, posed.bones.first { it.id == "arm_l" }.rotation, 0.0001f)
        assertEquals(0f, rig.bones.first { it.id == "arm_l" }.rotation, 0.0001f)
    }
    @Test fun frameEvaluationRejectsDuplicateKeysAndInvalidFrames() {
        val rig = NovaRigDocument.humanoid()
        assertTrue(runCatching { evaluateNovaRigDocumentAtFrame(rig, listOf(NovaRigKeyframe("root", 4, 0f), NovaRigKeyframe("root", 4, 30f)), 4) }.isFailure)
        assertTrue(runCatching { evaluateNovaRigDocumentAtFrame(rig, emptyList(), 121) }.isFailure)
    }
    @Test fun poseExportWritesInterpolatedJointQuaternionWithoutMutatingInput() {
        val rig = NovaRigDocument(
            listOf(NovaBone("root","Root",null,0f,0f,0f), NovaBone("joint","Joint","root",0f,0f,0f)),
            mapOf(0 to listOf(NovaInfluence("joint",1f)),1 to listOf(NovaInfluence("joint",1f)),2 to listOf(NovaInfluence("joint",1f)))
        )
        val bound = attachNovaRigToGlb(fixtureGlb(), rig)
        val posed = applyNovaRigAnimationFrameToGlb(bound, rig, listOf(NovaRigKeyframe("joint",0,0f),NovaRigKeyframe("joint",10,90f)), 5)
        assertNotSame(bound, posed)
        val posedJoint = findJoint(readJson(posed), "Joint").getJSONArray("rotation")
        assertEquals(kotlin.math.sin(Math.toRadians(22.5)), posedJoint.getDouble(2), 0.00001)
        assertEquals(kotlin.math.cos(Math.toRadians(22.5)), posedJoint.getDouble(3), 0.00001)
        val originalJoint = findJoint(readJson(bound), "Joint").getJSONArray("rotation")
        assertEquals(0.0, originalJoint.getDouble(2), 0.00001)
        assertEquals(1.0, originalJoint.getDouble(3), 0.00001)
    }
    @Test fun poseExportRejectsUnboundGlbAndUnknownBone() {
        val rig = NovaRigDocument.humanoid()
        assertTrue(runCatching { applyNovaRigAnimationFrameToGlb(fixtureGlb(), rig, emptyList(), 0) }.isFailure)
        val bound = attachNovaRigToGlb(fixtureGlb(), rig.copy(weights=mapOf(0 to listOf(NovaInfluence("root",1f)))))
        val bad = rig.copy(bones=rig.bones.map { if (it.id == "head") it.copy(name="Missing Head") else it })
        assertTrue(runCatching { applyNovaRigAnimationFrameToGlb(bound, bad, emptyList(), 0) }.isFailure)
    }
    private fun findJoint(json: JSONObject, name: String) = (0 until json.getJSONArray("nodes").length()).map { json.getJSONArray("nodes").getJSONObject(it) }.first { it.optString("name") == name }
    private fun readJson(bytes: ByteArray): JSONObject {
        val input=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        input.position(12)
        val length=input.int
        assertEquals(0x4E4F534A,input.int)
        val data=ByteArray(length)
        input.get(data)
        return JSONObject(String(data,Charsets.UTF_8).trimEnd(' ', '\u0000'))
    }
    private fun fixtureGlb(): ByteArray {
        val json="""{"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],"meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}],"accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3"}],"bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":36}],"buffers":[{"byteLength":36}]}"""
        val raw=json.toByteArray(Charsets.UTF_8)
        val jc=ByteArray((raw.size+3)/4*4){0x20.toByte()}
        System.arraycopy(raw,0,jc,0,raw.size)
        val bin=ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN)
            .putFloat(0f).putFloat(0f).putFloat(0f).putFloat(1f).putFloat(0f).putFloat(0f).putFloat(0f).putFloat(1f).putFloat(0f).array()
        val total=12+8+jc.size+8+bin.size
        return ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67).putInt(2).putInt(total)
            putInt(jc.size).putInt(0x4E4F534A).put(jc)
            putInt(bin.size).putInt(0x004E4942).put(bin)
        }.array()
    }
}
