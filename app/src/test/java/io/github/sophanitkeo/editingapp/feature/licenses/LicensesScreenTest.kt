package io.github.sophanitkeo.editingapp.feature.licenses

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The licenses list and a license's text, and what they send back. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class LicensesScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val opened = mutableListOf<String>()
    private var backs = 0

    private class FakeBrowser(private val installed: Boolean = true) : UriHandler {
        val pages = mutableListOf<String>()

        override fun openUri(uri: String) {
            // What Compose's own handler does when no app can open the page.
            if (!installed) throw IllegalArgumentException("Can't open $uri.")
            pages += uri
        }
    }

    private fun showList(browser: UriHandler = FakeBrowser()) {
        compose.setContent {
            EditingAppTheme {
                CompositionLocalProvider(LocalUriHandler provides browser) {
                    LicensesScreen(onBack = { backs++ }, onOpen = { opened += it })
                }
            }
        }
    }

    private fun scrollTo(text: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))
    }

    @Test
    fun `fonts and libraries open their texts`() {
        showList()

        compose.onNodeWithText("Bebas Neue").performClick()
        scrollTo("AndroidX")
        compose.onNodeWithText("The Android Open Source Project · Apache License 2.0").assertExists()
        compose.onNodeWithText("AndroidX").performClick()
        scrollTo("Open-source notices")
        compose.onNodeWithText("Open-source notices").performClick()
        compose.onNodeWithContentDescription("Back").performClick()

        assertEquals(listOf("font-bebas-neue", "androidx", "google-notices"), opened)
        assertEquals(1, backs)
    }

    @Test
    fun `terms online open in the browser`() {
        val browser = FakeBrowser()
        showList(browser)

        scrollTo("ML Kit")
        compose.onNodeWithText("ML Kit").performClick()

        assertEquals(listOf("https://developers.google.com/ml-kit/terms"), browser.pages)
        assertEquals(emptyList<String>(), opened)
    }

    @Test
    fun `without a browser, the list says where the terms are`() {
        showList(FakeBrowser(installed = false))

        scrollTo("Google Play services")
        compose.onNodeWithText("Google Play services").performClick()

        compose.onNodeWithText(
            "No app on this phone can open web pages. The terms are at https://developer.android.com/studio/terms.html",
        ).assertExists()
    }

    @Test
    fun `a license reads as its maker, headings and paragraphs`() {
        compose.setContent { EditingAppTheme { LicenseScreen(noticeId = "font-bebas-neue", onBack = { backs++ }) } }

        compose.waitUntil(5_000) { compose.onAllNodesWithText("PREAMBLE").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Bebas Neue").assertExists()
        compose.onNodeWithText("By Dharma Type").assertExists()
        compose.onNodeWithText("SIL OPEN FONT LICENSE Version 1.1 - 26 February 2007").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)
    }

    @Test
    fun `a notice with several texts shows them all`() {
        compose.setContent { EditingAppTheme { LicenseScreen(noticeId = "kotlin", onBack = {}) } }

        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("kotlinx.coroutines library.", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("By JetBrains").assertExists()
        scrollTo("END OF TERMS AND CONDITIONS")
    }

    @Test
    fun `a notice that's gone says so`() {
        compose.setContent { EditingAppTheme { LicenseScreen(noticeId = "gone", onBack = {}) } }

        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("This license can't be read.").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `the list shows the snackbar it's given`() {
        val snackbars = SnackbarHostState()
        compose.setContent { EditingAppTheme { LicensesContent(snackbars, onBack = {}, onSelect = {}) } }

        compose.onNodeWithText("Open-source licenses").assertExists()
        compose.onNodeWithText("This app is built with these fonts, songs, libraries and services. Tap one to read its license.")
            .assertExists()
    }
}
