package com.nova3d.mobile

import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectLibraryTest {
    @Test
    fun autosaveUpdatesOnlyItsOriginatingProject() {
        val first = NovaProject("a", "A", "{old-a}", 1L)
        val second = NovaProject("b", "B", "{old-b}", 2L)

        val updated = upsertProjectSnapshot(listOf(first, second), "a", "A", "{new-a}", 3L)

        assertEquals(listOf(NovaProject("a", "A", "{new-a}", 3L), second), updated)
    }

    @Test
    fun autosaveForMissingProjectAddsWithoutDroppingExistingProjects() {
        val existing = NovaProject("a", "A", "{a}", 1L)

        val updated = upsertProjectSnapshot(listOf(existing), "b", "B", "{b}", 2L)

        assertEquals(listOf(existing, NovaProject("b", "B", "{b}", 2L)), updated)
    }

    @Test
    fun autosaveDoesNotDuplicateProjectIds() {
        val first = NovaProject("a", "Old A", "{old}", 1L)
        val second = NovaProject("b", "B", "{b}", 2L)

        val updated = upsertProjectSnapshot(listOf(first, second), "a", "New A", "{new}", 3L)

        assertEquals(1, updated.count { it.id == "a" })
        assertEquals("New A", updated.first().name)
    }

    @Test
    fun autosaveConsolidatesLegacyDuplicateEntriesForSameProject() {
        val firstA = NovaProject("a", "Old A", "{old-a}", 1L)
        val other = NovaProject("b", "B", "{b}", 2L)
        val secondA = NovaProject("a", "Stale A", "{stale-a}", 3L)

        val updated = upsertProjectSnapshot(
            listOf(firstA, other, secondA), "a", "A", "{latest-a}", 4L
        )

        assertEquals(
            listOf(NovaProject("a", "A", "{latest-a}", 4L), other),
            updated
        )
        assertEquals(1, updated.count { it.id == "a" })
    }

    @Test(expected = IllegalArgumentException::class)
    fun autosaveRejectsBlankProjectId() {
        upsertProjectSnapshot(emptyList(), " ", "Invalid", "{}", 1L)
    }

    @Test
    fun scenePreferencesAreNamespacedByProjectId() {
        assertEquals("nova3d_scene_alpha", projectScenePreferencesName("alpha"))
        assertEquals("nova3d_scene_beta", projectScenePreferencesName("beta"))
        assertEquals(
            projectScenePreferencesName("alpha"),
            projectScenePreferencesName("alpha")
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun scenePreferencesRejectBlankProjectId() {
        projectScenePreferencesName(" ")
    }
}
