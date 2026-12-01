# Postagem em massa com intervalos variados

Atualizado em **01/12/2026**.

## Configurar e iniciar

Em **Postar → Postagem em massa · intervalos variados**, selecione os vídeos já
conferidos e aprovados. A Agenda também oferece acesso a essa tela. Vídeos descartados, publicados ou sem arquivo não entram na seleção. Um vídeo
`PRONTO` pode entrar sem aprovação individual somente pela opção de locais
validados descrita abaixo.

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
**Encerrar lote** preserva os arquivos e não repete a macro em execução.
Itens vindos da agenda voltam ao funcionamento normal; versões e repetições
criadas para o lote permanecem disponíveis para outro lote.

Falta de internet/acessibilidade antes de um envio pausa o lote. Falha, envio
sem recibo, mudança no item ou confirmação manual pendente exigem revisão: a
intenção é persistida antes de chamar a macro, e uma retomada não repete um envio
incerto. Confira o vídeo atual, confirme o resultado ou aprove-o novamente após
corrigir a falha. Também é possível encerrar e criar um lote dos aprovados.

Os controles existentes **Preparar sem clicar em Publicar** e confirmação manual
continuam valendo para itens sem a dispensa de conferência local. Nesses modos, a conferência do item atual precisa ser resolvida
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

## Locais validados sem conferência

**Postar locais validados sem conferência** permite selecionar montagens locais
com fotos reais do produto e conteúdo validado, sem assistir e aprovar cada
vídeo. Vale para voz offline e para **Local + voz Gemini** quando a fala passa na
auditoria. Uma voz Gemini reprovada/indisponível é substituída pela voz offline
validada; a voz não auditada não ganha liberação automática.

A opção é uma autorização explícita do lote para esses vídeos: dispensa a
aprovação individual, a confirmação por item e a parada no formulário de
preparação. `semPublicar` explicitamente solicitado continua sendo respeitado.
Os demais tipos de vídeo mantêm a conferência. Falha de envio, falta de internet,
oferta inválida e resultado incerto continuam pausando o lote.

A evidência é gravada junto ao vídeo e vinculada ao produto, arquivo/hash, fala,
legenda e fotos. Trocar vídeo, texto ou fotos invalida a liberação. Vídeos antigos
sem essa evidência não são liberados por inferência do nome do motor: precisam
ser conferidos ou remontados. Ao encerrar o lote, locais ainda não publicados
voltam a PRONTO, sem receber autorização para a agenda comum.

## Duas versões do mesmo produto

Em **Local + voz Gemini**, se o clipe visual do Gemini passar na análise da IA,
o app reaproveita esse clipe e preserva a versão como outro post em PRONTO para
você conferir, sem solicitar outra geração ao Gemini. A
montagem local continua independente e pode seguir pelo lote automático.

Na conferência, **Postar duas ou mais versões separadamente** permite escolher
as versões preservadas, inclusive uma rejeitada pela IA após sua revisão
explícita. **Aprovar versões escolhidas e preparar posts** cria registros
separados e os disponibiliza na postagem em massa. Aprovar o Gemini separado
leva ao lote, sem dispará-lo imediatamente. A preparação automática não recria
uma versão que já foi separada em uma execução anterior.

Cada post tem ID, estado, aprovação, foto de referência e histórico próprios,
com o mesmo vínculo de produto. O anúncio principal continua sendo o destino de
novos compartilhamentos; remover uma cópia não desfaz o vínculo das restantes.
Mídias compartilhadas por posts pendentes ficam protegidas da limpeza.

## Repetir o mesmo vídeo por escolha

**Repetir os mesmos vídeos neste lote** é opcional e começa desmarcado em cada
novo lote. Escolha de 1 a 100 postagens por vídeo e o intervalo mínimo entre
repetições (segundos, de um minuto a 30 dias). O limite é de 500 posts por lote.
A quantidade representa o total, incluindo a primeira postagem: 3 significa
primeira postagem + duas repetições.

Cada repetição é outro post; nenhum estado PUBLICADO é reciclado ou apagado.
O lote intercala os itens por rodada e respeita o intervalo normal e o mínimo
entre conclusões de posts com o mesmo hash. Pausar/reabrir não reinicia esse
relógio. Sem marcar a opção, cada post selecionado é usado uma vez.

Schema 10: migração 9→10 preserva as postagens e acrescenta evidência local,
origem/versão e reserva exclusiva do lote. O índice de produto permite os
posts derivados explícitos; a entrada normal mantém um único anúncio principal
por produto, com deduplicação transacional.

Para reutilizar um vídeo já publicado, abra sua conferência e escolha **Preparar
outra postagem deste vídeo**. O novo post aparece no lote, onde você pode optar
pelas repetições. O histórico publicado permanece preservado. Uma versão que já
foi separada em outro post não aparece simultaneamente como uma segunda cópia
acidental da origem na seleção de locais automáticos.
