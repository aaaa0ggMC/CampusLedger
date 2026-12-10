package com.aaaa0ggmc.campusledger.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        LedgerEntity::class,
        CategoryEntity::class,
        AccountEntity::class,
        EntryEntity::class,
        EntryHistoryEntity::class,
        SubscriptionEntity::class,
        ExchangeRateEntity::class,
        MetaEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class LedgerDatabase : RoomDatabase() {
    abstract fun ledgers(): LedgerDao
    abstract fun categories(): CategoryDao
    abstract fun accounts(): AccountDao
    abstract fun entries(): EntryDao
    abstract fun subscriptions(): SubscriptionDao
    abstract fun rates(): RateDao
    abstract fun meta(): MetaDao
}
