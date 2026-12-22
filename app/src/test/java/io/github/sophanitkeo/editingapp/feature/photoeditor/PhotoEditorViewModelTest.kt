package io.github.sophanitkeo.editingapp.feature.photoeditor

import android.graphics.Bitmap
import android.graphics.RectF
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.activity.TestFit
import io.github.sophanitkeo.editingapp.core.model.Adjustments
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.CropSpec
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FocusEffect
import io.github.sophanitkeo.editingapp.core.model.FocusMode
import io.github.sophanitkeo.editingapp.core.model.GifSettings
import io.github.sophanitkeo.editingapp.core.model.GifStyle
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.ImageShape
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.PhotoExportSettings
import io.github.sophanitkeo.editingapp.core.model.PhotoFormat
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.RouteOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStickerOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStyle
import io.github.sophanitkeo.editingapp.core.model.ScoreboardKind
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.photo.ImageLayers
import io.github.sophanitkeo.editingapp.core.photo.PhotoGeometry
import io.github.sophanitkeo.editingapp.core.photo.PhotoGif
import io.github.sophanitkeo.editingapp.core.photo.PhotoTemplate
import io.github.sophanitkeo.editingapp.core.photo.PhotoTemplates
import io.github.sophanitkeo.editingapp.core.photo.TemplateWords
import io.github.sophanitkeo.editingapp.core.store.ProjectStore
import io.github.sophanitkeo.editingapp.core.template.TextPreset
import io.github.sophanitkeo.editingapp.core.template.TextPresets
import io.github.sophanitkeo.editingapp.data.ActivityStore
import io.github.sophanitkeo.editingapp.data.ProbedMedia
import io.github.sophanitkeo.editingapp.data.ProjectFactory
import io.github.sophanitkeo.editingapp.data.ProjectRepository
import io.github.sophanitkeo.editingapp.export.SavedPhoto
import io.github.sophanitkeo.editingapp.feature.activity.ActivityPicker
import io.github.sophanitkeo.editingapp.feature.activity.ActivityServices
import io.github.sophanitkeo.editingapp.garmin.GarminActivity
import io.github.sophanitkeo.editingapp.garmin.GarminException
import io.github.sophanitkeo.editingapp.garmin.GarminProblem
import io.github.sophanitkeo.editingapp.garmin.GarminSource
import io.github.sophanitkeo.editingapp.photo.DecodedPhoto
import io.github.sophanitkeo.editingapp.photo.LayerMasks
import io.github.sophanitkeo.editingapp.photo.LayerPictures
import io.github.sophanitkeo.editingapp.photo.PhotoExportException
import io.github.sophanitkeo.editingapp.photo.PhotoExportFailure
import io.github.sophanitkeo.editingapp.photo.SubjectMask
import io.github.sophanitkeo.editingapp.photo.SubjectMasker
import io.github.sophanitkeo.editingapp.render.LayerPicture
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class PhotoEditorViewModelTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()
    private val saveScope = CoroutineScope(dispatcher + SupervisorJob())
    private val store = ViewModelStore()
    private lateinit var projects: ProjectRepository
    private var nextId = 0
    private val decoded = mutableListOf<Pair<String, Int>>()
    private val bitmap = Bitmap.createBitmap(8, 6, Bitmap.Config.ARGB_8888)

    /** Files that can't be opened: moved or deleted. */
    private val gone = mutableSetOf<String>()

    /** Files that open, but aren't photos this phone can read. */
    private val undecodable = mutableSetOf<String>()

    /** What the fake decoder reads from files other than the project's photo. */
    private val bitmaps = mutableMapOf<String, Bitmap>()

    /** What picked files are, for relinking. */
    private val probed = mutableMapOf<String, ProbedMedia>()

    /** Files the editor kept access to. */
    private val kept = mutableListOf<String>()

    /** A copy of the photo, which can be picked in its place. */
    private val copyUri = "content://media/photo-copy"
    private val copyBitmap = Bitmap.createBitmap(8, 6, Bitmap.Config.ARGB_8888)

    private fun image(uri: String, width: Int, height: Int) =
        ProbedMedia(uri, MediaKind.IMAGE, durationUs = 0, info = MediaInfo(width = width, height = height), recordedAtEpochMs = null)

    private val photo = PhotoProject(
        id = "p1",
        name = "Finish line",
        createdAtEpochMs = 1_000,
        updatedAtEpochMs = 1_000,
        sport = Sport.RUNNING,
        sourceUri = "content://media/photo",
        sourceWidth = 4000,
        sourceHeight = 3000,
    )
    private val words = TemplateWords("City 10K", "Morning run", "Your name", "No days off", "You", "Opponent")

    /** Marks an overlay as placed by the editor, so tests can tell. */
    private val marked = Transform(centerX = 0.5f, centerY = 0.5f, scale = 0.9f)
    private val placed = mutableListOf<String>()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        projects = ProjectRepository(ProjectStore(File(tmp.root, "projects")), dispatcher)
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
        saveScope.cancel()
    }

    private suspend fun TestScope.editor(
        saved: PhotoProject? = photo,
        units: UnitSystem = UnitSystem.METRIC,
        masker: SubjectMasker = SubjectMasker { SubjectMask.Unsupported },
        exportPhoto: suspend (PhotoProject, Bitmap?) -> SavedPhoto = { project, mask ->
            exported += project to mask
            savedPhoto
        },
        activities: ActivityServices? = null,
        exportGif: suspend (PhotoProject, Bitmap?, UnitSystem, (Int, Int) -> Unit) -> SavedPhoto = { project, mask, gifUnits, _ ->
            gifs += Triple(project, mask, gifUnits)
            savedGif
        },
        layerMasker: SubjectMasker = SubjectMasker { SubjectMask.Unsupported },
        makeLayerPicture: (suspend (ImageOverlay, Int) -> LayerPicture?)? = null,
    ): PhotoEditorViewModel {
        if (saved != null) projects.save(saved)
        val factory = viewModelFactory {
            initializer {
                PhotoEditorViewModel(
                    projectId = "p1",
                    projects = projects,
                    factory = ProjectFactory(newId = { "id${nextId++}" }, now = { 2_000L }),
                    decode = { uri, maxLongEdge ->
                        decoded += uri to maxLongEdge
                        if (uri in gone || uri in undecodable) null else DecodedPhoto(bitmaps[uri] ?: bitmap, NormalizedRect.FULL)
                    },
                    probe = { uri -> probed[uri.toString()]?.takeUnless { it.uri in gone } },
                    keepAccess = { kept += it.toString() },
                    canRead = { it !in gone },
                    saveScope = saveScope,
                    placeNew = { _, overlay ->
                        placed += overlay.id
                        overlay.withTransform(marked)
                    },
                    statsUnits = { units },
                    templateWords = { words },
                    masker = masker,
                    workDispatcher = dispatcher,
                    // Each look at a layer's photo reads it afresh, as the decoder does: it's let go after.
                    layerMasks = LayerMasks(
                        layerMasker,
                        decode = { uri, _ -> if (uri in gone) null else DecodedPhoto(createBitmap(40, 30), NormalizedRect.FULL) },
                        io = dispatcher,
                    ),
                    makeLayerPicture = makeLayerPicture,
                    exportPhoto = exportPhoto,
                    exportGif = exportGif,
                    now = { 5_000L },
                    activities = activities,
                )
            }
        }
        val viewModel = ViewModelProvider.create(store, factory)[PhotoEditorViewModel::class]
        advanceUntilIdle()
        return viewModel
    }

    private val PhotoEditorViewModel.project: PhotoProject get() = uiState.value.project!!

    private val PhotoEditorViewModel.subject: SubjectStatus get() = uiState.value.subject

    private val PhotoEditorViewModel.shown: PhotoPreviewState.Ready get() = preview.value as PhotoPreviewState.Ready

    /** Where the fake segmenter finds the athlete. */
    private val athlete = Bitmap.createBitmap(8, 6, Bitmap.Config.ALPHA_8).apply { eraseColor(0xFF000000.toInt()) }

    /** What was exported, with the athlete's mask it was given. */
    private val exported = mutableListOf<Pair<PhotoProject, Bitmap?>>()
    private val savedPhoto = SavedPhoto("content://media/external/images/media/7", "Finish line.jpg", "image/jpeg")

    /** The GIFs made, with the athlete's mask and the units they were given. */
    private val gifs = mutableListOf<Triple<PhotoProject, Bitmap?, UnitSystem>>()
    private val savedGif = SavedPhoto("content://media/external/images/media/8", "Finish line.gif", "image/gif")

    private val PhotoEditorViewModel.exportStatus: PhotoExportStatus get() = exportState.value.status

    /** The photos the fake segmenter was given. */
    private val looked = mutableListOf<Bitmap>()

    /** A segmenter that answers with [answers] in turn, the last one from then on. */
    private fun segmenter(vararg answers: SubjectMask): SubjectMasker {
        val left = ArrayDeque(answers.toList())
        return SubjectMasker { photo ->
            looked += photo
            if (left.size > 1) left.removeFirst() else left.first()
        }
    }

    private val PhotoEditorViewModel.overlays: List<OverlayItem> get() = project.overlays

    /** [template] as it lays out on [project], with IDs starting from [firstId]. */
    private fun layout(template: PhotoTemplate, project: PhotoProject, firstId: Int): List<OverlayItem> {
        var id = firstId
        return PhotoTemplates.overlays(
            template,
            project.sport,
            PhotoGeometry.shownAspect(project),
            UnitSystem.METRIC,
            words,
        ) { "id${id++}" }
    }

    @Test
    fun `loads the project and reads the photo at about screen size`() = runTest(dispatcher) {
        val vm = editor()

        val state = vm.uiState.value
        assertFalse(state.loading)
        assertEquals(photo, state.project)
        assertFalse(state.canUndo)
        assertEquals(listOf("content://media/photo" to PhotoEditorViewModel.PREVIEW_LONG_EDGE), decoded)
        assertSame(bitmap, (vm.preview.value as PhotoPreviewState.Ready).photo.bitmap)
    }

    @Test
    fun `a missing project or an unreadable photo says so`() = runTest(dispatcher) {
        val missing = editor(saved = null)
        assertTrue(missing.uiState.value.missing)
        assertEquals(PhotoPreviewState.Failed(missing = true), missing.preview.value)
        store.clear()

        gone += photo.sourceUri
        val unreadable = editor()
        assertEquals(photo, unreadable.uiState.value.project)
        assertEquals(PhotoPreviewState.Failed(missing = true), unreadable.preview.value)
        store.clear()

        // The file is there, but this phone can't read it.
        gone.clear()
        undecodable += photo.sourceUri
        assertEquals(PhotoPreviewState.Failed(missing = false), editor().preview.value)
    }

    @Test
    fun `a missing photo can be picked again, keeping every edit through undo and redo`() = runTest(dispatcher) {
        gone += photo.sourceUri
        val looked = photo.copy(look = Look(filter = FilterId.VIVID))
        val vm = editor(saved = looked)
        vm.rotate()
        probed[copyUri] = image(copyUri, 2000, 1500)
        bitmaps[copyUri] = copyBitmap

        vm.relink(Uri.parse(copyUri))
        assertTrue(vm.uiState.value.relinking)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.relinking)
        assertSame(copyBitmap, vm.shown.photo.bitmap)
        val relinked = looked.copy(sourceUri = copyUri, sourceWidth = 2000, sourceHeight = 1500)
        assertEquals(relinked.copy(rotationQuarterTurns = 1, crop = vm.project.crop), vm.project)
        assertEquals(listOf(copyUri), kept)
        // Undo doesn't bring back the file that's gone.
        vm.undo()
        assertEquals(relinked, vm.project)
        vm.redo()
        assertEquals(1, vm.project.rotationQuarterTurns)
        assertEquals(copyUri, vm.project.sourceUri)
        advanceUntilIdle()
        assertEquals(copyUri, (projects.load("p1") as PhotoProject).sourceUri)
    }

    @Test
    fun `on a photo of another shape, the crop starts again and templates are laid out again`() = runTest(dispatcher) {
        gone += photo.sourceUri
        val vm = editor()
        vm.applyTemplate(PhotoTemplate.RACE_RESULT)
        probed[copyUri] = image(copyUri, 3000, 4500)

        vm.relink(Uri.parse(copyUri))
        advanceUntilIdle()

        assertEquals(CropSpec(), vm.project.crop)
        assertEquals(2f / 3f, PhotoGeometry.shownAspect(vm.project), 1e-4f)
        assertEquals(layout(PhotoTemplate.RACE_RESULT, vm.project, firstId = 0), vm.overlays)
        assertEquals(PhotoTemplate.RACE_RESULT, vm.uiState.value.template)
    }

    @Test
    fun `a file that isn't a photo this phone can read can't take its place`() = runTest(dispatcher) {
        gone += photo.sourceUri
        val vm = editor()
        val video = "content://media/video"
        probed[video] = ProbedMedia(video, MediaKind.VIDEO, 5_000_000, MediaInfo(width = 1920, height = 1080), null)
        probed["content://media/raw"] = image("content://media/raw", 4000, 3000)
        undecodable += "content://media/raw"

        for (uri in listOf(video, "content://media/raw", "content://media/unknown")) {
            vm.relink(Uri.parse(uri))
            advanceUntilIdle()
            assertEquals(PhotoMessage.RelinkFailed, vm.messageFlow.first())
        }

        assertEquals(photo, vm.project)
        assertFalse(vm.uiState.value.canUndo)
        assertEquals(PhotoPreviewState.Failed(missing = true), vm.preview.value)
        assertFalse(vm.uiState.value.relinking)
        assertTrue(kept.isEmpty())
    }

    @Test
    fun `a photo that goes missing while the app is away says so, and shows again once it's back`() = runTest(dispatcher) {
        val vm = editor()

        vm.checkPhoto()
        advanceUntilIdle()
        assertSame(bitmap, vm.shown.photo.bitmap)

        gone += photo.sourceUri
        vm.checkPhoto()
        advanceUntilIdle()
        assertEquals(PhotoPreviewState.Failed(missing = true), vm.preview.value)

        gone.clear()
        vm.checkPhoto()
        advanceUntilIdle()
        assertSame(bitmap, vm.shown.photo.bitmap)
    }

    @Test
    fun `the athlete is looked for again in a relinked photo`() = runTest(dispatcher) {
        val vm = editor(
            saved = photo.copy(focus = FocusEffect(FocusMode.SPOTLIGHT)),
            masker = segmenter(SubjectMask.Found(athlete)),
        )
        assertEquals(listOf(bitmap), looked)
        gone += photo.sourceUri
        vm.checkPhoto()
        advanceUntilIdle()
        probed[copyUri] = image(copyUri, 4000, 3000)
        bitmaps[copyUri] = copyBitmap

        vm.relink(Uri.parse(copyUri))
        advanceUntilIdle()

        assertEquals(listOf(bitmap, copyBitmap), looked)
        assertEquals(SubjectStatus.FOUND, vm.subject)
        assertSame(copyBitmap, vm.shown.photo.bitmap)
        assertNotNull(vm.shown.focused)
    }

    @Test
    fun `an export that finds the photo gone shows it missing`() = runTest(dispatcher) {
        val vm = editor(exportPhoto = { _, _ -> throw PhotoExportException(PhotoExportFailure.UNREADABLE) })
        gone += photo.sourceUri

        vm.openExport()
        vm.startExport()
        advanceUntilIdle()

        assertEquals(PhotoExportStatus.Failed(PhotoExportFailure.UNREADABLE), vm.exportStatus)
        assertEquals(PhotoPreviewState.Failed(missing = true), vm.preview.value)
    }

    @Test
    fun `turning, mirroring and the crop's shape are undoable steps`() = runTest(dispatcher) {
        val vm = editor()

        vm.rotate()
        assertEquals(1, vm.project.rotationQuarterTurns)
        vm.flip()
        assertTrue(vm.project.flipHorizontal)
        vm.setCropAspect(CropAspect.RATIO_1_1)
        assertEquals(CropAspect.RATIO_1_1, vm.project.crop.aspect)
        // Turned, the photo is 3000 wide by 4000 tall: a square crop is its full width.
        assertEquals(1f, PhotoGeometry.shownAspect(vm.project), 1e-4f)

        repeat(3) { vm.undo() }
        assertEquals(photo, vm.project)
        assertFalse(vm.uiState.value.canUndo)
        vm.redo()
        assertEquals(1, vm.project.rotationQuarterTurns)

        vm.resetGeometry()
        assertEquals(photo, vm.project)
        vm.undo()
        assertEquals(1, vm.project.rotationQuarterTurns)
    }

    @Test
    fun `dragging the crop box is one undo step`() = runTest(dispatcher) {
        val vm = editor()

        vm.changeCrop(NormalizedRect(0.125f, 0.125f, 0.875f, 0.875f))
        vm.changeCrop(NormalizedRect(0.25f, 0.125f, 0.875f, 0.75f))
        assertEquals(NormalizedRect(0.25f, 0.125f, 0.875f, 0.75f), vm.project.crop.rect)
        // Undo waits for the finger to lift.
        assertFalse(vm.uiState.value.canUndo)
        vm.finishContinuousEdit()
        assertTrue(vm.uiState.value.canUndo)

        vm.undo()
        assertEquals(NormalizedRect.FULL, vm.project.crop.rect)
        assertFalse(vm.uiState.value.canUndo)
    }

    @Test
    fun `overlays move back onto a photo that changes shape`() = runTest(dispatcher) {
        val vm = editor()
        vm.addText("Sub 40!")
        val text = vm.overlays.single()
        placed.clear()
        vm.transformOverlay(text.id, Transform(centerX = 0.9f, centerY = 0.1f))
        vm.finishContinuousEdit()

        // Mirroring keeps the shape: nothing moves.
        vm.flip()
        assertTrue(placed.isEmpty())
        assertEquals(Transform(centerX = 0.9f, centerY = 0.1f), vm.overlays.single().transform)

        // A tall crop is a new shape.
        vm.setCropAspect(CropAspect.RATIO_9_16)
        assertEquals(listOf(text.id), placed)
        assertEquals(marked, vm.overlays.single().transform)

        // A crop dragged out starts again from where the overlays were when the finger went down.
        placed.clear()
        vm.undo()
        vm.changeCrop(NormalizedRect(0f, 0f, 0.5f, 1f))
        vm.changeCrop(NormalizedRect(0f, 0f, 0.6f, 1f))
        vm.finishContinuousEdit()
        assertEquals(listOf(text.id, text.id), placed)
    }

    @Test
    fun `new overlays are placed on the photo and selected`() = runTest(dispatcher) {
        val vm = editor(units = UnitSystem.IMPERIAL)

        vm.addText("  ")
        assertTrue(vm.overlays.isEmpty())

        vm.addText(" PB! ")
        val text = vm.overlays.single() as TextOverlay
        assertEquals("PB!", text.text)
        assertEquals(marked, text.transform)
        assertEquals(text.id, vm.uiState.value.selectedOverlayId)

        vm.addStats()
        assertEquals(UnitSystem.IMPERIAL, (vm.overlays.last() as StatsOverlay).units)
        // A running photo's board is a points total.
        vm.addScoreboard()
        val board = vm.overlays.last() as ScoreboardOverlay
        assertEquals(ScoreboardKind.POINTS, board.config.kind)
        vm.addBadge(Badge.PB)
        vm.addSticker(SportIcon.RUN)
        assertEquals(5, vm.overlays.size)

        vm.selectOverlay(board.id)
        vm.deleteSelectedOverlay()
        assertNull(vm.uiState.value.selectedOverlayId)
        assertEquals(4, vm.overlays.size)
        vm.undo()
        assertEquals(5, vm.overlays.size)
    }

    @Test
    fun `moving an overlay with a finger is one undo step`() = runTest(dispatcher) {
        val vm = editor()
        vm.addBadge(Badge.WIN)
        val id = vm.overlays.single().id

        vm.transformOverlay(id, Transform(centerX = 0.3f, centerY = 0.4f))
        vm.transformOverlay(id, Transform(centerX = 0.2f, centerY = 0.5f, scale = 9f))
        vm.finishContinuousEdit()
        // Kept to the scale limits.
        assertEquals(Transform(centerX = 0.2f, centerY = 0.5f, scale = 5f), vm.overlays.single().transform)

        vm.undo()
        assertEquals(marked, vm.overlays.single().transform)
    }

    @Test
    fun `a look from a slider is one undo step, and a tap another`() = runTest(dispatcher) {
        val vm = editor()

        vm.changeLook(Look(adjustments = Adjustments(warmth = 0.1f)))
        vm.changeLook(Look(adjustments = Adjustments(warmth = 0.4f)))
        vm.finishContinuousEdit()
        vm.pickLook(Look(filter = FilterId.GOLDEN_HOUR, adjustments = Adjustments(warmth = 0.4f)))

        assertEquals(FilterId.GOLDEN_HOUR, vm.project.look.filter)
        vm.undo()
        assertEquals(Look(adjustments = Adjustments(warmth = 0.4f)), vm.project.look)
        vm.undo()
        assertEquals(Look(), vm.project.look)
    }

    @Test
    fun `a template takes the place of the last one's untouched parts, and goes away when tapped again`() = runTest(dispatcher) {
        val vm = editor()

        vm.applyTemplate(PhotoTemplate.RACE_RESULT)
        assertEquals(layout(PhotoTemplate.RACE_RESULT, photo, firstId = 0), vm.overlays)
        assertEquals(PhotoTemplate.RACE_RESULT, vm.uiState.value.template)
        // Templates are laid out as they are, not moved by the editor.
        assertTrue(placed.isEmpty())

        // The finish time is made the athlete's own; the rest is left as it was.
        val time = vm.overlays[1] as StatsOverlay
        val ownTime = time.copy(title = "Berlin Marathon")
        vm.updateOverlay(ownTime)

        vm.applyTemplate(PhotoTemplate.ACTIVITY_STATS)
        assertEquals(listOf(ownTime) + layout(PhotoTemplate.ACTIVITY_STATS, photo, firstId = 3), vm.overlays)
        assertEquals(PhotoTemplate.ACTIVITY_STATS, vm.uiState.value.template)

        vm.applyTemplate(PhotoTemplate.ACTIVITY_STATS)
        assertEquals(listOf(ownTime), vm.overlays)
        assertNull(vm.uiState.value.template)

        vm.undo()
        assertEquals(3, vm.overlays.size)
        assertEquals(PhotoTemplate.ACTIVITY_STATS, vm.uiState.value.template)
    }

    @Test
    fun `a ready-made text style changes how a text looks in one step, and doesn't move it`() = runTest(dispatcher) {
        val vm = editor()
        vm.addText("FINISHER")
        val plain = vm.overlays.single() as TextOverlay

        vm.pickTextStyle(TextPreset.GOLD)

        val gold = vm.overlays.single() as TextOverlay
        assertEquals(TextPreset.GOLD, TextPresets.presetOf(gold, animated = false))
        assertEquals(plain, gold.copy(style = plain.style))
        vm.undo()
        assertEquals(plain, vm.overlays.single())
        vm.selectOverlay(null)
        vm.pickTextStyle(TextPreset.GOLD)
        assertEquals(plain, vm.overlays.single())
    }

    @Test
    fun `after an undo, the template brought back still makes way for the next`() = runTest(dispatcher) {
        val vm = editor()
        vm.applyTemplate(PhotoTemplate.RACE_RESULT)
        vm.applyTemplate(PhotoTemplate.ATHLETE_SPOTLIGHT)
        vm.undo()
        assertEquals(PhotoTemplate.RACE_RESULT, vm.uiState.value.template)

        vm.applyTemplate(PhotoTemplate.MATCH_RESULT)

        assertEquals(layout(PhotoTemplate.MATCH_RESULT, photo, firstId = 6), vm.overlays)
    }

    @Test
    fun `a template is laid out again when the photo changes shape`() = runTest(dispatcher) {
        val vm = editor()
        vm.applyTemplate(PhotoTemplate.ATHLETE_SPOTLIGHT)
        vm.addBadge(Badge.FINISH)
        placed.clear()

        vm.setCropAspect(CropAspect.RATIO_9_16)

        val tall = vm.project
        assertEquals(9f / 16f, PhotoGeometry.shownAspect(tall), 1e-3f)
        assertEquals(layout(PhotoTemplate.ATHLETE_SPOTLIGHT, tall, firstId = 0), tall.overlays.take(3))
        assertNotEquals(layout(PhotoTemplate.ATHLETE_SPOTLIGHT, photo, firstId = 0), tall.overlays.take(3))
        // Only the badge, which no template laid out, was placed by the editor.
        assertEquals(listOf("id3"), placed)
        assertEquals(PhotoTemplate.ATHLETE_SPOTLIGHT, vm.uiState.value.template)
    }

    @Test
    fun `panels and overlays take turns`() = runTest(dispatcher) {
        val vm = editor()
        vm.addText("Go")
        val id = vm.overlays.single().id

        vm.openPanel(PhotoPanel.CROP)
        assertEquals(PhotoPanel.CROP, vm.uiState.value.panel)
        assertNull(vm.uiState.value.selectedOverlayId)
        // Overlays can't be picked while the photo is cropped.
        vm.selectOverlay(id)
        assertNull(vm.uiState.value.selectedOverlayId)

        vm.openPanel(PhotoPanel.TEMPLATES)
        vm.selectOverlay(id)
        assertEquals(id, vm.uiState.value.selectedOverlayId)
        assertNull(vm.uiState.value.panel)

        vm.openPanel(PhotoPanel.LOOK)
        vm.closePanel()
        assertNull(vm.uiState.value.panel)
    }

    @Test
    fun `layers are drawn in another order, hidden and locked, each an undo step`() = runTest(dispatcher) {
        val vm = editor()
        vm.addText("Bottom")
        vm.addText("Top")
        val (bottom, top) = vm.overlays.map { it.id }

        vm.openLayers()
        assertEquals(PhotoPanel.LAYERS, vm.uiState.value.panel)
        assertNull(vm.uiState.value.selectedOverlayId)

        vm.reorderLayer(bottom, 1)
        assertEquals(listOf(top, bottom), vm.overlays.map { it.id })
        vm.undo()
        assertEquals(listOf(bottom, top), vm.overlays.map { it.id })
        vm.redo()
        assertEquals(listOf(top, bottom), vm.overlays.map { it.id })

        // A hidden layer can't be picked, and stops being edited.
        vm.selectOverlay(top)
        vm.setLayerHidden(top, true)
        assertEquals(setOf(top), vm.project.hiddenOverlayIds)
        assertNull(vm.uiState.value.selectedOverlayId)
        vm.selectOverlay(top)
        assertNull(vm.uiState.value.selectedOverlayId)
        vm.setLayerHidden(top, false)
        vm.selectOverlay(top)
        assertEquals(top, vm.uiState.value.selectedOverlayId)

        // A locked layer stays where it is, but can still be changed in its panel.
        vm.setLayerLocked(top, true)
        val before = vm.overlays.first { it.id == top }.transform
        vm.transformOverlay(top, Transform(centerX = 0.1f, centerY = 0.1f))
        assertEquals(before, vm.overlays.first { it.id == top }.transform)
        vm.undo()
        assertTrue(vm.project.lockedOverlayIds.isEmpty())
        vm.transformOverlay(top, Transform(centerX = 0.1f, centerY = 0.1f))
        assertEquals(0.1f, vm.overlays.first { it.id == top }.transform.centerX)
    }

    // ---- Photo layers ---------------------------------------------------------------------------

    /** Adds the photo at [uri], [width]×[height], as a layer, which is selected. */
    private fun TestScope.addLayer(vm: PhotoEditorViewModel, uri: String, width: Int = 3000, height: Int = 2000): ImageOverlay {
        probed[uri] = image(uri, width, height)
        vm.addPhotos(listOf(Uri.parse(uri)))
        advanceUntilIdle()
        return vm.overlays.last() as ImageOverlay
    }

    private val PhotoEditorViewModel.topLayer: ImageOverlay get() = overlays.last() as ImageOverlay

    @Test
    fun `photos picked are added on top as layers, in one undo step, the top one selected`() = runTest(dispatcher) {
        val vm = editor()
        vm.addText("Under")
        val wide = "content://media/wide"
        val tall = "content://media/tall"
        val clip = "content://media/clip"
        probed[wide] = image(wide, 3000, 2000)
        probed[tall] = image(tall, 1000, 1500)
        probed[clip] = ProbedMedia(clip, MediaKind.VIDEO, 5_000_000, MediaInfo(width = 1920, height = 1080), null)

        vm.addPhotos(listOf(wide, clip, tall, "content://media/unknown").map(Uri::parse))
        assertTrue(vm.uiState.value.addingPhotos)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.addingPhotos)
        // Two of the four aren't photos this phone can read: a message says so.
        assertEquals(PhotoMessage.PhotosSkipped(2), vm.messageFlow.first())
        val layers = vm.overlays.drop(1).map { it as ImageOverlay }
        assertEquals(listOf(wide, tall), layers.map { it.sourceUri })
        assertEquals(listOf(3000 to 2000, 1000 to 1500), layers.map { it.sourceWidth to it.sourceHeight })
        assertEquals(listOf(wide, tall), kept)
        // Each is placed on the photo, and the top one is selected, to edit.
        assertTrue(placed.containsAll(layers.map { it.id }))
        assertEquals(layers.last().id, vm.uiState.value.selectedOverlayId)
        // All in one step.
        vm.undo()
        assertEquals(listOf("Under"), vm.overlays.map { (it as TextOverlay).text })
        vm.redo()
        assertEquals(layers, vm.overlays.drop(1))

        // Nothing readable: nothing added.
        vm.addPhotos(listOf(Uri.parse(clip)))
        advanceUntilIdle()
        assertEquals(PhotoMessage.PhotosSkipped(1), vm.messageFlow.first())
        assertEquals(3, vm.overlays.size)
    }

    @Test
    fun `the person is cut out of a photo layer once found, in one undo step, and it can be whole again`() = runTest(dispatcher) {
        val runner = SamplePhoto.runnerMask(40, 30)
        val vm = editor(layerMasker = segmenter(SubjectMask.NotReady, SubjectMask.Found(runner)))
        val layer = addLayer(vm, "content://media/runner")
        assertTrue(looked.isEmpty())

        vm.setLayerCutOut(true)
        runCurrent()
        // Google Play services is getting ready: the editor looks again in a moment.
        assertEquals(LayerCutOut(layer.id, SubjectStatus.PREPARING), vm.uiState.value.cutOut)
        assertEquals(layer, vm.topLayer)
        advanceUntilIdle()

        assertEquals(LayerCutOut(layer.id, SubjectStatus.FOUND), vm.uiState.value.cutOut)
        assertEquals(2, looked.size)
        val bounds = checkNotNull(LayerPictures.personBounds(runner))
        assertEquals(ImageLayers.setCutOut(layer, bounds), vm.topLayer)
        vm.undo()
        assertEquals(layer, vm.topLayer)
        vm.redo()
        assertTrue(vm.topLayer.cutOut)

        // The whole photo again, another step; cutting it out again needs no new look: the person is kept.
        vm.setLayerCutOut(false)
        assertEquals(layer, vm.topLayer)
        assertNull(vm.uiState.value.cutOut)
        vm.setLayerCutOut(true)
        advanceUntilIdle()
        assertTrue(vm.topLayer.cutOut)
        assertEquals(2, looked.size)
    }

    @Test
    fun `a photo layer without a person, or that can't be looked at, keeps the whole photo`() = runTest(dispatcher) {
        val vm = editor(layerMasker = segmenter(SubjectMask.NoSubject, SubjectMask.Failed))
        val layer = addLayer(vm, "content://media/sunset")

        vm.setLayerCutOut(true)
        advanceUntilIdle()

        assertEquals(LayerCutOut(layer.id, SubjectStatus.NO_SUBJECT), vm.uiState.value.cutOut)
        assertEquals(layer, vm.topLayer)
        // Trying again looks again.
        vm.setLayerCutOut(true)
        advanceUntilIdle()
        assertEquals(LayerCutOut(layer.id, SubjectStatus.FAILED), vm.uiState.value.cutOut)
        assertEquals(2, looked.size)
        assertEquals(layer, vm.topLayer)
        // Adding the photo was the only step.
        vm.undo()
        assertTrue(vm.overlays.isEmpty())
        assertFalse(vm.uiState.value.canUndo)
    }

    @Test
    fun `a photo layer is cropped on its whole photo, each change an undo step`() = runTest(dispatcher) {
        val vm = editor()
        val uri = "content://media/wide"
        bitmaps[uri] = copyBitmap
        val layer = addLayer(vm, uri, 3000, 2000)

        vm.openLayerCrop()
        assertEquals(PhotoPanel.LAYER_CROP, vm.uiState.value.panel)
        assertEquals(layer.id, vm.uiState.value.selectedOverlayId)
        advanceUntilIdle()
        assertSame(copyBitmap, (vm.layerCropPhoto.value as PhotoPreviewState.Ready).photo.bitmap)
        assertEquals(uri to PhotoEditorViewModel.LAYER_CROP_LONG_EDGE, decoded.last())

        vm.setLayerCropAspect(CropAspect.RATIO_1_1)
        val square = ImageLayers.setCropAspect(layer, CropAspect.RATIO_1_1)
        assertEquals(square, vm.topLayer)

        // Dragging the box is one step.
        vm.changeLayerCrop(NormalizedRect(0f, 0f, 0.5f, 0.75f))
        vm.changeLayerCrop(NormalizedRect(0.1f, 0f, 0.6f, 0.75f))
        vm.finishContinuousEdit()
        assertEquals(NormalizedRect(0.1f, 0f, 0.6f, 0.75f), vm.topLayer.crop.rect)
        vm.undo()
        assertEquals(square, vm.topLayer)

        vm.resetLayerCrop()
        assertEquals(ImageLayers.resetCrop(square), vm.topLayer)

        // Picking nothing closes the crop, and lets its photo go.
        vm.selectOverlay(null)
        assertNull(vm.uiState.value.panel)
        assertEquals(PhotoPreviewState.Loading, vm.layerCropPhoto.value)
        // Undoing the layer away closes it too.
        vm.selectOverlay(layer.id)
        vm.openLayerCrop()
        advanceUntilIdle()
        repeat(3) { vm.undo() }
        assertTrue(vm.overlays.isEmpty())
        assertNull(vm.uiState.value.panel)
        assertEquals(PhotoPreviewState.Loading, vm.layerCropPhoto.value)
    }

    @Test
    fun `a layer's photo can be replaced, keeping its place and frame`() = runTest(dispatcher) {
        val vm = editor()
        val layer = addLayer(vm, "content://media/first", 3000, 2000)
        vm.updateOverlay(ImageLayers.setShape(layer.copy(border = 0.05f), ImageShape.ROUNDED))
        val framed = vm.topLayer
        val second = "content://media/second"
        probed[second] = image(second, 2000, 3000)

        vm.replaceLayerPhoto(Uri.parse(second))
        advanceUntilIdle()

        assertEquals(ImageLayers.replace(framed, second, 2000, 3000), vm.topLayer)
        assertEquals(framed.transform, vm.topLayer.transform)
        assertEquals(ImageShape.ROUNDED, vm.topLayer.shape)
        assertEquals(listOf("content://media/first", second), kept)
        vm.undo()
        assertEquals(framed, vm.topLayer)

        // A file that isn't a photo can't take its place.
        vm.replaceLayerPhoto(Uri.parse("content://media/unknown"))
        advanceUntilIdle()
        assertEquals(PhotoMessage.RelinkFailed, vm.messageFlow.first())
        assertEquals(framed, vm.topLayer)
    }

    @Test
    fun `photo layers whose photos can't be read are told of together, once, and tried again as the app comes back`() =
        runTest(dispatcher) {
            val uris = listOf("content://media/a", "content://media/b", "content://media/c")
            val layers = uris.mapIndexed { i, uri -> ImageLayers.create("layer$i", uri, 3000, 2000, i, uris.size) }
            // Two of the photos were deleted since the project was last open.
            gone += uris.take(2)
            val made = mutableListOf<String>()
            val vm = editor(
                saved = photo.copy(overlays = layers),
                makeLayerPicture = { layer, _ ->
                    made += layer.sourceUri
                    if (layer.sourceUri in gone) null else LayerPicture(createBitmap(20, 10), RectF(0f, 0f, 20f, 10f))
                },
            )

            assertEquals(setOf("layer0", "layer1"), vm.layerPictures.unreadable.value)
            assertNotNull(vm.layerPictures.picture(vm.topLayer))
            assertEquals(PhotoMessage.LayersUnreadable(2), vm.messageFlow.first())
            // Edits don't say it again, nor try the photos again.
            vm.transformOverlay("layer0", Transform(centerX = 0.3f, centerY = 0.3f))
            vm.finishContinuousEdit()
            advanceUntilIdle()
            assertEquals(3, made.size)

            // Back from the gallery, one of them is there again.
            gone.remove(uris[0])
            vm.checkPhoto()
            advanceUntilIdle()
            assertEquals(setOf("layer1"), vm.layerPictures.unreadable.value)
            assertNotNull(vm.layerPictures.picture(vm.overlays[0] as ImageOverlay))
            assertEquals(5, made.size)

            // Another one was deleted while the app was away: it's told of, and shows only where it goes, as it would
            // in the saved photo.
            gone += uris[2]
            vm.checkPhoto()
            advanceUntilIdle()
            assertEquals(setOf("layer1", "layer2"), vm.layerPictures.unreadable.value)
            assertNull(vm.layerPictures.picture(vm.topLayer))
            assertEquals(PhotoMessage.LayersUnreadable(1), vm.messageFlow.first())
        }

    @Test
    fun `changes are saved after a pause and when the editor closes`() = runTest(dispatcher) {
        val vm = editor()

        vm.rotate()
        advanceTimeBy(PhotoEditorViewModel.SAVE_DELAY_MS / 2)
        assertEquals(0, (projects.load("p1") as PhotoProject).rotationQuarterTurns)
        advanceUntilIdle()
        val saved = projects.load("p1") as PhotoProject
        assertEquals(1, saved.rotationQuarterTurns)
        assertEquals(5_000L, saved.updatedAtEpochMs)

        vm.flip()
        store.clear()
        advanceUntilIdle()
        assertTrue((projects.load("p1") as PhotoProject).flipHorizontal)
    }

    // ---- Focus ----------------------------------------------------------------------------------

    @Test
    fun `the athlete is looked for once, when the focus panel first opens`() = runTest(dispatcher) {
        val vm = editor(masker = segmenter(SubjectMask.Found(athlete)))
        // Looking takes a moment: it waits until focus is needed.
        assertEquals(SubjectStatus.NOT_LOOKED, vm.subject)
        assertTrue(looked.isEmpty())

        vm.openPanel(PhotoPanel.FOCUS)
        advanceUntilIdle()
        assertEquals(SubjectStatus.FOUND, vm.subject)
        assertEquals(listOf(bitmap), looked)
        assertSame(athlete, vm.mask)

        vm.closePanel()
        vm.openPanel(PhotoPanel.FOCUS)
        advanceUntilIdle()
        assertEquals(1, looked.size)
    }

    @Test
    fun `focus effects wait for the athlete, and the preview shows them`() = runTest(dispatcher) {
        val vm = editor(masker = segmenter(SubjectMask.Found(athlete)))
        vm.setFocusMode(FocusMode.BLUR_BACKGROUND)
        assertEquals(FocusEffect(), vm.project.focus)

        vm.openPanel(PhotoPanel.FOCUS)
        advanceUntilIdle()
        vm.setFocusMode(FocusMode.BLUR_BACKGROUND)
        advanceUntilIdle()
        assertEquals(FocusMode.BLUR_BACKGROUND, vm.project.focus.mode)
        assertSame(bitmap, vm.shown.photo.bitmap)
        val focused = checkNotNull(vm.shown.focused)
        assertNotSame(bitmap, focused.bitmap)
        assertSame(focused, vm.shown.edited)

        // A slider's gesture is one undo step.
        vm.changeFocusStrength(0.3f)
        vm.changeFocusStrength(0.9f)
        vm.finishContinuousEdit()
        advanceUntilIdle()
        assertEquals(0.9f, vm.project.focus.strength)
        vm.undo()
        assertEquals(FocusEffect(FocusMode.BLUR_BACKGROUND), vm.project.focus)
        vm.undo()
        advanceUntilIdle()
        assertEquals(FocusEffect(), vm.project.focus)
        assertNull(vm.shown.focused)
        assertSame(bitmap, vm.shown.edited.bitmap)
    }

    @Test
    fun `a photo saved with focus looks for the athlete as it opens`() = runTest(dispatcher) {
        val vm = editor(
            saved = photo.copy(focus = FocusEffect(FocusMode.SPOTLIGHT)),
            masker = segmenter(SubjectMask.Found(athlete)),
        )
        assertEquals(SubjectStatus.FOUND, vm.subject)
        assertEquals(1, looked.size)
        assertNotNull(vm.shown.focused)
    }

    @Test
    fun `while Google Play services gets ready, the editor looks again`() = runTest(dispatcher) {
        val vm = editor(masker = segmenter(SubjectMask.NotReady, SubjectMask.NotReady, SubjectMask.Found(athlete)))
        vm.openPanel(PhotoPanel.FOCUS)
        runCurrent()
        assertEquals(SubjectStatus.PREPARING, vm.subject)
        assertEquals(1, looked.size)
        // Asking again meanwhile doesn't start another search.
        vm.findSubject()
        advanceTimeBy(PhotoEditorViewModel.MODEL_RETRY_MS)
        runCurrent()
        assertEquals(2, looked.size)

        advanceUntilIdle()
        assertEquals(SubjectStatus.FOUND, vm.subject)
        assertEquals(3, looked.size)
    }

    @Test
    fun `still not ready after a while, it can be tried again`() = runTest(dispatcher) {
        var ready = false
        val vm = editor(
            masker = SubjectMasker { photo ->
                looked += photo
                if (ready) SubjectMask.Found(athlete) else SubjectMask.NotReady
            },
        )
        vm.openPanel(PhotoPanel.FOCUS)
        advanceUntilIdle()
        assertEquals(SubjectStatus.NOT_READY, vm.subject)
        assertEquals(PhotoEditorViewModel.MODEL_TRIES, looked.size)

        ready = true
        vm.findSubject()
        advanceUntilIdle()
        assertEquals(SubjectStatus.FOUND, vm.subject)
    }

    @Test
    fun `a failure can be tried again`() = runTest(dispatcher) {
        var calls = 0
        val vm = editor(
            masker = SubjectMasker {
                if (calls++ == 0) error("The segmenter broke") else SubjectMask.Found(athlete)
            },
        )
        vm.openPanel(PhotoPanel.FOCUS)
        advanceUntilIdle()
        assertEquals(SubjectStatus.FAILED, vm.subject)
        vm.setFocusMode(FocusMode.SPOTLIGHT)
        assertEquals(FocusMode.NONE, vm.project.focus.mode)

        vm.findSubject()
        advanceUntilIdle()
        assertEquals(SubjectStatus.FOUND, vm.subject)
    }

    @Test
    fun `no athlete in the photo is settled`() = runTest(dispatcher) {
        val vm = editor(masker = segmenter(SubjectMask.NoSubject))
        vm.openPanel(PhotoPanel.FOCUS)
        advanceUntilIdle()
        assertEquals(SubjectStatus.NO_SUBJECT, vm.subject)
        vm.findSubject()
        advanceUntilIdle()
        assertEquals(1, looked.size)
        assertNull(vm.mask)
    }

    @Test
    fun `a phone without Google Play services can't focus`() = runTest(dispatcher) {
        val vm = editor()
        vm.openPanel(PhotoPanel.FOCUS)
        advanceUntilIdle()
        assertEquals(SubjectStatus.UNSUPPORTED, vm.subject)
    }

    // ---- Export ---------------------------------------------------------------------------------

    @Test
    fun `exporting saves the photo as edited, with the athlete's mask`() = runTest(dispatcher) {
        val vm = editor(masker = segmenter(SubjectMask.Found(athlete)))
        vm.openPanel(PhotoPanel.FOCUS)
        advanceUntilIdle()
        vm.setFocusMode(FocusMode.BLUR_BACKGROUND)
        vm.closePanel()
        vm.rotate()

        vm.openExport()
        assertEquals(PhotoExportUiState(sheetOpen = true), vm.exportState.value)
        vm.startExport()
        assertEquals(PhotoExportStatus.Saving, vm.exportStatus)
        advanceUntilIdle()
        assertEquals(PhotoExportStatus.Done(savedPhoto), vm.exportStatus)
        assertEquals(listOf(vm.project to athlete), exported)

        // Opened again, the sheet is ready for another export.
        vm.closeExport()
        vm.openExport()
        assertEquals(PhotoExportUiState(sheetOpen = true), vm.exportState.value)
    }

    @Test
    fun `an export waits for the athlete when the photo focuses on them`() = runTest(dispatcher) {
        val found = CompletableDeferred<Unit>()
        val vm = editor(
            saved = photo.copy(focus = FocusEffect(FocusMode.SPOTLIGHT)),
            masker = SubjectMasker {
                found.await()
                SubjectMask.Found(athlete)
            },
        )
        assertEquals(SubjectStatus.LOOKING, vm.subject)

        vm.openExport()
        vm.startExport()
        advanceUntilIdle()
        assertEquals(PhotoExportStatus.Saving, vm.exportStatus)
        assertTrue(exported.isEmpty())

        found.complete(Unit)
        advanceUntilIdle()
        assertSame(athlete, exported.single().second)
        assertEquals(PhotoExportStatus.Done(savedPhoto), vm.exportStatus)
    }

    @Test
    fun `a failed export says why, and can be tried again`() = runTest(dispatcher) {
        val failures = ArrayDeque<Exception>(listOf(PhotoExportException(PhotoExportFailure.NOT_SAVED), IllegalStateException("Broken")))
        val vm = editor(
            exportPhoto = { project, mask ->
                failures.removeFirstOrNull()?.let { throw it }
                exported += project to mask
                savedPhoto
            },
        )
        vm.openExport()
        vm.startExport()
        advanceUntilIdle()
        assertEquals(PhotoExportStatus.Failed(PhotoExportFailure.NOT_SAVED), vm.exportStatus)
        vm.startExport()
        advanceUntilIdle()
        assertEquals(PhotoExportStatus.Failed(PhotoExportFailure.UNKNOWN), vm.exportStatus)
        vm.startExport()
        advanceUntilIdle()
        assertEquals(PhotoExportStatus.Done(savedPhoto), vm.exportStatus)
        // The athlete wasn't needed: without focus, nobody looked for them.
        assertNull(exported.single().second)
    }

    @Test
    fun `refused storage access is a failure the sheet shows`() = runTest(dispatcher) {
        val vm = editor()
        vm.openExport()
        vm.onStoragePermissionDenied()
        assertEquals(PhotoExportStatus.Failed(PhotoExportFailure.STORAGE_PERMISSION), vm.exportStatus)
    }

    @Test
    fun `export settings are kept, but aren't an edit to undo`() = runTest(dispatcher) {
        val vm = editor()
        vm.rotate()
        val png = PhotoExportSettings(format = PhotoFormat.PNG, jpegQuality = 80)
        vm.setExportSettings(png)
        assertEquals(png, vm.project.export)

        vm.undo()
        assertEquals(0, vm.project.rotationQuarterTurns)
        assertEquals(png, vm.project.export)
        assertFalse(vm.uiState.value.canUndo)
        advanceUntilIdle()
        assertEquals(png, (projects.load("p1") as PhotoProject).export)
    }

    // ---- Watch activity -------------------------------------------------------------------------

    /** Garmin Connect, not connected: activities come from files here. */
    private class NoGarmin : GarminSource {
        override val connected = MutableStateFlow(false)

        override suspend fun connect(key: String) = throw GarminException(GarminProblem.KEY_REJECTED)

        override suspend fun disconnect() = Unit

        override suspend fun activities(start: Int, limit: Int, from: LocalDate?, to: LocalDate?): List<GarminActivity> = emptyList()

        override suspend fun download(id: Long): ByteArray = throw GarminException(GarminProblem.NOT_FOUND)
    }

    /** Links the test run, picked as a file. */
    private fun activityServices() = ActivityServices(
        garmin = NoGarmin(),
        store = ActivityStore({ File(tmp.root, "projects/$it") }, dispatcher),
        readFile = { ActivityPicker.PickedFile("Morning run.fit", TestFit.run()) },
    )

    private suspend fun TestScope.linked(saved: PhotoProject): PhotoEditorViewModel {
        val vm = editor(saved = saved, activities = activityServices())
        vm.openActivity()
        assertTrue(vm.activityPicker!!.state.value.open)
        vm.pickActivityFile(Uri.parse("content://files/run"))
        advanceUntilIdle()
        return vm
    }

    private fun StatsOverlay.values(): List<Double?> = fields.map { it.value }

    @Test
    fun linksAWatchActivityAndAddsItsTotalsTheMomentAndTheRoute() = runTest(dispatcher) {
        // Taken 2:05 into the run.
        val vm = linked(photo.copy(takenAtEpochMs = TestFit.START_MS + 125_000))

        assertEquals("Morning run", vm.project.activity!!.name)
        assertEquals(PhotoPanel.ACTIVITY, vm.uiState.value.panel)
        assertNotNull(vm.uiState.value.activityTrack)
        assertEquals(PhotoMessage.ActivityLinked, vm.messageFlow.first())
        assertEquals(125_000L, vm.activityTimerAtPhoto())

        vm.addActivityTotals()
        val totals = vm.overlays.last() as StatsOverlay
        assertEquals("Morning run", totals.title)
        assertEquals(listOf(StatType.DISTANCE, StatType.TIME, StatType.PACE, StatType.HEART_RATE), totals.fields.map { it.stat })
        listOf(1620.0, 540.0, 1000.0 / 3, 144.0).zip(totals.values()).forEach { (expected, value) ->
            assertEquals(expected, value!!, 1e-6)
        }

        vm.addActivityMoment()
        val momentStats = vm.overlays.last() as StatsOverlay
        val moment = momentStats.values()
        assertEquals(375.0, moment[0]!!, 0.5)
        assertEquals(125.0, moment[1]!!, 0.5)
        assertEquals(1000.0 / 3, moment[2]!!, 1.0)
        assertEquals(142.0, moment[3]!!, 0.5)

        vm.addActivityRoute(RouteStyle.MAP)
        assertEquals(RouteStyle.MAP, (vm.overlays.last() as RouteOverlay).style)
        assertEquals(3, placed.size)

        // The stats were filled in for the photo and stay; the route goes with the activity.
        vm.unlinkActivity()
        assertNull(vm.project.activity)
        assertEquals(listOf(totals.id, momentStats.id), vm.overlays.map { it.id })
        assertTrue(vm.overlays.none { it is RouteOverlay })
        assertNull(vm.uiState.value.panel)
        assertNull(vm.uiState.value.activityTrack)
    }

    @Test
    fun placesThePhotoByTheWatchTimer() = runTest(dispatcher) {
        val vm = linked(photo.copy(takenAtEpochMs = TestFit.START_MS + 125_000))

        vm.syncActivityAt(timerMs = 200_000)
        assertEquals(200_000L, vm.activityTimerAtPhoto())

        vm.resetActivitySync()
        assertEquals(125_000L, vm.activityTimerAtPhoto())

        vm.setActivityOffset(-5_000)
        assertEquals(120_000L, vm.activityTimerAtPhoto())

        vm.undo()
        vm.undo()
        assertEquals(200_000L, vm.activityTimerAtPhoto())
    }

    @Test
    fun aPhotoWithoutATimeCanBePlacedByTheWatchTimer() = runTest(dispatcher) {
        val vm = linked(photo)
        assertNull(vm.activityTimerAtPhoto())
        vm.addActivityMoment()
        assertTrue(vm.overlays.isEmpty())

        vm.syncActivityAt(timerMs = 100_000)

        assertEquals(100_000L, vm.activityTimerAtPhoto())
        vm.addActivityMoment()
        assertEquals(300.0, (vm.overlays.single() as StatsOverlay).values()[0]!!, 0.5)
    }

    @Test
    fun saysWhenTheWatchTimerNeverShowedATime() = runTest(dispatcher) {
        val vm = linked(photo.copy(takenAtEpochMs = TestFit.START_MS + 125_000))
        assertEquals(PhotoMessage.ActivityLinked, vm.messageFlow.first())

        vm.syncActivityAt(timerMs = 60 * 60_000)

        assertEquals(PhotoMessage.ActivityTimeNotFound, vm.messageFlow.first())
        assertEquals(125_000L, vm.activityTimerAtPhoto())
    }

    @Test
    fun aRouteStickerShowsTheRunsDistancePaceAndTime() = runTest(dispatcher) {
        val vm = linked(photo.copy(takenAtEpochMs = TestFit.START_MS + 125_000))
        assertTrue(vm.project.activity!!.hasRoute)

        vm.addActivityRouteSticker()

        val sticker = vm.overlays.single() as RouteStickerOverlay
        assertEquals(listOf(StatType.DISTANCE, StatType.PACE, StatType.TIME), sticker.fields.map { it.stat })
        listOf(1620.0, 1000.0 / 3, 540.0).zip(sticker.fields).forEach { (expected, field) ->
            assertEquals(expected, field.value!!, 1e-6)
        }
        assertEquals(UnitSystem.METRIC, sticker.units)
        assertEquals(listOf(sticker.id), placed)
        assertEquals(sticker.id, vm.uiState.value.selectedOverlayId)

        // It goes with the activity.
        vm.unlinkActivity()
        assertTrue(vm.overlays.isEmpty())
    }

    @Test
    fun savesTheRouteAsAGifAndSaysHowFarItHasGot() = runTest(dispatcher) {
        val drawing = CompletableDeferred<Unit>()
        val vm = editor(
            saved = photo.copy(takenAtEpochMs = TestFit.START_MS + 125_000),
            units = UnitSystem.IMPERIAL,
            activities = activityServices(),
            exportGif = { project, mask, units, onFrame ->
                onFrame(30, PhotoGif.FRAMES)
                drawing.await()
                gifs += Triple(project, mask, units)
                savedGif
            },
        )
        // Not without an activity.
        vm.openGifExport()
        assertFalse(vm.exportState.value.sheetOpen)
        vm.openActivity()
        vm.pickActivityFile(Uri.parse("content://files/run"))
        advanceUntilIdle()
        vm.addActivityRouteSticker()

        vm.openGifExport()
        assertTrue(vm.exportState.value.sheetOpen)
        assertEquals(PhotoFormat.GIF, vm.project.export.format)
        vm.startExport()
        assertEquals(PhotoExportStatus.Drawing(0, PhotoGif.FRAMES), vm.exportStatus)
        assertTrue(vm.exportStatus.isBusy)
        runCurrent()
        assertEquals(PhotoExportStatus.Drawing(30, PhotoGif.FRAMES), vm.exportStatus)
        // Closed and opened again while it's drawn, the sheet still shows how far it has got.
        vm.closeExport()
        vm.openExport()
        assertEquals(PhotoExportStatus.Drawing(30, PhotoGif.FRAMES), vm.exportStatus)

        drawing.complete(Unit)
        advanceUntilIdle()
        assertEquals(PhotoExportStatus.Done(savedGif), vm.exportStatus)
        assertEquals(listOf(Triple(vm.project, null, UnitSystem.IMPERIAL)), gifs)
        assertTrue(exported.isEmpty())
    }

    @Test
    fun aGifOfTheStickerAloneDoesNotWaitForTheAthlete() = runTest(dispatcher) {
        val vm = editor(
            saved = photo.copy(focus = FocusEffect(FocusMode.SPOTLIGHT)),
            masker = SubjectMasker { CompletableDeferred<SubjectMask>().await() },
            activities = activityServices(),
        )
        vm.openActivity()
        vm.pickActivityFile(Uri.parse("content://files/run"))
        advanceUntilIdle()
        vm.setExportSettings(vm.project.export.copy(format = PhotoFormat.GIF, gif = GifSettings(GifStyle.SEE_THROUGH)))

        vm.openExport()
        vm.startExport()
        advanceUntilIdle()

        assertEquals(PhotoExportStatus.Done(savedGif), vm.exportStatus)
        assertNull(gifs.single().second)
    }

    @Test
    fun aGifChosenBeforeTheActivityWentIsSavedAsAPhoto() = runTest(dispatcher) {
        val vm = linked(photo)
        vm.openGifExport()
        vm.closeExport()
        vm.unlinkActivity()
        assertEquals(PhotoFormat.GIF, vm.project.export.format)

        vm.openExport()
        vm.startExport()
        assertEquals(PhotoExportStatus.Saving, vm.exportStatus)
        advanceUntilIdle()

        assertEquals(PhotoExportStatus.Done(savedPhoto), vm.exportStatus)
        assertTrue(gifs.isEmpty())
    }
}
