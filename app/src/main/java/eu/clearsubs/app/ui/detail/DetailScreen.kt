package eu.clearsubs.app.ui.detail

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.clearsubs.app.ui.subString
import eu.clearsubs.app.R
import eu.clearsubs.app.core.Deadline
import eu.clearsubs.app.core.Share
import eu.clearsubs.app.core.Span
import eu.clearsubs.app.core.TrialOutcome
import eu.clearsubs.app.data.Sub
import eu.clearsubs.app.ui.BackButton
import eu.clearsubs.app.ui.ClearTopBar
import eu.clearsubs.app.ui.DateFormats
import eu.clearsubs.app.ui.MoneyFormat
import eu.clearsubs.app.ui.categoryName
import eu.clearsubs.app.ui.edit.DateInput
import eu.clearsubs.app.ui.edit.IntervalChoice
import eu.clearsubs.app.ui.edit.unitText
import eu.clearsubs.app.ui.home.URGENT_DAYS
import eu.clearsubs.app.ui.rememberDateFormats
import eu.clearsubs.app.ui.rememberMoneyFormat
import eu.clearsubs.app.ui.theme.clearColors
import eu.clearsubs.app.ui.theme.tabular
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch

/** The view of one Sub (spec "Ansicht eines Subs", "Kündigung vermerken"). */
@Composable
fun DetailScreen(subId: Long, onBack: () -> Unit, onEdit: () -> Unit) {
    val app = LocalContext.current.applicationContext as Application
    val viewModel: DetailViewModel = viewModel(key = "detail-$subId") { DetailViewModel(app, subId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val event by viewModel.event.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose { }
    }
    val c = clearColors
    val snackbar = remember { SnackbarHostState() }
    val failed = stringResource(R.string.action_failed)
    LaunchedEffect(event) {
        when (event) {
            null -> Unit
            DetailEvent.DELETED -> onBack()
            DetailEvent.FAILED -> snackbar.showSnackbar(failed)
        }
        viewModel.eventHandled()
    }

    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var cancelDialog by rememberSaveable { mutableStateOf(false) }
    val sub = state.sub

    Scaffold(
        containerColor = c.page,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            ClearTopBar(
                title = sub?.name.orEmpty(),
                navigationIcon = { BackButton(onBack) },
                actions = {
                    if (sub != null) {
                        IconButton(onClick = onEdit) {
                            Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.edit))
                        }
                        DetailMenu(
                            archived = sub.archivedAt != null,
                            onArchive = viewModel::archive,
                            onRestore = viewModel::restore,
                            onDelete = { confirmDelete = true },
                        )
                    }
                },
            )
        },
    ) { padding ->
        when {
            !state.loaded -> Box(Modifier.fillMaxSize().padding(padding))
            sub == null -> Text(
                subString(R.string.detail_missing),
                style = MaterialTheme.typography.bodyLarge,
                color = c.body,
                modifier = Modifier.padding(padding).padding(20.dp),
            )
            else -> DetailContent(
                sub = sub,
                state = state,
                padding = padding,
                onEdit = onEdit,
                onRecordCancellation = { cancelDialog = true },
                onConfirm = viewModel::confirmCancellation,
                onUndo = viewModel::undoCancellation,
                snackbar = snackbar,
            )
        }
    }

    if (confirmDelete && sub != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_title, sub.name)) },
            text = { Text(subString(R.string.delete_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.delete()
                }) { Text(stringResource(R.string.delete), color = c.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (cancelDialog && sub != null) {
        CancellationDialog(
            prefill = remember(sub.id) { cancellationPrefill(sub, LocalDate.now()) },
            onDismiss = { cancelDialog = false },
            onSave = { cancelledOn, endsOn ->
                cancelDialog = false
                viewModel.recordCancellation(cancelledOn, endsOn)
            },
        )
    }
}

@Composable
private fun DetailMenu(archived: Boolean, onArchive: () -> Unit, onRestore: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.menu_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (archived) {
                DropdownMenuItem(text = { Text(stringResource(R.string.restore)) }, onClick = { open = false; onRestore() })
            } else {
                DropdownMenuItem(text = { Text(stringResource(R.string.move_to_archive)) }, onClick = { open = false; onArchive() })
            }
            DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, onClick = { open = false; onDelete() })
        }
    }
}

@Composable
private fun DetailContent(
    sub: Sub,
    state: DetailState,
    padding: PaddingValues,
    onEdit: () -> Unit,
    onRecordCancellation: () -> Unit,
    onConfirm: () -> Unit,
    onUndo: () -> Unit,
    snackbar: SnackbarHostState,
) {
    val c = clearColors
    val money = rememberMoneyFormat(state.currencyCode)
    val dates = rememberDateFormats()
    val today = state.today
    val facts = remember(sub, today) { detailFacts(sub, today) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val copied = stringResource(R.string.copied)
    val noApp = stringResource(R.string.link_no_app)
    val copy: (String, String) -> Unit = { label, value ->
        copyToClipboard(context, label, value)
        // From Android 13 on the system shows its own confirmation.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) scope.launch { snackbar.showSnackbar(copied) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
    ) {
        // Price, next charge and deadline first (spec).
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                priceWithInterval(money.format(facts.price), sub.interval),
                style = MaterialTheme.typography.headlineSmall.tabular(),
                color = c.heading,
            )
            when (val share = sub.share) {
                Share.Full -> Unit
                is Share.Amount, is Share.SplitBy -> Text(
                    if (share is Share.SplitBy) {
                        stringResource(R.string.detail_share_split, money.format(facts.ownAmount), share.people)
                    } else {
                        stringResource(R.string.detail_share_amount, money.format(facts.ownAmount))
                    },
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                    color = c.body,
                )
            }
            facts.nextCharge?.let { FactRow(stringResource(R.string.field_next_charge), dates.full(it)) }
            TrialFacts(sub, today, dates)
            DeadlineFacts(facts.deadline, today, dates, onEdit)
        }

        if (sub.archivedAt != null) {
            Notice {
                Text(stringResource(R.string.detail_archived, dates.full(sub.archivedAt)), style = MaterialTheme.typography.bodyLarge, color = c.heading)
            }
        } else if (sub.endsOn != null) {
            CancellationBlock(sub, dates, onConfirm, onUndo)
        }

        HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), color = c.soft)

        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            contractText(sub, dates)?.let { DetailField(stringResource(R.string.section_contract), it) }
            sub.customerNumber?.let { value ->
                val label = stringResource(R.string.field_customer_number)
                DetailField(label, value, onCopy = { copy(label, value) })
            }
            sub.contractNumber?.let { value ->
                val label = stringResource(R.string.field_contract_number)
                DetailField(label, value, onCopy = { copy(label, value) })
            }
            sub.plan?.let { DetailField(stringResource(R.string.field_plan), it) }
            sub.paymentMethod?.let { DetailField(stringResource(R.string.field_payment), it) }
            DetailField(stringResource(R.string.field_category), categoryName(state.category))
            sub.note?.let { DetailField(stringResource(R.string.field_note), it) }
        }

        val uri = linkUri(sub.link)
        if (uri != null) {
            OutlinedButton(
                onClick = {
                    if (!openLink(context, uri)) scope.launch { snackbar.showSnackbar(noApp) }
                },
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp),
            ) {
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, tint = c.mark)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.open_link), color = c.mark)
            }
        }
        if (sub.archivedAt == null && sub.endsOn == null) {
            Button(
                onClick = onRecordCancellation,
                colors = ButtonDefaults.buttonColors(containerColor = c.action, contentColor = c.onAction),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
            ) {
                Text(stringResource(R.string.record_cancellation), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** "29,99 € monthly", "5,00 € every 2 weeks". */
@Composable
fun priceWithInterval(price: String, interval: Span): String = when (IntervalChoice.of(interval)) {
    IntervalChoice.WEEKLY -> stringResource(R.string.price_weekly, price)
    IntervalChoice.MONTHLY -> stringResource(R.string.price_monthly, price)
    IntervalChoice.QUARTERLY -> stringResource(R.string.price_quarterly, price)
    IntervalChoice.HALF_YEARLY -> stringResource(R.string.price_half_yearly, price)
    IntervalChoice.YEARLY -> stringResource(R.string.price_yearly, price)
    IntervalChoice.CUSTOM -> stringResource(R.string.price_every, price, spanText(interval))
}

/** "24 months". */
@Composable
fun spanText(span: Span): String = stringResource(R.string.term_summary, span.amount.toString(), unitText(span.unit, span.amount.toString()))

/** Label at the start, value at the end; the label wraps first at large font sizes. */
@Composable
private fun FactRow(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color = clearColors.heading, extra: String? = null, extraColor: androidx.compose.ui.graphics.Color = clearColors.mark) {
    val c = clearColors
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = c.body, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(value, style = MaterialTheme.typography.bodyLarge.tabular(), color = valueColor, textAlign = TextAlign.End)
            extra?.let { Text(it, style = MaterialTheme.typography.bodyMedium.tabular(), color = extraColor, textAlign = TextAlign.End) }
        }
    }
}

@Composable
private fun TrialFacts(sub: Sub, today: LocalDate, dates: DateFormats) {
    val trialEnd = sub.trialEnd ?: return
    if (trialEnd < today) return
    FactRow(
        stringResource(R.string.field_trial_end),
        dates.full(trialEnd),
        extra = stringResource(if (sub.trialOutcome == TrialOutcome.ENDS) R.string.detail_trial_then_ends else R.string.detail_trial_then_paid),
        extraColor = clearColors.body,
    )
}

@Composable
private fun DeadlineFacts(deadline: Deadline?, today: LocalDate, dates: DateFormats, onEdit: () -> Unit) {
    val c = clearColors
    when (deadline) {
        null, Deadline.None -> Unit
        is Deadline.Known -> {
            val days = ChronoUnit.DAYS.between(today, deadline.lastDay).toInt()
            FactRow(
                stringResource(R.string.detail_cancel_by),
                dates.full(deadline.lastDay),
                extra = if (days == 0) stringResource(R.string.days_left_today) else pluralStringResource(R.plurals.days_left, days, days),
                extraColor = if (days < URGENT_DAYS) c.error else c.mark,
            )
            FactRow(stringResource(R.string.detail_ends_then), dates.full(deadline.endsOn))
        }
        Deadline.UnknownNoticePeriod -> Text(
            stringResource(R.string.detail_notice_unknown),
            style = MaterialTheme.typography.bodyLarge,
            color = c.heading,
            modifier = Modifier.fillMaxWidth().background(c.tint, RoundedCornerShape(12.dp)).padding(12.dp),
        )
        Deadline.UnknownStart -> Column(
            Modifier.fillMaxWidth().background(c.tint, RoundedCornerShape(12.dp)).padding(start = 12.dp, end = 12.dp, top = 12.dp),
        ) {
            Text(stringResource(R.string.detail_start_unknown), style = MaterialTheme.typography.bodyLarge, color = c.heading)
            TextButton(onClick = onEdit, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.detail_enter_start), color = c.mark)
            }
        }
    }
}

/** A tinted box below the facts. */
@Composable
private fun Notice(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .background(clearColors.tint, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
private fun CancellationBlock(sub: Sub, dates: DateFormats, onConfirm: () -> Unit, onUndo: () -> Unit) {
    val c = clearColors
    val endsOn = sub.endsOn ?: return
    Notice {
        val text = sub.cancelledOn?.let { stringResource(R.string.detail_cancelled, dates.full(it), dates.full(endsOn)) }
            ?: stringResource(R.string.detail_runs_until, dates.full(endsOn))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = c.heading)
        val confirmed = sub.confirmedOn
        if (confirmed != null) {
            Text(stringResource(R.string.detail_confirmed_on, dates.full(confirmed)), style = MaterialTheme.typography.bodyMedium, color = c.body)
        } else {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = c.action, contentColor = c.onAction),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.confirmation_received)) }
        }
        TextButton(onClick = onUndo, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.undo_cancellation), color = c.mark)
        }
    }
}

/** Label above, value below, so long values wrap and nothing is cut off. [onCopy] = tap or long press copies (TalkBack: double tap). */
@Composable
private fun DetailField(label: String, value: String, onCopy: (() -> Unit)? = null) {
    val c = clearColors
    val copyLabel = stringResource(R.string.copy)
    val modifier = if (onCopy != null) {
        Modifier.combinedClickable(onClick = onCopy, onClickLabel = copyLabel, onLongClick = onCopy, onLongClickLabel = copyLabel)
    } else {
        Modifier.semantics(mergeDescendants = true) {}
    }
    Column(modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = c.body)
        Text(value, style = MaterialTheme.typography.bodyLarge, color = c.heading)
    }
}

/** "since 15.01.2025, 24 months, notice 1 month, renews for 1 month"; null if nothing is known. */
@Composable
private fun contractText(sub: Sub, dates: DateFormats): String? {
    val parts = buildList {
        sub.start?.let { add(stringResource(R.string.contract_since, dates.full(it))) }
        sub.term?.let { add(spanText(it)) }
        sub.noticePeriod?.let { add(stringResource(R.string.contract_notice, spanText(it))) }
        if (sub.term != null) add(stringResource(R.string.contract_renews, spanText(sub.renewalPeriod)))
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
}

@Composable
private fun CancellationDialog(prefill: CancellationPrefill, onDismiss: () -> Unit, onSave: (LocalDate, LocalDate) -> Unit) {
    var cancelledOn by rememberSaveable { mutableStateOf(prefill.cancelledOn) }
    var endsOn by rememberSaveable { mutableStateOf(prefill.endsOn) }
    var tried by rememberSaveable { mutableStateOf(false) }
    val problem = cancellationProblem(cancelledOn, endsOn)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.record_cancellation)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DateInput(
                    value = cancelledOn,
                    onChange = { v -> if (v != null) cancelledOn = v },
                    label = stringResource(R.string.field_cancelled_on),
                )
                DateInput(
                    value = endsOn,
                    onChange = { endsOn = it },
                    label = stringResource(R.string.field_ends_on),
                    errorMessage = when {
                        !tried -> null
                        problem == CancellationProblem.ENDS_MISSING -> stringResource(R.string.error_required)
                        problem == CancellationProblem.ENDS_BEFORE_CANCELLED -> stringResource(R.string.error_ends_before)
                        else -> null
                    },
                    supporting = stringResource(if (prefill.endsOn == null) R.string.ends_on_unknown_hint else R.string.ends_on_hint),
                    initial = cancelledOn,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                tried = true
                val end = endsOn
                if (problem == null && end != null) onSave(cancelledOn, end)
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun copyToClipboard(context: Context, label: String, value: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
}

/** Opens [uri] in a browser or matching app; false if none can open it. No INTERNET permission needed. */
fun openLink(context: Context, uri: String): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addCategory(Intent.CATEGORY_BROWSABLE))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: RuntimeException) {
    // SecurityException, FileUriExposedException and other refusals: report "no app" instead of crashing.
    false
}
