# Postagem em massa com intervalos variados

Atualizado em **01/12/2026**.

## Configurar e iniciar

Em **Postar → Postagem em massa · intervalos variados**, selecione os vídeos já
conferidos e aprovados. A Agenda também oferece acesso a essa tela. Um vídeo
`PRONTO`, descartado, publicado ou sem arquivo não entra na seleção do lote.

Informe o intervalo base e sua variação, em segundos. O padrão **120 ± 30**
escolhe valores entre **90 e 150 segundos** (1min30 a 2min30). Zero de variação
mantém intervalo fixo. O mínimo precisa ficar em pelo menos dez segundos; o
intervalo base aceito fica entre 30 e 86.400 segundos.

Ao confirmar **Começar lote**, o primeiro vídeo aguarda cerca de dez segundos.
Cada intervalo seguinte é contado a partir da conclusão da postagem anterior,
com uma postagem por vez. A duração real da macro não é descontada desse
intervalo. A espera é sorteada por lote/posição e permanece igual após reinício;
o Android pode adiar um trabalho quando o dispositivo estiver ocupado.

O lote é uma ordem explícita com cadência própria, independente do limite e da
grade diária. A reserva dos selecionados é atômica. Eles são retirados da grade
e identificados por `lotePublicacaoId`; consultas da agenda comum os ignoram.
Vídeos recebidos/aprovados depois não são adicionados automaticamente.

## Pausar, revisar e encerrar

**Pausar lote** interrompe as próximas postagens. Uma macro já iniciada pode
concluir. **Retomar lote** continua do ponto salvo quando for seguro.
**Encerrar lote** libera os vídeos restantes para o funcionamento normal da
agenda, sem apagar arquivos nem repetir a macro que já está executando.

Falta de internet/acessibilidade antes de um envio pausa o lote. Falha, envio
sem recibo, mudança no item ou confirmação manual pendente exigem revisão: a
intenção é persistida antes de chamar a macro, e uma retomada não repete um envio
incerto. Confira o vídeo atual, confirme o resultado ou aprove-o novamente após
corrigir a falha. Também é possível encerrar e criar um lote dos aprovados.

Os controles existentes **Preparar sem clicar em Publicar** e confirmação manual
continuam valendo. Nesses modos, a conferência do item atual precisa ser resolvida
antes de seguir para o próximo. O modo em massa não aprova um vídeo novo.

## Persistência e validação

A sessão e os intervalos ficam em preferências privadas; a reserva fica no Room,
com migração não destrutiva 8→9. WorkManager acompanha a macro e agenda o próximo
passo, com recuperação ao abrir o app/conectar a acessibilidade/reiniciar o
Android. Uma falha observada pela execução não dispara a agenda comum por cima
do lote. Uma reserva ainda em execução é liberada após sua conclusão se o lote
já tiver sido encerrado.

`PlanoPostagemMassaTest` cobre faixa, variação para cima/baixo, intervalo fixo e
persistência. `PostagemMassaDeviceTest` executa o coordenador com banco em memória,
relógio controlado e macro simulada: reserva atômica, aprovação, exclusão da
agenda, intervalo após conclusão, reinício durante macro, modo offline e ausência
de recibo. Nenhum desses testes publica na Shopee.
