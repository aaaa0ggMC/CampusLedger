package com.aaaa0ggmc.campusledger.data

import com.aaaa0ggmc.campusledger.core.Clock
import com.aaaa0ggmc.campusledger.core.Entry
import com.aaaa0ggmc.campusledger.core.EntryKind
import com.aaaa0ggmc.campusledger.core.EntrySource
import com.aaaa0ggmc.campusledger.core.EntryStatus
import com.aaaa0ggmc.campusledger.core.Money
import com.aaaa0ggmc.campusledger.core.Period
import com.aaaa0ggmc.campusledger.core.RecurrenceMath
import com.aaaa0ggmc.campusledger.core.RateRepository
import com.aaaa0ggmc.campusledger.core.Subscription
import com.aaaa0ggmc.campusledger.core.SubscriptionRepository
import com.aaaa0ggmc.campusledger.data.db.LedgerDatabase
import com.aaaa0ggmc.campusledger.data.db.SubscriptionEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate

class SubscriptionRepositoryImpl(
    private val db: LedgerDatabase,
    private val clock: Clock,
    private val entries: EntryRepositoryImpl,
    private val rates: RateRepository,
) : SubscriptionRepository {
    private val dao = db.subscriptions()

    override fun observe(ledgerId: Long): Flow<List<Subscription>> =
        dao.observe(ledgerId).map { rows -> rows.map { it.toModel() } }

    override suspend fun upsert(s: Subscription): Long {
        val anchor = if (s.period == Period.WEEKLY) 0 else LocalDate.ofEpochDay(s.nextDueEpochDay).dayOfMonth
        val entity = SubscriptionEntity(
            id = s.id,
            ledgerId = s.ledgerId,
            name = s.name,
            amountMinor = s.amount.minor,
            currency = s.amount.currency,
            categoryId = s.categoryId,
            accountId = s.accountId,
            period = s.period.name,
            everyN = s.everyN.coerceAtLeast(1),
            nextDueEpochDay = s.nextDueEpochDay,
            anchorDayOfMonth = anchor,
            active = s.active,
        )
        return if (s.id == 0L) {
            dao.insert(entity.copy(id = 0))
        } else {
            val existing = dao.byId(s.id)
            val keptAnchor = existing?.anchorDayOfMonth?.takeIf { it > 0 } ?: anchor
            if (existing == null) dao.insert(entity.copy(anchorDayOfMonth = keptAnchor))
            else {
                dao.update(entity.copy(anchorDayOfMonth = keptAnchor))
                s.id
            }
        }
    }

    override suspend fun delete(id: Long) {
        dao.delete(id)
    }

    override suspend fun materializeDue(todayEpochDay: Long): Int {
        var created = 0
        val due = dao.due(todayEpochDay)
        for (sub in due) {
            val period = Period.valueOf(sub.period)
            val baseCur = db.ledgers().observeAll().first().firstOrNull { it.id == sub.ledgerId }?.baseCurrency ?: sub.currency
            // 外币订阅：用当前汇率折算并保存快照；拿不到汇率则本轮跳过（不推进 nextDue，下次再试）。
            val rate = if (sub.currency == baseCur) 1.0 else rates.rate(sub.currency, baseCur) ?: continue
            val baseMinor = if (rate == 1.0) sub.amountMinor else
                java.math.BigDecimal(sub.amountMinor).multiply(java.math.BigDecimal.valueOf(rate))
                    .movePointRight(digits(baseCur) - digits(sub.currency)).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
            val anchor = sub.anchorDayOfMonth.takeIf { it > 0 }
            val (dates, next) = RecurrenceMath.dueDates(
                sub.nextDueEpochDay,
                todayEpochDay,
                period,
                sub.everyN.coerceAtLeast(1),
                anchor,
            )
            for (epochDay in dates) {
                val key = RecurrenceMath.dedupKey(sub.id, epochDay)
                val millis = epochDay * 86_400_000L - clock.zoneOffsetSeconds(epochDay * 86_400_000L) * 1000L
                val inserted = entries.addIfAbsent(
                    Entry(
                        id = 0,
                        ledgerId = sub.ledgerId,
                        kind = EntryKind.EXPENSE,
                        original = Money(sub.amountMinor, sub.currency),
                        base = Money(baseMinor, baseCur),
                        rateSnapshot = rate,
                        categoryId = sub.categoryId,
                        accountId = sub.accountId,
                        merchant = sub.name,
                        note = "",
                        epochMillis = millis,
                        source = EntrySource.SUBSCRIPTION,
                        status = EntryStatus.CONFIRMED,
                        dedupKey = key,
                        subscriptionId = sub.id,
                        deleted = false,
                        revision = 0,
                    ),
                )
                if (inserted) created++
            }
            dao.update(sub.copy(nextDueEpochDay = next))
        }
        return created
    }

    private fun digits(cur: String) = if (cur == "JPY" || cur == "KRW") 0 else 2
}
