# 05 - Modo API Veo (pago)

↩ [[00 - Início]]

Tudo automático: roteiro, clipes (Veo 3.1 pela Gemini API) e edição. Ideal quando já houver comissão para pagar a API.

## Requisitos
- `GEMINI_API_KEY` com **faturamento ativo** no Google Cloud
- Ajustar `MODELO_VIDEO` e `RESOLUCAO` no `.env`

## Comandos
```
rodar.bat                     # mostra o custo estimado e pede confirmação
rodar.bat -y                  # sem confirmação (usado pelo agendador)
rodar.bat --variacoes 3       # 3 vídeos por produto
rodar.bat --limite 1          # só 1 produto
rodar.bat --refazer-erros     # tenta de novo os que deram erro
```

## Saída
`saida/AAAA-MM-DD/<produto>-vN/`:
- `video_final.mp4`, `legenda.txt`, `POSTAR.txt`
- `roteiro.json`, `clipe_1.mp4`, `clipe_2.mp4` (material bruto)

## Segurança de custo
- **`MAX_VIDEOS_POR_EXECUCAO`** limita quantos vídeos são gerados por execução
- Mostra a estimativa em US\$ e R\$ antes de começar
- **Retomada:** se der erro, o roteiro e os clipes já gerados são reaproveitados na próxima execução do mesmo dia (você não paga de novo)

## Modelos e preços aproximados (por segundo de vídeo)
| Modelo | 720p | 1080p | Clipe de 8s |
|---|---|---|---|
| Veo 3.1 Lite | ~US\$ 0,05 | ~US\$ 0,08 | ~US\$ 0,40–0,64 |
| `veo-3.1-fast-generate-preview` | ~US\$ 0,10 | ~US\$ 0,12 | ~US\$ 0,80–0,96 |
| `veo-3.1-generate-preview` | ~US\$ 0,40 | ~US\$ 0,40 | ~US\$ 3,20 |

> [!note]
> Clipes bloqueados pelo filtro de segurança também podem ser cobrados. Prompts com pessoas reais, marcas ou alegações de saúde aumentam o risco de bloqueio.

## Agendar todo dia
```powershell
.\agendar_tarefa.ps1 -Hora "06:00"
```
Gera os produtos `novo` até o limite e avisa no Telegram (se configurado).

Próximo: [[06 - Como postar (TikTok e Shopee)]]
