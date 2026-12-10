package com.aaaa0ggmc.campusledger.core

import kotlinx.coroutines.flow.Flow

/** 时间与时区一律注入，业务逻辑不得直接读系统时钟（便于测试与迁移）。 */
interface Clock {
    fun nowMillis(): Long
    fun zoneOffsetSeconds(atMillis: Long): Int
}

/** 汇率提供方：默认实现与用户自配接口都实现它，业务层不关心来源。 */
interface RateProvider {
    suspend fun fetch(base: String): Result<Map<String, Double>>
}

/** 一个待入账的外部条目（尚未入库），由各 ImportSource 产出。 */
data class ImportedEntry(
    val kind: EntryKind,
    val amount: Money,
    val merchant: String,
    val note: String,
    val epochMillis: Long,
    val categoryHint: String?,
    val dedupKey: String,
    val source: EntrySource,
)

/** 导入来源（HUST/支付宝/微信/通知读取…）：统一契约，来源之间互不依赖，可独立增删。 */
interface ImportSource {
    val id: String
    val source: EntrySource
    /** 文件型来源传入 bytes；联网/监听型来源忽略 input。 */
    suspend fun load(input: ByteArray?): Result<List<ImportedEntry>>
}

/** 授权判定/审计的存取端口，网关不关心存在哪。 */
data class AuditRecord(val agentId: String, val atMillis: Long, val action: String, val detail: String)

interface AuditLog {
    suspend fun append(r: AuditRecord)
    fun observe(agentId: String?): Flow<List<AuditRecord>>
}
