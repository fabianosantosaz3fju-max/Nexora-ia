const PAYPAL_BASES = {
  sandbox: "https://api-m.sandbox.paypal.com",
  live: "https://api-m.paypal.com"
};

function required(value, field) {
  if (typeof value !== "string" || !value.trim()) {
    throw new TypeError(`${field} não configurado.`);
  }
  return value.trim();
}

function paypalBase(env) {
  const mode = required(env?.PAYPAL_ENV, "PAYPAL_ENV").toLowerCase();
  if (!Object.prototype.hasOwnProperty.call(PAYPAL_BASES, mode)) {
    throw new TypeError("PAYPAL_ENV deve ser sandbox ou live.");
  }
  return PAYPAL_BASES[mode];
}

/**
 * Obtains a short-lived PayPal OAuth token. Credentials must be Worker Secrets.
 * Never return or log the token outside the server-side integration.
 */
export async function getPayPalAccessToken(env, fetchImpl = fetch) {
  const base = paypalBase(env);
  const clientId = required(env?.PAYPAL_CLIENT_ID, "PAYPAL_CLIENT_ID");
  const clientSecret = required(env?.PAYPAL_CLIENT_SECRET, "PAYPAL_CLIENT_SECRET");
  const basic = btoa(`${clientId}:${clientSecret}`);
  const response = await fetchImpl(`${base}/v1/oauth2/token`, {
    method: "POST",
    headers: {
      Authorization: `Basic ${basic}`,
      "Content-Type": "application/x-www-form-urlencoded"
    },
    body: "grant_type=client_credentials"
  });
  if (!response.ok) {
    throw new Error(`PayPal OAuth falhou (HTTP ${response.status}).`);
  }
  const data = await response.json();
  if (typeof data?.access_token !== "string" || !data.access_token) {
    throw new Error("PayPal OAuth não retornou access token.");
  }
  return data.access_token;
}

/**
 * Verifies a webhook using PayPal's authoritative verification endpoint.
 * The event must be the exact parsed JSON body received by the webhook route.
 * Call this before claiming or processing the event in D1.
 */
export async function verifyPayPalWebhook(env, headers, event, fetchImpl = fetch) {
  const base = paypalBase(env);
  const webhookId = required(env?.PAYPAL_WEBHOOK_ID, "PAYPAL_WEBHOOK_ID");
  if (!event || typeof event !== "object" || Array.isArray(event)) {
    throw new TypeError("Evento PayPal inválido.");
  }

  const transmission = {
    auth_algo: headers?.get?.("paypal-auth-algo"),
    cert_url: headers?.get?.("paypal-cert-url"),
    transmission_id: headers?.get?.("paypal-transmission-id"),
    transmission_sig: headers?.get?.("paypal-transmission-sig"),
    transmission_time: headers?.get?.("paypal-transmission-time")
  };
  if (Object.values(transmission).some(value => typeof value !== "string" || !value.trim())) {
    return false;
  }

  const token = await getPayPalAccessToken(env, fetchImpl);
  const response = await fetchImpl(`${base}/v1/notifications/verify-webhook-signature`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${token}`,
      "Content-Type": "application/json"
    },
    body: JSON.stringify({
      ...transmission,
      webhook_id: webhookId,
      webhook_event: event
    })
  });
  if (!response.ok) {
    throw new Error(`Verificação de webhook PayPal falhou (HTTP ${response.status}).`);
  }
  const result = await response.json();
  return result?.verification_status === "SUCCESS";
}


/**
 * Fetches a capture directly from PayPal. Never trust the webhook resource as
 * the source of payment status or amount.
 */
export async function getPayPalCapture(env, captureId, fetchImpl = fetch) {
  const base = paypalBase(env);
  const id = required(captureId, "captureId");
  if (!/^[A-Za-z0-9_-]{1,200}$/.test(id)) {
    throw new TypeError("captureId inválido.");
  }
  const token = await getPayPalAccessToken(env, fetchImpl);
  const response = await fetchImpl(
    `${base}/v2/payments/captures/${encodeURIComponent(id)}`,
    {
      method: "GET",
      headers: { Authorization: `Bearer ${token}`, Accept: "application/json" },
      signal: AbortSignal.timeout(15000)
    }
  );
  if (!response.ok) {
    throw new Error(`Consulta de captura PayPal falhou (HTTP ${response.status}).`);
  }
  const capture = await response.json();
  if (!capture || typeof capture !== "object" || Array.isArray(capture)) {
    throw new Error("PayPal retornou uma captura inválida.");
  }
  return capture;
}


/**
 * Creates a PayPal Checkout order on the server. The local order ID is
 * attached as reference/custom ID so later capture verification can reconcile it.
 */
export async function createPayPalCheckoutOrder(env, order, fetchImpl = fetch) {
  const base = paypalBase(env);
  const localOrderId = required(order?.localOrderId, "localOrderId");
  const amountMinor = order?.amountMinor;
  if (!Number.isSafeInteger(amountMinor) || amountMinor <= 0) {
    throw new TypeError("amountMinor inválido.");
  }
  const currency = required(order?.currency, "currency").toUpperCase();
  if (!/^[A-Z]{3}$/.test(currency)) throw new TypeError("currency inválida.");
  const returnUrl = required(env?.PAYPAL_RETURN_URL, "PAYPAL_RETURN_URL");
  const cancelUrl = required(env?.PAYPAL_CANCEL_URL, "PAYPAL_CANCEL_URL");
  for (const value of [returnUrl, cancelUrl]) {
    const parsed = new URL(value);
    if (parsed.protocol !== "https:") throw new TypeError("URLs de retorno PayPal devem usar HTTPS.");
  }
  const token = await getPayPalAccessToken(env, fetchImpl);
  const amount = (amountMinor / 100).toFixed(2);
  const response = await fetchImpl(`${base}/v2/checkout/orders`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${token}`,
      "Content-Type": "application/json",
      Prefer: "return=representation",
      "PayPal-Request-Id": localOrderId
    },
    signal: AbortSignal.timeout(20000),
    body: JSON.stringify({
      intent: "CAPTURE",
      purchase_units: [{
        reference_id: localOrderId,
        custom_id: localOrderId,
        invoice_id: localOrderId,
        amount: { currency_code: currency, value: amount }
      }],
      application_context: {
        user_action: "PAY_NOW",
        return_url: returnUrl,
        cancel_url: cancelUrl
      }
    })
  });
  if (!response.ok) throw new Error(`Criação de ordem PayPal falhou (HTTP ${response.status}).`);
  const data = await response.json();
  const approvalUrl = Array.isArray(data?.links)
    ? data.links.find(link => link?.rel === "approve" && typeof link.href === "string")?.href
    : null;
  if (typeof data?.id !== "string" || !data.id || !approvalUrl) {
    throw new Error("PayPal não retornou ID e link de aprovação válidos.");
  }
  const parsedApproval = new URL(approvalUrl);
  const allowedHost = String(env.PAYPAL_ENV).toLowerCase() === "sandbox"
    ? "www.sandbox.paypal.com"
    : "www.paypal.com";
  if (parsedApproval.protocol !== "https:" || parsedApproval.hostname !== allowedHost) {
    throw new Error("PayPal retornou um link de aprovação inesperado.");
  }
  return { id: data.id, approvalUrl };
}
