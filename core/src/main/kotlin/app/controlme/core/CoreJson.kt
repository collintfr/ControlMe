package app.controlme.core

import kotlinx.serialization.json.Json

/** JSON settings for saving [State] and reading GitHub data. */
val CoreJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
    allowStructuredMapKeys = true
}

fun State.toJson(): String = CoreJson.encodeToString(State.serializer(), this)
fun stateFromJson(s: String): State = CoreJson.decodeFromString(State.serializer(), s)
