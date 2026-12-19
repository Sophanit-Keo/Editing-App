package io.github.sophanitkeo.editingapp.feature.settings

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.data.AppSettings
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
class SettingsScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val taps = mutableListOf<Any>()

    private fun show(settings: AppSettings?, garmin: GarminSettingsState = GarminSettingsState()) {
        compose.setContent {
            EditingAppTheme {
                SettingsContent(
                    settings = settings,
                    versionName = "1.0",
                    onBack = { taps += "back" },
                    onUnits = { taps += it },
                    onSport = { taps += it },
                    onLicenses = { taps += "licenses" },
                    garmin = garmin,
                    garminActions = GarminSettingsActions(
                        onEnterKey = { taps += "enter key" },
                        onCloseKeyEntry = { taps += "close key" },
                        onConnect = { taps += "key $it" },
                        onDisconnect = { taps += "disconnect" },
                    ),
                )
            }
        }
    }

    @Test
    fun settings() {
        show(AppSettings(UnitSystem.METRIC, Sport.RUNNING))
        compose.onRoot().captureRoboImage("src/test/screenshots/settings.png")
    }

    @Test
    fun choicesAndLinksReportTaps() {
        show(AppSettings(UnitSystem.METRIC, Sport.RUNNING))

        compose.onNodeWithText("Imperial (mi, ft)").performScrollTo().performClick()
        compose.onNodeWithText("Tennis").performScrollTo().performClick()
        compose.onNodeWithText("Open-source licenses").performScrollTo().performClick()

        assertEquals(listOf(UnitSystem.IMPERIAL, Sport.TENNIS, "licenses"), taps)
    }

    @Test
    fun garminConnectsWithAKey() {
        show(AppSettings(UnitSystem.METRIC, Sport.RUNNING))

        compose.onNodeWithText("Link your watch activities to videos and photos").performScrollTo()
        compose.onNodeWithText("Connect").performClick()

        assertEquals(listOf<Any>("enter key"), taps)
    }

    @Test
    fun garminDisconnectsOnceConfirmed() {
        show(AppSettings(UnitSystem.METRIC, Sport.RUNNING), GarminSettingsState(connected = true))
        compose.onNodeWithText("Connected with your personal API key").performScrollTo()
        compose.onRoot().captureRoboImage("src/test/screenshots/settings_garmin_connected.png")

        compose.onNodeWithText("Disconnect").performClick()
        compose.onNodeWithText("Disconnect Garmin?").assertExists()
        assertEquals(emptyList<Any>(), taps)
        compose.onNode(hasText("Disconnect") and hasAnyAncestor(isDialog())).performClick()

        assertEquals(listOf<Any>("disconnect"), taps)
    }

    @Test
    fun aboutShowsBeforeSettingsLoad() {
        show(settings = null)

        compose.onNodeWithText("Version 1.0").assertExists()
        compose.onNodeWithText("Open-source licenses").performScrollTo().performClick()
        assertEquals(listOf<Any>("licenses"), taps)
    }
}
