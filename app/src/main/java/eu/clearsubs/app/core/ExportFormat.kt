package eu.clearsubs.app.core

import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.util.Currency
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * The export file (also used for backup and import), documented in docs/export-format.md (ADR 0004).
 * Dates are ISO strings (2027-01-15), money is a plain decimal string ("9.90"), never a number,
 * so no precision is lost. Everything is a string or a simple type so other apps can read it easily.
 */
const val EXPORT_FORMAT_VERSION = 1

@Serializable
data class ExportFile(
    val formatVersion: Int = EXPORT_FORMAT_VERSION,
    val settings: ExportSettings,
    val categories: List<ExportCategory>,
    val subs: List<ExportSub>,
)

/** App settings; device state such as "notification permission asked" is not exported. */
@Serializable
data class ExportSettings(
    /** ISO 4217 code. */
    val currency: String,
    /** "HH:mm". */
    val reminderTime: String,
    val backupEnabled: Boolean,
    /** German UI says "Abo" instead of "Sub"; missing in older files, then off. */
    val useAbo: Boolean = false,
)

/** A standard category has a [key] and no [name]; a custom one has a [name] and no key. */
@Serializable
data class ExportCategory(
    val id: Long,
    val key: String? = null,
    val name: String? = null,
    val hidden: Boolean = false,
)

/** [unit] is one of DAYS, WEEKS, MONTHS, YEARS. */
@Serializable
data class ExportSpan(val amount: Int, val unit: String)

@Serializable
data class ExportPrice(val amount: String, val validFrom: String)

/** [kind] is "full", "amount" ([value] = own amount per Charge) or "split" ([value] = number of people). */
@Serializable
data class ExportShare(val kind: String = "full", val value: String? = null)

@Serializable
data class ExportReminder(val enabled: Boolean, val daysBefore: Int)

@Serializable
data class ExportSub(
    val id: Long,
    val name: String,
    val categoryId: Long,
    val interval: ExportSpan,
    val chargeAnchor: String? = null,
    val prices: List<ExportPrice>,
    val start: String? = null,
    val term: ExportSpan? = null,
    val noticePeriod: ExportSpan? = null,
    val renewalPeriod: ExportSpan,
    val trialEnd: String? = null,
    /** "PAID" or "ENDS". */
    val trialOutcome: String? = null,
    val share: ExportShare = ExportShare(),
    val paymentMethod: String? = null,
    val customerNumber: String? = null,
    val contractNumber: String? = null,
    val plan: String? = null,
    val link: String? = null,
    val note: String? = null,
    val cancelReminder: ExportReminder,
    val chargeReminder: ExportReminder,
    val trialReminder: ExportReminder,
    val cancelledOn: String? = null,
    val endsOn: String? = null,
    val confirmedOn: String? = null,
    val archivedAt: String? = null,
)

/** Outcome of reading an export file. */
sealed interface DecodeResult {
    data class Ok(val file: ExportFile) : DecodeResult

    /** The file comes from a newer version of the format than this app understands. */
    data class UnsupportedVersion(val found: Int) : DecodeResult

    data class Malformed(val message: String) : DecodeResult
}

private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    prettyPrint = true
}

fun encodeExport(file: ExportFile): String = json.encodeToString(ExportFile.serializer(), file)

/**
 * Reads [text]. The version is checked first, so a newer file whose structure changed is reported as
 * [DecodeResult.UnsupportedVersion] and not as broken. Every value is parsed and every reference checked
 * here, so a result of [DecodeResult.Ok] can be turned into data without a further failure.
 */
fun decodeExport(text: String): DecodeResult {
    val root = try {
        json.parseToJsonElement(text.removePrefix("\uFEFF"))
    } catch (e: SerializationException) {
        return DecodeResult.Malformed("Not valid JSON: ${e.message}")
    } catch (e: IllegalArgumentException) {
        return DecodeResult.Malformed("Not valid JSON: ${e.message}")
    }
    val versionField = (root as? JsonObject)?.get("formatVersion") as? JsonPrimitive
    val version = versionField?.intOrNull ?: return DecodeResult.Malformed("formatVersion is missing")
    if (version > EXPORT_FORMAT_VERSION) return DecodeResult.UnsupportedVersion(version)
    if (version < 1) return DecodeResult.Malformed("formatVersion must be 1 or higher")
    return try {
        val file = json.decodeFromJsonElement(ExportFile.serializer(), root)
        file.validate()
        DecodeResult.Ok(file)
    } catch (e: SerializationException) {
        DecodeResult.Malformed(e.message ?: "Unreadable data")
    } catch (e: IllegalArgumentException) {
        // Also covers NumberFormatException and DateTimeParseException (both subclasses or wrapped).
        DecodeResult.Malformed(e.message ?: "Invalid data")
    } catch (e: java.time.DateTimeException) {
        DecodeResult.Malformed("Invalid date: ${e.message}")
    }
}

private fun ExportFile.validate() {
    Currency.getInstance(settings.currency)
    LocalTime.parse(settings.reminderTime)
    val categoryIds = HashSet<Long>()
    val keys = HashSet<String>()
    for (c in categories) {
        require(c.id > 0) { "Category id ${c.id} must be 1 or higher" }
        require(categoryIds.add(c.id)) { "Duplicate category id ${c.id}" }
        require((c.key != null) != (c.name != null)) { "Category ${c.id} needs exactly one of key and name" }
        c.key?.let { require(keys.add(it)) { "Duplicate category key $it" } }
    }
    val subIds = HashSet<Long>()
    for (s in subs) {
        require(s.id > 0) { "Sub id ${s.id} must be 1 or higher" }
        require(subIds.add(s.id)) { "Duplicate Sub id ${s.id}" }
        require(s.categoryId in categoryIds) { "Sub ${s.id} refers to unknown category ${s.categoryId}" }
        require(s.prices.isNotEmpty()) { "Sub ${s.id} has no price" }
        val dates = HashSet<LocalDate>()
        for (p in s.prices) {
            require(p.amount().signum() >= 0) { "Negative price in Sub ${s.id}" }
            require(dates.add(p.validFromDate())) { "Sub ${s.id} has two prices valid from ${p.validFrom}" }
        }
        s.interval.checkAmount(s.id, "interval", min = 1)
        s.renewalPeriod.checkAmount(s.id, "renewalPeriod", min = 1)
        s.term?.checkAmount(s.id, "term", min = 1)
        s.noticePeriod?.checkAmount(s.id, "noticePeriod", min = 0)
        for (r in listOf(s.cancelReminder, s.chargeReminder, s.trialReminder)) {
            require(r.daysBefore >= 0) { "Sub ${s.id}: reminder days must not be negative" }
        }
        listOf(s.chargeAnchor, s.start, s.trialEnd, s.cancelledOn, s.endsOn, s.confirmedOn, s.archivedAt)
            .forEach { it?.let(LocalDate::parse) }
        s.trialOutcome?.let { TrialOutcome.valueOf(it) }
        val share = s.toShare()
        require(share !is Share.Amount || share.value.signum() >= 0) { "Sub ${s.id}: own amount must not be negative" }
    }
}

/** Parses the span and checks its amount lies in [min]..[MAX_SPAN_AMOUNT]. */
private fun ExportSpan.checkAmount(subId: Long, field: String, min: Int) {
    val span = toSpan()
    require(span.amount in min..MAX_SPAN_AMOUNT) { "Sub $subId: $field must be $min to $MAX_SPAN_AMOUNT" }
}

fun ExportSpan.toSpan() = Span(amount, SpanUnit.valueOf(unit))

fun Span.toExport() = ExportSpan(amount, unit.name)

fun ExportPrice.amount() = BigDecimal(amount)

fun ExportPrice.validFromDate(): LocalDate = LocalDate.parse(validFrom)

fun ExportSub.toShare(): Share = when (share.kind) {
    "full" -> Share.Full
    "amount" -> Share.Amount(BigDecimal(requireNotNull(share.value) { "share amount needs a value" }))
    "split" -> Share.SplitBy(requireNotNull(share.value) { "share split needs a value" }.toInt())
    else -> throw IllegalArgumentException("Unknown share kind ${share.kind}")
}
