# 🔥 19 - Radar Virais (Scrapling, TheDailyVirals, Bright Data, Apify), Vozes Humanas e Postagem pelo PC

↩ [[00 - Início]] · [[15 - Escudo Anti-Ban Reddit e Painel Studio]] · [[18 - Guia de Automações (Do Zero ao Piloto Automático)]]

Este guia explica as novas ferramentas integradas para você **não precisar caçar links manualmente**, ter **vozes com timbre humano real**, **garantir 100% de fidelidade visual ao produto (anti-ban)** e **postar direto pelo PC**.

---

## 🎙️ 1. Laboratório de Vozes Ultra-Humanas (`fabrica/locucao.py`)

O sistema agora possui **3 camadas de voz** + **Cadeia de Masterização Acústica FFmpeg** (que aquece os graves médios em `215Hz`, aplica *de-esser* em `6.5kHz` para tirar o chiado metálico de robô e aplica compressão dinâmica estilo microfone de iPhone):

1. **[VoiceStudio Local (`debpalash/VoiceStudio`)](https://github.com/debpalash/voicestudio) — `http://127.0.0.1:3900`**:
   - Alternativa open-source gratuita ao ElevenLabs com **Clonagem de Voz** e **OmniVoice** rodando no seu PC.
   - Para instalar: clique em **`⬇️ Instalar VoiceStudio Local`** no topo do Painel Studio (ou dê duplo clique em `INSTALAR_VOICESTUDIO.bat`).
2. **Gemini 2.5 Native Audio TTS (`gemini-2.5-flash-preview-tts`)**:
   - Quando sua `GEMINI_API_KEY` está preenchida no `.env`, gera fala humana com respiração e entonação real (voz `Aoede`).
3. **Vozes Conversacionais Multilingual V2 + Humanizador de Texto Falado**:
   - Substituímos a antiga voz robótica (`FranciscaNeural`) pelas novas vozes conversacionais **Multilingual V2 / Copilot**:
     - `thalita_ugc` (**Thalita Conversacional V2** — PT-BR Jovem UGC)
     - `ava_copilot` (**Ava Copilot** — Feminina Expressiva Quente)
     - `emma_casual` (**Emma Casual** — Feminina Dinâmica)
     - `andrew_review` (**Andrew Copilot** — Masculina Confiante Review Tech)
   - O **Humanizador de Texto (`humanizar_texto_fala`)** converte preços (`R$ 29,90` → *"vinte e nove e noventa"*), siglas (`USB` → *"u ésse bê"*) e pontuação para fala fluida.
   - **Teste no Painel:** escolha a voz no seletor do topo e clique em **`🔊 Ouvir & Ativar Voz`**!

---

## 🔥 2. Radar de Produtos Virais Sem Precisar Colar Link (`fabrica/radar_virais.py`)

Quando você não quiser procurar links manualmente, o módulo `fabrica/radar_virais.py` descobre os produtos mais quentes do momento combinando:

1. **[Scrapling (`D4Vinci/Scrapling`)](https://github.com/D4Vinci/Scrapling)**:
   - Framework Python adaptativo para extrair metadados de páginas públicas e anúncios.
   - O TheDailyVirals atual entrega a lista por JavaScript e pode não expor produtos no HTML; nesse caso a Central registra a fonte como indisponível e consulta outras fontes, sem fingir que o catálogo local é uma tendência nova.
2. **Bright Data TikTok Shop Scraper (`gd_l1villgoiiidt09ci`)**:
   - Basta preencher `BRIGHTDATA_API_TOKEN=` no `.env` para puxar automaticamente os produtos campeões de vendas do dataset `gd_l1villgoiiidt09ci`.
3. **Apify TikTok Shop & Trends Scraper**:
   - Basta preencher `APIFY_API_TOKEN=` no `.env` para acionar os Actors de tendências do TikTok Shop.
4. **Catálogo Radar TheDailyVirals / Shopee Brasil (Zero Configuração)**:
   - Funciona imediatamente sem nenhuma chave paga, usando candidatos locais e Google Trends para descoberta inicial. Esses candidatos devem ser validados na Shopee antes de gerar o vídeo.

### Como usar:
- **No Painel Studio:** na barra do Minerador, deixe selecionado **`🔥 Radar Virais (Sem Link · Scrapling/DailyVirals)`** e clique em **`🔥 Buscar Virais / Extrair`**.
- **Pelo Terminal:**
  ```powershell
  python minerar.py --radar cozinha -n 3
  ```

---

## 🛡️ 3. Verificador Anti-Ban de Fidelidade Visual (`fabrica/verificador.py`)

Para evitar que o TikTok Shop ou a Shopee Vídeo bloqueiem seu vídeo por *"Produto diferente do anúncio"*:
- O módulo `fabrica/verificador.py` valida a foto de referência (`foto_produto.jpg`), trava o prompt do **Google Flow (Veo 3.1)** com fidelidade visual 1:1 e compara os quadros renderizados do vídeo contra o histograma e estrutura da foto real do produto.
- No Painel Studio, acima do vídeo selecionado, aparece o selo **`✅ FIDELIDADE 96% · SEGURO ANTI-BAN`**.

---

## 🖥️ 4. Postar no TikTok Shop e Shopee Afiliados Direto pelo PC (Sem Celular)

Se você já está logado no TikTok e na Shopee pelo navegador do seu computador, não precisa enviar nada para o celular:

1. **`🖥️ 1A. Postar TikTok pelo PC`**:
   - Copia a legenda + hashtags para o seu `Ctrl+V`.
   - Abre o Windows Explorer já com o arquivo `video_final.mp4` selecionado.
   - Abre o **TikTok Studio Web (`tiktok.com/tiktokstudio/upload`)** no seu navegador — basta arrastar o vídeo, dar `Ctrl+V` na legenda, marcar *"Conteúdo gerado por IA"* e publicar/agendar!
2. **`🛍️ 1B. Postar Shopee pelo PC`**:
   - Copia a legenda para o seu `Ctrl+V` e destaca o `video_final.mp4` na pasta.
   - Abre a **Central Shopee Afiliados no PC (`affiliate.shopee.com.br/offer/product_offer`)** já pesquisando o produto do vídeo para você gerar seu link com comissão máxima e postar direto pelo PC!
