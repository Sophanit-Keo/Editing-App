package io.github.sophanitkeo.editingapp.data

import android.util.Log
import io.github.sophanitkeo.editingapp.core.model.Project
import io.github.sophanitkeo.editingapp.core.store.ProjectStore
import io.github.sophanitkeo.editingapp.core.store.ProjectSummary
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Saved projects, read and written off the main thread. [summaries] re-reads the list after every
 * change made through this repository.
 */
class ProjectRepository(
    private val store: ProjectStore,
    private val io: CoroutineDispatcher,
) {
    private val version = MutableStateFlow(0L)

    val summaries: Flow<List<ProjectSummary>> = version
        .map {
            store.list { id, error -> Log.w(TAG, "Skipping unreadable project $id", error) }
        }
        .flowOn(io)

    /** The project, or null if it doesn't exist. Throws if the file is damaged. */
    suspend fun load(id: String): Project? = withContext(io) { store.load(id) }

    suspend fun save(project: Project) {
        withContext(io) { store.save(project) }
        version.update { it + 1 }
    }

    suspend fun delete(id: String): Boolean {
        val deleted = withContext(io) { store.delete(id) }
        version.update { it + 1 }
        return deleted
    }

    /** Folder for files that belong to a project, such as freeze-frame stills. */
    fun projectDir(id: String): File = store.projectDir(id)

    /** Deletes the files in the project's [folder] (see [projectDir]) whose names aren't in [keep]. */
    suspend fun pruneFiles(id: String, folder: String, keep: Set<String>) = withContext(io) {
        File(projectDir(id), folder).listFiles()?.forEach { file ->
            if (file.isFile && file.name !in keep && !file.delete()) Log.w(TAG, "Couldn't delete ${file.name}")
        }
        Unit
    }

    private companion object {
        const val TAG = "ProjectRepository"
    }
}
