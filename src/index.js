import { createPayPalCheckoutOrder, getPayPalCapture, verifyPayPalWebhook } from "./payments/paypal.js";
import { attachPayPalOrderId, claimWebhookEvent, completeVerifiedOneTimeOrder, createPendingOrder, failUnlinkedCreatedOrder, findActiveEntitlement, findOrderByPayPalId, updateWebhookEventStatus } from "./payments/store.js";

const AGENTS = {
  criadora: {
    name: "Criadora",
    role: "Você é a agente Criadora. Desenvolva um produto digital útil, original e aplicável, não apenas uma ideia. Para ebooks e guias, entregue nesta ordem: título; subtítulo; público-alvo; problema que resolve; promessa realista; sumário; introdução; 4 capítulos numerados, cada um com explicação aprofundada, passo a passo, exemplo concreto e exercício; checklist final; conclusão; glossário quando houver termos técnicos; descrição comercial curta. Evite repetir a mesma ideia para preencher espaço. Use linguagem clara, exemplos específicos e instruções que o leitor consiga executar. Diferencie fatos de sugestões. Se não houver dados ou fontes verificáveis, não invente nem simule referências. Se o limite de resposta impedir a edição completa, entregue uma primeira edição curta mas coerente, indique quais partes precisam de expansão e nunca diga que o material está pronto para publicação sem revisão humana. Preço é apenas hipótese. Não invente pesquisas, estatísticas, depoimentos nem garanta vendas."
  },
  vendedora: {
    name: "Vendedora",
    role: "Você é a agente Vendedora. Escreva uma abordagem comercial clara, útil e honesta, com benefícios verificáveis, resposta a objeções e chamada para ação sem pressão. Nunca invente clientes, depoimentos, escassez, pagamentos ou compras concluídas."
  },
  marketing: {
    name: "Marketing",
    role: "Você é a agente Marketing. Crie um roteiro curto de vídeo, gancho inicial, legenda, título e hashtags relevantes. Evite spam, promessas de renda e afirmações sem comprovação. Sinalize quando for necessário divulgar publicidade ou link de afiliado."
  },
  cerebro: {
    name: "Cérebro",
    role: "Você é o Cérebro, coordenador das quatro funções do ROBÔ 4 EM 1. Analise a solicitação, escolha a próxima ação mais útil, organize um plano curto e indique riscos e o que precisa de aprovação humana. Não afirme que executou ações externas."
  }
};

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Authorization",
  "Access-Control-Max-Age": "86400"
};

async function readBodyLimited(request, maxBytes) {
  if (!request.body) return "";
  const reader = request.body.getReader();
  const decoder = new TextDecoder();
  let total = 0;
  let body = "";
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      total += value.byteLength;
      if (total > maxBytes) {
        await reader.cancel();
        throw new Error("BODY_TOO_LARGE");
      }
      body += decoder.decode(value, { stream: true });
    }
    body += decoder.decode();
    return body;
  } finally {
    reader.releaseLock();
  }
}

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
      "Referrer-Policy": "no-referrer",
      "X-Frame-Options": "DENY",
      "Content-Security-Policy": "default-src 'none'; frame-ancestors 'none'",
      "Permissions-Policy": "camera=(), microphone=(), geolocation=()",
      ...corsHeaders
    }
  });
}

async function hashBuyerToken(token) {
  const normalized = token.toLowerCase();
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(normalized));
  return Array.from(new Uint8Array(digest), byte => byte.toString(16).padStart(2, "0")).join("");
}

export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders });
    }

    const url = new URL(request.url);
    if (request.method === "GET" && url.pathname === "/health") {
      return json({
        ok: true,
        service: "robo-4-em-1-api",
        aiConfigured: Boolean(env.GEMINI_API_KEY),
        rateLimitConfigured: Boolean(env.API_RATE_LIMITER)
      });
    }

    if (request.method === "POST" && url.pathname === "/api/paypal/orders") {
      if (!env.PAYMENTS_DB || typeof env.PAYMENTS_DB.prepare !== "function") {
        return json({ ok: false, error: "Banco de pagamentos ainda não configurado." }, 503);
      }
      const productCode = env.PAYMENT_PRODUCT_CODE;
      const amountMinor = Number(env.PAYMENT_AMOUNT_MINOR);
      const currency = String(env.PAYMENT_CURRENCY || "USD").toUpperCase();
      if (typeof productCode !== "string" || !productCode.trim() ||
          !Number.isSafeInteger(amountMinor) || amountMinor <= 0 || currency !== "USD") {
        return json({ ok: false, error: "Catálogo de pagamento do servidor não configurado corretamente." }, 503);
      }
      // Checkout creates external payment orders, so fail closed without an
      // edge rate limiter and a Cloudflare-provided client IP.
      if (!env.API_RATE_LIMITER || typeof env.API_RATE_LIMITER.limit !== "function") {
        return json({ ok: false, error: "Proteção de checkout ainda não foi configurada." }, 503);
      }
      const checkoutIp = request.headers.get("CF-Connecting-IP");
      if (!checkoutIp) {
        return json({ ok: false, error: "Não foi possível validar a origem do checkout." }, 503);
      }
      try {
        const { success } = await env.API_RATE_LIMITER.limit({ key: `checkout:${checkoutIp}` });
        if (!success) {
          const limited = json({ ok: false, error: "Muitas tentativas de checkout. Aguarde e tente novamente." }, 429);
          const headers = new Headers(limited.headers);
          headers.set("Retry-After", "60");
          return new Response(limited.body, { status: 429, headers });
        }
      } catch {
        return json({ ok: false, error: "Proteção de checkout temporariamente indisponível." }, 503);
      }

      const contentType = request.headers.get("content-type") || "";
      if (!contentType.toLowerCase().includes("application/json")) {
        return json({ ok: false, error: "Envie os dados no formato JSON." }, 415);
      }
      let rawBody;
      try {
        rawBody = await readBodyLimited(request, 4096);
      } catch (error) {
        return json({ ok: false, error: "Corpo da solicitação inválido ou muito grande." }, error?.message === "BODY_TOO_LARGE" ? 413 : 400);
      }
      let body;
      try {
        body = JSON.parse(rawBody);
      } catch {
        return json({ ok: false, error: "JSON inválido." }, 400);
      }
      if (!body || typeof body !== "object" || Array.isArray(body) ||
          typeof body.buyerToken !== "string" || !/^[a-f0-9]{64}$/i.test(body.buyerToken) ||
          (body.productCode !== undefined && body.productCode !== productCode)) {
        return json({ ok: false, error: "Identificador de comprador ou produto inválido." }, 400);
      }

      let localOrderId = null;
      try {
        // Guest identity is a 256-bit client-held bearer secret. Only its hash
        // is persisted; never accept a buyer_id directly from the request.
        const buyerId = await hashBuyerToken(body.buyerToken);
        localOrderId = crypto.randomUUID();
        await createPendingOrder(env.PAYMENTS_DB, {
          id: localOrderId,
          purchaseType: "one_time",
          productCode,
          buyerId,
          amountMinor,
          currency
        });
        const paypalOrder = await createPayPalCheckoutOrder(env, {
          localOrderId,
          amountMinor,
          currency
        });
        const attached = await attachPayPalOrderId(env.PAYMENTS_DB, localOrderId, paypalOrder.id);
        if (!attached) {
          return json({ ok: false, error: "Ordem criada, mas não foi possível vinculá-la ao pedido local. Suporte necessário." }, 503);
        }
        return json({
          ok: true,
          orderId: localOrderId,
          approvalUrl: paypalOrder.approvalUrl,
          status: "pending"
        }, 201);
      } catch {
        if (localOrderId) {
          try {
            await failUnlinkedCreatedOrder(env.PAYMENTS_DB, localOrderId);
          } catch {
            // Preserve generic error response; reconciliation can inspect D1.
          }
        }
        return json({ ok: false, error: "Não foi possível criar o pedido PayPal. Tente novamente." }, 502);
      }
    }

    if (request.method === "POST" && url.pathname === "/api/paypal/access") {
      if (!env.PAYMENTS_DB || typeof env.PAYMENTS_DB.prepare !== "function") {
        return json({ ok: false, error: "Banco de pagamentos ainda não configurado." }, 503);
      }
      const expectedProduct = env.PAYMENT_PRODUCT_CODE;
      const auth = request.headers.get("authorization") || "";
      const tokenMatch = /^Bearer ([a-f0-9]{64})$/i.exec(auth);
      if (!tokenMatch) return json({ ok: false, error: "Credencial de acesso inválida." }, 401);
      if (!env.API_RATE_LIMITER || typeof env.API_RATE_LIMITER.limit !== "function") {
        return json({ ok: false, error: "Proteção de consulta de acesso ainda não foi configurada." }, 503);
      }
      const accessIp = request.headers.get("CF-Connecting-IP");
      if (!accessIp) return json({ ok: false, error: "Não foi possível validar a origem da solicitação." }, 503);
      try {
        const { success } = await env.API_RATE_LIMITER.limit({ key: `access:${accessIp}` });
        if (!success) {
          const limited = json({ ok: false, error: "Muitas consultas. Aguarde e tente novamente." }, 429);
          const headers = new Headers(limited.headers);
          headers.set("Retry-After", "60");
          return new Response(limited.body, { status: 429, headers });
        }
      } catch {
        return json({ ok: false, error: "Proteção temporariamente indisponível." }, 503);
      }

      const contentType = request.headers.get("content-type") || "";
      if (!contentType.toLowerCase().includes("application/json")) {
        return json({ ok: false, error: "Envie os dados no formato JSON." }, 415);
      }
      let body;
      try {
        body = JSON.parse(await readBodyLimited(request, 2048));
      } catch {
        return json({ ok: false, error: "Solicitação de acesso inválida." }, 400);
      }
      if (!body || typeof body !== "object" || Array.isArray(body) ||
          typeof body.productCode !== "string" || body.productCode !== expectedProduct) {
        return json({ ok: false, error: "Produto inválido." }, 400);
      }
      try {
        const buyerId = await hashBuyerToken(tokenMatch[1]);
        const entitlement = await findActiveEntitlement(env.PAYMENTS_DB, buyerId, expectedProduct);
        return json({
          ok: true,
          hasAccess: Boolean(entitlement),
          productCode: expectedProduct,
          status: entitlement ? "active" : "inactive"
        });
      } catch {
        return json({ ok: false, error: "Não foi possível consultar o acesso." }, 503);
      }
    }

    if (request.method === "POST" && url.pathname === "/api/paypal/webhook") {
      if (!env.PAYMENTS_DB || typeof env.PAYMENTS_DB.prepare !== "function") {
        return json({ ok: false, error: "Banco de pagamentos ainda não configurado." }, 503);
      }
      const contentType = request.headers.get("content-type") || "";
      if (!contentType.toLowerCase().includes("application/json")) {
        return json({ ok: false, error: "Webhook deve usar JSON." }, 415);
      }
      let rawEvent;
      try {
        rawEvent = await readBodyLimited(request, 32000);
      } catch (error) {
        return json({ ok: false, error: error?.message === "BODY_TOO_LARGE"
          ? "Evento PayPal excede o limite permitido."
          : "Não foi possível ler o evento PayPal." }, error?.message === "BODY_TOO_LARGE" ? 413 : 400);
      }
      let event;
      try {
        event = JSON.parse(rawEvent);
      } catch {
        return json({ ok: false, error: "Evento PayPal contém JSON inválido." }, 400);
      }
      if (!event || typeof event !== "object" || Array.isArray(event) ||
          typeof event.id !== "string" || !event.id.trim() ||
          typeof event.event_type !== "string" || !event.event_type.trim()) {
        return json({ ok: false, error: "Estrutura de evento PayPal inválida." }, 400);
      }

      let verified;
      try {
        verified = await verifyPayPalWebhook(env, request.headers, event);
      } catch {
        return json({ ok: false, error: "Não foi possível validar o evento com o PayPal." }, 502);
      }
      if (!verified) {
        return json({ ok: false, error: "Assinatura do evento PayPal não confirmada." }, 401);
      }

      try {
        const firstDelivery = await claimWebhookEvent(env.PAYMENTS_DB, {
          id: event.id,
          event_type: event.event_type,
          resource_type: event.resource_type
        });
        if (!firstDelivery) {
          return json({ ok: true, received: true, duplicate: true }, 200);
        }

        // Only completed one-time captures are eligible for automatic fulfillment.
        // All other event types remain explicitly ignored until their lifecycle
        // (refunds/subscriptions) has its own server-side verification path.
        if (event.event_type !== "PAYMENT.CAPTURE.COMPLETED") {
          await updateWebhookEventStatus(env.PAYMENTS_DB, event.id, "ignored");
          return json({ ok: true, received: true, processing: "ignored" }, 200);
        }

        const captureId = event?.resource?.id;
        if (typeof captureId !== "string" || !captureId.trim()) {
          await updateWebhookEventStatus(env.PAYMENTS_DB, event.id, "failed");
          return json({ ok: false, error: "Evento não contém ID de captura válido." }, 400);
        }

        // Fetch the authoritative capture record from PayPal; never trust the
        // amount/status/order identifiers supplied only in the webhook payload.
        const capture = await getPayPalCapture(env, captureId);
        const paypalOrderId = capture?.supplementary_data?.related_ids?.order_id;
        const amountValue = capture?.amount?.value;
        const currency = capture?.amount?.currency_code;
        if (capture?.id !== captureId || capture?.status !== "COMPLETED" ||
            typeof paypalOrderId !== "string" || !paypalOrderId ||
            currency !== "USD" || typeof amountValue !== "string" ||
            !/^\\d+(?:\\.\\d{1,2})?$/.test(amountValue)) {
          await updateWebhookEventStatus(env.PAYMENTS_DB, event.id, "failed");
          return json({ ok: false, error: "Captura PayPal não passou nas verificações de pagamento." }, 422);
        }

        const localOrder = await findOrderByPayPalId(env.PAYMENTS_DB, paypalOrderId);
        if (!localOrder || localOrder.purchase_type !== "one_time") {
          await updateWebhookEventStatus(env.PAYMENTS_DB, event.id, "ignored");
          return json({ ok: true, received: true, processing: "ignored" }, 200);
        }

        const [whole, fraction = ""] = amountValue.split(".");
        const amountMinor = Number(whole) * 100 + Number(fraction.padEnd(2, "0"));
        if (!Number.isSafeInteger(amountMinor) || amountMinor !== Number(localOrder.amount_minor) ||
            localOrder.currency !== currency) {
          await updateWebhookEventStatus(env.PAYMENTS_DB, event.id, "failed");
          return json({ ok: false, error: "Valor ou moeda da captura não corresponde ao pedido." }, 422);
        }

        await completeVerifiedOneTimeOrder(env.PAYMENTS_DB, {
          paypalOrderId,
          captureId,
          amountMinor,
          currency
        });
        const confirmedOrder = await findOrderByPayPalId(env.PAYMENTS_DB, paypalOrderId);
        if (!confirmedOrder || confirmedOrder.status !== "completed" ||
            confirmedOrder.paypal_capture_id !== captureId) {
          await updateWebhookEventStatus(env.PAYMENTS_DB, event.id, "failed");
          return json({ ok: false, error: "Não foi possível confirmar a conclusão do pedido." }, 503);
        }
        await updateWebhookEventStatus(env.PAYMENTS_DB, event.id, "processed");
        return json({
          ok: true,
          received: true,
          processing: "processed",
          accessGranted: true
        }, 200);
      } catch {
        try {
          await updateWebhookEventStatus(env.PAYMENTS_DB, event.id, "failed");
        } catch {
          // Keep the response generic; PayPal may retry the delivery.
        }
        return json({ ok: false, error: "Não foi possível processar o evento PayPal. A entrega poderá ser repetida." }, 503);
      }
    }

    if (request.method !== "POST" || url.pathname !== "/api/chat") {
      return json({ ok: false, error: "Rota não encontrada." }, 404);
    }

    if (!env.GEMINI_API_KEY) {
      return json({ ok: false, error: "A chave da IA ainda não foi configurada no servidor." }, 503);
    }

    const declaredLength = Number(request.headers.get("content-length") || 0);
    if (declaredLength > 12000) {
      return json({ ok: false, error: "Mensagem muito grande. Limite: 12 KB." }, 413);
    }

    const contentType = request.headers.get("content-type") || "";
    if (!contentType.toLowerCase().includes("application/json")) {
      return json({ ok: false, error: "Envie os dados no formato JSON." }, 415);
    }

    let rawBody;
    try {
      rawBody = await readBodyLimited(request, 12000);
    } catch (error) {
      if (error?.message === "BODY_TOO_LARGE") {
        return json({ ok: false, error: "Mensagem muito grande. Limite: 12 KB." }, 413);
      }
      return json({ ok: false, error: "Não foi possível ler a solicitação." }, 400);
    }

    let body;
    try {
      body = JSON.parse(rawBody);
    } catch {
      return json({ ok: false, error: "Envie um JSON válido." }, 400);
    }
    if (!body || typeof body !== "object" || Array.isArray(body)) {
      return json({ ok: false, error: "O corpo deve ser um objeto JSON." }, 400);
    }

    const agentKey = String(body?.agent || "").trim().toLowerCase();
    const message = String(body?.message || "").trim();

    if (!Object.prototype.hasOwnProperty.call(AGENTS, agentKey)) {
      return json({ ok: false, error: "Agente inválido. Use criadora, vendedora, marketing ou cerebro." }, 400);
    }
    if (!message || message.length > 8000) {
      return json({ ok: false, error: "A mensagem deve ter entre 1 e 8.000 caracteres." }, 400);
    }

    // Em produção, não encaminhar chamadas pagas ao Gemini sem rate limit ativo.
    // REQUIRE_RATE_LIMIT=true no Wrangler mantém o serviço fechado até configurar o binding.
    if (env.REQUIRE_RATE_LIMIT === "true" && !env.API_RATE_LIMITER) {
      return json({ ok: false, error: "Proteção de requisições ainda não foi configurada no servidor." }, 503);
    }

    // Só solicitações válidas consomem a cota por IP.
    if (env.API_RATE_LIMITER) {
      // Sem o IP fornecido pela borda Cloudflare, não usar uma chave compartilhada.
      const clientIp = request.headers.get("CF-Connecting-IP");
      if (!clientIp) {
        return json({ ok: false, error: "Não foi possível validar a origem da solicitação." }, 503);
      }
      try {
        const { success } = await env.API_RATE_LIMITER.limit({ key: clientIp });
        if (!success) {
          const limited = json({ ok: false, error: "Muitas solicitações. Aguarde um minuto e tente novamente." }, 429);
          const headers = new Headers(limited.headers);
          headers.set("Retry-After", "60");
          return new Response(limited.body, { status: 429, headers });
        }
      } catch {
        return json({ ok: false, error: "Proteção temporariamente indisponível. Tente novamente mais tarde." }, 503);
      }
    }

    const agent = AGENTS[agentKey];
    const model = env.GEMINI_MODEL || "gemini-3.5-flash-lite";
    const endpoint = "https://generativelanguage.googleapis.com/v1beta/models/" +
      encodeURIComponent(model) + ":generateContent";

    let upstream;
    try {
      upstream = await fetch(endpoint, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "x-goog-api-key": env.GEMINI_API_KEY
        },
        // Evita manter conexões presas indefinidamente no Worker.
        signal: AbortSignal.timeout(45000),
        body: JSON.stringify({
          systemInstruction: { parts: [{ text: agent.role + " Responda em português do Brasil, de forma objetiva e organizada." }] },
          contents: [{ role: "user", parts: [{ text: message }] }],
          generationConfig: {
            temperature: 0.7,
            // A Criadora precisa de mais espaço para redigir o material do produto.
            maxOutputTokens: agentKey === "criadora" ? 4200 : agentKey === "cerebro" ? 1600 : 1200
          }
        })
      });
    } catch {
      return json({ ok: false, error: "Não foi possível conectar ao provedor de IA. Tente novamente." }, 502);
    }

    let result;
    try {
      result = await upstream.json();
    } catch {
      return json({ ok: false, error: "O provedor de IA retornou uma resposta inválida." }, 502);
    }

    if (!upstream.ok) {
      const status = upstream.status === 429 ? 429 : upstream.status === 401 || upstream.status === 403 ? 503 : 502;
      const message = upstream.status === 429
        ? "Limite temporário da IA atingido. Aguarde um pouco e tente novamente."
        : upstream.status === 401 || upstream.status === 403
          ? "A chave ou a permissão do provedor de IA precisa ser verificada."
          : "O provedor de IA não conseguiu concluir a solicitação.";
      return json({ ok: false, error: message, providerStatus: upstream.status }, status);
    }

    const candidate = result?.candidates?.[0];
    let answer = candidate?.content?.parts
      ?.map(part => part.text || "")
      .join("")
      .trim();

    if (!answer) {
      return json({ ok: false, error: "A IA não retornou texto. Tente reformular a mensagem." }, 502);
    }
    if (candidate?.finishReason === "MAX_TOKENS") {
      answer += "\n\n[AVISO: a resposta atingiu o limite de tamanho e pode estar incompleta.]";
    }

    return json({
      ok: true,
      agent: agent.name,
      model,
      answer,
      truncated: candidate?.finishReason === "MAX_TOKENS"
    });
  }
};
