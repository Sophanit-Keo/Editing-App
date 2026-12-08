package io.github.sophanitkeo.editingapp.feature.music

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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.core.music.LibrarySong
import io.github.sophanitkeo.editingapp.core.music.MusicLibrary
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class SongChooserTest {
    @get:Rule
    val compose = createComposeRule()

    private val played = mutableListOf<LibrarySong>()
    private val chosen = mutableListOf<LibrarySong>()
    private var stopped = 0
    private var fromPhone = 0

    /** The chooser as it sits over the editor: a rounded sheet on a dimmed background. */
    private fun show(chosenUri: String?, playingUri: String?) {
        compose.setContent {
            EditingAppTheme {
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
                            SongChooserContent(
                                chosenUri = chosenUri,
                                playingUri = playingUri,
                                actions = SongChooserActions(
                                    onPlay = { played += it },
                                    onStop = { stopped++ },
                                    onChoose = { chosen += it },
                                    onFromPhone = { fromPhone++ },
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `every song shows who made it, its mood, tempo and length, and the one under the video is chosen`() {
        show(chosenUri = MusicLibrary.GOLDEN_DAYS.uri, playingUri = MusicLibrary.ELEVATE.uri)

        compose.onNodeWithText("Editing App · Uplifting · 112 BPM").assertExists()
        compose.onNodeWithText("Fupi · Uplifting · 174 BPM").assertExists()
        compose.onNodeWithText("MintoDog · Driving · 170 BPM").assertExists()
        compose.onNodeWithText("2:20").assertExists()
        compose.onNode(hasSongTitle("Golden Days")).assertIsSelected()
        compose.onNode(hasSongTitle("Victory Lap")).assertIsNotSelected()
        compose.onRoot().captureRoboImage("src/test/screenshots/song_chooser.png")
    }

    @Test
    fun `a song plays from its button, stops from it when playing, and is chosen with a tap`() {
        show(chosenUri = null, playingUri = MusicLibrary.ELEVATE.uri)

        compose.onNodeWithContentDescription("Play Victory Lap").performClick()
        assertEquals(listOf(MusicLibrary.VICTORY_LAP), played)
        compose.onNodeWithContentDescription("Stop Elevate").performClick()
        assertEquals(1, stopped)
        assertEquals(1, played.size)

        compose.onNodeWithText("Bravery Run").performClick()
        assertEquals(listOf(MusicLibrary.BRAVERY_RUN), chosen)

        compose.onNodeWithText("From your phone").performClick()
        assertEquals(1, fromPhone)
    }

    /** A song's row, which can be chosen. */
    private fun hasSongTitle(title: String) = hasText(title) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)
}
