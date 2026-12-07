package io.github.sophanitkeo.editingapp.export

import androidx.annotation.StringRes
import io.github.sophanitkeo.editingapp.R
import kotlinx.coroutines.flow.Flow

/** Why an export didn't finish. */
enum class ExportFailure(@param:StringRes val message: Int) {
    /** The project was deleted or can't be read. */
    PROJECT_MISSING(R.string.editor_missing_project),

    /** A clip's file can't be opened: moved, deleted, or access to it was lost. */
    MEDIA_MISSING(R.string.export_failed_media),

    /** The phone can't decode one of the clips. */
    DECODER(R.string.export_failed_decoder),

    /** The phone's encoder can't make a video with the chosen settings. */
    ENCODER(R.string.export_failed_encoder),

    /** Not enough free space, or the gallery didn't take the file. */
    STORAGE(R.string.export_failed_storage),

    /** Android 9 and older: the user didn't allow storage access, which saving to the gallery needs there. */
    STORAGE_PERMISSION(R.string.export_failed_permission),

    UNKNOWN(R.string.export_failed_unknown),
}

/** Thrown by the steps of an export with the reason to show. */
class ExportError(val failure: ExportFailure, cause: Throwable? = null) : Exception(failure.name, cause)

/** A video saved to the gallery. */
data class SavedVideo(
    /** Content URI to share or play it, or null if the gallery hasn't listed it (old Android versions only). */
    val uri: String?,
    val displayName: String,
)

sealed interface ExportStatus {
    /** Nothing to show: no export ran, or the last one was cancelled. */
    data object Idle : ExportStatus

    /** Waiting to start or running. [progress] goes from 0 to 1, and is null until the export has begun. */
    data class Running(val progress: Float? = null) : ExportStatus

    data class Done(val video: SavedVideo) : ExportStatus

    data class Failed(val failure: ExportFailure) : ExportStatus
}

/** One export of a project, identified so that a new export can be told apart from an earlier one. */
data class ExportRun(val id: String, val status: ExportStatus)

/** Exports run in the background, so they go on when the editor closes or the app leaves the screen. */
interface ExportQueue {
    /** The latest export of [projectId], following it as it runs. Null when there's none on record. */
    fun latest(projectId: String): Flow<ExportRun?>

    /**
     * Exports the saved [projectId] with its export settings. Returns the new run's id. Call it only when no export
     * of the project is running: the running one would be kept and this one dropped.
     */
    fun start(projectId: String): String

    fun cancel(projectId: String)
}
