package app.controlme.ui.cover

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import app.controlme.core.CoreJson
import app.controlme.core.Cover
import app.controlme.core.Effect
import app.controlme.core.Sites
import app.controlme.engine.startNewTask
import app.controlme.ui.theme.ControlMeTheme
import app.controlme.ui.theme.Palette

/** Shows the breather, block screens, the Settings guard, and override challenges, on top of everything. */
class CoverActivity : ComponentActivity() {
    private var request by mutableStateOf<Cover?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Palette.load(this)
        enableEdgeToEdge()
        request = read(intent)
        setContent {
            ControlMeTheme {
                val r = request
                if (r != null) {
                    BackHandler { leave(r) }
                    CoverScreen(r, onLeave = { leave(r) }, onFinish = { finish() })
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        shownAt = System.currentTimeMillis()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        request = read(intent)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) shownAt = System.currentTimeMillis()
    }

    private fun read(i: Intent): Cover? = i.getStringExtra(EXTRA)?.let { runCatching { CoreJson.decodeFromString<Cover>(it) }.getOrNull() }

    /** Close: go to the home screen, so the blocked app stays out of view. */
    private fun leave(r: Cover) {
        // A website's cover is still up in the browser.
        val site = r is Effect.Block && Sites.isSite(r.pkg)
        if (r !is Cover.Earn && r !is Cover.Emergency && !site) {
            startNewTask(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        }
        finish()
    }

    companion object {
        private const val EXTRA = "request"

        /** When the cover last came on screen. EffectRunner checks it to see if Android let the cover show. */
        @Volatile var shownAt = 0L

        fun show(context: Context, r: Cover) {
            context.startActivity(
                Intent(context, CoverActivity::class.java)
                    .putExtra(EXTRA, CoreJson.encodeToString<Cover>(r))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
        }
    }
}
