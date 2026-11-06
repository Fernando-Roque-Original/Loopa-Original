# Changelog

## 2026-11-06 – v1.5 – Auditoria de captura Shopee, fila Flow e modo guiado

- Corrigida a seleção de foto e preço para usar o anúncio PDP real, com rejeição de selos e recomendações.
- URLs de fotos são copiadas para `fotos/` no cadastro e deixam de cair silenciosamente em `fotos/exemplo.jpg`.
- Fila Google Flow passa a ignorar Downloads antigos, processar múltiplos clipes em ordem e deduplicar eventos repetidos.
- Adicionada prévia da foto, barra fixa Produto → Flow → Revisar → Publicar e modo guiado com recursos avançados recolhíveis.
- Novo guia em `docs/AUDITORIA_E_GUIA_FLOW.md` com tutorial, contornos e problemas frequentes.

↩ [[00 - Início]]

Formato: data, versão e o que mudou. **Toda alteração no projeto deve ser registrada aqui.**

## 2026-11-05 – v1.4 – Gerador de Capas 9:16 de Alto CTR (Safe Zones TikTok) e Trilha Sonora com Auto-Ducking Nativo FFmpeg
- **Gerador de Capa / Thumbnail 9:16 de Alto CTR (`fabrica/capas.py`)**:
  - Geração local e instantânea (sem API, 100% via Pillow) em resolução nativa vertical de `1080x1920` (PNG) e versão web `360x640` (JPG).
  - Respeita rigorosamente as Safe Zones do TikTok / Reels / Shorts: topo livre para headline de alto impacto com contorno/sombra, centro com cartão iluminado destacando a foto do produto, e rodapé com badge de preço e chamada de ação.
  - 4 Estilos de Headline com cálculo de Score CTR: `Curiosidade`, `Urgência`, `Prova Social` e `Transformação`.
  - Integrado ao Monitor 9:16 do Estúdio (`web/index.html`): alternância por abas `[ 🎬 Vídeo 9:16 ]` vs `[ 🖼️ Capa / Thumbnail 9:16 ]`, botão de download direto e re-geração com 1 clique (`POST /api/capa/gerar`).
  - Cópia automática para `Downloads/00_CAPA_9x16_[id].png` ao abrir o assistente de postagem do TikTok Studio ou Shopee.
- **Trilha Sonora de Fundo Viral com Áudio Ducking Nativo (`fabrica/trilhas.py` & `fabrica/edicao.py`)**:
  - 3 Trilhas royalty-free sintetizadas em 44.1kHz estéreo (`01_ritmo_curiosidade_uptempo.mp3`, `02_lofi_suave_comercial.mp3`, `03_lifehack_dinamico.mp3`) + opção `sem_musica`.
  - Processamento de áudio via FFmpeg nativo com `sidechaincompress` e `amix`: a música diminui suavemente quando a voz humana fala e sobe de volume durante pausas e silêncios.
  - Seletor de trilha integrado aos controles do Estúdio e persistido nas preferências do usuário.
- **Resolução de CSP / Trusted Types no Google Flow (`fabrica/flow_api_anything.py`)**:
  - Implementada política segura `window.trustedTypes.createPolicy('fabricaPolicy', ...)` eliminando o erro de atribuição de TrustedHTML nas páginas do Google.

## 2026-11-05 – v1.3 – Google Flow 100% Autônomo (Hands-Free), Bookmarklet 1-Clique, Hydration Anti-Flicker e Verificador Total de Postagens
- **Google Flow 100% Autônomo (`fabrica/flow_api_anything.py`)**:
  - Implementada esteira completa de self-healing DOM baseada em `goodnight000/api-anything` e `kalil0321/reverse-api-engineer`.
  - Detecção automática de landing page `/about` e navegação para `flow.google.com`.
  - Clique automático em `+ Novo Projeto`, seleção do aspect ratio 9:16 vertical, injeção de prompt cinematográfico Veo 3.1 com eventos reativos e upload automático de `foto_produto.jpg`.
  - Disparo autônomo do botão `Gerar` e monitoramento ativo do status da geração com banner HUD no estúdio.
  - Interceptação tríplice de MP4 (rede, download nativo do Playwright e observer de tags `<video>`), com validação imediata via `ffprobe`, salvamento em `COLOQUE_OS_CLIPES_AQUI/1.mp4` e disparo automático da montagem com Voz Humana + Karaokê.
- **In-Browser Bookmarklet 1-Clique (`copiarBookmarkletFlow` e `POST /api/flow/upload_video`)**:
  - Script executável em qualquer aba do Google Flow pessoal do usuário, permitindo auto-preenchimento sem sair do navegador padrão.
  - Endpoint de upload direto para ingestão instantânea de vídeos gerados.
- **Hydration Instantânea no `<head>` & Memória Persistente de Design**:
  - Script inline síncrono antes do primeiro paint para aplicar `data-theme`, `--radius`, `--accent` e `--font-display`, eliminando qualquer reset ou flicker no recarregamento.
  - Remoção de gravações acidentais no loop de polling de 4 segundos e diffing inteligente no seletor de vídeos.
- **Auditoria e Verificação Definitiva de Postagens (TikTok & Shopee)**:
  - Painel de confirmação dupla com auditoria online via TikTok oEmbed oficial e verificação HTTP Shopee.

## 2026-11-04 – v1.2 – Integração Hypit-AI (Clonador de Vídeos Bombásticos SVML & Vídeos com Rosto Humano UGC)
- Criado `fabrica/hypit_cloner.py` integrando a arquitetura de `hypit-ai/hypit` (**SVML — Short-form Video Markup Language com Word-Level Anchoring**):
  - Permite colar qualquer link de vídeo bombástico do TikTok/Shopee (ou usar o template Top 1% Viral) para extrair metadados via TikTok oEmbed + Scrapling e desconstruir a cadência exata do vídeo com **Gemini 3.6 Flash**
  - Ancora os cortes de câmera e transições em **Palavras-Gatilho Exatas (`word_anchors`)** faladas na locução (ex.: cortar do rosto do criador para o close do produto exatamente na palavra de impacto)
  - Adiciona 4 **Estilos de Rosto Humano Brasileiro (UGC Creator)**: `👩🏽‍🦱 Rosto Influencer UGC (Selfie Falando + Produto na Mão)`, `😱 Reação Chocada nos 2s Iniciais`, `🧔🏻‍♂️ Review Masculino Tech / Casa Prática` e `🤫 POV Segredo Revelado`, gerando automaticamente a pasta de projeto no Estúdio Google Flow (`<slug>-hypit-rosto`) com Prompts Cinematográficos Veo 3.1 que combinam **Rosto Humano Realista + Produto Idêntico à `foto_produto.jpg`**
- Adicionada a barra **🧬 Hypit-AI Viral Cloner (SVML)** e a rota `POST /api/hypit/clonar` na Central (`painel.py` e `web/index.html`)

## 2026-11-04 – v1.1 – Motor API-Anything + Reverse-API-Engineer (Google Flow), Memória Persistente de Design/Escolhas e Verificador Duplo de Postagens (TikTok & Shopee)
- Criado `fabrica/flow_api_anything.py` combinando `goodnight000/api-anything` e `kalil0321/reverse-api-engineer`:
  - Abre o Google Flow em sessão Playwright persistente (`saida/flow_browser_profile`), injeta o painel HUD flutuante (`#fabrica-api-anything-hud`), entrega o prompt automaticamente na caixa de texto e anexa a `foto_produto.jpg` sozinha quando o usuário clica em `+` (`filechooser`)
  - Intercepta streams de vídeo (`video/mp4`) direto da rede e eventos de download (salvando os endpoints HAR em `saida/flow_reverse_api_har.json`), verifica a duração exata do vídeo em segundos via `ffprobe` (`verificar_tempo_e_salvar_clipe`), move para `COLOQUE_OS_CLIPES_AQUI` e dispara a montagem final automaticamente
- Adicionada **Memória Persistente Dupla** (`localStorage` + `saida/preferencias_usuario.json` via `POST /api/preferencias`) que lembra o Tema do DesignKit, raio de borda, cor de acento, fonte, Fase 1/2, Voz Humana escolhida, vídeo selecionado e checklists mesmo após dar `F5` ou reiniciar o PC
- Criado o **Verificador Duplo de Postagens Reais (TikTok & Shopee)** em `fabrica/publicador.py` (`verificar_e_confirmar_postagem` e `status_postagem.json`): rastreia separadamente se cada vídeo foi postado no **TikTok** e na **Shopee**, com auditoria online via API pública oficial **TikTok oEmbed** (`https://www.tiktok.com/oembed`) e verificação HTTP da Shopee

## 2026-11-04 – v1.0 – Esquadrão de 8 Repositórios Gratuitos, Gemini 3.6 Ativo, Ponte Google Flow 1-Clique e Tutorial Interativo na Central
- Conectada e validada a chave gratuita do Google AI Studio (`GEMINI_API_KEY`) com cascata automática de modelos (`gemini-3.6-flash` → `gemini-3.5-flash` → `gemini-3.8-flash`) e voz nativa `gemini-3.8-flash-tts` (`Aoede`)
- Criado `fabrica/agentes_virais.py` integrando os 8 repositórios gratuitos de lucro e tendências: `tiktok-trends-mcp`, `last30days-skill`, `trendingcontent-agent`, `trend-analysis-agents`, `openmontage` (3 cortes dinâmicos de câmera no FFmpeg), `codebase-memory-mcp` (`saida/memoria_agentes.json`), `agency-agents` e `ViralMint` (calculadora de comissão R$ e lucro estimado para 10k/50k views)
- Finalizada a instalação local do `VoiceStudio` (`debpalash/voicestudio` em `C:\Users\ferna\AppData\Local\Programs\voicestudio\VoiceStudio.exe`) e corrigido o erro `[WinError 5] Acesso negado` no testador de voz
- Criada a **Ponte Google Flow Sem Pastas** (`POST /api/flow/importar_download` e `POST /api/flow/gerar_aqui`): puxa automaticamente o último `.mp4` baixado na pasta `Downloads` do Windows e monta com Voz Humana PT-BR + Legendas Karaokê `.ASS`
- Adicionado o modal interativo **`🎓 Tutorial: Quem Gera o Vídeo & Como Usar o Flow`** e o guia detalhado de onde obter cada chave do `.env` em `web/index.html`
- Criados os guias `20 - Guia Simplificado da Central e Quais APIs Usar.md` e `21 - Tutorial Completo (Quem Gera o Video e Passo a Passo Google Flow).md` no cofre

## 2026-11-04 – v0.9 – VoiceStudio + Vozes Humanas V2, Radar Virais (Scrapling / TheDailyVirals / Bright Data / Apify), Fidelidade Anti-Ban e Postagem pelo PC
- Integrado `VoiceStudio` (`debpalash/VoiceStudio` em `http://127.0.0.1:3900`) + `Gemini 2.5 Native TTS` + novas vozes conversacionais **Multilingual V2 (`ThalitaMultilingualNeural` / `Ava Copilot`)** com Humanizador de Fala e Cadeia Acústica FFmpeg (Warmth + De-Esser + Compressor UGC) em `fabrica/locucao.py`
- Adicionado Testador Ao Vivo de Vozes no Painel Studio (`POST /api/voz/testar` e seletor `🔊 Ouvir & Ativar Voz`) + `INSTALAR_VOICESTUDIO.bat`
- Criado `fabrica/radar_virais.py` com **Scrapling (`D4Vinci/Scrapling`)**, **TheDailyVirals (`thedailyvirals.com`)**, **Bright Data (`gd_l1villgoiiidt09ci`)** e **Apify** para descobrir produtos virais sem precisar colar link (`minerar.py --radar`)
- Criado `fabrica/verificador.py` com cálculo de **Score de Fidelidade Visual Anti-Ban** comparando os quadros do vídeo contra a foto real do produto
- Adicionada postagem direta pelo PC para **TikTok Studio PC** e **Central Shopee Afiliados PC** (`abrir_assistente_shopee_pc`)
- Documento `19 - Radar Virais (Scrapling, BrightData, Apify) e Vozes Humanas.md` adicionado ao cofre

## 2026-11-01 – v0.8 – WhatsApp, Portal Celular Wi-Fi (`/celular`) e Guias de Automação (Sem Telegram)
- Criado `fabrica/whatsapp.py` com 3 modos sem Telegram: Portal Mobile Wi-Fi (`http://<ip>:8765/celular`), WhatsApp Direto (`wa.me` + Evolution API / Z-API / Webhook) e Sincronização Automática de Pasta (`PASTA_SYNC_CELULAR` para Google Drive / OneDrive / iCloud)
- Adicionada rota mobile `GET /celular` em `painel.py` para baixar vídeos `.mp4` e copiar legendas em 1 toque no celular pelo Wi-Fi local
- Atualizado `web/index.html`, `publicar.py` (`--whatsapp` / `--zap`), `fabrica.py` e `automatico.py` com suporte a WhatsApp e Pasta Sync
- Criados os guias `17 - Guia WhatsApp e Celular (Sem Telegram).md` e `18 - Guia de Automações (Do Zero ao Piloto Automático).md` no cofre

## 2026-11-01 – v0.7 – Legendas Karaoke (.ASS), Voz Neural PT-BR (Edge-TTS) e Modo Zero Créditos
- Criado `fabrica/locucao.py` com locução neural brasileira gratuita (`pt-BR-FranciscaNeural` em `+12%`) e gerador de legendas dinâmicas `.ASS` estilo Karaoke/Hormozi com animação *pop-in*
- Adicionado Modo Zero Créditos (`--zero-creditos` e `4_video_zero_creditos.bat`): cria vídeos completos a partir da foto do produto com movimento *Ken Burns* (`zoompan`) + locução neural + legendas `.ASS` sem gastar créditos do Flow nem API Veo
- Fallback automático de voz em `edicao.normalizar()`: se um clipe baixado vier sem áudio, injeta a voz neural PT-BR automaticamente
- Incorporadas as 5 Fórmulas de Gancho do `r/TikTokshop` em `fabrica/roteiro.py` e limpeza de metadados (`-map_metadata -1`) no FFmpeg
- Documento `16 - Melhorias Reddit e GitHub (Legendas Karaoke e Voz Neural).md` adicionado ao cofre

## 2026-11-01 – v0.6 – Escudo Anti-Ban (Reddit), Modo Loop 8s e Painel Studio Web
- Adicionado Modo Loop Perfeito (`--loop` em `fabrica.py` e `PROMPT_LOOP` em `fabrica/roteiro.py`) para a Fase 1 (0 → 1.000 seguidores)
- Criado `fabrica/publicador.py`, `publicar.py` e `3_publicar_seguro.bat` com Guardião de Cadência Anti-Ban (regras `r/Tiktokhelp`) e 3 canais oficiais (Assistente TikTok Studio, Ponte Mobile Telegram e TikTok Content Posting API oficial)
- Criado o Painel Studio Web (`painel.py`, `web/index.html`, `ABRIR_PAINEL.bat`) seguindo as diretrizes visuais `Leonxlnx/taste-skill` + `DesignKit`
- Documento `15 - Escudo Anti-Ban Reddit e Painel Studio.md` adicionado ao cofre

## 2026-11-01 – v0.5 – Piloto Automático Completo
- Criado `automatico.py` e `RODAR_TUDO_AUTOMATICO.bat` para execução ponta a ponta
- Auto-abastecimento de produtos: se faltar produtos com status `novo`, o script minera itens em alta sozinho
- `agendar_tarefa.ps1` atualizado para orquestrar o piloto automático diário no Windows
- Documento `14 - Piloto Automático Completo.md` adicionado ao cofre

## 2026-11-01 – v0.4 – Minerador Automático de Produtos
- Criado `minerar.py` e `0_minerar_produtos.bat` para extração automática de fotos e ganchos
- Módulo `fabrica/analisador.py` com análise de produtos via Gemini (extração de dor, preço e detalhes)
- Extração de metadados de URLs via OpenGraph
- Suporte a busca de produtos em alta com alta comissão na Shopee Afiliados via GraphQL `productOfferV2`
- Documento `13 - Minerador automático de produtos.md` adicionado ao cofre

## 2026-11-01 – v0.3 – Documentação
- Criado o cofre `cofre/` com toda a documentação em Markdown (compatível com Obsidian)

## 2026-11-01 – v0.2 – Modo Flow (grátis)
- Novo `--flow`: o Gemini gera o roteiro + `PROMPTS_FLOW.txt` + `foto_produto` + `produto.json` por vídeo
- Novo `--montar`: monta os vídeos com os clipes baixados do Flow em `COLOQUE_OS_CLIPES_AQUI`
- Ordenação de clipes por número no nome ou pela hora do download
- Novo status `aguardando_flow` na planilha
- Atalhos `1_gerar_prompts_flow.bat` e `2_montar_videos.bat`
- Refatoração: `obter_roteiro()` e `finalizar()` passam a ser usados pelos dois modos

## 2026-11-01 – v0.1 – Versão inicial
- Pipeline: planilha → Gemini (roteiro estruturado) → Veo 3.1 (image-to-video) → FFmpeg (gancho, CTA, selo IA)
- Link de afiliado pela Open API da Shopee
- Aviso pelo Telegram, trava de custo, retomada após erro
- Modo `--teste` sem APIs
- `instalar.bat`, `rodar.bat`, `agendar_tarefa.ps1`
