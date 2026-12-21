package eu.clearsubs.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface {
                    Text("clearsubs")
                }
            }
        }
    }

    companion object {
        /** Long extra: the Sub to open, set when a Reminder is tapped. */
        const val EXTRA_SUB_ID = "eu.clearsubs.app.extra.SUB_ID"
    }
}
