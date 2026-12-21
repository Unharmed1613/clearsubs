package eu.clearsubs.app.data

import eu.clearsubs.app.core.Span
import eu.clearsubs.app.core.SpanUnit
import java.io.InputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Interval as stored in templates.json. */
@Serializable
data class TemplateInterval(val amount: Int, val unit: SpanUnit) {
    fun toSpan() = Span(amount, unit)
}

/** A general template; [key] names a string resource (`template_<name>`) in the app's languages. */
@Serializable
data class GeneralTemplate(val key: String, val category: String, val interval: TemplateInterval)

/** A service template; [name] is the literal, untranslated service name. */
@Serializable
data class ServiceTemplate(val name: String, val category: String, val interval: TemplateInterval)

@Serializable
data class Templates(val templates: List<GeneralTemplate>, val services: List<ServiceTemplate>) {
    companion object {
        const val ASSET_NAME = "templates.json"
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(input: InputStream): Templates =
            input.use { json.decodeFromString(serializer(), it.readBytes().decodeToString()) }
    }
}
