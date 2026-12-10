package com.aaaa0ggmc.campusledger

import com.aaaa0ggmc.campusledger.core.*
import com.aaaa0ggmc.campusledger.fake.FakeStore

/** 组装根：UI 只通过这里拿到 :core 的接口。:data 就绪后只改这一个文件。 */
object AppGraph {
    private val store by lazy { FakeStore() }
    val entries: EntryRepository get() = store
    val meta: MetaRepository get() = store
    val subscriptions: SubscriptionRepository get() = store
    const val LEDGER_ID = 1L
    const val BASE = "CNY"
}

/** 占位汇率（→CNY），RateRepository 接入前使用。 */
object PlaceholderRates {
    val toCny = mapOf("CNY" to 1.0, "USD" to 7.2, "EUR" to 7.8, "JPY" to 0.048, "HKD" to 0.92)
    val currencies = toCny.keys.toList()
}
