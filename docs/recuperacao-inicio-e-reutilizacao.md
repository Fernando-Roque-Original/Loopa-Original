# Início das filas: diagnóstico, correção e reutilização

Revisão: **01/12/2026**. Código e documentação deste projeto podem ser copiados,
adaptados e implementados em outros projetos, inclusive comerciais, conforme a
[licença MIT](../LICENSE). Preserve o aviso de copyright e a licença nas cópias
ou partes substanciais. Dependências, modelos de voz e mídias mantêm as respectivas
licenças; a MIT deste repositório não concede direitos sobre serviços de terceiros.

## O que foi encontrado

Havia duas falhas independentes:

1. A interface distinguia **Começar** de **Recomeçar**. O primeiro só autorizava
   `AGUARDANDO_INICIO`; produtos com erro ou pausados pela Farmação ficavam fora.
   Uma sessão encerrada também podia deixar um item ocupando o executor sem
   permissão para produzir. Já havia correções locais para parte desses casos;
   esta revisão unificou também o início individual e eliminou a flag de retomada
   da API pública de seleção.
2. `SanitizadorComercial` tratava `por 70` como preço dentro de uma especificação
   como `45 por 70 centímetros`. Os logs do Redmi mostravam sucessivas recusas
   de conteúdo em anúncios de toalhas. A reprodução com essa medida confirma o
   falso positivo. Os mesmos logs mostram HTTP 403, 429, respostas vazias e CTA
   inválido: esses são outros motivos de falha, não resolvidos pela exceção de medidas.

No início desta investigação a produção já estava rodando no aparelho. Portanto,
o log disponível não prova que cada falha anterior ao clique teve a mesma causa.
O diagnóstico distingue o defeito reproduzido do estado observado no celular.

## Comportamento atual

**Começar**, **Começar esta fila**, **Começar selecionadas**, **Recomeçar
selecionadas** e **Começar todas as filas** usam a mesma autorização transacional.
Os comandos de fila incluem itens em espera, erros sem vídeo e pausas elegíveis.
Itens já autorizados continuam na sequência; vídeos concluídos não são refeitos.
A seleção é um snapshot: novas entradas aguardam outra ação. Duplo clique não
cria uma segunda autorização nem dois executores.

A retomada guarda `retomarPacote=1` em `PENDENTE`, sem apagar roteiro, legenda,
fotos ou recibos. A reserva libera um item por vez. Pedidos remotos exigem a
máquina de estados de `FlowAutoStore`/`FlowAutomatico`; retomar não é permissão
para reenviar um pedido incerto. Os logs de correção registram os campos e termos recusados, sem despejar o JSON
inteiro, para permitir novos diagnósticos. A UI informa quantos itens foram autorizados,
quantos selecionados já estão em produção ou que não há item elegível.

Medidas numéricas de duas ou mais dimensões com unidade final (`mm`, `cm`, `m`
ou seus nomes por extenso) são reconhecidas como especificações. Exemplos:
`45 por 70 centímetros`, `75 x 1,50 m`, `30 por 20 por 15 cm`.
A exceção vale só dentro do intervalo da medida: `70 por 140 cm por 19.90`,
moedas, descontos, cashback e parcelamento continuam bloqueados. `por 70`
isolado continua sendo recusado. A regra não comprova que uma medida pertence ao
produto: essa comprovação continua sendo responsabilidade da extração e da revisão.

## Como implementar em outro projeto

### Fila persistente

| Parte | Arquivos de referência | Contrato a preservar |
| --- | --- | --- |
| Estados e SQL | `Dados.kt`, schemas Room | Autorização condicional por estado e reserva em transação |
| Entrada manual | `FilaLocal.preparar`, `comecarSelecionadas`, `comecarTodos`, `comecarLoja` | Todos usam `autorizarSelecionadas` com retomada habilitada por padrão |
| Recuperação de sessão | `ModoFarmacao.recuperarInterrompida`, `pausarFarmacaoOrfa` | Item órfão fica pausado e deixa de ocupar o executor |
| Execução | `ProducaoWorker`, `reservarProxima`, WorkManager | Nome único por ID e retomada sem substituir trabalho vivo |
| Pedidos remotos | `FlowAutoStore`, `FlowAutomatico`, `FlowRepositorio` | Identidade do pacote, recibos e fase persistidos antes de efeitos externos |
| Interface | `PainelActivity`, `ConferenciaActivity` | Mesmo contrato para todos os botões; mensagem baseada no resultado |

1. Adapte entidades, estados, package/applicationId e o serviço executor ao novo
   domínio. Não copie dados, credenciais, preferências ou bancos de um aparelho.
2. Acrescente as flags de pausa, autorização manual e retomada por migração
   aditiva. Neste app elas já existem: esta correção mantém o schema **10**.
3. Faça a autorização em uma transação: espera → pendente; erro/pausa sem vídeo
   → pendente com retomada. Retorne o número de linhas realmente alteradas.
4. Na mesma disciplina transacional, recuse reserva se já houver produção ativa.
   Só o item reservado pode começar; `KEEP` evita duplicar seu worker.
5. Antes de avançar, reconcilie sessões órfãs. Depois de reinício, recupere somente
   trabalhos autorizados; não transforme itens em espera em produção automática.
6. Mantenha aprovação/publicação separadas. Para adaptar outro serviço remoto,
   implemente recibo persistente e resultado incerto antes de habilitar reenvio.

Não é suficiente copiar apenas o botão ou apenas usar um mutex: a decisão do
banco, o agendamento e a retomada precisam concordar. O mutex protege o processo;
a transação e as condições do SQL protegem o estado persistido.

### Validador de texto

`SanitizadorComercial.kt` contém regras puras Kotlin. `mencoesProibidas` localiza
os intervalos de dimensões e desconsidera somente uma ocorrência inteiramente
contida neles. `contem`, `ocorrencias` e `nomeSeguro` usam a mesma decisão.
Adapte as unidades ao domínio e adicione exemplos positivos e negativos antes
de ampliar a exceção. Não remova globalmente palavras como `por` nem desative a
validação para todo o texto quando uma medida for encontrada.

### Testes necessários

- Banco em memória: espera + erro + pausas de preparação/geração/montagem/importação;
  cliques concorrentes; fila não selecionada e novas entradas preservadas;
  pacote salvo intacto; pronto/publicado/erro com vídeo intactos; uma reserva.
- Texto: medidas com `por`, `x`, `×` e decimais; preço antes/depois da medida;
  promoção, moeda e parcelamento; fala completa com cenas e CTA válidos.
- No aparelho: snapshot antes, instalação por atualização, testes isolados,
  acessibilidade realmente vinculada e uma recuperação pela ação normal do app.

Comandos e resultados desta revisão ficam em [testes](testes.md). Não execute
indiscriminadamente a suíte Android no banco de uso: existem classes legadas que
limpam tabelas. Uma geração real concluída não comprova publicação.

## Documentação e notas

A fonte mantida é o repositório: `README.md`, `WORKFLOW.md`, `ARQUITETURA.md`,
`PROMPT_CONTINUACAO.md`, `LICENSE` e `docs/*.md`. O script abaixo copia esses
arquivos para uma subpasta `Loopa` de um cofre já existente, com índice Obsidian e
manifesto SHA-256. Não apaga notas externas; detecta edição manual nas cópias e
interrompe antes de sobrescrevê-la.

```bash
python3 scripts/sincronizar_notas.py --destino /caminho/do/cofre
python3 scripts/sincronizar_notas.py --destino /caminho/do/cofre --verificar
```

A sincronização é local e explícita. Não agenda uploads nem sincroniza contas em
nuvem. Consulte o índice `Loopa.md` no cofre para abrir a cópia correspondente.

## Resultado observado no celular

A ação normal de início colocou as tentativas elegíveis na fila. O pedido 452
passou a PRONTO com fala contendo `75 por 150 cm`. O MP4 foi medido por `ffprobe`:
1080×1920, 11,766667 segundos, com áudio. A fila avançou sozinha para o pedido
461. Os testes isolados passaram e os snapshots antes/depois dos testes
preservaram produtos, postagens e configuração. Os vídeos da recuperação real
seguem para conferência; não se confundem com uma validação de publicação.
Falhas externas e respostas inválidas continuam possíveis, com motivo registrado.
