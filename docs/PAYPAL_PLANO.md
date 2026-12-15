# Plano de integração PayPal — ROBÔ 4 EM 1

## Objetivo

Preparar pagamentos sem colocar credenciais PayPal no APK, no repositório ou no dispositivo do cliente. A confirmação de compra e a liberação de acesso devem acontecer no servidor.

## Decisão comercial pendente

Antes de implementar checkout, escolher um modelo:

- **Compra única:** o cliente paga uma vez e recebe acesso à versão/entrega definida. É mais simples de testar e administrar.
- **Assinatura:** o cliente paga periodicamente; o servidor precisa acompanhar ativações, renovações, cancelamentos, pagamentos recusados e expiração.
  
Não criar preços, planos, IDs de produto ou promessas de acesso até essa decisão ser aprovada.

## Arquitetura prevista

1. O aplicativo solicita ao Worker a criação de uma ordem ou assinatura.
2. O Worker usa credenciais privadas guardadas como Secrets no Cloudflare para falar com a API PayPal.
3. O cliente aprova o pagamento no fluxo oficial do PayPal.
4. O Worker consulta/captura a transação no servidor e valida o estado retornado pelo PayPal.
5. Um webhook do PayPal é validado criptograficamente no servidor; eventos repetidos são tratados de forma idempotente.
6. O servidor registra o direito de acesso do usuário/compra em armazenamento persistente.
7. O aplicativo consulta o estado do acesso ao abrir e antes de liberar recursos pagos.

## Regras obrigatórias de segurança

- Nunca incluir Client Secret, access token ou webhook secret no APK, no Git ou em mensagens.
- Não liberar acesso com base apenas em uma tela de sucesso, deep link ou resposta enviada pelo aplicativo.
- Conferir no servidor o estado final, moeda, valor esperado e identificador da ordem.
- Validar a assinatura/autenticidade dos webhooks com a API oficial do PayPal.
- Registrar IDs de eventos/transações processados para evitar duplicidade.
- Usar Sandbox para testes antes de ativar produção.
- Não armazenar dados completos de cartão.
- Definir política de reembolso, cancelamento, suporte e privacidade antes de vender.

## Dependências externas

- Conta PayPal Business habilitada para receber pagamentos no país e moeda escolhidos.
- Credenciais Sandbox e depois credenciais Live, guardadas como Secrets no Cloudflare.
- Webhook cadastrado no painel PayPal.
- Armazenamento persistente no servidor para pedidos, eventos e permissões (avaliar Cloudflare D1).
- Decisão sobre compra única ou assinatura, preço, moeda e regra de acesso.

## Critérios para considerar concluído

- Testes automatizados para ordem válida, pagamento pendente, pagamento recusado, valor/moeda divergentes, webhook inválido e evento duplicado.
- Compra e cancelamento testados em Sandbox.
- Confirmação de acesso feita pelo servidor, nunca por sinalização local do APK.
- Revisão final das rotas, logs e tratamento de dados antes de produção.

**Status:** base de persistência local de pedidos e eventos implementada e coberta por testes; checkout, integração PayPal, validação de webhooks e rotas públicas ainda não implementados. A rotina de conclusão/liberação existe como camada de persistência, mas não está ligada a um fluxo PayPal verificado. Aguardar a escolha do modelo comercial e a configuração privada da conta/credenciais.

## Base de dados preparada

Foi adicionada a migração inicial `migrations/0001_payments_and_entitlements.sql` para Cloudflare D1. Ela cria:

- `payment_orders`: pedidos, tipo de compra, valor em unidade mínima, moeda, estado e referências PayPal.
- `paypal_webhook_events`: IDs de eventos para idempotência e acompanhamento do processamento, sem guardar o payload completo nem dados desnecessários do comprador.
- `access_entitlements`: direitos de acesso vinculados a um pedido, com estado e período de validade.

A migração é apenas o esquema inicial. Ainda não existe binding D1 no Worker, não há endpoints de checkout/webhook e nenhum acesso é liberado por essa migração. Antes de produção, revisar retenção, identidade do comprador, regras de renovação/estorno e executar testes de migração em um banco de teste.

## Camada inicial de persistência

O módulo `src/payments/store.js` prepara operações parametrizadas para o binding D1:

- `claimWebhookEvent`: registra o ID do evento com `INSERT OR IGNORE`; retorna falso quando o ID já existe.
- `updateWebhookEventStatus`: permite somente estados conhecidos de processamento.
- `findOrderByPayPalId`: consulta um pedido por ID PayPal usando parâmetro SQL.

O módulo também inclui `createPendingOrder` e `attachPayPalOrderId`: o primeiro grava um pedido local em estado `created` com valores já definidos no servidor; o segundo associa o ID retornado pelo PayPal e muda o pedido para `pending`, sem liberar acesso. A função `completeVerifiedOneTimeOrder` aceita somente compra única e deve ser chamada exclusivamente após o Worker verificar a captura diretamente com o PayPal. Ela confere novamente ID da ordem, ID da captura, valor e moeda no SQL, conclui o pedido e cria a permissão de forma idempotente. `completeVerifiedOneTimeOrder` agora usa `D1 batch` para concluir pedido e criar permissão atomicamente. `revokeVerifiedOneTimeRefund` revoga o pedido e a permissão em um `D1 batch` após o Worker verificar o estorno diretamente com o PayPal. `findActiveEntitlement` consulta uma permissão ativa e respeita início e expiração; seu `buyerId` deve vir exclusivamente de autenticação validada no servidor. Essas são camadas de persistência: ainda não existe rota PayPal que faça essas verificações e as invoque. Assinaturas não são liberadas por essas funções. Os testes cobrem validação de valor/moeda/tipo e impedem associação repetida. O módulo não recebe payload bruto e não valida a assinatura PayPal. A rota de webhook deverá validar a autenticidade com o PayPal antes de chamar `claimWebhookEvent`. Ele ainda não está ligado a rotas públicas nem a um binding D1 no Worker.


## Estado da validação do esquema

A migração foi criada, mas ainda não há confirmação confiável de execução em SQLite nem em Cloudflare D1. A validação local e a aplicação remota permanecem pendentes; não marcar como testada até executar e registrar o resultado.


## Recepção inicial de webhooks

A rota `POST /api/paypal/webhook` foi adicionada. Ela:

1. Exige JSON e limita o corpo recebido.
2. Obtém OAuth no servidor usando `PAYPAL_CLIENT_ID` e `PAYPAL_CLIENT_SECRET`.
3. Envia cabeçalhos de transmissão e o evento recebido ao endpoint oficial de verificação do PayPal.
4. Recusa eventos cuja resposta não seja `SUCCESS`.
5. Registra o ID do evento no D1 somente depois da verificação, usando inserção idempotente.
6. Responde com `202` e sinaliza `processing: "pending"`; entrega duplicada é identificada.

**Limite atual importante:** a rota apenas verifica e registra a entrega. Ela ainda não consulta a captura/ordem no PayPal, não conclui pedidos e não libera/revoga permissões automaticamente. O processamento financeiro precisa buscar o recurso no PayPal, conferir estado, comprador, produto, valor e moeda contra o pedido local, e só então chamar as funções de persistência. O binding `PAYMENTS_DB` e os Secrets ainda precisam ser configurados no Cloudflare. Não cadastrar webhook de produção nem anunciar checkout pronto nesta fase.

Secrets/variáveis esperados no Worker:
- `PAYPAL_ENV`: `sandbox` ou `live`.
- `PAYPAL_CLIENT_ID` e `PAYPAL_CLIENT_SECRET`: credenciais do ambiente selecionado.
- `PAYPAL_WEBHOOK_ID`: ID do webhook cadastrado no mesmo ambiente.
- `PAYMENTS_DB`: binding para o banco D1.


## Verificação e conclusão inicial de compra única

A rota passou a tratar somente `PAYMENT.CAPTURE.COMPLETED` para compras únicas em USD:

- Consulta o ID da captura diretamente em `GET /v2/payments/captures/{id}` no ambiente PayPal selecionado.
- Exige que a captura retornada tenha o mesmo ID, estado `COMPLETED`, moeda USD e referência de ordem PayPal.
- Localiza o pedido pelo ID da ordem no D1.
- Confere valor em centavos e moeda contra o pedido local.
- Usa a operação transacional de D1 para concluir o pedido e criar a permissão.
- Confirma a gravação antes de responder como processado.

Outros tipos de evento (incluindo estornos e assinaturas) são marcados como ignorados; não alteram permissões. Eventos cuja execução falha são marcados como falha para permitir nova tentativa quando o PayPal repetir a entrega.

**Escopo deliberadamente limitado:** este fluxo não implementa checkout, criação de pedidos pelo aplicativo, autenticação de comprador, assinatura recorrente, estorno automático nem teste real Sandbox. A rota só libera a permissão para uma ordem já existente e associada no D1, com valor e moeda previamente definidos no servidor. A moeda aceita nesta etapa é USD, com duas casas decimais. Não ativar Live.


## Checkout inicial no Worker

A rota `POST /api/paypal/orders` foi adicionada para compra única em USD. Ela:

- Não aceita preço, moeda, valor ou `buyer_id` enviados pelo aplicativo.
- Usa `PAYMENT_PRODUCT_CODE`, `PAYMENT_AMOUNT_MINOR` e `PAYMENT_CURRENCY` definidos no servidor.
- Exige um `buyerToken` aleatório de 256 bits (64 caracteres hexadecimais); persiste somente o SHA-256 desse token como identidade anônima do comprador.
- Cria primeiro o pedido local no D1 e depois cria a ordem no PayPal Checkout.
- Envia o ID local como referência/custom ID e `PayPal-Request-Id` para ajudar na idempotência de criação.
- Só retorna o link `approve` se o PayPal o devolver em HTTPS no domínio oficial do ambiente selecionado.

### Configuração de Sandbox necessária

Worker vars:
- `PAYPAL_ENV=sandbox`
- `PAYMENT_PRODUCT_CODE`: código interno fixo do produto.
- `PAYMENT_AMOUNT_MINOR`: preço aprovado pelo responsável, em centavos de USD (inteiro positivo).
- `PAYMENT_CURRENCY=USD`
- `PAYPAL_RETURN_URL`: URL HTTPS de retorno controlada pelo projeto.
- `PAYPAL_CANCEL_URL`: URL HTTPS de cancelamento controlada pelo projeto.

Worker Secrets:
- `PAYPAL_CLIENT_ID`
- `PAYPAL_CLIENT_SECRET`

Continuam necessários `PAYPAL_WEBHOOK_ID` e binding D1 `PAYMENTS_DB` para confirmação via webhook. Não cadastrar Live nem criar preço sem aprovação explícita.

### Limites e segurança ainda pendentes

- O `buyerToken` é uma credencial anônima de posse, não uma conta verificada. O aplicativo deverá gerá-lo com fonte criptográfica segura e guardá-lo em armazenamento privado; nunca enviá-lo a logs, analytics ou suporte. Perda do token significa perda da identidade de acesso.
- Ainda não existe autenticação de conta, recuperação de identidade, endpoint de consulta de acesso, captura síncrona após retorno, cancelamento nem tela Android de checkout.
- A tela de retorno não pode conceder acesso. A confirmação confiável permanece no webhook verificado.
- É necessário implementar limite de frequência específico para criação de ordens, além do rate limit geral de IA.
- A configuração acima está documentada, mas não foi aplicada no Cloudflare. Nenhuma compra real/Sandbox foi executada nesta etapa.


A rota de criação de pedidos também exige `API_RATE_LIMITER` e `CF-Connecting-IP`; sem a proteção de borda configurada, responde `503`. Usa uma chave separada com prefixo `checkout:` no mesmo binding, para não misturar a contagem de checkout com a de chamadas de IA. O limite efetivo depende da configuração Cloudflare desse binding.


## Consulta de permissão de acesso

A rota `POST /api/paypal/access` foi adicionada:

- Recebe o token de comprador somente no cabeçalho `Authorization: Bearer ...`, nunca na URL.
- Calcula SHA-256 no servidor e consulta a permissão ativa no D1.
- Aceita apenas o código de produto configurado no servidor.
- Exige D1, IP Cloudflare e rate limiter; falha fechada se a proteção não estiver disponível.
- Responde somente se há acesso ativo, sem expor dados de pedido ou comprador.

O token continua sendo uma credencial anônima de posse. O Android ainda precisa gerar, persistir e enviar esse token com segurança; não existe recuperação de conta nesta arquitetura de convidado.


Falhas ocorridas antes da associação do ID PayPal agora encerram o pedido local em estado `failed`, mas somente se ele ainda estiver em `created` e sem ID PayPal. Pedidos pendentes ou concluídos nunca são alterados por essa rotina de limpeza.

## Estado consolidado atual — dezembro de 2026

Esta seção prevalece sobre descrições históricas anteriores deste documento. O Worker atualmente contém as três rotas: `POST /api/paypal/orders`, `POST /api/paypal/access` e `POST /api/paypal/webhook`. O checkout cria pedido com preço exclusivamente definido no servidor; a consulta de acesso usa token de posse anônimo; o webhook valida assinatura e consulta a captura no PayPal antes de liberar acesso para compra única em USD. Os testes automatizados dessas rotas e das operações de persistência foram executados no CI.

**Ainda não está pronto para receber pagamentos:** o aplicativo Android não chama as rotas PayPal; D1 e rate limiter ainda precisam ser criados/configurados na conta Cloudflare; variáveis e Secrets PayPal não foram configurados; não houve compra real de Sandbox nem teste ponta a ponta. O Worker está deliberadamente configurado para falhar fechado quando o rate limiter não existe.

**Limites do escopo:** compra única em USD; não há assinatura recorrente, estorno automático, conta de comprador verificada ou recuperação do token anônimo. Não ativar Live. O preço, código do produto, descrição comercial e políticas precisam de aprovação antes de configurar o servidor.
