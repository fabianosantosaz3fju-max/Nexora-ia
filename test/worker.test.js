import test, { afterEach } from "node:test";
import assert from "node:assert/strict";
import worker from "../src/index.js";

const originalFetch = globalThis.fetch;
afterEach(() => { globalThis.fetch = originalFetch; });

function request(path, { method = "GET", body, headers = {} } = {}) {
  return new Request("https://unit.test" + path, {
    method,
    headers,
    ...(body === undefined ? {} : { body })
  });
}

test("health informa serviço e configuração sem expor segredo", async () => {
  const response = await worker.fetch(request("/health"), { GEMINI_API_KEY: "secret" });
  const data = await response.json();
  assert.equal(response.status, 200);
  assert.equal(data.ok, true);
  assert.equal(data.service, "robo-4-em-1-api");
  assert.equal(data.aiConfigured, true);
  assert.equal(data.rateLimitConfigured, false);
  assert.equal(response.headers.get("cache-control"), "no-store");
  assert.equal(response.headers.get("x-content-type-options"), "nosniff");
  assert.equal(response.headers.get("referrer-policy"), "no-referrer");
  assert.equal(response.headers.get("x-frame-options"), "DENY");
  assert.equal(response.headers.get("content-security-policy"), "default-src 'none'; frame-ancestors 'none'");
  assert.equal(response.headers.get("permissions-policy"), "camera=(), microphone=(), geolocation=()");
  assert.equal(JSON.stringify(data).includes("secret"), false);
});

test("bloqueia chamadas Gemini em produção quando rate limit não está configurado", async () => {
  let providerCalled = false;
  globalThis.fetch = async () => {
    providerCalled = true;
    return new Response("{}", { status: 200 });
  };
  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: { "content-type": "application/json", "CF-Connecting-IP": "203.0.113.5" },
    body: JSON.stringify({ agent: "cerebro", message: "Teste" })
  }), { GEMINI_API_KEY: "secret", REQUIRE_RATE_LIMIT: "true" });
  const data = await response.json();
  assert.equal(response.status, 503);
  assert.match(data.error, /Proteção de requisições/);
  assert.equal(providerCalled, false);
});

test("health confirma rate limit ativo sem expor dados internos", async () => {
  const response = await worker.fetch(request("/health"), {
    GEMINI_API_KEY: "chave-nao-exibir",
    API_RATE_LIMITER: { limit: async () => ({ success: true }) }
  });
  const data = await response.json();
  assert.equal(response.status, 200);
  assert.equal(data.aiConfigured, true);
  assert.equal(data.rateLimitConfigured, true);
  assert.equal(JSON.stringify(data).includes("chave-nao-exibir"), false);
});

test("health não consome cota do rate limiter", async () => {
  let limiterCalled = false;
  const response = await worker.fetch(request("/health"), {
    GEMINI_API_KEY: "secret",
    API_RATE_LIMITER: {
      limit: async () => {
        limiterCalled = true;
        return { success: false };
      }
    }
  });
  const data = await response.json();
  assert.equal(response.status, 200);
  assert.equal(data.rateLimitConfigured, true);
  assert.equal(limiterCalled, false);
});

test("preflight CORS não consome cota do rate limiter", async () => {
  let limiterCalled = false;
  const response = await worker.fetch(request("/api/chat", { method: "OPTIONS" }), {
    API_RATE_LIMITER: {
      limit: async () => {
        limiterCalled = true;
        return { success: false };
      }
    }
  });
  assert.equal(response.status, 204);
  assert.equal(limiterCalled, false);
});

test("rota desconhecida retorna 404", async () => {
  const response = await worker.fetch(request("/nao-existe"));
  assert.equal(response.status, 404);
});

test("preflight CORS retorna 204", async () => {
  const response = await worker.fetch(request("/api/chat", { method: "OPTIONS" }));
  assert.equal(response.status, 204);
  assert.equal(response.headers.get("access-control-allow-origin"), "*");
});

test("chat sem chave configurada retorna 503", async () => {
  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ agent: "cerebro", message: "teste" })
  }), {});
  assert.equal(response.status, 503);
});


test("solicitação inválida não consome cota por IP", async () => {
  let limiterCalled = false;
  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: { "content-type": "application/json", "CF-Connecting-IP": "203.0.113.22" },
    body: JSON.stringify({ agent: "agente-inexistente", message: "Teste" })
  }), {
    GEMINI_API_KEY: "secret",
    API_RATE_LIMITER: {
      limit: async () => {
        limiterCalled = true;
        return { success: true };
      }
    }
  });
  assert.equal(response.status, 400);
  assert.equal(limiterCalled, false);
});

test("aplica rate limit por IP quando o binding está configurado", async () => {
  let receivedKey;
  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: { "content-type": "application/json", "CF-Connecting-IP": "203.0.113.10" },
    body: JSON.stringify({ agent: "cerebro", message: "Teste" })
  }), {
    GEMINI_API_KEY: "secret",
    API_RATE_LIMITER: {
      limit: async ({ key }) => { receivedKey = key; return { success: false }; }
    }
  });
  const data = await response.json();
  assert.equal(receivedKey, "203.0.113.10");
  assert.equal(response.status, 429);
  assert.equal(response.headers.get("retry-after"), "60");
  assert.match(data.error, /Muitas solicitações/);
});

test("bloqueio por IP impede chamada ao provedor Gemini", async () => {
  let providerCalled = false;
  globalThis.fetch = async () => {
    providerCalled = true;
    return new Response(JSON.stringify({
      candidates: [{ content: { parts: [{ text: "Não deveria ser chamado." }] }, finishReason: "STOP" }]
    }), { status: 200 });
  };

  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: {
      "content-type": "application/json",
      "CF-Connecting-IP": "203.0.113.40"
    },
    body: JSON.stringify({ agent: "marketing", message: "Teste bloqueado" })
  }), {
    GEMINI_API_KEY: "secret",
    API_RATE_LIMITER: { limit: async () => ({ success: false }) }
  });

  assert.equal(response.status, 429);
  assert.equal(providerCalled, false);
});

test("falha fechada se o binding de rate limit apresentar erro", async () => {
  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ agent: "cerebro", message: "Teste" })
  }), {
    GEMINI_API_KEY: "secret",
    API_RATE_LIMITER: { limit: async () => { throw new Error("binding indisponível"); } }
  });
  assert.equal(response.status, 503);
});

test("recusa conteúdo que não seja JSON", async () => {
  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: { "content-type": "text/plain" },
    body: "teste"
  }), { GEMINI_API_KEY: "secret" });
  assert.equal(response.status, 415);
});

test("recusa JSON malformado", async () => {
  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: "{invalido"
  }), { GEMINI_API_KEY: "secret" });
  assert.equal(response.status, 400);
});

test("recusa agente inválido e mensagem vazia", async () => {
  for (const payload of [
    { agent: "desconhecido", message: "teste" },
    { agent: "criadora", message: "   " }
  ]) {
    const response = await worker.fetch(request("/api/chat", {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify(payload)
    }), { GEMINI_API_KEY: "secret" });
    assert.equal(response.status, 400);
  }
});

test("recusa corpo maior que 12 KB", async () => {
  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ agent: "criadora", message: "x".repeat(13000) })
  }), { GEMINI_API_KEY: "secret" });
  assert.equal(response.status, 413);
});

test("encaminha agente válido ao Gemini e devolve resposta", async () => {
  let sent;
  globalThis.fetch = async (url, options) => {
    sent = { url: String(url), options, payload: JSON.parse(options.body) };
    return new Response(JSON.stringify({
      candidates: [{ content: { parts: [{ text: "Produto criado." }] }, finishReason: "STOP" }]
    }), { status: 200, headers: { "content-type": "application/json" } });
  };

  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ agent: "criadora", message: "Crie um guia" })
  }), { GEMINI_API_KEY: "secret", GEMINI_MODEL: "modelo-teste" });

  const data = await response.json();
  assert.equal(response.status, 200);
  assert.equal(data.ok, true);
  assert.equal(data.agent, "Criadora");
  assert.equal(data.answer, "Produto criado.");
  assert.equal(data.truncated, false);
  assert.match(sent.url, /modelo-teste:generateContent/);
  assert.equal(sent.options.headers["x-goog-api-key"], "secret");
  assert.equal(sent.payload.generationConfig.maxOutputTokens, 4200);
});

test("sinaliza resposta truncada pelo limite de tokens", async () => {
  globalThis.fetch = async () => new Response(JSON.stringify({
    candidates: [{ content: { parts: [{ text: "Texto parcial" }] }, finishReason: "MAX_TOKENS" }]
  }), { status: 200 });
  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ agent: "marketing", message: "Crie uma campanha" })
  }), { GEMINI_API_KEY: "secret" });
  const data = await response.json();
  assert.equal(data.truncated, true);
  assert.match(data.answer, /pode estar incompleta/);
});

test("converte limite do provedor em erro 429 amigável", async () => {
  globalThis.fetch = async () => new Response("{}", { status: 429 });
  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ agent: "cerebro", message: "Organize o trabalho" })
  }), { GEMINI_API_KEY: "secret" });
  const data = await response.json();
  assert.equal(response.status, 429);
  assert.match(data.error, /Limite temporário/);
});


test("recusa corpo JSON que não seja objeto", async () => {
  for (const body of ["null", "[]", '"texto"']) {
    const response = await worker.fetch(request("/api/chat", {
      method: "POST",
      headers: { "content-type": "application/json" },
      body
    }), { GEMINI_API_KEY: "secret" });
    assert.equal(response.status, 400);
  }
});

test("recusa mensagem acima de 8.000 caracteres", async () => {
  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ agent: "marketing", message: "x".repeat(8001) })
  }), { GEMINI_API_KEY: "secret" });
  assert.equal(response.status, 400);
});

test("trata falha de conexão com o provedor como 502", async () => {
  globalThis.fetch = async () => { throw new Error("network down"); };
  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ agent: "cerebro", message: "Organize o trabalho" })
  }), { GEMINI_API_KEY: "secret" });
  const data = await response.json();
  assert.equal(response.status, 502);
  assert.match(data.error, /conectar ao provedor/);
});

test("trata resposta não JSON do provedor como 502", async () => {
  globalThis.fetch = async () => new Response("resposta inválida", { status: 200 });
  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ agent: "vendedora", message: "Crie uma oferta" })
  }), { GEMINI_API_KEY: "secret" });
  const data = await response.json();
  assert.equal(response.status, 502);
  assert.match(data.error, /resposta inválida/);
});


test("os quatro agentes são reconhecidos e usam limites de saída próprios", async () => {
  const cases = [
    { agent: "criadora", name: "Criadora", tokens: 4200 },
    { agent: "vendedora", name: "Vendedora", tokens: 1200 },
    { agent: "marketing", name: "Marketing", tokens: 1200 },
    { agent: "cerebro", name: "Cérebro", tokens: 1600 }
  ];

  for (const item of cases) {
    let sent;
    globalThis.fetch = async (_url, options) => {
      sent = JSON.parse(options.body);
      return new Response(JSON.stringify({
        candidates: [{ content: { parts: [{ text: "Resposta de teste" }] }, finishReason: "STOP" }]
      }), { status: 200 });
    };

    const response = await worker.fetch(request("/api/chat", {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ agent: item.agent, message: "Teste do agente" })
    }), { GEMINI_API_KEY: "secret" });

    const data = await response.json();
    assert.equal(response.status, 200);
    assert.equal(data.agent, item.name);
    assert.equal(sent.generationConfig.maxOutputTokens, item.tokens);
    assert.match(sent.systemInstruction.parts[0].text, new RegExp(item.name));
  }
});

test("envia sinal de cancelamento com limite de tempo ao provedor", async () => {
  let timeoutSignal;
  globalThis.fetch = async (_url, options) => {
    timeoutSignal = options.signal;
    return new Response(JSON.stringify({
      candidates: [{ content: { parts: [{ text: "Resposta dentro do prazo" }] }, finishReason: "STOP" }]
    }), { status: 200 });
  };
  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ agent: "cerebro", message: "Teste de tempo limite" })
  }), { GEMINI_API_KEY: "secret" });
  assert.equal(response.status, 200);
  assert.ok(timeoutSignal instanceof AbortSignal);
});

test("converte falha de autenticação do provedor em erro de configuração", async () => {
  globalThis.fetch = async () => new Response(JSON.stringify({ error: { message: "invalid key" } }), { status: 403 });
  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ agent: "criadora", message: "Crie um material" })
  }), { GEMINI_API_KEY: "secret" });
  const data = await response.json();
  assert.equal(response.status, 503);
  assert.match(data.error, /chave ou a permissão/);
});

test("recusa resposta válida do provedor sem texto utilizável", async () => {
  globalThis.fetch = async () => new Response(JSON.stringify({
    candidates: [{ content: { parts: [] }, finishReason: "STOP" }]
  }), { status: 200 });
  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ agent: "marketing", message: "Crie uma legenda" })
  }), { GEMINI_API_KEY: "secret" });
  const data = await response.json();
  assert.equal(response.status, 502);
  assert.match(data.error, /não retornou texto/);
});


test("falha com segurança se o IP não estiver disponível com rate limit ativo", async () => {
  let limiterCalled = false;
  let providerCalled = false;
  globalThis.fetch = async () => {
    providerCalled = true;
    return new Response("{}");
  };
  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ agent: "cerebro", message: "Teste sem IP" })
  }), {
    GEMINI_API_KEY: "secret",
    API_RATE_LIMITER: {
      limit: async () => {
        limiterCalled = true;
        return { success: true };
      }
    }
  });
  assert.equal(response.status, 503);
  assert.equal(limiterCalled, false);
  assert.equal(providerCalled, false);
});

test("falha com segurança se o rate limiter lançar erro", async () => {
  let providerCalled = false;
  globalThis.fetch = async () => {
    providerCalled = true;
    return new Response("{}");
  };
  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: { "content-type": "application/json", "CF-Connecting-IP": "203.0.113.90" },
    body: JSON.stringify({ agent: "cerebro", message: "Teste de falha" })
  }), {
    GEMINI_API_KEY: "secret",
    API_RATE_LIMITER: { limit: async () => { throw new Error("limiter unavailable"); } }
  });
  assert.equal(response.status, 503);
  assert.equal(providerCalled, false);
});

test("permite a solicitação quando o rate limit autoriza o IP", async () => {
  let receivedKey;
  let providerCalled = false;
  globalThis.fetch = async () => {
    providerCalled = true;
    return new Response(JSON.stringify({
      candidates: [{ content: { parts: [{ text: "Operação autorizada." }] }, finishReason: "STOP" }]
    }), { status: 200 });
  };

  const response = await worker.fetch(request("/api/chat", {
    method: "POST",
    headers: {
      "content-type": "application/json",
      "CF-Connecting-IP": "203.0.113.25"
    },
    body: JSON.stringify({ agent: "cerebro", message: "Teste de autorização" })
  }), {
    GEMINI_API_KEY: "secret",
    API_RATE_LIMITER: {
      limit: async ({ key }) => {
        receivedKey = key;
        return { success: true };
      }
    }
  });

  const data = await response.json();
  assert.equal(receivedKey, "203.0.113.25");
  assert.equal(providerCalled, true);
  assert.equal(response.status, 200);
  assert.equal(data.ok, true);
  assert.equal(data.answer, "Operação autorizada.");
});


test("webhook PayPal verifica assinatura antes de registrar evento", async () => {
  const calls = [];
  globalThis.fetch = async (url, options) => {
    calls.push({ url: String(url), options });
    if (String(url).endsWith("/v1/oauth2/token")) {
      return Response.json({ access_token: "server-token" });
    }
    return Response.json({ verification_status: "SUCCESS" });
  };
  const dbCalls = [];
  const env = {
    PAYPAL_ENV: "sandbox",
    PAYPAL_CLIENT_ID: "client",
    PAYPAL_CLIENT_SECRET: "secret",
    PAYPAL_WEBHOOK_ID: "WH-123",
    PAYMENTS_DB: {
      prepare(sql) {
        return { bind(...values) {
          dbCalls.push({ sql, values });
          return { async run() { return { meta: { changes: 1 } }; } };
        } };
      }
    }
  };
  const headers = {
    "content-type": "application/json",
    "paypal-auth-algo": "SHA256withRSA",
    "paypal-cert-url": "https://api.paypal.com/cert/test",
    "paypal-transmission-id": "transmission-1",
    "paypal-transmission-sig": "signature",
    "paypal-transmission-time": "2026-12-15T00:00:00Z"
  };
  const response = await worker.fetch(request("/api/paypal/webhook", {
    method: "POST",
    headers,
    body: JSON.stringify({ id: "WH-EVENT-1", event_type: "CHECKOUT.ORDER.APPROVED", resource_type: "checkout-order" })
  }), env);
  const data = await response.json();
  assert.equal(response.status, 200);
  assert.equal(data.received, true);
  assert.equal(data.processing, "ignored");
  assert.equal(data.duplicate, undefined);
  assert.equal(calls.length, 2);
  assert.equal(calls[1].url, "https://api-m.sandbox.paypal.com/v1/notifications/verify-webhook-signature");
  assert.equal(dbCalls.length, 2);
  assert.match(dbCalls[0].sql, /INSERT OR IGNORE INTO paypal_webhook_events/);
  assert.match(dbCalls[1].sql, /UPDATE paypal_webhook_events/);
  assert.deepEqual(dbCalls[0].values, ["WH-EVENT-1", "CHECKOUT.ORDER.APPROVED", "checkout-order", null]);
});

test("webhook PayPal inválido nunca grava evento", async () => {
  let dbCalled = false;
  globalThis.fetch = async url => String(url).endsWith("/v1/oauth2/token")
    ? Response.json({ access_token: "token" })
    : Response.json({ verification_status: "FAILURE" });
  const response = await worker.fetch(request("/api/paypal/webhook", {
    method: "POST",
    headers: {
      "content-type": "application/json",
      "paypal-auth-algo": "SHA256withRSA",
      "paypal-cert-url": "https://api.paypal.com/cert/test",
      "paypal-transmission-id": "transmission-1",
      "paypal-transmission-sig": "bad-signature",
      "paypal-transmission-time": "2026-12-15T00:00:00Z"
    },
    body: JSON.stringify({ id: "WH-EVENT-BAD", event_type: "PAYMENT.CAPTURE.COMPLETED" })
  }), {
    PAYPAL_ENV: "sandbox",
    PAYPAL_CLIENT_ID: "client",
    PAYPAL_CLIENT_SECRET: "secret",
    PAYPAL_WEBHOOK_ID: "WH-123",
    PAYMENTS_DB: { prepare() { dbCalled = true; throw new Error("must not write"); } }
  });
  assert.equal(response.status, 401);
  assert.equal(dbCalled, false);
});

test("webhook PayPal duplicado é reconhecido sem duplicar registro", async () => {
  globalThis.fetch = async url => String(url).endsWith("/v1/oauth2/token")
    ? Response.json({ access_token: "token" })
    : Response.json({ verification_status: "SUCCESS" });
  const response = await worker.fetch(request("/api/paypal/webhook", {
    method: "POST",
    headers: {
      "content-type": "application/json",
      "paypal-auth-algo": "SHA256withRSA",
      "paypal-cert-url": "https://api.paypal.com/cert/test",
      "paypal-transmission-id": "transmission-1",
      "paypal-transmission-sig": "signature",
      "paypal-transmission-time": "2026-12-15T00:00:00Z"
    },
    body: JSON.stringify({ id: "WH-EVENT-DUP", event_type: "PAYMENT.CAPTURE.COMPLETED" })
  }), {
    PAYPAL_ENV: "sandbox",
    PAYPAL_CLIENT_ID: "client",
    PAYPAL_CLIENT_SECRET: "secret",
    PAYPAL_WEBHOOK_ID: "WH-123",
    PAYMENTS_DB: {
      prepare() { return { bind() { return { async run() { return { meta: { changes: 0 } }; } }; } }; }
    }
  });
  const data = await response.json();
  assert.equal(response.status, 200);
  assert.equal(data.duplicate, true);
});

test("webhook PayPal exige D1 e rejeita JSON malformado", async () => {
  const missingDb = await worker.fetch(request("/api/paypal/webhook", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: "{}"
  }), {});
  assert.equal(missingDb.status, 503);
  const malformed = await worker.fetch(request("/api/paypal/webhook", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: "{bad"
  }), { PAYMENTS_DB: { prepare() {} } });
  assert.equal(malformed.status, 400);
});


test("checkout cria pedido com preço do servidor e identidade anônima em hash", async () => {
  const fetchCalls = [];
  globalThis.fetch = async (url, options) => {
    fetchCalls.push({ url: String(url), options });
    if (String(url).endsWith("/v1/oauth2/token")) {
      return Response.json({ access_token: "server-token" });
    }
    return Response.json({
      id: "PAYPAL-CHECKOUT-1",
      links: [{ rel: "approve", href: "https://www.sandbox.paypal.com/checkoutnow?token=PAYPAL-CHECKOUT-1" }]
    });
  };
  const dbCalls = [];
  const env = {
    PAYMENTS_DB: {
      prepare(sql) {
        return { bind(...values) {
          dbCalls.push({ sql, values });
          return { async run() { return { meta: { changes: 1 } }; } };
        } };
      }
    },
    PAYMENT_PRODUCT_CODE: "digital-guide",
    PAYMENT_AMOUNT_MINOR: "2599",
    PAYMENT_CURRENCY: "USD",
    API_RATE_LIMITER: { async limit() { return { success: true }; } },
    PAYPAL_ENV: "sandbox",
    PAYPAL_CLIENT_ID: "client",
    PAYPAL_CLIENT_SECRET: "secret",
    PAYPAL_RETURN_URL: "https://example.com/return",
    PAYPAL_CANCEL_URL: "https://example.com/cancel"
  };
  const buyerToken = "a".repeat(64);
  const response = await worker.fetch(request("/api/paypal/orders", {
    method: "POST",
    headers: { "content-type": "application/json", "CF-Connecting-IP": "203.0.113.10" },
    body: JSON.stringify({ buyerToken, productCode: "digital-guide", amountMinor: 1 })
  }), env);
  const data = await response.json();
  assert.equal(response.status, 201);
  assert.equal(data.ok, true);
  assert.equal(data.status, "pending");
  assert.equal(data.approvalUrl, "https://www.sandbox.paypal.com/checkoutnow?token=PAYPAL-CHECKOUT-1");
  assert.equal(dbCalls.length, 2);
  assert.equal(dbCalls[0].sql.includes("INSERT INTO payment_orders"), true);
  assert.equal(dbCalls[0].values[1], "one_time");
  assert.equal(dbCalls[0].values[2], "digital-guide");
  assert.notEqual(dbCalls[0].values[3], buyerToken);
  assert.match(dbCalls[0].values[3], /^[a-f0-9]{64}$/);
  assert.equal(dbCalls[0].values[4], 2599);
  assert.equal(dbCalls[0].values[5], "USD");
  assert.equal(dbCalls[1].values[0], "PAYPAL-CHECKOUT-1");
  const paypalPayload = JSON.parse(fetchCalls[1].options.body);
  assert.equal(paypalPayload.purchase_units[0].amount.value, "25.99");
  assert.equal(paypalPayload.purchase_units[0].amount.value === "0.01", false);
});

test("checkout recusa comprador inválido e catálogo ausente sem chamar PayPal", async () => {
  let called = false;
  globalThis.fetch = async () => { called = true; return Response.json({}); };
  const base = {
    PAYMENTS_DB: { prepare() { throw new Error("não deve acessar D1"); } },
    PAYPAL_ENV: "sandbox",
    PAYPAL_CLIENT_ID: "client",
    PAYPAL_CLIENT_SECRET: "secret",
    API_RATE_LIMITER: { async limit() { return { success: true }; } }
  };
  const noCatalog = await worker.fetch(request("/api/paypal/orders", {
    method: "POST",
    headers: { "content-type": "application/json", "CF-Connecting-IP": "203.0.113.10" },
    body: JSON.stringify({ buyerToken: "a".repeat(64) })
  }), base);
  assert.equal(noCatalog.status, 503);
  const invalidBuyer = await worker.fetch(request("/api/paypal/orders", {
    method: "POST",
    headers: { "content-type": "application/json", "CF-Connecting-IP": "203.0.113.10" },
    body: JSON.stringify({ buyerToken: "short" })
  }), {
    ...base,
    PAYMENT_PRODUCT_CODE: "digital-guide",
    PAYMENT_AMOUNT_MINOR: "2599",
    PAYMENT_CURRENCY: "USD"
  });
  assert.equal(invalidBuyer.status, 400);
  assert.equal(called, false);
});


test("consulta de acesso usa token bearer em hash e identidade do produto do servidor", async () => {
  const dbCalls = [];
  const env = {
    PAYMENT_PRODUCT_CODE: "digital-guide",
    API_RATE_LIMITER: { async limit() { return { success: true }; } },
    PAYMENTS_DB: {
      prepare(sql) {
        return { bind(...values) {
          dbCalls.push({ sql, values });
          return { async first() {
            return { id: "entitlement-1", status: "active" };
          } };
        } };
      }
    }
  };
  const buyerToken = "b".repeat(64);
  const response = await worker.fetch(request("/api/paypal/access", {
    method: "POST",
    headers: {
      "content-type": "application/json",
      "authorization": `Bearer ${buyerToken}`,
      "CF-Connecting-IP": "203.0.113.11"
    },
    body: JSON.stringify({ productCode: "digital-guide" })
  }), env);
  const data = await response.json();
  assert.equal(response.status, 200);
  assert.equal(data.hasAccess, true);
  assert.equal(data.status, "active");
  assert.equal(dbCalls.length, 1);
  assert.match(dbCalls[0].sql, /buyer_id = \?/);
  assert.notEqual(dbCalls[0].values[0], buyerToken);
  assert.match(dbCalls[0].values[0], /^[a-f0-9]{64}$/);
  assert.equal(dbCalls[0].values[1], "digital-guide");
});

test("consulta de acesso nega token inválido e produto fora do catálogo", async () => {
  let dbCalled = false;
  const env = {
    PAYMENT_PRODUCT_CODE: "digital-guide",
    API_RATE_LIMITER: { async limit() { return { success: true }; } },
    PAYMENTS_DB: { prepare() { dbCalled = true; throw new Error("não deve consultar"); } }
  };
  const invalidToken = await worker.fetch(request("/api/paypal/access", {
    method: "POST",
    headers: {
      "content-type": "application/json",
      "authorization": "Bearer not-a-token",
      "CF-Connecting-IP": "203.0.113.11"
    },
    body: JSON.stringify({ productCode: "digital-guide" })
  }), env);
  assert.equal(invalidToken.status, 401);
  const invalidProduct = await worker.fetch(request("/api/paypal/access", {
    method: "POST",
    headers: {
      "content-type": "application/json",
      "authorization": `Bearer ${"c".repeat(64)}`,
      "CF-Connecting-IP": "203.0.113.11"
    },
    body: JSON.stringify({ productCode: "another-product" })
  }), env);
  assert.equal(invalidProduct.status, 400);
  assert.equal(dbCalled, false);
});
