package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.BadgeOverlay
import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.ScoreboardKind
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.StatsLayout
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.StickerOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.photo
import io.github.sophanitkeo.editingapp.core.sports.SportDefaults
import io.github.sophanitkeo.editingapp.core.store.ProjectJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PhotoTemplatesTest {

    private val words = TemplateWords(
        eventName = "City 10K",
        activityTitle = "Morning run",
        athleteName = "Your name",
        tagline = "No days off",
        playerA = "You",
        playerB = "Opponent",
    )

    private fun overlays(template: PhotoTemplate, sport: Sport = Sport.RUNNING, aspect: Float = 0.8f): List<OverlayItem> {
        var next = 0
        return PhotoTemplates.overlays(template, sport, aspect, UnitSystem.METRIC, words) { "t${next++}" }
    }

    @Test
    fun `the sport's own templates come first`() {
        assertEquals(PhotoTemplate.MATCH_RESULT, PhotoTemplates.forSport(Sport.TENNIS).first())
        assertEquals(PhotoTemplate.RACE_RESULT, PhotoTemplates.forSport(Sport.RUNNING).first())
        Sport.entries.forEach { sport ->
            assertEquals(PhotoTemplate.entries.toSet(), PhotoTemplates.forSport(sport).toSet())
        }
    }

    @Test
    fun `every template fits photos of every shape, with new IDs`() {
        val aspects = listOf(9f / 16f, 0.8f, 1f, 4f / 3f, 16f / 9f)
        for (template in PhotoTemplate.entries) {
            for (aspect in aspects) {
                val items = overlays(template, aspect = aspect)
                assertTrue(items.isNotEmpty())
                assertEquals(items.size, items.map { it.id }.toSet().size, "$template IDs")
                items.forEach { item ->
                    val t = item.transform
                    assertTrue(t.centerX in 0f..1f && t.centerY in 0f..1f, "$template at $aspect: $t")
                    assertEquals(PhotoOverlays.START_US to PhotoOverlays.END_US, item.startUs to item.endUs)
                }
            }
        }
    }

    @Test
    fun `race result - a PB over the race and finish time, over distance and pace`() {
        val (bar, time, pb) = overlays(PhotoTemplate.RACE_RESULT)
        bar as StatsOverlay
        time as StatsOverlay
        assertEquals(StatsLayout.BAR, bar.layout)
        assertEquals(listOf(StatType.DISTANCE, StatType.PACE), bar.fields.map { it.stat })
        assertEquals(StatsLayout.BIG_NUMBER, time.layout)
        assertEquals(listOf(StatType.TIME), time.fields.map { it.stat })
        assertEquals("City 10K", time.title)
        assertTrue(time.transform.centerY < bar.transform.centerY, "the time sits above the bar")
        assertEquals(Badge.PB, (pb as BadgeOverlay).badge)
        assertTrue(pb.transform.centerY < time.transform.centerY, "the PB badge tops them")

        // Cyclists see their speed instead.
        val cycling = overlays(PhotoTemplate.RACE_RESULT, Sport.CYCLING).first() as StatsOverlay
        assertEquals(StatType.SPEED, cycling.fields.last().stat)
    }

    @Test
    fun `the same distance from the bottom on tall and wide photos`() {
        // On a 9:16 photo the short edge is the width, so a unit is a smaller part of the height than on a square one.
        val tall = overlays(PhotoTemplate.RACE_RESULT, aspect = 9f / 16f).first()
        val square = overlays(PhotoTemplate.RACE_RESULT, aspect = 1f).first()
        val wide = overlays(PhotoTemplate.RACE_RESULT, aspect = 16f / 9f).first()
        assertEquals((1f - square.transform.centerY) * 9f / 16f, 1f - tall.transform.centerY, 1e-5f)
        // On a wide photo the short edge is the height, as on a square one.
        assertEquals(square.transform.centerY, wide.transform.centerY, 1e-5f)
    }

    @Test
    fun `activity stats - the sport's stats under a title, and its icon`() {
        val (bar, icon) = overlays(PhotoTemplate.ACTIVITY_STATS, Sport.CYCLING)
        bar as StatsOverlay
        assertEquals(SportDefaults.statFields(Sport.CYCLING), bar.fields)
        assertEquals("Morning run", bar.title)
        assertEquals(SportIcon.BIKE, (icon as StickerOverlay).icon)
        assertTrue(icon.transform.centerX < 0.5f && icon.transform.centerY < 0.5f, "the icon is top left")
    }

    @Test
    fun `match result - players and sets, a WIN badge and the event`() {
        val (board, win, title) = overlays(PhotoTemplate.MATCH_RESULT, Sport.TENNIS)
        board as ScoreboardOverlay
        assertEquals(ScoreboardKind.TENNIS, board.config.kind)
        assertEquals(listOf("You", "Opponent"), listOf(board.config.a.name, board.config.b.name))
        assertEquals(PhotoOverlays.SAMPLE_TENNIS_RESULT, board.result)
        assertEquals(Badge.WIN, (win as BadgeOverlay).badge)
        assertTrue(win.transform.centerY < board.transform.centerY, "WIN sits above the board")
        assertEquals("City 10K", (title as TextOverlay).text)
        assertTrue(title.transform.centerY < 0.2f)

        // Other sports get a points board.
        val points = overlays(PhotoTemplate.MATCH_RESULT, Sport.OTHER).first() as ScoreboardOverlay
        assertEquals(ScoreboardKind.POINTS, points.config.kind)
    }

    @Test
    fun `athlete spotlight - the sport's icon over the name over the tagline`() {
        val (tagline, name, icon) = overlays(PhotoTemplate.ATHLETE_SPOTLIGHT, Sport.TENNIS)
        assertEquals("No days off", (tagline as TextOverlay).text)
        assertEquals("Your name", (name as TextOverlay).text)
        assertEquals(SportIcon.TENNIS, (icon as StickerOverlay).icon)
        assertTrue(icon.transform.centerY < name.transform.centerY && name.transform.centerY < tagline.transform.centerY)
        assertTrue(name.style.sizeFraction > tagline.style.sizeFraction)
    }

    @Test
    fun `trying another template replaces the last one, and keeps the rest`() {
        val mine = PhotoOverlays.text("mine", "Hello")
        val first = overlays(PhotoTemplate.RACE_RESULT)
        val withFirst = PhotoOverlays.applyTemplate(photo().copy(overlays = listOf(mine)), first)
        assertEquals(listOf(mine) + first, withFirst.overlays)
        val second = overlays(PhotoTemplate.ATHLETE_SPOTLIGHT).map { it.withTransform(Transform()) }
        val replaced = PhotoOverlays.applyTemplate(withFirst, second, replacing = first.map { it.id }.toSet())
        assertEquals(listOf(mine) + second, replaced.overlays)
    }

    @Test
    fun `templates are saved and read back`() {
        val project = photo().copy(
            sport = Sport.TENNIS,
            crop = photo().crop.copy(aspect = CropAspect.RATIO_4_5),
            overlays = PhotoTemplate.entries.flatMap { overlays(it, Sport.TENNIS) }.mapIndexed { i, item ->
                when (item) {
                    is TextOverlay -> item.copy(id = "o$i")
                    is BadgeOverlay -> item.copy(id = "o$i")
                    is StickerOverlay -> item.copy(id = "o$i")
                    is StatsOverlay -> item.copy(id = "o$i")
                    is ScoreboardOverlay -> item.copy(id = "o$i")
                    else -> item
                }
            },
        )
        assertEquals(project, ProjectJson.decode(ProjectJson.encode(project)))
    }
}
