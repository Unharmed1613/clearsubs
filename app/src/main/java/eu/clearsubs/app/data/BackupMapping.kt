package eu.clearsubs.app.data

import eu.clearsubs.app.core.ExportCategory
import eu.clearsubs.app.core.ExportFile
import eu.clearsubs.app.core.ExportPrice
import eu.clearsubs.app.core.ExportReminder
import eu.clearsubs.app.core.ExportSettings
import eu.clearsubs.app.core.ExportShare
import eu.clearsubs.app.core.ExportSub
import eu.clearsubs.app.core.PricePoint
import eu.clearsubs.app.core.Span
import eu.clearsubs.app.core.TrialOutcome
import eu.clearsubs.app.core.amount
import eu.clearsubs.app.core.toExport
import eu.clearsubs.app.core.toShare
import eu.clearsubs.app.core.toSpan
import eu.clearsubs.app.core.validFromDate
import java.time.LocalDate

/** Settings that travel with an export: the device-only "notification permission asked" is left out. */
internal fun buildExport(subs: List<Sub>, categories: List<Category>, settings: ExportSettings) = ExportFile(
    settings = settings,
    categories = categories.sortedBy { it.id }.map { ExportCategory(it.id, it.key, it.name, it.hidden) },
    subs = subs.sortedBy { it.id }.map { it.toExport() },
)

internal fun Sub.toExport() = ExportSub(
    id = id,
    name = name,
    categoryId = categoryId,
    interval = interval.toExport(),
    chargeAnchor = chargeAnchor?.toString(),
    prices = prices.sortedBy { it.validFrom }.map { ExportPrice(it.amount.toPlainString(), it.validFrom.toString()) },
    start = start?.toString(),
    term = term?.toExport(),
    noticePeriod = noticePeriod?.toExport(),
    renewalPeriod = renewalPeriod.toExport(),
    trialEnd = trialEnd?.toString(),
    trialOutcome = trialOutcome?.name,
    share = ExportShare(shareKind(share), shareValue(share)),
    paymentMethod = paymentMethod,
    customerNumber = customerNumber,
    contractNumber = contractNumber,
    plan = plan,
    link = link,
    note = note,
    cancelReminder = cancelReminder.toExport(),
    chargeReminder = chargeReminder.toExport(),
    trialReminder = trialReminder.toExport(),
    cancelledOn = cancelledOn?.toString(),
    endsOn = endsOn?.toString(),
    confirmedOn = confirmedOn?.toString(),
    archivedAt = archivedAt?.toString(),
)

private fun ReminderSetting.toExport() = ExportReminder(enabled, daysBefore)

private fun ExportReminder.toDomain() = ReminderSetting(enabled, daysBefore)

private fun String?.date(): LocalDate? = this?.let(LocalDate::parse)

/** Only for a file that [eu.clearsubs.app.core.decodeExport] accepted; ids are kept so references stay intact. */
internal fun ExportSub.toDomain() = Sub(
    id = id,
    name = name,
    categoryId = categoryId,
    interval = interval.toSpan(),
    chargeAnchor = chargeAnchor.date(),
    prices = prices.map { PricePoint(it.amount(), it.validFromDate()) }.sortedBy { it.validFrom },
    start = start.date(),
    term = term?.toSpan(),
    noticePeriod = noticePeriod?.toSpan(),
    renewalPeriod = renewalPeriod.toSpan(),
    trialEnd = trialEnd.date(),
    trialOutcome = trialOutcome?.let { TrialOutcome.valueOf(it) },
    share = toShare(),
    paymentMethod = paymentMethod,
    customerNumber = customerNumber,
    contractNumber = contractNumber,
    plan = plan,
    link = link,
    note = note,
    cancelReminder = cancelReminder.toDomain(),
    chargeReminder = chargeReminder.toDomain(),
    trialReminder = trialReminder.toDomain(),
    cancelledOn = cancelledOn.date(),
    endsOn = endsOn.date(),
    confirmedOn = confirmedOn.date(),
    archivedAt = archivedAt.date(),
)

internal fun ExportCategory.toDomain() = Category(id, key, name, hidden)
