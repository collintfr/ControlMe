package app.controlme.work

import android.content.Context
import androidx.work.*
import app.controlme.core.SiteCategory
import app.controlme.core.Sites
import app.controlme.engine
import app.controlme.siteLists
import java.util.concurrent.TimeUnit

/** Updates the lists of websites once a week, for the categories you use. */
class SiteListWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        val done = c.siteLists.refresh(Sites.wanted(c.engine.state.value.rules))
        return if (done || runAttemptCount >= 3) Result.success() else Result.retry()
    }

    companion object {
        private const val NAME = "site-lists"

        /** Runs each week while you use a category, and stops when you use none. */
        fun schedule(context: Context, wanted: Set<SiteCategory>) {
            val work = WorkManager.getInstance(context)
            if (wanted.isEmpty()) { work.cancelUniqueWork(NAME); return }
            val req = PeriodicWorkRequestBuilder<SiteListWorker>(7, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
