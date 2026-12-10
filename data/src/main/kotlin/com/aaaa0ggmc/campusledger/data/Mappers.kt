package com.aaaa0ggmc.campusledger.data

import com.aaaa0ggmc.campusledger.core.Account
import com.aaaa0ggmc.campusledger.core.Category
import com.aaaa0ggmc.campusledger.core.Entry
import com.aaaa0ggmc.campusledger.core.EntryKind
import com.aaaa0ggmc.campusledger.core.EntrySource
import com.aaaa0ggmc.campusledger.core.EntryStatus
import com.aaaa0ggmc.campusledger.core.Ledger
import com.aaaa0ggmc.campusledger.core.Money
import com.aaaa0ggmc.campusledger.core.Period
import com.aaaa0ggmc.campusledger.core.Subscription
import com.aaaa0ggmc.campusledger.data.db.AccountEntity
import com.aaaa0ggmc.campusledger.data.db.CategoryEntity
import com.aaaa0ggmc.campusledger.data.db.EntryEntity
import com.aaaa0ggmc.campusledger.data.db.EntryHistoryEntity
import com.aaaa0ggmc.campusledger.data.db.LedgerEntity
import com.aaaa0ggmc.campusledger.data.db.SubscriptionEntity

internal fun LedgerEntity.toModel() = Ledger(id, name, baseCurrency)

internal fun CategoryEntity.toModel() = Category(id, name, icon, EntryKind.valueOf(kind))

internal fun AccountEntity.toModel() = Account(id, name, currency)

internal fun EntryEntity.toModel() = Entry(
    id = id,
    ledgerId = ledgerId,
    kind = EntryKind.valueOf(kind),
    original = Money(originalMinor, originalCurrency),
    base = Money(baseMinor, baseCurrency),
    rateSnapshot = rateSnapshot,
    categoryId = categoryId,
    accountId = accountId,
    merchant = merchant,
    note = note,
    epochMillis = epochMillis,
    source = EntrySource.valueOf(source),
    status = EntryStatus.valueOf(status),
    dedupKey = dedupKey,
    subscriptionId = subscriptionId,
    deleted = deleted,
    revision = revision,
)

internal fun Entry.toEntity() = EntryEntity(
    id = id,
    ledgerId = ledgerId,
    kind = kind.name,
    originalMinor = original.minor,
    originalCurrency = original.currency,
    baseMinor = base.minor,
    baseCurrency = base.currency,
    rateSnapshot = rateSnapshot,
    categoryId = categoryId,
    accountId = accountId,
    merchant = merchant,
    note = note,
    epochMillis = epochMillis,
    source = source.name,
    status = status.name,
    dedupKey = dedupKey,
    subscriptionId = subscriptionId,
    deleted = deleted,
    revision = revision,
)

internal fun EntryEntity.toHistory(archivedAtMillis: Long) = toHistoryRow(archivedAtMillis)

internal fun SubscriptionEntity.toModel() = Subscription(
    id = id,
    ledgerId = ledgerId,
    name = name,
    amount = Money(amountMinor, currency),
    categoryId = categoryId,
    accountId = accountId,
    period = Period.valueOf(period),
    everyN = everyN,
    nextDueEpochDay = nextDueEpochDay,
    active = active,
)
