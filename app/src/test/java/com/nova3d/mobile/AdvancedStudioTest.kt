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

    @Test fun rigProjectBundleRoundTripsRigAndAnimationKeys() {
        val rig = NovaRigDocument.humanoid()
        val keys = listOf(NovaRigKeyframe("spine", 0, 0f), NovaRigKeyframe("spine", 30, 45f), NovaRigKeyframe("arm_l", 18, -25f))
        val restored = parseNovaRigProject(serializeNovaRigProject(rig, keys))
        assertEquals(rig, restored.rig)
        assertEquals(keys.sortedWith(compareBy<NovaRigKeyframe>{it.frame}.thenBy{it.boneId}), restored.keyframes)
    }

    @Test fun rigProjectImportStillAcceptsLegacyRigJson() {
        val rig = NovaRigDocument.humanoid()
        val restored = parseNovaRigProject(rig.toJson())
        assertEquals(rig, restored.rig)
        assertTrue(restored.keyframes.isEmpty())
    }

    @Test fun rigProjectRejectsUnknownBonesAndOutOfRangeFrames() {
        val rig = NovaRigDocument.humanoid()
        assertTrue(runCatching { serializeNovaRigProject(rig, listOf(NovaRigKeyframe("missing", 5, 0f))) }.isFailure)
        assertTrue(runCatching { serializeNovaRigProject(rig, listOf(NovaRigKeyframe("root", 121, 0f))) }.isFailure)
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

    private fun fixtureGlb(nodeName: String): ByteArray {
        val json = """{"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"name":"$nodeName","mesh":0}],"meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}],"accessors":[{"bufferView":0,"componentType":5126,"count":1,"type":"VEC3"}],"bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":12}],"buffers":[{"byteLength":12}]}"""
        val raw = json.toByteArray(Charsets.UTF_8)
        val jsonSize = (raw.size + 3) / 4 * 4
        val jsonChunk = ByteArray(jsonSize) { 0x20.toByte() }
        System.arraycopy(raw, 0, jsonChunk, 0, raw.size)
        val binary = ByteArray(12)
        val total = 12 + 8 + jsonChunk.size + 8 + binary.size
        return java.nio.ByteBuffer.allocate(total).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67).putInt(2).putInt(total)
            putInt(jsonChunk.size).putInt(0x4E4F534A).put(jsonChunk)
            putInt(binary.size).putInt(0x004E4942).put(binary)
        }.array()
    }

    private fun mergedJson(glb: ByteArray): org.json.JSONObject {
        val buffer = java.nio.ByteBuffer.wrap(glb).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        buffer.position(12)
        val jsonLength = buffer.int
        val jsonType = buffer.int
        assertEquals(0x4E4F534A, jsonType)
        val json = ByteArray(jsonLength)
        buffer.get(json)
        return org.json.JSONObject(String(json, Charsets.UTF_8).trimEnd(' ', '\u0000'))
    }

    @Test fun glbMergePreservesImportedHierarchyAndAppendsNovaRoot() {
        val merged = mergeGlbScenes(fixtureGlb("imported-root"), fixtureGlb("nova-root"))
        val json = mergedJson(merged)
        assertEquals(2, json.getJSONArray("nodes").length())
        assertEquals("imported-root", json.getJSONArray("nodes").getJSONObject(0).getString("name"))
        assertEquals("nova-root", json.getJSONArray("nodes").getJSONObject(1).getString("name"))
        assertEquals(2, json.getJSONArray("scenes").getJSONObject(0).getJSONArray("nodes").length())
        assertEquals(1, json.getJSONArray("scenes").getJSONObject(0).getJSONArray("nodes").getInt(1))
    }

    @Test fun glbMergeOffsetsAddonGeometryReferencesAndBinary() {
        val merged = mergeGlbScenes(fixtureGlb("base"), fixtureGlb("addon"))
        val json = mergedJson(merged)
        assertEquals(24, json.getJSONArray("buffers").getJSONObject(0).getInt("byteLength"))
        assertEquals(12, json.getJSONArray("bufferViews").getJSONObject(1).getInt("byteOffset"))
        assertEquals(1, json.getJSONArray("accessors").getJSONObject(1).getInt("bufferView"))
        assertEquals(1, json.getJSONArray("meshes").getJSONObject(1).getJSONArray("primitives")
            .getJSONObject(0).getJSONObject("attributes").getInt("POSITION"))
        assertEquals(1, json.getJSONArray("nodes").getJSONObject(1).getInt("mesh"))
    }

    @Test fun glbMergeRejectsInvalidHeader() {
        assertTrue(runCatching { mergeGlbScenes(byteArrayOf(1,2,3), fixtureGlb("addon")) }.isFailure)
    }

    @Test fun importedNodeEditsAreWrittenToExportedGlbTrs() {
        val edits = """[{"index":0,"name":"edited-root","px":1.25,"py":-2.0,"pz":0.5,"rx":0.0,"ry":90.0,"rz":0.0,"sx":2.0,"sy":1.5,"sz":0.75}]"""
        val edited = applyImportedNodeEditsToGlb(fixtureGlb("edited-root"), edits)
        val node = mergedJson(edited).getJSONArray("nodes").getJSONObject(0)
        assertFalse(node.has("matrix"))
        assertEquals(1.25, node.getJSONArray("translation").getDouble(0), 0.0001)
        assertEquals(-2.0, node.getJSONArray("translation").getDouble(1), 0.0001)
        assertEquals(2.0, node.getJSONArray("scale").getDouble(0), 0.0001)
        assertEquals(1.5, node.getJSONArray("scale").getDouble(1), 0.0001)
        assertEquals(0.75, node.getJSONArray("scale").getDouble(2), 0.0001)
        assertEquals(kotlin.math.sqrt(0.5), node.getJSONArray("rotation").getDouble(1), 0.0001)
        assertEquals(kotlin.math.sqrt(0.5), node.getJSONArray("rotation").getDouble(3), 0.0001)
    }

    @Test fun importedNodeEditNameMismatchDoesNotModifyOtherNode() {
        val source = fixtureGlb("safe-root")
        val edits = """[{"index":0,"name":"different-node","px":9.0,"py":9.0,"pz":9.0,"sx":3.0,"sy":3.0,"sz":3.0}]"""
        val edited = applyImportedNodeEditsToGlb(source, edits)
        val node = mergedJson(edited).getJSONArray("nodes").getJSONObject(0)
        assertFalse(node.has("translation"))
        assertFalse(node.has("scale"))
    }

    @Test fun importedNodeEmptyEditsPreserveOriginalBytes() {
        val source = fixtureGlb("unchanged")
        assertArrayEquals(source, applyImportedNodeEditsToGlb(source, "[]"))
    }

    private fun fixtureUvGlb(): ByteArray {
        val json = """{"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],"meshes":[{"primitives":[{"attributes":{"TEXCOORD_0":0}}]}],"accessors":[{"bufferView":0,"componentType":5126,"count":2,"type":"VEC2"}],"bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":16}],"buffers":[{"byteLength":16}]}"""
        val raw = json.toByteArray(Charsets.UTF_8)
        val jsonChunk = ByteArray((raw.size + 3) / 4 * 4) { 0x20.toByte() }
        System.arraycopy(raw, 0, jsonChunk, 0, raw.size)
        val binary = java.nio.ByteBuffer.allocate(16).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .putFloat(0.25f).putFloat(0.5f).putFloat(1f).putFloat(0f).array()
        val total = 12 + 8 + jsonChunk.size + 8 + binary.size
        return java.nio.ByteBuffer.allocate(total).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67).putInt(2).putInt(total)
            putInt(jsonChunk.size).putInt(0x4E4F534A).put(jsonChunk)
            putInt(binary.size).putInt(0x004E4942).put(binary)
        }.array()
    }

    private fun glbBinary(glb: ByteArray): ByteArray {
        val input = java.nio.ByteBuffer.wrap(glb).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        input.position(12)
        val jsonLength = input.int
        input.int
        input.position(input.position() + jsonLength)
        val binaryLength = input.int
        assertEquals(0x004E4942, input.int)
        return ByteArray(binaryLength).also { input.get(it) }
    }

    @Test fun importedGlbUvTransformEditsTexcoordAccessorInPlace() {
        val transformed = transformGlbUv0(fixtureUvGlb(), 2f, 0.5f, 0.1f, 0.2f)
        val binary = java.nio.ByteBuffer.wrap(glbBinary(transformed)).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals(0.6f, binary.getFloat(0), 0.0001f)
        assertEquals(0.45f, binary.getFloat(4), 0.0001f)
        assertEquals(2.1f, binary.getFloat(8), 0.0001f)
        assertEquals(0.2f, binary.getFloat(12), 0.0001f)
    }

    @Test fun importedGlbUvTransformRejectsModelsWithoutUvCoordinates() {
        assertTrue(runCatching { transformGlbUv0(fixtureGlb("no-uv"), 1f, 1f, 0f, 0f) }.isFailure)
    }

    @Test fun generatedPngTextureEmbedsIntoGlbAndAssignsMaterial() {
        val png = byteArrayOf(0x89.toByte(),0x50,0x4E,0x47,0x0D,0x0A,0x1A,0x0A)
        val textured = embedPngTextureInGlb(fixtureUvGlb(), png)
        val json = mergedJson(textured)
        assertEquals("image/png", json.getJSONArray("images").getJSONObject(0).getString("mimeType"))
        assertEquals(1, json.getJSONArray("textures").length())
        assertEquals(1, json.getJSONArray("materials").length())
        assertEquals(0, json.getJSONArray("meshes").getJSONObject(0).getJSONArray("primitives")
            .getJSONObject(0).getInt("material"))
        assertEquals(24, json.getJSONArray("buffers").getJSONObject(0).getInt("byteLength"))
        assertEquals(16, json.getJSONArray("bufferViews").getJSONObject(1).getInt("byteOffset"))
    }

    @Test fun textureEmbeddingRejectsNonPngInput() {
        assertTrue(runCatching { embedPngTextureInGlb(fixtureUvGlb(), byteArrayOf(1,2,3,4)) }.isFailure)
    }

    @Test fun rigJsonRoundTripPreservesHierarchyAndNormalizedWeights() {
        val original = NovaRigDocument.humanoid().setWeight(3, "root", 0.25f)
        val restored = NovaRigDocument.fromJson(original.toJson())
        assertEquals(original.bones.map { it.id }, restored.bones.map { it.id })
        assertEquals(1f, restored.normalizedWeights(3).sumOf { it.weight.toDouble() }.toFloat(), 0.0001f)
        assertTrue(restored.validate().isEmpty())
    }

    @Test fun rigJsonImportRejectsUnknownFormat() {
        assertTrue(runCatching { NovaRigDocument.fromJson("""{"format":"other"}""") }.isFailure)
    }

    @Test fun importedGlbReceivesNovaSkinJointsAndVertexInfluences() {
        val rig = NovaRigDocument.humanoid().copy(weights=mapOf(0 to listOf(NovaInfluence("spine",1f))))
        val skinned = attachNovaRigToGlb(fixtureGlb("skin-target"),rig)
        val json = mergedJson(skinned)
        assertEquals(1, json.getJSONArray("skins").length())
        assertEquals(7, json.getJSONArray("skins").getJSONObject(0).getJSONArray("joints").length())
        assertEquals(0, json.getJSONArray("nodes").getJSONObject(0).getInt("skin"))
        val attributes = json.getJSONArray("meshes").getJSONObject(0).getJSONArray("primitives").getJSONObject(0).getJSONObject("attributes")
        assertTrue(attributes.has("JOINTS_0"))
        assertTrue(attributes.has("WEIGHTS_0"))
        assertEquals(1, json.getJSONArray("accessors").getJSONObject(attributes.getInt("WEIGHTS_0")).getInt("count"))
    }

    @Test fun importedGlbRigBindingRejectsMismatchedVertexWeights() {
        val rig = NovaRigDocument.humanoid().copy(weights=mapOf(99 to listOf(NovaInfluence("root",1f))))
        assertTrue(runCatching { attachNovaRigToGlb(fixtureGlb("bad-skin-target"),rig) }.isFailure)
    }

    private fun fixtureRenderGlb(): ByteArray {
        val json = """{"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"translation":[1,0,0],"children":[1]},{"mesh":0,"translation":[0,2,0]}],"meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}],"accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3"}],"bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":36}],"buffers":[{"byteLength":36}]}"""
        val raw=json.toByteArray(Charsets.UTF_8)
        val jsonChunk=ByteArray((raw.size+3)/4*4){0x20.toByte()}
        System.arraycopy(raw,0,jsonChunk,0,raw.size)
        val binary=java.nio.ByteBuffer.allocate(36).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .putFloat(0f).putFloat(0f).putFloat(0f)
            .putFloat(1f).putFloat(0f).putFloat(0f)
            .putFloat(0f).putFloat(1f).putFloat(0f).array()
        val total=12+8+jsonChunk.size+8+binary.size
        return java.nio.ByteBuffer.allocate(total).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67).putInt(2).putInt(total)
            putInt(jsonChunk.size).putInt(0x4E4F534A).put(jsonChunk)
            putInt(binary.size).putInt(0x004E4942).put(binary)
        }.array()
    }

    @Test fun importedGlbTriangleExtractionIncludesNodeTranslation() {
        val triangles=extractGlbRenderTriangles(fixtureRenderGlb())
        assertEquals(1,triangles.size)
        assertEquals(1f,triangles[0].a.first,0.0001f)
        assertEquals(2f,triangles[0].b.first,0.0001f)
        assertEquals(1f,triangles[0].c.first,0.0001f)
        assertEquals(2f,triangles[0].a.second,0.0001f)
        assertEquals(3f,triangles[0].c.second,0.0001f)
    }

    @Test fun importedGlbRendererRejectsIncompleteTriangleGeometry() {
        assertTrue(runCatching { extractGlbRenderTriangles(fixtureGlb("one-point")) }.isFailure)
    }

    @Test fun rigValidationRejectsParentCycles() {
        val rig = NovaRigDocument(
            listOf(NovaBone("root","Root","arm",0f,0f,0f),NovaBone("arm","Arm","root",0f,1f,0f)),
            emptyMap()
        )
        assertTrue(rig.validate().any { it.contains("cycle") })
    }

    @Test fun rigValidationRequiresSingleRootBone() {
        val rig = NovaRigDocument(
            listOf(NovaBone("root_a","Root A",null,0f,0f,0f),NovaBone("root_b","Root B",null,0f,1f,0f)),
            emptyMap()
        )
        assertTrue(rig.validate().any { it.contains("exactly one root") })
    }

    @Test fun importedGlbRigExportsBoneRotationAnimationTracks() {
        val rig = NovaRigDocument.humanoid().copy(weights=mapOf(0 to listOf(NovaInfluence("root",1f))))
        val keys = listOf(NovaRigKeyframe("arm_l",0,0f),NovaRigKeyframe("arm_l",30,90f))
        val animated = attachNovaRigToGlb(fixtureGlb("animated-skin"),rig,keys)
        val json = mergedJson(animated)
        val animation = json.getJSONArray("animations").getJSONObject(0)
        assertEquals("NOVA Rig Animation",animation.getString("name"))
        assertEquals(1,animation.getJSONArray("channels").length())
        assertEquals("rotation",animation.getJSONArray("channels").getJSONObject(0).getJSONObject("target").getString("path"))
        assertEquals("LINEAR",animation.getJSONArray("samplers").getJSONObject(0).getString("interpolation"))
        val inputAccessor=animation.getJSONArray("samplers").getJSONObject(0).getInt("input")
        val outputAccessor=animation.getJSONArray("samplers").getJSONObject(0).getInt("output")
        assertEquals(2,json.getJSONArray("accessors").getJSONObject(inputAccessor).getInt("count"))
        assertEquals("VEC4",json.getJSONArray("accessors").getJSONObject(outputAccessor).getString("type"))
        val views=json.getJSONArray("bufferViews")
        val inputOffset=views.getJSONObject(json.getJSONArray("accessors").getJSONObject(inputAccessor).getInt("bufferView")).getInt("byteOffset")
        val outputOffset=views.getJSONObject(json.getJSONArray("accessors").getJSONObject(outputAccessor).getInt("bufferView")).getInt("byteOffset")
        val binary=java.nio.ByteBuffer.wrap(glbBinary(animated)).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals(0f,binary.getFloat(inputOffset),0.0001f)
        assertEquals(1f,binary.getFloat(inputOffset+4),0.0001f)
        assertEquals(0f,binary.getFloat(outputOffset+8),0.0001f)
        assertEquals(1f,binary.getFloat(outputOffset+12),0.0001f)
        assertEquals(kotlin.math.sqrt(0.5),binary.getFloat(outputOffset+16+8).toDouble(),0.0001)
        assertEquals(kotlin.math.sqrt(0.5),binary.getFloat(outputOffset+16+12).toDouble(),0.0001)
    }

    @Test fun importedGlbRigRejectsDuplicateBoneKeyframeTimes() {
        val rig = NovaRigDocument.humanoid().copy(weights=mapOf(0 to listOf(NovaInfluence("root",1f))))
        val keys = listOf(NovaRigKeyframe("arm_l",10,0f),NovaRigKeyframe("arm_l",10,45f))
        assertTrue(runCatching { attachNovaRigToGlb(fixtureGlb("duplicate-keys"),rig,keys) }.isFailure)
    }

    @Test fun rigAnimationInterpolatesBoneRotationBetweenFrames() {
        val keys=listOf(NovaRigKeyframe("arm_l",0,0f),NovaRigKeyframe("arm_l",30,90f))
        assertEquals(45f,evaluateNovaRigRotation("arm_l",keys,15)!!,0.0001f)
        assertEquals(0f,evaluateNovaRigRotation("arm_l",keys,-5)!!,0.0001f)
        assertEquals(90f,evaluateNovaRigRotation("arm_l",keys,40)!!,0.0001f)
    }

    @Test fun rigAnimationUsesShortestAngularPath() {
        val keys=listOf(NovaRigKeyframe("head",0,170f),NovaRigKeyframe("head",10,-170f))
        assertEquals(180f,evaluateNovaRigRotation("head",keys,5)!!,0.0001f)
    }

    @Test fun fullSceneMergeRetainsImportedNodeEditsAndAddsNovaGeometry() {
        val editedBase=applyImportedNodeEditsToGlb(
            fixtureGlb("source-root"),
            """[{"index":0,"name":"source-root","px":2.0,"py":3.0,"pz":4.0,"rx":0.0,"ry":0.0,"rz":45.0,"sx":1.0,"sy":1.0,"sz":1.0}]"""
        )
        val merged=mergeGlbScenes(editedBase,fixtureGlb("nova-added"))
        val json=mergedJson(merged)
        assertEquals(2,json.getJSONArray("nodes").length())
        assertEquals(2.0,json.getJSONArray("nodes").getJSONObject(0).getJSONArray("translation").getDouble(0),0.0001)
        assertEquals(3.0,json.getJSONArray("nodes").getJSONObject(0).getJSONArray("translation").getDouble(1),0.0001)
        assertEquals(1,json.getJSONArray("nodes").getJSONObject(1).getInt("mesh"))
        assertEquals(2,json.getJSONArray("scenes").getJSONObject(0).getJSONArray("nodes").length())
    }

    @Test fun rigPosePreviewAccumulatesParentAndChildRotations() {
        val bones=listOf(
            NovaBone("root","Root",null,0f,0f,0f,90f),
            NovaBone("child","Child","root",1f,0f,0f),
            NovaBone("hand","Hand","child",1f,0f,0f)
        )
        val pose=evaluateNovaRigPose(bones,emptyList(),0).associateBy{it.id}
        assertEquals(0f,pose.getValue("child").x,0.0001f)
        assertEquals(1f,pose.getValue("child").y,0.0001f)
        assertEquals(0f,pose.getValue("hand").x,0.0001f)
        assertEquals(2f,pose.getValue("hand").y,0.0001f)
    }

    @Test fun rigPosePreviewAppliesInterpolatedKeyframes() {
        val bones=listOf(NovaBone("root","Root",null,0f,0f,0f),NovaBone("arm","Arm","root",1f,0f,0f))
        val keys=listOf(NovaRigKeyframe("root",0,0f),NovaRigKeyframe("root",10,90f))
        val arm=evaluateNovaRigPose(bones,keys,5).first{it.id=="arm"}
        assertEquals(kotlin.math.sqrt(.5),arm.x.toDouble(),0.0001)
        assertEquals(kotlin.math.sqrt(.5),arm.y.toDouble(),0.0001)
    }

    private fun replaceGlbJson(glb:ByteArray, json:org.json.JSONObject):ByteArray {
        val input=java.nio.ByteBuffer.wrap(glb).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        input.position(12)
        val oldJsonLength=input.int
        assertEquals(0x4E4F534A,input.int)
        input.position(input.position()+oldJsonLength)
        val binaryLength=input.int
        assertEquals(0x004E4942,input.int)
        val binary=ByteArray(binaryLength);input.get(binary)
        val raw=json.toString().toByteArray(Charsets.UTF_8)
        val jsonChunk=ByteArray((raw.size+3)/4*4){0x20.toByte()}
        System.arraycopy(raw,0,jsonChunk,0,raw.size)
        val binChunk=ByteArray((binary.size+3)/4*4)
        System.arraycopy(binary,0,binChunk,0,binary.size)
        val total=12+8+jsonChunk.size+8+binChunk.size
        return java.nio.ByteBuffer.allocate(total).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67).putInt(2).putInt(total)
            putInt(jsonChunk.size).putInt(0x4E4F534A).put(jsonChunk)
            putInt(binChunk.size).putInt(0x004E4942).put(binChunk)
        }.array()
    }

    @Test fun offlineRendererAppliesJointRotationToWeightedGlbVertices() {
        val rig=NovaRigDocument(
            listOf(NovaBone("root","Root",null,0f,0f,0f),NovaBone("joint","Joint","root",0f,0f,0f)),
            mapOf(0 to listOf(NovaInfluence("joint",1f)),1 to listOf(NovaInfluence("joint",1f)),2 to listOf(NovaInfluence("joint",1f)))
        )
        val bound=attachNovaRigToGlb(fixtureRenderGlb(),rig)
        val json=mergedJson(bound)
        val skinJointIndex=3
        val half=kotlin.math.sqrt(0.5)
        json.getJSONArray("nodes").getJSONObject(skinJointIndex)
            .put("rotation",org.json.JSONArray().put(0).put(0).put(half).put(half))
        val posed=replaceGlbJson(bound,json)
        val triangles=extractGlbRenderTriangles(posed)
        assertEquals(1,triangles.size)
        assertEquals(0f,triangles[0].b.first,0.0002f)
        assertEquals(1f,triangles[0].b.second,0.0002f)
        assertEquals(-1f,triangles[0].c.first,0.0002f)
        assertEquals(0f,triangles[0].c.second,0.0002f)
    }

}
