package io.github.sophanitkeo.editingapp.feature.videoeditor.overlay

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.activity.ActivityStats
import io.github.sophanitkeo.editingapp.core.model.ActivityLink
import io.github.sophanitkeo.editingapp.core.model.ActivitySummary
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.ClockFormat
import io.github.sophanitkeo.editingapp.core.model.Competitor
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStickerOverlay
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.ScoreboardConfig
import io.github.sophanitkeo.editingapp.core.model.ScoreboardKind
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.photo.PhotoOverlays
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * What the overlay panels and their dialogs send back. On Robolectric's default screen: on the Pixel 7 profile of
 * the screenshot tests, a dialog with a focused text field never lets a test go idle.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class OverlayPanelsTest {
    @get:Rule
    val compose = createComposeRule()

    private val project = VideoProject(
        id = "p",
        name = "Race",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        sport = Sport.RUNNING,
        clips = listOf(Clip.video("a", "content://media/a", 10_000_000)),
    )
    private val updates = mutableListOf<OverlayItem>()
    private val clockTimes = mutableListOf<Long>()

    private fun show(overlay: OverlayItem) {
        compose.setContent {
            EditingAppTheme {
                OverlayPanel(
                    overlay = overlay,
                    context = OverlayContext.Video(project.copy(overlays = listOf(overlay))) { 2_000_000L },
                    actions = OverlayPanelActions(onUpdate = { updates += it }, onSetClock = { clockTimes += it }),
                )
            }
        }
    }

    private fun type(text: String, field: Int = 0) {
        compose.onAllNodes(hasSetTextAction())[field].performTextReplacement(text)
    }

    @Test
    fun `stats are typed in the overlay's units and kept in base units`() {
        val stats = StatsOverlay(
            "s",
            0,
            10_000_000,
            fields = listOf(StatField(StatType.DISTANCE), StatField(StatType.PACE)),
            units = UnitSystem.IMPERIAL,
        )
        show(stats)

        compose.onNodeWithText("Pace", substring = true).performClick()
        type("7:16")
        type("AVG PACE", field = 1)
        compose.onNodeWithText("Save").performClick()

        val pace = (updates.single() as StatsOverlay).fields[1]
        // 7:16 per mile is 4:31 per km.
        assertEquals(271.0, pace.value!!, 0.5)
        assertEquals("AVG PACE", pace.label)
    }

    @Test
    fun `a stat that doesn't parse can't be saved, and a stat can be removed`() {
        show(StatsOverlay("s", 0, 10_000_000, fields = listOf(StatField(StatType.TIME, value = 2_712.0))))

        compose.onNodeWithText("Time", substring = true).performClick()
        type("45:99")
        compose.onNodeWithText("That doesn't look like a valid value.").assertExists()
        compose.onNodeWithText("Save").performClick()
        assertTrue(updates.isEmpty())

        compose.onNodeWithText("Remove").performClick()
        assertEquals(emptyList<StatField>(), (updates.single() as StatsOverlay).fields)
    }

    @Test
    fun `new stats are added from the menu`() {
        show(StatsOverlay("s", 0, 10_000_000, fields = listOf(StatField(StatType.DISTANCE, value = 10_000.0))))

        compose.onNodeWithText("Add stat").performClick()
        compose.onNodeWithText("Heart rate").performClick()
        type("152")
        compose.onNodeWithText("Save").performClick()

        assertEquals(
            listOf(StatField(StatType.DISTANCE, value = 10_000.0), StatField(StatType.HEART_RATE, value = 152.0)),
            (updates.single() as StatsOverlay).fields,
        )
    }

    @Test
    fun `the race clock is set from what's typed`() {
        show(RaceClockOverlay("c", 0, 10_000_000))

        compose.onNodeWithText("Set time here").performClick()
        type("1:02:30")
        compose.onNodeWithText("Save").performClick()

        assertEquals(listOf(3_750_000_000L), clockTimes)
    }

    @Test
    fun `a clock's label and format`() {
        show(RaceClockOverlay("c", 0, 10_000_000))

        compose.onNodeWithText("Add label").performClick()
        type("race time")
        compose.onNodeWithText("Save").performClick()
        assertEquals("race time", (updates.last() as RaceClockOverlay).clock.label)

        compose.onNodeWithText("Style").performClick()
        compose.onNodeWithText("Tenths").performClick()
        assertEquals(ClockFormat.WITH_TENTHS, (updates.last() as RaceClockOverlay).clock.format)
    }

    @Test
    fun `players are renamed and recolored, and rules change`() {
        val board = ScoreboardOverlay(
            "b",
            0,
            10_000_000,
            config = ScoreboardConfig(a = Competitor("KEO", Rgba.VOLT), b = Competitor("RIVAL", Rgba.WHITE)),
        )
        show(board)

        compose.onNodeWithText("Players").performClick()
        compose.onNodeWithText("RIVAL").performClick()
        type("Martínez")
        compose.onNodeWithContentDescription("Blue").performClick()
        compose.onNodeWithText("Save").performClick()
        assertEquals(Competitor("Martínez", Rgba.COURT_BLUE), (updates.last() as ScoreboardOverlay).config.b)

        compose.onNodeWithText("Rules").performClick()
        compose.onNodeWithText("Best of 5").performClick()
        assertEquals(5, (updates.last() as ScoreboardOverlay).config.tennis.bestOf)
        compose.onNodeWithText("Points").performClick()
        assertEquals(ScoreboardKind.POINTS, (updates.last() as ScoreboardOverlay).config.kind)
    }

    @Test
    fun `text is edited, blank text is refused, and outlines stand out`() {
        show(TextOverlay("t", 0, 3_000_000, text = "GO"))

        compose.onNodeWithText("GO").performClick()
        type("   ")
        compose.onNodeWithText("Save").performClick()
        assertTrue(updates.isEmpty())
        type("FINAL LAP")
        compose.onNodeWithText("Save").performClick()
        assertEquals("FINAL LAP", (updates.single() as TextOverlay).text)

        compose.onNodeWithText("Style").performClick()
        compose.onNodeWithText("Outline").performClick()
        // White text gets a black outline.
        assertEquals(Rgba.BLACK, (updates.last() as TextOverlay).style.outline?.color)
        assertNull((updates.first() as TextOverlay).style.outline)
    }

    /** A run with a route, a heart rate and a climb, but no power meter or cadence. */
    private val run = ActivityLink(
        file = "run.fit",
        name = "Morning run",
        sport = Sport.RUNNING,
        startEpochMs = 0,
        endEpochMs = 3_000_000,
        summary = ActivitySummary(distanceM = 10_010.0, timerTimeS = 2_890.0, elevationGainM = 42.0, avgHeartRate = 151.0),
        hasRoute = true,
    )

    private fun showOnPhoto(overlay: OverlayItem) {
        compose.setContent {
            EditingAppTheme {
                OverlayPanel(
                    overlay = overlay,
                    context = OverlayContext.Photo(Sport.RUNNING, run),
                    actions = OverlayPanelActions(onUpdate = { updates += it }),
                )
            }
        }
    }

    @Test
    fun `a route sticker shows the activity's own stats, filled in`() {
        val sticker = PhotoOverlays.routeSticker("s", ActivityStats.stickerFields(Sport.RUNNING, run.summary), UnitSystem.METRIC)
        showOnPhoto(sticker)

        // Only what the activity has: nothing to type.
        compose.onNodeWithText("Power").assertDoesNotExist()
        compose.onNodeWithText("Cadence").assertDoesNotExist()
        compose.onNodeWithText("Heart rate").performScrollTo().performClick()
        val added = updates.last() as RouteStickerOverlay
        assertEquals(listOf(StatType.DISTANCE, StatType.PACE, StatType.TIME, StatType.HEART_RATE), added.fields.map { it.stat })
        assertEquals(151.0, added.fields.last().value!!, 0.0)

        // Stats keep their order under the route, whichever is picked first.
        compose.onNodeWithText("Elev gain").performScrollTo().performClick()
        assertEquals(
            listOf(StatType.DISTANCE, StatType.PACE, StatType.ELEVATION_GAIN, StatType.TIME),
            (updates.last() as RouteStickerOverlay).fields.map { it.stat },
        )
        compose.onNodeWithText("Pace").performScrollTo().performClick()
        assertEquals(listOf(StatType.DISTANCE, StatType.TIME), (updates.last() as RouteStickerOverlay).fields.map { it.stat })

        compose.onNodeWithText("Imperial").performScrollTo().performClick()
        assertEquals(UnitSystem.IMPERIAL, (updates.last() as RouteStickerOverlay).units)
        compose.onNodeWithText("Color").performClick()
        compose.onNodeWithContentDescription("Black").performScrollTo().performClick()
        assertEquals(Rgba.BLACK, (updates.last() as RouteStickerOverlay).color)
    }

    @Test
    fun `four stats fill a route sticker`() {
        val fields = listOf(StatType.DISTANCE, StatType.PACE, StatType.ELEVATION_GAIN, StatType.TIME)
            .map { StatField(it, ActivityStats.total(it, run.summary)) }
        showOnPhoto(PhotoOverlays.routeSticker("s", fields, UnitSystem.METRIC))

        compose.onNodeWithText("Four stats fit under the route", substring = true).assertExists()
        compose.onNodeWithText("Heart rate").assertIsNotEnabled()
        compose.onNodeWithText("Time").assertIsEnabled().performScrollTo().performClick()
        assertEquals(3, (updates.single() as RouteStickerOverlay).fields.size)
    }
}
