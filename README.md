# ROBÔ 4 EM 1

Projeto Android com quatro agentes e catálogo de 10 ideias de produtos. O aplicativo está sendo conectado a uma API na nuvem Cloudflare Worker que encaminha as mensagens para o Gemini API.

## API na nuvem
- Código do Worker: `src/index.js`
- Configuração: `wrangler.toml`
- Rota de saúde: `GET /health`
- Chat: `POST /api/chat` com `agent` (`criadora`, `vendedora`, `marketing`, `cerebro`) e `message`.
- Configure `GEMINI_API_KEY` como Secret no Cloudflare. Nunca coloque a chave no APK ou no GitHub.
- Modelo padrão: `gemini-3.5-flash-lite`; a disponibilidade e a cota dependem da conta Google AI Studio.

## Etapas que ainda dependem da conta do usuário
1. Criar/importar o Worker no Cloudflare e fazer deploy.
2. Inserir `GEMINI_API_KEY` como Secret no painel Cloudflare.
3. Informar a URL pública `workers.dev` para configurar o aplicativo Android.
4. Aplicar rate limiting/autenticação antes de distribuição pública.

## Android
O app usa HTTPS e chama o backend fora da thread principal. A URL do Worker ainda está como marcador temporário em `MainActivity.java`; a IA só funcionará depois de substituir esse marcador pela URL real publicada.

## Custos e segurança
A faixa gratuita do Cloudflare não garante uso gratuito da API de IA. A elegibilidade, limites e preços do Gemini dependem do projeto. Verifique o painel antes de uso contínuo. O endpoint não deve ser distribuído publicamente sem rate limiting e autenticação; CORS não é autenticação.
