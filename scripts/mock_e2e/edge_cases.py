#!/usr/bin/env python3
"""Generate CampusLedger dynamic-layout edge-case fixtures (stdlib only).

CLI: --case <name|all> --out <dir> (default /tmp/campusledger_edge)

Each case is a self-contained SQLite script matching
data/src/main/kotlin/com/aaaa0ggmc/campusledger/data/db/Entities.kt.
Also writes big_alipay_45rows.csv: 45 legal Alipay UTF-8 rows, enough to
trigger the import preview truncation hint "其余 N 笔将一并导入" (> 30).
"""

from __future__ import annotations

import argparse
import calendar
import json
from datetime import datetime, timedelta, timezone
from pathlib import Path

SHANGHAI = timezone(timedelta(hours=8))

CASES = (
    "many_ledgers_and_accounts",
    "huge_amounts",
    "long_text_and_many_day_entries",
    "six_row_calendar_full",
    "many_subscriptions_and_agents",
    "empty_ledger",
)

# Explicit major-unit quotes. Cross rates are composed from these.
EXPLICIT_RATES = {
    ("USD", "CNY"): 7.25,
    ("JPY", "CNY"): 0.0485,
    ("EUR", "CNY"): 7.85,
    ("HKD", "CNY"): 0.932,
    ("GBP", "CNY"): 9.18,
    ("SGD", "CNY"): 5.42,
    ("KRW", "CNY"): 0.00525,
}

ZERO_DECIMAL = {"JPY", "KRW"}

ENTRY_COLUMNS = (
    "ledgerId, kind, originalMinor, originalCurrency, baseMinor, baseCurrency, "
    "rateSnapshot, categoryId, accountId, merchant, note, epochMillis, source, "
    "status, dedupKey, subscriptionId, deleted, revision"
)

SUB_COLUMNS = (
    "ledgerId, name, amountMinor, currency, categoryId, accountId, period, "
    "everyN, nextDueEpochDay, anchorDayOfMonth, active"
)

ALIPAY_HEADER = (
    "交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,"
    "交易状态,交易订单号,商家订单号,备注,"
)


def digits(currency: str) -> int:
    return 0 if currency.upper() in ZERO_DECIMAL else 2


def rate_of(src: str, dst: str) -> float:
    src, dst = src.upper(), dst.upper()
    if src == dst:
        return 1.0
    direct = EXPLICIT_RATES.get((src, dst))
    if direct is not None:
        return direct
    inverse = EXPLICIT_RATES.get((dst, src))
    if inverse is not None:
        return 1.0 / inverse
    # Bridge through CNY when both legs are known.
    to_cny = rate_of(src, "CNY")
    from_cny = rate_of("CNY", dst)
    return to_cny * from_cny


def to_minor(amount: float, currency: str) -> int:
    scale = 10 ** digits(currency)
    return int(round(amount * scale))


def base_minor(amount: float, currency: str, base_currency: str) -> tuple[int, float]:
    rate = rate_of(currency, base_currency)
    scale = 10 ** digits(base_currency)
    return int(round(amount * rate * scale)), rate


def shanghai(year: int, month: int, day: int, hour: int, minute: int, second: int = 0) -> int:
    return int(datetime(year, month, day, hour, minute, second, tzinfo=SHANGHAI).timestamp() * 1000)


def epoch_day(year: int, month: int, day: int) -> int:
    """LocalDate.toEpochDay(): civil days since 1970-01-01, no timezone."""
    return (datetime(year, month, day) - datetime(1970, 1, 1)).days


def sql_str(value: str) -> str:
    return "'" + value.replace("'", "''") + "'"


def sql_nullable(value: str | None) -> str:
    return "NULL" if value is None else sql_str(value)


def categories_sql() -> list[str]:
    rows = [
        (1, "餐饮", "🍜", "EXPENSE"),
        (2, "交通", "🚌", "EXPENSE"),
        (3, "购物", "🛍️", "EXPENSE"),
        (4, "学习", "📚", "EXPENSE"),
        (5, "娱乐", "🎮", "EXPENSE"),
        (6, "住宿", "🏠", "EXPENSE"),
        (7, "医疗", "💊", "EXPENSE"),
        (8, "订阅", "🔁", "EXPENSE"),
        (9, "其他", "✳️", "EXPENSE"),
        (10, "生活费", "💰", "INCOME"),
        (11, "奖助", "🎓", "INCOME"),
        (12, "兼职", "💼", "INCOME"),
        (13, "其他收入", "✨", "INCOME"),
    ]
    return [
        "INSERT INTO categories(id, name, icon, kind) VALUES "
        f"({cid}, {sql_str(name)}, {sql_str(icon)}, {sql_str(kind)});"
        for cid, name, icon, kind in rows
    ]


def rates_sql(fetched: int) -> list[str]:
    lines = []
    for (src, dst), rate in EXPLICIT_RATES.items():
        lines.append(
            "INSERT INTO exchange_rates(fromCurrency, toCurrency, rate, fetchedAtMillis, manual) "
            f"VALUES ({sql_str(src)}, {sql_str(dst)}, {rate}, {fetched}, 1);"
        )
    return lines


def entry_sql(
    *,
    ledger_id: int,
    kind: str,
    amount: float,
    currency: str,
    base_currency: str,
    category_id: int,
    account_id: int | None,
    merchant: str,
    note: str,
    epoch_millis: int,
    source: str,
    dedup_key: str,
    status: str = "CONFIRMED",
    subscription_id: int | None = None,
) -> str:
    minor = to_minor(amount, currency)
    converted, rate = base_minor(amount, currency, base_currency)
    account = "NULL" if account_id is None else str(account_id)
    sub = "NULL" if subscription_id is None else str(subscription_id)
    values = ", ".join(
        [
            str(ledger_id),
            sql_str(kind),
            str(minor),
            sql_str(currency),
            str(converted),
            sql_str(base_currency),
            f"{rate:.10f}",
            str(category_id),
            account,
            sql_str(merchant),
            sql_str(note),
            str(epoch_millis),
            sql_str(source),
            sql_str(status),
            sql_str(dedup_key),
            sub,
            "0",
            "0",
        ]
    )
    return f"INSERT INTO entries({ENTRY_COLUMNS}) VALUES ({values});"


def wrap(title: str, body: list[str]) -> str:
    lines = [
        f"-- CampusLedger edge case: {title}",
        "-- Self-contained fixture matching Entities.kt. Idempotent only within a fresh database.",
        "BEGIN;",
        *body,
        "COMMIT;",
        "",
    ]
    return "\n".join(lines)


def case_many_ledgers_and_accounts() -> str:
    """10 ledgers (long name + 8 currencies) and 10 long-named accounts."""
    currencies = ["CNY", "USD", "JPY", "EUR", "HKD", "GBP", "KRW", "SGD", "CNY", "USD"]
    names = [
        "研究生实验室高性能计算专项报销账本",
        "2026 秋季学期国家公派联合培养差旅备用金账本",
        "东校区学生公寓水电物业代收代缴专项账本",
        "校园创业团队光谷路演与样机打样经费账本",
        "图书馆逾期与文献传递跨馆结算账本",
        "校医院学生医保门诊自费垫付账本",
        "研究生会迎新与毕业季活动经费账本",
        "导师课题组国际会议注册与版面费账本",
        "家庭生活费与节日红包往来账本",
        "个人理财外币现金与旅行支票账本",
    ]
    account_names = [
        "中国工商银行武汉喻家山支行研究生实验室报销专用对公结算账户",
        "招商银行武汉光谷支行校园一卡通自动充值绑定储蓄卡尾号3341",
        "中国建设银行华中科技大学支行国家助学金发放专户尾号6789",
        "支付宝余额宝校园生活费自动转入零钱通关联账户",
        "微信支付零钱通东校区食堂与校园公交免密支付账户",
        "中国银行香港中环分行港币多币种旅行支票结算账户",
        "三菱 UFJ 银行东京本店日元现金与 Suica 充值账户",
        "汇丰银行伦敦分行英镑学生签证保证金冻结账户",
        "星展银行新加坡莱佛士坊新币交换生生活费账户",
        "韩亚银行首尔明洞支行韩元短期交流零用金账户",
    ]
    account_ccy = ["CNY", "CNY", "CNY", "CNY", "CNY", "HKD", "JPY", "GBP", "SGD", "KRW"]
    body = ["-- 10 ledgers, including one name longer than a typical chip"]
    for index, (name, currency) in enumerate(zip(names, currencies), start=1):
        body.append(
            "INSERT INTO ledgers(id, name, baseCurrency) VALUES "
            f"({index}, {sql_str(name)}, {sql_str(currency)});"
        )
    body.append("")
    body.append("-- 10 accounts, including names that overflow a horizontal scroller chip")
    for index, (name, currency) in enumerate(zip(account_names, account_ccy), start=1):
        body.append(
            "INSERT INTO accounts(id, name, currency) VALUES "
            f"({index}, {sql_str(name)}, {sql_str(currency)});"
        )
    body.extend(["", "-- categories stay available so an empty ledger still has a legal picker"])
    body.extend(categories_sql())
    return wrap("many_ledgers_and_accounts", body)


def case_huge_amounts() -> str:
    """6-7 digit expenses/incomes plus a negative month net, for KPI and fmtShort."""
    body = [
        "INSERT INTO ledgers(id, name, baseCurrency) VALUES (1, '校园', 'CNY');",
        "INSERT INTO ledgers(id, name, baseCurrency) VALUES (2, '旅行', 'JPY');",
        "INSERT INTO accounts(id, name, currency) VALUES (1, '现金', 'CNY');",
        "INSERT INTO accounts(id, name, currency) VALUES (2, '支付宝', 'CNY');",
        "INSERT INTO accounts(id, name, currency) VALUES (3, '日元现金', 'JPY');",
        "",
    ]
    body.extend(categories_sql())
    body.append("")
    # KPI lengths (symbol + plain minor):
    #   ¥128450.99  -> 10 chars (17sp)
    #   ¥1500000.00 -> 12 chars (15sp)
    #   -¥999999.99 -> 11 chars (15sp)
    # DayCell fmtShort:
    #   128450.99 CNY -> 128k
    #   1500000.00 CNY -> 1.5m
    #   1500000 JPY -> 1.5m
    rows = [
        # date, hh, mm, ledger, kind, amount, ccy, base, cat, account, merchant, note, source
        ("2026-12-01", 9, 10, 1, "EXPENSE", 128450.99, "CNY", "CNY", 4, 2,
         "超算中心", "GPU 机时结算 128450.99", "ALIPAY"),
        ("2026-12-02", 11, 0, 1, "EXPENSE", 999999.99, "CNY", "CNY", 3, 2,
         "设备处", "负结余探针：单笔接近百万", "MANUAL"),
        ("2026-12-03", 14, 20, 1, "INCOME", 1500000.00, "CNY", "CNY", 11, 2,
         "财务处", "科研启动经费一次性入账", "MANUAL"),
        ("2026-12-04", 10, 5, 1, "EXPENSE", 1500000.00, "CNY", "CNY", 4, 2,
         "仪器共享平台", "七位整数支出，fmtShort 走 m", "ALIPAY"),
        ("2026-12-05", 16, 30, 1, "EXPENSE", 0.01, "CNY", "CNY", 9, 1,
         "打印店", "最小货币单位，防止被当成空", "MANUAL"),
        ("2026-12-11", 9, 40, 1, "EXPENSE", 20618.56, "USD", "CNY", 4, 2,
         "仪器进口代理", "USD 高额折 CNY，覆盖 KPI 外币折算", "ALIPAY"),
        ("2026-12-06", 12, 0, 2, "EXPENSE", 1500000, "JPY", "JPY", 5, 3,
         "任天堂", "JP¥1,500,000 零小数压缩", "ALIPAY"),
        ("2026-12-07", 18, 15, 2, "INCOME", 2000000, "JPY", "JPY", 13, 3,
         "旅行备用金", "日元高额收入，0 位小数", "MANUAL"),
    ]
    for date, hour, minute, ledger, kind, amount, currency, base, category, account, merchant, note, source in rows:
        year, month, day = (int(part) for part in date.split("-"))
        body.append(
            entry_sql(
                ledger_id=ledger,
                kind=kind,
                amount=amount,
                currency=currency,
                base_currency=base,
                category_id=category,
                account_id=account,
                merchant=merchant,
                note=note,
                epoch_millis=shanghai(year, month, day, hour, minute),
                source=source,
                dedup_key=f"edge:huge:{date}:{hour:02d}{minute:02d}",
            )
        )
    body.append("")
    body.extend(rates_sql(shanghai(2026, 12, 11, 8, 0)))
    return wrap("huge_amounts", body)


def case_long_text_and_many_day_entries() -> str:
    """20 rows on 2026-12-11: 40+ char merchant, 80+ char note, FX, every EntrySource."""
    long_merchant = "华中科技大学东校区韵苑学生食堂二楼特色窗口超长商户名称用于单行文本溢出测试专用柜台"
    long_note = (
        "这是一条超过八十字的备注用于测试单日流水列表的备注截断与展开："
        "包含外币折算说明、校园卡补登、以及通知栏导入时可能带上的完整商品说明与订单尾号。"
        "本句用于凑满八十字边界。"
    )
    if len(long_merchant) < 40 or len(long_note) < 80:
        raise RuntimeError(
            f"long-text fixture too short: merchant={len(long_merchant)} note={len(long_note)}"
        )
    sources = ["MANUAL", "SUBSCRIPTION", "HUST", "ALIPAY", "WECHAT", "NOTIFICATION", "AGENT"]
    body = [
        "INSERT INTO ledgers(id, name, baseCurrency) VALUES (1, '校园', 'CNY');",
        "INSERT INTO accounts(id, name, currency) VALUES (1, '现金', 'CNY');",
        "INSERT INTO accounts(id, name, currency) VALUES (2, '校园卡', 'CNY');",
        "INSERT INTO accounts(id, name, currency) VALUES (3, '微信', 'CNY');",
        "INSERT INTO accounts(id, name, currency) VALUES (4, '支付宝', 'CNY');",
        "",
    ]
    body.extend(categories_sql())
    body.append("")
    # 20 rows, hours spread so the day list stays ordered and unique.
    plan = [
        (7, 5, "EXPENSE", 12.50, "CNY", 1, 2, long_merchant, "早餐热干面加蛋", "HUST"),
        (7, 40, "EXPENSE", 8.00, "CNY", 8, 4, "Apple", long_note, "SUBSCRIPTION"),
        (8, 15, "EXPENSE", 2.00, "CNY", 2, 2, "校园公交东校区环线无人售票区间车超长线路名", "早八去东九", "HUST"),
        (9, 0, "EXPENSE", 12.80, "USD", 4, 4, "GitHub Inc. Copilot Student Subscription Billing", "美元订阅按 7.25 折人民币", "ALIPAY"),
        (9, 30, "EXPENSE", 86.00, "HKD", 3, 3, "优衣库武汉光谷国际广场店", "港币标价袜子，备注含折算", "WECHAT"),
        (10, 5, "INCOME", 80.00, "CNY", 13, 1, "同学张三转让二手线性代数教材", long_note, "MANUAL"),
        (10, 40, "EXPENSE", 980, "JPY", 5, 4, "任天堂 eShop 日本区点数卡官方商店", "日元点数卡折人民币入账", "ALIPAY"),
        (11, 10, "EXPENSE", 15.00, "CNY", 6, 1, "韵苑宿舍楼洗衣房三号机", "通知栏抓到的洗衣扣款", "NOTIFICATION"),
        (11, 45, "EXPENSE", 36.50, "CNY", 7, 4, "华中科技大学校医院西区药房门诊窗口", "Agent 代记的感冒药", "AGENT"),
        (12, 20, "EXPENSE", 22.00, "CNY", 1, 3, long_merchant, long_note, "WECHAT"),
        (13, 0, "EXPENSE", 19.90, "EUR", 3, 4, "Amazon EU S.a r.l. 卢森堡", "欧元标价键帽，覆盖外币折算行", "ALIPAY"),
        (13, 35, "INCOME", 320.00, "CNY", 12, 3, "实验室本科生课程助教劳务发放处", "本周答疑兼职，微信收款", "WECHAT"),
        (14, 10, "EXPENSE", 6.50, "CNY", 9, 1, "东九楼负一楼自助打印复印装订中心", "实验报告双面彩色", "MANUAL"),
        (15, 0, "EXPENSE", 45.00, "CNY", 5, 3, "光谷万达影城 IMAX 激光厅学生场", "通知导入的电影票", "NOTIFICATION"),
        (15, 40, "EXPENSE", 128.00, "CNY", 4, 4, "京东自营华中仓储机械键盘键帽旗舰店", long_note, "ALIPAY"),
        (16, 20, "EXPENSE", 9.90, "CNY", 1, 4, "瑞幸咖啡光谷天地店学生价生椰拿铁", "校园卡不通用改支付宝", "HUST"),
        (17, 5, "EXPENSE", 25.00, "CNY", 8, 4, "Google One Gemini Advanced 学生优惠月费", "订阅来源标签", "SUBSCRIPTION"),
        (18, 15, "EXPENSE", 42.00, "CNY", 6, 4, "韵苑学生公寓宿管中心电费充值窗口", "Agent 补记电费", "AGENT"),
        (19, 0, "INCOME", 1500.00, "CNY", 11, 4, "华中科技大学学生资助管理中心", "十二月国家助学金", "MANUAL"),
        (20, 30, "EXPENSE", 4.00, "CNY", 2, 3, "美团单车喻家山环湖骑行超时计费", "微信免密", "WECHAT"),
    ]
    assert len(plan) == 20
    assert {row[-1] for row in plan} >= set(sources)
    for hour, minute, kind, amount, currency, category, account, merchant, note, source in plan:
        body.append(
            entry_sql(
                ledger_id=1,
                kind=kind,
                amount=amount,
                currency=currency,
                base_currency="CNY",
                category_id=category,
                account_id=account,
                merchant=merchant,
                note=note,
                epoch_millis=shanghai(2026, 12, 11, hour, minute),
                source=source,
                dedup_key=f"edge:long:20261211:{hour:02d}{minute:02d}",
            )
        )
    body.append("")
    body.extend(rates_sql(shanghai(2026, 12, 11, 8, 0)))
    return wrap("long_text_and_many_day_entries", body)


def case_six_row_calendar_full() -> str:
    """Every day of 2026-08 (Saturday the 1st => 6 calendar rows) has an entry."""
    body = [
        "INSERT INTO ledgers(id, name, baseCurrency) VALUES (1, '校园', 'CNY');",
        "INSERT INTO accounts(id, name, currency) VALUES (1, '现金', 'CNY');",
        "INSERT INTO accounts(id, name, currency) VALUES (2, '支付宝', 'CNY');",
        "",
    ]
    body.extend(categories_sql())
    body.append("")
    body.append("-- 2026-08-01 is Saturday; Monday-first grid needs 6 rows. All 31 days filled.")
    for day in range(1, 32):
        # Three shapes the day cell must still render: income-only, ¥0.01, ¥150,000.
        if day in (8, 16, 24):
            kind, amount, category, merchant, note = (
                "INCOME",
                200.00,
                10,
                "家里",
                "仅收入日：日历格应显示收入标记而不是空",
            )
        elif day % 5 == 0:
            kind, amount, category, merchant, note = (
                "EXPENSE",
                0.01,
                9,
                "打印店",
                "微小金额日：fmtShort 不得变成空白",
            )
        elif day in (1, 31):
            kind, amount, category, merchant, note = (
                "EXPENSE",
                150000.00,
                4,
                "超算中心",
                "超大金额日：fmtShort 应压缩为 k",
            )
        else:
            kind, amount, category, merchant, note = (
                "EXPENSE",
                12.50 + day,
                1,
                "韵苑食堂",
                f"八月{day}日常规午餐",
            )
        body.append(
            entry_sql(
                ledger_id=1,
                kind=kind,
                amount=amount,
                currency="CNY",
                base_currency="CNY",
                category_id=category,
                account_id=2 if kind == "EXPENSE" else 1,
                merchant=merchant,
                note=note,
                epoch_millis=shanghai(2026, 8, day, 12, day % 60),
                source="MANUAL" if kind == "INCOME" else "HUST",
                dedup_key=f"edge:aug:{day:02d}",
            )
        )
    return wrap("six_row_calendar_full", body)


def case_many_subscriptions_and_agents() -> str:
    """12 subscriptions (mixed period/currency/active) + 8 grants + 32 audit rows."""
    currencies = ["CNY", "USD", "JPY", "EUR", "CNY", "USD", "JPY", "EUR", "CNY", "HKD", "GBP", "SGD"]
    periods = [
        "WEEKLY", "MONTHLY", "QUARTERLY", "YEARLY",
        "WEEKLY", "MONTHLY", "QUARTERLY", "YEARLY",
        "MONTHLY", "MONTHLY", "QUARTERLY", "YEARLY",
    ]
    names = [
        "iCloud+ 50GB 学生优惠自动续费",
        "Apple Music 学生版家庭共享月费",
        "Gemini Advanced 美元月度订阅长名称用于横向列表溢出",
        "研究生实验室 NVIDIA 云主机季度租金",
        "校园网宽带百兆包年自动代扣",
        "GitHub Copilot Student 美元周结",
        "任天堂 eShop 日元年度会员",
        "Adobe Creative Cloud 欧元教育版年费",
        "韵苑宿舍电费按月预存自动补扣",
        "优衣库香港门店会员港币季度礼金",
        "汇丰留学生英镑账户管理费季度扣收",
        "星展银行新加坡新币年费及短信通知服务",
    ]
    body = [
        "INSERT INTO ledgers(id, name, baseCurrency) VALUES (1, '校园', 'CNY');",
        "INSERT INTO ledgers(id, name, baseCurrency) VALUES (2, '旅行', 'JPY');",
        "INSERT INTO accounts(id, name, currency) VALUES (1, '支付宝', 'CNY');",
        "INSERT INTO accounts(id, name, currency) VALUES (2, '日元现金', 'JPY');",
        "",
    ]
    body.extend(categories_sql())
    body.append("")
    body.append("-- 12 subscriptions: long names, mixed active, 4 currencies, all 4 periods")
    for index, (name, currency, period) in enumerate(zip(names, currencies, periods), start=1):
        active = 0 if index in (4, 9, 12) else 1
        amount = {
            "CNY": 30.00 + index,
            "USD": 9.99 + index,
            "JPY": 980 + index * 10,
            "EUR": 12.50 + index,
            "HKD": 88.00,
            "GBP": 6.50,
            "SGD": 15.00,
        }[currency]
        anchor = ((index * 3) % 28) + 1
        ledger = 2 if currency == "JPY" else 1
        account = 2 if currency == "JPY" else 1
        body.append(
            "INSERT INTO subscriptions"
            f"({SUB_COLUMNS}) VALUES ("
            f"{ledger}, {sql_str(name)}, {to_minor(amount, currency)}, {sql_str(currency)}, "
            f"8, {account}, {sql_str(period)}, 1, {epoch_day(2026, 12, anchor)}, {anchor}, {active});"
        )
    # 8 grants: every disclosure level appears, at least two revoked.
    window_from = shanghai(2026, 11, 1, 0, 0)
    window_to = shanghai(2027, 1, 1, 0, 0)
    levels = ["MASKED", "FULL", "AGGREGATE_ONLY", "MASKED", "FULL", "AGGREGATE_ONLY", "MASKED", "FULL"]
    precs = ["YUAN", "EXACT", "RANGE", "EXACT", "YUAN", "RANGE", "RANGE", "EXACT"]
    grants = []
    for index, (level, prec) in enumerate(zip(levels, precs), start=1):
        grants.append(
            {
                "id": f"edge-agent-{index:02d}",
                "ledgers": [1, 2] if index % 3 == 0 else [1],
                "level": level,
                "from": window_from,
                "to": window_to,
                "prec": prec,
                "maxRows": 10 * index,
                "exp": None,
                "revoked": index in (3, 7),
            }
        )
    body.append("")
    body.append("-- 8 agent grants, mixed disclosure and two revoked")
    body.append(
        "INSERT INTO meta(key, value) VALUES ("
        f"{sql_str('agent_grants_v1')}, {sql_str(json.dumps(grants, ensure_ascii=False, separators=(',', ':')))});"
    )
    # 32 audit records so the UI's take(30) truncation is exercised.
    audits = []
    for index in range(1, 33):
        audits.append(
            {
                "a": f"edge-agent-{(index % 8) + 1:02d}",
                "t": shanghai(2026, 12, 11, 8, 0) + index * 60_000,
                "act": "query" if index % 4 else "deny",
                "d": f"status={'deny' if index % 4 == 0 else 'allow'};row={index};edge-audit",
            }
        )
    body.append("-- 32 audit records: UI shows at most 30, two must be truncated")
    body.append(
        "INSERT INTO meta(key, value) VALUES ("
        f"{sql_str('agent_audit_log_v1')}, {sql_str(json.dumps(audits, ensure_ascii=False, separators=(',', ':')))});"
    )
    return wrap("many_subscriptions_and_agents", body)


def case_empty_ledger() -> str:
    """A brand-new ledger: zero entries, zero subscriptions, empty-state placeholders."""
    body = [
        "INSERT INTO ledgers(id, name, baseCurrency) VALUES (1, '空白账本', 'CNY');",
        "-- categories and accounts exist so pickers are not the thing under test",
        "INSERT INTO accounts(id, name, currency) VALUES (1, '现金', 'CNY');",
        "",
    ]
    body.extend(categories_sql())
    body.append("")
    body.append("-- deliberately no entries, no subscriptions, no grants, no audit rows")
    return wrap("empty_ledger", body)


def render_big_alipay() -> str:
    """45 legal Alipay UTF-8 data rows. Preview takes 30, so N = 15."""
    preamble = [
        "------------------------------------------------------------------------------------",
        "导出信息：",
        "姓名：李明",
        "支付宝账户：159******28",
        "起始时间：[2026-11-01 00:00:00]    终止时间：[2026-12-11 23:59:59]",
        "导出交易类型：[全部]",
        "导出时间：[2026-12-11 21:06:18]",
        "共45笔记录",
        "收入：5笔 2600.00元",
        "支出：40笔 1890.00元",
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
    categories = ["餐饮美食", "日用百货", "文化休闲", "交通出行", "转账", "数码电器", "医疗健康", "商业服务"]
    parties = ["韵苑食堂", "西区食堂", "校园文创店", "京东", "瑞幸咖啡", "家里", "校医院药房", "GitHub"]
    methods = ["余额", "余额宝", "花呗", "招商银行储蓄卡(3341)", "校园卡"]
    rows = []
    for index in range(1, 46):
        day = ((index - 1) % 28) + 1
        month = 11 if index <= 28 else 12
        hour = 8 + (index % 12)
        minute = (index * 7) % 60
        second = (index * 3) % 60
        occurred = f"2026-{month:02d}-{day:02d} {hour:02d}:{minute:02d}:{second:02d}"
        if index % 9 == 0:
            direction, amount, party, item = "收入", f"{200 + index}.00", "家里", "生活费转入"
            category = "转账"
        else:
            direction = "支出"
            amount = f"{8 + (index % 40)}.{index % 100:02d}"
            party = parties[index % len(parties)]
            item = f"边界导入第{index:02d}笔"
            category = categories[index % len(categories)]
        order = f"2026{month:02d}{day:02d}2200140000000000{index:04d}"
        merchant_order = f"M{index:04d}" if index % 4 == 0 else ""
        note = "预览截断探针" if index > 30 else ""
        rows.append(
            ",".join(
                [
                    occurred,
                    category,
                    party,
                    "/",
                    item,
                    direction,
                    amount,
                    methods[index % len(methods)],
                    "交易成功",
                    order,
                    merchant_order,
                    note,
                    "",
                ]
            )
        )
    return "\n".join(preamble + [ALIPAY_HEADER] + rows) + "\n"


RENDERERS = {
    "many_ledgers_and_accounts": case_many_ledgers_and_accounts,
    "huge_amounts": case_huge_amounts,
    "long_text_and_many_day_entries": case_long_text_and_many_day_entries,
    "six_row_calendar_full": case_six_row_calendar_full,
    "many_subscriptions_and_agents": case_many_subscriptions_and_agents,
    "empty_ledger": case_empty_ledger,
}


def generate(case: str, out_dir: Path) -> list[Path]:
    out_dir.mkdir(parents=True, exist_ok=True)
    selected = CASES if case == "all" else (case,)
    written: list[Path] = []
    for name in selected:
        path = out_dir / f"case_{name}.sql"
        path.write_text(RENDERERS[name](), encoding="utf-8")
        written.append(path)
    # Always emit the import-preview batch; the UI truncates above 30 rows.
    csv_path = out_dir / "big_alipay_45rows.csv"
    csv_path.write_text(render_big_alipay(), encoding="utf-8")
    written.append(csv_path)
    return written


def main() -> None:
    parser = argparse.ArgumentParser(description="Generate CampusLedger layout edge-case fixtures")
    parser.add_argument("--case", default="all", choices=(*CASES, "all"), help="fixture name or all")
    parser.add_argument("--out", default="/tmp/campusledger_edge", help="output directory")
    args = parser.parse_args()
    written = generate(args.case, Path(args.out))
    for path in written:
        print(path)


if __name__ == "__main__":
    main()
