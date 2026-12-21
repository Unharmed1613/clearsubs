package eu.clearsubs.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteDatabase
import eu.clearsubs.app.core.Share
import eu.clearsubs.app.core.Span
import eu.clearsubs.app.core.SpanUnit
import eu.clearsubs.app.core.TrialOutcome
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** Keys of the 12 standard categories; names come from string resources `category_<key>`. */
object StandardCategories {
    const val OTHER = "other"
    val keys = listOf(
        "streaming", "music_audiobooks", "software_cloud", "gaming", "news_reading", "mobile_internet",
        "energy", "insurance", "fitness_health", "membership", "finance", OTHER,
    )
}

/** A standard category has a [key] and no [name]; a custom one has a free-text [name] and no key. */
@Entity(tableName = "categories", indices = [Index("key", unique = true)])
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String? = null,
    val name: String? = null,
    val hidden: Boolean = false,
)

@Entity(
    tableName = "subs",
    foreignKeys = [ForeignKey(CategoryEntity::class, ["id"], ["categoryId"])],
    indices = [Index("categoryId")],
)
data class SubEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val categoryId: Long,
    val interval: Span,
    val chargeAnchor: LocalDate?,
    val start: LocalDate?,
    val term: Span?,
    val noticePeriod: Span?,
    val renewalPeriod: Span,
    val trialEnd: LocalDate?,
    val trialOutcome: TrialOutcome?,
    /** "full", "amount" (value = amount) or "split" (value = people). */
    val shareKind: String,
    val shareValue: String?,
    val paymentMethod: String?,
    val customerNumber: String?,
    val contractNumber: String?,
    val plan: String?,
    val link: String?,
    val note: String?,
    val cancelReminderEnabled: Boolean,
    val cancelReminderDays: Int,
    val chargeReminderEnabled: Boolean,
    val chargeReminderDays: Int,
    val trialReminderEnabled: Boolean,
    val trialReminderDays: Int,
    val cancelledOn: LocalDate?,
    val endsOn: LocalDate?,
    val confirmedOn: LocalDate?,
    val archivedAt: LocalDate?,
)

@Entity(
    tableName = "prices",
    foreignKeys = [ForeignKey(SubEntity::class, ["id"], ["subId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("subId", "validFrom", unique = true)],
)
data class PriceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subId: Long,
    val amount: BigDecimal,
    val validFrom: LocalDate,
)

class Converters {
    @TypeConverter fun dateToString(date: LocalDate?): String? = date?.toString()
    @TypeConverter fun stringToDate(text: String?): LocalDate? = text?.let(LocalDate::parse)
    @TypeConverter fun decimalToString(value: BigDecimal?): String? = value?.toPlainString()
    @TypeConverter fun stringToDecimal(text: String?): BigDecimal? = text?.let(::BigDecimal)

    /** Stored as "3:MONTHS". */
    @TypeConverter fun spanToString(span: Span?): String? = span?.let { "${it.amount}:${it.unit.name}" }
    @TypeConverter fun stringToSpan(text: String?): Span? = text?.let {
        val (amount, unit) = it.split(':')
        Span(amount.toInt(), SpanUnit.valueOf(unit))
    }
}

@Dao
interface SubsDao {
    @Query("SELECT * FROM subs") fun observeSubs(): Flow<List<SubEntity>>
    @Query("SELECT * FROM prices") fun observePrices(): Flow<List<PriceEntity>>
    @Query("SELECT * FROM categories ORDER BY id") fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM subs") suspend fun allSubs(): List<SubEntity>
    @Query("SELECT * FROM prices") suspend fun allPrices(): List<PriceEntity>
    @Query("SELECT * FROM categories ORDER BY id") suspend fun allCategories(): List<CategoryEntity>
    @Query("SELECT * FROM subs WHERE id = :id") suspend fun sub(id: Long): SubEntity?
    @Query("SELECT * FROM prices WHERE subId = :subId") suspend fun pricesOf(subId: Long): List<PriceEntity>
    @Query("SELECT id FROM categories WHERE `key` = :key") suspend fun categoryIdByKey(key: String): Long?

    @Insert suspend fun insertSub(sub: SubEntity): Long
    @Update suspend fun updateSub(sub: SubEntity)
    @Query("DELETE FROM subs WHERE id = :id") suspend fun deleteSub(id: Long)

    @Insert suspend fun insertPrice(price: PriceEntity): Long
    @Insert suspend fun insertPrices(prices: List<PriceEntity>)
    @Query("DELETE FROM prices WHERE subId = :subId") suspend fun deletePricesOf(subId: Long)
    @Query("DELETE FROM prices WHERE subId = :subId AND validFrom = :validFrom")
    suspend fun deletePriceFrom(subId: Long, validFrom: LocalDate)

    @Insert suspend fun insertCategory(category: CategoryEntity): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertCategoryIfAbsent(category: CategoryEntity): Long
    @Update suspend fun updateCategory(category: CategoryEntity)
    @Query("DELETE FROM categories WHERE id = :id") suspend fun deleteCategory(id: Long)
    @Query("UPDATE subs SET categoryId = :to WHERE categoryId = :from")
    suspend fun moveSubs(from: Long, to: Long)

    @Query("UPDATE subs SET archivedAt = :date WHERE id IN (:ids)")
    suspend fun setArchivedAt(ids: List<Long>, date: LocalDate?)

    /** For a full import (Task 5): remove everything, subs' prices go with them. */
    @Query("DELETE FROM subs") suspend fun deleteAllSubs()
    @Query("DELETE FROM categories") suspend fun deleteAllCategories()
}

@Database(entities = [SubEntity::class, PriceEntity::class, CategoryEntity::class], version = 1, exportSchema = false)
@TypeConverters(Converters::class)
abstract class SubsDb : RoomDatabase() {
    abstract fun dao(): SubsDao

    companion object {
        @Volatile private var instance: SubsDb? = null

        /** The one database of the process; UI and reminders share it so Room flows see every write. */
        fun shared(context: Context): SubsDb =
            instance ?: synchronized(this) { instance ?: create(context).also { instance = it } }

        fun create(context: Context): SubsDb =
            Room.databaseBuilder(context.applicationContext, SubsDb::class.java, "subs.db")
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        StandardCategories.keys.forEach {
                            db.execSQL("INSERT OR IGNORE INTO categories (`key`, hidden) VALUES (?, 0)", arrayOf(it))
                        }
                    }
                })
                .build()
    }
}
