package app.controlme.core

import io.github.z4kn4fein.semver.Version
import io.github.z4kn4fein.semver.toVersionOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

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
    data class Available(val version: String, val apkUrl: String, val shaUrl: String?) : UpdateDecision
}

object Updates {
    const val REPO = "collintfr/controlme"
    const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"

    fun parse(body: String): Release? = runCatching { CoreJson.decodeFromString(Release.serializer(), body) }.getOrNull()

    /** Reads a version like "1.4.2" or "v1.4.2-beta.1". */
    fun parseVersion(s: String): Version? = s.trim().removePrefix("v").toVersionOrNull()

    /** Never offers the same or an older version. A private or missing repo means you can't check. */
    fun decide(current: String, fetch: Fetch): UpdateDecision {
        val now = parseVersion(current) ?: return UpdateDecision.CantCheck
        val body = (fetch as? Fetch.Ok)?.body ?: return UpdateDecision.CantCheck
        val release = parse(body) ?: return UpdateDecision.CantCheck
        if (release.draft || release.prerelease) return UpdateDecision.UpToDate
        val v = parseVersion(release.tag) ?: return UpdateDecision.CantCheck
        if (v <= now) return UpdateDecision.UpToDate
        val apk = release.assets.firstOrNull { it.name.endsWith(".apk") } ?: return UpdateDecision.CantCheck
        val sha = release.assets.firstOrNull { it.name == apk.name + ".sha256" }
        return UpdateDecision.Available(v.toString(), apk.url, sha?.url)
    }

    /** Reads a sha256 file: the first 64 hex characters. */
    fun parseSha256(text: String): String? = Regex("[0-9a-fA-F]{64}").find(text)?.value?.lowercase()
}
