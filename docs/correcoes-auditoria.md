# Correções da auditoria de 20/11/2026

Registro das correções aplicadas depois da auditoria completa. Cada onda tem
teste, evidência no aparelho e commit próprio. O HEAD de referência da auditoria
é `8e30cb6`.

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
