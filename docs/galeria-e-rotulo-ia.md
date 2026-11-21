# Galeria e rótulo de IA — diagnóstico de 19/11/2026

> Registro histórico datado de **19/11/2026**. As contagens de testes (`54`
> unitários), durações de `9,67 s` e o gatilho externo `iniciar_teste_completo`
> abaixo pertencem àquela revisão: hoje a macro padrão tem 19 passos, a montagem
> mínima é de 10 s (alvo 10,1 s) e o teste completo é iniciado pelo botão interno
> do painel. Veja [o README](../README.md) e [o guia de testes](testes.md).

Ambiente verificado: Redmi Note 8, Android 13, USB `1242de28`, app
`br.fabricaafiliados.autonomo`, Shopee `com.shopee.br`.

## Causa reproduzida antes das alterações

O álbum FabricaAfiliados tinha dois controles `com.shopee.br:id/ll_check`:

| Vídeo identificado pela miniatura | Bounds do controle |
| --- | --- |
| FAB-92.mp4 (escorredor) | `[168,237][267,336]` |
| FAB-23.mp4 (organizador) | `[439,237][538,336]` |

Ambos eram clicáveis e habilitados. O pai de cada um era um `RelativeLayout`
clicável, dentro de `com.shopee.br:id/rv_gallery`, bounds
`[0,237][1080,2175]`. Não era necessário subir para outro ancestral para tocar.
A calibração usava y=361, medido na galeria geral; o álbum começa em y=237.
O detector já desempatava candidatos pela proximidade. Essas duas hipóteses,
portanto, não explicavam o erro principal observado.

A calibração antiga de `album_fabrica` tinha o ID genérico `tv_folder_name`,
usado por todos os álbuns. No teste anterior à correção, esse ID venceu o texto
FabricaAfiliados e o robô abriu **FabricaUSB** em `[253,1533][1080,1655]`.
O vídeo gerado era o organizador, URI final 1002134841; a imagem da seleção
mostrou outro vídeo, de 12 segundos. Mesmo assim, o relatório antigo marcou
100% dos boxes e carrinho OK. Encontrar um box não comprovava a identidade do vídeo.

O isolamento escondeu dois vídeos corretamente, mas `restaurarTodos` não os
recuperou: a consulta padrão do MediaStore excluía `IS_PENDING=1` antes de
aplicar o SQL. A versão nova usa explicitamente `MATCH_INCLUDE`. No aparelho,
a recuperação encontrou também arquivos deixados ocultos por execuções antigas.

O rótulo de IA aparecia desligado na tela de legenda. O título acessível estava
em `[44,1488][876,1547]`, a descrição terminava em y=1761 e o switch cinza,
desenhado em Canvas, em aproximadamente `[911,1590][1034,1658]`.
A coordenada antiga não acompanhava o deslocamento após vincular o produto.

## Comportamento corrigido

- Calibrações antigas conservam suas medidas e templates, mas o álbum exige o
  nome exato FabricaAfiliados. O ID genérico não pode escolher outro álbum.
- O MediaStore precisa mostrar somente o URI do alvo nesse álbum, incluindo a
  verificação de fotos. Outra mídia que não possa ser isolada impede a macro.
- `external` e `external_primary` são comparados pelo ID da mídia, evitando
  ocultar o próprio alvo por diferença textual de URI.
- Na tela, título do álbum, grade e ancestralidade de `ll_check` são conferidos.
  A grade precisa ter uma única miniatura. Não se escolhe um arquivo arbitrário
  pela posição nem por uma classe genérica.
- O clique precisa produzir o marcador `check=1` na miniatura e
  `Próximo (1)` em `tv_pick_top_next` ou `tv_pick_next`.
- A cascata geral do BoxDetector foi mantida. A etapa de vídeo só aceita o
  resultado por ID correspondente à miniatura única conferida.
- O switch de IA é localizado por cor e formato na região ao lado do título e
  da descrição acessíveis. O robô toca somente se estiver cinza, confirma o
  verde e interrompe se não conseguir comprovar a ativação. Um switch já verde
  permanece ligado. Não usa a coordenada fixa antiga para essa etapa.
- Imagens de evidência são salvas após a seleção e após a confirmação do rótulo,
  sem entrar na contagem de screenshots de falha.

O isolamento considera a pasta exata `Movies/FabricaAfiliados/` e o dono dos
arquivos; não oculta vídeos de outras pastas de Movies. A restauração inclui
os vídeos pendentes pertencentes ao app nessa pasta.

## Reproduzir

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME="$HOME/Android/Sdk"
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
adb -s 1242de28 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s 1242de28 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s 1242de28 shell am instrument -w -r \
  -e class br.fabricaafiliados.autonomo.GaleriaHelperDeviceTest \
  br.fabricaafiliados.autonomo.test/androidx.test.runner.AndroidJUnitRunner
```

Esse teste instrumentado cria e remove suas próprias amostras MP4 válidas;
confere isolamento, alias de URI, restauração de pending e preservação de outra
pasta. Não altera o banco nem a configuração de IA. Os demais testes
instrumentados existentes têm rotinas de limpeza do banco: não os execute
indiscriminadamente num aparelho com dados de uso.

Após instalar ou executar instrumentação, abra o painel e confira que o serviço
está **vinculado**, além de listado como habilitado. `./ativar_acessibilidade.sh
1242de28` pode ajudar; um serviço marcado como crashed pode precisar ser desligado
e ligado novamente em Configurações → Acessibilidade.

Mantenha o aparelho em retrato e a tela livre. Durante a validação foi removido
somente o atalho flutuante de acessibilidade deste app: ele estava sobre o botão
Criar da Shopee e o clique desligava o próprio serviço. O serviço continuou habilitado.

Para o teste completo seguro, comece pela tela inicial da Shopee:

```bash
adb -s 1242de28 shell am start -n br.fabricaafiliados.autonomo/.PainelActivity \
  --activity-clear-top --activity-single-top --ez iniciar_teste_completo true
adb -s 1242de28 logcat -s FabricaAuto
```

O teste termina antes de Postar. Não comprova publicação nem gravação de rascunho.
As evidências ficam em
`/sdcard/Android/data/br.fabricaafiliados.autonomo/files/screenshots/evidencia_*.png`.
Os dumps e logs locais desta investigação estão em `saida/diagnostico_galeria/`,
ignorado pelo Git.

## Limites observados

A geração de roteiro é variável. Houve tentativas interrompidas antes da galeria
por legenda fora da regra ou narração que não cabia na duração configurada.
Esses erros não são sucesso de postagem e permanecem registrados nas logs.
O detector visual do rótulo foi implementado para o switch cinza/verde observado;
se outra versão ou tema mudar esse controle, a execução deve parar para nova
verificação. O caminho sem API refere-se à postagem pela interface da Shopee;
a geração de conteúdo conserva a integração de IA já existente.

## Resultado final verificado

Após a correção da confirmação dos dois IDs do botão Próximo:

- **54 testes unitários**, sem falhas; build debug concluído.
- **1 teste instrumentado de MediaStore**, aprovado no Redmi.
- **Teste completo aprovado em 127,3 segundos**, vídeo 1080×1920 de 9,67 segundos
  com áudio e 17/17 detecções bem-sucedidas.
- Alvo: postagem **23**, URI
  `content://media/external_primary/video/media/1002134853`, nome real
  **FAB-23 (3).mp4**. A consulta externa do MediaStore mostrou somente esse
  vídeo durante o isolamento; nove outros foram ocultados.
- `album_fabrica`: `ACCESSIBILITY_TEXT`, bounds `[253,2292][1080,2340]`.
- `selecionar_video`: `ACCESSIBILITY_ID`, bounds `[168,237][267,336]`.
  O dump posterior tinha um único `ll_check`, `check=1` e `Próximo (1)`.
  A captura foi comparada ao vídeo exportado: ambos mostram o organizador.
- A macro avançou para o editor e a tela de legenda, vinculou um produto e
  executou a validação existente do carrinho.
- `rotulo_ia`: localizado ao lado do título, inicialmente cinza; o log confirmou
  **ATIVO**, e a imagem posterior mostra o switch verde. A opção Salvar no
  dispositivo continuou desligada nessa captura.
- O teste encerrou antes do primeiro botão Postar. O banco confirmou a postagem
  **23 em CONFERIR_PUBLICACAO**, detalhe
  `TesteAuto: boxes=100.0% | carrinho=OK | video=9.7s | total=127.3s`,
  `publicacaoObservada=0`.
- Os nove vídeos foram restaurados. A consulta final mostrou os dez vídeos do
  álbum com `IS_PENDING=0`.

Evidências locais: `final-video-selecionado.png`, `final-arvore-selecionado.json`,
`final-rotulo-ia.png`, `final-mediastore-isolado.txt`,
`final-mediastore-restaurado.txt`, `final-banco-verificado.json` e
`final-validacao.log` em `saida/diagnostico_galeria/`.
A configuração original de rotação automática do aparelho foi restaurada.
