import test from "node:test";
import assert from "node:assert/strict";
import {
  claimWebhookEvent,
  updateWebhookEventStatus,
  findOrderByPayPalId
} from "../src/payments/store.js";

function fakeDb({ changes = 1, first = null } = {}) {
  const calls = [];
  return {
    calls,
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
