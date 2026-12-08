package io.github.sophanitkeo.editingapp.export

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * File names for exports: the project's name and when it was exported, e.g. `Club final 2026-12-07 14.32.05.mp4`.
 */
object ExportNames {
    /** Longest part of a file name taken from the project's name, so the whole name stays well within limits. */
    const val MAX_PROJECT_NAME_CHARS: Int = 60

    private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss", Locale.ROOT)

    /** Characters that file systems or the gallery don't allow in names. */
    private val unsafe = Regex("""[\\/:*?"<>|\p{Cntrl}]""")
    private val spaces = Regex("""\s+""")

    fun video(projectName: String, exportedAtEpochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        name(projectName, "Video", exportedAtEpochMs, zone, "mp4")

    /** A photo's name, ending in [extension] (`jpg` or `png`). */
    fun photo(projectName: String, exportedAtEpochMs: Long, extension: String, zone: ZoneId = ZoneId.systemDefault()): String =
        name(projectName, "Photo", exportedAtEpochMs, zone, extension)

    private fun name(projectName: String, fallback: String, exportedAtEpochMs: Long, zone: ZoneId, extension: String): String {
        val base = projectName
            .replace(unsafe, " ")
            .replace(spaces, " ")
            .trim()
            // A leading dot would hide the file.
            .trimStart('.')
            .take(MAX_PROJECT_NAME_CHARS)
            .trim()
            .ifEmpty { fallback }
        return "$base ${stamp.format(Instant.ofEpochMilli(exportedAtEpochMs).atZone(zone))}.$extension"
    }

    /** `name.mp4`, then `name (2).mp4`, `name (3).mp4`… : the first of these that [taken] says is free. */
    fun firstFree(name: String, taken: (String) -> Boolean): String {
        if (!taken(name)) return name
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        val stem = name.substring(0, dot)
        val extension = name.substring(dot)
        return generateSequence(2) { it + 1 }.map { "$stem ($it)$extension" }.first { !taken(it) }
    }
}
