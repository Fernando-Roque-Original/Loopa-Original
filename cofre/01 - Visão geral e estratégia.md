# 01 - Visão geral e estratégia

↩ [[00 - Início]]

## O que o projeto faz
Transforma **uma foto do produto + algumas informações** em um **vídeo vertical pronto para vender**, com:
- roteiro de venda (gancho nos 2 primeiros segundos, problema, demonstração, preço e chamada final)
- clipes realistas no estilo UGC ("filmado com o celular"), com narração em português
- texto do gancho na tela, chamada final ("Toca no carrinho laranja") e selo "Conteúdo gerado por IA"
- legenda, hashtags, link de afiliado e um checklist de postagem

## Fluxo completo
```mermaid
flowchart LR
    A["produtos.csv + foto"] --> B["Gemini: roteiro + prompts"]
    B --> C{"Modo"}
    C -->|"Flow (grátis)"| D["Você gera os clipes no Google Flow"]
    C -->|"API (pago)"| E["Veo 3.1 gera os clipes sozinho"]
    D --> F["FFmpeg: junta, textos, selo IA"]
    E --> F
    F --> G["video_final.mp4 + legenda + POSTAR.txt"]
    G --> H["Você posta/agenda no TikTok e na Shopee"]
    H --> I["Comissão 💰"]
```

## O que é automático e o que é manual
| Etapa | Modo Flow | Modo API |
|---|---|---|
| Roteiro, legenda e hashtags | ✅ automático | ✅ automático |
| Link de afiliado da Shopee | ✅ (se tiver a Open API) | ✅ |
| Gerar os clipes | 🖐 você, no Flow (~3 min por vídeo) | ✅ automático |
| Edição final | ✅ automático | ✅ automático |
| Postar e marcar o produto | 🖐 você (~2 min por vídeo) | 🖐 você |

> [!important] Por que a postagem não é automática?
> Nem o TikTok nem a Shopee têm uma API pública que permita **marcar o produto** no vídeo. Robôs que imitam um humano violam os termos de uso e levam a banimento. Veja [[08 - Regras e segurança da conta]].

## A estratégia que faz vender
1. **Um nicho por conta** (casa, cozinha, pet, beleza, organização ou gadgets).
2. **Produto visual:** a pessoa tem que entender o benefício em 3 segundos.
3. **Teste muitos produtos e escale os vencedores:** quando um vídeo vende, gere de 5 a 10 variações (`--variacoes`) do mesmo produto, com ganchos diferentes.
4. **Constância:** de 1 a 3 vídeos por dia, todos os dias, por pelo menos 60 dias.

Próximo: [[02 - Instalação e configuração]]
