package eu.clearsubs.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import eu.clearsubs.app.BuildConfig
import eu.clearsubs.app.R
import eu.clearsubs.app.ui.BackButton
import eu.clearsubs.app.ui.ClearTopBar
import eu.clearsubs.app.ui.detail.openLink
import eu.clearsubs.app.ui.theme.clearColors
import kotlinx.coroutines.launch

/** Public repository of the source code. */
const val REPO_URL = "https://github.com/Unharmed1613/clearsubs"

/** Version, license and rights holder (spec "Rahmen"). */
@Composable
fun InfoScreen(onBack: () -> Unit) {
    val c = clearColors
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val noApp = stringResource(R.string.link_no_app)
    Scaffold(
        containerColor = c.page,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { ClearTopBar(stringResource(R.string.menu_info), navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "clearsubs",
                style = MaterialTheme.typography.headlineSmall,
                color = c.heading,
                modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(R.string.info_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyLarge, color = c.body)
            Text(stringResource(R.string.info_license), style = MaterialTheme.typography.titleMedium, color = c.heading)
            Text(stringResource(R.string.info_rights), style = MaterialTheme.typography.bodyLarge, color = c.body)
            Text(stringResource(R.string.info_text), style = MaterialTheme.typography.bodyMedium, color = c.body)
            OutlinedButton(
                onClick = { if (!openLink(context, REPO_URL)) scope.launch { snackbar.showSnackbar(noApp) } },
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, tint = c.mark)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.info_repo), color = c.mark)
            }
            Text(stringResource(R.string.info_privacy), style = MaterialTheme.typography.bodyMedium, color = c.body)
        }
    }
}
