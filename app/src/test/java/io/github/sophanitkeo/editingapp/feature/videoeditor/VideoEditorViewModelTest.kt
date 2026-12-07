package io.github.sophanitkeo.editingapp.feature.videoeditor

import android.net.Uri
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.store.ProjectStore
import io.github.sophanitkeo.editingapp.data.ProbedMedia
import io.github.sophanitkeo.editingapp.data.ProjectFactory
import io.github.sophanitkeo.editingapp.data.ProjectRepository
import io.github.sophanitkeo.editingapp.media.PreviewState
import io.github.sophanitkeo.editingapp.media.ProjectPreview
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

/** Stands in for the Media3 preview: records what the editor asks of it. */
private class FakePreview : ProjectPreview {
    override val player: Player? = null
    val mutableState = MutableStateFlow(PreviewState(isReady = true))
    override val state: StateFlow<PreviewState> = mutableState
    override var positionUs: Long = 0
    val shown = mutableListOf<Pair<VideoProject, Long>>()
    val seeks = mutableListOf<Long>()
    var scrubModeOn = false
    var released = false

    override fun show(project: VideoProject, positionUs: Long) {
        shown += project to positionUs
        this.positionUs = positionUs
    }

    override fun play() = mutableState.update { it.copy(isPlaying = true, playWhenReady = true, hasEnded = false) }

    override fun pause() = mutableState.update { it.copy(isPlaying = false, playWhenReady = false) }

    override fun seekTo(positionUs: Long) {
        seeks += positionUs
        this.positionUs = positionUs
    }

    override fun setScrubbing(scrubbing: Boolean) {
        scrubModeOn = scrubbing
    }

    override fun release() {
        released = true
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

    private suspend fun TestScope.editor(saved: VideoProject? = project): VideoEditorViewModel {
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
                    now = { 5_000L },
                )
            }
        }
        val viewModel = ViewModelProvider.create(store, factory)[VideoEditorViewModel::class]
        advanceUntilIdle()
        return viewModel
    }

    private val VideoEditorViewModel.clips: List<Clip> get() = uiState.value.project!!.clips

    private fun VideoEditorViewModel.clip(id: String): Clip = clips.first { it.id == id }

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
}
