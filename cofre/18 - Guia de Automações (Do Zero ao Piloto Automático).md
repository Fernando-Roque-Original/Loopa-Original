# ⚙️ 18 - Guia de Automações (Do Zero ao Piloto Automático)

↩ [[00 - Início]] · [[14 - Piloto Automático Completo]] · [[17 - Guia WhatsApp e Celular (Sem Telegram)]]

Este guia reúne **todas as automações** construídas na **Fábrica de Afiliados** para você produzir vídeos virais de afiliado sem trabalho braçal e sem risco de banimento no TikTok.

---

## 🗺️ Mapa das 5 Automações do Sistema

| Etapa | O que antes era manual | Como a Fábrica automatiza agora | Comando / Botão |
|---|---|---|---|
| **1. Achar Produtos** | Procurar produtos, baixar foto sem marca d'água, inventar gancho | **Auto-Miner (`minerar.py`)**: extrai título, foto HD, preço e usa o Gemini para descobrir a dor principal e os benefícios | `0_minerar_produtos.bat` ou barra **Extrair & Cadastrar** no Painel |
| **2. Criar Roteiro Viral** | Escrever fala, gancho de 3s e legenda com hashtags | **Gerador de Roteiro (`roteiro.py`)**: cria ganchos das 5 fórmulas do `r/TikTokshop` ou roteiros de **Loop Perfeito de 8s** (final emenda com o começo) | Automático em todos os modos |
| **3. Locução + Vídeo + Legendas** | Gravar voz, editar no CapCut, legendar palavra por palavra | **Modo Zero Créditos (`--zero-creditos`)**: gera voz neural PT-BR (`pt-BR-FranciscaNeural` em `+12%`), aplica efeito *Ken Burns* na foto e queima legendas Karaoke `.ASS` estilo Hormozi | `4_video_zero_creditos.bat` ou botão **🎙️ Gerar Vídeo Zero Créditos** |
| **4. Enviar pro Celular / PC** | Passar cabo USB, mandar por e-mail, digitar legenda no celular | **Ponte WhatsApp + Portal Celular Wi-Fi (`/celular`) + Pasta Sync (Drive/OneDrive)** + Assistente TikTok Studio | `3_publicar_seguro.bat` ou botão **💬 Enviar para Meu WhatsApp** |
| **5. Rodar Todo Dia Sozinho** | Lembrar de produzir todo dia | **Piloto Automático (`automatico.py`) + Agendador do Windows (`agendar_tarefa.ps1`)** | `RODAR_TUDO_AUTOMATICO.bat` |

---

## 🔥 Fluxo Automático 1: 100% Grátis e Automático no PC (Modo Zero Créditos)

Ideal para produzir vídeos **todos os dias em 10 segundos**, sem gastar créditos do Google Flow e sem pagar API do Veo.

### O que ele faz sozinho:
1. Pega a foto do produto na planilha (ou minera um produto novo se a fila estiver vazia).
2. Cria o roteiro com gancho de curiosidade nos 3 primeiros segundos.
3. Gera a narração em português brasileiro natural (`Edge-TTS`) em velocidade dinâmica (`+12%`).
4. Aplica movimento suave de câmera (*Ken Burns* `zoompan` 9:16 em 1080x1920) sobre a foto do produto.
5. Queima as **legendas dinâmicas Karaoke (`.ASS`)** no centro da tela + tarjeta de gancho + selo de transparência e limpa metadados (`-map_metadata -1`).
6. Copia o vídeo finalizado para a sua `PASTA_SYNC_CELULAR` (Google Drive / OneDrive) e avisa no seu WhatsApp.

### Como rodar:
- **Pelo Painel Studio:** clique no botão laranja **`🎙️ Gerar Vídeo Zero Créditos (Voz Neural + Karaoke)`**.
- **Por duplo clique:** clique em `4_video_zero_creditos.bat`.
- **Pelo terminal (Piloto Automático + Loop 8s):**
  ```powershell
  python automatico.py --zero-creditos --loop --limite 2
  ```

---

## 🎬 Fluxo Automático 2: Vídeos Cinematográficos com Google Flow (Assinatura AI Pro)

Quando você quiser cenas geradas por IA de vídeo (Veo 3.1 no Google Flow usando os 1.000 créditos mensais da assinatura):

1. Clique em **`🎬 Preparar Pacote Google Flow`** no Painel (ou `1_gerar_prompts_flow.bat`).
2. Clique em **`▶ Iniciar fila Flow`**. A Central cria uma sessão persistente e destaca a cena atual.
3. No [Google Flow](https://labs.google/flow), abra a extensão e clique em **`Injetar & Gerar Auto`**. Baixe cada cena; a Central valida o arquivo e avança automaticamente.
4. A montagem começa ao final. O botão **`📥 Puxar Download do Flow & Montar`** e a pasta `COLOQUE_OS_CLIPES_AQUI` permanecem como fallback manual.
   - **Automação Inteligente:** se algum clipe baixado do Flow vier mudo, a Fábrica detecta automaticamente e injeta a locução neural PT-BR + legendas Karaoke `.ASS`!

---

## ⏰ Fluxo Automático 3: Agendar para Rodar Todo Dia às 06:00 da Manhã no Windows

Você pode deixar o Windows executar a mineração + criação de vídeos todos os dias de manhã sem você precisar abrir nada:

1. Abra o PowerShell na pasta do projeto e rode:
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\agendar_tarefa.ps1
   ```
2. Isso cria a tarefa `FabricaAfiliados_PilotoAutomatico` no **Agendador de Tarefas do Windows** (`taskschd.msc`) para rodar diariamente às **06:00** no modo local seguro, com limite padrão de um vídeo.
3. Quando você acordar, os vídeos do dia já estarão prontos na pasta `saida/`, sincronizados no seu Google Drive/OneDrive (`PASTA_SYNC_CELULAR`) e disponíveis no Portal Celular Wi-Fi (`http://SEU-IP:8765/celular`)!

---

## 🛡️ Fluxo Automático 4: Publicação Anti-Ban (Fase 1 vs Fase 2)

Para garantir que sua conta cresça de **0 a 1.000 seguidores** sem tomar *shadowban* (trava de 0 views):

1. **Ative a chave `Fase 1 · 0→1k Seguidores (Loop 8s)`** no topo do Painel Studio.
   - Os vídeos terão 8 segundos exatos onde a última frase conecta com a primeira (gerando retenção acima de 150%).
   - O CTA pede para **seguir ou comentar** (sem forçar venda antes de ter o carrinho liberado).
2. **Respeite o semáforo do Escudo Anti-Ban** no painel:
   - **Dias 1 a 3:** máx. 1 vídeo/dia.
   - **Dias 4 a 7:** máx. 2 vídeos/dia (intervalo mínimo de 4 horas).
   - **Dia 8+:** máx. 3 a 4 vídeos/dia (intervalo mínimo de 3 horas).
3. **Na hora de postar pelo celular (usando o Portal Wi-Fi ou WhatsApp):**
   - Baixe o vídeo em 1 toque pelo Portal Celular (`http://SEU-IP:8765/celular`).
   - No TikTok, adicione uma **música em alta da semana no volume 1% a 3%** (deixe o som original do vídeo em 100%).
   - Ative a opção oficial **"Conteúdo gerado por IA"**.
