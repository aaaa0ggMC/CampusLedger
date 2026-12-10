package com.aaaa0ggmc.campusledger.importers.hust

import com.aaaa0ggmc.campusledger.core.EntrySource
import com.aaaa0ggmc.campusledger.core.ImportSource
import com.aaaa0ggmc.campusledger.core.ImportedEntry

/**
 * HUST 一卡通导入来源，实现统一的 :core ImportSource 契约。
 */
class HustCardSource(
    val ecard: HustEcardClient,
    private val defaultMonths: Int = 3,
) : ImportSource {
    override val id: String = "hust"
    override val source: EntrySource = EntrySource.HUST

    override suspend fun load(input: ByteArray?): Result<List<ImportedEntry>> =
        ecard.fetchRecentMonths(monthCount = defaultMonths)
}
