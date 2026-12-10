package com.aaaa0ggmc.campusledger.agent

import com.aaaa0ggmc.campusledger.core.AuditLog
import com.aaaa0ggmc.campusledger.core.AuditRecord
import com.aaaa0ggmc.campusledger.core.Clock
import com.aaaa0ggmc.campusledger.core.DaySummary
import com.aaaa0ggmc.campusledger.core.Entry
import com.aaaa0ggmc.campusledger.core.EntryKind
import com.aaaa0ggmc.campusledger.core.EntryRepository
import com.aaaa0ggmc.campusledger.core.EntrySource
import com.aaaa0ggmc.campusledger.core.EntryStatus
import com.aaaa0ggmc.campusledger.core.Money
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AgentGatewayTest {
    private val day = 86_400_000L

    @Test
    fun rejectsUnknownAgentAndStillAudits() = runBlocking {
        val fx = fixture()
        val err = denied(fx.gateway.query("ghost", 1L, 0L, day, 10))
        assertEquals(DenyCode.NO_GRANT, err.code)
        assertAudit(fx.audit, "ghost", "NO_GRANT")
    }

    @Test
    fun rejectsRevokedGrant() = runBlocking {
        val fx = fixture(grant(revoked = true))
        assertEquals(DenyCode.REVOKED, denied(fx.gateway.query("bot", 1L, 0L, day, 10)).code)
        assertAudit(fx.audit, "bot", "REVOKED")
    }

    @Test
    fun revokeOnStoreIsVisibleToGateway() = runBlocking {
        val store = InMemoryGrantStore()
        store.put(grant())
        val fx = fixture(store = store)
        fx.gateway.query("bot", 1L, 0L, day, 1).getOrThrow()
        store.revoke("bot")
        assertEquals(true, store.get("bot")?.revoked)
        assertEquals(DenyCode.REVOKED, denied(fx.gateway.query("bot", 1L, 0L, day, 1)).code)
        assertTrue(fx.audit.records().all { it.action == "agent.query" })
    }

    @Test
    fun rejectsExpiredGrant() = runBlocking {
        val fx = fixture(grant(expiresAtMillis = 500L), now = 1_000L)
        assertEquals(DenyCode.EXPIRED, denied(fx.gateway.query("bot", 1L, 0L, day, 10)).code)
        assertAudit(fx.audit, "bot", "EXPIRED")
    }

    @Test
    fun grantValidUntilExpiresAt() = runBlocking {
        val fx = fixture(grant(expiresAtMillis = 1_000L), now = 999L)
        assertTrue(fx.gateway.query("bot", 1L, 0L, day, 1).isSuccess)
    }

    @Test
    fun rejectsLedgerOutsideGrant() = runBlocking {
        val fx = fixture(grant(ledgerIds = setOf(1L)))
        assertEquals(DenyCode.LEDGER_OUT_OF_SCOPE, denied(fx.gateway.query("bot", 9L, 0L, day, 10)).code)
        assertAudit(fx.audit, "bot", "LEDGER_OUT_OF_SCOPE")
    }

    @Test
    fun rejectsWindowWithNoOverlap() = runBlocking {
        val fx = fixture(grant(fromMillis = 100L, toMillis = 200L))
        assertEquals(DenyCode.WINDOW_OUT_OF_SCOPE, denied(fx.gateway.query("bot", 1L, 500L, 800L, 10)).code)
        assertAudit(fx.audit, "bot", "WINDOW_OUT_OF_SCOPE")
    }

    @Test
    fun rejectsInvalidRequest() = runBlocking {
        val fx = fixture(grant())
        assertEquals(DenyCode.INVALID_REQUEST, denied(fx.gateway.query("  ", 1L, 0L, day, 1)).code)
        assertEquals(DenyCode.INVALID_REQUEST, denied(fx.gateway.query("bot", 1L, 20L, 10L, 1)).code)
        assertEquals(DenyCode.INVALID_REQUEST, denied(fx.gateway.query("bot", 1L, 0L, day, -1)).code)
        assertEquals(3, fx.audit.records().size)
    }

    @Test
    fun clampsQueryToGrantWindow() = runBlocking {
        val entries = listOf(
            entry(id = 1, at = 50L, merchant = "太早"),
            entry(id = 2, at = 150L, merchant = "窗口内"),
            entry(id = 3, at = 250L, merchant = "太晚"),
            entry(id = 4, at = 200L, merchant = "右端不含"),
        )
        val fx = fixture(grant(fromMillis = 100L, toMillis = 200L, level = DisclosureLevel.FULL), entries)
        val ok = fx.gateway.query("bot", 1L, 0L, 1_000L, 10).getOrThrow()
        assertEquals(100L, ok.fromMillis)
        assertEquals(200L, ok.toMillis)
        assertEquals(listOf(150L), ok.entries.map { it.epochMillis })
        assertTrue(ok.entries.none { it.merchant == "太早" || it.merchant == "太晚" || it.merchant == "右端不含" })
        assertTrue(fx.audit.records().single().detail.contains("FULL"))
        assertTrue(fx.audit.records().single().detail.contains("from=100"))
    }

    @Test
    fun budgetExhaustionDeniesWithoutPartialRowsAndStillAudits() = runBlocking {
        val entries = listOf(entry(1, merchant = "甲"), entry(2, merchant = "乙"), entry(3, merchant = "丙"))
        val fx = fixture(grant(maxRows = 2, level = DisclosureLevel.FULL), entries)
        // 将要返回的条数超过剩余预算时整次拒绝，不吐部分结果，也不扣预算。
        val first = denied(fx.gateway.query("bot", 1L, 0L, day, 10))
        assertEquals(DenyCode.BUDGET_EXHAUSTED, first.code)
        assertEquals(2, first.budgetRemaining)
        val message = first.message ?: ""
        assertTrue("甲" !in message && "乙" !in message && "丙" !in message)
        val retry = fx.gateway.query("bot", 1L, 0L, day, 2).getOrThrow()
        assertEquals(2, retry.entries.size)
        assertEquals(0, retry.budgetRemaining)
        val exhausted = denied(fx.gateway.query("bot", 1L, 0L, day, 1))
        assertEquals(DenyCode.BUDGET_EXHAUSTED, exhausted.code)
        assertEquals(0, exhausted.budgetRemaining)
        val records = fx.audit.records()
        assertEquals(3, records.size)
        assertTrue(records.all { it.action == "agent.query" })
        assertTrue(records.first().detail.contains("BUDGET_EXHAUSTED"))
        assertTrue(records.first().detail.contains("rows=0"))
        assertTrue(records.last().detail.contains("BUDGET_EXHAUSTED"))
    }

    @Test
    fun budgetDoesNotConsumeWhenRequestExceedsRemaining() = runBlocking {
        val entries = listOf(entry(1), entry(2), entry(3))
        val fx = fixture(grant(maxRows = 2, level = DisclosureLevel.MASKED), entries)
        assertEquals(DenyCode.BUDGET_EXHAUSTED, denied(fx.gateway.query("bot", 1L, 0L, day, 3)).code)
        val retry = fx.gateway.query("bot", 1L, 0L, day, 2).getOrThrow()
        assertEquals(2, retry.entries.size)
        assertEquals(0, retry.budgetRemaining)
    }

    @Test
    fun aggregateOnlyNeverReturnsRowsAndDoesNotSpendBudget() = runBlocking {
        val entries = listOf(
            entry(1, categoryId = 1, minor = 12_34, merchant = "张伟 13812345678"),
            entry(2, categoryId = 1, minor = 50, merchant = "李娜"),
            entry(3, categoryId = 2, kind = EntryKind.INCOME, minor = 100_00, merchant = "工资"),
            entry(4, categoryId = 1, deleted = true, merchant = "已删不计入"),
        )
        val fx = fixture(
            grant(level = DisclosureLevel.AGGREGATE_ONLY, amountPrecision = AmountPrecision.EXACT, maxRows = 1),
            entries,
        )
        val ok = fx.gateway.query("bot", 1L, 0L, day, 10).getOrThrow()
        assertTrue(ok.entries.isEmpty())
        assertEquals(1, ok.budgetRemaining)
        assertEquals(3, ok.aggregates.sumOf { it.count })
        val food = ok.aggregates.single { it.categoryId == 1L }
        assertEquals(12_84L, food.amountMinor)
        assertEquals(2, food.count)
        assertEquals(EntryKind.EXPENSE, food.kind)
        val income = ok.aggregates.single { it.categoryId == 2L }
        assertEquals(100_00L, income.amountMinor)
        assertEquals(EntryKind.INCOME, income.kind)
        val dumped = ok.toString() + fx.audit.records().joinToString { it.detail }
        assertTrue("张伟" !in dumped && "13812345678" !in dumped && "已删" !in dumped && "李娜" !in dumped)
        assertAudit(fx.audit, "bot", "AGGREGATE_ONLY")
        val again = fx.gateway.query("bot", 1L, 0L, day, 10).getOrThrow()
        assertEquals(1, again.budgetRemaining)
    }

    @Test
    fun aggregateRoundsAndRangesAmounts() = runBlocking {
        val entries = listOf(entry(1, categoryId = 1, minor = 12_49), entry(2, categoryId = 1, minor = 50))
        val rounded = fixture(
            grant(level = DisclosureLevel.AGGREGATE_ONLY, amountPrecision = AmountPrecision.YUAN),
            entries,
        )
        val roundOk = rounded.gateway.query("bot", 1L, 0L, day, 1).getOrThrow()
        assertEquals(13_00L, roundOk.aggregates.single().amountMinor)
        assertNull(roundOk.aggregates.single().amountLowMinor)

        val ranged = fixture(
            grant(level = DisclosureLevel.AGGREGATE_ONLY, amountPrecision = AmountPrecision.RANGE),
            entries,
        )
        val rangeOk = ranged.gateway.query("bot", 1L, 0L, day, 1).getOrThrow()
        val bucket = rangeOk.aggregates.single()
        assertNull(bucket.amountMinor)
        assertEquals(10_00L, bucket.amountLowMinor)
        assertEquals(50_00L, bucket.amountHighMinor)
    }

    @Test
    fun maskedRedactsMerchantNoteAndFuzzesAmount() = runBlocking {
        val raw = entry(
            id = 7,
            minor = 18_76,
            merchant = "张伟 13812345678",
            note = "身份证110101199001011234 卡6222021234567890123 尾号",
        )
        val fx = fixture(
            grant(level = DisclosureLevel.MASKED, amountPrecision = AmountPrecision.YUAN),
            listOf(raw),
        )
        val row = fx.gateway.query("bot", 1L, 0L, day, 5).getOrThrow().entries.single()
        assertEquals("张* 138****5678", row.merchant)
        assertTrue("110101199001011234" !in row.note)
        assertTrue("6222021234567890123" !in row.note)
        assertTrue(row.note.contains('*'))
        assertEquals(19_00L, row.amountMinor)
        assertEquals(1, fx.audit.records().size)
        assertTrue(fx.audit.records().single().detail.contains("rows=1"))
    }

    @Test
    fun fullKeepsTextButStillHonorsAmountPrecision() = runBlocking {
        val raw = entry(id = 3, minor = 18_76, merchant = "张伟", note = "原备注 13812345678")
        val fx = fixture(
            grant(level = DisclosureLevel.FULL, amountPrecision = AmountPrecision.EXACT, maxRows = 1),
            listOf(raw),
        )
        val row = fx.gateway.query("bot", 1L, 0L, day, 5).getOrThrow().entries.single()
        assertEquals("张伟", row.merchant)
        assertEquals("原备注 13812345678", row.note)
        assertEquals(18_76L, row.amountMinor)
        assertNull(row.amountLowMinor)
    }

    @Test
    fun redactorIsPureAndStable() {
        val once = Redactor.redactText("王小明 13900001111", DisclosureLevel.MASKED)
        val twice = Redactor.redactText("王小明 13900001111", DisclosureLevel.MASKED)
        assertEquals(once, twice)
        assertEquals("王** 139****1111", once)
        assertEquals("王小明 13900001111", Redactor.redactText("王小明 13900001111", DisclosureLevel.FULL))
        assertEquals("", Redactor.redactText("王小明 13900001111", DisclosureLevel.AGGREGATE_ONLY))
        assertEquals(-10_00L, Redactor.redactAmount(-10_40L, AmountPrecision.YUAN).minor)
        val ranged = Redactor.redactAmount(18_76L, AmountPrecision.RANGE)
        assertNull(ranged.minor)
        assertEquals(10_00L, ranged.lowMinor)
        assertEquals(50_00L, ranged.highMinor)
        assertEquals(0L, Redactor.redactAmount(0L, AmountPrecision.RANGE).lowMinor)
    }

    @Test
    fun redactorMasksIdCardPhoneAndLabeledName() {
        val text = Redactor.redactText(
            "收款人：欧阳修 手机 +86 138-1234-5678 证 110101199001011234",
            DisclosureLevel.MASKED,
        )
        assertTrue("欧阳修" !in text)
        assertTrue("13812345678" !in text && "138-1234-5678" !in text)
        assertTrue("110101199001011234" !in text)
        assertTrue(text.contains("欧阳*"))
        assertTrue(text.contains("138****5678"))
    }

    @Test
    fun grantStorePutReplacesAndListIsStable() {
        val store = InMemoryGrantStore()
        store.put(grant())
        store.put(grant(revoked = true, ledgerIds = setOf(2L)))
        assertEquals(setOf(2L), store.get("bot")?.ledgerIds)
        assertEquals(true, store.get("bot")?.revoked)
        store.put(AgentGrant("amy", setOf(1L), DisclosureLevel.FULL, 0L, 1L, AmountPrecision.EXACT, 1))
        assertEquals(listOf("amy", "bot"), store.list().map { it.agentId })
        store.revoke("missing")
        assertNull(store.get("missing"))
    }

    private fun denied(result: Result<GatewayResult>): GatewayDeniedException =
        assertIs(result.exceptionOrNull())

    private fun assertAudit(audit: RecordingAudit, agentId: String, detailPart: String) {
        val hit = audit.records().last()
        assertEquals(agentId, hit.agentId)
        assertEquals("agent.query", hit.action)
        assertTrue(hit.detail.contains("denied") || hit.detail.contains("ok"), hit.detail)
        assertTrue(hit.detail.contains(detailPart), hit.detail)
    }

    private fun grant(
        ledgerIds: Set<Long> = setOf(1L),
        level: DisclosureLevel = DisclosureLevel.MASKED,
        fromMillis: Long = 0L,
        toMillis: Long = day,
        amountPrecision: AmountPrecision = AmountPrecision.EXACT,
        maxRows: Int = 20,
        expiresAtMillis: Long? = null,
        revoked: Boolean = false,
    ) = AgentGrant(
        agentId = "bot",
        ledgerIds = ledgerIds,
        level = level,
        fromMillis = fromMillis,
        toMillis = toMillis,
        amountPrecision = amountPrecision,
        maxRows = maxRows,
        expiresAtMillis = expiresAtMillis,
        revoked = revoked,
    )

    private fun entry(
        id: Long,
        ledgerId: Long = 1L,
        categoryId: Long = 1L,
        kind: EntryKind = EntryKind.EXPENSE,
        minor: Long = 100L,
        merchant: String = "商户$id",
        note: String = "",
        at: Long = 10L,
        deleted: Boolean = false,
    ) = Entry(
        id = id,
        ledgerId = ledgerId,
        kind = kind,
        original = Money(minor, "CNY"),
        base = Money(minor, "CNY"),
        rateSnapshot = 1.0,
        categoryId = categoryId,
        accountId = null,
        merchant = merchant,
        note = note,
        epochMillis = at,
        source = EntrySource.MANUAL,
        status = EntryStatus.CONFIRMED,
        dedupKey = null,
        subscriptionId = null,
        deleted = deleted,
        revision = 0,
    )

    private fun fixture(
        grant: AgentGrant? = null,
        entries: List<Entry> = listOf(entry(1)),
        now: Long = 1_000L,
        store: InMemoryGrantStore = InMemoryGrantStore().also { if (grant != null) it.put(grant) },
    ): Fixture {
        val audit = RecordingAudit()
        val gateway = AgentGateway(
            entries = ListEntryRepository(entries),
            grants = store,
            audit = audit,
            clock = FixedClock(now),
        )
        return Fixture(gateway, audit)
    }

    private data class Fixture(
        val gateway: AgentGateway,
        val audit: RecordingAudit,
    )
}

private class ListEntryRepository(entries: List<Entry>) : EntryRepository {
    private val state = MutableStateFlow(entries)
    override fun observeEntries(ledgerId: Long, fromMillis: Long, toMillis: Long): Flow<List<Entry>> =
        state.map { rows ->
            rows.filter { it.ledgerId == ledgerId && it.epochMillis in fromMillis until toMillis }
                .sortedByDescending { it.epochMillis }
        }

    override fun observeDaySummaries(ledgerId: Long, fromEpochDay: Long, toEpochDay: Long): Flow<List<DaySummary>> =
        flowOf(emptyList())

    override suspend fun add(entry: Entry) = error("unused")
    override suspend fun update(entry: Entry) = error("unused")
    override suspend fun softDelete(id: Long) = error("unused")
    override suspend fun restore(id: Long) = error("unused")
    override suspend fun addIfAbsent(entry: Entry) = error("unused")
}

private class RecordingAudit : AuditLog {
    private val rows = MutableStateFlow<List<AuditRecord>>(emptyList())
    fun records(): List<AuditRecord> = rows.value
    override suspend fun append(r: AuditRecord) {
        rows.value = rows.value + r
    }

    override fun observe(agentId: String?): Flow<List<AuditRecord>> =
        rows.map { list -> if (agentId == null) list else list.filter { it.agentId == agentId } }
}

private class FixedClock(private val now: Long) : Clock {
    override fun nowMillis(): Long = now
    override fun zoneOffsetSeconds(atMillis: Long): Int = 8 * 3600
}
