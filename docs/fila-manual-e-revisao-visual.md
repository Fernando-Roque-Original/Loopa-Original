# Início manual, lote sequencial e revisão visual

Atualizado em **01/12/2026**.

## Receber e começar

Compartilhar, colar no painel ou adicionar um link no Radar apenas cadastra o
anúncio em `AGUARDANDO_INICIO` (**EM ESPERA**). Não extrai fotos, consulta IA,
abre Gemini/Flow nem monta vídeo até uma ação de início.

- **Começar**, no anúncio: autoriza somente aquele item.
- **Começar esta fila**, dentro de uma loja na aba Vídeos: autoriza somente os
  produtos em espera, falhados sem vídeo ou pausados daquela loja. Outras lojas continuam no estado em que estavam.
- **Começar todas as filas**, no painel: autoriza os itens elegíveis
  naquele momento, incluindo erros sem vídeo e pausas da Farmação. Links recebidos depois continuam esperando outro clique.
- Itens autorizados ficam em `PENDENTE` (**NA FILA**) e seguem do menor ID para
  o maior. A reserva é atômica no Room para impedir início duplicado.
- O próximo começa quando o anterior termina a geração, análise e montagem em
  `PRONTO`, é removido ou falha na preparação em `ERRO`. Não é necessário aprovar
  cada vídeo para continuar produzindo; aprovação e publicação continuam separadas.
- Uma sessão remota com envio incerto, download pendente ou erro que exige
  intervenção conserva sua posição e segura os seguintes. Retome ou remova esse
  item para continuar. O lote não dispara uma nova geração sobre um pedido incerto.
- Reinício/reabertura recupera trabalhos já autorizados. Itens **EM ESPERA** não
  são autorizados por reinício, agenda ou conexão da acessibilidade.
- Recompartilhar um item em produção não reinicia seu trabalho. Um item terminal
  reenviado volta a **EM ESPERA**. Regenerar pela conferência continua sendo uma
  autorização explícita de produção.

`FilaLocal.reservarProxima` coordena o pipeline inteiro, incluindo a espera pelo
Google. O mutex de `ProducaoWorker`, sozinho, só serializava extração e roteiro;
ele não garantia uma sequência até o MP4 final.

## Selecionar e recomeçar várias filas

Na aba **Vídeos**, marque as caixas ao lado das lojas. **Começar selecionadas**
autoriza os produtos em espera e também retoma erros sem vídeo e pausas elegíveis
dessas filas. **Recomeçar selecionadas** usa a mesma regra de retomada,
preservando o conteúdo já salvo. Cada loja também oferece **Recomeçar / retomar esta fila**.
**Selecionar todas as filas / limpar seleção** facilita operar o lote.

O lote é um snapshot dos IDs exibidos: produtos recebidos depois não entram.
O celular continua com um único executor; filas não selecionadas e vídeos já
concluídos, aprovados, agendados ou publicados são preservados. Recomeçar é uma
retomada da produção, sem apagar um vídeo concluído nem refazer pedidos incertos.
Uma etapa em execução continua; um worker órfão usa a recuperação existente.

Retomadas com pacote aguardam sua vez em `PENDENTE`, com `retomarPacote=1`
persistido no Room (migração 7→8, sem apagar dados). Ao reservar o item, o worker
recupera pacote, sessão e clipes, limpa os erros e continua a fase registrada.
Somente falha confirmada autoriza novo envio. Uma sessão cancelada exige conferir
o pedido anterior pela tela do item; o lote não apaga seus recibos.

A cada avanço da fila, itens automáticos de sessões de Farmação encerradas ou
inexistentes são marcados como pausados, mantendo a etapa. Isso corrige o estado
antigo em que o item ocupava o executor, mas era recusado por `podeProduzir` a
cada três segundos. A ação Recomeçar transfere os itens selecionados para
produção manual, independente daquela sessão encerrada.

## Filas por loja e postagem

A aba Vídeos separa **Filas de produção por loja** da **Fila de postagem · vídeos
concluídos**. A identidade é o `lojaId` do produto, não o nome: lojas com nomes
iguais têm filas diferentes. Importações anteriores também são agrupadas sem
migração nem duplicação. Links sem loja identificada ficam em **Produtos avulsos**.
Cada fila abre e fecha independentemente e tem seu próprio botão de início.

As filas compartilham o executor sequencial do celular. Autorizar várias lojas
não abre várias automações ao mesmo tempo; preserva FIFO global ou a prioridade
por comissão configurada. Novos produtos recebidos depois de iniciar uma fila
continuam em espera até outra autorização explícita.

Itens em preparação, geração, importação ou montagem permanecem na loja. O MP4
concluído passa para a fila de postagem em `PRONTO`, aguardando conferência; não
ganha aprovação nem horário automaticamente. Erros sem vídeo permanecem na loja.
O histórico de vídeos publicados/descartados com hash é preservado mesmo após a
limpeza da mídia local.

O app não bloqueia mais a preparação por `currentThermalStatus`. A proteção
térmica do próprio Android continua responsável por limitar o aparelho.

## Inconsistência: primeira e segunda tentativas

A tentativa #157 que motivou a correção tinha motor **Gemini**, clipe recebido
e rejeição visual: o vestido das cenas não preservava a amarração nas costas e
o modelo da referência. O código antigo substituía o material por fotos reais
imediatamente dentro de `MontagemFlowWorker`; não foi uma falha de download ou
uma troca de motor por cota. O log local registrou `Cena substituída por fotos reais`.

Agora `RevisaoVisual` aplica a seguinte regra tanto para Gemini quanto Flow:

1. A primeira geração passa pela análise dos quadros em 15%, 50% e 85%.
2. Se houver inconsistência, arquiva pacote, clipes e sessão anteriores. Acrescenta
   ao novo prompt o motivo concreto da rejeição, exige corrigir pelas referências
   e inicia **uma segunda geração no mesmo motor**.
3. Se a segunda também for reprovada, passa para **Montagem local**, usando as
   fotos reais. Não pede uma terceira geração para corrigir a identidade visual.
4. O MP4 aprovado na análise, ou a montagem local após as duas tentativas, termina
   em `PRONTO`, sem aprovação ou publicação automática. Os motivos ficam no pacote
   e, no fallback, no detalhe exibido na conferência.

O histórico `correcoes_visuais` em `pacote.json` persiste a contagem. Mudar a ordem
no painel não apaga essa correção nem redireciona a segunda tentativa. A troca
individual explícita de motor continua disponível.

Indisponibilidade da análise é diferente de reprovação: preserva o clipe e pausa
para retomar a análise, sem consumir uma nova geração e sem trocar por fotos.
Se a segunda geração ficar indisponível/falhar de maneira confirmada, a saída é
local; envio incerto continua protegido. As regras de contas/cotas e de falhas
confirmadas sem vídeo continuam em [ordem dos geradores](ordem-geracao.md).

## Fotos e prompts

`RegrasUgc.instrucao` (instrução que produz `prompt_visual`) e `PromptFlow` agora
exigem que **todas as cenas sejam construídas a partir das imagens enviadas**.
A imagem prevalece sobre o título. Modelo, cor, estampa, costuras, alças,
amarrações e peças devem permanecer fiéis; ângulos não comprovados são evitados.
Uma correção não autoriza inventar um detalhe que não apareça nas fotos.

**Somente Gemini:** seleciona até três fotos existentes e distintas por conteúdo,
priorizando a base escolhida pelo operador. Se houver só uma ou duas, usa as
existentes. O prompt compara as referências e escolhe a foto mais condizente
com o anúncio, priorizando uma vista inteira, nítida e reconhecível em vez da
primeira posição. As fotos compatíveis da mesma variante viram cenas diferentes
com cortes secos, sem combinar modelos ou cores. Nenhuma cena pode usar close,
zoom ou recorte de partes. A abertura mostra o produto inteiro no primeiro quadro
com o gancho de voz imediato.

O envio tenta `ACTION_SEND_MULTIPLE`, com permissões de leitura para cada URI.
Exige confirmar a quantidade de anexos antes de enviar. Se anexos múltiplos não
forem suportados ou confirmados, envia uma prancha com as mesmas fotos em um
único anexo. O prompt explica que são referências separadas para criar as cenas,
sem reproduzir a prancha, rótulos ou colagem no vídeo. Se nenhum anexo for
confirmado, não toca em Enviar. A análise visual também considera até três fotos.

**Flow:** permanece com uma foto de referência por geração; não recebe a prancha.
A API de texto usada no roteiro não recebe fotografias nesta etapa; por isso a
instrução proíbe inventar descrições específicas e delega a identidade visual às
imagens que o executor anexa ao gerador.

A [ajuda oficial do Gemini para Android](https://support.google.com/gemini/answer/16126339?co=GENIE.Platform%3DAndroid&hl=pt-BR)
descreve geração a partir de imagens. A aceitação de três anexos depende da
interface instalada; os testes locais de Intent/prancha não comprovam a geração
remota com três arquivos em todas as versões. No Redmi Note 8 em 21/11/2026,
`ReferenciasGeminiShareDeviceTest` confirmou **três anexos individuais** na
interface instalada, sem tocar em Enviar/Gerar.

## Validação e limites

As classes `FilaInicioManualDeviceTest`, `RevisaoVisualDeviceTest` e
`ReferenciasGeminiDeviceTest` usam Room em memória e arquivos temporários. Cobrem
início individual, snapshot do lote, FIFO até o fim da montagem, reserva concorrente,
reenvios, persistência de correções, segunda tentativa, fallback local, permissões
de três URIs, deduplicação e prancha. Não geram vídeos nem publicam na Shopee.

`RevisaoVisualTest` e `PromptFlowTest` cobrem decisões, indisponibilidade da
análise e instruções de referência/correção. Consulte os comandos e o resultado
registrado no [guia de testes](testes.md).

### Regressões de 01/12/2026

`RetomadaFilasDeviceTest` cobre o bloqueio por sessão encerrada, liberação do
executor, seleção de múltiplas filas, snapshot, cliques concorrentes e preservação
de vídeos concluídos. `SessaoFlowTest` verifica que retomar conserva intenções de
envio, resultado, baseline de download e clipes. `MigracaoNoturnaDeviceTest`
valida a atualização até o schema 8 usando um banco exclusivo.

## Correção complementar do início

O início individual e os comandos de loja/seleção/todas as filas usam a mesma
regra. Não existe mais uma flag pública que permita ao botão Começar excluir
por engano erros e pausas. Sem itens elegíveis, a UI informa isso em vez de
anunciar uma retomada. O filtro de texto também aceita medidas como
`45 por 70 centímetros`, conservando os bloqueios comerciais. Veja o
[diagnóstico e guia de reutilização](recuperacao-inicio-e-reutilizacao.md).

O compartilhamento de anúncio com a Loopa acumula o link sem trazer o painel à
frente da Shopee. O cadastro continua em espera. O consumidor é serializado e
pode concluir no retorno ao painel; o buffer de compartilhamentos tem limite de
20 entradas. Compartilhar um link de loja mantém a abertura da tela de importação.
