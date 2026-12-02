# Stack Tecnológica e Guia de Construção por Módulo (`Loopa` / `ShopeeMachine`)

> **Objetivo deste documento:** mostrar exatamente **o que é usado em cada parte do projeto** (linguagens, bibliotecas, APIs Android, provedores de IA, motores de mídia, persistência, segurança, testes e CI/CD) para que qualquer pessoa que entre no GitHub consiga entender a arquitetura real e **construir sua própria aplicação** usando os mesmos blocos.
>
> **Revisão:** `02/12/2026` · **Licença do código e documentação:** [MIT](LICENSE) *(dependências e modelos externos mantêm suas próprias licenças — veja a [seção 15](#15-licenças-e-procedência))*.

---

## Sumário

1. [Visão geral da stack e pré-requisitos](#1-visão-geral-da-stack-e-pré-requisitos)
2. [Mapa completo: o que é usado em cada parte do projeto](#2-mapa-completo-o-que-é-usado-em-cada-parte-do-projeto)
3. [Interface do Usuário, Tema e Overlays Flutuantes](#3-interface-do-usuário-tema-e-overlays-flutuantes)
4. [Persistência, Fila Transacional e Estado (Room v11 + JSON Atômico)](#4-persistência-fila-transacional-e-estado-room-v11--json-atômico)
5. [Segurança, Criptografia e Proteção de Superfícies](#5-segurança-criptografia-e-proteção-de-superfícies)
6. [Ingestão de Produtos, Scraping e API Oficial Shopee](#6-ingestão-de-produtos-scraping-e-api-oficial-shopee)
7. [Orquestração de IA Multimodal (7 Slots + Circuit-Breaker + Conformidade)](#7-orquestração-de-ia-multimodal-7-slots--circuit-breaker--conformidade)
8. [Geração Remota de Vídeo e Storyboard 2×3 (Gemini e Google Flow)](#8-geração-remota-de-vídeo-e-storyboard-23-gemini-e-google-flow)
9. [Voz Offline Neural (Sherpa-ONNX + Kokoro-82M) e Auditoria de Fala (Groq Whisper)](#9-voz-offline-neural-sherpa-onnx--kokoro-82m-e-auditoria-de-fala-groq-whisper)
10. [Renderização de Vídeo, Motion Design, Legendas ASS e Trilhas CC0](#10-renderização-de-vídeo-motion-design-legendas-ass-e-trilhas-cc0)
11. [Conferência Humana, Versões, Liberação Local e Repetições](#11-conferência-humana-versões-liberação-local-e-repetições)
12. [Agendamento, Background Workers, Despertar e Postagem em Massa](#12-agendamento-background-workers-despertar-e-postagem-em-massa)
13. [Automação de UI, Visão Computacional (`BoxDetector`) e Macro Engine](#13-automação-de-ui-visão-computacional-boxdetector-e-macro-engine)
14. [ROI, Testes, Scripts Auxiliares e CI/CD (GitHub Actions)](#14-roi-testes-scripts-auxiliares-e-cicd-github-actions)
15. [Licenças e procedência](#15-licenças-e-procedência)
16. [Guia rápido: como criar sua própria aplicação a partir deste repositório](#16-guia-rápido-como-criar-sua-própria-aplicação-a-partir-deste-repositório)

---

## 1. Visão geral da stack e pré-requisitos

O projeto é um **aplicativo Android nativo 100% em Kotlin**, sem backend obrigatório: extração, orquestração de IA, TTS neural offline, renderização de vídeo MP4, visão computacional de tela e automação de publicação rodam **diretamente no celular**. O PC entra apenas para compilação, testes, calibração opcional via ADB e scripts auxiliares.

### Ambiente de desenvolvimento e build

| Componente | Versão / Configuração exata | Onde está definido |
| --- | --- | --- |
| **Linguagem principal** | Kotlin `2.1.20` (`-Xlambdas=class` para reflexão JNI do Sherpa) | [`app/build.gradle.kts`](app/build.gradle.kts) |
| **Android Gradle Plugin (AGP)** | `8.9.1` | [`app/build.gradle.kts`](app/build.gradle.kts) |
| **KSP (Kotlin Symbol Processing)** | `2.1.20-2.0.1` | [`app/build.gradle.kts`](app/build.gradle.kts) |
| **Gradle Wrapper** | `8.11.1` (com verificação `distributionSha256Sum`) | [`gradle/wrapper/gradle-wrapper.properties`](gradle/wrapper/gradle-wrapper.properties) |
| **JDK** | Java `17` (`jvmToolchain(17)`, Temurin 17 no CI) | [`app/build.gradle.kts`](app/build.gradle.kts), [`.github/workflows/publicar-apk.yml`](.github/workflows/publicar-apk.yml) |
| **Android SDK** | `compileSdk = 34`, `targetSdk = 34`, `minSdk = 30` (Android 11+) | [`app/build.gradle.kts`](app/build.gradle.kts) |
| **ABIs suportadas (NDK)** | `arm64-v8a` e `x86_64` | [`app/build.gradle.kts`](app/build.gradle.kts) |
| **Scripts auxiliares (PC/CI)** | Python `3.12+` (biblioteca padrão — sem `pip install` externo) + Bash + ADB | [`scripts/`](scripts/), [`tools/offer_feeder/`](tools/offer_feeder/) |
| **Escala do código** | 155 arquivos `.kt` principais · 86 arquivos de testes JVM · 63 arquivos de testes instrumentados | [`app/src/`](app/src/) |

### Dependências declaradas no Gradle

| Dependência | Versão | Papel no projeto |
| --- | --- | --- |
| `vendor/sherpa-onnx/sherpa-onnx-1.12.15.aar` | `1.12.15` (AAR local via script) | Runtime ONNX offline para síntese neural de voz (Kokoro-82M + eSpeak-NG) |
| `androidx.room:room-runtime` / `room-ktx` / `room-compiler` (KSP) | `2.6.1` | Banco SQLite tipado, transações ACID, `Flow` reativo e exportação de schemas v1–v11 |
| `androidx.work:work-runtime-ktx` | `2.9.1` | Filas duráveis em background (extração, montagem de vídeo, garimpo API, postagem em massa, ROI) |
| `androidx.core:core-ktx` | `1.13.1` | Extensões Android core, notificações e compatibilidade de APIs |
| `com.squareup.okhttp3:okhttp` | `4.12.0` | Cliente HTTP/HTTPS para APIs de IA, Groq Whisper, API GraphQL Shopee e scraping |
| `org.jsoup:jsoup` | `1.18.3` | Parser HTML/DOM/JSON-LD/OpenGraph para extração de anúncios sem API |
| `dev.ffmpegkit-maintained:ffmpeg-kit-full` | `6.0.3` | Pipeline de vídeo/áudio (FFmpeg + FFprobe + `libass` + `h264_mediacodec` + filtros de áudio) |
| `com.arthenica:smart-exception-java` | `0.2.1` | Runtime exigido pelo FFmpegKit |
| `junit:junit` + `org.json:json` | `4.13.2` / `20240303` | Testes unitários JVM puros (sem emulador ou aparelho) |
| `androidx.test:runner` + `androidx.test.ext:junit` | `1.5.2` / `1.1.5` | Testes instrumentados em aparelho Android |

> **Nota arquitetural importante:** o projeto **não** usa Jetpack Compose, Hilt/Dagger, Retrofit, Glide/Coil nem Material Components pesado. Toda a UI é construída programaticamente com Android Views nativas, HTTP usa OkHttp direto e o grafo de objetos usa singletons/fábricas leves — isso mantém o APK previsível, rápido de compilar e com menos atrito em aparelhos modestos.

---

## 2. Mapa completo: o que é usado em cada parte do projeto

```mermaid
flowchart LR
    subgraph UI["1. Interface & Overlays"]
        V["Android Views em Kotlin<br/>TemaApp + Poppins"]
        OV["WindowManager Overlays<br/>Bolha + Popups + Calibrador"]
    end

    subgraph DADOS["2. Dados & Segurança"]
        RM["Room 2.6.1 (Schema v11)<br/>7 Entidades + 10 Migrações"]
        FS["AtomicFile JSON<br/>pacote.json / sessao-auto.json"]
        KS["Android Keystore<br/>AES/GCM/NoPadding + AAD"]
    end

    subgraph INGEST["3. Ingestão & Descoberta"]
        OK["OkHttp 4.12 + Jsoup 1.18<br/>Scraping JSON-LD / OG"]
        GQL["Shopee GraphQL API<br/>Assinatura SHA-256"]
        PC["Python 3 + ADB Broadcast<br/>Alimentador Opcional"]
    end

    subgraph IA["4. IA & Conformidade"]
        SL["7 Slots IA + Circuit-Breaker<br/>Gemini/NVIDIA/River/Cerebras/Groq/Cohere/OpenRouter"]
        REGRAS["Validação Determinística<br/>UGC, Preço, Kits, Visão"]
    end

    subgraph MIDIA["5. Vídeo, Voz & Áudio"]
        REM["Automação Gemini & Flow<br/>Storyboard 2x3 + Contas"]
        TTS["Sherpa-ONNX 1.12.15<br/>Kokoro-82M + Android TTS"]
        ASR["Groq Whisper v3-turbo<br/>Auditoria + Timestamps"]
        FF["FFmpegKit 6.0.3 + MediaCodec<br/>Canvas + ASS + 10 Trilhas CC0"]
    end

    subgraph AUTO["6. Automação & Postagem"]
        WM["WorkManager 2.9 + AlarmManager<br/>Agenda + Lote + Noturno"]
        ACC["AccessibilityService<br/>BoxDetector (8 estratégias)<br/>Macro 19 Passos"]
    end

    UI --> DADOS
    INGEST --> DADOS
    DADOS --> IA --> MIDIA --> WM --> ACC
    KS -.-> INGEST
    KS -.-> IA
    KS -.-> ASR
```

---

## 3. Interface do Usuário, Tema e Overlays Flutuantes

| O que faz | Tecnologia / API usada | Arquivos principais |
| --- | --- | --- |
| **Telas principais e navegação** | Android `Activity` + `LinearLayout` / `ScrollView` / `FrameLayout` construídos em Kotlin puro (sem XML de tela nem Compose) | [`PainelActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/PainelActivity.kt) (4 abas: Início, Produtos, Vídeos, Postar), [`SetupWizardActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/SetupWizardActivity.kt), [`ConferenciaActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ConferenciaActivity.kt), [`FarmacaoActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/FarmacaoActivity.kt), [`PostagemMassaActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/PostagemMassaActivity.kt), [`AgendaActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/AgendaActivity.kt), [`FlowActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/FlowActivity.kt), [`RadarActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/RadarActivity.kt), [`VozActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/VozActivity.kt), [`ShopeeApiActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ShopeeApiActivity.kt), [`RoiShopeeActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/RoiShopeeActivity.kt), [`VersoesPostagemActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/VersoesPostagemActivity.kt), [`MacroEditorActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/MacroEditorActivity.kt) |
| **Design system & tema dinâmico** | Paleta ARGB pura testável em JVM (`Claro`, `Escuro`, `Sistema`), `WindowInsetsController` (Android 11+), cores da marca (`#EE4D2D` / `#D2371A`) | [`TemaApp.kt`](app/src/main/java/br/fabricaafiliados/autonomo/TemaApp.kt), [`res/values/themes.xml`](app/src/main/res/values/themes.xml), [`marca/`](marca/) |
| **Tipografia e vetores** | Fonte `Poppins` (`Regular`, `Medium`, `SemiBold`, `Bold`, licença OFL) e `VectorDrawable` XML | [`res/font/`](app/src/main/res/font/), [`res/drawable/`](app/src/main/res/drawable/) |
| **Overlays flutuantes sobre outros apps** | `WindowManager` com `TYPE_ACCESSIBILITY_OVERLAY` (quando o serviço está ativo) ou `TYPE_APPLICATION_OVERLAY` (`SYSTEM_ALERT_WINDOW`), arrastáveis via `MotionEvent` | [`BolhaShopee.kt`](app/src/main/java/br/fabricaafiliados/autonomo/BolhaShopee.kt) (bolha `+ Loopa`), [`PopupTrabalhoOverlay.kt`](app/src/main/java/br/fabricaafiliados/autonomo/PopupTrabalhoOverlay.kt), [`PopupFarmacaoOverlay.kt`](app/src/main/java/br/fabricaafiliados/autonomo/PopupFarmacaoOverlay.kt), [`CalibracaoOverlayView.kt`](app/src/main/java/br/fabricaafiliados/autonomo/CalibracaoOverlayView.kt) |
| **Receptores transparentes** | `Activity` com `Theme.Translucent.NoTitleBar`, `noHistory="true"`, `excludeFromRecents="true"` | [`ShopeeShareReceiverActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ShopeeShareReceiverActivity.kt), [`LinkNoturnoActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/LinkNoturnoActivity.kt) |

**Para replicar em outro app:** usar `TYPE_ACCESSIBILITY_OVERLAY` a partir do contexto do `AccessibilityService` garante que o overlay apareça mesmo em telas protegidas ou restritas pela MIUI/Android sem exigir permissão extra em alguns cenários, com fallback para `TYPE_APPLICATION_OVERLAY` quando só há `SYSTEM_ALERT_WINDOW`.

---

## 4. Persistência, Fila Transacional e Estado (Room v11 + JSON Atômico)

| Camada | Tecnologia / Estratégia | O que armazena | Arquivos principais |
| --- | --- | --- | --- |
| **Banco relacional principal** | **Room `2.6.1`** + KSP (`exportSchema = true`, schemas JSON versionados de `1.json` a `11.json`) | 7 tabelas: `Produto`, `PostagemAgendada` (incluindo `ordemFila`), `ConversaoShopee`, `CicloNoturno`, `Macro`, `PassoMacro`, `ConfiguracaoApp` | [`Dados.kt`](app/src/main/java/br/fabricaafiliados/autonomo/Dados.kt), [`app/schemas/`](app/schemas/br.fabricaafiliados.autonomo.FabricaDb/) |
| **Migrações sem perda de dados** | 10 objetos `Migration` aditivos (`1→2` até `10→11`), **sem** `fallbackToDestructiveMigration()` | Preserva histórico, mídias, aprovações e macros entre atualizações | [`Dados.kt`](app/src/main/java/br/fabricaafiliados/autonomo/Dados.kt) (`MIGRACAO_1_2`..`MIGRACAO_10_11`) |
| **Concorrência & idempotência** | `FabricaDb.withTransaction` + `UPDATE ... WHERE estado IN (...)` (Compare-And-Swap SQL) + `Kotlin Flow` para UI reativa | Garante que apenas 1 vídeo é produzido por vez, preserva a ordem escolhida (`ordemFila`), impede postagens duplicadas e unifica comandos **Começar** | [`FilaLocal.kt`](app/src/main/java/br/fabricaafiliados/autonomo/FilaLocal.kt), [`Dados.kt`](app/src/main/java/br/fabricaafiliados/autonomo/Dados.kt) |
| **Estado durável de geração remota** | Arquivos JSON em `filesDir/flow/<id>/` gravados de forma segura (`pacote.json`, `sessao-auto.json`, `storyboard.json`) | Intenção persistida **antes** de tocar em Gerar/Baixar, versões, hashes, recibos e histórico arquivado | [`FlowRepositorio.kt`](app/src/main/java/br/fabricaafiliados/autonomo/FlowRepositorio.kt), [`FlowAutoStore.kt`](app/src/main/java/br/fabricaafiliados/autonomo/FlowAutoStore.kt), [`SessaoFlow.kt`](app/src/main/java/br/fabricaafiliados/autonomo/SessaoFlow.kt), [`StoryboardStore.kt`](app/src/main/java/br/fabricaafiliados/autonomo/StoryboardStore.kt) |
| **Boxes e templates de calibração** | `AtomicFile` JSON + PNGs por perfil em `filesDir/perfis_macro/<macroId>/` | Coordenadas normalizadas `0..1`, seletores e templates visuais isolados por celular | [`BoxDetector.kt`](app/src/main/java/br/fabricaafiliados/autonomo/BoxDetector.kt), [`PerfisMacro.kt`](app/src/main/java/br/fabricaafiliados/autonomo/PerfisMacro.kt) |
| **Preferências operacionais** | `SharedPreferences` segmentados (`MODE_PRIVATE`) | Tema, ordem dos geradores, voz, contas Gemini/Flow, modo noturno, Farmação, lote em massa | [`Configuracoes.kt`](app/src/main/java/br/fabricaafiliados/autonomo/Configuracoes.kt), [`ConfigVoz.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ConfigVoz.kt), [`ConfigShopeeApi.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ConfigShopeeApi.kt) |
| **Armazenamento de mídia** | `MediaStore.Video` (`Movies/FabricaAfiliados/`) + `filesDir/videos/<id>/` + `cacheDir` (temporários limpos) | MP4s finais exportados (com SHA-256), fotos aprovadas e cache descartável | [`VideoRenderEngine.kt`](app/src/main/java/br/fabricaafiliados/autonomo/VideoRenderEngine.kt), [`LimpezaArmazenamento.kt`](app/src/main/java/br/fabricaafiliados/autonomo/LimpezaArmazenamento.kt) |

---

## 5. Segurança, Criptografia e Proteção de Superfícies

| Mecanismo | Implementação exata | Arquivos |
| --- | --- | --- |
| **Criptografia de chaves de API** | `AndroidKeyStore` gerando chave simétrica **AES-256-GCM** (`AES/GCM/NoPadding`, tag 128 bits, IV 12 bytes) + **AAD** vinculado ao UUID do segredo; blobs cifrados em Base64 no `SharedPreferences` privado | [`Segredos.kt`](app/src/main/java/br/fabricaafiliados/autonomo/Segredos.kt) |
| **Hardening do Manifest** | `android:allowBackup="false"` (impede extração via backup ADB/cloud) e `android:usesCleartextTraffic="false"` (somente HTTPS) | [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml) |
| **Receivers ADB restritos** | `CalibracaoRemotaReceiver` e `ExternalOfferReceiver` exigem `android:permission="android.permission.DUMP"` (apenas shell ADB/sistema) | [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml), [`CalibracaoRemotaReceiver.kt`](app/src/main/java/br/fabricaafiliados/autonomo/CalibracaoRemotaReceiver.kt), [`ExternalOfferReceiver.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ExternalOfferReceiver.kt) |
| **Validação estrita de URLs/CDNs** | Whitelist de hosts HTTPS (`shopee.com.br`, `susercontent.com`, `cf.shopee.com.br`), bloqueio de `userInfo`, portas não-padrão e path traversal (`canonicalPath`) | [`LinkShopee.kt`](app/src/main/java/br/fabricaafiliados/autonomo/LinkShopee.kt), [`ShopeeGraphql.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ShopeeGraphql.kt), [`Narrador.kt`](app/src/main/java/br/fabricaafiliados/autonomo/Narrador.kt) |
| **Sem senhas de contas Google** | Contas Gemini/Flow guardam apenas o endereço de e-mail para selecionar a conta já logada no Android | [`ContasGemini.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ContasGemini.kt), [`ContasFlow.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ContasFlow.kt) |

---

## 6. Ingestão de Produtos, Scraping e API Oficial Shopee

O app opera em **dois modos** (`SEM_API` padrão e `COM_API` opcional) e aceita **6 canais de entrada**:

| Canal / Camada | Tecnologia usada | Arquivos principais |
| --- | --- | --- |
| **Compartilhar da Shopee** | Intent Filter `android.intent.action.SEND` (`text/plain`) + deduplicação por origem e par `(lojaId, itemId)` | [`ShopeeShareReceiverActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ShopeeShareReceiverActivity.kt), [`FilaCompartilhamento.kt`](app/src/main/java/br/fabricaafiliados/autonomo/FilaCompartilhamento.kt) |
| **Bolha `+ Loopa` & vitrine de loja** | Overlay + `AccessibilityService` copiando link do produto ou importando catálogo inteiro de uma loja | [`BolhaShopee.kt`](app/src/main/java/br/fabricaafiliados/autonomo/BolhaShopee.kt), [`ImportacaoLojaShopee.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ImportacaoLojaShopee.kt), [`PaginaLojaShopee.kt`](app/src/main/java/br/fabricaafiliados/autonomo/PaginaLojaShopee.kt), [`DialogoProdutosLoja.kt`](app/src/main/java/br/fabricaafiliados/autonomo/DialogoProdutosLoja.kt) |
| **Scraping HTML sem API** | **OkHttp 4.12** (redirect manual controlado) + **Jsoup 1.18.3** extraindo `application/ld+json`, `og:title`, `og:image`, `<link rel="canonical">` e regex CDN `susercontent` + detecção de produto esgotado/indisponível | [`ExtratorShopee.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ExtratorShopee.kt), [`LinkShopee.kt`](app/src/main/java/br/fabricaafiliados/autonomo/LinkShopee.kt), [`PaginaProdutoShopee.kt`](app/src/main/java/br/fabricaafiliados/autonomo/PaginaProdutoShopee.kt) |
| **API Oficial Shopee Affiliates (opcional)** | Endpoint `https://open-api.affiliate.shopee.com.br/graphql` via OkHttp com cabeçalho `Authorization: SHA256 Credential=..., Timestamp=..., Signature=SHA256(appId+ts+payload+secret)` | [`ShopeeGraphql.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ShopeeGraphql.kt), [`ClienteShopeeApi.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ClienteShopeeApi.kt), [`ExtracaoHibridaShopee.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ExtracaoHibridaShopee.kt), [`GuardaPublicacaoShopee.kt`](app/src/main/java/br/fabricaafiliados/autonomo/GuardaPublicacaoShopee.kt) |
| **Farmação & Modo Noturno** | Foreground Service (`dataSync`, `START_NOT_STICKY`), monitoramento de bateria/tempo a cada 1s, ranking de comissão/demanda/diversidade por 12 categorias, ou leitura via Acessibilidade em Tendência/Mais Vendidos | [`FarmacaoService.kt`](app/src/main/java/br/fabricaafiliados/autonomo/FarmacaoService.kt), [`ModoFarmacao.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ModoFarmacao.kt), [`PoliticaFarmacao.kt`](app/src/main/java/br/fabricaafiliados/autonomo/PoliticaFarmacao.kt), [`GarimpoShopeeApi.kt`](app/src/main/java/br/fabricaafiliados/autonomo/GarimpoShopeeApi.kt), [`GarimpoCatalogo.kt`](app/src/main/java/br/fabricaafiliados/autonomo/GarimpoCatalogo.kt), [`GarimpoNoturno.kt`](app/src/main/java/br/fabricaafiliados/autonomo/GarimpoNoturno.kt), [`ModoNoturno.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ModoNoturno.kt) |
| **Alimentação externa via PC (opcional)** | Python 3 (JSON/CSV) filtrando ofertas antigas/esgotadas e enviando `adb shell am broadcast` para `ExternalOfferReceiver` | [`tools/offer_feeder/offer_intelligence.py`](tools/offer_feeder/offer_intelligence.py), [`tools/offer_feeder/enviar_ofertas_adb.py`](tools/offer_feeder/enviar_ofertas_adb.py), [`ExternalOfferReceiver.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ExternalOfferReceiver.kt) |

---

## 7. Orquestração de IA Multimodal (7 Slots + Circuit-Breaker + Conformidade)

O app implementa uma **camada própria de roteamento multi-provedor** sobre OkHttp + JSON (sem SDKs proprietários pesados):

### Os 7 provedores suportados simultaneamente (`SlotIa`)

| Slot | Protocolo | Endpoint padrão | Modelo padrão configurado |
| --- | --- | --- | --- |
| **Gemini** | API nativa Google `generateContent` | API oficial Google Gemini | `gemini-3.5-flash-lite` |
| **NVIDIA NIM** | OpenAI `/v1/chat/completions` | `https://integrate.api.nvidia.com/v1` | `nvidia/nemotron-3.5-super-vl-120b-a12b` |
| **River** | OpenAI `/v1/chat/completions` | `https://api.river.ai/v1` | `deepseek-ai/DeepSeek-V4.1-Flash` |
| **Cerebras** | OpenAI `/v1/chat/completions` | `https://api.cerebras.ai/v1` | `qwen-3.8-27b` |
| **Groq** | OpenAI `/v1/chat/completions` | `https://api.groq.com/openai/v1` | `qwen/qwen3.8-27b` |
| **Cohere** | OpenAI `/v1/chat/completions` | `https://api.cohere.ai/compatibility/v1` | `command-a-vision-07-2025` |
| **OpenRouter** | OpenAI `/v1/chat/completions` | `https://openrouter.ai/api/v1` | `nvidia/nemotron-3.5-super-vl:free` |

### Padrões de engenharia aplicados nessa camada

- **Circuit-Breaker thread-safe (`CircuitBreakerIa` em [`FallbackIa.kt`](app/src/main/java/br/fabricaafiliados/autonomo/FallbackIa.kt)):** usa `ConcurrentHashMap`; provedores que retornam HTTP `429`, `5xx` ou timeout entram em **cooldown de 5 minutos** e são pulados automaticamente pela cadeia determinística (`OrdemProvedoresIa`).
- **Auto-correção de conteúdo em malha fechada ([`RecuperacaoConteudoUgc.kt`](app/src/main/java/br/fabricaafiliados/autonomo/RecuperacaoConteudoUgc.kt)):** até 2 tentativas por provedor e 6 no total, devolvendo o JSON anterior + contagem de palavras + diagnóstico por campo para reescrita, sem relaxar validações comerciais.
- **Visão multimodal em 1 chamada ([`InteligenciaMultimodalIa.kt`](app/src/main/java/br/fabricaafiliados/autonomo/InteligenciaMultimodalIa.kt), [`FotosBase.kt`](app/src/main/java/br/fabricaafiliados/autonomo/FotosBase.kt)):** monta colagem numerada das fotos do anúncio, seleciona fotos coerentes da mesma variante, descarta rostos/screenshots/banners e extrai especificações legíveis (`lerEspecificacoes`).
- **Conformidade determinística local (sem depender da IA):**
  - [`ConteudoUgc.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ConteudoUgc.kt) & [`RoteiroUgc.kt`](app/src/main/java/br/fabricaafiliados/autonomo/RoteiroUgc.kt): valida gancho, CTA único (`Clica no carrinho.`), legenda SEO ≤ 149 caracteres, 2–3 hashtags e zero emojis/preços.
  - [`SanitizadorComercial.kt`](app/src/main/java/br/fabricaafiliados/autonomo/SanitizadorComercial.kt): bloqueia preços, descontos e parcelamentos sem confundir medidas físicas (ex.: `45 por 70 centímetros`).
  - [`FiltroRelevanciaProduto.kt`](app/src/main/java/br/fabricaafiliados/autonomo/FiltroRelevanciaProduto.kt), [`LinguagemProduto.kt`](app/src/main/java/br/fabricaafiliados/autonomo/LinguagemProduto.kt) & [`FidelidadeVisual.kt`](app/src/main/java/br/fabricaafiliados/autonomo/FidelidadeVisual.kt): exige quantidade exata para kits, identidade do produto na fala (ex.: perfume/fragrância) e bloqueia kits mistos/sortidos.
- **Auditoria visual pós-geração ([`AnaliseVideoProduto.kt`](app/src/main/java/br/fabricaafiliados/autonomo/AnaliseVideoProduto.kt), [`RevisaoVisual.kt`](app/src/main/java/br/fabricaafiliados/autonomo/RevisaoVisual.kt)):** extrai quadros em **15%, 50% e 85%** do vídeo gerado e compara com as fotos reais; na 1ª reprovação corrige o prompt e refaz no mesmo motor; na 2ª reprovação aplica fallback para montagem local (quando permitido).

---

## 8. Geração Remota de Vídeo e Storyboard 2×3 (Gemini e Google Flow)

Em vez de pagar APIs externas de vídeo, o app automatiza os **apps oficiais do Google no próprio Android** via `AccessibilityService`:

| Componente | O que usa | Arquivos principais |
| --- | --- | --- |
| **Executor Gemini** | Opera `com.google.android.apps.bard` / `com.google.android.googlequicksearchbox`, anexa até 3 fotos (`ACTION_SEND_MULTIPLE` ou prancha composta), preenche prompt 9:16/10s e acompanha player/download | [`GeminiAutomatico.kt`](app/src/main/java/br/fabricaafiliados/autonomo/GeminiAutomatico.kt), [`EnvioGemini.kt`](app/src/main/java/br/fabricaafiliados/autonomo/EnvioGemini.kt), [`ReferenciasGemini.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ReferenciasGemini.kt) |
| **Rotação de contas & cotas** | Rodízio cíclico `A → B → C → A` via seletor oficial do Android + parser bilíngue (PT/EN) de mensagens de cota com espera individual por conta | [`ContasGemini.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ContasGemini.kt), [`CotaGemini.kt`](app/src/main/java/br/fabricaafiliados/autonomo/CotaGemini.kt), [`EditorContasGemini.kt`](app/src/main/java/br/fabricaafiliados/autonomo/EditorContasGemini.kt) |
| **Executor Google Flow** | Opera `com.google.android.apps.labs.whisk`, cria projetos versionados (`FAB{id}-{v}-C{n}`), confirma `9:16` e `x1`, gerencia créditos/pausa por atividade incomum e baixa em `720p` | [`FlowAutomatico.kt`](app/src/main/java/br/fabricaafiliados/autonomo/FlowAutomatico.kt), [`FlowInterface.kt`](app/src/main/java/br/fabricaafiliados/autonomo/FlowInterface.kt), [`ControlesFlow.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ControlesFlow.kt), [`ContasFlow.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ContasFlow.kt), [`RecusaFlow.kt`](app/src/main/java/br/fabricaafiliados/autonomo/RecusaFlow.kt), [`RecursosFlow.kt`](app/src/main/java/br/fabricaafiliados/autonomo/RecursosFlow.kt), [`LimpezaFlow.kt`](app/src/main/java/br/fabricaafiliados/autonomo/LimpezaFlow.kt) |
| **Modo Storyboard 2×3 (2 etapas)** | Etapa 1 gera uma única imagem vertical 2×3 (6 painéis) no Gemini ou Flow; Etapa 2 anima essa imagem com o gerador escolhido (1 vídeo no Gemini ou 3 trechos de 6s no Flow) | [`StoryboardAutomatico.kt`](app/src/main/java/br/fabricaafiliados/autonomo/StoryboardAutomatico.kt), [`StoryboardImagemGemini.kt`](app/src/main/java/br/fabricaafiliados/autonomo/StoryboardImagemGemini.kt), [`StoryboardFatiador.kt`](app/src/main/java/br/fabricaafiliados/autonomo/StoryboardFatiador.kt), [`StoryboardUgc.kt`](app/src/main/java/br/fabricaafiliados/autonomo/StoryboardUgc.kt), [`PlanoStoryboard.kt`](app/src/main/java/br/fabricaafiliados/autonomo/PlanoStoryboard.kt), [`StoryboardStore.kt`](app/src/main/java/br/fabricaafiliados/autonomo/StoryboardStore.kt) |
| **Ordem, complexidade & fallback** | Motor unificado (`storyboard`, `gemini`, `flow`, `local_gemini`, `local`) com roteamento automático para local em produtos de `ComplexidadeVisual.ALTA` | [`OrdemGeracao.kt`](app/src/main/java/br/fabricaafiliados/autonomo/OrdemGeracao.kt), [`MetodoGeracao.kt`](app/src/main/java/br/fabricaafiliados/autonomo/MetodoGeracao.kt), [`PromptFlow.kt`](app/src/main/java/br/fabricaafiliados/autonomo/PromptFlow.kt), [`DirecaoComercial.kt`](app/src/main/java/br/fabricaafiliados/autonomo/DirecaoComercial.kt), [`NivelCriatividade.kt`](app/src/main/java/br/fabricaafiliados/autonomo/NivelCriatividade.kt) |
| **Associação segura de downloads** | Baseline no `MediaStore` + verificação de proprietário do pacote + unicidade + SHA-256 + `ENVIO_ARMADO` persistido antes do toque | [`FlowDownloads.kt`](app/src/main/java/br/fabricaafiliados/autonomo/FlowDownloads.kt), [`DownloadsImagemStoryboard.kt`](app/src/main/java/br/fabricaafiliados/autonomo/DownloadsImagemStoryboard.kt), [`SessaoFlow.kt`](app/src/main/java/br/fabricaafiliados/autonomo/SessaoFlow.kt) |

---

## 9. Voz Offline Neural (Sherpa-ONNX + Kokoro-82M) e Auditoria de Fala (Groq Whisper)

| Recurso | Stack técnica | Detalhes críticos de engenharia | Arquivos |
| --- | --- | --- | --- |
| **TTS Neural Offline** | **Sherpa-ONNX `1.12.15`** (`.aar` nativo JNI) + **Kokoro-82M multi-lang v1.0** FP32 + **eSpeak-NG** (`lang = "pt-br"`) | Vozes PT-BR `pf_dora` (speaker 42) e `pm_alex` (speaker 43), saída WAV **24 kHz**. `Mutex` global serializa todas as sessões (inclusive prévias) porque o eSpeak-NG usa estado global em C. Assets copiados para `noBackupFilesDir` com verificação **SHA-256** por arquivo (`ModelosKokoro`). | [`Narrador.kt`](app/src/main/java/br/fabricaafiliados/autonomo/Narrador.kt), [`ConfigVoz.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ConfigVoz.kt), [`PlanoNarracao.kt`](app/src/main/java/br/fabricaafiliados/autonomo/PlanoNarracao.kt), [`NarracaoRepositorio.kt`](app/src/main/java/br/fabricaafiliados/autonomo/NarracaoRepositorio.kt), [`scripts/preparar_kokoro.py`](scripts/preparar_kokoro.py) |
| **Proteção contra OOM / Fallback TTS** | `ActivityManager.MemoryInfo` + `android.speech.tts.TextToSpeech` (somente voz PT-BR local instalada) | Aparelhos com RAM total `<= 3,1 GB` (ex.: Galaxy A20) ou `OutOfMemoryError` alternam automaticamente para o TTS offline do Android (`synthesizeToFile`), evitando crash. | [`Narrador.kt`](app/src/main/java/br/fabricaafiliados/autonomo/Narrador.kt) |
| **Auditoria de Voz & Timestamps (ASR)** | **Groq Whisper** (`whisper-large-v3-turbo` em `https://api.groq.com/openai/v1/audio/transcriptions`, `response_format=verbose_json`, `timestamp_granularities[]=word`) | Audita a fala gerada pelo Gemini: detecta mudez, portunhol/espanhol, cobertura do roteiro, identidade do produto e repetição/corte do CTA. Também gera timestamps palavra-a-palavra para cortar silêncio inicial morto e sincronizar legendas ASS. Se falhar/reprovar, substitui pela voz offline sem gastar outra geração de vídeo. | [`GroqWhisper.kt`](app/src/main/java/br/fabricaafiliados/autonomo/GroqWhisper.kt), [`CorrecaoNarracao.kt`](app/src/main/java/br/fabricaafiliados/autonomo/CorrecaoNarracao.kt), [`RemontagemVoz.kt`](app/src/main/java/br/fabricaafiliados/autonomo/RemontagemVoz.kt) |

---

## 10. Renderização de Vídeo, Motion Design, Legendas ASS e Trilhas CC0

| Etapa | Tecnologia / API usada | Especificação técnica | Arquivos |
| --- | --- | --- | --- |
| **Codificação e composição** | **FFmpegKit `6.0.3`** (`ffmpeg-kit-full`) + **FFprobeKit** + hardware encoder **MediaCodec (`h264_mediacodec`, NV12)** + áudio **AAC** | Exportação vertical **1080×1920 @ 30 fps**, duração validada entre **11,0s e 12,0s** (alvos determinísticos de `11,1s` a `11,9s` derivados do roteiro em `DuracaoVideo`), com SHA-256 salvo no Room e publicação em `MediaStore` (`Movies/FabricaAfiliados/`). | [`VideoRenderEngine.kt`](app/src/main/java/br/fabricaafiliados/autonomo/VideoRenderEngine.kt), [`MontagemFlowWorker.kt`](app/src/main/java/br/fabricaafiliados/autonomo/MontagemFlowWorker.kt), [`DuracaoVideo.kt`](app/src/main/java/br/fabricaafiliados/autonomo/DuracaoVideo.kt) |
| **Motion Design local & Capas** | **Android `Canvas` / `Bitmap` / `Paint` / `LinearGradient` / `RadialGradient`** + filtros FFmpeg | Fundo com blur, cards animados das fotos reais, foto real no canto/transições/fechamento, fechamento **CONFIRA JÁ** com fade final (0,22s), e 3 modos de capa (0,20s iniciais): Sem capa, Ofertas Absurdas (`#EE4D2D`) ou imagem própria importada (até 20 MB). | [`MotionDesignLocal.kt`](app/src/main/java/br/fabricaafiliados/autonomo/MotionDesignLocal.kt), [`CapaOfertasAbsurdas.kt`](app/src/main/java/br/fabricaafiliados/autonomo/CapaOfertasAbsurdas.kt), [`CapasVideo.kt`](app/src/main/java/br/fabricaafiliados/autonomo/CapasVideo.kt), [`RitmoCenas.kt`](app/src/main/java/br/fabricaafiliados/autonomo/RitmoCenas.kt) |
| **Legendas dinâmicas** | Formato **ASS (Advanced SubStation Alpha)** queimado via `libass` do FFmpeg | Estilo "vídeos de cortes" (fonte grande no topo, contorno espesso, micro-animação). Ancoradas cena-a-cena nos tempos reais dos WAVs do Kokoro ou palavra-a-palavra nos timestamps do Groq Whisper. | [`MotionDesignLocal.kt`](app/src/main/java/br/fabricaafiliados/autonomo/MotionDesignLocal.kt) (`LegendasAss`), [`SincronizadorLegendaVoz.kt`](app/src/main/java/br/fabricaafiliados/autonomo/SincronizadorLegendaVoz.kt) |
| **Trilha sonora & mixagem** | **10 faixas MP3 CC0-1.0** embarcadas em `assets/musicas/` (5 originais do projeto + 5 AERIS MUSIC) com catálogo JSON + SHA-256 | Selecionadas pelo clima de cada cena (`curioso`, `precisao`, `processo`, `tensao`, `conclusao`), mixadas com ducking sob a voz (voz `-16 LUFS`, fundo `-34 LUFS`, proteção de pico). | [`TrilhaInstrumental.kt`](app/src/main/java/br/fabricaafiliados/autonomo/TrilhaInstrumental.kt), [`assets/musicas/catalogo.json`](app/src/main/assets/musicas/catalogo.json) |
| **Verificação final do MP4** | `MediaExtractor` / `MediaFormat` + `FFprobeKit` | Confirma streams de vídeo/áudio, dimensões, taxa de quadros e faixa de duração antes de promover para `PRONTO`. | [`VerificadorVideoProduto.kt`](app/src/main/java/br/fabricaafiliados/autonomo/VerificadorVideoProduto.kt), [`VideoRenderEngine.kt`](app/src/main/java/br/fabricaafiliados/autonomo/VideoRenderEngine.kt) |

---

## 11. Conferência Humana, Versões, Liberação Local e Repetições

| Funcionalidade | Como é implementada | Arquivos |
| --- | --- | --- |
| **Player e decisão humana** | Reprodução do MP4 na tela, exibição das fotos aprovadas, legenda, roteiro, métricas financeiras internas (em Com API) e ações de aprovar, agendar, iniciar agora, refazer, remontar clima/voz ou importar vídeo | [`ConferenciaActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ConferenciaActivity.kt), [`ConclusaoVideo.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ConclusaoVideo.kt), [`ImportacaoVideo.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ImportacaoVideo.kt) |
| **Liberação de locais validados** | Recibo criptográfico/estrutural (`validacaoLocal`) vinculando evidência de voz/fotos/roteiro ao ID, produto, URI, SHA-256, textos e conjunto de fotos; qualquer edição revoga a dispensa de conferência | [`LiberacaoLocal.kt`](app/src/main/java/br/fabricaafiliados/autonomo/LiberacaoLocal.kt) |
| **Múltiplas versões e repetições** | Cria registros derivados (`origemPostagemId`, `candidatoOrigemId`, `rotuloVersao`, `somenteLote`) sobre o mesmo produto (schema v10), reaproveitando o MP4 com proteção de referência contra limpeza automática | [`PostsDerivados.kt`](app/src/main/java/br/fabricaafiliados/autonomo/PostsDerivados.kt), [`CandidatosVideo.kt`](app/src/main/java/br/fabricaafiliados/autonomo/CandidatosVideo.kt), [`VersoesPostagemActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/VersoesPostagemActivity.kt) |

---

## 12. Agendamento, Background Workers, Despertar e Postagem em Massa

| Subsistema | APIs Android usadas | Comportamento | Arquivos |
| --- | --- | --- | --- |
| **Execução assíncrona durável** | `WorkManager 2.9.1` (`CoroutineWorker`, `ForegroundInfo` com `FOREGROUND_SERVICE_TYPE_DATA_SYNC`, `ExistingWorkPolicy`) | Coordena preparação (`ProducaoWorker`), montagem (`MontagemFlowWorker`), lote (`PostagemEmMassa`), garimpo API e sincronização de conversões | [`FilaLocal.kt`](app/src/main/java/br/fabricaafiliados/autonomo/FilaLocal.kt), [`MontagemFlowWorker.kt`](app/src/main/java/br/fabricaafiliados/autonomo/MontagemFlowWorker.kt), [`PostagemEmMassa.kt`](app/src/main/java/br/fabricaafiliados/autonomo/PostagemEmMassa.kt) |
| **Agenda diária exata** | `AlarmManager` (`SCHEDULE_EXACT_ALARM`) + `BroadcastReceiver` (`BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIME_SET`, `TIMEZONE_CHANGED`) | Distribui 1 a 30 postagens/dia (padrão 15, entre 08h15 e 22h45) com jitter determinístico por seed no fuso configurado | [`Agenda.kt`](app/src/main/java/br/fabricaafiliados/autonomo/Agenda.kt), [`ResumoAgenda.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ResumoAgenda.kt), [`AgendaNoturna.kt`](app/src/main/java/br/fabricaafiliados/autonomo/AgendaNoturna.kt) |
| **Despertar tela & coordenação** | `PowerManager.WakeLock` + `KeyguardManager` + `DespertarAgendaActivity` (`showWhenLocked="true"`, `turnScreenOn="true"`) + reserva exclusiva de tela | Acorda a tela com bloqueio não seguro em até 6s; aguarda desbloqueio humano se houver PIN/senha; impede conflito entre geração, gravação e postagem | [`DespertarAgenda.kt`](app/src/main/java/br/fabricaafiliados/autonomo/DespertarAgenda.kt), [`ReservaTelaPublicacao.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ReservaTelaPublicacao.kt), [`GuardiaoServico.kt`](app/src/main/java/br/fabricaafiliados/autonomo/GuardiaoServico.kt) |
| **Postagem em massa (Lote)** | `WorkManager` + `Mutex` + reserva `lotePublicacaoId` no Room + intervalo aleatorizado determinístico (`120 ± 30s` padrão) | Posta 1 vídeo por vez com cadência independente da grade diária, suporta locais validados e repetições (até 500 posts/lote) | [`PostagemEmMassa.kt`](app/src/main/java/br/fabricaafiliados/autonomo/PostagemEmMassa.kt), [`PlanoPostagemMassa.kt`](app/src/main/java/br/fabricaafiliados/autonomo/PlanoPostagemMassa.kt), [`PostagemMassaActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/PostagemMassaActivity.kt) |
| **Silenciamento operacional** | `AudioManager` (`MODIFY_AUDIO_SETTINGS`) | Zera o volume de mídia ao iniciar qualquer automação ou macro | [`VolumeAutomacao.kt`](app/src/main/java/br/fabricaafiliados/autonomo/VolumeAutomacao.kt) |

---

## 13. Automação de UI, Visão Computacional (`BoxDetector`) e Macro Engine

Esta é uma das partes mais sofisticadas do projeto e pode ser reutilizada para automatizar qualquer aplicativo Android:

| Camada | Técnica / API usada | Como funciona na prática | Arquivos |
| --- | --- | --- | --- |
| **Serviço de Acessibilidade** | `AccessibilityService` (`foregroundServiceType="specialUse"`), `AccessibilityNodeInfo`, `dispatchGesture` (`Path` + `GestureDescription`), `takeScreenshot` (Android 11+) | Lê a árvore de UI, injeta toques/deslizes naturais e captura screenshots serializados com intervalo mínimo de 650 ms e retry contra `ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT`. | [`ShopeeAutoPosterService.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ShopeeAutoPosterService.kt), [`res/xml/servico_acessibilidade.xml`](app/src/main/res/xml/servico_acessibilidade.xml), [`Tela.kt`](app/src/main/java/br/fabricaafiliados/autonomo/Tela.kt) |
| **Detector híbrido de elementos (`BoxDetector`)** | **8 estratégias em cascata:** `ACCESSIBILITY_ID` → `ACCESSIBILITY_TEXT` → `ACCESSIBILITY_DESC` → `ACCESSIBILITY_CLASS` → `TEMPLATE_MATCHING` (comparação de `Bitmap` PNG) → `COR_REGIAO` (RGB alvo, ex. laranja `#EE4D2D`) → `COORDENADA_RELATIVA` (`0..1`) → `OCR_FALLBACK` (visão via IA) | Permite que a mesma macro funcione em telas com resoluções diferentes e sobreviva a atualizações da Shopee, além de impor `exigirMetadado` e `exigirTextoExato` em botões críticos (`album_fabrica`, `legenda_ok`, `btn_post_final`). | [`BoxDetector.kt`](app/src/main/java/br/fabricaafiliados/autonomo/BoxDetector.kt) |
| **Motor de Macro & 19 passos padrão** | Máquina de execução com pós-condições, retry seguro antes do envio e perfis JSON pré-calibrados para **5 modelos** (`Redmi Note 8`, `Moto G54`, `Poco M6 Pro 4G`, `Redmi 13C`, `Galaxy A20`) | Executa: renovação de curtida → seleção isolada no álbum `FabricaAfiliados` → preenchimento de legenda fechando teclado e `rl_overlay` → vínculo em **Minhas Curtidas / Mais Recente** (verificando título e foto) → ativação do **Rótulo de IA** → postagem ou parada antes de Publicar → rolagem segura pós-postagem. | [`MacroEngine.kt`](app/src/main/java/br/fabricaafiliados/autonomo/MacroEngine.kt), [`MacroPadraoShopee.kt`](app/src/main/java/br/fabricaafiliados/autonomo/MacroPadraoShopee.kt), [`Publicacao.kt`](app/src/main/java/br/fabricaafiliados/autonomo/Publicacao.kt), [`assets/perfis_macro/`](app/src/main/assets/perfis_macro/) |
| **Guardas específicos da Shopee** | Validadores dedicados de árvore/tela e comparação visual | Evitam seleção de vídeo errado, vínculo de produto parecido, sobreposição de legenda e cliques falsos no feed. | [`GaleriaHelper.kt`](app/src/main/java/br/fabricaafiliados/autonomo/GaleriaHelper.kt), [`SelecaoGaleria.kt`](app/src/main/java/br/fabricaafiliados/autonomo/SelecaoGaleria.kt), [`EdicaoLegendaShopee.kt`](app/src/main/java/br/fabricaafiliados/autonomo/EdicaoLegendaShopee.kt), [`CurtidaProduto.kt`](app/src/main/java/br/fabricaafiliados/autonomo/CurtidaProduto.kt), [`SelecaoCurtidos.kt`](app/src/main/java/br/fabricaafiliados/autonomo/SelecaoCurtidos.kt), [`VinculoExatoProduto.kt`](app/src/main/java/br/fabricaafiliados/autonomo/VinculoExatoProduto.kt), [`ComparadorVisualProduto.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ComparadorVisualProduto.kt), [`RotuloIaDetector.kt`](app/src/main/java/br/fabricaafiliados/autonomo/RotuloIaDetector.kt), [`ReinicioShopee.kt`](app/src/main/java/br/fabricaafiliados/autonomo/ReinicioShopee.kt) |
| **Calibração visual & gravação** | Overlay interativo no celular + broadcast ADB (`calibrar.sh`) | Permite desenhar/capturar boxes na tela real de qualquer novo aparelho Android. | [`CalibradorPassosService.kt`](app/src/main/java/br/fabricaafiliados/autonomo/CalibradorPassosService.kt), [`MacroRecorderOverlayService.kt`](app/src/main/java/br/fabricaafiliados/autonomo/MacroRecorderOverlayService.kt), [`calibrar.sh`](calibrar.sh) |

---

## 14. ROI, Testes, Scripts Auxiliares e CI/CD (GitHub Actions)

| Área | Ferramentas / Implementação | Arquivos |
| --- | --- | --- |
| **ROI e atribuição** | Sincronização de conversões GraphQL (`ConversaoShopee`) a cada 12h (opcional), agregação sem duplicidade e feedback de padrões vencedores para o roteirista/Radar | [`SincronizadorShopee.kt`](app/src/main/java/br/fabricaafiliados/autonomo/SincronizadorShopee.kt), [`RoiShopee.kt`](app/src/main/java/br/fabricaafiliados/autonomo/RoiShopee.kt), [`RoiShopeeActivity.kt`](app/src/main/java/br/fabricaafiliados/autonomo/RoiShopeeActivity.kt) |
| **Testes unitários JVM (86 arquivos)** | `JUnit 4.13.2` + `org.json`; toda a lógica pura de domínio (regras UGC, sanitização, circuito de IA, agenda, Whisper, Storyboard, Farmação, pós-postagem, BoxDetector) roda sem Android em segundos | [`app/src/test/java/br/fabricaafiliados/autonomo/`](app/src/test/java/br/fabricaafiliados/autonomo/) |
| **Testes instrumentados (63 arquivos)** | `AndroidJUnitRunner` + Room in-memory + preferências isoladas + argumentos opt-in (`-e ...`) para testes de interface no aparelho | [`app/src/androidTest/java/br/fabricaafiliados/autonomo/`](app/src/androidTest/java/br/fabricaafiliados/autonomo/), [`docs/testes.md`](docs/testes.md) |
| **Scripts de operação e build** | Python 3 + Bash (sem dependências pip externas) | [`scripts/preparar_kokoro.py`](scripts/preparar_kokoro.py) (baixa e valida SHA-256 do Sherpa-ONNX e Kokoro), [`scripts/sincronizar_notas.py`](scripts/sincronizar_notas.py) (sincroniza docs por SHA-256 com cofre externo), [`ativar_acessibilidade.sh`](ativar_acessibilidade.sh), [`calibrar.sh`](calibrar.sh), [`tools/offer_feeder/`](tools/offer_feeder/) |
| **CI/CD no GitHub Actions** | `ubuntu-latest`, `actions/checkout@v4`, `setup-java@v4` (Temurin 17), `setup-python@v5` (3.12), `preparar_kokoro.py`, `./gradlew :app:testDebugUnitTest :app:assembleDebug` e `softprops/action-gh-release@v2` | [`.github/workflows/publicar-apk.yml`](.github/workflows/publicar-apk.yml) |

---

## 15. Licenças e procedência

| Item | Licença | Referência no repositório |
| --- | --- | --- |
| Código-fonte e documentação do Loopa / ShopeeMachine | **MIT** (uso, modificação e distribuição comercial permitidos preservando o aviso) | [`LICENSE`](LICENSE) |
| Runtime `sherpa-onnx` `1.12.15` | **Apache-2.0** | [`app/src/main/assets/licencas/sherpa-onnx-APACHE-2.0.txt`](app/src/main/assets/licencas/sherpa-onnx-APACHE-2.0.txt) |
| Modelo `Kokoro-82M` (`kokoro-multi-lang-v1_0`) | **Apache-2.0** | [`docs/vozes-offline.md`](docs/vozes-offline.md) |
| ONNX Runtime | **MIT** | [`app/src/main/assets/licencas/onnxruntime-MIT.txt`](app/src/main/assets/licencas/onnxruntime-MIT.txt) |
| Dados fonéticos `eSpeak-NG` | **GPL-3.0** *(atenção às obrigações de redistribuição ao empacotar no APK)* | [`app/src/main/assets/licencas/espeak-ng-GPL-3.0.txt`](app/src/main/assets/licencas/espeak-ng-GPL-3.0.txt) |
| Fonte `Poppins` | **SIL Open Font License (OFL)** | [`app/src/main/assets/licencas/poppins-OFL.txt`](app/src/main/assets/licencas/poppins-OFL.txt) |
| 10 trilhas instrumentais | **CC0-1.0** (domínio público) | [`app/src/main/assets/musicas/LICENSE-CC0.txt`](app/src/main/assets/musicas/LICENSE-CC0.txt), [`catalogo.json`](app/src/main/assets/musicas/catalogo.json) |
| `FFmpegKit` (`ffmpeg-kit-full`) | LGPL/GPL conforme build do pacote Maven mantido | [`app/build.gradle.kts`](app/build.gradle.kts) |

---

## 16. Guia rápido: como criar sua própria aplicação a partir deste repositório

### Opção A — Subir e modificar o projeto inteiro do zero

```bash
# 1. Clonar o repositório
git clone https://github.com/pedrond654/Loopa.git
cd Loopa

# 2. Apontar seu Android SDK (compileSdk 34)
echo "sdk.dir=$HOME/Android/Sdk" > local.properties

# 3. Baixar e validar (SHA-256) Sherpa-ONNX 1.12.15 + Kokoro-82M (obrigatório antes do Gradle)
python3 scripts/preparar_kokoro.py

# 4. Rodar todos os testes unitários JVM e compilar o APK debug
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
./gradlew :app:testDebugUnitTest :app:assembleDebug

# 5. Instalar no celular conectado via USB (Android 11+)
adb devices -l
adb -s <SERIAL> install -r app/build/outputs/apk/debug/app-debug.apk
./ativar_acessibilidade.sh <SERIAL>
```

### Opção B — Reaproveitar módulos independentes no seu próprio aplicativo Android

Você não precisa copiar tudo: a arquitetura separa bem **regras puras (JVM)** de **adaptadores Android**. Veja quais arquivos levar conforme o que você quer construir:

| Quero construir no meu app... | Copie estes módulos / arquivos | Dependências necessárias no seu Gradle |
| --- | --- | --- |
| **TTS neural offline em PT-BR (Kokoro Dora/Alex + fallback Android)** | `Narrador.kt`, `ConfigVoz.kt`, `PlanoNarracao.kt`, `scripts/preparar_kokoro.py`, tarefa `verificarKokoro` do `app/build.gradle.kts` | `sherpa-onnx-1.12.15.aar` + `-Xlambdas=class` + `noCompress += listOf("onnx", "bin")` |
| **Cliente multi-IA (7 provedores) com Circuit-Breaker + Keystore AES-GCM** | `Segredos.kt`, `FallbackIa.kt`, `ClienteIa.kt`, `RecuperacaoConteudoUgc.kt` | `okhttp:4.12.0` + `org.json` (Android embutido) |
| **Motor de vídeo vertical 9:16 com FFmpeg + legendas ASS + ducking de trilha** | `VideoRenderEngine.kt`, `MotionDesignLocal.kt`, `SincronizadorLegendaVoz.kt`, `TrilhaInstrumental.kt`, `DuracaoVideo.kt`, `assets/musicas/` | `ffmpeg-kit-full:6.0.3` + `smart-exception-java:0.2.1` |
| **Auditoria de áudio e legendas palavra-a-palavra com Whisper** | `GroqWhisper.kt` + `LegendasAss.gerarPorPalavras` (`MotionDesignLocal.kt`) | `okhttp:4.12.0` + chave Groq |
| **Automação de UI Android resiliente (Boxes + Template Matching + Acessibilidade)** | `BoxDetector.kt`, `MacroEngine.kt`, `Tela.kt`, `CalibradorPassosService.kt`, `CalibracaoOverlayView.kt`, `res/xml/servico_acessibilidade.xml` | `androidx.core:core-ktx` + permissão `BIND_ACCESSIBILITY_SERVICE` |
| **Fila transacional idempotente + retomada de falhas** | `Dados.kt`, `FilaLocal.kt` (veja o guia passo a passo em [`docs/recuperacao-inicio-e-reutilizacao.md`](docs/recuperacao-inicio-e-reutilizacao.md)) | `room-runtime:2.6.1` + `room-ktx:2.6.1` + `work-runtime-ktx:2.9.1` |
| **Cliente GraphQL da API de Afiliados Shopee (assinatura SHA-256)** | `ShopeeGraphql.kt`, `ClienteShopeeApi.kt`, `ConfigShopeeApi.kt`, `Segredos.kt` | `okhttp:4.12.0` |

### Opção C — Adaptar o app completo para outro marketplace (ex.: Mercado Livre, Amazon, TikTok Shop)

1. **Mantenha intactos:** `Segredos`, `FallbackIa`, `Narrador`, `VideoRenderEngine`, `MotionDesignLocal`, `GroqWhisper`, `TrilhaInstrumental`, `BoxDetector`, `MacroEngine`, `Agenda`, `PostagemEmMassa`, `TemaApp`.
2. **Substitua apenas os adaptadores de domínio:**
   - **Ingestão/URLs:** troque `LinkShopee.kt`, `ExtratorShopee.kt` e `ShopeeGraphql.kt` pelo parser/API do novo marketplace.
   - **Macro de destino:** troque `MacroPadraoShopee.kt` e os guardas (`GaleriaHelper`, `CurtidaProduto`, `EdicaoLegendaShopee`, `RotuloIaDetector`) pela sequência de passos e boxes calibrados do app alvo.
   - **Identidade/Pacote:** ajuste `applicationId` em `app/build.gradle.kts`, nome/ícones em `res/` e `marca/`.

---

## Próximos documentos recomendados

- **[README.md](README.md)** — Visão geral e fluxogramas completos da operação.
- **[WORKFLOW.md](WORKFLOW.md)** — Jornada passo a passo do produto à publicação e do código ao APK.
- **[ARQUITETURA.md](ARQUITETURA.md)** — Detalhes internos de Room v11, máquina de estados e invariantes de segurança.
- **[docs/recuperacao-inicio-e-reutilizacao.md](docs/recuperacao-inicio-e-reutilizacao.md)** — Guia prático de portabilidade do contrato transacional de filas sob licença MIT.
- **[docs/testes.md](docs/testes.md)** — Como rodar a suíte JVM e testes instrumentados isolados com segurança.
