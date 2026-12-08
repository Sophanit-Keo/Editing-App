package io.github.sophanitkeo.editingapp.feature.licenses

import androidx.annotation.StringRes
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.music.LibrarySong
import io.github.sophanitkeo.editingapp.core.music.MusicLibrary
import io.github.sophanitkeo.editingapp.core.music.SongSource

/**
 * A font, song, library or service this app is built with, and the terms it comes under.
 *
 * Names of software, of its makers and of licenses are proper names, so they're kept here as they're written. What's
 * said about them, and the names that are descriptions instead, are in strings.xml.
 */
data class Notice(
    /** Stays the same from version to version, since the back stack keeps it. */
    val id: String,
    /** Its name as its makers write it, or null when it's named by [title]. */
    val name: String?,
    /** Who made it. */
    val by: String? = null,
    /** The license or terms it comes under. */
    val license: String? = null,
    /** What it covers, when its name alone doesn't say. */
    @param:StringRes val about: Int? = null,
    /** Its texts, bundled in the assets under [Notices.DIR], shown one after the other. */
    val texts: List<String> = emptyList(),
    /** Where its terms are, when they aren't bundled. */
    val url: String? = null,
    /** Its name when that's a description rather than a proper name. */
    @param:StringRes val title: Int? = null,
) {
    init {
        require((name == null) != (title == null)) { "$id needs a name or a title" }
        require(texts.isEmpty() != (url == null)) { "$id needs bundled texts or a link" }
    }
}

data class NoticeSection(@param:StringRes val title: Int, val notices: List<Notice>)

/**
 * Everything the app ships that others made. When a dependency is added or updated, check this list against
 * `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`, and run `tools/licenses/google_notices.py`
 * again if a Google Play services or ML Kit library changed.
 */
object Notices {
    /** The folder in the assets that holds the license texts. */
    const val DIR = "licenses"

    private const val OFL = "SIL Open Font License 1.1"
    private const val APACHE = "Apache License 2.0"
    private val apacheText = listOf("apache-2.0.txt")

    private fun font(id: String, name: String, by: String) =
        Notice(id = "font-$id", name = name, by = by, license = OFL, texts = listOf("font-$id.txt"))

    private fun apache(id: String, name: String, by: String, @StringRes about: Int? = null) =
        Notice(id = id, name = name, by = by, license = APACHE, about = about, texts = apacheText)

    /** A song by someone else in the music library, which they dedicated to the public domain. */
    private fun song(song: LibrarySong) =
        Notice(id = "song-${song.id}", name = song.title, by = song.artist, license = CC0, texts = listOf("cc0-1.0.txt"))

    private const val CC0 = "CC0 1.0 Universal"

    val sections = listOf(
        NoticeSection(
            R.string.licenses_fonts,
            listOf(
                font("anton", "Anton", "The Anton Project Authors"),
                font("barlow-condensed", "Barlow Condensed", "The Barlow Project Authors"),
                font("bebas-neue", "Bebas Neue", "Dharma Type"),
                font("oswald", "Oswald", "The Oswald Project Authors"),
                font("teko", "Teko", "The Teko Project Authors"),
            ),
        ),
        // The songs made for this app are part of it; these are the others'.
        NoticeSection(R.string.licenses_music, MusicLibrary.songs.filter { it.source == SongSource.CC0 }.map(::song)),
        NoticeSection(
            R.string.licenses_libraries,
            listOf(
                apache("androidx", "AndroidX", "The Android Open Source Project", R.string.licenses_about_androidx),
                Notice(
                    id = "kotlin",
                    name = "Kotlin and kotlinx",
                    by = "JetBrains",
                    license = APACHE,
                    about = R.string.licenses_about_kotlin,
                    // kotlinx.coroutines' NOTICE file, which the Apache License asks to pass on.
                    texts = listOf("notice-kotlinx-coroutines.txt") + apacheText,
                ),
                apache("compose-multiplatform", "Compose Multiplatform", "JetBrains"),
                apache("coil", "Coil", "Coil Contributors"),
                apache("okio", "Okio", "Square, Inc."),
                apache("guava", "Guava", "Google", R.string.licenses_about_guava),
                apache("accompanist", "Accompanist Drawable Painter", "Google"),
                apache("firebase", "Firebase and Google Data Transport", "Google", R.string.licenses_about_firebase),
                Notice(
                    id = "annotations",
                    name = null,
                    title = R.string.licenses_annotations,
                    license = APACHE,
                    about = R.string.licenses_about_annotations,
                    texts = apacheText,
                ),
                Notice(
                    id = "protobuf",
                    name = "Protocol Buffers",
                    by = "Google Inc.",
                    license = "BSD 3-Clause License",
                    about = R.string.licenses_about_protobuf,
                    texts = listOf("bsd-3-clause-protobuf.txt"),
                ),
                Notice(
                    id = "checker-framework",
                    name = "Checker Framework qualifiers",
                    by = "The Checker Framework developers",
                    license = "MIT License",
                    texts = listOf("mit-checker-qual.txt"),
                ),
            ),
        ),
        NoticeSection(
            R.string.licenses_google,
            listOf(
                Notice(
                    id = "play-services",
                    name = "Google Play services",
                    by = "Google",
                    license = "Android Software Development Kit License",
                    about = R.string.licenses_about_play_services,
                    url = "https://developer.android.com/studio/terms.html",
                ),
                Notice(
                    id = "ml-kit",
                    name = "ML Kit",
                    by = "Google",
                    license = "ML Kit Terms of Service",
                    about = R.string.licenses_about_ml_kit,
                    url = "https://developers.google.com/ml-kit/terms",
                ),
                Notice(
                    id = "google-notices",
                    name = null,
                    title = R.string.licenses_google_notices,
                    about = R.string.licenses_about_google_notices,
                    texts = listOf("google-notices.txt"),
                ),
            ),
        ),
    )

    fun find(id: String): Notice? = sections.firstNotNullOfOrNull { section -> section.notices.find { it.id == id } }
}
