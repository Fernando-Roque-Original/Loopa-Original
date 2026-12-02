# Contexto de continuação — `Loopa` / `ShopeeMachine`

**Revisado em `02/12/2026`.** Priorize sempre o estado real do checkout (`git status`, `git log`, `git remote -v`) e do aparelho conectado antes de alterar código ou instalar APK. Checkpoints históricos anteriores permanecem preservados em [`docs/historico-continuacao-2026-11-20.md`](docs/historico-continuacao-2026-11-20.md).

---

## 1. Ambiente, repositório e build

- **Projeto:** Android nativo em Kotlin (`Loopa` / `ShopeeMachine`), módulo `app/`, `applicationId = br.fabricaafiliados.autonomo`.
- **Pasta de trabalho:** `/mnt/5FB3C7701CABB9B3/Projetos IA/FabricaAfiliados`.
- **Toolchain:** Linux/Bash, **JDK 17**, **Android SDK 34** (`minSdk 30`), **Kotlin 2.1.20**, **AGP 8.9.1**, **KSP 2.1.20-2.0.1**, **Gradle 8.11.1** (wrapper incluso), **Python 3.12+**.
- **Remotes Git:**
  - `novo` → `git@github.com:pedrond654/Loopa.git` (branch `main`, CI/CD em `.github/workflows/publicar-apk.yml` gerando release `latest`).
  - `origin` aponta para outro repositório (`Fernando-Roque-Original/FabricaAfiliados.git`); confira sempre o remote antes de qualquer push.
- **Escala atual:** 155 arquivos `.kt` principais · 86 arquivos de testes unitários JVM · 63 arquivos de testes instrumentados.
- **Licença:** código e documentação sob [MIT](LICENSE) (uso comercial permitido preservando avisos; dependências mantêm suas próprias licenças — veja [`STACK.md`](STACK.md)).

---

## 2. Estado técnico atual (invariantes que NÃO podem regredir)

1. **Banco Room na versão `11`** (`fabrica-autonoma.db`) com **10 migrações aditivas (`1→11`)** e sem `fallbackToDestructiveMigration()`. Schemas JSON versionados em `app/schemas/br.fabricaafiliados.autonomo.FabricaDb/`.
2. **Contrato único de início, retomada e ordem explícita (`FilaLocal`):** `preparar`, `comecarSelecionadas`, `comecarTodos` e `comecarLoja` convergem em `autorizarSelecionadas`, sempre com retomada padrão para erros sem vídeo e pausas elegíveis. **Não reintroduza uma flag pública `retomar=false`.** Itens escolhidos na aba Vídeos recebem `ordemFila` crescente e têm prioridade sobre itens `NULL` (Farmação/Modo Noturno) em `proximaProducao` e `proximaProducaoPorComissao`.
3. **Validação de medidas vs preços (`SanitizadorComercial`):** dimensões numéricas com unidade final (ex.: `45 por 70 centímetros`) não são preços; mantenha os testes negativos para moeda, desconto, promoção, parcelamento e valores fora da medida.
4. **7 Slots de IA + Circuit-Breaker + Auto-correção:** `FallbackIa` gerencia Gemini (`gemini-3.5-flash-lite` padrão), NVIDIA NIM, River, Cerebras, Groq, Cohere e OpenRouter (chaves cifradas em Android Keystore AES-GCM + AAD via `Segredos`). `CircuitBreakerIa` aplica cooldown de 5 min em HTTP 429/5xx/timeout; `RecuperacaoConteudoUgc` corrige conteúdo inválido em até 2 tentativas/provedor e 6 no total.
5. **Motores de vídeo e Storyboard 2×3:**
   - `OrdemGeracao` suporta `storyboard`, `gemini`, `flow`, `local_gemini` e `local`, com auto-roteamento para local em `ComplexidadeVisual.ALTA` no modo Padrão.
   - **Storyboard 2×3:** Etapa 1 gera 1 imagem vertical 2×3 (6 painéis, SHA-256); Etapa 2 gera 1 vídeo com voz no Gemini ou 3 trechos de 6s no Flow. Opção **Roupas** alterna entre Storyboard com modelo (conferido visualmente antes de animar) ou padrão geral.
   - `ENVIO_ARMADO` é persistido **antes** do toque em Gerar/Enviar/Baixar; trocas automáticas nunca ocorrem em envio incerto, geração ativa, resultado ou download.
   - Contas Gemini giram ciclicamente (`A → B → C → A`) com espera por conta em `CotaGemini`. Avisos de atividade incomum no Flow gravam pausa persistente sem acionar rodízio de contas por esse motivo.
6. **Renderização (11–12s), Voz Offline (Kokoro) & Groq Whisper:**
   - MP4 final **1080×1920 @ 30 fps** com alvos determinísticos de **11,1 a 11,9s** (`DuracaoVideo`, validação `11–12s`). Locução completa preservada (ajuste até 15%, sem corte de palavras).
   - Voz offline via **Sherpa-ONNX 1.12.15 + Kokoro-82M v1.0** (`pf_dora` #42, `pm_alex` #43, WAV 24 kHz, `Mutex` global para o eSpeak-NG) com fallback automático para Android TTS offline em RAM `≤ 3,1 GB` ou OOM.
   - **Groq Whisper (`whisper-large-v3-turbo`)** audita voz do Gemini (idioma, cobertura, produto, CTA), apara apenas o silêncio inicial (preservando silêncio final) e sincroniza legendas ASS; voz reprovada/indisponível cai na voz offline sem nova geração de vídeo.
   - **10 trilhas instrumentais CC0-1.0** em `assets/musicas/` (`-34 LUFS` fundo / `-16 LUFS` voz) e 3 opções de capa (`Sem capa`, `Ofertas Absurdas`, `Minha imagem da galeria`).
7. **Farmação, Modo Noturno & API Shopee opcional:**
   - `ConfigShopeeApi` alterna `SEM_API` (padrão) e `COM_API` (GraphQL SHA-256). `GuardaPublicacaoShopee` revalida oferta sem cache antes da macro. `SincronizadorShopee` + `RoiShopee` cruzam conversões sem duplicar comissão.
   - `FarmacaoService` (`START_NOT_STICKY`) + **Popup flutuante (`PopupFarmacaoOverlay`)** monitoram bateria/tempo a cada 1s, aplicam diversidade por 12 categorias e transferem candidatos separados do pool para `AGUARDANDO_INICIO` ao parar.
   - `ModoNoturno` suporta busca simples ou Farmação noturna com limites próprios e parada no fim da janela; nunca publica automaticamente.
8. **Postagem em Massa, Liberação Local, Versões & Repetições:**
   - `PostagemEmMassa` usa `lotePublicacaoId` isolado da grade diária, intervalo padrão `120 ± 30s` após conclusão da anterior, dispensa opcional de conferência apenas para montagens locais com evidência íntegra (`LiberacaoLocal`), posts derivados (`PostsDerivados`) e repetições (1–100, teto 500/lote) respeitando intervalo mínimo por `videoSha256`.
9. **Macro Shopee (19 passos) e Perfis:**
   - 5 perfis pré-calibrados (**Redmi Note 8**, **Moto G54**, **Poco M6 Pro 4G**, **Redmi 13C**, **Galaxy A20**), `VolumeAutomacao.zerar` no início de qualquer automação, `BoxDetector` (8 estratégias), `EdicaoLegendaShopee` fechando teclado/`rl_overlay`, busca obrigatória do álbum `FabricaAfiliados`, screenshots serializados (650 ms, retry erro 3), renovação estável da curtida e rolagem segura pós-postagem.

---

## 3. Comandos essenciais de desenvolvimento e validação

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME="$HOME/Android/Sdk"

# Preparar binários/modelos Kokoro (fora do Git)
python3 scripts/preparar_kokoro.py

# Compilar e rodar testes unitários JVM
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest

# Sincronizar documentação com cofre externo (somente hashes)
python3 scripts/sincronizar_notas.py --destino <CAMINHO_COFRE> --verificar
```

- **Nunca execute a suíte `androidTest` inteira no aparelho de uso** (há classes legadas que limpam tabelas reais). Use sempre classes isoladas em memória/preferências temporárias conforme [`docs/testes.md`](docs/testes.md).
- Após instalar, fazer force-stop ou instrumentação, verifique o vínculo da acessibilidade (`./ativar_acessibilidade.sh <SERIAL>`), preservando outros serviços ativos no aparelho.
- Nunca versione `saida/`, APKs, bancos reais, logs ou credenciais.

---

## 4. Referências principais

- **[`STACK.md`](STACK.md):** stack tecnológica completa por módulo + guia para criar outra aplicação a partir daqui.
- **[`README.md`](README.md):** visão geral com 4 fluxogramas Mermaid e índice de toda a documentação.
- **[`WORKFLOW.md`](WORKFLOW.md):** guia do produto à publicação e pipeline CI/CD.
- **[`ARQUITETURA.md`](ARQUITETURA.md):** componentes Kotlin, Room v11 e máquina de estados.
- **[`docs/recuperacao-inicio-e-reutilizacao.md`](docs/recuperacao-inicio-e-reutilizacao.md):** diagnóstico do início unificado, medidas físicas e guia MIT de portabilidade.
- **[`docs/testes.md`](docs/testes.md):** validações recentes, testes isolados e evidências.
