# Loopa · ShopeeMachine (Android)

**Aplicativo Android nativo em Kotlin para descobrir produtos da Shopee, gerar vídeos verticais com IA ou montagem local, conferir e publicar automaticamente direto no celular.**

> **Documentação revisada em `02/12/2026`** · **Código e documentação sob [licença MIT](LICENSE)** (reutilização, modificação e uso comercial permitidos preservando os avisos; dependências e modelos externos mantêm suas licenças).

- **Baixar APK pronto:** [Releases — `ShopeeMachine.apk` (última versão)](https://github.com/pedrond654/Loopa/releases/latest)
- **Quer criar sua própria aplicação usando o que está aqui?** Leia o **[Guia Completo de Stack & Construção por Módulo (`STACK.md`)](STACK.md)**
- **Chegou agora?** Veja o **[Workflow passo a passo (`WORKFLOW.md`)](WORKFLOW.md)** e a **[Arquitetura interna (`ARQUITETURA.md`)](ARQUITETURA.md)**

---

## Sumário

- [Fluxograma 1 — Visão geral End-to-End](#fluxograma-1--visão-geral-end-to-end)
- [Fluxograma 2 — Pipeline de produção de vídeo, Storyboard e áudio](#fluxograma-2--pipeline-de-produção-de-vídeo-storyboard-e-áudio)
- [Fluxograma 3 — Modo Farmação e Modo Noturno](#fluxograma-3--modo-farmação-e-modo-noturno)
- [Fluxograma 4 — Publicação, Agenda, Postagem em Massa e Macro 19 passos](#fluxograma-4--publicação-agenda-postagem-em-massa-e-macro-19-passos)
- [Baixar, instalar e primeiro uso](#baixar-instalar-e-primeiro-uso)
- [Motores de geração, Storyboard e duração (11–12s)](#motores-de-geração-storyboard-e-duração-1112s)
- [Vozes offline (Kokoro Dora/Alex), Groq Whisper e trilhas CC0](#vozes-offline-kokoro-doraalex-groq-whisper-e-trilhas-cc0)
- [Farmação, Modo Noturno e Postagem em Massa](#farmação-modo-noturno-e-postagem-em-massa)
- [Macro Shopee (19 passos), perfis e confirmação](#macro-shopee-19-passos-perfis-e-confirmação)
- [Compilar, testar e depurar localmente](#compilar-testar-e-depurar-localmente)
- [Índice completo da documentação](#índice-completo-da-documentação)

---

## Fluxograma 1 — Visão geral End-to-End

Da entrada de um anúncio da Shopee até o vídeo publicado e a leitura de comissões (ROI), tudo roda no próprio celular Android (o PC é usado apenas para desenvolvimento, compilação e alimentador opcional via ADB).

```mermaid
flowchart TB
    subgraph ENTRADA["1. Entrada & Descoberta"]
        E1["Compartilhar da Shopee<br/>ou colar link no Painel"]:::humano
        E2["Bolha + Loopa<br/>Anúncio ou vitrine de loja"]:::humano
        E3["Farmação & Modo Noturno<br/>API Shopee ou Tendência"]:::app
        E4["Alimentador PC via ADB<br/>JSON / CSV opcional"]:::config
    end

    subgraph FILA["2. Fila Transacional (Room v11)"]
        WAIT["AGUARDANDO_INICIO<br/>Em espera por loja"]:::app
        START["Tocar em Começar ou<br/>Escolher ordem (1º, 2º, 3º…)"]:::humano
        SEQ["Fila Sequencial (WorkManager)<br/>1 vídeo por vez · Ordem preservada"]:::app
    end

    subgraph IA["3. Extração, IA Multimodal & Conformidade"]
        EXT["Extrator Híbrido<br/>API GraphQL ou OkHttp + Jsoup"]:::app
        TRI["Triagem Visual de Fotos<br/>Mesma variante · Sem rostos/preço"]:::ia
        ROT["7 Slots IA + Circuit-Breaker<br/>Roteiro UGC, Legenda SEO e Climas<br/>Auto-correção até 6 tentativas"]:::ia
    end

    subgraph PROD["4. Produção de Vídeo & Áudio"]
        MOT["Motores de Vídeo<br/>Storyboard 2×3 · Gemini · Flow<br/>Local + voz Gemini · Local"]:::midia
        RENDER["FFmpegKit + MediaCodec<br/>1080×1920 · 30fps · 11–12s<br/>Kokoro/Whisper + ASS + 10 Trilhas CC0"]:::midia
    end

    subgraph REV["5. Conferência & Liberação"]
        PRONTO["PRONTO<br/>MP4 validado com SHA-256"]:::resultado
        DEC{"Decisão"}:::humano
        LOCVAL["Liberação Local<br/>Opcional no lote para<br/>locais validados"]:::config
    end

    subgraph PUB["6. Publicação & ROI"]
        AG["Agenda Diária (1–30/dia)<br/>ou Ação Imediata"]:::app
        LOTE["Postagem em Massa<br/>Intervalos 120 ± 30s · Repetições"]:::app
        MACRO["Macro Shopee 19 Passos<br/>BoxDetector 8 camadas"]:::app
        ROI["PUBLICADO + ROI Shopee<br/>Conversões alimentam o Radar"]:::resultado
    end

    E1 & E2 & E4 --> WAIT --> START --> SEQ
    E3 -. "Só separar" .-> WAIT
    E3 -. "Buscar e produzir" .-> SEQ
    SEQ --> EXT --> TRI --> ROT --> MOT --> RENDER --> PRONTO
    PRONTO --> DEC
    DEC -- "Aprovar" --> AG
    DEC -- "Aprovar p/ Lote ou Versões" --> LOTE
    PRONTO -. "Evidência válida" .-> LOCVAL --> LOTE
    DEC -- "Refazer / Remontar" --> MOT
    AG & LOTE --> MACRO --> ROI

    classDef humano fill:#fef3c7,stroke:#d97706,color:#78350f
    classDef app fill:#e0f2fe,stroke:#0284c7,color:#0c4a6e
    classDef ia fill:#ede9fe,stroke:#7c3aed,color:#4c1d95
    classDef midia fill:#fce7f3,stroke:#db2777,color:#831843
    classDef config fill:#f3f4f6,stroke:#4b5563,color:#1f2937
    classDef resultado fill:#dcfce7,stroke:#16a34a,color:#14532d
```

---

## Fluxograma 2 — Pipeline de produção de vídeo, Storyboard e áudio

Detalhamento de como o app escolhe o motor, executa o **Storyboard 2×3**, audita imagem e voz (via visão multimodal e **Groq Whisper**) e monta o MP4 final sem perder pedidos já enviados.

```mermaid
flowchart TD
    IN["Conteúdo UGC + até 3 fotos aprovadas"]:::app --> COMP{"Complexidade visual ALTA<br/>e modo Padrão?"}:::decisao
    COMP -- "Sim (auto-local)" --> LG["Local + voz Gemini<br/>ou Montagem Local"]:::midia
    COMP -- "Não" --> ROTA{"Método configurado"}:::decisao

    ROTA -- "Storyboard 2×3" --> SB1["Etapa 1/2: Gerar 1 imagem 2×3<br/>6 painéis no Gemini ou Flow<br/>Validação visual p/ roupas"]:::ia
    SB1 --> SB2{"Gerador de vídeo<br/>do Storyboard"}:::decisao
    SB2 -- "Gemini" --> SBG["1 vídeo único 9:16<br/>com voz PT-BR"]:::midia
    SB2 -- "Flow" --> SBF["3 trechos de 6s<br/>Gancho · Detalhe · Fechamento"]:::midia

    ROTA -- "Gemini (rotação A→B→C)" --> GEM["1 clipe 10s em 9:16<br/>até 3 anexos ou prancha"]:::midia
    ROTA -- "Google Flow" --> FLW["2 cenas de 6s em 9:16<br/>9:16 / x1 · retry -T2"]:::midia
    ROTA -- "Local + voz Gemini" --> LG
    ROTA -- "Montagem Local" --> LOC["Motion Design Canvas + Fotos<br/>Voz Offline Kokoro / Android"]:::midia

    SBG & SBF & GEM & FLW --> VIS{"Análise Visual<br/>Quadros 15% / 50% / 85%"}:::decisao
    VIS -- "Indisponível" --> PAUSA["Pausa preservando clipe<br/>Sem gastar nova geração"]:::espera
    VIS -- "1ª reprovação" --> FIX["Corrige prompt com defeitos<br/>2ª tentativa no mesmo motor"]:::ia --> VIS
    VIS -- "2ª reprovação" --> FB{"Padrão + Local ativo?"}:::decisao
    FB -- "Sim" --> LOC
    FB -- "Não" --> ERR["ERRO preservando pacote"]:::espera
    VIS -- "Aprovado" --> AUDIO{"Clipe tem voz Gemini?"}:::decisao

    LG --> AUDIO
    AUDIO -- "Sim" --> WHISP["Auditoria Groq Whisper<br/>whisper-large-v3-turbo<br/>Idioma · Cobertura · CTA · Produto"]:::ia
    WHISP -- "Aprovada" --> TRIM["Apara silêncio inicial<br/>Preserva silêncio final + Legendas ASS"]:::midia
    WHISP -- "Reprovada / Indisponível" --> KOK["Substitui por Voz Offline<br/>Kokoro Dora/Alex (24 kHz)<br/>ou Android TTS (RAM ≤ 3,1 GB)"]:::midia
    AUDIO -- "Não (Flow / Local)" --> KOK

    LOC --> KOK
    TRIM & KOK --> MIX["FFmpegKit + MediaCodec H.264/AAC<br/>Capa (0,20s) + Foto Real + Trilha CC0 (-34 LUFS)<br/>Fechamento CONFIRA JÁ + Fade (0,22s)"]:::midia
    MIX --> VAL["Validação FFprobe: 1080×1920 · 30fps · 11–12s<br/>Exporta Movies/FabricaAfiliados/ + SHA-256"]:::resultado

    classDef app fill:#e0f2fe,stroke:#0284c7,color:#0c4a6e
    classDef decisao fill:#ede9fe,stroke:#7c3aed,color:#4c1d95
    classDef ia fill:#f3e8ff,stroke:#9333ea,color:#581c87
    classDef midia fill:#fce7f3,stroke:#db2777,color:#831843
    classDef espera fill:#fef3c7,stroke:#d97706,color:#78350f
    classDef resultado fill:#dcfce7,stroke:#16a34a,color:#14532d
```

---

## Fluxograma 3 — Modo Farmação e Modo Noturno

Como a Loopa garimpa ofertas de alta comissão de forma contínua — manualmente (com **popup flutuante**) ou automaticamente na janela noturna — respeitando limites rígidos de bateria, tempo e diversidade.

```mermaid
flowchart LR
    ORIG{"Origem da sessão"}:::decisao
    ORIG -- "Manual (Aba Produtos<br/>ou Popup Flutuante)" --> CFG["Limites combináveis:<br/>Bateria (5–95%) · Tempo (1–1440m)<br/>Qtd Total · Cotas por 12 tipos"]:::config
    ORIG -- "Modo Noturno<br/>(01:00–08:00 · 30 min)" --> NCFG["Config própria<br/>Busca simples ou<br/>Farmação noturna"]:::config

    CFG & NCFG --> FONTE{"Modo da API Shopee"}:::decisao
    FONTE -- "COM_API" --> API["GraphQL Catálogo Oficial<br/>Nota ≥ 4,7 · Vendas ≥ 20<br/>Score + Diversidade + Revalidação online"]:::app
    FONTE -- "SEM_API" --> SCR["Leitura via Acessibilidade<br/>Tendência / Mais Vendidos<br/>Página real do anúncio"]:::app

    API & SCR --> LIM{"Monitor 1s:<br/>Bateria / Tempo /<br/>Janela / Cota?"}:::decisao
    LIM -- "Limite atingido<br/>ou Parar" --> SALVAR["Transfere pool separado<br/>para AGUARDANDO_INICIO<br/>(sem perder candidatos)"]:::espera
    LIM -- "OK" --> OP{"Operação escolhida"}:::decisao
    OP -- "Só separar" --> SEP["Grava em EM ESPERA<br/>por loja (deduplicado)"]:::resultado
    OP -- "Buscar e produzir" --> PIPE["Produz 1 vídeo por vez<br/>até PRONTO (nunca publica)"]:::resultado

    classDef decisao fill:#ede9fe,stroke:#7c3aed,color:#4c1d95
    classDef config fill:#f3f4f6,stroke:#4b5563,color:#1f2937
    classDef app fill:#e0f2fe,stroke:#0284c7,color:#0c4a6e
    classDef espera fill:#fef3c7,stroke:#d97706,color:#78350f
    classDef resultado fill:#dcfce7,stroke:#16a34a,color:#14532d
```

---

## Fluxograma 4 — Publicação, Agenda, Postagem em Massa e Macro 19 passos

Fluxo exato desde a reserva de um vídeo aprovado (ou local validado no lote) até a conclusão da macro na interface oficial da Shopee.

```mermaid
flowchart TD
    subgraph ORIGEM["Disparo de Publicação"]
        P1["Agenda Diária<br/>1 a 30/dia · 08h15–22h45"]:::app
        P2["Aprovar e Iniciar Agora<br/>Reserva atômica PRONTO→EXECUTANDO"]:::humano
        P3["Postagem em Massa (Lote)<br/>Intervalo 120 ± 30s · Versões · Repetições<br/>Opcional: locais validados sem conferência"]:::app
    end

    P1 & P2 & P3 --> GUARDA{"Guarda Pré-Publicação<br/>Internet · Acessibilidade ·<br/>API oferta válida (se Com API)"}:::decisao
    GUARDA -- "Oferta inválida" --> DEV["Devolve para PRONTO<br/>sem horário · fila segue"]:::espera
    GUARDA -- "OK" --> TELA["Reserva Exclusiva de Tela<br/>Volume Mídia = 0 · Despertar Tela"]:::app
    TELA --> BLOQ{"Tela com PIN/Senha?"}:::decisao
    BLOQ -- "Sim" --> DESB["AGUARDA_DESBLOQUEIO"]:::espera
    BLOQ -- "Livre" --> M1["Preparo: Abre anúncio,<br/>confere título e renova curtida"]:::macro
    M1 --> M2["Galeria: Busca exata do álbum<br/>FabricaAfiliados + vídeo isolado"]:::macro
    M2 --> M3["Legenda: Preenche SEO, fecha teclado<br/>e máscara rl_overlay intacta"]:::macro
    M3 --> M4["Produto: Minhas Curtidas → Mais Recente<br/>Confere título + foto e vincula #1"]:::macro
    M4 --> M5["Rótulo IA: Ativa e valida visualmente<br/>via BoxDetector (8 estratégias)"]:::macro
    M5 --> MODE{"Preparar sem clicar<br/>em Publicar?"}:::decisao
    MODE -- "Sim" --> CONF1["Para no formulário<br/>CONFERIR_PUBLICACAO"]:::humano
    MODE -- "Não" --> POST["Executa botão Publicar<br/>+ Rolagem segura no feed Live e Vídeo"]:::macro
    POST --> CMAN{"Confirmação manual<br/>ligada?"}:::decisao
    CMAN -- "Sim" --> CONF1 --> PUB["PUBLICADO"]:::resultado
    CMAN -- "Não" --> PUB

    classDef humano fill:#fef3c7,stroke:#d97706,color:#78350f
    classDef app fill:#e0f2fe,stroke:#0284c7,color:#0c4a6e
    classDef decisao fill:#ede9fe,stroke:#7c3aed,color:#4c1d95
    classDef macro fill:#ffe4e6,stroke:#e11d48,color:#881337
    classDef espera fill:#fef3c7,stroke:#b45309,color:#78350f
    classDef resultado fill:#dcfce7,stroke:#16a34a,color:#14532d
```

---

## Baixar, instalar e primeiro uso

O APK mais recente é compilado automaticamente pelo GitHub Actions (após rodar toda a suíte de testes JVM) e publicado nas Releases:

- **Download direto:** [Releases (último APK — `ShopeeMachine.apk`)](https://github.com/pedrond654/Loopa/releases/latest)
- **Requisitos do aparelho:** Android 11 ou superior (`minSdk 30`), arquitetura `arm64-v8a` ou `x86_64`.
- **Perfis pré-calibrados inclusos (5 modelos):** **Redmi Note 8**, **Moto G54**, **Poco M6 Pro 4G**, **Redmi 13C** e **Galaxy A20** (cada perfil tem passos, coordenadas e templates independentes; outros celulares podem ser cadastrados e calibrados visualmente).

### Passo a passo de primeiro uso

1. **Chaves de IA (até 7 provedores simultâneos):** abra **Configurar Chaves de IA** e use **Testar e Salvar Conexão**. O app suporta **Gemini** nativo e 6 provedores compatíveis com `/v1/chat/completions` (**NVIDIA NIM**, **River**, **Cerebras**, **Groq**, **Cohere** e **OpenRouter**). Você escolhe o principal e os demais entram como fallback automático com **Circuit-Breaker** (cooldown de 5 min em HTTP 429/5xx/timeout). Todas as chaves ficam cifradas em **Android Keystore (AES-GCM)**.
2. **Permissões Operacionais & Modo Trabalho:** conclua acessibilidade (`ShopeeAutoPosterService`), bateria sem restrições, alarmes exatos, notificações, leitura de mídias e sobreposição de tela. Macros, calibração e início de produção exigem o **Modo Trabalho** conectado e respondendo.
3. **Apps Google (opcional se usar só Montagem Local):** deixe **Gemini** e/ou **Google Flow** instalados e logados no Android. Em **Configurar contas do Gemini**, cadastre os e-mails das contas conectadas para ativar a rotação cíclica (`A → B → C → A`). O app nunca armazena senhas.
4. **API de Afiliados Shopee (opcional):** por padrão o app roda em `SEM_API`. Em **API de Afiliados Shopee**, você pode testar e salvar seu `AppID`/`Secret` (cifrados localmente) para ativar catálogo oficial, guarda pré-publicação, Farmação por API e painel de **ROI / comissões**.
5. **Perfil de macro e modos de segurança:** confira **Escolher macro ativa**, **Preparar postagens sem clicar em Publicar** e o modo de confirmação antes de aprovar vídeos e ligar a agenda.

---

## Motores de geração, Storyboard e duração (11–12s)

| Método | Entrada / Pedido | Comportamento |
| --- | --- | --- |
| **Storyboard 2×3** | Fotos reais → 1 imagem vertical 2×3 (6 painéis) → vídeo | Geradores independentes de imagem e vídeo (4 combinações Gemini/Flow). Vídeo no Gemini gera 1 clipe com voz; no Flow gera 3 trechos de 6s (gancho, detalhe, fechamento) usando a mesma imagem salva com SHA-256. [Detalhes](docs/storyboard-combinado.md) |
| **Gemini** | Até 3 fotos (anexos múltiplos ou prancha) + prompt 9:16/10s | Rotação cíclica de contas com cota independente por conta; validação 9:16 e auditoria visual + voz Whisper. [Detalhes](docs/gemini-celular.md) |
| **Google Flow** | Foto exata por cena + prompt 9:16/x1 (2 cenas de 6s) | Projetos versionados por cena, retry automático `-T2` em falha reembolsada, pausa persistente em avisos de atividade incomum e download 720p (5,5–8,5s). [Detalhes](docs/google-flow-celular.md) |
| **Local + voz Gemini** | Áudio extraído do Gemini + fotos reais aprovadas | Audita a fala do Gemini via Groq Whisper; se aprovada, monta com fotos reais. Se o clipe visual do Gemini também passar na visão IA, pode ser preservado como versão extra para conferência. |
| **Montagem local** | 1 a 3 fotos reais do produto | Motion design em Canvas + FFmpeg, voz offline Kokoro/Android, legendas ASS e trilha CC0. Produtos com `ComplexidadeVisual.ALTA` podem ir direto para local no modo Padrão. |
| **Vídeo do celular** | Arquivo escolhido na conferência | Importa um MP4 existente com opção de preservar áudio e/ou legendas originais. |

- **Duração padronizada (11–12s):** novas montagens usam alvos determinísticos de **11,1 a 11,9s** alinhados a 30 fps (`DuracaoVideo`), validando exportação em **1080×1920 @ 30fps** dentro de **11 a 12s**. A locução nunca é cortada: admite ajuste moderado de ritmo (até 15%); falas longas demais exigem roteiro menor.
- **Capas e direção comercial:** suporte a **Sem capa** (padrão), **Ofertas Absurdas** (`#EE4D2D` + foto real) ou **Minha imagem da galeria** (0,20s iniciais), controle de foto real (canto/transições/fechamento/desligada), fechamento **CONFIRA JÁ** e roteamento opcional de **Roupas** (Storyboard com modelo ou padrão geral). Veja [Comerciais Ofertas Absurdas](docs/comerciais-ofertas-absurdas.md).
- **Retomada unificada:** todos os comandos **Começar** (`Começar`, `Começar selecionadas`, `Começar todas as filas`, `Começar loja`) também retomam erros sem vídeo e pausas elegíveis, preservando pacotes e recibos. Medidas físicas como `45 por 70 centímetros` não são confundidas com preço. Veja [Recuperação de início e reutilização](docs/recuperacao-inicio-e-reutilizacao.md).

---

## Vozes offline (Kokoro Dora/Alex), Groq Whisper e trilhas CC0

- **TTS Neural Offline (`Sherpa-ONNX 1.12.15` + `Kokoro-82M v1.0`):** em **Vozes offline · Dora e Alex**, escolha **Dora** (`pf_dora`, 42), **Alex** (`pm_alex`, 43), **Dora + Alex** (alternância por trecho) ou uma voz PT-BR offline do Android. Padrão: Dora, velocidade 1,00, ritmo Emocional (faixa 0,80–1,25). Sessões são serializadas por `Mutex` (estado global do eSpeak-NG), gravam WAV 24 kHz e liberam o modelo antes do FFmpeg. Em aparelhos com **≤ 3,1 GB de RAM** (ex.: Galaxy A20) ou `OutOfMemoryError`, alterna automaticamente para o TTS offline do Android. [Procedência e licenças](docs/vozes-offline.md).
- **Auditoria de voz (`Groq Whisper`):** reaproveita a chave do slot Groq com `whisper-large-v3-turbo` para conferir português, cobertura do roteiro, identidade do produto e integridade do CTA, além de fornecer timestamps palavra-a-palavra para aparar silêncio morto inicial (preservando o silêncio final) e sincronizar legendas ASS.
- **10 trilhas instrumentais CC0-1.0:** 5 composições originais do projeto + 5 faixas AERIS MUSIC em [`app/src/main/assets/musicas/`](app/src/main/assets/musicas/catalogo.json), escolhidas pelo clima da cena (`curioso`, `precisao`, `processo`, `tensao`, `conclusao`) e mixadas com ducking sob a voz (`-34 LUFS` fundo / `-16 LUFS` voz). [Pesquisa e licenças](docs/pesquisa-videos-e-musica.md).

---

## Farmação, Modo Noturno e Postagem em Massa

- **Modo Farmação ([`docs/farmacao.md`](docs/farmacao.md)):** em **Produtos → Configurar e acompanhar Farmação** (ou pelo **Popup flutuante** acionável de qualquer tela). Funciona em modo **Só separar produtos** ou **Buscar e produzir**, com limites combináveis de **bateria (5–95%)**, **tempo (1–1.440 min)**, **quantidade total** e **cotas por 12 tipos de produto**. Ao parar, salva os candidatos já separados no pool diretamente em `AGUARDANDO_INICIO`.
- **Modo Noturno ([`docs/modo-noturno.md`](docs/modo-noturno.md)):** vem desligado por padrão; janela configurável (padrão **01:00 às 08:00**, a cada 30 min) escolhendo entre busca simples ou **Farmação noturna** com subopções próprias. Sempre termina em `PRONTO` para conferência; nunca publica automaticamente.
- **Postagem em Massa ([`docs/postagem-em-massa.md`](docs/postagem-em-massa.md)):** em **Postar → Postagem em massa · intervalos variados**. Cadência independente da grade diária (padrão **120 ± 30s** após o término da postagem anterior), com pausa/retomada segura, **Postar locais validados sem conferência** (somente com recibo de evidência íntegra), **Postar duas ou mais versões separadamente** (posts derivados no schema v10) e **Repetir os mesmos vídeos neste lote** (1 a 100 repetições, limite 500 posts/lote, com intervalo mínimo por hash).

---

## Macro Shopee (19 passos), perfis e confirmação

- Toda automação/macro começa zerando o volume de mídia do celular (`VolumeAutomacao`).
- A macro padrão executa a preparação inicial do produto + **19 passos** com detecção híbrida de 8 estratégias (`BoxDetector`):
  1. Abre o anúncio, confere o título e renova a curtida (descurte, confirma e curte novamente para ir ao topo).
  2. Abre criação de vídeo, faz busca obrigatória do álbum exato `FabricaAfiliados` e exige o vídeo isolado com confirmação de seleção única.
  3. Preenche a legenda SEO, fecha teclado e máscara `rl_overlay` preservando o texto, abre **Minhas Curtidas → Mais Recente** e vincula o primeiro item conferindo título e foto.
  4. Confirma carrinho, ativa e valida visualmente o **Rótulo de IA** e executa a postagem (ou para antes de clicar em Publicar) seguida de rolagem segura no feed `Live e Vídeo`.
- **Três modos de resultado:**
  - **Preparar postagens sem clicar em Publicar** ligado → para no formulário em `CONFERIR_PUBLICACAO` e bloqueia outra preparação da agenda por cima.
  - **Pedir minha confirmação antes de postar** ligado → executa a macro e aguarda confirmação humana em `CONFERIR_PUBLICACAO`.
  - Ambos desligados (padrão) → registra `PUBLICADO` ao concluir a macro, distinguindo em `publicacaoObservada` que não há recibo/URL oficial retornado pela Shopee.
- **Agenda diária:** configurável de **1 a 30 publicações/dia** (padrão **15**, janela **08h15–22h45** com jitter determinístico). Tenta despertar tela com bloqueio não seguro; PIN/senha mantêm `AGUARDA_DESBLOQUEIO`. Veja [Agenda com tela apagada](docs/agendamento-tela-apagada.md).

---

## Compilar, testar e depurar localmente

| Dependência | Configuração |
| --- | --- |
| **JDK** | `17` |
| **Android SDK** | `compileSdk = 34` / `targetSdk = 34` / `minSdk = 30` (Android 11+) |
| **Gradle** | `8.11.1` (wrapper incluso com SHA-256) |
| **Python** | `3.12+` (biblioteca padrão, para preparar Kokoro e ferramentas ADB) |

### Compilar e instalar via ADB

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME="$HOME/Android/Sdk"

# 1. Baixar e verificar SHA-256 do Sherpa-ONNX 1.12.15 e Kokoro-82M (fora do Git)
python3 scripts/preparar_kokoro.py

# 2. Rodar testes unitários JVM e compilar APK debug + APK de testes
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest

# 3. Instalar no celular e reconectar o serviço de acessibilidade
adb -s <SERIAL> install -r app/build/outputs/apk/debug/app-debug.apk
./ativar_acessibilidade.sh <SERIAL>
```

### Depuração e inspeção de UI

```bash
# Logs da automação
adb -s <SERIAL> logcat -s FabricaAuto

# Dump da árvore de acessibilidade da Shopee (salva em files/arvore_com_shopee_br.json)
adb -s <SERIAL> shell am broadcast \
  -a br.fabricaafiliados.autonomo.CALIBRAR --es acao dump --es pacote com.shopee.br

# Calibração assistida de boxes em um novo modelo de celular
./calibrar.sh capturar <nome_do_box>
```

> **Atenção ao testar em aparelho de uso:** consulte [o guia de testes](docs/testes.md) antes de rodar testes instrumentados; há classes legadas que limpam o banco — execute sempre classes isoladas específicas. `saida/`, APKs, bancos locais, logs e credenciais são ignorados pelo Git.

---

## Índice completo da documentação

### Guias principais (raiz)

| Documento | Para que serve |
| --- | --- |
| **[`STACK.md`](STACK.md)** | **Mapa completo do que é usado em cada parte do projeto + guia prático para construir ou reaproveitar módulos em outra aplicação** |
| **[`WORKFLOW.md`](WORKFLOW.md)** | Guia passo a passo do produto à publicação, leitura de estados e pipeline de CI/CD |
| **[`ARQUITETURA.md`](ARQUITETURA.md)** | Componentes Kotlin, banco Room v11, migrações 1→11, máquina de estados e invariantes |
| **[`PROMPT_CONTINUACAO.md`](PROMPT_CONTINUACAO.md)** | Ponto de retomada técnico atual e regras de preservação de ambiente |
| **[`marca/README.md`](marca/README.md)** | Identidade visual da marca **Loopa** (cores, símbolo, tipografia Poppins e variantes) |

### Produção, vídeo, voz e IA (`docs/`)

| Documento | Assunto |
| --- | --- |
| [Storyboard combinado](docs/storyboard-combinado.md) | Fluxo 2×3 em 2 etapas com geradores independentes (Gemini/Flow) e roteiro UGC integrado |
| [Comerciais Ofertas Absurdas](docs/comerciais-ofertas-absurdas.md) | Direção POV, capas configuráveis, fotos no vídeo, roupas com modelo e pausas do Flow |
| [Direção visual e duração](docs/prompts-video.md) | Prompts, duração 11–12s, locução, legendas ASS e montagem FFmpegKit |
| [Vozes offline (Kokoro)](docs/vozes-offline.md) | Sherpa-ONNX 1.12.15, Kokoro-82M (Dora/Alex), fallback Android TTS e licenças |
| [Pesquisa de vídeos e música](docs/pesquisa-videos-e-musica.md) | Diretrizes Shopee/Google e catálogo das 10 trilhas instrumentais CC0-1.0 |
| [Ordem dos geradores](docs/ordem-geracao.md) | Prioridade, sincronização de pendentes, rotação de contas e auto-correção de conteúdo |
| [Gemini no celular](docs/gemini-celular.md) | Contas cíclicas, anexos múltiplos/prancha, cotas, retomada e Whisper |
| [Google Flow no celular](docs/google-flow-celular.md) | Automação de interface, 9:16/x1, downloads e recuperação |
| [Fila manual e revisão visual](docs/fila-manual-e-revisao-visual.md) | Início manual, fila sequencial, análise de quadros e segunda tentativa |
| [Recuperação de início e reutilização (MIT)](docs/recuperacao-inicio-e-reutilizacao.md) | Contrato transacional unificado de **Começar**, medidas físicas e portabilidade |

### Descoberta, API Shopee e publicação (`docs/`)

| Documento | Assunto |
| --- | --- |
| [Modo Farmação](docs/farmacao.md) | Busca por API ou interface, score, diversidade por 12 categorias, limites e popup flutuante |
| [Modo Noturno](docs/modo-noturno.md) | Janela noturna, busca simples vs Farmação noturna e critérios |
| [Postagem em massa](docs/postagem-em-massa.md) | Lotes com intervalos variados, locais validados, versões derivadas e repetições |
| [API de Afiliados Shopee](docs/api-afiliados-shopee.md) | Modos `SEM_API`/`COM_API`, GraphQL SHA-256, guarda pré-publicação e ROI |
| [Ofertas externas via ADB](docs/ofertas-externas-adb.md) | Alimentador opcional no PC em Python (JSON/CSV) via broadcast ADB |
| [Agenda com tela apagada](docs/agendamento-tela-apagada.md) | Despertar, bloqueio seguro e reserva exclusiva de tela |
| [Seleção de álbum na Shopee](docs/selecao-album-shopee.md) | Busca obrigatória do álbum `FabricaAfiliados` e seleção única |
| [Reinício da Shopee e curtida](docs/reinicio-shopee.md) | Home, estabilidade da curtida e proteção de execuções interrompidas |
| [Legenda bloqueando publicação](docs/legenda-bloqueando-publicacao.md) | Tratamento de `rl_overlay`, `OK` exato e screenshots serializados |

### Testes, registros históricos e ideias futuras (`docs/`)

| Documento | Assunto |
| --- | --- |
| [Guia de testes e validação](docs/testes.md) | Suíte JVM, testes instrumentados isolados, flags opt-in e histórico de validações |
| [Produção e conferência (21/11)](docs/ajustes-producao-e-conferencia.md) | Registro consolidado de controles e provas de 21/11/2026 |
| [Registros históricos até 20/11](docs/historico-continuacao-2026-11-20.md) | Checkpoint anterior; veja também [homologação do Flow](docs/homologacao-flow-autonomo.md), [meta do Flow](docs/meta-flow-autonomo.md), [auditoria](docs/correcoes-auditoria.md) e [galeria/rótulo IA](docs/galeria-e-rotulo-ia.md) |
| [Ideias futuras](docs/voz-gemini-tts-futuro.md) | Propostas não implementadas: [Voz Gemini TTS](docs/voz-gemini-tts-futuro.md) e [Geração de cenas com Qwen/Wan](docs/geracao-cenas-qwen-futuro.md) |
