# Meta ativa: Google Flow totalmente automático no Android

Registrada em 19/11/2026 por determinação do usuário:

> Era para fazer tudo sozinho que nem antes, coloca como meta e documenta.

**Status: ABERTA — ainda não implementada de ponta a ponta.**

A intenção do projeto é automatizar o trabalho no Google Flow no próprio celular,
sem API e sem intervenção por cena, como no fluxo automático do projeto original.
A versão guiada entregue anteriormente não atende a essa intenção. Ela é apenas
uma alternativa provisória para recuperação e diagnóstico, não o resultado final
solicitado. Não reduzir novamente o objetivo a copiar prompts e importar arquivos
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

## O que já existe e o que falta

| Etapa | Situação atual |
| --- | --- |
| Resolver o compartilhamento móvel da Shopee | Implementado e testado com anúncios do aparelho |
| Cancelar/remover item pela lixeira | Implementado; cancela preparação/montagem e libera horário |
| Preparar foto e prompts por postagem | Implementado |
| Abrir Flow, selecionar Vídeo e preencher prompt | Assistência implementada e conferida no app nativo |
| Anexar referência automaticamente | **Pendente** |
| Configurar e conferir todos os parâmetros automaticamente | **Pendente** |
| Gerar todas as cenas sem intervenção | **Pendente** |
| Acompanhar conclusão/erro real no Google Flow | **Pendente** |
| Baixar e importar automaticamente os clipes corretos | **Pendente** |
| Montar e exportar cenas com voz e legendas | Implementado e testado com clipes controlados |
| Aprovação humana antes do agendamento | Deve ser preservada |
| Homologar um ciclo real inteiro sem operação manual no Flow | **Pendente** |

Os 60 testes JVM e os três testes instrumentados da entrega anterior não
comprovam geração autônoma no Google Flow. A montagem foi exercitada com
amostras MP4 controladas; o teste de interface comprovou preenchimento de texto.
Nenhuma dessas evidências substitui um ciclo real de geração e download.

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

- `FlowAssistente.kt`: atualmente preenche o prompt; precisa evoluir para a
  operação das etapas exigidas acima.
- `FlowRepositorio.kt`: pacote, referência e importação atualmente explícita.
- `FlowActivity.kt`: interface guiada atual, que deve deixar de ser obrigatória
  por cena no caminho automático.
- `PromptFlow.kt`: prompts das duas cenas.
- `MontagemFlowWorker.kt` e `VideoRenderEngine.kt`: montagem e exportação.
- `FilaLocal.kt`, `Dados.kt` e `ShopeeAutoPosterService.kt`: fila, estados,
  cancelamento e coordenação da acessibilidade.
- [Estado da versão guiada e seus testes](google-flow-celular.md).

Os arquivos Kotlin citados ficam em
`app/src/main/java/br/fabricaafiliados/autonomo/`.
