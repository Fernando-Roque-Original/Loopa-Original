# Loopa · ShopeeMachine · do produto à publicação

**Guia para quem está chegando** · Revisado em **`02/12/2026`**

O **Loopa** (`ShopeeMachine`) transforma anúncios da Shopee em vídeos verticais (1080×1920, 11–12s), organiza a conferência humana e executa a postagem diretamente no Android. Você escolhe os produtos (manualmente, pela bolha `+ Loopa`, pela **Farmação** ou pelo **Modo Noturno**), autoriza a produção e decide como publicar (Agenda diária, Ação imediata ou **Postagem em massa**).

> **Quer ver exatamente o que é usado em cada módulo para criar sua própria aplicação?** Leia **[`STACK.md`](STACK.md)** · **Código e docs sob [licença MIT](LICENSE).**

**Navegação:** [1. Fluxograma geral](#1-fluxograma-geral) · [2. Primeiro uso](#2-antes-do-primeiro-produto) · [3. Produção](#3-como-o-vídeo-é-produzido) · [4. Conferência](#4-a-decisão-humana) · [5. Publicação e Lote](#5-como-a-publicação-funciona) · [6. Farmação e Modo Noturno](#6-farmação-e-modo-noturno) · [7. API Shopee e ROI](#7-api-de-afiliados-shopee-e-roi-opcional) · [8. Fila e recuperação](#8-como-ler-a-fila-e-resolver-pendências) · [9. Código](#9-onde-cada-parte-mora) · [10. Do código ao APK](#10-do-código-ao-apk)

---

## 1. Fluxograma geral

Azul indica trabalho do app; amarelo, decisão ou ação humana; verde, resultado; roxo, configuração.

```mermaid
flowchart TD
    CONFIG["Configurar até 7 IAs, permissões,<br/>API opcional e perfil do celular"]:::config
    LINK["Compartilhar, colar link, bolha + Loopa<br/>ou alimentador ADB"]:::humano
    ESPERA["EM ESPERA (AGUARDANDO_INICIO)<br/>Agrupado por loja"]:::app
    INICIO["Tocar em Começar / Começar selecionadas<br/>(também retoma erros e pausas elegíveis)"]:::humano
    FARM["Farmação / Modo Noturno opcional<br/>API Shopee ou Tendência/Mais Vendidos"]:::app
    FILA["Fila sequencial (WorkManager)<br/>Um vídeo por vez"]:::app
    DADOS["Extrair anúncio e fotos<br/>Roteiro UGC, legenda SEO e climas<br/>Auto-correção até 6 tentativas"]:::app
    MOTOR["Gerar com Storyboard 2×3, Gemini,<br/>Flow, Local + voz Gemini ou Local"]:::app
    MP4["Montar MP4 1080×1920 · 11–12s<br/>Kokoro/Whisper, ASS, trilha CC0 e capa"]:::app
    PRONTO["PRONTO<br/>Disponível para conferência"]:::resultado
    REVISAO{"Conferir ou liberar<br/>local validado no lote?"}:::humano
    REFAZER["Refazer vídeo / Trocar motor"]:::humano
    IMPORTAR["Importar vídeo ou<br/>remontar clima/voz com fotos"]:::humano
    DESCARTAR["Descartar"]:::humano
    ACAO{"Como deseja publicar?"}:::humano
    AGENDA["Agenda diária (1–30/dia)<br/>08h15–22h45"]:::app
    AGORA["Aprovar e iniciar agora"]:::humano
    LOTE["Postagem em massa<br/>120 ± 30s · Versões · Repetições"]:::app
    MACRO["Executar Macro Shopee (19 passos)<br/>Curtida, álbum, legenda, produto e rótulo IA"]:::app
    MODO{"Preparar sem publicar<br/>está ligado?"}:::config
    FORM["Revisar formulário na Shopee<br/>Publicar manualmente e confirmar"]:::humano
    POST["Macro executa Publicar<br/>+ Rolagem segura no feed"]:::app
    CONF{"Confirmação manual<br/>está ligada?"}:::config
    CONFERIR["Conferir na Shopee<br/>Confirmar no app"]:::humano
    FIM["PUBLICADO<br/>+ Sincronização de ROI"]:::resultado

    CONFIG --> LINK --> ESPERA --> INICIO --> FILA
    CONFIG -. "se ativado" .-> FARM
    FARM -. "Só separar" .-> ESPERA
    FARM -. "Buscar e produzir" .-> FILA
    FILA --> DADOS --> MOTOR --> MP4 --> PRONTO --> REVISAO
    REVISAO -- "Gerar novamente" --> REFAZER --> MOTOR
    REVISAO -- "Importar ou remontar" --> IMPORTAR --> MP4
    REVISAO -- "Descartar" --> DESCARTAR
    REVISAO -- "Aprovar / Liberar local" --> ACAO
    ACAO -- "Agenda" --> AGENDA --> MACRO
    ACAO -- "Agora" --> AGORA --> MACRO
    ACAO -- "Lote" --> LOTE --> MACRO
    MACRO --> MODO
    MODO -- "Sim" --> FORM --> FIM
    MODO -- "Não" --> POST --> CONF
    CONF -- "Sim" --> CONFERIR --> FIM
    CONF -- "Não" --> FIM

    classDef app fill:#e0f2fe,stroke:#0369a1,color:#0c4a6e
    classDef humano fill:#fef3c7,stroke:#b45309,color:#78350f
    classDef resultado fill:#dcfce7,stroke:#15803d,color:#14532d
    classDef config fill:#ede9fe,stroke:#7c3aed,color:#4c1d95
```

---

## 2. Antes do primeiro produto

| Preparação | Para que serve |
| --- | --- |
| Instalar o [APK mais recente](https://github.com/pedrond654/Loopa/releases/latest) | Executar o app no Android 11 ou superior (`minSdk 30`) |
| **Configurar Chaves de IA → Testar e Salvar Conexão** | Até **7 provedores simultâneos** (Gemini, NVIDIA NIM, River, Cerebras, Groq, Cohere e OpenRouter) com fallback automático e Circuit-Breaker (5 min). A chave Groq também ativa a auditoria de voz com **Groq Whisper** |
| **Permissões Operacionais do Android** | Acessibilidade, bateria sem restrições, alarmes exatos, notificações, leitura de mídias e sobreposição de tela |
| **Modo Trabalho** | Confirmar que o serviço de acessibilidade (`ShopeeAutoPosterService`) está conectado e respondendo; obrigatório para macros, calibração e produção |
| Conectar Shopee e apps Google desejados | Login pronto na Shopee e, se usar geração remota, no **Gemini** e/ou **Google Flow** (cadastre e-mails em **Configurar contas do Gemini** para rodízio cíclico) |
| **API de Afiliados Shopee (opcional)** | Configurar `AppID`/`Secret` (cifrados no Android Keystore) para catálogo oficial, guarda pré-publicação, Farmação via API e ROI |
| Configurar **Ordem**, **Storyboard**, **Capa** e **Vozes offline** | Definir prioridades de motores, combinações do Storyboard 2×3, capa inicial e voz Kokoro (Dora/Alex) |
| **Escolher macro ativa** e conferir calibração | Perfis inclusos: **Redmi Note 8**, **Moto G54**, **Poco M6 Pro 4G**, **Redmi 13C** e **Galaxy A20** (ou cadastrar/calibrar outro modelo) |

> **Duas conexões distintas:** as chaves de API (cifradas via Android Keystore) atendem roteiro, visão multimodal e Whisper. As contas conectadas nos aplicativos Gemini/Flow atendem a geração de vídeo na interface do celular. O app nunca armazena senhas de contas Google.

---

## 3. Como o vídeo é produzido

### Entrada, bolha e fila unificada

Compartilhe um anúncio da Shopee com o **Loopa**, cole o link no painel, toque na **bolha `+ Loopa`** (no anúncio ou na vitrine de uma loja inteira) ou envie ofertas via ADB. Tudo entra em **EM ESPERA (`AGUARDANDO_INICIO`)** agrupado por loja.

Todos os comandos **Começar** (`Começar`, `Começar selecionadas`, `Começar todas as filas`, `Começar loja`) autorizam itens em espera e **também retomam erros sem vídeo e pausas elegíveis**, preservando pacotes e recibos. A produção executa **um vídeo por vez** (FIFO).

### Extração, triagem multimodal e conformidade

1. Extrai dados via API oficial Shopee (quando `COM_API`) ou via OkHttp + Jsoup (`SEM_API`), bloqueando produtos indisponíveis.
2. Seleciona até 3 fotos coerentes da mesma variante (descartando rostos, banners e screenshots com preço) e lê especificações legíveis nas fotos quando faltam na descrição.
3. Escreve roteiro UGC (20–24 palavras, gancho + detalhe comprovado + `Clica no carrinho.` uma única vez), legenda SEO (≤ 149 caracteres, 2–3 hashtags, zero emojis/preços) e climas por cena. Medidas físicas como `45 por 70 centímetros` são preservadas sem serem confundidas com preço.
4. Se houver falha de validação no texto/cenas, o app tenta **auto-correção** em até 2 tentativas por provedor e 6 no total, avançando pela cadeia de IAs configuradas.

### Motores de vídeo

| Método | Entrada | Entrega para montagem |
| --- | --- | --- |
| **Storyboard 2×3** | Fotos reais → 1 imagem 2×3 (6 painéis) no Gemini ou Flow | **Vídeo no Gemini:** 1 clipe com voz PT-BR · **Vídeo no Flow:** 3 trechos de 6s (gancho, detalhe, fechamento) usando a mesma imagem salva com SHA-256 |
| **Gemini** | Até 3 fotos (múltiplos anexos ou prancha) + prompt 9:16/10s | 1 clipe vertical (rotação cíclica de contas A→B→C com espera individual de cota) |
| **Google Flow** | Foto exata por cena + prompt 9:16/x1 | 2 cenas de 6s (aceita 5,5–8,5s no download 720p; retry `-T2` em falha reembolsada) |
| **Local + voz Gemini** | Áudio do Gemini auditado + fotos reais | Montagem local com voz real do Gemini; se o clipe visual do Gemini passar na IA, fica salvo como versão separada para conferência |
| **Montagem local** | 1 a 3 fotos reais | Apresentação animada em Canvas + FFmpeg com voz offline Kokoro/Android |
| **Vídeo do celular** | Arquivo MP4 da galeria | Importação com opção de manter áudio e/ou legendas originais |

Produtos com **`ComplexidadeVisual.ALTA`** (kits numerosos, eletrônicos com muitos botões) podem ser roteados automaticamente para montagem local quando o modo é **Padrão**.

### Análise visual e auditoria de voz

```mermaid
flowchart TD
    CLIP["Clipe remoto recebido"]:::app --> ANALISE{"Análise visual disponível?<br/>(Quadros 15%, 50%, 85%)"}:::decisao
    ANALISE -- "Não" --> PAUSA["Preservar clipe e pausar<br/>Sem nova geração"]:::espera
    ANALISE -- "Sim" --> FIEL{"Produto fiel nas cenas?"}:::decisao
    FIEL -- "Não" --> PRIMEIRA{"1ª reprovação?"}:::decisao
    PRIMEIRA -- "Sim" --> CORRIGIR["Corrigir prompt com defeitos<br/>2ª tentativa no mesmo motor"]:::app --> CLIP
    PRIMEIRA -- "Não" --> PERMITE{"Padrão + Local ativo?"}:::decisao
    PERMITE -- "Sim" --> FOTOS["Fallback: Montagem local"]:::app --> VOZ
    PERMITE -- "Não" --> ERRO["Parar e preservar pacote"]:::espera
    FIEL -- "Sim" --> VOZ{"Clipe usa voz Gemini?"}:::decisao
    VOZ -- "Sim" --> WHISP["Auditoria Groq Whisper<br/>Idioma · Cobertura · Produto · CTA"]:::decisao
    WHISP -- "Aprovada" --> MONTAR["Montar MP4 1080×1920 · 11–12s<br/>Capa + Legendas ASS + Trilha CC0"]:::resultado
    WHISP -- "Reprovada / Offline" --> KOK["Aplicar Voz Offline Kokoro/Android"]:::app --> MONTAR
    VOZ -- "Não" --> KOK

    classDef app fill:#e0f2fe,stroke:#0369a1,color:#0c4a6e
    classDef decisao fill:#ede9fe,stroke:#7c3aed,color:#4c1d95
    classDef espera fill:#fef3c7,stroke:#b45309,color:#78350f
    classDef resultado fill:#dcfce7,stroke:#15803d,color:#14532d
```

### Montagem final (11–12 segundos)

O `VideoRenderEngine` exporta MP4 **1080×1920 @ 30 fps** com duração validada entre **11,0 e 12,0 segundos** (alvos determinísticos de `11,1s` a `11,9s` em `DuracaoVideo`), locução completa (ajuste máximo de 15%, nunca cortada), capa inicial opcional (0,20s), foto real configurável, legendas ASS (quando ativadas), fechamento **CONFIRA JÁ** com fade (0,22s) e uma das **10 trilhas instrumentais CC0-1.0** mixada sob a voz (`-34 LUFS`). O silêncio inicial morto é aparado; o silêncio final após o CTA é preservado.

---

## 4. A decisão humana

Na conferência (`ConferenciaActivity`), assista ao vídeo e revise produto, fotos, fala e legenda.

| Ação na conferência | O que acontece |
| --- | --- |
| **Aprovar para agenda** | Promove para `APROVADO`; com a agenda ligada, recebe horário na grade diária |
| **Aprovar e iniciar agora** | Reserva atomicamente `PRONTO → EXECUTANDO` e inicia a publicação imediata |
| **Postar duas ou mais versões separadamente** | Cria posts derivados independentes (ex.: versão local + versão Gemini preservada) e os disponibiliza na Postagem em Massa |
| **Preparar outra postagem deste vídeo** | Cria novo post derivado de um vídeo já publicado preservando o histórico |
| **Gerar outro vídeo** | Escolhe Padrão, Storyboard, Gemini, Flow, Local + voz Gemini ou Local preservando as fotos |
| **Editar clima por cena e remontar com fotos reais** | Remonta localmente com a voz/climas configurados e pede nova conferência |
| **Escolher vídeo do celular** | Importa arquivo local e devolve para conferência |
| **Descartar** | Move para `DESCARTADO` fora do fluxo ativo |

---

## 5. Como a publicação funciona

### Três caminhos de disparo

1. **Agenda diária:** configurável de **1 a 30 postagens/dia** (padrão **15**, entre **08h15 e 22h45** com jitter determinístico no fuso configurado). Publicações imediatas entram na contagem.
2. **Ação imediata:** iniciada diretamente na conferência.
3. **Postagem em massa (`PostagemMassaActivity`):** cadência própria independente da grade diária (padrão **120 ± 30s** após o término da postagem anterior), com pausa/retomada segura e:
   - **Postar locais validados sem conferência:** dispensa conferência individual apenas para montagens locais `PRONTO` com evidência íntegra (`LiberacaoLocal`), mantendo a conferência para vídeos remotos.
   - **Repetir os mesmos vídeos neste lote:** 1 a 100 repetições por vídeo (teto 500 posts/lote), intervalo mínimo entre conclusões do mesmo SHA-256, começando desligado em cada novo lote. Veja [Postagem em massa](docs/postagem-em-massa.md).

### O que a macro de 19 passos faz

Toda automação começa zerando o volume de mídia (`VolumeAutomacao`). A macro padrão:

1. Abre o anúncio, confere o título e renova a curtida (descurte, confirma e curte novamente).
2. Abre criação de vídeo, faz busca obrigatória do álbum exato `FabricaAfiliados` e exige o vídeo isolado com seleção única confirmada.
3. Preenche a legenda, fecha teclado e máscara `rl_overlay` confirmando texto intacto.
4. Abre **Minhas Curtidas → Mais Recente**, confere título e foto do primeiro produto e vincula sem pesquisar pelo nome.
5. Confirma carrinho e **Rótulo de IA** ativo, executa o modo escolhido e, ao publicar, realiza rolagem segura no feed `Live e Vídeo` fechando eventuais popups de compartilhamento (inclusive WhatsApp).

### Três modos de confirmação

| Configuração | Onde a automação termina | Próxima ação |
| --- | --- | --- |
| **Preparar postagens sem clicar em Publicar** ligado | Formulário pronto (`CONFERIR_PUBLICACAO`) | Revisar na Shopee, publicar manualmente e confirmar no app |
| Sem publicar desligado + **Pedir minha confirmação antes de postar** ligado | Após toques de postagem (`CONFERIR_PUBLICACAO`) | Conferir na Shopee e confirmar no app |
| Ambos desligados (padrão) | Registra `PUBLICADO` ao concluir | Conferir conforme sua rotina (`publicacaoObservada` distingue o caso) |

---

## 6. Farmação e Modo Noturno

- **Modo Farmação ([`docs/farmacao.md`](docs/farmacao.md)):** acessível em **Produtos** ou pelo **Popup flutuante** em qualquer tela. Escolhe entre **Só separar produtos** ou **Buscar e produzir**, com limites combináveis de **bateria (5–95%)**, **tempo (1–1.440 min)**, **quantidade total** e **cotas por 12 categorias**. Ao parar, candidatos já separados no pool podem ser salvos diretamente em `AGUARDANDO_INICIO`.
- **Modo Noturno ([`docs/modo-noturno.md`](docs/modo-noturno.md)):** vem desligado; janela padrão **01:00–08:00** a cada 30 min (última busca às 07:30). Permite escolher busca simples ou **Usar Farmação no modo noturno** com limites próprios e parada automática no fim da janela.

```mermaid
flowchart LR
    TRIG["Alarme Noturno<br/>ou Início Manual"] --> LIVRE{"Celular e fila livres?"}
    LIVRE -- "Não" --> PULAR["Pular horário<br/>(sem acumular)"]
    LIVRE -- "Sim" --> SRC{"API Shopee ativa?"}
    SRC -- "Sim" --> API["Catálogo GraphQL<br/>Nota ≥ 4,7 · Vendas ≥ 20<br/>Diversidade + Revalidação"]
    SRC -- "Não" --> SCR["Leitura Tendência /<br/>Mais Vendidos"]
    API & SCR --> MODO{"Só separar ou<br/>Produzir?"}
    MODO -- "Só separar" --> WAIT["AGUARDANDO_INICIO<br/>(Fila por loja)"]
    MODO -- "Produzir" --> PRONTO["PRONTO<br/>(Conferência humana)"]

    style PRONTO fill:#dcfce7,stroke:#15803d,color:#14532d
    style LIVRE fill:#fef3c7,stroke:#b45309,color:#78350f
```

---

## 7. API de Afiliados Shopee e ROI (opcional)

Em **API de Afiliados Shopee**, teste e salve `AppID`/`Secret` (cifrados via Android Keystore) e alterne para **Com API** (voltar para **Sem API** é imediato):

- Usa título, capa, galeria e descrição do catálogo oficial (`ExtracaoHibridaShopee`), com garimpo por HTTP em background.
- Antes de reservar a tela para publicar, `GuardaPublicacaoShopee` revalida a oferta sem cache; oferta expirada devolve o item para `PRONTO` sem gastar horário.
- `SincronizadorShopee` (manual ou opcional a cada 12h) importa conversões (`ConversaoShopee`) e alimenta o painel de **ROI** e padrões vencedores do Radar. Veja [API de Afiliados Shopee](docs/api-afiliados-shopee.md).

---

## 8. Como ler a fila e resolver pendências

| Grupo no painel | Estados Room | Significado / Ação |
| --- | --- | --- |
| **Em espera** | `AGUARDANDO_INICIO` | Link salvo; toque em **Começar** (ou selecione lojas) para autorizar |
| **Em produção / executando** | `PENDENTE`, `PREPARANDO`, `AGUARDANDO_FLOW`, `MONTANDO_FLOW`, `IMPORTANDO_VIDEO`, `EXECUTANDO` | Fila sequencial em andamento (1 vídeo por vez) ou macro executando |
| **Conferência e atenção** | `PRONTO` | Assistir e decidir (aprovar, versões, refazer, remontar, descartar) |
| **Conferência e atenção** | `AGUARDA_DESBLOQUEIO` | Desbloquear PIN/senha do aparelho |
| **Conferência e atenção** | `CONFERIR_PUBLICACAO` | Revisar formulário ou confirmar postagem na Shopee |
| **Conferência e atenção** | `ERRO` | Ler motivo; **Começar** retoma automaticamente erros elegíveis preservando pacotes |
| **Agendados e aprovados** | `APROVADO`, `AGENDADO` | Aprovado aguardando distribuição ou horário |
| **Publicados** | `PUBLICADO` | Concluído conforme modo de confirmação |
| **Descartados** | `DESCARTADO`, `CANCELADO` | Fora do fluxo ativo |

---

## 9. Onde cada parte mora

Todos os **155 arquivos principais** ficam em [`app/src/main/java/br/fabricaafiliados/autonomo/`](app/src/main/java/br/fabricaafiliados/autonomo/). Para o mapa detalhado de bibliotecas e como reutilizar cada peça em outro app, consulte **[`STACK.md`](STACK.md)**.

| Parte do fluxo | Arquivos principais |
| --- | --- |
| Painel, tema, overlays e entrada | `PainelActivity`, `SetupWizardActivity`, `TemaApp`, `BolhaShopee`, `ShopeeShareReceiverActivity`, `ImportacaoLojaShopee` |
| Banco Room v10 e fila sequencial | `Dados`, `FilaLocal` (`ProducaoWorker`), `LimpezaArmazenamento` |
| Extração, API Shopee e conformidade | `ExtratorShopee`, `ShopeeGraphql`, `ClienteShopeeApi`, `ExtracaoHibridaShopee`, `FiltroRelevanciaProduto`, `SanitizadorComercial` |
| 7 Slots IA, visão e auto-correção | `ClienteIa`, `FallbackIa`, `RecuperacaoConteudoUgc`, `InteligenciaMultimodalIa`, `ConteudoUgc`, `RoteiroUgc`, `FotosBase` |
| Motores de vídeo e Storyboard 2×3 | `OrdemGeracao`, `MetodoGeracao`, `FlowRepositorio`, `StoryboardAutomatico`, `GeminiAutomatico`, `FlowAutomatico`, `SessaoFlow` |
| Voz offline, Whisper e montagem | `Narrador`, `GroqWhisper`, `MontagemFlowWorker`, `VideoRenderEngine`, `MotionDesignLocal`, `TrilhaInstrumental`, `DuracaoVideo`, `CapaOfertasAbsurdas` |
| Conferência, versões e liberação local | `ConferenciaActivity`, `VersoesPostagemActivity`, `LiberacaoLocal`, `PostsDerivados`, `ImportacaoVideo` |
| Farmação, Radar, Noturno e ROI | `FarmacaoService`, `ModoFarmacao`, `PopupFarmacaoOverlay`, `ModoNoturno`, `GarimpoShopeeApi`, `RadarActivity`, `SincronizadorShopee`, `RoiShopee` |
| Agenda, Postagem em Massa e Macro | `Agenda`, `PostagemEmMassa`, `Publicacao`, `ShopeeAutoPosterService`, `MacroEngine`, `MacroPadraoShopee`, `BoxDetector`, `EdicaoLegendaShopee` |

---

## 10. Do código ao APK

O workflow [`.github/workflows/publicar-apk.yml`](.github/workflows/publicar-apk.yml) compila, testa e publica automaticamente o APK a cada push na `main` ou disparo manual:

```mermaid
flowchart LR
    PUSH["Push na main<br/>ou workflow_dispatch"] --> ENV["GitHub Actions<br/>Ubuntu · JDK 17 · Python 3.12"]
    ENV --> KOK["python3 scripts/preparar_kokoro.py<br/>Baixa e valida SHA-256"]
    KOK --> TEST["./gradlew :app:testDebugUnitTest<br/>Suíte JVM completa"]
    TEST --> BUILD["./gradlew :app:assembleDebug<br/>Gera ShopeeMachine.apk"]
    BUILD --> REL["GitHub Releases (latest)<br/>softprops/action-gh-release@v2"]
    REL --> AND["Instalar no Android 11+<br/>5 perfis pré-calibrados"]

    style TEST fill:#e0f2fe,stroke:#0369a1,color:#0c4a6e
    style REL fill:#dcfce7,stroke:#15803d,color:#14532d
```

Testes unitários JVM rodam no CI antes de publicar a release; testes instrumentados de interface e validações em aparelho continuam sendo executados localmente conforme [`docs/testes.md`](docs/testes.md).

### Referências rápidas

- **[`STACK.md`](STACK.md)** — O que é usado em cada parte do projeto + guia de reutilização.
- **[`README.md`](README.md)** — Visão geral com 4 fluxogramas completos e índice de toda a documentação.
- **[`ARQUITETURA.md`](ARQUITETURA.md)** — Esquema Room v10, migrações 1→10 e invariantes.
- **[`docs/recuperacao-inicio-e-reutilizacao.md`](docs/recuperacao-inicio-e-reutilizacao.md)** — Contrato transacional de início e portabilidade MIT.
- **[`docs/testes.md`](docs/testes.md)** — Guia de validação JVM e aparelho.
