package io.github.sophanitkeo.editingapp.feature.activity

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.core.activity.ActivityFiles
import io.github.sophanitkeo.editingapp.core.activity.TestFit
import io.github.sophanitkeo.editingapp.core.model.ActivitySource
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.RouteStyle
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.garmin.GarminActivity
import io.github.sophanitkeo.editingapp.garmin.GarminProblem
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalDateTime

/** The sheet that links a watch activity, the key dialog, and the activity panels of the editors. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class ActivityScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val taps = mutableListOf<Any>()

    private val run = GarminActivity(
        id = 1,
        name = "Riverside tempo",
        typeKey = "running",
        startEpochMs = TestFit.START_MS,
        startLocal = LocalDateTime.of(2026, 10, 4, 8, 40),
        distanceM = 10_012.0,
        durationS = 2_890.0,
    )
    private val ride = GarminActivity(
        id = 2,
        name = "",
        typeKey = "road_biking",
        startEpochMs = TestFit.START_MS + 8 * 3_600_000L,
        startLocal = LocalDateTime.of(2026, 10, 4, 16, 40),
        distanceM = 48_300.0,
        durationS = 5_420.0,
    )
    private val days = LocalDate.of(2026, 10, 3)..LocalDate.of(2026, 10, 5)

    private val track = ActivityFiles.read(TestFit.run())
    private val link = ActivityFiles.linkTo(track, "run.fit", "Morning run", ActivitySource.GARMIN_CONNECT, 1)

    private fun show(content: @Composable () -> Unit) {
        compose.setContent {
            EditingAppTheme {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { content() }
            }
        }
    }

    private fun sheet(state: ActivitySheetState) = show {
        ActivitySheetContent(
            state = state,
            units = UnitSystem.METRIC,
            actions = ActivitySheetActions(
                onConnect = { taps += "connect" },
                onFootageDaysOnly = { taps += "days $it" },
                onPick = { taps += it },
                onLoadMore = { taps += "more" },
                onRetry = { taps += "retry" },
                onOpenFile = { taps += "file" },
            ),
        )
    }

    private val panelActions = ActivityPanelActions(
        onAddLiveStats = { taps += "live" },
        onAddTotals = { taps += "totals" },
        onAddMomentStats = { taps += "moment" },
        onAddRoute = { taps += it },
        onSetTimer = { taps += "timer" },
        onNudge = { taps += it },
        onApplyOffset = { taps += "offset $it" },
        onResetSync = { taps += "reset" },
        onChange = { taps += "change" },
        onRemove = { taps += "remove" },
        onDone = { taps += "done" },
    )

    @Test
    fun garminActivitiesOnTheFootageDays() {
        sheet(
            ActivitySheetState(
                open = true,
                connected = true,
                footageDays = days,
                list = GarminList(listOf(ride, run), complete = true),
                matching = setOf(1L),
            ),
        )

        compose.onRoot().captureRoboImage("src/test/screenshots/activity_sheet.png")
        compose.onNodeWithText("Riverside tempo").performClick()
        // An activity without a name goes by its sport.
        compose.onNodeWithText("Cycling").performClick()
        compose.onNodeWithText("All").performClick()
        compose.onNodeWithText("Open a FIT file").performScrollTo().performClick()
        assertEquals(listOf(run, ride, "days false", "file"), taps)
    }

    @Test
    fun beforeGarminIsConnected() {
        sheet(ActivitySheetState(open = true, connected = false, footageDays = days, problem = LinkProblem.NotAnActivity))

        compose.onRoot().captureRoboImage("src/test/screenshots/activity_sheet_connect.png")
        compose.onNodeWithText("Connect").performClick()
        assertEquals(listOf<Any>("connect"), taps)
    }

    @Test
    fun aKeyGarminTurnsDownAsksForANewOne() {
        sheet(ActivitySheetState(open = true, connected = true, list = GarminList(problem = GarminProblem.KEY_REJECTED)))

        compose.onNodeWithText("Enter a new key").performClick()

        assertEquals(listOf<Any>("connect"), taps)
    }

    @Test
    fun otherProblemsCanBeTriedAgain() {
        sheet(ActivitySheetState(open = true, connected = true, list = GarminList(problem = GarminProblem.OFFLINE)))

        compose.onNodeWithText("Couldn't reach Garmin Connect. Check your internet connection.").assertExists()
        compose.onNodeWithText("Try again").performClick()

        assertEquals(listOf<Any>("retry"), taps)
    }

    @Test
    fun nothingOnTheFootageDaysOffersAllActivities() {
        sheet(ActivitySheetState(open = true, connected = true, footageDays = days, list = GarminList(complete = true)))

        compose.onNodeWithText("No activities on the same days.").assertExists()
        compose.onNodeWithText("Show all activities").performClick()

        assertEquals(listOf<Any>("days false"), taps)
    }

    @Test
    fun theVideoPanelAddsDataAndSyncs() {
        // Filmed from the run's second minute.
        val project = VideoProject(
            id = "p",
            name = "Tempo",
            createdAtEpochMs = 0,
            updatedAtEpochMs = 0,
            sport = Sport.RUNNING,
            clips = listOf(Clip.video("a", "content://media/a", 30_000_000, MediaInfo(1920, 1080), recordedAtEpochMs = TestFit.START_MS + 60_000)),
            activity = link,
        )
        show {
            Column {
                VideoActivityPanel(project, track, unreadable = false, units = UnitSystem.METRIC, playheadUs = { 5_000_000 }, actions = panelActions)
            }
        }

        compose.onNodeWithText("Live stats").performClick()
        compose.onNodeWithText("Route map").performClick()
        compose.onNodeWithText("Elevation").performClick()
        compose.onNodeWithText("Sync").performClick()
        compose.onRoot().captureRoboImage("src/test/screenshots/activity_panel_video.png")
        compose.onNodeWithText("Watch timer here: 1:05").assertExists()
        compose.onNodeWithText("+1 s").performClick()
        compose.onNodeWithText("Set watch timer here").performClick()
        compose.onNodeWithContentDescription("Unlink activity").performClick()

        assertEquals(listOf("live", RouteStyle.MAP, RouteStyle.ELEVATION, 1_000L, "timer", "remove"), taps)
    }

    @Test
    fun theVideoPanelSaysWhenNoFootageIsInTheActivity() {
        val project = VideoProject(
            id = "p",
            name = "Tempo",
            createdAtEpochMs = 0,
            updatedAtEpochMs = 0,
            clips = listOf(Clip.video("a", "content://media/a", 30_000_000, recordedAtEpochMs = TestFit.START_MS + 3_600_000)),
            // Synced by hand before.
            activity = link.copy(offsetMs = 1_000),
        )
        show {
            Column {
                VideoActivityPanel(project, track, unreadable = true, units = UnitSystem.METRIC, playheadUs = { 0 }, actions = panelActions)
            }
        }

        compose.onNodeWithText("The activity's file can't be read any more.").assertExists()
        compose.onNodeWithText("Link again").performClick()
        compose.onNodeWithText("Sync").performClick()
        compose.onNodeWithText("None of your footage was filmed during the activity. Is the camera's clock off?").assertExists()
        compose.onNodeWithText("Reset").performScrollTo().performClick()

        assertEquals(listOf<Any>("change", "reset"), taps)
    }

    @Test
    fun thePhotoPanelAddsTotalsTheMomentAndTheRoute() {
        val photo = PhotoProject(
            id = "p",
            name = "Bridge",
            createdAtEpochMs = 0,
            updatedAtEpochMs = 0,
            sport = Sport.RUNNING,
            sourceUri = "content://media/photo",
            sourceWidth = 4000,
            sourceHeight = 3000,
            takenAtEpochMs = TestFit.START_MS + 125_000,
            activity = link,
        )
        show {
            Column {
                PhotoActivityPanel(photo, track, unreadable = false, units = UnitSystem.METRIC, actions = panelActions)
            }
        }

        compose.onRoot().captureRoboImage("src/test/screenshots/activity_panel_photo.png")
        compose.onNodeWithText("Totals").performClick()
        compose.onNodeWithText("At photo time").performClick()
        compose.onNodeWithText("Route map").performClick()
        compose.onNodeWithText("Sync").performClick()
        compose.onNodeWithText("Taken at 2:05 on the watch timer.").assertExists()
        compose.onNodeWithText("Set watch timer").performClick()

        assertEquals(listOf("totals", "moment", RouteStyle.MAP, "timer"), taps)
    }
}
