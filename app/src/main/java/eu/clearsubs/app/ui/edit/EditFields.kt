package eu.clearsubs.app.ui.edit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.clearsubs.app.R
import eu.clearsubs.app.core.SpanUnit
import eu.clearsubs.app.ui.rememberDateFormats
import eu.clearsubs.app.core.MAX_SPAN_AMOUNT
import eu.clearsubs.app.ui.theme.clearColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** The message for a [Problem], or null. */
@Composable
fun problemText(problem: Problem?): String? = when (problem) {
    null -> null
    Problem.REQUIRED -> stringResource(R.string.error_required)
    Problem.AMOUNT -> stringResource(R.string.error_amount)
    Problem.WHOLE_NUMBER -> stringResource(R.string.error_whole_number)
    Problem.POSITIVE -> stringResource(R.string.error_positive)
    Problem.TOO_LARGE -> stringResource(R.string.error_too_large, MAX_SPAN_AMOUNT)
    Problem.START_FOR_TERM -> stringResource(R.string.error_start_for_term)
    Problem.CHARGE_OR_START -> stringResource(R.string.error_charge_or_start)
}

/** A raised card holding fields. */
@Composable
fun FormCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .background(clearColors.raised, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** A collapsible section: title with a short [summary] while closed; [content] when open. */
@Composable
fun FormSection(
    title: String,
    summary: String?,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = clearColors
    val turn by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    val state = stringResource(if (expanded) R.string.expanded else R.string.collapsed)
    Column(
        Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .background(c.raised, RoundedCornerShape(16.dp)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics { stateDescription = state }
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = c.heading, modifier = Modifier.semantics { heading() })
                if (!expanded && !summary.isNullOrBlank()) {
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = c.body)
                }
            }
            Icon(Icons.Filled.ExpandMore, contentDescription = null, tint = c.body, modifier = Modifier.rotate(turn))
        }
        AnimatedVisibility(expanded) {
            Column(
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
    }
}

/** A one-line text field with an optional error below. */
@Composable
fun TextInput(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: Problem? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    supporting: String? = null,
    suffix: String? = null,
    singleLine: Boolean = true,
) {
    val message = problemText(error) ?: supporting
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        isError = error != null,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        suffix = suffix?.let { { Text(it) } },
        supportingText = message?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, capitalization = capitalization),
    )
}

private fun LocalDate.toUtcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun Long.toLocalDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

/** A date field; tapping it opens the date picker. [clearable] fields can be emptied again. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateInput(
    value: LocalDate?,
    onChange: (LocalDate?) -> Unit,
    label: String,
    error: Problem? = null,
    clearable: Boolean = false,
    supporting: String? = null,
    initial: LocalDate? = null,
    /** An error in words, for checks that are no [Problem]. */
    errorMessage: String? = null,
) {
    val dates = rememberDateFormats()
    var open by rememberSaveable { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    LaunchedEffect(interaction) {
        interaction.interactions.collect { if (it is PressInteraction.Release) open = true }
    }
    val message = errorMessage ?: problemText(error) ?: supporting
    OutlinedTextField(
        value = value?.let(dates::full).orEmpty(),
        onValueChange = {},
        readOnly = true,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        isError = error != null || errorMessage != null,
        singleLine = true,
        interactionSource = interaction,
        supportingText = message?.let { { Text(it) } },
        trailingIcon = {
            Row {
                if (clearable && value != null) {
                    IconButton(onClick = { onChange(null) }) {
                        Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.clear_date, label))
                    }
                }
                IconButton(onClick = { open = true }) {
                    Icon(Icons.Outlined.CalendarMonth, contentDescription = stringResource(R.string.pick_date, label))
                }
            }
        },
    )
    if (open) {
        val picker = rememberDatePickerState(initialSelectedDateMillis = (value ?: initial ?: LocalDate.now()).toUtcMillis())
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { onChange(it.toLocalDate()) }
                    open = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
        ) {
            DatePicker(picker)
        }
    }
}

/** A read-only field with a menu of [options]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> ChoiceInput(
    value: T,
    options: List<T>,
    onChange: (T) -> Unit,
    label: String,
    text: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    icon: ((T) -> ImageVector)? = null,
    /** What TalkBack reads for the field when [label] alone is ambiguous (for example "Term, unit"). */
    fieldDescription: String? = null,
) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }, modifier = modifier) {
        OutlinedTextField(
            value = text(value),
            onValueChange = {},
            readOnly = true,
            // Long names (large font) wrap instead of being cut off mid-word.
            singleLine = false,
            maxLines = 3,
            label = { Text(label) },
            leadingIcon = icon?.let { { Icon(it(value), contentDescription = null, tint = clearColors.mark) } },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .then(if (fieldDescription != null) Modifier.semantics { contentDescription = fieldDescription } else Modifier),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(text(option), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = icon?.let { { Icon(it(option), contentDescription = null, tint = clearColors.mark) } },
                    onClick = {
                        onChange(option)
                        open = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

/** Name of a time unit, in the plural form that fits [amount]. */
@Composable
fun unitText(unit: SpanUnit, amount: String): String {
    val n = amount.trim().toIntOrNull() ?: 2
    return when (unit) {
        SpanUnit.DAYS -> pluralStringResource(R.plurals.unit_days, n)
        SpanUnit.WEEKS -> pluralStringResource(R.plurals.unit_weeks, n)
        SpanUnit.MONTHS -> pluralStringResource(R.plurals.unit_months, n)
        SpanUnit.YEARS -> pluralStringResource(R.plurals.unit_years, n)
    }
}

/**
 * A length: whole number and unit side by side, or one below the other at large font sizes so
 * long labels such as "Notice period" are not cut off. TalkBack hears the field's label with the
 * unit and the error text with the number.
 */
@Composable
fun SpanInputField(
    value: SpanInput,
    onChange: (SpanInput) -> Unit,
    label: String,
    error: Problem? = null,
    units: List<SpanUnit> = SpanUnit.entries,
    supporting: String? = null,
) {
    val errorText = problemText(error)
    val message = errorText ?: supporting
    val unitDescription = stringResource(R.string.field_unit_of, label)
    val stacked = LocalDensity.current.fontScale >= 1.5f
    val amountField: @Composable (Modifier) -> Unit = { modifier ->
        OutlinedTextField(
            value = value.amount,
            onValueChange = { onChange(value.copy(amount = it.filter(Char::isDigit).take(4))) },
            label = { Text(label) },
            singleLine = true,
            isError = error != null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = modifier.semantics { if (errorText != null) error(errorText) },
        )
    }
    val unitField: @Composable (Modifier) -> Unit = { modifier ->
        ChoiceInput(
            value = value.unit,
            options = units,
            onChange = { onChange(value.copy(unit = it)) },
            label = stringResource(R.string.field_unit),
            text = { unitText(it, value.amount) },
            modifier = modifier,
            fieldDescription = unitDescription,
        )
    }
    Column {
        if (stacked) {
            amountField(Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            unitField(Modifier.fillMaxWidth())
        } else {
            Row(verticalAlignment = Alignment.Top) {
                amountField(Modifier.weight(0.45f))
                Spacer(Modifier.width(8.dp))
                unitField(Modifier.weight(0.55f))
            }
        }
        if (message != null) {
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = if (error != null) clearColors.error else clearColors.body,
                modifier = Modifier
                    .padding(start = 16.dp, top = 4.dp)
                    // The error is already part of the number field for TalkBack.
                    .then(if (error != null) Modifier.clearAndSetSemantics { } else Modifier),
            )
        }
    }
}

/** One Reminder: switch and lead in days. */
@Composable
fun ReminderInputRow(label: String, value: ReminderInput, onChange: (ReminderInput) -> Unit, error: Problem?) {
    val c = clearColors
    val daysDescription = stringResource(R.string.field_days_before_of, label)
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(value = value.enabled, role = Role.Switch) { onChange(value.copy(enabled = it)) }
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = c.heading, modifier = Modifier.weight(1f))
            Switch(
                checked = value.enabled,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = c.onAction,
                    checkedTrackColor = c.action,
                    uncheckedThumbColor = c.body,
                    uncheckedTrackColor = c.soft,
                    uncheckedBorderColor = c.body,
                ),
            )
        }
        if (value.enabled) {
            OutlinedTextField(
                value = value.days,
                onValueChange = { onChange(value.copy(days = it.filter(Char::isDigit).take(3))) },
                label = { Text(stringResource(R.string.field_days_before)) },
                singleLine = true,
                isError = error != null,
                supportingText = problemText(error)?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = daysDescription },
            )
        }
    }
}
