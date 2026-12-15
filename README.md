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
O Worker valida método, formato JSON, agente, tamanho da mensagem e limite de 12 KB no corpo. As respostas usam cabeçalhos básicos contra cache, MIME sniffing e envio de referência. O código também aceita o binding opcional `API_RATE_LIMITER`. O limite por IP é aplicado somente depois da validação do formato, do agente e da mensagem, evitando consumir cota com solicitações inválidas. Quando a cota é excedida, a API responde HTTP 429; se o binding estiver configurado mas falhar, a API bloqueia a solicitação com HTTP 503. Se o binding estiver ativo e o cabeçalho de IP da Cloudflare estiver ausente, a API também bloqueia a chamada com HTTP 503, sem usar uma chave compartilhada como `unknown`.

**Configuração ainda necessária no Cloudflare:** configurar o binding nativo `API_RATE_LIMITER` no `wrangler.toml`, usando `[[ratelimits]]`, `name = "API_RATE_LIMITER"`, um `namespace_id` numérico positivo e exclusivo da conta, e `simple.limit = 10` com `simple.period = 60` como ponto de partida. Escolha o identificador após conferir que não está em uso na conta; não copie um exemplo sem verificar. Consulte `docs/CONFIGURAR_RATE_LIMIT.md`. Depois, publicar o Worker e conferir em `/health` se `rateLimitConfigured` aparece como `true`. Esse limitador é aproximado e local por região Cloudflare; a chave por IP pode agrupar usuários atrás de NAT/redes móveis. CORS não substitui autenticação.

## Testes pendentes
- Publicar o Worker e confirmar `/health`.
- Testar individualmente os quatro agentes e a sequência completa.
- Testar criação, salvamento, retomada e exportação PDF no Android real.
- Fazer revisão final e só então gerar o APK de entrega.

## Custos
O aplicativo usa ferramentas gratuitas quando disponíveis, mas chamadas ao provedor Gemini podem estar sujeitas a cotas, limites e preços da conta. Conferir o painel do provedor antes de uso contínuo.


## Preparação do APK de distribuição assinado
Foi adicionado o fluxo manual `.github/workflows/android-release.yml`. Ele só gera um APK de release depois que os quatro segredos abaixo forem configurados em **Settings → Secrets and variables → Actions**:
- `ANDROID_KEYSTORE_BASE64`: arquivo keystore Android codificado em Base64.
- `ANDROID_KEYSTORE_PASSWORD`: senha do keystore.
- `ANDROID_KEY_ALIAS`: alias da chave.
- `ANDROID_KEY_PASSWORD`: senha da chave.

A chave privada deve ser criada e guardada pelo responsável, com cópia de segurança segura. Nunca enviar o keystore ou senhas ao repositório. O fluxo usa um arquivo temporário no runner e tenta removê-lo ao final. Para executar, abrir **Actions → Release assinado ROBÔ 4 EM 1 → Run workflow**. Sem os segredos, o fluxo interrompe a execução intencionalmente. O APK assinado ainda exige instalação e teste em aparelho real antes da distribuição.
