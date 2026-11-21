# Testes e validação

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
em 21/11/2026 teve **155 testes, zero falhas e zero erros**. Esse número registra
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
| JVM em 21/11 | 155 testes aprovados | Regras, sem interface real |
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
