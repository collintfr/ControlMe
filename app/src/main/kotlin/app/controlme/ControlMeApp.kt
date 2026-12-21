package app.controlme

import android.app.Application
import android.content.Context
import app.controlme.engine.AppCatalog
import app.controlme.engine.Engine
import app.controlme.engine.Notifications
import app.controlme.work.UpdateCheckWorker

class ControlMeApp : Application() {
    lateinit var engine: Engine
        private set
    lateinit var catalog: AppCatalog
        private set

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        catalog = AppCatalog(this)
        engine = Engine.create(this, catalog)
        // WorkManager may not be ready in some test setups; the app works without the daily check.
        runCatching { UpdateCheckWorker.schedule(this) }
    }
}

val Context.engine: Engine get() = (applicationContext as ControlMeApp).engine
val Context.catalog: AppCatalog get() = (applicationContext as ControlMeApp).catalog
