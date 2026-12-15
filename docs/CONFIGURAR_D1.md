# Configuração do Cloudflare D1 — ROBÔ 4 EM 1

Este guia prepara o banco sem inventar IDs nem colocar credenciais no repositório. A configuração é manual na conta Cloudflare do responsável. Consulte a documentação atual: https://developers.cloudflare.com/d1/cli-commands/ e https://developers.cloudflare.com/d1/reference/migrations/.

## 1. Criar o banco

No terminal, na raiz do repositório:

```bash
npx wrangler d1 create robo4em1-db
```

Guarde o `database_id` retornado. Não publique esse valor em mensagens; ele é um identificador de configuração, não uma senha.

## 2. Adicionar o binding ao wrangler.toml

Acrescente ao arquivo existente, substituindo o marcador pelo ID retornado:

```toml
[[d1_databases]]
binding = "PAYMENTS_DB"
database_name = "robo4em1-db"
database_id = "COLE_AQUI_O_DATABASE_ID_REAL"
migrations_dir = "migrations"
```

Não crie outro bloco com o mesmo binding. O código atual ainda não usa esse binding em rotas públicas.

## 3. Aplicar a migração no banco remoto

```bash
npx wrangler d1 migrations apply robo4em1-db --remote
```

Leia a confirmação do Wrangler e confira as tabelas:

```bash
npx wrangler d1 execute robo4em1-db --remote --command "SELECT name FROM sqlite_master WHERE type='table' ORDER BY name;"
```

Resultado esperado: `payment_orders`, `paypal_webhook_events`, `access_entitlements` (além de tabelas internas do D1, se exibidas).

## 4. Publicação

Somente depois de revisar o diff do `wrangler.toml` e confirmar o banco correto:

```bash
npx wrangler deploy
```

A publicação do Worker não ativa pagamentos: ainda faltam rotas PayPal, validação oficial da assinatura dos webhooks, regras de acesso e testes Sandbox.

## Segurança e limites

- Nunca salve Client Secret, access token ou chave Gemini no `wrangler.toml`, APK ou Git.
- `GEMINI_API_KEY` permanece como Secret no painel Cloudflare.
- Não habilite checkout de produção antes de validar webhooks, valores, moeda, identidade do comprador e idempotência.
- A camada `src/payments/store.js` é utilitária e ainda não está conectada a rotas.
- Execute primeiro em banco de teste; não rode migrações em banco de produção sem backup/revisão.

## Estado

Este documento descreve os passos. A criação do banco, o binding e a aplicação da migração só podem ser marcados como concluídos após execução na conta Cloudflare e confirmação do resultado.
