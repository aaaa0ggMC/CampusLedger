package com.aaaa0ggmc.campusledger.importers

import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import java.util.zip.ZipException

/**
 * 零依赖 xlsx 读取：xlsx 是 zip 包着 SpreadsheetML。只取共享字符串表和单元格值，
 * 表样式、公式缓存、图表都不碰。压缩只认 store(0) 与 deflate(8)。
 */
class XlsxError(message: String) : IllegalArgumentException(message)

object Xlsx {
    private const val EOCD_SIGNATURE = 0x06054b50
    private const val CENTRAL_SIGNATURE = 0x02014b50
    private const val LOCAL_SIGNATURE = 0x04034b50

    private val entities = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'")
    private val entityRe = Regex("""&(#x?[0-9a-fA-F]+|[a-zA-Z]+);""")
    private val textRunRe = Regex("""<t(?:\s[^>]*)?>([\s\S]*?)</t>""")
    private val siRe = Regex("""<si(?:\s[^>]*)?>([\s\S]*?)</si>""")
    private val rowRe = Regex("""<row([^>]*)>([\s\S]*?)</row>""")
    private val cellRe = Regex("""<c([^>/]*?)(?:/>|>([\s\S]*?)</c>)""")
    private val relRe = Regex("""<Relationship\b([^>]*)/?>""")
    private val sheetRe = Regex("""<sheet\b([^>]*)/?>""")

    data class Sheet(val name: String, val rows: List<List<String>>)
    data class Workbook(val sheets: List<Sheet>, val sheetNames: List<String>)

    fun isXlsx(buffer: ByteArray): Boolean =
        buffer.size > 4 && buffer[0] == 0x50.toByte() && buffer[1] == 0x4b.toByte()

    /**
     * Excel 序列号 → 'YYYY-MM-DD HH:MM:SS'。序号 1 是 1900-01-01；
     * Excel 把 1900 当成闰年，所以 60 之前要少算一天。
     */
    fun excelSerialToDateTime(serial: String): String? {
        val value = serial.toDoubleOrNull() ?: return null
        if (!value.isFinite() || value <= 0.0) return null
        val days = if (value > 60.0) value - 1.0 else value
        val whole = kotlin.math.floor(days).toLong()
        val epoch = java.time.LocalDate.of(1899, 12, 31).plusDays(whole)
        val fraction = kotlin.math.round((value % 1.0) * 86400.0).toInt()
        val hour = fraction / 3600
        val minute = (fraction % 3600) / 60
        val second = fraction % 60
        fun pad(n: Int) = n.toString().padStart(2, '0')
        return "${epoch.year.toString().padStart(4, '0')}-${pad(epoch.monthValue)}-${pad(epoch.dayOfMonth)} " +
            "${pad(hour)}:${pad(minute)}:${pad(second)}"
    }

    fun read(buffer: ByteArray, sheet: String? = null): Workbook {
        val entries = readZipEntries(buffer)
        val workbookXml = readZipEntry(entries, "xl/workbook.xml")?.toString(StandardCharsets.UTF_8) ?: ""
        val relsXml = readZipEntry(entries, "xl/_rels/workbook.xml.rels")?.toString(StandardCharsets.UTF_8) ?: ""

        val rels = linkedMapOf<String, String>()
        for (match in relRe.findAll(relsXml)) {
            val id = attr(match.groupValues[1], "Id") ?: continue
            val target = attr(match.groupValues[1], "Target") ?: continue
            rels[id] = target
        }

        val metas = mutableListOf<Pair<String, String?>>()
        for (match in sheetRe.findAll(workbookXml)) {
            val name = decodeXmlEntities(attr(match.groupValues[1], "name") ?: "")
            val relId = attr(match.groupValues[1], "r:id")
                ?: Regex("""r:id="([^"]+)"""").find(match.value)?.groupValues?.get(1)
            metas.add(name to relId)
        }
        if (metas.isEmpty()) {
            for (key in entries.keys) {
                if (key.matches(Regex("""xl/worksheets/sheet\d+\.xml"""))) {
                    metas.add((key.substringAfterLast('/')) to null)
                }
            }
        }

        val shared = parseSharedStrings(readZipEntry(entries, "xl/sharedStrings.xml")?.toString(StandardCharsets.UTF_8) ?: "")
        val output = mutableListOf<Sheet>()
        for ((name, relId) in metas) {
            if (sheet != null && name != sheet) continue
            val fromRel = relId?.let { resolveSheetTarget(rels[it]) }
            val path = when {
                fromRel != null && entries.containsKey(fromRel) -> fromRel
                relId == null && entries.containsKey("xl/$name") -> "xl/$name"
                else -> entries.keys.firstOrNull { it.matches(Regex("""xl/worksheets/sheet\d+\.xml""")) }
            } ?: continue
            val xml = readZipEntry(entries, path)?.toString(StandardCharsets.UTF_8) ?: ""
            output.add(Sheet(name.ifEmpty { path }, parseSheetRows(xml, shared)))
        }
        return Workbook(output, metas.map { it.first })
    }

    fun parseSharedStrings(xml: String): List<String> =
        siRe.findAll(xml).map { collectText(it.groupValues[1]) }.toList()

    fun parseSheetRows(xml: String, sharedStrings: List<String> = emptyList()): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        for (rowMatch in rowRe.findAll(xml)) {
            val cells = mutableListOf<String>()
            var nextIndex = 0
            for (cellMatch in cellRe.findAll(rowMatch.groupValues[2])) {
                val attrs = cellMatch.groupValues[1]
                val inner = cellMatch.groupValues.getOrElse(2) { "" }
                val ref = Regex("""\br="([A-Za-z]+\d+)"""").find(attrs)?.groupValues?.get(1)
                val type = Regex("""\bt="([^"]+)"""").find(attrs)?.groupValues?.get(1) ?: "n"
                val index = if (ref != null) columnIndex(ref) else nextIndex
                if (index == null) continue
                while (cells.size < index) cells.add("")
                if (index == cells.size) cells.add(readCell(type, inner, sharedStrings))
                else cells[index] = readCell(type, inner, sharedStrings)
                nextIndex = index + 1
            }
            rows.add(cells)
        }
        return rows
    }

    fun decodeXmlEntities(text: String): String =
        entityRe.replace(text) { match ->
            val body = match.groupValues[1]
            if (body.startsWith("#")) {
                val code = if (body.length > 1 && (body[1] == 'x' || body[1] == 'X')) {
                    body.substring(2).toIntOrNull(16)
                } else {
                    body.substring(1).toIntOrNull()
                }
                if (code != null && code in 0..0x10FFFF) String(Character.toChars(code)) else match.value
            } else {
                entities[body] ?: match.value
            }
        }

    internal fun readZipEntries(buffer: ByteArray): Map<String, ZipMeta> {
        val eocd = findEocd(buffer)
        val count = u16(buffer, eocd + 10)
        var offset = u32(buffer, eocd + 16).toInt()
        if (offset < 0 || offset > buffer.size) throw XlsxError("zip 中央目录偏移损坏")
        val entries = linkedMapOf<String, ZipMeta>()
        for (index in 0 until count) {
            if (offset + 46 > buffer.size || u32(buffer, offset) != CENTRAL_SIGNATURE.toLong()) {
                throw XlsxError("zip 中央目录第 $index 条记录损坏")
            }
            val method = u16(buffer, offset + 10)
            val compressedSize = u32(buffer, offset + 20)
            val nameLength = u16(buffer, offset + 28)
            val extraLength = u16(buffer, offset + 30)
            val commentLength = u16(buffer, offset + 32)
            val localOffset = u32(buffer, offset + 42)
            if (compressedSize == 0xffffffffL || localOffset == 0xffffffffL) {
                throw XlsxError("暂不支持 zip64 格式的 xlsx，请用 Excel/WPS 另存为普通 xlsx 后重试")
            }
            val nameStart = offset + 46
            if (nameStart + nameLength > buffer.size) throw XlsxError("zip 文件名越界")
            val name = String(buffer, nameStart, nameLength, StandardCharsets.UTF_8)
            entries[name] = ZipMeta(method, compressedSize.toInt(), localOffset.toInt(), buffer)
            offset += 46 + nameLength + extraLength + commentLength
        }
        return entries
    }

    internal class ZipMeta(val method: Int, val compressedSize: Int, val localOffset: Int, val buffer: ByteArray)

    private fun readZipEntry(entries: Map<String, ZipMeta>, name: String): ByteArray? {
        val entry = entries[name] ?: return null
        val buffer = entry.buffer
        val local = entry.localOffset
        if (local < 0 || local + 30 > buffer.size || u32(buffer, local) != LOCAL_SIGNATURE.toLong()) {
            throw XlsxError("zip 本地头损坏: $name")
        }
        val nameLength = u16(buffer, local + 26)
        val extraLength = u16(buffer, local + 28)
        val start = local + 30 + nameLength + extraLength
        val end = start + entry.compressedSize
        if (start < 0 || end > buffer.size) throw XlsxError("zip 数据越界: $name")
        val raw = buffer.copyOfRange(start, end)
        return when (entry.method) {
            0 -> raw
            8 -> inflate(raw, name)
            else -> throw XlsxError("不支持的 zip 压缩方式 ${entry.method}（文件 $name）")
        }
    }

    private fun inflate(raw: ByteArray, name: String): ByteArray {
        // xlsx 的 method 8 是 raw deflate（无 zlib 头），与 Node inflateRawSync 一致。
        val inflater = Inflater(true)
        try {
            InflaterInputStream(ByteArrayInputStream(raw), inflater).use { return it.readBytes() }
        } catch (e: Exception) {
            throw XlsxError("解压失败 $name：${e.message}")
        } finally {
            inflater.end()
        }
    }

    private fun findEocd(buffer: ByteArray): Int {
        val min = maxOf(0, buffer.size - 65557)
        var i = buffer.size - 22
        while (i >= min) {
            if (i + 4 <= buffer.size && u32(buffer, i) == EOCD_SIGNATURE.toLong()) return i
            i -= 1
        }
        throw XlsxError("不是有效的 zip/xlsx 文件（找不到中央目录）")
    }

    private fun collectText(xml: String): String =
        textRunRe.findAll(xml).joinToString("") { decodeXmlEntities(it.groupValues[1]) }

    private fun columnIndex(ref: String): Int? {
        val letters = Regex("""^([A-Za-z]+)""").find(ref)?.groupValues?.get(1) ?: return null
        var index = 0
        for (ch in letters.uppercase()) index = index * 26 + (ch.code - 64)
        return index - 1
    }

    private fun readCell(type: String, inner: String, sharedStrings: List<String>): String {
        if (type == "inlineStr") return collectText(inner)
        val raw = Regex("""<v[^>]*>([\s\S]*?)</v>""").find(inner)?.let { decodeXmlEntities(it.groupValues[1]) } ?: ""
        return when (type) {
            "s" -> sharedStrings.getOrElse(raw.toIntOrNull() ?: -1) { "" }
            "str" -> raw
            "b" -> if (raw == "1") "TRUE" else "FALSE"
            "e" -> raw
            else -> raw
        }
    }

    private fun resolveSheetTarget(target: String?): String? {
        if (target.isNullOrEmpty()) return null
        val normalized = target.removePrefix("/")
        return if (normalized.startsWith("xl/")) normalized else "xl/$normalized"
    }

    private fun attr(attrs: String, name: String): String? =
        Regex("""\b${Regex.escape(name)}="([^"]*)"""").find(attrs)?.groupValues?.get(1)

    private fun u16(buf: ByteArray, offset: Int): Int =
        (buf[offset].toInt() and 0xff) or ((buf[offset + 1].toInt() and 0xff) shl 8)

    private fun u32(buf: ByteArray, offset: Int): Long =
        (buf[offset].toLong() and 0xff) or
            ((buf[offset + 1].toLong() and 0xff) shl 8) or
            ((buf[offset + 2].toLong() and 0xff) shl 16) or
            ((buf[offset + 3].toLong() and 0xff) shl 24)
}
