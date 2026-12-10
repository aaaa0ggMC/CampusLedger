package com.aaaa0ggmc.campusledger.agent

/**
 * 披露等级。由授权方写在 [AgentGrant] 上，查询参数不能自行提升。
 *
 * - [AGGREGATE_ONLY]：只给按分类聚合，绝不含逐笔（对应旧项目的 count）。
 * - [MASKED]：逐笔，但商户/备注里的手机号、证件、卡号、姓名片段打码，金额按精度模糊。
 * - [FULL]：逐笔原文，金额仍按授权上的精度处理。
 */
enum class DisclosureLevel {
    AGGREGATE_ONLY,
    MASKED,
    FULL,
}

/**
 * 金额模糊精度。与披露等级独立：即使 [DisclosureLevel.FULL] 也可以只给区间。
 *
 * 取整与区间都以「100 个最小单位 = 1 元」计算（CNY 等 2 位小数币种）。
 */
enum class AmountPrecision {
    /** 原样返回最小单位。 */
    EXACT,

    /** 四舍五入到元。 */
    YUAN,

    /** 只给出区间，不给点值。 */
    RANGE,
}

/**
 * 一个 Agent 的授权。一个 agentId 对应一条授权；更新走 [GrantStore.put]。
 *
 * 时间窗是半开区间 [fromMillis, toMillis)，与账本查询一致。
 * [expiresAtMillis] 是授权本身的失效时刻（now >= expiresAt 即失效），与数据时间窗不是一回事。
 * [maxRows] 是本会话可披露的逐笔条数上限；聚合查询不占用。
 */
data class AgentGrant(
    val agentId: String,
    val ledgerIds: Set<Long>,
    val level: DisclosureLevel,
    val fromMillis: Long,
    val toMillis: Long,
    val amountPrecision: AmountPrecision,
    val maxRows: Int,
    val expiresAtMillis: Long? = null,
    val revoked: Boolean = false,
)
