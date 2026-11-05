# 21 - Tutorial Completo: Quem Gera o Vídeo na Central & Como Usar o Google Flow (Passo a Passo)

↩ [[00 - Início]] | Veja também: [[20 - Guia Simplificado da Central e Quais APIs Usar]]

Este guia responde às duas principais dúvidas de uso da **Central FabricaAfiliados (`http://127.0.0.1:8765`)**:
1. **O que é "Gerar o Vídeo na Central" e QUEM gera o vídeo em cada modo?**
2. **Como funciona o Google Flow (`labs.google/flow`) passo a passo do zero?**

---

## 🤔 Parte 1: Quem Gera o Vídeo? (Comparação dos 3 Motores da Central)

Na nossa Central existem **3 formas** de gerar o vídeo de um produto (sendo as **2 primeiras 100% gratuitas**):

| Botão na Central | Quem gera a imagem/movimento? | Quem gera a Voz em Português e as Legendas? | Como fica o vídeo final? | Tempo e Custo |
| :--- | :--- | :--- | :--- | :--- |
| **1. `⚡ Gerar Vídeo Aqui na Central`** *(Modo Local / Sem Flow)* | **O seu próprio PC** usando o motor **FFmpeg + OpenMontage** em cima da foto real do produto (`fotos/*.jpg`). | **A própria Central** (Voz Humana V2 Thalita / Aoede Gemini 3.8 / VoiceStudio + Legendas Karaokê `.ASS`). | Vídeo vertical 9:16 com **3 cortes dinâmicos de câmera** (Close rápido no detalhe → Movimento panorâmico → Zoom suave em loop) + Voz Humana + Legendas piscando palavra por palavra. | **~15 segundos** · **100% Grátis** (não precisa abrir nenhum site externo). |
| **2. `🎬 Google Flow (Veo 3.1)`** + **`📥 Puxar Download do Flow & Montar`** | **A Inteligência Artificial da Google (`Veo 3.1`)** dentro do site oficial `https://labs.google/flow`. | **A própria Central!** Quando você baixa o `.mp4` do Flow, a Central substitui o áudio em inglês pela **Voz Humana em Português** + **Legendas Karaokê `.ASS`** + **Gancho de 3s**. | Vídeo 100% em **movimento real gerado por IA** (ex: mãos humanas segurando a escova giratória, espuma saindo no azulejo, pessoa usando o produto de verdade). | **~1 minuto** · **Grátis** usando os créditos mensais do Google Flow. |
| **3. `🤖 API Veo Direto`** *(Opcional)* | **Google Cloud / Gemini API Paga** (chama o modelo `veo-3.1-generate-preview` via código sem abrir navegador). | **A própria Central** (ou áudio nativo do Veo). | Mesmo vídeo em movimento real do Veo 3.1, porém gerado 100% via servidor sem precisar clicar no site do Flow. | **Pago por segundo gerado** no Google Cloud (não recomendado no início). |

> [!TIP] Resumo Prático: Qual escolher?
> - Quer testar vários produtos rápido, sem sair da tela da Central e sem gastar nenhum crédito? Use **`⚡ Gerar Vídeo Aqui na Central`**.
> - Quer um vídeo ultra-realista com mãos humanas usando o produto em movimento real para um produto campeão? Use o **`🎬 Google Flow (Veo 3.1)`** seguindo o tutorial abaixo!

---

## 🎬 Parte 2: Tutorial Passo a Passo do Google Flow (Do Zero ao Vídeo Pronto)

Você nunca usou o Google Flow? Sem problema! Nós criamos a **Ponte Direta Sem Pastas** na Central para que você não precise procurar arquivos nem copiar e colar pastas manualmente.

### Passo 1 — Preparar o Pacote na Central
1. Abra o Painel Studio (`http://127.0.0.1:8765`).
2. Clique no botão **`🎬 Preparar Pacote Google Flow (Veo 3.1)`** (no topo da página).
3. A Central vai usar a sua chave gratuita do **Gemini 3.6 Flash** para criar o roteiro de vendas e o prompt cinematográfico em inglês, e mostrará o card do produto na seção **"🎥 Estúdio de Vídeo (Central Local & Google Flow)"**.

### Passo 2 — Copiar o Prompt e Abrir a Janela Lateral
1. Dentro do card do produto que apareceu, clique no botão laranja:
   **`📋 1. Copiar Prompt + Abrir Janela Flow Lateral`**
2. **O que acontece automaticamente quando você clica nesse botão:**
   - O prompt cinematográfico da Cena 1 já é copiado para o seu **`Ctrl + V`**;
   - Uma janela lateral se abre no site **`https://labs.google/flow`**;
   - O Windows Explorer abre a pastinha já com a **`foto_produto.jpg`** destacada na sua frente.

### Passo 3 — Lá dentro do site do Google Flow (`labs.google/flow`)
1. Faça login com a sua conta Google normal e clique no botão **`+ New Project`** (Novo Projeto).
2. Olhe para a caixa de comando na parte inferior da tela do Flow:
   - Onde está escrito *"Text to Video"*, clique e mude para **`Frames to Video`** (ou **`Ingredients to Video`**).
3. Clique no botão **`+` (Adicionar Imagem / First Frame)** e escolha a **`foto_produto.jpg`** da pasta que abriu no Passo 2.
   - *Por que isso é obrigatório?* Porque ao enviar a foto real do produto, a IA Veo 3.1 cria o vídeo com o produto **100% idêntico ao anúncio da Shopee/TikTok Shop**, garantindo aprovação no nosso **Verificador de Fidelidade Anti-Ban**!
4. Clique no botão de configurações da caixa de comando (ícone de proporção/engrenagem):
   - Escolha a proporção **`9:16 (Portrait / Vertical)`** (formato de celular TikTok/Shopee);
   - Escolha o modelo **`Veo 3.1 - Fast`** (gera mais rápido e economiza seus créditos gratuitos).
5. Clique na caixa de texto, aperte **`Ctrl + V`** para colar o prompt que a Central copiou, e clique na seta **Generate (Gerar)**.
6. Aguarde cerca de **40 segundos**. O Google Flow vai mostrar o vídeo em movimento real na tela!
7. Passe o mouse sobre o vídeo gerado lá no Flow e clique no botão **Download (⬇️)**.
   - *Nota:* Não precisa escolher pasta! Deixe ele baixar normalmente na sua pasta padrão **`Downloads`** do Windows.

### Passo 4 — De volta na Central: Puxar dos Downloads & Montar em 1 Clique!
1. Volte para a janela da nossa Central (`http://127.0.0.1:8765`).
2. Clique no botão verde **`📥 2A. Puxar Download do Flow & Montar`** (dentro do card do produto ou no topo da página).
3. **O que a Central faz sozinha nesse momento:**
   - Ela busca automaticamente o último arquivo `.mp4` que você acabou de baixar na sua pasta `Downloads` do Windows;
   - Copia o arquivo para dentro do projeto;
   - Grava a **Voz Humana em Português** (na voz que você escolheu: *Thalita V2*, *Aoede Gemini 3.8*, *Ava Copilot* ou *VoiceStudio Local*);
   - Queima as **Legendas Karaokê Amarelas (`.ASS`)** sincronizadas com a voz;
   - Adiciona a placa do **Gancho de 3 Segundos** e o selo **Conteúdo gerado por IA**;
   - Calcula o **Score de Fidelidade Visual Anti-Ban** e já carrega o vídeo finalizado com a **Legenda + Hashtags** no **Monitor 9:16** à direita!

---

## 📱 Parte 3: Como Postar o Vídeo Pronto (PC ou Celular)

Assim que o vídeo (seja do Modo Central ou do Modo Google Flow) aparecer tocando no **Monitor 9:16** à direita:
- **Para postar pelo próprio PC:**
  - Clique em **`🖥️ 1A. Postar TikTok (PC)`** ou **`🛍️ 1B. Postar Shopee (PC)`**.
  - A Central copia a legenda + hashtags para o seu `Ctrl+V`, abre o Windows Explorer já com o `video_final.mp4` selecionado e abre a página de upload do TikTok Studio / Shopee Afiliados. Basta arrastar o vídeo e apertar `Ctrl+V` na descrição!
- **Para postar pelo Celular (Sem Telegram):**
  - Clique em **`💬 2. Enviar p/ Meu WhatsApp / Celular`** ou acesse o endereço exibido em **`📱 Portal Celular Wi-Fi`** no navegador do seu celular para baixar o `.mp4` na galeria em 1 toque.

---

## 🧬 Parte 4: Como Clonar Vídeos Bombásticos + Gerar Vídeos com Rosto Humano UGC (`hypit-ai/hypit`)

Quando um produto precisa de **rosto humano (Creator UGC)** para passar confiança e converter mais no TikTok Shop e na Shopee Afiliados, use a barra **`🧬 HYPIT-AI VIRAL CLONER (SVML)`** dentro do Estúdio Google Flow:

1. **Cole o link de um vídeo bombástico** do TikTok ou Shopee (ou deixe o campo em branco para usar automaticamente a estrutura Top 1% Viral).
2. **Escolha o Estilo de Rosto Brasileiro (UGC):**
   - `👩🏽‍🦱 Rosto Influencer UGC (Selfie Falando + Produto na Mão)`
   - `😱 Reação Chocada nos 2s Iniciais (Rosto Surpreso + Teste Real)`
   - `🧔🏻‍♂️ Review Masculino Tech / Casa Prática (Rosto + Demonstração)`
   - `🤫 POV Segredo Revelado (Sussurro p/ Câmera + Close Produto)`
3. Clique em **`🧬 Clonar Vídeo Bombástico c/ Rosto`**.
4. **O que o motor `hypit_cloner.py` faz:**
   - Desconstrói o vídeo viral em **SVML (Short-form Video Markup Language)** com **Word-Level Anchoring** (ancorando os cortes de câmera do rosto para o produto em palavras-gatilho exatas da locução);
   - Cria o card `<produto>-hypit-rosto` já com o **Prompt Veo 3.1 de Rosto Humano Brasileiro + Produto Idêntico à `foto_produto.jpg`**;
   - Basta clicar em **`🤖 1A. Conectar Flow (API-Anything Automática)`** para gerar o vídeo com rosto no Google Flow!
