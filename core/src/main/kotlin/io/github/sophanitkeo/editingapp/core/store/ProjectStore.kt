package io.github.sophanitkeo.editingapp.core.store

import io.github.sophanitkeo.editingapp.core.model.CURRENT_SCHEMA_VERSION
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Project
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.timeline.durationUs
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** A project file that can't be read: corrupt, not a project, or from a newer app version. */
class ProjectFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Reads and writes project JSON, upgrading files saved in older formats. */
object ProjectJson {
    val format: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        classDiscriminator = "type"
    }

    fun encode(project: Project): String = format.encodeToString(Project.serializer(), project)

    fun decode(text: String): Project {
        val element = try {
            format.parseToJsonElement(text)
        } catch (e: SerializationException) {
            throw ProjectFormatException("The project file isn't valid JSON.", e)
        }
        val json = element as? JsonObject ?: throw ProjectFormatException("The project file doesn't contain a project.")
        val migrated = ProjectMigrations.migrate(json)
        return try {
            format.decodeFromJsonElement(Project.serializer(), migrated)
        } catch (e: SerializationException) {
            throw ProjectFormatException("The project file is damaged: ${e.message}", e)
        } catch (e: IllegalArgumentException) {
            throw ProjectFormatException("The project file has invalid values: ${e.message}", e)
        }
    }
}

/**
 * Upgrades project JSON from older format versions, one step at a time. To change the format:
 * bump [CURRENT_SCHEMA_VERSION] and add a step from the previous version in [step].
 */
object ProjectMigrations {
    fun migrate(json: JsonObject): JsonObject {
        val version = try {
            json["schemaVersion"]?.jsonPrimitive?.intOrNull ?: 1
        } catch (e: IllegalArgumentException) {
            throw ProjectFormatException("The project file has an invalid schemaVersion.", e)
        }
        if (version > CURRENT_SCHEMA_VERSION) {
            throw ProjectFormatException("This project was saved by a newer version of the app (format $version).")
        }
        var current = json
        for (from in version until CURRENT_SCHEMA_VERSION) current = step(from, current)
        return current
    }

    @Suppress("UNUSED_PARAMETER")
    private fun step(from: Int, json: JsonObject): JsonObject =
        throw ProjectFormatException("No upgrade from project format $from.")
}

enum class ProjectKind { VIDEO, PHOTO }

/** What the home screen needs to list a project without opening it. */
data class ProjectSummary(
    val id: String,
    val name: String,
    val kind: ProjectKind,
    val sport: Sport,
    val updatedAtEpochMs: Long,
    /** Timeline length for videos; null for photos. */
    val durationUs: Long?,
    val clipCount: Int?,
)

/**
 * Stores each project as `<root>/<id>/project.json`. The project's folder also holds files that
 * belong to it, such as freeze-frame stills and the cover thumbnail.
 *
 * Saves are atomic: the file is written beside the old one and then renamed over it, so a crash
 * mid-save never leaves a half-written project.
 */
class ProjectStore(private val rootDir: File) {

    fun save(project: Project) {
        val dir = projectDir(project.id)
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Couldn't create $dir")
        val target = File(dir, PROJECT_FILE)
        val temp = File(dir, "$PROJECT_FILE.tmp")
        temp.writeText(ProjectJson.encode(project))
        try {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /** The project, or null if none is saved under [id]. Throws [ProjectFormatException] if it can't be read. */
    fun load(id: String): Project? {
        val file = File(projectDir(id), PROJECT_FILE)
        if (!file.isFile) return null
        return ProjectJson.decode(file.readText())
    }

    /** All readable projects, most recently edited first. Unreadable ones are reported to [onError] and skipped. */
    fun list(onError: (id: String, error: Exception) -> Unit = { _, _ -> }): List<ProjectSummary> {
        val dirs = rootDir.listFiles { file -> file.isDirectory && isValidId(file.name) } ?: return emptyList()
        return dirs.mapNotNull { dir ->
            val file = File(dir, PROJECT_FILE)
            if (!file.isFile) return@mapNotNull null
            try {
                summarize(ProjectJson.decode(file.readText()))
            } catch (e: ProjectFormatException) {
                onError(dir.name, e)
                null
            } catch (e: IOException) {
                onError(dir.name, e)
                null
            }
        }.sortedByDescending { it.updatedAtEpochMs }
    }

    /** Deletes the project and every file in its folder. Returns false if there was nothing to delete. */
    fun delete(id: String): Boolean {
        val dir = projectDir(id)
        return dir.exists() && dir.deleteRecursively()
    }

    /** The folder for a project's own files. Rejects IDs that could point outside the store. */
    fun projectDir(id: String): File {
        require(isValidId(id)) { "Invalid project ID: '$id'" }
        return File(rootDir, id)
    }

    companion object {
        const val PROJECT_FILE: String = "project.json"

        private val ID_PATTERN = Regex("[A-Za-z0-9_-]{1,64}")

        fun isValidId(id: String): Boolean = ID_PATTERN.matches(id)

        fun summarize(project: Project): ProjectSummary = when (project) {
            is VideoProject -> ProjectSummary(
                id = project.id,
                name = project.name,
                kind = ProjectKind.VIDEO,
                sport = project.sport,
                updatedAtEpochMs = project.updatedAtEpochMs,
                durationUs = project.durationUs,
                clipCount = project.clips.size,
            )
            is PhotoProject -> ProjectSummary(
                id = project.id,
                name = project.name,
                kind = ProjectKind.PHOTO,
                sport = project.sport,
                updatedAtEpochMs = project.updatedAtEpochMs,
                durationUs = null,
                clipCount = null,
            )
        }
    }
}
