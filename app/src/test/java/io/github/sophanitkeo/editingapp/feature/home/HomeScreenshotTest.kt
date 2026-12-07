package io.github.sophanitkeo.editingapp.feature.home

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.store.ProjectKind
import io.github.sophanitkeo.editingapp.core.store.ProjectSummary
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
class HomeScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val now = 1_765_000_000_000L
    private val hour = 3_600_000L

    private val projects = listOf(
        ProjectSummary("1", "Club final · match point", ProjectKind.VIDEO, Sport.TENNIS, now - 2 * hour, 47_000_000, 6),
        ProjectSummary("2", "City 10K · new PB", ProjectKind.VIDEO, Sport.RUNNING, now - 26 * hour, 83_000_000, 12),
        ProjectSummary("3", "Race result", ProjectKind.PHOTO, Sport.RUNNING, now - 72 * hour, null, null),
        ProjectSummary("4", "Gran fondo climb", ProjectKind.VIDEO, Sport.CYCLING, now - 200 * hour, 31_500_000, 4),
    )

    private fun show(state: HomeUiState, onSelectSport: (Sport) -> Unit = {}, onNewVideo: () -> Unit = {}) {
        compose.setContent {
            EditingAppTheme {
                HomeContent(
                    state = state,
                    snackbarHostState = SnackbarHostState(),
                    onSelectSport = onSelectSport,
                    onNewVideo = onNewVideo,
                    onNewPhoto = {},
                    onOpen = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onOpenSettings = {},
                    now = now,
                )
            }
        }
    }

    @Test
    fun emptyHome() {
        show(HomeUiState(loaded = true, sport = Sport.RUNNING))
        compose.onNodeWithText("No projects yet").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/home_empty.png")
    }

    @Test
    fun homeWithProjects() {
        show(HomeUiState(projects = projects, loaded = true, sport = Sport.TENNIS))
        compose.onNodeWithText("Video · 0:47 · 6 clips").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/home_projects.png")
    }

    @Test
    fun buttonsReportTaps() {
        var sport: Sport? = null
        var newVideo = 0
        show(HomeUiState(loaded = true), onSelectSport = { sport = it }, onNewVideo = { newVideo++ })
        compose.onNodeWithText("Cycling").performClick()
        compose.onNodeWithText("New video").performClick()
        assertEquals(Sport.CYCLING, sport)
        assertEquals(1, newVideo)
    }
}
