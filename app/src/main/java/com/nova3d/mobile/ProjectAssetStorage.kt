package com.nova3d.mobile

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Copies imported binary glTF assets into app-private storage so project references
 * survive temporary document-provider URI grants and app restarts.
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

        val safeProjectId = projectId.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "default" }
        val directory = File(context.filesDir, "projects/$safeProjectId/assets")
        check(directory.exists() || directory.mkdirs()) { "Could not create the project asset directory." }
        val destination = File(directory, "model.glb")
        val temporary = File(directory, "model.glb.tmp")
        temporary.delete()
        resolver.openInputStream(source)?.use { input ->
            temporary.outputStream().buffered().use { output -> input.copyTo(output) }
        } ?: error("Android could not read the selected GLB file.")

        val header = ByteArray(12)
        val valid = temporary.inputStream().use { input ->
            var offset = 0
            while (offset < header.size) {
                val count = input.read(header, offset, header.size - offset)
                if (count < 0) break
                offset += count
            }
            offset == header.size && isValidGlbV2Header(header, temporary.length())
        }
        if (!valid) {
            temporary.delete()
            error("The selected file is not a valid GLB 2.0 binary.")
        }
        if (destination.exists() && !destination.delete()) {
            temporary.delete()
            error("Could not replace the previous project GLB asset.")
        }
        check(temporary.renameTo(destination)) {
            temporary.delete()
            "Could not finalize the copied project GLB asset."
        }
        return Uri.fromFile(destination)
    }

    internal fun isValidGlbV2Header(header: ByteArray, actualLength: Long): Boolean {
        if (header.size < 12 || actualLength < 12) return false
        val buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val magic = buffer.int
        val version = buffer.int
        val declaredLength = buffer.int.toLong() and 0xffffffffL
        return magic == 0x46546C67 && version == 2 && declaredLength == actualLength
    }
}
