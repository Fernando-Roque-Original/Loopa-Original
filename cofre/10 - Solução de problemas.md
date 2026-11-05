# 10 - Solução de problemas

↩ [[00 - Início]]

| Problema | Causa provável | Solução |
|---|---|---|
| `FFmpeg não encontrado no PATH` | FFmpeg não instalado | `winget install Gyan.FFmpeg` e abra um terminal novo |
| `preencha GEMINI_API_KEY` | `.env` vazio | Coloque a chave do aistudio.google.com |
| `Foto não encontrada` | Caminho errado na coluna `foto` | Use `fotos/nome.jpg` (relativo à pasta do projeto) |
| `Nenhum produto com status 'novo'` | Status diferente | Coloque `novo` (ou deixe vazio) na coluna `status` |
| `Veo não devolveu vídeo (filtro de segurança?)` | O prompt ou a foto acionou o filtro | Tire pessoas reais, marcas e alegações do prompt; tente outra foto |
| Erro 429 / quota | Limite da API grátis ou do Veo | Espere alguns minutos ou reduza a quantidade |
| Erro 403 no Veo | Faturamento não ativado | Ative o faturamento ou use o [[04 - Modo Flow (grátis)]] |
| `--montar` diz "aguardando clipes" | Clipes fora da pasta | Salve dentro de `COLOQUE_OS_CLIPES_AQUI` |
| Cenas na ordem errada | Nomes sem número | Renomeie para `1.mp4`, `2.mp4`... |
| Faixas pretas no vídeo | Clipe gerado na horizontal | Gere em **9:16** no Flow |
| Texto cortado ou estranho | Gancho muito longo | Edite o `gancho_tela` / `cta_tela` no `roteiro.json`, apague o `video_final.mp4` e rode `--montar` de novo |
| Acentos estranhos ao abrir o CSV | Codificação | Abra pelo Excel (o arquivo é UTF-8 com BOM) |
| `Shopee API: ...` | Credenciais ou assinatura | Confira o AppID e o Secret; sem eles, o link original é usado |

## Refazer um vídeo
- **Só a edição (textos):** apague o `video_final.mp4`, edite o `roteiro.json` se quiser e rode `2_montar_videos.bat`
- **Um clipe:** no Flow, substitua o arquivo em `COLOQUE_OS_CLIPES_AQUI`; no modo API, apague o `clipe_N.mp4`. Depois, rode de novo
- **Tudo do zero:** apague a pasta do vídeo e coloque o produto como `novo`

## Testar sem gastar
```
rodar.bat --teste            # modo API simulado
rodar.bat --flow --teste     # modo Flow simulado (cria clipes falsos)
rodar.bat --montar
```
