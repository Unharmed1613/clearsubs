package eu.clearsubs.app.ui.cloud

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.clearsubs.app.R
import eu.clearsubs.app.cloud.CloudLink
import eu.clearsubs.app.cloud.CloudProblem
import eu.clearsubs.app.cloud.CloudService
import eu.clearsubs.app.cloud.MIN_PASSWORD_LENGTH
import eu.clearsubs.app.cloud.SavedBackup
import eu.clearsubs.app.cloud.signInOutcome
import eu.clearsubs.app.ui.BackButton
import eu.clearsubs.app.ui.ClearTopBar
import eu.clearsubs.app.ui.Group
import eu.clearsubs.app.ui.NavRow
import eu.clearsubs.app.ui.currentLocale
import eu.clearsubs.app.ui.subPlural
import eu.clearsubs.app.ui.theme.clearColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Connect a cloud service, and what can be done with the backups there (ADR 0007). */
@Composable
fun CloudScreen(onBack: () -> Unit, viewModel: CloudViewModel = viewModel()) {
    val link by viewModel.link.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val c = clearColors
    val snackbar = remember { SnackbarHostState() }

    val googleWindow = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        viewModel.googleAnswered(it.data)
    }
    LaunchedEffect(viewModel.step) {
        when (val step = viewModel.step) {
            is SignInStep.Page -> viewModel.stepTaken(
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, step.url.toUri())) }.isSuccess,
            )
            is SignInStep.Window -> viewModel.stepTaken(
                runCatching { googleWindow.launch(IntentSenderRequest.Builder(step.window).build()) }.isSuccess,
            )
            null -> Unit
        }
    }

    val outcome by signInOutcome.collectAsStateWithLifecycle()
    LaunchedEffect(outcome) {
        outcome?.let {
            signInOutcome.value = null
            viewModel.signInEnded(it)
        }
    }

    // A new connection without a password: first see what is there.
    val unfinished = link?.takeIf { it.key == null }
    LaunchedEffect(unfinished?.id) { if (unfinished != null) viewModel.look() }

    val message = viewModel.message?.let { messageText(it, link) }
    LaunchedEffect(viewModel.message) {
        if (message != null) {
            snackbar.showSnackbar(message)
            viewModel.message = null
        }
    }

    Scaffold(
        containerColor = c.page,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { ClearTopBar(stringResource(R.string.cloud_title), navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            if (viewModel.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            val current = link
            when {
                current == null -> NotConnected(viewModel)
                current.key == null -> SetUp(viewModel, current)
                else -> Connected(viewModel, current)
            }
        }
    }

    Dialogs(viewModel, link)
}

@Composable
private fun NotConnected(viewModel: CloudViewModel) {
    Text(
        stringResource(R.string.cloud_intro),
        style = MaterialTheme.typography.bodyLarge,
        color = clearColors.body,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    )
    viewModel.services.forEach { service ->
        Group {
            NavRow(
                title = service.title,
                value = stringResource(if (service == CloudService.KOOFR) R.string.cloud_recommended else R.string.cloud_connect),
                onClick = { viewModel.connect(service) },
                enabled = !viewModel.busy,
            )
        }
    }
}

@Composable
private fun SetUp(viewModel: CloudViewModel, link: CloudLink) {
    val found = viewModel.found
    if (found == null) {
        if (viewModel.lookFailed) {
            Text(
                stringResource(R.string.cloud_no_answer, link.service.title),
                style = MaterialTheme.typography.bodyMedium,
                color = clearColors.error,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            Group { NavRow(stringResource(R.string.cloud_retry), null, onClick = viewModel::look) }
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    } else if (found.isNotEmpty() && !viewModel.keepData) {
        Heading(R.string.cloud_found_title, R.string.cloud_found_text)
        Group {
            NavRow(stringResource(R.string.cloud_restore), null, onClick = { viewModel.dialog = CloudDialog.Choose(found) }, enabled = !viewModel.busy)
            NavRow(
                stringResource(R.string.cloud_continue), null,
                onClick = {
                    viewModel.keepData = true
                    viewModel.dialog = CloudDialog.NewPassword(change = false)
                },
                enabled = !viewModel.busy,
            )
        }
    } else {
        Heading(R.string.cloud_unfinished, R.string.cloud_password_warning)
        Group {
            NavRow(stringResource(R.string.cloud_set_password), null, onClick = { viewModel.dialog = CloudDialog.NewPassword(change = false) }, enabled = !viewModel.busy)
        }
    }
    Group {
        NavRow(stringResource(R.string.cloud_disconnect), null, onClick = { viewModel.dialog = CloudDialog.Disconnect }, enabled = !viewModel.busy)
    }
}

@Composable
private fun Heading(title: Int, text: Int) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = clearColors.heading)
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = clearColors.body)
    }
}

@Composable
private fun Connected(viewModel: CloudViewModel, link: CloudLink) {
    val c = clearColors
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            link.account?.let { "${link.service.title} · $it" } ?: link.service.title,
            style = MaterialTheme.typography.titleMedium,
            color = c.heading,
        )
        Text(
            link.savedAt?.let { stringResource(R.string.cloud_last, dateTime(Instant.ofEpochMilli(it))) }
                ?: stringResource(R.string.cloud_never),
            style = MaterialTheme.typography.bodyMedium,
            color = c.body,
        )
        problemText(link)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.error) }
    }
    val idle = !viewModel.busy
    Group {
        if (link.problem == CloudProblem.SIGN_IN_AGAIN) {
            NavRow(stringResource(R.string.cloud_connect), link.service.title, onClick = { viewModel.connect(link.service) }, enabled = idle)
        }
        NavRow(stringResource(R.string.cloud_save_now), null, onClick = viewModel::saveNow, enabled = idle)
        NavRow(stringResource(R.string.cloud_restore), null, onClick = viewModel::chooseBackup, enabled = idle)
        NavRow(stringResource(R.string.cloud_change_password), null, onClick = { viewModel.dialog = CloudDialog.NewPassword(change = true) }, enabled = idle)
        NavRow(stringResource(R.string.cloud_disconnect), null, onClick = { viewModel.dialog = CloudDialog.Disconnect }, enabled = idle)
    }
}

@Composable
private fun problemText(link: CloudLink): String? = when (link.problem) {
    null -> null
    CloudProblem.NO_ANSWER -> stringResource(R.string.cloud_no_answer, link.service.title)
    CloudProblem.SIGN_IN_AGAIN -> stringResource(R.string.cloud_sign_in_again, link.service.title)
    CloudProblem.STORAGE_FULL -> stringResource(R.string.cloud_full, link.service.title)
}

@Composable
private fun messageText(message: CloudMessage, link: CloudLink?): String = when (message) {
    CloudMessage.Saved -> stringResource(R.string.cloud_saved)
    CloudMessage.NotConnected -> stringResource(R.string.cloud_not_connected)
    CloudMessage.NoAnswer -> stringResource(R.string.cloud_no_answer, link?.service?.title.orEmpty())
    CloudMessage.NoBackups -> stringResource(R.string.cloud_no_backups)
    CloudMessage.TooNew -> stringResource(R.string.import_too_new)
    CloudMessage.NotABackup -> stringResource(R.string.import_malformed)
    CloudMessage.Unreadable -> stringResource(R.string.import_unreadable)
    is CloudMessage.Restored -> subPlural(R.plurals.import_done, message.subCount, message.subCount)
}

@Composable
private fun dateTime(instant: Instant): String {
    val locale = currentLocale()
    return remember(instant, locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale)
            .format(instant.atZone(ZoneId.systemDefault()))
    }
}

@Composable
private fun Dialogs(viewModel: CloudViewModel, link: CloudLink?) {
    val close = { viewModel.dialog = null }
    when (val dialog = viewModel.dialog) {
        null -> Unit
        CloudDialog.KoofrAccess -> Question(
            title = CloudService.KOOFR.title,
            text = stringResource(R.string.cloud_koofr_access),
            confirm = stringResource(R.string.cloud_connect),
            onConfirm = { viewModel.signIn(CloudService.KOOFR) },
            onDismiss = close,
        )
        is CloudDialog.NewPassword -> NewPasswordDialog(dialog.change, viewModel::setPassword, close)
        is CloudDialog.Choose -> BackupList(dialog.backups, viewModel, close)
        is CloudDialog.Password -> PasswordDialog(dialog.wrong, { viewModel.open(dialog.backup, it) }, close)
        is CloudDialog.Replace -> Question(
            title = stringResource(R.string.import_title),
            text = subPlural(R.plurals.import_question, dialog.ready.subCount, dialog.ready.subCount),
            confirm = stringResource(R.string.import_replace),
            onConfirm = { viewModel.restore(dialog.ready) },
            onDismiss = close,
            destructive = true,
        )
        is CloudDialog.Delete -> Question(
            title = stringResource(R.string.cloud_delete),
            text = stringResource(R.string.cloud_delete_text, dateTime(dialog.backup.savedAt)),
            confirm = stringResource(R.string.delete),
            onConfirm = { viewModel.delete(dialog.backup) },
            onDismiss = close,
            destructive = true,
        )
        CloudDialog.Disconnect -> Question(
            title = stringResource(R.string.cloud_disconnect),
            text = stringResource(R.string.cloud_disconnect_text),
            confirm = stringResource(R.string.cloud_disconnect),
            onConfirm = viewModel::disconnect,
            onDismiss = close,
        )
    }
}

@Composable
private fun Question(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag("confirm")) {
                Text(confirm, color = if (destructive) clearColors.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun BackupList(backups: List<SavedBackup>, viewModel: CloudViewModel, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cloud_restore)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                backups.forEach { backup ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            Modifier
                                .weight(1f)
                                .clickable(role = Role.Button) { viewModel.open(backup) }
                                .heightIn(min = 56.dp)
                                .padding(vertical = 8.dp)
                                .testTag("backup"),
                        ) {
                            Text(dateTime(backup.savedAt), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(if (backup.own) R.string.cloud_this_phone else R.string.cloud_other_phone),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        IconButton(onClick = { viewModel.dialog = CloudDialog.Delete(backup) }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.cloud_delete))
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Not saveable: a password must never land in the saved state of the app. */
@Composable
private fun PasswordField(value: String, onValueChange: (String) -> Unit, label: String, tag: String, error: String? = null) {
    var shown by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        trailingIcon = {
            IconButton(onClick = { shown = !shown }) {
                Icon(
                    if (shown) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = stringResource(if (shown) R.string.cloud_password_hide else R.string.cloud_password_show),
                )
            }
        },
        modifier = Modifier.fillMaxWidth().testTag(tag),
    )
}

@Composable
private fun NewPasswordDialog(change: Boolean, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    val short = password.length < MIN_PASSWORD_LENGTH
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (change) R.string.cloud_change_password else R.string.cloud_password)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (change) Text(stringResource(R.string.cloud_change_password_text))
                Text(stringResource(R.string.cloud_password_warning))
                PasswordField(
                    password, { password = it }, stringResource(R.string.cloud_password), "password",
                    error = stringResource(R.string.cloud_password_short).takeIf { short && password.isNotEmpty() },
                )
                PasswordField(
                    repeated, { repeated = it }, stringResource(R.string.cloud_password_repeat), "repeat",
                    error = stringResource(R.string.cloud_password_differs).takeIf { repeated.isNotEmpty() && repeated != password },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(password) },
                enabled = !short && password == repeated,
                modifier = Modifier.testTag("confirm"),
            ) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun PasswordDialog(wrong: Boolean, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cloud_password)) },
        text = {
            PasswordField(
                password, { password = it }, stringResource(R.string.cloud_password), "password",
                error = stringResource(R.string.cloud_wrong_password).takeIf { wrong && password.isEmpty() },
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(password) }, enabled = password.isNotEmpty(), modifier = Modifier.testTag("confirm")) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
