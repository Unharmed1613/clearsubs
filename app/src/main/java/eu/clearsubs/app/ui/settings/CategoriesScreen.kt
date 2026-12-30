package eu.clearsubs.app.ui.settings

import androidx.compose.foundation.background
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.clearsubs.app.ui.aboveNavigationBar
import eu.clearsubs.app.ui.subString
import eu.clearsubs.app.ui.subPlural
import eu.clearsubs.app.R
import eu.clearsubs.app.ui.BackButton
import eu.clearsubs.app.ui.ClearTopBar
import eu.clearsubs.app.ui.categoryIcon
import eu.clearsubs.app.ui.categoryName
import eu.clearsubs.app.ui.groupShape
import eu.clearsubs.app.ui.theme.clearColors

/** Manage categories (spec "Einstellungen"): custom ones can be added, renamed and deleted, standard ones hidden. */
@Composable
fun CategoriesScreen(onBack: () -> Unit, viewModel: CategoriesViewModel = viewModel()) {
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
    var adding by rememberSaveable { mutableStateOf(false) }
    var renameId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<Long?>(null) }

    Scaffold(
        containerColor = c.page,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { ClearTopBar(stringResource(R.string.menu_categories), navigationIcon = { BackButton(onBack) }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                containerColor = c.action,
                contentColor = c.onAction,
                icon = { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.category_add)) },
                text = { Text(stringResource(R.string.category_add)) },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().aboveNavigationBar(padding),
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 8.dp, bottom = 96.dp),
        ) {
            item {
                Text(
                    subString(R.string.categories_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.body,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
                )
            }
            itemsIndexed(state.rows, key = { _, it -> it.category.id }) { i, row ->
                val name = categoryName(row.category)
                val shape = groupShape(i, state.rows.size)
                val count = subPlural(R.plurals.sub_count, row.subCount, row.subCount)
                val base = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .background(c.raised, shape)
                if (row.canHide) {
                    Row(
                        base
                            .toggleable(value = !row.category.hidden, role = Role.Switch) { shown -> viewModel.setHidden(row.category.id, !shown) }
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CategoryLabel(row, name, count, Modifier.weight(1f))
                        Switch(
                            checked = !row.category.hidden,
                            onCheckedChange = null,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                checkedTrackColor = MaterialTheme.colorScheme.tertiaryContainer,
                                uncheckedThumbColor = c.body,
                                uncheckedTrackColor = c.soft,
                                uncheckedBorderColor = c.body,
                            ),
                        )
                    }
                } else {
                    Row(
                        base.heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CategoryLabel(row, name, count, Modifier.weight(1f))
                        if (!row.category.isStandard) {
                            IconButton(onClick = { renameId = row.category.id }) {
                                Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.category_rename_of, name), tint = c.mark)
                            }
                            IconButton(onClick = { deleteId = row.category.id }) {
                                Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.category_delete_of, name), tint = c.mark)
                            }
                        }
                    }
                }
            }
        }
    }

    if (adding) {
        NameDialog(
            title = stringResource(R.string.category_add),
            initial = "",
            onDismiss = { adding = false },
            onSave = { name ->
                adding = false
                viewModel.add(name)
            },
        )
    }
    val toRename = renameId?.let { id -> state.rows.firstOrNull { it.category.id == id } }
    if (toRename != null) {
        NameDialog(
            title = stringResource(R.string.category_rename),
            initial = toRename.category.name.orEmpty(),
            onDismiss = { renameId = null },
            onSave = { name ->
                renameId = null
                viewModel.rename(toRename.category.id, name)
            },
        )
    }
    val toDelete = deleteId?.let { id -> state.rows.firstOrNull { it.category.id == id } }
    if (toDelete != null) {
        val name = categoryName(toDelete.category)
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text(stringResource(R.string.category_delete_title, name)) },
            text = {
                Text(
                    if (toDelete.subCount == 0) {
                        subString(R.string.category_delete_empty)
                    } else {
                        subPlural(R.plurals.category_delete_text, toDelete.subCount, toDelete.subCount)
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleteId = null
                    viewModel.delete(toDelete.category.id)
                }) { Text(stringResource(R.string.delete), color = c.error) }
            },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun CategoryLabel(row: CategoryRow, name: String, count: String, modifier: Modifier) {
    val c = clearColors
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(categoryIcon(row.category), contentDescription = null, tint = c.mark, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, color = if (row.category.hidden) c.body else c.heading)
            val note = if (row.category.hidden) "$count · ${stringResource(R.string.category_hidden)}" else count
            Text(note, style = MaterialTheme.typography.bodySmall, color = c.body)
        }
        Spacer(Modifier.width(8.dp))
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    var tried by rememberSaveable { mutableStateOf(false) }
    val blank = name.isBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                label = { Text(stringResource(R.string.field_name)) },
                singleLine = true,
                isError = tried && blank,
                supportingText = if (tried && blank) ({ Text(stringResource(R.string.error_required)) }) else null,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                tried = true
                if (!blank) onSave(name.trim())
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
