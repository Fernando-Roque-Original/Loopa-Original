# 16 - Melhorias do Reddit e GitHub (Legendas Karaoke, Voz Neural e Modo Zero Créditos)

↩ [[00 - Início]]

Pesquisa aprofundada realizada no GitHub e nas comunidades **`r/TikTokshop`**, **`r/VideoEditing`** e **`r/Tiktokhelp`**, com todas as melhorias já integradas ao código da fábrica.

---

## 🏆 Repositórios e Threads que inspiraram as novas funções

| Fonte (GitHub / Reddit) | Técnica Descoberta | Onde foi implementada no seu projeto |
|---|---|---|
| `philippprimisser-max/whisper-word-captions` & `nicolaigaina/ai-video-captions` | **Legendas Dinâmicas `.ASS` (Estilo Hormozi / Karaoke):** legendas em blocos curtos de 2 a 3 palavras em amarelo vibrante (`&H0000FFFF`) com borda preta e efeito *pop-in* (`\fscx112\fscy112`), queimadas via FFmpeg sem marca d'água. | [`fabrica/locucao.py`](../fabrica/locucao.py) (`gerar_ass_de_cenas`) + [`fabrica/edicao.py`](../fabrica/edicao.py) (`subtitles=legendas.ass`) |
| `MatteoFasulo/Whisper-TikTok` & `rany2/edge-tts` | **Locução Neural Brasileira Gratuita (`pt-BR-FranciscaNeural`):** voz ultra-realista da Microsoft sem precisar de chave paga, acelerada em `+12%` para manter energia alta. | [`fabrica/locucao.py`](../fabrica/locucao.py) (`gerar_voz`) |
| `r/TikTokshop` (*"The Slideshow / Ken Burns Exploit"*) | **Modo Zero Créditos (`--zero-creditos`):** vídeos criados direto da foto real do produto com movimento de câmera *Ken Burns* (`zoompan`) + locução neural + legendas Karaoke `.ASS`. Custo **R$ 0,00 e 0 créditos do Flow**, gerados em ~8 segundos no PC! | [`fabrica/edicao.py`](../fabrica/edicao.py) (`clipe_foto_narrado`) + `4_video_zero_creditos.bat` |
| `r/TikTokshop` (*5 Agency Hook Formulas*) | **As 5 Fórmulas Psicológicas de Gancho (< 12 palavras):** Lacuna de Curiosidade, Quebra de Padrão, Opinião Impopular, Desafio Direto e Atalho Inteligente (*Result-First*). | [`fabrica/roteiro.py`](../fabrica/roteiro.py) (`PROMPT`) |
| `r/VideoEditing` (*FFmpeg Retention & Anti-Duplicate*) | **Limpeza de Metadados + Realce de Cor:** remoção de metadados brutos (`-map_metadata -1`) e leve ganho de saturação/contraste (`eq=saturation=1.04:contrast=1.02`) em todo vídeo final. | [`fabrica/edicao.py`](../fabrica/edicao.py) (`montar`) |

---

## 🎙️ Como usar o novo Modo Zero Créditos (`--zero-creditos`)

Quando seus créditos mensais do Google Flow acabarem (ou quando você quiser gerar dezenas de vídeos em poucos minutos para crescer a conta de 0 a 1.000 seguidores sem gastar nada):

1. Pelo **Painel Studio Web (`ABRIR_PAINEL.bat`)**:
   - Clique no botão **`🎙️ Gerar Vídeo Zero Créditos (Voz Neural + Karaoke)`**.
2. Ou dê dois cliques em **`4_video_zero_creditos.bat`** (ou rode `python fabrica.py --zero-creditos --loop`).

**O que acontece automaticamente:**
- O Gemini cria o roteiro em Loop Perfeito (ou usando as 5 fórmulas de gancho do `r/TikTokshop`).
- O `edge-tts` grava a locução em português brasileiro com ritmo dinâmico (`+12%`).
- O FFmpeg aplica zoom progressivo *Ken Burns* sobre a foto real do produto, queima as legendas amarelas palavra por bloco (`.ASS`), adiciona o gancho no topo e entrega o `video_final.mp4` pronto em segundos!

> 💡 **Bônus automático no Modo Flow:** se algum clipe que você baixar do Flow ou de outra ferramenta vier **mudo (sem áudio)**, o `edicao.normalizar()` agora detecta isso sozinho e injeta a locução neural em português daquela cena automaticamente!
