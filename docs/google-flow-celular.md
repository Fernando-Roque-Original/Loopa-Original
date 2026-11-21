# Google Flow automático no celular

Implementado e homologado em 20/11/2026 no Redmi Note 8, Android 13, Google Flow
1.620.2. O executor usa a interface nativa do Google, sem API do Flow nem API de
postagem da Shopee. A geração do roteiro mantém o provedor de IA já configurado.
Veja a [meta](meta-flow-autonomo.md) e as [evidências reais](homologacao-flow-autonomo.md).

## Uso

1. Deixe o app oficial Google Flow instalado e conectado à sua conta. Ative a
   acessibilidade da Fábrica e conceda as permissões solicitadas no setup.
2. No painel, mantenha **Vídeos: Google Flow no celular** selecionado.
3. Na Shopee, compartilhe um anúncio com **Fábrica Shopee Autônoma**.
4. Deixe o celular desbloqueado. Após preparar os dados e o roteiro, o app abre
   o Flow, cria os projetos, anexa a foto, preenche os prompts e gera duas cenas.
   Ele confere 9:16/x1, baixa os resultados, valida os clipes e monta com voz e legendas.
5. Acompanhe em **Acompanhar geração no Google Flow**. O vídeo pronto aparece
   em **Conferir e aprovar vídeo**. Assista antes de aprovar.
6. Somente a aprovação humana libera o agendamento. A agenda pausada impede
   agendamento/publicação; a preparação e a geração continuam disponíveis.

Não é necessário escolher fotos, colar prompts, apertar Gerar ou importar clipes
por cena. O PC serve para desenvolvimento/instalação e não executa esse caminho.
A alternativa de montagem local com fotos continua disponível no painel.

## Publicar imediatamente da conferência

O botão **Publicar Imediatamente** oferece a confirmação **Aprovar e Iniciar Agora**.
Essa confirmação aprova o vídeo PRONTO e reserva a execução de forma atômica, fora
da grade. Antes da correção de 20/11/2026, o botão chamava uma rotina que recusava
PRONTO e retornava uma falha genérica. A agenda continua sem poder iniciar PRONTO
sem a decisão humana; dois toques concorrentes só reservam uma execução.

O app informa o motivo disponível se não conseguir iniciar, inclusive tarefa já
em andamento, tela bloqueada ou falha de isolamento do vídeo. A validação dessa
correção usa `PublicarAgoraDeviceTest`, com banco em memória e sem executar a
macro da Shopee ou modificar os registros do usuário.

## Retomada e erros

A sessão fica no armazenamento privado, separada do pacote versionado. Cada
cena tem projeto estável: `FAB{id}-{versaoEmBase36}-C{cena}`. A intenção de Gerar
é persistida antes do toque. Após interrupção, a acessibilidade retoma o projeto
existente e observa o resultado; não envia outro pedido por falta de recibo.
Projetos antigos são buscados na lista; a retomada de um envio nunca cria projeto novo.

O Flow é aberto no modo **Animar** da referência correta, que já é geração de
vídeo. A configuração homologada é **Veo 3.1 - Lite**, **9:16**, **x1**. O prompt
pede 6 segundos por cena; o arquivo automático aceita 5,5–8,5 s, pois a
interface pode entregar 8s mesmo com pedido de 6s. Não há seletor
separado de duração nessa tela da versão homologada. O download usa 720p original;
a montagem conserva duração suficiente para a narração completa e exporta pelo menos 10s em
1080×1920 com narração portuguesa, legendas acima do centro e foto real do anúncio.

Uma falha explicitamente reembolsada permite uma tentativa extra, em projeto
`-T2`, mantendo o recibo anterior. Duas falhas param a sessão. Mensagens incertas,
login/permissões ausentes, interface diferente ou download ambíguo preservam o
estado e exibem o erro. **Iniciar ou retomar geração automática** acompanha o
pedido existente; não apaga seu recibo nem repete Gerar automaticamente.

No caso #105, o Google informou falha ao gerar áudio. Isso é erro da geração
remota; o app detectou a falha e encerrou após o limite. Para solicitar outro
pacote após conferir o problema, remova o item e compartilhe o anúncio novamente.
Não há compra automática de créditos ou assinatura. O Gemini pode alternar entre contas previamente configuradas; veja os [ajustes de 21/11/2026](ajustes-producao-e-conferencia.md).

Pacotes do modo guiado anterior não são iniciados em massa pela atualização.
Use **Iniciar ou retomar geração automática** para ativar um deles. Clipes antigos
sem recibo não são sobrescritos por gerações novas; quando os dois já existem,
a tela oferece montar os clipes importados.

## Referência, downloads e lixeira

A foto é exportada em álbum próprio, com nome `FAB-FLOW-{id}-{sha12}.jpg` (ou a
extensão original). O seletor encontra esse nome exato, revela o arquivo inteiro
e usa sua ação nativa. O botão de prévia não é confundido com seleção. Os limites
reais são usados na contingência por gesto, inclusive em paisagem.

O download se ancora no projeto e no único resultado de vídeo da cena. Antes da
confirmação final são salvos os IDs já presentes no MediaStore e o instante.
Somente arquivo novo, publicado, não vazio e de propriedade do app Google Flow
pode ser associado. Dois candidatos interrompem o fluxo: não se escolhe o mais
recente. O formato/duração são validados, e os hashes impedem usar o mesmo clipe
nas duas cenas. A montagem confere novamente os hashes privados da sessão.

A lixeira marca CANCELADO primeiro, cancela a sessão e aguarda o executor do Flow
parar, além de cancelar os trabalhos de produção/montagem. Callbacks atrasados
não podem salvar PRONTO, aprovar, agendar nem recolocar o item na fila. O vídeo
já exportado na galeria é preservado. Uma solicitação remota já aceita pelo Google
pode terminar lá; a Fábrica não continua baixando ou montando o item cancelado.

Flow e Shopee compartilham um único executor de acessibilidade. A gravação de
macros também bloqueia o início de outra tarefa. Mudanças na interface do Google
ou outro seletor de arquivos podem exigir adaptação; o app para com a sessão salva.
A conferência humana também deve verificar se o vídeo gerado representa fielmente
as características do anúncio; ter anexado a foto correta não garante fidelidade do modelo.

## Validação e desenvolvimento

69 testes JVM; quatro testes instrumentados de sessão/remoção; ciclo real #112
com duas gerações/downloads e montagem. Os detalhes e comandos ficam em
[homologacao-flow-autonomo.md](homologacao-flow-autonomo.md).

O teste completo do painel aguarda a produção do Flow e termina na conferência
humana. Não aprova o resultado nem inicia a macro de postagem no modo Flow.
O setup instrumentado de homologação exige opt-in e usa créditos reais; não faz
parte da suíte normal nem equivale, sozinho, a uma geração concluída.

Logs, mídia e cópias privadas do banco ficam ignorados em `saida/flow-autonomo/`.
Não versionar contas, tokens, banco do usuário ou capturas pessoais.

## Abertura e acompanhamento

O executor abre o Flow a frio e aguarda a interface carregada antes de navegar.
Não envia Voltar durante o splash. A intenção persistida de Gerar/Baixar continua
impedindo duplicação após interrupção. A pílula flutuante mostra a etapa de
trabalho, sem receber toques. O modo local usa fotos com fundo blur e card
animado; não usa barras pretas para completar o enquadramento.

Antes da macro de publicação e do teste completo de galeria, a Shopee precisa
confirmar a home por metadados. Veja [reinício da Shopee](reinicio-shopee.md).
