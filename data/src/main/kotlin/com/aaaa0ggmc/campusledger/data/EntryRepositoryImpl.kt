package com.aaaa0ggmc.campusledger.data

import com.aaaa0ggmc.campusledger.core.Category
import com.aaaa0ggmc.campusledger.core.Clock
import com.aaaa0ggmc.campusledger.core.DaySummary
import com.aaaa0ggmc.campusledger.core.Entry
import com.aaaa0ggmc.campusledger.core.EntryRepository
import androidx.room.withTransaction
import com.aaaa0ggmc.campusledger.data.db.LedgerDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class EntryRepositoryImpl(
    private val db: LedgerDatabase,
    private val clock: Clock,
) : EntryRepository {
    private val dao = db.entries()

    override fun observeEntries(ledgerId: Long, fromMillis: Long, toMillis: Long): Flow<List<Entry>> =
        dao.observeRange(ledgerId, fromMillis, toMillis).map { rows -> rows.map { it.toModel() } }

    override fun observeDaySummaries(ledgerId: Long, fromEpochDay: Long, toEpochDay: Long): Flow<List<DaySummary>> {
        val offsetMillis = clock.zoneOffsetSeconds(clock.nowMillis()).toLong() * 1000L
        val summaries = dao.observeDaySummaries(ledgerId, fromEpochDay, toEpochDay, offsetMillis)
        val categories = db.categories().observeAll()
        return combine(summaries, categories) { rows, cats ->
            val byId = cats.associate { it.id to it.toModel() }
            rows.map { row ->
                DaySummary(
                    epochDay = row.epochDay,
                    expenseMinor = row.expenseMinor,
                    incomeMinor = row.incomeMinor,
                    topCategory = row.topCategoryId?.let { byId[it] },
                    count = row.count,
                )
            }
        }
    }

    override suspend fun add(entry: Entry): Long =
        dao.insert(entry.toEntity().copy(id = 0))

    override suspend fun update(entry: Entry) {
        val existing = dao.byId(entry.id) ?: return
        db.withTransaction {
            dao.insertHistory(existing.toHistoryRow(clock.nowMillis()))
            dao.update(entry.toEntity().copy(revision = existing.revision + 1))
        }
    }

    override suspend fun softDelete(id: Long) {
        dao.setDeleted(id, true)
    }

    override suspend fun restore(id: Long) {
        dao.setDeleted(id, false)
    }

    override suspend fun addIfAbsent(entry: Entry): Boolean {
        val key = entry.dedupKey ?: return add(entry).let { true }
        if (dao.countByDedup(key) > 0) return false
        val rowId = dao.insertIgnore(entry.toEntity().copy(id = 0))
        return rowId != -1L
    }
}
