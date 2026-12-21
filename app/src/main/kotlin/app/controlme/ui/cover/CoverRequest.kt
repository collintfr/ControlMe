package app.controlme.ui.cover

import app.controlme.core.BlockReason
import app.controlme.core.CoreJson
import app.controlme.core.OverrideTarget
import kotlinx.serialization.Serializable

/** What the cover screen should show. */
@Serializable
sealed interface CoverRequest {
    @Serializable data class Breather(val pkg: String, val seconds: Int, val opensToday: Int) : CoverRequest
    @Serializable data class Block(
        val pkg: String,
        val reason: BlockReason,
        val opensAgainAt: Long?,
        val overridesLeft: Int?,
        val canOverride: Boolean,
    ) : CoverRequest
    @Serializable data class Guard(val overridesLeft: Int?, val canOverride: Boolean) : CoverRequest

    /** Start a challenge straight away, for example to end lockdown early or start a waiting change now. */
    @Serializable data class Earn(val target: OverrideTarget, val what: String) : CoverRequest

    fun toJson(): String = CoreJson.encodeToString(serializer(), this)

    companion object {
        fun fromJson(s: String): CoverRequest = CoreJson.decodeFromString(serializer(), s)
    }
}
