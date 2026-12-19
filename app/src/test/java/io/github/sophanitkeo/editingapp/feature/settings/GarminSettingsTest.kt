package io.github.sophanitkeo.editingapp.feature.settings

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.data.AppSettings
import io.github.sophanitkeo.editingapp.feature.activity.KeyEntryState
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Typing a Garmin key in Settings. On Robolectric's default screen: with the Pixel 7 profile, a dialog with a focused
 * text field never lets a test go idle.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class GarminSettingsTest {
    @get:Rule
    val compose = createComposeRule()

    private val taps = mutableListOf<Any>()

    @Test
    fun aKeyTypedInIsSentToBeChecked() {
        compose.setContent {
            EditingAppTheme {
                SettingsContent(
                    settings = AppSettings(UnitSystem.METRIC, Sport.RUNNING),
                    versionName = "1.0",
                    onBack = {},
                    onUnits = {},
                    onSport = {},
                    onLicenses = {},
                    garmin = GarminSettingsState(key = KeyEntryState(open = true)),
                    garminActions = GarminSettingsActions(
                        onCloseKeyEntry = { taps += "close" },
                        onConnect = { taps += "key $it" },
                    ),
                )
            }
        }

        compose.onNodeWithText("API key").performTextInput("abc")
        // The dialog's button, not the one in Settings under it.
        compose.onNode(hasText("Connect") and hasAnyAncestor(isDialog())).performClick()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(listOf<Any>("key abc", "close"), taps)
    }
}
