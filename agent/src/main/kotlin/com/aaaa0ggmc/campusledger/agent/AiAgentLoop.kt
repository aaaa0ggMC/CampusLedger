package com.aaaa0ggmc.campusledger.agent

import ai.koog.agents.core.tools.ToolDescriptor
import ai.koog.agents.core.tools.ToolParameterDescriptor
import ai.koog.agents.core.tools.ToolParameterType
import ai.koog.prompt.dsl.prompt
import ai.koog.prompt.message.Message
import ai.koog.prompt.message.MessagePart
import ai.koog.prompt.message.RequestMetaInfo
import com.aaaa0ggmc.campusledger.core.Clock
import com.aaaa0ggmc.campusledger.core.MetaRepository
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class AiLoopOutcome(
    val reply: String,
    val traces: List<AiToolTrace>,
    val steps: Int,
)

/**
 * 基于 JetBrains Koog 协议层的 Agentic Tool-Use Loop：
 * - 多 Provider（OpenAI / Anthropic / Gemini）、错误解析、工具序列化、Gemini thoughtSignature 等均由 Koog 托管；
 * - 所有账本数据访问严格经由 AgentGateway（隐私授权、脱敏等级、金额精度、预算与审计日志）。
 */
class AiAgentLoop(
    private val llmService: KoogLlmService,
    private val gateway: AgentGateway,
    private val meta: MetaRepository,
    private val clock: Clock,
    private val activeLedgerId: () -> Long,
    private val maxSteps: Int = 6,
) {
    private val toolDescriptors: List<ToolDescriptor> = listOf(
        ToolDescriptor(
            name = "get_context",
            description = "获取当前日期、活跃账本 ID/名称/本位币，以及全部分类 ID 与名称映射。",
        ),
        ToolDescriptor(
            name = "list_ledgers",
            description = "列出用户所有账本的 id、名称和本位币。",
        ),
        ToolDescriptor(
            name = "query_ledger",
            description = "通过隐私网关查询账本流水或分类聚合汇总。可指定 ledger_id、days（最近 N 天，默认 30）、或 from_date/to_date（YYYY-MM-DD）及 limit（默认 30）。",
            optionalParameters = listOf(
                ToolParameterDescriptor("ledger_id", "账本 ID，省略则用当前账本", ToolParameterType.Integer),
                ToolParameterDescriptor("days", "查询最近 N 天，默认 30", ToolParameterType.Integer),
                ToolParameterDescriptor("from_date", "起始日期 YYYY-MM-DD（含）", ToolParameterType.String),
                ToolParameterDescriptor("to_date", "结束日期 YYYY-MM-DD（含）", ToolParameterType.String),
                ToolParameterDescriptor("limit", "最多返回条数，默认 30", ToolParameterType.Integer),
            ),
        ),
    )

    suspend fun run(
        config: AiEndpointConfig,
        history: List<AiChatMessage>,
        onStatus: (String) -> Unit = {},
        onTrace: (AiToolTrace) -> Unit = {},
    ): Result<AiLoopOutcome> = runCatching {
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(clock.nowMillis()).atZone(zone).toLocalDate()
        val systemPrompt = """
            你是 CampusLedger 校园记账助手。今天是 $today（时区 ${zone.id}）。
            当用户询问支出、收入、结余、分类占比或消费趋势时，请主动调用工具查询真实账本数据后再作答，切勿编造金额。
            注意：所有账本金额在工具返回中均以最小单位（分/日元整数）或区间表示，请准确换算为可读金额并用简洁清晰的中文回复。
            如果工具返回权限被拒绝，请友好提示用户在「我的 → AI 助手」开启或授予隐私权限。
        """.trimIndent()

        val client = llmService.createClient(config)
        val model = llmService.buildModel(config)
        val traces = mutableListOf<AiToolTrace>()

        var currentPrompt = prompt("campus-ledger-chat") {
            system(systemPrompt)
            history.forEach { msg ->
                when (msg.role) {
                    "user" -> user(msg.content)
                    "assistant" -> assistant(msg.content)
                }
            }
        }

        try {
            for (step in 1..maxSteps) {
                onStatus(if (step == 1) "思考中…" else "整理分析中（第 $step 步）…")
                val assistantMsg: Message.Assistant = client.execute(currentPrompt, model, toolDescriptors)
                val toolCalls = assistantMsg.parts.filterIsInstance<MessagePart.Tool.Call>()

                if (toolCalls.isEmpty()) {
                    val reply = assistantMsg.textContent().trim().ifBlank { "（模型未返回正文）" }
                    return@runCatching AiLoopOutcome(
                        reply = reply,
                        traces = traces,
                        steps = step,
                    )
                }

                // 完整保留 Koog 返回的 Message.Assistant（含 Reasoning / thoughtSignature / Tool.Call）
                val resultParts = mutableListOf<MessagePart.Tool.Result>()
                for (call in toolCalls) {
                    onStatus("调用工具 ${call.tool}…")
                    val (resultJson, trace) = executeTool(config.agentId, call, zone)
                    traces += trace
                    onTrace(trace)
                    resultParts += MessagePart.Tool.Result(
                        id = call.id,
                        tool = call.tool,
                        output = resultJson,
                        isError = !trace.ok,
                    )
                }
                currentPrompt = currentPrompt.withMessages { old ->
                    old + assistantMsg + Message.User(parts = resultParts, metaInfo = RequestMetaInfo.Empty)
                }
            }
            error("已达到最大推理步数（$maxSteps 步），请尝试缩小提问范围")
        } finally {
            runCatching { client.close() }
        }
    }

    private suspend fun executeTool(
        agentId: String,
        call: MessagePart.Tool.Call,
        zone: ZoneId,
    ): Pair<String, AiToolTrace> {
        val args = runCatching { call.argsJson }.getOrElse { buildJsonObject {} }

        return when (call.tool) {
            "get_context" -> {
                val ledgers = meta.observeLedgers().first()
                val cats = meta.observeCategories().first()
                val activeId = activeLedgerId()
                val active = ledgers.firstOrNull { it.id == activeId } ?: ledgers.firstOrNull()
                val today = Instant.ofEpochMilli(clock.nowMillis()).atZone(zone).toLocalDate()
                val payload = buildJsonObject {
                    put("today", today.toString())
                    put("activeLedgerId", active?.id ?: activeId)
                    put("activeLedgerName", active?.name ?: "校园")
                    put("activeBaseCurrency", active?.baseCurrency ?: "CNY")
                    putJsonArray("categories") {
                        cats.forEach { c ->
                            addJsonObject {
                                put("id", c.id)
                                put("name", c.name)
                                put("kind", c.kind.name)
                            }
                        }
                    }
                }
                val raw = payload.toString()
                raw to AiToolTrace(
                    toolName = "get_context",
                    summary = "读取当前账本与 ${cats.size} 个分类",
                    ok = true,
                    arguments = call.args,
                    resultPreview = raw.take(360),
                )
            }

            "list_ledgers" -> {
                val ledgers = meta.observeLedgers().first()
                val payload = buildJsonObject {
                    putJsonArray("ledgers") {
                        ledgers.forEach { l ->
                            addJsonObject {
                                put("id", l.id)
                                put("name", l.name)
                                put("baseCurrency", l.baseCurrency)
                            }
                        }
                    }
                }
                val raw = payload.toString()
                raw to AiToolTrace(
                    toolName = "list_ledgers",
                    summary = "共 ${ledgers.size} 个账本",
                    ok = true,
                    arguments = call.args,
                    resultPreview = raw.take(360),
                )
            }

            "query_ledger" -> {
                val targetLedgerId = args["ledger_id"]?.jsonPrimitive?.longOrNull ?: activeLedgerId()
                val limit = (args["limit"]?.jsonPrimitive?.intOrNull ?: 30).coerceIn(1, 200)
                val now = clock.nowMillis()
                val fromDate = args["from_date"]?.jsonPrimitive?.contentOrNull?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                val toDate = args["to_date"]?.jsonPrimitive?.contentOrNull?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                val days = (args["days"]?.jsonPrimitive?.longOrNull ?: 30L).coerceIn(1L, 3650L)

                val fromMillis = fromDate?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
                    ?: (now - days * 86_400_000L)
                val toMillis = toDate?.plusDays(1)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
                    ?: (now + 86_400_000L)

                val catsById = meta.observeCategories().first().associateBy { it.id }
                val res = gateway.query(
                    agentId = agentId.ifBlank { "campus-ai" },
                    ledgerId = targetLedgerId,
                    fromMillis = fromMillis,
                    toMillis = toMillis,
                    limit = limit,
                )
                res.fold(
                    onSuccess = { r ->
                        val payload = buildJsonObject {
                            put("status", "ok")
                            put("level", r.level.name)
                            put("precision", r.amountPrecision.name)
                            put("budgetRemaining", r.budgetRemaining)
                            putJsonArray("entries") {
                                r.entries.forEach { e ->
                                    addJsonObject {
                                        put("kind", e.kind.name)
                                        put("category", catsById[e.categoryId]?.name ?: "#${e.categoryId}")
                                        put("currency", e.currency)
                                        e.amountMinor?.let { put("amountMinor", it) }
                                        e.amountLowMinor?.let { put("amountLowMinor", it) }
                                        e.amountHighMinor?.let { put("amountHighMinor", it) }
                                        put("merchant", e.merchant)
                                        put("note", e.note)
                                        put("date", Instant.ofEpochMilli(e.epochMillis).atZone(zone).toLocalDate().toString())
                                    }
                                }
                            }
                            putJsonArray("aggregates") {
                                r.aggregates.forEach { a ->
                                    addJsonObject {
                                        put("kind", a.kind.name)
                                        put("category", catsById[a.categoryId]?.name ?: "#${a.categoryId}")
                                        put("currency", a.currency)
                                        put("count", a.count)
                                        a.amountMinor?.let { put("amountMinor", it) }
                                        a.amountLowMinor?.let { put("amountLowMinor", it) }
                                        a.amountHighMinor?.let { put("amountHighMinor", it) }
                                    }
                                }
                            }
                        }
                        val summary = if (r.aggregates.isNotEmpty()) {
                            "返回 ${r.aggregates.size} 组分类聚合"
                        } else {
                            "返回 ${r.entries.size} 笔 · 剩余预算 ${r.budgetRemaining}"
                        }
                        val raw = payload.toString()
                        raw to AiToolTrace(
                            toolName = "query_ledger",
                            summary = summary,
                            ok = true,
                            arguments = call.args,
                            resultPreview = raw.take(480),
                        )
                    },
                    onFailure = { err ->
                        val payload = buildJsonObject {
                            put("status", "denied")
                            put("reason", err.message ?: "权限被拒绝")
                        }
                        val raw = payload.toString()
                        raw to AiToolTrace(
                            toolName = "query_ledger",
                            summary = "已拦截：${err.message}",
                            ok = false,
                            arguments = call.args,
                            resultPreview = raw.take(240),
                        )
                    },
                )
            }

            else -> {
                val payload = buildJsonObject { put("error", "未知工具: ${call.tool}") }
                payload.toString() to AiToolTrace(call.tool, "未知工具", false)
            }
        }
    }
}
