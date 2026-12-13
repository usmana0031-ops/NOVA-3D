package com.nova3d.mobile

/**
 * Resolves the persisted scene snapshot for a project switch.
 * Invalid or absent snapshots intentionally produce clean editor defaults rather than
 * leaking the previously active project's state into the newly opened project.
 */
internal fun projectSceneStateForOpen(project: NovaProject): ProjectSceneState =
    parseProjectSceneState(project.snapshot) ?: ProjectSceneState()
