import test from "node:test";
import assert from "node:assert/strict";
import {
  claimWebhookEvent,
  updateWebhookEventStatus,
  findOrderByPayPalId,
  createPendingOrder,
  failUnlinkedCreatedOrder,
  attachPayPalOrderId,
  completeVerifiedOneTimeOrder,
  revokeVerifiedOneTimeRefund,
  findActiveEntitlement
} from "../src/payments/store.js";

function fakeDb({ changes = 1, first = null } = {}) {
  const calls = [];
  return {
    calls,
    batchCalls: 0,
    async batch(statements) { this.batchCalls += 1; return statements.map(() => ({ meta: { changes } })); },
    prepare(sql) {
      const call = { sql, values: [] };
      calls.push(call);
      return {
        bind(...values) {
          call.values = values;
          return {
            async run() { return { meta: { changes } }; },
            async first() { return first; }
          };
        }
      };
    }
  };
}

test("reserva evento PayPal sem armazenar payload bruto", async () => {
  const db = fakeDb();
  const inserted = await claimWebhookEvent(db, {
    id: "WH-123",
    event_type: "PAYMENT.CAPTURE.COMPLETED",
    resource_type: "capture",
    payloadSha256: "a".repeat(64)
  });
  assert.equal(inserted, true);
  assert.match(db.calls[0].sql, /INSERT OR IGNORE/);
  assert.deepEqual(db.calls[0].values, [
    "WH-123", "PAYMENT.CAPTURE.COMPLETED", "capture", "a".repeat(64)
  ]);
  assert.equal(db.calls[0].sql.includes("payload_json"), false);
});

test("evento repetido não é reivindicado novamente", async () => {
  const db = fakeDb({ changes: 0 });
  assert.equal(await claimWebhookEvent(db, {
    id: "WH-123",
    event_type: "PAYMENT.CAPTURE.COMPLETED"
  }), false);
});

test("recusa evento sem identificador ou tipo", async () => {
  const db = fakeDb();
  await assert.rejects(() => claimWebhookEvent(db, { event_type: "X" }), /event.id inválido/);
  await assert.rejects(() => claimWebhookEvent(db, { id: "WH-1" }), /event.event_type inválido/);
});

test("atualiza estado somente para estados permitidos", async () => {
  const db = fakeDb();
  assert.equal(await updateWebhookEventStatus(db, "WH-123", "processed"), true);
  assert.deepEqual(db.calls[0].values, ["processed", "processed", "WH-123"]);
  await assert.rejects(() => updateWebhookEventStatus(db, "WH-123", "paid"), /Status do evento inválido/);
});

test("busca pedido por ID PayPal com consulta parametrizada", async () => {
  const expected = { id: "order-1", status: "pending" };
  const db = fakeDb({ first: expected });
  assert.deepEqual(await findOrderByPayPalId(db, "PAYPAL-ORDER-1"), expected);
  assert.match(db.calls[0].sql, /WHERE paypal_order_id = \?/);
  assert.deepEqual(db.calls[0].values, ["PAYPAL-ORDER-1"]);
});


test("cria pedido local pendente com valores definidos pelo servidor", async () => {
  const db = fakeDb();
  assert.equal(await createPendingOrder(db, {
    id: "local-1",
    purchaseType: "one_time",
    productCode: "digital-guide",
    buyerId: "user-123",
    amountMinor: 1990,
    currency: "usd"
  }), true);
  assert.match(db.calls[0].sql, /INSERT INTO payment_orders/);
  assert.deepEqual(db.calls[0].values, [
    "local-1", "one_time", "digital-guide", "user-123", 1990, "USD"
  ]);
  assert.match(db.calls[0].sql, /'created'/);
});

test("recusa dados inválidos ao criar pedido local", async () => {
  const db = fakeDb();
  const valid = {
    id: "local-1",
    purchaseType: "one_time",
    productCode: "guide",
    buyerId: "user-1",
    amountMinor: 1990,
    currency: "USD"
  };
  await assert.rejects(() => createPendingOrder(db, { ...valid, amountMinor: 0 }), /inteiro positivo/);
  await assert.rejects(() => createPendingOrder(db, { ...valid, currency: "US" }), /currency inválida/);
  await assert.rejects(() => createPendingOrder(db, { ...valid, purchaseType: "free" }), /purchaseType inválido/);
  assert.equal(db.calls.length, 0);
});

test("associa ID PayPal somente a pedido local ainda não enviado", async () => {
  const db = fakeDb();
  assert.equal(await attachPayPalOrderId(db, "local-1", "PAYPAL-ORDER-1"), true);
  assert.match(db.calls[0].sql, /status = 'pending'/);
  assert.match(db.calls[0].sql, /status = 'created'/);
  assert.deepEqual(db.calls[0].values, ["PAYPAL-ORDER-1", "local-1"]);
});

test("não permite associar novamente um ID PayPal a pedido já alterado", async () => {
  const db = fakeDb({ changes: 0 });
  assert.equal(await attachPayPalOrderId(db, "local-1", "PAYPAL-ORDER-1"), false);
});


test("conclui compra única e cria permissão somente com dados de captura verificada", async () => {
  const db = fakeDb();
  const result = await completeVerifiedOneTimeOrder(db, {
    paypalOrderId: "PAYPAL-ORDER-1",
    captureId: "CAPTURE-1",
    amountMinor: 1990,
    currency: "usd"
  });
  assert.deepEqual(result, { orderCompleted: true, entitlementCreated: true });
  assert.equal(db.batchCalls, 1, "pedido e permissão devem ser gravados em lote atômico");
  assert.match(db.calls[0].sql, /status = 'pending'/);
  assert.match(db.calls[0].sql, /purchase_type = 'one_time'/);
  assert.match(db.calls[0].sql, /amount_minor = \?/);
  assert.match(db.calls[0].sql, /currency = \?/);
  assert.deepEqual(db.calls[0].values, ["CAPTURE-1", "PAYPAL-ORDER-1", 1990, "USD"]);
  assert.match(db.calls[1].sql, /INSERT OR IGNORE INTO access_entitlements/);
  assert.match(db.calls[1].sql, /status = 'completed'/);
  assert.match(db.calls[1].sql, /purchase_type = 'one_time'/);
  assert.deepEqual(db.calls[1].values, ["ent_CAPTURE-1", "PAYPAL-ORDER-1", "CAPTURE-1", 1990, "USD"]);
});

test("reprocessamento não duplica permissão de acesso", async () => {
  const db = fakeDb({ changes: 0 });
  const result = await completeVerifiedOneTimeOrder(db, {
    paypalOrderId: "PAYPAL-ORDER-1",
    captureId: "CAPTURE-1",
    amountMinor: 1990,
    currency: "USD"
  });
  assert.deepEqual(result, { orderCompleted: false, entitlementCreated: false });
});

test("recusa captura sem ID, valor inteiro ou moeda válida", async () => {
  const db = fakeDb();
  const valid = {
    paypalOrderId: "PAYPAL-ORDER-1",
    captureId: "CAPTURE-1",
    amountMinor: 1990,
    currency: "USD"
  };
  await assert.rejects(() => completeVerifiedOneTimeOrder(db, { ...valid, amountMinor: 19.9 }), /inteiro positivo/);
  await assert.rejects(() => completeVerifiedOneTimeOrder(db, { ...valid, currency: "US" }), /currency inválida/);
  await assert.rejects(() => completeVerifiedOneTimeOrder(db, { ...valid, captureId: "" }), /captureId inválido/);
  assert.equal(db.calls.length, 0);
});


test("estorna compra única e revoga acesso em lote D1", async () => {
  const db = fakeDb();
  const result = await revokeVerifiedOneTimeRefund(db, {
    paypalOrderId: "PAYPAL-ORDER-1",
    captureId: "CAPTURE-1"
  });
  assert.deepEqual(result, { orderRefunded: true, entitlementRevoked: true });
  assert.equal(db.calls.length, 2);
  assert.match(db.calls[0].sql, /status = 'refunded'/);
  assert.match(db.calls[0].sql, /status = 'completed'/);
  assert.deepEqual(db.calls[0].values, ["PAYPAL-ORDER-1", "CAPTURE-1"]);
  assert.match(db.calls[1].sql, /status = 'revoked'/);
  assert.match(db.calls[1].sql, /SELECT id FROM payment_orders/);
  assert.deepEqual(db.calls[1].values, ["PAYPAL-ORDER-1", "CAPTURE-1"]);
});

test("não marca estorno sem identificadores válidos ou batch D1", async () => {
  const db = fakeDb();
  await assert.rejects(() => revokeVerifiedOneTimeRefund(db, {
    paypalOrderId: "PAYPAL-ORDER-1",
    captureId: ""
  }), /captureId inválido/);
  const withoutBatch = { prepare: db.prepare.bind(db) };
  await assert.rejects(() => revokeVerifiedOneTimeRefund(withoutBatch, {
    paypalOrderId: "PAYPAL-ORDER-1",
    captureId: "CAPTURE-1"
  }), /suporte a batch/);
  assert.equal(db.calls.length, 0);
});


test("consulta permissão ativa por comprador autenticado e produto", async () => {
  const expected = { id: "ent-1", buyer_id: "buyer-1", product_code: "pro", status: "active" };
  const db = fakeDb({ first: expected });
  assert.deepEqual(await findActiveEntitlement(db, "buyer-1", "pro"), expected);
  assert.match(db.calls[0].sql, /buyer_id = \?/);
  assert.match(db.calls[0].sql, /product_code = \?/);
  assert.match(db.calls[0].sql, /status = 'active'/);
  assert.match(db.calls[0].sql, /starts_at <=/);
  assert.match(db.calls[0].sql, /ends_at IS NULL OR ends_at >/);
  assert.deepEqual(db.calls[0].values, ["buyer-1", "pro"]);
});

test("consulta de acesso rejeita identidade ou produto vazios", async () => {
  const db = fakeDb();
  await assert.rejects(() => findActiveEntitlement(db, "", "pro"), /buyerId inválido/);
  await assert.rejects(() => findActiveEntitlement(db, "buyer-1", ""), /productCode inválido/);
  assert.equal(db.calls.length, 0);
});


test("permite nova entrega de webhook anteriormente marcada como falha", async () => {
  const calls = [];
  const db = {
    prepare(sql) {
      return { bind(...values) {
        calls.push({ sql, values });
        return { async run() {
          return { meta: { changes: calls.length === 1 ? 0 : 1 } };
        } };
      } };
    }
  };
  const claimed = await claimWebhookEvent(db, {
    id: "event-retry",
    event_type: "PAYMENT.CAPTURE.COMPLETED"
  });
  assert.equal(claimed, true);
  assert.equal(calls.length, 2);
  assert.match(calls[1].sql, /processing_status = 'failed'/);
  assert.deepEqual(calls[1].values, ["event-retry"]);
});


test("marca como falho somente pedido local ainda não associado", async () => {
  const db = fakeDb();
  assert.equal(await failUnlinkedCreatedOrder(db, "local-order-1"), true);
  assert.match(db.calls[0].sql, /status = 'failed'/);
  assert.match(db.calls[0].sql, /status = 'created'/);
  assert.match(db.calls[0].sql, /paypal_order_id IS NULL/);
  assert.deepEqual(db.calls[0].values, ["local-order-1"]);
});
