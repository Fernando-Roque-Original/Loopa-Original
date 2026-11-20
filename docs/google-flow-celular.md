# Google Flow no celular, compartilhamento e lixeira

**Correção de escopo em 19/11/2026:** o usuário exige que o Flow faça todo o
processo sozinho no celular, como antes. O modo guiado descrito abaixo é o
estado provisório da implementação e **não atende à meta de autonomia**.
Leia a [meta ativa e os critérios de conclusão](meta-flow-autonomo.md).

## Compartilhar um anúncio

Compartilhe o anúncio na Shopee com **Fábrica Shopee Autônoma**. Os links curtos
móveis podem responder HTTP 200 com uma página que manda o navegador para
`CONFIG.httpUrl`. O app agora interpreta esse destino HTTPS da Shopee sem
executar JavaScript, segue até o anúncio e extrai o ID, o título e as fotos.
Também reconhece IDs em universal links e URLs internas de redirecionamento.
A origem compartilhada continua guardada no produto.

Se o anúncio já estava em ERRO, compartilhá-lo novamente solicita outra
preparação. Também existe **Tentar preparar novamente** no card da fila.

## Remover da fila

Cada card tem uma lixeira com descrição acessível. Um toque cancela o item,
libera seu horário, solicita cancelamento dos trabalhos em segundo plano e faz
sumir o card da fila e da conferência. A cópia exportada do vídeo na galeria é
preservada. Durante uma macro de postagem em execução, a lixeira fica
indisponível para evitar que uma publicação continue depois de ocultar o item.

A remoção usa o estado CANCELADO, em vez de apagar o registro durante um worker.
Callbacks atrasados não podem salvar nem agendar esse item. Compartilhar o
mesmo anúncio novamente reabre a preparação, por decisão do operador.

## Gerar usando o Flow

O seletor **Vídeos: Google Flow no celular**, no início do painel, escolhe entre
Flow e a montagem local anterior. Flow é a opção inicial. A preparação cria um
pacote persistente por postagem com a foto real e dois prompts diferentes.

1. Compartilhe o anúncio e aguarde **AGUARDANDO_FLOW** na fila.
2. Toque em **Gerar e importar cenas no Google Flow**.
3. Toque em **Preparar cena 1 no Google Flow**. A foto é salva no álbum
   `FAB-FLOW-{id}` e o prompt é copiado. Com a acessibilidade ativa e o app
   oficial instalado, o assistente procura os controles por seus metadados,
   seleciona o modo Vídeo e preenche o texto. Se o Flow estiver em outra tela,
   abra um projeto e cole o prompt.
4. No Flow, anexe a foto em **Adicionar mídia → Imagens**. Confira orientação
   vertical 9:16, uma saída e duração de 8 segundos. Gere e baixe a cena.
5. Volte ao pacote e use **Importar clipe da cena 1**. O seletor de arquivos do
   Android permite escolher o MP4 que você acabou de baixar.
6. Repita para a cena 2, usando o prompt correspondente.
7. Toque em **Montar vídeo e enviar para conferência**. A montagem continua em
   segundo plano: une as cenas, normaliza para 1080×1920, acrescenta voz em
   português e legendas, e exporta o MP4 para `Movies/FabricaAfiliados/`.
8. Confira o resultado e aprove. Só então ele pode receber horário na agenda.

Esta implementação provisória usa a interface e a sessão da sua conta no
aplicativo oficial. Atualmente a referência e a geração ainda dependem do
operador, assim como o download e a importação. Essas dependências devem ser
eliminadas no caminho automático exigido. Não há API privada nem acesso a
cookies da conta. O caminho guiado pode servir como contingência, mas não é a
entrega final solicitada.

O Google descreve a criação a partir de prompts e referências no
[guia do Flow para Android](https://support.google.com/flow/answer/16353334?co=GENIE.Platform%3DAndroid&hl=en).
O aplicativo oficial instalado é
[Google Flow, da Google Labs](https://play.google.com/store/apps/details?id=com.google.android.apps.labs.whisk).
Modelos e créditos são escolhidos na interface do Google, conforme a sua conta.

## Garantias e recuperação

- Os clipes são associados explicitamente à postagem e à cena escolhidas.
  O app não procura um vídeo arbitrário recente na pasta Downloads.
- Arquivos sem vídeo, fora do formato vertical ou fora de 3–60 segundos são
  recusados. O mesmo arquivo não pode preencher as duas cenas.
- O pacote tem versão; um resultado de importação aberto antes da regeneração
  não pode ser associado ao pacote novo.
- Se um item for removido durante preparação ou montagem, os workers não
  conseguem transformá-lo em PRONTO nem agendá-lo.
- Uma montagem interrompida pode ser retomada pelo trabalho único do WorkManager.
  Se houver erro de montagem, os clipes permanecem disponíveis para corrigir e
  tentar novamente.
- O vídeo montado termina em PRONTO, sem horário e sem aprovação automática.
- A opção local anterior continua disponível no seletor do painel.

O botão de teste completo aleatório foi escrito para geração sem interação.
Com Flow selecionado, ele informa que o pacote está pronto e aguarda as cenas;
não inventa um resultado de geração no Google nem aguarda três minutos sem aviso.

## Validação

A suíte JVM inclui os formatos de links e os prompts das duas cenas.
Os testes instrumentados específicos são:

- `CompartilhamentoDeviceTest`: consulta o link curto móvel que reproduziu o
  erro e confere IDs, título e imagens.
- `RemoverFilaDeviceTest`: usa banco em memória para conferir remoção, callbacks
  atrasados, montagem cancelada e compartilhamento posterior.
- `FlowDeviceTest`: usa duas amostras MP4 controladas para testar importação,
  rejeição de duplicata, montagem real via WorkManager/FFmpeg/TTS, exportação e
  o bloqueio do agendamento sem aprovação. Cria e remove somente seus próprios
  registros e arquivos. Esse teste não consome gerações do Google Flow.

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME="$HOME/Android/Sdk"
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
adb -s SERIAL install -r app/build/outputs/apk/debug/app-debug.apk
adb -s SERIAL install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s SERIAL shell am instrument -w -r \
  -e class br.fabricaafiliados.autonomo.CompartilhamentoDeviceTest,br.fabricaafiliados.autonomo.RemoverFilaDeviceTest,br.fabricaafiliados.autonomo.FlowDeviceTest \
  br.fabricaafiliados.autonomo.test/androidx.test.runner.AndroidJUnitRunner
```

Os testes antigos de banco têm limpezas amplas; não execute toda a suíte
instrumentada em um aparelho com dados de uso.

### Resultado no Redmi Note 8 em 19/11/2026

- 60 testes JVM aprovados.
- Os três testes instrumentados acima passaram juntos em 20,8 segundos.
- O teste Flow utilizou os clipes azul e verde controlados, gerou um MP4 real
  pelo worker, conferiu 1080×1920, áudio e duração, e terminou em PRONTO com
  `aprovadaEm` e `horario` nulos. Os arquivos e registros de teste foram removidos.
- Os dois anúncios reais que antes apresentavam erro de IDs chegaram a
  AGUARDANDO_FLOW: a Air Fryer Gaabor e o kit de capa/película para Moto G56.
- O título da Air Fryer contém `200°C`. Foi corrigido também o validador que
  confundia o símbolo de grau com emoji; os testes continuam recusando emojis.
- A lixeira foi inspecionada na interface instalada e seus efeitos foram
  testados em banco em memória, incluindo cancelamento de montagem em andamento.
- No Google Flow instalado, o assistente selecionou `creation_mode_video` e
  confirmou o texto do prompt no campo nativo para a cena 1 da Air Fryer.
  A foto correspondente foi exportada ao álbum FAB-FLOW-106.

A validação não disparou uma geração na conta Google. A etapa de gerar e baixar
no Flow continua guiada pelo operador; a montagem posterior foi exercitada com
clipes controlados. Logs e capturas locais estão em `saida/novas-correcoes/`.
