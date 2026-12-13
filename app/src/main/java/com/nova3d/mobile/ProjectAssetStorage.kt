package com.nova3d.mobile

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/**
 * Copies imported binary glTF assets into app-private storage so project references
 * survive temporary document-provider URI grants and app restarts.
 *
 * Each import receives a unique filename. Replacing a fixed model.glb path can leave
 * SceneView's location-keyed model instance pointing at the previous in-memory asset
 * when a user imports or sends another model into the same project.
 *
 * JSON glTF files are intentionally left on the original SAF URI: they may reference
 * external buffers or textures that must be packaged together in a later asset-bundle step.
 */
internal object ProjectAssetStorage {
    fun persistGlbIfApplicable(context: Context, source: Uri, projectId: String): Uri? {
        val resolver = context.contentResolver
        val displayName = runCatching {
            resolver.query(source, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull().orEmpty()
        val mimeType = resolver.getType(source).orEmpty()
        val isGlb = displayName.endsWith(".glb", ignoreCase = true) || mimeType.equals("model/gltf-binary", true)
        if (!isGlb) return null

        val directory = projectAssetDirectory(context, projectId)
        val destination = File(directory, newModelAssetFileName())
        val temporary = File(directory, destination.name + ".tmp")
        try {
            resolver.openInputStream(source)?.use { input ->
                temporary.outputStream().buffered().use { output -> input.copyTo(output) }
            } ?: error("Android could not read the selected GLB file.")

            val valid = temporary.inputStream().buffered().use { input ->
                isValidGlbV2Container(input, temporary.length())
            }
            if (!valid) error("The selected file is not a valid GLB 2.0 binary.")
            check(temporary.renameTo(destination)) { "Could not finalize the copied project GLB asset." }
            return Uri.fromFile(destination)
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    fun storeImportedGlbBytes(context: Context, projectId: String, bytes: ByteArray): Uri {
        require(isValidGlbV2Container(bytes.inputStream(), bytes.size.toLong())) {
            "The embedded project model is not a valid GLB 2.0 file."
        }
        val directory = projectAssetDirectory(context, projectId)
        val destination = File(directory, newModelAssetFileName())
        val temporary = File(directory, destination.name + ".tmp")
        try {
            temporary.writeBytes(bytes)
            check(temporary.renameTo(destination)) {
                "Could not finalize the restored project GLB asset."
            }
            return Uri.fromFile(destination)
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    private fun projectAssetDirectory(context: Context, projectId: String): File {
        val safeProjectId = projectId.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "default" }
        val directory = File(context.filesDir, "projects/$safeProjectId/assets")
        check(directory.exists() || directory.mkdirs()) { "Could not create the project asset directory." }
        return directory
    }

    /** Unique per import so a new asset always changes the URI observed by the viewport. */
    internal fun newModelAssetFileName(): String = "model_${UUID.randomUUID()}.glb"

    internal fun isValidGlbV2Header(header: ByteArray, actualLength: Long): Boolean {
        if (header.size < 12 || actualLength < 12) return false
        val buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val magic = buffer.int
        val version = buffer.int
        val declaredLength = buffer.int.toLong() and 0xffffffffL
        return magic == 0x46546C67 && version == 2 && declaredLength == actualLength
    }

    /**
     * Validates the complete GLB container layout without loading the model into memory.
     * GLB 2.0 requires a JSON chunk first; all chunk headers and payloads must fit
     * inside the declared container and chunk lengths are 4-byte aligned.
     */
    internal fun isValidGlbV2Container(input: InputStream, actualLength: Long): Boolean {
        if (actualLength < 20L) return false
        fun readExact(size: Int): ByteArray? {
            val bytes = ByteArray(size)
            var offset = 0
            while (offset < size) {
                val count = input.read(bytes, offset, size - offset)
                if (count < 0) return null
                offset += count
            }
            return bytes
        }
        val header = readExact(12) ?: return false
        if (!isValidGlbV2Header(header, actualLength)) return false
        var consumed = 12L
        var chunkIndex = 0
        while (consumed < actualLength) {
            val chunkHeader = readExact(8) ?: return false
            consumed += 8L
            val chunk = ByteBuffer.wrap(chunkHeader).order(ByteOrder.LITTLE_ENDIAN)
            val chunkLength = chunk.int.toLong() and 0xffffffffL
            val chunkType = chunk.int
            if (chunkLength == 0L || chunkLength % 4L != 0L) return false
            if (chunkLength > actualLength - consumed) return false
            if (chunkIndex == 0 && chunkType != 0x4E4F534A) return false // JSON
            var remaining = chunkLength
            val skipBuffer = ByteArray(8192)
            while (remaining > 0L) {
                val count = input.read(skipBuffer, 0, minOf(skipBuffer.size.toLong(), remaining).toInt())
                if (count < 0) return false
                remaining -= count.toLong()
            }
            consumed += chunkLength
            chunkIndex++
        }
        return consumed == actualLength && chunkIndex > 0
    }
}
