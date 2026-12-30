package eu.clearsubs.app.ui.settings

import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.clearsubs.app.ui.subString
import eu.clearsubs.app.ui.subPlural
import eu.clearsubs.app.R
import eu.clearsubs.app.data.backupFileName
import eu.clearsubs.app.data.csvFileName
import eu.clearsubs.app.ui.BackButton
import eu.clearsubs.app.ui.ClearTopBar
import eu.clearsubs.app.ui.currencyFor
import eu.clearsubs.app.ui.currentLocale
import eu.clearsubs.app.ui.theme.clearColors
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** What the screen does right after opening, when reached from Export or Import in the home menu. */
enum class SettingsAction { EXPORT, IMPORT }

/** Settings (spec "Einstellungen", "Export und Import"). */
@Composable
fun SettingsScreen(
    initialAction: SettingsAction?,
    onBack: () -> Unit,
    onCategories: () -> Unit,
    viewModel: SettingsViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val pending by viewModel.pendingImport.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val previousSavedAt by viewModel.previousSavedAt.collectAsStateWithLifecycle()
    val c = clearColors
    val snackbar = remember { SnackbarHostState() }

    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(viewModel::exportJson)
    }
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let(viewModel::exportCsv)
    }
    val importJson = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::pickedImport)
    }
    val startExport = { exportJson.launch(backupFileName()) }
    val startImport = { importJson.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }

    // From the home menu: open the file dialog once, not again after rotation.
    var actionDone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(initialAction) {
        if (!actionDone && initialAction != null) {
            actionDone = true
            when (initialAction) {
                SettingsAction.EXPORT -> startExport()
                SettingsAction.IMPORT -> startImport()
            }
        }
    }

    var currencyDialog by rememberSaveable { mutableStateOf(false) }
    var timeDialog by rememberSaveable { mutableStateOf(false) }

    val messageText = message?.let { fileMessageText(it) }
    val isError = message.let { it != null && it !is FileMessage.Exported && it !is FileMessage.Imported }
    LaunchedEffect(message) {
        if (messageText != null && !isError) {
            snackbar.showSnackbar(messageText)
            viewModel.messageShown()
        }
    }

    Scaffold(
        containerColor = c.page,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { ClearTopBar(stringResource(R.string.menu_settings), navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            val currencyCode = currencyFor(state.currencyCode)
            Group {
                val locale = currentLocale()
                NavRow(
                    title = stringResource(R.string.settings_currency),
                    value = "$currencyCode · ${currencyName(currencyCode, locale)}",
                    onClick = {
                        viewModel.loadCurrencies(currencyCode)
                        currencyDialog = true
                    },
                )
                Text(stringResource(R.string.settings_currency_hint), style = MaterialTheme.typography.bodySmall, color = c.body, modifier = Modifier.padding(horizontal = 16.dp))
                NavRow(
                    title = stringResource(R.string.settings_reminder_time),
                    value = timeText(state.reminderTime),
                    onClick = { timeDialog = true },
                )
            }
            Group {
                SwitchRow(
                    title = stringResource(R.string.settings_backup),
                    checked = state.backupEnabled,
                    onChange = viewModel::setBackupEnabled,
                )
                Text(stringResource(R.string.settings_backup_text), style = MaterialTheme.typography.bodySmall, color = c.body, modifier = Modifier.padding(horizontal = 16.dp))
            }
            // Only offered in German: English always says "Sub".
            if (currentLocale().language == "de") {
                Group {
                    SwitchRow(
                        title = stringResource(R.string.settings_abo_wording),
                        checked = state.useAbo,
                        onChange = viewModel::setUseAbo,
                    )
                    Text(stringResource(R.string.settings_abo_wording_hint), style = MaterialTheme.typography.bodySmall, color = c.body, modifier = Modifier.padding(horizontal = 16.dp))
                }
            }
            Group {
                NavRow(title = stringResource(R.string.settings_categories), value = null, onClick = onCategories)
            }
            SectionTitle(stringResource(R.string.settings_files))
            Group {
                NavRow(title = stringResource(R.string.export_json), value = stringResource(R.string.export_json_hint), onClick = startExport, enabled = !busy)
                NavRow(title = stringResource(R.string.export_csv), value = subString(R.string.export_csv_hint), onClick = { exportCsv.launch(csvFileName()) }, enabled = !busy)
                NavRow(title = stringResource(R.string.import_json), value = stringResource(R.string.import_json_hint), onClick = startImport, enabled = !busy)
                previousSavedAt?.let { savedAt ->
                    NavRow(
                        title = stringResource(R.string.restore_previous),
                        value = stringResource(R.string.restore_previous_hint, dateTimeText(savedAt)),
                        onClick = viewModel::restorePrevious,
                        enabled = !busy,
                    )
                }
            }
        }
    }

    if (currencyDialog) {
        val options by viewModel.currencies.collectAsStateWithLifecycle()
        CurrencyDialog(
            options = options,
            selected = currencyFor(state.currencyCode),
            onPick = { code ->
                currencyDialog = false
                viewModel.setCurrency(code)
            },
            onDismiss = { currencyDialog = false },
        )
    }
    if (timeDialog) {
        ReminderTimeDialog(
            initial = state.reminderTime,
            onPick = { time ->
                timeDialog = false
                viewModel.setReminderTime(time)
            },
            onDismiss = { timeDialog = false },
        )
    }
    pending?.let { p ->
        AlertDialog(
            onDismissRequest = viewModel::cancelImport,
            title = { Text(stringResource(R.string.import_title)) },
            text = { Text(subPlural(R.plurals.import_question, p.subCount, p.subCount)) },
            confirmButton = {
                TextButton(onClick = viewModel::confirmImport) { Text(stringResource(R.string.import_replace), color = c.error) }
            },
            dismissButton = { TextButton(onClick = viewModel::cancelImport) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (messageText != null && isError) {
        AlertDialog(
            onDismissRequest = viewModel::messageShown,
            title = {
                Text(stringResource(if (message == FileMessage.ExportFailed) R.string.export_failed_title else R.string.file_problem_title))
            },
            text = { Text(messageText) },
            confirmButton = { TextButton(onClick = viewModel::messageShown) { Text(stringResource(R.string.ok)) } },
        )
    }
}

@Composable
private fun fileMessageText(message: FileMessage): String = when (message) {
    FileMessage.Exported -> stringResource(R.string.export_done)
    FileMessage.ExportFailed -> stringResource(R.string.export_failed)
    is FileMessage.Imported -> subPlural(R.plurals.import_done, message.subCount, message.subCount)
    FileMessage.Unreadable -> stringResource(R.string.import_unreadable)
    is FileMessage.TooNew -> stringResource(R.string.import_too_new)
    FileMessage.NotABackup -> stringResource(R.string.import_malformed)
}

@Composable
private fun timeText(time: LocalTime): String {
    val locale = currentLocale()
    val context = LocalContext.current
    val pattern = DateFormat.getBestDateTimePattern(locale, if (DateFormat.is24HourFormat(context)) "Hm" else "hm")
    return remember(time, pattern) { DateTimeFormatter.ofPattern(pattern, locale).format(time) }
}

@Composable
private fun dateTimeText(instant: Instant): String {
    val locale = currentLocale()
    return remember(instant, locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale)
            .format(instant.atZone(ZoneId.systemDefault()))
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelLarge,
        color = clearColors.body,
        modifier = Modifier
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp)
            .semantics { heading() },
    )
}

/** A raised card of setting rows. */
@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .background(clearColors.raised, RoundedCornerShape(16.dp))
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        content = content,
    )
}

@Composable
private fun NavRow(title: String, value: String?, onClick: () -> Unit, enabled: Boolean = true) {
    val c = clearColors
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (enabled) c.heading else c.body)
            value?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.body) }
        }
        Spacer(Modifier.width(8.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = c.body)
    }
}

@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    val c = clearColors
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = c.heading, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = c.onAction,
                checkedTrackColor = c.action,
                uncheckedThumbColor = c.body,
                uncheckedTrackColor = c.soft,
                uncheckedBorderColor = c.body,
            ),
        )
    }
}

@Composable
private fun CurrencyDialog(options: List<CurrencyOption>, selected: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val c = clearColors
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(options, query) {
        val q = query.trim()
        if (q.isEmpty()) options else options.filter { it.code.contains(q, ignoreCase = true) || it.name.contains(q, ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_currency)) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.search_currency)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.padding(4.dp))
                LazyColumn(Modifier.selectableGroup()) {
                    items(shown, key = { it.code }) { option ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .selectable(selected = option.code == selected, role = Role.RadioButton) { onPick(option.code) }
                                .heightIn(min = 48.dp)
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = option.code == selected, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(option.name, style = MaterialTheme.typography.bodyLarge, color = c.heading)
                                Text(option.code, style = MaterialTheme.typography.bodySmall, color = c.body)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Clock dial, or the keyboard entry at large font sizes where the dial would not fit. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReminderTimeDialog(initial: LocalTime, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val picker = rememberTimePickerState(initial.hour, initial.minute, DateFormat.is24HourFormat(context))
    val large = LocalDensity.current.fontScale >= 1.5f
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.padding(16.dp),
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(R.string.settings_reminder_time),
                    style = MaterialTheme.typography.titleLarge,
                    color = clearColors.heading,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                )
                if (large) TimeInput(picker) else TimePicker(picker)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                    TextButton(onClick = { onPick(LocalTime.of(picker.hour, picker.minute)) }) { Text(stringResource(R.string.ok)) }
                }
            }
        }
    }
}
