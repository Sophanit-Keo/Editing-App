package io.github.sophanitkeo.editingapp

import android.content.Context
import android.content.pm.PackageManager
import android.os.storage.StorageManager
import androidx.annotation.OptIn
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.ExportException
import io.github.sophanitkeo.editingapp.core.activity.ActivityTrack
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.OverlayTimeline
import io.github.sophanitkeo.editingapp.core.render.RenderPlan
import io.github.sophanitkeo.editingapp.core.store.ProjectStore
import io.github.sophanitkeo.editingapp.data.ActivityFileReader
import io.github.sophanitkeo.editingapp.data.ActivityStore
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
import io.github.sophanitkeo.editingapp.feature.activity.ActivityServices
import io.github.sophanitkeo.editingapp.garmin.AndroidGarminKeyStore
import io.github.sophanitkeo.editingapp.garmin.GarminClient
import io.github.sophanitkeo.editingapp.media.CompositionFactory
import io.github.sophanitkeo.editingapp.media.GifFiles
import io.github.sophanitkeo.editingapp.media.GifSource
import io.github.sophanitkeo.editingapp.media.Purpose
import io.github.sophanitkeo.editingapp.media.VideoExporter
import io.github.sophanitkeo.editingapp.media.effects.OverlayTimelineLayer
import io.github.sophanitkeo.editingapp.media.effects.TimelineLayer
import io.github.sophanitkeo.editingapp.photo.LayerMasks
import io.github.sophanitkeo.editingapp.photo.LayerPictureMaker
import io.github.sophanitkeo.editingapp.photo.MlKitSubjectMasker
import io.github.sophanitkeo.editingapp.photo.PhotoDecoder
import io.github.sophanitkeo.editingapp.photo.PhotoExporter
import io.github.sophanitkeo.editingapp.photo.PhotoRenderer
import io.github.sophanitkeo.editingapp.photo.RouteGifExporter
import io.github.sophanitkeo.editingapp.photo.SubjectMasker
import io.github.sophanitkeo.editingapp.render.LayerImages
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

    /**
     * A renderer for one screen or one export, drawing photo layers from [images]. Renderers keep what they've laid
     * out and aren't shared across threads.
     */
    fun overlayRenderer(images: LayerImages? = null): OverlayRenderer =
        OverlayRenderer(overlayFonts, OverlayStrings.from(appContext.resources), images = images)

    /** Reads photos upright, with no more pixels than needed. */
    val photoDecoder: PhotoDecoder by lazy { PhotoDecoder(appContext) }

    /** Finds the athlete in photos, for the photo editor's focus tool and cut-out photo layers. */
    val subjectMasker: SubjectMasker by lazy { MlKitSubjectMasker(appContext) }

    /** The people cut out of photo layers, kept in each project's folder. */
    val layerMasks: LayerMasks by lazy {
        LayerMasks(
            masker = subjectMasker,
            decode = { uri, maxLongEdge -> photoDecoder.decode(uri.toUri(), maxLongEdge) },
            projectDir = projectRepository::projectDir,
        )
    }

    /** Makes the pictures of photo layers, for the editor and for exports. */
    val layerPictureMaker: LayerPictureMaker by lazy {
        LayerPictureMaker(
            decode = { uri, maxLongEdge, region -> photoDecoder.decode(uri.toUri(), maxLongEdge, region) },
            masks = layerMasks,
        )
    }

    /** Saves edited photos in the gallery. Each export draws with a renderer of its own. */
    val photoExporter: PhotoExporter by lazy {
        PhotoExporter(
            decode = { uri, maxLongEdge, region -> photoDecoder.decode(uri.toUri(), maxLongEdge, region) },
            render = { project, photo, width, height, mask, layers ->
                val track = activityStore.readTrack(project.id, project.activity)
                PhotoRenderer(overlayRenderer(layers)).render(project, photo, width, height, mask, track = track)
            },
            save = gallerySaver::savePhoto,
            prepareLayers = layerPictureMaker::prepare,
        )
    }

    /** Saves photos' watch activities as animated GIFs of their routes. Each GIF draws with a renderer of its own. */
    val routeGifExporter: RouteGifExporter by lazy {
        RouteGifExporter(
            decode = { uri, maxLongEdge, region -> photoDecoder.decode(uri.toUri(), maxLongEdge, region) },
            renderPhoto = { project, photo, width, height, mask ->
                PhotoRenderer(overlayRenderer()).renderPhoto(project, photo, width, height, mask)
            },
            overlayRenderer = ::overlayRenderer,
            readTrack = { project -> project.activity?.let { activityStore.track(project.id, it) } },
            save = gallerySaver::savePhoto,
            prepareLayers = layerPictureMaker::prepare,
        )
    }

    /** Watch activities linked to projects, kept in each project's folder. */
    val activityStore = ActivityStore(projectRepository::projectDir, Dispatchers.IO)

    /**
     * Garmin Connect, reached with the user's personal API key. The key is kept encrypted in the no-backup folder,
     * so it never leaves the phone.
     */
    val garminClient: GarminClient by lazy {
        GarminClient(AndroidGarminKeyStore(File(appContext.noBackupFilesDir, "garmin/api-key.bin")))
    }

    /** What the editors need to link watch activities. */
    val activityServices: ActivityServices by lazy {
        val reader = ActivityFileReader(appContext.contentResolver, Dispatchers.IO)
        ActivityServices(garminClient, activityStore, reader::read)
    }

    /** Exports run in WorkManager, which starts on first use. */
    val exportQueue: ExportQueue by lazy { WorkExportQueue(appContext) }

    val exportDependencies: ExportDependencies by lazy {
        val exporter = VideoExporter(appContext)
        ExportDependencies(
            loadProject = { id -> projectRepository.load(id) as? VideoProject },
            render = { project, plan, output, onProgress ->
                val track = project.activity?.let { activityStore.track(project.id, it) }
                // Read afresh for each export, and let go of after it.
                render(exporter, plan, overlayLayer(project, track), GifFiles(appContext), output, onProgress)
            },
            save = gallerySaver::saveVideo,
            workDir = workDir,
            freeSpaceBytes = { allocatableBytes(appContext, workDir) },
        )
    }

    private val workDir = File(appContext.cacheDir, "exports")

    /**
     * What's drawn over an exported video, or null when there's nothing. [track] is the linked activity's data. Video
     * and photo layers aren't drawn here: Media3's compositor lays them over the video first (see LayerCompositor).
     */
    private fun overlayLayer(project: VideoProject, track: ActivityTrack?): TimelineLayer? {
        val drawn = project.copy(overlays = project.overlays.filterNot { it is MediaOverlay })
        val timeline = OverlayTimeline(drawn, track)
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
    gifs: GifSource,
    output: File,
    onProgress: (Float) -> Unit,
) {
    try {
        exporter.export(CompositionFactory.create(plan, Purpose.EXPORT, overlays, gifs = gifs), plan, output, onProgress)
    } catch (e: ExportException) {
        throw ExportError(ExportErrors.failureFor(e), e)
    }
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> {
    error("No AppContainer provided")
}
