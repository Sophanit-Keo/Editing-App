package io.github.sophanitkeo.editingapp.feature.photoeditor

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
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
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.ImageShape
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.photo.ImageLayers
import io.github.sophanitkeo.editingapp.core.photo.PhotoEdits
import io.github.sophanitkeo.editingapp.core.photo.PhotoGeometry
import io.github.sophanitkeo.editingapp.core.photo.PhotoLayers
import io.github.sophanitkeo.editingapp.core.photo.PhotoOverlays
import io.github.sophanitkeo.editingapp.core.photo.PhotoTemplate
import io.github.sophanitkeo.editingapp.core.photo.PhotoTemplates
import io.github.sophanitkeo.editingapp.photo.FocusPainter
import io.github.sophanitkeo.editingapp.photo.LayerPictures
import io.github.sophanitkeo.editingapp.render.LayerImages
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

    private fun show(
        state: PhotoEditorUiState,
        preview: PhotoPreviewState = PhotoPreviewState.Ready(photo),
        layers: LayerPreviews = LayerPreviews(),
    ) {
        val renderer = layers.pictures?.let {
            OverlayRenderer(OverlayFonts(context), OverlayStrings.from(context.resources), Locale.US, it)
        } ?: renderer
        compose.setContent {
            EditingAppTheme { PhotoEditorContent(state, preview, SnackbarHostState(), PhotoEditorActions(), renderer, layers) }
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

    // ---- Photo layers ---------------------------------------------------------------------------

    private val medalPhoto = SamplePhoto.medal(1200, 900)
    private val runnerMask = SamplePhoto.runnerMask(800, 600)

    /** The medal, framed with rounded corners, tilted in the sky. */
    private val medal = ImageLayers.setShape(ImageLayers.create("medal", "content://media/medal", 1200, 900), ImageShape.ROUNDED)
        .copy(border = 0.04f, shadow = true, transform = Transform(centerX = 0.3f, centerY = 0.21f, scale = 0.8f, rotationDegrees = -6f))

    /** The runner, cut out of another photo, outlined, in front. */
    private val cutOut = ImageLayers.setCutOut(
        ImageLayers.create("me", "content://media/me", 800, 600),
        checkNotNull(LayerPictures.personBounds(runnerMask)),
    ).copy(border = 0.05f, shadow = true, transform = Transform(centerX = 0.76f, centerY = 0.68f, scale = 1.15f))

    /** [project] cropped for a feed, with photos added on it: [layers] bottom to top. */
    private fun withPhotos(vararg layers: ImageOverlay): PhotoProject =
        PhotoEdits.setCropAspect(project, CropAspect.RATIO_4_5).copy(overlays = layers.toList())

    /** The pictures of [layers], as the editor makes them. */
    private fun picturesOf(vararg layers: ImageOverlay): LayerImages {
        val runner = SamplePhoto.runner(800, 600)
        val pictures = layers.associate { layer ->
            val picture = if (layer.cutOut) {
                LayerPictures.draw(layer, runner, runnerMask, longEdge = 900)
            } else {
                LayerPictures.draw(layer, medalPhoto, mask = null, longEdge = 900)
            }
            layer.id to picture
        }
        return LayerImages { pictures[it.id] }
    }

    @Test
    fun photoLayers() {
        show(
            PhotoEditorUiState(loading = false, project = withPhotos(medal, cutOut), selectedOverlayId = "medal", canUndo = true),
            layers = LayerPreviews(pictures = picturesOf(medal, cutOut), version = 1),
        )
        compose.onRoot().captureRoboImage("src/test/screenshots/photo_editor_photo_layers.png")
    }

    @Test
    fun photoLayerOutline() {
        show(
            PhotoEditorUiState(loading = false, project = withPhotos(medal, cutOut), selectedOverlayId = "me", canUndo = true),
            layers = LayerPreviews(pictures = picturesOf(medal, cutOut), version = 1),
        )
        compose.onAllNodesWithText("Border").onFirst().performClick()
        compose.onRoot().captureRoboImage("src/test/screenshots/photo_editor_photo_layer_outline.png")
    }

    @Test
    fun photoLayerCrop() {
        val square = ImageLayers.setCropAspect(medal, CropAspect.RATIO_1_1)
        show(
            PhotoEditorUiState(
                loading = false,
                project = withPhotos(square, cutOut),
                selectedOverlayId = "medal",
                panel = PhotoPanel.LAYER_CROP,
                canUndo = true,
            ),
            layers = LayerPreviews(pictures = picturesOf(square, cutOut), version = 1, cropPhoto = PhotoPreviewState.Ready(medalPhoto)),
        )
        compose.onRoot().captureRoboImage("src/test/screenshots/photo_editor_photo_layer_crop.png")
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
        // The medal photo, small, low on the left.
        val small = medal.copy(transform = Transform(centerX = 0.2f, centerY = 0.8f, scale = 0.5f, rotationDegrees = -6f))
        val photo = withRouteSticker().let { it.copy(overlays = it.overlays + small) }
        // The result's label hidden for now, and the sticker locked in place.
        val label = PhotoLayers.topFirst(photo)[4].id
        val layered = PhotoLayers.setLocked(PhotoLayers.setHidden(photo, label, true), "s", true)
        show(
            PhotoEditorUiState(
                loading = false,
                project = layered,
                panel = PhotoPanel.LAYERS,
                activityTrack = TestTracks.parkLoop,
                canUndo = true,
            ),
            layers = LayerPreviews(pictures = picturesOf(small), version = 1),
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
