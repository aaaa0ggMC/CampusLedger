#!/usr/bin/env python3
"""Generate CampusLedger end-to-end mock fixtures (stdlib only).

Outputs, under --out (default /tmp/campusledger_mock):
  seed.sql              Room SQLite seed matching Entities.kt
  mock_alipay_utf8.csv  Alipay electronic receipt (UTF-8)
  mock_wechat.xlsx      WeChat bill workbook (OOXML, zipfile)
"""

from __future__ import annotations

import argparse
import json
import zipfile
from datetime import datetime, timedelta, timezone
from pathlib import Path
from xml.sax.saxutils import escape

SHANGHAI = timezone(timedelta(hours=8))

# 1 USD 兑目标币种。cross rate(from -> to) = USD_PER[to] / USD_PER[from]。
USD_PER = {
    "USD": 1.0,
    "CNY": 7.25,
    "JPY": 149.48453608247422,  # 7.25 / 0.0485
    "HKD": 7.7790,  # 7.25 / 0.932  (approx; exact below via explicit pairs)
    "EUR": 0.9235668789808917,  # 7.25 / 7.85
}

# 题面指定的直达汇率，优先于桥接值。
EXPLICIT_RATES = {
    ("USD", "CNY"): 7.25,
    ("JPY", "CNY"): 0.0485,
    ("HKD", "CNY"): 0.932,
    ("EUR", "CNY"): 7.85,
    ("CNY", "JPY"): 1.0 / 0.0485,
}

ZERO_DECIMAL = {"JPY", "KRW"}


def digits(currency: str) -> int:
    return 0 if currency.upper() in ZERO_DECIMAL else 2


def rate_of(src: str, dst: str) -> float:
    src, dst = src.upper(), dst.upper()
    if src == dst:
        return 1.0
    explicit = EXPLICIT_RATES.get((src, dst))
    if explicit is not None:
        return explicit
    return USD_PER[dst] / USD_PER[src]


def to_minor(amount: float, currency: str) -> int:
    scale = 10 ** digits(currency)
    return int(round(amount * scale))


def shanghai(year: int, month: int, day: int, hour: int, minute: int, second: int = 0) -> int:
    return int(datetime(year, month, day, hour, minute, second, tzinfo=SHANGHAI).timestamp() * 1000)


def epoch_day(year: int, month: int, day: int) -> int:
    """LocalDate.toEpochDay(): days since 1970-01-01, civil date, no timezone."""
    return (datetime(year, month, day) - datetime(1970, 1, 1)).days


def sql_str(value: str) -> str:
    return "'" + value.replace("'", "''") + "'"


def build_entries() -> list[dict]:
    """Realistic campus bills. Amounts are major units of originalCurrency."""
    # (date, hh, mm, ledger, kind, amount, currency, category, account, merchant, note, source)
    raw = [
        # --- 2026-12, ledger 1 (校园 / CNY). Cover every day 1..11. ---
        ("2026-12-01", 7, 32, 1, "EXPENSE", 12.50, "CNY", 1, 2, "韵苑食堂一楼", "早餐 豆浆油条", "HUST"),
        ("2026-12-01", 12, 18, 1, "EXPENSE", 16.80, "CNY", 1, 2, "西区食堂", "午餐 鱼香肉丝盖饭", "HUST"),
        ("2026-12-01", 18, 45, 1, "EXPENSE", 22.00, "CNY", 1, 3, "集贸夜市", "晚饭 麻辣烫", "WECHAT"),
        ("2026-12-02", 8, 5, 1, "EXPENSE", 2.00, "CNY", 2, 2, "校园公交", "东校区到主校区", "HUST"),
        ("2026-12-02", 15, 20, 1, "EXPENSE", 39.90, "CNY", 3, 4, "校园文创店", "校庆帆布袋", "ALIPAY"),
        ("2026-12-02", 21, 10, 1, "EXPENSE", 45.00, "CNY", 5, 3, "光谷万达影城", "学生票 流浪地球3", "WECHAT"),
        ("2026-12-03", 9, 40, 1, "EXPENSE", 68.00, "CNY", 4, 4, "华中大书店", "线性代数辅导书", "ALIPAY"),
        ("2026-12-03", 19, 5, 1, "EXPENSE", 15.00, "CNY", 6, 1, "韵苑宿舍楼", "洗衣房 3 桶", "MANUAL"),
        ("2026-12-04", 11, 25, 1, "EXPENSE", 36.50, "CNY", 7, 4, "校医院药房", "感冒灵与维生素C", "ALIPAY"),
        ("2026-12-04", 20, 0, 1, "EXPENSE", 8.00, "CNY", 8, 4, "Apple", "iCloud+ 50GB 月费", "SUBSCRIPTION"),
        ("2026-12-05", 13, 12, 1, "EXPENSE", 6.50, "CNY", 9, 1, "打印店", "实验报告双面打印", "MANUAL"),
        ("2026-12-05", 17, 48, 1, "INCOME", 2000.00, "CNY", 10, 4, "家里", "十二月生活费", "ALIPAY"),
        ("2026-12-06", 10, 15, 1, "EXPENSE", 18.00, "CNY", 1, 2, "东区食堂", "周末早午餐", "HUST"),
        ("2026-12-06", 16, 30, 1, "EXPENSE", 4.00, "CNY", 2, 3, "共享单车", "喻家山骑行", "WECHAT"),
        ("2026-12-07", 14, 22, 1, "INCOME", 1500.00, "CNY", 11, 4, "学生资助中心", "国家助学金 12 月", "MANUAL"),
        ("2026-12-07", 19, 40, 1, "EXPENSE", 27.80, "CNY", 3, 3, "名创优品光谷店", "文具与收纳盒", "WECHAT"),
        ("2026-12-08", 8, 50, 1, "EXPENSE", 9.90, "CNY", 1, 4, "瑞幸咖啡", "生椰拿铁 学生价", "ALIPAY"),
        ("2026-12-08", 21, 15, 1, "EXPENSE", 25.00, "CNY", 5, 3, "Steam", "冬季特卖游戏", "WECHAT"),
        ("2026-12-09", 12, 5, 1, "EXPENSE", 14.50, "CNY", 1, 2, "百景园", "午餐套餐", "HUST"),
        ("2026-12-09", 15, 55, 1, "INCOME", 320.00, "CNY", 12, 3, "实验室助教", "本周答疑兼职", "WECHAT"),
        ("2026-12-10", 9, 10, 1, "EXPENSE", 128.00, "CNY", 4, 4, "京东", "机械键盘键帽", "ALIPAY"),
        ("2026-12-10", 18, 20, 1, "EXPENSE", 42.00, "CNY", 6, 4, "韵苑宿管", "电费充值", "ALIPAY"),
        ("2026-12-10", 20, 35, 1, "EXPENSE", 19.90, "CNY", 7, 3, "海王星辰", "创可贴与碘伏", "WECHAT"),
        # 12 月 11 日：5 笔，多来源、多币种。
        ("2026-12-11", 7, 48, 1, "EXPENSE", 11.00, "CNY", 1, 2, "韵苑食堂", "早餐 热干面", "HUST"),
        ("2026-12-11", 10, 20, 1, "EXPENSE", 12.80, "USD", 4, 4, "GitHub", "Copilot 学生订阅", "ALIPAY"),
        ("2026-12-11", 13, 5, 1, "EXPENSE", 86.00, "HKD", 3, 3, "优衣库", "港币标价袜子两双", "WECHAT"),
        ("2026-12-11", 16, 40, 1, "INCOME", 80.00, "CNY", 13, 1, "同学", "教材二手转让", "MANUAL"),
        ("2026-12-11", 19, 12, 1, "EXPENSE", 980, "JPY", 5, 4, "任天堂", "游戏点数卡", "ALIPAY"),
        # 补足支出分类 8（订阅）与来源覆盖，仍落在 12 月已覆盖日期。
        ("2026-12-03", 8, 0, 1, "EXPENSE", 10.00, "CNY", 8, 4, "Apple", "Apple Music 学生版", "SUBSCRIPTION"),
        ("2026-12-06", 8, 0, 1, "EXPENSE", 19.99, "USD", 8, 4, "Google", "Gemini Advanced 月费", "SUBSCRIPTION"),
        ("2026-12-08", 22, 10, 1, "EXPENSE", 30.00, "CNY", 9, 3, "校园网营业厅", "流量加油包", "WECHAT"),
        ("2026-12-09", 7, 15, 1, "EXPENSE", 3.00, "CNY", 2, 2, "校园公交", "早八去东九", "HUST"),
        # --- 2026-11, 10 rows, ledger 1. ---
        ("2026-11-02", 12, 10, 1, "EXPENSE", 15.50, "CNY", 1, 2, "西区食堂", "十一月午餐", "HUST"),
        ("2026-11-05", 8, 40, 1, "EXPENSE", 2.00, "CNY", 2, 2, "校园公交", "去图书馆", "HUST"),
        ("2026-11-08", 16, 5, 1, "EXPENSE", 59.00, "CNY", 3, 4, "淘宝", "冬季手套", "ALIPAY"),
        ("2026-11-11", 10, 30, 1, "EXPENSE", 42.00, "CNY", 4, 3, "中国大学 MOOC", "证书工本费", "WECHAT"),
        ("2026-11-14", 20, 18, 1, "EXPENSE", 35.00, "CNY", 5, 3, "哔哩哔哩", "大会员月卡", "WECHAT"),
        ("2026-11-18", 9, 0, 1, "EXPENSE", 80.00, "CNY", 6, 4, "韵苑宿管", "热水费", "ALIPAY"),
        ("2026-11-20", 14, 45, 1, "EXPENSE", 25.00, "CNY", 7, 1, "校医院", "挂号费", "MANUAL"),
        ("2026-11-23", 8, 0, 1, "EXPENSE", 8.00, "CNY", 8, 4, "Apple", "iCloud+ 50GB", "SUBSCRIPTION"),
        ("2026-11-26", 11, 20, 1, "EXPENSE", 5.00, "CNY", 9, 1, "失物招领处", "补办校园卡工本", "MANUAL"),
        ("2026-11-28", 18, 0, 1, "INCOME", 2000.00, "CNY", 10, 4, "家里", "十一月生活费", "ALIPAY"),
        # --- ledger 2 旅行 / JPY, 5 rows. base currency is JPY (0 decimals). ---
        ("2026-12-02", 11, 30, 2, "EXPENSE", 1280, "JPY", 1, 1, "松屋", "牛丼套餐", "MANUAL"),
        ("2026-12-03", 9, 15, 2, "EXPENSE", 240, "JPY", 2, 1, "JR 东日本", "山手线一日券差额", "MANUAL"),
        ("2026-12-05", 15, 40, 2, "EXPENSE", 3200, "JPY", 3, 4, "唐吉诃德", "伴手礼", "ALIPAY"),
        ("2026-12-07", 19, 5, 2, "EXPENSE", 1800, "JPY", 5, 1, "新宿剧院", "学生票", "MANUAL"),
        ("2026-12-09", 10, 0, 2, "INCOME", 50000, "JPY", 13, 1, "旅行备用金", "出发前兑换日元", "MANUAL"),
    ]
    base_of = {1: "CNY", 2: "JPY"}
    entries = []
    seq = 0
    for date, hour, minute, ledger, kind, amount, currency, category, account, merchant, note, source in raw:
        seq += 1
        year, month, day = (int(part) for part in date.split("-"))
        original_minor = to_minor(amount, currency)
        rate = rate_of(currency, base_of[ledger])
        # baseMinor = round(original_major * rate * base_scale)
        base_scale = 10 ** digits(base_of[ledger])
        base_minor = int(round(amount * rate * base_scale))
        entries.append(
            {
                "ledgerId": ledger,
                "kind": kind,
                "originalMinor": original_minor,
                "originalCurrency": currency,
                "baseMinor": base_minor,
                "baseCurrency": base_of[ledger],
                "rateSnapshot": rate,
                "categoryId": category,
                "accountId": account,
                "merchant": merchant,
                "note": note,
                "epochMillis": shanghai(year, month, day, hour, minute),
                "source": source,
                "status": "CONFIRMED",
                "dedupKey": f"mock:{date.replace('-', '')}:{seq:02d}",
                "subscriptionId": None,
                "deleted": 0,
                "revision": 0,
            }
        )
    return entries


def build_subscriptions() -> list[dict]:
    return [
        {
            "ledgerId": 1,
            "name": "iCloud+ 50GB",
            "amountMinor": 800,
            "currency": "CNY",
            "categoryId": 8,
            "accountId": 4,
            "period": "MONTHLY",
            "everyN": 1,
            "nextDueEpochDay": epoch_day(2026, 12, 20),
            "anchorDayOfMonth": 20,
            "active": 1,
        },
        {
            "ledgerId": 1,
            "name": "Apple Music 学生版",
            "amountMinor": 1000,
            "currency": "CNY",
            "categoryId": 8,
            "accountId": 4,
            "period": "MONTHLY",
            "everyN": 1,
            "nextDueEpochDay": epoch_day(2026, 12, 25),
            "anchorDayOfMonth": 25,
            "active": 1,
        },
        {
            "ledgerId": 1,
            "name": "Gemini Advanced",
            "amountMinor": 1999,
            "currency": "USD",
            "categoryId": 8,
            "accountId": 4,
            "period": "MONTHLY",
            "everyN": 1,
            "nextDueEpochDay": epoch_day(2026, 12, 28),
            "anchorDayOfMonth": 28,
            "active": 1,
        },
        {
            "ledgerId": 1,
            "name": "校园网宽带",
            "amountMinor": 3000,
            "currency": "CNY",
            "categoryId": 9,
            "accountId": 3,
            "period": "MONTHLY",
            "everyN": 1,
            "nextDueEpochDay": epoch_day(2026, 12, 22),
            "anchorDayOfMonth": 22,
            "active": 0,
        },
    ]


def grants_json() -> str:
    # 时间窗覆盖 2026-11-01 00:00 至 2027-01-01 00:00（Asia/Shanghai）。
    window_from = shanghai(2026, 11, 1, 0, 0)
    window_to = shanghai(2027, 1, 1, 0, 0)
    grants = [
        {
            "id": "assistant-daily",
            "ledgers": [1],
            "level": "MASKED",
            "from": window_from,
            "to": window_to,
            "prec": "YUAN",
            "maxRows": 50,
            "exp": None,
            "revoked": False,
        },
        {
            "id": "old-bot",
            "ledgers": [1],
            "level": "AGGREGATE_ONLY",
            "from": window_from,
            "to": window_to,
            "prec": "RANGE",
            "maxRows": 10,
            "exp": None,
            "revoked": True,
        },
    ]
    return json.dumps(grants, ensure_ascii=False, separators=(",", ":"))


def render_seed() -> str:
    entries = build_entries()
    subscriptions = build_subscriptions()
    fetched = shanghai(2026, 12, 11, 8, 0)
    lines = [
        "-- CampusLedger mock seed. Idempotent: INSERT OR IGNORE / OR REPLACE.",
        "-- Default seed already present: ledger 1 校园/CNY, categories 1..13, accounts 1..4.",
        "BEGIN;",
        "INSERT OR IGNORE INTO ledgers(id, name, baseCurrency) VALUES (2, '旅行', 'JPY');",
        "",
        "-- entries",
    ]
    columns = (
        "ledgerId, kind, originalMinor, originalCurrency, baseMinor, baseCurrency, "
        "rateSnapshot, categoryId, accountId, merchant, note, epochMillis, source, "
        "status, dedupKey, subscriptionId, deleted, revision"
    )
    for row in entries:
        values = ", ".join(
            [
                str(row["ledgerId"]),
                sql_str(row["kind"]),
                str(row["originalMinor"]),
                sql_str(row["originalCurrency"]),
                str(row["baseMinor"]),
                sql_str(row["baseCurrency"]),
                f"{row['rateSnapshot']:.10f}",
                str(row["categoryId"]),
                str(row["accountId"]),
                sql_str(row["merchant"]),
                sql_str(row["note"]),
                str(row["epochMillis"]),
                sql_str(row["source"]),
                sql_str(row["status"]),
                sql_str(row["dedupKey"]),
                "NULL",
                str(row["deleted"]),
                str(row["revision"]),
            ]
        )
        lines.append(f"INSERT OR IGNORE INTO entries({columns}) VALUES ({values});")

    lines.append("")
    lines.append("-- subscriptions: drop previous mock rows, then insert a fixed set of 4")
    lines.append(
        "DELETE FROM subscriptions WHERE name LIKE 'Mock %' "
        "OR name IN ('iCloud+ 50GB','Apple Music 学生版','Gemini Advanced','校园网宽带');"
    )
    sub_cols = (
        "ledgerId, name, amountMinor, currency, categoryId, accountId, period, "
        "everyN, nextDueEpochDay, anchorDayOfMonth, active"
    )
    for row in subscriptions:
        values = ", ".join(
            [
                str(row["ledgerId"]),
                sql_str(row["name"]),
                str(row["amountMinor"]),
                sql_str(row["currency"]),
                str(row["categoryId"]),
                str(row["accountId"]),
                sql_str(row["period"]),
                str(row["everyN"]),
                str(row["nextDueEpochDay"]),
                str(row["anchorDayOfMonth"]),
                str(row["active"]),
            ]
        )
        lines.append(f"INSERT INTO subscriptions({sub_cols}) VALUES ({values});")

    lines.append("")
    lines.append("-- exchange rates (manual reference quotes)")
    for (src, dst), rate in (
        (("USD", "CNY"), 7.25),
        (("JPY", "CNY"), 0.0485),
        (("HKD", "CNY"), 0.932),
        (("EUR", "CNY"), 7.85),
    ):
        lines.append(
            "INSERT OR REPLACE INTO exchange_rates"
            "(fromCurrency, toCurrency, rate, fetchedAtMillis, manual) "
            f"VALUES ({sql_str(src)}, {sql_str(dst)}, {rate}, {fetched}, 1);"
        )

    lines.append("")
    lines.append("-- agent privacy grants (PersistentGrantStore / agent_grants_v1)")
    lines.append(
        "INSERT OR REPLACE INTO meta(key, value) VALUES ("
        f"{sql_str('agent_grants_v1')}, {sql_str(grants_json())});"
    )
    lines.append("COMMIT;")
    lines.append("")
    return "\n".join(lines)


def render_alipay_csv() -> str:
    """Alipay receipt: preamble + separator + header + 10 December 2026 rows.

    1 不计收支 (skipped by importer), 1 income, 8 expenses. Unique order numbers.
    Header matches importers/src/test/resources/alipay-utf8.csv, including the
    trailing empty column.
    """
    preamble = [
        "------------------------------------------------------------------------------------",
        "导出信息：",
        "姓名：李明",
        "支付宝账户：159******28",
        "起始时间：[2026-12-01 00:00:00]    终止时间：[2026-12-11 23:59:59]",
        "导出交易类型：[全部]",
        "导出时间：[2026-12-11 21:06:18]",
        "共10笔记录",
        "收入：1笔 2000.00元",
        "支出：8笔 351.60元",
        "不计收支：1笔 500.00元",
        "",
        "特别提示：",
        "1.本回单内容可表明支付宝受理了相应支付交易申请，因系统原因或通讯故障等偶发因素导致本回单与实际交易结果不符时，以实际交易情况为准；",
        "2.请勿将本回单作为收款方发货的凭据使用，请查证账户实际到账情况后再进行发货操作；",
        "3.支付宝快捷支付等非余额支付方式可能既产生支付宝交易也同步产生银行交易，因此请勿使用本回单进行重复记账；",
        "4.本回单如经任何涂改、编造，均立即失去效力；",
        "5.部分账单如：充值提现、账户转存或者个人设置收支等不计入为收入或者支出，记为不计收支类；",
        "6.因统计逻辑不同，明细金额直接累加后，可能会和下方统计金额不一致，请以实际交易金额为准；",
        "7.禁止将本回单用于非法用途；",
        "8.本明细仅供个人对账使用。",
        "",
        "------------------------支付宝支付科技有限公司  电子客户回单------------------------",
    ]
    header = "交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,交易状态,交易订单号,商家订单号,备注,"
    # time, category, counterparty, account, item, direction, amount, method, status, order, merchant order, note
    rows = [
        ("2026-12-01 12:18:04", "餐饮美食", "西区食堂", "/", "鱼香肉丝盖饭", "支出", "16.80", "校园卡", "交易成功", "2026120122001400000000001001", "", "午餐"),
        ("2026-12-02 15:20:33", "日用百货", "校园文创店", "/", "校庆帆布袋", "支出", "39.90", "余额宝", "交易成功", "2026120222001400000000001002", "", ""),
        ("2026-12-03 09:40:11", "文化休闲", "华中大书店", "/", "线性代数辅导书", "支出", "68.00", "招商银行储蓄卡(3341)", "交易成功", "2026120322001400000000001003", "", "教材"),
        ("2026-12-04 11:25:47", "医疗健康", "校医院药房", "/", "感冒灵与维生素C", "支出", "36.50", "余额", "交易成功", "2026120422001400000000001004", "", ""),
        ("2026-12-05 17:48:02", "转账", "家里", "mom****@example.com", "十二月生活费", "收入", "2000.00", "余额", "交易成功", "2026120522001400000000001005", "", ""),
        ("2026-12-06 08:12:19", "充值提现", "支付宝", "/", "余额提现", "不计收支", "500.00", "建设银行储蓄卡(6789)", "交易成功", "2026120622001400000000001006", "", "提现不计收支"),
        ("2026-12-08 08:50:26", "餐饮美食", "瑞幸咖啡", "/", "生椰拿铁", "支出", "9.90", "花呗", "交易成功", "2026120822001400000000001007", "", "学生价"),
        ("2026-12-09 10:06:41", "商业服务", "Google", "/", "Gemini Advanced", "支出", "19.99", "Visa信用卡(1024)", "交易成功", "2026120922001400000000001008", "", "USD 标价按人民币扣款"),
        ("2026-12-10 09:10:55", "数码电器", "京东", "/", "机械键盘键帽", "支出", "128.00", "花呗", "交易成功", "2026121022001400000000001009", "JD20261210001", ""),
        ("2026-12-11 10:20:08", "文化休闲", "GitHub", "/", "Copilot 学生订阅", "支出", "12.80", "余额宝", "交易成功", "2026121122001400000000001010", "", "外币订阅"),
    ]
    body = [",".join(row) + "," for row in rows]
    return "\n".join(preamble + [header] + body) + "\n"


def _xlsx_col(index: int) -> str:
    name = ""
    n = index + 1
    while n:
        n, rem = divmod(n - 1, 26)
        name = chr(65 + rem) + name
    return name


def _sheet_xml(rows: list[list[str]]) -> str:
    """Inline strings so the workbook stays readable without a shared-string table.

    WechatXlsxSource accepts t="inlineStr" and also plain numeric cells.
    """
    xml_rows = []
    for r_index, row in enumerate(rows, start=1):
        cells = []
        for c_index, value in enumerate(row):
            ref = f"{_xlsx_col(c_index)}{r_index}"
            text = escape(value)
            cells.append(f'<c r="{ref}" t="inlineStr"><is><t xml:space="preserve">{text}</t></is></c>')
        xml_rows.append(f'<row r="{r_index}">{"".join(cells)}</row>')
    return (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">'
        f'<sheetData>{"".join(xml_rows)}</sheetData>'
        "</worksheet>"
    )


def render_wechat_xlsx() -> bytes:
    """Minimal OOXML workbook matching WechatXlsxSource's zip/XML expectations.

    Preamble + header 交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注
    plus 8 December 2026 rows, including 1 中性交易 that the importer skips.
    """
    preamble = [
        ["微信支付账单明细"],
        ["微信昵称：[校园账本测试]"],
        ["起始时间：[2026-12-01 00:00:00] 终止时间：[2026-12-11 21:30:00]"],
        ["导出类型：[全部]"],
        ["导出时间：[2026-12-11 21:30:00]"],
        [""],
        ["共8笔记录"],
        ["收入：1笔 320.00元"],
        ["支出：6笔 143.70元"],
        ["中性交易：1笔 200.00元"],
        ["注："],
        ["1. 充值/提现/零钱通存取等交易，将计入中性交易"],
        ["2. 本明细仅供个人对账使用。"],
        [""],
        ["----------------------微信支付----------------------"],
        [""],
    ]
    header = ["交易时间", "交易类型", "交易对方", "商品", "收/支", "金额(元)", "支付方式", "当前状态", "交易单号", "商户单号", "备注"]
    data = [
        ["2026-12-01 18:45:12", "商户消费", "集贸夜市", "麻辣烫", "支出", "22.00", "零钱", "支付成功", "4200003141202612010000002001", "200000000001", "晚饭"],
        ["2026-12-02 21:10:33", "商户消费", "光谷万达影城", "流浪地球3", "支出", "45.00", "招商银行(3341)", "支付成功", "4200003141202612020000002002", "200000000002", "学生票"],
        ["2026-12-05 08:02:18", "零钱提现", "零钱提现", "/", "中性交易", "200.00", "建设银行(6789)", "提现已到账", "4200003141202612050000002003", "200000000003", "中性交易应跳过"],
        ["2026-12-06 16:30:44", "商户消费", "美团单车", "骑行", "支出", "4.00", "零钱", "支付成功", "4200003141202612060000002004", "200000000004", "喻家山"],
        ["2026-12-07 14:22:09", "商户消费", "名创优品", "文具收纳", "支出", "27.80", "零钱通", "支付成功", "4200003141202612070000002005", "200000000005", ""],
        ["2026-12-08 21:15:27", "商户消费", "Steam", "冬季特卖", "支出", "25.00", "工商银行(2201)", "支付成功", "4200003141202612080000002006", "200000000006", "游戏"],
        ["2026-12-09 15:55:03", "转账", "实验室助教", "答疑兼职", "收入", "320.00", "零钱", "已存入零钱", "4200003141202612090000002007", "200000000007", "本周兼职"],
        ["2026-12-11 13:05:41", "商户消费", "优衣库", "袜子两双", "支出", "19.90", "零钱", "支付成功", "4200003141202612110000002008", "200000000008", "港币标价折人民币"],
    ]
    sheet = _sheet_xml(preamble + [header] + data)
    content_types = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
        '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
        '<Default Extension="xml" ContentType="application/xml"/>'
        '<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>'
        '<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>'
        "</Types>"
    )
    root_rels = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>'
        "</Relationships>"
    )
    workbook = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" '
        'xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">'
        '<sheets><sheet name="Sheet1" sheetId="1" r:id="rId1"/></sheets>'
        "</workbook>"
    )
    workbook_rels = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>'
        "</Relationships>"
    )
    parts = {
        "[Content_Types].xml": content_types,
        "_rels/.rels": root_rels,
        "xl/workbook.xml": workbook,
        "xl/_rels/workbook.xml.rels": workbook_rels,
        "xl/worksheets/sheet1.xml": sheet,
    }
    import io

    buf = io.BytesIO()
    # ZIP_STORED keeps the package valid for readers that only accept method 0/8.
    with zipfile.ZipFile(buf, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for name, text in parts.items():
            zf.writestr(name, text.encode("utf-8"))
    return buf.getvalue()


def generate(out_dir: Path) -> dict:
    out_dir.mkdir(parents=True, exist_ok=True)
    seed_path = out_dir / "seed.sql"
    csv_path = out_dir / "mock_alipay_utf8.csv"
    xlsx_path = out_dir / "mock_wechat.xlsx"
    seed_path.write_text(render_seed(), encoding="utf-8")
    csv_path.write_text(render_alipay_csv(), encoding="utf-8")
    xlsx_path.write_bytes(render_wechat_xlsx())
    entries = build_entries()
    return {
        "out": str(out_dir),
        "entries": len(entries),
        "december": sum(1 for e in entries if e["dedupKey"].startswith("mock:202612")),
        "november": sum(1 for e in entries if e["dedupKey"].startswith("mock:202611")),
        "jpy_ledger": sum(1 for e in entries if e["ledgerId"] == 2),
        "foreign": sum(1 for e in entries if e["originalCurrency"] != e["baseCurrency"]),
        "files": [str(seed_path), str(csv_path), str(xlsx_path)],
    }


def main() -> None:
    parser = argparse.ArgumentParser(description="Generate CampusLedger mock fixtures")
    parser.add_argument("--out", default="/tmp/campusledger_mock", help="output directory")
    args = parser.parse_args()
    summary = generate(Path(args.out))
    print(
        f"wrote {summary['entries']} entries "
        f"(Dec {summary['december']}, Nov {summary['november']}, JPY ledger {summary['jpy_ledger']}, "
        f"fx {summary['foreign']}) -> {summary['out']}"
    )
    for path in summary["files"]:
        print(path)


if __name__ == "__main__":
    main()
