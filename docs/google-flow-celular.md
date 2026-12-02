# Google Flow automático no celular

Documentação revisada em **02/12/2026**. O executor opera a interface nativa do
app Google Flow (`com.google.android.apps.labs.whisk`), sem API do Flow nem API
de postagem da Shopee. A geração de roteiro e as análises visuais mantêm os
provedores de IA configurados. Veja também [Storyboard combinado](storyboard-combinado.md),
[Comerciais Ofertas Absurdas](comerciais-ofertas-absurdas.md), [`STACK.md`](../STACK.md)
e os registros históricos de [meta](meta-flow-autonomo.md) e
[homologação inicial](homologacao-flow-autonomo.md).

## Uso

1. Deixe o app oficial Google Flow instalado e conectado à sua conta. Ative a
   acessibilidade do Loopa e conceda as permissões solicitadas no setup.
2. No painel (`PainelActivity`), configure **Ordem** (ou ative o modo
   **Storyboard 2×3** combinando Flow/Gemini para imagem e vídeo).
3. Na Shopee, compartilhe um anúncio com o app, toque na bolha `+ Loopa` ou cole o
   link em **Colar link de um produto**.
4. Deixe o celular desbloqueado. Após preparar os dados e o roteiro, o app abre
   o Flow a frio, cria os projetos por cena, anexa a foto exata (ou a imagem 2×3
   do Storyboard), preenche os prompts e gera **2 cenas de 6s** no Flow Clássico
   ou **3 trechos de 6s** (gancho, detalhe, fechamento) no Storyboard/Flow Comercial.
   Ele confirma `9:16`/`x1`, baixa os resultados, valida os clipes, realiza análise
   visual e monta com voz offline, legendas, trilha CC0 e capa/foto real configuradas.
5. Acompanhe na fila pelo botão **Gerar / acompanhar vídeo (Flow)** (ou **Abrir
   geração do vídeo** pela conferência). O vídeo pronto aparece para aprovação em
   **Conferir e aprovar vídeo**. Assista antes de aprovar.
6. Somente a aprovação humana libera o agendamento. A agenda pausada impede
   agendamento e publicação automática; a preparação e a geração continuam
   disponíveis.

Não é necessário escolher fotos, colar prompts, apertar Gerar ou importar clipes
por cena. O PC serve para desenvolvimento/instalação e não executa esse caminho.

## Publicar imediatamente da conferência

O botão **Publicar Imediatamente** oferece a confirmação **Aprovar e Iniciar Agora**.
Essa confirmação aprova o vídeo `PRONTO` e reserva a execução de forma atômica,
fora da grade (`aprovarEIniciarPublicacao`), limpando eventual horário anterior
da grade. A agenda continua sem poder iniciar `PRONTO` sem a decisão humana;
dois toques concorrentes só reservam uma execução.

O app informa o motivo disponível se não conseguir iniciar, inclusive tarefa já
em andamento, tela bloqueada ou falha de isolamento do vídeo. A validação dessa
operação usa `PublicarAgoraDeviceTest`, com banco em memória e sem executar a
macro da Shopee ou modificar os registros do usuário.

## Retomada, ordem e erros

A sessão fica no armazenamento privado (`sessao-auto.json`), separada do pacote
versionado (`pacote.json`). Cada cena tem projeto estável:
`FAB{id}-{versaoEmBase36}-C{cena}` (e `-IMG` para a imagem do Storyboard). A intenção
de Gerar é persistida (`ENVIO_ARMADO`) antes do toque. Após interrupção, a acessibilidade
retoma o projeto existente e observa o resultado; nunca envia outro pedido por falta de
recibo. Projetos antigos são buscados na lista (retornando ao topo antes de procurar);
a retomada de um envio não cria projeto novo.

O Flow é aberto no modo **Animar** da referência correta. O seletor de modelo
(`ControlesFlow.seletorModelo`) aceita tanto rótulos **Veo** (como `Veo 3.1 -
Lite`) quanto **Animar / Animate** com multiplicador (`x1`..`x4`), e confirma
**9:16** e **x1** verificando pós-condições. A mensagem "a geração vai usar 0
créditos" é aceita normalmente (não é confundida com saldo esgotado). O prompt pede
6 segundos por cena; a validação automática aceita **5,5–8,5s** por clipe. O download
usa `720p\nTamanho original`.

Na montagem final (`MontagemFlowWorker` e `VideoRenderEngine`):

- A duração final validada fica entre **11 e 12 segundos** (alvos determinísticos de
  `11,1s` a `11,9s` em `DuracaoVideo`, alinhados a 30 fps), preservando a locução
  completa com ajuste moderado de ritmo (até 15%) e sem cortar palavras.
- `AnaliseVideoProduto` compara a foto de referência com quadros em 15%, 50% e
  85%; a 1ª reprovação corrige o prompt e tenta novamente no mesmo motor; a 2ª
  reprovação aciona montagem local (quando permitido); análise indisponível pausa
  preservando o clipe.
- Capa e foto real do produto são aplicadas conforme configuração do painel antes
  de entrar em `PRONTO`.

Uma falha explicitamente reembolsada permite uma tentativa extra automática em
projeto `-T2`, mantendo o recibo anterior (`falhas`). Avisos de **atividade incomum /
muitas solicitações** registram pausa persistente do Flow (`RecusaFlow`) respeitando
o prazo informado (+1 min) ou 30 min locais, sem acionar rodízio de contas por esse
motivo. Duas falhas param a sessão; conforme a **Ordem** configurada, `OrdemGeracao.alternar`
pode então avançar para o próximo método disponível. Mensagens incertas, login/permissões
ausentes, interface diferente ou download ambíguo preservam o estado e exibem o erro.

**Iniciar ou retomar geração automática** em `FlowActivity` alinha pendências
elegíveis (incluindo sessões com erro) à preferência atual do painel via
`OrdemGeracao.sincronizarComPreferencia`, e nunca apaga um envio incerto sem
erro ou repete Gerar cegamente. Já **Trocar gerador deste vídeo** força o método
escolhido mediante confirmação caso haja etapa em curso (`!podeAlternar`).
Confira o resultado no app Google antes de substituir uma sessão com erro. Veja
mais detalhes em [ordem dos geradores](ordem-geracao.md).

Pacotes antigos sem flag automática não são iniciados em massa pela fila; use
**Iniciar ou retomar geração automática** para ativar um deles. Clipes já
importados sem recibos não são sobrescritos; quando os dois existem sem sessão,
`FlowActivity` oferece **Montar clipes já importados**.

## Referência, downloads e lixeira

A foto é exportada em álbum próprio, com nome `FAB-FLOW-{id}-{sha12}.{ext}`.
`FlowInterface` encontra esse nome exato no seletor do Android, revela o item
inteiro na tela e usa sua ação nativa (com contingência por gesto fora do botão
de prévia).

O download ancora-se no projeto e no único resultado de vídeo da cena. Antes da
confirmação final são salvos os IDs já presentes no MediaStore e o instante.
Somente arquivo novo, publicado (`!pendente`), não vazio e de propriedade do
Google Flow (`com.google.android.apps.labs.whisk`) pode ser associado. Dois
candidatos interrompem o fluxo. O formato/duração são validados e os hashes
SHA-256 impedem usar o mesmo clipe nas duas cenas.

A lixeira (`FilaLocal.remover`) marca `CANCELADO` primeiro, cancela a sessão e
o executor em curso no serviço, cancela os trabalhos do WorkManager e limpa as
fotos em `filesDir/videos/<id>/`. Callbacks atrasados não salvam `PRONTO`,
aprovam ou agendam. O vídeo já exportado na galeria é preservado.

Flow, Gemini e Shopee compartilham o único executor de acessibilidade; gravação
de macros e reserva de tela de publicação também bloqueiam execução simultânea.
A pílula flutuante (`PopupTrabalhoOverlay`) mostra o andamento sem receber toques.

## Validação e registros históricos

- **Validação atual:** consulte [o guia de testes](testes.md) e os
  [ajustes de produção e conferência](ajustes-producao-e-conferencia.md) para
  as suítes JVM atuais e testes instrumentados seguros/opt-in (incluindo o
  reconhecimento de `Animar / x1` e fluxo até `Gerar` habilitado).
- **Registro histórico (20/11/2026):** na homologação inicial do Flow autônomo
  (Google Flow `1.620.2`, Redmi Note 8 / Android 13), foram registrados 69
  testes JVM, 4 testes instrumentados de sessão/remoção (`FlowAutoStoreDeviceTest`
  e `RemoverFilaDeviceTest`) e o ciclo real `#112` com duas gerações, downloads,
  retomada após atualização e montagem de `10,6s`. Detalhes e limites daquela
  homologação permanecem em [homologacao-flow-autonomo.md](homologacao-flow-autonomo.md).

O botão interno **Teste Completo (Produto Aleatório)** do painel aguarda a
produção configurada e, no modo Flow/Gemini, termina na conferência humana sem
aprovar nem publicar. O setup opt-in `PrepararHomologacaoFlowDeviceTest` pode
disparar geração real com créditos da conta; não execute apenas para repetir
provas já obtidas.

Logs, mídia e cópias privadas ficam ignorados em `saida/`. Não versionar
contas, tokens, banco do usuário ou capturas pessoais.

Antes da macro de publicação e do teste completo de galeria, a Shopee confirma a
home por metadados. Veja [reinício da Shopee](reinicio-shopee.md).
