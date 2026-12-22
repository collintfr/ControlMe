package app.controlme.engine

import android.util.AtomicFile
import app.controlme.core.State
import app.controlme.core.stateFromJson
import app.controlme.core.toJson
import java.io.File

/** Saves [State] as JSON in one file. Writes are atomic, so a crash never leaves half a file. */
class StateStore(dir: File) {
    private val file = AtomicFile(File(dir, "state.json"))

    fun load(): State = try {
        stateFromJson(file.readFully().decodeToString())
    } catch (_: java.io.FileNotFoundException) {
        State()
    } catch (_: Exception) {
        // A broken file shouldn't stop the app. Keep a copy for debugging and start fresh.
        runCatching { file.baseFile.copyTo(File(file.baseFile.path + ".bad"), overwrite = true) }
        State()
    }

    fun save(state: State) {
        val out = file.startWrite()
        try {
            out.write(state.toJson().toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }
}
