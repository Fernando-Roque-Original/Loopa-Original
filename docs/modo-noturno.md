# Modo noturno — preparar para a conferência

## Configuração

No painel, **Modo noturno → Buscar e preparar produtos à noite** liga ou desliga
as buscas, independentemente da agenda de publicação. A configuração inicial é
**desligado**, de **01:00 até 08:00**, com intervalo de **30 minutos**, no fuso do
aplicativo. O fim é exclusivo: são 14 oportunidades, de 01:00 a 07:30.
**Configurar horário e método noturno** permite mudar início/fim em passos de
meia hora e escolher:

- **Padrão:** segue a ordem de geração configurada no painel e seus fallbacks.
- **Gemini**, **Flow** ou **Montagem local:** somente o método escolhido,
  sem alterar a ordem geral e sem substituir silenciosamente por outro.

As opções também aparecem ao **refazer um vídeo** na conferência. A escolha fica
na postagem e preserva as fotos selecionadas. Veja [ordem dos geradores](ordem-geracao.md).

## Como os produtos são escolhidos

A [Shopee recomenda consultar Mais vendidos e Tendências](https://help.shopee.com.br/portal/10/article/163263)
e [verificar descrições e avaliações](https://help.shopee.com.br/portal/10/article/163039).
Isso sustenta priorizar demanda observável, em vez de supor que um anúncio com
um ou dois dias venderá mais. Não foi encontrada evidência que prove vantagem
universal para anúncios recém-criados.

Na interface observada em 22/11/2026, **Tendência** ordena por aumento de vendas
nos últimos sete dias e **Mais Vendidos** por itens vendidos nos últimos 30 dias.
A estratégia implementada usa Tendência em duas de cada três oportunidades e
Mais Vendidos na outra, tentando a lista alternativa se necessário. Essa
proporção é uma decisão inicial de diversificação, não uma estatística de
conversão comprovada. Não há alegação de medir a distribuição de vídeos.

O leitor exige sinais exibidos na própria lista: pelo menos 20 vendas, nota
de 4,5 ou mais e comissão positiva. Dados ausentes não são preenchidos por IA.
A idade do anúncio não é estimada. A busca tem limite de três páginas por lista,
dez candidatos e seis minutos.

Fluxo no celular:

1. **Eu → Criadores & Afiliados / Programa de Afiliados → Mais Vendidos**.
2. Confirmar a lista escolhida e ler título, vendas, nota e comissão.
3. Abrir o detalhe do item e **tocar novamente no nome do produto**.
4. Confirmar a **página normal do anúncio**, pelo título e metadado nativo.
5. Só nessa página, abrir Compartilhar e tocar em **Copiar link**.
6. Ler o link com uma Activity da Fábrica em foco, resolver loja/item e usar
   título/foto do anúncio normal. Se necessário, consultar a página pública.

O botão **Compartilhe para Ganhar** da tela intermediária do afiliado não é
usado para obter o link. Nenhum destinatário de WhatsApp, SMS ou outra rede é
selecionado. A cópia do link usa a área de transferência do Android.

Desde 24/11/2026, falhas de navegação/cópia/extração de um candidato permitem
**uma única repetição do mesmo produto**, reabrindo o ranking e localizando o
título novamente. A identificação de Compartilhar espera até oito segundos pela
barra e aceita rótulos explícitos, mantendo o bloqueio a ícones ambíguos. Se a
segunda tentativa falhar, registra o motivo e passa ao próximo candidato.
A abertura da lista também tem uma repetição; se não recuperar, passa à outra
fonte. Cancelamento, fim da janela e o teto global de seis minutos continuam
encerrando a busca sem novas tentativas.

O app pula anúncios já recebidos, incluindo removidos, comparando loja/item,
URL canônica e origem. A seleção salva a fonte e os sinais observados no
registro do horário (`CicloNoturno`); não transforma uma sugestão da IA em dado
de tendência.

## Execução e retomada

Cada horário tem uma reserva única no banco. Se o celular estiver executando
outra automação, ou houver produção anterior na fila, o horário é pulado. Não
se acumula uma fila de buscas atrasadas nem se repete uma busca após reinício.
Uma interrupção durante a busca aparece no histórico; produto e registro de
seleção são gravados juntos em transação.

A produção usa o pipeline normal, mas cria o item sem aprovação ou horário.
O MP4 concluído fica em **PRONTO** para o operador assistir no dia seguinte.
Este modo não chama a macro de publicação. As notificações noturnas usam um
canal de baixa importância. Publicações já aprovadas na agenda continuam
regidas pela configuração normal da agenda.

Desligar o modo ou encerrar a janela impede novas buscas. Um vídeo cuja
produção já foi autorizada pode concluir depois, preservando pedidos remotos
em andamento. Gemini/Flow podem despertar a tela para concluir esse trabalho;
PIN, senha ou padrão exigem desbloqueio humano e não são contornados.

O agendamento usa `AlarmManager`, reaplicado após reinício, atualização do app,
mudança de hora/fuso ou permissão. Com permissão, usa alarme exato durante Doze;
sem ela, usa um alarme aproximado e informa a limitação. O Android pode atrasar
disparos; horários entregues fora da janela de meia hora são descartados.
[Referência do Android](https://developer.android.com/develop/background-work/services/alarms).

## Arquivos e banco

- `AgendaNoturna`: janelas, intervalos, fuso e alternância de fonte.
- `ModoNoturno` / `ModoNoturnoReceiver`: configuração, alarmes e reserva do horário.
- `GarimpoNoturno` / `RankingNoturno`: navegação e sinais da lista oficial.
- `LinkNoturnoActivity`: leitura do link copiado com a Fábrica em foco.
- `PostagemAgendada.metodoGeracao` e `.modoNoturno`: escolha por item e origem.
- `CicloNoturno`: resultado, evidência e postagem escolhida por horário.

As migrações Room 2→3→4 preservam a fila existente. Testes e evidências estão
no [guia de validação](testes.md).

## Fallback na postagem e scroll final

A macro padrão de Shopee Vídeo também permite uma repetição completa, apenas
antes de iniciar Publicar. Após a segunda falha, a postagem volta a `PRONTO`,
sem aprovação/horário, e a agenda segue com os demais produtos. Se já iniciou
Publicar, preserva em `CONFERIR_PUBLICACAO`, sem repetir um envio incerto.
Macros personalizadas por coordenadas não possuem esse limite de envio
identificável e conservam seu comportamento anterior.

No painel, em **Publicação Automática Shopee**, a opção **Rolar Shopee Vídeo por
1 minuto após postar** vem ligada. Desligar pula a navegação no feed e mantém
o encerramento: fechar Shopee, retornar ao app e apagar a tela. Preparar sem
publicar e testes seguros continuam parando antes da publicação.

## Farmação opcional — 01/12/2026

Em **Produtos → Modo noturno → Configurar horário e método noturno**, a chave
**Usar Farmação no modo noturno** escolhe entre a busca simples anterior e a
Farmação. A opção começa desligada, preservando a configuração existente.

**Configurar subopções da Farmação noturna** abre a mesma seleção de recursos da
Farmação manual, com preferências independentes: só separar/produzir, bateria
mínima, tempo ativo, quantidade total, quantidades por tipo, palavra-chave e
método do vídeo. Salvar não inicia uma busca imediatamente. A escolha de gerador
na tela da Farmação vale para ela; o método da busca simples permanece salvo.

A sessão inicia em um disparo da janela, quando o executor está disponível. Há
no máximo uma sessão por janela: atingir uma quota, pausar ou encerrar não
reinicia os limites no próximo disparo de meia hora. A identidade da janela é
preservada também quando o horário cruza meia-noite. Uma nova noite tem nova
sessão. Após interrupção, a retomada é manual e continua com os limites salvos.

A Farmação termina pelos limites escolhidos ou pelo fim da janela, o que ocorrer
primeiro. Desligar o modo noturno ou trocar para busca simples encerra somente a
sessão iniciada por ele; não encerra uma Farmação manual. Produtos, pedidos e
clipes são preservados. Vídeos noturnos usam a retomada com despertar existente
na acessibilidade e continuam exigindo conferência humana antes de publicar.
