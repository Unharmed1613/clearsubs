package eu.clearsubs.app.ui.templates

import eu.clearsubs.app.core.Span
import eu.clearsubs.app.core.SpanUnit
import eu.clearsubs.app.data.GeneralTemplate
import eu.clearsubs.app.data.ServiceTemplate
import eu.clearsubs.app.data.TemplateInterval
import eu.clearsubs.app.data.Templates
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplateGroupsTest {
    private val monthly = TemplateInterval(1, SpanUnit.MONTHS)
    private val templates = Templates(
        templates = listOf(
            GeneralTemplate("template_electricity", "energy", monthly),
            GeneralTemplate("template_mobile_contract", "mobile_internet", monthly),
            GeneralTemplate("template_unknown", "other", monthly),
        ),
        services = listOf(
            ServiceTemplate("Spotify", "music_audiobooks", monthly),
            ServiceTemplate("Netflix", "streaming", monthly),
            ServiceTemplate("Disney+", "streaming", TemplateInterval(1, SpanUnit.YEARS)),
            ServiceTemplate("Amazon Prime", "other", TemplateInterval(1, SpanUnit.YEARS)),
        ),
    )
    private val names = mapOf("template_electricity" to "Strom", "template_mobile_contract" to "Handyvertrag")

    private fun groups(query: String = "") = templateGroups(templates, names::get, query, Locale.GERMAN)

    @Test fun generalFirstThenCategoriesInStandardOrder() {
        val g = groups()
        assertEquals(
            listOf(GroupHeader.General, GroupHeader.Category("streaming"), GroupHeader.Category("music_audiobooks"), GroupHeader.Category("other")),
            g.map { it.header },
        )
        assertEquals(listOf("Handyvertrag", "Strom"), g[0].items.map { it.name })
        assertEquals(listOf("Disney+", "Netflix"), g[1].items.map { it.name })
    }

    @Test fun generalTemplateWithoutNameIsLeftOut() =
        assertTrue(groups()[0].items.none { it.categoryKey == "other" })

    @Test fun templateCarriesCategoryAndInterval() {
        val disney = groups().flatMap { it.items }.single { it.name == "Disney+" }
        assertEquals("streaming", disney.categoryKey)
        assertEquals(Span(1, SpanUnit.YEARS), disney.interval)
    }

    @Test fun searchIgnoresCaseAndDropsEmptyGroups() {
        val g = groups("NET")
        assertEquals(listOf(GroupHeader.Category("streaming")), g.map { it.header })
        assertEquals(listOf("Netflix"), g.single().items.map { it.name })
    }

    @Test fun searchFindsTranslatedGeneralNames() =
        assertEquals(listOf("Strom"), groups("strom").flatMap { it.items }.map { it.name })

    @Test fun searchWithoutMatchIsEmpty() = assertTrue(groups("xyz").isEmpty())
}
