package com.nova3d.mobile

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ProjectBundleTest {
    private fun validGlb(): ByteArray {
        val json = byteArrayOf(0x7B, 0x7D, 0x20, 0x20)
        val length = 12 + 8 + json.size
        return ByteBuffer.allocate(length).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x46546C67).putInt(2).putInt(length)
            .putInt(json.size).putInt(0x4E4F534A).put(json).array()
    }

    private fun manifest(): JSONObject = JSONObject().put("format", "nova3d")
        .put("version", 1).put("project_name", "Test")
        .put("snapshot", JSONObject().put("model_uri", "content://device/model.glb"))

    @Test
    fun roundTripsManifestAndEmbeddedModelWithoutDeviceUri() {
        val contents = ProjectBundle.unpack(ProjectBundle.pack(manifest(), validGlb()))
        assertNotNull(contents.modelGlb)
        val snapshot = contents.manifest.getJSONObject("snapshot")
        assertEquals("assets/model.glb", snapshot.getString("model_asset"))
        assertNull(snapshot.opt("model_uri"))
    }

    @Test
    fun roundTripsProjectWithoutModel() {
        val contents = ProjectBundle.unpack(ProjectBundle.pack(manifest(), null))
        assertNull(contents.modelGlb)
        assertEquals("Test", contents.manifest.getString("project_name"))
    }

    @Test
    fun packingDoesNotMutateTheCallersManifest() {
        val source = manifest().apply {
            getJSONObject("snapshot").put("model_asset", "assets/model.glb")
        }
        val original = source.toString()

        ProjectBundle.pack(source, null)

        assertEquals(original, source.toString())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidEmbeddedGlb() {
        ProjectBundle.pack(manifest(), byteArrayOf(1, 2, 3))
    }

    @Test
    fun packingWithoutModelRemovesStaleModelAssetReference() {
        val source = manifest().apply {
            getJSONObject("snapshot").put("model_asset", "assets/model.glb")
        }
        val contents = ProjectBundle.unpack(ProjectBundle.pack(source, null))
        assertNull(contents.manifest.getJSONObject("snapshot").opt("model_asset"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnsupportedModelAssetPath() {
        val invalid = manifest().apply {
            getJSONObject("snapshot").put("model_asset", "../outside/model.glb")
        }
        ProjectBundle.unpack(ProjectBundle.pack(invalid, null))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsManifestLargerThanAllowedSize() {
        val oversized = manifest().put("padding", "x".repeat(8 * 1024 * 1024))
        ProjectBundle.pack(oversized, null)
    }
}
