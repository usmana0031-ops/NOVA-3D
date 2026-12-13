package com.nova3d.mobile

/** One independently persisted scene in the NOVA project library. */
internal data class NovaProject(
    val id: String,
    val name: String,
    val snapshot: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Replaces the project identified by [projectId], retaining every other project.
 * The caller supplies its originating project ID so delayed autosaves cannot be redirected
 * into whichever project happens to be active when the save callback runs.
 *
 * If legacy/corrupt library data already contains duplicate entries for this project,
 * the save consolidates them into one entry at the position of the first occurrence.
 */
internal fun upsertProjectSnapshot(
    projects: List<NovaProject>,
    projectId: String,
    projectName: String,
    snapshot: String,
    updatedAt: Long = System.currentTimeMillis()
): List<NovaProject> {
    require(projectId.isNotBlank()) { "Project ID must not be blank." }
    val updated = NovaProject(projectId, projectName, snapshot, updatedAt)
    val existingIndex = projects.indexOfFirst { it.id == projectId }
    if (existingIndex < 0) return projects + updated

    return buildList(projects.size) {
        projects.forEachIndexed { index, project ->
            if (index == existingIndex) add(updated)
            else if (project.id != projectId) add(project)
        }
    }
}

/** Stable SharedPreferences namespace for a single project's editor state. */
internal fun projectScenePreferencesName(projectId: String): String {
    require(projectId.isNotBlank()) { "Project ID must not be blank." }
    return "nova3d_scene_$projectId"
}
