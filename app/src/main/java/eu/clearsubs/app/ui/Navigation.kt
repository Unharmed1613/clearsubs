package eu.clearsubs.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import eu.clearsubs.app.cloud.CloudBackup
import eu.clearsubs.app.cloud.CloudConfig
import eu.clearsubs.app.cloud.signInOutcome
import eu.clearsubs.app.core.Span
import eu.clearsubs.app.core.SpanUnit
import eu.clearsubs.app.info.InfoScreen
import eu.clearsubs.app.info.ThisApp
import eu.clearsubs.app.ui.archive.ArchiveScreen
import eu.clearsubs.app.ui.cloud.CloudScreen
import eu.clearsubs.app.ui.detail.DetailScreen
import eu.clearsubs.app.ui.edit.EditScreen
import eu.clearsubs.app.ui.home.HomeMenuItem
import eu.clearsubs.app.ui.home.HomeScreen
import eu.clearsubs.app.ui.settings.CategoriesScreen
import eu.clearsubs.app.ui.settings.SettingsAction
import eu.clearsubs.app.ui.settings.SettingsScreen
import eu.clearsubs.app.ui.templates.TemplatesScreen
import kotlinx.serialization.Serializable

/** The screens of the app. */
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

    /** View of one Sub, also of an archived one. */
    @Serializable data class Detail(val subId: Long) : Route

    @Serializable data object Archive : Route

    /**
     * Settings. [action] "EXPORT" or "IMPORT" (a [SettingsAction] name) opens that file dialog
     * right away, when reached from the home menu.
     */
    @Serializable data class Settings(val action: String? = null) : Route {
        fun settingsAction(): SettingsAction? = SettingsAction.entries.firstOrNull { it.name == action }
    }

    @Serializable data object Categories : Route

    @Serializable data object CloudBackup : Route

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
            // Everything above the list is replaced; no singleTop, which would keep a Detail
            // of another Sub (same destination, other arguments) on screen.
            navController.navigate(Route.Detail(openSubId)) {
                popUpTo<Route.Home>()
            }
            onOpenSubHandled()
        }
    }
    // Back from the browser: the screen shows how the sign-in ended.
    val signedIn by signInOutcome.collectAsStateWithLifecycle()
    LaunchedEffect(signedIn) {
        if (signedIn != null) navController.navigate(Route.CloudBackup) { launchSingleTop = true }
    }
    val openCloudBackup: () -> Unit = { navController.navigate(Route.CloudBackup) { launchSingleTop = true } }
    val back: () -> Unit = { navController.popBackStack() }
    NavHost(navController = navController, startDestination = Route.Home) {
        composable<Route.Home> {
            HomeScreen(
                onAdd = { navController.navigate(Route.Templates) },
                onOpenSub = { navController.navigate(Route.Detail(it)) },
                onCloudBackup = openCloudBackup,
                onMenu = { item ->
                    navController.navigate(
                        when (item) {
                            HomeMenuItem.ARCHIVE -> Route.Archive
                            HomeMenuItem.CATEGORIES -> Route.Categories
                            // Export and Import open their file dialog on top of the settings,
                            // which then show the result and hold the other file actions.
                            HomeMenuItem.EXPORT -> Route.Settings(SettingsAction.EXPORT.name)
                            HomeMenuItem.IMPORT -> Route.Settings(SettingsAction.IMPORT.name)
                            HomeMenuItem.SETTINGS -> Route.Settings()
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
            DetailScreen(
                subId = route.subId,
                onBack = back,
                onEdit = { navController.navigate(Route.Edit(subId = route.subId)) },
            )
        }
        composable<Route.Archive> {
            ArchiveScreen(onBack = back, onOpenSub = { navController.navigate(Route.Detail(it)) })
        }
        composable<Route.Settings> { entry ->
            SettingsScreen(
                initialAction = entry.toRoute<Route.Settings>().settingsAction(),
                onBack = back,
                onCategories = { navController.navigate(Route.Categories) },
                onCloudBackup = openCloudBackup.takeIf { CloudConfig.REGISTERED.services.isNotEmpty() || CloudBackup.instance != null },
            )
        }
        composable<Route.CloudBackup> { CloudScreen(onBack = back) }
        composable<Route.Categories> { CategoriesScreen(onBack = back) }
        composable<Route.Info> { InfoScreen(ThisApp, onBack = back) }
    }
}
