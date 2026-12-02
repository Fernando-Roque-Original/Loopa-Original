# Produção e conferência — ajustes de 21/11/2026

> **Registro datado de `21/11/2026`.** Várias regras abaixo evoluíram posteriormente: hoje a exportação final padroniza **11 a 12 segundos** (`DuracaoVideo`), há **Storyboard 2×3**, **auditoria Groq Whisper**, **Farmação**, **Postagem em Massa** e **Room v10**. Consulte o **[`README.md`](../README.md)**, **[`STACK.md`](../STACK.md)** e **[`ARQUITETURA.md`](../ARQUITETURA.md)** para o estado atual.

## Duração e locução

A quantidade de palavras deixou de ser um bloqueio de produção. O MP4 final tem
pelo menos 10 segundos (alvo mínimo de 10,1 s, para margem de codificação).
Locuções maiores expandem a montagem; a voz mantém velocidade natural e não é
cortada para caber nos clipes. Um resultado Gemini de 8 segundos pode ser
aproveitado: o editor completa a duração final.

## Correspondência do produto

As novas montagens incluem uma foto real do anúncio, fixa no canto superior
esquerdo, incorporada ao MP4. As cenas geradas também passam por análise visual
antes dessa sobreposição: a IA compara a referência com quadros de início,
meio e fim. A primeira reprovação corrige o prompt e pede uma segunda geração
no mesmo motor; a segunda falha segue para montagem local. Análise indisponível
pausa sem substituir o vídeo. O Gemini usa até três fotos como referência.
Veja [fila manual e revisão visual](fila-manual-e-revisao-visual.md).

No início da postagem, a macro abre o link do anúncio, confere o título da
página e renova a curtida: se já estiver curtido, descurte, confirma e curte
novamente. Abre **Minhas Curtidas**, confirma a seleção por acessibilidade ou
pelo texto e sublinhado laranja e usa **Mais Recente**. Adiciona o primeiro
produto, sem pesquisar pelo nome. Se a aba não for confirmada, interrompe a
seleção; a publicação automática continua bloqueada quando o carrinho não é
confirmado. A macro padrão salva é atualizada para os 19 passos atuais. A sobreposição reduz o risco
de irrelevância; a classificação final continua sendo da Shopee.

## Preparar sem publicar

No painel há a chave **Preparar postagens sem clicar em Publicar**. A conferência
também oferece a ação individual **Preparar na Shopee sem clicar em Publicar**.
A macro tenta vincular o produto e encerra antes do primeiro botão de publicação.
Se não conseguir escolher o produto, devolve o formulário para revisão manual.
A tela permanece disponível e o item fica aguardando confirmação, sem contar
como publicado. A agenda não abre outra postagem por cima dessa preparação.
Uma falha no modo individual volta à conferência e exige nova aprovação.
Esse modo exige a macro padrão atual, com o ponto de parada explícito.

## Links, cópia e reaproveitamento

O painel recebe URLs pelo botão **Colar link de um produto**, usando a mesma fila
do compartilhamento. Links ficam **EM ESPERA** até **Começar** no item ou
**Começar todas as filas**, que produz o lote em sequência até cada MP4 final.
Na conferência há botões para abrir o anúncio, copiar título,
link, roteiro, legenda e todos os dados; os textos principais também são selecionáveis.

**Usar um vídeo do celular no lugar** permite recuperar uma geração feita antes
de interromper a macro. O seletor pergunta separadamente se já há locução e
legendas. As opções marcadas são preservadas, o restante é montado pelo app,
a duração é completada quando necessário e a foto do produto é incorporada.
A cópia e montagem usam WorkManager, persistem acesso ao documento e exigem
nova conferência, sem reutilizar a aprovação do vídeo anterior. Pare a macro
antes de importar; não se substitui vídeo enquanto outra automação ocupa a tela.

## Flow e contas Gemini

O controle do Flow pode aparecer como **Animar / x1**, além do formato anterior
**Veo**. O executor aceita ambos, verifica 9:16 e x1, confirma o prompt completo,
localiza Gerar habilitado e acompanha a saída do editor depois do envio.
A intenção de geração continua persistida antes do toque; envios incertos não
são repetidos automaticamente.

Em **Configurar contas do Gemini**, preencha um campo separado para cada e-mail das contas que já estão
conectadas no Android e têm acesso à geração de vídeos. O app usa o seletor
nativo de contas do Google, compartilhado com Gemini, sem instalar clones ou
armazenar senhas. Confere a conta selecionada antes de enviar o pedido.
Cada conta tem sua própria espera por cota. A seleção é cíclica: depois de
A vem B, depois C e volta a A, continuando da última conta usada entre vídeos.
Falhas antes do envio e falhas confirmadas sem vídeo, inclusive respostas
textuais e limites de cota, tentam a próxima conta disponível. O pacote
persiste as contas que já falharam para não repeti-las no mesmo vídeo. Só
ao esgotar as contas disponíveis segue a ordem de geradores do painel. Um envio em andamento ou incerto permanece
vinculado à sua conta para não gerar duplicatas.

## Validação

### Rodada inicial de produção e conferência (21/11/2026)

- 139 testes unitários aprovados antes da inclusão dos testes de rotação/curtidos.
- 5 testes de mídia/cotas no Redmi Note 8: renderização com uma e três fotos,
  locução de 14 segundos, cotas independentes e importação com áudio preservado,
  mínimo de 10 segundos e foto do produto presente em três instantes do MP4.
- 5 testes adicionais no aparelho: Flow até Gerar habilitado, confirmação da conta
  atual, troca real de conta com restauração da original, e dois testes do estado
  de preparação sem publicar.
- Testes executados em uma instalação com applicationId separado. Nenhum pedido
  de geração de vídeo nem postagem foi enviado durante esses testes. As
  configurações de acessibilidade originais foram restauradas ao final.

### Correção adicional da legenda

A legenda produzida pela IA é normalizada antes de validar: as quebras viram
espaços, as hashtags ficam no final e o texto é limitado a 149 caracteres por
palavras inteiras. Se o nome do produto ficar genérico, usa-se o título real do
anúncio. A identificação usa as primeiras palavras distintivas do nome para
que títulos extensos caibam na legenda. As travas contra preço continuam ativas.

O cadastro Gemini agora tem campos separados, com **Adicionar e-mail**, remoção
de campos e validação indicada no campo incorreto. As contas existentes são
carregadas nesses campos automaticamente.

### Validação da rotação e de Minhas Curtidas

- 152 testes JVM aprovados e APK de depuração compilado e instalado.
- Dois testes no aparelho confirmaram cotas independentes e a sequência das
  três contas em falhas sem cota, com persistência entre tentativas e fallback
  para Flow somente depois da última conta. Nenhuma geração real foi enviada.
- Teste da macro na Shopee partindo de Todos: confirmou Minhas Curtidas pelo
  texto/sublinhado, ordenou por Mais Recente, repetiu a seleção sem sair da aba,
  adicionou o primeiro produto sem busca e confirmou o modal de informações.
  O produto apareceu vinculado no formulário de legenda. Nenhuma publicação
  foi executada. Esse teste de navegação começou no seletor de produtos já aberto.
- Teste adicional de renovação real no Redmi Note 8, usando o produto #151 já
  curtido: a preparação real de `MacroEngine.reproduzir` confirmou a sequência
  **curtido → não curtido → curtido**. A curtida permaneceu ao reabrir o anúncio.
  O teste executou somente um passo DELAY após a preparação, sem selecionar
  vídeo nem publicar, e confirmou que a postagem no banco permaneceu inalterada.
  `RenovacaoCurtidaDeviceTest` aprovado em 36,3 segundos. Para repetir, informe
  `permitirRenovacaoCurtida=true` e o `produtoId` de um produto já curtido.
