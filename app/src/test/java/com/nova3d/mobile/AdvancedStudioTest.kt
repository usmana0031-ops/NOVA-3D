package com.nova3d.mobile

import org.junit.Assert.*
import org.junit.Test

class AdvancedStudioTest {
    @Test fun cubeUvAtlasHasSixValidFaces() {
        val uv = NovaUvDocument.cube()
        assertTrue(uv.validate().isEmpty())
        assertEquals(24, uv.points.size)
        assertEquals(6, uv.faces.size)
        assertTrue(uv.points.all { it.u in 0f..1f && it.v in 0f..1f })
    }

    @Test fun uvPointEditIsClampedAndDoesNotMutateOriginal() {
        val original = NovaUvDocument.cube()
        val edited = original.move(0, 1.4f, -0.2f)
        assertEquals(1f, edited.points[0].u, 0f)
        assertEquals(0f, edited.points[0].v, 0f)
        assertEquals(0f, original.points[0].u, 0f)
    }

    @Test fun uvValidationRejectsOutOfRangeCoordinates() {
        val invalid = NovaUvDocument(listOf(NovaUv(1.2f, 0.5f)), listOf(listOf(0,0,0)))
        assertTrue(invalid.validate().any { it.contains("inside 0..1") })
    }

    @Test fun humanoidRigHasValidParentHierarchy() {
        val rig = NovaRigDocument.humanoid()
        assertTrue(rig.validate().isEmpty())
        assertEquals(7, rig.bones.size)
        assertEquals("root", rig.bones.first().id)
    }

    @Test fun rigInfluencesNormalizeToOne() {
        val rig = NovaRigDocument.humanoid().copy(
            weights = mapOf(3 to listOf(NovaInfluence("root", 2f), NovaInfluence("spine", 2f)))
        )
        val normalized = rig.normalizedWeights(3)
        assertEquals(2, normalized.size)
        assertEquals(1f, normalized.sumOf { it.weight.toDouble() }.toFloat(), 0.0001f)
        assertEquals(0.5f, normalized.first().weight, 0.0001f)
    }

    @Test fun rigValidationRejectsMissingBoneParent() {
        val rig = NovaRigDocument(
            listOf(NovaBone("arm", "Arm", "missing", 0f, 0f, 0f)),
            emptyMap()
        )
        assertTrue(rig.validate().any { it.contains("missing parent") })
    }

    @Test fun rigValidationRejectsNegativeWeights() {
        val rig = NovaRigDocument.humanoid().copy(
            weights = mapOf(0 to listOf(NovaInfluence("root", -0.25f)))
        )
        assertTrue(rig.validate().any { it.contains("invalid influences") })
    }
    @Test fun weightEditingKeepsInfluenceWithinValidRange() {
        val rig = NovaRigDocument.humanoid().setWeight(2, "spine", 0.75f)
        assertEquals(0.75f, rig.weights[2]!!.first { it.boneId == "spine" }.weight, 0.0001f)
        assertTrue(rig.validate().isEmpty())
    }

    @Test fun twoBoneIkReturnsFiniteJointAngles() {
        val result = solveNovaTwoBoneIk(0.5f, 0.6f, 0.65f, 0.65f)
        assertTrue(result.rootDegrees.isFinite())
        assertTrue(result.jointDegrees.isFinite())
    }

    @Test fun twoBoneIkRejectsInvalidBoneLengths() {
        assertTrue(runCatching { solveNovaTwoBoneIk(0.2f, 0.3f, 0f, 0.5f) }.isFailure)
    }

}
