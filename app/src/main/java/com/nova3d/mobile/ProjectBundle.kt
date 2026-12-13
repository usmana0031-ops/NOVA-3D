package com.nova3d.mobile

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Portable NOVA project container. The manifest remains JSON and the optional imported
 * GLB is embedded as a separate asset entry instead of exporting a device-specific URI.
 */
internal object ProjectBundle {
    private const val MANIFEST = "project.json"
    private const val MODEL = "assets/model.glb"
    private const val MAX_MANIFEST_BYTES = 8 * 1024 * 1024
    private const val MAX_MODEL_BYTES = 512L * 1024L * 1024L
    private const val MAX_BUNDLE_BYTES = MAX_MODEL_BYTES + MAX_MANIFEST_BYTES + 16L * 1024L * 1024L

    data class Contents(val manifest: JSONObject, val modelGlb: ByteArray?)

    fun pack(manifest: JSONObject, modelGlb: ByteArray?): ByteArray {
        if (modelGlb != null) {
            require(modelGlb.size.toLong() <= MAX_MODEL_BYTES) { "Project model asset exceeds the allowed size." }
            require(validGlb(modelGlb)) { "Project model asset is not a valid GLB 2.0 file." }
        }
        val portableManifest = JSONObject(manifest.toString())
        val snapshot = portableManifest.optJSONObject("snapshot")
        if (snapshot != null) {
            val existingModelAsset = snapshot.optString("model_asset")
            require(existingModelAsset.isBlank() || existingModelAsset == MODEL) { "Project manifest references an unsupported model asset." }
            snapshot.remove("model_uri")
            snapshot.remove("model_asset")
            if (modelGlb != null) snapshot.put("model_asset", MODEL)
        }
        val manifestBytes = portableManifest.toString().toByteArray(Charsets.UTF_8)
        require(manifestBytes.size <= MAX_MANIFEST_BYTES) { "Project manifest exceeds the allowed size." }
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(manifestBytes)
            zip.closeEntry()
            if (modelGlb != null) {
                zip.putNextEntry(ZipEntry(MODEL))
                zip.write(modelGlb)
                zip.closeEntry()
            }
        }
        val packed = output.toByteArray()
        require(packed.size.toLong() <= MAX_BUNDLE_BYTES) { "Project bundle exceeds the allowed size." }
        return packed
    }

    fun unpack(bytes: ByteArray): Contents {
        require(bytes.size.toLong() <= MAX_BUNDLE_BYTES) { "Project bundle exceeds the allowed size." }
        var manifestBytes: ByteArray? = null
        var modelBytes: ByteArray? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                require(!entry.isDirectory) { "Project bundle contains an unexpected directory entry." }
                when (entry.name) {
                    MANIFEST -> {
                        require(manifestBytes == null) { "Project bundle contains duplicate manifests." }
                        manifestBytes = readBounded(zip, MAX_MANIFEST_BYTES.toLong())
                    }
                    MODEL -> {
                        require(modelBytes == null) { "Project bundle contains duplicate model assets." }
                        modelBytes = readBounded(zip, MAX_MODEL_BYTES)
                    }
                    else -> error("Project bundle contains an unsupported file: ${entry.name}")
                }
                zip.closeEntry()
            }
        }
        val raw = manifestBytes ?: error("Project bundle manifest is missing.")
        val manifest = JSONObject(raw.toString(Charsets.UTF_8))
        require(manifest.optString("format") == "nova3d") { "This is not a NOVA 3D project." }
        val snapshot = manifest.optJSONObject("snapshot") ?: error("Project snapshot is missing.")
        val modelAsset = snapshot.optString("model_asset")
        require(modelAsset.isBlank() || modelAsset == MODEL) { "Project bundle references an unsupported model asset." }
        if (modelAsset == MODEL) {
            require(modelBytes != null) { "Project model asset is missing." }
            require(validGlb(modelBytes!!)) { "Project model asset is not a valid GLB 2.0 file." }
        } else {
            require(modelBytes == null) { "Unexpected model asset in project bundle." }
        }
        return Contents(manifest, modelBytes)
    }

    private fun readBounded(input: java.io.InputStream, limit: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= limit) { "Project bundle entry exceeds the allowed size." }
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }

    private fun validGlb(bytes: ByteArray): Boolean =
        ProjectAssetStorage.isValidGlbV2Container(ByteArrayInputStream(bytes), bytes.size.toLong())
}
