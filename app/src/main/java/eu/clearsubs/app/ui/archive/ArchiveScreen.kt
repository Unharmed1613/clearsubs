package eu.clearsubs.app.ui.archive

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.clearsubs.app.ui.aboveNavigationBar
import eu.clearsubs.app.ui.subString
import eu.clearsubs.app.R
import eu.clearsubs.app.ui.BackButton
import eu.clearsubs.app.ui.ClearTopBar
import eu.clearsubs.app.ui.detail.priceWithInterval
import eu.clearsubs.app.ui.groupShape
import eu.clearsubs.app.ui.rememberDateFormats
import eu.clearsubs.app.ui.rememberMoneyFormat
import eu.clearsubs.app.ui.theme.clearColors
import eu.clearsubs.app.ui.theme.tabular

/** Ended Subs, the most recently ended first (spec "Archiv"). */
@Composable
fun ArchiveScreen(onBack: () -> Unit, onOpenSub: (Long) -> Unit, viewModel: ArchiveViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val failed by viewModel.failed.collectAsStateWithLifecycle()
    val c = clearColors
    val snackbar = remember { SnackbarHostState() }
    val failedText = stringResource(R.string.action_failed)
    LaunchedEffect(failed) {
        if (failed) {
            snackbar.showSnackbar(failedText)
            viewModel.failureShown()
        }
    }
    var deleteId by rememberSaveable { mutableStateOf<Long?>(null) }

    Scaffold(
        containerColor = c.page,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { ClearTopBar(stringResource(R.string.menu_archive), navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        when {
            !state.loaded -> Box(Modifier.fillMaxSize().padding(padding))
            state.rows.isEmpty() -> Text(
                subString(R.string.archive_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = c.body,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(padding).padding(32.dp),
            )
            else -> {
                val money = rememberMoneyFormat(state.currencyCode)
                val dates = rememberDateFormats()
                LazyColumn(
                    Modifier.fillMaxSize().aboveNavigationBar(padding),
                    contentPadding = PaddingValues(
                        top = padding.calculateTopPadding() + 8.dp,
                        bottom = 24.dp,
                    ),
                ) {
                    itemsIndexed(state.rows, key = { _, it -> it.sub.id }) { i, row ->
                        val period = row.from?.let { stringResource(R.string.archive_period, dates.full(it), dates.full(row.to)) }
                            ?: stringResource(R.string.archive_until, dates.full(row.to))
                        Row(
                            Modifier
                                .padding(horizontal = 16.dp)
                                .fillMaxWidth()
                                .background(c.raised, groupShape(i, state.rows.size))
                                .clickable { onOpenSub(row.sub.id) }
                                .heightIn(min = 56.dp)
                                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(row.sub.name, style = MaterialTheme.typography.titleMedium, color = c.heading)
                                Text(period, style = MaterialTheme.typography.bodyMedium.tabular(), color = c.body)
                                Text(
                                    priceWithInterval(money.format(row.lastPrice), row.sub.interval),
                                    style = MaterialTheme.typography.bodyMedium.tabular(),
                                    color = c.body,
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            RowMenu(
                                name = row.sub.name,
                                onRestore = { viewModel.restore(row.sub.id) },
                                onDelete = { deleteId = row.sub.id },
                            )
                        }
                    }
                }
            }
        }
    }

    val toDelete = deleteId?.let { id -> state.rows.firstOrNull { it.sub.id == id } }
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text(stringResource(R.string.delete_title, toDelete.sub.name)) },
            text = { Text(subString(R.string.delete_text)) },
            confirmButton = {
                TextButton(onClick = {
                    deleteId = null
                    viewModel.delete(toDelete.sub.id)
                }) { Text(stringResource(R.string.delete), color = c.error) }
            },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun RowMenu(name: String, onRestore: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.actions_for, name))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.restore)) }, onClick = { open = false; onRestore() })
            DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, onClick = { open = false; onDelete() })
        }
    }
}
