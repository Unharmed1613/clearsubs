package eu.clearsubs.app.ui.templates

import eu.clearsubs.app.core.Span
import eu.clearsubs.app.data.StandardCategories
import eu.clearsubs.app.data.Templates
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/** One entry of the template list: the name shown and what it prefills. */
data class TemplateItem(val name: String, val categoryKey: String, val interval: Span)

/** A heading of the template list: the general templates, or one category of services. */
sealed interface GroupHeader {
    data object General : GroupHeader
    data class Category(val key: String) : GroupHeader
}

data class TemplateGroup(val header: GroupHeader, val items: List<TemplateItem>)

/**
 * The template list: general templates first (names resolved by [generalName]), then the
 * services grouped by category in the standard category order. Only entries whose name contains
 * [query] (ignoring case and accents) are kept; empty groups are left out. Within a group the
 * names are sorted for [locale].
 */
fun templateGroups(templates: Templates, generalName: (String) -> String?, query: String, locale: Locale): List<TemplateGroup> {
    val collator = Collator.getInstance(locale)
    val needle = query.trim().fold()
    fun matches(name: String) = needle.isEmpty() || name.fold().contains(needle)
    fun List<TemplateItem>.sorted() = filter { matches(it.name) }.sortedWith(compareBy(collator) { it.name })

    val general = templates.templates.mapNotNull { t ->
        generalName(t.key)?.let { TemplateItem(it, t.category, t.interval.toSpan()) }
    }.sorted()
    val services = templates.services.map { TemplateItem(it.name, it.category, it.interval.toSpan()) }
    val order = StandardCategories.keys
    val byCategory = services.groupBy { it.categoryKey }
        .entries
        .sortedBy { order.indexOf(it.key).let { i -> if (i < 0) order.size else i } }
        .map { (key, items) -> TemplateGroup(GroupHeader.Category(key), items.sorted()) }
    return (listOf(TemplateGroup(GroupHeader.General, general)) + byCategory).filter { it.items.isNotEmpty() }
}

/** Lower case without accents, so "disney" finds "Disney+" and "creme" finds "Crème". */
private fun String.fold(): String =
    Normalizer.normalize(lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
