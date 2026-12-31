package app.controlme.engine

import android.content.Context
import app.controlme.core.SiteCategory
import app.controlme.core.SiteList
import app.controlme.core.Sites
import app.controlme.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * The websites in each category. A copy ships with the app, and [refresh] downloads newer ones.
 * Only the lists you use are in memory. The lists come from https://github.com/hagezi/dns-blocklists (GPLv3).
 */
class SiteLists(private val context: Context, private val source: String = SOURCE) {
    @Volatile private var lists: Map<SiteCategory, SiteList> = emptyMap()
    private val mutex = Mutex()

    /** The loaded lists that [host] is on. */
    fun categoriesOf(host: String): Set<SiteCategory> = lists.filterValues { host in it }.keys

    /** Loads the lists for [wanted], and drops the others. */
    suspend fun load(wanted: Set<SiteCategory>) = withContext(Dispatchers.IO) {
        mutex.withLock { lists = wanted.associateWith { lists[it] ?: read(it) } }
    }

    /** Downloads newer lists for [wanted]. Keeps the old one if a download fails or looks broken. True if every download worked. */
    suspend fun refresh(wanted: Set<SiteCategory>): Boolean = withContext(Dispatchers.IO) {
        wanted.map { c -> runCatching { download(c) }.getOrDefault(false) }.all { it }
    }

    private suspend fun download(c: SiteCategory): Boolean {
        val raw = File(context.cacheDir, "${c.name}.txt")
        val packed = File(context.cacheDir, "${c.name}.list")
        try {
            Updater.save("$source/${remoteName(c)}-onlydomains.txt", raw)
            val new = raw.useLines { SiteList.parse(it) }
            return mutex.withLock {
                if (!SiteList.looksRight((lists[c] ?: read(c)).size, new.size)) return@withLock false
                GZIPOutputStream(packed.outputStream()).use { out -> raw.inputStream().use { it.copyTo(out) } }
                saved(c).parentFile?.mkdirs()
                // Moving a finished file means a crash can't leave half a list.
                if (!packed.renameTo(saved(c))) return@withLock false
                if (c in lists) lists = lists + (c to new)
                true
            }
        } finally {
            raw.delete()
            packed.delete()
        }
    }

    private fun saved(c: SiteCategory) = File(context.filesDir, "sites/${c.name.lowercase()}.list")

    /** The newest copy on the phone, or the one that came with the app. */
    private fun read(c: SiteCategory): SiteList =
        runCatching { parse(saved(c).inputStream()) }.getOrNull()?.takeIf { it.size > 0 }
            ?: runCatching { parse(context.assets.open("sites/${c.name.lowercase()}.list")) }.getOrDefault(SiteList.EMPTY)

    private fun parse(packed: InputStream): SiteList = GZIPInputStream(packed).bufferedReader().useLines { SiteList.parse(it) }

    private fun remoteName(c: SiteCategory) = when (c) {
        SiteCategory.Adult -> "nsfw"
        SiteCategory.Social -> "social"
        SiteCategory.Gambling -> "gambling.mini"
    }

    private companion object { const val SOURCE = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard" }
}
