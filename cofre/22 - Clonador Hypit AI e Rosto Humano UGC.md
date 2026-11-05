# 22 - Clonador Hypit AI e Vídeos com Rosto Humano UGC (hypit-ai/hypit)

↩ [[00 - Início]] | Veja também: [[21 - Tutorial Completo (Quem Gera o Video e Passo a Passo Google Flow)]]

Este documento descreve a integração da arquitetura do repositório open-source **`hypit-ai/hypit`** à **Fábrica de Afiliados**.

---

## 🎯 O que é o Hypit AI Cloner?

O `hypit-ai/hypit` introduziu o conceito de **SVML (Short-form Video Markup Language)** com **Word-Level Anchoring** (ancoragem por palavra-chave). Em vídeos virais do TikTok e Shopee Vídeo, a retenção explode quando:

1. **Os cortes de câmera não acontecem em tempos aleatórios**, mas sim **exatamente na sílaba tônica ou palavra de impacto da locução** (ex: cortar do rosto surpreso para o close do produto na palavra *"funciona"* ou *"murcho"*).
2. **Existe um Rosto Humano (Creator UGC)** nos primeiros 1.5s a 2.5s segurando o produto, falando em português natural e quebrando o padrão de "anúncio corporativo".

---

## 🧬 Como Funciona na Central (`fabrica/hypit_cloner.py`)

No topo da seção **🎥 Estúdio de Vídeo**, na barra **`🧬 HYPIT-AI VIRAL CLONER (SVML)`**:

1. **Cole a URL do Vídeo Viral (ou deixe vazio):**
   - Se colar link do TikTok: puxa título, autor e capa via **TikTok oEmbed API oficial** (`https://www.tiktok.com/oembed`) ou **Scrapling**.
   - Se deixar em branco: usa o formato psicologicamente vencedor do Top 1% Viral do TikTok Shop Brasil.
2. **Escolha o Estilo de Rosto Humano Brasileiro (Creator UGC):**
   - `👩🏽‍🦱 Rosto Influencer UGC (Selfie Falando + Produto na Mão)`: jovem brasileira em iluminação natural, ângulo selfie iPhone 15 Pro, casual e autêntica.
   - `😱 Reação Chocada nos 2s Iniciais (Rosto Surpreso + Teste Real)`: choque inicial seguido de demonstração visual instantânea da dor sendo resolvida.
   - `🧔🏻‍♂️ Review Masculino Tech / Casa Prática (Rosto + Demonstração)`: tom confiante, demonstrando detalhes de acabamento e potência.
   - `🤫 POV Segredo Revelado (Sussurro p/ Câmera + Close Produto)`: aproximação de segredo íntimo para alta curiosidade.
3. **Desconstrução via Gemini 3.6 Flash:**
   - Cria o workflow SVML com as **`word_anchors`** (palavras-gatilho e ações de câmera correspondentes).
   - Gera os prompts Veo 3.1 combinando a fisionomia do creator com a **`foto_produto.jpg`** original.
   - Salva o pacote completo em `saida/flow/<produto>-hypit-rosto/`.

---

## 🚀 Como Executar o Pacote Gerado

Ao criar o card do pacote com a tag `🧬 Hypit Rosto UGC`:
- **Opção A (Google Flow com Rosto em Movimento):** Clique em `🤖 1A. Conectar Flow (API-Anything)` ou `📋 1B. Copiar + Janela Flow`. O prompt com lip-sync e instruções faciais já vai para o seu Ctrl+V e a janela do Flow se abre.
- **Opção B (Central Local):** Clique em `⚡ 2B. Gerar Aqui na Central` para montar com FFmpeg + OpenMontage + Voz Humana V2 em 15 segundos.
