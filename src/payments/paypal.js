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
