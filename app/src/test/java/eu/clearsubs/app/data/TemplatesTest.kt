package eu.clearsubs.app.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplatesTest {
    private val templates = Templates.parse(File("src/main/assets/templates.json").inputStream())
    private val strings = File("src/main/res/values/strings.xml").readText()
    private val stringsDe = File("src/main/res/values-de/strings.xml").readText()

    @Test fun `has the 11 general templates and the listed services`() {
        assertEquals(11, templates.templates.size)
        // The spec text says 52, but the list it gives names 48 services.
        assertEquals(48, templates.services.size)
    }

    @Test fun `every category key is a standard category`() {
        val keys = StandardCategories.keys.toSet()
        assertEquals(12, keys.size)
        assertTrue(templates.templates.all { it.category in keys })
        assertTrue(templates.services.all { it.category in keys })
    }

    @Test fun `names are unique`() {
        val names = templates.services.map { it.name } + templates.templates.map { it.key }
        assertEquals(names.size, names.toSet().size)
        assertEquals(templates.services.size, templates.services.map { it.name.lowercase() }.toSet().size)
    }

    @Test fun `intervals are positive`() {
        val all = templates.templates.map { it.interval } + templates.services.map { it.interval }
        assertTrue(all.all { it.amount > 0 })
    }

    @Test fun `every template key and category has English and German strings`() {
        val names = templates.templates.map { it.key } + StandardCategories.keys.map { "category_$it" }
        for (n in names) {
            assertTrue("en $n", strings.contains("name=\"$n\""))
            assertTrue("de $n", stringsDe.contains("name=\"$n\""))
        }
    }
}
