#!/usr/bin/env python3
import os

assert os.environ.get("HOME", "").startswith("/tmp/"), "HOME must be under /tmp/ before this script runs"

"""Offline self-check for scripts/mock_e2e/edge_cases.py.

Must be run with HOME under /tmp/ so it never touches a real user profile.
Does not start the app, a browser, or any networked service.
"""

import json
import sqlite3
import subprocess
import sys
import tempfile
from datetime import datetime, timedelta, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parent
GENERATOR = ROOT / "edge_cases.py"
OUT = Path("/tmp/campusledger_edge_check")
SHANGHAI = timezone(timedelta(hours=8))

CASES = (
    "many_ledgers_and_accounts",
    "huge_amounts",
    "long_text_and_many_day_entries",
    "six_row_calendar_full",
    "many_subscriptions_and_agents",
    "empty_ledger",
)

KINDS = {"EXPENSE", "INCOME", "TRANSFER"}
SOURCES = {"MANUAL", "SUBSCRIPTION", "HUST", "ALIPAY", "WECHAT", "NOTIFICATION", "AGENT"}
STATUSES = {"CONFIRMED", "PENDING"}
PERIODS = {"WEEKLY", "MONTHLY", "QUARTERLY", "YEARLY"}
LEVELS = {"AGGREGATE_ONLY", "MASKED", "FULL"}
PRECISIONS = {"EXACT", "YUAN", "RANGE"}
ZERO_DECIMAL = {"JPY", "KRW"}
ALIPAY_HEADER = "交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,交易状态,交易订单号,商家订单号,备注,"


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
    conn.commit()


def load_case(sql_path: Path) -> sqlite3.Connection:
    check(sql_path.is_file(), f"missing fixture {sql_path}")
    conn = sqlite3.connect(":memory:")
    schema(conn)
    conn.executescript(sql_path.read_text(encoding="utf-8"))
    return conn


def assert_entry_shape(row: tuple, *, known_ledgers: set[int], known_accounts: set[int]) -> None:
    (
        ledger_id, kind, original_minor, original_ccy, base_minor, base_ccy,
        rate, category_id, account_id, merchant, note, epoch, source,
        status, dedup_key, _subscription_id, deleted, revision,
    ) = row
    check(
        None not in (
            ledger_id, kind, original_minor, original_ccy, base_minor, base_ccy,
            rate, category_id, merchant, note, epoch, source, status, dedup_key, deleted, revision,
        ),
        "NULL in required entry column",
    )
    check(ledger_id in known_ledgers, f"entry ledger {ledger_id} not in fixture ledgers")
    check(kind in KINDS, f"illegal kind {kind}")
    check(source in SOURCES, f"illegal source {source}")
    check(status in STATUSES, f"illegal status {status}")
    check(1 <= category_id <= 13, f"category {category_id} out of seed range")
    check(account_id is None or account_id in known_accounts, f"unknown account {account_id}")
    check(isinstance(merchant, str) and isinstance(note, str), "merchant/note must be text")
    check(rate > 0, "non-positive rateSnapshot")
    check(deleted in (0, 1) and isinstance(revision, int), "deleted/revision type")
    check(isinstance(epoch, int) and epoch > 0, "epochMillis")
    if original_ccy == base_ccy:
        check(abs(rate - 1.0) < 1e-9, f"same-currency rate {rate}")


def entries_of(conn: sqlite3.Connection) -> list[tuple]:
    return conn.execute(
        """
        SELECT ledgerId, kind, originalMinor, originalCurrency, baseMinor, baseCurrency,
               rateSnapshot, categoryId, accountId, merchant, note, epochMillis, source,
               status, dedupKey, subscriptionId, deleted, revision
        FROM entries
        """
    ).fetchall()


def assert_many_ledgers(conn: sqlite3.Connection) -> None:
    ledgers = conn.execute("SELECT id, name, baseCurrency FROM ledgers ORDER BY id").fetchall()
    accounts = conn.execute("SELECT id, name, currency FROM accounts ORDER BY id").fetchall()
    check(len(ledgers) == 10, f"ledgers {len(ledgers)} != 10")
    check(len(accounts) == 10, f"accounts {len(accounts)} != 10")
    currencies = [row[2] for row in ledgers]
    check(set(currencies) >= {"CNY", "USD", "JPY", "EUR", "HKD", "GBP", "KRW", "SGD"}, f"ledger currencies {currencies}")
    check(
        any(row[1] == "研究生实验室高性能计算专项报销账本" for row in ledgers),
        "missing the named long ledger",
    )
    check(any(len(row[1]) >= 20 for row in accounts), "missing long account name")
    check(len({row[1] for row in ledgers}) == 10, "duplicate ledger names")
    check(len({row[1] for row in accounts}) == 10, "duplicate account names")
    check(all(len(row[2]) == 3 and row[2].isalpha() for row in ledgers), "ledger currency must be ISO-like")
    check(all(len(row[2]) == 3 and row[2].isalpha() for row in accounts), "account currency must be ISO-like")
    cats = conn.execute("SELECT COUNT(*) FROM categories").fetchone()[0]
    check(cats == 13, f"categories {cats} != 13")
    known_ledgers = {row[0] for row in ledgers}
    known_accounts = {row[0] for row in accounts}
    ledger_base = {row[0]: row[2] for row in ledgers}
    for row in entries_of(conn):
        assert_entry_shape(row, known_ledgers=known_ledgers, known_accounts=known_accounts)
        check(row[5] == ledger_base[row[0]], "base currency mismatch")


def assert_huge_amounts(conn: sqlite3.Connection) -> None:
    ledgers = {row[0]: row[2] for row in conn.execute("SELECT id, name, baseCurrency FROM ledgers")}
    accounts = {row[0] for row in conn.execute("SELECT id FROM accounts")}
    rows = entries_of(conn)
    check(len(rows) >= 4, f"huge_amounts rows {len(rows)} < 4")
    seen_cny_expense = False
    seen_jpy = False
    seen_negative_net_inputs = False
    seen_fx = False
    for row in rows:
        assert_entry_shape(row, known_ledgers=set(ledgers), known_accounts=accounts)
        kind, original_minor, original_ccy, base_minor, base_ccy = row[1], row[2], row[3], row[4], row[5]
        check(base_ccy == ledgers[row[0]], "huge base currency")
        if kind == "EXPENSE" and original_ccy == "CNY" and original_minor == 12_845_099:
            seen_cny_expense = True
        if original_ccy == "JPY" and original_minor >= 1_500_000:
            seen_jpy = True
            if base_ccy == "JPY":
                check(base_minor == original_minor, "JPY 0-decimal same-currency baseMinor drifted")
            else:
                check(base_minor > original_minor, "JPY converted into a 2-decimal base should scale up")
        if original_ccy != base_ccy:
            seen_fx = True
        if kind == "EXPENSE" and base_minor >= 99_999_999:
            seen_negative_net_inputs = True
    check(seen_cny_expense, "missing 6-7 digit CNY expense (¥128,450.99)")
    check(seen_jpy, "missing JP¥1,500,000")
    check(seen_fx, "missing foreign high-amount conversion")
    check(seen_negative_net_inputs, "missing expense large enough for -¥999,999.99 net")
    income = conn.execute(
        "SELECT COALESCE(SUM(baseMinor), 0) FROM entries WHERE kind = 'INCOME' AND deleted = 0 AND baseCurrency = 'CNY'"
    ).fetchone()[0]
    expense = conn.execute(
        "SELECT COALESCE(SUM(baseMinor), 0) FROM entries WHERE kind = 'EXPENSE' AND deleted = 0 AND baseCurrency = 'CNY'"
    ).fetchone()[0]
    check(income - expense <= -99_999_999, f"CNY net {income - expense} is not <= -¥999,999.99")


def assert_long_text(conn: sqlite3.Connection) -> None:
    ledgers = {row[0] for row in conn.execute("SELECT id FROM ledgers")}
    accounts = {row[0] for row in conn.execute("SELECT id FROM accounts")}
    rows = entries_of(conn)
    check(len(rows) == 20, f"Dec 11 rows {len(rows)} != 20")
    sources = set()
    long_merchant = False
    long_note = False
    fx = False
    for row in rows:
        assert_entry_shape(row, known_ledgers=ledgers, known_accounts=accounts)
        when = datetime.fromtimestamp(row[11] / 1000, SHANGHAI)
        check(when.year == 2026 and when.month == 12 and when.day == 11, f"not 2026-12-11: {when.isoformat()}")
        sources.add(row[12])
        if len(row[9]) >= 40:
            long_merchant = True
        if len(row[10]) >= 80:
            long_note = True
        if row[3] != row[5]:
            fx = True
    check(sources >= {"MANUAL", "SUBSCRIPTION", "HUST", "ALIPAY", "WECHAT", "NOTIFICATION"}, f"sources {sorted(sources)}")
    check("AGENT" in sources, "missing AGENT source tag")
    check(long_merchant, "missing 40+ char merchant")
    check(long_note, "missing 80+ char note")
    check(fx, "missing foreign conversion row")
    dedup = conn.execute("SELECT COUNT(DISTINCT dedupKey), COUNT(*) FROM entries").fetchone()
    check(dedup[0] == dedup[1] == 20, "dedupKey not unique")


def assert_six_row(conn: sqlite3.Connection) -> None:
    ledgers = {row[0]: row[2] for row in conn.execute("SELECT id, name, baseCurrency FROM ledgers")}
    accounts = {row[0] for row in conn.execute("SELECT id FROM accounts")}
    check("CNY" in ledgers.values(), "six-row fixture needs a CNY ledger")
    rows = entries_of(conn)
    days = set()
    income_only_days = set()
    tiny = False
    huge = False
    by_day_kinds: dict[int, set[str]] = {}
    by_day_expense: dict[int, int] = {}
    for row in rows:
        assert_entry_shape(row, known_ledgers=set(ledgers), known_accounts=accounts)
        when = datetime.fromtimestamp(row[11] / 1000, SHANGHAI)
        check(when.year == 2026 and when.month == 8, f"not August 2026: {when.isoformat()}")
        days.add(when.day)
        by_day_kinds.setdefault(when.day, set()).add(row[1])
        if row[1] == "EXPENSE":
            by_day_expense[when.day] = by_day_expense.get(when.day, 0) + row[4]
            if row[4] == 1:
                tiny = True
            if row[4] >= 15_000_000:
                huge = True
    check(days == set(range(1, 32)), f"August coverage {sorted(days)}")
    for day, kinds in by_day_kinds.items():
        if "EXPENSE" not in kinds and "INCOME" in kinds:
            income_only_days.add(day)
    check(income_only_days, "missing income-only day")
    check(tiny, "missing ¥0.01 expense")
    check(huge, "missing ¥150,000 expense")
    first = datetime(2026, 8, 1)
    check(first.weekday() == 5, "2026-08-01 must be Saturday")
    # datetime.weekday() is already Monday=0, matching LedgerScreen dayOfWeek.value - 1.
    lead = first.weekday()
    check(lead == 5, f"Monday-first lead {lead} != 5")
    rows_n = (lead + 31 + 6) // 7
    check(rows_n == 6, f"calendar rows {rows_n} != 6")


def assert_subscriptions_and_agents(conn: sqlite3.Connection) -> None:
    ledgers = {row[0] for row in conn.execute("SELECT id FROM ledgers")}
    accounts = {row[0] for row in conn.execute("SELECT id FROM accounts")}
    check(ledgers and accounts, "subscription fixture missing ledger/account")
    subs = conn.execute(
        "SELECT name, amountMinor, currency, period, everyN, active, categoryId, accountId, anchorDayOfMonth FROM subscriptions"
    ).fetchall()
    check(len(subs) == 12, f"subscriptions {len(subs)} != 12")
    periods = {row[3] for row in subs}
    currencies = {row[2] for row in subs}
    active = [row[5] for row in subs]
    check(periods >= {"WEEKLY", "MONTHLY", "QUARTERLY", "YEARLY"}, f"periods {periods}")
    check(currencies >= {"CNY", "USD", "JPY", "EUR"}, f"subscription currencies {currencies}")
    check(any(flag == 1 for flag in active) and any(flag == 0 for flag in active), "need mixed active/paused")
    check(any(len(row[0]) >= 16 for row in subs), "missing long subscription name")
    for name, amount, currency, period, every_n, flag, category_id, account_id, anchor in subs:
        check(period in PERIODS, f"illegal period {period}")
        check(flag in (0, 1), f"illegal active on {name}")
        check(every_n >= 1, f"everyN on {name}")
        check(amount > 0, f"amount on {name}")
        check(1 <= category_id <= 13, f"category on {name}")
        check(account_id in accounts, f"account on {name}")
        check(1 <= anchor <= 31, f"anchor on {name}")
        if currency == "JPY":
            check(amount == int(amount), "JPY amount must be whole minor units")

    raw = conn.execute("SELECT value FROM meta WHERE key = 'agent_grants_v1'").fetchone()
    check(raw and raw[0], "missing agent_grants_v1")
    grants = json.loads(raw[0])
    check(isinstance(grants, list) and len(grants) == 8, f"grants {len(grants) if isinstance(grants, list) else 'not-list'} != 8")
    levels = set()
    revoked = 0
    for grant in grants:
        for key in ("id", "ledgers", "level", "from", "to", "prec", "maxRows", "exp", "revoked"):
            check(key in grant, f"grant missing {key}")
        check(grant["level"] in LEVELS, f"illegal level {grant['level']}")
        check(grant["prec"] in PRECISIONS, f"illegal prec {grant['prec']}")
        check(isinstance(grant["ledgers"], list) and grant["ledgers"], "empty ledgers")
        check(all(item in ledgers for item in grant["ledgers"]), "grant ledger out of fixture")
        check(isinstance(grant["revoked"], bool), "revoked must be bool")
        check(grant["maxRows"] >= 1, "maxRows")
        check(grant["from"] < grant["to"], "grant window")
        levels.add(grant["level"])
        if grant["revoked"]:
            revoked += 1
    check(levels == LEVELS, f"disclosure levels {levels}")
    check(revoked >= 1, "missing revoked grant")

    audit_raw = conn.execute("SELECT value FROM meta WHERE key = 'agent_audit_log_v1'").fetchone()
    check(audit_raw and audit_raw[0], "missing agent_audit_log_v1")
    audits = json.loads(audit_raw[0])
    check(isinstance(audits, list) and len(audits) >= 30, f"audits {len(audits) if isinstance(audits, list) else 'not-list'} < 30")
    for rec in audits:
        for key in ("a", "t", "act", "d"):
            check(key in rec, f"audit missing {key}")
        check(isinstance(rec["a"], str) and rec["a"], "audit agent id")
        check(isinstance(rec["t"], int) and rec["t"] > 0, "audit timestamp")
        check(isinstance(rec["d"], str) and rec["d"], "audit detail")


def assert_empty_ledger(conn: sqlite3.Connection) -> None:
    ledgers = conn.execute("SELECT name, baseCurrency FROM ledgers").fetchall()
    check(len(ledgers) == 1, f"empty fixture ledgers {len(ledgers)} != 1")
    check(ledgers[0][1] in {"CNY", "USD", "JPY", "EUR"}, f"empty ledger currency {ledgers[0][1]}")
    entries = conn.execute("SELECT COUNT(*) FROM entries").fetchone()[0]
    subs = conn.execute("SELECT COUNT(*) FROM subscriptions").fetchone()[0]
    check(entries == 0, f"empty ledger has {entries} entries")
    check(subs == 0, f"empty ledger has {subs} subscriptions")
    grants = conn.execute("SELECT value FROM meta WHERE key = 'agent_grants_v1'").fetchone()
    check(grants is None or grants[0] in (None, "", "[]"), "empty ledger should not seed grants")


def assert_alipay(path: Path) -> int:
    check(path.is_file(), f"missing {path}")
    text = path.read_text(encoding="utf-8")
    check(ALIPAY_HEADER in text, "alipay header missing")
    lines = text.splitlines()
    header_at = next((i for i, line in enumerate(lines) if line == ALIPAY_HEADER), -1)
    check(header_at >= 0, "alipay header line not exact")
    data = [line for line in lines[header_at + 1 :] if line.strip()]
    check(len(data) == 45, f"alipay data rows {len(data)} != 45")
    orders = []
    directions = []
    for line in data:
        cols = line.split(",")
        check(len(cols) >= 12, f"alipay short row: {line}")
        check(cols[0].startswith("2026-"), f"alipay date {cols[0]}")
        check(cols[5] in {"支出", "收入", "不计收支"}, f"alipay direction {cols[5]}")
        check(cols[7], "alipay method empty")
        check(cols[8] == "交易成功", f"alipay status {cols[8]}")
        orders.append(cols[9])
        directions.append(cols[5])
        amount = cols[6]
        check(amount.count(".") == 1 and amount.replace(".", "", 1).isdigit(), f"alipay amount {amount}")
    check(len(set(orders)) == 45 and all(orders), "alipay order numbers")
    check(directions.count("支出") >= 30, "alipay needs enough 支出 rows to pass the >30 preview gate")
    # ImportScreen previews 30 rows and renders "其余 N 笔将一并导入".
    check(len(data) - 30 == 15, f"truncation remainder {len(data) - 30} != 15")
    return len(data)


def main() -> None:
    subprocess.run([sys.executable, str(GENERATOR), "--case", "all", "--out", str(OUT)], check=True)
    checkers = {
        "many_ledgers_and_accounts": assert_many_ledgers,
        "huge_amounts": assert_huge_amounts,
        "long_text_and_many_day_entries": assert_long_text,
        "six_row_calendar_full": assert_six_row,
        "many_subscriptions_and_agents": assert_subscriptions_and_agents,
        "empty_ledger": assert_empty_ledger,
    }
    with tempfile.TemporaryDirectory(prefix="campusledger-edge-", dir="/tmp") as tmp:
        # Keep sqlite files out of the real home even if a future change switches off :memory:.
        check(str(tmp).startswith("/tmp/"), f"temp dir escaped /tmp: {tmp}")
        for name, checker in checkers.items():
            conn = load_case(OUT / f"case_{name}.sql")
            try:
                checker(conn)
            finally:
                conn.close()
    alipay_rows = assert_alipay(OUT / "big_alipay_45rows.csv")
    print(
        "OK edge fixtures: "
        + " ".join(f"{name}=pass" for name in CASES)
        + f" alipay_rows={alipay_rows}"
    )


if __name__ == "__main__":
    main()
