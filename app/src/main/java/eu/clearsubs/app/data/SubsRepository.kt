package eu.clearsubs.app.data

import androidx.room.withTransaction
import eu.clearsubs.app.core.PricePoint
import eu.clearsubs.app.core.Share
import eu.clearsubs.app.core.nextCharge
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/** A category; a standard one has a [key] (name from resources), a custom one a [name]. */
data class Category(val id: Long, val key: String?, val name: String?, val hidden: Boolean) {
    val isStandard get() = key != null
}

/** Everything the UI, the reminders and the export read and write; entities stay inside `data`. */
class SubsRepository(private val db: SubsDb) {
    private val dao = db.dao()

    val subs: Flow<List<Sub>> = combine(dao.observeSubs(), dao.observePrices()) { subs, prices ->
        assemble(subs, prices)
    }

    val categories: Flow<List<Category>> = dao.observeCategories().map { list -> list.map { it.toDomain() } }

    suspend fun allSubs(): List<Sub> = assemble(dao.allSubs(), dao.allPrices())

    /** Subs and categories of one moment: no save can slip in between the two reads. */
    suspend fun snapshot(): Pair<List<Sub>, List<Category>> = db.withTransaction {
        allSubs() to dao.allCategories().map { it.toDomain() }
    }

    suspend fun sub(id: Long): Sub? = dao.sub(id)?.let { it.toDomain(dao.pricesOf(id)) }

    /**
     * Inserts a new Sub (id 0) with its prices and returns its id, or updates the fields of an existing
     * one. Prices of an existing Sub are not touched here; use [changePrice].
     */
    suspend fun save(sub: Sub): Long = db.withTransaction {
        if (sub.id == 0L) {
            val id = dao.insertSub(sub.toEntity())
            dao.insertPrices(sub.prices.map { PriceEntity(subId = id, amount = it.amount, validFrom = it.validFrom) })
            id
        } else {
            dao.updateSub(sub.toEntity())
            sub.id
        }
    }

    /**
     * The new price counts from the next Charge after [today] (ADR 0006); old prices stay.
     * Without a known Charge it counts from [today]. A price already starting on that day is replaced.
     * Returns the day the new price starts.
     */
    suspend fun changePrice(subId: Long, newAmount: BigDecimal, today: LocalDate): LocalDate = db.withTransaction {
        val sub = checkNotNull(dao.sub(subId)) { "No Sub $subId" }
        val validFrom = sub.chargeAnchor?.let { nextCharge(it, sub.interval, today) } ?: today
        dao.deletePriceFrom(subId, validFrom)
        dao.insertPrice(PriceEntity(subId = subId, amount = newAmount, validFrom = validFrom))
        validFrom
    }

    suspend fun delete(id: Long) = dao.deleteSub(id)

    suspend fun archive(id: Long, today: LocalDate) = dao.setArchivedAt(listOf(id), today)

    suspend fun restore(id: Long) = dao.setArchivedAt(listOf(id), null)

    /** Records a Cancellation; [endsOn] is the day the Sub ends. */
    suspend fun cancel(id: Long, cancelledOn: LocalDate, endsOn: LocalDate) = update(id) {
        it.copy(cancelledOn = cancelledOn, endsOn = endsOn, confirmedOn = null)
    }

    suspend fun confirmCancellation(id: Long, confirmedOn: LocalDate) = update(id) { it.copy(confirmedOn = confirmedOn) }

    suspend fun undoCancellation(id: Long) = update(id) { it.copy(cancelledOn = null, endsOn = null, confirmedOn = null) }

    /**
     * Archives, as of [today], every Sub whose Cancellation ended before today and every trial that
     * ends and whose last day is before today. Returns how many were archived.
     */
    suspend fun autoArchive(today: LocalDate): Int = db.withTransaction {
        val ids = dao.allSubs()
            .filter { shouldAutoArchive(it.archivedAt, it.endsOn, it.trialEnd, it.trialOutcome, today) }
            .map { it.id }
        if (ids.isNotEmpty()) dao.setArchivedAt(ids, today)
        ids.size
    }

    suspend fun ensureStandardCategories() {
        StandardCategories.keys.forEach { dao.insertCategoryIfAbsent(CategoryEntity(key = it)) }
    }

    suspend fun addCategory(name: String): Long = dao.insertCategory(CategoryEntity(name = name.trim()))

    suspend fun renameCategory(id: Long, name: String) {
        val c = dao.allCategories().first { it.id == id }
        require(c.key == null) { "Standard categories cannot be renamed" }
        dao.updateCategory(c.copy(name = name.trim()))
    }

    suspend fun setCategoryHidden(id: Long, hidden: Boolean) {
        dao.updateCategory(dao.allCategories().first { it.id == id }.copy(hidden = hidden))
    }

    /** Deletes a custom category; its Subs move to "other". Standard categories cannot be deleted. */
    suspend fun deleteCategory(id: Long) = db.withTransaction {
        val c = dao.allCategories().first { it.id == id }
        require(c.key == null) { "Standard categories cannot be deleted" }
        ensureStandardCategories()
        dao.moveSubs(id, checkNotNull(dao.categoryIdByKey(StandardCategories.OTHER)))
        dao.deleteCategory(id)
    }

    private suspend fun update(id: Long, change: (SubEntity) -> SubEntity) {
        dao.updateSub(change(checkNotNull(dao.sub(id)) { "No Sub $id" }))
    }

    private fun assemble(subs: List<SubEntity>, prices: List<PriceEntity>): List<Sub> {
        val byOwner = prices.groupBy { it.subId }
        return subs.map { it.toDomain(byOwner[it.id].orEmpty()) }
    }
}

internal fun CategoryEntity.toDomain() = Category(id, key, name, hidden)

internal fun SubEntity.toDomain(prices: List<PriceEntity>) = Sub(
    id = id,
    name = name,
    categoryId = categoryId,
    interval = interval,
    chargeAnchor = chargeAnchor,
    prices = prices.map { PricePoint(it.amount, it.validFrom) }.sortedBy { it.validFrom },
    start = start,
    term = term,
    noticePeriod = noticePeriod,
    renewalPeriod = renewalPeriod,
    trialEnd = trialEnd,
    trialOutcome = trialOutcome,
    share = shareFrom(shareKind, shareValue),
    paymentMethod = paymentMethod,
    customerNumber = customerNumber,
    contractNumber = contractNumber,
    plan = plan,
    link = link,
    note = note,
    cancelReminder = ReminderSetting(cancelReminderEnabled, cancelReminderDays),
    chargeReminder = ReminderSetting(chargeReminderEnabled, chargeReminderDays),
    trialReminder = ReminderSetting(trialReminderEnabled, trialReminderDays),
    cancelledOn = cancelledOn,
    endsOn = endsOn,
    confirmedOn = confirmedOn,
    archivedAt = archivedAt,
)

internal fun Sub.toEntity() = SubEntity(
    id = id,
    name = name,
    categoryId = categoryId,
    interval = interval,
    chargeAnchor = chargeAnchor,
    start = start,
    term = term,
    noticePeriod = noticePeriod,
    renewalPeriod = renewalPeriod,
    trialEnd = trialEnd,
    trialOutcome = trialOutcome,
    shareKind = shareKind(share),
    shareValue = shareValue(share),
    paymentMethod = paymentMethod,
    customerNumber = customerNumber,
    contractNumber = contractNumber,
    plan = plan,
    link = link,
    note = note,
    cancelReminderEnabled = cancelReminder.enabled,
    cancelReminderDays = cancelReminder.daysBefore,
    chargeReminderEnabled = chargeReminder.enabled,
    chargeReminderDays = chargeReminder.daysBefore,
    trialReminderEnabled = trialReminder.enabled,
    trialReminderDays = trialReminder.daysBefore,
    cancelledOn = cancelledOn,
    endsOn = endsOn,
    confirmedOn = confirmedOn,
    archivedAt = archivedAt,
)

internal fun shareKind(share: Share) = when (share) {
    Share.Full -> "full"
    is Share.Amount -> "amount"
    is Share.SplitBy -> "split"
}

internal fun shareValue(share: Share): String? = when (share) {
    Share.Full -> null
    is Share.Amount -> share.value.toPlainString()
    is Share.SplitBy -> share.people.toString()
}

internal fun shareFrom(kind: String, value: String?): Share = when (kind) {
    "amount" -> Share.Amount(BigDecimal(checkNotNull(value)))
    "split" -> Share.SplitBy(checkNotNull(value).toInt())
    else -> Share.Full
}
