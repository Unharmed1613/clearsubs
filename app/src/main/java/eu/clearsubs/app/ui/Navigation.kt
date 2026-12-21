package eu.clearsubs.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import eu.clearsubs.app.R
import eu.clearsubs.app.core.Span
import eu.clearsubs.app.core.SpanUnit
import eu.clearsubs.app.ui.edit.EditScreen
import eu.clearsubs.app.ui.home.HomeMenuItem
import eu.clearsubs.app.ui.home.HomeScreen
import eu.clearsubs.app.ui.templates.TemplatesScreen
import kotlinx.serialization.Serializable

/**
 * The screens of the app. Task 8b replaces the placeholders of [Detail], [Archive], [Settings],
 * [Categories] and [Info] in [ClearSubsNavHost]; the routes themselves stay.
 */
sealed interface Route {
    @Serializable data object Home : Route

    /** Template list, opened by (+). */
    @Serializable data object Templates : Route

    /**
     * Form. [subId] 0 = new Sub, optionally prefilled from a Template with [name], [categoryKey]
     * and a Billing interval of [intervalAmount] × [intervalUnit] (0 / null = none).
     */
    @Serializable data class Edit(
        val subId: Long = 0,
        val name: String? = null,
        val categoryKey: String? = null,
        val intervalAmount: Int = 0,
        val intervalUnit: String? = null,
    ) : Route {
        val isNew: Boolean get() = subId == 0L

        fun interval(): Span? = intervalUnit
            ?.let { unit -> SpanUnit.entries.firstOrNull { it.name == unit } }
            ?.takeIf { intervalAmount > 0 }
            ?.let { Span(intervalAmount, it) }

        companion object {
            fun fromTemplate(name: String, categoryKey: String, interval: Span) =
                Edit(name = name, categoryKey = categoryKey, intervalAmount = interval.amount, intervalUnit = interval.unit.name)
        }
    }

    /** View of one Sub (Task 8b). */
    @Serializable data class Detail(val subId: Long) : Route

    @Serializable data object Archive : Route

    /** Settings; Export and Import from the home menu also land here until Task 8b wires them. */
    @Serializable data object Settings : Route

    @Serializable data object Categories : Route

    /** Version and license. */
    @Serializable data object Info : Route
}

/**
 * The navigation of the app. [openSubId] is a Sub to open from a tapped Reminder
 * ([eu.clearsubs.app.MainActivity.EXTRA_SUB_ID]); [onOpenSubHandled] is called once it is shown.
 */
@Composable
fun ClearSubsNavHost(
    openSubId: Long?,
    onOpenSubHandled: () -> Unit,
    navController: NavHostController = rememberNavController(),
) {
    LaunchedEffect(openSubId) {
        if (openSubId != null) {
            navController.navigate(Route.Detail(openSubId)) {
                popUpTo<Route.Home>()
                launchSingleTop = true
            }
            onOpenSubHandled()
        }
    }
    val back: () -> Unit = { navController.popBackStack() }
    NavHost(navController = navController, startDestination = Route.Home) {
        composable<Route.Home> {
            HomeScreen(
                onAdd = { navController.navigate(Route.Templates) },
                onOpenSub = { navController.navigate(Route.Detail(it)) },
                onMenu = { item ->
                    navController.navigate(
                        when (item) {
                            HomeMenuItem.ARCHIVE -> Route.Archive
                            HomeMenuItem.CATEGORIES -> Route.Categories
                            // Task 8b: Export and Import open the file dialogs instead.
                            HomeMenuItem.EXPORT, HomeMenuItem.IMPORT, HomeMenuItem.SETTINGS -> Route.Settings
                            HomeMenuItem.INFO -> Route.Info
                        },
                    )
                },
            )
        }
        composable<Route.Templates> {
            TemplatesScreen(
                onBack = back,
                onOwnSub = { navController.navigate(Route.Edit()) },
                onTemplate = { navController.navigate(Route.Edit.fromTemplate(it.name, it.categoryKey, it.interval)) },
            )
        }
        composable<Route.Edit> { entry ->
            val route = entry.toRoute<Route.Edit>()
            EditScreen(
                route = route,
                onBack = back,
                onSaved = {
                    // A new Sub returns to the list; an edited one to where editing started.
                    if (route.isNew) navController.popBackStack(Route.Home, inclusive = false) else navController.popBackStack()
                },
            )
        }
        composable<Route.Detail> { entry ->
            val route = entry.toRoute<Route.Detail>()
            DetailPlaceholder(
                subId = route.subId,
                onBack = back,
                onEdit = { navController.navigate(Route.Edit(subId = route.subId)) },
            )
        }
        composable<Route.Archive> { Placeholder(R.string.menu_archive, back) }
        composable<Route.Settings> { Placeholder(R.string.menu_settings, back) }
        composable<Route.Categories> { Placeholder(R.string.menu_categories, back) }
        composable<Route.Info> { Placeholder(R.string.menu_info, back) }
    }
}
