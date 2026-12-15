# Configurar limite de requisições no Worker

O código do Worker já reconhece `env.API_RATE_LIMITER`. O binding deve ser declarado no arquivo Wrangler; não é um binding criado no painel como um recurso independente.

Documentação oficial: https://developers.cloudflare.com/workers/runtime-apis/bindings/rate-limit/

## 1. Escolher um namespace ID exclusivo

Escolha um identificador exclusivo na sua conta Cloudflare: ele deve ser uma string contendo um número inteiro positivo (por exemplo, `"1001"`). O identificador não é uma senha. Não reutilize IDs de outros Workers sem intenção, pois bindings com o mesmo namespace compartilham contadores dentro da mesma região.

## 2. Adicionar ao wrangler.toml

Acrescente o bloco abaixo ao fim do arquivo. Substitua `SEU_NAMESPACE_ID_NUMERICO` por um identificador numérico positivo, entre aspas:

```toml
[[ratelimits]]
name = "API_RATE_LIMITER"
namespace_id = "SEU_NAMESPACE_ID_NUMERICO"

  [ratelimits.simple]
  limit = 10
  period = 60
```

O limite de 10 por 60 segundos é apenas um ponto inicial conservador. A API de rate limiting da Cloudflare é aproximada e os contadores são locais por localização; ela não é um limitador global estrito.

**Limitação atual:** o código usa o IP informado pelo cabeçalho `CF-Connecting-IP` como chave porque ainda não há autenticação por usuário. A própria Cloudflare não recomenda IP como identificador de usuário estável: pessoas diferentes podem compartilhar IP em redes móveis, NAT ou proxies e acabar bloqueadas juntas. Esse controle é uma proteção provisória contra abuso, não substitui autenticação. Antes de divulgação ampla, implementar autenticação e limitar por uma identidade verificada do usuário.

## 3. Bloqueio preventivo e publicação

A configuração versionada do projeto define `REQUIRE_RATE_LIMIT = "true"`. Portanto, se o Worker for publicado sem o binding `API_RATE_LIMITER`, chamadas válidas a `/api/chat` serão bloqueadas com HTTP 503 antes de chamar o Gemini. `/health` permanece disponível para diagnóstico. Essa proteção evita que a API gere consumo pago enquanto o limitador estiver ausente.

Na raiz do repositório, com Wrangler autenticado na conta correta:

```bash
npx wrangler deploy
```

Depois abra:

```text
https://robo-4-em-1-api.fabianovasconcelos260.workers.dev/health
```

Confirme `ok: true`, `aiConfigured: true` e `rateLimitConfigured: true`. Faça um teste controlado de excesso de requisições e confirme HTTP 429. Não faça teste de carga agressivo contra a API Gemini.

## 4. Importante

- Mantenha `GEMINI_API_KEY` somente como Secret no Cloudflare.
- O rate limit reduz abuso, mas não substitui autenticação.
- A API atual ainda não tem autenticação por usuário; não a anuncie como API privada/produção endurecida.
- Se o limite não estiver configurado, `rateLimitConfigured` deve permanecer `false`.
- O rate limiting nativo é aproximado; para limite global estrito, a Cloudflare recomenda uma arquitetura com Durable Objects.
