package eu.clearsubs.app.ui

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import eu.clearsubs.app.R
import java.util.Locale

/**
 * German users may see "Abo" instead of "Sub" (ADR 0001 addendum). Every text that says Sub has an
 * explicit `_abo` twin; in English the twin equals the normal text. Code and data still say Sub.
 */
object Wording {
    /** Normal string → its Abo twin. */
    val strings: Map<Int, Int> = mapOf(
        R.string.section_subs to R.string.section_subs_abo,
        R.string.add_sub to R.string.add_sub_abo,
        R.string.empty_button to R.string.empty_button_abo,
        R.string.templates_title to R.string.templates_title_abo,
        R.string.edit_title_new to R.string.edit_title_new_abo,
        R.string.edit_title_edit to R.string.edit_title_edit_abo,
        R.string.detail_missing to R.string.detail_missing_abo,
        R.string.delete_text to R.string.delete_text_abo,
        R.string.archive_empty to R.string.archive_empty_abo,
        R.string.export_csv_hint to R.string.export_csv_hint_abo,
        R.string.categories_hint to R.string.categories_hint_abo,
        R.string.category_delete_empty to R.string.category_delete_empty_abo,
    )

    /** Normal plurals → their Abo twin. */
    val plurals: Map<Int, Int> = mapOf(
        R.plurals.import_question to R.plurals.import_question_abo,
        R.plurals.import_done to R.plurals.import_done_abo,
        R.plurals.category_delete_text to R.plurals.category_delete_text_abo,
        R.plurals.sub_count to R.plurals.sub_count_abo,
    )

    @StringRes
    fun string(@StringRes id: Int, abo: Boolean): Int = if (abo) strings[id] ?: id else id

    @PluralsRes
    fun plural(@PluralsRes id: Int, abo: Boolean): Int = if (abo) plurals[id] ?: id else id

    /** The setting only counts where the app speaks German; English always says Sub. */
    fun useAbo(setting: Boolean, locale: Locale): Boolean = setting && locale.language == "de"
}

/** True while texts say "Abo" instead of "Sub"; provided by MainActivity. */
val LocalUseAbo = compositionLocalOf { false }

/** [stringResource] for a text that says Sub, in the wording the user chose. */
@Composable
fun subString(@StringRes id: Int, vararg args: Any): String = stringResource(Wording.string(id, LocalUseAbo.current), *args)

/** [pluralStringResource] for a text that says Sub, in the wording the user chose. */
@Composable
fun subPlural(@PluralsRes id: Int, count: Int, vararg args: Any): String =
    pluralStringResource(Wording.plural(id, LocalUseAbo.current), count, *args)
