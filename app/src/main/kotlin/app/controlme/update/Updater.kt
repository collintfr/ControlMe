package app.controlme.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import app.controlme.BuildConfig
import app.controlme.core.Copy
import app.controlme.core.Fetch
import app.controlme.core.UpdateDecision
import app.controlme.core.Updates
import app.controlme.engine.startNewTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.HashingSource
import okio.buffer
import okio.sink
import java.io.File
import java.io.IOException
import java.time.Duration

/** Checks GitHub Releases for a newer ControlMe and installs it. The decisions live in [Updates]. */
object Updater {
    sealed interface Status {
        data object Idle : Status
        data object Checking : Status
        data object UpToDate : Status
        data object CantCheck : Status
        data class Available(val d: UpdateDecision.Available) : Status
        data object Downloading : Status
        data class Failed(val message: String) : Status
    }

    private val _status = MutableStateFlow<Status>(Status.Idle)
    val status: StateFlow<Status> = _status

    val current: String get() = BuildConfig.VERSION_NAME

    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(Duration.ofSeconds(15)).readTimeout(Duration.ofSeconds(30)).build()
    }

    private fun <T> get(url: String, read: (Response) -> T): T {
        val request = Request.Builder().url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "ControlMe-Updater")
            .build()
        return http.newCall(request).execute().use(read)
    }

    private fun <T> download(url: String, read: (Response) -> T): T = get(url) {
        if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
        read(it)
    }

    suspend fun check(): UpdateDecision = withContext(Dispatchers.IO) {
        _status.value = Status.Checking
        val fetch = try {
            get(Updates.LATEST_URL) {
                when (it.code) {
                    200 -> Fetch.Ok(it.body.string())
                    404 -> Fetch.NotFound
                    else -> Fetch.Failed
                }
            }
        } catch (_: IOException) {
            Fetch.Failed
        }
        val d = Updates.decide(current, fetch)
        _status.value = when (d) {
            UpdateDecision.UpToDate -> Status.UpToDate
            UpdateDecision.CantCheck -> Status.CantCheck
            is UpdateDecision.Available -> Status.Available(d)
        }
        d
    }

    /** Downloads the APK, checks its SHA-256, and hands it to Android's installer. */
    suspend fun install(context: Context, d: UpdateDecision.Available) = withContext(Dispatchers.IO) {
        _status.value = Status.Downloading
        _status.value = try {
            val apk = File(context.cacheDir, "update.apk")
            val expected = d.shaUrl?.let { url -> download(url) { Updates.parseSha256(it.body.string()) } }
            if (expected != null && save(d.apkUrl, apk) == expected) {
                handToInstaller(context, apk)
                Status.Idle
            } else {
                apk.delete()
                Status.Failed(Copy.BAD_FILE)
            }
        } catch (_: Exception) {
            Status.Failed(Copy.DOWNLOAD_FAILED)
        }
    }

    /** Saves [url] to [file] and returns its SHA-256. */
    internal fun save(url: String, file: File): String = download(url) { response ->
        HashingSource.sha256(response.body.source()).use { source ->
            file.sink().buffer().use { it.writeAll(source) }
            source.hash.hex()
        }
    }

    private fun handToInstaller(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val id = installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
        installer.openSession(id).use { session ->
            session.openWrite("controlme.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val result = PendingIntent.getBroadcast(
                context, id, Intent(context, InstallResultReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(result.intentSender)
        }
    }
}

/** Android asks you to confirm the install. This shows that screen. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1) != PackageInstaller.STATUS_PENDING_USER_ACTION) return
        IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)?.let(context::startNewTask)
    }
}
