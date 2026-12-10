package com.aaaa0ggmc.campusledger.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface LedgerDao {
    @Query("SELECT * FROM ledgers ORDER BY id")
    fun observeAll(): Flow<List<LedgerEntity>>

    @Query("SELECT COUNT(*) FROM ledgers")
    suspend fun count(): Int

    @Insert
    suspend fun insert(entity: LedgerEntity): Long
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY id")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories")
    suspend fun all(): List<CategoryEntity>

    @Insert
    suspend fun insert(entity: CategoryEntity): Long
}

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY id")
    fun observeAll(): Flow<List<AccountEntity>>

    @Insert
    suspend fun insert(entity: AccountEntity): Long
}

data class DaySummaryRow(
    val epochDay: Long,
    val expenseMinor: Long,
    val incomeMinor: Long,
    val count: Int,
    val topCategoryId: Long?,
)

@Dao
interface EntryDao {
    @Query(
        """
        SELECT * FROM entries
        WHERE ledgerId = :ledgerId AND deleted = 0
          AND epochMillis >= :fromMillis AND epochMillis < :toMillis
        ORDER BY epochMillis DESC
        """,
    )
    fun observeRange(ledgerId: Long, fromMillis: Long, toMillis: Long): Flow<List<EntryEntity>>

    /**
     * 按注入的时区偏移把 epochMillis 换成当地日再 GROUP BY。
     * topCategory = 当天支出合计最大的分类（并列取 categoryId 较小者）。
     */
    @Query(
        """
        SELECT d.epochDay AS epochDay,
               d.expenseMinor AS expenseMinor,
               d.incomeMinor AS incomeMinor,
               d.cnt AS count,
               (
                 SELECT e2.categoryId FROM entries e2
                 WHERE e2.ledgerId = :ledgerId AND e2.deleted = 0 AND e2.kind = 'EXPENSE'
                   AND CAST((e2.epochMillis + :offsetMillis) / 86400000 AS INTEGER) = d.epochDay
                 GROUP BY e2.categoryId
                 ORDER BY SUM(e2.baseMinor) DESC, e2.categoryId ASC
                 LIMIT 1
               ) AS topCategoryId
        FROM (
          SELECT CAST((epochMillis + :offsetMillis) / 86400000 AS INTEGER) AS epochDay,
                 SUM(CASE WHEN kind = 'EXPENSE' THEN baseMinor ELSE 0 END) AS expenseMinor,
                 SUM(CASE WHEN kind = 'INCOME' THEN baseMinor ELSE 0 END) AS incomeMinor,
                 COUNT(*) AS cnt
          FROM entries
          WHERE ledgerId = :ledgerId AND deleted = 0
            AND CAST((epochMillis + :offsetMillis) / 86400000 AS INTEGER) BETWEEN :fromEpochDay AND :toEpochDay
          GROUP BY epochDay
        ) d
        ORDER BY d.epochDay
        """,
    )
    fun observeDaySummaries(
        ledgerId: Long,
        fromEpochDay: Long,
        toEpochDay: Long,
        offsetMillis: Long,
    ): Flow<List<DaySummaryRow>>

    @Query("SELECT * FROM entries WHERE id = :id")
    suspend fun byId(id: Long): EntryEntity?

    @Query("SELECT COUNT(*) FROM entries WHERE dedupKey = :dedupKey")
    suspend fun countByDedup(dedupKey: String): Int

    @Insert
    suspend fun insert(entity: EntryEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: EntryEntity): Long

    @Update
    suspend fun update(entity: EntryEntity)

    @Query("UPDATE entries SET deleted = :deleted WHERE id = :id")
    suspend fun setDeleted(id: Long, deleted: Boolean)

    @Insert
    suspend fun insertHistory(row: EntryHistoryEntity): Long
}

@Dao
interface SubscriptionDao {
    @Query("SELECT * FROM subscriptions WHERE ledgerId = :ledgerId ORDER BY id")
    fun observe(ledgerId: Long): Flow<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions WHERE active = 1 AND nextDueEpochDay <= :today")
    suspend fun due(today: Long): List<SubscriptionEntity>

    @Query("SELECT * FROM subscriptions WHERE id = :id")
    suspend fun byId(id: Long): SubscriptionEntity?

    @Insert
    suspend fun insert(entity: SubscriptionEntity): Long

    @Update
    suspend fun update(entity: SubscriptionEntity)

    @Query("DELETE FROM subscriptions WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface RateDao {
    @Query("SELECT * FROM exchange_rates WHERE fromCurrency = :from AND toCurrency = :to")
    suspend fun get(from: String, to: String): ExchangeRateEntity?

    @Query("SELECT * FROM exchange_rates WHERE manual = 0 AND fromCurrency = :base")
    suspend fun cachedFrom(base: String): List<ExchangeRateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ExchangeRateEntity)

    @Query("DELETE FROM exchange_rates WHERE fromCurrency = :from AND toCurrency = :to AND manual = 1")
    suspend fun deleteManual(from: String, to: String)
}

@Dao
interface MetaDao {
    @Query("SELECT * FROM meta WHERE `key` = :key")
    suspend fun get(key: String): MetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: MetaEntity)
}
