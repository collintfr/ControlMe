package app.controlme.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A version like 1.4.2 or 1.4.2-beta.1. A pre-release sorts before the plain version. */
data class SemVer(val major: Int, val minor: Int, val patch: Int, val pre: String? = null) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int {
        compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch }).let { if (it != 0) return it }
        return when {
            pre == other.pre -> 0
            pre == null -> 1
            other.pre == null -> -1
            else -> comparePre(pre, other.pre)
        }
    }

    override fun toString() = "$major.$minor.$patch" + (pre?.let { "-$it" } ?: "")

    companion object {
        private val re = Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)(?:-([0-9A-Za-z.-]+))?$")

        fun parse(s: String): SemVer? {
            val m = re.matchEntire(s.trim()) ?: return null
            val (a, b, c, p) = m.destructured
            return SemVer(a.toIntOrNull() ?: return null, b.toIntOrNull() ?: return null, c.toIntOrNull() ?: return null, p.ifEmpty { null })
        }

        private fun comparePre(a: String, b: String): Int {
            val xs = a.split('.')
            val ys = b.split('.')
            for (i in 0 until minOf(xs.size, ys.size)) {
                val x = xs[i]
                val y = ys[i]
                val xn = x.toLongOrNull()
                val yn = y.toLongOrNull()
                val c = when {
                    xn != null && yn != null -> xn.compareTo(yn)
                    xn != null -> -1
                    yn != null -> 1
                    else -> x.compareTo(y)
                }
                if (c != 0) return c
            }
            return xs.size.compareTo(ys.size)
        }
    }
}

@Serializable
data class ReleaseAsset(val name: String, @SerialName("browser_download_url") val url: String, val size: Long = 0)

@Serializable
data class Release(
    @SerialName("tag_name") val tag: String,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<ReleaseAsset> = emptyList(),
    val body: String? = null,
)

/** What the shell got back from GitHub. */
sealed interface Fetch {
    data class Ok(val body: String) : Fetch
    data object NotFound : Fetch
    data object Failed : Fetch
}

sealed interface UpdateDecision {
    data object UpToDate : UpdateDecision
    data object CantCheck : UpdateDecision
    data class Available(val version: SemVer, val apkUrl: String, val shaUrl: String?) : UpdateDecision
}

object Updates {
    const val REPO = "collintfr/controlme"
    const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"

    fun parse(body: String): Release? = runCatching { CoreJson.decodeFromString(Release.serializer(), body) }.getOrNull()

    /** Never offers the same or an older version. A private or missing repo means you can't check. */
    fun decide(current: String, fetch: Fetch): UpdateDecision {
        val now = SemVer.parse(current) ?: return UpdateDecision.CantCheck
        val body = (fetch as? Fetch.Ok)?.body ?: return UpdateDecision.CantCheck
        val release = parse(body) ?: return UpdateDecision.CantCheck
        if (release.draft || release.prerelease) return UpdateDecision.UpToDate
        val v = SemVer.parse(release.tag) ?: return UpdateDecision.CantCheck
        if (v <= now) return UpdateDecision.UpToDate
        val apk = release.assets.firstOrNull { it.name.endsWith(".apk") } ?: return UpdateDecision.CantCheck
        val sha = release.assets.firstOrNull { it.name == apk.name + ".sha256" }
        return UpdateDecision.Available(v, apk.url, sha?.url)
    }

    /** Reads a sha256 file: the first 64 hex characters. */
    fun parseSha256(text: String): String? = Regex("[0-9a-fA-F]{64}").find(text)?.value?.lowercase()
}
