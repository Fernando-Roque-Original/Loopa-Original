# Testes e validação

## Preparação que se corrige e continua — 30/11/2026

- O pedido 390 (caixa de som retrô) estava em ERRO com “Conteúdo contém preço, desconto ou promoção proibida”. O log anterior também mostrava duas tentativas recusadas por duração da fala. Essa mensagem comercial específica vinha da validação das instruções de vídeo/voz; anteriormente a segunda resposta inválida encerrava a preparação, sem tentar outro provedor por erro de conteúdo.
- Direções técnicas inválidas ou vazias recebem uma direção genérica segura. Fala, legenda e cenas continuam sob todas as validações. Erros de roteiro/cenas recebem o JSON anterior, a contagem de palavras e o diagnóstico por campo. A recuperação usa até duas respostas por provedor e seis tentativas no total, avançando na ordem das IAs de texto configuradas. O painel informa a correção em andamento. Cancelamento interrompe a sequência; nenhuma dessas correções reenvia um pedido de vídeo já armado.
- **487 testes JVM aprovados**, sem falhas, erros ou ignorados. Nove novos testes cobrem reparo técnico sem mudar a fala, correção com contexto, fallback após resposta inválida, preservação do bloqueio de fala promocional, limite de tentativas, rede, cancelamento, JSON de cenas malformado e conservação de conteúdo aprovado. APK debug e instrumentado compilados; APK instalado com SHA-256 igual ao build.
- **Produção real do item apontado pelo usuário concluída** pela ação normal Tentar preparar novamente. A direção técnica segura consta no pacote salvo; o roteiro foi validado, o Gemini recebeu duas referências e gerou/baixou o vídeo. A análise visual confirmou o mesmo produto. A auditoria recusou a voz Gemini por repetição no CTA e a montagem usou a narração offline, sem outra geração de vídeo. O app abriu a conferência automaticamente.
- Resultado conferido com ffprobe: **1080×1920, 30fps, 10 segundos**, com áudio. Pedido 390 em **PRONTO**, sem aprovação, horário ou publicação. Snapshot antes/depois: 300 produtos e 300 postagens; somente o produto 387 vinculado ao pedido (dados reextraídos) e a postagem 390 mudaram. Evidências locais ignoradas pelo Git: `saida/recuperacao-producao-2026-11-30/`, incluindo vídeo, conferência, estados, pacote, logs e ffprobe.

## Roupas opcionais e recuperação da recusa do Flow — 30/11/2026

- O painel oferece **Roupas: personalizado com modelo** ou **Roupas: padrão geral**. A escolha antiga é preservada; no padrão geral, novos pacotes não pedem modelo mesmo quando Storyboard está ligado globalmente. Pacotes existentes conservam a preferência com que foram preparados.
- Diagnóstico somente de leitura identificou o erro real: “Falha na geração. Não houve cobrança” junto de “Notamos uma atividade incomum”. O Flow agora registra a falha confirmada da imagem e uma pausa persistente, sem tratar esse aviso como crédito esgotado ou acionar rodízio por esse motivo. A tela permite preparar nova imagem após falha confirmada; envio incerto continua protegido. A espera respeita prazo explícito mais um minuto ou usa 30 minutos locais quando o Google não informa prazo. Retomada após a espera é explícita; a fila pode continuar com outros itens.
- **478 testes JVM aprovados**, sem falhas, erros ou ignorados. Incluem a mensagem real do aparelho, avisos em português/inglês, prazos, falsos positivos, recuperação e persistência dos recibos e configuração de roupas.
- **9 testes isolados no Redmi Note 8 aprovados** (`PlanoStoryboardDeviceTest`): três novos casos verificam nova imagem após falha, preferência de roupas congelada no pacote e pausa que persiste sem estender o prazo a cada consulta; os demais cobrem importação, envios incertos e combinações de geradores. Usam arquivos e preferências temporários, sem solicitar imagem, vídeo ou publicação real.
- APK debug e instrumentado compilados; APK instalado com SHA-256 igual ao build. Os **300 produtos e 300 postagens** ficaram idênticos ao snapshot anterior, assim como todos os arquivos de preferências preexistentes. Diálogo das duas opções conferido na tela, preservando a escolha anterior. Acessibilidade reconectada após a instrumentação, preservando o outro serviço habilitado, sem serviços em falha. Evidências locais ignoradas pelo Git: `saida/roupas-pausa-flow-2026-11-30/`.

## Storyboard único, vídeo conforme o gerador — 29/11/2026

- O Storyboard continua sendo uma única imagem vertical 2×3. Vídeo no Gemini conserva um pedido único com voz; vídeo no Flow passa a três pedidos de 6 segundos (gancho, detalhe e fechamento), todos usando a mesma imagem salva. O Flow Comercial também compartilha essa imagem entre os três trechos. A montagem final permanece com 10 segundos e uma narração contínua.
- **469 testes JVM aprovados**, sem falhas, erros ou testes ignorados. A regressão verifica os painéis de cada trecho, a conservação do vídeo único com voz no Gemini, a serialização dos novos pacotes e a leitura dos pacotes antigos sem alterar pedidos já preparados.
- **6 testes isolados no Redmi Note 8 aprovados** (`PlanoStoryboardDeviceTest`), cobrindo as quatro combinações, os três recibos de vídeo no Flow, um recibo no Gemini e o reaproveitamento da mesma imagem/recibo ao retomar cada trecho. O teste usa arquivos sintéticos e preferências isoladas, sem solicitar geração remota.
- APK instalado com SHA-256 igual ao build. Os 247 produtos e as 247 postagens permaneceram idênticos à cópia anterior à instalação e aos testes. Evidências locais ignoradas pelo Git: `saida/storyboard-flow-partes-2026-11-29/`.

## Narração deve anunciar o produto — 29/11/2026

- O usuário identificou que o pedido 381 mostrava perfume, mas a fala valorizava a penteadeira. A auditoria anterior comprovava fidelidade da voz ao roteiro, sem comprovar que esse roteiro identificava o produto. O texto antigo dizia “Esse frasco facetado…” e não mencionava perfume. “Deo Parfum” era reduzido a “Deo”, termo curto demais para a checagem de identificação.
- “Deo Parfum”, “Eau de Parfum”, colônia e fragrância agora são reconhecidos como perfume; frasco vazio e porta-perfume mantêm suas categorias próprias. Conteúdo novo precisa mencionar o tipo reconhecido na fala. Para perfume, a abertura deve identificar o perfume/fragrância, sem trocar o assunto por cenário ou embalagem. A montagem também confere o roteiro e a fala transcrita contra o produto, além de conferir idioma, cobertura e CTA. Falha de identificação é permanente, sem repetir a montagem com o mesmo texto inválido.
- **465 testes JVM aprovados**, zero falhas/erros. A regressão inclui o roteiro real incorreto, um cenário que só menciona perfumes como objetos, sinônimos naturais e identidade de outros produtos. **2 testes no Redmi Note 8 aprovados**: troca atômica de texto/vídeo com recusa de resultado de outra versão e correção real da fala do pedido 381.
- A correção preservou os hashes dos clipes brutos, sem gerar outra imagem ou outro vídeo no Google. Locução refeita com a voz offline configurada e transcrita pela auditoria: **21 palavras, português, CTA único**, com a abertura “Esse perfume completa seu momento de se arrumar.” O restante fala do frasco e do borrifador para aplicar a fragrância; não há alegações de aroma, fixação ou duração não comprovadas. A legenda do post também passou a identificar perfume, sem a hashtag de penteadeira.
- MP4 corrigido: **1080×1920, 30fps, 10s de vídeo**. Apenas o pedido 381 mudou; produtos e preferências permaneceram idênticos. Texto e vídeo são atualizados juntos somente depois da renderização e auditoria; a versão anterior fica preservada em caso de falha. Continua PRONTO, sem aprovação, agendamento ou publicação.
- APK instalado com SHA-256 igual ao build. Conferência reaberta com a versão corrigida e serviços Loopa/TTokMachine conectados, sem falha. Evidências ignoradas pelo Git: saida/correcao-narracao-2026-11-29/, incluindo aparelho.txt, ffprobe.json, conferencia.png e video-corrigido.mp4.

## Fluxo completo Flow → Gemini → conferência — 29/11/2026

- O usuário solicitou testar o fluxo inteiro após nova falha. O download estava funcionando, mas o Storyboard vinha horizontal. A configuração confundia o resumo “Imagem · x1” com a aba Imagem e fechava o painel antes de aplicar 9:16; duas confirmações ignoravam falhas. O ajuste distingue aba/resumo, exige 9:16 e x1 e verifica a pós-condição de cada toque. Gesto só é repetido sobre o mesmo controle identificado quando o clique nativo não muda a tela. A busca de projetos também retorna ao topo antes de procurar um projeto salvo.
- Outro teste reproduziu um falso bloqueio de cota: “A geração vai usar 0 créditos de IA” era interpretado como saldo esgotado. Custo zero passou a ser aceito; mensagens explícitas de saldo zero, falta de créditos e limite continuam bloqueando. A regressão de aba/resumo falhou antes da correção e passou após o ajuste.
- Na fila e na conferência, um pacote existente agora conduz à retomada, sem recriar roteiro/fotos. Uma nova imagem precisa de ação explícita, preserva prompts, plano e histórico e é recusada enquanto houver envio incerto. O diálogo foi aberto e cancelado em outro pedido com erro sem iniciar geração.
- **461 testes JVM aprovados**, sem falhas/erros. **5 instrumentados isolados** de planos, importação e recuperação aprovados: uma imagem horizontal é recusada sem consumir o recibo; uma vertical conclui a importação; substituição mantém o pacote e histórico; imagem ou vídeo com envio incerto impede duplicação.
- **1 teste de interface aprovado no Redmi Note 8**, partindo deliberadamente de 16:9 e x2: voltou a 9:16 e x1, reabriu o painel e conferiu persistência, com Gerar habilitado e nenhum envio nessa etapa. Testes anteriores dessa mesma interface expuseram os bloqueios de cota e configuração e foram corrigidos antes do teste real.
- **1 teste real aprovado**, autorizado nesta solicitação, retomando o pedido 381 com uma nova imagem e o mesmo roteiro/fotos. Etapas observadas: imagem Flow solicitada → resultado → download → importação e hash → Gemini com um anexo → geração e download do vídeo → auditorias visual/voz → montagem → PRONTO e abertura da conferência. O log do AndroidJUnitRunner registra `1 tests, 0 failed, 0 ignored`. O canal inicial de stdout ADB encerrou antes do fim; o acompanhamento e a conclusão foram registrados pelo logcat da instrumentação que continuou ativa.
- Imagem salva: **768×1376**, seis painéis. Clipe Gemini: **720×1280, 24fps, 10s**. MP4 final conferido com ffprobe: **1080×1920, 30fps, vídeo e áudio com 10,000000s**. Primeiro quadro com a capa escolhida, produto real no canto conforme configuração, fechamento à frente das imagens e fade; quadros finais inspecionados. A auditoria reconheceu 20 palavras em português, 100% do roteiro e CTA intacto, sem trocar a voz por TTS.
- Apenas o pedido 381 mudou, de ERRO para PRONTO, sem aprovação, horário ou publicação. Produtos e roteiro/legenda/fotos desse pedido permaneceram idênticos. Preferências alteradas apenas pelo rodízio normal de conta Gemini e estatísticas do motor; credenciais preservadas. Os demais pedidos e as preferências de operação foram mantidos.
- APK instalado, serviços Loopa e TTokMachine reconectados. Artefatos e logs locais ignorados pelo Git: saida/fluxo-completo-2026-11-29/, incluindo video-final.mp4, storyboard-gerado.jpg, quadros-final.jpg, resultado-real.txt e ffprobe-final.json. Nenhuma publicação foi acionada pelo teste.

## Flow: resultado do grupo já selecionado — 29/11/2026

- Logs dos pedidos 379, 380 e 381 mostraram a mesma falha: “O Flow não mostrou o item 2 do grupo.” Na tela real, a imagem correta já estava aberta com a descrição acessível “2 de 2”, sem controles “Ir para o item”. A abertura agora aceita essa confirmação antes de procurar um seletor; quando precisa selecionar outro item, continua exigindo a confirmação do índice e total exatos.
- **457 testes JVM aprovados**, sem falhas/erros. APK debug e instrumentado compilados com JDK 17. Regressão cobre confirmação por ImageView não clicável e recusa de índice, total ou visibilidade incorretos.
- **1 teste de interface aprovado no Redmi Note 8**, usando o projeto de imagem já existente do pedido 381: índice 2 confirmado, seletor ausente e menu de download disponível. Nenhuma geração, download ou publicação solicitado. A primeira tentativa de teste usou o nome do projeto de vídeo (`C1`), inexistente nesse plano; o parâmetro foi corrigido para o projeto de imagem (`IMG`).
- O teste opt-in passou a ler referências dos registros atuais de Storyboard, mantendo suporte ao arquivo legado. `somenteMenuStoryboard=true` limita a inspeção à abertura da imagem e do menu.
- APK instalado com SHA-256 igual ao build; preferências, produtos, postagens e nove arquivos dos pedidos 379–381 permaneceram idênticos aos snapshots. Os dois serviços de acessibilidade foram conferidos conectados após os testes.
- O pedido 378 teve outra recusa, anterior à geração: roteiro fora do limite de palavras. Os filtros de voz continuam ativos. Pedidos com erro foram preservados para retomada explícita em “Iniciar ou retomar geração automática”.
- Evidências locais em saida/macro-diagnostico-2026-11-29/ (ignorado pelo Git).

## Diagnóstico e correção da Farmação — 29/11/2026

- A última sessão do aparelho havia concluído com zero produtos. Consulta somente de leitura confirmou 300 ofertas da API, todas com imagens em `cf.shopee.com.br`; esse CDN era rejeitado pelo adaptador. Mesmo ofertas com nota e vendas suficientes ficavam sem foto e saíam do ranking.
- Dois testes de regressão reproduziram a falha antes da correção: aceitação do CDN exato com recusa de URLs adulteradas e passagem da oferta pelo parse, seleção e revalidação. Após o ajuste, **456 testes JVM aprovados**, zero falhas/erros; APK debug e instrumentado compilados com JDK 17.
- **9 testes aprovados no Redmi Note 8**: oito casos isolados da Farmação (inserção nos dois modos, deduplicação, cotas concorrentes, diversidade por sessão, pausa/retomada e recusa de resultados atrasados) e diagnóstico opt-in do catálogo real, somente leitura.
- Na consulta após a correção, 300 ofertas foram lidas, com 36 ocorrências elegíveis no filtro inicial; a busca devolveu candidatos nas três páginas e a primeira oferta selecionada passou pela revalidação por loja/item. As consultas são amostras de um catálogo variável, não uma garantia de disponibilidade futura ou um teste de geração completa.
- APK corrigido instalado e SHA-256 comparado com o build local. Todas as preferências, produtos e postagens permaneceram idênticos ao snapshot anterior. Acessibilidades Loopa e TTokMachine conectadas, sem serviços em falha.
- Nenhuma sessão real foi iniciada, nenhum produto enfileirado e nenhum vídeo gerado/publicado. Diagnóstico do catálogo requer `diagnosticarFarmacao=true`; sem essa opção, o caso é ignorado. Evidências locais: saida/farmacao-diagnostico-2026-11-29/ (ignorado pelo Git).

## Capa configurável — 29/11/2026

- **454 testes JVM aprovados**, sem falhas ou erros. APK debug e instrumentado compilados com JDK 17.
- **4 testes isolados aprovados no Redmi Note 8**: padrão sem marca e migração da escolha explícita antiga; cópia privada da imagem e preservação da capa anterior após importação inválida; primeiro quadro com a imagem personalizada inteira e sem marca adicionada; regressão da capa Ofertas Absurdas na montagem local de 10s, sem foto fixa no canto.
- APK final instalado e SHA-256 conferido com o build local. Tela inspecionada no aparelho com as três opções; seletor de imagens aberto e cancelado sem alterar a escolha. Ofertas Absurdas selecionada neste aparelho, mantendo o padrão sem capa para quem ainda não escolheu.
- Os 247 registros da fila foram preservados e nove arquivos de preferências sensíveis permaneceram idênticos. Durante a conferência, um agendamento existente venceu e passou normalmente para conferência manual. Serviços de acessibilidade do Loopa e TTokMachine continuam conectados.
- Testes de renderização usam mídia controlada, sem geração remota ou publicação. Logs e captura da tela em saida/capas-configuraveis-2026-11-29/ (ignorado pelo Git).

## Comerciais Ofertas Absurdas — 29/11/2026

- **451 testes JVM aprovados**, sem falhas ou erros. APK debug e instrumentado compilados com JDK 17.
- **10 testes isolados aprovados no Redmi Note 8**: capa laranja no primeiro quadro, local sem foto fixa no canto, fechamento sobre a foto, controles/persistência de Storyboard de roupa, narração offline Dora/Alex, áudio original preservado, retirada de silêncio inicial e saída de 10s sem cortar fala. Narração excessivamente longa é recusada.
- Arquivo exportado conferido também com ffprobe: **1080×1920, 30/1 fps e 10,000000s** na faixa de vídeo. Capa com uma foto real do anúncio e controles do painel inspecionados visualmente.
- Os testes usam mídia controlada e síntese de voz offline; não consomem geração remota nem publicam. O teste de roupa prepara e reabre as quatro combinações de geradores, sem afirmar qualidade de uma geração real ainda não realizada.
- Logs e quadros locais: saida/comercial-2026-11-29/ (ignorado pelo Git). Contrato e opções: [Comerciais Ofertas Absurdas](comerciais-ofertas-absurdas.md).

## Revisão de seleção da Farmação — 29/11/2026

- **439 testes JVM aprovados**, zero falhas/erros; APK debug e instrumentado
  compilados com JDK 17. Os testes novos cobrem palavras inteiras/plurais na
  classificação, diversidade dentro do mesmo tipo, fotos/dados inválidos e
  revalidação pelo par exato de loja/item sem cache.
- Dublês confirmam atualização da oferta, recusa de item vencido, comissão
  abaixo do piso, demanda/nota insuficiente, vendedor/item divergente, produto
  restrito e troca para um tipo excluído pela configuração. Interrupção após a
  resposta e falha de rede não devolvem o candidato antigo como elegível.
- Nova consulta Room isola o histórico de diversidade por sessão, sem migração
  de schema. O caso instrumentado correspondente foi adicionado e compilado;
  não foi executado no aparelho nesta revisão.
- Nenhuma sessão real de Farmação, API Shopee, geração ou publicação foi
  acionada. A instalação do celular permanece a da validação anterior.

Log local: `saida/farmacao-revisao-2026-11-29/build-final.txt` (ignorado pelo Git).

## Storyboard com fala UGC e silêncio final — 29/11/2026

- **432 testes JVM aprovados**, zero falhas/erros; APK debug e instrumentado
  compilados com JDK 17. Atualização instalada no Redmi Note 8; SHA-256 do APK
  instalado igual ao arquivo local.
- **8 casos instrumentados aprovados**: `PlanoStoryboardDeviceTest` (2),
  `SilencioFinalDeviceTest` (3), `GeminiPacoteDeviceTest` (1),
  `AudioGeminiDeviceTest` (1) e
  `RenderDeviceTest#codificaH264EAacComMídiaSintética` (1). O teste do Flow comum
  precisou explicitar `forcarModoComercial=false`, pois Storyboard é o padrão;
  a repetição isolada desse caso passou. O clipe sintético da preservação de
  áudio passou a ter 5s para respeitar o mínimo de 4s aceito pelo importador.
- As quatro combinações de imagem/vídeo preservaram os três trechos e seus
  climas nos prompts salvos, inclusive na recuperação de cenas do arquivo de
  narração do mesmo roteiro. Textos divergentes são recusados na JVM.
- Medição no MP4 final, após decodificação do áudio:

| Caminho | Duração do MP4 | Fim da fala/sinal | Silêncio final conservado |
| --- | --- | --- | --- |
| Voz externa com Whisper | 12,233s | 8,14s | 4,063s |
| Voz externa sem Whisper | 12,133s | 8,02s | 4,055s |
| Voz offline por trechos | 13,269s | 8,18s | 5,089s |

Os testes usam sinal sintético conhecido para distinguir fala e silêncio.
Também conferem a remoção do início mudo, a fala inteira e a compactação das
pausas intermediárias. A imagem e a legenda superior foram inspecionadas no
quadro extraído; isso não avalia a qualidade de uma nova geração Google.

Produtos e postagens (**242 cada**), macros (**5**) e passos (**95**) ficaram
idênticos, campo a campo, antes/depois. Configuração e agenda original foram
restauradas. Acessibilidade Loopa vinculada, sem serviços em ligação ou crash,
preservando o serviço do outro app. O painel foi conferido com agenda ativa.
Nenhuma publicação ou geração remota foi usada como teste.

Evidências locais ignoradas pelo Git: `saida/ugc-storyboard-2026-11-29/`.

## Roteiro UGC baseado no método anterior — 29/11/2026

- **429 testes JVM aprovados**, zero falhas/erros; `:app:assembleDebug` concluído
  com JDK 17. A suíte inclui validação editorial só para conteúdo novo, CTA curto,
  integridade dos três trechos, quantidade do kit, recusa de certos clichês e
  depoimentos, limite de palavras e compatibilidade dos pacotes antigos.
- Gemini direto e Gemini com storyboard compartilham a direção conversacional
  e a exigência de preservar a fala inteira. Os testes também verificam que o
  storyboard não injeta marcas/título ou descrições livres no pedido visual,
  usa vistas fotografadas e distribui os painéis entre gancho, detalhe e fechamento.
- Esta validação não instalou o app no celular nem solicitou geração remota.
  A qualidade da locução e da imagem precisa ser conferida em produção nova;
  as regras não regeneram vídeos ou pacotes existentes.

## Farmação, legendas superiores e fala natural — 28/11/2026

- **419 testes JVM** aprovados, zero falhas/erros; APK debug e instrumentado
  compilados e versão final instalada no Redmi Note 8.
- **14 testes instrumentados** aprovados em 59,803s: `FarmacaoDeviceTest` (7),
  `FilaInicioManualDeviceTest` (5), `MigracaoNoturnaDeviceTest` (1) e
  `RenderDeviceTest#codificaH264EAacComMídiaSintética` (1).
- Farmação: inserção transacional nos dois modos, cotas concorrentes, isolamento
  entre sessões, deduplicação, pausa sem perder etapa remota, preservação de itens
  manuais/concluídos e recusa de resultados/workers atrasados.
- Migração temporária 2→7 aprovada. Atualização real 6→7 preservou **241 produtos,
  241 postagens, 5 macros e 95 passos**. Sem registros de teste na fila real.
- Tela conferida no aparelho: detecção da API, duas operações, limites de bateria,
  tempo, quantidade, configuração por tipo e comandos de início/retomada.
  Nenhuma sessão real de Farmação foi ativada durante os testes.
- Render sintético H.264/AAC em 1080×1920 validado com texto branco na faixa
  superior (pixels de y=160 a 480), sem cobrir o centro; quadro exportado e
  inspecionado visualmente. O fechamento superior substitui o último bloco,
  sem empilhar as duas legendas.
- Regras JVM recusam avaliações numéricas/por extenso, estrelas, leitura do título
  e uso de avaliação nos campos da criação. Mantêm nome comum, medidas técnicas,
  quantidade de kits, validação de preço e conferência da identidade do carrinho.
  A prova social entregue à IA não contém mais a nota da oferta.
- Acessibilidade restaurada, Loopa vinculada e sem crash; serviço do outro app
  preservado. Nenhuma publicação ou geração remota foi usada como teste.

Evidências locais ignoradas pelo Git: `saida/farmacao-2026-11-28/` e
`saida/legendas-linguagem-2026-11-28/`, com testes, capturas e MP4 sintético.

## Temperatura e filas por loja — 28/11/2026

- **400 testes JVM** aprovados; APK debug e APK de testes compilados.
- **5 testes instrumentados** de `FilaInicioManualDeviceTest` no Redmi Note 8,
  aprovados em 0,652s. Usam Room em memória e a importação real de produtos de
  loja, sem iniciar geradores nem publicar conteúdo.
- Cobrem início por loja, isolamento dos avulsos, entrada posterior aguardando
  outro comando, executor único entre lojas e passagem apenas do vídeo concluído
  para postagem. Testes JVM cobrem lojas com nomes iguais, estados intermediários,
  erros sem vídeo, cancelamento e histórico com mídia já limpa.
- APK instalado e interface conferida: fila Komtudo Oficial com 35 produtos,
  31 em espera e 4 autorizados; botão próprio de início; postagem separada com
  1 vídeo para conferir, 12 agendados/aprovados e 108 publicados.
- Os 241 produtos/postagens existentes foram preservados. Nenhum produto dos
  testes foi gravado no banco real. A antiga espera térmica do item #335 saiu
  para extração de dados. Leitura da bateria antes da instalação: 35,1 °C.
- Acessibilidade da Loopa restaurada após a conferência, com serviço vinculado,
  sem serviços em ligação ou com crash; o serviço do outro app foi preservado.

Evidências locais em `saida/filas-lojas-2026-11-28/` (ignoradas pelo Git).

## API Shopee opcional e conformidade — 26/11/2026

- **247 testes JVM**, zero falhas e erros; APK debug e instrumentado compilados
  com JDK 17. Relatórios em app/build/reports/tests/testDebugUnitTest/.
- **3 testes instrumentados isolados**: MigracaoNoturnaDeviceTest (v2→v5) e
  ShopeeApiIsoladaDeviceTest (2). Banco temporário/em memória e SharedPreferences
  com ContextWrapper, sem rede, geração ou publicação nesses testes.
- Validação HTTP real separada: autenticação, productOfferV2, feeds FULL, segundo
  parse de columns, imagens dinâmicas, shopOfferV2 e conversionReport. Instalação
  configurada pela tela do próprio app, com segredo cifrado, sem embutir conta no
  APK. Sincronização manual de sete dias confirmada pela interface.
- Atualização real v4→v5 no Redmi Note 8 manteve 129 produtos, 129 postagens e
  seus estados/horários, além dos passos originais das macros. A inicialização
  dos perfis já existente no repositório normalizou a capitalização do nome
  Redmi Note 8 e adicionou os perfis ausentes. A migração Room é somente aditiva.
- A agenda foi pausada para instalação/validação; nenhum vídeo foi gerado ou
  publicado durante os testes. Evidências e cópia anterior do banco ficam em
  saida/api-shopee-2026-11-26/, ignoradas pelo Git.
- Os testes de transporte detectam regressões de assinatura/cache; a guarda
  exige consulta fresca. As regras de risco, quantidade, cursor, ranking,
  identidade e comissões são verificadas na JVM. Não houve homologação de uma
  madrugada inteira nem de publicação real nesta alteração.

## Biblioteca de macros por celular — 24/11/2026

- **214 testes JVM** aprovados; APK debug e APK instrumentado compilados.
- **4 testes instrumentados** de `PerfisMacroDeviceTest` no Redmi Note 8,
  aprovados em 0,77s. Usam Room em memória, arquivos temporários e preferências
  separadas; não executam geração, calibração ou postagem na Shopee.
- Migração de nome mantendo ID, passos/tempos/coordenadas e template legado;
  isolamento de coordenadas, cache e templates entre perfis; restauração de um
  perfil sem alterar outro ou reimportar o legado; seleção persistida após
  reinicialização, cadastro com validação de nome/duplicata e inicialização
  concorrente sem duplicar as bases.
- Comparação real antes/depois da instalação confirmou **macro #1**, nome
  `redmi note 8`, **19 passos idênticos** e seleção `macroPublicacao=1`.
  `Moto G54` foi criada como macro #2 com a base padrão, sem calibração própria.
- Interface do Note 8 confirmou os botões **Escolher macro ativa** e
  **Adicionar macro para outro celular**. O seletor exibiu `Moto G54` desmarcada
  e `redmi note 8` marcada. Foi fechado sem alterar a seleção.
- Acessibilidade reativada após a instrumentação: serviço vinculado, sem crash.
  Nenhuma instalação ou calibração foi feita no Moto G54 nesta etapa.

Evidências locais em `saida/perfis-macro-2026-11-24/`; APK instalado no Note 8 e
pronto para compartilhar em `saida/FabricaAfiliados-2026-11-24-perfis-macro.apk`.


## Cenas dinâmicas, abertura instantânea e nenhum close — 24/11/2026

- **214 testes JVM**, zero falhas/erros. APK debug e APK de testes compilados.
- **8 testes instrumentados no Redmi Note 8**, aprovados em 160,057s:
  `RenderDeviceTest` (4), `ReferenciasGeminiDeviceTest` (3) e
  `GeminiPacoteDeviceTest` (1). Arquivos temporários, preferências isoladas e
  mídia sintética; nenhuma geração remota ou postagem foi disparada.
- Render com 1/3 fotos e áudio de 14s manteve H.264/AAC, duração mínima,
  locução inteira, trilha, fundo e legenda. Abertura verificada no quadro zero.
  Três fotos sintéticas de cores diferentes confirmaram a primeira foto em
  0/700ms, troca em 950ms e alternância em 4/6/8,5s, com quatro pontos da
  foto preservados em cada quadro e sem zoom.
- Seleção de até três referências distintas, prancha Flow com os mesmos
  pixels da prancha Gemini, uma única foto sem prancha e compatibilidade de
  pacotes antigos conferidas. Pacotes novos persistem múltiplas referências;
  voz Gemini e os dois clipes silenciosos do Flow continuam distintos.
- Novos prompts e correções exigem produto inteiro desde o primeiro quadro,
  gancho imediato, cortes secos e proibição de QUALQUER close. A análise visual
  aceita cenas provenientes de referências diferentes da mesma variante.

Evidências locais: `saida/cenas-dinamicas-2026-11-24/`, incluindo primeiro
quadro e MP4 sintético conferidos. APK:
`saida/FabricaAfiliados-2026-11-24-cenas-dinamicas.apk`, instalado no Note 8.
Após a instrumentação, o vínculo de acessibilidade foi reativado e confirmado
em `Bound services`, com `Binding services` e `Crashed services` vazios,
preservando a lista anterior de serviços habilitados.
Os testes comprovam regras e montagem; a aderência do gerador Google ao novo
pedido deve ser avaliada em um vídeo novo. Vídeos/pacotes já preparados não
foram regenerados nem substituídos.

## Fallback Shopee, referência visual e voz Gemini — 24/11/2026

- **211 testes JVM**, zero falhas/erros; APK debug e APK de testes compilados.
- **5 testes instrumentados** no Redmi 4X (aparelho separado):
  `GeminiPacoteDeviceTest` (1), `FallbackShopeeDeviceTest` (3) e
  `AudioGeminiDeviceTest` (1), todos aprovados em 24,044 s.
- Cobertura das duas tentativas, cancelamento/timeout externo sem repetição,
  timeout local recuperável, bloqueio após iniciar envio e avanço ao próximo
  produto. Banco em memória confirma retirada do item problemático da agenda
  sem retirar o próximo, nem ressuscitar um item cancelado.
- Preferências isoladas confirmam padrão ligado e persistência do scroll final.
  Pacote Gemini novo persiste voz própria; pacote antigo sem o campo mantém
  comportamento anterior; Flow continua pedindo vídeo silencioso.
- Um clipe sintético com tom de 440 Hz passou pela montagem de áudio preservado:
  saída com pelo menos 10s e a mesma frequência, sem WAV de TTS ou trilha extra.
  Os prompts foram verificados para voz PT-BR/roteiro no Gemini e escolha da
  melhor foto sem obrigar a primeira. A qualidade da escolha por IA e a voz
  produzida pelo Gemini não foram homologadas com nova geração remota.
- Histórico lido do Redmi Note 8: nesta madrugada, 10 seleções para a fila e
  2 erros (um de Compartilhar e outro ao abrir Mais Vendidos). A leitura não
  demonstra que toda falha futura será transitória.

Evidências locais em `saida/fallback-2026-11-24/`; APK em
`saida/FabricaAfiliados-2026-11-24-fallback-voz-gemini.apk`. A nova versão foi
instalada apenas no aparelho de teste. Não houve postagem, busca na interface
real da Shopee ou geração remota durante esta validação.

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

## Validação de 01/12/2026 — filas, duração e novos modos

- JVM: **498 testes aprovados** em `:app:testDebugUnitTest`.
- Redmi Note 8: **29 testes aprovados** em `PostagemMassaDeviceTest`,
  `FarmacaoNoturnaDeviceTest`, `RetomadaFilasDeviceTest`,
  `FilaInicioManualDeviceTest`, `FarmacaoDeviceTest`, `MigracaoNoturnaDeviceTest`
  e `FilaPublicacaoDeviceTest`. Room em memória, preferências isoladas e macros
  simuladas, sem buscas ou publicações reais disparadas pelos testes.
- Render: nove casos de `ComercialDeviceTest` e `SilencioFinalDeviceTest`
  validados. Um teste de roupas foi corrigido para restaurar a preferência a
  cada combinação e conferir todos os prompts Flow; ele passou na repetição
  isolada. As provas de vídeo e áudio passaram na primeira execução.
- MP4s medidos: local **11,233333s**, clipe com áudio preservado **11,833333s**,
  três trechos offline **11,6s**, voz externa com/sem Whisper **11,666667s**.
- UI: seleção simultânea de três lojas habilita os dois comandos de lote;
  novas telas verificadas no dispositivo sem iniciar lote real.
- Builds de aplicativo e instrumentação concluídos. O workflow de publicação
  no GitHub agora exige os testes JVM antes de gerar/publicar o APK.

Evidências locais em `saida/diagnostico-filas-20261201/`, fora do Git. A agenda
preexistente executou uma postagem prevista durante a implementação; ela foi
pausada para a segunda validação. Isso não foi um teste de postagem em massa.

## Complemento — locais automáticos, versões e repetição

- **502 testes JVM** aprovados; `LiberacaoLocalTest` cobre voz offline/Gemini
  auditada, necessidade de autorização, rejeição dos demais motores, invalidação
  por mudança de mídia/textos/fotos e persistência da configuração antiga/nova.
- **36 testes no Redmi Note 8** aprovados: `PostsDerivadosDeviceTest`,
  `PostagemMassaDeviceTest`, `MigracaoNoturnaDeviceTest`, `FilaInicioManualDeviceTest`,
  `FilaPublicacaoDeviceTest`, `RemoverFilaDeviceTest`, `FarmacaoDeviceTest`,
  `RetomadaFilasDeviceTest` e `FarmacaoNoturnaDeviceTest`. Bancos em memória,
  preferências e fotos isoladas, macros simuladas, sem geração/publicação real.
- Migração 2→10 validada; o schema 9 existente também é migrado sem apagar dados.
- A regressão de reenvio após remoção foi corrigida: `receber` só insere a postagem
  principal quando ela não existe. Versões/repetições exigem criação explícita.
- Criação de três posts distintos a partir de um local validado, rollback do
  lote inteiro quando um item falha, preservação do histórico anterior e espera
  de 600s entre repetições verificadas com relógio controlado.

Builds de app e instrumentação passaram. Evidências em
`saida/locais-versoes-repeticoes/`, fora do Git. A validação remota do Gemini não
foi disparada: a separação usa a análise e o render existentes no pipeline.

## Correção complementar do início e das medidas — 01/12/2026

- **506 testes JVM aprovados**, zero falhas, erros ou ignorados. A regressão
  reproduz `45 por 70 centímetros`, outras dimensões e uma fala completa de
  toalhas, preservando os bloqueios de preço, moeda, desconto e parcelamento.
- **19 testes instrumentados aprovados no Redmi Note 8**: `RetomadaFilasDeviceTest`,
  `FilaInicioManualDeviceTest` e `FarmacaoDeviceTest`. Bancos em memória, sem
  executar buscas, gerações ou publicações reais pelos testes.
- O teste novo de início padrão cobre preparação, geração, montagem e importação
  pausadas, dois cliques concorrentes, conservação dos textos/fotos e exclusão de
  itens prontos/publicados/erro com vídeo. A reserva segue exclusiva.
- Builds de app e instrumentação concluídos. A instalação foi por atualização;
  a instrumentação exigiu reconectar a acessibilidade, preservando o serviço do
  outro app. A fonte do diagnóstico e os passos para reproduzir/portar estão no
  [guia de recuperação e reutilização](recuperacao-inicio-e-reutilizacao.md).

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew \
  :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
adb -s SERIAL install -r app/build/outputs/apk/debug/app-debug.apk
adb -s SERIAL install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s SERIAL shell am instrument -w -r \
  -e class br.fabricaafiliados.autonomo.RetomadaFilasDeviceTest,br.fabricaafiliados.autonomo.FilaInicioManualDeviceTest,br.fabricaafiliados.autonomo.FarmacaoDeviceTest \
  br.fabricaafiliados.autonomo.test/androidx.test.runner.AndroidJUnitRunner
```

Evidências locais: `saida/falha-inicio-2026-12-01/`, ignoradas pelo Git. Os logs
iniciais comprovam produção em andamento e várias recusas de conteúdo; não
comprovam que todo incidente anterior teve uma única causa. HTTP 403/429,
respostas vazias e CTA inválido são falhas distintas da medida confundida com preço.

A comparação imediatamente após instalação/testes confirmou **343 produtos, 348
postagens e uma configuração idênticos, campo a campo**, com `integrity_check=ok`.
O SHA-256 do APK instalado confere com o build. O script de notas foi verificado
em cofre temporário: primeira cópia, verificação por hash, segunda execução sem
alterações e conflito manual preservado. A sincronização local copiou 34 arquivos
para `cofre/Loopa/` e o índice `cofre/Loopa.md`, sem apagar notas antigas.

Recuperação real pela ação normal **Começar todas as filas**: o pedido **452**
concluiu em **PRONTO**, sem aprovação ou horário. A fala salva inclui a medida
`75 por 150 cm`; a fila avançou automaticamente ao pedido 461, cujo conteúdo
passou após a correção/fallback existente. `ffprobe` confirmou **1080×1920,
11,766667 segundos e áudio** no MP4 do pedido 452. O MediaStore informou 11,788s;
são medições por ferramentas diferentes do mesmo arquivo. Não houve publicação
nessa recuperação. As falhas de outros itens foram mantidas e houve nova
solicitação explícita de início dos três que tinham falhado durante a primeira
recuperação. Isso não garante que toda resposta futura de IA será válida.
