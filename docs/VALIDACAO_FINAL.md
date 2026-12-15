# Validação final — ROBÔ 4 EM 1

Este checklist é a fonte de verdade para o fechamento. Código existente, teste automatizado, configuração externa e validação em aparelho são estados diferentes; não marcar uma etapa como concluída sem evidência.

## 1. Código e integração Android
- [x] Interface Android com Início, Produto, Marketing, Vendas, Equipe e Projetos.
- [x] Tela Clientes com cadastro local de interessados, e-mail/telefone, produto de interesse, etapas do funil, compartilhamento e exclusão.
- [x] Exportação do CRM em CSV UTF-8 e atalho para preparar abordagem personalizada pela Vendedora; envio continua sob aprovação humana.
- [x] Busca local por nome, e-mail, telefone e interesse, com filtro por etapa do funil.
- [x] Fluxo dos quatro agentes, retomada, persistência local e biblioteca de projetos implementados.
- [x] Exportação PDF e textos, compartilhamento e revisão humana implementados.
- [x] Build Android de depuração aprovado no GitHub Actions (build #84, execução 49436872703).
- [ ] Integrar o Android aos endpoints PayPal `/api/paypal/orders` e `/api/paypal/access`.
- [ ] Gerar e armazenar token de comprador com SecureRandom em armazenamento privado; nunca registrar esse token.
- [ ] Abrir aprovação PayPal em navegador externo e consultar acesso novamente após retorno/retomada.
- [ ] Testar no aparelho Android físico: navegação, barras do sistema, fluxo de agentes, PDFs, compartilhamento, projetos e retomada.

## 2. Worker, Gemini e proteção
- [x] Worker contém `/health`, `/api/chat`, `/api/paypal/orders`, `/api/paypal/access` e `/api/paypal/webhook`.
- [x] API valida entrada, limita corpos, trata erros do provedor e mantém segredos fora do APK.
- [x] Rotas de checkout/acesso falham fechadas sem D1, rate limiter ou IP Cloudflare.
- [x] Testes automatizados do Worker e persistência D1/SQLite aprovados na execução #68 (49439975133).
- [ ] Publicar a versão atual do Worker na conta Cloudflare.
- [ ] Configurar o binding `API_RATE_LIMITER` em `wrangler.toml` e confirmar HTTP 429.
- [ ] Confirmar `GEMINI_API_KEY` como Secret e validar `/health` com `aiConfigured: true` e `rateLimitConfigured: true`.
- [ ] Testar os quatro agentes a partir do APK contra o Worker publicado.

## 3. Cloudflare D1
- [x] Migração `migrations/0001_payments_and_entitlements.sql` criada.
- [x] Migração e ciclo de vida de pagamento validados em SQLite no CI.
- [ ] Criar banco D1 na conta Cloudflare.
- [ ] Configurar binding `PAYMENTS_DB` e aplicar a migração remotamente.
- [ ] Verificar tabelas e índices no D1 remoto.

## 4. PayPal — somente compra única em USD nesta versão
- [x] Criação de ordem com preço e moeda definidos exclusivamente no servidor.
- [x] Verificação de assinatura do webhook com PayPal e processamento idempotente de captura concluída.
- [x] Liberação de permissão no D1 somente após consultar e validar a captura diretamente no PayPal.
- [x] Endpoint de consulta de permissão por token de posse anônimo.
- [ ] Definir e aprovar produto, preço em USD, descrição, política de reembolso e suporte.
- [ ] Configurar `PAYPAL_ENV=sandbox`, `PAYMENT_PRODUCT_CODE`, `PAYMENT_AMOUNT_MINOR`, `PAYMENT_CURRENCY=USD`, URLs HTTPS de retorno/cancelamento.
- [ ] Configurar Secrets `PAYPAL_CLIENT_ID`, `PAYPAL_CLIENT_SECRET` e `PAYPAL_WEBHOOK_ID` no Cloudflare.
- [ ] Cadastrar webhook Sandbox e confirmar entrega real.
- [ ] Executar compra, cancelamento e consulta de acesso em Sandbox.
- [ ] Não ativar Live até concluir a revisão de segurança, suporte, privacidade e reembolsos.

**Limites conhecidos:** o token atual é uma identidade anônima de posse, não uma conta verificada; perder o token significa perder a identidade de acesso. Assinaturas recorrentes e processamento automático de reembolsos não fazem parte desta versão.

## 5. APK de distribuição
- [x] Workflow de release assinado criado com validação de keystore, alias e senhas.
- [ ] Criar keystore próprio e guardar cópia segura fora do repositório.
- [ ] Configurar os GitHub Secrets exigidos pelo workflow de release.
- [ ] Executar release assinado e validar com `apksigner verify --verbose`.
- [ ] Instalar o APK assinado em aparelho físico e validar abertura e atualização.
- [ ] Conferir o SHA-256 do artefato e autorizar a entrega final.

## 6. Critério de encerramento
O projeto só será declarado final quando:
1. Os itens obrigatórios Android, Worker, D1 e PayPal Sandbox estiverem testados de ponta a ponta.
2. O APK de release estiver assinado e validado.
3. A instalação e os fluxos principais tiverem sido verificados em aparelho Android real.

Build de depuração não é APK final de distribuição. Testes automatizados não substituem configuração Cloudflare/PayPal nem testes no dispositivo.
