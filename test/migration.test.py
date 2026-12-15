import sqlite3
from pathlib import Path

migration = Path(__file__).resolve().parents[1] / "migrations" / "0001_payments_and_entitlements.sql"
sql = migration.read_text(encoding="utf-8")
db = sqlite3.connect(":memory:")
db.execute("PRAGMA foreign_keys = ON")
db.executescript(sql)

expected_tables = {"payment_orders", "paypal_webhook_events", "access_entitlements"}
tables = {
    row[0] for row in db.execute(
        "SELECT name FROM sqlite_master WHERE type='table'"
    )
}
assert expected_tables <= tables, f"Tabelas ausentes: {expected_tables - tables}"

expected_indexes = {
    "idx_payment_orders_buyer",
    "idx_payment_orders_status",
    "idx_paypal_events_status",
    "idx_entitlements_buyer_status",
}
indexes = {
    row[0] for row in db.execute(
        "SELECT name FROM sqlite_master WHERE type='index'"
    )
}
assert expected_indexes <= indexes, f"Índices ausentes: {expected_indexes - indexes}"

# Migração pode ser reaplicada sem duplicar objetos.
db.executescript(sql)

db.execute(
    """INSERT INTO payment_orders
       (id, purchase_type, product_code, buyer_id, amount_minor, currency, status)
       VALUES (?, ?, ?, ?, ?, ?, ?)""",
    ("order-1", "one_time", "premium", "buyer-1", 1000, "USD", "completed"),
)
db.execute(
    """INSERT INTO access_entitlements
       (id, buyer_id, product_code, source_order_id, status, starts_at)
       VALUES (?, ?, ?, ?, ?, ?)""",
    ("entitlement-1", "buyer-1", "premium", "order-1", "active", "2026-12-14T00:00:00Z"),
)

invalid_statements = [
    """INSERT INTO payment_orders
       (id, purchase_type, product_code, buyer_id, amount_minor, currency, status)
       VALUES ('bad-type', 'monthly', 'premium', 'buyer-1', 1000, 'USD', 'created')""",
    """INSERT INTO payment_orders
       (id, purchase_type, product_code, buyer_id, amount_minor, currency, status)
       VALUES ('bad-amount', 'one_time', 'premium', 'buyer-1', 0, 'USD', 'created')""",
    """INSERT INTO access_entitlements
       (id, buyer_id, product_code, source_order_id, status, starts_at)
       VALUES ('orphan', 'buyer-1', 'premium', 'missing-order', 'active', '2026-12-14T00:00:00Z')""",
    """INSERT INTO paypal_webhook_events (event_id, event_type, processing_status)
       VALUES ('event-1', 'PAYMENT.CAPTURE.COMPLETED', 'paid')""",
]
for statement in invalid_statements:
    try:
        db.execute(statement)
    except sqlite3.IntegrityError:
        continue
    raise AssertionError(f"Restrição não bloqueou SQL inválido: {statement}")

# A chave primária do evento impede duplicidade.
db.execute(
    "INSERT INTO paypal_webhook_events (event_id, event_type) VALUES (?, ?)",
    ("event-1", "PAYMENT.CAPTURE.COMPLETED"),
)
try:
    db.execute(
        "INSERT INTO paypal_webhook_events (event_id, event_type) VALUES (?, ?)",
        ("event-1", "PAYMENT.CAPTURE.COMPLETED"),
    )
except sqlite3.IntegrityError:
    pass
else:
    raise AssertionError("ID de evento duplicado foi aceito")

print("Migração D1 validada: tabelas, índices, reaplicação idempotente e restrições.")
