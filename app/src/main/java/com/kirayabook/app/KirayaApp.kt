package com.kirayabook.app

import android.app.Application
import android.content.Context
import com.kirayabook.app.data.KirayaDb
import com.kirayabook.app.data.Repository
import com.kirayabook.app.data.Settings
import com.kirayabook.app.data.SettingsStore
import com.kirayabook.app.data.World
import com.kirayabook.app.notify.Daily
import com.kirayabook.app.notify.Widget
import com.kirayabook.app.ui.Nav
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Manual dependency container: one database, one repository, one settings store. */
class AppContainer(
    context: Context,
    val db: KirayaDb = KirayaDb.build(context),
    val settingsStore: SettingsStore = SettingsStore(context),
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val repo = Repository(db)

    /** Shared live view of all data, so every screen reads the same snapshot. */
    val world: StateFlow<World?> = repo.snapshot.stateIn(scope, SharingStarted.Eagerly, null)
    val settings: StateFlow<Settings?> = settingsStore.flow.stateIn(scope, SharingStarted.Eagerly, null)

    /** Screen stack, kept here so it survives the activity being recreated (language switch). */
    val nav = Nav()

    /**
     * Stops the live views and closes the database. Room's close waits for queries already
     * running, so nothing touches the database afterwards. Tests call it when an app ends.
     */
    fun close() {
        scope.cancel()
        db.close()
    }
}

open class KirayaApp : Application() {
    lateinit var container: AppContainer
        private set

    /** Screen tests swap in an in-memory database and skip the background work. */
    protected open fun createContainer(): AppContainer = AppContainer(this)
    protected open val runsBackgroundWork: Boolean = true

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        container = createContainer()
        if (runsBackgroundWork) container.scope.launch {
            val s = container.settingsStore.get()
            Daily.createChannel(this@KirayaApp, s.lang)
            Daily.schedule(this@KirayaApp, s.notifyMinutes)
            container.repo.refresh()
        }
        // Keep the home screen widget in step with the data.
        if (runsBackgroundWork) container.scope.launch {
            container.world.filterNotNull().debounce(1500).collect { Widget.update(this@KirayaApp) }
        }
    }
}

val Context.container: AppContainer get() = (applicationContext as KirayaApp).container
