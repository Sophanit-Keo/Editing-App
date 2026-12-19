package io.github.sophanitkeo.editingapp.garmin

import io.github.sophanitkeo.editingapp.core.model.Sport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Base64

@OptIn(ExperimentalCoroutinesApi::class)
class GarminClientTest {

    /** Keeps the key in memory, readable or not, as a Keystore that lost its key would leave it. */
    private class MemoryKeyStore(var key: String? = null, var readable: Boolean = true) : GarminKeyStore {
        var failSave: Exception? = null

        override fun hasKey(): Boolean = key != null

        override fun read(): String? = key?.takeIf { readable }

        override fun save(key: String) {
            failSave?.let { throw it }
            this.key = key
            readable = true
        }

        override fun clear() {
            key = null
        }
    }

    /** Answers each request with [answer], keeping what was asked. */
    private class FakeTransport(var answer: (HttpRequest) -> HttpResponse) : HttpTransport {
        val requests = mutableListOf<HttpRequest>()

        override fun execute(request: HttpRequest): HttpResponse {
            requests += request
            return answer(request)
        }
    }

    private var nowMs = 1_000_000_000_000L
    private val keys = MemoryKeyStore()

    private fun TestScope.client(transport: HttpTransport) = GarminClient(
        keys = keys,
        transport = transport,
        io = StandardTestDispatcher(testScheduler),
        now = { nowMs },
        baseUrl = BASE,
    )

    /** A JSON Web Token that expires [lifeMs] from now. */
    private fun token(name: String, lifeMs: Long = 24 * HOUR_MS): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val header = encoder.encodeToString("""{"alg":"none"}""".toByteArray())
        val payload = encoder.encodeToString("""{"sub":"$name","exp":${(nowMs + lifeMs) / 1000}}""".toByteArray())
        return "$header.$payload.signature"
    }

    private fun ok(text: String) = HttpResponse(200, text.toByteArray())

    private fun status(code: Int) = HttpResponse(code, ByteArray(0))

    private val HttpRequest.isToken: Boolean get() = method == "POST" && url == BASE + TOKEN_PATH

    private val HttpRequest.authorization: String? get() = headers["Authorization"]

    private suspend fun problemOf(block: suspend () -> Unit): GarminProblem {
        try {
            block()
        } catch (e: GarminException) {
            return e.problem
        }
        fail("Expected a GarminException")
        error("unreachable")
    }

    @Test
    fun connectingChecksTheKeyWithGarminAndSavesIt() = runTest {
        val transport = FakeTransport { ok("\"${token("first")}\"") }
        val garmin = client(transport)
        assertFalse(garmin.connected.value)

        garmin.connect("  my-key \n")

        val request = transport.requests.single()
        assertTrue(request.isToken)
        assertEquals("ApiKey my-key", request.authorization)
        assertEquals("my-key", keys.key)
        assertTrue(garmin.connected.value)
    }

    @Test
    fun aKeyGarminTurnsDownIsNotSaved() = runTest {
        val garmin = client(FakeTransport { status(401) })

        val problem = try {
            garmin.connect("wrong-key")
            null
        } catch (e: GarminException) {
            // Nothing that's logged may hold the key.
            assertFalse(e.toString().contains("wrong-key"))
            e.problem
        }

        assertEquals(GarminProblem.KEY_REJECTED, problem)
        assertNull(keys.key)
        assertFalse(garmin.connected.value)
    }

    @Test
    fun aKeyWithSpacesInsideIsTurnedDownWithoutAskingGarmin() = runTest {
        val transport = FakeTransport { ok(token("t")) }
        val garmin = client(transport)

        assertEquals(GarminProblem.KEY_REJECTED, problemOf { garmin.connect("two words") })
        assertEquals(GarminProblem.KEY_REJECTED, problemOf { garmin.connect("   ") })
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun aKeyThePhoneCantKeepIsNotSaved() = runTest {
        keys.failSave = java.security.ProviderException("Keystore trouble")
        val garmin = client(FakeTransport { ok(token("t")) })

        assertEquals(GarminProblem.KEY_NOT_SAVED, problemOf { garmin.connect("key") })
        assertFalse(garmin.connected.value)
    }

    @Test
    fun theTokenIsUsedUntilItIsAboutToExpire() = runTest {
        val issued = mutableListOf<String>()
        val transport = FakeTransport { request ->
            if (request.isToken) ok(token("t${issued.size + 1}", lifeMs = 3 * HOUR_MS).also(issued::add)) else ok("[]")
        }
        val garmin = client(transport)
        garmin.connect("key")

        garmin.activities()
        garmin.activities()
        assertEquals(1, issued.size)
        assertEquals(listOf("Bearer ${issued[0]}", "Bearer ${issued[0]}"), transport.requests.drop(1).map { it.authorization })

        // Less than an hour left: a download mustn't fail halfway.
        nowMs += 2 * HOUR_MS + 1
        garmin.activities()
        assertEquals(2, issued.size)
        assertEquals("Bearer ${issued[1]}", transport.requests.last().authorization)
    }

    @Test
    fun aTokenGarminNoLongerTakesIsReplacedOnce() = runTest {
        var tokens = 0
        var searches = 0
        val transport = FakeTransport { request ->
            when {
                request.isToken -> ok(token("t${++tokens}"))
                ++searches == 1 -> status(401)
                else -> ok("[]")
            }
        }
        val garmin = client(transport)
        garmin.connect("key")

        assertEquals(emptyList<GarminActivity>(), garmin.activities())
        assertEquals(2, tokens)
        assertEquals(2, searches)
    }

    @Test
    fun aKeyThatStopsWorkingSaysSo() = runTest {
        val transport = FakeTransport { request -> if (request.isToken && keys.key == null) ok(token("t")) else status(401) }
        val garmin = client(transport)
        keys.key = "revoked"

        assertEquals(GarminProblem.KEY_REJECTED, problemOf { garmin.activities() })
    }

    @Test
    fun withoutAKeyNothingIsAsked() = runTest {
        val transport = FakeTransport { ok("[]") }
        val garmin = client(transport)

        assertEquals(GarminProblem.NO_KEY, problemOf { garmin.activities() })
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun aKeyThatCantBeReadAnyMoreIsForgotten() = runTest {
        keys.key = "saved"
        keys.readable = false
        val transport = FakeTransport { ok("[]") }
        val garmin = client(transport)
        assertTrue(garmin.connected.value)

        assertEquals(GarminProblem.NO_KEY, problemOf { garmin.activities() })

        assertNull(keys.key)
        assertFalse(garmin.connected.value)
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun disconnectingForgetsTheKeyAndToken() = runTest {
        val transport = FakeTransport { request -> if (request.isToken) ok(token("t")) else ok("[]") }
        val garmin = client(transport)
        garmin.connect("key")

        garmin.disconnect()

        assertNull(keys.key)
        assertFalse(garmin.connected.value)
        assertEquals(GarminProblem.NO_KEY, problemOf { garmin.activities() })
    }

    @Test
    fun listsActivitiesPageByPageAndDayByDay() = runTest {
        val transport = FakeTransport { request ->
            if (request.isToken) {
                ok(token("t"))
            } else {
                ok(
                    """[{"activityId": 42, "activityName": "Morning run", "activityType": {"typeKey": "running"},
                       "beginTimestamp": 1791096000000, "startTimeLocal": "2026-10-04 08:40:00", "distance": 10012.5,
                       "duration": 2900.0, "elapsedDuration": 3000.0, "elevationGain": 52.0, "averageHR": 151.0}]""",
                )
            }
        }
        val garmin = client(transport)
        garmin.connect("key")

        val activities = garmin.activities(start = 20, limit = 20, from = LocalDate.of(2026, 10, 3), to = LocalDate.of(2026, 10, 5))

        val search = transport.requests.last()
        assertEquals("GET", search.method)
        assertEquals(
            "$BASE/activitylist-service/activities/search/activities?start=20&limit=20&startDate=2026-10-03&endDate=2026-10-05",
            search.url,
        )
        val run = activities.single()
        assertEquals(42L, run.id)
        assertEquals("Morning run", run.name)
        assertEquals(Sport.RUNNING, run.sport)
        assertEquals(1_791_096_000_000L, run.startEpochMs)
        assertEquals(LocalDateTime.of(2026, 10, 4, 8, 40), run.startLocal)
        assertEquals(10012.5, run.distanceM!!, 0.0)
        assertEquals(1_791_099_000_000L, run.endEpochMs)
        assertEquals(151.0, run.avgHeartRate!!, 0.0)
    }

    @Test
    fun answersBecomeProblemsPeopleCanActOn() = runTest {
        val answers = mapOf(
            429 to GarminProblem.RATE_LIMITED,
            500 to GarminProblem.SERVER,
            503 to GarminProblem.SERVER,
            404 to GarminProblem.NOT_FOUND,
            403 to GarminProblem.KEY_REJECTED,
            418 to GarminProblem.BAD_RESPONSE,
        )
        for ((code, expected) in answers) {
            val garmin = client(FakeTransport { request -> if (request.isToken) ok(token("t")) else status(code) })
            garmin.connect("key")
            assertEquals("HTTP $code", expected, problemOf { garmin.activities() })
        }
        val offline = client(FakeTransport { throw IOException("No network") })
        assertEquals(GarminProblem.OFFLINE, problemOf { offline.connect("key") })
        val huge = client(FakeTransport { request -> if (request.isToken) ok(token("t")) else throw ResponseTooBigException(1) })
        huge.connect("key")
        assertEquals(GarminProblem.BAD_RESPONSE, problemOf { huge.download(1) })
        val garbled = client(FakeTransport { request -> if (request.isToken) ok(token("t")) else ok("<html>") })
        garbled.connect("key")
        assertEquals(GarminProblem.BAD_RESPONSE, problemOf { garbled.activities() })
    }

    @Test
    fun downloadsFollowRedirectsWithoutTheToken() = runTest {
        val file = byteArrayOf(0x50, 0x4b, 0x03, 0x04, 1, 2, 3)
        val transport = FakeTransport { request ->
            when {
                request.isToken -> ok(token("t"))
                request.url == "$BASE/download-service/files/activity/42" -> HttpResponse(302, ByteArray(0), "https://files.example.com/a.zip?sig=1")
                request.url == "https://files.example.com/a.zip?sig=1" -> HttpResponse(200, file)
                else -> status(404)
            }
        }
        val garmin = client(transport)
        garmin.connect("key")

        assertArrayEquals(file, garmin.download(42))

        val (api, storage) = transport.requests.drop(1)
        assertTrue(api.authorization!!.startsWith("Bearer "))
        assertNull(storage.authorization)
        assertTrue(storage.headers.values.none { it.contains("key") })
    }

    @Test
    fun downloadsGoNowhereButHttps() = runTest {
        val transport = FakeTransport { request ->
            if (request.isToken) ok(token("t")) else HttpResponse(302, ByteArray(0), "http://files.example.com/a.zip")
        }
        val garmin = client(transport)
        garmin.connect("key")

        assertEquals(GarminProblem.BAD_RESPONSE, problemOf { garmin.download(42) })
        assertEquals(2, transport.requests.size)
    }

    @Test
    fun readsTheListInEitherShapeSkippingEntriesWithoutAnId() {
        val list = GarminClient.parseActivities(
            """{"activityList": [{"activityName": "no id"}, {"activityId": 7, "activityName": "Ride",
               "activityType": {"typeKey": "road_biking"}, "startTimeGMT": "2026-10-04 06:40:00", "duration": 60}]}""",
        )

        val ride = list.single()
        assertEquals(7L, ride.id)
        assertEquals(Sport.CYCLING, ride.sport)
        assertEquals(1_791_096_000_000L, ride.startEpochMs)
        assertEquals(1_791_096_060_000L, ride.endEpochMs)
        assertNull(ride.startLocal)
    }

    @Test
    fun readsWhenATokenExpires() {
        assertEquals(nowMs + HOUR_MS, GarminClient.expiryOf(token("t", HOUR_MS)))
        assertNull(GarminClient.expiryOf("not-a-token"))
        assertNull(GarminClient.expiryOf("a.!!!.c"))
    }

    @Test
    fun matchesGarminTypesToSportsAndTimes() {
        assertEquals(Sport.RUNNING, GarminActivity.sportOf("trail_running"))
        assertEquals(Sport.CYCLING, GarminActivity.sportOf("mountain_biking"))
        assertEquals(Sport.CYCLING, GarminActivity.sportOf("indoor_cycling"))
        assertEquals(Sport.TENNIS, GarminActivity.sportOf("tennis_v2"))
        assertEquals(Sport.OTHER, GarminActivity.sportOf("lap_swimming"))
        assertEquals(Sport.OTHER, GarminActivity.sportOf(null))

        val run = GarminActivity(1, "Run", startEpochMs = 10_000, durationS = 10.0)
        assertTrue(run.overlaps(19_000, 30_000))
        assertTrue(run.overlaps(0, 10_000))
        assertFalse(run.overlaps(20_001, 30_000))
        assertFalse(GarminActivity(2, "No times").overlaps(0, Long.MAX_VALUE))
    }

    private companion object {
        const val BASE = "https://garmin.test"
        const val TOKEN_PATH = "/personalapitoken-service/personal-api/personal-api-key/token"
        const val HOUR_MS = 60 * 60 * 1000L
    }
}
