# Direção visual, prompts e duração

Documentação revisada em **22/11/2026**. Os pedidos de vídeo enviados aos apps
Google são montados em inglês por `PromptFlow`. O Gemini recebe um único pedido
de 10s/9:16/720×1280/30 fps; o Google Flow recebe duas cenas de 6s no mesmo
formato, preservando o enquadramento das referências.

## Fonte visual e regras dos pedidos

A imagem anexada é a única fonte de características visuais. Título e
`prompt_visual` produzido pela IA de texto não entram no pedido enviado ao
gerador (`PromptFlow.gemini` e `PromptFlow.cenas`), evitando que detalhes
inferidos do título contrariem a foto real. Os nomes do título permanecem na
legenda do anúncio para identificar o produto.

Direção obrigatória aplicada em todos os prompts de vídeo:

- Mostrar somente o que as fotos mostram, com o produto reconhecível do primeiro ao último quadro.
- Preservar a silhueta visível, pose, cor, proporções, estampa e enquadramento. Foto parcial não autoriza reconstruir partes ocultas.
- Plano contínuo com câmera fixa ou deslocamento bidimensional mínimo dentro dos limites da foto.
- Sem closes de textura, macro, recortes só de detalhes, zoom extremo, órbita ou ângulos novos.
- Sem mãos acrescentadas, queda, unboxing, funcionamento, elasticidade ou cenário inventados. Uma foto não comprova uma ação.
- Remover artefatos de interface/marcas d'água sem reinterpretar o produto ou inventar fundo.
- `PromptFlow.NEGATIVO` incluído literalmente em todos os pedidos.

No Gemini, os intervalos `0.0-1.5s`, `1.5-7.0s` e `7.0-10.0s` mantêm o
mesmo plano; a atenção inicial vem do produto já visível e da locução.
O encerramento estabiliza essa vista. No Flow, cada clipe de 6s também mantém
um plano apoiado na foto. A correção de uma reprovação conserva essas restrições.
A análise visual passa a reprovar também closes irreconhecíveis e conteúdo inventado.

## Voz, legendas e fechamento

A IA de texto retorna `direcao_voz` como cabeçalho separado do `roteiro`. A
direção indica voz PT-BR ágil, comercial e persuasiva adequada ao nicho, sem
saudações ou pausas iniciais. A narração efetiva usa uma voz offline PT-BR
instalada no Android (`TextToSpeech`); `direcao_voz` é exibida na conferência
para o operador, sem trocar o sintetizador nem narrar o cabeçalho dentro do
áudio (`RegrasUgc`).

Na preparação da locução (`VideoRenderEngine`), o silêncio inicial é removido
antes da montagem (no caminho local, também o silêncio final), preservando o
CTA do carrinho e a velocidade natural da fala (`tempo = 1.0`).

Texto e fade são aplicados na montagem (`LegendasAss` e `VideoRenderEngine`):

- Legendas faladas em `Roboto` bold, `94 px`, blocos de até 3 palavras,
  centralizadas acima do centro (base em `y = 790`, `MarginV = 1130` no canvas
  `1080×1920`).
- Fechamento `CONFIRA JÁ` (`96 px`, negrito, centralizado na safe zone em
  `540,960`) nos últimos 30% do vídeo, seguido de fade-out para preto no final.

## Música instrumental

As montagens com voz sintetizada recebem uma das cinco faixas CC0 em
`assets/musicas`, escolhida aleatoriamente sem repetição imediata global.
A escolha fica salva em `trilha-escolhida.txt` na pasta da montagem para que
uma retomada preserve a mesma faixa. A cama é normalizada a -34 LUFS,
com redução adicional durante a fala, entrada/saída suaves e limite de pico.
O vídeo mantém a voz a -16 LUFS. Importações com **manter áudio** preservam
seu áudio, sem acrescentar uma segunda trilha.

Fontes, faixas e limites da pesquisa: [vídeos e música comercial](pesquisa-videos-e-musica.md).
O catálogo inclui URL, revisão da fonte, licença e hashes de cada arquivo.

## Duração, análise visual e foto real

O pedido enviado ao gerador **não fixa** a duração final do MP4. Em todos os
caminhos, `VideoRenderEngine.verificarSaida` exige saída `1080×1920` (H.264 via
`h264_mediacodec` / NV12 e áudio AAC) com **pelo menos 10 segundos**:

- **Gemini:** solicita 1 clipe de 10s em 9:16; na importação automática,
  `GeminiAutomatico` exige apenas proporção **9:16** e duração válida (`> 0`),
  permitindo aproveitar também resultados menores, como clipes de 8s.
- **Google Flow:** solicita 2 cenas de 6s em 9:16; na importação automática,
  `FlowAutomatico` aceita clipes entre **5,5s e 8,5s** por cena.
- **Montagem de clipes (`VideoRenderEngine.montarClipesFlow`):** usada para
  Gemini, Flow e vídeo importado pelo usuário. Calcula a duração total como
  `maxOf(10.1, duracaoFonte, duracaoAudio + 0.15)` (ou `maxOf(10.1, duracaoFonte)`
  quando mantém a locução do arquivo importado), mantendo a fala em velocidade
  natural (`1.0x`) e estendendo os últimos quadros quando a locução é maior.
- **Montagem local (`MotionDesignLocal` / `PlanejamentoAudioLocal`):** usada
  diretamente com 1 a 3 fotos do produto (ou como substituição quando a análise
  visual reprova também a segunda geração). Usa `DURACAO_PADRAO_SEG = 10.1` e
  `maxOf(10.1, duracaoAudioSeg + 0.15)`, com fundo em blur bokeh + vinheta + luz
  central, card com sombra e borda, paralaxe, brilho diagonal e transições
  `xfade`. (Medições antigas de ~9,67s em documentos datados referem-se a
  versões anteriores.)

Nos vídeos gerados por Gemini ou Flow, `MontagemFlowWorker` executa antes da
sobreposição final uma análise visual via `AnaliseVideoProduto`, comparando a
referência (até três fotos no Gemini) com quadros em 15%, 50% e 85% do vídeo.
A primeira reprovação acrescenta as diferenças ao prompt e pede uma segunda
geração no mesmo motor. Se a segunda falhar, usa montagem local. Indisponibilidade
da análise pausa para retomada sem substituir o clipe. Por fim,
`VideoRenderEngine.incorporarProduto` sobrepõe a foto real do produto no canto
superior esquerdo do MP4 final.

O metaprompt `RegrasUgc.instrucao` e os prompts finais exigem usar as imagens
enviadas como referência para todas as cenas, sem inventar modelo/cor/detalhes.
Somente Gemini usa até três fotos, por anexos múltiplos ou uma prancha das mesmas
referências. [Detalhes e limites](fila-manual-e-revisao-visual.md).

## Verificação

- **Testes JVM:** `PromptFlowTest` verifica ausência de título/marcas/descrições
  inventadas nos prompts, `NEGATIVO`, etapas do Gemini e cenas de 6s do Flow;
  `RegrasTest` e `LegendaUgcTest` validam regras de roteiro, legenda, remoção de
  cabeçalho de voz e não rejeição por contagem de palavras;
  `MotionDesignELegendasTest` verifica agrupamento de palavras, posicionamento de
  legendas, ausência de barras pretas, alvo mínimo de `10,1s` e expansão com
  áudio longo.
- **Testes de aparelho:** `RenderDeviceTest` verifica H.264/AAC `1080×1920`,
  render local com 1 e 3 fotos, contraste card/blur, legenda branca acima do
  centro e expansão da duração para áudio de 14s; `FlowDeviceTest` e
  `ImportacaoVideoDeviceTest` validam montagem de clipes, foto real incorporada e
  preservação de áudio/legendas importadas. Consulte [o guia de testes](testes.md).

Esses testes confirmam a construção dos prompts e da montagem, não que toda
geração remota futura preservará fielmente o produto. A conferência humana na
`ConferenciaActivity` continua obrigatória antes de aprovar ou publicar.
