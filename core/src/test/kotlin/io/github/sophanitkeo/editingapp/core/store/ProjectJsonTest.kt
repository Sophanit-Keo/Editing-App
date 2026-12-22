package io.github.sophanitkeo.editingapp.core.store

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.model.Adjustments
import io.github.sophanitkeo.editingapp.core.model.Animation
import io.github.sophanitkeo.editingapp.core.model.AnimationKind
import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.BadgeOverlay
import io.github.sophanitkeo.editingapp.core.model.CURRENT_SCHEMA_VERSION
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.ClipKeyframes
import io.github.sophanitkeo.editingapp.core.model.ClipTime
import io.github.sophanitkeo.editingapp.core.model.ClockFormat
import io.github.sophanitkeo.editingapp.core.model.Competitor
import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.CropSpec
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.ExportSettings
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FinalSetFormat
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.FocusEffect
import io.github.sophanitkeo.editingapp.core.model.FocusMode
import io.github.sophanitkeo.editingapp.core.model.FontId
import io.github.sophanitkeo.editingapp.core.model.FrameRateCap
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.model.FrozenFrame
import io.github.sophanitkeo.editingapp.core.model.GifSettings
import io.github.sophanitkeo.editingapp.core.model.GifStyle
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.ImageShape
import io.github.sophanitkeo.editingapp.core.model.Key
import io.github.sophanitkeo.editingapp.core.model.Keyframe
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.LoopAnimation
import io.github.sophanitkeo.editingapp.core.model.LoopKind
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.MusicTrack
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.PhotoExportSettings
import io.github.sophanitkeo.editingapp.core.model.PhotoFormat
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.Quality
import io.github.sophanitkeo.editingapp.core.model.RaceClockConfig
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.Resolution
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.RouteStickerOverlay
import io.github.sophanitkeo.editingapp.core.model.ScoreEvent
import io.github.sophanitkeo.editingapp.core.model.ScoreboardConfig
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.StatsLayout
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.StickerOverlay
import io.github.sophanitkeo.editingapp.core.model.TennisRules
import io.github.sophanitkeo.editingapp.core.model.TextBox
import io.github.sophanitkeo.editingapp.core.model.TextOutline
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.TextStyle
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.model.TransitionType
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.model.VideoCodec
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.model.VoiceOver
import io.github.sophanitkeo.editingapp.core.photo
import io.github.sophanitkeo.editingapp.core.photoLayer
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.video
import io.github.sophanitkeo.editingapp.core.videoLayer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** A project that uses every kind of clip, overlay and setting. */
internal fun fullVideoProject(): VideoProject {
    val recordedAt = 1_700_000_060_000L
    val slowMo = video("a", 10, recordedAtEpochMs = recordedAt).copy(
        media = MediaInfo(width = 3840, height = 2160, rotationDegrees = 90, frameRate = 240f, hasAudio = true, isHdr = true),
        look = Look(FilterId.CLAY_COURT, 0.7f, Adjustments(brightness = 0.1f, vignette = 0.3f)),
        badge = Badge.SLOW_MO,
        speed = 0.25f,
        volume = 0.5f,
        transition = Transition(TransitionType.WHIP, 700_000),
        framing = Framing(2f, 0.3f, 0.6f),
        keyframes = ClipKeyframes(
            framing = listOf(Key(SEC, Framing.NONE, Easing.LINEAR), Key(3 * SEC, Framing(1.5f, 0.4f, 0.5f))),
            look = listOf(Key(2 * SEC, Look(FilterId.MONO_GRIT, 0.5f), Easing.HOLD)),
            volume = listOf(Key(0, 0f), Key(SEC, 1f, Easing.EASE_IN)),
        ),
    )
    val frame = Clip.image("f", "file:///frames/f.jpg").copy(
        frozenFrom = FrozenFrame("content://media/a", 4 * SEC, recordedAt),
    )
    val overlays = listOf(
        TextOverlay(
            id = "t",
            startUs = 0,
            endUs = 2 * SEC,
            transform = Transform(0.5f, 0.2f, 1.2f, -5f),
            text = "NEW PB ⚡ ថ្មី",
            style = TextStyle(font = FontId.ANTON, outline = TextOutline(), box = TextBox(), allCaps = true),
            motion = Motion(
                keyframes = listOf(
                    Keyframe(0, Transform(0.5f, 0.2f, 1.2f, -5f), opacity = 0.5f, easing = Easing.EASE_OUT),
                    Keyframe(SEC, Transform(0.4f, 0.3f, 1f, 0f)),
                ),
                enter = Animation(AnimationKind.TYPEWRITER, 800_000),
                exit = Animation(AnimationKind.SLIDE_LEFT),
                loop = LoopAnimation(LoopKind.PULSE, speed = 1.5f),
            ),
        ),
        BadgeOverlay(id = "b", startUs = 0, endUs = SEC, badge = Badge.PB),
        StickerOverlay(id = "s", startUs = 0, endUs = SEC, icon = SportIcon.FIRE, color = Rgba.SIGNAL_ORANGE),
        ScoreboardOverlay(
            id = "sb",
            startUs = 0,
            endUs = 10 * SEC,
            config = ScoreboardConfig(
                a = Competitor("ALEX", Rgba.COURT_BLUE),
                tennis = TennisRules(bestOf = 5, noAd = true, finalSet = FinalSetFormat.MATCH_TIEBREAK),
            ),
        ),
        StatsOverlay(
            id = "st",
            startUs = 0,
            endUs = 10 * SEC,
            fields = listOf(StatField(StatType.DISTANCE, 10_000.0), StatField(StatType.CUSTOM, label = "PLACE", text = "1st")),
            layout = StatsLayout.CARD,
            units = UnitSystem.IMPERIAL,
            title = "CITY 10K",
        ),
        RaceClockOverlay(
            id = "rc",
            startUs = 0,
            endUs = 10 * SEC,
            clock = RaceClockConfig(
                gunTimeEpochMs = 1_700_000_000_000L,
                anchorsUs = mapOf("content://media/a" to 60 * SEC),
                format = ClockFormat.WITH_TENTHS,
                label = "RACE",
            ),
        ),
        videoLayer(rotationDegrees = 90).copy(
            transform = Transform(centerX = 0.8f, centerY = 0.2f, scale = 0.7f, rotationDegrees = -8f),
            trimStartUs = 3 * SEC,
            volume = 0.4f,
            shape = ImageShape.ROUNDED,
            border = 0.05f,
            borderColor = Rgba.VOLT,
            motion = Motion(enter = Animation(AnimationKind.POP)),
        ),
        photoLayer().copy(shape = ImageShape.CIRCLE),
    )
    return project(slowMo, frame, sport = Sport.RUNNING).copy(
        canvas = CanvasSpec(AspectRatio.RATIO_4_5, FitMode.FIT, Rgba.NIGHT),
        overlays = overlays,
        scoreEvents = listOf(ScoreEvent("e1", "sb", ClipTime("a", 2 * SEC), Player.B)),
        music = MusicTrack(
            "content://audio/song",
            "Song",
            180 * SEC,
            startOffsetUs = 5 * SEC,
            loop = false,
            duckUnderVoice = false,
        ),
        voiceOvers = listOf(VoiceOver("vo1", "file:///projects/p1/voice/vo1.m4a", 2 * SEC, 3 * SEC, volume = 0.9f)),
        clipAudioLevel = 0.6f,
        export = ExportSettings(Resolution.P2160, FrameRateCap.FPS_60, Quality.HIGH, VideoCodec.HEVC),
    )
}

class ProjectJsonTest {
    private val simple = project(video("a", 10))

    private fun tree(text: String): JsonObject = ProjectJson.format.parseToJsonElement(text).jsonObject

    @Test
    fun `video project round trip`() {
        val original = fullVideoProject()
        assertEquals(original, ProjectJson.decode(ProjectJson.encode(original)))
    }

    @Test
    fun `photo project round trip`() {
        val original = photo().copy(
            sport = Sport.TENNIS,
            rotationQuarterTurns = 1,
            flipHorizontal = true,
            crop = CropSpec(NormalizedRect(0.1f, 0.1f, 0.9f, 0.8f), CropAspect.RATIO_4_5),
            look = Look(FilterId.GRASS_COURT),
            focus = FocusEffect(FocusMode.BLUR_BACKGROUND, 0.8f),
            overlays = listOf(
                TextOverlay(id = "t", startUs = 0, endUs = 0, text = "MATCH WON"),
                RouteStickerOverlay(
                    id = "r",
                    startUs = 0,
                    endUs = 0,
                    fields = listOf(StatField(StatType.DISTANCE, 10_010.0), StatField(StatType.TIME, 2_890.0)),
                    units = UnitSystem.IMPERIAL,
                    color = Rgba.VOLT,
                ),
            ),
            hiddenOverlayIds = setOf("t"),
            lockedOverlayIds = setOf("r"),
            export = PhotoExportSettings(PhotoFormat.GIF, 100, 2048, GifSettings(GifStyle.SEE_THROUGH, Rgba.BLACK)),
        )
        assertEquals(original, ProjectJson.decode(ProjectJson.encode(original)))
        val overlays = tree(ProjectJson.encode(original)).getValue("overlays").jsonArray
        assertEquals("route_sticker", overlays[1].jsonObject.getValue("type").jsonPrimitive.content)
    }

    @Test
    fun `a photo added as a layer keeps its crop, cut-out and frame`() {
        val original = photo().copy(
            overlays = listOf(
                ImageOverlay(
                    id = "i",
                    startUs = 0,
                    endUs = 0,
                    transform = Transform(centerX = 0.3f, centerY = 0.6f, scale = 0.8f, rotationDegrees = -8f),
                    sourceUri = "content://media/external/images/media/12",
                    sourceWidth = 3000,
                    sourceHeight = 4000,
                    crop = CropSpec(NormalizedRect(0.1f, 0.2f, 0.9f, 0.8f), CropAspect.FREE),
                    cutOut = true,
                    personBounds = NormalizedRect(0.2f, 0.25f, 0.7f, 0.95f),
                    shape = ImageShape.ROUNDED,
                    border = 0.04f,
                    borderColor = Rgba.VOLT,
                    shadow = true,
                    opacity = 0.7f,
                ),
            ),
        )
        assertEquals(original, ProjectJson.decode(ProjectJson.encode(original)))
        val overlay = tree(ProjectJson.encode(original)).getValue("overlays").jsonArray[0].jsonObject
        assertEquals("image", overlay.getValue("type").jsonPrimitive.content)
    }

    @Test
    fun `a video layer is saved with its file, where it starts playing and its frame`() {
        val original = simple.copy(overlays = listOf(videoLayer().copy(trimStartUs = SEC, border = 0.05f)))
        val text = ProjectJson.encode(original)
        assertEquals(original, ProjectJson.decode(text))
        val layer = tree(text).getValue("overlays").jsonArray.single().jsonObject
        assertEquals("media", layer.getValue("type").jsonPrimitive.content)
        assertEquals("VIDEO", layer.getValue("kind").jsonPrimitive.content)
        assertEquals("content://media/v", layer.getValue("uri").jsonPrimitive.content)
        assertEquals(SEC, layer.getValue("trimStartUs").jsonPrimitive.long)
    }

    @Test
    fun `an animated GIF layer is saved with how long it plays, and a still's or a video's isn't written at all`() {
        val gif = photoLayer(320, 240, id = "g").copy(media = MediaInfo(320, 240, animationUs = 1_500_000))
        val original = simple.copy(overlays = listOf(gif, videoLayer(), photoLayer()))
        val text = ProjectJson.encode(original)
        assertEquals(original, ProjectJson.decode(text))
        val layers = tree(text).getValue("overlays").jsonArray.map { it.jsonObject.getValue("media").jsonObject }
        assertEquals(1_500_000L, layers[0].getValue("animationUs").jsonPrimitive.long)
        assertEquals(listOf(null, null), layers.drop(1).map { it["animationUs"] })
        assertEquals(null, tree(text).getValue("clips").jsonArray[0].jsonObject.getValue("media").jsonObject["animationUs"])
    }

    @Test
    fun `a photo layer saved with only its photo shows the whole photo, unframed`() {
        val json = ProjectJson.encode(
            photo().copy(overlays = listOf(ImageOverlay(id = "i", startUs = 0, endUs = 0, sourceUri = "u", sourceWidth = 4, sourceHeight = 3))),
        )
        val layer = (ProjectJson.decode(json) as PhotoProject).overlays.single() as ImageOverlay
        assertEquals(CropSpec(), layer.crop)
        assertEquals(false, layer.cutOut)
        assertEquals(ImageShape.RECTANGLE, layer.shape)
        assertEquals(0f, layer.border)
        assertEquals(1f, layer.opacity)
    }

    @Test
    fun `a photo saved before layers had settings shows every layer, free to move`() {
        val current = tree(ProjectJson.encode(photo().copy(overlays = listOf(TextOverlay(id = "t", startUs = 0, endUs = 0, text = "GO")))))
        val export = JsonObject(current.getValue("export").jsonObject - "gif")
        val older = JsonObject(current - "hiddenOverlayIds" - "lockedOverlayIds" + ("export" to export))
        val read = ProjectJson.decode(older.toString()) as PhotoProject
        assertEquals(emptySet(), read.hiddenOverlayIds)
        assertEquals(emptySet(), read.lockedOverlayIds)
        assertEquals(GifSettings(), read.export.gif)
        assertEquals(listOf("t"), read.overlays.map { it.id })
    }

    @Test
    fun `the file is tagged by type and colors are readable`() {
        val json = tree(ProjectJson.encode(fullVideoProject()))
        assertEquals("video", json.getValue("type").jsonPrimitive.content)
        assertEquals(CURRENT_SCHEMA_VERSION, json.getValue("schemaVersion").jsonPrimitive.int)
        val overlayTypes = json.getValue("overlays").jsonArray.map { it.jsonObject.getValue("type").jsonPrimitive.content }
        assertEquals(listOf("text", "badge", "sticker", "scoreboard", "stats", "race_clock", "media", "media"), overlayTypes)
        assertEquals("#FF0E1116", json.getValue("canvas").jsonObject.getValue("background").jsonPrimitive.content)
        assertEquals("photo", tree(ProjectJson.encode(photo())).getValue("type").jsonPrimitive.content)
    }

    @Test
    fun `a transition is saved with its clip, and a plain cut isn't written at all`() {
        val clips = tree(ProjectJson.encode(fullVideoProject())).getValue("clips").jsonArray.map { it.jsonObject }
        val transition = clips[0].getValue("transition").jsonObject
        assertEquals("WHIP", transition.getValue("type").jsonPrimitive.content)
        assertEquals(700_000, transition.getValue("durationUs").jsonPrimitive.int)
        // Files from before transitions read the same way: as plain cuts.
        assertEquals(null, clips[1]["transition"])
    }

    @Test
    fun `an overlay's motion is saved with it, and a still overlay's isn't written at all`() {
        val overlays = tree(ProjectJson.encode(fullVideoProject())).getValue("overlays").jsonArray.map { it.jsonObject }
        val motion = overlays[0].getValue("motion").jsonObject
        assertEquals(2, motion.getValue("keyframes").jsonArray.size)
        assertEquals("TYPEWRITER", motion.getValue("enter").jsonObject.getValue("kind").jsonPrimitive.content)
        assertEquals("PULSE", motion.getValue("loop").jsonObject.getValue("kind").jsonPrimitive.content)
        // Files from before keyframes read the same way: still overlays.
        assertEquals(null, overlays[1]["motion"])
    }

    @Test
    fun `a text's gradient, glow and letter animations are saved with it, and a plain text's aren't written at all`() {
        val plain = TextOverlay(id = "t", startUs = 0, endUs = 2 * SEC, text = "GO")
        val fiery = plain.copy(
            style = TextStyle(color = Rgba.VOLT, gradient = Rgba.COURT_BLUE, glow = Rgba.SIGNAL_ORANGE),
            motion = Motion(enter = Animation(AnimationKind.LETTERS_DROP), loop = LoopAnimation(LoopKind.WAVE)),
        )
        val saved = simple.copy(overlays = listOf(plain, fiery))
        val json = ProjectJson.encode(saved)
        assertEquals(saved, ProjectJson.decode(json))
        val (first, second) = tree(json).getValue("overlays").jsonArray.map { it.jsonObject }
        // Files from before these read the same way: one color, no glow.
        assertEquals(null, first.getValue("style").jsonObject["gradient"])
        assertEquals(null, first.getValue("style").jsonObject["glow"])
        assertEquals("#FF1E6FD9", second.getValue("style").jsonObject.getValue("gradient").jsonPrimitive.content)
        assertEquals("#FFFF6B2C", second.getValue("style").jsonObject.getValue("glow").jsonPrimitive.content)
        assertEquals("LETTERS_DROP", second.getValue("motion").jsonObject.getValue("enter").jsonObject.getValue("kind").jsonPrimitive.content)
        assertEquals("WAVE", second.getValue("motion").jsonObject.getValue("loop").jsonObject.getValue("kind").jsonPrimitive.content)
    }

    @Test
    fun `a clip's framing and keyframes are saved with it, and a plain clip's aren't written at all`() {
        val clips = tree(ProjectJson.encode(fullVideoProject())).getValue("clips").jsonArray.map { it.jsonObject }
        assertEquals(2.0, clips[0].getValue("framing").jsonObject.getValue("zoom").jsonPrimitive.double)
        val keyframes = clips[0].getValue("keyframes").jsonObject
        assertEquals(2, keyframes.getValue("framing").jsonArray.size)
        assertEquals("HOLD", keyframes.getValue("look").jsonArray[0].jsonObject.getValue("easing").jsonPrimitive.content)
        // Files from before clip keyframes read the same way: clips as they fit, with no keyframes.
        assertEquals(null, clips[1]["framing"])
        assertEquals(null, clips[1]["keyframes"])
    }

    @Test
    fun `a clip's speed keyframes are saved with it`() {
        val keys = listOf(Key(SEC, 1f, Easing.LINEAR), Key(2 * SEC, 0.25f))
        val ramped = simple.copy(clips = simple.clips.map { it.copy(keyframes = ClipKeyframes(speed = keys)) })
        val json = ProjectJson.encode(ramped)
        val speed = tree(json).getValue("clips").jsonArray[0].jsonObject.getValue("keyframes").jsonObject.getValue("speed")
        assertEquals(0.25, speed.jsonArray[1].jsonObject.getValue("value").jsonPrimitive.double)
        assertEquals(ramped, ProjectJson.decode(json))
    }

    @Test
    fun `voice-overs are saved, and a video without any doesn't write them`() {
        val json = tree(ProjectJson.encode(fullVideoProject()))
        val voice = json.getValue("voiceOvers").jsonArray.single().jsonObject
        assertEquals("file:///projects/p1/voice/vo1.m4a", voice.getValue("uri").jsonPrimitive.content)
        assertEquals(2 * SEC, voice.getValue("startUs").jsonPrimitive.long)
        assertEquals(3 * SEC, voice.getValue("durationUs").jsonPrimitive.long)
        assertEquals("false", json.getValue("music").jsonObject.getValue("duckUnderVoice").jsonPrimitive.content)

        // Files from before voice-overs read the same way: no voices, and music that goes down under them.
        val withSong = simple.copy(music = MusicTrack("content://audio/song", sourceDurationUs = SEC))
        val plain = ProjectJson.encode(withSong)
        assertEquals(null, tree(plain)["voiceOvers"])
        assertEquals(null, tree(plain).getValue("music").jsonObject["duckUnderVoice"])
        assertEquals(withSong, ProjectJson.decode(plain))
        assertEquals(true, (ProjectJson.decode(plain) as VideoProject).music?.duckUnderVoice)
    }

    @Test
    fun `fields added by newer versions are ignored`() {
        val json = tree(ProjectJson.encode(simple))
        val clip = json.getValue("clips").jsonArray[0].jsonObject
        val extended = JsonObject(
            json +
                ("addedLater" to JsonPrimitive(true)) +
                ("clips" to JsonArray(listOf(JsonObject(clip + ("stabilize" to JsonPrimitive(1)))))),
        )
        assertEquals(simple, ProjectJson.decode(extended.toString()))
    }

    @Test
    fun `a file without a schema version is read as version 1`() {
        val legacy = JsonObject(tree(ProjectJson.encode(simple)) - "schemaVersion")
        assertEquals(simple, ProjectJson.decode(legacy.toString()))
    }

    @Test
    fun `a file from a newer version is refused`() {
        val newer = JsonObject(tree(ProjectJson.encode(simple)) + ("schemaVersion" to JsonPrimitive(CURRENT_SCHEMA_VERSION + 1)))
        val error = assertFailsWith<ProjectFormatException> { ProjectJson.decode(newer.toString()) }
        assertContains(error.message.orEmpty(), "newer version")
    }

    @Test
    fun `damaged files are reported as format errors`() {
        for (text in listOf("", "not json", "[1, 2]", "{\"type\":\"video\"}")) {
            assertFailsWith<ProjectFormatException>("'$text'") { ProjectJson.decode(text) }
        }
        val good = ProjectJson.encode(simple)
        val damage = listOf(
            // A project type this version doesn't know.
            "\"type\":\"video\"" to "\"type\":\"audio\"",
            // Not a color.
            "\"#FF000000\"" to "\"#XYZ\"",
            // A clip that ends before it starts.
            "\"trimEndUs\":10000000" to "\"trimEndUs\":-5",
            // Not a number.
            "\"schemaVersion\":1" to "\"schemaVersion\":{}",
        )
        for ((find, replacement) in damage) {
            assertContains(good, find)
            val text = good.replace(find, replacement)
            assertFailsWith<ProjectFormatException>(text) { ProjectJson.decode(text) }
        }
    }
}
