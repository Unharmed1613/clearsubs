package eu.clearsubs.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearsubs.app.reminders.Reminders
import eu.clearsubs.app.ui.ClearSubsNavHost
import eu.clearsubs.app.ui.theme.ClearSubsTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    /** A Sub to open because its Reminder was tapped; null once shown. */
    private val openSubId = MutableStateFlow<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // After a configuration change the screens are restored; the extra was handled already.
        if (savedInstanceState == null) handleIntent(intent)
        Reminders.onAppStart(this)
        setContent {
            val subId by openSubId.collectAsStateWithLifecycle()
            ClearSubsTheme {
                ClearSubsNavHost(openSubId = subId, onOpenSubHandled = { openSubId.value = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val id = intent?.getLongExtra(EXTRA_SUB_ID, 0L) ?: 0L
        if (id > 0L) openSubId.value = id
    }

    companion object {
        /** Long extra: the Sub to open, set when a Reminder is tapped. */
        const val EXTRA_SUB_ID = "eu.clearsubs.app.extra.SUB_ID"
    }
}
