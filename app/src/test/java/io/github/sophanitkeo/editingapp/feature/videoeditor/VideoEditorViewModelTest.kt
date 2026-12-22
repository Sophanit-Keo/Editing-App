package io.github.sophanitkeo.editingapp.feature.videoeditor

import android.net.Uri
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.activity.TestFit
import io.github.sophanitkeo.editingapp.core.model.Adjustments
import io.github.sophanitkeo.editingapp.core.model.Animation
import io.github.sophanitkeo.editingapp.core.model.AnimationKind
import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.BadgeOverlay
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.ClipKeyframes
import io.github.sophanitkeo.editingapp.core.model.ClipProperty
import io.github.sophanitkeo.editingapp.core.model.ClipTime
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.ExportSettings
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.FrameRateCap
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.model.Keyframe
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.LoopAnimation
import io.github.sophanitkeo.editingapp.core.model.LoopKind
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.MusicTrack
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.Player as Side
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.Resolution
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.RouteOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStyle
import io.github.sophanitkeo.editingapp.core.model.ScoreEvent
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.StatsSource
import io.github.sophanitkeo.editingapp.core.model.StickerOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.model.TransitionType
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.model.VideoCodec
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.model.VoiceOver
import io.github.sophanitkeo.editingapp.core.music.MusicLibrary
import io.github.sophanitkeo.editingapp.core.render.OverlayMotion
import io.github.sophanitkeo.editingapp.core.render.OverlayPlacement
import io.github.sophanitkeo.editingapp.core.render.RenderPlan
import io.github.sophanitkeo.editingapp.core.render.RenderPlanner
import io.github.sophanitkeo.editingapp.core.store.ProjectStore
import io.github.sophanitkeo.editingapp.core.template.TextPreset
import io.github.sophanitkeo.editingapp.core.template.TextPresets
import io.github.sophanitkeo.editingapp.core.timeline.ClipKeyEdits
import io.github.sophanitkeo.editingapp.core.timeline.FramingPreset
import io.github.sophanitkeo.editingapp.core.timeline.MissingMedia
import io.github.sophanitkeo.editingapp.core.timeline.SpeedRampPreset
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath
import io.github.sophanitkeo.editingapp.data.ActivityStore
import io.github.sophanitkeo.editingapp.data.ProbedAudio
import io.github.sophanitkeo.editingapp.data.ProbedMedia
import io.github.sophanitkeo.editingapp.data.ProjectFactory
import io.github.sophanitkeo.editingapp.data.ProjectRepository
import io.github.sophanitkeo.editingapp.export.ExportChoices
import io.github.sophanitkeo.editingapp.export.ExportFailure
import io.github.sophanitkeo.editingapp.export.ExportQueue
import io.github.sophanitkeo.editingapp.export.ExportRun
import io.github.sophanitkeo.editingapp.export.ExportStatus
import io.github.sophanitkeo.editingapp.export.SavedVideo
import io.github.sophanitkeo.editingapp.feature.activity.ActivityPicker
import io.github.sophanitkeo.editingapp.feature.activity.ActivityServices
import io.github.sophanitkeo.editingapp.garmin.GarminActivity
import io.github.sophanitkeo.editingapp.garmin.GarminException
import io.github.sophanitkeo.editingapp.garmin.GarminProblem
import io.github.sophanitkeo.editingapp.garmin.GarminSource
import io.github.sophanitkeo.editingapp.media.PreviewChange
import io.github.sophanitkeo.editingapp.media.PreviewProblem
import io.github.sophanitkeo.editingapp.media.PreviewState
import io.github.sophanitkeo.editingapp.media.ProjectPreview
import io.github.sophanitkeo.editingapp.media.audio.VoiceRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.time.LocalDate
import kotlin.math.abs

/** Stands in for the Media3 preview: records what the editor asks of it. */
private class FakePreview : ProjectPreview {
    override val player: StateFlow<Player?> = MutableStateFlow(null)
    val mutableState = MutableStateFlow(PreviewState(isReady = true))
    override val state: StateFlow<PreviewState> = mutableState
    override var positionUs: Long = 0
    val shown = mutableListOf<Pair<VideoProject, Long>>()

    /** Projects shown without a reload because only their looks changed. */
    val liveUpdates = mutableListOf<VideoProject>()
    val seeks = mutableListOf<Long>()
    var scrubModeOn = false
    var stopped = false
    var released = false

    /** Whether the editor turned the sound off. */
    var silent = false

    /** Whether [play] gets the video going; when false, it waits to play, as a player that can't start does. */
    var startsPlaying = true

    /** The files the editor said were missing, at the last [show]. */
    var missing: Set<String> = emptySet()

    /** Projects loaded again after an error, and where. */
    val retried = mutableListOf<Pair<VideoProject, Long>>()

    // What the player would be playing, decided as the real preview decides it.
    private var onScreen: RenderPlan? = null

    /** As the real preview plays missing clips: a stand-in of the same length. */
    private fun playable(project: VideoProject, missing: Set<String>): VideoProject =
        MissingMedia.withStandIns(project, missing, "file:///stand-in.png", MediaInfo(9, 16))

    override fun show(project: VideoProject, positionUs: Long, missing: Set<String>) {
        shown += project to positionUs
        this.missing = missing
        onScreen = RenderPlanner.plan(playable(project, missing))
        this.positionUs = positionUs
        stopped = false
    }

    override fun retry(project: VideoProject, positionUs: Long, missing: Set<String>) {
        retried += project to positionUs
        show(project, positionUs, missing)
        // As the real player does when it's prepared again.
        mutableState.update { it.copy(problem = null) }
    }

    override fun update(project: VideoProject, missing: Set<String>): Boolean {
        val plan = RenderPlanner.plan(playable(project, missing))
        return when (PreviewChange.between(onScreen, plan)) {
            PreviewChange.NONE -> true
            PreviewChange.LIVE -> {
                liveUpdates += project
                onScreen = plan
                true
            }
            PreviewChange.RELOAD -> false
        }
    }

    override fun play() = mutableState.update { it.copy(isPlaying = startsPlaying, playWhenReady = true, hasEnded = false) }

    override fun pause() = mutableState.update { it.copy(isPlaying = false, playWhenReady = false) }

    override fun seekTo(positionUs: Long) {
        seeks += positionUs
        this.positionUs = positionUs
    }

    override fun setScrubbing(scrubbing: Boolean) {
        scrubModeOn = scrubbing
    }

    override fun setMuted(muted: Boolean) {
        silent = muted
    }

    override fun stop() {
        stopped = true
        onScreen = null
    }

    override fun release() {
        released = true
    }
}

/** Stands in for the microphone: a recording is a file of a few bytes, as long as the test says. */
private class FakeRecorder : VoiceRecorder {
    /** The file being recorded into, while recording. */
    var file: File? = null

    /** How long [stop] says the recording is; null for one with nothing to keep. */
    var lengthUs: Long? = 3_000_000

    /** Thrown by [start], as when another app has the microphone. */
    var startFailure: IOException? = null
    var level = 0.5f

    override suspend fun start(file: File) {
        startFailure?.let { throw it }
        file.parentFile?.mkdirs()
        file.writeBytes(byteArrayOf(1, 2, 3))
        this.file = file
    }

    override suspend fun stop(): Long? {
        val recorded = file ?: return null
        file = null
        return lengthUs.also { if (it == null) recorded.delete() }
    }

    override fun level(): Float = if (file != null) level else 0f
}

/** Stands in for WorkManager: exports run only when a test moves them along. */
private class FakeExportQueue : ExportQueue {
    val runs = MutableStateFlow<ExportRun?>(null)
    val started = mutableListOf<String>()
    val cancelled = mutableListOf<String>()
    private var nextRun = 1

    override fun latest(projectId: String): Flow<ExportRun?> = runs

    override fun start(projectId: String): String {
        started += projectId
        return "run${nextRun++}"
    }

    override fun cancel(projectId: String) {
        cancelled += projectId
        runs.update { it?.copy(status = ExportStatus.Idle) }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class VideoEditorViewModelTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()
    private val saveScope = CoroutineScope(dispatcher + SupervisorJob())
    private val store = ViewModelStore()
    private val preview = FakePreview()
    private lateinit var projects: ProjectRepository
    private var nextId = 0
    private val kept = mutableListOf<Uri>()
    private val grabbed = mutableListOf<Triple<String, Long, File>>()
    private var grabFailure: IOException? = null
    private var probed: Map<Uri, ProbedMedia> = emptyMap()
    private var songs: Map<Uri, ProbedAudio> = emptyMap()
    private val exportQueue = FakeExportQueue()
    private var choices = ExportChoices()
    private val recorder = FakeRecorder()

    /** Files that can't be read: deleted, or no longer shared with the app. */
    private val gone = mutableSetOf<String>()

    // 0–10 s: a, 10–14 s: b, 14–17 s: c (a photo).
    private val clipA = Clip.video("a", "content://media/a", 10_000_000, MediaInfo(1920, 1080, frameRate = 30f, hasAudio = true))
    private val clipB = Clip.video("b", "content://media/b", 4_000_000, MediaInfo(1920, 1080, frameRate = 120f, hasAudio = true))
    private val clipC = Clip.image("c", "content://media/c", media = MediaInfo(4000, 3000))
    private val project = VideoProject(
        id = "p1",
        name = "Club final",
        createdAtEpochMs = 1_000,
        updatedAtEpochMs = 1_000,
        clips = listOf(clipA, clipB, clipC),
    )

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
        saved: VideoProject? = project,
        placeNew: (VideoProject, OverlayItem) -> OverlayItem = { _, overlay -> overlay },
        statsUnits: UnitSystem = UnitSystem.METRIC,
        activities: ActivityServices? = null,
    ): VideoEditorViewModel {
        if (saved != null) projects.save(saved)
        val factory = viewModelFactory {
            initializer {
                VideoEditorViewModel(
                    projectId = "p1",
                    projects = projects,
                    preview = preview,
                    factory = ProjectFactory(newId = { "id${nextId++}" }, now = { 2_000L }),
                    probe = { probed[it] },
                    keepAccess = { kept += it },
                    grabFrame = { uri, sourceUs, target ->
                        grabFailure?.let { throw it }
                        grabbed += Triple(uri, sourceUs, target)
                        target.parentFile?.mkdirs()
                        target.writeBytes(byteArrayOf(1))
                    },
                    saveScope = saveScope,
                    exportQueue = exportQueue,
                    exportChoices = { choices },
                    placeNew = placeNew,
                    statsUnits = { statsUnits },
                    probeAudio = { songs[it] },
                    canRead = { it !in gone },
                    now = { 5_000L },
                    activities = activities,
                    recorder = recorder,
                )
            }
        }
        val viewModel = ViewModelProvider.create(store, factory)[VideoEditorViewModel::class]
        advanceUntilIdle()
        return viewModel
    }

    private val VideoEditorViewModel.clips: List<Clip> get() = uiState.value.project!!.clips

    private fun VideoEditorViewModel.clip(id: String): Clip = clips.first { it.id == id }

    private val VideoEditorViewModel.overlays: List<OverlayItem> get() = uiState.value.project!!.overlays

    private val VideoEditorViewModel.scoreEvents: List<ScoreEvent> get() = uiState.value.project!!.scoreEvents

    private val VideoEditorViewModel.music: MusicTrack? get() = uiState.value.project!!.music

    private fun OverlayItem.timing(): Pair<Long, Long> = startUs to endUs

    private fun VideoEditorViewModel.moveTo(timelineUs: Long) {
        startScrubbing()
        scrubTo(timelineUs)
        finishScrubbing()
    }

    @Test
    fun `loads the project and shows it from the start`() = runTest(dispatcher) {
        val vm = editor()

        val state = vm.uiState.value
        assertFalse(state.loading)
        assertEquals(project, state.project)
        assertEquals(17_000_000L, state.durationUs)
        assertFalse(state.canUndo)
        assertEquals(listOf(project to 0L), preview.shown)
    }

    @Test
    fun `a missing project says so`() = runTest(dispatcher) {
        val vm = editor(saved = null)

        assertTrue(vm.uiState.value.missing)
        assertTrue(preview.shown.isEmpty())
    }

    @Test
    fun `split at the playhead, then undo and redo`() = runTest(dispatcher) {
        val vm = editor()
        vm.selectClip("a")
        vm.moveTo(4_000_000)

        vm.split()

        assertEquals(listOf("a", "id0", "b", "c"), vm.clips.map { it.id })
        assertEquals(4_000_000L, vm.clip("a").trimEndUs)
        assertEquals(4_000_000L, vm.clip("id0").trimStartUs)
        // The selection stays on the part after the playhead.
        assertEquals("id0", vm.uiState.value.selectedClipId)
        assertTrue(vm.uiState.value.canUndo)

        vm.undo()
        assertEquals(project.clips, vm.clips)
        assertNull(vm.uiState.value.selectedClipId)
        assertTrue(vm.uiState.value.canRedo)

        vm.redo()
        assertEquals(listOf("a", "id0", "b", "c"), vm.clips.map { it.id })
    }

    @Test
    fun `a split at a clip edge changes nothing and says why`() = runTest(dispatcher) {
        val vm = editor()

        vm.split()

        assertEquals(EditorMessage.SplitNotPossible, vm.messageFlow.first())
        assertFalse(vm.uiState.value.canUndo)
    }

    @Test
    fun `dragging a trim handle is one undo step and keeps the footage under the playhead still`() = runTest(dispatcher) {
        val vm = editor()
        // 2 s into clip b.
        vm.moveTo(12_000_000)
        vm.selectClip("b")
        val shows = preview.shown.size

        vm.trimClip("b", TrimEdge.START, 500_000, 4_000_000)
        vm.trimClip("b", TrimEdge.START, 1_000_000, 4_000_000)

        // b lost its first second, so the playhead moved back a second: still 2 s into b's source.
        assertEquals(1_000_000L, vm.clip("b").trimStartUs)
        assertEquals(11_000_000L, vm.playheadUs.value)
        assertFalse("undo waits for the end of the drag", vm.uiState.value.canUndo)
        advanceTimeBy(5_000)
        assertEquals("no reloads mid-drag", shows, preview.shown.size)

        vm.finishContinuousEdit()
        advanceUntilIdle()
        assertEquals(shows + 1, preview.shown.size)
        assertEquals(11_000_000L, preview.shown.last().second)

        vm.undo()
        assertEquals(0L, vm.clip("b").trimStartUs)
        assertFalse(vm.uiState.value.canUndo)
    }

    @Test
    fun `trimming the end leaves the playhead alone`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(5_000_000)

        vm.trimClip("b", TrimEdge.END, 0, 2_500_000)
        vm.finishContinuousEdit()

        assertEquals(2_500_000L, vm.clip("b").trimEndUs)
        assertEquals(5_000_000L, vm.playheadUs.value)
        assertEquals(15_500_000L, vm.uiState.value.durationUs)
    }

    @Test
    fun `slider changes make one undo step and presets make their own`() = runTest(dispatcher) {
        val vm = editor()
        vm.selectClip("b")
        vm.openPanel(EditorPanel.SPEED)
        assertEquals(EditorPanel.SPEED, vm.uiState.value.panel)

        vm.setSpeed(0.5f)
        vm.setSpeed(0.25f)
        vm.finishContinuousEdit()
        vm.setSpeed(2f, final = true)
        assertEquals(2f, vm.clip("b").speed)

        vm.undo()
        assertEquals(0.25f, vm.clip("b").speed)
        vm.undo()
        assertEquals(1f, vm.clip("b").speed)
        assertFalse(vm.uiState.value.canUndo)
    }

    @Test
    fun `speed changes keep the playhead on its frame, and with keyframes change the speed there`() = runTest(dispatcher) {
        val vm = editor()
        vm.selectClip("a")
        vm.openPanel(EditorPanel.SPEED)
        assertEquals(ClipProperty.SPEED, vm.uiState.value.keyedProperty)
        // 4 s into "a" shows 4 s of its file; at 2x that's 2 s in, and everything after it comes 5 s sooner.
        vm.moveTo(4_000_000)
        vm.setSpeed(2f, final = true)
        assertEquals(2f, vm.clip("a").speed)
        assertEquals(2_000_000L, vm.playheadUs.value)
        assertEquals(12_000_000L, vm.uiState.value.durationUs)

        // A keyframe there, then down to half speed at 6 s of the file as a slider moves: one more keyframe.
        vm.addKeyframe()
        vm.moveTo(3_000_000)
        vm.setSpeed(1f)
        vm.setSpeed(0.5f)
        vm.finishContinuousEdit()
        val keys = vm.clip("a").keyframes.speed
        assertEquals(listOf(4_000_000L to 2f, 6_000_000L to 0.5f), keys.map { it.atUs to it.value })
        // The playhead stayed on 6 s of the file, which now plays later.
        assertEquals(TimelineMath.toTimelineUs(vm.clips, "a", 6_000_000), vm.playheadUs.value)
        assertTrue(abs(TimelineMath.locate(vm.clips, vm.playheadUs.value)!!.sourceUs - 6_000_000) < 10)
        assertEquals(TimelineMath.totalDurationUs(vm.clips), vm.uiState.value.durationUs)
        assertEquals(0.5f, ClipKeyEdits.speedAt(vm.uiState.value.project!!, "a", vm.playheadUs.value))

        // The slider's moves were one step.
        vm.undo()
        assertEquals(listOf(2f), vm.clip("a").keyframes.speed.map { it.value })
    }

    @Test
    fun `a ramp slows down around the playhead and plays the clip, and reset brings back normal speed`() = runTest(dispatcher) {
        val vm = editor()
        vm.selectClip("a")
        vm.openPanel(EditorPanel.SPEED)
        vm.moveTo(5_000_000)
        vm.applySpeedRamp(SpeedRampPreset.HERO)
        val keys = vm.clip("a").keyframes.speed
        assertEquals(listOf(1f, 0.3f, 0.3f, 1f), keys.map { it.value })
        assertEquals(5_000_000L, (keys[1].atUs + keys[2].atUs) / 2)
        assertTrue(vm.uiState.value.durationUs > 17_000_000L)
        // It plays "a" from its start.
        assertEquals(0L, vm.playheadUs.value)
        assertTrue(preview.state.value.playWhenReady)
        vm.pause()

        // Reset at 3 s of the file: no ramp, 1x, and the playhead still on that frame.
        vm.moveTo(TimelineMath.toTimelineUs(vm.clips, "a", 3_000_000)!!)
        vm.resetSpeed()
        assertTrue(vm.clip("a").keyframes.speed.isEmpty())
        assertEquals(1f, vm.clip("a").speed)
        assertEquals(17_000_000L, vm.uiState.value.durationUs)
        assertTrue(abs(vm.playheadUs.value - 3_000_000) < 10)
        vm.undo()
        assertEquals(keys, vm.clip("a").keyframes.speed)

        // A photo has no speed: the panel doesn't follow the selection to one.
        vm.selectClip("c")
        assertNull(vm.uiState.value.panel)
        vm.selectClip("b")
        vm.openPanel(EditorPanel.SPEED)
        vm.selectClip("a")
        assertEquals(EditorPanel.SPEED, vm.uiState.value.panel)
    }

    @Test
    fun `mute toggles and the volume slider`() = runTest(dispatcher) {
        val vm = editor()
        vm.selectClip("a")

        vm.toggleMute()
        assertEquals(0f, vm.clip("a").volume)
        vm.toggleMute()
        assertEquals(1f, vm.clip("a").volume)
        vm.setVolume(0.4f, final = true)
        assertEquals(0.4f, vm.clip("a").volume)
    }

    @Test
    fun `duplicate selects the copy, delete clears the selection, and the last clip stays`() = runTest(dispatcher) {
        val vm = editor()
        vm.selectClip("b")

        vm.duplicateSelected()
        assertEquals(listOf("a", "b", "id0", "c"), vm.clips.map { it.id })
        assertEquals("id0", vm.uiState.value.selectedClipId)

        vm.deleteSelected()
        assertEquals(listOf("a", "b", "c"), vm.clips.map { it.id })
        assertNull(vm.uiState.value.selectedClipId)

        vm.selectClip("a")
        vm.deleteSelected()
        vm.selectClip("b")
        vm.deleteSelected()
        vm.selectClip("c")
        assertFalse(vm.uiState.value.canDeleteSelected)
        vm.deleteSelected()
        assertEquals(listOf("c"), vm.clips.map { it.id })
    }

    @Test
    fun `instant replay is selected and the playhead jumps to it`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(8_000_000)

        vm.insertReplay()
        advanceUntilIdle()

        assertEquals(listOf("a", "id0", "id1", "b", "c"), vm.clips.map { it.id })
        val replay = vm.clip("id0")
        assertEquals(Badge.REPLAY, replay.badge)
        assertEquals(5_000_000L, replay.trimStartUs)
        assertEquals(8_000_000L, replay.trimEndUs)
        assertEquals(0.5f, replay.speed)
        assertEquals("id0", vm.uiState.value.selectedClipId)
        assertEquals(8_000_000L, vm.playheadUs.value)
        assertEquals(vm.uiState.value.project to 8_000_000L, preview.shown.last())
    }

    @Test
    fun `a replay needs footage before the playhead`() = runTest(dispatcher) {
        val vm = editor()

        vm.insertReplay()

        assertEquals(EditorMessage.ReplayNotPossible, vm.messageFlow.first())
        assertEquals(project.clips, vm.clips)
    }

    @Test
    fun `freeze frame grabs the frame into the project folder and holds it`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(2_500_000)

        vm.insertFreezeFrame()
        assertEquals(EditorWork.FREEZING_FRAME, vm.uiState.value.work)
        advanceUntilIdle()

        val target = File(projects.projectDir("p1"), "frames/id0.jpg")
        assertEquals(listOf(Triple("content://media/a", 2_500_000L, target)), grabbed)
        assertEquals(listOf("a", "id0", "id1", "b", "c"), vm.clips.map { it.id })
        val frame = vm.clip("id0")
        assertEquals(MediaKind.IMAGE, frame.kind)
        assertEquals(Uri.fromFile(target).toString(), frame.uri)
        assertEquals(2_500_000L, frame.frozenFrom?.sourceUs)
        assertEquals("id0", vm.uiState.value.selectedClipId)
        assertNull(vm.uiState.value.work)
    }

    @Test
    fun `a failed grab says so and changes nothing`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(2_500_000)
        grabFailure = IOException("decoder gone")

        vm.insertFreezeFrame()
        advanceUntilIdle()

        assertEquals(EditorMessage.FreezeFailed, vm.messageFlow.first())
        assertEquals(project.clips, vm.clips)
        assertNull(vm.uiState.value.work)
    }

    @Test
    fun `a freeze frame needs video under the playhead`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(15_000_000)

        vm.insertFreezeFrame()

        assertEquals(EditorMessage.FreezeNotPossible, vm.messageFlow.first())
        assertTrue(grabbed.isEmpty())
    }

    @Test
    fun `added media goes at the end, keeps its access and is shown`() = runTest(dispatcher) {
        val x = Uri.parse("content://media/x")
        val broken = Uri.parse("content://media/broken")
        probed = mapOf(x to ProbedMedia(x.toString(), MediaKind.VIDEO, 5_000_000, MediaInfo(1280, 720), null))
        val vm = editor()

        vm.addMedia(listOf(x, broken))
        advanceUntilIdle()

        assertEquals(listOf("a", "b", "c", "id0"), vm.clips.map { it.id })
        assertEquals(5_000_000L, vm.clip("id0").trimEndUs)
        assertEquals("id0", vm.uiState.value.selectedClipId)
        assertEquals(17_000_000L, vm.playheadUs.value)
        assertEquals(listOf(x), kept)
        assertEquals(EditorMessage.AddSkipped(1), vm.messageFlow.first())
        assertNull(vm.uiState.value.work)
    }

    // ---- Missing files --------------------------------------------------------------------------

    @Test
    fun `clips whose file is missing are marked, and the preview plays the rest`() = runTest(dispatcher) {
        gone += clipB.uri

        val vm = editor()

        val state = vm.uiState.value
        assertEquals(setOf(clipB.uri), state.missingMedia)
        assertTrue(state.isMissing(clipB))
        assertFalse(state.isMissing(clipA))
        // The very first load already plays a stand-in, rather than failing on the missing file.
        assertEquals(listOf(project to 0L), preview.shown)
        assertEquals(setOf(clipB.uri), preview.missing)
        assertEquals(EditorMessage.MediaMissing(1), vm.messageFlow.first())
    }

    @Test
    fun `relinking plays the picked file in every clip that played the missing one`() = runTest(dispatcher) {
        gone += clipB.uri
        val found = Uri.parse("content://media/b-found")
        probed = mapOf(found to ProbedMedia(found.toString(), MediaKind.VIDEO, 6_000_000, MediaInfo(3840, 2160), 9_000L))
        val vm = editor()
        vm.moveTo(12_000_000)
        vm.split()
        vm.selectClip("b")

        vm.relink("b", found)
        advanceUntilIdle()

        val relinked = vm.clips.filter { it.uri == found.toString() }
        assertEquals(2, relinked.size)
        assertTrue(relinked.all { it.media == MediaInfo(3840, 2160) && it.recordedAtEpochMs == 9_000L })
        assertEquals(17_000_000L, vm.uiState.value.durationUs)
        assertEquals(emptySet<String>(), vm.uiState.value.missingMedia)
        assertEquals(listOf(found), kept)
        assertEquals(emptySet<String>(), preview.missing)
        assertEquals(found.toString(), preview.shown.last().first.clips[1].uri)
        assertNull(vm.uiState.value.work)

        // Undo brings back the missing file, and its marks.
        vm.undo()
        advanceUntilIdle()
        assertEquals(setOf(clipB.uri), vm.uiState.value.missingMedia)
        assertEquals(setOf(clipB.uri), preview.missing)
    }

    @Test
    fun `a file that can't be read, or of the wrong kind, isn't used to relink`() = runTest(dispatcher) {
        gone += clipB.uri
        val photo = Uri.parse("content://media/photo")
        probed = mapOf(photo to ProbedMedia(photo.toString(), MediaKind.IMAGE, 0, MediaInfo(4000, 3000), null))
        val vm = editor()
        assertEquals(EditorMessage.MediaMissing(1), vm.messageFlow.first())

        vm.relink("b", Uri.parse("content://media/unreadable"))
        advanceUntilIdle()
        assertEquals(EditorMessage.RelinkFailed, vm.messageFlow.first())

        vm.relink("b", photo)
        advanceUntilIdle()
        assertEquals(EditorMessage.RelinkFailed, vm.messageFlow.first())

        assertEquals(project.clips, vm.clips)
        assertFalse(vm.uiState.value.canUndo)
        assertTrue(kept.isEmpty())
    }

    @Test
    fun `files are checked again when the editor comes back`() = runTest(dispatcher) {
        val vm = editor()
        assertEquals(emptySet<String>(), vm.uiState.value.missingMedia)

        // Deleted while the app was away.
        gone += clipA.uri
        vm.checkMedia()
        advanceUntilIdle()
        assertEquals(setOf(clipA.uri), vm.uiState.value.missingMedia)
        assertEquals(setOf(clipA.uri), preview.missing)
        assertEquals(EditorMessage.MediaMissing(1), vm.messageFlow.first())

        // And back again, from the trash.
        gone.clear()
        vm.checkMedia()
        advanceUntilIdle()
        assertEquals(emptySet<String>(), vm.uiState.value.missingMedia)
        assertEquals(emptySet<String>(), preview.missing)
    }

    @Test
    fun `when the preview can't read a file, the editor looks for missing files`() = runTest(dispatcher) {
        val vm = editor()
        gone += clipA.uri

        preview.mutableState.value = PreviewState(problem = PreviewProblem.FILE)
        advanceUntilIdle()

        assertEquals(setOf(clipA.uri), vm.uiState.value.missingMedia)
        // Reloaded with a stand-in, which clears the error.
        assertEquals(setOf(clipA.uri), preview.missing)
        assertEquals(project to 0L, preview.shown.last())
        assertEquals(EditorMessage.MediaMissing(1), vm.messageFlow.first())
    }

    @Test
    fun `a preview that stopped on an error can be tried again`() = runTest(dispatcher) {
        val vm = editor()
        vm.startScrubbing()
        vm.scrubTo(2_000_000)
        vm.finishScrubbing()
        val shows = preview.shown.size

        // A format this phone can't play: no file is missing, but trying again loads the same project again.
        preview.mutableState.value = PreviewState(problem = PreviewProblem.FORMAT)
        advanceUntilIdle()
        assertEquals(shows, preview.shown.size)
        vm.retryPreview()
        advanceUntilIdle()

        assertEquals(listOf(project to 2_000_000L), preview.retried)
        assertNull(preview.state.value.problem)
        assertEquals(emptySet<String>(), vm.uiState.value.missingMedia)

        // A file that went missing meanwhile plays as a stand-in.
        gone += clipB.uri
        vm.retryPreview()
        advanceUntilIdle()
        assertEquals(setOf(clipB.uri), preview.missing)
    }

    @Test
    fun `a missing song is marked and left out of the preview`() = runTest(dispatcher) {
        val song = MusicTrack(uri = "content://media/song", title = "Anthem", sourceDurationUs = 60_000_000)
        gone += song.uri

        val vm = editor(saved = project.copy(music = song))

        assertTrue(vm.uiState.value.musicMissing)
        assertEquals(setOf(song.uri), preview.missing)
    }

    @Test
    fun `a project with missing files doesn't start exporting`() = runTest(dispatcher) {
        gone += clipC.uri
        val vm = editor()

        vm.openExport()
        vm.startExport()
        advanceUntilIdle()

        assertEquals(ExportStatus.Failed(ExportFailure.MEDIA_MISSING), vm.exportState.value.status)
        assertTrue(exportQueue.started.isEmpty())
    }

    @Test
    fun `changes are saved after a pause and when the editor closes`() = runTest(dispatcher) {
        val vm = editor()
        vm.selectClip("a")

        vm.toggleMute()
        advanceTimeBy(VideoEditorViewModel.SAVE_DELAY_MS / 2)
        assertEquals(1f, (projects.load("p1") as VideoProject).clips[0].volume)
        advanceUntilIdle()
        val saved = projects.load("p1") as VideoProject
        assertEquals(0f, saved.clips[0].volume)
        assertEquals(5_000L, saved.updatedAtEpochMs)

        vm.toggleMute()
        store.clear()
        advanceUntilIdle()
        assertEquals(1f, (projects.load("p1") as VideoProject).clips[0].volume)
        assertTrue(preview.released)
    }

    @Test
    fun `a burst of edits reloads the preview once`() = runTest(dispatcher) {
        val vm = editor()
        vm.selectClip("a")
        val shows = preview.shown.size

        repeat(3) { vm.toggleMute() }
        advanceUntilIdle()

        assertEquals(shows + 1, preview.shown.size)
        assertEquals(0f, preview.shown.last().first.clips[0].volume)
    }

    @Test
    fun `scrubbing pauses playback and lands on the playhead`() = runTest(dispatcher) {
        val vm = editor()
        vm.play()
        assertTrue(preview.state.value.isPlaying)

        vm.startScrubbing()
        assertFalse(preview.state.value.playWhenReady)
        assertTrue(preview.scrubModeOn)
        vm.scrubTo(30_000_000)
        assertEquals(17_000_000L, vm.playheadUs.value)
        vm.finishScrubbing()

        assertFalse(preview.scrubModeOn)
        assertEquals(17_000_000L, preview.seeks.last())
    }

    @Test
    fun `the playhead follows playback, stays where it ends, and play starts over from the end`() = runTest(dispatcher) {
        val vm = editor()
        vm.play()
        advanceUntilIdle()

        preview.positionUs = 3_000_000
        vm.onPlaybackFrame()
        assertEquals(3_000_000L, vm.playheadUs.value)

        preview.positionUs = 17_000_000
        preview.mutableState.value = PreviewState(isReady = true, hasEnded = true)
        advanceUntilIdle()
        assertEquals(17_000_000L, vm.playheadUs.value)

        vm.play()
        assertEquals(0L, vm.playheadUs.value)
        assertEquals(0L, preview.seeks.last())
        assertTrue(preview.state.value.isPlaying)
    }

    @Test
    fun `playing shows pending edits first`() = runTest(dispatcher) {
        val vm = editor()
        vm.selectClip("a")
        vm.toggleMute()

        vm.play()

        assertEquals(0f, preview.shown.last().first.clips[0].volume)
    }

    // ---- Export ---------------------------------------------------------------------------------

    private suspend fun savedProject(): VideoProject = projects.load("p1") as VideoProject

    @Test
    fun `export saves the latest edits, then starts in the background`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(5_000_000)
        vm.split()
        vm.openExport()
        vm.startExport()
        assertEquals(ExportStatus.Running(), vm.exportState.value.status)
        advanceUntilIdle()

        assertEquals(listOf("p1"), exportQueue.started)
        assertEquals(4, savedProject().clips.size)
        // The queue hasn't reported the export yet, so it shows as getting ready.
        assertEquals(ExportStatus.Running(), vm.exportState.value.status)
    }

    @Test
    fun `the editor follows its export to the result, even with the sheet hidden`() = runTest(dispatcher) {
        val vm = editor()
        vm.openExport()
        vm.startExport()
        advanceUntilIdle()
        exportQueue.runs.value = ExportRun("run1", ExportStatus.Running(0.4f))
        advanceUntilIdle()
        assertEquals(ExportStatus.Running(0.4f), vm.exportState.value.status)

        vm.closeExport()
        assertFalse(vm.exportState.value.sheetOpen)
        val video = SavedVideo("content://media/external/video/media/7", "Club final.mp4")
        exportQueue.runs.value = ExportRun("run1", ExportStatus.Done(video))
        advanceUntilIdle()
        assertEquals(ExportStatus.Done(video), vm.exportState.value.status)
        assertTrue(vm.exportState.value.sheetOpen)

        // Once seen and put away, the result is gone and the sheet is ready for the next export.
        vm.closeExport()
        assertEquals(ExportStatus.Idle, vm.exportState.value.status)
        assertFalse(vm.exportState.value.sheetOpen)
    }

    @Test
    fun `an old result isn't shown, but an export seen running is followed`() = runTest(dispatcher) {
        exportQueue.runs.value = ExportRun("old", ExportStatus.Done(SavedVideo("content://media/old", "old.mp4")))
        val vm = editor()
        assertEquals(ExportStatus.Idle, vm.exportState.value.status)

        // An export started on an earlier visit, still running.
        exportQueue.runs.value = ExportRun("earlier", ExportStatus.Running(0.9f))
        advanceUntilIdle()
        assertEquals(ExportStatus.Running(0.9f), vm.exportState.value.status)
        exportQueue.runs.value = ExportRun("earlier", ExportStatus.Failed(ExportFailure.ENCODER))
        advanceUntilIdle()
        assertEquals(ExportStatus.Failed(ExportFailure.ENCODER), vm.exportState.value.status)
        assertTrue(vm.exportState.value.sheetOpen)
    }

    @Test
    fun `a new export doesn't show the result of the one before`() = runTest(dispatcher) {
        exportQueue.runs.value = ExportRun("old", ExportStatus.Done(SavedVideo("content://media/old", "old.mp4")))
        val vm = editor()
        vm.startExport()
        advanceUntilIdle()
        // Until the queue reports the new export, the old run is still the latest it knows.
        assertEquals(ExportStatus.Running(), vm.exportState.value.status)
        exportQueue.runs.value = ExportRun("run1", ExportStatus.Running())
        advanceUntilIdle()
        assertEquals(ExportStatus.Running(), vm.exportState.value.status)
    }

    @Test
    fun `cancelling stops the export and shows the settings again`() = runTest(dispatcher) {
        val vm = editor()
        vm.startExport()
        advanceUntilIdle()
        exportQueue.runs.value = ExportRun("run1", ExportStatus.Running(0.1f))
        advanceUntilIdle()

        vm.cancelExport()
        advanceUntilIdle()
        assertEquals(listOf("p1"), exportQueue.cancelled)
        assertEquals(ExportStatus.Idle, vm.exportState.value.status)
    }

    @Test
    fun `export settings are saved, and undo leaves them alone`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(5_000_000)
        vm.split()
        val settings = ExportSettings(resolution = Resolution.P720, frameRate = FrameRateCap.FPS_60)
        vm.setExportSettings(settings)
        vm.undo()
        advanceUntilIdle()

        assertEquals(3, vm.clips.size)
        assertEquals(settings, vm.uiState.value.project!!.export)
        assertEquals(settings, savedProject().export)
        vm.redo()
        assertEquals(4, vm.clips.size)
        assertEquals(settings, vm.uiState.value.project!!.export)
    }

    @Test
    fun `settings this phone can't export are replaced before exporting`() = runTest(dispatcher) {
        val vm = editor(project.copy(export = ExportSettings(resolution = Resolution.P2160, codec = VideoCodec.HEVC)))
        vm.startExport()
        advanceUntilIdle()

        val saved = savedProject().export
        assertEquals(Resolution.P1080, saved.resolution)
        assertEquals(VideoCodec.H264, saved.codec)
        assertEquals(listOf("p1"), exportQueue.started)
    }

    @Test
    fun `the sheet offers what this phone can do`() = runTest(dispatcher) {
        choices = ExportChoices(listOf(Resolution.P720, Resolution.P1080, Resolution.P2160), listOf(VideoCodec.H264, VideoCodec.HEVC))
        val vm = editor()
        vm.openExport()
        advanceUntilIdle()
        assertEquals(choices, vm.exportState.value.choices)
    }

    @Test
    fun `the preview frees its decoders while the sheet shows a running export`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(3_000_000)
        vm.openExport()
        assertFalse(preview.stopped)
        vm.startExport()
        assertTrue(preview.stopped)
        advanceUntilIdle()
        exportQueue.runs.value = ExportRun("run1", ExportStatus.Running(0.5f))
        advanceUntilIdle()
        assertTrue(preview.stopped)

        // Hiding the sheet to keep editing brings the preview back, at the playhead.
        vm.closeExport()
        assertFalse(preview.stopped)
        assertEquals(project to 3_000_000L, preview.shown.last())

        // Watching the export again frees them again, until it's done.
        vm.openExport()
        assertTrue(preview.stopped)
        exportQueue.runs.value = ExportRun("run1", ExportStatus.Done(SavedVideo("content://media/7", "video.mp4")))
        advanceUntilIdle()
        assertFalse(preview.stopped)
    }

    @Test
    fun `opening the export sheet pauses playback`() = runTest(dispatcher) {
        val vm = editor()
        vm.play()
        vm.openExport()
        assertFalse(preview.mutableState.value.playWhenReady)
        assertTrue(vm.exportState.value.sheetOpen)
    }

    @Test
    fun `without storage access, the export waits for it`() = runTest(dispatcher) {
        val vm = editor()
        vm.openExport()
        vm.onStoragePermissionDenied()
        assertEquals(ExportStatus.Failed(ExportFailure.STORAGE_PERMISSION), vm.exportState.value.status)
        assertTrue(exportQueue.started.isEmpty())

        // Allowed on the second try.
        vm.startExport()
        assertEquals(ExportStatus.Running(), vm.exportState.value.status)
        advanceUntilIdle()
        assertEquals(listOf("p1"), exportQueue.started)
    }

    // ---- Picture-in-picture layers ---------------------------------------------------------------

    @Test
    fun `a picked video becomes a layer from the playhead, for as long as it plays, and is selected`() = runTest(dispatcher) {
        val v = Uri.parse("content://media/v")
        probed = mapOf(v to ProbedMedia(v.toString(), MediaKind.VIDEO, 5_000_000, MediaInfo(1280, 720, hasAudio = true), null))
        val placed = mutableListOf<String>()
        val vm = editor(placeNew = { _, overlay -> overlay.also { placed += it.id } })
        vm.selectClip("a")
        vm.moveTo(2_000_000)

        vm.addLayer(v)
        advanceUntilIdle()

        val layer = vm.overlays.single() as MediaOverlay
        assertEquals(v.toString(), layer.uri)
        assertTrue(layer.isVideo)
        assertEquals(2_000_000L to 7_000_000L, layer.timing())
        assertEquals(5_000_000L, layer.sourceDurationUs)
        assertEquals(MediaInfo(1280, 720, hasAudio = true), layer.media)
        assertEquals(listOf(layer.id), placed)
        assertEquals(layer.id, vm.uiState.value.selectedOverlayId)
        assertNull(vm.uiState.value.selectedClipId)
        assertEquals(listOf(v), kept)
        assertNull(vm.uiState.value.work)

        vm.undo()
        assertTrue(vm.overlays.isEmpty())
    }

    @Test
    fun `a picked photo shows as a layer for the usual time`() = runTest(dispatcher) {
        val photo = Uri.parse("content://media/photo")
        probed = mapOf(photo to ProbedMedia(photo.toString(), MediaKind.IMAGE, 0, MediaInfo(4000, 3000), null))
        val vm = editor()
        vm.moveTo(15_000_000)

        vm.addLayer(photo)
        advanceUntilIdle()

        val layer = vm.overlays.single() as MediaOverlay
        assertFalse(layer.isVideo)
        // Moved back so all of it fits before the end, at 17 s.
        assertEquals(14_000_000L to 17_000_000L, layer.timing())
    }

    @Test
    fun `a file that can't be read adds no layer, and says so`() = runTest(dispatcher) {
        val vm = editor()

        vm.addLayer(Uri.parse("content://media/broken"))
        advanceUntilIdle()

        assertTrue(vm.overlays.isEmpty())
        assertTrue(kept.isEmpty())
        assertEquals(EditorMessage.AddFailed, vm.messageFlow.first())
        assertNull(vm.uiState.value.work)
    }

    @Test
    fun `a layer's sliders change it as they move, in one undo step`() = runTest(dispatcher) {
        val layer = MediaOverlay(
            id = "l",
            startUs = 0,
            endUs = 4_000_000,
            uri = "content://media/l",
            kind = MediaKind.VIDEO,
            media = MediaInfo(1280, 720, hasAudio = true),
            sourceDurationUs = 4_000_000,
        )
        val vm = editor(saved = project.copy(overlays = listOf(layer)))
        vm.selectOverlay("l")

        vm.changeOverlay(layer.copy(volume = 0.8f))
        vm.changeOverlay(layer.copy(volume = 0.4f))
        assertEquals(0.4f, (vm.overlays.single() as MediaOverlay).volume)
        // Mid-gesture, the preview waits for the finger to lift.
        val shownBefore = preview.shown.size
        assertFalse(vm.uiState.value.canUndo)
        vm.finishContinuousEdit()
        advanceUntilIdle()
        assertEquals(shownBefore + 1, preview.shown.size)

        vm.undo()
        assertEquals(1f, (vm.overlays.single() as MediaOverlay).volume)
    }

    @Test
    fun `a layer whose file is missing is marked, left out of the preview, and keeps the video from exporting`() =
        runTest(dispatcher) {
            val layer = MediaOverlay(
                id = "l",
                startUs = 0,
                endUs = 3_000_000,
                uri = "content://media/gone-layer",
                kind = MediaKind.IMAGE,
                media = MediaInfo(4000, 3000),
            )
            gone += layer.uri
            val vm = editor(saved = project.copy(overlays = listOf(layer)))

            assertEquals(setOf(layer.uri), vm.uiState.value.missingMedia)
            assertEquals(setOf(layer.uri), preview.missing)
            assertEquals(EditorMessage.MediaMissing(1), vm.messageFlow.first())
        }

    // ---- Overlays -------------------------------------------------------------------------------

    @Test
    fun `added text starts at the playhead, is placed first, and is selected`() = runTest(dispatcher) {
        val placed = mutableListOf<String>()
        val vm = editor(placeNew = { _, overlay ->
            placed += overlay.id
            overlay.withTransform(overlay.transform.copy(centerX = 0.3f))
        })
        vm.selectClip("a")
        vm.moveTo(2_000_000)

        vm.addText("  Final lap  ")

        val text = vm.overlays.single() as TextOverlay
        assertEquals("Final lap", text.text)
        assertEquals(2_000_000L to 5_000_000L, text.timing())
        // Placed before it was added, so it arrives where it fits in one undo step.
        assertEquals(listOf(text.id), placed)
        assertEquals(0.3f, text.transform.centerX)
        assertEquals(text.id, vm.uiState.value.selectedOverlayId)
        assertNull(vm.uiState.value.selectedClipId)

        vm.undo()
        assertTrue(vm.overlays.isEmpty())
        assertNull(vm.uiState.value.selectedOverlayId)
    }

    @Test
    fun `blank text adds nothing`() = runTest(dispatcher) {
        val vm = editor()

        vm.addText("   ")

        assertTrue(vm.overlays.isEmpty())
        assertFalse(vm.uiState.value.canUndo)
    }

    @Test
    fun `scores, stats and clocks cover the video, and badges and stickers fit in after the playhead`() = runTest(dispatcher) {
        val vm = editor(statsUnits = UnitSystem.IMPERIAL)

        vm.addScoreboard()
        vm.addStats()
        advanceUntilIdle()
        vm.addRaceClock()
        vm.moveTo(15_000_000)
        vm.addBadge(Badge.PB)
        vm.addSticker(SportIcon.TROPHY)

        val overlays = vm.overlays
        assertTrue(overlays[0] is ScoreboardOverlay)
        assertEquals(UnitSystem.IMPERIAL, (overlays[1] as StatsOverlay).units)
        assertTrue(overlays[2] is RaceClockOverlay)
        overlays.take(3).forEach { assertEquals(0L to 17_000_000L, it.timing()) }
        // Three seconds don't fit after 15 s, so they end with the video instead.
        assertEquals(Badge.PB, (overlays[3] as BadgeOverlay).badge)
        assertEquals(SportIcon.TROPHY, (overlays[4] as StickerOverlay).icon)
        overlays.drop(3).forEach { assertEquals(14_000_000L to 17_000_000L, it.timing()) }
        assertEquals(overlays[4].id, vm.uiState.value.selectedOverlayId)
    }

    @Test
    fun `selecting an overlay brings the playhead to it, unless its bar is being dragged`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(2_000_000)
        vm.addText("Go")
        val id = vm.overlays.single().id

        // A clip and an overlay are never selected together.
        vm.selectClip("b")
        assertNull(vm.uiState.value.selectedOverlayId)
        vm.moveTo(12_000_000)
        vm.selectOverlay(id)
        assertNull(vm.uiState.value.selectedClipId)
        assertEquals(2_000_000L, vm.playheadUs.value)
        assertEquals(2_000_000L, preview.positionUs)

        vm.selectOverlay(null)
        vm.moveTo(12_000_000)
        vm.selectOverlay(id, showAtPlayhead = false)
        assertEquals(id, vm.uiState.value.selectedOverlayId)
        assertEquals(12_000_000L, vm.playheadUs.value)
    }

    @Test
    fun `moving an overlay with a finger is one undo step, and it stays on the canvas`() = runTest(dispatcher) {
        val vm = editor()
        vm.addText("Go")
        val id = vm.overlays.single().id

        vm.transformOverlay(id, Transform(centerX = 0.6f))
        vm.transformOverlay(id, Transform(centerX = 1.7f, centerY = 0.4f, scale = 9f, rotationDegrees = 270f))
        // Mid-gesture, undo waits for the finger to lift.
        assertFalse(vm.uiState.value.canUndo)
        vm.finishContinuousEdit()

        val expected = Transform(centerX = 1f, centerY = 0.4f, scale = OverlayPlacement.MAX_SCALE, rotationDegrees = -90f)
        assertEquals(expected, vm.overlays.single().transform)
        vm.undo()
        assertEquals(Transform(), vm.overlays.single().transform)
    }

    @Test
    fun `dragging an overlay's ends keeps it inside the video, one undo step per drag`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(2_000_000)
        vm.addText("Go")
        val id = vm.overlays.single().id

        vm.setOverlayTiming(id, 1_000_000, 5_000_000)
        vm.setOverlayTiming(id, -3_000_000, 5_000_000)
        vm.finishContinuousEdit()
        assertEquals(0L to 5_000_000L, vm.overlays.single().timing())

        vm.setOverlayTiming(id, 0, 30_000_000)
        vm.finishContinuousEdit()
        assertEquals(0L to 17_000_000L, vm.overlays.single().timing())

        vm.undo()
        assertEquals(0L to 5_000_000L, vm.overlays.single().timing())
        vm.undo()
        assertEquals(2_000_000L to 5_000_000L, vm.overlays.single().timing())
    }

    @Test
    fun `a copy of an overlay is selected, beside the first one, in one undo step`() = runTest(dispatcher) {
        val vm = editor()
        vm.addText("Go")
        val text = vm.uiState.value.selectedOverlay!!

        vm.duplicateSelectedOverlay()
        val state = vm.uiState.value
        val copy = state.selectedOverlay as TextOverlay
        assertEquals(listOf(text.id, copy.id), state.project!!.overlays.map { it.id })
        assertEquals("Go", copy.text)
        assertEquals(text.startUs to text.endUs, copy.startUs to copy.endUs)
        assertTrue(copy.transform != text.transform)

        vm.undo()
        assertEquals(listOf(text), vm.uiState.value.project!!.overlays)

        // A scoreboard has no copy: it stays selected.
        vm.addScoreboard()
        val board = vm.uiState.value.selectedOverlayId
        vm.duplicateSelectedOverlay()
        assertEquals(board, vm.uiState.value.selectedOverlayId)
        assertEquals(2, vm.uiState.value.project!!.overlays.size)
    }

    @Test
    fun `deleting the selected overlay lets go of it, and undo brings it back`() = runTest(dispatcher) {
        val vm = editor()
        vm.addBadge(Badge.FINISH)
        val badge = vm.overlays.single()

        vm.deleteSelectedOverlay()

        assertTrue(vm.overlays.isEmpty())
        assertNull(vm.uiState.value.selectedOverlayId)
        vm.undo()
        assertEquals(listOf(badge), vm.overlays)
    }

    @Test
    fun `points are scored on the footage at the playhead and taken back latest first`() = runTest(dispatcher) {
        val vm = editor()
        vm.addScoreboard()
        val board = vm.overlays.single()

        vm.moveTo(3_000_000)
        vm.scorePoint(Side.A)
        vm.moveTo(11_000_000)
        vm.scorePoint(Side.B)

        assertEquals(
            listOf(Side.A to ClipTime("a", 3_000_000), Side.B to ClipTime("b", 1_000_000)),
            vm.scoreEvents.map { it.player to it.at },
        )
        assertTrue(vm.scoreEvents.all { it.scoreboardId == board.id })

        // Undo point takes back the latest point at or before the playhead, not a later one.
        vm.moveTo(5_000_000)
        vm.undoPoint()
        assertEquals(listOf(Side.B), vm.scoreEvents.map { it.player })

        // Points need a scoreboard selected.
        vm.selectOverlay(null)
        vm.scorePoint(Side.A)
        assertEquals(1, vm.scoreEvents.size)
    }

    @Test
    fun `the race clock is set to read a time at the playhead, but not on a photo`() = runTest(dispatcher) {
        val vm = editor()
        vm.addRaceClock()

        vm.moveTo(2_000_000)
        vm.setRaceClock(62_000_000)

        val clock = (vm.overlays.single() as RaceClockOverlay).clock
        // Clip a's footage starts 60 s into the race.
        assertEquals(mapOf("content://media/a" to 60_000_000L), clock.anchorsUs)

        vm.moveTo(15_000_000)
        vm.setRaceClock(90_000_000)
        assertEquals(EditorMessage.ClockNotPossible, vm.messageFlow.first())
        assertEquals(clock, (vm.overlays.single() as RaceClockOverlay).clock)
    }

    @Test
    fun `a look shows as it changes, without loading the project again`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(12_000_000)
        val shows = preview.shown.size

        // The look panel works on the clip under the playhead when none is selected.
        vm.openPanel(EditorPanel.LOOK)
        assertEquals("b", vm.uiState.value.selectedClipId)
        assertEquals(EditorPanel.LOOK, vm.uiState.value.panel)

        vm.pickLook(Look(filter = FilterId.VIVID))
        vm.changeLook(Look(filter = FilterId.VIVID, filterIntensity = 0.5f))
        vm.changeLook(Look(filter = FilterId.VIVID, filterIntensity = 0.3f))
        vm.finishContinuousEdit()
        advanceUntilIdle()

        assertEquals(Look(filter = FilterId.VIVID, filterIntensity = 0.3f), vm.clip("b").look)
        assertEquals(shows, preview.shown.size)
        assertEquals(vm.clip("b").look, preview.liveUpdates.last().clips[1].look)

        // One step for the tap, one for the drag; undo is live too.
        vm.undo()
        assertEquals(Look(filter = FilterId.VIVID), vm.clip("b").look)
        vm.undo()
        assertEquals(Look(), vm.clip("b").look)
        advanceUntilIdle()
        assertEquals(shows, preview.shown.size)
        assertEquals(Look(), preview.liveUpdates.last().clips[1].look)
    }

    @Test
    fun `a look can go on every clip at once, in one step`() = runTest(dispatcher) {
        val vm = editor()
        vm.selectClip("a")
        vm.openPanel(EditorPanel.LOOK)
        val look = Look(filter = FilterId.CLAY_COURT, adjustments = Adjustments(warmth = 0.4f, vignette = 0.5f))

        vm.pickLook(look)
        vm.applyLookToAll()

        assertEquals(EditorMessage.LookAppliedToAll, vm.messageFlow.first())
        assertEquals(listOf(look, look, look), vm.clips.map { it.look })
        vm.undo()
        assertEquals(listOf(look, Look(), Look()), vm.clips.map { it.look })
    }

    @Test
    fun `clip panels follow the selection, and project panels let go of it`() = runTest(dispatcher) {
        val vm = editor()
        vm.selectClip("a")
        vm.openPanel(EditorPanel.LOOK)

        vm.selectClip("c")
        assertEquals(EditorPanel.LOOK, vm.uiState.value.panel)
        // The preview shows the clip the panel now changes.
        assertEquals(14_000_000L, vm.playheadUs.value)

        vm.openPanel(EditorPanel.CANVAS)
        assertNull(vm.uiState.value.selectedClipId)
        assertEquals(EditorPanel.CANVAS, vm.uiState.value.panel)

        vm.selectClip("b")
        assertNull(vm.uiState.value.panel)
    }

    @Test
    fun `the transition panel opens on a cut, moves between cuts and closes back to the selection`() = runTest(dispatcher) {
        val vm = editor()
        // The last clip ends the video: there's no cut after it.
        vm.openTransition("c")
        assertNull(vm.uiState.value.panel)

        vm.selectClip("c")
        vm.openTransition("a")
        assertEquals(EditorPanel.TRANSITION, vm.uiState.value.panel)
        assertEquals("a", vm.uiState.value.transitionClipId)
        vm.openTransition("b")
        assertEquals("b", vm.uiState.value.transitionClipId)
        vm.closePanel()
        assertNull(vm.uiState.value.panel)
        assertEquals("c", vm.uiState.value.selectedClipId)

        // From the tool bar, on the selected clip.
        assertFalse(vm.uiState.value.canTransitionSelected)
        vm.openPanel(EditorPanel.TRANSITION)
        assertNull(vm.uiState.value.panel)
        vm.selectClip("a")
        assertTrue(vm.uiState.value.canTransitionSelected)
        vm.openPanel(EditorPanel.TRANSITION)
        assertEquals("a", vm.uiState.value.transitionClipId)

        // Selecting a clip leaves the cut.
        vm.selectClip("b")
        assertNull(vm.uiState.value.panel)
        assertEquals("b", vm.uiState.value.selectedClipId)
    }

    @Test
    fun `a picked transition shows at once, plays from just before it and pauses after it`() = runTest(dispatcher) {
        val vm = editor()
        val shows = preview.shown.size
        vm.openTransition("a")

        vm.pickTransition(TransitionType.WHIP)
        advanceUntilIdle()

        assertEquals(Transition(TransitionType.WHIP), vm.clip("a").transition)
        // The preview draws transitions as it plays: no reload.
        assertEquals(shows, preview.shown.size)
        assertEquals(vm.clip("a").transition, preview.liveUpdates.last().clips[0].transition)
        // The cut is at 10 s, in the middle of the half second of whip.
        val reach = 250_000 + VideoEditorViewModel.TRANSITION_LEAD_US
        assertEquals(10_000_000 - reach, preview.seeks.last())
        assertEquals(10_000_000 - reach, vm.playheadUs.value)
        assertTrue(preview.state.value.isPlaying)

        preview.positionUs = 10_500_000
        vm.onPlaybackFrame()
        assertTrue(preview.state.value.isPlaying)
        preview.positionUs = 10_000_000 + reach
        vm.onPlaybackFrame()
        assertFalse(preview.state.value.isPlaying)
        assertEquals(10_000_000 + reach, vm.playheadUs.value)

        // Played by hand from there, the video plays on.
        vm.play()
        preview.positionUs = 12_000_000
        vm.onPlaybackFrame()
        assertTrue(preview.state.value.isPlaying)

        // A plain cut has nothing to play.
        vm.pause()
        val seeks = preview.seeks.size
        vm.pickTransition(null)
        assertNull(vm.clip("a").transition)
        assertEquals(seeks, preview.seeks.size)
        assertFalse(preview.state.value.isPlaying)
    }

    @Test
    fun `a transition's length changes live in one step, plays when let go and stays with a new kind`() = runTest(dispatcher) {
        val vm = editor()
        vm.openTransition("b")
        vm.pickTransition(TransitionType.FADE)

        vm.changeTransitionLength(900_000)
        vm.changeTransitionLength(1_500_000)
        vm.finishTransitionLength()
        advanceUntilIdle()

        assertEquals(Transition(TransitionType.FADE, 1_500_000), vm.clip("b").transition)
        // The cut is at 14 s.
        assertEquals(14_000_000 - 750_000 - VideoEditorViewModel.TRANSITION_LEAD_US, preview.seeks.last())

        vm.pickTransition(TransitionType.ZOOM)
        assertEquals(Transition(TransitionType.ZOOM, 1_500_000), vm.clip("b").transition)

        vm.undo()
        assertEquals(Transition(TransitionType.FADE, 1_500_000), vm.clip("b").transition)
        vm.undo()
        assertEquals(Transition(TransitionType.FADE), vm.clip("b").transition)
        vm.undo()
        assertNull(vm.clip("b").transition)
    }

    @Test
    fun `a transition can go on every cut at once, and so can a plain cut`() = runTest(dispatcher) {
        val vm = editor()
        vm.openTransition("a")
        vm.pickTransition(TransitionType.FLASH)
        val flash = Transition(TransitionType.FLASH)

        vm.applyTransitionToAll()
        assertEquals(EditorMessage.TransitionAppliedToAll, vm.messageFlow.first())
        assertEquals(listOf(flash, flash, null), vm.clips.map { it.transition })

        vm.pickTransition(null)
        vm.applyTransitionToAll()
        assertEquals(EditorMessage.TransitionsRemoved, vm.messageFlow.first())
        assertEquals(listOf(null, null, null), vm.clips.map { it.transition })
        vm.undo()
        assertEquals(listOf(null, flash, null), vm.clips.map { it.transition })
    }

    @Test
    fun `the transition panel closes when its clip comes to end the video`() = runTest(dispatcher) {
        val vm = editor()
        vm.openTransition("b")

        vm.moveClip(fromIndex = 1, toIndex = 2)

        assertEquals(listOf("a", "c", "b"), vm.clips.map { it.id })
        assertNull(vm.uiState.value.panel)
    }

    @Test
    fun `a new canvas shape places the overlays again, in one undo step`() = runTest(dispatcher) {
        val placedOn = mutableListOf<AspectRatio>()
        val vm = editor(
            placeNew = { project, overlay ->
                placedOn += project.canvas.aspect
                overlay.withTransform(Transform(centerY = if (project.canvas.aspect == AspectRatio.RATIO_16_9) 0.7f else 0.5f))
            },
        )
        vm.addText("Go")
        placedOn.clear()

        vm.setCanvas(CanvasSpec(aspect = AspectRatio.RATIO_16_9))
        assertEquals(listOf(AspectRatio.RATIO_16_9), placedOn)
        assertEquals(0.7f, vm.overlays.single().transform.centerY)

        // The same shape in another color or fit leaves the overlays where they are.
        vm.setCanvas(CanvasSpec(aspect = AspectRatio.RATIO_16_9, fit = FitMode.FIT, background = Rgba.WHITE))
        assertEquals(1, placedOn.size)
        assertEquals(CanvasSpec(AspectRatio.RATIO_16_9, FitMode.FIT, Rgba.WHITE), vm.uiState.value.project!!.canvas)

        vm.undo()
        vm.undo()
        assertEquals(CanvasSpec(), vm.uiState.value.project!!.canvas)
        assertEquals(0.5f, vm.overlays.single().transform.centerY)
    }

    @Test
    fun `a chosen song goes under the video, keeps its access and opens its panel`() = runTest(dispatcher) {
        val song = Uri.parse("content://media/anthem")
        songs = mapOf(song to ProbedAudio(song.toString(), "Anthem", 180_000_000))
        val vm = editor()
        vm.selectClip("a")
        val shows = preview.shown.size

        vm.addMusic(song)
        advanceUntilIdle()

        assertEquals(MusicTrack(uri = song.toString(), title = "Anthem", sourceDurationUs = 180_000_000), vm.music)
        assertEquals(listOf(song), kept)
        assertEquals(EditorPanel.MUSIC, vm.uiState.value.panel)
        assertNull(vm.uiState.value.selectedClipId)
        assertNull(vm.uiState.value.work)
        // New sound means a new composition.
        assertEquals(shows + 1, preview.shown.size)
        assertEquals(vm.music, preview.shown.last().first.music)
    }

    @Test
    fun `a new song keeps the old one's settings, and removing music closes its panel`() = runTest(dispatcher) {
        val anthem = Uri.parse("content://media/anthem")
        val warmUp = Uri.parse("content://media/warm-up")
        songs = mapOf(
            anthem to ProbedAudio(anthem.toString(), "Anthem", 180_000_000),
            warmUp to ProbedAudio(warmUp.toString(), "", 60_000_000),
        )
        val vm = editor()
        vm.addMusic(anthem)
        advanceUntilIdle()

        vm.changeMusic(vm.music!!.copy(volume = 0.5f))
        vm.changeMusic(vm.music!!.copy(volume = 0.3f))
        vm.finishContinuousEdit()
        vm.pickMusic(vm.music!!.copy(loop = false, fadeInUs = 2_000_000, startOffsetUs = 30_000_000))
        vm.setVideoVolume(0.6f)
        vm.setVideoVolume(0.2f)
        vm.finishContinuousEdit()
        assertEquals(0.2f, vm.uiState.value.project!!.clipAudioLevel)

        vm.addMusic(warmUp)
        advanceUntilIdle()
        val expected = MusicTrack(
            uri = warmUp.toString(),
            sourceDurationUs = 60_000_000,
            volume = 0.3f,
            fadeInUs = 2_000_000,
            loop = false,
        )
        assertEquals(expected, vm.music)

        vm.removeMusic()
        assertNull(vm.music)
        assertNull(vm.uiState.value.panel)
        vm.undo()
        assertEquals(expected, vm.music)
    }

    @Test
    fun `a song that comes with the app goes under the video in place of the last, with its settings`() = runTest(dispatcher) {
        val anthem = Uri.parse("content://media/anthem")
        songs = mapOf(anthem to ProbedAudio(anthem.toString(), "Anthem", 180_000_000))
        val vm = editor()
        vm.addMusic(anthem)
        advanceUntilIdle()
        vm.pickMusic(vm.music!!.copy(volume = 0.4f, startOffsetUs = 30_000_000, loop = false))
        vm.closePanel()
        val before = vm.music

        vm.chooseSong(MusicLibrary.VICTORY_LAP)
        advanceUntilIdle()

        val victoryLap = MusicTrack(
            uri = "asset:///music/victory-lap.m4a",
            title = "Victory Lap",
            sourceDurationUs = 138_000_000,
            volume = 0.4f,
            loop = false,
        )
        assertEquals(victoryLap, vm.music)
        assertEquals(EditorPanel.MUSIC, vm.uiState.value.panel)
        // The preview plays it once it has settled.
        assertEquals(vm.music, preview.shown.last().first.music)
        // Its access is the app's own: nothing to keep.
        assertEquals(listOf(anthem), kept)

        // The song it has already only opens the panel.
        vm.closePanel()
        vm.chooseSong(MusicLibrary.VICTORY_LAP)
        assertEquals(victoryLap, vm.music)
        assertEquals(EditorPanel.MUSIC, vm.uiState.value.panel)
        vm.undo()
        assertEquals(before, vm.music)
    }

    @Test
    fun `a file that isn't a song adds nothing and says so`() = runTest(dispatcher) {
        val vm = editor()

        vm.addMusic(Uri.parse("content://media/notes"))

        assertEquals(EditorMessage.MusicFailed, vm.messageFlow.first())
        advanceUntilIdle()
        assertNull(vm.music)
        assertTrue(kept.isEmpty())
        assertNull(vm.uiState.value.work)
        assertFalse(vm.uiState.value.canUndo)
    }

    // ---- Keyframes and animations ---------------------------------------------------------------

    @Test
    fun `keyframes are added, eased and taken away at the playhead, one undo step each`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(2_000_000)
        vm.addText("Go")
        val id = vm.overlays.single().id

        // The first one holds the text where it stands.
        vm.addKeyframe()
        assertEquals(listOf(Keyframe(0, Transform())), vm.overlays.single().motion.keyframes)
        // There's one there already.
        vm.addKeyframe()
        assertEquals(1, vm.overlays.single().motion.keyframes.size)

        // With keyframes, a finger moves the text at the playhead: at a new keyframe there, in one step.
        vm.moveTo(4_000_000)
        vm.transformOverlay(id, Transform(centerX = 0.8f))
        vm.transformOverlay(id, Transform(centerX = 0.9f))
        vm.finishContinuousEdit()
        val text = vm.overlays.single()
        assertEquals(Transform(), text.transform)
        assertEquals(listOf(Transform(), Transform(centerX = 0.9f)), text.motion.keyframes.map { it.transform })
        assertEquals(listOf(0L, 2_000_000L), text.motion.keyframes.map { it.atUs })

        vm.moveTo(2_000_000)
        vm.setKeyframeEasing(Easing.EASE_OUT)
        assertEquals(Easing.EASE_OUT, vm.overlays.single().motion.keyframes[0].easing)

        vm.removeKeyframe()
        assertEquals(listOf(2_000_000L), vm.overlays.single().motion.keyframes.map { it.atUs })
        // Without its last keyframe, the text stays where that one held it.
        vm.moveTo(4_000_000)
        vm.removeKeyframe()
        assertEquals(Motion.NONE, vm.overlays.single().motion)
        assertEquals(Transform(centerX = 0.9f), vm.overlays.single().transform)

        repeat(2) { vm.undo() }
        assertEquals(Easing.EASE_OUT, vm.overlays.single().motion.keyframes[0].easing)
        repeat(2) { vm.undo() }
        assertEquals(listOf(Keyframe(0, Transform())), vm.overlays.single().motion.keyframes)
        vm.undo()
        assertEquals(Motion.NONE, vm.overlays.single().motion)
    }

    @Test
    fun `the playhead steps from keyframe to keyframe, and clearing them leaves the overlay where it is`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(2_000_000)
        vm.addText("Go")
        val id = vm.overlays.single().id
        vm.addKeyframe()
        vm.moveTo(4_000_000)
        vm.transformOverlay(id, Transform(centerX = 0.9f))
        vm.finishContinuousEdit()

        vm.previousKeyframe()
        assertEquals(2_000_000L, vm.playheadUs.value)
        assertEquals(2_000_000L, preview.positionUs)
        // There's none before the first, or after the last.
        vm.previousKeyframe()
        assertEquals(2_000_000L, vm.playheadUs.value)
        vm.nextKeyframe()
        assertEquals(4_000_000L, vm.playheadUs.value)
        assertEquals(4_000_000L, preview.positionUs)
        vm.nextKeyframe()
        assertEquals(4_000_000L, vm.playheadUs.value)

        // Halfway between them, the text is halfway across.
        vm.moveTo(3_000_000)
        vm.clearKeyframes()
        val text = vm.overlays.single()
        assertTrue(text.motion.keyframes.isEmpty())
        assertEquals(0.7f, text.transform.centerX, 0.0001f)
        vm.undo()
        assertEquals(2, vm.overlays.single().motion.keyframes.size)

        // Keyframes belong to the selected overlay: with none, there's nothing to change.
        vm.selectOverlay(null)
        vm.moveTo(2_500_000)
        vm.addKeyframe()
        vm.clearKeyframes()
        assertEquals(2, vm.overlays.single().motion.keyframes.size)
    }

    @Test
    fun `the opacity slider is one undo step, setting it throughout or, with keyframes, at the playhead`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(2_000_000)
        vm.addText("Go")

        vm.setOverlayOpacity(0.8f)
        vm.setOverlayOpacity(0.4f)
        vm.finishContinuousEdit()
        assertEquals(0.4f, vm.overlays.single().motion.opacity)

        // The first keyframe holds it as solid as it is.
        vm.addKeyframe()
        vm.moveTo(4_000_000)
        vm.setOverlayOpacity(-1f)
        vm.finishContinuousEdit()
        assertEquals(listOf(0.4f, 0f), vm.overlays.single().motion.keyframes.map { it.opacity })

        vm.undo()
        assertEquals(listOf(0.4f), vm.overlays.single().motion.keyframes.map { it.opacity })
        repeat(2) { vm.undo() }
        assertEquals(Motion.NONE, vm.overlays.single().motion)
    }

    // ---- Clip keyframes: zoom and pan, look, volume ---------------------------------------------

    @Test
    fun `fingers on the preview zoom and move a clip's picture, one undo step per gesture`() = runTest(dispatcher) {
        val vm = editor()
        vm.selectClip("c")
        vm.openPanel(EditorPanel.FRAMING)
        // The playhead comes onto the photo, for the preview to show it.
        assertEquals(14_000_000L, vm.playheadUs.value)
        assertEquals(ClipProperty.FRAMING, vm.uiState.value.keyedProperty)
        advanceUntilIdle()
        val shows = preview.shown.size

        // Pinched twice as large around the middle of the frame, in two moves.
        vm.frameClip(FramingGesture(dx = 0f, dy = 0f, zoom = 1.5f, centerX = 0.5f, centerY = 0.5f))
        vm.frameClip(FramingGesture(dx = 0f, dy = 0f, zoom = 4f / 3f, centerX = 0.5f, centerY = 0.5f))
        assertFalse("undo waits for the fingers to lift", vm.uiState.value.canUndo)
        vm.finishContinuousEdit()
        advanceUntilIdle()
        // Without keyframes, the whole photo is framed that way.
        assertEquals(2f, vm.clip("c").framing.zoom, 1e-4f)
        assertEquals(0.5f, vm.clip("c").framing.focusX, 1e-4f)
        assertEquals(shows, preview.shown.size)
        assertEquals(vm.clip("c").framing, preview.liveUpdates.last().clips[2].framing)

        // The 4:3 photo fills the 9:16 frame 2.37 frames wide, so twice as large it's 4.74: dragged half a frame to
        // the right, the frame's middle is 0.105 further left on it.
        vm.frameClip(FramingGesture(dx = 0.5f, dy = 0f, zoom = 1f, centerX = 0.5f, centerY = 0.5f))
        vm.finishContinuousEdit()
        assertEquals(0.5f - 0.5f / (2 * (4f / 3f) / (9f / 16f)), vm.clip("c").framing.focusX, 1e-4f)
        // It can't be dragged past its edge.
        vm.frameClip(FramingGesture(dx = 5f, dy = 5f, zoom = 1f, centerX = 0.5f, centerY = 0.5f))
        vm.finishContinuousEdit()
        val edge = vm.clip("c").framing
        assertEquals(0.5f / (2 * (4f / 3f) / (9f / 16f)), edge.focusX, 1e-4f)
        assertEquals(0.25f, edge.focusY, 1e-4f)

        repeat(2) { vm.undo() }
        assertEquals(2f, vm.clip("c").framing.zoom, 1e-4f)
        assertEquals(0.5f, vm.clip("c").framing.focusX, 1e-4f)
        vm.undo()
        assertEquals(Framing.NONE, vm.clip("c").framing)
    }

    @Test
    fun `with framing keyframes, the picture is framed at the playhead, and the slider zooms it there`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(15_000_000)
        vm.openPanel(EditorPanel.FRAMING)
        assertEquals("c", vm.uiState.value.selectedClipId)

        vm.addKeyframe()
        vm.moveTo(16_000_000)
        vm.setZoom(3f)
        vm.finishContinuousEdit()
        // A photo's keyframes are at times since it started.
        val keys = vm.clip("c").keyframes.framing
        assertEquals(listOf(1_000_000L, 2_000_000L), keys.map { it.atUs })
        assertEquals(listOf(1f, 3f), keys.map { it.value.zoom })
        assertEquals(Framing.NONE, vm.clip("c").framing)

        // Moved a second time at the same keyframe: no new one.
        vm.frameClip(FramingGesture(dx = 0f, dy = 0f, zoom = 0.5f, centerX = 0.5f, centerY = 0.5f))
        vm.finishContinuousEdit()
        assertEquals(listOf(1f, 1.5f), vm.clip("c").keyframes.framing.map { it.value.zoom })
        assertEquals(1.25f, ClipKeyEdits.framingAt(vm.uiState.value.project!!, "c", 15_500_000)!!.zoom, 0.1f)
    }

    @Test
    fun `a camera move over the whole clip plays as it's picked, and reset takes the framing away`() = runTest(dispatcher) {
        val vm = editor()
        vm.selectClip("b")
        vm.openPanel(EditorPanel.FRAMING)
        assertEquals(10_000_000L, vm.playheadUs.value)

        vm.applyFramingPreset(FramingPreset.ZOOM_IN)
        advanceUntilIdle()
        val keys = vm.clip("b").keyframes.framing
        assertEquals(listOf(0L, 4_000_000L), keys.map { it.atUs })
        assertEquals(listOf(1f, ClipKeyEdits.PRESET_ZOOM), keys.map { it.value.zoom })
        assertTrue(preview.state.value.isPlaying)
        assertEquals(10_000_000L, preview.seeks.last())
        // Once the clip has played, it goes back to its start.
        preview.positionUs = 14_000_000
        vm.onPlaybackFrame()
        advanceUntilIdle()
        assertFalse(preview.state.value.isPlaying)
        assertEquals(10_000_000L, vm.playheadUs.value)

        vm.moveTo(12_000_000)
        vm.resetFraming()
        assertEquals(ClipKeyframes.NONE, vm.clip("b").keyframes)
        assertEquals(Framing.NONE, vm.clip("b").framing)
        vm.undo()
        assertEquals(keys, vm.clip("b").keyframes.framing)
    }

    @Test
    fun `the keyframe buttons work on what the open panel sets about the selected clip`() = runTest(dispatcher) {
        val vm = editor()
        vm.selectClip("a")
        vm.moveTo(2_000_000)
        // With no panel open, or one about the cut rather than the clip, there's nothing for them to work on.
        vm.addKeyframe()
        vm.openPanel(EditorPanel.TRANSITION)
        assertNull(vm.uiState.value.keyedProperty)
        vm.addKeyframe()
        assertEquals(ClipKeyframes.NONE, vm.clip("a").keyframes)

        // Looks: a keyframe holding the look, then a new filter at a new one.
        vm.openPanel(EditorPanel.LOOK)
        vm.addKeyframe()
        vm.moveTo(6_000_000)
        vm.pickLook(Look(filter = FilterId.VIVID))
        assertEquals(listOf(2_000_000L, 6_000_000L), vm.clip("a").keyframes.look.map { it.atUs })
        assertEquals(listOf(Look(), Look(filter = FilterId.VIVID)), vm.clip("a").keyframes.look.map { it.value })
        assertEquals(Look(), vm.clip("a").look)
        vm.setKeyframeEasing(Easing.HOLD)
        vm.previousKeyframe()
        assertEquals(2_000_000L, vm.playheadUs.value)
        vm.setKeyframeEasing(Easing.LINEAR)
        assertEquals(listOf(Easing.LINEAR, Easing.HOLD), vm.clip("a").keyframes.look.map { it.easing })
        vm.nextKeyframe()
        assertEquals(6_000_000L, vm.playheadUs.value)

        // The volume's are its own.
        vm.openPanel(EditorPanel.VOLUME)
        vm.moveTo(4_000_000)
        vm.addKeyframe()
        vm.moveTo(8_000_000)
        vm.setVolume(0.2f, final = true)
        assertEquals(listOf(1f, 0.2f), vm.clip("a").keyframes.volume.map { it.value })
        assertEquals(1f, vm.clip("a").volume)
        // Muting sets the keyframe at the playhead too.
        vm.moveTo(4_000_000)
        vm.toggleMute()
        assertEquals(listOf(0f, 0.2f), vm.clip("a").keyframes.volume.map { it.value })
        vm.removeKeyframe()
        assertEquals(listOf(8_000_000L), vm.clip("a").keyframes.volume.map { it.atUs })
        // Without its last keyframe, the clip keeps the volume it held.
        vm.clearKeyframes()
        assertTrue(vm.clip("a").keyframes.volume.isEmpty())
        assertEquals(0.2f, vm.clip("a").volume)
        assertEquals(2, vm.clip("a").keyframes.look.size)

        // Where the clip doesn't show, nothing changes.
        vm.moveTo(12_000_000)
        vm.addKeyframe()
        assertTrue(vm.clip("a").keyframes.volume.isEmpty())
    }

    @Test
    fun `a keyed look goes on every other clip as it is at the playhead`() = runTest(dispatcher) {
        val vm = editor()
        vm.selectClip("a")
        vm.openPanel(EditorPanel.LOOK)
        vm.addKeyframe()
        vm.moveTo(6_000_000)
        val vivid = Look(filter = FilterId.VIVID, adjustments = Adjustments(warmth = 0.2f))
        vm.pickLook(vivid)

        vm.applyLookToAll()
        assertEquals(EditorMessage.LookAppliedToAll, vm.messageFlow.first())
        assertEquals(listOf(vivid, vivid), listOf(vm.clip("b").look, vm.clip("c").look))
        // The clip keeps its own keyframes.
        assertEquals(2, vm.clip("a").keyframes.look.size)
        assertEquals(Look(), vm.clip("a").look)
    }

    @Test
    fun `an animation in plays as it's picked, and the playhead stays where the overlay has come in`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(2_000_000)
        vm.addText("Go")
        vm.moveTo(4_000_000)

        vm.pickAnimation(entering = true, AnimationKind.FADE)
        advanceUntilIdle()

        assertEquals(Animation(AnimationKind.FADE), vm.overlays.single().motion.enter)
        assertEquals(2_000_000L, preview.seeks.last())
        assertTrue(preview.state.value.isPlaying)
        preview.positionUs = 2_300_000
        vm.onPlaybackFrame()
        assertTrue(preview.state.value.isPlaying)
        // A frame late, it pauses, back where the fade has ended.
        preview.positionUs = 2_633_333
        vm.onPlaybackFrame()
        advanceUntilIdle()
        assertFalse(preview.state.value.isPlaying)
        assertEquals(2_600_000L, vm.playheadUs.value)
        assertEquals(2_600_000L, preview.positionUs)

        // An animation out plays from a little before it, then the playhead goes back to where it starts.
        vm.pickAnimation(entering = false, AnimationKind.SLIDE_DOWN)
        advanceUntilIdle()
        assertEquals(Animation(AnimationKind.SLIDE_DOWN), vm.overlays.single().motion.exit)
        assertEquals(4_400_000 - VideoEditorViewModel.ANIMATION_LEAD_US, preview.seeks.last())
        assertTrue(preview.state.value.isPlaying)
        preview.positionUs = 5_000_000
        vm.onPlaybackFrame()
        advanceUntilIdle()
        assertFalse(preview.state.value.isPlaying)
        assertEquals(4_400_000L, vm.playheadUs.value)

        // No animation has nothing to play.
        val seeks = preview.seeks.size
        vm.pickAnimation(entering = true, null)
        assertNull(vm.overlays.single().motion.enter)
        assertEquals(seeks, preview.seeks.size)
        assertFalse(preview.state.value.isPlaying)
    }

    @Test
    fun `an animation's length changes in one step, plays when let go, and stays with a new kind`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(2_000_000)
        vm.addText("Go")
        vm.pickAnimation(entering = true, AnimationKind.FADE)
        vm.pause()

        vm.changeAnimationLength(entering = true, 1_000_000)
        vm.changeAnimationLength(entering = true, 1_500_000)
        vm.finishAnimationLength(entering = true)
        advanceUntilIdle()

        assertEquals(Animation(AnimationKind.FADE, 1_500_000), vm.overlays.single().motion.enter)
        assertEquals(2_000_000L, preview.seeks.last())
        assertTrue(preview.state.value.isPlaying)
        preview.positionUs = 3_500_000
        vm.onPlaybackFrame()
        assertFalse(preview.state.value.isPlaying)
        assertEquals(3_500_000L, vm.playheadUs.value)

        vm.pickAnimation(entering = true, AnimationKind.POP)
        assertEquals(Animation(AnimationKind.POP, 1_500_000), vm.overlays.single().motion.enter)

        vm.undo()
        assertEquals(Animation(AnimationKind.FADE, 1_500_000), vm.overlays.single().motion.enter)
        vm.undo()
        assertEquals(Animation(AnimationKind.FADE), vm.overlays.single().motion.enter)
    }

    @Test
    fun `a movement to repeat plays two rounds from the playhead, then goes back`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(2_000_000)
        vm.addText("Go")
        vm.moveTo(3_000_000)

        vm.pickLoop(LoopKind.SHAKE)
        advanceUntilIdle()

        assertEquals(LoopAnimation(LoopKind.SHAKE), vm.overlays.single().motion.loop)
        assertEquals(3_000_000L, preview.seeks.last())
        assertTrue(preview.state.value.isPlaying)
        // A shake takes 0.3 s.
        preview.positionUs = 3_600_000
        vm.onPlaybackFrame()
        advanceUntilIdle()
        assertFalse(preview.state.value.isPlaying)
        assertEquals(3_000_000L, vm.playheadUs.value)

        // Twice as fast, two rounds take half as long.
        vm.changeLoopSpeed(1.5f)
        vm.changeLoopSpeed(2f)
        vm.finishLoopSpeed()
        assertEquals(LoopAnimation(LoopKind.SHAKE, 2f), vm.overlays.single().motion.loop)
        assertTrue(preview.state.value.isPlaying)
        preview.positionUs = 3_300_000
        vm.onPlaybackFrame()
        assertFalse(preview.state.value.isPlaying)

        // Another kind keeps the speed.
        vm.pickLoop(LoopKind.PULSE)
        assertEquals(LoopAnimation(LoopKind.PULSE, 2f), vm.overlays.single().motion.loop)
        vm.pause()
        vm.pickLoop(null)
        assertNull(vm.overlays.single().motion.loop)
        assertFalse(preview.state.value.isPlaying)
        repeat(3) { vm.undo() }
        assertEquals(LoopAnimation(LoopKind.SHAKE), vm.overlays.single().motion.loop)
    }

    @Test
    fun `a ready-made text style is one step, and plays as it comes in and does what it repeats`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(2_000_000)
        vm.addText("Go")
        val plain = vm.overlays.single()
        vm.moveTo(4_000_000)

        vm.pickTextStyle(TextPreset.VOLT)
        advanceUntilIdle()

        val volt = vm.overlays.single() as TextOverlay
        assertEquals(TextPreset.VOLT, TextPresets.presetOf(volt, animated = true))
        assertEquals("Go", volt.text)
        assertEquals(2_000_000L, preview.seeks.last())
        assertTrue(preview.state.value.isPlaying)
        // Its letters have come in, and light starts to pass over them.
        val settledUs = OverlayMotion.settledAtUs(volt)
        assertTrue(settledUs > 2_000_000)
        preview.positionUs = settledUs + 1_000_000
        vm.onPlaybackFrame()
        assertTrue(preview.state.value.isPlaying)
        // The light would pass until after the text's end: that's where it pauses, back where all of it shows.
        preview.positionUs = 4_999_999
        vm.onPlaybackFrame()
        advanceUntilIdle()
        assertFalse(preview.state.value.isPlaying)
        assertEquals(settledUs, vm.playheadUs.value)

        // Tapped again, it plays again; that's no change.
        val seeks = preview.seeks.size
        vm.pickTextStyle(TextPreset.VOLT)
        assertTrue(preview.seeks.size > seeks)
        assertEquals(2_000_000L, preview.seeks.last())
        assertTrue(preview.state.value.isPlaying)
        vm.pause()
        vm.undo()
        assertEquals(plain, vm.overlays.single())

        // A plain text has nothing to play.
        val before = preview.seeks.size
        vm.pickTextStyle(TextPreset.PLAIN)
        assertEquals(before, preview.seeks.size)
        assertFalse(preview.state.value.isPlaying)
        // Only a text has one.
        vm.selectOverlay(null)
        vm.pickTextStyle(TextPreset.GOLD)
        assertEquals(plain, vm.overlays.single())
    }

    @Test
    fun `a neon sign is shown once it has flickered on`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(2_000_000)
        vm.addText("Go")
        vm.pickTextStyle(TextPreset.NEON)
        vm.pause()
        val sign = vm.overlays.single()
        vm.selectOverlay(null)
        vm.moveTo(12_000_000)

        vm.selectOverlay(sign.id)

        assertTrue(vm.playheadUs.value > 2_000_000)
        assertNull(OverlayMotion.poseAt(sign, vm.playheadUs.value).text)
        assertEquals(1f, OverlayMotion.poseAt(sign, vm.playheadUs.value).opacity)
    }

    @Test
    fun `selecting an overlay that comes in with an animation shows it once it's in`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(2_000_000)
        vm.addText("Go")
        val id = vm.overlays.single().id
        vm.pickAnimation(entering = true, AnimationKind.ZOOM)
        vm.pause()
        vm.selectOverlay(null)
        vm.moveTo(12_000_000)

        vm.selectOverlay(id)

        assertEquals(2_600_000L, vm.playheadUs.value)
        assertEquals(2_600_000L, preview.positionUs)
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

    /** Clip a filmed from the run's second minute on. */
    private val filmed = project.copy(clips = listOf(clipA.copy(recordedAtEpochMs = TestFit.START_MS + 60_000), clipB, clipC))

    private suspend fun TestScope.linked(): VideoEditorViewModel {
        val vm = editor(saved = filmed, activities = activityServices())
        vm.openActivity()
        vm.pickActivityFile(Uri.parse("content://files/run"))
        advanceUntilIdle()
        return vm
    }

    @Test
    fun `links a watch activity and adds its live stats and route`() = runTest(dispatcher) {
        val vm = editor(saved = filmed, activities = activityServices())

        vm.openActivity()
        assertTrue(vm.activityPicker!!.state.value.open)
        vm.pickActivityFile(Uri.parse("content://files/run"))
        advanceUntilIdle()

        val state = vm.uiState.value
        val link = state.project!!.activity!!
        assertEquals("Morning run", link.name)
        assertEquals(EditorPanel.ACTIVITY, state.panel)
        assertNotNull(state.activityTrack)
        assertFalse(state.activityUnreadable)
        assertFalse(vm.activityPicker.state.value.open)
        assertEquals(EditorMessage.ActivityLinked, vm.messageFlow.first())

        vm.addLiveStats()
        advanceUntilIdle()
        vm.addRoute(RouteStyle.ELEVATION)
        val stats = vm.overlays.filterIsInstance<StatsOverlay>().single()
        assertEquals(StatsSource.ACTIVITY, stats.source)
        assertEquals(listOf(StatType.DISTANCE, StatType.TIME, StatType.PACE, StatType.HEART_RATE), stats.fields.map { it.stat })
        assertEquals(RouteStyle.ELEVATION, vm.overlays.filterIsInstance<RouteOverlay>().single().style)

        // Unlinking takes the overlays that showed the activity with it, in one step.
        vm.unlinkActivity()
        assertNull(vm.uiState.value.project!!.activity)
        assertTrue(vm.overlays.isEmpty())
        assertNull(vm.uiState.value.activityTrack)
        vm.undo()
        advanceUntilIdle()
        assertEquals(link, vm.uiState.value.project!!.activity)
        assertEquals(2, vm.overlays.size)
        assertNotNull(vm.uiState.value.activityTrack)
    }

    @Test
    fun `the watch tool opens the linked activity`() = runTest(dispatcher) {
        val vm = linked()
        vm.closePanel()

        vm.openActivity()

        assertEquals(EditorPanel.ACTIVITY, vm.uiState.value.panel)
        assertFalse(vm.activityPicker!!.state.value.open)
    }

    @Test
    fun `lines the footage up with the watch timer`() = runTest(dispatcher) {
        val vm = linked()
        vm.moveTo(5_000_000)
        assertEquals(65_000L, vm.activityTimerAtPlayhead())

        vm.syncActivityAt(timerMs = 70_000)
        assertEquals(70_000L, vm.activityTimerAtPlayhead())

        vm.nudgeActivity(-1_000)
        assertEquals(69_000L, vm.activityTimerAtPlayhead())

        vm.resetActivitySync()
        assertEquals(65_000L, vm.activityTimerAtPlayhead())

        vm.setActivityOffset(10_000)
        assertEquals(75_000L, vm.activityTimerAtPlayhead())
    }

    @Test
    fun `says when the watch timer never showed a time`() = runTest(dispatcher) {
        val vm = linked()
        assertEquals(EditorMessage.ActivityLinked, vm.messageFlow.first())
        vm.moveTo(5_000_000)

        vm.syncActivityAt(timerMs = 60 * 60_000)

        assertEquals(EditorMessage.ActivityTimeNotFound, vm.messageFlow.first())
        assertEquals(65_000L, vm.activityTimerAtPlayhead())
    }

    @Test
    fun `footage outside the activity shows no watch data`() = runTest(dispatcher) {
        val vm = linked()

        // Clip b has no recording time.
        vm.moveTo(12_000_000)

        assertNull(vm.activityTimerAtPlayhead())
    }

    // ---- Voice-overs ----------------------------------------------------------------------------

    private val VideoEditorViewModel.voiceOvers: List<VoiceOver> get() = uiState.value.project!!.voiceOvers

    @Test
    fun `a voice-over records from the playhead while the video plays without sound, and goes where it started`() =
        runTest(dispatcher) {
            val vm = editor()
            vm.moveTo(2_000_000)
            vm.openPanel(EditorPanel.VOICE)

            vm.startVoiceOver()

            assertEquals(VoiceRecording(), vm.uiState.value.recording)
            assertTrue(vm.uiState.value.busy)
            assertTrue(preview.silent)
            assertTrue(preview.mutableState.value.playWhenReady)
            assertEquals(2_000_000L, preview.seeks.last())
            // The video has moved on a little by the time the microphone starts: the voice goes from there.
            preview.positionUs = 2_100_000
            advanceUntilIdle()
            assertEquals(VoiceRecording(startUs = 2_100_000), vm.uiState.value.recording)
            val file = File(projects.projectDir("p1"), "voice/id0.m4a")
            assertEquals(file, recorder.file)
            assertEquals(0.5f, vm.voiceLevel())

            preview.positionUs = 5_100_000
            vm.stopVoiceOver()
            assertTrue(vm.uiState.value.recording!!.saving)
            advanceUntilIdle()

            val voice = VoiceOver("id0", Uri.fromFile(file).toString(), startUs = 2_100_000, durationUs = 3_000_000)
            assertEquals(listOf(voice), vm.voiceOvers)
            assertTrue(file.exists())
            val state = vm.uiState.value
            assertNull(state.recording)
            assertFalse(state.busy)
            // Selected, to show where it went, with the panel open for another take.
            assertEquals("id0", state.selectedVoiceId)
            assertEquals(EditorPanel.VOICE, state.panel)
            assertFalse(preview.silent)
            assertFalse(preview.mutableState.value.playWhenReady)
            assertEquals(5_100_000L, vm.playheadUs.value)
            assertEquals(0f, vm.voiceLevel())
            assertEquals(listOf(voice), preview.shown.last().first.voiceOvers)

            vm.undo()
            assertTrue(vm.voiceOvers.isEmpty())
            assertNull(vm.uiState.value.selectedVoiceId)
        }

    @Test
    fun `at the end of the video, a voice-over records from the start`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(17_000_000)

        vm.startVoiceOver()

        assertEquals(0L, vm.playheadUs.value)
        assertEquals(0L, preview.seeks.last())
    }

    @Test
    fun `pausing the video stops the recording, and so does its end`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(1_000_000)
        vm.startVoiceOver()
        advanceUntilIdle()

        vm.togglePlayback()
        advanceUntilIdle()

        assertNull(vm.uiState.value.recording)
        assertEquals(listOf(1_000_000L), vm.voiceOvers.map { it.startUs })

        vm.moveTo(15_000_000)
        vm.startVoiceOver()
        advanceUntilIdle()
        preview.mutableState.update { it.copy(isPlaying = false, hasEnded = true) }
        advanceUntilIdle()

        assertNull(vm.uiState.value.recording)
        assertEquals(listOf(1_000_000L, 15_000_000L), vm.voiceOvers.map { it.startUs })
    }

    @Test
    fun `closing the panel while recording keeps the voice-over, without selecting it`() = runTest(dispatcher) {
        val vm = editor()
        vm.openPanel(EditorPanel.VOICE)
        vm.startVoiceOver()
        advanceUntilIdle()

        vm.closePanel()
        advanceUntilIdle()

        assertEquals(1, vm.voiceOvers.size)
        assertNull(vm.uiState.value.panel)
        assertNull(vm.uiState.value.selectedVoiceId)
    }

    @Test
    fun `a recording too short to keep is let go, and one with nothing in it says it failed`() = runTest(dispatcher) {
        val vm = editor()
        vm.startVoiceOver()
        advanceUntilIdle()
        val file = recorder.file!!
        recorder.lengthUs = 100_000

        vm.stopVoiceOver()
        advanceUntilIdle()

        assertEquals(EditorMessage.VoiceTooShort, vm.messageFlow.first())
        assertTrue(vm.voiceOvers.isEmpty())
        assertFalse(file.exists())
        assertFalse(vm.uiState.value.canUndo)

        recorder.lengthUs = null
        vm.startVoiceOver()
        advanceUntilIdle()
        vm.stopVoiceOver()
        advanceUntilIdle()

        assertEquals(EditorMessage.RecordFailed, vm.messageFlow.first())
        assertTrue(vm.voiceOvers.isEmpty())
        assertNull(vm.uiState.value.recording)
    }

    @Test
    fun `a microphone that won't start, or a video that won't play, records nothing and says so`() = runTest(dispatcher) {
        val vm = editor()
        recorder.startFailure = IOException("The microphone is busy")

        vm.startVoiceOver()
        advanceUntilIdle()

        assertEquals(EditorMessage.RecordFailed, vm.messageFlow.first())
        assertNull(vm.uiState.value.recording)
        assertFalse(preview.silent)
        assertFalse(preview.mutableState.value.playWhenReady)

        recorder.startFailure = null
        preview.startsPlaying = false
        vm.startVoiceOver()
        advanceUntilIdle()

        assertEquals(EditorMessage.RecordFailed, vm.messageFlow.first())
        assertNull(vm.uiState.value.recording)
        assertNull(recorder.file)
        assertTrue(vm.voiceOvers.isEmpty())
    }

    @Test
    fun `pausing before the microphone starts lets the recording go`() = runTest(dispatcher) {
        val vm = editor()

        vm.startVoiceOver()
        vm.pause()
        advanceUntilIdle()

        assertNull(vm.uiState.value.recording)
        assertNull(recorder.file)
        assertTrue(vm.voiceOvers.isEmpty())
        assertFalse(preview.silent)
    }

    @Test
    fun `while recording, undo, playback and another recording wait`() = runTest(dispatcher) {
        val vm = editor()
        vm.moveTo(4_000_000)
        vm.split()
        vm.startVoiceOver()
        advanceUntilIdle()
        val recording = vm.uiState.value.recording

        vm.undo()
        vm.startVoiceOver()

        assertEquals(4, vm.clips.size)
        assertEquals(recording, vm.uiState.value.recording)

        vm.stopVoiceOver()
        // The video waits while the recording is kept.
        vm.play()
        assertFalse(preview.mutableState.value.playWhenReady)
        advanceUntilIdle()
        assertEquals(1, vm.voiceOvers.size)
        assertEquals(4, vm.clips.size)
    }

    @Test
    fun `a voice-over is selected, moved and made quieter, one undo step each, and deleted`() = runTest(dispatcher) {
        val voice = VoiceOver("v1", "file:///projects/p1/voice/v1.m4a", startUs = 1_000_000, durationUs = 2_000_000)
        val vm = editor(saved = project.copy(voiceOvers = listOf(voice)))
        vm.selectClip("a")

        vm.selectVoice("v1")

        assertEquals(voice, vm.uiState.value.selectedVoice)
        assertNull(vm.uiState.value.selectedClipId)

        vm.moveVoice("v1", 3_000_000)
        vm.moveVoice("v1", 4_000_000)
        vm.finishContinuousEdit()
        vm.setVoiceVolume(0.6f)
        vm.setVoiceVolume(0.4f)
        vm.finishContinuousEdit()

        assertEquals(voice.copy(startUs = 4_000_000, volume = 0.4f), vm.voiceOvers.single())

        vm.deleteSelectedVoice()
        assertTrue(vm.voiceOvers.isEmpty())
        assertNull(vm.uiState.value.selectedVoiceId)

        vm.undo()
        assertEquals(voice.copy(startUs = 4_000_000, volume = 0.4f), vm.voiceOvers.single())
        vm.undo()
        assertEquals(voice.copy(startUs = 4_000_000), vm.voiceOvers.single())
        vm.undo()
        assertEquals(voice, vm.voiceOvers.single())

        // Selecting something else lets go of it.
        vm.selectVoice("v1")
        vm.selectOverlay(null)
        assertEquals("v1", vm.uiState.value.selectedVoiceId)
        vm.selectClip("b")
        assertNull(vm.uiState.value.selectedVoiceId)
    }

    @Test
    fun `the music goes down under voice-overs, unless it's told not to`() = runTest(dispatcher) {
        val song = Uri.parse("content://media/anthem")
        songs = mapOf(song to ProbedAudio(song.toString(), "Anthem", 180_000_000))
        val vm = editor()
        vm.addMusic(song)
        advanceUntilIdle()
        assertTrue(vm.music!!.duckUnderVoice)

        vm.setDuckMusic(false)

        assertFalse(vm.music!!.duckUnderVoice)
        vm.undo()
        assertTrue(vm.music!!.duckUnderVoice)
    }

    @Test
    fun `recordings that no version of the project uses are deleted when it opens`() = runTest(dispatcher) {
        val folder = File(projects.projectDir("p1"), "voice").apply { mkdirs() }
        val used = File(folder, "used.m4a").apply { writeBytes(byteArrayOf(1)) }
        val unused = File(folder, "unused.m4a").apply { writeBytes(byteArrayOf(1)) }
        val voice = VoiceOver("used", Uri.fromFile(used).toString(), startUs = 0, durationUs = 1_000_000)

        editor(saved = project.copy(voiceOvers = listOf(voice)))

        assertTrue(used.exists())
        assertFalse(unused.exists())
    }
}
