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
