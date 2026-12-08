package io.github.sophanitkeo.editingapp

import android.content.Context
import android.content.pm.PackageManager
import android.os.storage.StorageManager
import androidx.annotation.OptIn
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.ExportException
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.OverlayTimeline
import io.github.sophanitkeo.editingapp.core.render.RenderPlan
import io.github.sophanitkeo.editingapp.core.store.ProjectStore
import io.github.sophanitkeo.editingapp.data.MediaAccess
import io.github.sophanitkeo.editingapp.data.MediaProbe
import io.github.sophanitkeo.editingapp.data.ProjectFactory
import io.github.sophanitkeo.editingapp.data.ProjectRepository
import io.github.sophanitkeo.editingapp.data.SettingsRepository
import io.github.sophanitkeo.editingapp.data.settingsDataStore
import io.github.sophanitkeo.editingapp.export.DeviceVideoEncoders
import io.github.sophanitkeo.editingapp.export.ExportDependencies
import io.github.sophanitkeo.editingapp.export.ExportError
import io.github.sophanitkeo.editingapp.export.ExportErrors
import io.github.sophanitkeo.editingapp.export.ExportQueue
import io.github.sophanitkeo.editingapp.export.GallerySaver
import io.github.sophanitkeo.editingapp.export.WorkExportQueue
import io.github.sophanitkeo.editingapp.media.CompositionFactory
import io.github.sophanitkeo.editingapp.media.Purpose
import io.github.sophanitkeo.editingapp.media.VideoExporter
import io.github.sophanitkeo.editingapp.media.effects.OverlayTimelineLayer
import io.github.sophanitkeo.editingapp.media.effects.TimelineLayer
import io.github.sophanitkeo.editingapp.photo.MlKitSubjectMasker
import io.github.sophanitkeo.editingapp.photo.PhotoDecoder
import io.github.sophanitkeo.editingapp.photo.PhotoExporter
import io.github.sophanitkeo.editingapp.photo.PhotoRenderer
import io.github.sophanitkeo.editingapp.photo.SubjectMasker
import io.github.sophanitkeo.editingapp.render.OverlayFonts
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import io.github.sophanitkeo.editingapp.render.OverlayStrings
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Hand-written dependency container. The app is small enough that a DI framework would add more
 * setup than it saves.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /** For work that must finish even when the screen that started it goes away, such as saving. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val projectRepository = ProjectRepository(
        store = ProjectStore(File(appContext.filesDir, "projects")),
        io = Dispatchers.IO,
    )

    val settingsRepository = SettingsRepository(appContext.settingsDataStore)

    val mediaProbe = MediaProbe(appContext)

    val mediaAccess = MediaAccess(appContext.contentResolver, appContext.assets)

    val projectFactory = ProjectFactory()

    val gallerySaver = GallerySaver(appContext, album = appContext.getString(R.string.app_name))

    val videoEncoders = DeviceVideoEncoders()

    /** Overlay fonts, loaded once and shared by every renderer. */
    val overlayFonts: OverlayFonts by lazy { OverlayFonts(appContext) }

    /** A renderer for one screen or one export. Renderers keep what they've laid out and aren't shared across threads. */
    fun overlayRenderer(): OverlayRenderer = OverlayRenderer(overlayFonts, OverlayStrings.from(appContext.resources))

    /** Finds the athlete in photos, for the photo editor's focus tool. */
    val subjectMasker: SubjectMasker by lazy { MlKitSubjectMasker(appContext) }

    /** Saves edited photos in the gallery. Each export draws with a renderer of its own. */
    val photoExporter: PhotoExporter by lazy {
        val decoder = PhotoDecoder(appContext)
        PhotoExporter(
            decode = { uri, maxLongEdge, region -> decoder.decode(uri.toUri(), maxLongEdge, region) },
            render = { project, photo, width, height, mask ->
                PhotoRenderer(overlayRenderer()).render(project, photo, width, height, mask)
            },
            save = gallerySaver::savePhoto,
        )
    }

    /** Exports run in WorkManager, which starts on first use. */
    val exportQueue: ExportQueue by lazy { WorkExportQueue(appContext) }

    val exportDependencies: ExportDependencies by lazy {
        val exporter = VideoExporter(appContext)
        ExportDependencies(
            loadProject = { id -> projectRepository.load(id) as? VideoProject },
            render = { project, plan, output, onProgress ->
                render(exporter, plan, overlayLayer(project), output, onProgress)
            },
            save = gallerySaver::saveVideo,
            workDir = workDir,
            freeSpaceBytes = { allocatableBytes(appContext, workDir) },
        )
    }

    private val workDir = File(appContext.cacheDir, "exports")

    /** What's drawn over an exported video, or null when there's nothing. */
    private fun overlayLayer(project: VideoProject): TimelineLayer? {
        val timeline = OverlayTimeline(project)
        return if (timeline.hasContent) OverlayTimelineLayer(timeline, overlayRenderer()) else null
    }

    val versionName: String = try {
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName.orEmpty()
    } catch (e: PackageManager.NameNotFoundException) {
        ""
    }
}

/** Space an app may use on the storage holding [dir], including cached files Android would clear for it. */
private fun allocatableBytes(context: Context, dir: File): Long {
    val storage = context.getSystemService(StorageManager::class.java)
    return try {
        storage.getAllocatableBytes(storage.getUuidForPath(dir))
    } catch (e: IOException) {
        dir.usableSpace
    }
}

@OptIn(UnstableApi::class)
private suspend fun render(
    exporter: VideoExporter,
    plan: RenderPlan,
    overlays: TimelineLayer?,
    output: File,
    onProgress: (Float) -> Unit,
) {
    try {
        exporter.export(CompositionFactory.create(plan, Purpose.EXPORT, overlays), plan, output, onProgress)
    } catch (e: ExportException) {
        throw ExportError(ExportErrors.failureFor(e), e)
    }
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> {
    error("No AppContainer provided")
}
