package eu.clearsubs.app.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import eu.clearsubs.app.R
import eu.clearsubs.app.data.SubsDb
import eu.clearsubs.app.data.SubsRepository
import eu.clearsubs.app.ui.theme.clearColors

/** Back arrow for top bars; mirrors itself in right-to-left languages. */
@Composable
fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
    }
}

/** Top bar in the app's colours. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClearTopBar(
    title: String,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
) {
    val c = clearColors
    TopAppBar(
        title = { Text(title, modifier = Modifier.semantics { heading() }) },
        navigationIcon = navigationIcon,
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = c.page,
            scrolledContainerColor = c.page,
            titleContentColor = c.heading,
            navigationIconContentColor = c.heading,
            actionIconContentColor = c.heading,
        ),
    )
}

/** A screen that Task 8b fills in; for now only its title and a back arrow. */
@Composable
fun Placeholder(@StringRes title: Int, onBack: () -> Unit) {
    Scaffold(
        containerColor = clearColors.page,
        topBar = { ClearTopBar(stringResource(title), navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Text(stringResource(R.string.placeholder_text), color = clearColors.body)
        }
    }
}

/** Stand-in for the Sub view of Task 8b: shows the name and leads to the form. */
@Composable
fun DetailPlaceholder(subId: Long, onBack: () -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    val name by produceState<String?>(null, subId) {
        value = SubsRepository(SubsDb.shared(context)).sub(subId)?.name
    }
    Scaffold(
        containerColor = clearColors.page,
        topBar = {
            ClearTopBar(
                title = name.orEmpty(),
                navigationIcon = { BackButton(onBack) },
                actions = {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.edit))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Text(stringResource(R.string.placeholder_text), color = clearColors.body)
        }
    }
}

/** Rounded top on the first and bottom on the last row of a group, so the rows read as one card. */
fun groupShape(index: Int, size: Int): Shape {
    val r = 16.dp
    return RoundedCornerShape(
        topStart = if (index == 0) r else 0.dp,
        topEnd = if (index == 0) r else 0.dp,
        bottomStart = if (index == size - 1) r else 0.dp,
        bottomEnd = if (index == size - 1) r else 0.dp,
    )
}
