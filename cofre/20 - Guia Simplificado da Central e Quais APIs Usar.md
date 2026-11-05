# 🧭 20 - Guia Simplificado da Central & Quais APIs Usar

Este guia responde de forma direta: **como usar a Central em 3 passos sem sair da tela** e **quais chaves de API realmente fazem diferença**.

---

## 1. Como usar a Central em 3 Passos Simples

### Passo 1 — Escolher ou Buscar Produto (Sem precisar de link)
- Na tabela **Fila de Produtos**, os itens com etiqueta `novo` já estão prontos para gerar vídeo.
- Se quiser buscar novos produtos campeões de venda sem ter nenhum link em mãos:
  1. Deixe selecionado **`🔥 Radar Virais (Sem Link · Scrapling/DailyVirals)`**.
  2. Clique em **`🔥 Buscar Virais / Extrair`**.

### Passo 2 — Gerar o Vídeo (2 Formas à sua escolha)
Você não precisa mais ficar caçando pastas no computador:

- **Forma A — 100% Dentro da Central (Sem abrir o site do Google Flow):**
  - Clique no botão laranja **`⚡ Gerar Vídeo Completo Aqui na Central (Sem Sair da Tela)`** (no topo) ou em **`⚡ 2B. Gerar Aqui na Central`** dentro do card do produto.
  - O sistema gera um vídeo vertical 9:16 com **3 cortes dinâmicos de câmera (Jump-Cut + Movimento Handheld + Loop Perfeito)**, aplica a **Voz Humana V2 / VoiceStudio** e queima as legendas limpas automaticamente.

- **Forma B — Usando o Google Flow (Veo 3.1) sem caçar pastas:**
  1. No card do produto, clique em **`📋 1. Copiar Prompt + Abrir Janela Flow Lateral`**. O Google Flow abrirá numa janela ao lado da Central e o prompt já estará no seu `Ctrl+V`.
  2. Gere o vídeo lá no Flow e clique no botão **Download** do navegador (que salva na sua pasta `Downloads`).
  3. Volte na Central e clique em **`📥 2A. Puxar Download do Flow & Montar`**. A Central busca automaticamente o último `.mp4` baixado na sua pasta `Downloads`, coloca no projeto, aplica a voz humana e monta o vídeo final!

### Passo 3 — Postar em 1 Clique pelo PC (ou Celular)
No **Monitor 9:16** (celularzinho à direita da tela):
- Clique em **`🖥️ 1A. Postar TikTok pelo PC`** ou **`🛍️ 1B. Postar Shopee pelo PC`**.
- O sistema já copia a legenda + hashtags para o seu `Ctrl+V`, abre a pasta com o `video_final.mp4` selecionado para você só arrastar, e abre o TikTok Studio / Shopee Afiliados no seu navegador!

---

## 2. Quais APIs são necessárias e o que muda em cada uma?

> **Resumo sincero:** Você **NÃO precisa pagar nem configurar nenhuma API** para usar a ferramenta. Tudo já funciona de graça.

| Chave no `.env` | É obrigatória? | Custo | O que muda quando você coloca? |
| :--- | :--- | :--- | :--- |
| **`GEMINI_API_KEY`** | ⭐ **Recomendada** (mas funciona sem) | **100% Grátis** em `aistudio.google.com/apikey` | A IA do Google enxerga a foto real do produto, cria roteiros inéditos muito mais persuasivos, libera a voz nativa expressiva **Gemini 2.5 Audio** e melhora os prompts do Veo 3.1. |
| **`WHATSAPP_NUMERO`** | ⚪ Opcional | Grátis | Só serve se você quiser enviar o vídeo/legenda para o seu celular pelo WhatsApp. Se você posta direto pelo PC, pode deixar vazio. |
| **`PASTA_SYNC_CELULAR`** | ⚪ Opcional | Grátis | Se colocar uma pasta do Google Drive ou OneDrive, todo vídeo pronto é copiado automaticamente para a nuvem do seu celular. |
| **`SHOPEE_APP_ID` / `SECRET`** | ⚪ Opcional | Grátis (para afiliados com API liberada) | Converte links normais da Shopee em links curtos `s.shopee.com.br` automaticamente. Sem ela, você marca o produto direto no Shopee Vídeo ou usa seu link normal. |
| **`BRIGHTDATA_API_KEY` / `APIFY_API_TOKEN`** | ⚪ Opcional | Possui tier grátis / pago | O **Radar Virais (`Scrapling`)** já vem ativo de graça sem chave. Só preencha se quiser varrer milhares de anúncios ao vivo do TikTok Creative Center. |
| **`TIKTOK_ACCESS_TOKEN`** | ⚪ Opcional | Grátis (exige app aprovado no TikTok Developers) | Envia o vídeo direto para a caixa de entrada do app TikTok via API corporativa. Para uso normal, use o botão **`🖥️ 1A. Postar TikTok pelo PC`**. |

---

## 3. Os 8 Motores Open-Source Gratuitos Integrados para Multiplicar seu Lucro

Integrado em `fabrica/agentes_virais.py` usando sua chave gratuita do Google (`gemini-3.6-flash` com fallback automático):

1. **`trendsmcp-ai/tiktok-trends-mcp` + `TrendsAgents/trend-analysis-agents`:** Calcula o **TrendScore (0–100)** de cada produto na sua fila para você focar nos itens com maior velocidade de venda e menor saturação.
2. **`mvanhorn/last30days-skill` (`/last30days`):** Analisa os gatilhos reais de compra que explodiram nos últimos 30 dias no Reddit, TikTok e Shorts.
3. **`gabogabucho/trendingcontent-agent` + `msitarzewski/agency-agents`:** Esquadrão de copywriters especialistas em UGC que criam 3 ganchos inéditos de 3 segundos focados em conversão imediata.
4. **`calesthio/openmontage`:** Diretor automático de montagem em 3 cortes rápidos (Jump-Cut 0–2.2s + Close-up Macro 2.2–5.0s + Retorno em Loop Perfeito 5.0–8.0s).
5. **`openclaw-easy/ViralMint`:** Calcula automaticamente sua **Comissão por Venda (R$)** e projeta seu **Lucro Estimado para 10k e 50k visualizações** diretamente na tabela da Central.
6. **`DeusData/codebase-memory-mcp`:** Grafo de Memória Persistente Local (`saida/memoria_agentes.json`) que lembra todos os ganchos e análises já feitos para nunca repetir textos saturados.

