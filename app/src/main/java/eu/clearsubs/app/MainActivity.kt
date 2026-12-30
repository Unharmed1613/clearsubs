package eu.clearsubs.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import eu.clearsubs.app.cloud.finishSignIn
import eu.clearsubs.app.cloud.watchForChanges
import eu.clearsubs.app.data.Settings
import eu.clearsubs.app.data.safetyCopy
import eu.clearsubs.app.reminders.Reminders
import eu.clearsubs.app.ui.LocalUseAbo
import eu.clearsubs.app.ui.Wording
import eu.clearsubs.app.ui.ClearSubsNavHost
import eu.clearsubs.app.ui.theme.ClearSubsTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** A Sub to open because its Reminder was tapped; null once shown. */
    private val openSubId = MutableStateFlow<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // After a configuration change the screens are restored; the extra was handled already.
        if (savedInstanceState == null) handleIntent(intent)
        Reminders.onAppStart(this)
        watchForChanges(this)
        val previous = safetyCopy(applicationContext)
        lifecycleScope.launch(Dispatchers.IO) { previous.dropIfOld() }
        val useAboSetting = Settings(this).useAbo
        setContent {
            val subId by openSubId.collectAsStateWithLifecycle()
            val aboSetting by useAboSetting.collectAsStateWithLifecycle(initialValue = false)
            val useAbo = Wording.useAbo(aboSetting, LocalConfiguration.current.locales[0])
            ClearSubsTheme {
                CompositionLocalProvider(LocalUseAbo provides useAbo) {
                    ClearSubsNavHost(openSubId = subId, onOpenSubHandled = { openSubId.value = null })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /**
     * Opens the Sub of a tapped Reminder once. Started again from Recents, Android hands back the
     * old intent with its extra, so that launch is ignored and the extra is removed after use.
     */
    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        // Back from signing in to a cloud service; the address counts once.
        intent.data?.takeIf { it.scheme == packageName && it.host == "oauth" }?.let { address ->
            intent.data = null
            if (!fromHistory) finishSignIn(this, address.toString())
            return
        }
        val id = intent.getLongExtra(EXTRA_SUB_ID, 0L)
        intent.removeExtra(EXTRA_SUB_ID)
        if (id > 0L && !fromHistory) openSubId.value = id
    }

    companion object {
        /** Long extra: the Sub to open, set when a Reminder is tapped. */
        const val EXTRA_SUB_ID = "eu.clearsubs.app.extra.SUB_ID"
    }
}
