package io.github.sophanitkeo.editingapp.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Picture
import android.graphics.Rect
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.Animation
import io.github.sophanitkeo.editingapp.core.model.AnimationKind
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.FontId
import io.github.sophanitkeo.editingapp.core.model.Keyframe
import io.github.sophanitkeo.editingapp.core.model.LoopAnimation
import io.github.sophanitkeo.editingapp.core.model.LoopKind
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.TextAlign
import io.github.sophanitkeo.editingapp.core.model.TextBox
import io.github.sophanitkeo.editingapp.core.model.TextOutline
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.TextStyle
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.OverlayMotion
import io.github.sophanitkeo.editingapp.core.render.OverlayPose
import io.github.sophanitkeo.editingapp.core.render.OverlayScene
import io.github.sophanitkeo.editingapp.core.render.OverlayTimeline
import io.github.sophanitkeo.editingapp.core.render.SceneItem
import io.github.sophanitkeo.editingapp.core.render.TextPose
import io.github.sophanitkeo.editingapp.core.template.TextPreset
import io.github.sophanitkeo.editingapp.core.template.TextPresets
import io.github.sophanitkeo.editingapp.media.effects.OverlayTimelineLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/**
 * Text whose letters and words move on their own, drawn as exports draw it, into a bitmap, and as the preview does, on
 * a canvas for the graphics chip.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class TextMotionDrawingTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val renderer = OverlayRenderer(OverlayFonts(context), OverlayStrings.from(context.resources), Locale.US)
    private val target = OverlayTarget(SIDE, SIDE)

    private val textKinds = AnimationKind.entries.filter { it.textOnly }
    private val textLoops = LoopKind.entries.filter { it.textOnly }

    /** [words] in the middle, up or down half a pixel if need be so the letters stand on whole pixels. */
    private fun text(words: String, style: TextStyle = PLAIN, motion: Motion = Motion.NONE): TextOverlay {
        val bare = TextOverlay("t", 0, LENGTH_US, text = words, style = style.copy(outline = null, box = null))
        val height = sizeOf(bare).height
        val middle = SIDE / 2 + height / 2 % 1
        return bare.copy(transform = Transform(centerY = middle / SIDE), style = style, motion = motion)
    }

    private fun sizeOf(overlay: TextOverlay): ItemSize = renderer.measure(SceneItem(overlay), Sport.OTHER, target)!!

    private fun entering(kind: AnimationKind) = Motion(enter = Animation(kind, ANIMATION_US))

    private fun leaving(kind: AnimationKind) = Motion(exit = Animation(kind, ANIMATION_US))

    private fun repeating(kind: LoopKind) = Motion(loop = LoopAnimation(kind))

    // ---- Letters in place ----------------------------------------------------------------------

    @Test
    fun `letters drawn one by one look like the text drawn whole, in any script and style`() {
        // Letters that are kerned, joined, stacked or reordered, and lines that run from right to left.
        val texts = mapOf(
            "Latin" to "AVATAR To Yes, final office",
            "lines" to "Last lap\nkick! for the win of it all today",
            "Thai" to "น้ำใจนักกีฬา",
            "Khmer" to "ខ្មែរ ឈ្នះ",
            "Arabic" to "مرحبا بالعالم 25 PB",
            "Hebrew" to "שלום ABC 12 עולם",
            "Hindi" to "क्षत्रिय विजय",
            "emoji" to "PB \uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67 \uD83C\uDDF0\uD83C\uDDED!",
            "Japanese" to "東京マラソン完走！今日は晴れていて最高の一日でしたね",
        )
        val styles = mapOf(
            "plain" to PLAIN,
            "shadow" to PLAIN.copy(font = FontId.OSWALD, shadow = true),
            "outline" to PLAIN.copy(font = FontId.ANTON, outline = TextOutline(), letterSpacing = 0.1f, align = TextAlign.START),
            "glow" to PLAIN.copy(font = FontId.SYSTEM, glow = Rgba.COURT_BLUE, align = TextAlign.END),
            "gradient" to PLAIN.copy(font = FontId.TEKO, color = Rgba.VOLT, gradient = Rgba.SIGNAL_ORANGE, letterSpacing = 0.05f),
        )
        for ((styleName, style) in styles) for ((script, words) in texts) {
            val overlay = text(words, style)
            // The letters are about to hop in turn: each is drawn on its own, where it always is.
            val apart = OverlayPose(overlay.transform, text = TextPose(loop = LoopKind.HOP))
            val whole = OverlayPose(overlay.transform)
            val exported = difference(export(overlay, whole), export(overlay, apart))
            val previewed = difference(preview(overlay, whole), preview(overlay, apart))
            assertTrue("$script, $styleName: $exported, $previewed", max(exported, previewed) <= 3)
        }
    }

    @Test
    fun `letters settle into place, and leave it, without a jump`() {
        val whole = export(text(WORDS), 0)
        // Typed letters are there or not, and a bad signal is meant to jump.
        for (kind in textKinds - AnimationKind.TYPEWRITER - AnimationKind.GLITCH) {
            val settling = difference(whole, export(text(WORDS, motion = entering(kind)), ANIMATION_US - 1))
            val leaving = difference(whole, export(text(WORDS, motion = leaving(kind)), LENGTH_US - ANIMATION_US + 1))
            // In place, letters are fitted to whole pixels: their edges can move by half of one.
            assertTrue("$kind: $settling, $leaving", max(settling, leaving) <= 140)
        }
    }

    @Test
    fun `letters and texts that move slowly glide, rather than step from pixel to pixel`() {
        /** How much further from where it should be, in pixels, the letter is drawn at one moment than at another. */
        fun unsteadiness(overlay: TextOverlay, moments: List<Long>, isAt: (Long) -> Double): Double {
            val off = moments.map { export(overlay, it).middleY() - isAt(it) }
            return off.max() - off.min()
        }
        // One letter goes up and down with the wave: near its top, a fraction of a pixel at a time.
        val still = text("H")
        val periodUs = LoopKind.WAVE.periodUs
        val height = 0.12 * PLAIN.sizeFraction * SIDE
        val wave = unsteadiness(still.copy(motion = repeating(LoopKind.WAVE)), (1L..39L).map { it * periodUs / 40 }) {
            -height * sin(2 * PI * it / periodUs)
        }
        assertTrue("$wave", wave < 0.4)
        // So does a whole text on its way from one keyframe to the next, here two pixels further down.
        val from = still.transform
        val to = from.copy(centerY = from.centerY + 2f / SIDE)
        val drifting = still.copy(
            motion = Motion(keyframes = listOf(Keyframe(0, from, easing = Easing.LINEAR), Keyframe(LENGTH_US, to))),
        )
        val drift = unsteadiness(drifting, (1L..31L).map { it * LENGTH_US / 32 }) { 2.0 * it / LENGTH_US }
        assertTrue("$drift", drift < 0.4)
    }

    // ---- Coming and going ----------------------------------------------------------------------

    @Test
    fun `text comes from nothing, and leaves nothing`() {
        val whole = export(text(WORDS), 0)
        for (kind in textKinds) {
            val comes = text(WORDS, motion = entering(kind))
            assertEquals("$kind", 0, export(comes, 0).solidest)
            assertEquals("$kind", 0, difference(whole, export(comes, ANIMATION_US)))
            val goes = text(WORDS, motion = leaving(kind))
            assertEquals("$kind", 0, export(goes, LENGTH_US).solidest)
            for (halfway in listOf(export(comes, ANIMATION_US / 2), export(goes, LENGTH_US - ANIMATION_US / 2))) {
                assertTrue("$kind", halfway.solidest > 60)
                assertTrue("$kind", difference(whole, halfway) > 60)
            }
        }
    }

    @Test
    fun `the preview shows letters and words on their way as the export does`() {
        val styles = listOf(
            PLAIN.copy(shadow = true),
            PLAIN.copy(font = FontId.ANTON, color = Rgba.VOLT, gradient = Rgba.SIGNAL_ORANGE, outline = TextOutline()),
            PLAIN.copy(glow = Rgba.COURT_BLUE, box = TextBox()),
        )
        for (style in styles) {
            for (kind in textKinds) {
                val overlay = text(WORDS, style, entering(kind))
                assertTrue("$kind", difference(export(overlay, ANIMATION_US * 2 / 5), preview(overlay, ANIMATION_US * 2 / 5)) <= 3)
            }
            for (kind in textLoops) {
                val overlay = text(WORDS, style, repeating(kind))
                assertTrue("$kind", difference(export(overlay, kind.periodUs / 10), preview(overlay, kind.periodUs / 10)) <= 3)
            }
        }
    }

    @Test
    fun `a box fades in ahead of the letters, is wiped along with them, or is there for them to be typed on`() {
        val board = TextPresets.apply(text("BOX"), TextPreset.FLIP_BOARD, animated = true)
        val settledUs = OverlayMotion.settledAtUs(board)
        val box = export(board, settledUs).boundsOf { it ushr 24 > 0 }
        val y = box.centerY()
        // The letters start a little further in than this.
        val edge = box.left + 6
        assertEquals(255, export(board, settledUs).alphaAt(edge, y))
        // It takes the first 30% of the animation.
        assertEquals(128f, export(board, settledUs * 15 / 100).alphaAt(edge, y).toFloat(), 4f)
        assertEquals(255, export(board, settledUs / 2).alphaAt(edge, y))

        val caption = TextPresets.apply(text("ON AIR"), TextPreset.BROADCAST, animated = true)
        val exitUs = caption.motion.exit!!.durationUs
        val bar = export(caption, OverlayMotion.settledAtUs(caption)).boundsOf { it ushr 24 > 0 }
        val (first, second) = (bar.left + bar.width() / 4) to (bar.right - bar.width() / 4)
        val top = bar.top + 3
        val coming = export(caption, caption.motion.enter!!.durationUs / 2)
        assertEquals(listOf(255, 0), listOf(coming.alphaAt(first, top), coming.alphaAt(second, top)))
        // Out, what was there first goes first.
        val going = export(caption, LENGTH_US - exitUs / 2)
        assertEquals(listOf(0, 255), listOf(going.alphaAt(first, top), going.alphaAt(second, top)))

        val strip = TextPresets.apply(text("typed"), TextPreset.TYPEWRITER, animated = true)
        val empty = export(strip, 0)
        assertEquals(0xCC, empty.solidest)
        assertEquals(0, empty.count { it ushr 24 > 200 && Color.red(it) > 100 })
        assertEquals(empty.boundsOf { it ushr 24 > 0 }, export(strip, 3_000_000).boundsOf { it ushr 24 > 0 })
    }

    @Test
    fun `text that reads from right to left comes in from the right`() {
        val hebrew = text("משחק וניצחון")
        val whole = export(hebrew, 0).boundsOf { it ushr 24 > 0 }
        for (kind in listOf(AnimationKind.WIPE, AnimationKind.TYPEWRITER, AnimationKind.WORDS_RISE, AnimationKind.LETTERS_POP)) {
            val coming = export(hebrew.copy(motion = entering(kind)), ANIMATION_US / 4).boundsOf { it ushr 24 > 60 }
            assertTrue("$kind: $coming", coming.right > whole.right - 12)
            assertTrue("$kind: $coming", coming.left > whole.left + whole.width() / 4)
        }
    }

    @Test
    fun `letters can be typed while they move`() {
        val words = "HHHHHHHHHH"
        val whole = export(text(words), 0).boundsOf { it ushr 24 > 60 }
        val waving = text(words, motion = entering(AnimationKind.TYPEWRITER).copy(loop = LoopAnimation(LoopKind.WAVE)))

        val half = export(waving, ANIMATION_US / 2).boundsOf { it ushr 24 > 60 }

        // The first five of the ten letters, where they'll stay, some higher and some lower.
        assertEquals(whole.left.toFloat(), half.left.toFloat(), 1f)
        assertEquals(whole.exactCenterX(), half.right.toFloat(), 6f)
        assertTrue(half.height() > whole.height() + 6)
    }

    @Test
    fun `an outline doesn't show through letters that are fading in`() {
        val style = PLAIN.copy(font = FontId.ANTON, outline = TextOutline(widthFraction = 0.16f))
        fun Pixels.whites() = count { it ushr 24 > 30 && Color.red(it) > 245 && Color.green(it) > 245 && Color.blue(it) > 245 }
        val whole = export(text("HI", style), 0).whites()
        for (kind in listOf(AnimationKind.LETTERS_RISE, AnimationKind.LETTERS_SPREAD, AnimationKind.WORDS_RISE)) {
            val fading = export(text("HI", style, entering(kind)), ANIMATION_US / 4)
            assertTrue("$kind", fading.solidest in 60..250)
            val whites = fading.whites()
            assertTrue("$kind: $whites of $whole", whites > whole * 2 / 5)
        }
    }

    @Test
    fun `a see-through text is all there, however far its letters go`() {
        val style = PLAIN.copy(glow = Rgba.COURT_BLUE)
        fun check(name: String, overlay: TextOverlay, atUs: Long) {
            val pose = OverlayMotion.poseAt(overlay, atUs)
            val solid = export(overlay, pose)
            val faint = export(overlay, pose.copy(opacity = 0.5f))
            val worst = solid.argb.indices.maxOf { abs((solid.argb[it] ushr 24) * 128 / 255 - (faint.argb[it] ushr 24)) }
            assertTrue("$name: $worst", worst <= 3)
        }
        for (kind in textKinds) check("$kind", text("GO", style, entering(kind)), ANIMATION_US * 3 / 10)
        for (kind in textLoops) check("$kind", text("GO", style, repeating(kind)), kind.periodUs / 10)
    }

    // ---- What repeats --------------------------------------------------------------------------

    @Test
    fun `words light up one after another, as they're read`() {
        fun litWords(words: String, rounds: Int): List<Rect> {
            val overlay = text(words, motion = repeating(LoopKind.HIGHLIGHT))
            // By the end of its round, a word is as bright and large as it gets.
            return (1..rounds).map { round ->
                export(overlay, round * LoopKind.HIGHLIGHT.periodUs - 50_000).boundsOf { isNear(it, Rgba.VOLT) }
            }
        }
        val (one, two, three, again) = litWords("One two three", 4)
        assertTrue("$one $two $three", one.right < two.left && two.right < three.left)
        assertEquals(one, again)

        val (first, second) = litWords("משחק וניצחון", 2)
        assertTrue("$first $second", second.right < first.left)
    }

    @Test
    fun `light passes over the letters, then rests`() {
        val orange = PLAIN.copy(color = Rgba.SIGNAL_ORANGE)
        val whole = export(text(WORDS, orange), 0)
        fun lightAt(words: String, atUs: Long): Rect =
            export(text(words, orange, repeating(LoopKind.SHIMMER)), atUs).boundsOf { it ushr 24 > 200 && Color.blue(it) > 190 }

        assertTrue(lightAt(WORDS, 500_000).centerX() + 60 < lightAt(WORDS, 900_000).centerX())
        assertTrue(lightAt("משחק וניצחון", 500_000).centerX() > lightAt("משחק וניצחון", 900_000).centerX() + 60)
        assertEquals(0, difference(whole, export(text(WORDS, orange, repeating(LoopKind.SHIMMER)), 2_000_000)))
        // White letters are lit in the app's green, or it wouldn't show.
        val white = export(text(WORDS, motion = repeating(LoopKind.SHIMMER)), 700_000)
        assertTrue(white.count { isNear(it, Rgba.VOLT, 40) } > 50)
    }

    @Test
    fun `all colors of the rainbow run through the letters, and not through their outline`() {
        val style = PLAIN.copy(font = FontId.ANTON, outline = TextOutline())
        val overlay = text(WORDS, style, repeating(LoopKind.RAINBOW))
        val drawn = export(overlay, 0)
        val hues = IntArray(6)
        val hsv = FloatArray(3)
        for (argb in drawn.argb) {
            if (argb ushr 24 < 250) continue
            Color.colorToHSV(argb, hsv)
            if (hsv[1] > 0.4f && hsv[2] > 0.8f) hues[(hsv[0] / 60).toInt() % 6]++
        }
        assertTrue(hues.joinToString(), hues.all { it > 50 })
        val black = { argb: Int -> isNear(argb, Rgba.BLACK) }
        val outline = export(text(WORDS, style), 0).count(black)
        assertEquals(outline.toFloat(), drawn.count(black).toFloat(), 0.05f * outline)
        assertTrue(difference(drawn, export(overlay, LoopKind.RAINBOW.periodUs / 2)) > 100)
    }

    @Test
    fun `a bad signal splits the text in red and cyan for a moment, and its strips out of line`() {
        val whole = export(text(WORDS), 0)
        val overlay = text(WORDS, motion = repeating(LoopKind.GLITCH))
        val broken = export(overlay, 100_000)
        assertTrue(broken.count { it ushr 24 > 200 && Color.red(it) > 200 && Color.green(it) < 90 } > 50)
        assertTrue(broken.count { it ushr 24 > 200 && Color.red(it) < 90 && Color.blue(it) > 200 } > 50)
        assertTrue(difference(broken, export(overlay, 200_000)) > 100)
        assertEquals(0, difference(whole, export(overlay, 1_000_000)))
    }

    @Test
    fun `a neon sign flickers on, and one loose letter of it now and then`() {
        val words = "HHHHH"
        val style = PLAIN.copy(letterSpacing = 0.3f)
        val whole = export(text(words, style), 0)
        val sign = text(words, style, repeating(LoopKind.FLICKER))
        assertEquals(0, export(sign, 0).solidest)
        assertEquals(0, difference(whole, export(sign, 1_000_000)))
        // Halfway through its round, one letter is dim.
        val loose = export(sign, LoopKind.FLICKER.periodUs / 2 + 10_000)
        val letters = whole.columns().map { columns -> columns.maxOf { x -> (0 until SIDE).maxOf { loose.alphaAt(x, it) } } }
        assertEquals(5, letters.size)
        assertEquals("$letters", 4, letters.count { it == 255 })
        assertEquals("$letters", 1, letters.count { it in 50..100 })
    }

    @Test
    fun `letters hop in turn, ride a wave, or wobble where they are`() {
        val whole = export(text("HHHHH"), 0).boundsOf { it ushr 24 > 60 }
        fun boundsAt(kind: LoopKind, atUs: Long) = export(text("HHHHH", motion = repeating(kind)), atUs).boundsOf { it ushr 24 > 60 }

        // The first letter is at the top of its hop, 0.35 text sizes up, and the last still on the ground.
        val hop = boundsAt(LoopKind.HOP, 400_000)
        assertEquals(whole.top - 0.35f * PLAIN.sizeFraction * SIDE, hop.top.toFloat(), 1.5f)
        assertEquals(whole.bottom, hop.bottom)
        val wave = boundsAt(LoopKind.WAVE, 700_000)
        assertTrue("$whole $wave", wave.top < whole.top - 2 && wave.bottom > whole.bottom + 2)
        val wobble = boundsAt(LoopKind.JIGGLE, 300_000)
        assertTrue("$whole $wobble", wobble != whole && abs(wobble.top - whole.top) < 8 && abs(wobble.left - whole.left) < 8)
    }

    @Test
    fun `an export draws a text again only while something about it changes`() {
        fun redraws(preset: TextPreset, fromUs: Long, untilUs: Long): Int {
            val overlay = TextPresets.apply(text(WORDS), preset, animated = true)
            val project = VideoProject(
                id = "p",
                name = "Final",
                createdAtEpochMs = 0,
                updatedAtEpochMs = 0,
                clips = listOf(Clip.video("a", "content://media/a", 10_000_000)),
                overlays = listOf(overlay),
            )
            val layer = OverlayTimelineLayer(OverlayTimeline(project), renderer)
            val keys = (fromUs until untilUs step 1_000_000L / 30).map { layer.frameKey(it) }
            return keys.zipWithNext().count { (a, b) -> a != b }
        }
        // Light passes over the letters for the first 1.44 s of every 2.4 s.
        assertTrue(redraws(TextPreset.VOLT, 2_400_000, 3_800_000) > 38)
        assertEquals(0, redraws(TextPreset.VOLT, 3_900_000, 4_750_000))
        // Letters wobble in eight steps a second.
        assertEquals(8f, redraws(TextPreset.COMIC, 3_000_000, 4_000_000).toFloat(), 1f)
        assertEquals(0, redraws(TextPreset.SLAM, 3_000_000, 7_000_000))
    }

    // ---- How it looks --------------------------------------------------------------------------

    @Test
    fun `a text fades from its color to another over all of its lines`() {
        val fading = export(text("HHH\nHHH", PLAIN.copy(color = Rgba.VOLT, gradient = Rgba.SIGNAL_ORANGE)), 0)
        val solid = fading.boundsOf { it ushr 24 == 255 }
        fun colorAt(y: Int): Int = (0 until SIDE).map { fading[it, y] }.first { it ushr 24 == 255 }
        assertTrue(isNear(colorAt(solid.top + 1), Rgba.VOLT, 16))
        assertTrue(isNear(colorAt(solid.bottom - 1), Rgba.SIGNAL_ORANGE, 16))
        // Further down it's always closer to the second color, which has less green.
        val greens = listOf(0f, 0.25f, 0.75f, 1f).map { Color.green(colorAt((solid.top + 1 + it * (solid.height() - 2)).toInt())) }
        assertEquals(greens.sortedDescending(), greens)
        assertEquals(4, greens.toSet().size)
    }

    @Test
    fun `a glow shines around the letters in its own color`() {
        val letters = export(text("H"), 0).boundsOf { it ushr 24 > 0 }
        val glowing = export(text("H", PLAIN.copy(glow = Rgba.COURT_BLUE)), 0)
        val beside = glowing[letters.left - 4, letters.centerY()]
        assertTrue(Integer.toHexString(beside), beside ushr 24 > 60 && Color.blue(beside) > 180 && Color.red(beside) < 60)
        // It gets fainter further out, and is gone before the end of the room that's left for it.
        assertTrue(glowing.alphaAt(letters.left - 20, letters.centerY()) in 5 until (beside ushr 24))
        assertEquals(0, glowing.alphaAt(letters.left - 60, letters.centerY()))
        // The letters themselves are drawn over it.
        assertTrue(glowing.count { isNear(it, Rgba.WHITE) } > 100)
    }

    @Test
    fun `a word too long for a line gets smaller, and isn't cut in two`() {
        val large = PLAIN.copy(sizeFraction = 0.3f)
        val line = sizeOf(text("Go", large)).height
        val long = sizeOf(text("Championships", large))
        assertTrue("$long", long.height < line)
        assertEquals(0.9f * SIDE, long.width, 0.03f * SIDE)
        // Words that fit stay as large as they were, on as many lines as it takes.
        assertEquals(3, (sizeOf(text("Winners never quit", large)).height / line + 0.2f).toInt())
    }

    // ---- Drawing and comparing -----------------------------------------------------------------

    private fun sceneOf(overlay: TextOverlay, pose: OverlayPose) = OverlayScene(listOf(SceneItem(overlay, pose = pose)))

    private fun export(overlay: TextOverlay, pose: OverlayPose): Pixels {
        val bitmap = createBitmap(SIDE, SIDE)
        renderer.draw(Canvas(bitmap), sceneOf(overlay, pose), target)
        return Pixels(bitmap)
    }

    private fun preview(overlay: TextOverlay, pose: OverlayPose): Pixels {
        val picture = Picture()
        renderer.draw(picture.beginRecording(SIDE, SIDE), sceneOf(overlay, pose), target)
        picture.endRecording()
        val drawn = Bitmap.createBitmap(picture, SIDE, SIDE, Bitmap.Config.HARDWARE)
        return Pixels(drawn.copy(Bitmap.Config.ARGB_8888, false))
    }

    private fun export(overlay: TextOverlay, atUs: Long) = export(overlay, OverlayMotion.poseAt(overlay, atUs))

    private fun preview(overlay: TextOverlay, atUs: Long) = preview(overlay, OverlayMotion.poseAt(overlay, atUs))

    /** A drawn picture, [SIDE] pixels a side. */
    private class Pixels(bitmap: Bitmap) {
        val argb = IntArray(SIDE * SIDE).also { bitmap.getPixels(it, 0, SIDE, 0, 0, SIDE, SIDE) }

        /** How solid the most solid pixel is, up to 255. */
        val solidest: Int get() = argb.maxOf { it ushr 24 }

        operator fun get(x: Int, y: Int): Int = argb[y * SIDE + x]

        fun alphaAt(x: Int, y: Int): Int = this[x, y] ushr 24

        fun count(matches: (Int) -> Boolean): Int = argb.count(matches)

        /** From the first to the last column and row with a pixel that [matches]. */
        fun boundsOf(matches: (Int) -> Boolean): Rect {
            val bounds = Rect(SIDE, SIDE, -1, -1)
            for (y in 0 until SIDE) for (x in 0 until SIDE) if (matches(this[x, y])) bounds.union(x, y)
            assertTrue("nothing like that is drawn", bounds.right >= 0)
            return bounds
        }

        /** Each run of columns with something in them: with some space between them, one for each letter. */
        fun columns(): List<IntRange> {
            val used = (0 until SIDE).filter { x -> (0 until SIDE).any { alphaAt(x, it) > 0 } }
            return used.filter { it - 1 !in used }.zip(used.filter { it + 1 !in used }) { first, last -> first..last }
        }

        /** How far down the middle of all that's drawn is. */
        fun middleY(): Float {
            var sum = 0.0
            var weight = 0.0
            for (i in argb.indices) {
                val alpha = argb[i] ushr 24
                sum += alpha * (i / SIDE).toDouble()
                weight += alpha
            }
            return (sum / weight).toFloat()
        }
    }

    /** Whether [argb] is solid and about [color]. */
    private fun isNear(argb: Int, color: Rgba, by: Int = 24): Boolean = argb ushr 24 > 250 &&
        abs(Color.red(argb) - color.red) <= by && abs(Color.green(argb) - color.green) <= by && abs(Color.blue(argb) - color.blue) <= by

    /** The most any pixel differs, out of 255: in how solid it is, or in how much it shows of a color. */
    private fun difference(a: Pixels, b: Pixels): Int {
        var worst = 0
        for (i in a.argb.indices) {
            val p = a.argb[i]
            val q = b.argb[i]
            if (p == q) continue
            worst = max(worst, abs((p ushr 24) - (q ushr 24)))
            for (shift in 0..16 step 8) {
                worst = max(worst, abs((p shr shift and 255) * (p ushr 24) - (q shr shift and 255) * (q ushr 24)) / 255)
            }
        }
        return worst
    }

    private companion object {
        const val SIDE = 600
        const val LENGTH_US = 8_000_000L
        const val ANIMATION_US = 1_000_000L
        const val WORDS = "Match point now"
        val PLAIN = TextStyle(sizeFraction = 0.12f, shadow = false)
    }
}
