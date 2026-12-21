package eu.clearsubs.app.ui

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CardMembership
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import eu.clearsubs.app.R
import eu.clearsubs.app.data.Category
import eu.clearsubs.app.data.StandardCategories

/** Name resources of the standard categories, by key (explicit, so resource shrinking keeps them). */
private val categoryNames: Map<String, Int> = mapOf(
    "streaming" to R.string.category_streaming,
    "music_audiobooks" to R.string.category_music_audiobooks,
    "software_cloud" to R.string.category_software_cloud,
    "gaming" to R.string.category_gaming,
    "news_reading" to R.string.category_news_reading,
    "mobile_internet" to R.string.category_mobile_internet,
    "energy" to R.string.category_energy,
    "insurance" to R.string.category_insurance,
    "fitness_health" to R.string.category_fitness_health,
    "membership" to R.string.category_membership,
    "finance" to R.string.category_finance,
    StandardCategories.OTHER to R.string.category_other,
)

/** Material Symbols per standard category; custom categories get a label. No logos (ADR 0005). */
private val categoryIcons: Map<String, ImageVector> = mapOf(
    "streaming" to Icons.Outlined.LiveTv,
    "music_audiobooks" to Icons.Outlined.Headphones,
    "software_cloud" to Icons.Outlined.Cloud,
    "gaming" to Icons.Outlined.SportsEsports,
    "news_reading" to Icons.Outlined.Newspaper,
    "mobile_internet" to Icons.Outlined.Smartphone,
    "energy" to Icons.Outlined.Bolt,
    "insurance" to Icons.Outlined.Shield,
    "fitness_health" to Icons.Outlined.FitnessCenter,
    "membership" to Icons.Outlined.CardMembership,
    "finance" to Icons.Outlined.AccountBalance,
    StandardCategories.OTHER to Icons.Outlined.Category,
)

/** Name resource of a standard category key, or null for an unknown key. */
@StringRes
fun categoryNameRes(key: String): Int? = categoryNames[key]

@Composable
fun categoryName(category: Category?): String {
    val key = category?.key
    val res = key?.let(::categoryNameRes)
    return when {
        res != null -> stringResource(res)
        category?.name != null -> category.name
        else -> stringResource(R.string.category_other)
    }
}

fun categoryIcon(category: Category?): ImageVector = when {
    category == null -> Icons.Outlined.Category
    category.key == null -> Icons.AutoMirrored.Outlined.Label
    else -> categoryIcons[category.key] ?: Icons.Outlined.Category
}

/** Icon for a standard category key (templates). */
fun categoryIcon(key: String): ImageVector = categoryIcons[key] ?: Icons.Outlined.Category

/** Name resources of the general templates, by key (`template_<name>` in templates.json). */
private val templateNames: Map<String, Int> = mapOf(
    "template_mobile_contract" to R.string.template_mobile_contract,
    "template_internet" to R.string.template_internet,
    "template_electricity" to R.string.template_electricity,
    "template_gas" to R.string.template_gas,
    "template_liability_insurance" to R.string.template_liability_insurance,
    "template_home_contents_insurance" to R.string.template_home_contents_insurance,
    "template_car_insurance" to R.string.template_car_insurance,
    "template_gym" to R.string.template_gym,
    "template_newspaper" to R.string.template_newspaper,
    "template_magazine" to R.string.template_magazine,
    "template_club" to R.string.template_club,
)

@StringRes
fun templateNameRes(key: String): Int? = templateNames[key]
