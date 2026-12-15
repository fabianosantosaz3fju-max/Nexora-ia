# ROBÔ 4 EM 1

Aplicativo Android da Digital Smart Lab com quatro agentes: Criadora, Vendedora, Marketing e Cérebro.

## Aplicativo Android
- Código principal: `app/src/main/java/com/digitalsmartlab/robo4em1/MainActivity.java`
- Identificador: `com.digitalsmartlab.robo4em1`
- Versão atual do projeto: `1.1.0` (versionCode 2)
- A tela inicial desenha a identidade Digital Smart Lab diretamente no Android.

## API na nuvem
- Worker: `robo-4-em-1-api`
- Código: `src/index.js`
- Configuração: `wrangler.toml`
- URL configurada no aplicativo: `https://robo-4-em-1-api.fabianovasconcelos260.workers.dev/api/chat`
- Saúde: `GET https://robo-4-em-1-api.fabianovasconcelos260.workers.dev/health`
- Chat: `POST /api/chat` com `agent` (`criadora`, `vendedora`, `marketing`, `cerebro`) e `message`.

## Publicação pendente
O código atualizado do Worker está no GitHub, mas precisa ser publicado no painel Cloudflare para que as últimas validações e limites entrem em produção. A secret `GEMINI_API_KEY` deve permanecer configurada como Secret no Cloudflare. Nunca coloque essa chave no APK nem no GitHub.

## Segurança antes da distribuição
O Worker valida método, formato JSON, agente, tamanho da mensagem e limite de 12 KB no corpo. As respostas usam cabeçalhos básicos contra cache, MIME sniffing e envio de referência. O código também aceita o binding opcional `API_RATE_LIMITER`, aplica limite por IP e responde HTTP 429 quando a cota é excedida; se o binding estiver configurado mas falhar, a API bloqueia a solicitação com HTTP 503.

**Configuração ainda necessária no Cloudflare:** criar um Rate Limiting binding chamado exatamente `API_RATE_LIMITER`, com chave baseada no IP do visitante e uma política inicial conservadora (por exemplo, 10 solicitações por minuto por IP). Depois, publicar o Worker e conferir em `/health` se `rateLimitConfigured` aparece como `true`. Até essa configuração e publicação, não considerar o limite ativo em produção. CORS não substitui autenticação.

## Testes pendentes
- Publicar o Worker e confirmar `/health`.
- Testar individualmente os quatro agentes e a sequência completa.
- Testar criação, salvamento, retomada e exportação PDF no Android real.
- Fazer revisão final e só então gerar o APK de entrega.

## Custos
O aplicativo usa ferramentas gratuitas quando disponíveis, mas chamadas ao provedor Gemini podem estar sujeitas a cotas, limites e preços da conta. Conferir o painel do provedor antes de uso contínuo.
