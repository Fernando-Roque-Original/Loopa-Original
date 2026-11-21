# Meta ativa: Google Flow totalmente automático no Android

Registrada em 19/11/2026 por determinação do usuário:

> Era para fazer tudo sozinho que nem antes, coloca como meta e documenta.

**Status: IMPLEMENTADA E HOMOLOGADA no aparelho em 20/11/2026.**

Ciclo real #112 concluído sem operação manual por cena, incluindo retomada após
interrupção. Ver [evidências e limites da homologação](homologacao-flow-autonomo.md).

A intenção do projeto é automatizar o trabalho no Google Flow no próprio celular,
sem API e sem intervenção por cena, como no fluxo automático do projeto original.
A versão guiada entregue anteriormente não atendia a essa intenção e foi
substituída pelo executor autônomo. Não reduzir novamente o objetivo a copiar prompts e importar arquivos
manualmente.

## Resultado exigido

Após o login e a configuração inicial, compartilhar um anúncio deve iniciar:

1. Resolver o link e identificar o anúncio real, seu título e suas fotos.
2. Preparar roteiro, legenda, referência e prompts das cenas desse anúncio.
3. Abrir o Google Flow no Android e criar ou retomar o projeto da postagem.
4. Anexar automaticamente a foto correta, sem escolha manual na galeria.
5. Preencher o prompt e configurar modo Vídeo, orientação vertical 9:16,
   quantidade de saídas e duração necessárias à montagem.
6. Acionar Gerar e acompanhar o estado real da geração até concluir ou falhar.
7. Baixar o resultado automaticamente e associar o arquivo à postagem e à cena
   corretas. Repetir para as demais cenas sem pedir cliques ou importações.
8. Montar as cenas, adicionar narração e legendas e exportar o vídeo final.
9. Encaminhar o vídeo pronto para conferência humana. Somente depois da aprovação
   ele pode receber horário e seguir para a macro de postagem.

A conferência humana final continua sendo um requisito do projeto. Ela não deve
ser confundida com intervenção manual para gerar cada cena. A meta de autonomia
abrange a preparação, a operação do Flow, os downloads e a montagem.

## Situação da entrega

| Etapa | Evidência |
| --- | --- |
| Resolver compartilhamento e preparar dados/prompts | Implementação anterior preservada; testes de links e extração |
| Iniciar pela fila ao conectar a acessibilidade | Pacote automático #112 iniciou sem comando por cena |
| Criar projetos e anexar a foto exata | Duas cenas do #112; arquivo com ID e hash no seletor nativo |
| Configurar vídeo e conferir parâmetros | Animar referência, Veo 3.1 Lite, 9:16 e x1; clipes de ~8 s validados |
| Gerar e acompanhar estado real | Progresso e resultado nativos do #112; falhas reembolsadas do #105 |
| Baixar e associar cada clipe | Dois MediaStore IDs novos do Flow; SHA-256 distintos |
| Montar com voz e legendas | Exportação real 1080×1920, 10,6 s, com áudio e legendas |
| Retomar sem repetir pedido incerto | Mesmo projeto e envioArmadoEm antes/depois da interrupção do #112 |
| Cancelar pela lixeira | API real de remoção + sessão persistente + bloqueio de callbacks testados no Android |
| Preservar aprovação humana | #112 terminou PRONTO com aprovadaEm e horario nulos |

69 testes JVM e quatro testes instrumentados de sessão/remoção passaram na entrega
de **20/11/2026** (para os testes e ajustes atuais, consulte [o guia de testes](testes.md)
e [os ajustes de produção e conferência](ajustes-producao-e-conferencia.md)).
A preparação opt-in do caso #112 é separada da prova real: o teste de preparação
não gera MP4 nem simula sucesso do Google. A conclusão foi observada posteriormente
no aparelho e conferida no banco, arquivos e vídeo exportado.

## Direção da implementação

Reaproveitar o pacote por anúncio, os prompts, a montagem, o isolamento de mídia,
a conferência e a lixeira já existentes. Acrescentar uma máquina de estados para
a operação do Google Flow via acessibilidade, com sessão persistente por postagem
e cena. Não reinstalar a Central desktop nem depender do PC para executar o fluxo.

A sessão deve registrar a identidade da postagem, versão do pacote, projeto,
cena, estado, solicitação de geração, arquivo capturado e último erro. Precisará
permitir retomada após interrupção sem gerar novamente uma cena já solicitada
ou importar novamente um resultado concluído.

Usar controles identificados e verificações de tela/estado. Coordenadas calibradas
podem complementar o reconhecimento de um controle, mas não devem selecionar
arbitrariamente uma foto ou um vídeo. Esperas devem acompanhar a interface e a
geração, em vez de assumir que terminou porque passou um tempo fixo.

O download automático precisa ser vinculado à geração atual. Não basta escolher
o arquivo mais recente da pasta Downloads: arquivos antigos, downloads em
andamento, resultados de outros anúncios e eventos repetidos devem ser tratados.
Quando houver ambiguidade, registrar a falha e impedir a montagem com mídia errada.

A lixeira deve cancelar também a sessão automática do Flow. Depois do
cancelamento, callbacks atrasados não podem baixar novas cenas, salvar o vídeo
como PRONTO, agendar ou ressuscitar a postagem. A coordenação do celular deve
impedir que a automação do Flow e a macro da Shopee disputem a tela.

## Critérios para considerar a meta concluída

- Demonstrar no Android um ciclo real: anúncio compartilhado → foto anexada →
  parâmetros conferidos → cenas geradas → downloads capturados → montagem →
  vídeo aguardando aprovação.
- Durante esse ciclo, não pedir ao usuário para copiar/colar prompt, escolher
  foto, apertar Gerar, baixar, selecionar arquivo ou importar cenas.
- Conferir visualmente o produto e a referência, além dos logs e estados no banco.
- Comprovar associação de cada resultado ao anúncio e à cena corretos, sem
  reaproveitar downloads anteriores nem aceitar o mesmo clipe nas duas cenas.
- Exercitar retomada e cancelamento, sem gerações duplicadas nem reaparecimento
  de um item removido.
- Confirmar que o resultado final continua sem aprovação e sem agendamento
  automáticos, preservando a averiguação humana combinada.
- Registrar os testes, as evidências do aparelho, as limitações observadas e
  commits pequenos em português. Não marcar conclusão somente por compilar,
  preencher um campo ou passar testes com mídia de controle.

Se login, permissões, disponibilidade ou resposta do Google impedirem um ciclo,
registrar exatamente a etapa e a evidência. Isso não transforma a versão guiada
em entrega concluída e não autoriza declarar a autonomia como homologada.

## Referências no repositório

- `FlowAutomatico.kt`: orquestra preparação, geração, espera, download e importação.
- `FlowInterface.kt`: controles nativos, projetos, referência, configurações e resultados.
- `SessaoFlow.kt` e `FlowAutoStore.kt`: intenção/recibo duráveis, retomada, falha confirmada e cancelamento.
- `FlowDownloads.kt`: isolamento por baseline, proprietário, data e publicação do arquivo; rejeita ambiguidade.
- `FlowRepositorio.kt`: pacote versionado, exportação da referência, importação e montagem.
- `FlowActivity.kt`: acompanhamento e retomada; não exige operação por cena.
- `PromptFlow.kt`: prompts das duas cenas.
- `MontagemFlowWorker.kt` e `VideoRenderEngine.kt`: voz, legendas e exportação.
- `FilaLocal.kt`, `Dados.kt` e `ShopeeAutoPosterService.kt`: fila, cancelamento e executor único para Flow/Shopee.
- [Uso e recuperação](google-flow-celular.md).

Os arquivos Kotlin citados ficam em `app/src/main/java/br/fabricaafiliados/autonomo/`.
