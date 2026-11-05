# 04 - Modo Flow (grátis) e Geração Local na Central

↩ [[00 - Início]] | 📖 Veja o guia detalhado: [[21 - Tutorial Completo (Quem Gera o Video e Passo a Passo Google Flow)]]

Usa os **créditos do Google Flow (`labs.google/flow`)** e a **API do Gemini grátis (`gemini-3.6-flash`)** para os roteiros — ou o motor local **FFmpeg + OpenMontage** direto na Central sem gastar nenhum crédito. Custo extra: **R$ 0**.

## Novo Modo Simplificado (Pela Central Web `http://127.0.0.1:8765`)
Agora você não precisa mais mover pastas manualmente! Pela Central Web você tem dois caminhos:
1. **Sem sair da Central (`⚡ Gerar Vídeo Completo Aqui na Central`):** O próprio PC gera o vídeo 9:16 com **3 cortes dinâmicos de câmera (OpenMontage)** em cima da foto real do produto + **Voz Humana em Português** + **Legendas Karaokê `.ASS`** em 15 segundos.
2. **Com Google Flow 1-Clique (`🎬 Preparar Pacote Google Flow`):**
   - Clique em **`📋 1. Copiar Prompt + Abrir Janela Flow Lateral`** no card do produto;
   - No site `labs.google/flow`, crie um projeto no modo **Frames to Video**, suba a `foto_produto.jpg`, escolha proporção **9:16** e modelo **Veo 3.1 - Fast**, cole o prompt (`Ctrl+V`) e clique em **Download**;
   - Volte na Central e clique em **`📥 2A. Puxar Download do Flow & Montar`** — a Central pega o `.mp4` automaticamente da sua pasta `Downloads` do Windows e monta o vídeo final com Voz Humana PT-BR + Legendas!

## Passo a passo clássico (Pelos arquivos `.bat`)
1. **Preencha a planilha** ([[03 - Planilha de produtos]]) com status `novo` e foto.
2. Duplo clique em **`1_gerar_prompts_flow.bat`** (ou `rodar.bat --flow --variacoes 2`).
   Para cada vídeo, ele cria a pasta `saida/flow/<produto>-vN/` com:
   - `PROMPTS_FLOW.txt`: instruções + um prompt por cena
   - `foto_produto.jpg`: a foto para enviar ao Flow
   - `COLOQUE_OS_CLIPES_AQUI/`: onde você salva os clipes
   - `roteiro.json` e `produto.json`: dados usados na montagem
3. **No Google Flow** (https://labs.google/flow):
   - Novo projeto, no modo que aceita **imagem de referência** ("Frames to Video" / "Ingredients to Video")
   - Envie a `foto_produto.jpg`
   - Proporção **9:16**, modelo **Veo 3.1 Fast** (ou **Lite** para economizar), 1 resultado
   - Cole o prompt da **cena 1** e gere. **Confira se o produto ficou igual à foto.**
   - Baixe e salve em `COLOQUE_OS_CLIPES_AQUI` como `1.mp4`; repita para as cenas seguintes (`2.mp4`...)
4. Duplo clique em **`2_montar_videos.bat`**: cria o `video_final.mp4`, a `legenda.txt` e o `POSTAR.txt`.
5. Poste ou agende: [[06 - Como postar (TikTok e Shopee)]]

## Regras da montagem (`--montar`)
- Processa toda pasta em `saida/flow/` que tem `roteiro.json`, ainda não tem `video_final.mp4` e já tem pelo menos 1 clipe
- **Ordem dos clipes:** se todos os nomes começam com número (`1.mp4`, `2 cena.mp4`), usa o número; se não, usa a hora do download
- Aceita `.mp4`, `.mov`, `.webm` e `.mkv`. Se o clipe vier horizontal, coloca faixas pretas para caber no 9:16 (o ideal é gerar já em 9:16)
- Se faltar cena, monta com o que tiver e avisa
- Quando todas as variações de um produto estão montadas, o status passa de `aguardando_flow` para `pronto`

## Quanto rende
| Modelo no Flow | Créditos por clipe | Clipes/mês (1.000 créditos) | Vídeos de 16s | Vídeos de 8s |
|---|---|---|---|---|
| Veo 3.1 Quality | ~100 | ~10 | ~5 | ~10 |
| Veo 3.1 Fast | ~20 | ~50 | ~25 | ~50 |
| Veo 3.1 Lite | ~10 | ~100 | ~50 | ~100 |

> [!tip] Para render mais
> - `CLIPES_POR_VIDEO=1` no `.env` gera vídeos de 8s e dobra a quantidade (vídeos curtos também vendem)
> - Use a **cota diária de vídeo do app Gemini** com os mesmos prompts
> - Gere no **Lite** para testar produtos e no **Fast** só para os que já venderam

> [!warning] Não automatize o Flow com robôs
> O Flow não tem API. Robôs que clicam na página violam os termos do Google e podem bloquear a **conta Google inteira** (Gmail, Drive...).

## Rotina semanal sugerida (cerca de 1h)
| Dia | Tarefa |
|---|---|
| Domingo | Escolher 7 produtos, rodar `1_gerar_prompts_flow.bat`, gerar os clipes, rodar `2_montar_videos.bat` e agendar a semana no TikTok Studio |
| Diário (5 min) | Marcar o produto nos posts do dia (se o agendador não permitir) e postar na Shopee Vídeo |
| Sábado | Olhar as vendas e marcar os vencedores para novas variações |

Próximo: [[05 - Modo API Veo (pago)]]
