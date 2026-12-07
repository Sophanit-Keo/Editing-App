package io.github.sophanitkeo.editingapp

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.sophanitkeo.editingapp.core.store.ProjectStore
import io.github.sophanitkeo.editingapp.data.MediaAccess
import io.github.sophanitkeo.editingapp.data.MediaProbe
import io.github.sophanitkeo.editingapp.data.ProjectFactory
import io.github.sophanitkeo.editingapp.data.ProjectRepository
import io.github.sophanitkeo.editingapp.data.SettingsRepository
import io.github.sophanitkeo.editingapp.data.settingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

/**
 * Hand-written dependency container. The app is small enough that a DI framework would add more
 * setup than it saves.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /** For work that must finish even when the screen that started it goes away, such as saving. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val projectRepository = ProjectRepository(
        store = ProjectStore(File(appContext.filesDir, "projects")),
        io = Dispatchers.IO,
    )

    val settingsRepository = SettingsRepository(appContext.settingsDataStore)

    val mediaProbe = MediaProbe(appContext)

    val mediaAccess = MediaAccess(appContext.contentResolver)

    val projectFactory = ProjectFactory()

    val versionName: String = try {
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName.orEmpty()
    } catch (e: PackageManager.NameNotFoundException) {
        ""
    }
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> {
    error("No AppContainer provided")
}
