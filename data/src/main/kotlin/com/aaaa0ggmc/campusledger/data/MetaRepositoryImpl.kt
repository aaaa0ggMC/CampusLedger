package com.aaaa0ggmc.campusledger.data

import com.aaaa0ggmc.campusledger.core.Account
import com.aaaa0ggmc.campusledger.core.Category
import com.aaaa0ggmc.campusledger.core.EntryKind
import com.aaaa0ggmc.campusledger.core.Ledger
import com.aaaa0ggmc.campusledger.core.MetaRepository
import com.aaaa0ggmc.campusledger.data.db.AccountEntity
import com.aaaa0ggmc.campusledger.data.db.CategoryEntity
import com.aaaa0ggmc.campusledger.data.db.LedgerDatabase
import com.aaaa0ggmc.campusledger.data.db.LedgerEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class MetaRepositoryImpl(
    private val db: LedgerDatabase,
) : MetaRepository {
    override fun observeLedgers(): Flow<List<Ledger>> =
        db.ledgers().observeAll().map { rows -> rows.map { it.toModel() } }

    override fun observeCategories(): Flow<List<Category>> =
        db.categories().observeAll().map { rows -> rows.map { it.toModel() } }

    override fun observeAccounts(): Flow<List<Account>> =
        db.accounts().observeAll().map { rows -> rows.map { it.toModel() } }

    override suspend fun ensureDefaults() {
        if (db.ledgers().count() > 0) return
        db.ledgers().insert(LedgerEntity(name = "校园", baseCurrency = "CNY"))
        DEFAULT_CATEGORIES.forEach { (name, icon, kind) ->
            db.categories().insert(CategoryEntity(name = name, icon = icon, kind = kind.name))
        }
        DEFAULT_ACCOUNTS.forEach { name ->
            db.accounts().insert(AccountEntity(name = name, currency = "CNY"))
        }
    }

    override suspend fun addLedger(name: String, baseCurrency: String): Long =
        db.ledgers().insert(LedgerEntity(name = name.trim(), baseCurrency = baseCurrency.uppercase()))

    override suspend fun addAccount(name: String, currency: String): Long =
        db.accounts().insert(AccountEntity(name = name.trim(), currency = currency.uppercase()))

    companion object {
        val DEFAULT_CATEGORIES: List<Triple<String, String, EntryKind>> = listOf(
            Triple("餐饮", "🍜", EntryKind.EXPENSE),
            Triple("交通", "🚌", EntryKind.EXPENSE),
            Triple("购物", "🛍️", EntryKind.EXPENSE),
            Triple("学习", "📚", EntryKind.EXPENSE),
            Triple("娱乐", "🎮", EntryKind.EXPENSE),
            Triple("住宿", "🏠", EntryKind.EXPENSE),
            Triple("医疗", "💊", EntryKind.EXPENSE),
            Triple("订阅", "🔁", EntryKind.EXPENSE),
            Triple("其他", "✳️", EntryKind.EXPENSE),
            Triple("生活费", "💰", EntryKind.INCOME),
            Triple("奖助", "🎓", EntryKind.INCOME),
            Triple("兼职", "💼", EntryKind.INCOME),
            Triple("其他收入", "✨", EntryKind.INCOME),
        )
        val DEFAULT_ACCOUNTS = listOf("现金", "校园卡", "微信", "支付宝")
    }
}
