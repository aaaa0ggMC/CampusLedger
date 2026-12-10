package com.aaaa0ggmc.campusledger.agent

/**
 * 纯函数打码。同样的输入永远得到同样的输出，方便测试，也避免引入密钥文件。
 *
 * 这不是加密：短姓名（「张*」）仍可能被猜到。它只挡住原文里的手机号、证件号、
 * 卡号和姓名片段，使 MASKED 等级不会把这些标识直接送进模型上下文。
 *
 * 金额区间按绝对值分桶，再把符号加回去。负数区间满足：
 * `abs(low) <= abs(actual) < abs(high)`（high 为 null 表示无上界），
 * 且 low/high 与金额同号（0 视为非负）。
 */
object Redactor {
    data class RedactedAmount(
        val minor: Long?,
        val lowMinor: Long?,
        val highMinor: Long?,
    )

    /** 区间左端（含），单位：最小货币单位。最后一档没有上界。 */
    val RANGE_EDGES: LongArray = longArrayOf(0L, 1_000L, 5_000L, 10_000L, 50_000L, 100_000L, 500_000L)

    fun redactText(text: String, level: DisclosureLevel): String = when (level) {
        DisclosureLevel.FULL -> text
        DisclosureLevel.AGGREGATE_ONLY -> ""
        DisclosureLevel.MASKED -> maskIdentifiers(toHalfWidthDigits(text))
    }

    fun redactAmount(minor: Long, precision: AmountPrecision): RedactedAmount = when (precision) {
        AmountPrecision.EXACT -> RedactedAmount(minor, null, null)
        AmountPrecision.YUAN -> RedactedAmount(roundToYuan(minor), null, null)
        AmountPrecision.RANGE -> amountRange(minor)
    }

    private fun maskIdentifiers(text: String): String {
        var out = text
        out = ID18.replace(out) { maskTail(it.value) }
        out = ID15.replace(out) { maskTail(it.value) }
        out = PHONE.replace(out) { maskPhone(it.value) }
        out = LONG_NUMBER.replace(out) { maskTail(it.value) }
        out = LABELED_NAME.replace(out) { m ->
            m.value.replace(m.groupValues[2], maskName(m.groupValues[2]))
        }
        out = HONORIFIC.replace(out) { m ->
            val head = m.groupValues[1]
            val tail = m.groupValues[2]
            if (head.length == 1 && head[0] in SURNAMES || isPersonalName(head)) {
                maskName(head) + tail
            } else {
                m.value
            }
        }
        out = ENGLISH_NAME.replace(out) { m ->
            maskLatin(m.groupValues[1]) + " " + maskLatin(m.groupValues[2])
        }
        out = CJK_TOKEN.replace(out) { m ->
            val token = m.groupValues[1]
            if (isPersonalName(token)) maskName(token) else token
        }
        return out
    }

    /** 半角数字。全角数字不先归一化的话，手机会整段漏过去。 */
    internal fun toHalfWidthDigits(text: String): String = buildString(text.length) {
        for (ch in text) {
            when (ch) {
                in '\uFF10'..'\uFF19' -> append('0' + (ch - '\uFF10'))
                '\uFF38', '\uFF58' -> append('X')
                else -> append(ch)
            }
        }
    }

    private fun maskPhone(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        val core = when {
            digits.length >= 11 && digits.takeLast(11).let { it[0] == '1' && it[1] in '3'..'9' } -> digits.takeLast(11)
            else -> digits
        }
        if (core.length < 7) return "*".repeat(raw.length.coerceAtLeast(1))
        return core.take(3) + "****" + core.takeLast(4)
    }

    private fun maskTail(raw: String, tail: Int = 4): String {
        val compact = raw.filter { it.isDigit() || it == 'X' || it == 'x' }
        val body = compact.ifEmpty { raw }
        val keep = body.takeLast(tail.coerceAtMost(body.length))
        val stars = (body.length - keep.length).coerceAtLeast(1)
        return "*".repeat(stars) + keep
    }

    private fun maskLatin(word: String): String {
        if (word.isEmpty()) return "*"
        return word.take(1) + "*".repeat((word.length - 1).coerceAtLeast(1))
    }

    internal fun maskName(name: String): String {
        if (name.isEmpty()) return "*"
        val keep = if (name.length >= 2 && name.take(2) in COMPOUND_SURNAMES) 2 else 1
        val stars = (name.length - keep).coerceAtLeast(1)
        return name.take(keep) + "*".repeat(stars)
    }

    internal fun isPersonalName(token: String): Boolean {
        if (token.length !in 2..4 || token.any { it !in '\u4e00'..'\u9fff' }) return false
        if (token.take(2) in COMPOUND_SURNAMES) return token.length in 3..4
        return token[0] in SURNAMES && token.length in 2..3
    }

    private fun roundToYuan(minor: Long): Long {
        if (minor == 0L) return 0L
        val neg = minor < 0
        val abs = if (minor == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(minor)
        val yuan = (abs + 50L) / 100L
        val rounded = yuan * 100L
        return if (neg) -rounded else rounded
    }

    private fun amountRange(minor: Long): RedactedAmount {
        val neg = minor < 0
        val abs = if (minor == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(minor)
        var index = RANGE_EDGES.indexOfLast { abs >= it }
        if (index < 0) index = 0
        val low = RANGE_EDGES[index]
        val high = RANGE_EDGES.getOrNull(index + 1)
        return if (!neg) {
            RedactedAmount(null, low, high)
        } else {
            RedactedAmount(null, high?.let { -it }, -low)
        }
    }

    private val ID18 = Regex(
        """(?<!\d)[1-9]\d{5}(?:18|19|20)\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\d|3[01])\d{3}[\dXx](?!\d)""",
    )
    private val ID15 = Regex(
        """(?<!\d)[1-9]\d{7}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\d|3[01])\d{3}(?!\d)""",
    )
    private val PHONE = Regex(
        """(?<!\d)(?:\+?86[\s-]?)?1[3-9]\d[\s-]?\d{4}[\s-]?\d{4}(?!\d)""",
    )

    /** 卡号、座机、单号等长数字。手机号和证件号先替换，避免被这里吞掉。 */
    private val LONG_NUMBER = Regex("""(?<!\d)(?:\d[ \t-]?){7,}\d(?!\d)""")
    private val LABELED_NAME = Regex(
        """(姓名|名字|收款人|付款人|户名|持卡人|真实姓名|户主)\s*[:：]?\s*([\u4e00-\u9fff]{2,4})""",
    )
    private val HONORIFIC = Regex("""([\u4e00-\u9fff]{1,3})(先生|女士|小姐|同学|老师)""")
    private val ENGLISH_NAME = Regex("""\b([A-Z][a-z]{1,20})\s+([A-Z][a-z]{1,20})\b""")
    private val CJK_TOKEN = Regex("""(?<![\u4e00-\u9fff])([\u4e00-\u9fff]{2,4})(?![\u4e00-\u9fff])""")

    private val COMPOUND_SURNAMES = setOf(
        "欧阳", "司马", "上官", "诸葛", "司徒", "夏侯", "皇甫", "尉迟", "公孙", "慕容",
        "宇文", "长孙", "独孤", "东方", "赫连", "南宫", "万俟", "闻人", "端木", "太史",
        "司空", "司寇", "子车", "颛孙", "拓跋", "令狐", "段干", "百里", "呼延", "东郭",
        "南门", "西门", "第五", "仲孙", "钟离", "鲜于",
    )

    /** 百家姓单字。未收录的姓只在「姓名：」这类显式标签下打码。 */
    private val SURNAMES: Set<Char> =
        "赵钱孙李周吴郑王冯陈褚卫蒋沈韩杨朱秦尤许何吕施张孔曹严华金魏陶姜戚谢邹喻柏水窦章云苏潘葛奚范彭郎鲁韦昌马苗凤花方俞任袁柳鲍史唐费廉岑薛雷贺倪汤滕殷罗毕郝邬安常乐于时傅卞齐康伍余元卜顾孟平黄穆萧尹姚邵湛汪祁毛禹狄米贝明臧计成戴谈宋茅庞熊纪舒屈项祝董梁杜阮蓝闵席季贾路娄江童颜郭梅盛林钟徐邱骆高夏蔡田胡凌霍虞万柯管卢莫经房裘缪干解应宗丁宣邓郁单杭洪包诸左石崔吉龚程邢裴陆荣翁荀羊甄家封芮储靳邴松井段富巫乌焦巴弓牧隗山谷车侯宓蓬全郗班仰秋仲伊宫宁仇栾暴甘钭厉戎祖武符刘景詹束龙叶幸司韶郜黎蓟薄印宿白怀蒲邰从鄂索咸籍赖卓蔺屠蒙池乔阴胥能苍双闻莘党翟谭贡劳逄姬申扶堵冉宰郦雍郤璩桑桂濮牛寿通边扈燕冀郏浦尚农温别庄晏柴瞿阎充慕连茹习宦艾鱼容向古易慎戈廖庾终暨居衡步都耿满弘匡国文寇广禄阙东欧殳沃利蔚越夔隆师巩厍聂晁勾敖融冷訾辛阚那简饶空曾沙乜养鞠须丰巢关蒯相查后荆红游竺权逯盖益桓公"
            .toSet()
}
