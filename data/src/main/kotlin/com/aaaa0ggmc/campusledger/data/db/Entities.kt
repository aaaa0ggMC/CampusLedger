package com.aaaa0ggmc.campusledger.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "ledgers")
data class LedgerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val baseCurrency: String,
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val icon: String,
    val kind: String,
)

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val currency: String,
)

/**
 * 金额以最小单位 Long 存储，币种为 ISO 字符串。
 * dedupKey 唯一索引：SQLite 对 UNIQUE 允许多个 NULL，故手工流水可重复为空。
 */
@Entity(
    tableName = "entries",
    indices = [Index(value = ["dedupKey"], unique = true)],
)
data class EntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ledgerId: Long,
    val kind: String,
    val originalMinor: Long,
    val originalCurrency: String,
    val baseMinor: Long,
    val baseCurrency: String,
    val rateSnapshot: Double,
    val categoryId: Long,
    val accountId: Long?,
    val merchant: String,
    val note: String,
    val epochMillis: Long,
    val source: String,
    val status: String,
    val dedupKey: String?,
    val subscriptionId: Long?,
    val deleted: Boolean,
    val revision: Int,
) {
    fun toHistoryRow(archivedAtMillis: Long) = EntryHistoryEntity(
        entryId = id,
        ledgerId = ledgerId,
        kind = kind,
        originalMinor = originalMinor,
        originalCurrency = originalCurrency,
        baseMinor = baseMinor,
        baseCurrency = baseCurrency,
        rateSnapshot = rateSnapshot,
        categoryId = categoryId,
        accountId = accountId,
        merchant = merchant,
        note = note,
        epochMillis = epochMillis,
        source = source,
        status = status,
        dedupKey = dedupKey,
        subscriptionId = subscriptionId,
        deleted = deleted,
        revision = revision,
        archivedAtMillis = archivedAtMillis,
    )
}

/** update 时把被替换的旧版本整行写入此表。 */
@Entity(
    tableName = "entry_history",
    indices = [Index(value = ["entryId"])],
)
data class EntryHistoryEntity(
    @PrimaryKey(autoGenerate = true) val historyId: Long = 0,
    val entryId: Long,
    val ledgerId: Long,
    val kind: String,
    val originalMinor: Long,
    val originalCurrency: String,
    val baseMinor: Long,
    val baseCurrency: String,
    val rateSnapshot: Double,
    val categoryId: Long,
    val accountId: Long?,
    val merchant: String,
    val note: String,
    val epochMillis: Long,
    val source: String,
    val status: String,
    val dedupKey: String?,
    val subscriptionId: Long?,
    val deleted: Boolean,
    val revision: Int,
    val archivedAtMillis: Long,
)

@Entity(tableName = "subscriptions")
data class SubscriptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ledgerId: Long,
    val name: String,
    val amountMinor: Long,
    val currency: String,
    val categoryId: Long,
    val accountId: Long?,
    val period: String,
    val everyN: Int,
    val nextDueEpochDay: Long,
    val anchorDayOfMonth: Int,
    val active: Boolean,
)

@Entity(
    tableName = "exchange_rates",
    primaryKeys = ["fromCurrency", "toCurrency"],
)
data class ExchangeRateEntity(
    val fromCurrency: String,
    val toCurrency: String,
    val rate: Double,
    val fetchedAtMillis: Long,
    val manual: Boolean,
)

@Entity(tableName = "meta")
data class MetaEntity(
    @PrimaryKey val key: String,
    val value: String?,
)
