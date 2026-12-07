package io.github.sophanitkeo.editingapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import io.github.sophanitkeo.editingapp.navigation.AppNavigation
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // The app is always dark, so the system bars always get light icons.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val container = (application as EditingApp).container
        setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                EditingAppTheme {
                    AppNavigation()
                }
            }
        }
    }
}
