package io.github.sophanitkeo.editingapp.navigation

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import io.github.sophanitkeo.editingapp.core.store.ProjectKind
import io.github.sophanitkeo.editingapp.feature.home.HomeScreen
import io.github.sophanitkeo.editingapp.feature.licenses.LicenseScreen
import io.github.sophanitkeo.editingapp.feature.licenses.LicensesScreen
import io.github.sophanitkeo.editingapp.feature.photoeditor.PhotoEditorScreen
import io.github.sophanitkeo.editingapp.feature.settings.SettingsScreen
import io.github.sophanitkeo.editingapp.feature.videoeditor.VideoEditorScreen
import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute : NavKey

@Serializable
data class VideoEditorRoute(val projectId: String) : NavKey

@Serializable
data class PhotoEditorRoute(val projectId: String) : NavKey

@Serializable
data object SettingsRoute : NavKey

@Serializable
data object LicensesRoute : NavKey

@Serializable
data class LicenseRoute(val noticeId: String) : NavKey

fun editorRouteFor(kind: ProjectKind, projectId: String): NavKey = when (kind) {
    ProjectKind.VIDEO -> VideoEditorRoute(projectId)
    ProjectKind.PHOTO -> PhotoEditorRoute(projectId)
}

@Composable
fun AppNavigation() {
    // The back stack survives configuration changes and process death.
    val backStack = rememberNavBackStack(HomeRoute)
    val goBack: () -> Unit = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }

    NavDisplay(
        backStack = backStack,
        onBack = goBack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
            entry<HomeRoute> {
                HomeScreen(
                    onOpenProject = { kind, id -> backStack.add(editorRouteFor(kind, id)) },
                    onOpenSettings = { backStack.add(SettingsRoute) },
                )
            }
            entry<VideoEditorRoute> { route ->
                VideoEditorScreen(projectId = route.projectId, onBack = goBack)
            }
            entry<PhotoEditorRoute> { route ->
                PhotoEditorScreen(projectId = route.projectId, onBack = goBack)
            }
            entry<SettingsRoute> {
                SettingsScreen(onBack = goBack, onOpenLicenses = { backStack.add(LicensesRoute) })
            }
            entry<LicensesRoute> {
                LicensesScreen(onBack = goBack, onOpen = { backStack.add(LicenseRoute(it)) })
            }
            entry<LicenseRoute> { route ->
                LicenseScreen(noticeId = route.noticeId, onBack = goBack)
            }
        },
    )
}
