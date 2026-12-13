package com.nova3d.mobile

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.io.ByteArrayInputStream

class ProjectAssetStorageTest {
    private fun glbHeader(length: Int = 20, version: Int = 2): ByteArray =
        ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x46546C67).putInt(version).putInt(length).array()

    @Test
    fun acceptsValidGlbV2HeaderWithExactFileLength() {
        assertTrue(ProjectAssetStorage.isValidGlbV2Header(glbHeader(20), 20))
    }

    @Test
    fun rejectsWrongMagicVersionAndDeclaredLength() {
        assertFalse(ProjectAssetStorage.isValidGlbV2Header(ByteArray(12), 20))
        assertFalse(ProjectAssetStorage.isValidGlbV2Header(glbHeader(20, 1), 20))
        assertFalse(ProjectAssetStorage.isValidGlbV2Header(glbHeader(19), 20))
    }

    @Test
    fun rejectsTruncatedHeader() {
        assertFalse(ProjectAssetStorage.isValidGlbV2Header(ByteArray(8), 8))
    }

    private fun glbContainer(chunkType: Int = 0x4E4F534A, chunkLength: Int = 4): ByteArray {
        val payload = byteArrayOf(0x7B, 0x7D, 0x20, 0x20)
        val totalLength = 12 + 8 + payload.size
        return ByteBuffer.allocate(totalLength).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x46546C67).putInt(2).putInt(totalLength)
            .putInt(chunkLength).putInt(chunkType).put(payload).array()
    }

    @Test
    fun acceptsCompleteGlbWithFirstJsonChunk() {
        val bytes = glbContainer()
        assertTrue(ProjectAssetStorage.isValidGlbV2Container(ByteArrayInputStream(bytes), bytes.size.toLong()))
    }

    @Test
    fun rejectsWrongFirstChunkType() {
        val bytes = glbContainer(chunkType = 0x004E4942)
        assertFalse(ProjectAssetStorage.isValidGlbV2Container(ByteArrayInputStream(bytes), bytes.size.toLong()))
    }

    @Test
    fun rejectsMisalignedOrOutOfBoundsChunk() {
        val misaligned = glbContainer(chunkLength = 3)
        assertFalse(ProjectAssetStorage.isValidGlbV2Container(ByteArrayInputStream(misaligned), misaligned.size.toLong()))
        val truncated = glbContainer(chunkLength = 8)
        assertFalse(ProjectAssetStorage.isValidGlbV2Container(ByteArrayInputStream(truncated), truncated.size.toLong()))
    }

    @Test
    fun rejectsContainerWithHeaderLengthMismatch() {
        val bytes = glbContainer()
        assertFalse(ProjectAssetStorage.isValidGlbV2Container(ByteArrayInputStream(bytes), (bytes.size + 4).toLong()))
    }

    @Test
    fun everyImportedModelGetsANewViewportLocation() {
        val first = ProjectAssetStorage.newModelAssetFileName()
        val second = ProjectAssetStorage.newModelAssetFileName()

        assertNotEquals(first, second)
        assertTrue(first.matches(Regex("model_[0-9a-fA-F-]{36}\\.glb")))
        assertTrue(second.matches(Regex("model_[0-9a-fA-F-]{36}\\.glb")))
    }
}
