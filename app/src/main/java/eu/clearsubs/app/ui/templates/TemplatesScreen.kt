package eu.clearsubs.app.ui.templates

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.clearsubs.app.ui.aboveNavigationBar
import eu.clearsubs.app.ui.subString
import eu.clearsubs.app.R
import eu.clearsubs.app.ui.BackButton
import eu.clearsubs.app.ui.ClearTopBar
import eu.clearsubs.app.ui.groupShape
import eu.clearsubs.app.ui.categoryIcon
import eu.clearsubs.app.ui.categoryNameRes
import eu.clearsubs.app.ui.theme.clearColors

@Composable
fun TemplatesScreen(
    onBack: () -> Unit,
    onOwnSub: () -> Unit,
    onTemplate: (TemplateItem) -> Unit,
    viewModel: TemplatesViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val query by viewModel.currentQuery.collectAsStateWithLifecycle()
    val c = clearColors
    Scaffold(
        containerColor = c.page,
        topBar = { ClearTopBar(subString(R.string.templates_title), navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().aboveNavigationBar(padding).imePadding(),
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 24.dp),
        ) {
            item(key = "search") {
                OutlinedTextField(
                    value = query,
                    onValueChange = viewModel::setQuery,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    placeholder = { Text(stringResource(R.string.search_templates)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setQuery("") }) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.clear_search))
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = c.raised, unfocusedContainerColor = c.raised),
                )
            }
            item(key = "own") {
                TemplateRow(
                    name = stringResource(R.string.own_sub),
                    icon = { Icon(Icons.Filled.Add, contentDescription = null, tint = c.mark, modifier = Modifier.size(24.dp)) },
                    shape = RoundedCornerShape(16.dp),
                    onClick = onOwnSub,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            state.groups.forEach { group ->
                item(key = "header-${group.header}") {
                    val title = when (val h = group.header) {
                        GroupHeader.General -> stringResource(R.string.templates_general)
                        is GroupHeader.Category -> categoryNameRes(h.key)?.let { stringResource(it) } ?: h.key
                    }
                    Text(
                        title.uppercase(),
                        style = MaterialTheme.typography.labelLarge,
                        color = c.body,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp).semantics { heading() },
                    )
                }
                itemsIndexed(group.items, key = { _, item -> "${group.header}-${item.name}" }) { i, item ->
                    TemplateRow(
                        name = item.name,
                        icon = { Icon(categoryIcon(item.categoryKey), contentDescription = null, tint = c.mark, modifier = Modifier.size(24.dp)) },
                        shape = groupShape(i, group.items.size),
                        onClick = { onTemplate(item) },
                    )
                }
            }
            if (state.groups.isEmpty() && query.isNotBlank()) {
                item(key = "none") {
                    Text(
                        stringResource(R.string.templates_no_match),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.body,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    )
                }
            }
            item(key = "hint") {
                Text(
                    stringResource(R.string.templates_brand_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.body,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                )
            }
        }
    }
}

@Composable
private fun TemplateRow(name: String, icon: @Composable () -> Unit, shape: Shape, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = clearColors
    Row(
        modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .background(c.raised, shape)
            .clickable(onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Spacer(Modifier.width(16.dp))
        Text(name, style = MaterialTheme.typography.bodyLarge, color = c.heading)
    }
}
