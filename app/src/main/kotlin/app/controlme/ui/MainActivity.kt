package app.controlme.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import app.controlme.ui.theme.ControlMeTheme
import app.controlme.ui.theme.Palette
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_SORT_NEW = "sort_new_apps"
        /** Set when a "new app" notification opens ControlMe. */
        val sortRequest = MutableStateFlow(false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        noteSortRequest(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        noteSortRequest(intent)
        Palette.load(this)
        enableEdgeToEdge()
        setContent { ControlMeTheme { App() } }
    }

    private fun noteSortRequest(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_SORT_NEW, false)) sortRequest.value = true
    }
}
