package eu.clearsubs.app.ui.edit

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.clearsubs.app.ui.subString
import eu.clearsubs.app.R
import eu.clearsubs.app.core.SpanUnit
import eu.clearsubs.app.core.TrialOutcome
import eu.clearsubs.app.data.Category
import eu.clearsubs.app.reminders.NotificationPermission
import eu.clearsubs.app.ui.BackButton
import eu.clearsubs.app.ui.ClearTopBar
import eu.clearsubs.app.ui.Route
import eu.clearsubs.app.ui.categoryIcon
import eu.clearsubs.app.ui.categoryName
import eu.clearsubs.app.ui.rememberDateFormats
import eu.clearsubs.app.ui.rememberMoneyFormat
import eu.clearsubs.app.ui.theme.clearColors
import java.time.LocalDate

@Composable
fun EditScreen(route: Route.Edit, onBack: () -> Unit, onSaved: () -> Unit) {
    val app = LocalContext.current.applicationContext as Application
    val viewModel: EditViewModel = viewModel { EditViewModel(app, route) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val c = clearColors

    var explainPermission by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onSaved() }
    LaunchedEffect(state.outcome) {
        val outcome = state.outcome ?: return@LaunchedEffect
        if (outcome.askPermission) explainPermission = true else onSaved()
    }
    LaunchedEffect(state.missing) { if (state.missing) onBack() }

    // Back with unsaved input asks first, from the top bar and from the system back gesture.
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val leave = { if (state.hasUnsavedChanges) confirmDiscard = true else onBack() }
    BackHandler(enabled = state.hasUnsavedChanges) { confirmDiscard = true }

    Scaffold(
        containerColor = c.page,
        topBar = {
            ClearTopBar(
                title = subString(if (route.isNew) R.string.edit_title_new else R.string.edit_title_edit),
                navigationIcon = { BackButton(leave) },
                actions = {
                    TextButton(onClick = viewModel::save, enabled = state.form != null && !state.saving) {
                        Text(stringResource(R.string.save), color = c.mark)
                    }
                },
            )
        },
    ) { padding ->
        val form = state.form
        if (form == null) {
            Box(Modifier.fillMaxSize().padding(padding))
            return@Scaffold
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            EditFormContent(
                form = form,
                errors = if (state.showErrors) state.errors else emptyMap(),
                currencyCode = state.currencyCode,
                categories = categories,
                isNew = route.isNew,
                update = viewModel::update,
            )
            if (state.showErrors && state.errors.isNotEmpty()) {
                Text(
                    stringResource(R.string.error_form),
                    color = c.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (state.saveFailed) {
                Text(
                    stringResource(R.string.save_failed),
                    color = c.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                        .semantics { liveRegion = LiveRegionMode.Assertive },
                )
            }
            Button(
                onClick = viewModel::save,
                enabled = !state.saving,
                colors = ButtonDefaults.buttonColors(containerColor = c.action, contentColor = c.onAction),
                contentPadding = PaddingValues(vertical = 16.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(stringResource(R.string.save), style = MaterialTheme.typography.titleMedium)
            }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.discard_title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onBack()
                }) { Text(stringResource(R.string.discard), color = c.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.keep_editing)) } },
        )
    }

    if (explainPermission) {
        val permission = NotificationPermission.name
        AlertDialog(
            onDismissRequest = {
                explainPermission = false
                onSaved()
            },
            title = { Text(stringResource(R.string.permission_title)) },
            text = { Text(stringResource(R.string.permission_text)) },
            confirmButton = {
                TextButton(onClick = {
                    explainPermission = false
                    if (permission != null) permissionLauncher.launch(permission) else onSaved()
                }) { Text(stringResource(R.string.permission_continue)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    explainPermission = false
                    onSaved()
                }) { Text(stringResource(R.string.permission_not_now)) }
            },
        )
    }
}

/** The five parts of the form (spec "Formular"): always visible, Contract, Trial, Details, Reminders. */
@Composable
private fun EditFormContent(
    form: EditForm,
    errors: Map<Field, Problem>,
    currencyCode: String?,
    categories: List<Category>,
    isNew: Boolean,
    update: ((EditForm) -> EditForm) -> Unit,
) {
    val money = rememberMoneyFormat(currencyCode)
    val dates = rememberDateFormats()

    // 1. Always visible: name, price, interval, next charge, category.
    FormCard {
        TextInput(
            value = form.name,
            onChange = { v -> update { it.copy(name = v) } },
            label = stringResource(R.string.field_name),
            error = errors[Field.NAME],
            capitalization = KeyboardCapitalization.Sentences,
        )
        if (form.trialEnds) {
            Text(stringResource(R.string.trial_ends_hint), style = MaterialTheme.typography.bodyMedium, color = clearColors.body)
        } else {
            val initialPrice = rememberSaveable { form.price }
            TextInput(
                value = form.price,
                onChange = { v -> update { it.copy(price = v) } },
                label = stringResource(R.string.field_price),
                error = errors[Field.PRICE],
                keyboardType = KeyboardType.Decimal,
                suffix = money.symbol,
                supporting = if (!isNew && form.price != initialPrice) stringResource(R.string.price_change_hint) else null,
            )
        }
        ChoiceInput(
            value = form.interval,
            options = IntervalChoice.entries,
            onChange = { v -> update { it.copy(interval = v) } },
            label = stringResource(R.string.field_interval),
            text = { intervalText(it) },
        )
        if (form.interval == IntervalChoice.CUSTOM) {
            SpanInputField(
                value = form.customInterval,
                onChange = { v -> update { it.copy(customInterval = v) } },
                label = stringResource(R.string.field_every),
                error = errors[Field.INTERVAL],
                units = listOf(SpanUnit.DAYS, SpanUnit.WEEKS, SpanUnit.MONTHS),
            )
        }
        if (!form.trialEnds) {
            val computed = form.computedNextCharge(LocalDate.now())
            DateInput(
                value = form.nextCharge,
                onChange = { v -> update { it.copy(nextCharge = v) } },
                label = stringResource(R.string.field_next_charge),
                error = errors[Field.NEXT_CHARGE],
                clearable = true,
                supporting = when {
                    form.nextCharge != null -> null
                    computed != null -> stringResource(R.string.next_charge_computed, dates.full(computed))
                    else -> stringResource(R.string.next_charge_hint)
                },
                initial = computed,
            )
        }
        val visible = categories.filter { !it.hidden || it.id == form.categoryId }
        val selected = categories.firstOrNull { it.id == form.categoryId }
        if (selected != null) {
            ChoiceInput(
                value = selected,
                options = visible,
                onChange = { v -> update { it.copy(categoryId = v.id) } },
                label = stringResource(R.string.field_category),
                text = { categoryName(it) },
                icon = ::categoryIcon,
            )
        }
    }

    // 2. Contract.
    val contractErrors = errors.keys.any { it in setOf(Field.START, Field.TERM, Field.NOTICE, Field.RENEWAL) }
    var contractOpen by rememberSaveable { mutableStateOf(form.hasContractInput) }
    LaunchedEffect(contractErrors) { if (contractErrors) contractOpen = true }
    FormSection(
        title = stringResource(R.string.section_contract),
        summary = contractSummary(form),
        expanded = contractOpen,
        onToggle = { contractOpen = !contractOpen },
    ) {
        Text(stringResource(R.string.contract_hint), style = MaterialTheme.typography.bodySmall, color = clearColors.body)
        DateInput(
            value = form.start,
            onChange = { v -> update { it.copy(start = v) } },
            label = stringResource(R.string.field_start),
            error = errors[Field.START],
            clearable = true,
        )
        SpanInputField(
            value = form.term,
            onChange = { v -> update { it.copy(term = v) } },
            label = stringResource(R.string.field_term),
            error = errors[Field.TERM],
        )
        SpanInputField(
            value = form.notice,
            onChange = { v -> update { it.copy(notice = v) } },
            label = stringResource(R.string.field_notice),
            error = errors[Field.NOTICE],
        )
        SpanInputField(
            value = form.renewal,
            onChange = { v -> update { it.copy(renewal = v) } },
            label = stringResource(R.string.field_renewal),
            error = errors[Field.RENEWAL],
        )
    }

    // 3. Trial period.
    var trialOpen by rememberSaveable { mutableStateOf(form.trialEnd != null) }
    FormSection(
        title = stringResource(R.string.section_trial),
        summary = form.trialEnd?.let { stringResource(R.string.trial_summary, dates.full(it)) },
        expanded = trialOpen,
        onToggle = { trialOpen = !trialOpen },
    ) {
        DateInput(
            value = form.trialEnd,
            // While the Next charge is empty, a trial that turns paid is charged on the day after it ends.
            onChange = { v -> update { it.copy(trialEnd = v) } },
            label = stringResource(R.string.field_trial_end),
            clearable = true,
        )
        if (form.trialEnd != null) {
            Text(stringResource(R.string.trial_then), style = MaterialTheme.typography.bodyMedium, color = clearColors.body)
            Column(Modifier.selectableGroup()) {
                TrialOutcome.entries.forEach { outcome ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = form.trialOutcome == outcome,
                                role = Role.RadioButton,
                                onClick = { update { it.copy(trialOutcome = outcome) } },
                            )
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = form.trialOutcome == outcome, onClick = null)
                        Spacer(Modifier.padding(start = 12.dp))
                        Text(
                            stringResource(if (outcome == TrialOutcome.PAID) R.string.trial_paid else R.string.trial_ends),
                            style = MaterialTheme.typography.bodyLarge,
                            color = clearColors.heading,
                        )
                    }
                }
            }
        }
    }

    // 4. Details.
    val detailErrors = errors.keys.any { it == Field.SHARE_AMOUNT || it == Field.SHARE_PEOPLE }
    var detailsOpen by rememberSaveable { mutableStateOf(form.hasDetailsInput) }
    LaunchedEffect(detailErrors) { if (detailErrors) detailsOpen = true }
    FormSection(
        title = stringResource(R.string.section_details),
        summary = null,
        expanded = detailsOpen,
        onToggle = { detailsOpen = !detailsOpen },
    ) {
        TextInput(
            value = form.paymentMethod,
            onChange = { v -> update { it.copy(paymentMethod = v) } },
            label = stringResource(R.string.field_payment),
            supporting = stringResource(R.string.field_payment_hint),
        )
        Text(stringResource(R.string.field_share), style = MaterialTheme.typography.bodyMedium, color = clearColors.body)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ShareMode.entries.forEachIndexed { i, mode ->
                SegmentedButton(
                    selected = form.shareMode == mode,
                    onClick = { update { it.copy(shareMode = mode) } },
                    shape = SegmentedButtonDefaults.itemShape(i, ShareMode.entries.size),
                ) {
                    Text(
                        stringResource(
                            when (mode) {
                                ShareMode.FULL -> R.string.share_full
                                ShareMode.AMOUNT -> R.string.share_amount
                                ShareMode.SPLIT -> R.string.share_split
                            },
                        ),
                    )
                }
            }
        }
        when (form.shareMode) {
            ShareMode.FULL -> Unit
            ShareMode.AMOUNT -> TextInput(
                value = form.shareAmount,
                onChange = { v -> update { it.copy(shareAmount = v) } },
                label = stringResource(R.string.field_share_amount),
                error = errors[Field.SHARE_AMOUNT],
                keyboardType = KeyboardType.Decimal,
                suffix = money.symbol,
            )
            ShareMode.SPLIT -> TextInput(
                value = form.sharePeople,
                onChange = { v -> update { it.copy(sharePeople = v.filter(Char::isDigit).take(3)) } },
                label = stringResource(R.string.field_share_people),
                error = errors[Field.SHARE_PEOPLE],
                keyboardType = KeyboardType.Number,
            )
        }
        TextInput(
            value = form.customerNumber,
            onChange = { v -> update { it.copy(customerNumber = v) } },
            label = stringResource(R.string.field_customer_number),
        )
        TextInput(
            value = form.contractNumber,
            onChange = { v -> update { it.copy(contractNumber = v) } },
            label = stringResource(R.string.field_contract_number),
        )
        TextInput(
            value = form.plan,
            onChange = { v -> update { it.copy(plan = v) } },
            label = stringResource(R.string.field_plan),
            capitalization = KeyboardCapitalization.Sentences,
        )
        TextInput(
            value = form.link,
            onChange = { v -> update { it.copy(link = v) } },
            label = stringResource(R.string.field_link),
            keyboardType = KeyboardType.Uri,
        )
        TextInput(
            value = form.note,
            onChange = { v -> update { it.copy(note = v) } },
            label = stringResource(R.string.field_note),
            capitalization = KeyboardCapitalization.Sentences,
            singleLine = false,
        )
    }

    // 5. Reminders.
    val reminderErrors = errors.keys.any { it == Field.CANCEL_DAYS || it == Field.CHARGE_DAYS || it == Field.TRIAL_DAYS }
    var remindersOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(reminderErrors) { if (reminderErrors) remindersOpen = true }
    FormSection(
        title = stringResource(R.string.section_reminders),
        summary = reminderSummary(form),
        expanded = remindersOpen,
        onToggle = { remindersOpen = !remindersOpen },
    ) {
        ReminderInputRow(
            label = stringResource(R.string.reminder_cancel_label),
            value = form.cancelReminder,
            onChange = { v -> update { it.copy(cancelReminder = v) } },
            error = errors[Field.CANCEL_DAYS],
        )
        if (!form.trialEnds) {
            ReminderInputRow(
                label = stringResource(R.string.reminder_charge_label),
                value = form.chargeReminder,
                onChange = { v -> update { it.copy(chargeReminder = v) } },
                error = errors[Field.CHARGE_DAYS],
            )
        }
        if (form.trialEnd != null) {
            ReminderInputRow(
                label = stringResource(R.string.reminder_trial_label),
                value = form.trialReminder,
                onChange = { v -> update { it.copy(trialReminder = v) } },
                error = errors[Field.TRIAL_DAYS],
            )
        }
    }
}

@Composable
private fun intervalText(choice: IntervalChoice): String = stringResource(
    when (choice) {
        IntervalChoice.WEEKLY -> R.string.interval_weekly
        IntervalChoice.MONTHLY -> R.string.interval_monthly
        IntervalChoice.QUARTERLY -> R.string.interval_quarterly
        IntervalChoice.HALF_YEARLY -> R.string.interval_half_yearly
        IntervalChoice.YEARLY -> R.string.interval_yearly
        IntervalChoice.CUSTOM -> R.string.interval_custom
    },
)

/** "24 months" while the Contract section is closed. */
@Composable
private fun contractSummary(form: EditForm): String? {
    if (form.term.isBlank) return null
    return stringResource(R.string.term_summary, form.term.amount.trim(), unitText(form.term.unit, form.term.amount))
}

/** Which Reminders are on, while the section is closed. */
@Composable
private fun reminderSummary(form: EditForm): String {
    val on = buildList {
        if (form.cancelReminder.enabled) add(stringResource(R.string.reminder_cancel_label))
        if (form.chargeReminder.enabled && !form.trialEnds) add(stringResource(R.string.reminder_charge_label))
        if (form.trialReminder.enabled && form.trialEnd != null) add(stringResource(R.string.reminder_trial_label))
    }
    return if (on.isEmpty()) stringResource(R.string.reminders_none) else on.joinToString(", ")
}
