# Changelog

## 2026-11-08 – v3.4 – Vídeo certo e produto certo, com certeza (+ trava contra publicar)
- **TikTok** abre pelo **Compartilhar** com o **arquivo exato** do vídeo (nunca “1º da galeria”).
- **Shopee** escolhe no álbum **FabricaAfiliados** (passo **estrito** + conferência do título) e, durante a postagem, **só o vídeo da vez fica visível** no álbum.
- Produto: o app **curta** o produto (ao pegar o link e antes de postar) e escolhe em **Minhas Curtidas** pelo nome exato; plano B: Todos + busca.
- **Trava**: macro de rascunho nunca toca em Publicar/Postar/Agendar.
- Novos campos de macro: `compartilharVideo`, `estrito`, `reservaAba`/`reservaBusca`. Fila do celular traz `url_produto`.
- Testado no celular real com gravação de tela: suporte de fone → Shopee (álbum com 1 vídeo, produto de Minhas Curtidas 19,5%, IA ✓) e TikTok (Compartilhar, IA ✓).
- Incidente registrado em [[31 - Erros, correções e limitações (log)]]: um vídeo da cola foi **publicado** no TikTok por engano durante os testes da versão anterior.

## 2026-11-08 – v3.3 – Celular fora de casa pelo Tailscale
- **🌐 Conexão do celular** na Central (App Fábrica Celular): **Automático**, **Só pela mesma rede** ou **Só pelo Tailscale**. Mostra os dois endereços, os celulares do Tailscale (🟢 online) e por onde o app falou por último.
- App: recebe os endereços na sincronização e **troca sozinho** de endereço quando um não responde (só em erro de rede). Passo 1 mostra “Conectado ao PC (Tailscale / mesma rede / cabo USB)”.
- Testado no celular real com o cabo desligado: sincronização chegou pelo Tailscale (`100.101.102.104`).
- Nota [[33 - Conexão do celular (mesma rede ou Tailscale)]]; testes `tests/test_conexao_celular.py`.
- **Teste ponta a ponta pelo Tailscale** (sem cabo de rede): vídeo novo do radar “Oportunidade” (suporte de fone, gerado no Flow) → baixado no celular → **rascunho na Shopee** (produto exato + rótulo de IA) e **no TikTok** (rótulo de IA).
- Macro da Shopee: o passo do produto **rola os resultados** (até 8×) procurando o nome exato.

## 2026-11-08 – v3.2 – Agenda do TikTok + lote do celular confiável
- **🗓️ Agenda do TikTok** (Central → etapa 4): dia e hora por vídeo, ou **distribuir automático** (N vídeos por dia nos horários escolhidos). **Agendar no TikTok** abre o TikTok Studio e a extensão (3.9) escolhe **Programar**, data e hora, confere e clica em **Agendar**, um vídeo atrás do outro. Modo `simular` para testar sem agendar. Ver [[32 - Agenda do TikTok (agendar pelo PC)]].
- Etapa `agendado` na Central (o vídeo sai da fila do TikTok do celular).
- App celular: **Fazer tudo agora** sempre faz Shopee e TikTok; dá mais uma chance aos que falharam; nunca para em silêncio (log `FabricaLote`, avisos, vigia de 40 s, tenta de novo se ocupado).
- Macro do TikTok: aceita “Avançar” **ou** “Próximo (1)” (teste A/B do TikTok) e espera a galeria carregar.
- Primeiros rascunhos reais pelo celular: cola e cesto salvos na **Shopee e no TikTok** (produto + rótulo de IA).
- Cofre: [[31 - Erros, correções e limitações (log)]] (inclui a limitação “atividade incomum” do Google Flow) e nota 30 reescrita.

## 2026-11-08 – v3.1 – Rascunho do TikTok pelo celular + "Fazer tudo agora" faz a fila inteira
- **Macro do TikTok feita no PC** (TikTok 45.4): Criar → galeria → Vídeos → 1º vídeo → Avançar → Avançar → legenda → Mais opções → **"Conteúdo gerado por IA"** (só liga se estiver desligado, confirma "Ativar") → **Rascunhos**. Usa textos/descrições porque os ids do TikTok mudam a cada versão.
- Macro ganhou passos novos: `comeca` (descrição longa), `ligar` (chave só se desligada), `rolar` (desliza até achar) e tipo `voltar` (botão Voltar, só se o alvo estiver na tela).
- **▶ Fazer tudo agora** agora salva **todos** os vídeos novos (Shopee e TikTok, um de cada vez) e pega até 12 links de afiliado por rodada; no fim avisa por notificação. Limite diário não conta em rascunho.
- Diagnóstico pelo cabo: `adb shell am broadcast -a br.fabricaafiliados.celular.FOTO_TELA` salva a árvore da tela (só Shopee/TikTok; exige permissão DUMP, que só o adb tem).
- Extensão: espera 2,5 s antes de clicar no → e repete o clique real (o Flow engolia o 1º clique logo depois de colar o prompt); enquanto espera, tenta de novo a cada 30 s.
- Clique real recalcula a posição do botão depois que a faixa "está depurando" do Chrome aparece (ela empurrava a página e o clique errava o →).
- 🛑 Se o Flow mostrar **"Notamos uma atividade incomum"** (proteção antirrobô do Google), a extensão **para** o piloto e avisa — nunca clica em "Tentar de novo" sozinha. Gere menos vídeos seguidos (poucos por hora).
- ⚠️ Não use "Forçar parada" no app do celular: o Samsung desliga a permissão de acessibilidade.

## 2026-11-08 – v3.0 – Fluxo do zero no celular real + Flow novo (Omni) + TikTok sem travar
- **Link de afiliado pelo celular** (sem API): app abre o produto na Shopee → Compartilhar → "Copiar link" (folha "Comissão de Afiliados") e manda à Central, que **confere o seu ID (an_…) e o produto** antes de salvar (`/m/pedidos_link`, `/m/link`).
- **Macro da Shopee feita no PC** a partir das telas reais (Shopee 3.85): legenda curta (≤150), produto escolhido **pelo nome** do produto do vídeo, **rótulo de conteúdo gerado por IA** ligado, salva em Rascunhos. Gerador: `app_celular/macros_prontas/gerar_macros.py`; o app baixa sozinho na sincronização (`/m/macros`).
- App celular **mais simples**: cartão "Comece aqui" (3 passos com ✅) + botão **▶ Fazer tudo agora**; o resto em "Opções avançadas". Diagnóstico de telas em `Android/data/br.fabricaafiliados.celular/files/diagnostico`.
- **Navegador da Fábrica** (`NAVEGADOR_FABRICA.bat`): Chrome com perfil próprio controlável (Playwright/CDP, `fabrica/navegador.py`) — mesma ideia do OpenBrowser, sem chave de IA.
- **Extensão 3.7**: Flow novo (agente Omni) — clique real no →, aprova a geração sozinha (nunca "Sempre aprovar"), acha o vídeo na miniatura sem `data-media-id` e baixa pelo endereço; espera a janela "Direitos de uso" (você confirma).
- **TikTok Studio**: upload pelo arquivo do disco e legenda digitada pelo protocolo do Chrome (o SDK do TikTok derrubava uploads por script); liga "Conteúdo gerado por IA". O site **não tem rascunho** nesta conta → a extensão **não publica** sozinha; rascunho do TikTok fica pelo app do celular.
- **Radar "💎 Oportunidade"**: vende bem e tem poucos vídeos no TikTok (mede pela Apify) — estratégia de pouca concorrência.

## 2026-11-07 – v2.9 – 📱 App Fábrica Celular testado de ponta a ponta (Shopee + TikTok)
- App Android pronto (`app_celular/dist/FabricaCelular.apk`): pareia por código, baixa os vídeos aprovados, grava e repete a postagem na Shopee **e no TikTok**.
- Corrigido: gravação perdia os toques que trocam de tela (o Android entrega o clique sem o botão). Agora o gravador usa uma "foto" dos botões da tela.
- Corrigido: o download no celular cortava o último byte (o app pede o vídeo sem compressão).
- Corrigido: vídeo salvo como rascunho pelo celular ficava para sempre na fila. Agora `rascunho`/`publicado` tira a rede da fila (`app_celular_api.montar_fila`).
- Apps de teste (`teste_shopee_falsa`) trocam de tela como os apps reais. Testes: 29 OK.

## 2026-11-07 – v2.8 – Extensão 3.2: TikTok preenchido sozinho, download do Flow pelo id, celular por cabo

- **Flow · download:**
  - 1º tenta o MP4 original pelo id do vídeo (`media.getMediaUrlRedirect?name=<data-media-id>`, a rota do próprio Flow; ref. ffroliva/gflow-cli);
  - 2º usa o menu **⋮ → Baixar** da miniatura (onde o botão fica hoje, como mostrou o diagnóstico real);
  - 3º usa o editor; 4º usa o endereço do player.
- **Flow · geração:**
  - "gerando" é detectado pelo botão parar (`flow-stop-icon-button`) e pelos cartões `flow-video-tile`;
  - o botão "Gerar esta cena" não gera de novo por engano enquanto a cena gera (antes gastava créditos em dobro);
  - "Montar vídeo agora" pede confirmação se faltam cenas.
- **TikTok:**
  - "Postar no TikTok 🤖" copia o vídeo para **Área de Trabalho → Fábrica - vídeos para postar**, abre essa pasta e abre o TikTok Studio;
  - a extensão envia o vídeo, troca a legenda e liga "Conteúdo gerado por IA" (ref. keon/browser-control `tiktok/upload.md` e leaperone/MultiPost-Extension);
  - o clique final em Publicar ou Agendar é seu; ao publicar, a Central marca como postado sozinha;
  - botão **📂 Abrir pasta do vídeo**.
- **Celular:**
  - o endereço agora prefere a rede **Privada** (antes caía no Wi-Fi marcado como Pública, bloqueado pelo Firewall);
  - a Central mostra todos os endereços;
  - novo `LIBERAR_CELULAR.bat` (rodar como administrador), que libera a porta 8765 só para a rede local.
- **Celular por cabo USB (ADB):**
  - botão **📲 Enviar para o celular** manda o vídeo para a galeria (DCIM/FabricaAfiliados) e a legenda para Download;
  - `celular_adb.mapear_tela` prepara a fase 2: rascunhos automáticos no app da Shopee com uiautomator2.
- **Testes:**
  - TikTok Studio falso: vídeo, legenda, IA e Post, com a Central marcando postado;
  - Flow falso fiel: 2 cenas encadeadas e montadas;
  - 25 testes de unidade.

## 2026-11-07 – v2.7 – 🎬 Estúdio de edição + roteiro limpo + chave do Gemini corrompida + NVIDIA consertada

- **Estúdio de edição** (`/estudio?video=…`, botão **🎬 Abrir no Estúdio** na etapa 3), estilo CapCut:
  - monitor 9:16 com gancho, chamada e legenda por cima;
  - linha do tempo com régua, cursor e zoom;
  - trilhas de vídeo (miniaturas), áudio (forma de onda), música e texto;
  - arrastar as bordas corta, arrastar o meio reordena; dividir (S), duplicar (D), excluir (Del), desfazer/refazer;
  - propriedades do clipe: corte, som (Flow, narrado ou mudo), volume de 0 a 200% e fades;
  - mídia, música com prévia e textos editáveis.
- **Como exporta:** o plano vai para `edicao.json["timeline"]` (a mesma ideia do OpenMontage: um plano declarativo vira o vídeo) e a montagem aplica cortes, volumes, fades e o som de cada pedaço. Legenda, música com ducking e -14 LUFS continuam.
  - Teste: cena 2 (0–5 s) + cena 1 (1–8 s) + cena 2 (5–8 s, muda) deu um vídeo de **15 s**, com o trecho mudo em -30 dB (só música).
- **Roteiros ruins ("cheio de emoji"):** a `GEMINI_API_KEY` tinha sido sobrescrita pela máscara corrompida (`�`) da tela clássica, então todo roteiro saía do gerador reserva, que copiava a descrição crua do vendedor.
  - O `.env` agora recusa máscara, `�` e chave não-ASCII.
  - O diagnóstico acusa chave corrompida.
  - Novo `roteiro.limpar_detalhes` tira emojis, passo a passo de compra, avisos de troca e tabelas.
  - Novo `nome_curto` reduz títulos ("4 camisetas dry fit").
  - Falas diferentes e curtas por cena; o prompt do Veo sempre pede fidelidade à foto.
  - A resposta do Gemini também passa pelo filtro.
- **NVIDIA:** a conferência foto × vídeo nunca funcionou (o Llama 3.2 Vision aceita uma imagem por pedido; dava HTTP 400).
  - Agora as duas imagens vão lado a lado numa só.
  - O pedido não traz mais um exemplo pronto, que o modelo copiava ("95, liberado").
  - Botão **🔍 Conferir com IA** no checklist da revisão.
- 25 testes de unidade passando.

## 2026-11-07 – v2.6 – ✂️ Editor de vídeo (cortar cenas, som por cena, corte rápido)

- Botão **✂️ Editar vídeo** na etapa 3 (Revisar) da Central Simples; também em Avançado → Vídeos prontos → ✂️ Editar. Não gasta créditos.
- **Ajustar cenas** (remonta em ~1 min):
  - cortar o começo e o fim de cada clipe;
  - escolher o **som da cena**: padrão, áudio original do Flow, voz narrada ou **mudo** (só música);
  - legendas e chamada final se reposicionam; numa cena muda, a legenda dela some;
  - fica salvo em `edicao.json`; a montagem aplica antes de juntar (`editor_video.preparar_clipe` + `edicao.normalizar(silenciar=True)`).
- **Corte rápido do vídeo final** (segundos, sem remontar):
  - começo e fim, botão "tirar últimos 3 s" e suavização do som no corte;
  - sempre a partir de `video_final_original.mp4`, por isso tem **↩️ Desfazer**.
- Qualquer edição desfaz a aprovação: o vídeo volta para revisão.
- **Testes:**
  - corte rápido de 14,4 s para 13 s e desfazer;
  - cena 2 cortada para 5 s e muda, remontagem com 13 s; volume da cena 2 em -28 dB (só música) contra -16 dB da cena 1;
  - 25 testes de unidade.

## 2026-11-07 – v2.5 – Extensão 3.1: clique real, resultado pela miniatura e escolha do áudio do Flow

- **"Cliquei em Gerar esta cena e nada aconteceu":** o Flow novo ignora clique feito por código.
  - Agora todo clique importante (gerar, modo agente, ajustes, novo projeto, abrir vídeo, Baixar) é **conferido**.
  - Se o Flow não reagir, a extensão tenta sequência de mouse, Enter e por fim um **clique real** pelo protocolo de depuração do Chrome (permissão `debugger`; o Chrome mostra por 1 s a faixa "começou a depurar").
  - O painel laranja some durante o clique para não ficar por cima do botão.
  - Se tudo falhar, ela pede o clique e continua sozinha.
- **"A cena 1 ficou pronta e não baixou nem foi para a cena 2":** o resultado do Flow real é uma **miniatura** (`img[data-media-id]` + ícone de play), não um `<video>`, e a extensão esperava um `<video>` para sempre.
  - Agora ela reconhece a miniatura, abre o editor e clica em **Baixar → 720p**; a Central importa e a próxima cena começa.
  - Plano B: o endereço do player do editor, baixado pela extensão.
  - Botão novo **📥 Pegar vídeo pronto** no painel, para destravar uma cena que ficou em "gerando".
- **"Não dá para usar o áudio que vem do Flow":** a montagem automática e o botão "Montar vídeo" mandavam `--dublar` **sempre**.
  - Agora seguem a escolha **🔊 Áudio do vídeo final** (etapa 2 da Central Simples ou Avançado → Áudio): **áudio original do Flow** ou **voz narrada**.
  - "Montar de novo" usa `fabrica.py --remontar` (opção nova) e pede nova revisão.
- **Testes:**
  - página falsa fiel ao Flow (botão que só aceita clique real, resultado em miniatura, download pelo editor): 2 cenas geradas, baixadas e encadeadas sem intervenção, montagem com áudio nativo e remontagem com voz;
  - 23 testes de unidade.

## 2026-11-06 – v2.4 – Extensão 3.0: cenas em sequência de verdade + muito mais recursos

- **Bug da print (cena 1 travada, cena 2 nunca começava):**
  - o Flow estava no **modo agente**, então o prompt ia para um chat, o vídeo entrava na fila e aparecia só como **prévia**;
  - a extensão tratava a prévia como vídeo pronto, não conseguia lê-la (outro servidor, bloqueio CORS) e marcava erro.
- **Correções do Flow:**
  - **desliga o modo agente** antes de gerar (`button.agent-mode-chip[aria-pressed]`);
  - só aceita vídeo de verdade (≥ 3 s);
  - espera a **fila do Google** ("high demand") por até 25 min sem dar erro.
- **Entrega do vídeo, em ordem de tentativa:**
  1. leitura direta;
  2. botão **Baixar** do editor do Flow (720p original → pasta Downloads → Central importa);
  3. download pelo `background.js`, que tem permissão para os servidores de mídia do Google;
  4. `chrome.downloads`.

  Se tudo falhar, um **diagnóstico técnico** vai para `saida/flow/diagnostico_extensao.jsonl`. Clicar em Download à mão também faz a próxima cena começar sozinha.
- **Notificações do Windows:** cena pronta, cena precisando de ajuda, vídeo montado e vídeo aprovado.
- **Menu do botão direito:**
  - "➕ Cadastrar este produto na Fábrica" (abre a Central com o link preenchido e lê o anúncio);
  - "🖼️ Usar esta imagem como foto do produto";
  - "📡 Mandar os produtos desta página para o Radar";
  - "▶ Gerar a cena atual agora" (no Flow).
- **Atalhos de teclado:** `Alt+Shift+C` (Central), `Alt+Shift+R` (página da Shopee → Radar), `Alt+Shift+G` (gerar cena no Flow).
- **Popup novo:**
  - mostra o produto ativo, o progresso das cenas (✓ / gerando / erro) e a fila do radar;
  - botões: Gerar no Flow, Pausar/Retomar piloto (vale para todas as abas), Coletar radar e atalhos.
- **Permissões novas:** downloads, notificações, menus, aba ativa, e acesso aos servidores de mídia do Google e às imagens da Shopee.
- **Testes:**
  - teste completo numa página falsa do Flow com agente ligado, fila e vídeo noutro servidor: agente desligado, as 2 cenas geradas, baixadas e encadeadas, vídeo montado;
  - 23 testes de unidade.

## 2026-11-06 – v2.3 – Piloto sabe quando a fila está vazia + radar sem chave de API (extensão 2.9)

- **Bug do piloto:** quando faltava produto ele usava o Gemini (inventava nomes, sem foto, com link de busca) ou o catálogo de exemplos, sempre dizia "minerei N" e seguia produzindo. Agora:
  - só usa produtos **reais** da fila do radar (com foto e anúncio), depois a Shopee Open API se houver chave;
  - conta quantos realmente entraram;
  - se a fila estiver vazia, **para com aviso** ("⏸ fila do radar vazia"), pede uma coleta à extensão e avisa no Telegram.
- **Radar sem chave:** a coleta automática pelo Chrome (ligada por padrão, desligável) faz a extensão abrir até 6 buscas "mais vendidos" da Shopee em abas de segundo plano, rolar, ler os cartões, enviar e fechar a aba.
  - A extensão confere o pedido a cada 2 min.
  - Intervalo entre pedidos: 2 h no automático, 30 min quando o piloto pede, nenhum no botão "Atualizar agora".
- **Fila do piloto visível:** aparece no Radar e na Automação. Item usado sai da fila.
- `radar_virais.descobrir_produtos_em_alta(..., somente_reais=True)` é o padrão; as fontes antigas sem anúncio real só entram com `somente_reais=False`.
- **Testes:**
  - 23 testes de unidade;
  - teste completo: piloto com fila vazia parou e pediu coleta → extensão abriu e fechou 5 buscas numa Shopee falsa → 15 produtos na fila → piloto pegou 1 e o vídeo ficou pronto.

## 2026-11-06 – v2.2 – Central Avançada nova + Radar real + áudio no padrão das redes (extensão 2.8)

- **Central Avançada redesenhada** (`/avancado`).
  - Organizada em 8 áreas com menu lateral (no celular vira abas): Início, Radar, Áudio e voz, Vídeos, Publicação, Automação, Chaves de API e Sistema.
  - Cada área tem um guia "Como usar". O Início traz um checklist de configuração.
  - A tela antiga ficou em `/classico`.
- **Radar de Tendências** (`fabrica/tendencias.py`).
  - Duas notas transparentes, **Em alta** e **Em ascensão**, com motivos e alertas.
  - Guarda um histórico de leituras e mede vendas/dia e crescimento %/dia.
  - Fontes: Shopee Open API, extensão, Google Trends, Apify (vídeos com views reais) e Bright Data.
  - "Usar este produto" manda o item para a Central Simples, gerando o seu link de afiliado se houver Open API.
  - Coleta automática a cada 3 h.
- **Corrigido:** a busca na Shopee Open API nunca funcionou. Pedia o campo `price` (não existe no `productOfferV2`) e usava `sortType=5` achando que era "mais vendidos" (é "maior comissão"). A comissão vinha como fração (0,14) e agora vira porcentagem.
- **Corrigido:** Bright Data é assíncrono; agora dispara, espera o snapshot e baixa.
- **Corrigido (honestidade):** estes trechos inventavam números e agora mostram só dados reais ou avisos:
  - preços falsos ("49,90"/"39,90") no radar antigo;
  - "Postado há X horas" e "views/hora" no Hypit;
  - "+310% de cliques" no texto reserva dos agentes.
- **Áudio:**
  - normalização **loudnorm -14 LUFS** (padrão TikTok/Reels/Shorts) em todo vídeo; medido: antes -25,6, agora -13,9 LUFS;
  - o volume da trilha escolhido passou a valer na montagem principal (antes era ignorado);
  - mixagem sem a perda de volume do `amix`; áudio a 48 kHz.
- **Segurança:** `/midia/` só entrega `saida/`, `fotos/` e `fabrica/trilhas/`. Antes, qualquer aparelho no Wi-Fi conseguia baixar o `.env` com as chaves.
- **Chaves de API** (`fabrica/chaves.py` + `/api/chaves`): 12 integrações, cada uma com o que libera, custo, passo a passo, link "Onde conseguir" e campo para colar.
- **Extensão 2.8:**
  - botão **📡 Mandar para o Radar** em buscas, categorias e lojas da Shopee;
  - reconhece anúncios no formato `nome-i.loja.item` (antes só `/product/`);
  - funciona na navegação interna da Shopee (site de página única);
  - cada anúncio aberto vira leitura de vendas;
  - popup com o estado da Central e atalhos.
- **Testes:**
  - 21 testes de unidade, incluindo o radar;
  - teste completo da extensão numa Shopee falsa: 3 produtos lidos, "4,2mil" virou 4200 e "10mil+" virou 10000, a miniatura `_tn` foi trocada pela foto grande;
  - montagem real medida com `ebur128`;
  - capturas da tela no computador e em 390 px.

## 2026-11-06 – v2.1 – Piloto automático do Google Flow (extensão 2.7)

- **Um clique:** "Gerar no Google Flow 🤖" na Central liga o piloto automático e abre o Flow. A extensão cria o projeto, ajusta (vídeo · ingredientes · 9:16 · x1 · 8 s), anexa a foto, cola o prompt, gera, manda o vídeo direto para a Central (`POST /api/flow/clipe_enviar`) e segue para a próxima cena. A montagem começa sozinha no fim.
- **Por que antes não funcionava:**
  - o Flow mudou para `flow.google.com` (set/2026) e trocou toda a tela;
  - a extensão procurava textos antigos ("Generate", "New project");
  - nada rodava sem clicar em "Injetar & Gerar Auto";
  - o painel flutuante era redesenhado a cada 4 s e apagava o status.
- **Seletores novos:** estáveis e independentes de idioma (classes e nomes de ícones: `ProseMirror`, `generate-icon-button` + `arrow_forward`, `settings-trigger-button`, `add_2`, `chip-container`), baseados no projeto aberto touchizen/AutoFlowCut.
- **Foto em 4 tentativas:** colar → arrastar → menu **+** → envio de arquivo → pedir Ctrl+V e continuar sozinha.
- **Chamadas à Central pelo `background.js`:** o Chrome bloqueia sites públicos de falar com `127.0.0.1`.
- **Proteções:**
  - trava entre abas, para não gerar a mesma cena duas vezes;
  - botões Pausar e Retomar;
  - "Tentar de novo" quando uma cena falha;
  - limite de 8 min por geração.
- **Reabrir a Central não perde mais a fila:** ela continua vigiando a pasta Downloads e acha o projeto certo.
- **Correções:**
  - `ABRIR_PAINEL.bat` fechava na hora (parêntese dentro de `echo` num bloco `for`);
  - `manifest.json` estava com os acentos corrompidos.
- **Testes:**
  - 14 testes de unidade passando;
  - teste completo com a extensão real (Edge headless) numa página que imita o Flow: as 2 cenas foram geradas, enviadas e montadas sem cliques, inclusive no caminho em que colar a foto é recusado.

## 2026-11-06 – v2.0 – Central Simples + fila do Flow funcionando de verdade

- Nova tela inicial com 4 etapas (Produto → Vídeo → Revisar → Publicar) e cartão único de "Próximo passo" calculado do estado real (`fabrica/jornada.py`). A tela antiga continua em `/avancado`.
- **Corrigido: o Auto-Watcher nunca importava downloads do Flow** (`cena_idx` → `scene_idx`). Fila testada de ponta a ponta.
- Corrigido: o link de afiliado próprio perdia a marcação ao gerar o pacote; o card ia para o produto errado; "Gerar aqui" travava a tela e remontava tudo; a fila recusava iniciar; o Escudo bloqueava a Shopee depois do TikTok.
- Extensão 2.6: descarta selos e banners `deo.shopeemobile.com` e prioriza a foto real `susercontent`.
- Segurança: a API não aceita mais origens externas (antes qualquer site podia ler as chaves e reescrever o `.env`). As chaves vão mascaradas para o navegador.
- Desempenho: cache das consultas lentas (NVIDIA, VoiceStudio, ffprobe) da tela avançada.
- Diagnóstico do sistema (PASS/WARN/FAIL com a correção de cada item), `fabrica.py --produto`, 11 testes em `tests/`.
- Detalhes: [[27 - Relatório de melhorias (Central Simples)]] · Tutorial: [[28 - Tutorial Google Flow do zero ao vídeo publicado]]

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
