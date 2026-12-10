package io.github.sophanitkeo.editingapp.garmin

import io.github.sophanitkeo.editingapp.core.activity.ActivityFiles
import io.github.sophanitkeo.editingapp.core.model.Sport
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.net.MalformedURLException
import java.net.URL
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Base64
import java.util.Locale

/** What went wrong talking to Garmin Connect. */
enum class GarminProblem {
    /** No API key is saved. */
    NO_KEY,

    /** Garmin turned the key down: mistyped, expired or revoked. */
    KEY_REJECTED,

    /** Too many requests for now. */
    RATE_LIMITED,

    /** No answer: the phone is offline or Garmin can't be reached. */
    OFFLINE,

    /** Garmin answered with an error of its own. */
    SERVER,

    /** The activity isn't there any more. */
    NOT_FOUND,

    /** An answer the app doesn't understand, or a file too big to be an activity. */
    BAD_RESPONSE,

    /** The key couldn't be saved on this phone. */
    KEY_NOT_SAVED,
}

/** A failed Garmin Connect request. The message never holds the key or a token. */
class GarminException(val problem: GarminProblem, cause: Throwable? = null) : Exception("Garmin Connect: $problem", cause)

/** An activity in the Garmin Connect list. Values are null when Garmin didn't send them. */
data class GarminActivity(
    val id: Long,
    val name: String,
    /** Garmin's activity type, such as `running` or `road_biking`. */
    val typeKey: String? = null,
    val startEpochMs: Long? = null,
    /** When it started, by the clock where it took place. */
    val startLocal: LocalDateTime? = null,
    val distanceM: Double? = null,
    /** Time on the timer. */
    val durationS: Double? = null,
    /** Time from start to finish, pauses included. */
    val elapsedS: Double? = null,
    val elevationGainM: Double? = null,
    val avgHeartRate: Double? = null,
) {
    val sport: Sport get() = sportOf(typeKey)

    /** When it ended, or null when that isn't known. */
    val endEpochMs: Long?
        get() {
            val start = startEpochMs ?: return null
            val seconds = elapsedS ?: durationS ?: return null
            return start + (seconds * 1000).toLong()
        }

    /** Whether any of the time from [fromEpochMs] to [toEpochMs] falls within the activity. */
    fun overlaps(fromEpochMs: Long, toEpochMs: Long): Boolean {
        val start = startEpochMs ?: return false
        val end = endEpochMs ?: return false
        return fromEpochMs <= end && toEpochMs >= start
    }

    companion object {
        /** The app's sport for one of Garmin's activity types. */
        fun sportOf(typeKey: String?): Sport {
            val key = typeKey?.lowercase(Locale.ROOT) ?: return Sport.OTHER
            return when {
                "run" in key -> Sport.RUNNING
                "cycl" in key || "bik" in key || "ride" in key -> Sport.CYCLING
                "tennis" in key -> Sport.TENNIS
                else -> Sport.OTHER
            }
        }
    }
}

/** Garmin Connect as the app uses it: a connection made with the user's API key, their activities, and their files. */
interface GarminSource {
    /** Whether an API key is saved, so activities can be listed. */
    val connected: StateFlow<Boolean>

    /**
     * Checks [key] with Garmin and saves it in place of any other. Throws [GarminException] if Garmin turns it down
     * or can't be reached; the key isn't saved then.
     */
    suspend fun connect(key: String)

    /** Forgets the saved key. */
    suspend fun disconnect()

    /**
     * Activities, newest first: [limit] of them from the [start]th on. With [from] and [to], only those on those days.
     * Throws [GarminException].
     */
    suspend fun activities(
        start: Int = 0,
        limit: Int = GarminClient.PAGE_SIZE,
        from: LocalDate? = null,
        to: LocalDate? = null,
    ): List<GarminActivity>

    /** The original file of activity [id] as Garmin hands it out: a ZIP archive holding the FIT file. */
    suspend fun download(id: Long): ByteArray
}

/**
 * Talks to the Garmin Connect Personal API with the user's own API key: lists their activities and downloads the
 * original file of one. The key comes from [keys]; it is exchanged for an access token, kept in memory only and used
 * until it is about to expire. Requests run on [io].
 */
class GarminClient(
    private val keys: GarminKeyStore,
    private val transport: HttpTransport = UrlConnectionTransport(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
    private val baseUrl: String = BASE_URL,
) : GarminSource {
    private class AccessToken(val value: String, val expiresAtMs: Long)

    private val mutex = Mutex()

    /** Guarded by [mutex]. */
    private var token: AccessToken? = null

    private val _connected = MutableStateFlow(keys.hasKey())

    override val connected: StateFlow<Boolean> = _connected.asStateFlow()

    override suspend fun connect(key: String): Unit = withContext(io) {
        val trimmed = key.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() || it.code < 0x20 }) {
            throw GarminException(GarminProblem.KEY_REJECTED)
        }
        mutex.withLock {
            val fresh = requestToken(trimmed)
            try {
                keys.save(trimmed)
            } catch (e: GeneralSecurityException) {
                throw GarminException(GarminProblem.KEY_NOT_SAVED, e)
            } catch (e: IOException) {
                throw GarminException(GarminProblem.KEY_NOT_SAVED, e)
            } catch (e: ProviderException) {
                // What some phones' Keystores throw instead.
                throw GarminException(GarminProblem.KEY_NOT_SAVED, e)
            }
            token = fresh
            _connected.value = true
        }
    }

    /** Forgets the saved key and any token. */
    override suspend fun disconnect(): Unit = withContext(io) {
        mutex.withLock {
            token = null
            keys.clear()
            _connected.value = false
        }
    }

    override suspend fun activities(start: Int, limit: Int, from: LocalDate?, to: LocalDate?): List<GarminActivity> {
        val url = buildString {
            append(baseUrl).append(SEARCH_PATH).append("?start=").append(start).append("&limit=").append(limit)
            if (from != null) append("&startDate=").append(from)
            if (to != null) append("&endDate=").append(to)
        }
        val response = authorized { bearer ->
            HttpRequest("GET", url, mapOf(AUTHORIZATION to bearer, "Accept" to "application/json"))
        }
        if (!response.isSuccess) throw GarminException(GarminProblem.BAD_RESPONSE)
        return parseActivities(response.text())
    }

    override suspend fun download(id: Long): ByteArray {
        var url = "$baseUrl$DOWNLOAD_PATH$id"
        var response = authorized { bearer ->
            HttpRequest("GET", url, mapOf(AUTHORIZATION to bearer, "Accept" to DOWNLOAD_ACCEPT), ActivityFiles.MAX_FILE_BYTES)
        }
        // A download may be handed over to file storage. The key's token stays with Garmin's API: it isn't sent on.
        var hops = 0
        while (response.isRedirect && hops < MAX_REDIRECTS) {
            url = resolve(url, response.location.orEmpty())
            response = withContext(io) {
                send(HttpRequest("GET", url, mapOf("Accept" to DOWNLOAD_ACCEPT), ActivityFiles.MAX_FILE_BYTES))
            }
            failOnError(response)
            hops++
        }
        if (!response.isSuccess || response.body.isEmpty()) throw GarminException(GarminProblem.BAD_RESPONSE)
        return response.body
    }

    /** Sends a request with a valid token, getting a new one once if Garmin no longer takes the one it has. */
    private suspend fun authorized(request: (String) -> HttpRequest): HttpResponse = withContext(io) {
        val first = send(request("Bearer ${token(forceNew = false)}"))
        val response = if (first.code == 401) send(request("Bearer ${token(forceNew = true)}")) else first
        failOnError(response)
        response
    }

    private suspend fun token(forceNew: Boolean): String = mutex.withLock {
        val current = token
        if (!forceNew && current != null && current.expiresAtMs - now() > MIN_TOKEN_LIFE_MS) return@withLock current.value
        token = null
        val key = keys.read() ?: run {
            // Saved, but it can't be read any more: it has to be typed in again.
            if (keys.hasKey()) keys.clear()
            _connected.value = false
            throw GarminException(GarminProblem.NO_KEY)
        }
        val fresh = requestToken(key)
        token = fresh
        fresh.value
    }

    private fun requestToken(key: String): AccessToken {
        val response = send(HttpRequest("POST", baseUrl + TOKEN_PATH, mapOf("Accept" to "*/*", AUTHORIZATION to "ApiKey $key")))
        failOnError(response)
        if (!response.isSuccess) throw GarminException(GarminProblem.BAD_RESPONSE)
        val value = response.text().trim().removeSurrounding("\"")
        if (value.isEmpty() || value.any { it.isWhitespace() }) throw GarminException(GarminProblem.BAD_RESPONSE)
        return AccessToken(value, expiryOf(value) ?: (now() + FALLBACK_TOKEN_LIFE_MS))
    }

    private fun send(request: HttpRequest): HttpResponse = try {
        transport.execute(request)
    } catch (e: ResponseTooBigException) {
        throw GarminException(GarminProblem.BAD_RESPONSE, e)
    } catch (e: IOException) {
        throw GarminException(GarminProblem.OFFLINE, e)
    }

    private fun failOnError(response: HttpResponse) {
        val problem = when (response.code) {
            in 200..399 -> return
            401, 403 -> GarminProblem.KEY_REJECTED
            404, 410 -> GarminProblem.NOT_FOUND
            429 -> GarminProblem.RATE_LIMITED
            in 500..599 -> GarminProblem.SERVER
            else -> GarminProblem.BAD_RESPONSE
        }
        throw GarminException(problem)
    }

    private fun resolve(base: String, location: String): String {
        val resolved = try {
            URL(URL(base), location)
        } catch (e: MalformedURLException) {
            throw GarminException(GarminProblem.BAD_RESPONSE, e)
        }
        if (resolved.protocol != "https") throw GarminException(GarminProblem.BAD_RESPONSE)
        return resolved.toString()
    }

    companion object {
        const val BASE_URL: String = "https://personal.connectapi.garmin.com"

        /** Where people create their personal API key, in Garmin Connect's settings. */
        const val KEY_PAGE_URL: String = "https://connect.garmin.com/app/settings/personalApiToken"

        const val PAGE_SIZE: Int = 20

        private const val TOKEN_PATH = "/personalapitoken-service/personal-api/personal-api-key/token"
        private const val SEARCH_PATH = "/activitylist-service/activities/search/activities"
        private const val DOWNLOAD_PATH = "/download-service/files/activity/"
        private const val AUTHORIZATION = "Authorization"
        private const val DOWNLOAD_ACCEPT = "application/zip, application/x-zip-compressed, application/octet-stream"
        private const val MAX_REDIRECTS = 3

        /** A token closer than this to expiring is replaced: a download mustn't fail halfway. */
        private const val MIN_TOKEN_LIFE_MS = 60 * 60 * 1000L

        /** How long a token whose expiry can't be read is taken to last. */
        private const val FALLBACK_TOKEN_LIFE_MS = 2 * 60 * 60 * 1000L

        private val json = Json { ignoreUnknownKeys = true }
        private val GARMIN_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

        /** When a token (a JSON Web Token) expires, from its `exp` claim, or null if it can't be read. */
        internal fun expiryOf(token: String): Long? {
            val payload = token.split('.').getOrNull(1) ?: return null
            return try {
                val claims = json.parseToJsonElement(String(Base64.getUrlDecoder().decode(payload), Charsets.UTF_8))
                ((claims as? JsonObject)?.get("exp") as? JsonPrimitive)?.longOrNull?.let { it * 1000 }
            } catch (e: IllegalArgumentException) {
                // Not Base64, or not JSON (SerializationException is an IllegalArgumentException).
                null
            }
        }

        /** Activities in a search answer: a list of them, or an object holding one. Entries without an ID are skipped. */
        internal fun parseActivities(text: String): List<GarminActivity> {
            val root = try {
                json.parseToJsonElement(text)
            } catch (e: SerializationException) {
                throw GarminException(GarminProblem.BAD_RESPONSE, e)
            }
            val list = root as? JsonArray ?: (root as? JsonObject)?.get("activityList") as? JsonArray
                ?: throw GarminException(GarminProblem.BAD_RESPONSE)
            return list.mapNotNull { (it as? JsonObject)?.let(::parseActivity) }
        }

        private fun parseActivity(item: JsonObject): GarminActivity? {
            val id = item.long("activityId") ?: return null
            val type = (item["activityType"] as? JsonObject)?.string("typeKey")
            val start = item.long("beginTimestamp") ?: item.string("startTimeGMT")?.let(::parseTime)
                ?.toInstant(ZoneOffset.UTC)?.toEpochMilli()
            return GarminActivity(
                id = id,
                name = item.string("activityName").orEmpty(),
                typeKey = type,
                startEpochMs = start,
                startLocal = item.string("startTimeLocal")?.let(::parseTime),
                distanceM = item.double("distance"),
                durationS = item.double("duration") ?: item.double("movingDuration"),
                elapsedS = item.double("elapsedDuration"),
                elevationGainM = item.double("elevationGain"),
                avgHeartRate = item.double("averageHR"),
            )
        }

        private fun parseTime(text: String): LocalDateTime? = try {
            LocalDateTime.parse(text.trim().take(19), GARMIN_TIME)
        } catch (e: DateTimeParseException) {
            null
        }

        private fun JsonObject.primitive(name: String): JsonPrimitive? = get(name) as? JsonPrimitive

        private fun JsonObject.long(name: String): Long? =
            primitive(name)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() }

        private fun JsonObject.double(name: String): Double? = primitive(name)?.doubleOrNull?.takeIf { it.isFinite() }

        private fun JsonObject.string(name: String): String? =
            primitive(name)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
    }
}
