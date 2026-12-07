package io.github.sophanitkeo.editingapp.feature.videoeditor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.ExportSettings
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.Resolution
import io.github.sophanitkeo.editingapp.core.model.VideoCodec
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.export.ExportChoices
import io.github.sophanitkeo.editingapp.export.ExportFailure
import io.github.sophanitkeo.editingapp.export.ExportStatus
import io.github.sophanitkeo.editingapp.export.SavedVideo
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class ExportSheetScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val project = VideoProject(
        id = "p",
        name = "Club final",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        clips = listOf(
            Clip.video("a", "content://media/a", 30_000_000, MediaInfo(3840, 2160, frameRate = 60f, hasAudio = true)),
            Clip.video("b", "content://media/b", 12_000_000, MediaInfo(1920, 1080, frameRate = 30f, hasAudio = true)),
        ),
    )
    private val everything = ExportChoices(
        resolutions = listOf(Resolution.P720, Resolution.P1080, Resolution.P2160),
        codecs = listOf(VideoCodec.H264, VideoCodec.HEVC),
    )

    /** The sheet as it sits over the editor: rounded, on a dimmed background. */
    private fun show(state: ExportUiState, actions: ExportActions = ExportActions()) {
        compose.setContent {
            EditingAppTheme {
                Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.BottomCenter) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Column {
                            Box(
                                Modifier
                                    .padding(vertical = 22.dp)
                                    .size(32.dp, 4.dp)
                                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(2.dp))
                                    .align(Alignment.CenterHorizontally),
                            )
                            ExportSheetContent(project, state, actions)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun settings() {
        var picked: ExportSettings? = null
        var exported = false
        show(
            ExportUiState(sheetOpen = true, choices = everything),
            ExportActions(onSettingsChange = { picked = it }, onExport = { exported = true }),
        )
        // 42 s at about 6.4 Mbit/s. The size is rounded as Android shows file sizes.
        compose.onNodeWithText("1080 × 1920 · 0:42 · about 34 MB").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/export_sheet.png")

        compose.onNodeWithText("4K").performClick()
        assertEquals(ExportSettings(resolution = Resolution.P2160), picked)
        compose.onNodeWithText("Export").performClick()
        assertEquals(true, exported)
    }

    @Test
    fun running() {
        var cancelled = false
        show(ExportUiState(sheetOpen = true, status = ExportStatus.Running(0.42f)), ExportActions(onCancel = { cancelled = true }))
        compose.onNodeWithText("42%").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/export_running.png")

        compose.onNodeWithText("Cancel export").performClick()
        assertEquals(true, cancelled)
    }

    @Test
    fun done() {
        val video = SavedVideo("content://media/external/video/media/7", "Club final 2026-12-07 14.32.05.mp4")
        var shared: SavedVideo? = null
        show(ExportUiState(sheetOpen = true, status = ExportStatus.Done(video)), ExportActions(onShare = { shared = it }))
        compose.onNodeWithText("Saved in your gallery, in Movies/Editing App.").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/export_done.png")

        compose.onNodeWithText("Share").performClick()
        assertEquals(video, shared)
    }

    @Test
    fun failed() {
        var retried = false
        show(
            ExportUiState(sheetOpen = true, status = ExportStatus.Failed(ExportFailure.ENCODER)),
            ExportActions(onExport = { retried = true }),
        )
        compose.onNodeWithText("The export didn't finish").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/export_failed.png")

        compose.onNodeWithText("Try again").performClick()
        assertEquals(true, retried)
    }
}
