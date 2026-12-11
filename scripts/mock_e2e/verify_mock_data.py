#!/usr/bin/env python3
"""Offline self-check for scripts/mock_e2e/generate_mock_data.py.

Must be run with HOME under /tmp/ so it never touches a real user profile.
Does not start the app, a browser, or any networked service.
"""

import os

assert os.environ.get("HOME", "").startswith("/tmp/"), "HOME must be under /tmp/ before this script runs"

import json
import sqlite3
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET
import zipfile
from datetime import datetime, timedelta, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parent
GENERATOR = ROOT / "generate_mock_data.py"
OUT = Path("/tmp/campusledger_mock_check")
SHANGHAI = timezone(timedelta(hours=8))

KINDS = {"EXPENSE", "INCOME", "TRANSFER"}
SOURCES = {"MANUAL", "SUBSCRIPTION", "HUST", "ALIPAY", "WECHAT", "NOTIFICATION", "AGENT"}
STATUSES = {"CONFIRMED", "PENDING"}
PERIODS = {"WEEKLY", "MONTHLY", "QUARTERLY", "YEARLY"}
EXPENSE_CATEGORIES = set(range(1, 10))
INCOME_CATEGORIES = set(range(10, 14))
REQUIRED_SOURCES = {"MANUAL", "ALIPAY", "WECHAT", "HUST", "SUBSCRIPTION"}

ALIPAY_HEADER = "交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,交易状态,交易订单号,商家订单号,备注,"
WECHAT_HEADER = ["交易时间", "交易类型", "交易对方", "商品", "收/支", "金额(元)", "支付方式", "当前状态", "交易单号", "商户单号", "备注"]


def fail(message: str) -> None:
    print(f"FAIL: {message}", file=sys.stderr)
    raise SystemExit(1)


def check(condition: bool, message: str) -> None:
    if not condition:
        fail(message)


def schema(conn: sqlite3.Connection) -> None:
    conn.executescript(
        """
        CREATE TABLE ledgers (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            name TEXT NOT NULL,
            baseCurrency TEXT NOT NULL
        );
        CREATE TABLE categories (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            name TEXT NOT NULL,
            icon TEXT NOT NULL,
            kind TEXT NOT NULL
        );
        CREATE TABLE accounts (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            name TEXT NOT NULL,
            currency TEXT NOT NULL
        );
        CREATE TABLE entries (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            ledgerId INTEGER NOT NULL,
            kind TEXT NOT NULL,
            originalMinor INTEGER NOT NULL,
            originalCurrency TEXT NOT NULL,
            baseMinor INTEGER NOT NULL,
            baseCurrency TEXT NOT NULL,
            rateSnapshot REAL NOT NULL,
            categoryId INTEGER NOT NULL,
            accountId INTEGER,
            merchant TEXT NOT NULL,
            note TEXT NOT NULL,
            epochMillis INTEGER NOT NULL,
            source TEXT NOT NULL,
            status TEXT NOT NULL,
            dedupKey TEXT,
            subscriptionId INTEGER,
            deleted INTEGER NOT NULL,
            revision INTEGER NOT NULL
        );
        CREATE UNIQUE INDEX index_entries_dedupKey ON entries(dedupKey);
        CREATE TABLE entry_history (
            historyId INTEGER PRIMARY KEY AUTOINCREMENT,
            entryId INTEGER NOT NULL,
            ledgerId INTEGER NOT NULL,
            kind TEXT NOT NULL,
            originalMinor INTEGER NOT NULL,
            originalCurrency TEXT NOT NULL,
            baseMinor INTEGER NOT NULL,
            baseCurrency TEXT NOT NULL,
            rateSnapshot REAL NOT NULL,
            categoryId INTEGER NOT NULL,
            accountId INTEGER,
            merchant TEXT NOT NULL,
            note TEXT NOT NULL,
            epochMillis INTEGER NOT NULL,
            source TEXT NOT NULL,
            status TEXT NOT NULL,
            dedupKey TEXT,
            subscriptionId INTEGER,
            deleted INTEGER NOT NULL,
            revision INTEGER NOT NULL,
            archivedAtMillis INTEGER NOT NULL
        );
        CREATE TABLE subscriptions (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            ledgerId INTEGER NOT NULL,
            name TEXT NOT NULL,
            amountMinor INTEGER NOT NULL,
            currency TEXT NOT NULL,
            categoryId INTEGER NOT NULL,
            accountId INTEGER,
            period TEXT NOT NULL,
            everyN INTEGER NOT NULL,
            nextDueEpochDay INTEGER NOT NULL,
            anchorDayOfMonth INTEGER NOT NULL,
            active INTEGER NOT NULL
        );
        CREATE TABLE exchange_rates (
            fromCurrency TEXT NOT NULL,
            toCurrency TEXT NOT NULL,
            rate REAL NOT NULL,
            fetchedAtMillis INTEGER NOT NULL,
            manual INTEGER NOT NULL,
            PRIMARY KEY (fromCurrency, toCurrency)
        );
        CREATE TABLE meta (
            key TEXT NOT NULL PRIMARY KEY,
            value TEXT
        );
        """
    )
    categories = [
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
    conn.executemany("INSERT INTO categories(id, name, icon, kind) VALUES (?, ?, ?, ?)", categories)
    conn.execute("INSERT INTO ledgers(id, name, baseCurrency) VALUES (1, '校园', 'CNY')")
    for index, name in enumerate(("现金", "校园卡", "微信", "支付宝"), start=1):
        conn.execute("INSERT INTO accounts(id, name, currency) VALUES (?, ?, 'CNY')", (index, name))
    conn.commit()


def assert_seed(conn: sqlite3.Connection, seed_sql: str) -> dict:
    conn.executescript(seed_sql)
    # Re-running the seed must stay idempotent for entries / rates / grants.
    conn.executescript(seed_sql)

    ledgers = conn.execute("SELECT id, name, baseCurrency FROM ledgers ORDER BY id").fetchall()
    check(len(ledgers) >= 2, f"ledgers {len(ledgers)} < 2")
    check(any(row[0] == 2 and row[1] == "旅行" and row[2] == "JPY" for row in ledgers), "missing 旅行/JPY ledger")

    rows = conn.execute(
        """
        SELECT ledgerId, kind, originalMinor, originalCurrency, baseMinor, baseCurrency,
               rateSnapshot, categoryId, accountId, merchant, note, epochMillis, source,
               status, dedupKey, subscriptionId, deleted, revision
        FROM entries
        """
    ).fetchall()
    check(len(rows) >= 40, f"entries {len(rows)} < 40")
    expense_cats = set()
    income_cats = set()
    sources = set()
    foreign = 0
    dec_days = set()
    dec11 = 0
    nov = 0
    jpy_ledger = 0
    dedup = set()
    for row in rows:
        (
            ledger_id, kind, original_minor, original_ccy, base_minor, base_ccy,
            rate, category_id, account_id, merchant, note, epoch, source,
            status, dedup_key, _subscription_id, deleted, revision,
        ) = row
        check(None not in (ledger_id, kind, original_minor, original_ccy, base_minor, base_ccy, rate, category_id, merchant, note, epoch, source, status, dedup_key, deleted, revision), "NULL in required entry column")
        check(kind in KINDS, f"illegal kind {kind}")
        check(source in SOURCES, f"illegal source {source}")
        check(status == "CONFIRMED", f"status {status}")
        check(deleted == 0 and revision == 0, "deleted/revision not 0")
        check(dedup_key not in dedup, f"duplicate dedupKey {dedup_key}")
        dedup.add(dedup_key)
        check(account_id in (1, 2, 3, 4), f"bad account {account_id}")
        if kind == "EXPENSE":
            check(category_id in EXPENSE_CATEGORIES, f"expense category {category_id}")
            expense_cats.add(category_id)
        elif kind == "INCOME":
            check(category_id in INCOME_CATEGORIES, f"income category {category_id}")
            income_cats.add(category_id)
        sources.add(source)
        if original_ccy != base_ccy:
            foreign += 1
            check(rate > 0, "non-positive fx rate")
        when = datetime.fromtimestamp(epoch / 1000, SHANGHAI)
        check(6 <= when.hour <= 22, f"epoch not daytime Shanghai: {when.isoformat()}")
        if when.year == 2026 and when.month == 12 and ledger_id == 1:
            dec_days.add(when.day)
            if when.day == 11:
                dec11 += 1
        if when.year == 2026 and when.month == 11:
            nov += 1
        if ledger_id == 2:
            jpy_ledger += 1
            check(base_ccy == "JPY", "ledger 2 base currency")
    check(expense_cats == EXPENSE_CATEGORIES, f"expense categories {sorted(expense_cats)}")
    check(income_cats == INCOME_CATEGORIES, f"income categories {sorted(income_cats)}")
    check(REQUIRED_SOURCES <= sources, f"sources {sorted(sources)}")
    check(foreign >= 4, f"foreign rows {foreign} < 4")
    check(len(dec_days) >= 10, f"December days {sorted(dec_days)}")
    check(4 <= dec11 <= 5, f"Dec 11 rows {dec11}")
    check(nov >= 10, f"November rows {nov}")
    check(jpy_ledger >= 5, f"JPY ledger rows {jpy_ledger}")

    subs = conn.execute(
        "SELECT name, currency, period, nextDueEpochDay, active FROM subscriptions ORDER BY id"
    ).fetchall()
    check(len(subs) == 4, f"subscriptions {len(subs)} != 4")
    check(sum(1 for row in subs if row[4] == 0) == 1, "expected exactly 1 paused subscription")
    check(any(row[1] == "USD" for row in subs), "missing USD subscription")
    for name, _currency, period, due, active in subs:
        check(period in PERIODS, f"illegal period on {name}")
        check(active in (0, 1), f"illegal active on {name}")
        check(datetime(2026, 12, 20).toordinal() <= datetime(1970, 1, 1).toordinal() + due <= datetime(2026, 12, 31).toordinal(), f"{name} nextDueEpochDay {due} not late December 2026")

    rates = dict(conn.execute("SELECT fromCurrency || '->' || toCurrency, rate FROM exchange_rates").fetchall())
    for key, expected in (("USD->CNY", 7.25), ("JPY->CNY", 0.0485), ("HKD->CNY", 0.932), ("EUR->CNY", 7.85)):
        check(abs(rates.get(key, 0) - expected) < 1e-9, f"rate {key}")

    raw = conn.execute("SELECT value FROM meta WHERE key = 'agent_grants_v1'").fetchone()
    check(raw and raw[0], "missing agent_grants_v1")
    grants = json.loads(raw[0])
    check(isinstance(grants, list) and len(grants) == 2, "agent_grants_v1 must be a 2-item array")
    by_id = {item["id"]: item for item in grants}
    daily = by_id["assistant-daily"]
    old = by_id["old-bot"]
    check(daily["ledgers"] == [1] and daily["level"] == "MASKED" and daily["prec"] == "YUAN", "assistant-daily grant")
    check(daily["maxRows"] == 50 and daily["exp"] is None and daily["revoked"] is False, "assistant-daily flags")
    check(old["level"] == "AGGREGATE_ONLY" and old["prec"] == "RANGE" and old["revoked"] is True, "old-bot grant")
    check(old["maxRows"] == 10 and old["exp"] is None, "old-bot flags")
    return {
        "ledgers": len(ledgers),
        "entries": len(rows),
        "foreign": foreign,
        "december_days": len(dec_days),
        "dec11": dec11,
        "november": nov,
        "jpy_ledger": jpy_ledger,
        "subscriptions": len(subs),
        "paused": sum(1 for row in subs if row[4] == 0),
        "grants": len(grants),
    }


def assert_alipay(path: Path) -> int:
    raw = path.read_bytes()
    text = raw.decode("utf-8")
    check("交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,交易状态,交易订单号,商家订单号,备注," in text, "alipay header missing")
    lines = text.splitlines()
    header_at = next(i for i, line in enumerate(lines) if line == ALIPAY_HEADER)
    data = [line for line in lines[header_at + 1 :] if line.strip()]
    check(len(data) == 10, f"alipay data rows {len(data)} != 10")
    directions = []
    orders = []
    for line in data:
        cols = line.split(",")
        check(len(cols) >= 12, f"alipay short row: {line}")
        check(cols[0].startswith("2026-12-"), f"alipay date {cols[0]}")
        directions.append(cols[5])
        orders.append(cols[9])
    check(directions.count("不计收支") == 1, "alipay 不计收支")
    check(directions.count("收入") == 1, "alipay income")
    check(directions.count("支出") == 8, "alipay expenses")
    check(len(set(orders)) == 10 and all(orders), "alipay order numbers")
    return len(data)


def _xml_text(cell: ET.Element) -> str:
    ns = "{http://schemas.openxmlformats.org/spreadsheetml/2006/main}"
    inline = cell.find(f"{ns}is/{ns}t")
    if inline is not None and inline.text is not None:
        return inline.text
    value = cell.find(f"{ns}v")
    if value is not None and value.text is not None:
        return value.text
    return ""


def assert_wechat(path: Path) -> int:
    check(zipfile.is_zipfile(path), "wechat xlsx is not a zip")
    with zipfile.ZipFile(path) as zf:
        names = set(zf.namelist())
        for required in (
            "[Content_Types].xml",
            "_rels/.rels",
            "xl/workbook.xml",
            "xl/_rels/workbook.xml.rels",
            "xl/worksheets/sheet1.xml",
        ):
            check(required in names, f"xlsx missing {required}")
        sheet = ET.fromstring(zf.read("xl/worksheets/sheet1.xml"))
        ET.fromstring(zf.read("xl/workbook.xml"))
        ET.fromstring(zf.read("xl/_rels/workbook.xml.rels"))
        ET.fromstring(zf.read("[Content_Types].xml"))
    ns = "{http://schemas.openxmlformats.org/spreadsheetml/2006/main}"
    rows = []
    for row in sheet.findall(f"{ns}sheetData/{ns}row"):
        rows.append([_xml_text(cell) for cell in row.findall(f"{ns}c")])
    header_at = next(
        (i for i, row in enumerate(rows) if "交易时间" in row and any(cell.replace(" ", "") == "收/支" for cell in row)),
        -1,
    )
    check(header_at >= 0, "wechat header not found")
    check(rows[header_at][: len(WECHAT_HEADER)] == WECHAT_HEADER, f"wechat header {rows[header_at]}")
    data = [row for row in rows[header_at + 1 :] if row and row[0].strip()]
    check(len(data) == 8, f"wechat data rows {len(data)} != 8")
    directions = [row[4] for row in data]
    check(directions.count("中性交易") == 1, "wechat 中性交易")
    check(all(row[0].startswith("2026-12-") for row in data), "wechat dates")
    check(len({row[8] for row in data}) == 8, "wechat order numbers")
    return len(data)


def main() -> None:
    subprocess.run([sys.executable, str(GENERATOR), "--out", str(OUT)], check=True)
    seed = (OUT / "seed.sql").read_text(encoding="utf-8")
    with tempfile.TemporaryDirectory(prefix="campusledger-mock-", dir="/tmp") as tmp:
        db_path = Path(tmp) / "mock.db"
        conn = sqlite3.connect(db_path)
        try:
            schema(conn)
            summary = assert_seed(conn, seed)
        finally:
            conn.close()
    alipay_rows = assert_alipay(OUT / "mock_alipay_utf8.csv")
    wechat_rows = assert_wechat(OUT / "mock_wechat.xlsx")
    print(
        "OK mock fixtures: "
        f"ledgers={summary['ledgers']} entries={summary['entries']} "
        f"foreign={summary['foreign']} dec_days={summary['december_days']} "
        f"dec11={summary['dec11']} nov={summary['november']} jpy_ledger={summary['jpy_ledger']} "
        f"subscriptions={summary['subscriptions']} paused={summary['paused']} "
        f"grants={summary['grants']} alipay_rows={alipay_rows} wechat_rows={wechat_rows}"
    )


if __name__ == "__main__":
    main()
