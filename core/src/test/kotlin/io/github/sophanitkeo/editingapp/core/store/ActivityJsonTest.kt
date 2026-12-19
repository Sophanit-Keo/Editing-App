package io.github.sophanitkeo.editingapp.core.store

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.model.ActivityLink
import io.github.sophanitkeo.editingapp.core.model.ActivitySource
import io.github.sophanitkeo.editingapp.core.model.ActivitySummary
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.RouteOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStyle
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.StatsSource
import io.github.sophanitkeo.editingapp.core.photo
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.video
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ActivityJsonTest {

    private val link = ActivityLink(
        file = "garmin-42.fit",
        name = "Morning Run",
        source = ActivitySource.GARMIN_CONNECT,
        garminActivityId = 42L,
        sport = Sport.RUNNING,
        startEpochMs = 1_791_096_000_000L,
        endEpochMs = 1_791_099_600_000L,
        utcOffsetMinutes = 120,
        summary = ActivitySummary(distanceM = 10_000.0, timerTimeS = 2_700.0, avgHeartRate = 151.0),
        hasRoute = true,
        hasElevation = true,
        offsetMs = -7_200_000L,
        anchorsMs = mapOf("content://media/1" to 1_791_096_100_000L),
    )

    private fun tree(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    @Test
    fun `a video's activity, live stats and route are saved`() {
        val original = project(video("a", 10)).copy(
            activity = link,
            overlays = listOf(
                StatsOverlay("s", 0, 10 * SEC, fields = listOf(StatField(StatType.PACE)), source = StatsSource.ACTIVITY),
                RouteOverlay("r", 0, 10 * SEC, style = RouteStyle.ELEVATION, color = Rgba.BLACK, showProgress = false),
            ),
        )
        val text = ProjectJson.encode(original)
        assertEquals(original, ProjectJson.decode(text))
        val overlays = tree(text).getValue("overlays").toString()
        assertEquals(true, overlays.contains("\"type\":\"route\""))
    }

    @Test
    fun `a photo's activity and time are saved`() {
        val original = photo().copy(
            takenAtEpochMs = 1_791_096_500_000L,
            activity = link.copy(source = ActivitySource.FILE, garminActivityId = null),
            overlays = listOf(RouteOverlay("r", 0, 1)),
        )
        assertEquals(original, ProjectJson.decode(ProjectJson.encode(original)))
    }

    @Test
    fun `projects from before activities read as they were`() {
        val simple = project(video("a", 10)).copy(overlays = listOf(StatsOverlay("s", 0, SEC, fields = emptyList())))
        val json = tree(ProjectJson.encode(simple))
        assertFalse("activity" in json)
        assertEquals("video", json.getValue("type").jsonPrimitive.content)
        // A stats overlay saved before there was a source shows its typed values.
        val overlays = json.getValue("overlays").jsonArray.map { JsonObject(it.jsonObject - "source") }
        val legacy = JsonObject(json + ("overlays" to JsonArray(overlays)))
        assertFalse(legacy.toString().contains("\"source\""))
        assertEquals(simple, ProjectJson.decode(legacy.toString()))
    }
}
