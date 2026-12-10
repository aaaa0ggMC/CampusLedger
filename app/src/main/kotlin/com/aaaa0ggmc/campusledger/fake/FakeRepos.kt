package com.aaaa0ggmc.campusledger.fake

import com.aaaa0ggmc.campusledger.core.*
import kotlinx.coroutines.flow.*
import java.time.Instant
import java.time.ZoneId

/** 仅用于 UI 开发的内存实现；:data 就绪后由 AppGraph 切换，UI 代码不变。 */
class FakeStore : EntryRepository, MetaRepository, SubscriptionRepository {
    private val zone = ZoneId.systemDefault()
    val ledger = Ledger(1, "校园", "CNY")
    val cats = listOf(
        Category(1, "餐饮", "🍜", EntryKind.EXPENSE), Category(2, "交通", "🚌", EntryKind.EXPENSE),
        Category(3, "购物", "🛍", EntryKind.EXPENSE), Category(4, "学习", "📚", EntryKind.EXPENSE),
        Category(5, "娱乐", "🎮", EntryKind.EXPENSE), Category(6, "住宿", "🏠", EntryKind.EXPENSE),
        Category(7, "订阅", "🔁", EntryKind.EXPENSE), Category(8, "其他", "✳", EntryKind.EXPENSE),
        Category(9, "生活费", "💰", EntryKind.INCOME),
    )
    private val entries = MutableStateFlow<List<Entry>>(seed())
    private val subs = MutableStateFlow(listOf(
        Subscription(1, 1, "云盘会员", Money(1200, "CNY"), 7, null, Period.MONTHLY, 1, 0, true),
        Subscription(2, 1, "音乐会员", Money(1500, "CNY"), 7, null, Period.MONTHLY, 1, 0, true),
        Subscription(3, 1, "Gemini", Money(1999, "USD"), 7, null, Period.MONTHLY, 1, 0, true),
    ))
    private var nextId = 1000L

    private fun seed(): List<Entry> {
        val today = java.time.LocalDate.now(zone)
        val rnd = java.util.Random(7)
        return (0 until 45).flatMap { d ->
            val day = today.minusDays(d.toLong())
            (0..rnd.nextInt(3)).map { k ->
                val cat = cats[rnd.nextInt(5)]
                val amt = (300 + rnd.nextInt(4500)).toLong()
                Entry(d * 10L + k, 1, EntryKind.EXPENSE, Money(amt, "CNY"), Money(amt, "CNY"), 1.0, cat.id, null,
                    listOf("一食堂", "校车", "超市", "打印店", "咖啡")[rnd.nextInt(5)], "",
                    day.atTime(8 + k * 4, 10).atZone(zone).toInstant().toEpochMilli(),
                    EntrySource.MANUAL, EntryStatus.CONFIRMED, null, null, false, 0)
            }
        }
    }

    override fun observeEntries(ledgerId: Long, fromMillis: Long, toMillis: Long) =
        entries.map { l -> l.filter { !it.deleted && it.epochMillis in fromMillis until toMillis }.sortedByDescending { it.epochMillis } }

    override fun observeDaySummaries(ledgerId: Long, fromEpochDay: Long, toEpochDay: Long): Flow<List<DaySummary>> =
        entries.map { l ->
            l.filter { !it.deleted }.groupBy { Instant.ofEpochMilli(it.epochMillis).atZone(zone).toLocalDate().toEpochDay() }
                .filterKeys { it in fromEpochDay..toEpochDay }
                .map { (day, es) ->
                    val exp = es.filter { it.kind == EntryKind.EXPENSE }
                    val top = exp.groupBy { it.categoryId }.maxByOrNull { (_, v) -> v.sumOf { it.base.minor } }?.key
                    DaySummary(day, exp.sumOf { it.base.minor }, es.filter { it.kind == EntryKind.INCOME }.sumOf { it.base.minor },
                        cats.firstOrNull { it.id == top }, es.size)
                }
        }

    override suspend fun add(entry: Entry): Long { val id = nextId++; entries.update { it + entry.copy(id = id) }; return id }
    override suspend fun update(entry: Entry) { entries.update { l -> l.map { if (it.id == entry.id) entry.copy(revision = it.revision + 1) else it } } }
    override suspend fun softDelete(id: Long) { entries.update { l -> l.map { if (it.id == id) it.copy(deleted = true) else it } } }
    override suspend fun restore(id: Long) { entries.update { l -> l.map { if (it.id == id) it.copy(deleted = false) else it } } }
    override suspend fun addIfAbsent(entry: Entry): Boolean =
        if (entry.dedupKey != null && entries.value.any { it.dedupKey == entry.dedupKey }) false else { add(entry); true }

    override fun observeLedgers() = flowOf(listOf(ledger))
    override fun observeCategories() = flowOf(cats)
    override fun observeAccounts() = flowOf(listOf(Account(1, "现金", "CNY"), Account(2, "校园卡", "CNY"), Account(3, "微信", "CNY")))
    override suspend fun ensureDefaults() {}

    override fun observe(ledgerId: Long) = subs
    override suspend fun upsert(s: Subscription): Long {
        val id = if (s.id == 0L) nextId++ else s.id
        subs.update { l -> l.filter { it.id != id } + s.copy(id = id) }; return id
    }
    override suspend fun delete(id: Long) { subs.update { l -> l.filter { it.id != id } } }
    override suspend fun materializeDue(todayEpochDay: Long) = 0
}
