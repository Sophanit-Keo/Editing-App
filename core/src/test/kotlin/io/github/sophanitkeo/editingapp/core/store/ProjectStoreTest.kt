package io.github.sophanitkeo.editingapp.core.store

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.photo
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.video
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProjectStoreTest {
    private val root: File = Files.createTempDirectory("projects").toFile()
    private val store = ProjectStore(root)

    @AfterTest
    fun deleteTempFiles() {
        root.deleteRecursively()
    }

    @Test
    fun `save and load`() {
        val saved = fullVideoProject()
        store.save(saved)
        assertEquals(saved, store.load(saved.id))
        assertTrue(File(root, "${saved.id}/project.json").isFile)
        // The temporary file used for the atomic save is gone.
        assertFalse(File(root, "${saved.id}/project.json.tmp").exists())
    }

    @Test
    fun `saving again replaces the project`() {
        val saved = project(video("a", 10))
        store.save(saved)
        store.save(saved.copy(name = "Renamed"))
        assertEquals("Renamed", store.load(saved.id)?.name)
    }

    @Test
    fun `loading a project that was never saved gives null`() {
        assertNull(store.load("missing"))
    }

    @Test
    fun `list shows the newest first and skips unreadable projects`() {
        store.save(project(video("a", 10), video("b", 5)).copy(id = "older", updatedAtEpochMs = 100))
        store.save(photo().copy(id = "newer", updatedAtEpochMs = 200, sport = Sport.TENNIS))
        File(root, "broken").mkdirs()
        File(root, "broken/project.json").writeText("{ not json")
        // A folder without a project file and a folder whose name can't be a project ID are ignored.
        File(root, "empty").mkdirs()
        File(root, "not a project").mkdirs()

        val errors = mutableListOf<String>()
        val summaries = store.list { id, _ -> errors += id }
        assertEquals(listOf("newer", "older"), summaries.map { it.id })
        assertEquals(listOf("broken"), errors)
        assertEquals(ProjectSummary("newer", "Photo", ProjectKind.PHOTO, Sport.TENNIS, 200, null, null), summaries[0])
        assertEquals(ProjectSummary("older", "Test", ProjectKind.VIDEO, Sport.OTHER, 100, 15 * SEC, 2), summaries[1])
    }

    @Test
    fun `list of an empty or missing folder`() {
        assertTrue(store.list().isEmpty())
        assertTrue(ProjectStore(File(root, "missing")).list().isEmpty())
    }

    @Test
    fun `delete removes the project folder`() {
        val saved = project(video("a", 10))
        store.save(saved)
        File(store.projectDir(saved.id), "cover.jpg").writeText("jpeg")
        assertTrue(store.delete(saved.id))
        assertFalse(store.projectDir(saved.id).exists())
        assertNull(store.load(saved.id))
        assertFalse(store.delete(saved.id))
    }

    @Test
    fun `project IDs cannot point outside the store`() {
        for (bad in listOf("", "../evil", "a/b", "a.b", "x".repeat(65), "with space")) {
            assertFalse(ProjectStore.isValidId(bad), "'$bad'")
            assertFailsWith<IllegalArgumentException>("'$bad'") { store.projectDir(bad) }
        }
        assertTrue(ProjectStore.isValidId("abc_DEF-123"))
        assertEquals(File(root, "abc_DEF-123"), store.projectDir("abc_DEF-123"))
    }

    @Test
    fun `a damaged project file fails to load`() {
        File(root, "bad").mkdirs()
        File(root, "bad/project.json").writeText("[]")
        assertFailsWith<ProjectFormatException> { store.load("bad") }
    }
}
