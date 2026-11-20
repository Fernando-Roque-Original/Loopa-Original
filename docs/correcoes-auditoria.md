# Correções da auditoria de 20/11/2026

Registro das correções aplicadas depois da auditoria completa. Cada onda tem
teste, evidência no aparelho e commit próprio. O HEAD de referência da auditoria
é `8e30cb6`.

> Revisão posterior: algumas conclusões abaixo descrevem as ondas originais e
> foram contestadas. A reconciliação de anúncios gerava conflitos de índices;
> agora a cópia é cancelada, preservando a postagem original. A Activity não
> aceita mais o gatilho externo de teste, inclusive via ADB; o botão interno
> continua disponível. A retomada por desbloqueio usa registro dinâmico no
> serviço de acessibilidade e uma tentativa periódica, sujeita às condições do
> Android; ainda precisa de homologação no aparelho. O limite é verificado ao
> disparar a macro e ao distribuir a grade. O teste de galeria usa pasta própria
> e o teste de cancelamento usa banco em memória; este último já não exercita a
> integração completa da lixeira. Os resultados históricos abaixo não devem ser
> interpretados como validação dessas mudanças posteriores.

Resumo dos problemas: 23 no total (1 crítica, 8 altas, 10 médias, 4 baixas).
A ordem abaixo é a ordem de correção combinada.

---

## Onda 1 — Prévia do vídeo na conferência

### Defeito

A prévia em `2. Vídeo Vertical UGC (9:16)` aparecia preta e cortada, mesmo com o
MP4 íntegro na galeria.

**Causa:** o `VideoView` recebia `MATCH_PARENT` de largura e `dp(280)` fixos de
altura. Num vídeo 9:16 o pacote de mídia aplica ajuste automático e centraliza o
conteúdo num `Surface` de 9:16 — 898x1597 px — dentro de uma janela de apenas
898x770 px. O operador via só uma faixa preta.

**Agravante:** o `MediaController` da plataforma reescreve o `LayoutParams` para
`WRAP_CONTENT` durante `onPrepared`, encolhendo ainda mais a janela.

### Correção

`ConferenciaActivity` media o arquivo com `MediaMetadataRetriever`/`MediaExtractor`
e dimensionava o contentor pela proporção real do vídeo, dentro de um
`FrameLayout` de moldura fixa que o `MediaController` não consegue encolher.

- `PreviaVideo.proporcao()` — proporção largura/altura, com 9:16 como padrão
  quando o arquivo não tem metadados (evita divisão por zero).
- `PreviaVideo.moldura()` — calcula o tamanho exato do contentor, limitando a
  altura a 62% da tela para os botões de decisão continuarem visíveis.
- `VideoView` preenche a moldura com `VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING`,
  como o próprio app da Shopee exibe vídeo vertical.
- `setOnErrorListener` devolve `true` e mostra a mensagem do app em vez do
  diálogo "Não é possível reproduzir o vídeo" do Android.
- Botão **Abrir no player do sistema** como saída alternativa.
- O card agora mostra resolução, duração e presença de áudio medidos do arquivo.

A geometria mora em `PreviaVideo`, fora da Activity, porque a classe base `Tela`
resolve cores num bloco estático: qualquer teste JVM que carregasse a Activity
falhava com `ExceptionInInitializerError` antes de medir a proporção.

### Evidência no aparelho

Item 106 (`FAB-106.mp4`, 1080x1920, 10,6 s), Redmi Note 8 / Android 13.

| Medida | Antes | Depois |
| --- | --- | --- |
| Janela do `VideoView` | 433x770 px | 788x1401 px |
| Área visível | 333.410 px | 1.103.988 px (3,3x) |
| Pixels pretos | 99,69% | 0,01% |
| Cores distintas | 5 | 165.649 |

`uiautomator dump` confirmou o nó `VideoView` em `[88,182][876,1583]`; a medição
saiu do recorte exato desses limites em `screencap -p`. Artefatos em
`saida/auditoria/`.

### Testes

`PreviaVideoTest` (6 casos) trava o cálculo: 9:16, horizontal, quadrado,
metadados degenerados, moldura na tela real do Redmi Note 8 e ausência de limite
de altura. Suíte JVM em 76 testes, sem falhas; `assembleDebug` concluído.

---

## Onda 2 — Publicação, fila e estados terminais

Três defeitos da mesma família: a postagem ficava presa ou registrava o oposto do
que o operador decidiu.

### [BUG-01] CRÍTICO — modo automático prendia a postagem em `EXECUTANDO`

**Causa:** `Publicacao.resolver` chama `registrarPublicacao`, mas a consulta
exigia `estado IN ('CONFERIR_PUBLICACAO','APROVADO','AGENDADO')`. A reserva tinha
acabado de mover o item para `EXECUTANDO`, que não estava na lista. A consulta
atualizava **zero linhas e retornava 0 sem lançar erro**.

**Impacto:** com `confirmacaoManual = false` (estado em `operacao.xml`
verificado no aparelho), nenhuma publicação bem-sucedida chegava a `PUBLICADO`:
o item desaparecia do resumo da agenda, não contava no limite diário de 15 e o
botão da lixeira ficava permanentemente desabilitado. Saía do limbo só com uma
operação manual.

**Correção:** `EXECUTANDO` entrou na lista de estados de origem. Além disso,
`resolver` agora verifica o retorno e, se a linha não fechar, devolve o item para
`CONFERIR_PUBLICACAO` com um `FabricaLog.w` — uma falha silenciosa de zero linhas
não pode mais passar despercebida.

### [BUG-02] ALTO — "Ainda não postei" marcava como PUBLICADO

**Causa:** o botão negativo da confirmação chamava
`registrarPublicacao(id, false, ...)`, que grava `estado = 'PUBLICADO'` e
`publicadaEm`. O parâmetro `observado = false` só alimentava
`publicacaoObservada`.

**Impacto:** a negativa explícita do operador consumia horário da grade e
inflava a contagem diária — o oposto do pretendido.

**Correção:** nova consulta `marcarAindaNaoPostei`, que mantém
`CONFERIR_PUBLICACAO`, zera `publicacaoObservada` e grava o motivo. A tela passou
a checar o retorno e avisar quando a postagem mudou de estado.

### [BUG-03] ALTO — regenerar depois de descartar devolvia item morto

**Causa:** `db.receber` só ressuscitava `CANCELADO` e `ERRO`. O índice único de
`origem` fazia `receber()` devolver o **mesmo item `DESCARTADO`**.

**Impacto:** em "Reprovar → Descartar o vídeo e o anúncio", a tela dizia
"Gerando novo vídeo para o anúncio..." e nada era produzido. O `#112` no banco
real está exatamente em `CANCELADO`.

**Correção:** `receberNovamente` cobre `CANCELADO`, `DESCARTADO`, `PUBLICADO` e
`ERRO`, limpando também `publicadaEm`. `db.receber` passou a chamá-la para todo
estado terminal, e não mais num encadeamento de `if`. Item em andamento
(`PREPARANDO`) continua preservado, para um compartilhamento repetido não
reiniciar a produção em curso.

### Testes

`FilaPublicacaoDeviceTest` (6 casos, banco em memória, sem tocar no banco real):
fechamento automático a partir de `EXECUTANDO`, reserva a partir de
`CONFERIR_PUBLICACAO`, negativa que não publica, reset dos quatro estados
terminais, regeneração após descarte e preservação de item em andamento.
`PublicarAgoraDeviceTest`, `RemoverFilaDeviceTest` e `FlowAutoStoreDeviceTest`
continuam passando (6 testes). Suíte JVM com 76 testes, sem falhas.

O banco real do aparelho permaneceu intacto durante toda a verificação.

---

## Onda 3 — Espera de desbloqueio, limite diário e horário perdido

### [BUG-08] ALTO — `AGUARDA_DESBLOQUEIO` prendia a postagem para sempre

**Causa:** quando o alarme disparava com a tela bloqueada, `AgendaReceiver` movia
o item para `AGUARDA_DESBLOQUEIO`. Mas `proximo()` só consulta `AGENDADO` e
**nenhuma consulta de retomada mencionava esse estado**. O `#105` no banco real
está preso exatamente nessa família de estado.

**Impacto:** o horário passava, o item saía de `proximo()`, o alarme era
cancelado por não haver próximo, e não restava nenhum disparo para reavaliar a
fila. A postagem só voltaria num reinício — sem aviso na tela.

**Correção:** `aguardandoDesbloqueio()` e `retomarAguardaDesbloqueio()` devolvem o
item para `AGENDADO` **preservando o horário original**. A retomada roda em três
pontos: ao disparar o alarme com o aparelho desbloqueado, no boot, e num novo
`DesbloqueioReceiver` para `ACTION_USER_PRESENT` — este último é essencial,
porque se o item preso era o único da grade não existe mais nenhum alarme para
reavaliar a fila. O núcleo recebe um `FabricaDao`, o que o tornou verificável
contra banco isolado.

### [BUG-17] MÉDIO — limite diário burlado por publicações imediatas

**Causa:** a grade tem 15 horários (`Agenda.LIMITE_DIARIO`), mas "Publicar
Imediatamente" executa fora dela e não consumia horário nenhum.

**Impacto:** era possível publicar 15 pela grade mais um número ilimitado de
imediatas no mesmo dia — exatamente o limite que o README anuncia.

**Correção:** `publicadosNoIntervalo` conta as publicações concluídas no dia e
`distribuir` desconta esse total da grade de hoje. Dias futuros continuam usando
a grade cheia.

### [BUG-11] MÉDIO — horário duplicado e galeria oculta após interrupção

**Causa e correção, em três partes:**

1. O ramo `APROVADO/AGENDADO` de `reservar` não limpava `horario`. O item
   seguia contando em `horariosOcupados()` e `planejadosNoIntervalo()`, gastando
   duas vezes o mesmo horário. Agora `Publicacao.executar` chama `limparHorario`
   quando a publicação é imediata aprovada na conferência.
2. Falha antes de a macro sair devolvia o item para `APROVADO`, preservando
   `aprovadaEm`: ele voltava para a grade como se já tivesse sido aprovado,
   pulando a conferência humana. Agora `devolverParaConferencia` leva a `PRONTO`
   e zera `aprovadaEm` e `horario`.
3. `isolarParaPostagem` marca as outras mídias do álbum como `IS_PENDING=1`. Se
   o processo morresse no meio, esses vídeos ficavam **invisíveis na galeria para
   sempre**: `restaurarTodos` só era chamado no fim da publicação. Agora também
   roda no boot e em `onServiceConnected`.

`aprovarEIniciarPublicacao` passou a aceitar `PRONTO` **e** `AGENDADO`, para a
publicação imediata funcionar também quando o item já tinha horário.

### Testes

`AgendaRecuperacaoDeviceTest` (6 casos, banco em memória): retomada da espera de
desbloqueio preservando horário, vizinhos não afetados, contagem do limite
diário, limpeza do horário na publicação imediata, devolução sem aprovação e as
pré-condições de `aprovarEIniciarPublicacao`.

Suíte segura completa: **20 testes instrumentados, sem falhas**. Suíte JVM com
76 testes. O banco real permaneceu intacto.

---

## Onda 4 — Compartilhamento, extração, validação e Flow

### [BUG-10] ALTO — `shope.ee` (encurtador oficial) era rejeitado

**Causa:** `LinkShopee.anuncio` aceitava `shopee.ee` (dois "e") e `shp.ee`, mas
não `shope.ee` — o encurtador que a Shopee Brasil mais usa.

**Impacto:** o app descartava o link como "Origem Shopee nula" e nada entrava na
fila. É o caminho feliz do produto falhando em silêncio.

**Correção:** os domínios curtos foram reunidos em `DOMINIOS_CURTOS` com
comparação por host exato ou sufixo `.dominio`, o que também **rejeita**
`shope.ee.exemplo.net` e `falsoshope.ee`.

### [BUG-09] MÉDIO — mesmo anúncio criava dois produtos

**Causa:** o índice único `(lojaId, itemId)` já existia na entidade, mas nenhuma
consulta o usava. Dois links do **mesmo anúncio** (encurtador, universal link,
parâmetro de afiliado) geram `origem` distintas.

**Impacto:** dois produtos, dois vídeos e duas publicações do mesmo anúncio.

**Correção:** `produtoPeloPar` consulta o par canônico durante a extração; ao
encontrar um produto já existente, a postagem é reapontada para ele
(`apontarPostagemParaProduto`) e o log registra o reaproveitamento.

### [BUG-15] MÉDIO — dimensão de produto recusada como preço

**Causa:** o ramo `\b\d{1,5}\s*[x×]\s*\d` da regex de preço existia para pegar
"3x de 10 reais", mas casava **medida de produto**: "Tapete 60x40",
"Caixa 30x20x15".

**Impacto:** títulos reais da Shopee com medidas faziam a legenda ser recusada
com "Roteiro ou legenda contém menção a preço", e a produção ia para ERRO por um
motivo falso.

**Correção:** o `x` de parcelamento agora exige contexto explícito (`3x de`,
`3x sem juros`, `3x R$`, `em 3x`). Dimensão isolada deixou de casar, e os casos
de preço real continuam bloqueados.

### [BUG-16] ALTO — compartilhar dois anúncios perdia o primeiro

**Causa:** a fila eram dois campos únicos, `pending_url` e `pending_title`.
Compartilhar A e depois B antes de o painel consumir **substituía** A.

**Impacto:** a primeira ação do operador desaparecia sem aviso.

**Correção:** `FilaCompartilhamento`, fila FIFO em uma string com separadores que
não ocorrem em URLs ou títulos. Limite de 20 descartando os mais antigos;
`devolver` recoloca na frente em caso de falha; os campos antigos são limpos na
gravação para uma instalação atualizada não consumir um pendente obsoleto.
Produtor (`ShopeeShareReceiverActivity`, `TesteAutomatico`) e consumidor
(`PainelActivity`) passaram a usar a mesma API.

### [BUG-19] MÉDIO — busca de projeto no Flow podia criar projeto duplicado

**Causa:** `procurarNaLista` parava quando a lista de nomes **visíveis** repetia
o ciclo anterior. Numa lista com carregamento tardio o conjunto visível pode
ficar idêntico por um ciclo enquanto o conteúdo abaixo ainda não renderizou.

**Impacto:** a busca desistia, `projeto()` criava um projeto novo e a mesma cena
ganhava **projeto duplicado** — o próprio código já declara a intenção de nunca
duplicar.

**Correção:** a parada agora exige simultaneamente ausência de progresso no
conteúdo e ausência de rolagem aceita, com tolerância de 3 ciclos e log.

### [BUG-20] MÉDIO — vídeo em gravação podia ser associado à cena errada

**Causa:** `FlowDownloads.listar` consultava sem `QUERY_ARG_MATCH_PENDING`. O
MediaProvider filtra `is_pending = 1` **antes** da cláusula SQL, então a linha
ainda em gravação não entrava na baseline `videosAntesDownload`.

**Impacto:** ao terminar, ela surgia como "único arquivo novo do Flow" e podia
ser associada à cena errada.

**Correção:** a consulta passou a incluir pendentes explicitamente, o mesmo
cuidado que `GaleriaHelper.argumentos` já documenta.

### Testes

`LinksEPrecosTest` (7 casos JVM): `shope.ee` aceito, domínios curtos antigos,
domínios falsos e HTTP recusados, dimensões de produto aceitas (2D e 3D) e seis
formas de preço real ainda bloqueadas.

`FilaCompartilhamentoDeviceTest` (6 casos): FIFO preservando o primeiro share,
limite de 20, título com separador sem corromper a fila, `devolver` na frente,
índice único do par `(lojaId, itemId)` e reapontamento da postagem.

A suíte gravava na `shared_prefs/share_queue.xml` real porque sobrescrever
`filesDir` não isola `getSharedPreferences`. Uma execução deixou dois links de
teste na fila do usuário; o resíduo foi removido e o teste passou a desviar
`getSharedPreferences` e a limpar no `@After`.

Suíte JVM: **84 testes**. Suíte segura instrumentada: **27 testes**, sem falhas.

---

## Onda 5 — Segurança, calibrador, interface e scripts

### [BUG-13] ALTO — componentes exportados permitiam disparar automação real

**Causa e correção, em três partes:**

1. `ShopeeShareReceiver` ficava `exported="true"` com o mesmo
   `ACTION_SEND text/plain` da `ShopeeShareReceiverActivity` e só registrava log
   — nunca entrava na fila. Dois alvos idênticos faziam o seletor do Android
   mostrar **duas entradas** "Fábrica Shopee Autônoma". Arquivo removido;
   confirmado que resta um único alvo (`pm query-activities`).
2. `PainelActivity` é exportado e aceitava `iniciar_teste_completo`. Qualquer
   app instalado podia iniciar uma execução real da macro da Shopee com um
   `startActivity`. O gatilho agora exige `BuildConfig.DEBUG` **e** chamador
   confiável (`com.android.shell` ou o próprio pacote). `buildConfig = true`
   foi declarado em `build.gradle.kts`, que não gerava `BuildConfig`.
3. `CalibracaoRemotaReceiver` já estava protegido por
   `android.permission.DUMP` e continua como está.

### [BUG-14] ALTO — calibrador derrubava o app em vez de avisar

**Causa:** `onStartCommand` lançava uma corrotina e chamava `stopSelf()` dentro
dela. `stopSelf()` **não cancela** uma corrotina já lançada: `passos` ficava
vazio, `indice` = 0 e `passos[indice]` estourava
`IndexOutOfBoundsException` — o calibrador caía em vez de dizer que a macro não
tem passos. Com a lista vazia, `lastIndex` é `-1` e `coerceIn(0, -1)` também não
protegia.

**Correção:** um `Job` guardado no campo, com guarda de reentrada e `cancel()` no
`onDestroy`; helper `indiceValido()` aplicado em todos os quatro pontos que
indexam `passos` (`nomeBoxAtual`, `selecionar`, `escolherTipo`,
`salvarBoxCalibrado`, `gravarPasso`), com aviso ao operador em vez de exceção.

### [BUG-18] ALTO — "Abrir vídeo e anúncio" anulava o portão de aprovação

**Causa:** o botão aparecia para `item.videoUri != null && estado != PUBLICADO`,
o que inclui `PRONTO`. Ele envia o vídeo direto à Shopee por `ACTION_SEND`,
permitindo publicar sem passar pela conferência.

**Impacto:** o portão de aprovação humana — decisão central do projeto — podia
ser contornado em dois toques no painel.

**Correção:** o botão ficou restrito a `APROVADO`, `AGENDADO` e
`CONFERIR_PUBLICACAO`, os estados que já têm decisão humana registrada.

### [BUG-21] MÉDIO — defeitos de interface e ciclo de vida

| Defeito | Causa | Correção |
| --- | --- | --- |
| Tickers empilhados no setup | `onResume` criava um `Runnable` novo a cada entrada e cada um se reagendava enquanto `reavaliar` fosse true | `Runnable` único em campo, sempre removido antes de repostar |
| `MONTANDO_FLOW` invisível no painel | o painel só tratava `AGUARDANDO_FLOW` | o estado ganhou botão próprio de acompanhamento |
| ID de notificação colidindo | `ResumoAgenda.ID_NOTIFICACAO = 8300` é o primeiro id de `ProducaoWorker` (`8300 + id % 900`) | resumo movido para 8100 |
| Fotos de base não apagadas na lixeira | `FotosBase.limpar` só era chamada no descarte da conferência | a lixeira também limpa, com log em caso de falha |

### [BUG-23] BAIXO — resíduo versionado e script que mentia

- `PainelActivity.kt.bak` era uma cópia antiga de 19/11 versionada no
  repositório. Removida.
- `ativar_acessibilidade.sh` usava `grep -q 'label=Fábrica Shopee Autônoma'`.
  O `dumpsys` lista o serviço **ao mesmo tempo** em `Enabled services` e em
  `Crashed services`, então o script anunciava "serviço já ativo e vinculado"
  com o serviço **morto** — foi exatamente o estado observado no aparelho
  durante a auditoria. Agora exige habilitado **e** sem crash, avisa quando
  detecta crash e usa a mesma checagem na verificação final.

Verificado no aparelho: com o serviço em crash o script passou a reportar
"serviço habilitado mas em estado de crash"; após a reconexão real
(`Crashed services:{}`) passou a reportar "já ativo e vinculado".

### Testes

Suíte JVM: **84 testes**, sem falhas. Suíte segura instrumentada: **27 testes**,
sem falhas. Painel abre sem crash e `pm query-activities` confirma um único alvo
de compartilhamento.
