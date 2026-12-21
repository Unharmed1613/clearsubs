package eu.clearsubs.app.ui

import eu.clearsubs.app.R
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class WordingTest {
    // --- picking the variant ---

    @Test fun `abo off keeps the normal string`() {
        assertEquals(R.string.add_sub, Wording.string(R.string.add_sub, abo = false))
        assertEquals(R.plurals.sub_count, Wording.plural(R.plurals.sub_count, abo = false))
    }

    @Test fun `abo on picks the abo twin`() {
        assertEquals(R.string.add_sub_abo, Wording.string(R.string.add_sub, abo = true))
        assertEquals(R.plurals.sub_count_abo, Wording.plural(R.plurals.sub_count, abo = true))
    }

    @Test fun `a string without twin stays as it is`() {
        assertEquals(R.string.save, Wording.string(R.string.save, abo = true))
    }

    @Test fun `the switch only applies in German`() {
        assertTrue(Wording.useAbo(setting = true, locale = Locale.GERMANY))
        assertTrue(Wording.useAbo(setting = true, locale = Locale.forLanguageTag("de-AT")))
        assertFalse(Wording.useAbo(setting = true, locale = Locale.US))
        assertFalse(Wording.useAbo(setting = false, locale = Locale.GERMANY))
    }

    @Test fun `every abo resource is wired up`() {
        fun twins(cls: Class<*>) = cls.fields.filter { it.name.endsWith("_abo") }
            .associate { cls.getField(it.name.removeSuffix("_abo")).getInt(null) to it.getInt(null) }
        assertEquals(twins(R.string::class.java), Wording.strings)
        assertEquals(twins(R.plurals::class.java), Wording.plurals)
    }

    // --- the resources themselves ---

    /** name → all texts (one for a string, every item for plurals). */
    private fun texts(path: String): Map<String, List<String>> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path))
        val out = linkedMapOf<String, List<String>>()
        val root = doc.documentElement
        for (i in 0 until root.childNodes.length) {
            val e = root.childNodes.item(i) as? Element ?: continue
            when (e.tagName) {
                "string" -> out[e.getAttribute("name")] = listOf(e.textContent)
                "plurals" -> out[e.getAttribute("name")] = (0 until e.getElementsByTagName("item").length)
                    .map { e.getElementsByTagName("item").item(it).textContent }
            }
        }
        return out
    }

    private val de = texts("src/main/res/values-de/strings.xml")
    private val en = texts("src/main/res/values/strings.xml")
    private val sayingSub = Regex("""\bSubs?\b""")

    /** The switch itself must name both words. */
    private val exempt = setOf("settings_abo_wording", "settings_abo_wording_hint")

    @Test fun `every German text that says Sub has an Abo twin without Sub`() {
        for ((name, values) in de) {
            if (name.endsWith("_abo") || name in exempt || values.none { sayingSub.containsMatchIn(it) }) continue
            val twin = de["${name}_abo"]
            assertTrue("$name has no _abo twin", twin != null)
            twin!!.forEach {
                assertFalse("${name}_abo still says Sub: $it", sayingSub.containsMatchIn(it))
                assertTrue("${name}_abo does not say Abo: $it", it.contains("Abo"))
            }
        }
    }

    @Test fun `English twins equal the normal English text`() {
        for (name in de.keys.filter { it.endsWith("_abo") }) {
            assertEquals(name, en[name.removeSuffix("_abo")], en[name])
        }
        assertEquals(de.keys.filter { it.endsWith("_abo") }.toSet(), en.keys.filter { it.endsWith("_abo") }.toSet())
    }

    @Test fun `German never makes Sub neuter`() {
        val neuter = Regex("""(?i)\b(das|ein|neues|eigenes|dieses|jedes|keines|seines|ihres)\s+Sub\b|\bSub,\s+das\b""")
        for ((name, values) in de) values.forEach { assertFalse("$name: $it", neuter.containsMatchIn(it)) }
    }

    @Test fun `owner's exact German texts`() {
        for (n in listOf("empty_button", "templates_title", "edit_title_new")) assertEquals(listOf("Sub anlegen"), de[n])
        assertEquals(listOf("Ohne Vorlage"), de["own_sub"])
        assertEquals(listOf("Keine Vorlage gefunden. Weiter ohne Vorlage."), de["templates_no_match"])
        assertEquals(
            listOf("Frist unbekannt. Am besten gleich kündigen, die Bestätigung oder dein Kundenkonto zeigt dann das Enddatum."),
            de["detail_notice_unknown"],
        )
        assertEquals(listOf("Sub nicht vorhanden."), de["detail_missing"])
        assertEquals(listOf("Sub und alle Preise werden endgültig entfernt. Das lässt sich nicht rückgängig machen."), de["delete_text"])
        assertEquals(listOf("Keine Subs in dieser Kategorie."), de["category_delete_empty"])
    }
}
