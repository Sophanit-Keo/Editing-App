package io.github.sophanitkeo.editingapp.feature.licenses

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class LicensesScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun licenses() {
        compose.setContent { EditingAppTheme { LicensesContent(SnackbarHostState(), onBack = {}, onSelect = {}) } }
        compose.onRoot().captureRoboImage("src/test/screenshots/licenses.png")
    }

    @Test
    fun licenseText() {
        val notice = checkNotNull(Notices.find("font-bebas-neue"))
        val text = context.assets.open("${Notices.DIR}/${notice.texts.single()}").bufferedReader().use { it.readText() }
        compose.setContent {
            EditingAppTheme { LicenseContent(notice, LicenseTextState.Ready(LicenseText.layOut(text)), onBack = {}) }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/license_text.png")
    }
}
