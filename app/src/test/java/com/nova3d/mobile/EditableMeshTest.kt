package com.nova3d.mobile

import org.junit.Assert.*
import org.junit.Test

class EditableMeshTest {
    private fun assertClosedManifold(mesh: EditableMesh) {
        val edgeUse = mutableMapOf<Pair<Int, Int>, Int>()
        mesh.faces.forEach { face ->
            face.vertices.indices.forEach { i ->
                val a = face.vertices[i]
                val b = face.vertices[(i + 1) % face.vertices.size]
                val edge = if (a < b) a to b else b to a
                edgeUse[edge] = (edgeUse[edge] ?: 0) + 1
            }
        }
        assertTrue("Every edge in a closed cube-derived mesh must be used twice: $edgeUse",
            edgeUse.values.all { it == 2 })
    }
    @Test fun keyframeInterpolationMovesObjectsBetweenFrames() {
        val animatedObject = ScenePrimitive(id="anim", name="Animated", type="cube")
        val first = NovaKeyframe("anim", 0, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f)
        val last = NovaKeyframe("anim", 30, 3f, 6f, -3f, 0f, 90f, 0f, 2f, 1f, 1f, 1f)
        val halfway = interpolateKeyframes(animatedObject, listOf(first, last), 15)
        assertEquals(1.5f, halfway.x, 0.0001f)
        assertEquals(3f, halfway.y, 0.0001f)
        assertEquals(-1.5f, halfway.z, 0.0001f)
        assertEquals(45f, halfway.rotation, 0.0001f)
        assertEquals(1.5f, halfway.scale, 0.0001f)
    }
    @Test fun keyframeRotationUsesShortestAngularPathAcrossWraparound() {
        val animatedObject = ScenePrimitive(id="anim", name="Animated", type="cube")
        val first = NovaKeyframe("anim", 0, 0f, 0f, 0f, 0f, 350f, 0f, 1f, 1f, 1f, 1f)
        val last = NovaKeyframe("anim", 30, 0f, 0f, 0f, 0f, 10f, 0f, 1f, 1f, 1f, 1f)
        val halfway = interpolateKeyframes(animatedObject, listOf(first, last), 15)
        assertEquals(0f, halfway.rotation, 0.0001f)
    }
    @Test fun keyframeRotationChoosesNegativeShortestPathWhenNeeded() {
        val animatedObject = ScenePrimitive(id="anim", name="Animated", type="cube")
        val first = NovaKeyframe("anim", 0, 0f, 0f, 0f, 0f, 10f, 0f, 1f, 1f, 1f, 1f)
        val last = NovaKeyframe("anim", 30, 0f, 0f, 0f, 0f, 350f, 0f, 1f, 1f, 1f, 1f)
        val halfway = interpolateKeyframes(animatedObject, listOf(first, last), 15)
        assertEquals(0f, halfway.rotation, 0.0001f)
    }
    @Test fun keyframeEasingChangesInterpolationCurve() {
        val animatedObject = ScenePrimitive(id="anim", name="Animated", type="cube")
        val first = NovaKeyframe("anim", 0, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f)
        val last = NovaKeyframe("anim", 30, 10f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f)
        val linear = interpolateKeyframes(animatedObject, listOf(first,last), 15, "Linear")
        val easeIn = interpolateKeyframes(animatedObject, listOf(first,last), 15, "Ease In")
        assertEquals(5f, linear.x, 0.0001f)
        assertEquals(2.5f, easeIn.x, 0.0001f)
    }
    @Test fun pbrMaterialPresetsSetExpectedMetallicAndRoughness() {
        val source = ScenePrimitive(id="test", name="Test", type="cube")
        val metal = applyMaterialPreset(source, "Metal")
        val plastic = applyMaterialPreset(source, "Plastic")
        val matte = applyMaterialPreset(source, "Matte")
        val ceramic = applyMaterialPreset(source, "Ceramic")
        val rubber = applyMaterialPreset(source, "Rubber")
        val glass = applyMaterialPreset(source, "Glossy")
        assertEquals(0.92f, metal.metallic, 0.0001f)
        assertEquals(0.22f, metal.roughness, 0.0001f)
        assertEquals(0.08f, plastic.metallic, 0.0001f)
        assertEquals(0.88f, matte.roughness, 0.0001f)
        assertEquals(0.18f, ceramic.roughness, 0.0001f)
        assertEquals(0.96f, rubber.roughness, 0.0001f)
        assertEquals(0.06f, glass.roughness, 0.0001f)
        assertEquals(source, applyMaterialPreset(source, "unknown"))
    }
    @Test fun directorBuildsEditableCharacterSceneOffline() {
        val scene = generateDirectorScene("Create a red robot character")
        assertTrue(scene.size >= 10)
        assertTrue(scene.any { it.name == "Character Head" && it.type == "sphere" })
        assertTrue(scene.any { it.name == "Character Torso" && it.type == "cube" })
        assertTrue(scene.all { it.id.isNotBlank() && it.scaleX > 0f && it.scaleY > 0f && it.scaleZ > 0f })
    }
    @Test fun directorBuildsSpaceAndVehicleScenes() {
        val space = generateDirectorScene("Create a solar system planet display")
        val vehicle = generateDirectorScene("Create a blue race car")
        assertTrue(space.any { it.name == "Hero Planet" })
        assertTrue(space.any { it.name.startsWith("Orbit Moon") })
        assertTrue(vehicle.any { it.name == "Vehicle Chassis" })
        assertTrue(vehicle.count { it.name.contains("Wheel") } >= 4)
    }
    @Test fun directorBuildsHouseScene() {
        val house = generateDirectorScene("Create a small house")
        assertTrue(house.any { it.name == "Roof" && it.type == "cone" })
        assertTrue(house.any { it.name == "Front Door" })
    }
    @Test fun polygonHitTestSelectsOnlyPointsInsideFace() {
        val square = listOf(
            androidx.compose.ui.geometry.Offset(10f, 10f),
            androidx.compose.ui.geometry.Offset(90f, 10f),
            androidx.compose.ui.geometry.Offset(90f, 90f),
            androidx.compose.ui.geometry.Offset(10f, 90f)
        )
        assertTrue(isPointInsidePolygon(androidx.compose.ui.geometry.Offset(50f, 50f), square))
        assertTrue(isPointInsidePolygon(androidx.compose.ui.geometry.Offset(10f, 45f), square))
        assertFalse(isPointInsidePolygon(androidx.compose.ui.geometry.Offset(5f, 50f), square))
        assertFalse(isPointInsidePolygon(androidx.compose.ui.geometry.Offset(120f, 120f), square))
    }
    @Test fun cubeStartsValid() {
        val mesh=EditableMesh.cube()
        assertTrue(mesh.validate().isEmpty())
        assertEquals(8,mesh.vertices.size)
        assertEquals(6,mesh.faces.size)
    }
    @Test fun validationRejectsNonManifoldEdges() {
        val mesh = EditableMesh(
            listOf(MeshPoint(0f,0f,0f), MeshPoint(1f,0f,0f), MeshPoint(0f,1f,0f), MeshPoint(0f,-1f,0f), MeshPoint(0f,0f,1f)),
            listOf(MeshPolygon(listOf(0,1,2)), MeshPolygon(listOf(1,0,3)), MeshPolygon(listOf(0,1,4)))
        )
        assertTrue(mesh.validate().any { it.contains("non-manifold edge") })
    }
    @Test fun extrusionCreatesTopAndSideFaces() {
        val mesh=EditableMesh.cube().extrudeFace(1,.5f)
        assertTrue(mesh.validate().isEmpty())
        assertEquals(12,mesh.vertices.size)
        assertEquals(10,mesh.faces.size)
        assertClosedManifold(mesh)
    }
    @Test fun insetCreatesInnerFaceAndRing() {
        val mesh=EditableMesh.cube().insetFace(1,.2f)
        assertTrue(mesh.validate().isEmpty())
        assertEquals(12,mesh.vertices.size)
        assertEquals(10,mesh.faces.size)
        assertClosedManifold(mesh)
    }
    @Test fun subdivisionReplacesSelectedPolygonWithTriangles() {
        val mesh=EditableMesh.cube().subdivideFace(1)
        assertTrue(mesh.validate().isEmpty())
        assertEquals(9,mesh.vertices.size)
        assertEquals(9,mesh.faces.size)
    }
    @Test fun triangulationPreservesClosedTopology() {
        val mesh = EditableMesh.cube().triangulateFace(1)
        assertEquals(7, mesh.faces.size)
        assertTrue(mesh.validate().isEmpty())
        assertClosedManifold(mesh)
        assertEquals(2, mesh.faces.filter { it.vertices.size == 3 }.size)
    }
    @Test fun flippingNormalsReversesWindingWithoutBreakingTopology() {
        val original = EditableMesh.cube()
        val flipped = original.flipNormals()
        assertEquals(original.faces.map { it.vertices.reversed() }, flipped.faces.map { it.vertices })
        assertTrue(flipped.validate().isEmpty())
        assertClosedManifold(flipped)
    }
    @Test fun mirrorPreservesClosedTopologyAndReversesWinding() {
        val mirrored = EditableMesh.cube().mirror("x")
        assertTrue(mirrored.validate().isEmpty())
        assertClosedManifold(mirrored)
        assertEquals(0.5f, mirrored.vertices.first().x, 0.0001f)
    }
    @Test fun mergeByDistanceRemapsDuplicateVertices() {
        val base = EditableMesh.cube()
        val mesh = base.copy(
            vertices = base.vertices + base.vertices.first(),
            faces = listOf(MeshPolygon(listOf(8, 1, 2)))
        ).mergeByDistance()
        assertEquals(8, mesh.vertices.size)
        assertEquals(listOf(0, 1, 2), mesh.faces.single().vertices)
        assertTrue(mesh.validate().isEmpty())
    }
    @Test fun smoothingPreservesTopology() {
        val source=EditableMesh.cube()
        val smooth=source.smooth(2,.2f)
        assertTrue(smooth.validate().isEmpty())
        assertEquals(source.faces,smooth.faces)
        assertEquals(source.vertices.size,smooth.vertices.size)
    }
    @Test fun objImportSupportsPolygonAndNegativeIndices() {
        val source = """
            # simple triangle with negative indices
            v 0 0 0
            v 1 0 0
            v 0 1 0
            f -3 -2 -1
        """.trimIndent()
        val mesh = EditableMesh.fromObj(source)
        assertEquals(3, mesh.vertices.size)
        assertEquals(listOf(0, 1, 2), mesh.faces.single().vertices)
        assertTrue(mesh.validate().isEmpty())
    }
    @Test fun objImportRejectsInvalidFaceIndices() {
        val source = "v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 8"
        assertTrue(runCatching { EditableMesh.fromObj(source) }.isFailure)
    }
    @Test fun transformMovesRotatesAndScalesMeshWithoutBreakingTopology() {
        val source = EditableMesh.cube()
        val moved = source.transform(translateX=2f, translateY=-1f, rotateYDegrees=90f, uniformScale=2f)
        assertTrue(moved.validate().isEmpty())
        assertClosedManifold(moved)
        val originalCenter = source.vertices.reduce { a,b -> a+b } * (1f/source.vertices.size)
        val movedCenter = moved.vertices.reduce { a,b -> a+b } * (1f/moved.vertices.size)
        assertEquals(originalCenter.x + 2f, movedCenter.x, 0.0001f)
        assertEquals(originalCenter.y - 1f, movedCenter.y, 0.0001f)
    }
    @Test fun transformRejectsNonFiniteValuesAndZeroScale() {
        assertTrue(runCatching { EditableMesh.cube().transform(translateX=Float.NaN) }.isFailure)
        assertTrue(runCatching { EditableMesh.cube().transform(uniformScale=0f) }.isFailure)
    }
    @Test fun objExportHasVerticesAndFaces() {
        val obj=EditableMesh.cube().toObj()
        assertTrue(obj.contains("v "))
        assertTrue(obj.contains("f "))
    }

    @Test fun cameraKeyframesInterpolateAndClampOutsideRange() {
        val keys = listOf(
            NovaCameraKeyframe(0, 0f, 0f, 3f),
            NovaCameraKeyframe(120, 4f, 2f, 1f)
        )
        assertEquals(2f, interpolateCameraKeyframes(keys, 60)!!.first, 0.0001f)
        assertEquals(1f, interpolateCameraKeyframes(keys, 60)!!.second, 0.0001f)
        assertEquals(2f, interpolateCameraKeyframes(keys, 60)!!.third, 0.0001f)
        assertEquals(0f, interpolateCameraKeyframes(keys, -5)!!.first, 0.0001f)
        assertEquals(4f, interpolateCameraKeyframes(keys, 130)!!.first, 0.0001f)
    }

    @Test fun cameraKeyframeFrameBoundsAreClampedByInterpolation() {
        val keys = listOf(NovaCameraKeyframe(10, 1f, 2f, 3f))
        assertEquals(1f, interpolateCameraKeyframes(keys, -50)!!.first, 0.0001f)
        assertEquals(2f, interpolateCameraKeyframes(keys, 500)!!.second, 0.0001f)
    }



}
