# 24 · Capas 9:16 de Alto CTR & Trilha Sonora Viral com Auto-Ducking

Esta nota documenta as duas maiores melhorias de conversão e retenção implementadas na **Fábrica de Afiliados**:
1. **Gerador Automático de Capa / Thumbnail 9:16 de Alto CTR**
2. **Trilha Sonora Viral de Fundo com Áudio Ducking Nativo (FFmpeg)**

---

## 🎯 1. Por que Capa 9:16 e Áudio Ducking mudam o jogo?

### O Problema Anterior:
- Vídeos curtos no TikTok e Shopee sem capa dedicada exibem o primeiro frame aleatório (muitas vezes borrado ou sem contexto).
- Vídeos apenas com locução soavam secos e frios; vídeos com música alta competiam com a voz e causavam perda de retenção nos primeiros 3 segundos.

### A Solução Implementada (100% Gratuita e Local):
- **Capas 9:16 de Alto CTR (1080x1920)** geradas com Pillow, respeitando as **Safe Zones do TikTok** (espaço limpo no topo, centro livre com foto do produto recortada/destacada e badge de preço chamativo).
- **Trilha Sonora com Auto-Ducking (FFmpeg nativo)**: quando a voz humana fala, a música baixa suavemente para 10-15%; quando há pausas na fala, a música sobe automaticamente para manter a dopamina do espectador.

---

## 🎨 2. Gerador de Capas 9:16 (`fabrica/capas.py`)

### Características Técnicas:
- **Resolução Nativa**: `1080 x 1920 px` (formato vertical 9:16).
- **Safe Zones TikTok/Reels/Shorts**:
  - Topo (0-220px): reservado para a headline de curiosidade/urgência.
  - Centro (250-1350px): destaque da foto do produto em cartão moderno com sombra e borda iluminada.
  - Rodapé (1400-1820px): badge de preço dinâmico e chamada de ação clara (*"CORRE PRO CARRINHO"*).
- **Estilos de Headline Disponíveis**:
  - `curiosidade`: *"PARE DE COMPRAR ERRADO"*
  - `urgencia`: *"PRODUTO QUASE ESGOTADO NO BRASIL"*
  - `prova_social`: *"98% DAS PESSOAS NÃO CONHECEM"*
  - `transformacao`: *"A MELHOR COMPRA QUE FIZ ESSE ANO"*
- **Thumbnail Leve**: gera simultaneamente `capa_thumb.jpg` (360x640) para carregamento instantâneo no navegador.

### Integração no Estúdio e Publicador:
- No **Monitor 9:16**, basta clicar na aba **[ 🖼️ Capa / Thumbnail 9:16 ]** para visualizar a capa em tempo real.
- Botão **"🎨 Regerar Capa"** permite trocar o estilo da headline com 1 clique sem precisar re-renderizar o vídeo.
- Na hora de postar no TikTok Studio ou Shopee Afiliados, a capa é copiada automaticamente para `Downloads/00_CAPA_9x16_[id].png` para seleção direta no painel de postagem.

---

## 🎵 3. Trilhas Sonoras com Auto-Ducking (`fabrica/trilhas.py` & `fabrica/edicao.py`)

### Trilhas Sintetizadas Royalty-Free Inclusas:
1. `01_ritmo_curiosidade_uptempo`: BPM acelerado, ideal para ganchos fortes e produtos utilitários rápidos.
2. `02_lofi_suave_comercial`: batida lofi chill com sintetizador suave, perfeita para produtos de casa e organização.
3. `03_lifehack_dinamico`: percussão vibrante e marcante para transformações "antes vs depois".
4. `sem_musica`: opção para manter apenas a voz pura quando desejado.

### Como funciona o Sidechain Compress no FFmpeg:
A montagem no `fabrica/edicao.py` aplica o filtro:
```bash
[bgm][voz] sidechaincompress=threshold=0.06:ratio=7:attack=35:release=280 [bgm_ducked]
[voz][bgm_ducked] amix=inputs=2:duration=first:dropout_transition=2 [aout]
```
- **Ataque rápido (35ms)**: a música abaixa instantaneamente na primeira sílaba pronunciada.
- **Liberação suave (280ms)**: a música sobe organicamente assim que o locutor respira ou termina a frase.
- **Loop Infinito (`aloop=loop=-1`)**: garante que vídeos longos nunca fiquem sem música.

---

## 🛡️ 4. Correção Google Flow CSP (Trusted Types)

O Google Flow adota `require-trusted-types-for 'script'`. O script `fabrica/flow_api_anything.py` foi atualizado para criar e registrar uma política segura via `window.trustedTypes.createPolicy('fabricaPolicy', ...)` com fallback resiliente para `textContent`. O HUD do robô injetor agora funciona sem qualquer bloqueio no Chrome.

---

## 🚀 5. Como Usar no Estúdio (`http://127.0.0.1:8765`)

1. Selecione a **Trilha Sonora** de sua preferência no seletor do Estúdio (ex: *01 Ritmo Curiosidade Uptempo*).
2. Escolha o **Estilo da Capa** (ex: *Curiosidade*, *Urgência*, *Prova Social*).
3. Ao finalizar a montagem (automática via Flow Watcher ou montagem manual):
   - O vídeo final já terá o áudio ducking aplicado perfeitamente.
   - A capa 9:16 de alto CTR estará disponível na aba **[ 🖼️ Capa ]** do Monitor para preview e download.
