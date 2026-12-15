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

# Pedido pendente usado nos testes reais de conclusão e estorno.
db.execute(
    """INSERT INTO payment_orders
       (id, paypal_order_id, purchase_type, product_code, buyer_id, amount_minor, currency, status)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
    ("order-1", "paypal-1", "one_time", "premium", "buyer-1", 1990, "USD", "pending"),
)
db.execute(
    """INSERT INTO payment_orders
       (id, paypal_order_id, purchase_type, product_code, buyer_id, amount_minor, currency, status)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
    ("order-2", "paypal-2", "one_time", "premium", "buyer-2", 1990, "USD", "pending"),
)
db.execute(
    """INSERT INTO payment_orders
       (id, paypal_order_id, purchase_type, product_code, buyer_id, amount_minor, currency, status)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
    ("order-3", "paypal-3", "subscription", "premium", "buyer-3", 1990, "USD", "pending"),
)

# Simula a sequência transacional usada pelo Worker após confirmar a captura
# diretamente com o PayPal. A permissão nasce somente se o pedido foi atualizado.
def complete_verified_one_time(paypal_order_id, capture_id, amount_minor, currency):
    with db:
        completed = db.execute(
            """UPDATE payment_orders
                  SET paypal_capture_id = ?, status = 'completed',
                      completed_at = strftime('%Y-%m-%dT%H:%M:%fZ', 'now'),
                      updated_at = strftime('%Y-%m-%dT%H:%M:%fZ', 'now')
                WHERE paypal_order_id = ? AND status = 'pending'
                  AND purchase_type = 'one_time' AND amount_minor = ?
                  AND currency = ? AND paypal_capture_id IS NULL""",
            (capture_id, paypal_order_id, amount_minor, currency),
        ).rowcount
        granted = db.execute(
            """INSERT OR IGNORE INTO access_entitlements
               (id, buyer_id, product_code, source_order_id, status, starts_at)
               SELECT ?, buyer_id, product_code, id, 'active',
                      strftime('%Y-%m-%dT%H:%M:%fZ', 'now')
                 FROM payment_orders
                WHERE paypal_order_id = ? AND paypal_capture_id = ?
                  AND status = 'completed' AND purchase_type = 'one_time'
                  AND amount_minor = ? AND currency = ?""",
            (f"ent_{capture_id}", paypal_order_id, capture_id, amount_minor, currency),
        ).rowcount
    return completed, granted

assert complete_verified_one_time("paypal-1", "capture-1", 1990, "USD") == (1, 1)
assert db.execute(
    "SELECT status, paypal_capture_id FROM payment_orders WHERE id='order-1'"
).fetchone() == ("completed", "capture-1")
assert db.execute(
    "SELECT buyer_id, product_code, status FROM access_entitlements WHERE source_order_id='order-1'"
).fetchone() == ("buyer-1", "premium", "active")

# Reprocessamento, valor divergente e tipo de compra incorreto não liberam acesso.
assert complete_verified_one_time("paypal-1", "capture-1", 1990, "USD") == (0, 0)
assert complete_verified_one_time("paypal-2", "capture-2", 999, "USD") == (0, 0)
assert complete_verified_one_time("paypal-3", "capture-3", 1990, "USD") == (0, 0)
assert db.execute("SELECT COUNT(*) FROM access_entitlements").fetchone()[0] == 1

# Estorno verificado: atualiza pedido e revoga somente o direito ligado à captura.
with db:
    refunded = db.execute(
        """UPDATE payment_orders SET status='refunded',
                  updated_at=strftime('%Y-%m-%dT%H:%M:%fZ', 'now')
            WHERE paypal_order_id=? AND paypal_capture_id=?
              AND status='completed' AND purchase_type='one_time'""",
        ("paypal-1", "capture-1"),
    ).rowcount
    revoked = db.execute(
        """UPDATE access_entitlements SET status='revoked'
            WHERE source_order_id=(SELECT id FROM payment_orders
              WHERE paypal_order_id=? AND paypal_capture_id=?
                AND status='refunded' AND purchase_type='one_time' LIMIT 1)
              AND status='active'""",
        ("paypal-1", "capture-1"),
    ).rowcount
assert (refunded, revoked) == (1, 1)
assert db.execute(
    "SELECT status FROM access_entitlements WHERE source_order_id='order-1'"
).fetchone()[0] == "revoked"

# Restrições de esquema e chaves estrangeiras.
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
       VALUES ('event-bad', 'PAYMENT.CAPTURE.COMPLETED', 'paid')""",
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

print("Migração D1 validada: tabelas, índices, reexecução, restrições, compra, idempotência e estorno.")
