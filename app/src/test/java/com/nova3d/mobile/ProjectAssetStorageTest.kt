package com.nova3d.mobile

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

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
}
