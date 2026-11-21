# Fábrica Shopee Autônoma (Android)

App Android nativo em Kotlin para preparar, conferir e publicar vídeos UGC de produtos da Shopee **sem PC**.

**Atualização de 21/11/2026:** vídeos com mínimo de 10 segundos e locução completa,
foto real do produto incorporada, análise das cenas, seleção por curtidos, modo
sem clicar em Publicar, entrada por link, importação de vídeo e múltiplas contas
Gemini. Veja o [guia dos novos controles](docs/ajustes-producao-e-conferencia.md).

**Google Flow automático no celular, homologado em 20/11/2026.** O app anexa a
foto, configura, gera, acompanha e baixa duas cenas e monta o vídeo. A aprovação
humana final permanece obrigatória. Veja [uso e recuperação](docs/google-flow-celular.md)
e [evidências do ciclo real](docs/homologacao-flow-autonomo.md).

O fluxo inteiro roda no aparelho: você compartilha um anúncio da Shopee, o app
extrai os dados públicos e gera o roteiro com IA. O modo Google Flow
gera duas cenas automaticamente; a montagem local com fotos também está disponível. O app
monta o vídeo com narração e legendas e, após aprovação, executa a macro de acessibilidade — até 15 vezes
por dia entre 08h e 23h.

---

## Como funciona

```
Share Shopee ─► Fila (Room) ─► Extração ─► IA (roteiro/legenda)
   ─► Vídeo (FFmpeg + TTS) ─► Conferência ─► Macro 20 passos ─► Publicado
```

1. **Compartilhar** — na Shopee, toque em Compartilhar → *Fábrica Shopee Autônoma*.
   O link vai para a fila local (`share_queue`).
2. **Preparar** — um `WorkManager` extrai título, fotos e preço público, e a IA
   escreve roteiro, legenda SEO e prompt visual.
3. **Produzir** — no modo Google Flow, abra o pacote da fila, gere e importe as
   duas cenas no celular. FFmpeg + `MediaCodec` montam um MP4 vertical 1080×1920
   com narração TTS em português e legendas. A montagem local anterior também
   está disponível no seletor de vídeos do painel.
4. **Conferir** — o vídeo aparece na tela de Conferência; você aprova ou reprova.
5. **Publicar** — só o que for aprovado recebe horário. No horário, a macro de
   acessibilidade executa os 20 passos na Shopee e publica.

Cada card da fila tem uma lixeira para cancelar e remover o item. Veja o
[guia de Google Flow, compartilhamento e lixeira](docs/google-flow-celular.md).

---

## Requisitos

| Item | Versão |
|------|--------|
| JDK | 17 |
| Android SDK | 34 (compileSdk 34, targetSdk 34) |
| minSdk | 30 (Android 11) |
| Gradle | 8.11.1 (wrapper incluso) |

---

## Compilar e instalar

Na raiz do repositório:

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME="$HOME/Android/Sdk"

./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Testes unitários JVM:

```bash
./gradlew :app:testDebugUnitTest
```

Testes instrumentados (precisa de aparelho conectado):

```bash
./gradlew :app:connectedDebugAndroidTest
```

Se houver mais de um aparelho no ADB, compile o APK de teste e escolha o serial:

```bash
./gradlew :app:assembleDebugAndroidTest
adb -s SERIAL install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s SERIAL shell am instrument -w \
  br.fabricaafiliados.autonomo.test/androidx.test.runner.AndroidJUnitRunner
```

---

## Configuração da IA

O app fala com qualquer provedor **compatível com OpenAI** (`/v1/chat/completions`)
ou com o **Google Gemini** nativo. As chaves ficam cifradas no aparelho
(`Segredos` / Android Keystore), nunca em texto puro.

No app: **Configurar Chaves de IA** → escolha o provedor → informe modelo,
base HTTPS e chave → **Testar e Salvar**.

| Provedor | Base HTTPS | Modelo de exemplo |
|----------|-----------|-------------------|
| River (OpenAI-compatível) | `https://api.river.ai/v1` | `deepseek-ai/DeepSeek-V4.1-Flash` |
| OpenAI | `https://api.openai.com/v1` | `gpt-4o-mini` |
| Google Gemini | (nativo) | `gemini-3.5-flash` |
| NVIDIA NIM | `https://integrate.api.nvidia.com/v1` | `meta/llama-3.2-90b-vision-instruct` |

Também dá para pré-preencher e validar automaticamente via `adb`:

```bash
adb shell am start -n br.fabricaafiliados.autonomo/.SetupWizardActivity \
  --es extraToken 'SUA_CHAVE' \
  --es extraModelo 'deepseek-ai/DeepSeek-V4.1-Flash' \
  --es extraEndpoint 'https://api.river.ai/v1' \
  --es extraProvedor 'OPENAI_COMPATIVEL' \
  --ez auto_validar true
```

---

## Permissões necessárias

O app não publica sozinho sem todas elas:

- **Acessibilidade** (`ShopeeAutoPosterService`) — executar a macro de toques.
- **Bateria sem restrições** — não deixar o Android matar a produção.
- **Alarmes exatos** — disparar a grade diária nos horários certos.
- **Notificações** — resumo da fila e avisos de produção.
- **Mídias** (`READ_MEDIA_VIDEO` / `READ_MEDIA_IMAGES`) — ler o vídeo gerado.
- **Janela flutuante** — overlay de calibração dos cliques.

O checklist em **Configuração → Permissões Operacionais** mostra o que falta e
leva direto à tela do Android correspondente.

Ativar acessibilidade por script (útil em testes):

```bash
./ativar_acessibilidade.sh
```

> Após `adb shell am force-stop`, o Android desvincula o serviço de
> acessibilidade. Rode o script de novo antes de testar.

---

## Agenda com tela apagada

Com bloqueio em **Nenhum**, o app acorda a tela no horário aprovado, confirma
que ela está acessível e mantém ligada durante a macro. Depois libera a
manutenção para o Android voltar ao tempo normal de tela. Acessibilidade,
alarmes exatos e a macro de publicação precisam estar configurados. Se houver
senha exigida ou o Android impedir o despertar, o item aguarda desbloqueio.
Veja [funcionamento e testes](docs/agendamento-tela-apagada.md).

---

## Macro de publicação

A macro padrão da Shopee tem 20 passos: buscar o produto, abrir o vídeo, escrever
legenda, vincular ao carrinho laranja e publicar.

- **Calibrar cliques** — overlay flutuante mede onde você toca e salva as
  coordenadas normalizadas (0..1) de cada passo.
- **Editar passos** — ajuste seletores, coordenadas, pausas e passos de digitação.
- **Testar passo** — executa um passo isolado para validar antes de publicar.

A detecção de elemento usa cascata de fallbacks: árvore de acessibilidade →
template visual → cor alvo → coordenadas relativas → OCR.

Na galeria, o álbum exige o nome exato `FabricaAfiliados` e a seleção só avança
com uma única mídia visível, correspondente ao URI isolado no MediaStore. O
rótulo de conteúdo gerado por IA é ativado e conferido visualmente antes de
prosseguir. Veja o [diagnóstico e os testes desses controles](docs/galeria-e-rotulo-ia.md).

Calibração remota por `adb` (sem tocar na tela):

```bash
./calibrar.sh
```

---

## O que funciona sozinho e o que exige escolha

Depois do setup, o app mantém uma notificação com a quantidade de vídeos
planejados para hoje e os próximos dias.

Conceder permissões e informar a chave **não** basta para publicar sozinho.
Faltam duas decisões no painel:

- **A macro de publicação** — sem escolhê-la, o horário apenas encaminha o vídeo
  para conferência. Publicar é irreversível e o app não cria esse caminho sozinho.
- **O modo de confirmação** — desligado, a macro executada conta como publicada;
  ligado, você confirma o desfecho.

Também é preciso que o anúncio traga ao menos uma foto aprovada na triagem.

---

## Estrutura do projeto

```
.
├── app/src/main/java/br/fabricaafiliados/autonomo/
│   ├── ShopeeShareReceiverActivity.kt   # recebe o share da Shopee
│   ├── PainelActivity.kt                # painel principal
│   ├── SetupWizardActivity.kt           # configuração e checklist
│   ├── ConferenciaActivity.kt           # aprovar/reprovar vídeos
│   ├── RadarActivity.kt                 # minerar achadinhos com IA
│   ├── FilaLocal.kt                     # fila + ProducaoWorker
│   ├── VideoRenderEngine.kt             # FFmpeg + TTS + legendas
│   ├── ClienteIa.kt                     # Gemini / OpenAI-compatível
│   ├── ExtratorShopee.kt                # dados públicos do anúncio
│   ├── ShopeeAutoPosterService.kt       # AccessibilityService
│   ├── MacroEngine.kt                   # executor dos passos
│   ├── BoxDetector.kt                   # detecção de elementos
│   ├── GaleriaHelper.kt                 # isola o vídeo para a Shopee
│   └── TesteAutomatico.kt               # teste ponta a ponta (9 etapas)
├── app/src/test/                        # testes unitários JVM
├── app/src/androidTest/                 # testes instrumentados
├── gradle/                              # wrapper do Gradle
├── ativar_acessibilidade.sh             # habilita o serviço via adb
├── calibrar.sh                          # calibração remota via adb
└── ARQUITETURA.md                       # arquitetura e viabilidade
```

---

## Teste automático ponta a ponta

O app traz um teste completo que roda sozinho, com produto **aleatório** da Shopee:

```bash
adb shell am start -n br.fabricaafiliados.autonomo/.PainelActivity \
  --ez iniciar_teste_completo true
adb logcat -s FabricaAuto
```

Nove etapas verificadas:

1. Minerar produto aleatório (Radar IA)
2. Compartilhar link → fila
3. Processar fila → criar postagem
4. Gerar conteúdo com IA e validar (`ConteudoUgc.validar`)
5. Produzir vídeo (pelo menos 10 s, 1080×1920, com áudio)
6. Executar macro até o ponto anterior à publicação
7. Validar o carrinho laranja (OCR + cor)
8. Encerrar **antes** de publicar (modo seguro)
9. Registrar resultado no banco (`CONFERIR_PUBLICACAO`)

O relatório sai no logcat e num diálogo na tela, com tempo por etapa, taxa de
detecção de elementos e prints de falha.

---

## Depuração

```bash
# Logs unificados do app (métricas, boxes, macro)
adb logcat -s FabricaAuto

# Estado da fila no banco
adb shell "run-as br.fabricaafiliados.autonomo \
  sqlite3 databases/fabrica-autonoma.db \
  'SELECT id, estado, horario FROM PostagemAgendada ORDER BY id DESC LIMIT 10;'"
```

---

## Aviso

Publicar em nome de uma conta Shopee é irreversível. O app **não** publica nada
sem que você aprove o vídeo na Conferência e escolha a macro de publicação no
painel. Use com responsabilidade e respeite os termos de uso da plataforma.

O [relatório de arquitetura e viabilidade](ARQUITETURA.md) detalha o que foi
implementado, os testes e as condições de homologação.
