package app.controlme

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import app.controlme.engine.AppCatalog
import app.controlme.engine.Engine
import app.controlme.engine.Notifications
import app.controlme.engine.SiteLists
import app.controlme.ui.theme.Palette
import app.controlme.widget.Widgets
import app.controlme.work.UpdateCheckWorker

class ControlMeApp : Application() {
    lateinit var engine: Engine
        private set
    lateinit var catalog: AppCatalog
        private set

    lateinit var siteLists: SiteLists
        private set

    override fun onCreate() {
        super.onCreate()
        Palette.load(this)
        Notifications.createChannels(this)
        catalog = AppCatalog(this)
        siteLists = SiteLists(this)
        engine = Engine.create(this, catalog)
        // WorkManager may not be ready in some test setups; the app works without the daily check.
        runCatching { UpdateCheckWorker.schedule(this) }
    }

    /** Android calls this when you change your system colors. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        Palette.load(this)
        Widgets.refresh(this)
    }
}

val Context.engine: Engine get() = (applicationContext as ControlMeApp).engine
val Context.catalog: AppCatalog get() = (applicationContext as ControlMeApp).catalog
val Context.siteLists: SiteLists get() = (applicationContext as ControlMeApp).siteLists
