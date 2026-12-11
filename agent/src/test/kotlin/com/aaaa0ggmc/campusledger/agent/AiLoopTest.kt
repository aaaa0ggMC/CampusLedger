package com.aaaa0ggmc.campusledger.agent

import com.aaaa0ggmc.campusledger.core.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AiLoopTest {

    @Test
    fun customHeadersInjectedAndOverrideCaseInsensitively() = runTest {
        var capturedAuth: String? = null
        var capturedCustom: String? = null
        var capturedUrl: String? = null

        val mockEngine = MockEngine { req ->
            capturedUrl = req.url.toString()
            capturedAuth = req.headers[HttpHeaders.Authorization]
            capturedCustom = req.headers["X-Proxy-Tag"]
            respond(
                content = """{"object":"list","data":[{"id":"gpt-4o-mini"},{"id":"gpt-4.1"}]}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val service = KoogLlmService { HttpClient(mockEngine) }
        val cfg = AiEndpointConfig(
            provider = AiProvider.OPENAI,
            baseUrl = "https://relay.example.com/v1",
            apiKey = "orig-key",
            model = "gpt-4o-mini",
            customHeaders = mapOf(
                "authorization" to "Bearer overridden-token",
                "X-Proxy-Tag" to "campus-ledger",
            ),
        )

        val models = service.fetchModels(cfg).getOrThrow()
        assertEquals(listOf("gpt-4.1", "gpt-4o-mini"), models)
        assertEquals("https://relay.example.com/v1/models", capturedUrl)
        assertEquals("Bearer overridden-token", capturedAuth)
        assertEquals("campus-ledger", capturedCustom)
    }

    @Test
    fun baseUrlWithoutV1AppendsV1ModelsAutomatically() = runTest {
        var capturedUrl: String? = null
        val mockEngine = MockEngine { req ->
            capturedUrl = req.url.toString()
            respond(
                content = """{"object":"list","data":[{"id":"qwen2.5:7b"}]}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val service = KoogLlmService { HttpClient(mockEngine) }
        val cfg = AiEndpointConfig(
            provider = AiProvider.OPENAI,
            baseUrl = "http://192.168.1.10:11434",
            apiKey = "ollama",
            model = "qwen2.5:7b",
        )
        val models = service.fetchModels(cfg).getOrThrow()
        assertEquals(listOf("qwen2.5:7b"), models)
        assertEquals("http://192.168.1.10:11434/v1/models", capturedUrl)
    }

    @Test
    fun parseAndFormatCustomHeadersRoundTrip() {
        val parsed = parseCustomHeadersText(
            """
            # comment
            X-Title: CampusLedger
            HTTP-Referer: https://campus.local
            invalid-line
            """.trimIndent(),
        )
        assertEquals(mapOf("X-Title" to "CampusLedger", "HTTP-Referer" to "https://campus.local"), parsed)
        assertTrue(formatCustomHeadersText(parsed).contains("X-Title: CampusLedger"))
    }

    @Test
    fun agentLoopExecutesToolThroughPrivacyGateway() = runTest {
        var callCount = 0
        val mockEngine = MockEngine { _ ->
            callCount++
            if (callCount == 1) {
                respond(
                    content = """
                        {
                          "id": "chatcmpl-1",
                          "object": "chat.completion",
                          "created": 1700000000,
                          "model": "gpt-4o-mini",
                          "choices": [{
                            "index": 0,
                            "message": {
                              "role": "assistant",
                              "content": null,
                              "tool_calls": [{
                                "id": "call_1",
                                "type": "function",
                                "function": {
                                  "name": "query_ledger",
                                  "arguments": "{\"days\":7}"
                                }
                              }]
                            },
                            "finish_reason": "tool_calls"
                          }]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            } else {
                respond(
                    content = """
                        {
                          "id": "chatcmpl-2",
                          "object": "chat.completion",
                          "created": 1700000001,
                          "model": "gpt-4o-mini",
                          "choices": [{
                            "index": 0,
                            "message": {
                              "role": "assistant",
                              "content": "最近 7 天共支出 25 元。"
                            },
                            "finish_reason": "stop"
                          }]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        }

        val now = 1_765_400_000_000L
        val clock = object : Clock {
            override fun nowMillis(): Long = now
            override fun zoneOffsetSeconds(atMillis: Long): Int = 8 * 3600
        }
        val money = Money(2500L, "CNY")
        val entriesRepo = FakeEntryRepo(
            listOf(
                Entry(
                    id = 1L,
                    ledgerId = 1L,
                    kind = EntryKind.EXPENSE,
                    original = money,
                    base = money,
                    rateSnapshot = 1.0,
                    categoryId = 1L,
                    accountId = 1L,
                    epochMillis = now - 3600_000L,
                    merchant = "西一食堂",
                    note = "午饭",
                    source = EntrySource.MANUAL,
                    status = EntryStatus.CONFIRMED,
                    dedupKey = null,
                    subscriptionId = null,
                    deleted = false,
                    revision = 0,
                ),
            ),
        )
        val grantStore = InMemoryGrantStore().apply {
            put(
                AgentGrant(
                    agentId = "campus-ai",
                    ledgerIds = setOf(1L),
                    level = DisclosureLevel.MASKED,
                    fromMillis = 0L,
                    toMillis = Long.MAX_VALUE,
                    amountPrecision = AmountPrecision.YUAN,
                    maxRows = 50,
                ),
            )
        }
        val audit = FakeAuditLog()
        val gateway = AgentGateway(entriesRepo, grantStore, audit, clock)
        val loop = AiAgentLoop(
            llmService = KoogLlmService { HttpClient(mockEngine) },
            gateway = gateway,
            meta = FakeMetaRepo(),
            clock = clock,
            activeLedgerId = { 1L },
        )

        val outcome = loop.run(
            config = AiEndpointConfig(
                provider = AiProvider.OPENAI,
                baseUrl = "https://api.openai.com/v1",
                apiKey = "test-key",
                model = "gpt-4o-mini",
                agentId = "campus-ai",
            ),
            history = listOf(AiChatMessage("user", "最近7天花了多少钱？")),
        ).getOrThrow()

        assertEquals(2, outcome.steps)
        assertEquals("最近 7 天共支出 25 元。", outcome.reply)
        assertEquals(1, outcome.traces.size)
        assertTrue(outcome.traces.first().ok)
        assertEquals("query_ledger", outcome.traces.first().toolName)
    }

    private class FakeEntryRepo(private val list: List<Entry>) : EntryRepository {
        override fun observeEntries(ledgerId: Long, fromMillis: Long, toMillis: Long): Flow<List<Entry>> =
            flowOf(list.filter { it.ledgerId == ledgerId && it.epochMillis in fromMillis until toMillis })
        override fun observeDaySummaries(ledgerId: Long, fromEpochDay: Long, toEpochDay: Long): Flow<List<DaySummary>> =
            flowOf(emptyList())
        override suspend fun add(entry: Entry): Long = 1L
        override suspend fun update(entry: Entry) {}
        override suspend fun softDelete(id: Long) {}
        override suspend fun restore(id: Long) {}
        override suspend fun addIfAbsent(entry: Entry): Boolean = true
    }

    private class FakeMetaRepo : MetaRepository {
        override fun observeLedgers(): Flow<List<Ledger>> = flowOf(listOf(Ledger(1L, "校园", "CNY")))
        override fun observeAccounts(): Flow<List<Account>> = flowOf(listOf(Account(1L, "校园卡", "CNY")))
        override fun observeCategories(): Flow<List<Category>> = flowOf(listOf(Category(1L, "餐饮", "dining", EntryKind.EXPENSE)))
        override suspend fun addLedger(name: String, baseCurrency: String): Long = 2L
        override suspend fun addAccount(name: String, currency: String): Long = 2L
        override suspend fun ensureDefaults() {}
    }

    private class FakeAuditLog : AuditLog {
        private val flow = MutableStateFlow<List<AuditRecord>>(emptyList())
        override suspend fun append(record: AuditRecord) { flow.value = flow.value + record }
        override fun observe(agentId: String?): Flow<List<AuditRecord>> = flow
    }
}
