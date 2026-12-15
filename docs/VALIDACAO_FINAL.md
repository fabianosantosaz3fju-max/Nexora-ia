# Validação final — ROBÔ 4 EM 1

Este checklist separa validações automatizadas de verificações que exigem acesso às contas e a um aparelho Android real. Não marcar uma etapa como concluída apenas porque o código foi enviado ao GitHub.

## 1. Compilação Android
- [x] Build de depuração concluído com sucesso no GitHub Actions (build #83).
- [ ] Baixar o artefato de depuração somente para testes internos.
- [ ] Instalar em aparelho Android físico e confirmar abertura, navegação e ausência de encerramentos inesperados.
- [ ] Verificar área segura: barra de status, recortes de tela e navegação inferior.

## 2. Fluxos do aplicativo
- [ ] Criar projeto novo e executar cada agente individualmente.
- [ ] Executar o fluxo completo das quatro IAs.
- [ ] Confirmar que Marketing e Vendas ficam associados ao projeto correto.
- [ ] Fechar e reabrir o aplicativo; confirmar restauração do projeto e dos resultados.
- [ ] Interromper um fluxo em andamento e testar a retomada sem duplicar etapas.
- [ ] Testar falha de rede, resposta vazia, limite do provedor e nova tentativa.
- [ ] Exportar PDF curto e longo; conferir páginas, títulos, sumário e conteúdo.
- [ ] Compartilhar PDF e textos em outro aplicativo.
- [ ] Excluir projeto e confirmar que ele deixa de aparecer na biblioteca.

## 3. API Cloudflare e Gemini
- [ ] Publicar manualmente a versão atual de `src/index.js` no Worker `robo-4-em-1-api`.
- [ ] Manter `GEMINI_API_KEY` somente como Secret no Cloudflare.
- [ ] Configurar o binding nativo `API_RATE_LIMITER` em `wrangler.toml`, seguindo `docs/CONFIGURAR_RATE_LIMIT.md`; escolher namespace ID exclusivo e testar HTTP 429.
- [ ] Consultar `/health` e confirmar `ok: true`, `aiConfigured: true` e `rateLimitConfigured: true`.
- [ ] Testar os quatro agentes pelo aplicativo, não apenas pelo endpoint de saúde.
- [ ] Confirmar resposta HTTP 429 ao exceder a política de limite.
- [ ] Revisar exposição pública, abuso e custos antes de divulgar o endpoint.

## 4. Pagamentos PayPal
- [ ] Definir o que será vendido: compra única, assinatura ou ambos.
- [ ] Confirmar conta PayPal Business e país/moeda de recebimento.
- [ ] Definir preço, descrição, política de reembolso e suporte.
- [ ] Implementar confirmação de pagamento validada no servidor; nunca confiar apenas no retorno visual do aplicativo.
- [ ] Testar compra e cancelamento em ambiente Sandbox antes de ativar produção.

## 5. Distribuição
- [ ] Definir nome do responsável pelo app e dados de suporte/privacidade.
- [ ] Criar e guardar com segurança a chave de assinatura Android (keystore) e configurar os segredos no GitHub, seguindo `docs/ASSINATURA_ANDROID.md`.
- [ ] Gerar APK/AAB de release assinado; o APK de depuração não é artefato de distribuição.
- [ ] Confirmar que `apksigner verify --verbose` aprova o APK antes de disponibilizá-lo.
- [ ] Conferir o arquivo `app-release.apk.sha256` para validar a integridade do APK baixado.
- [ ] Confirmar que o fluxo de release valida o keystore, o alias e a senha da chave privada antes de compilar.
- [ ] Testar instalação e atualização da versão assinada.
- [ ] Fazer revisão final e autorizar a entrega.

## 6. Banco de dados e persistência
- [x] Esquema inicial D1 para pedidos, eventos PayPal e permissões criado em `migrations/0001_payments_and_entitlements.sql`.
- [x] Migração executada em SQLite temporário no CI; tabelas, índices, reaplicação e restrições básicas validadas (execução #29).
- [ ] Criar banco D1 de teste, aplicar e validar a migração; configurar binding no Worker somente após revisão. Seguir `docs/CONFIGURAR_D1.md`.
- [ ] Implementar e testar endpoints PayPal, validação de webhooks e consulta de permissões; o esquema sozinho não habilita pagamentos.

## Validações automatizadas já realizadas
- [x] Build Android de depuração #83 aprovado no GitHub Actions (execução `49433185956`).
- [x] Execuções de teste da API #14 a #22 aprovadas no GitHub Actions; execução #22 (`49433480434`) validou bloqueio seguro quando falta IP ou o rate limiter falha.
- [x] Testes da camada de persistência PayPal aprovados na execução #24 (`49434101452`); a execução #23 foi cancelada pela concorrência.
- [x] Teste de bloqueio: IP acima do limite recebe HTTP 429 antes de qualquer chamada ao Gemini.
- [x] Testes confirmam que `/health`, preflight CORS e solicitações inválidas não consomem cota por IP.
- [x] Testes confirmam que a API bloqueia com HTTP 503 se o IP não estiver disponível com rate limit ativo ou se o rate limiter falhar, sem chamar o Gemini.
- [x] Fluxo de release assinado criado com validação de segredos, keystore, alias e senha da chave privada antes da compilação.
- [x] Workflows com permissões mínimas de leitura, limites de tempo e controle de concorrência.
- [x] Checkout dos workflows com `persist-credentials: false` para evitar credenciais Git persistentes no runner.
- [x] Build Android #83 concluído integralmente com sucesso no GitHub Actions (execução `49433185956`).
- [x] Execução #29 (`49436521247`) aprovou os testes da API e a validação automatizada da migração D1 em SQLite.

## Estado atual conhecido
- Guia de configuração Cloudflare D1 criado em `docs/CONFIGURAR_D1.md`; banco/binding/migração remota ainda exigem execução na conta Cloudflare.
- O repositório contém o código Android e o Worker.
- A migração tem validação local automatizada; isso não substitui a aplicação no Cloudflare D1.
- A publicação atual do Worker, o binding de limite, testes em aparelho físico, conta/fluxo PayPal e assinatura de release exigem ações externas e não são confirmados por um commit.
