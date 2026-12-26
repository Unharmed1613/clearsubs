package eu.clearsubs.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import eu.clearsubs.app.R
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

/**
 * Ends a list above the navigation bar, so no rows scroll behind its three buttons. [padding] is
 * the Scaffold's; the inset counts as consumed, so a following imePadding does not add it again.
 */
fun Modifier.aboveNavigationBar(padding: PaddingValues): Modifier {
    val bottom = PaddingValues(bottom = padding.calculateBottomPadding())
    return padding(bottom).consumeWindowInsets(bottom)
}
