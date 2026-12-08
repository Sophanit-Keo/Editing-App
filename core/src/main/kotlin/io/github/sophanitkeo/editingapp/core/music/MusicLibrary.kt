package io.github.sophanitkeo.editingapp.core.music

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToLong

/** Where a song that comes with the app is from. */
enum class SongSource {
    /** Made for this app, in `tools/music`. */
    ORIGINAL,

    /** By someone else, who dedicated it to the public domain under CC0 1.0. */
    CC0,
}

enum class SongMood {
    /** Warm and hopeful: looking back, celebrating. */
    UPLIFTING,

    /** High energy all the way: racing, training. */
    DRIVING,
}

/**
 * A song that comes with the app, and its beat grid: one steady tempo from [firstBeatUs] on, in bars of
 * [beatsPerBar] beats. Templates cut on its beats and land big moments on its [dropBars].
 */
data class LibrarySong(
    val id: String,
    val title: String,
    val artist: String,
    val source: SongSource,
    val mood: SongMood,
    /** Length of the song: the samples its file plays, after the encoder's priming that the edit list skips. */
    val durationUs: Long,
    val bpm: Double,
    /** Where the first bar starts. */
    val firstBeatUs: Long = 0,
    val beatsPerBar: Int = 4,
    /** The bars where the song drops into its biggest sections, counted from 0 at [firstBeatUs]. */
    val dropBars: List<Int> = emptyList(),
    /** Where its terms are published, for songs by others. */
    val page: String? = null,
) {
    init {
        require(bpm > 0) { "$id: bpm must be > 0" }
        require(durationUs > firstBeatUs) { "$id: the first beat must come before the end" }
    }

    /** Its file in the app's assets. */
    val assetPath: String get() = "${MusicLibrary.ASSET_DIR}/$id.m4a"

    /** The URI players open it by. */
    val uri: String get() = "${MusicLibrary.URI_PREFIX}$id.m4a"

    val beatUs: Double get() = 60_000_000.0 / bpm

    val barUs: Double get() = beatUs * beatsPerBar

    /** Where beat [beat] (0 at [firstBeatUs]) starts in the song. */
    fun beatStartUs(beat: Int): Long = firstBeatUs + (beat * beatUs).roundToLong()

    /** Where bar [bar] starts in the song. */
    fun barStartUs(bar: Int): Long = beatStartUs(bar * beatsPerBar)

    /** Where its drops start in the song, in order. */
    val dropsUs: List<Long> get() = dropBars.map(::barStartUs)

    /** How many whole beats there are from [firstBeatUs] to the end. */
    val beatCount: Int get() = floor((durationUs - firstBeatUs) / beatUs).toInt()

    /** Where to play it from for someone choosing a song: two bars before its first drop, else its first beat. */
    val previewStartUs: Long get() = dropBars.firstOrNull()?.let { barStartUs(max(0, it - PREVIEW_LEAD_BARS)) } ?: firstBeatUs

    private companion object {
        const val PREVIEW_LEAD_BARS = 2
    }
}

/** The songs that come with the app. Their files are in the assets, made by `tools/music/build.py`. */
object MusicLibrary {
    const val ASSET_DIR: String = "music"

    /** Songs are opened from the app's assets, which Media3 reads by this scheme. */
    const val URI_PREFIX: String = "asset:///$ASSET_DIR/"

    val GOLDEN_DAYS = LibrarySong(
        id = "golden-days",
        title = "Golden Days",
        artist = "Editing App",
        source = SongSource.ORIGINAL,
        mood = SongMood.UPLIFTING,
        durationUs = 140_142_857,
        bpm = 112.0,
        dropBars = listOf(16, 44),
    )

    val VICTORY_LAP = LibrarySong(
        id = "victory-lap",
        title = "Victory Lap",
        artist = "Editing App",
        source = SongSource.ORIGINAL,
        mood = SongMood.DRIVING,
        durationUs = 138_000_000,
        bpm = 128.0,
        dropBars = listOf(16, 48),
    )

    val ELEVATE = LibrarySong(
        id = "elevate",
        title = "Elevate",
        artist = "Fupi",
        source = SongSource.CC0,
        mood = SongMood.UPLIFTING,
        durationUs = 161_378_685,
        bpm = 174.0,
        dropBars = listOf(38, 90),
        page = "https://opengameart.org/node/109773",
    )

    val BRAVERY_RUN = LibrarySong(
        id = "bravery-run",
        title = "Bravery Run",
        artist = "MintoDog",
        source = SongSource.CC0,
        mood = SongMood.DRIVING,
        durationUs = 111_529_410,
        bpm = 170.0,
        page = "https://opengameart.org/content/bravery-run",
    )

    val songs: List<LibrarySong> = listOf(GOLDEN_DAYS, VICTORY_LAP, ELEVATE, BRAVERY_RUN)

    fun find(id: String): LibrarySong? = songs.find { it.id == id }

    /** The library song a project plays from [uri], or null when it's a song from the phone. */
    fun byUri(uri: String): LibrarySong? = songs.find { it.uri == uri }

    /** Whether [uri] points into the app's own assets rather than the phone's files. */
    fun isAsset(uri: String): Boolean = uri.startsWith("asset:///")
}
