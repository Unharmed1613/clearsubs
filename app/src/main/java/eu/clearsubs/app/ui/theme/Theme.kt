package eu.clearsubs.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle

/** The names the screens use for the roles of the shared scheme "Ruhig" (ClearScheme.kt). */
data class ClearColors(
    /** Page background. */
    val page: Color,
    /** Cards, lists, form. */
    val raised: Color,
    /** Totals block, dividers, switch track. */
    val soft: Color,
    /** "Cancel soon" section and notes: only slightly tinted. */
    val tint: Color,
    /** (+) and main buttons. */
    val action: Color,
    /** Text on [action]. */
    val onAction: Color,
    /** Names, amounts, headings. */
    val heading: Color,
    /** Dates and additional details. */
    val body: Color,
    /** Days until a deadline, links. */
    val mark: Color,
    /** Deadline in less than 7 days, errors. */
    val error: Color,
)

private fun ColorScheme.toClearColors() = ClearColors(
    page = background, raised = surfaceContainer, soft = surfaceContainerHighest, tint = primaryContainer,
    action = primary, onAction = onPrimary, heading = onSurface, body = onSurfaceVariant,
    mark = tertiary, error = error,
)

private val Light = ClearLight.toClearColors()
private val Dark = ClearDark.toClearColors()

val LocalClearColors = staticCompositionLocalOf { Light }

/** Shortcut to the current [ClearColors]. */
val clearColors: ClearColors
    @Composable @ReadOnlyComposable get() = LocalClearColors.current

/** Equal-width digits, so amounts line up in columns. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

/** Light or dark after the phone; system font like clearsum. */
@Composable
fun ClearSubsTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalClearColors provides if (darkTheme) Dark else Light) {
        MaterialTheme(colorScheme = if (darkTheme) ClearDark else ClearLight, content = content)
    }
}
