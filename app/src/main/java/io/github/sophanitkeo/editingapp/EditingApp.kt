package io.github.sophanitkeo.editingapp

import android.app.Application

class EditingApp : Application() {

    /** App-wide objects, created once. Screens reach them through [LocalAppContainer]. */
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
