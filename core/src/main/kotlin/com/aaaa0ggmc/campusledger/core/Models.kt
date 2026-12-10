package com.aaaa0ggmc.campusledger.core

/** 金额一律整数最小单位 + ISO 4217 币种码，禁止用浮点存钱。 */
data class Money(val minor: Long, val currency: String)

enum class EntryKind { EXPENSE, INCOME, TRANSFER }
enum class EntrySource { MANUAL, SUBSCRIPTION, HUST, ALIPAY, WECHAT, NOTIFICATION, AGENT }
enum class EntryStatus { CONFIRMED, PENDING }

data class Ledger(val id: Long, val name: String, val baseCurrency: String)

data class Category(val id: Long, val name: String, val icon: String, val kind: EntryKind)

data class Account(val id: Long, val name: String, val currency: String)

/**
 * 一笔流水。original = 用户输入的原币种金额；base = 折算为账本本位币的金额；
 * rateSnapshot = 记账当时 original→base 的汇率（保存后不随汇率更新改变）。
 */
data class Entry(
    val id: Long,
    val ledgerId: Long,
    val kind: EntryKind,
    val original: Money,
    val base: Money,
    val rateSnapshot: Double,
    val categoryId: Long,
    val accountId: Long?,
    val merchant: String,
    val note: String,
    val epochMillis: Long,
    val source: EntrySource,
    val status: EntryStatus,
    val dedupKey: String?,
    val subscriptionId: Long?,
    val deleted: Boolean,
    val revision: Int,
)

enum class Period { WEEKLY, MONTHLY, QUARTERLY, YEARLY }

/** 周期性订阅：到期自动生成 Entry（source=SUBSCRIPTION）。 */
data class Subscription(
    val id: Long,
    val ledgerId: Long,
    val name: String,
    val amount: Money,
    val categoryId: Long,
    val accountId: Long?,
    val period: Period,
    val everyN: Int,
    val nextDueEpochDay: Long,
    val active: Boolean,
)

data class ExchangeRate(val from: String, val to: String, val rate: Double, val fetchedAtMillis: Long)
