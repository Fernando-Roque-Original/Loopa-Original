# Legenda bloqueando a publicação — 22/11/2026

A postagem #190, do microfone WS 858, completou os primeiros 16 passos e falhou
em `rotulo_ia`. O campo continha “Karaokê”: o fallback parcial de `legenda_ok`
interpretou o trecho “ok” como confirmação e tocou a própria legenda.
A Shopee deixou `rl_overlay` visível sobre o corpo do formulário. O switch
de IA estava desligado e escurecido pela máscara, fora das cores aceitas pelo
detector. Não houve publicação: o registro continuou `APROVADO`, sem data de envio.

As capturas de falha também receberam erro 3. No SDK Android esse código é
`ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT`, causado por pedidos próximos demais.

## Correção

- `legenda_editar`/`legenda_ok` encerram a edição em vez de reabrir o campo.
  Fecham o teclado e, quando presente, tocam uma faixa superior da própria
  máscara identificada por ID, distante dos switches e de Postar.
- Só avançam quando o campo continua presente com o texto original, sem teclado
  nem máscara. O fechamento também é conferido antes de produto, IA e Postar.
- Telas com botão de confirmação exigem OK/Concluir/Salvar/Pronto exatos,
  em nó habilitado e não editável. Calibrações antigas não removem a proteção.
- O fallback de OCR respeita `exigirMetadado`, ignora nós invisíveis/senhas e
  exige limites de palavra para termos curtos. Karaokê não corresponde a OK.
- O rótulo aguarda a interface e confirma o verde; repetir o passo não desliga
  um rótulo ativo. Se a tela mudar ou a confirmação falhar, interrompe com erro
  explícito, preservando o formulário.
- Uma exclusão mútua serializa screenshots, com intervalo de 650 ms. Somente
  o erro de intervalo permite repetir, no máximo três tentativas.

## Validação

No Redmi Note 8/Android 13, Shopee já aberta no mesmo formulário, o teste opt-in
`RecuperacaoLegendaDeviceTest` reproduziu a edição por gesto real no campo,
fechou o teclado e confirmou a máscara do incidente. Executou `legenda_ok`,
reabriu a edição e executou `rotulo_ia` duas vezes. O texto permaneceu idêntico,
a máscara desapareceu e o rótulo continuou ativo. Três capturas concorrentes
retornaram bitmaps válidos. O teste passou em 9,125 s e comparou o registro da
postagem antes/depois, sem alteração e sem executar Postar.

180 testes JVM passaram; APK e APK de testes compilaram. O APK corrigido foi
instalado e a acessibilidade reconectada. O formulário ficou aberto, com produto,
legenda e IA ativa, aguardando envio. Não foi testada uma publicação real.
Mudanças futuras na interface da Shopee ainda exigem nova validação.

Evidências locais ignoradas pelo Git: `saida/correcao-rotulo-ia/` (árvores,
capturas, log do teste e build). O guia de [testes](testes.md) explica o opt-in.
