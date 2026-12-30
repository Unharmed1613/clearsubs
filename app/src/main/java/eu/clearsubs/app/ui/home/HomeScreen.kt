package eu.clearsubs.app.ui.home

import android.content.Intent
import android.provider.Settings as SystemSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.clearsubs.app.ui.aboveNavigationBar
import eu.clearsubs.app.ui.subString
import eu.clearsubs.app.R
import eu.clearsubs.app.core.Share
import eu.clearsubs.app.cloud.CloudHint
import eu.clearsubs.app.core.Totals
import eu.clearsubs.app.data.Category
import eu.clearsubs.app.ui.ClearTopBar
import eu.clearsubs.app.ui.groupShape
import eu.clearsubs.app.ui.DateFormats
import eu.clearsubs.app.ui.MoneyFormat
import eu.clearsubs.app.ui.categoryIcon
import eu.clearsubs.app.ui.rememberDateFormats
import eu.clearsubs.app.ui.rememberMoneyFormat
import eu.clearsubs.app.ui.theme.clearColors
import eu.clearsubs.app.ui.theme.tabular
import java.time.LocalDate

/** Entries of the ⋮ menu on the home screen (spec: Archiv, Kategorien, Export, Import, Einstellungen, Info). */
enum class HomeMenuItem(val label: Int) {
    ARCHIVE(R.string.menu_archive),
    CATEGORIES(R.string.menu_categories),
    EXPORT(R.string.menu_export),
    IMPORT(R.string.menu_import),
    SETTINGS(R.string.menu_settings),
    INFO(R.string.info_page_title),
}

@Composable
fun HomeScreen(
    onAdd: () -> Unit,
    onOpenSub: (Long) -> Unit,
    onMenu: (HomeMenuItem) -> Unit,
    onCloudBackup: () -> Unit,
    viewModel: HomeViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose { }
    }
    val c = clearColors
    Scaffold(
        containerColor = c.page,
        topBar = {
            ClearTopBar(title = stringResource(R.string.app_name), actions = { HomeMenu(onMenu) })
        },
        floatingActionButton = {
            if (state.loaded && !state.empty) {
                FloatingActionButton(onClick = onAdd, containerColor = c.action, contentColor = c.onAction) {
                    Icon(Icons.Filled.Add, contentDescription = subString(R.string.add_sub))
                }
            }
        },
    ) { padding ->
        when {
            !state.loaded -> Box(Modifier.fillMaxSize().padding(padding))
            state.empty -> Column(Modifier.padding(padding)) {
                CloudHintRow(state, onCloudBackup)
                EmptyState(onAdd, Modifier)
            }
            else -> HomeList(state, onOpenSub, onCloudBackup, padding)
        }
    }
}

@Composable
private fun HomeMenu(onMenu: (HomeMenuItem) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.menu_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            HomeMenuItem.entries.forEach { item ->
                DropdownMenuItem(
                    text = { Text(stringResource(item.label)) },
                    onClick = {
                        open = false
                        onMenu(item)
                    },
                )
            }
        }
    }
}

@Composable
private fun EmptyState(onAdd: () -> Unit, modifier: Modifier) {
    val c = clearColors
    Column(
        modifier.fillMaxSize().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.empty_text),
            style = MaterialTheme.typography.bodyLarge,
            color = c.body,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.padding(12.dp))
        Button(
            onClick = onAdd,
            colors = ButtonDefaults.buttonColors(containerColor = c.action, contentColor = c.onAction),
            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 16.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(subString(R.string.empty_button), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun HomeList(state: HomeState, onOpenSub: (Long) -> Unit, onCloudBackup: () -> Unit, padding: PaddingValues) {
    val money = rememberMoneyFormat(state.currencyCode)
    val dates = rememberDateFormats()
    LazyColumn(
        modifier = Modifier.fillMaxSize().aboveNavigationBar(padding),
        contentPadding = PaddingValues(
            top = padding.calculateTopPadding(),
            bottom = 96.dp,
        ),
    ) {
        if (state.notificationsBlocked) item(key = "hint") { NotificationsHint() }
        if (state.cloudHint != null) item(key = "cloud-hint") { CloudHintRow(state, onCloudBackup) }
        state.totals?.let { totals -> item(key = "totals") { TotalsBlock(totals, money) } }
        if (state.cancelSoon.isNotEmpty()) {
            item(key = "soon-header") { SectionHeader(stringResource(R.string.section_cancel_soon)) }
            itemsIndexed(state.cancelSoon, key = { _, it -> "soon-${it.sub.id}" }) { i, entry ->
                CancelSoonRow(entry, dates, state.today, groupShape(i, state.cancelSoon.size), onOpenSub)
            }
        }
        item(key = "subs-header") { SectionHeader(subString(R.string.section_subs)) }
        itemsIndexed(state.rows, key = { _, it -> "sub-${it.sub.id}" }) { i, row ->
            SubRow(row, state.categories[row.sub.categoryId], money, dates, state.today, groupShape(i, state.rows.size), onOpenSub)
        }
    }
}

@Composable
private fun NotificationsHint() {
    val context = LocalContext.current
    val c = clearColors
    Row(
        Modifier
            .fillMaxWidth()
            .clickable {
                val intent = Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(SystemSettings.EXTRA_APP_PACKAGE, context.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(intent) }
            }
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.NotificationsOff, contentDescription = null, tint = c.body, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.notifications_blocked), style = MaterialTheme.typography.bodySmall, color = c.body)
    }
}

@Composable
private fun CloudHintRow(state: HomeState, onClick: () -> Unit) {
    val text = when (state.cloudHint ?: return) {
        CloudHint.UNFINISHED -> stringResource(R.string.cloud_unfinished)
        CloudHint.SIGN_IN_AGAIN -> stringResource(R.string.cloud_sign_in_again, state.cloudService)
        CloudHint.STORAGE_FULL -> stringResource(R.string.cloud_full, state.cloudService)
        CloudHint.OVERDUE -> stringResource(R.string.cloud_overdue)
    }
    val c = clearColors
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = c.body, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = c.body)
    }
}

@Composable
private fun TotalsBlock(totals: Totals, money: MoneyFormat) {
    val c = clearColors
    val month = money.format(totals.monthlyAverage)
    val year = money.format(totals.yearly)
    val thisMonth = money.format(totals.thisMonth)
    val description = stringResource(R.string.totals_description, month, year, thisMonth)
    Column(
        Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .background(c.soft, RoundedCornerShape(20.dp))
            .padding(horizontal = 20.dp, vertical = 18.dp)
            .clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TotalLine(month, stringResource(R.string.totals_month), MaterialTheme.typography.headlineMedium)
        TotalLine(year, stringResource(R.string.totals_year), MaterialTheme.typography.titleLarge)
        TotalLine(thisMonth, stringResource(R.string.totals_this_month), MaterialTheme.typography.titleMedium)
    }
}

/** Amount end-aligned in a fixed column, label after it; both wrap at large font sizes. */
@Composable
private fun TotalLine(amount: String, label: String, style: androidx.compose.ui.text.TextStyle) {
    val c = clearColors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            amount,
            style = style.tabular(),
            color = c.heading,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.55f),
        )
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = c.body, modifier = Modifier.weight(0.45f))
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelLarge,
        color = clearColors.body,
        modifier = Modifier
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp)
            .semantics { heading() },
    )
}

@Composable
private fun CancelSoonRow(entry: CancelSoon, dates: DateFormats, today: LocalDate, shape: Shape, onOpenSub: (Long) -> Unit) {
    val c = clearColors
    val date = dates.short(entry.date, today)
    val untilText = when (entry.kind) {
        CancelSoon.Kind.LAST_CANCELLATION_DAY -> stringResource(R.string.cancel_soon_until, date)
        CancelSoon.Kind.TRIAL_END -> stringResource(R.string.cancel_soon_trial, date)
    }
    val days = entry.daysLeft.toInt()
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .background(c.tint, shape)
            .clickable { onOpenSub(entry.sub.id) }
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(entry.sub.name, style = MaterialTheme.typography.titleMedium, color = c.heading, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(untilText, style = MaterialTheme.typography.bodyMedium.tabular(), color = c.body, textAlign = TextAlign.End)
            Text(
                if (days == 0) stringResource(R.string.days_left_today) else pluralStringResource(R.plurals.days_left, days, days),
                style = MaterialTheme.typography.bodyMedium.tabular(),
                color = if (entry.urgent) c.error else c.mark,
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun SubRow(
    row: HomeRow,
    category: Category?,
    money: MoneyFormat,
    dates: DateFormats,
    today: LocalDate,
    shape: Shape,
    onOpenSub: (Long) -> Unit,
) {
    val c = clearColors
    val notes = buildList {
        when (val s = row.status) {
            RowStatus.Running -> Unit
            is RowStatus.Cancelled -> add(stringResource(R.string.row_runs_until, dates.short(s.endsOn, today)))
            is RowStatus.Trial -> add(
                stringResource(if (s.paidAfter) R.string.row_trial_until else R.string.row_trial_ends, dates.short(s.trialEnd, today)),
            )
        }
        when (val share = row.sub.share) {
            Share.Full -> Unit
            is Share.SplitBy -> add(stringResource(R.string.row_shared_split, share.people, money.format(row.fullPrice)))
            is Share.Amount -> add(stringResource(R.string.row_shared_amount, money.format(row.fullPrice)))
        }
    }
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .background(c.raised, shape)
            .clickable { onOpenSub(row.sub.id) }
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(categoryIcon(category), contentDescription = null, tint = c.mark, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(row.sub.name, style = MaterialTheme.typography.titleMedium, color = c.heading)
            notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = c.body) }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                money.format(row.ownAmount),
                style = MaterialTheme.typography.titleMedium.tabular(),
                color = c.heading,
                textAlign = TextAlign.End,
            )
            row.nextCharge?.let { charge ->
                val shown = dates.short(charge, today)
                val spoken = stringResource(R.string.next_charge_on, shown)
                Text(
                    shown,
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                    color = c.body,
                    textAlign = TextAlign.End,
                    modifier = Modifier.semantics { contentDescription = spoken },
                )
            }
        }
    }
}
