package com.nova3d.mobile

/** One independently persisted scene in the NOVA project library. */
internal data class NovaProject(
    val id: String,
    val name: String,
    val snapshot: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Replaces only the project identified by [projectId], retaining every other project.
 * The caller supplies its originating project ID so delayed autosaves cannot be redirected
 * into whichever project happens to be active when the save callback runs.
 */
internal fun upsertProjectSnapshot(
    projects: List<NovaProject>,
    projectId: String,
    projectName: String,
    snapshot: String,
    updatedAt: Long = System.currentTimeMillis()
): List<NovaProject> {
    val updated = NovaProject(projectId, projectName, snapshot, updatedAt)
    val existingIndex = projects.indexOfFirst { it.id == projectId }
    return if (existingIndex < 0) {
        projects + updated
    } else {
        projects.toMutableList().apply { set(existingIndex, updated) }
    }
}

/** Stable SharedPreferences namespace for a single project's editor state. */
internal fun projectScenePreferencesName(projectId: String): String {
    require(projectId.isNotBlank()) { "Project ID must not be blank." }
    return "nova3d_scene_$projectId"
}
