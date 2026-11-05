# 09 - Arquitetura do código

↩ [[00 - Início]]

## Estrutura de pastas
```
FabricaAfiliados/
├── fabrica.py               # programa principal (CLI)
├── painel.py                # Servidor Web do Studio (http://127.0.0.1:8765 e /celular)
├── automatico.py            # Piloto Automático Completo (Mineração + Geração + Postagem)
├── minerar.py               # Minerador de Produtos (URL, Radar Virais, Shopee API, IA)
├── publicar.py              # Guardião de Postagem e Escudo Anti-Ban
├── fabrica/
│   ├── agentes_virais.py    # Esquadrão 8 repositórios (Last30Days, TikTok-Trends, ViralMint, OpenMontage...)
│   ├── analisador.py        # Análise de produto via Gemini
│   ├── config.py            # lê o .env -> Config
│   ├── edicao.py            # FFmpeg: normalizar, juntar, textos, OpenMontage multi-corte
│   ├── flow_api_anything.py # Ponte Google Flow (Playwright, API-Anything, Reverse-API-Engineer, ffprobe)
│   ├── hypit_cloner.py      # Clonador de Vídeos Bombásticos SVML + Rosto Humano UGC (hypit-ai/hypit)
│   ├── locucao.py           # Locução Humana V2 (Thalita, Aoede Gemini 3.8, VoiceStudio) + Legendas .ASS
│   ├── notificar.py         # Telegram
│   ├── planilha.py          # lê/salva produtos.csv
│   ├── publicador.py        # Escudo Anti-Ban, TikTok Studio PC, Shopee PC, Verificador Duplo
│   ├── radar_virais.py      # Radar sem link (Scrapling, TheDailyVirals, Bright Data, Apify)
│   ├── roteiro.py           # Gemini: roteiro estruturado (Pydantic, Loop 8s, 5 ganchos Reddit)
│   ├── shopee.py            # Open API Shopee Afiliados (link curto)
│   ├── verificador.py       # Score de Fidelidade Visual Anti-Ban (quadros vs foto original)
│   ├── video.py             # Veo via API (modo pago)
│   └── whatsapp.py          # WhatsApp Direto, Portal Celular Wi-Fi e Pasta Sync
├── web/
│   └── index.html           # Interface Studio Web (DesignKit + Taste-Skill + QoL + Player 9:16)
├── produtos.csv             # fila de produtos e status
├── fotos/                   # fotos dos produtos
├── saida/                   # vídeos gerados (flow/ e AAAA-MM-DD/) [ignorado no Git]
├── cofre/                   # documentação completa para Obsidian
├── .env / .env.example      # configurações e credenciais locais [*.env ignorado no Git]
├── *.bat                    # atalhos de execução de 1 clique no Windows
└── agendar_tarefa.ps1       # Agendador de Tarefas do Windows
```

## Fluxo interno
```mermaid
sequenceDiagram
    participant CLI as fabrica.py
    participant P as planilha.py
    participant G as roteiro.py (Gemini)
    participant V as video.py (Veo)
    participant E as edicao.py (FFmpeg)
    CLI->>P: ler produtos.csv (status novo)
    CLI->>G: gerar(produto, foto, ganchos já usados)
    G-->>CLI: Roteiro (gancho, cenas, cta, legenda, hashtags)
    alt modo API
        CLI->>V: gerar_clipe(prompt_veo, foto) por cena
    else modo Flow
        CLI-->>CLI: escreve PROMPTS_FLOW.txt e espera os clipes
    end
    CLI->>E: normalizar + montar
    E-->>CLI: video_final.mp4
    CLI->>P: salvar status
```

## Funções principais (`fabrica.py`)
| Função | O que faz |
|---|---|
| `obter_roteiro()` | Gera o roteiro ou reaproveita o `roteiro.json` |
| `variacao_api()` | Roteiro, depois clipes no Veo, depois `finalizar()` |
| `variacao_flow()` | Roteiro, depois `PROMPTS_FLOW.txt`, a foto e o `produto.json` |
| `montar_flow()` | Varre `saida/flow`, monta o que tiver clipes e atualiza a planilha |
| `finalizar()` | Normaliza, junta e escreve a legenda e o `POSTAR.txt` |
| `link_afiliado()` | Gera o link pela Open API da Shopee (se configurada) |

## Modelo do roteiro (`roteiro.py`)
```python
class Cena(BaseModel):
    fala: str          # o que a narradora diz (PT-BR, até 18 palavras)
    prompt_veo: str    # prompt em inglês para Veo/Flow, termina com a fala

class Roteiro(BaseModel):
    gancho_tela: str   # texto dos primeiros 3s
    cenas: list[Cena]
    cta_tela: str      # texto dos últimos 3s
    legenda: str
    hashtags: list[str]
```
O Gemini devolve JSON validado por esse schema (`response_schema`). Para mudar o estilo dos vídeos, edite a constante `PROMPT` em `roteiro.py`.

## Edição (`edicao.py`)
1. `normalizar()`: deixa cada clipe em 720x1280 (ou 1080x1920), 30 fps, áudio AAC estéreo; cria áudio mudo se faltar
2. `montar()`: `concat` + 3 `drawtext`:
   - gancho em `y=16%`, de 0 a 3s
   - CTA em `y=60%`, nos últimos 3s
   - selo de IA no canto superior esquerdo
   - roda com `cwd=pasta` e nomes relativos para evitar problemas de escape de caminho no Windows
   - posições escolhidas para fugir da interface do TikTok (abas no topo, botões à direita, legenda embaixo)

## Assinatura da Shopee (`shopee.py`)
`Authorization: SHA256 Credential={AppId}, Timestamp={ts}, Signature=sha256(AppId+ts+payload+Secret)`
Endpoint: `https://open-api.affiliate.shopee.com.br/graphql`, mutation `generateShortLink`.

## Ideias de evolução
- Música de fundo em volume baixo (pasta `musicas/`)
- Legendas palavra por palavra (com transcrição)
- Leitura da planilha direto do Google Sheets
- Painel de métricas (vendas por vídeo)

Veja também: [[10 - Solução de problemas]]
