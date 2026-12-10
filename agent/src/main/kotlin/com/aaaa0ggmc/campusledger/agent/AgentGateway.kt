package com.aaaa0ggmc.campusledger.agent

import com.aaaa0ggmc.campusledger.core.AuditLog
import com.aaaa0ggmc.campusledger.core.AuditRecord
import com.aaaa0ggmc.campusledger.core.Clock
import com.aaaa0ggmc.campusledger.core.Entry
import com.aaaa0ggmc.campusledger.core.EntryKind
import com.aaaa0ggmc.campusledger.core.EntryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.util.concurrent.ConcurrentHashMap

/** 拒绝原因。消息里只有原因，不含商户、备注或金额。 */
enum class DenyCode {
    INVALID_REQUEST,
    NO_GRANT,
    REVOKED,
    EXPIRED,
    LEDGER_OUT_OF_SCOPE,
    WINDOW_OUT_OF_SCOPE,
    BUDGET_EXHAUSTED,
}

class GatewayDeniedException(
    val code: DenyCode,
    message: String,
    val budgetRemaining: Int = 0,
) : RuntimeException(message)

/** 逐笔披露。没有原始 id / 账户 / dedupKey，避免把内部键交给 Agent。 */
data class DisclosedEntry(
    val kind: EntryKind,
    val categoryId: Long,
    val currency: String,
    val amountMinor: Long?,
    val amountLowMinor: Long?,
    val amountHighMinor: Long?,
    val merchant: String,
    val note: String,
    val epochMillis: Long,
)

/** 按分类 + 收支方向 + 币种聚合。不含商户、备注、时间。 */
data class CategoryAggregate(
    val categoryId: Long,
    val kind: EntryKind,
    val currency: String,
    val count: Int,
    val amountMinor: Long?,
    val amountLowMinor: Long?,
    val amountHighMinor: Long?,
)

data class GatewayResult(
    val agentId: String,
    val ledgerId: Long,
    val level: DisclosureLevel,
    val amountPrecision: AmountPrecision,
    val fromMillis: Long,
    val toMillis: Long,
    val entries: List<DisclosedEntry>,
    val aggregates: List<CategoryAggregate>,
    val budgetRemaining: Int,
)

/**
 * Agent 访问账本的唯一出口：授权、时间窗裁剪、脱敏、会话预算、审计。
 *
 * 时间窗一律半开 [from, to)。请求窗会先裁到授权窗内；裁完为空则拒绝，不读账本。
 * 预算按本网关实例 + agentId 计（一次进程内会话）。聚合等级不扣逐笔预算。
 * 将要返回的条数超过剩余预算时整次拒绝，不返回部分结果，也不扣预算。
 * 每次调用（含拒绝、含意外失败）都写一条审计；审计只有动作和计数，没有正文。
 */
class AgentGateway(
    private val entries: EntryRepository,
    private val grants: GrantStore,
    private val audit: AuditLog,
    private val clock: Clock,
) {
    private val budget = RowBudget()

    suspend fun query(
        agentId: String,
        ledgerId: Long,
        fromMillis: Long,
        toMillis: Long,
        limit: Int,
    ): Result<GatewayResult> {
        val outcome = try {
            dispatch(agentId, ledgerId, fromMillis, toMillis, limit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Outcome(
                result = Result.failure(e),
                code = "INTERNAL",
                level = null,
                fromMillis = fromMillis,
                toMillis = toMillis,
                rows = 0,
                scanned = 0,
            )
        }
        audit.append(
            AuditRecord(
                agentId = agentId,
                atMillis = clock.nowMillis(),
                action = ACTION,
                detail = outcome.detail(ledgerId, limit),
            ),
        )
        return outcome.result
    }

    private suspend fun dispatch(
        agentId: String,
        ledgerId: Long,
        fromMillis: Long,
        toMillis: Long,
        limit: Int,
    ): Outcome {
        if (agentId.isBlank() || fromMillis > toMillis || limit < 0) {
            return deny(agentId, DenyCode.INVALID_REQUEST, fromMillis, toMillis, 0)
        }
        val grant = grants.get(agentId)
            ?: return deny(agentId, DenyCode.NO_GRANT, fromMillis, toMillis, 0)
        if (grant.revoked) {
            return deny(agentId, DenyCode.REVOKED, fromMillis, toMillis, remaining(agentId, grant), grant.level)
        }
        val expiresAt = grant.expiresAtMillis
        if (expiresAt != null && clock.nowMillis() >= expiresAt) {
            return deny(agentId, DenyCode.EXPIRED, fromMillis, toMillis, remaining(agentId, grant), grant.level)
        }
        if (ledgerId !in grant.ledgerIds) {
            return deny(agentId, DenyCode.LEDGER_OUT_OF_SCOPE, fromMillis, toMillis, remaining(agentId, grant), grant.level)
        }
        val clampedFrom = maxOf(fromMillis, grant.fromMillis)
        val clampedTo = minOf(toMillis, grant.toMillis)
        if (clampedFrom >= clampedTo || grant.fromMillis >= grant.toMillis) {
            return deny(agentId, DenyCode.WINDOW_OUT_OF_SCOPE, clampedFrom, clampedTo, remaining(agentId, grant), grant.level)
        }
        if (grant.level != DisclosureLevel.AGGREGATE_ONLY && limit == 0) {
            return success(agentId, grant, ledgerId, clampedFrom, clampedTo, emptyList(), emptyList(), 0)
        }

        val filtered = load(ledgerId, clampedFrom, clampedTo)
        if (grant.level == DisclosureLevel.AGGREGATE_ONLY) {
            val aggregates = aggregate(filtered, grant.amountPrecision)
            return success(agentId, grant, ledgerId, clampedFrom, clampedTo, emptyList(), aggregates, filtered.size)
        }

        val want = minOf(limit, filtered.size)
        if (want == 0) {
            return success(agentId, grant, ledgerId, clampedFrom, clampedTo, emptyList(), emptyList(), filtered.size)
        }
        val disclosed = filtered.take(want).map { disclose(it, grant) }
        if (!budget.tryConsume(agentId, grant.maxRows, want)) {
            return deny(
                agentId,
                DenyCode.BUDGET_EXHAUSTED,
                clampedFrom,
                clampedTo,
                remaining(agentId, grant),
                grant.level,
                scanned = filtered.size,
            )
        }
        return success(agentId, grant, ledgerId, clampedFrom, clampedTo, disclosed, emptyList(), filtered.size)
    }

    private suspend fun load(ledgerId: Long, fromMillis: Long, toMillis: Long): List<Entry> {
        return entries.observeEntries(ledgerId, fromMillis, toMillis).first()
            .asSequence()
            .filter { !it.deleted && it.ledgerId == ledgerId }
            .filter { it.epochMillis >= fromMillis && it.epochMillis < toMillis }
            .sortedWith(compareByDescending<Entry> { it.epochMillis }.thenByDescending { it.id })
            .toList()
    }

    private fun disclose(entry: Entry, grant: AgentGrant): DisclosedEntry {
        val amount = Redactor.redactAmount(entry.base.minor, grant.amountPrecision)
        return DisclosedEntry(
            kind = entry.kind,
            categoryId = entry.categoryId,
            currency = entry.base.currency,
            amountMinor = amount.minor,
            amountLowMinor = amount.lowMinor,
            amountHighMinor = amount.highMinor,
            merchant = Redactor.redactText(entry.merchant, grant.level),
            note = Redactor.redactText(entry.note, grant.level),
            epochMillis = entry.epochMillis,
        )
    }

    private fun aggregate(rows: List<Entry>, precision: AmountPrecision): List<CategoryAggregate> {
        return rows.groupBy { Triple(it.categoryId, it.kind, it.base.currency) }
            .map { (key, group) ->
                val sum = group.fold(0L) { acc, entry -> Math.addExact(acc, entry.base.minor) }
                val amount = Redactor.redactAmount(sum, precision)
                CategoryAggregate(
                    categoryId = key.first,
                    kind = key.second,
                    currency = key.third,
                    count = group.size,
                    amountMinor = amount.minor,
                    amountLowMinor = amount.lowMinor,
                    amountHighMinor = amount.highMinor,
                )
            }
            .sortedWith(compareBy({ it.categoryId }, { it.kind.name }, { it.currency }))
    }

    private fun remaining(agentId: String, grant: AgentGrant): Int = budget.remaining(agentId, grant.maxRows)

    private fun deny(
        agentId: String,
        code: DenyCode,
        fromMillis: Long,
        toMillis: Long,
        budgetRemaining: Int,
        level: DisclosureLevel? = null,
        scanned: Int = 0,
    ): Outcome {
        val message = when (code) {
            DenyCode.INVALID_REQUEST -> "请求参数无效"
            DenyCode.NO_GRANT -> "未授权"
            DenyCode.REVOKED -> "授权已撤销"
            DenyCode.EXPIRED -> "授权已过期"
            DenyCode.LEDGER_OUT_OF_SCOPE -> "账本不在授权范围"
            DenyCode.WINDOW_OUT_OF_SCOPE -> "时间窗与授权窗无交集"
            DenyCode.BUDGET_EXHAUSTED -> "会话条数预算已耗尽"
        }
        return Outcome(
            result = Result.failure(GatewayDeniedException(code, message, budgetRemaining)),
            code = code.name,
            level = level,
            fromMillis = fromMillis,
            toMillis = toMillis,
            rows = 0,
            scanned = scanned,
        )
    }

    private fun success(
        agentId: String,
        grant: AgentGrant,
        ledgerId: Long,
        fromMillis: Long,
        toMillis: Long,
        disclosed: List<DisclosedEntry>,
        aggregates: List<CategoryAggregate>,
        scanned: Int,
    ): Outcome {
        val result = GatewayResult(
            agentId = agentId,
            ledgerId = ledgerId,
            level = grant.level,
            amountPrecision = grant.amountPrecision,
            fromMillis = fromMillis,
            toMillis = toMillis,
            entries = disclosed,
            aggregates = aggregates,
            budgetRemaining = remaining(agentId, grant),
        )
        return Outcome(
            result = Result.success(result),
            code = "OK",
            level = grant.level,
            fromMillis = fromMillis,
            toMillis = toMillis,
            rows = disclosed.size,
            scanned = scanned,
        )
    }

    private data class Outcome(
        val result: Result<GatewayResult>,
        val code: String,
        val level: DisclosureLevel?,
        val fromMillis: Long,
        val toMillis: Long,
        val rows: Int,
        val scanned: Int,
    ) {
        fun detail(ledgerId: Long, limit: Int): String {
            val status = if (code == "OK") "ok" else "denied"
            return "status=$status;code=$code;ledger=$ledgerId;level=${level?.name ?: "-"};" +
                "rows=$rows;scanned=$scanned;from=$fromMillis;to=$toMillis;limit=$limit"
        }
    }

    private class RowBudget {
        private val used = ConcurrentHashMap<String, Int>()

        fun remaining(agentId: String, maxRows: Int): Int {
            val cap = maxRows.coerceAtLeast(0)
            val spent = used[agentId] ?: 0
            return (cap - spent).coerceAtLeast(0)
        }

        fun tryConsume(agentId: String, maxRows: Int, rows: Int): Boolean {
            if (rows == 0) return true
            if (rows < 0) return false
            val cap = maxRows.coerceAtLeast(0)
            while (true) {
                val current = used[agentId] ?: 0
                if (current.toLong() + rows > cap) return false
                val next = current + rows
                val swapped = if (current == 0) {
                    used.putIfAbsent(agentId, next) == null
                } else {
                    used.replace(agentId, current, next)
                }
                if (swapped) return true
            }
        }
    }

    private companion object {
        const val ACTION = "agent.query"
    }
}
