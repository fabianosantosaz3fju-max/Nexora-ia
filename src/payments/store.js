const EVENT_TYPES = new Set(["received", "processed", "ignored", "failed"]);

function requiredText(value, field, maxLength = 255) {
  if (typeof value !== "string" || !value.trim() || value.length > maxLength) {
    throw new TypeError(`${field} inválido.`);
  }
  return value.trim();
}

/**
 * Claims a PayPal webhook event exactly once.
 * Returns true only for the first insert; duplicate event IDs return false.
 * The caller must verify the PayPal webhook signature before calling this.
 */
export async function claimWebhookEvent(db, event) {
  if (!db || typeof db.prepare !== "function") throw new TypeError("Binding D1 indisponível.");
  const eventId = requiredText(event?.id, "event.id", 200);
  const eventType = requiredText(event?.event_type, "event.event_type", 200);
  const resourceType = typeof event?.resource_type === "string"
    ? event.resource_type.slice(0, 100)
    : null;
  const payloadSha256 = typeof event?.payloadSha256 === "string" &&
    /^[a-f0-9]{64}$/i.test(event.payloadSha256)
    ? event.payloadSha256.toLowerCase()
    : null;

  const result = await db.prepare(
    `INSERT OR IGNORE INTO paypal_webhook_events
      (event_id, event_type, resource_type, payload_sha256, processing_status)
     VALUES (?, ?, ?, ?, 'received')`
  ).bind(eventId, eventType, resourceType, payloadSha256).run();

  if (Number(result?.meta?.changes || 0) === 1) return true;

  // PayPal retries deliveries after transient failures. Re-open only failed
  // events; an event already being processed or completed remains a duplicate.
  const retry = await db.prepare(
    `UPDATE paypal_webhook_events
        SET processing_status = 'received',
            processed_at = NULL
      WHERE event_id = ?
        AND processing_status = 'failed'`
  ).bind(eventId).run();
  return Number(retry?.meta?.changes || 0) === 1;
}

export async function updateWebhookEventStatus(db, eventId, status) {
  if (!db || typeof db.prepare !== "function") throw new TypeError("Binding D1 indisponível.");
  const id = requiredText(eventId, "eventId", 200);
  if (!EVENT_TYPES.has(status)) throw new TypeError("Status do evento inválido.");

  const result = await db.prepare(
    `UPDATE paypal_webhook_events
       SET processing_status = ?,
           processed_at = CASE WHEN ? IN ('processed', 'ignored') THEN strftime('%Y-%m-%dT%H:%M:%fZ', 'now') ELSE processed_at END
     WHERE event_id = ?`
  ).bind(status, status, id).run();

  return Number(result?.meta?.changes || 0) === 1;
}

export async function findOrderByPayPalId(db, paypalOrderId) {
  if (!db || typeof db.prepare !== "function") throw new TypeError("Binding D1 indisponível.");
  const id = requiredText(paypalOrderId, "paypalOrderId", 200);
  return db.prepare(
    `SELECT id, paypal_order_id, paypal_capture_id, purchase_type, product_code,
            buyer_id, amount_minor, currency, status, paypal_subscription_id,
            created_at, updated_at, completed_at
       FROM payment_orders
      WHERE paypal_order_id = ?
      LIMIT 1`
  ).bind(id).first();
}


/**
 * Creates a local pending order before contacting PayPal.
 * Amount, currency, product and buyer identity must be resolved by trusted
 * server-side configuration/authentication, never accepted blindly from APK.
 */
export async function createPendingOrder(db, order) {
  if (!db || typeof db.prepare !== "function") throw new TypeError("Binding D1 indisponível.");
  const id = requiredText(order?.id, "order.id", 200);
  const purchaseType = order?.purchaseType;
  if (purchaseType !== "one_time" && purchaseType !== "subscription") {
    throw new TypeError("purchaseType inválido.");
  }
  const productCode = requiredText(order?.productCode, "productCode", 100);
  const buyerId = requiredText(order?.buyerId, "buyerId", 200);
  const amountMinor = order?.amountMinor;
  if (!Number.isSafeInteger(amountMinor) || amountMinor <= 0) {
    throw new TypeError("amountMinor deve ser um inteiro positivo.");
  }
  const currency = requiredText(order?.currency, "currency", 3).toUpperCase();
  if (!/^[A-Z]{3}$/.test(currency)) throw new TypeError("currency inválida.");

  const result = await db.prepare(
    `INSERT INTO payment_orders
      (id, purchase_type, product_code, buyer_id, amount_minor, currency, status)
     VALUES (?, ?, ?, ?, ?, ?, 'created')`
  ).bind(id, purchaseType, productCode, buyerId, amountMinor, currency).run();

  return Number(result?.meta?.changes || 0) === 1;
}

/**
 * Associates a PayPal order ID with a local order after PayPal creates it.
 * Does not mark the order paid or grant access.
 */
export async function attachPayPalOrderId(db, localOrderId, paypalOrderId) {
  if (!db || typeof db.prepare !== "function") throw new TypeError("Binding D1 indisponível.");
  const localId = requiredText(localOrderId, "localOrderId", 200);
  const paypalId = requiredText(paypalOrderId, "paypalOrderId", 200);
  const result = await db.prepare(
    `UPDATE payment_orders
        SET paypal_order_id = ?,
            status = 'pending',
            updated_at = strftime('%Y-%m-%dT%H:%M:%fZ', 'now')
      WHERE id = ?
        AND status = 'created'
        AND paypal_order_id IS NULL`
  ).bind(paypalId, localId).run();

  return Number(result?.meta?.changes || 0) === 1;
}


/**
 * Records a verified PayPal capture for a one-time purchase and grants access.
 * Call only after the Worker has independently fetched/verified the capture
 * with PayPal and matched order ID, capture ID, amount and currency.
 * Subscription purchases are deliberately excluded until lifecycle handling exists.
 */
export async function completeVerifiedOneTimeOrder(db, payment) {
  if (!db || typeof db.prepare !== "function" || typeof db.batch !== "function") {
    throw new TypeError("Binding D1 com suporte a batch indisponível.");
  }
  const paypalOrderId = requiredText(payment?.paypalOrderId, "paypalOrderId", 200);
  const captureId = requiredText(payment?.captureId, "captureId", 200);
  const amountMinor = payment?.amountMinor;
  if (!Number.isSafeInteger(amountMinor) || amountMinor <= 0) {
    throw new TypeError("amountMinor deve ser um inteiro positivo.");
  }
  const currency = requiredText(payment?.currency, "currency", 3).toUpperCase();
  if (!/^[A-Z]{3}$/.test(currency)) throw new TypeError("currency inválida.");

  const completed = db.prepare(
    `UPDATE payment_orders
        SET paypal_capture_id = ?,
            status = 'completed',
            completed_at = strftime('%Y-%m-%dT%H:%M:%fZ', 'now'),
            updated_at = strftime('%Y-%m-%dT%H:%M:%fZ', 'now')
      WHERE paypal_order_id = ?
        AND status = 'pending'
        AND purchase_type = 'one_time'
        AND amount_minor = ?
        AND currency = ?
        AND paypal_capture_id IS NULL`
  ).bind(captureId, paypalOrderId, amountMinor, currency);

  const entitlement = db.prepare(
    `INSERT OR IGNORE INTO access_entitlements
      (id, buyer_id, product_code, source_order_id, status, starts_at)
     SELECT ?, buyer_id, product_code, id, 'active',
            strftime('%Y-%m-%dT%H:%M:%fZ', 'now')
       FROM payment_orders
      WHERE paypal_order_id = ?
        AND paypal_capture_id = ?
        AND status = 'completed'
        AND purchase_type = 'one_time'
        AND amount_minor = ?
        AND currency = ?`
  ).bind(`ent_${captureId}`, paypalOrderId, captureId, amountMinor, currency);

  // D1 batch runs both statements transactionally.
  const results = await db.batch([completed, entitlement]);
  return {
    orderCompleted: Number(results?.[0]?.meta?.changes || 0) === 1,
    entitlementCreated: Number(results?.[1]?.meta?.changes || 0) === 1
  };
}

/**
 * Revoke a one-time purchase only after the Worker verifies the refund with PayPal.
 */
export async function revokeVerifiedOneTimeRefund(db, payment) {
  if (!db || typeof db.prepare !== "function" || typeof db.batch !== "function") {
    throw new TypeError("Binding D1 com suporte a batch indisponível.");
  }
  const paypalOrderId = requiredText(payment?.paypalOrderId, "paypalOrderId", 200);
  const captureId = requiredText(payment?.captureId, "captureId", 200);

  const markRefunded = db.prepare(
    `UPDATE payment_orders
        SET status = 'refunded',
            updated_at = strftime('%Y-%m-%dT%H:%M:%fZ', 'now')
      WHERE paypal_order_id = ?
        AND paypal_capture_id = ?
        AND status = 'completed'
        AND purchase_type = 'one_time'`
  ).bind(paypalOrderId, captureId);

  const revokeAccess = db.prepare(
    `UPDATE access_entitlements
        SET status = 'revoked'
      WHERE source_order_id = (
        SELECT id FROM payment_orders
         WHERE paypal_order_id = ?
           AND paypal_capture_id = ?
           AND status = 'refunded'
           AND purchase_type = 'one_time'
         LIMIT 1
      )
        AND status = 'active'`
  ).bind(paypalOrderId, captureId);

  const results = await db.batch([markRefunded, revokeAccess]);
  return {
    orderRefunded: Number(results?.[0]?.meta?.changes || 0) === 1,
    entitlementRevoked: Number(results?.[1]?.meta?.changes || 0) === 1
  };
}

/**
 * Resolve active access for a buyer authenticated by the server.
 */
export async function findActiveEntitlement(db, buyerId, productCode) {
  if (!db || typeof db.prepare !== "function") throw new TypeError("Binding D1 indisponível.");
  const buyer = requiredText(buyerId, "buyerId", 200);
  const product = requiredText(productCode, "productCode", 100);
  return db.prepare(
    `SELECT id, buyer_id, product_code, source_order_id, status, starts_at, ends_at
       FROM access_entitlements
      WHERE buyer_id = ?
        AND product_code = ?
        AND status = 'active'
        AND starts_at <= strftime('%Y-%m-%dT%H:%M:%fZ', 'now')
        AND (ends_at IS NULL OR ends_at > strftime('%Y-%m-%dT%H:%M:%fZ', 'now'))
      ORDER BY starts_at DESC
      LIMIT 1`
  ).bind(buyer, product).first();
}


/**
 * Closes a local order if PayPal order creation fails before association.
 * It never touches pending/completed orders.
 */
export async function failUnlinkedCreatedOrder(db, localOrderId) {
  if (!db || typeof db.prepare !== "function") throw new TypeError("Binding D1 indisponível.");
  const id = requiredText(localOrderId, "localOrderId", 200);
  const result = await db.prepare(
    `UPDATE payment_orders
        SET status = 'failed',
            updated_at = strftime('%Y-%m-%dT%H:%M:%fZ', 'now')
      WHERE id = ?
        AND status = 'created'
        AND paypal_order_id IS NULL`
  ).bind(id).run();
  return Number(result?.meta?.changes || 0) === 1;
}
