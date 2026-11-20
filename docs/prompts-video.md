# Direção visual baseada nas fotos

Os pedidos de vídeo são montados em inglês por PromptFlow. O Gemini recebe um
único pedido de 10s/9:16/720x1280/30fps. O Flow mantém duas cenas de 6s, com a
mesma direção de fotografia e ações adaptadas a esse formato.

A imagem anexada é a única fonte de características visuais. Título e
prompt_visual produzido pela IA de texto não entram mais no pedido enviado ao
gerador: antes, descrições inferidas do título (por exemplo, uma cor ou botão)
podiam contrariar a imagem real. Os nomes do título continuam na legenda do
anúncio para identificar o produto, mas não são usados para instruir o vídeo.

Direção obrigatória:

- POV UGC dinâmico; somente mãos e objetos/roupas, sem modelos humanos.
- Preservar cor visível, proporções, textura, costura e posição da estampa.
- Não revelar lados, botões, bolsos ou mecanismos ausentes na referência.
- Demonstrar funcionamento ou elasticidade somente se sustentados pela foto;
  caso contrário, mostrar apenas acabamento e textura visíveis.
- Cor da foto prevalece sobre descrições. Não copiar fundos, marcas d'água,
  interface ou logotipos da referência.
- Anonimizar personagens/motivos protegidos sem redesenhar a peça; não enviar
  nomes de marcas, franquias ou personagens extraídos do título.
- Negative prompt literal fornecido pelo usuário incluído em todos os pedidos.

No Gemini, a sequência é gancho/apoio do produto em 0–1,5s; cortes e detalhes em
1,5–7s; produto estável em 7–10s. Objetos frágeis são apoiados sem queda. Os cortes
não autorizam inventar novos ângulos ou partes ocultas.

Texto e fade são feitos na montagem, e não desenhados pelo modelo: CONFIRA JÁ,
centralizado na safe zone, duas palavras, nos últimos 30% do vídeo. O fade cobre
o quadro inteiro ao final. No Gemini o vídeo final mantém 10s; no Flow o fechamento
acompanha a duração total da montagem das duas cenas. As legendas faladas usam Roboto bold de 94 px em blocos de até três palavras,
centralizadas acima do meio (base em y≈790 no canvas 1080×1920). A narração sintetizada perde o silêncio inicial antes da
montagem, preserva o CTA e não narra as instruções de voz.

A IA de texto retorna direcao_voz como cabeçalho separado de roteiro. A direção
é PT-BR, ágil/comercial/persuasiva e adequada ao nicho, sem saudações ou pausas
introdutórias. A voz efetiva continua sendo uma voz offline PT-BR instalada no
Android; o cabeçalho não troca o sintetizador nem promete um gênero indisponível.
A conferência exibe essa direção acima do roteiro para os novos pacotes.

## Verificação

Testes JVM cobrem ausência de título/marcas/descrições inventadas no pedido,
negative prompt, etapas do Gemini, formato/duração e rejeição de cabeçalho de
voz dentro da fala. No aparelho, testes isolados verificaram pacote Gemini,
ordem de geradores e renderização real de um clipe sintético: vídeo/áudio,
1080x1920, 10s, aparecimento do texto central e último quadro preto.

Essa verificação confirma instruções e montagem. Não demonstra que todo resultado
futuro do Google terá identidade visual correta. A aparência continua sendo
avaliada pelo operador na conferência. Pacotes e vídeos anteriores não são
alterados nem reenviados automaticamente ao Google.

## Montagem local e duração

O Flow solicita 6s por cena e aceita clipes de 5,5–8,5s; a montagem normaliza
cada um para 6s, totalizando 12s. O Gemini mantém um clipe/final de 10s.
A montagem local dura aproximadamente 9,67s: fundo da própria foto com blur,
card com sombra e borda, paralaxe, brilho e transições xfade entre fotos.
As animações são aplicadas localmente e não alteram os pedidos ao Google.
