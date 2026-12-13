package com.nova3d.mobile

/**
 * Describes the state changes required when Mesh Lab sends its edited GLB to Studio.
 * Kept pure so the handoff contract can be regression-tested without Android UI state.
 */
internal data class MeshLabStudioHandoff(
    val modelUri: String,
    val importedNodeEditsJson: String,
    val clearRigPreview: Boolean,
    val destination: String
)

internal fun createMeshLabStudioHandoff(storedModelUri: String): MeshLabStudioHandoff {
    require(storedModelUri.isNotBlank()) { "Stored Mesh Lab model URI must not be blank." }
    return MeshLabStudioHandoff(
        modelUri = storedModelUri,
        importedNodeEditsJson = "[]",
        clearRigPreview = true,
        destination = "Studio"
    )
}
