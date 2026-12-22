package app.controlme.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import app.controlme.BuildConfig
import app.controlme.core.Copy
import app.controlme.core.Fetch
import app.controlme.core.UpdateDecision
import app.controlme.core.Updates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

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

    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("Accept", "application/vnd.github+json")
        setRequestProperty("User-Agent", "ControlMe-Updater")
    }

    suspend fun check(): UpdateDecision = withContext(Dispatchers.IO) {
        _status.value = Status.Checking
        val fetch = try {
            val c = open(Updates.LATEST_URL)
            when (c.responseCode) {
                200 -> Fetch.Ok(c.inputStream.bufferedReader().readText())
                404 -> Fetch.NotFound
                else -> Fetch.Failed
            }
        } catch (_: Exception) {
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
        try {
            val shaUrl = d.shaUrl ?: return@withContext fail(Copy.BAD_FILE)
            val expected = Updates.parseSha256(open(shaUrl).inputStream.bufferedReader().readText()) ?: return@withContext fail(Copy.BAD_FILE)
            val file = File(context.cacheDir, "update.apk")
            val digest = MessageDigest.getInstance("SHA-256")
            open(d.apkUrl).inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        digest.update(buf, 0, n)
                        out.write(buf, 0, n)
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (actual != expected) { file.delete(); return@withContext fail(Copy.BAD_FILE) }

            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            val id = installer.createSession(params)
            installer.openSession(id).use { session ->
                session.openWrite("controlme.apk", 0, file.length()).use { out -> file.inputStream().use { it.copyTo(out) }; session.fsync(out) }
                val pi = PendingIntent.getBroadcast(
                    context, id, Intent(context, InstallResultReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(pi.intentSender)
            }
            _status.value = Status.Idle
        } catch (_: Exception) {
            fail(Copy.DOWNLOAD_FAILED)
        }
    }

    private fun fail(message: String) { _status.value = Status.Failed(message) }
}

/** Android asks you to confirm the install. This shows that screen. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1) == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
            context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
