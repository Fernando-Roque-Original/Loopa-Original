# Homologação do Flow autônomo — 20/11/2026

## Ambiente e resultado

Redmi Note 8 com Android 13; Google Flow `com.google.android.apps.labs.whisk`,
versão **1.620.2**. Desenvolvimento em Linux Mint, Bash, JDK 17 e Android SDK local.

O ciclo **#112** operou integralmente o Flow sem escolha manual de referência,
colagem de prompt, clique Gerar, download ou importação por cena. Iniciou pelo
monitor da fila, retomou após atualização/reconexão da acessibilidade, gerou duas
cenas, importou os clipes e montou o vídeo. Terminou **PRONTO**, com `aprovadaEm`
e `horario` nulos. Nenhuma macro da Shopee foi executada.

A fonte foi uma cópia isolada dos dados já preparados do anúncio real **#106**
(Air Fryer Gaabor), incluindo roteiro, legenda e foto aprovados anteriormente.
Isso testa o ciclo nativo completo e a ativação automática de um pacote novo;
não é uma nova consulta à Shopee nem uma nova chamada ao provedor de roteiro.
A extração do compartilhamento foi validada na entrega anterior e preservada.

O setup instrumentado não produz clipes fictícios nem simula sucesso do Google.
Seu retorno apenas prepara o registro; a conclusão abaixo foi observada depois,
no app oficial, no MediaStore, no armazenamento privado e no banco real.

## Evidência do ciclo

Horários locais do aparelho (America/Bahia):

| Etapa | Evidência |
| --- | --- |
| 09:32:02 | Executor iniciou #112 automaticamente a partir de AGUARDANDO_FLOW |
| Referência | Arquivo exato `FAB-FLOW-112-bd0767b85bbc.jpg`; ação nativa de seleção após revelar a miniatura inteira |
| 09:32:32 | Cena 1 armada e enviada em `FAB112-mwoyksic-C1` |
| Interrupção | APK atualizado; serviço reconectado; retomada observou GERANDO no mesmo projeto |
| 09:33:35–38 | Download original e importação da cena 1, MediaStore ID `1002134877` |
| 09:34:07 | Cena 2 armada e enviada em `FAB112-mwoyksic-C2` |
| 09:34:55 | Resultado da segunda cena observado na interface |
| 09:34:59–09:35:02 | Download original e importação da cena 2, MediaStore ID `1002134878` |
| 09:35:23 | Exportação `FAB-112.mp4`, MediaStore ID `1002134879` |

As duas cenas ficaram CONCLUIDA na sessão. Os resultados nativos foram
`Opening air fryer basket` e `Air fryer product demonstration`.

- Cena 1 SHA-256: `1c8791d726f1cfa119d6a776588fc01aa4e855e569ef9c61fc2cdb19ff0c4f98`.
- Cena 2 SHA-256: `e9403393e121261005cbe947230d45e3e15551f53cc1a7aac600f4ffd61e6b82`.
- Projeto e `envioArmadoEm` da cena 1 permaneceram iguais antes e depois da interrupção.
- FFprobe: vídeo **1080×1920 / 10,600 s**, áudio **10,616 s**.
- Quadro do MP4 final conferido visualmente: produto, mãos e legenda portuguesa renderizada.
- Banco: **PRONTO / aprovadaEm=NULL / horario=NULL** antes da limpeza do teste.

O anúncio #106 também ficou PRONTO, sem aprovação/horário, e permanece para
conferência do usuário. Ele foi usado durante o diagnóstico com intervenções
na primeira seleção de foto e na primeira confirmação de download; **não é a
prova do ciclo sem intervenção**. A prova de autonomia é o caso #112.

A cópia #112 é identificada por origem `teste-flow-real://...`, sem IDs para
postagem. Após registrar a evidência, ela foi removida pela mesma função da lixeira;
o vídeo exportado é preservado. Não deixar um item de homologação ser aprovado
ou agendado como se fosse anúncio de produção.

## Erro remoto exercitado

O anúncio #105 anexou sua referência e pediu geração automaticamente. O Google
retornou falha com reembolso. A sessão preservou o recibo e permitiu uma tentativa
extra, em `FAB105-mwobbbfn-C1-T2`. O Google falhou novamente e exibiu:

> Falha ao gerar áudio. Tente usar outro comando ou envie feedback.

O executor encerrou após duas tentativas, sem terceiro envio, sem baixar arquivo
de outro anúncio e sem montar um vídeo fictício. Esse item permanece aguardando
tratamento do erro. Não foi comprado plano/crédito nem trocada a conta Google.

## Testes reproduzíveis

Validação local e testes de sessão, que não solicitam gerações no Google:

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ANDROID_HOME="$HOME/Android/Sdk" \
  ./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
adb -d install -r app/build/outputs/apk/debug/app-debug.apk
adb -d install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -d shell am instrument -w \
  -e class br.fabricaafiliados.autonomo.FlowAutoStoreDeviceTest,br.fabricaafiliados.autonomo.RemoverFilaDeviceTest \
  br.fabricaafiliados.autonomo.test/androidx.test.runner.AndroidJUnitRunner
```

Resultado: **69 testes JVM**, zero falhas; **4 testes instrumentados** de
sessão/remoção aprovados. Cobrem intenção durável, interrupção incerta sem reenvio,
arquivo anterior/pendente/de outro proprietário, ambiguidade entre downloads,
limite de repetição, corrupção do registro, cancelamento e callbacks atrasados.

**Não rodar toda a suíte instrumentada no aparelho do usuário.** Testes legados
de conferência/resumo limpam o banco. Os testes acima isolam seus próprios dados.

Preparação de um novo ciclo real: somente opt-in explícito; usa créditos da conta.
O caso fonte precisa ter foto e roteiro preparados. A preparação atual usa os
prompts vigentes, sem exigir a frase Kinetic POV de pacotes históricos.
O argumento motorHomologacao seleciona flow (padrão) ou gemini; o pacote de
teste usa somente esse motor, sem troca automática durante a homologação. Não executar para refazer uma evidência já obtida.

```bash
adb -d shell am instrument -w \
  -e class br.fabricaafiliados.autonomo.PrepararHomologacaoFlowDeviceTest \
  -e permitirGeracaoReal true -e fonteFlow 106 \
  br.fabricaafiliados.autonomo.test/androidx.test.runner.AndroidJUnitRunner
```

Depois de abrir a Fábrica e conectar a acessibilidade, o pacote automático é
executado pela fila. Não enviar comandos por cena. O ID está em
`files/homologacao-flow.json`; aguardar o estado real PRONTO e conferir as evidências.

Limpeza da cópia já concluída, usando a remoção real da fila:

```bash
adb -d shell am instrument -w \
  -e class br.fabricaafiliados.autonomo.PrepararHomologacaoFlowDeviceTest \
  -e limparHomologacaoFlow true \
  br.fabricaafiliados.autonomo.test/androidx.test.runner.AndroidJUnitRunner
```

Esse comando só aceita a origem isolada registrada pelo setup. Exige PRONTO,
sessão concluída e ausência de aprovação/horário; confirma CANCELADO, sessão
cancelada, desaparecimento da fila e preservação do MP4 exportado.

## Limites

- Homologação específica da interface/versão acima. Outro seletor de arquivos,
  idioma, modelo ou atualização do Flow pode exigir ajuste de controles.
- Login, permissões e disponibilidade de créditos são condições iniciais da conta.
- Falha remota persistente, registro corrompido e resultado ambíguo param com a
  sessão preservada; não justificam reenvio cego ou aprovação automática.
- A referência correta foi anexada, mas o modelo ainda pode alterar detalhes do
  produto. A conferência humana deve verificar fidelidade, voz e legendas.
- Mídia, capturas e cópias do banco estão ignoradas em `saida/flow-autonomo/`.
  O repositório guarda código e relato da validação, sem dados de conta ou banco privado.
