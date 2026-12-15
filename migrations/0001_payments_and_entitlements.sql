-- ROBÔ 4 EM 1 — base inicial para pagamentos e permissões no Cloudflare D1.
-- Esta migração cria somente a estrutura; não ativa checkout nem libera acesso.

PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS payment_orders (
  id TEXT PRIMARY KEY,
  paypal_order_id TEXT UNIQUE,
  paypal_capture_id TEXT UNIQUE,
  purchase_type TEXT NOT NULL CHECK (purchase_type IN ('one_time', 'subscription')),
  product_code TEXT NOT NULL,
  buyer_id TEXT NOT NULL,
  amount_minor INTEGER NOT NULL CHECK (amount_minor > 0),
  currency TEXT NOT NULL CHECK (length(currency) = 3),
  status TEXT NOT NULL CHECK (status IN ('created', 'pending', 'completed', 'failed', 'refunded', 'cancelled')),
  paypal_subscription_id TEXT,
  created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
  updated_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
  completed_at TEXT
);

CREATE INDEX IF NOT EXISTS idx_payment_orders_buyer
  ON payment_orders (buyer_id, created_at);

CREATE INDEX IF NOT EXISTS idx_payment_orders_status
  ON payment_orders (status, created_at);

CREATE TABLE IF NOT EXISTS paypal_webhook_events (
  event_id TEXT PRIMARY KEY,
  event_type TEXT NOT NULL,
  resource_type TEXT,
  payload_sha256 TEXT,
  processing_status TEXT NOT NULL DEFAULT 'received'
    CHECK (processing_status IN ('received', 'processed', 'ignored', 'failed')),
  received_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
  processed_at TEXT
);

CREATE INDEX IF NOT EXISTS idx_paypal_events_status
  ON paypal_webhook_events (processing_status, received_at);

CREATE TABLE IF NOT EXISTS access_entitlements (
  id TEXT PRIMARY KEY,
  buyer_id TEXT NOT NULL,
  product_code TEXT NOT NULL,
  source_order_id TEXT NOT NULL UNIQUE REFERENCES payment_orders(id),
  status TEXT NOT NULL CHECK (status IN ('active', 'revoked', 'expired')),
  starts_at TEXT NOT NULL,
  ends_at TEXT,
  created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
  CHECK (ends_at IS NULL OR ends_at > starts_at)
);

CREATE INDEX IF NOT EXISTS idx_entitlements_buyer_status
  ON access_entitlements (buyer_id, status, ends_at);
