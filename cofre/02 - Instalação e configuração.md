# 02 - Instalação e configuração

↩ [[00 - Início]]

## Pré-requisitos
- Windows com **Python 3.11+** (instalado: 3.13)
- **FFmpeg** no PATH (instalado). Se faltar: `winget install Gyan.FFmpeg`
- Conta Google (de preferência com **Google AI Pro**, para o [[04 - Modo Flow (grátis)]])

## Instalação
1. Dê duplo clique em `instalar.bat`. Ele:
   - cria o ambiente Python `.venv`
   - instala `google-genai`, `pydantic`, `requests` e `python-dotenv`
   - copia `.env.example` para `.env`
   - cria a pasta `fotos`
2. Teste sem gastar nada: `rodar.bat --teste`

## Arquivo `.env` (configurações)
| Variável | Para que serve | Padrão |
|---|---|---|
| `GEMINI_API_KEY` | Chave do Google AI Studio. **Grátis** para roteiros; para usar o Veo pela API é preciso ativar o faturamento | – |
| `MODELO_TEXTO` | Modelo que escreve o roteiro | `gemini-2.5-flash` |
| `MODELO_VIDEO` | Modelo de vídeo (só no modo API) | `veo-3.1-fast-generate-preview` |
| `RESOLUCAO` | `720p` ou `1080p` | `720p` |
| `CLIPES_POR_VIDEO` | Clipes de 8s por vídeo (2 = vídeo de 16s) | `2` |
| `PRECO_USD_POR_SEGUNDO` | Só para mostrar a estimativa de custo | `0.10` |
| `MAX_VIDEOS_POR_EXECUCAO` | Trava de custo do modo API | `3` |
| `VOZ` | Descrição da narradora (mantém a mesma voz em todos os clipes) | `a friendly young Brazilian woman` |
| `SHOPEE_APP_ID` / `SHOPEE_SECRET` | Open API da Shopee Afiliados (gera o link de afiliado sozinho) | – |
| `TELEGRAM_BOT_TOKEN` / `TELEGRAM_CHAT_ID` | Aviso no celular quando os vídeos ficam prontos | – |
| `ROTULO_IA_NA_TELA` | Selo "Conteúdo gerado por IA" no vídeo | `true` |
| `FONTE` | Fonte dos textos | `C:/Windows/Fonts/arialbd.ttf` |

## Como obter cada chave
### Gemini (obrigatória)
1. Acesse https://aistudio.google.com/apikey
2. Clique em **Create API key** e copie o valor para `GEMINI_API_KEY`
3. Para o modo Flow não precisa de cartão. Para o modo API, ative o faturamento no Google Cloud.

### Shopee Afiliados – Open API (opcional)
1. Cadastre-se em https://affiliate.shopee.com.br
2. No painel, procure **Open API** e peça acesso
3. Copie o **AppID** e o **Secret** para o `.env`

Sem essas chaves, o vídeo usa o link que estiver na coluna `link_shopee`. Para não perder comissão, cole ali um link **de afiliado**, gerado no painel da Shopee.

### Telegram (opcional)
1. No Telegram, fale com **@BotFather**, use `/newbot` e copie o token
2. Mande qualquer mensagem para o seu bot e abra `https://api.telegram.org/bot<TOKEN>/getUpdates` para descobrir o `chat.id`

## Agendamento diário (modo API)
```powershell
.\agendar_tarefa.ps1 -Hora "06:00"
# remover:
Unregister-ScheduledTask -TaskName FabricaAfiliados_PilotoAutomatico
```

Próximo: [[03 - Planilha de produtos]]
