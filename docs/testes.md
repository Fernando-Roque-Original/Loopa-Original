# Testes e validação

## Volume zero ao iniciar automações — 22/11/2026

`VolumeAutomacaoDeviceTest` passou no Redmi: elevou a mídia a 2, iniciou uma
macro de um único DELAY em `com.android.settings` e confirmou volume 0. A segunda
aplicação também manteve 0 (`VOLUME_MACRO_OK`). Não depende de a macro ser da
Shopee e não altera configurações na tela de destino nem publica conteúdo.

`VolumeAutomacao` usa a permissão normal `MODIFY_AUDIO_SETTINGS` e confirma
`STREAM_MUSIC=0` antes da operação. As entradas de macro, passos avulsos,
gravação, testes, busca noturna, Gemini, Flow e montagem local chamam essa regra.
O controle é do volume de reprodução do celular; os arquivos de locução e
música continuam sendo montados normalmente. Não restaura o volume ao terminar.

## Modo noturno e método ao refazer — 22/11/2026

- **176 testes JVM** aprovados, sem falhas.
- **7 instrumentados de regeneração/fila**: `MetodoGeracaoDeviceTest` (1),
  `OrdemGeracaoDeviceTest` (2), `RevisaoVisualDeviceTest` (1) e
  `FilaInicioManualDeviceTest` (3), com dados isolados.
- **7 instrumentados do modo noturno**: `ModoNoturnoDeviceTest` (3, banco em
  memória), `MigracaoNoturnaDeviceTest` (1, arquivo próprio criado pelo schema
  público v2), `AlarmeNoturnoDeviceTest` (1, preferências isoladas e alarme futuro
  restaurado no finally), `GarimpoNoturnoDeviceTest` (1, navegação opt-in) e
  `MontagemNoturnaDeviceTest` (1, postagem e mídia sintética exclusivas).
- A busca real confirmou Tendência, segundo toque no nome, anúncio normal,
  link com loja/item e imagem. Terminou sem gravar produto ou iniciar produção
  (`GARIMPO_NOTURNO_OK`). Exige `permitirBuscaNoturna=true`.
- A montagem local noturna completou com voz, música e foto, em `PRONTO`, sem
  aprovação/horário/publicação; apenas o registro/mídia de teste foi removido
  (`MONTAGEM_NOTURNA_OK`). Não usa IA paga.
- Migração real no Redmi: v2→v3→v4, mantendo os 61 produtos e as 61 postagens.
  A tela mostrou liga/desliga, janela 01:00–08:00 e as quatro opções de método.
  O modo permanece desligado.

Evidências em `saida/modo-noturno/`, ignoradas pelo Git. O teste do alarme
confere registros agendados, sem confundir o histórico de cancelamentos com
alarmes ativos. Não houve publicação, geração paga ou teste de uma madrugada
inteira; Doze e mudanças futuras da Shopee permanecem limites do Android/UI.

## Validação em 22/11/2026 — fidelidade, curtida e música

- **164 testes JVM**, zero falhas; APK debug e APK de testes compilados.
- **6 testes instrumentados**: `PublicarAgoraDeviceTest` (3, banco em memória,
  incluindo recuperação sem republicar) e `RenderDeviceTest` (3, mídia sintética,
  render com 1/3 fotos e locução de 14s). As saídas incluem trilha instrumental.
- `RenovacaoCurtidaDeviceTest` passou nos dois anúncios que estavam presos na
  fila: renovação `[true, false, true]` e nova curtida `[false, true]`, com
  persistência ao reabrir e postagem inalterada. Usa `permitirRenovacaoCurtida=true`
  e `produtoId` de um registro existente. Não seleciona mídia nem publica.
- Os cinco MP3 foram conferidos por SHA-256 e decodificados com `ffprobe`.
  A saída sintética com música foi decodificada: pico de -12,7 dBFS, sem clipping,
  com sinal musical adicional à voz sintética. Isso verifica mixagem, não uma
  avaliação subjetiva de volume em todos os aparelhos.
- Após a instalação, os dois itens interrompidos estavam em
  `CONFERIR_PUBLICACAO`; o item que já estava `PRONTO` permaneceu nesse estado.

Evidências locais ignoradas pelo Git: `saida/ajustes-2026-11-22/`.
APK: `saida/FabricaAfiliados-2026-11-22-fidelidade-musica.apk`, instalado no Redmi
Note 8. Nenhuma nova geração remota ou publicação foi executada nestes testes.
As regras dos prompts e da análise visual foram verificadas no código e nos
testes JVM; isso não comprova fidelidade de toda geração futura.

Guia revisado em **21/11/2026**. Testes JVM validam regras; instrumentação pode
abrir aplicativos, alterar configurações ou usar dados do aparelho, conforme
a classe. Uma compilação aprovada não comprova publicação nem geração remota.

## Compilação e testes JVM

Na raiz do projeto, com JDK 17 e Android SDK 34 configurados:

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME="$HOME/Android/Sdk"
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
```

Os relatórios JVM ficam em `app/build/reports/tests/testDebugUnitTest/` e os
XMLs em `app/build/test-results/testDebugUnitTest/`. A última execução registrada
em 21/11/2026 teve **159 testes, zero falhas e zero erros**. Esse número registra
aquela execução; novos testes podem alterá-lo.

## Escolher um teste de aparelho

Não execute `connectedDebugAndroidTest` indiscriminadamente no aparelho de uso:
há testes legados que limpam tabelas reais. Leia a classe e prefira dados
isolados. Use `adb devices -l` e substitua `SERIAL` em todos os comandos.

```bash
adb -s SERIAL install -r app/build/outputs/apk/debug/app-debug.apk
adb -s SERIAL install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s SERIAL shell am instrument -w -r \
  -e class br.fabricaafiliados.autonomo.RotacaoGeminiDeviceTest,br.fabricaafiliados.autonomo.PublicacaoSemPublicarDeviceTest \
  br.fabricaafiliados.autonomo.test/androidx.test.runner.AndroidJUnitRunner
```

Essas duas classes usam banco em memória; a rotação também separa arquivos e
preferências. Não abrem Gemini/Shopee nem enviam pedido de geração/publicação.
Depois da instrumentação, confira se o serviço de acessibilidade continua vinculado.

## Fila manual, revisão visual e referências Gemini

Em 21/11/2026 passaram **25 testes instrumentados isolados** no Redmi Note 8:
`FilaInicioManualDeviceTest`, `RevisaoVisualDeviceTest`, `ReferenciasGeminiDeviceTest`,
`FilaCompartilhamentoDeviceTest`, `FilaPublicacaoDeviceTest`, `OrdemGeracaoDeviceTest`,
`RotacaoGeminiDeviceTest` e `GeminiPacoteDeviceTest`. Usam banco em memória,
preferências separadas e/ou arquivos temporários. Não enviam geração nem postagem.

Verificam espera sem produção, início individual e em lote, FIFO durante a geração
e montagem, reserva concorrente, novo link fora do lote, reenvio sem reiniciar,
correção do prompt e retorno ao mesmo motor após a primeira reprovação, passagem
para local após a segunda, persistência e arquivamento, três URIs com permissão,
deduplicação das fotos e prancha com as mesmas referências.

`ReferenciasGeminiShareDeviceTest` exige `permitirAnexosGemini=true`: abre a
interface real do Gemini e testa anexar três imagens sintéticas ou uma prancha.
Em 21/11/2026 passou no Redmi Note 8: **três anexos individuais confirmados**
(`MULTIPLO=true PRANCHA=false FOTOS=3 SEM_ENVIO=true`). Nunca toca em Enviar/Gerar;
não é uma homologação de geração remota. Evidência em `saida/fila-revisao/share-device.txt`.

Evidências locais ignoradas pelo Git: `saida/build-fila-revisao.txt` e
`saida/fila-revisao/device.txt`. Veja [comportamento e limites](fila-manual-e-revisao-visual.md).

## Navegação e mudanças na curtida

Os testes abaixo exigem acessibilidade habilitada, tela desbloqueada e ausência
de outra automação. Os argumentos opt-in evitam execução casual; não transformam
um teste em simulação. Eles operam a interface real.

| Classe | Opt-in e pré-condições | Ação |
| --- | --- | --- |
| `ReinicioShopeeDeviceTest` | `permitirNavegacaoShopee=true` | Navega até a biblioteca e recupera a home três vezes |
| `ReinicioShopeeDeviceTest` | `permitirAberturaGoogle=true` | Abre Flow/Gemini a frio, sem enviar geração |
| `CurtidosShopeeDeviceTest` | `permitirSelecaoCurtidos=true`; seletor de produtos já aberto | Entra em Minhas Curtidas, usa o primeiro item e confirma o vínculo no formulário |
| `RenovacaoCurtidaDeviceTest` | `permitirRenovacaoCurtida=true`, `produtoId=ID`; produto já curtido | Executa a preparação real, observa curtido → não curtido → curtido e confere persistência |
| `PosPostagemFeedDeviceTest` | `permitirTesteFeedPosPostagem=true` | Confirma feed `Live e Vídeo`, valida deslize sem abrir teclado e recuperação de busca/IME, sem publicar nem tocar no banco |
| `DespertarAgendaDeviceTest` | `permitirTesteDespertar=true` | Usa alarme/tela reais com dados isolados; para antes da macro |

Para renovar uma curtida, escolha um **ID de Produto do Room** do aparelho,
com título/link válidos e já curtido na conta Shopee conectada. Não é o ID do
anúncio na URL nem, necessariamente, o ID da postagem. Troque `ID_PRODUTO`:

```bash
adb -s SERIAL shell am instrument -w -r \
  -e class br.fabricaafiliados.autonomo.RenovacaoCurtidaDeviceTest \
  -e permitirRenovacaoCurtida true -e produtoId ID_PRODUTO \
  br.fabricaafiliados.autonomo.test/androidx.test.runner.AndroidJUnitRunner
```

A preparação é seguida apenas de um DELAY, sem seleção de vídeo ou postagem.
O teste verifica a sequência `[true, false, true]`, reabre o anúncio e compara
a postagem com seu estado inicial. Se interrompido entre os toques, tenta
restaurar a curtida inicial quando a página correta ainda está disponível.

## Geração real e teste completo

`RecuperacaoLegendaDeviceTest` exige `permitirRecuperacaoLegenda=true` e
`postagemId=ID`, com o formulário da postagem #190 do incidente já aberto
(legenda contendo Karaokê, produto e vídeo vinculados). Reproduz teclado/máscara
por toque real, fecha a edição, ativa IA e repete a ativação, testa três capturas
concorrentes e confere registro inalterado. Nunca executa Postar; deixa IA ligada.
Em 22/11 passou em 9,125 s, junto de 180 testes JVM. Consulte o
[diagnóstico do bloqueio](legenda-bloqueando-publicacao.md).

O botão interno **Teste Completo (Produto Aleatório)** pode consultar serviços
de IA e criar vídeo. No caminho local, usa modo seguro e encerra antes de Postar;
com geração Google, aguarda a produção e termina na conferência humana. O antigo
extra `iniciar_teste_completo` via ADB não é atendido pela Activity.

`PrepararHomologacaoFlowDeviceTest` é uma preparação opt-in que pode disparar
pedido real depois que a fila retoma a acessibilidade. Pode consumir cota/créditos;
seu sucesso isolado não comprova um vídeo concluído. Consulte o
[registro de homologação do Flow](homologacao-flow-autonomo.md) antes de usá-lo.

## Evidências registradas

| Prova | Resultado observado | Limite |
| --- | --- | --- |
| JVM em 21/11 | 159 testes aprovados | Regras, sem interface real |
| Contas/rotação no aparelho | Cotas independentes e três contas antes de Flow | Falhas simuladas, sem consumir geração |
| Seletor Shopee | Saiu de Todos, confirmou Minhas Curtidas, adicionou o primeiro produto sem busca | Começou no seletor já aberto; não publicou |
| Renovação de curtida | Produto #151 já curtido, sequência completa e persistência ao reabrir, 36,3s | Não selecionou vídeo nem publicou |
| Feed pós-postagem | `PosPostagemFeedDeviceTest` confirmou feed limpo, rolagem sem teclado e recuperação de busca/IME em 23,46s | Sem publicar vídeo |
| Ciclos reais Flow/Gemini de 20/11 | Geração, download e montagem até PRONTO ([Flow](homologacao-flow-autonomo.md), [Gemini/Shopee](reinicio-shopee.md)) | Interfaces e contas daquela validação; sem comprovar publicação |

Logs e capturas ficam localmente em `saida/`, ignorados pelo Git. Para as provas
de curtidos/rotação, veja `saida/correcoes-gemini-curtidos/`. Relatos anteriores
([homologação do Flow](homologacao-flow-autonomo.md), [reinício/Gemini](reinicio-shopee.md),
[galeria/rótulo](galeria-e-rotulo-ia.md) e [auditoria](correcoes-auditoria.md))
registram outras quantidades de testes ou vídeos antigos de 9,67s: são medições
datadas, não a duração final mínima da implementação atual.
