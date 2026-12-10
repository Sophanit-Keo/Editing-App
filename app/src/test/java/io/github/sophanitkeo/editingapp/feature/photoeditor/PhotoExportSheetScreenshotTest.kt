package io.github.sophanitkeo.editingapp.feature.photoeditor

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
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.core.activity.ActivityStats
import io.github.sophanitkeo.editingapp.core.model.ActivityLink
import io.github.sophanitkeo.editingapp.core.model.ActivitySummary
import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.GifSettings
import io.github.sophanitkeo.editingapp.core.model.GifStyle
import io.github.sophanitkeo.editingapp.core.model.PhotoExportSettings
import io.github.sophanitkeo.editingapp.core.model.PhotoFormat
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.photo.PhotoEdits
import io.github.sophanitkeo.editingapp.core.photo.PhotoOverlays
import io.github.sophanitkeo.editingapp.export.SavedPhoto
import io.github.sophanitkeo.editingapp.photo.PhotoExportFailure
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
class PhotoExportSheetScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    /** A 12-megapixel photo cropped to 4:5 for a feed. */
    private val project = PhotoEdits.setCropAspect(
        PhotoProject(
            id = "p1",
            name = "City 10K finish",
            createdAtEpochMs = 0,
            updatedAtEpochMs = 0,
            sourceUri = "content://media/photo",
            sourceWidth = 4000,
            sourceHeight = 3000,
        ),
        CropAspect.RATIO_4_5,
    )
    private val photo = SavedPhoto("content://media/external/images/media/7", "City 10K finish 2026-12-08 09.15.40.jpg", "image/jpeg")

    /** The sheet as it sits over the editor: rounded, on a dimmed background. */
    private fun show(status: PhotoExportStatus, project: PhotoProject = this.project, actions: PhotoExportActions = PhotoExportActions()) {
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
                            PhotoExportSheetContent(project, status, actions)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun settings() {
        var picked: PhotoExportSettings? = null
        var exported = false
        show(
            PhotoExportStatus.Idle,
            actions = PhotoExportActions(onSettingsChange = { picked = it }, onExport = { exported = true }),
        )
        // The 4:5 crop of a 4000×3000 photo, at its full size.
        compose.onNodeWithText("2400 × 3000").assertExists()
        compose.onNodeWithText("92").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/photo_export_sheet.png")

        compose.onNodeWithText("PNG").performClick()
        assertEquals(PhotoExportSettings(format = PhotoFormat.PNG), picked)
        compose.onNodeWithText("Export").performClick()
        assertEquals(true, exported)
    }

    @Test
    fun `a PNG has no quality to pick`() {
        show(PhotoExportStatus.Idle, project.copy(export = PhotoExportSettings(format = PhotoFormat.PNG)))
        compose.onNodeWithText("Quality").assertDoesNotExist()
        compose.onNodeWithText("Keeps every pixel", substring = true).assertExists()
    }

    @Test
    fun `while saving, the button waits`() {
        show(PhotoExportStatus.Saving)
        compose.onNodeWithText("Saving…").assertExists()
        compose.onNodeWithText("Saving…").assertIsNotEnabled()
    }

    @Test
    fun done() {
        val shared = mutableListOf<SavedPhoto>()
        var closed = false
        show(PhotoExportStatus.Done(photo), actions = PhotoExportActions(onShare = { shared += it }, onClose = { closed = true }))
        compose.onNodeWithText("Saved in your gallery, in Pictures/Editing App.").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/photo_export_done.png")

        compose.onNodeWithText("Share").performClick()
        compose.onNodeWithText("Done").performClick()
        assertEquals(listOf(photo), shared)
        assertEquals(true, closed)
    }

    @Test
    fun failed() {
        var retried = false
        show(PhotoExportStatus.Failed(PhotoExportFailure.NOT_SAVED), actions = PhotoExportActions(onExport = { retried = true }))
        compose.onNodeWithText("The photo wasn't saved").assertExists()
        compose.onNodeWithText("Couldn't save the photo. Check that your phone has free space.").assertExists()

        compose.onNodeWithText("Try again").performClick()
        assertEquals(true, retried)
    }

    // ---- GIF ------------------------------------------------------------------------------------

    /** The run the photo was taken on, with its route. */
    private val run = ActivityLink(
        file = "run.fit",
        name = "City 10K",
        sport = Sport.RUNNING,
        startEpochMs = 0,
        endEpochMs = 3_000_000,
        summary = ActivitySummary(distanceM = 10_010.0, timerTimeS = 2_890.0),
        hasRoute = true,
    )
    private val withSticker = project.copy(
        sport = Sport.RUNNING,
        activity = run,
        overlays = listOf(PhotoOverlays.routeSticker("s", ActivityStats.stickerFields(Sport.RUNNING, run.summary), UnitSystem.METRIC)),
    )

    private fun PhotoProject.asGif(style: GifStyle = GifStyle.OVER_PHOTO): PhotoProject =
        copy(export = PhotoExportSettings(format = PhotoFormat.GIF, gif = GifSettings(style)))

    @Test
    fun gifOfTheStickerAlone() {
        var picked: PhotoExportSettings? = null
        show(PhotoExportStatus.Idle, withSticker.asGif(GifStyle.SEE_THROUGH), PhotoExportActions(onSettingsChange = { picked = it }))
        // As big as the sticker, so no size to show.
        compose.onNodeWithText("×", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Sticker color").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/photo_export_gif.png")

        compose.onNodeWithContentDescription("Black").performScrollTo().performClick()
        assertEquals(GifSettings(GifStyle.SEE_THROUGH, color = Rgba.BLACK), picked?.gif)
        compose.onNodeWithText("Over the photo").performClick()
        assertEquals(GifStyle.OVER_PHOTO, picked?.gif?.style)
    }

    @Test
    fun `a GIF over the photo is the photo's shape, at most 1080 pixels`() {
        show(PhotoExportStatus.Idle, withSticker.asGif())
        compose.onNodeWithText("864 × 1080").assertExists()
        compose.onNodeWithText("Sticker color").assertDoesNotExist()
        compose.onNodeWithText("Export").assertIsEnabled()
    }

    @Test
    fun `over the photo, a GIF needs something that moves`() {
        show(PhotoExportStatus.Idle, withSticker.copy(overlays = emptyList()).asGif())
        compose.onNodeWithText("Add a route or a route sticker from Watch", substring = true).assertExists()
        compose.onNodeWithText("Export").assertIsNotEnabled()
    }

    @Test
    fun `without a route there's no GIF, and one picked before saves as a JPEG`() {
        show(PhotoExportStatus.Idle, project.asGif())
        compose.onNodeWithText("GIF").assertDoesNotExist()
        compose.onNodeWithText("Quality").assertExists()
    }

    @Test
    fun `while a GIF is drawn, the button says how far it has got`() {
        show(PhotoExportStatus.Drawing(12, 61), withSticker.asGif())
        compose.onNodeWithText("Drawing frame 12 of 61…").assertIsNotEnabled()
    }

    @Test
    fun `a GIF that can't be made says why, and one that's made says so`() {
        show(PhotoExportStatus.Failed(PhotoExportFailure.NO_ACTIVITY), withSticker.asGif())
        compose.onNodeWithText("The GIF wasn't saved").assertExists()
        compose.onNodeWithText("Link the activity again", substring = true).assertExists()
    }

    @Test
    fun `a saved GIF is ready`() {
        show(PhotoExportStatus.Done(SavedPhoto("content://media/external/images/media/8", "City 10K finish.gif", "image/gif")))
        compose.onNodeWithText("Your GIF is ready").assertExists()
    }
}
