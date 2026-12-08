package io.github.sophanitkeo.editingapp.feature.templates

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.music.LibrarySong
import io.github.sophanitkeo.editingapp.core.music.MusicLibrary
import io.github.sophanitkeo.editingapp.core.template.VideoTemplate
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class TemplateGalleryTest {
    @get:Rule
    val compose = createComposeRule()

    private val resources = ApplicationProvider.getApplicationContext<Context>().resources

    @Test
    fun `templates start with words in the app's language, for the sport`() {
        val words = VideoTemplateText.wording(resources, Sport.RUNNING, Locale.US, ZoneOffset.UTC)
        assertEquals("My year in sport", words.yearSubtitle)
        assertEquals("January", words.month(1))
        assertEquals("December", words.month(12))
        assertEquals("See you in 2027", words.nextYear(2027))
        assertEquals("Race day", words.raceDay)
        assertEquals("City 10K", words.eventName)
        val october4 = LocalDate.of(2026, 10, 4).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        assertEquals("October 4, 2026", words.date(october4))
        assertEquals("New personal best", words.personalBest)
        assertEquals("Gran Fondo", VideoTemplateText.wording(resources, Sport.CYCLING, Locale.US, ZoneOffset.UTC).eventName)
        // Months and dates follow the phone's language and time zone.
        val french = VideoTemplateText.wording(resources, Sport.RUNNING, Locale.FRANCE, ZoneOffset.ofHours(-5))
        assertEquals("janvier", french.month(1))
        assertEquals("3 octobre 2026", french.date(october4))
    }

    @Test
    fun `templates that suit the sport come first, and a tap opens one`() {
        assertEquals(VideoTemplate.entries, templatesFor(Sport.RUNNING))
        assertEquals(VideoTemplate.YEAR_IN_REVIEW, templatesFor(Sport.TENNIS).first())
        var opened: VideoTemplate? = null
        compose.setContent {
            EditingAppTheme { TemplateRow(Sport.RUNNING, year = 2026, enabled = true, onOpen = { opened = it }) }
        }

        compose.onNodeWithText("Golden Days").assertExists()
        compose.onNodeWithText("Race day").performClick()
        assertEquals(VideoTemplate.RACE_DAY, opened)
    }

    @Test
    fun `the sheet says what a template does, offers its songs, and picks the footage`() {
        val songs = mutableListOf<LibrarySong>()
        var picked = 0
        compose.setContent {
            EditingAppTheme {
                // As it sits over Home: a rounded sheet on a dimmed background.
                Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.BottomCenter) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Column {
                            Box(
                                Modifier
                                    .padding(vertical = 22.dp)
                                    .size(32.dp, 4.dp)
                                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(2.dp))
                                    .align(Alignment.CenterHorizontally),
                            )
                            TemplateSheetContent(
                                template = VideoTemplate.YEAR_IN_REVIEW,
                                sport = Sport.RUNNING,
                                year = 2026,
                                song = MusicLibrary.GOLDEN_DAYS,
                                playingUri = null,
                                actions = TemplateSheetActions(onSong = { songs += it }, onPick = { picked++ }),
                            )
                        }
                    }
                }
            }
        }

        compose.onNodeWithText("Year in review").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/template_sheet.png")

        compose.onNodeWithText("Elevate").performClick()
        assertEquals(listOf(MusicLibrary.ELEVATE), songs)
        compose.onNodeWithText("Pick photos and videos").performScrollTo().performClick()
        assertEquals(1, picked)
    }

    @Test
    fun `the three posters`() {
        compose.setContent {
            EditingAppTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    TemplateRow(Sport.CYCLING, year = 2026, enabled = true, onOpen = {}, modifier = Modifier.padding(vertical = 16.dp))
                }
            }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/template_posters.png")
    }
}
