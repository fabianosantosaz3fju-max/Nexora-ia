import test from "node:test";
import assert from "node:assert/strict";
import { getPayPalAccessToken, verifyPayPalWebhook } from "../src/payments/paypal.js";

const validEnv = {
  PAYPAL_ENV: "sandbox",
  PAYPAL_CLIENT_ID: "sandbox-client",
  PAYPAL_CLIENT_SECRET: "private-secret",
  PAYPAL_WEBHOOK_ID: "WH-123"
};

const validHeaders = new Headers({
  "paypal-auth-algo": "SHA256withRSA",
  "paypal-cert-url": "https://api.paypal.com/cert/test",
  "paypal-transmission-id": "transmission-1",
  "paypal-transmission-sig": "signature",
  "paypal-transmission-time": "2026-12-15T00:00:00Z"
});

test("obtém token OAuth usando endpoint Sandbox e segredo no servidor", async () => {
  let call;
  const token = await getPayPalAccessToken(validEnv, async (url, options) => {
    call = { url, options };
    return Response.json({ access_token: "oauth-token" });
  });
  assert.equal(token, "oauth-token");
  assert.equal(call.url, "https://api-m.sandbox.paypal.com/v1/oauth2/token");
  assert.equal(call.options.method, "POST");
  assert.match(call.options.headers.Authorization, /^Basic /);
  assert.equal(call.options.body, "grant_type=client_credentials");
  assert.equal(call.options.headers.Authorization.includes("private-secret"), false);
});

test("rejeita ambiente ou credenciais ausentes sem chamar PayPal", async () => {
  let called = false;
  const fetchImpl = async () => { called = true; return Response.json({}); };
  await assert.rejects(() => getPayPalAccessToken({ ...validEnv, PAYPAL_ENV: "staging" }, fetchImpl), /sandbox ou live/);
  await assert.rejects(() => getPayPalAccessToken({ PAYPAL_ENV: "sandbox" }, fetchImpl), /PAYPAL_CLIENT_ID não configurado/);
  assert.equal(called, false);
});

test("falha de OAuth não expõe credenciais", async () => {
  await assert.rejects(
    () => getPayPalAccessToken(validEnv, async () => new Response("denied", { status: 401 })),
    /OAuth falhou \(HTTP 401\)/
  );
});

test("consulta endpoint oficial para verificar assinatura do webhook", async () => {
  const calls = [];
  const verified = await verifyPayPalWebhook(validEnv, validHeaders, {
    id: "WH-EVENT-1",
    event_type: "PAYMENT.CAPTURE.COMPLETED"
  }, async (url, options) => {
    calls.push({ url, options });
    if (url.endsWith("/v1/oauth2/token")) return Response.json({ access_token: "oauth-token" });
    return Response.json({ verification_status: "SUCCESS" });
  });

  assert.equal(verified, true);
  assert.equal(calls.length, 2);
  assert.equal(calls[1].url, "https://api-m.sandbox.paypal.com/v1/notifications/verify-webhook-signature");
  assert.equal(calls[1].options.headers.Authorization, "Bearer oauth-token");
  const payload = JSON.parse(calls[1].options.body);
  assert.equal(payload.webhook_id, "WH-123");
  assert.equal(payload.webhook_event.id, "WH-EVENT-1");
  assert.equal(payload.transmission_id, "transmission-1");
});

test("webhook sem cabeçalhos de assinatura é rejeitado sem OAuth", async () => {
  let called = false;
  const verified = await verifyPayPalWebhook(validEnv, new Headers(), { id: "event" }, async () => {
    called = true;
    return Response.json({});
  });
  assert.equal(verified, false);
  assert.equal(called, false);
});

test("status de verificação diferente de SUCCESS nunca é aceito", async () => {
  const verified = await verifyPayPalWebhook(validEnv, validHeaders, { id: "event" }, async url => {
    if (url.endsWith("/v1/oauth2/token")) return Response.json({ access_token: "oauth-token" });
    return Response.json({ verification_status: "FAILURE" });
  });
  assert.equal(verified, false);
});

test("usa endpoint Live somente quando explicitamente configurado", async () => {
  let tokenUrl;
  await getPayPalAccessToken({ ...validEnv, PAYPAL_ENV: "live" }, async url => {
    tokenUrl = url;
    return Response.json({ access_token: "live-token" });
  });
  assert.equal(tokenUrl, "https://api-m.paypal.com/v1/oauth2/token");
});


test("consulta captura diretamente no PayPal e usa ID codificado", async () => {
  const calls = [];
  const capture = {
    id: "CAP-123",
    status: "COMPLETED",
    amount: { value: "19.99", currency_code: "USD" },
    supplementary_data: { related_ids: { order_id: "ORDER-123" } }
  };
  const { getPayPalCapture } = await import("../src/payments/paypal.js");
  const result = await getPayPalCapture(validEnv, "CAP-123", async (url, options) => {
    calls.push({ url, options });
    if (String(url).endsWith("/v1/oauth2/token")) return Response.json({ access_token: "oauth-token" });
    return Response.json(capture);
  });
  assert.deepEqual(result, capture);
  assert.equal(calls.length, 2);
  assert.equal(calls[1].url, "https://api-m.sandbox.paypal.com/v2/payments/captures/CAP-123");
  assert.equal(calls[1].options.method, "GET");
  assert.equal(calls[1].options.headers.Authorization, "Bearer oauth-token");
  assert.ok(calls[1].options.signal instanceof AbortSignal);
});

test("recusa ID de captura inválido antes de chamar PayPal", async () => {
  const { getPayPalCapture } = await import("../src/payments/paypal.js");
  let called = false;
  await assert.rejects(() => getPayPalCapture(validEnv, "../capture", async () => {
    called = true;
    return Response.json({});
  }), /captureId inválido/);
  assert.equal(called, false);
});
