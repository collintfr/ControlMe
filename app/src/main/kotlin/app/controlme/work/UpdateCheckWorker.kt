package app.controlme.work

import android.content.Context
import androidx.work.*
import app.controlme.core.Copy
import app.controlme.core.UpdateDecision
import app.controlme.engine.Notifications
import app.controlme.update.Updater
import java.util.concurrent.TimeUnit

/** Checks for a new version once a day and posts a notice if there is one. */
class UpdateCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val d = Updater.check()
        if (d is UpdateDecision.Available) {
            Notifications.show(applicationContext, Notifications.ID_UPDATE, Notifications.UPDATES,
                Copy.updateReady(d.version.toString()), Copy.OPEN_CONTROLME_AND_GO_TO)
        }
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<UpdateCheckWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("update-check", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
