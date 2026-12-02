# Modo Farmação

Implementado em 28/11/2026. Entrada: **Produtos → Configurar e acompanhar Farmação**.

Antes de iniciar, escolha a operação:

- **Só separar produtos:** cadastra os anúncios em espera nas filas de suas lojas.
  Não abre geradores nem autoriza vídeos.
- **Buscar e produzir:** seleciona um anúncio novo, autoriza a produção e aguarda
  sua conclusão/erro antes de selecionar o seguinte. Vídeos concluídos seguem para
  conferência, sem aprovação, agendamento ou publicação automáticos.

## Fonte e seleção

Com a API Shopee ativa e validada, consulta páginas do catálogo oficial por maior
comissão e mais vendidos. Usa nota mínima 4,7, pelo menos 20 vendas, comissão
positiva e o piso configurado, oferta vigente e foto. Ordena por comissão estimada,
demanda, avaliação, faixa de compra por impulso, apelo visual e diversidade.
Penaliza kits com quantidade, variações de preço e alertas de identidade visual.
Bloqueios e kits mistos/sortidos seguem o filtro de relevância existente. O score
é uma heurística de seleção, não uma garantia de venda.

Revisão de seleção em **29/11/2026**:

- A classificação compara palavras inteiras e expressões, incluindo plurais
  comuns. “Tapete decorativo” pertence a Casa; “tapete para gatos” pertence a
  Pets. A sequência `pet` dentro de `tapete` não decide mais o tipo.
- Além da diversidade por tipo, o ranking considera subcategorias dos produtos
  já separados **na mesma sessão**. Após várias panelas, uma garrafa elegível
  pode ganhar prioridade. A penalidade de subcategoria usa o motor existente,
  com teto de 15 pontos, mantendo os demais fatores de qualidade/comissão.
- Candidatos do pool da API são consultados novamente pelo par loja/item antes
  de entrar na fila, sem cache. Comissão/piso, validade, demanda, nota, tipo e
  filtros são recalculados com a resposta atual; mudanças podem descartar o
  candidato sem consumir cota. São consultas adicionais: uma por candidato
  efetivamente escolhido para conferência, além das buscas paginadas.
- Erro de rede mantém o candidato para nova tentativa. Interrupção durante a
  consulta não libera o produto antigo; a sessão é conferida antes/depois da
  resposta e novamente dentro da inserção transacional.
- O ranking da API rejeita arrays de fotos vazios, inválidos ou sem uma URL de
  imagem aceita pelo adaptador Shopee, além de nota/comissão/preço não finitos.
  O método de geração também é validado antes de iniciar a sessão.
- Corrigida a aceitação de fotos HTTPS do CDN `cf.shopee.com.br`: o catálogo real
  devolvia esse endereço, mas o adaptador descartava suas imagens, fazendo
  sessões encerrarem sem candidatos. O domínio exato passou a ser aceito;
  HTTP, credenciais na URL, portas alternativas e domínios parecidos continuam
  recusados. Os filtros de qualidade e comissão permanecem iguais.

Essas mudanças não migram os tipos dos produtos já separados. A classificação
por título e o ranking continuam heurísticos. A diversidade depende dos
produtos disponíveis no lote consultado; não comprova procura ou conversão
futura. A conferência do vídeo e a aprovação continuam necessárias.

Sem API, usa o mesmo caminho de leitura de Tendências/Mais Vendidos do modo
noturno: página normal do anúncio, compartilhamento e identidade conferidos,
sem comprar, curtir ou publicar. Preserva os filtros da busca original e aceita
somente os tipos escolhidos. Uma busca dura no máximo seis minutos.

A fonte é fixada ao iniciar a sessão. Desligar a API ou falhar sua autenticação
pausa a sessão; não passa silenciosamente para navegação na interface.

## Limites combináveis

- **Bateria:** pausa ao chegar ou ficar abaixo do percentual configurado (5–95%).
  Leitura indisponível também pausa quando esse limite estiver ligado.
- **Tempo:** de 1 a 1.440 minutos de trabalho ativo. Pausas explícitas não contam.
- **Quantidade total:** de 1 a 10.000 produtos novos separados nesta sessão.
- **Por tipo:** de 1 a 1.000 por tipo; zero exclui um tipo quando essa opção está
  ligada. Os tipos são Pets, Infantil, Beleza, Moda, Limpeza, Organização,
  Cozinha, Tecnologia, Ferramentas, Esportes, Casa e Outros, classificados pelo
  título. Sem cotas por tipo, todos participam com preferência por variedade.

Qualquer limite encerra o trabalho daquela sessão. O limite de quantidade aguarda
terminar o vídeo atual; bateria e tempo são monitorados separadamente a cada
segundo e interrompem busca/automação/produção da sessão. Um pedido já enviado ao
Google pode continuar no servidor; a sessão e seus clipes são preservados para
retomar, sem reenviar sobre um pedido incerto.

Três páginas/buscas consecutivas sem candidatos elegíveis concluem com os
produtos encontrados, mesmo que falte alguma cota. Falhas temporárias têm até
três tentativas, com intervalo; credencial recusada pausa imediatamente.

## Pausar, retomar e recuperar

A notificação e a tela permitem **Pausar** e **Encerrar**. Retomar usa os limites
atuais do formulário, preservando os produtos e o tempo já trabalhado. Se a
bateria ainda estiver abaixo do mínimo ou o tempo acumulado já atingir a duração,
retomar é recusado até ajustar o limite/recuperar carga. Nova sessão tem novas
contagens, sem apagar produtos anteriores.

A sessão roda em serviço em primeiro plano com `START_NOT_STICKY`. Interrupção
ou reinício não cria novas buscas silenciosamente: a reabertura/retomada da fila
pausa a sessão órfã. A produção pertencente a ela fica marcada e sai da seleção
do executor até retomada explícita. Outras filas continuam disponíveis. Também é
possível liberar um vídeo pausado individualmente no painel, fora do modo.

O botão geral Cancelar pausa a Farmação antes de cancelar as demais produções;
assim preserva a etapa do pedido remoto em vez de descartar a sua identidade.
O modo noturno pula seus horários enquanto houver Farmação ativa.

## Persistência e validação

A configuração/sessão ficam em preferências próprias. Cada postagem registra a
sessão, tipo e controle de pausa/manual no Room. Inserção, deduplicação e verificação
de cotas são transacionais. Resultados atrasados após parada são recusados e
revertidos; os contadores vêm das postagens persistidas, não de incrementos em
memória. Migração 6→7 aditiva preserva produtos, estados, agenda e macros.

Testes JVM cobrem políticas, percentuais e tempos inclusivos, cotas, serialização,
ranking, classificação, paginação, deduplicação e falhas da API com dublês.
Instrumentados usam Room em memória para os dois modos, concorrência nas cotas,
pausa por sessão, preservação de etapas, início manual e recusa de resultados
atrasados; a migração é testada em arquivo temporário. Não ativam uma sessão real
de Farmação nem fazem geração remota/publicação para testar limites.

## Uso pelo modo noturno

O modo noturno pode iniciar uma Farmação com escolhas independentes das sessões
manuais. Configure em **Produtos → Modo noturno → Configurar horário e método
noturno → Configurar subopções da Farmação noturna**. Todos os limites desta tela
são copiados para a sessão, que também para no fim da janela noturna. A tela
normal de Farmação mostra o acompanhamento e permite pausar/encerrar. Veja
[as regras da janela e da retomada](modo-noturno.md#farmação-opcional--01122026).

## Controles flutuantes e passagem à fila — 01/12/2026

O painel também oferece **Ativar / Parar Farmação (Popup)** e mostrar/ocultar o
popup flutuante. Ocultar a janela não pausa a sessão; use **Parar** para isso.
Ao parar, candidatos já separados no pool podem ser salvos em espera, respeitando
as cotas e a deduplicação; sem meta de quantidade, a transferência limita-se a 20.
Itens pendentes ainda não iniciados vão para `AGUARDANDO_INICIO`. Itens no meio
da produção conservam a etapa e ficam pausados. O operador pode começar as filas
sem reativar a sessão de busca. Produtos do pool são candidatos do catálogo; essa
transferência não equivale a uma nova revalidação online de cada oferta.

Todos os comandos de início também tratam erros sem vídeo e pausas elegíveis.
A preparação aceita dimensões como `45 por 70 centímetros`, antes confundidas
com preço. Consulte o [diagnóstico e guia MIT de reutilização](recuperacao-inicio-e-reutilizacao.md).
