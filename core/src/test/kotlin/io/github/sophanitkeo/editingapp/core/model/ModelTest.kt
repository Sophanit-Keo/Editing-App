package io.github.sophanitkeo.editingapp.core.model

import io.github.sophanitkeo.editingapp.core.SEC
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RgbaTest {

    @Test
    fun `parses six and eight digit hex`() {
        assertEquals(Rgba.VOLT, Rgba.parse("#C8F542"))
        assertEquals(Rgba.VOLT, Rgba.parse(" c8f542 "))
        val translucentRed = Rgba.parse("#80FF0000")
        assertEquals(0x80, translucentRed.alpha)
        assertEquals(0xFF, translucentRed.red)
        assertEquals(0, translucentRed.green)
        assertEquals(0, translucentRed.blue)
    }

    @Test
    fun `formats as AARRGGBB`() {
        assertEquals("#FFC8F542", Rgba.VOLT.toHex())
        assertEquals("#00000000", Rgba.TRANSPARENT.toHex())
        assertEquals("#B3000000", Rgba.BLACK.withAlpha(0xB3).toHex())
        assertEquals("#FFC8F542", Rgba.VOLT.toString())
    }

    @Test
    fun `hex round trip`() {
        val colors = listOf(
            Rgba.WHITE,
            Rgba.BLACK,
            Rgba.TRANSPARENT,
            Rgba.VOLT,
            Rgba.SIGNAL_ORANGE,
            Rgba.COURT_BLUE,
            Rgba.argb(0x12, 0x34, 0x56, 0x78),
        )
        for (color in colors) assertEquals(color, Rgba.parse(color.toHex()))
    }

    @Test
    fun `rejects invalid colors`() {
        for (text in listOf("", "#FFF", "#GGGGGG", "#1234567", "red")) {
            assertFailsWith<IllegalArgumentException>(text) { Rgba.parse(text) }
        }
    }
}

class TimeTest {

    @Test
    fun conversions() {
        assertEquals(1_500_000L, Time.secondsToUs(1.5))
        assertEquals(3_000L, Time.msToUs(3))
        assertEquals(2.5, Time.usToSeconds(2_500_000))
    }
}

class ClipTest {

    @Test
    fun `video and image factories`() {
        val video = Clip.video("v", "content://v", durationUs = 10 * SEC)
        assertEquals(MediaKind.VIDEO, video.kind)
        assertEquals(0L, video.trimStartUs)
        assertEquals(10 * SEC, video.trimEndUs)
        assertEquals(10 * SEC, video.sourceLengthUs)
        assertFalse(video.isImage)

        val image = Clip.image("i", "content://i")
        assertTrue(image.isImage)
        assertEquals(0L, image.sourceDurationUs)
        assertEquals(Clip.DEFAULT_IMAGE_DURATION_US, image.trimEndUs)
    }

    @Test
    fun `rejects invalid trims and speeds`() {
        val video = Clip.video("v", "content://v", durationUs = 10 * SEC)
        assertFailsWith<IllegalArgumentException> { Clip.video("v", "content://v", durationUs = 0) }
        assertFailsWith<IllegalArgumentException> { video.copy(trimStartUs = -1) }
        assertFailsWith<IllegalArgumentException> { video.copy(trimStartUs = 5 * SEC, trimEndUs = 5 * SEC) }
        assertFailsWith<IllegalArgumentException> { video.copy(speed = 0f) }
    }

    @Test
    fun `display size accounts for rotation`() {
        val portrait = MediaInfo(width = 1920, height = 1080, rotationDegrees = 90)
        assertEquals(1080, portrait.displayWidth)
        assertEquals(1920, portrait.displayHeight)
        val upsideDown = MediaInfo(width = 1920, height = 1080, rotationDegrees = 180)
        assertEquals(1920, upsideDown.displayWidth)
        assertEquals(1080, upsideDown.displayHeight)
    }
}

class OverlayModelTest {

    @Test
    fun `overlays are visible from start inclusive to end exclusive`() {
        val overlay = TextOverlay(id = "t", startUs = SEC, endUs = 2 * SEC, text = "GO")
        assertFalse(overlay.isVisibleAt(SEC - 1))
        assertTrue(overlay.isVisibleAt(SEC))
        assertTrue(overlay.isVisibleAt(2 * SEC - 1))
        assertFalse(overlay.isVisibleAt(2 * SEC))
    }

    @Test
    fun `timing and transform copies keep the overlay type`() {
        val badge = BadgeOverlay(id = "b", startUs = 0, endUs = SEC, badge = Badge.PB)
        val moved = badge.withTiming(2 * SEC, 3 * SEC).withTransform(Transform(centerX = 0.1f))
        assertEquals(badge.copy(startUs = 2 * SEC, endUs = 3 * SEC, transform = Transform(centerX = 0.1f)), moved)
    }

    @Test
    fun `tennis rules validation`() {
        assertFailsWith<IllegalArgumentException> { TennisRules(bestOf = 2) }
        assertFailsWith<IllegalArgumentException> { TennisRules(bestOf = 0) }
        assertFailsWith<IllegalArgumentException> { TennisRules(gamesPerSet = 0) }
        assertEquals(1, TennisRules(bestOf = 1).setsToWin)
        assertEquals(2, TennisRules(bestOf = 3).setsToWin)
        assertEquals(3, TennisRules(bestOf = 5).setsToWin)
        assertEquals(Player.B, Player.A.opponent)
        assertEquals(Player.A, Player.B.opponent)
    }

    @Test
    fun `aspect ratios and rectangles`() {
        assertEquals(0.5625f, AspectRatio.RATIO_9_16.value)
        assertEquals(0.8f, AspectRatio.RATIO_4_5.value)
        assertEquals(1.5f, Size(300, 200).aspectRatio)
        assertEquals(0f, Size(300, 0).aspectRatio)
        val rect = RectF(10f, 20f, 30f, 60f)
        assertEquals(20f, rect.width)
        assertEquals(40f, rect.height)
        assertEquals(20f, rect.centerX)
        assertEquals(40f, rect.centerY)
        assertEquals(0.5f, NormalizedRect(0.25f, 0f, 0.75f, 1f).width)
    }
}
