# Direção visual, prompts e duração

Documentação revisada em **28/11/2026**. Os pedidos de vídeo enviados aos apps
Google são montados em inglês por `PromptFlow`. O Gemini recebe um único pedido
de 10s/9:16/720×1280/30 fps; o Google Flow recebe duas cenas de 6s no mesmo
formato, com cortes secos entre vistas completas das referências.

## Fonte visual e regras dos pedidos

A imagem anexada é a única fonte de características visuais. Título e
`prompt_visual` produzido pela IA de texto não entram como descrição visual no
pedido enviado ao gerador. No Gemini, o roteiro entra exclusivamente como texto
a ser falado, junto com a direção de voz; não autoriza inventar detalhes visuais.
Fala e legenda usam o nome comum de forma natural, como "essa panela". O título
completo serve à identificação interna e à conferência do carrinho; não deve ser
lido nem copiado como texto comercial.

Notas, estrelas, avaliações e classificações são proibidas nos roteiros, legendas,
direção de voz e prompt visual produzido pela IA. A nota da API continua no ranking,
mas sai da prova social enviada à criação. A validação recusa alegações como
"5 estrelas", "nota 4,9" e "bem avaliado", além da leitura do título do catálogo.
Quando a transcrição da voz Gemini está disponível, essas alegações também
reprovam o áudio e acionam a narração offline do roteiro validado. Pacotes antigos
com texto incompatível pedem nova preparação, preservando o que já foi gerado.

Na triagem de novas fotos, a IA também atribui adequação de 0 a 100: prioriza o
modelo/peças do anúncio e uma vista inteira, nítida, reconhecível e com poucos
textos sobrepostos. As aprovadas são salvas nessa ordem, priorizando a melhor
base disponível em vez da primeira foto da extração. Se a avaliação
estiver indisponível, mantém a ordem de recebimento; bases já salvas e escolhas
anteriores do operador são preservadas.

O prompt de todos os motores manda comparar as referências e escolher a foto
mais condizente com o anúncio, sem dar prioridade automática à posição 1. No
Gemini e Flow, até três fotos compatíveis alimentam cenas diferentes da mesma
variante. A análise visual aceita cortes entre elas e reprova qualquer close,
inclusive moderado, zoom e recorte de partes.

No Flow, novos pacotes persistem `referencias_multiplas=true` e recebem uma
prancha das até três fotos distintas em um único recurso, com instrução para
transformar cada vista em uma cena separada sem mostrar a colagem. Com uma foto,
recebem a foto original. Pacotes antigos mantêm a referência anterior, para não
alterar a identidade de uma geração que já foi enviada.

Direção obrigatória aplicada em todos os prompts de vídeo:

- Mostrar somente o que as fotos mostram, com o produto reconhecível do primeiro ao último quadro.
- Preservar a silhueta visível, pose, cor, proporções, estampa e enquadramento. Foto parcial não autoriza reconstruir partes ocultas.
- Várias cenas com cortes secos entre fotos compatíveis da mesma variante; somente vistas fotografadas, sempre com o produto inteiro.
- Nenhum close, inclusive moderado; sem zoom, aproximação ou recorte de partes, macro, órbita ou ângulos inventados.
- Sem mãos acrescentadas, queda, unboxing, funcionamento, elasticidade ou cenário inventados. Uma foto não comprova uma ação.
- Remover artefatos de interface/marcas d'água sem reinterpretar o produto ou inventar fundo.
- `PromptFlow.NEGATIVO` incluído literalmente em todos os pedidos.

A abertura começa no primeiro quadro, com o produto inteiro e a voz entrando
juntos, sem fade-in, tela preta ou animação lenta de entrada. O roteiro pede um
gancho curto e enfático ligado ao anúncio. O impacto vem da edição e da fala,
sem susto genérico, benefícios inventados ou deformação do produto.

No Gemini, o primeiro corte ocorre até 0,8s; as vistas completas mudam em
`0.8-2.4s`, `2.4-4.6s`, `4.6-7.0s` e o fechamento em `7.0-10.0s`.
O Flow mantém dois pedidos de 6s, cada um com cortes internos entre as fotos.
As correções após reprovação conservam o ritmo e a proibição de qualquer close.
Com menos referências compatíveis, reutiliza a vista completa, sem inventar
outro lado para obrigar três cenas diferentes.

A montagem local também remove o fade e a entrada elástica do card. A primeira
foto aparece completa em t=0; havendo duas ou três fotos, o primeiro corte
ocorre em 0,8s e os demais a cada até 2,4s, alternando as referências por cortes
secos. Mantém as camadas de fundo, brilho e movimento sutil sem zoom, a duração
mínima e a locução inteira. Com uma única foto, mantém a vista completa.

## Voz, legendas e fechamento

A IA de texto retorna `direcao_voz` como cabeçalho separado do `roteiro`. A
direção indica voz PT-BR ágil, comercial e persuasiva adequada ao nicho, sem
saudações ou pausas iniciais. No Gemini, o prompt pede voz própria do gerador em PT-BR desde o primeiro
instante, lendo o roteiro e concluindo o CTA do carrinho. A montagem preserva
o áudio do clipe sem gerar outra locução ou adicionar outra trilha. Se o clipe
não tiver faixa de áudio, a montagem para com aviso; não troca a voz em silêncio.
Os pacotes novos persistem `voz_no_gemini=true`; pacotes antigos sem esse campo
mantêm o tratamento anterior para não preservar um clipe solicitado mudo.

Flow e montagem local continuam usando a voz offline configurada no app. O
Flow recebe pedido de vídeo silencioso; a direção de voz aparece na conferência
sem ser narrada como parte do roteiro.

Na preparação da locução (`VideoRenderEngine`), o silêncio inicial é removido
antes da montagem (no caminho local, também o silêncio final), preservando o
CTA do carrinho e a velocidade natural da fala (`tempo = 1.0`).

Texto e fade são aplicados na montagem (`LegendasAss` e `VideoRenderEngine`):

- Legendas faladas em `Roboto` bold, `94 px`, blocos de até 3 palavras,
  centralizadas no alto (`Alignment = 8`, `MarginV = 200` no canvas `1080×1920`).
- Fechamento `CONFIRA JÁ` (`96 px`, negrito, topo central em `540,200`), seguido
  de fade-out para preto no final. Substitui o último bloco na mesma faixa, sem
  sobrepor dois textos. A região central fica livre de legendas do editor.

A mudança vale para novas montagens. Textos já queimados em vídeos exportados
não são reposicionados automaticamente.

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

- **Gemini:** solicita 1 clipe de 10s em 9:16 com voz própria em PT-BR; na importação automática,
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
