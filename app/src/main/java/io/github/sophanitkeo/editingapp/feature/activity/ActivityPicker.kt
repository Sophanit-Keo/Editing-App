package io.github.sophanitkeo.editingapp.feature.activity

import android.util.Log
import io.github.sophanitkeo.editingapp.core.activity.ActivityFileException
import io.github.sophanitkeo.editingapp.core.activity.ActivityTrack
import io.github.sophanitkeo.editingapp.core.model.ActivityLink
import io.github.sophanitkeo.editingapp.core.model.ActivitySource
import io.github.sophanitkeo.editingapp.data.ActivityStore
import io.github.sophanitkeo.editingapp.garmin.GarminActivity
import io.github.sophanitkeo.editingapp.garmin.GarminClient
import io.github.sophanitkeo.editingapp.garmin.GarminException
import io.github.sophanitkeo.editingapp.garmin.GarminProblem
import io.github.sophanitkeo.editingapp.garmin.GarminSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What linking watch activities takes: Garmin Connect, where activities are kept, and how picked files are read. */
class ActivityServices(
    val garmin: GarminSource,
    val store: ActivityStore,
    val readFile: suspend (uri: String) -> ActivityPicker.PickedFile,
)

/** Why linking an activity failed. */
sealed interface LinkProblem {
    data class Garmin(val problem: GarminProblem) : LinkProblem

    /** The file holds no activity the app can read. */
    data object NotAnActivity : LinkProblem

    /** The picked file couldn't be read. */
    data object FileUnreadable : LinkProblem

    /** The activity couldn't be saved with the project. */
    data object NotSaved : LinkProblem
}

/** The Garmin Connect activities offered, a page at a time. */
data class GarminList(
    val activities: List<GarminActivity> = emptyList(),
    val loading: Boolean = false,
    val problem: GarminProblem? = null,
    /** Garmin has nothing more to show. */
    val complete: Boolean = false,
)

/** The sheet for linking a watch activity to a project. */
data class ActivitySheetState(
    val open: Boolean = false,
    /** A Garmin key is saved, so Garmin Connect's activities can be listed. */
    val connected: Boolean = false,
    /** The days the footage was recorded on, when they're known; the list can be narrowed to them. */
    val footageDays: ClosedRange<LocalDate>? = null,
    /** Only activities on [footageDays] are listed. */
    val onFootageDays: Boolean = true,
    val list: GarminList = GarminList(),
    /** Garmin activities that were going on while the footage was recorded. */
    val matching: Set<Long> = emptySet(),
    /** The Garmin activity being downloaded and linked, or [FILE] for a file. */
    val linking: Long? = null,
    /** Why the latest link failed; shown until the next try. */
    val problem: LinkProblem? = null,
    /** The dialog for typing in a Garmin key: whether it's open, the key being checked, or why it was turned down. */
    val key: KeyEntryState = KeyEntryState(),
) {
    val busy: Boolean get() = linking != null

    /** The list is narrowed to the footage's days. */
    val filtered: Boolean get() = onFootageDays && footageDays != null

    companion object {
        /** [linking] while a file is being read. */
        const val FILE: Long = -1L
    }
}

/** Typing in a Garmin key: whether the dialog for it is [open], the key being checked with Garmin, or why that failed. */
data class KeyEntryState(val open: Boolean = false, val checking: Boolean = false, val problem: GarminProblem? = null) {
    /** The dialog as the check of a key ends with [problem], or closed if it was closed meanwhile. */
    fun checked(problem: GarminProblem?): KeyEntryState = if (open && problem != null) KeyEntryState(open = true, problem = problem) else KeyEntryState()
}

/**
 * Picks the watch activity to link to a project: one from Garmin Connect, downloaded with the user's key, or a file
 * from the phone. Either way the activity's file is kept with the project, and [ActivityPicker.Linked] says what was
 * linked. Shared by the video and photo editors; runs in their [scope].
 */
class ActivityPicker(
    private val scope: CoroutineScope,
    private val garmin: GarminSource,
    private val store: ActivityStore,
    /** Reads a picked file; throws [IOException], or [ActivityFileException] if it's too big to be an activity. */
    private val readFile: suspend (uri: String) -> PickedFile,
) {
    /** A file picked on the phone: its name, without folders, and what's in it. */
    class PickedFile(val name: String, val bytes: ByteArray)

    /** An activity linked: the project's [link] to it, and its [track], ready to show. */
    class Linked(val link: ActivityLink, val track: ActivityTrack?)

    private val _state = MutableStateFlow(ActivitySheetState(connected = garmin.connected.value))
    val state: StateFlow<ActivitySheetState> = _state.asStateFlow()

    private var footageSpans: List<LongRange> = emptyList()
    private var listJob: Job? = null
    private var linkJob: Job? = null

    init {
        scope.launch {
            garmin.connected.collect { connected ->
                _state.update { it.copy(connected = connected) }
                if (!connected) {
                    listJob?.cancel()
                    _state.update { it.copy(list = GarminList()) }
                }
            }
        }
    }

    /**
     * Opens the sheet for footage recorded over [spans] (Unix ms): Garmin activities on those days are listed, and
     * those going on at the time are marked.
     */
    fun open(spans: List<LongRange>, zone: ZoneId = ZoneId.systemDefault()) {
        footageSpans = spans
        _state.update {
            it.copy(
                open = true,
                footageDays = daysOf(spans, zone),
                onFootageDays = true,
                problem = null,
                key = KeyEntryState(),
            )
        }
        reload()
    }

    fun close() {
        listJob?.cancel()
        linkJob?.cancel()
        _state.update { it.copy(open = false, linking = null, list = GarminList()) }
    }

    /** Lists only activities on the footage's days, or all of them. */
    fun showFootageDaysOnly(only: Boolean) {
        if (_state.value.onFootageDays == only) return
        _state.update { it.copy(onFootageDays = only) }
        reload()
    }

    /** Loads the list again from the start, such as after a problem. */
    fun reload() {
        listJob?.cancel()
        _state.update { it.copy(list = GarminList()) }
        loadMore()
    }

    /** Loads the next page of the list. */
    fun loadMore() {
        val current = _state.value
        if (!current.open || !current.connected || current.list.loading || current.list.complete) return
        val days = current.footageDays.takeIf { current.onFootageDays }
        _state.update { it.copy(list = it.list.copy(loading = true, problem = null)) }
        listJob = scope.launch {
            try {
                val page = garmin.activities(
                    start = current.list.activities.size,
                    limit = GarminClient.PAGE_SIZE,
                    from = days?.start,
                    to = days?.endInclusive,
                )
                _state.update { state ->
                    val known = state.list.activities.mapTo(mutableSetOf()) { it.id }
                    val activities = state.list.activities + page.filter { it.id !in known }
                    state.copy(
                        list = GarminList(activities, complete = page.size < GarminClient.PAGE_SIZE),
                        matching = activities.filter(::matchesFootage).mapTo(mutableSetOf()) { it.id },
                    )
                }
            } catch (e: GarminException) {
                Log.w(TAG, "Couldn't list Garmin activities", e)
                _state.update { it.copy(list = it.list.copy(loading = false, problem = e.problem)) }
            }
        }
    }

    /** Opens the dialog for typing in a Garmin key: the first one, or a new one when Garmin turns the saved one down. */
    fun enterKey() {
        // A key still being checked from before goes on being checked.
        _state.update { it.copy(key = it.key.copy(open = true, problem = null)) }
    }

    /** Closes the key dialog. A key being checked is still saved if Garmin takes it. */
    fun closeKeyEntry() {
        _state.update { it.copy(key = it.key.copy(open = false, problem = null)) }
    }

    /** Checks the Garmin key typed in and saves it in place of any other; the list loads again once it's in. */
    fun connect(key: String) {
        if (_state.value.key.checking) return
        _state.update { it.copy(key = it.key.copy(checking = true, problem = null)) }
        scope.launch {
            try {
                garmin.connect(key)
                _state.update { it.copy(connected = true, key = it.key.checked(problem = null)) }
                if (_state.value.open) reload()
            } catch (e: GarminException) {
                Log.w(TAG, "Couldn't connect to Garmin", e)
                _state.update { it.copy(key = it.key.checked(e.problem)) }
            }
        }
    }

    /** Downloads [activity] from Garmin Connect and links it to project [projectId]. */
    fun pickGarmin(projectId: String, activity: GarminActivity, onLinked: (Linked) -> Unit) {
        link(projectId, activity.id, onLinked) {
            val bytes = garmin.download(activity.id)
            store.attach(projectId, bytes, "garmin-${activity.id}", activity.name, ActivitySource.GARMIN_CONNECT, activity.id)
        }
    }

    /** Reads the activity file at [uri] (a FIT file, or a ZIP archive holding one) and links it to [projectId]. */
    fun pickFile(projectId: String, uri: String, onLinked: (Linked) -> Unit) {
        link(projectId, ActivitySheetState.FILE, onLinked) {
            val file = try {
                readFile(uri)
            } catch (e: IOException) {
                Log.w(TAG, "Couldn't read the picked activity file", e)
                throw UnreadableFile()
            }
            val name = file.name.substringBeforeLast('.').trim()
            store.attach(projectId, file.bytes, name, name, ActivitySource.FILE)
        }
    }

    private class UnreadableFile : Exception()

    private fun link(projectId: String, id: Long, onLinked: (Linked) -> Unit, attach: suspend () -> ActivityLink) {
        if (_state.value.busy) return
        _state.update { it.copy(linking = id, problem = null) }
        linkJob = scope.launch {
            val problem = try {
                val link = attach()
                val track = store.track(projectId, link)
                _state.update { it.copy(open = false, linking = null, list = GarminList()) }
                onLinked(Linked(link, track))
                return@launch
            } catch (e: CancellationException) {
                throw e
            } catch (e: GarminException) {
                LinkProblem.Garmin(e.problem)
            } catch (e: ActivityFileException) {
                Log.w(TAG, "Not an activity", e)
                LinkProblem.NotAnActivity
            } catch (e: UnreadableFile) {
                LinkProblem.FileUnreadable
            } catch (e: IOException) {
                Log.w(TAG, "Couldn't save the activity", e)
                LinkProblem.NotSaved
            }
            _state.update { it.copy(linking = null, problem = problem) }
        }
    }

    private fun matchesFootage(activity: GarminActivity): Boolean =
        footageSpans.any { activity.overlaps(it.first, it.last) }

    private companion object {
        const val TAG = "ActivityPicker"

        /** The days [spans] fall on, a day either side: Garmin files activities under the day where they took place. */
        fun daysOf(spans: List<LongRange>, zone: ZoneId): ClosedRange<LocalDate>? {
            if (spans.isEmpty()) return null
            val first = Instant.ofEpochMilli(spans.minOf { it.first }).atZone(zone).toLocalDate()
            val last = Instant.ofEpochMilli(spans.maxOf { it.last }).atZone(zone).toLocalDate()
            return first.minusDays(1)..last.plusDays(1)
        }
    }
}
