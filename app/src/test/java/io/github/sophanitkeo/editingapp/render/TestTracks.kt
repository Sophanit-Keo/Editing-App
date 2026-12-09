package io.github.sophanitkeo.editingapp.render

import io.github.sophanitkeo.editingapp.core.activity.ActivityFiles
import io.github.sophanitkeo.editingapp.core.activity.ActivityTrack
import io.github.sophanitkeo.editingapp.core.activity.TestFit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Watch activities with a route worth drawing, for the app's tests. */
internal object TestTracks {
    /** A ten-minute loop around a park, over two hills, at about 3.3 m/s. */
    val parkLoop: ActivityTrack by lazy {
        val points = mutableListOf<TestFit.Point>()
        var distance = 0.0
        var last: Pair<Double, Double>? = null
        for (second in 0..600) {
            val t = 2 * PI * second / 600
            // A rounded, lopsided loop of about 2 km.
            val north = 260 * sin(t) + 60 * sin(2 * t)
            val east = 380 * cos(t) - 40 * cos(3 * t)
            last?.let { (n, e) -> distance += hypot(north - n, east - e) }
            last = north to east
            points += TestFit.Point(
                seconds = second,
                latitude = 11.55 + north / 111_320.0,
                longitude = 104.92 + east / (111_320.0 * cos(11.55 * PI / 180)),
                distanceM = distance,
                altitudeM = 12 + 9 * sin(2 * t + 0.6) + 4 * sin(5 * t),
                speedMps = 3.3,
                heartRate = 150 + (second / 60),
            )
        }
        ActivityFiles.read(TestFit.activity(points))
    }
}
