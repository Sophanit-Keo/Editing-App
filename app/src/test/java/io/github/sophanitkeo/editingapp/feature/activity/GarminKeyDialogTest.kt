package io.github.sophanitkeo.editingapp.feature.activity

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.garmin.GarminProblem
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The dialog that takes a Garmin key. On Robolectric's default screen: with the Pixel 7 profile, a dialog with a
 * focused text field never lets a test go idle.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class GarminKeyDialogTest {
    @get:Rule
    val compose = createComposeRule()

    private val taps = mutableListOf<Any>()

    private fun show(state: KeyEntryState, onConnect: (String) -> Unit = {}) {
        compose.setContent {
            EditingAppTheme {
                GarminKeyDialog(state, onConnect = onConnect, onOpenKeyPage = { taps += "page" }, onDismiss = { taps += "dismiss" })
            }
        }
    }

    @Test
    fun theKeyIsTypedHiddenAndCheckedWithGarmin() {
        val keys = mutableListOf<String>()
        show(KeyEntryState(open = true), onConnect = { keys += it })

        // The field draws dots in place of the key's characters while it's hidden.
        val hidden = SemanticsMatcher.expectValue(SemanticsProperties.IsPasswordObfuscated, true)

        compose.onNodeWithText("Connect").assertIsNotEnabled()
        compose.onNodeWithText("API key").performTextInput("abc-123")
        compose.onNodeWithText("abc-123").assert(hidden)
        compose.onNodeWithContentDescription("Show key").performClick()
        compose.onNodeWithText("abc-123").assert(!hidden)
        compose.onNodeWithText("Get a key in Garmin Connect").performClick()
        compose.onNodeWithText("Connect").assertIsEnabled().performClick()

        assertEquals(listOf("abc-123"), keys)
        assertEquals(listOf<Any>("page"), taps)
    }

    @Test
    fun theKeyDialogSaysWhyAKeyWasTurnedDown() {
        show(KeyEntryState(open = true, problem = GarminProblem.KEY_REJECTED))

        compose.onNodeWithText("Garmin didn't accept this key. Check that you copied all of it and that it's still active.").assertExists()
    }

    @Test
    fun whileTheKeyIsCheckedItCantBeSentAgain() {
        show(KeyEntryState(open = true, checking = true))

        compose.onNodeWithText("Connect").assertIsNotEnabled()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(listOf<Any>("dismiss"), taps)
    }
}
