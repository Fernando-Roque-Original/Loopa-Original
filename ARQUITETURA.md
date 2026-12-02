# Arquitetura do aplicativo Android (`Loopa` / `ShopeeMachine`)

**Estado da implementação revisado em `02/12/2026`.** O [README](README.md) descreve a operação com fluxogramas; o [guia de stack (`STACK.md`)](STACK.md) detalha bibliotecas, APIs Android, versões e como reaproveitar módulos em outro projeto; e o [workflow (`WORKFLOW.md`)](WORKFLOW.md) guia o uso ponta a ponta.

Os executores operam as interfaces nativas do Google (Gemini / Flow) e da Shopee diretamente no Android; a geração de roteiro, visão multimodal e auditoria de voz usam os provedores de IA configurados; a síntese de voz offline (Kokoro-82M) e a renderização de vídeo (FFmpegKit + MediaCodec) rodam localmente no aparelho.

---

## 1. Mapa de componentes Kotlin

Todos os **155 arquivos principais** ficam em [`app/src/main/java/br/fabricaafiliados/autonomo/`](app/src/main/java/br/fabricaafiliados/autonomo/).

| Domínio / Responsabilidade | Implementações principais |
| --- | --- |
| **UI, Painel, Tema & Overlays** | `PainelActivity`, `SetupWizardActivity`, `TemaApp`, `BolhaShopee`, `PopupTrabalhoOverlay`, `PopupFarmacaoOverlay`, `CalibracaoOverlayView`, `DialogoProdutosLoja` |
| **Ingestão, Deduplicação & Extração** | `ShopeeShareReceiverActivity`, `FilaCompartilhamento`, `LinkShopee`, `ExtratorShopee`, `ExtracaoHibridaShopee`, `PaginaProdutoShopee`, `PaginaLojaShopee`, `ImportacaoLojaShopee`, `ExternalOfferReceiver` |
| **API Oficial Shopee & ROI** | `ConfigShopeeApi`, `ShopeeGraphql`, `ClienteShopeeApi`, `GuardaPublicacaoShopee`, `SincronizadorShopee`, `RoiShopee`, `RoiShopeeActivity`, `ShopeeApiActivity` |
| **Banco Room v11 & Fila Transacional** | `Dados` (`FabricaDb`, `FabricaDao`, migrações `1→11`), `FilaLocal` (`ProducaoWorker`), `AgrupamentoFila`, `LimpezaArmazenamento` |
| **Segurança & Credenciais** | `Segredos` (`AndroidKeyStore` AES-GCM + AAD), `Configuracoes`, `Conectividade`, `VolumeAutomacao` |
| **IA Multi-provedor, Conformidade & Visão** | `ClienteIa`, `FallbackIa` (`SlotIa` 7 provedores, `OrdemProvedoresIa`, `CircuitBreakerIa`), `InteligenciaMultimodalIa`, `RecuperacaoConteudoUgc`, `ConteudoUgc`, `RoteiroUgc`, `FotosBase`, `FiltroRelevanciaProduto`, `SanitizadorComercial`, `LinguagemProduto`, `FidelidadeVisual`, `AnaliseVideoProduto`, `RevisaoVisual` |
| **Ordem, Motores & Storyboard 2×3** | `OrdemGeracao` (`ComplexidadeVisual`), `MetodoGeracao`, `FlowRepositorio`, `DirecaoComercial`, `NivelCriatividade`, `PromptFlow`, `StoryboardAutomatico`, `StoryboardImagemGemini`, `StoryboardFatiador`, `StoryboardUgc`, `PlanoStoryboard`, `StoryboardStore`, `DownloadsImagemStoryboard` |
| **Executores Google (Gemini & Flow)** | `GeminiAutomatico`, `EnvioGemini`, `ReferenciasGemini`, `ContasGemini`, `CotaGemini`, `EditorContasGemini`, `FlowAutomatico`, `FlowInterface`, `ControlesFlow`, `ContasFlow`, `RecusaFlow`, `RecursosFlow`, `LimpezaFlow`, `SessaoFlow`, `FlowAutoStore`, `FlowDownloads`, `FlowActivity` |
| **Voz Offline, Whisper & Renderização** | `Narrador` (`ModelosKokoro`), `ConfigVoz`, `PlanoNarracao`, `NarracaoRepositorio`, `VozActivity`, `GroqWhisper` (`AuditoriaVozGemini`), `CorrecaoNarracao`, `RemontagemVoz`, `MontagemFlowWorker`, `VideoRenderEngine`, `MotionDesignLocal` (`LegendasAss`), `SincronizadorLegendaVoz`, `DuracaoVideo`, `RitmoCenas`, `TrilhaInstrumental`, `CapaOfertasAbsurdas`, `CapasVideo`, `VerificadorVideoProduto` |
| **Conferência, Versões & Liberação Local** | `ConferenciaActivity`, `ConclusaoVideo`, `ImportacaoVideo`, `LiberacaoLocal`, `PostsDerivados`, `CandidatosVideo`, `VersoesPostagemActivity` |
| **Farmação, Radar & Modo Noturno** | `FarmacaoActivity`, `FarmacaoService`, `ModoFarmacao`, `PoliticaFarmacao`, `GarimpoShopeeApi`, `GarimpoCatalogo`, `InteligenciaOfertasShopee`, `RadarActivity`, `ModoNoturno`, `AgendaNoturna`, `GarimpoNoturno`, `RankingNoturno`, `LinkNoturnoActivity` |
| **Agenda, Postagem em Massa & Despertar** | `Agenda`, `AgendaActivity`, `ResumoAgenda`, `DespertarAgenda`, `ReservaTelaPublicacao`, `GuardiaoServico`, `PostagemEmMassa`, `PlanoPostagemMassa`, `PostagemMassaActivity` |
| **Automação de UI & Macro Shopee** | `Publicacao`, `ShopeeAutoPosterService`, `MacroEngine`, `MacroPadraoShopee`, `PerfisMacro`, `MacroEditorActivity`, `MacroRecorderOverlayService`, `CalibradorPassosService`, `CalibracaoRemotaReceiver`, `BoxDetector`, `Tela`, `SelecaoGaleria`, `GaleriaHelper`, `EdicaoLegendaShopee`, `CurtidaProduto`, `SelecaoCurtidos`, `VinculoExatoProduto`, `ComparadorVisualProduto`, `ReinicioShopee`, `RotuloIaDetector`, `PausaAcao`, `PausaAutomacao` |

---

## 2. Persistência, Room v11 e arquivos locais

O banco Room (`fabrica-autonoma.db`) está na **versão 11**, com **10 migrações aditivas (`1→2` até `10→11`)** sem fallback destrutivo. Os schemas JSON versionados ficam em [`app/schemas/br.fabricaafiliados.autonomo.FabricaDb/`](app/schemas/br.fabricaafiliados.autonomo.FabricaDb/).

### Entidades do Room

| Entidade | Função e invariantes principais |
| --- | --- |
| `Produto` | Origem única (`origem`), URL canônica, índice composto único `(lojaId, itemId)`, título, descrição, fotos JSON e campos opcionais da API Shopee (preços, desconto, comissões, vendas, nota, loja, validade, link de afiliado) |
| `PostagemAgendada` | Estado da fila, horário único, URI/SHA-256 do MP4, roteiro/legenda, `fotosBase`, `aprovadaEm`, `confirmacaoManual`, `publicacaoObservada`, `metodoGeracao`, flags de `modoNoturno`, `farmacaoSessao`/`farmacaoTipo`/`farmacaoPausada`/`farmacaoManual`, `retomarPacote`, `lotePublicacaoId`, `validacaoLocal`, `aprovacaoLocalAutomatica`, colunas de posts derivados (`origemPostagemId`, `candidatoOrigemId`, `rotuloVersao`, `somenteLote`) e `ordemFila` (posição explícita escolhida pelo operador) |
| `ConversaoShopee` | Chave composta `(conversionId, itemId)` com comissões, status, data de compra, `utmContent`, `buyerType`, quantidade e preço para cálculo de ROI sem duplicação |
| `CicloNoturno` | Slot único de execução noturna (`slot`), resultado (`BUSCANDO`, `NA_FILA`, `INTERROMPIDO`, etc.), evidência e `postagemId` |
| `Macro` / `PassoMacro` | Biblioteca de perfis independentes por modelo/celular (`Redmi Note 8`, `Moto G54`, `Poco M6 Pro 4G`, `Redmi 13C`, `Galaxy A20` e customizados), pacote alvo e sequência ordenada de passos |
| `ConfiguracaoApp` | Provedor principal, modelo, endpoint, referência da chave, consentimento, setup, agenda ligada e fuso horário (padrão `America/Bahia`) |

### Resumo das migrações aditivas (1 → 11)

- **1 → 2:** adiciona conferência humana (`fotosBase`, `aprovadaEm`, `confirmacaoManual`, `publicacaoObservada`).
- **2 → 3:** adiciona escolha explícita de motor por item (`metodoGeracao`).
- **3 → 4:** adiciona `modoNoturno` e tabela `CicloNoturno`.
- **4 → 5:** adiciona metadados de catálogo da API Shopee em `Produto` e tabela `ConversaoShopee`.
- **5 → 6:** adiciona colunas de atribuição (`utmContent`, `buyerType`, `qty`, `itemPrice`) em `ConversaoShopee`.
- **6 → 7:** adiciona rastreamento da Farmação (`farmacaoSessao`, `farmacaoTipo`, `farmacaoPausada`, `farmacaoManual`).
- **7 → 8:** adiciona `retomarPacote` para enfileiramento sequencial de retomadas em `PENDENTE`.
- **8 → 9:** adiciona `lotePublicacaoId`, isolando reservas de `PostagemEmMassa` da grade diária.
- **9 → 10:** adiciona `validacaoLocal`, `aprovacaoLocalAutomatica`, posts derivados (`origemPostagemId`, `candidatoOrigemId`, `rotuloVersao`, `somenteLote`) e torna o índice `produtoId` não-único para suportar versões/repetições explícitas (a entrada normal continua garantindo uma única postagem principal por produto dentro de transação).
- **10 → 11:** adiciona `ordemFila` para respeitar a ordem `1º, 2º, 3º…` escolhida pelo operador na aba Vídeos (com itens sem ordem explícita `NULL` ficando depois dos escolhidos).

### Arquivos privados e mídia

- **Credenciais cifradas:** `Segredos` cifra chaves de IA e credenciais da API Shopee com **Android Keystore (`AES/GCM/NoPadding` + AAD)** em `SharedPreferences` privado (`credenciais_cifradas`). Contas Gemini/Flow guardam apenas e-mails, nunca senhas.
- `filesDir/perfis_macro/<macroId>/`: boxes calibrados (JSON via `AtomicFile`) e templates PNG isolados por macro.
- `filesDir/videos/<id>/`: fotos base aprovadas, capa personalizada e arquivos duráveis para conferência e remontagem.
- `filesDir/flow/<id>/pacote.json`: prompts, motor, ordem, versão, direção de voz/comercial, plano Storyboard, `roupa_com_modelo`, `correcoes_visuais`, indisponibilidades e contas Gemini tentadas.
- `filesDir/flow/<id>/sessao-auto.json` e `storyboard.json`: fases, projetos, intenção armada antes do toque, recibos, baseline de download, hashes e histórico arquivado.
- `noBackupFilesDir/vozes/kokoro-<hash>/`: assets do Kokoro-82M e eSpeak-NG copiados e verificados por SHA-256 no primeiro uso.
- `cacheDir`: intermediários de renderização/montagem removidos ao finalizar.
- `MediaStore` (`Movies/FabricaAfiliados/`): MP4s finais exportados. Mídias compartilhadas por posts derivados/repetições pendentes são protegidas contra limpeza (`outrasReferenciasVideo`).

---

## 3. Máquina de estados da postagem

```mermaid
stateDiagram-v2
    [*] --> AGUARDANDO_INICIO: link recebido / separar na Farmação
    AGUARDANDO_INICIO --> PENDENTE: Começar / Começar selecionadas / todas
    ERRO --> PENDENTE: Começar (retomada padrão com retomarPacote)
    PENDENTE --> PREPARANDO: reserva exclusiva do pipeline
    PREPARANDO --> PRONTO: montagem local concluída
    PREPARANDO --> AGUARDANDO_FLOW: pacote preparado (Gemini/Flow/Storyboard/Local+Gemini)
    PREPARANDO --> ERRO: extração ou conteúdo falhou (após auto-correção)
    AGUARDANDO_FLOW --> MONTANDO_FLOW: clipes prontos ou fallback local
    MONTANDO_FLOW --> PRONTO: MP4 11–12s exportado e validado
    MONTANDO_FLOW --> AGUARDANDO_FLOW: 1ª reprovação visual (prompt corrigido) ou análise indisponível
    PRONTO --> IMPORTANDO_VIDEO: usuário importa arquivo local
    IMPORTANDO_VIDEO --> PRONTO: importação concluída
    PRONTO --> APROVADO: aprovação humana (ou versões derivadas)
    PRONTO --> EXECUTANDO: aprovar e iniciar agora / lote local validado
    PRONTO --> DESCARTADO: descarte humano
    APROVADO --> AGENDADO: reserva de horário na grade
    APROVADO --> EXECUTANDO: ação imediata ou Postagem em Massa
    AGENDADO --> AGUARDA_DESBLOQUEIO: tela bloqueada com PIN/senha
    AGUARDA_DESBLOQUEIO --> AGENDADO: retomada após desbloqueio
    AGENDADO --> EXECUTANDO: macro reservada
    AGENDADO --> PRONTO: guarda da API reprova oferta
    EXECUTANDO --> CONFERIR_PUBLICACAO: preparo sem publicar ou confirmação manual
    EXECUTANDO --> PUBLICADO: resultado registrado
    EXECUTANDO --> APROVADO: falha antes de Publicar (modo normal)
    EXECUTANDO --> PRONTO: falha em preparo sem publicar ou lote
    CONFERIR_PUBLICACAO --> PUBLICADO: operador confirma
```

### Invariantes críticas de estado

- **`FilaLocal` transacional e contrato único de início:** `preparar`, `comecarSelecionadas`, `comecarTodos` e `comecarLoja` convergem em `autorizarSelecionadas`, sempre com retomada padrão para erros sem vídeo e pausas elegíveis (não existe flag pública `retomar=false`). Apenas **1 item** executa preparação, geração, análise ou montagem por vez; demais autorizados aguardam em `PENDENTE`. `AGUARDANDO_INICIO` nunca é consumido automaticamente pela recuperação do Android.
- **Proteção de aprovação:** `PRONTO` nunca entra na grade diária. A ação imediata usa reserva atômica `PRONTO → EXECUTANDO` com `aprovadaEm`. No lote em massa, a dispensa de conferência vale **exclusivamente** para montagens locais com evidência íntegra (`LiberacaoLocal`) mediante autorização explícita do lote (`aprovacaoLocalAutomatica`); ao encerrar o lote, itens não postados voltam para `PRONTO` sem entrar na grade diária.
- **Posts derivados e repetições (`PostsDerivados`):** cópias e versões carregam `origemPostagemId`, `candidatoOrigemId`, `rotuloVersao` e `somenteLote`. A entrada normal (`postagemDoProduto`) consulta apenas a postagem principal (`origemPostagemId IS NULL`), preservando deduplicação por anúncio. Posts `somenteLote` não entram na grade diária.

---

## 4. IA Multi-provedor, Geração Remota e Recuperação

### 7 Slots de IA com Circuit-Breaker e Auto-correção

- `FallbackIa` gerencia simultaneamente **Gemini**, **NVIDIA NIM**, **River**, **Cerebras**, **Groq**, **Cohere** e **OpenRouter**.
- `CircuitBreakerIa` coloca slots com HTTP `429`, `5xx` ou timeout em **cooldown de 5 minutos** (`ConcurrentHashMap`) e roteia para o próximo slot na ordem determinística (`OrdemProvedoresIa`).
- `RecuperacaoConteudoUgc` corrige direções técnicas inválidas com direções seguras sem alterar a fala e reenvia erros de roteiro/cenas com diagnóstico por campo e contagem de palavras em até **2 tentativas por provedor e 6 no total**, avançando pela cadeia de IAs de texto.
- `SanitizadorComercial.mencoesProibidas` bloqueia preços, descontos e parcelamentos, mas exclui ocorrências inteiramente contidas em dimensões físicas com unidade final (ex.: `45 por 70 centímetros`).

### Motores de vídeo, Storyboard e segurança de recibos

- `OrdemGeracao` coordena `storyboard`, `gemini`, `flow`, `local_gemini` e `local`. Quando `ComplexidadeVisual.ALTA` está ativo no modo Padrão (kits complexos, eletrônicos com muitos botões/visores), roteia diretamente para montagem local (`local_gemini` → `local`).
- **Storyboard 2×3 (`StoryboardAutomatico`):** Etapa 1 gera uma única imagem vertical 2×3 (6 painéis) no Gemini ou Flow, validada por formato e SHA-256 (com conferência visual extra quando `roupa_com_modelo = true`). Etapa 2 usa somente essa imagem para gerar 1 vídeo com voz no Gemini ou 3 trechos de 6s no Flow.
- **Rotação e cotas:** `ContasGemini` reserva a conta antes de operar a UI e gira ciclicamente (`A → B → C → A`), respeitando espera individual em `CotaGemini`. No Flow, falhas reembolsadas permitem retry `-T2`; avisos de atividade incomum registram pausa persistente sem acionar rodízio de contas por esse motivo.
- **Intenção antes do toque (`SessaoFlow` / `FlowAutoStore`):** `ENVIO_ARMADO` é gravado **antes** do toque em Gerar/Enviar/Baixar. Trocas automáticas são proibidas em `ENVIO_ARMADO`, `GERANDO`, `RESULTADO`, `OPCOES_DOWNLOAD`, `BAIXANDO` e `IMPORTANDO`. Downloads exigem arquivo novo em relação ao baseline, proprietário esperado e unicidade.

---

## 5. Renderização, Voz Offline, Whisper e Revisão Visual

- **Vídeo:** `FFmpegKit 6.0.3` (`ffmpeg-kit-full`), `FFprobeKit`, `h264_mediacodec` (NV12) e áudio AAC. Saída validada em **1080×1920 @ 30 fps**, com duração entre **11,0s e 12,0s** (`DuracaoVideo`: alvos determinísticos de `11,1s` a `11,9s` por roteiro). A locução é preservada integralmente (ajuste moderado de ritmo até 15%; falas longas demais são recusadas em vez de cortadas).
- **Voz offline (`Narrador`):** `sherpa-onnx 1.12.15` + `Kokoro-82M multi-lang v1.0` (`pf_dora` #42, `pm_alex` #43, WAV 24 kHz, `Mutex` global para proteger o estado do eSpeak-NG), com fallback automático para `android.speech.tts.TextToSpeech` offline quando a RAM total do aparelho é `≤ 3,1 GB` ou em caso de `OutOfMemoryError`.
- **Auditoria de voz (`GroqWhisper`):** transcreve áudio extraído do Gemini via `whisper-large-v3-turbo` (`verbose_json` com timestamps por palavra), valida português, cobertura, identidade do produto e CTA único, apara silêncio inicial preservando o silêncio final e gera legendas ASS sincronizadas. Voz reprovada ou indisponível cai automaticamente na voz offline sem nova geração de vídeo.
- **Trilha sonora e composição:** 10 faixas instrumentais CC0-1.0 em `assets/musicas/` (`TrilhaInstrumental`), mixadas a `-34 LUFS` sob voz a `-16 LUFS` com ducking; capas opcionais (`0,20s`), foto real configurável, fechamento **CONFIRA JÁ** e fade (`0,22s`).
- **Revisão visual (`AnaliseVideoProduto`):** compara referências com quadros em 15%, 50% e 85%; 1ª reprovação corrige o prompt e refaz no mesmo motor; 2ª reprovação aciona fallback local (quando permitido); indisponibilidade da IA pausa preservando o clipe.

---

## 6. Farmação, API Shopee, Macro 19 Passos e Postagem em Massa

- **API Shopee opcional (`ConfigShopeeApi`):** `SEM_API` (padrão) ou `COM_API` (GraphQL com assinatura SHA-256 em `ShopeeGraphql`/`ClienteShopeeApi`). `GuardaPublicacaoShopee` revalida conteúdo e, em `COM_API`, consulta a oferta sem cache antes de reservar tela; oferta inválida devolve para `PRONTO` sem consumir horário. `SincronizadorShopee` + `RoiShopee` cruzam conversões sem duplicar comissões.
- **Farmação & Modo Noturno (`FarmacaoService`, `ModoNoturno`):** rodam em `ForegroundService` (`START_NOT_STICKY`) ou alarme exato, sem nunca aprovar ou publicar. Limites de bateria/tempo monitorados a cada 1s; ao parar, candidatos separados no pool podem ser salvos em `AGUARDANDO_INICIO` respeitando cotas e deduplicação. `AgendaNoturna.Config.usarFarmacao` permite usar Farmação na janela noturna com parada automática no fim do horário.
- **Postagem em Massa (`PostagemEmMassa`):** persiste a sessão e arma intenção antes de `Publicacao.executar(loteId=...)`; a reserva do Room exige o mesmo `lotePublicacaoId`. `PlanoPostagemMassa` calcula o intervalo após `publicadaEm` (padrão `120 ± 30s`). Repetições respeitam intervalo mínimo por `videoSha256` sem reciclar registros `PUBLICADO`.
- **Macro Shopee (`MacroEngine` / `MacroPadraoShopee` / `BoxDetector`):** 19 passos após renovação da curtida, com **8 estratégias de detecção** (`ACCESSIBILITY_ID`, `TEXT`, `DESC`, `CLASS`, `TEMPLATE_MATCHING`, `COR_REGIAO`, `COORDENADA_RELATIVA`, `OCR_FALLBACK`), **5 perfis pré-calibrados** (`Redmi Note 8`, `Moto G54`, `Poco M6 Pro 4G`, `Redmi 13C`, `Galaxy A20`), `EdicaoLegendaShopee` fechando teclado/`rl_overlay`, busca obrigatória do álbum `FabricaAfiliados`, screenshots serializados (650 ms, retry erro 3), `RotuloIaDetector` e rolagem segura pós-postagem fechando popups de compartilhamento.
- **Coordenação de tela e agenda:** `ReservaTelaPublicacao` coordena Flow, Gemini, gravação e publicação. A agenda diária suporta **1 a 30 postagens/dia** (padrão 15 entre 08h15 e 22h45). O despertar tenta acordar a tela em até 6s sem remover bloqueio seguro. O campo `publicacaoObservada` distingue execuções confirmadas manualmente de conclusões automáticas sem recibo oficial da Shopee.

---

## 7. Qualidade, evidências e limites

- O repositório mantém **86 arquivos de testes JVM** (regras puras sem Android) e **63 arquivos de testes instrumentados** (isolados em memória/preferências temporárias e testes opt-in de interface). O histórico detalhado de medições e provas no aparelho fica em [`docs/testes.md`](docs/testes.md).
- A homologação de interface está vinculada aos aparelhos e versões da Shopee/Google observados e não garante ausência de mudanças futuras nos apps de terceiros nem comprova recibo oficial de publicação pela Shopee apenas pela execução da macro.
