package io.github.sophanitkeo.editingapp.feature.photoeditor

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.core.activity.ActivityFiles
import io.github.sophanitkeo.editingapp.core.activity.ActivityStats
import io.github.sophanitkeo.editingapp.core.model.ActivitySource
import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FocusEffect
import io.github.sophanitkeo.editingapp.core.model.FocusMode
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.photo.PhotoEdits
import io.github.sophanitkeo.editingapp.core.photo.PhotoGeometry
import io.github.sophanitkeo.editingapp.core.photo.PhotoLayers
import io.github.sophanitkeo.editingapp.core.photo.PhotoOverlays
import io.github.sophanitkeo.editingapp.core.photo.PhotoTemplate
import io.github.sophanitkeo.editingapp.core.photo.PhotoTemplates
import io.github.sophanitkeo.editingapp.photo.FocusPainter
import io.github.sophanitkeo.editingapp.render.OverlayFonts
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import io.github.sophanitkeo.editingapp.render.OverlayStrings
import io.github.sophanitkeo.editingapp.render.TestTracks
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class PhotoEditorScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val renderer = OverlayRenderer(OverlayFonts(context), OverlayStrings.from(context.resources), Locale.US)
    private val photo = SamplePhoto.runner(1600, 1200)
    private val project = PhotoProject(
        id = "p1",
        name = "City 10K finish",
        createdAtEpochMs = 1_000,
        updatedAtEpochMs = 1_000,
        sport = Sport.RUNNING,
        sourceUri = "content://media/photo",
        sourceWidth = 4000,
        sourceHeight = 3000,
    )

    /** [project] with [template] laid out on it, its stats filled in as an athlete would. */
    private fun withTemplate(project: PhotoProject, template: PhotoTemplate): PhotoProject {
        var next = 0
        val overlays = PhotoTemplates.overlays(
            template,
            project.sport,
            PhotoGeometry.shownAspect(project),
            UnitSystem.METRIC,
            TemplateText.words(context.resources, project.sport),
        ) { "t${next++}" }
        return project.copy(overlays = overlays.map(::filledIn))
    }

    private fun filledIn(overlay: OverlayItem): OverlayItem {
        if (overlay !is StatsOverlay) return overlay
        return overlay.copy(fields = overlay.fields.map { it.copy(value = valueOf(it)) })
    }

    private fun valueOf(field: StatField): Double? = when (field.stat) {
        StatType.DISTANCE -> 10_000.0
        StatType.TIME -> 39 * 60.0 + 42
        StatType.PACE -> 238.2
        else -> null
    }

    private fun show(state: PhotoEditorUiState, preview: PhotoPreviewState = PhotoPreviewState.Ready(photo)) {
        compose.setContent {
            EditingAppTheme { PhotoEditorContent(state, preview, SnackbarHostState(), PhotoEditorActions(), renderer) }
        }
    }

    @Test
    fun editor() {
        val portrait = PhotoEdits.setCropAspect(project, CropAspect.RATIO_4_5)
            .copy(look = Look(filter = FilterId.GOLDEN_HOUR, filterIntensity = 0.7f))
        show(
            PhotoEditorUiState(
                loading = false,
                project = withTemplate(portrait, PhotoTemplate.RACE_RESULT),
                template = PhotoTemplate.RACE_RESULT,
                canUndo = true,
            ),
        )
        compose.onRoot().captureRoboImage("src/test/screenshots/photo_editor.png")
    }

    @Test
    fun crop() {
        val portrait = PhotoEdits.setCropAspect(project, CropAspect.RATIO_4_5)
        show(PhotoEditorUiState(loading = false, project = portrait, panel = PhotoPanel.CROP, canUndo = true))
        compose.onRoot().captureRoboImage("src/test/screenshots/photo_editor_crop.png")
    }

    @Test
    fun focus() {
        val focus = FocusEffect(FocusMode.BLUR_BACKGROUND, strength = 0.8f)
        val portrait = PhotoEdits.setCropAspect(project, CropAspect.RATIO_4_5).copy(focus = focus)
        val focused = FocusPainter.focused(photo, SamplePhoto.runnerMask(1600, 1200), focus)
        show(
            PhotoEditorUiState(
                loading = false,
                project = portrait,
                panel = PhotoPanel.FOCUS,
                subject = SubjectStatus.FOUND,
                canUndo = true,
            ),
            PhotoPreviewState.Ready(photo, focused),
        )
        compose.onRoot().captureRoboImage("src/test/screenshots/photo_editor_focus.png")
    }

    @Test
    fun templates() {
        val tennis = PhotoEdits.setCropAspect(project.copy(sport = Sport.TENNIS), CropAspect.RATIO_1_1)
        show(
            PhotoEditorUiState(
                loading = false,
                project = withTemplate(tennis, PhotoTemplate.MATCH_RESULT),
                panel = PhotoPanel.TEMPLATES,
                template = PhotoTemplate.MATCH_RESULT,
                canUndo = true,
            ),
        )
        compose.onRoot().captureRoboImage("src/test/screenshots/photo_editor_templates.png")
    }

    @Test
    fun missingPhoto() {
        val portrait = withTemplate(PhotoEdits.setCropAspect(project, CropAspect.RATIO_4_5), PhotoTemplate.RACE_RESULT)
        show(
            PhotoEditorUiState(loading = false, project = portrait, template = PhotoTemplate.RACE_RESULT, canUndo = true),
            PhotoPreviewState.Failed(missing = true),
        )
        compose.onRoot().captureRoboImage("src/test/screenshots/photo_editor_missing.png")
    }

    @Test
    fun matchResult() {
        val tennis = withTemplate(
            PhotoEdits.setCropAspect(project.copy(sport = Sport.TENNIS), CropAspect.RATIO_4_5),
            PhotoTemplate.MATCH_RESULT,
        )
        show(PhotoEditorUiState(loading = false, project = tennis, selectedOverlayId = "t0", canUndo = true))
        compose.onRoot().captureRoboImage("src/test/screenshots/photo_editor_result.png")
    }

    /** [project] cropped for a feed, its race result laid out, with the run's route sticker over the sky. */
    private fun withRouteSticker(): PhotoProject {
        val portrait = withTemplate(PhotoEdits.setCropAspect(project, CropAspect.RATIO_4_5), PhotoTemplate.RACE_RESULT)
        val link = ActivityFiles.linkTo(TestTracks.parkLoop, "loop.fit", "Morning run", ActivitySource.FILE)
        val sticker = PhotoOverlays.routeSticker("s", ActivityStats.stickerFields(Sport.RUNNING, link.summary), UnitSystem.METRIC)
            .copy(transform = Transform(centerX = 0.5f, centerY = 0.19f, scale = 0.6f))
        return portrait.copy(activity = link, overlays = portrait.overlays + sticker)
    }

    @Test
    fun layers() {
        val photo = withRouteSticker()
        // The result's label hidden for now, and the sticker locked in place.
        val label = PhotoLayers.topFirst(photo)[3].id
        val layered = PhotoLayers.setLocked(PhotoLayers.setHidden(photo, label, true), "s", true)
        show(
            PhotoEditorUiState(
                loading = false,
                project = layered,
                panel = PhotoPanel.LAYERS,
                activityTrack = TestTracks.parkLoop,
                canUndo = true,
            ),
        )
        compose.onRoot().captureRoboImage("src/test/screenshots/photo_editor_layers.png")
    }

    @Test
    fun routeSticker() {
        show(
            PhotoEditorUiState(
                loading = false,
                project = withRouteSticker(),
                selectedOverlayId = "s",
                activityTrack = TestTracks.parkLoop,
                canUndo = true,
            ),
        )
        compose.onRoot().captureRoboImage("src/test/screenshots/photo_editor_route_sticker.png")
    }
}
