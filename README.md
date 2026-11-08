# 🏭 FabricaAfiliados

Gera vídeos de produto prontos para vender no **TikTok Shop** e na **Shopee Vídeo**:
foto do produto → roteiro de venda (Gemini) → clipes realistas (Veo 3.1) → edição com gancho + CTA → legenda + link de afiliado.

Você só **posta e marca o produto** (cerca de 2 min por vídeo, seguindo o `POSTAR.txt`).

---

## ⭐ Comece aqui: Central Simples

1. `instalar.bat` (só na primeira vez) → `ABRIR_PAINEL.bat`
2. No navegador (`http://127.0.0.1:8765`), siga as 4 etapas **Produto → Vídeo → Revisar → Publicar**. O cartão **"Próximo passo"** sempre mostra o único botão que você precisa clicar.
3. Tutorial passo a passo: [`cofre/28 - Tutorial Google Flow do zero ao vídeo publicado.md`](cofre/28%20-%20Tutorial%20Google%20Flow%20do%20zero%20ao%20v%C3%ADdeo%20publicado.md)
4. O que mudou: [`cofre/27 - Relatório de melhorias (Central Simples).md`](cofre/27%20-%20Relat%C3%B3rio%20de%20melhorias%20(Central%20Simples).md)
5. Ferramentas extras (Radar, Hypit, VoiceStudio, capas): link **Avançado** (`/avancado`).

Testes: `.venv\Scripts\python.exe -m unittest discover -s tests -v`

---

## 0. Documentação Completa (Cofre / Vault) 📖

Uma documentação técnica e estratégica detalhada em Markdown está disponível na pasta **`cofre/`** (compatível com Obsidian):
- `00 - Início.md` (Índice geral)
- `01 - Visão geral e estratégia.md`
- `02 - Instalação e configuração.md`
- `03 - Planilha de produtos.md`
- `04 - Modo Flow (grátis).md` ⭐
- `05 - Modo API Veo (pago).md`
- `06 - Como postar (TikTok e Shopee).md`
- `07 - Escolha de produtos.md`
- `08 - Regras e segurança da conta.md`
- `09 - Arquitetura do código.md`
- `10 - Solução de problemas.md`
- `11 - Custos e metas.md`
- `12 - Repositórios avaliados.md`
- `13 - Minerador automático de produtos.md`
- `14 - Piloto Automático Completo.md`
- `15 - Escudo Anti-Ban Reddit e Painel Studio.md`
- `16 - Melhorias Reddit e GitHub (Legendas Karaoke e Voz Neural).md`
- `17 - Guia WhatsApp e Celular (Sem Telegram).md` ⭐
- `18 - Guia de Automações (Do Zero ao Piloto Automático).md` ⭐
- `19 - Radar Virais (Scrapling, BrightData, Apify) e Vozes Humanas.md` ⭐
- `20 - Guia Simplificado da Central e Quais APIs Usar.md` ⭐
- `21 - Tutorial Completo (Quem Gera o Video e Passo a Passo Google Flow).md` ⭐
- `22 - Clonador Hypit AI e Rosto Humano UGC.md` ⭐
- `25 - Primeiro vídeo Shopee e TikTok.md` ⭐ (tutorial de primeira postagem)
- `Changelog.md`

### Auditoria e fluxo revisado

- [`docs/AUDITORIA_E_GUIA_FLOW.md`](docs/AUDITORIA_E_GUIA_FLOW.md) — correções da captura de foto/preço, fila automática do Google Flow, modo guiado, problemas frequentes, contornos e checklist do primeiro vídeo.

---

## 🖥️ Painel Visual Studio Web (`ABRIR_PAINEL.bat`) + Portal Celular Wi-Fi ⭐

Para controlar tudo em uma interface visual completa (construída com **`Leonxlnx/taste-skill`** + **`DesignKit`**):
- Dê dois cliques em **`ABRIR_PAINEL.bat`** (abre no PC em `http://127.0.0.1:8765` e libera no seu Wi-Fi o **Portal Celular** em `http://SEU-IP:8765/celular`).
- **Principais Módulos Integrados:**
  - **🧬 Hypit AI Viral Cloner (`hypit-ai/hypit`)**: Desconstrói vídeos bombásticos do TikTok/Shopee em SVML (Word-Anchored) e gera roteiros e prompts Veo 3.1 com **4 Estilos de Rosto Humano Brasileiro (Creator UGC)** segurando o produto real.
  - **🤖 Ponte API-Anything + Reverse-API (Google Flow)**: Abre o Flow, entrega o prompt automaticamente na caixa, auto-anexa a `foto_produto.jpg` via seletor e monitora o download/stream de vídeo com verificação de tempo por `ffprobe`.
  - **🎙️ Laboratório de Voz Humana V2 & VoiceStudio**: Suporte a *Thalita Conversacional V2*, *Aoede Gemini 3.8 Native Audio*, *Ava Copilot*, e aplicativo desktop local `debpalash/voicestudio`.
  - **🤖 Esquadrão Gratuito de Agentes (Gemini 3.6 Flash)**: Análise unificada de `last30days-skill`, `tiktok-trends-mcp`, `trendingcontent-agent`, `agency-agents`, `ViralMint` (calculadora de lucro e comissão em R$) e `codebase-memory-mcp`.
  - **🔥 Radar de Produtos Virais Sem Link**: Mineração automática com `D4Vinci/Scrapling`, TheDailyVirals, Bright Data e Apify.
  - **✅ Verificador Duplo de Postagens (TikTok & Shopee)**: Auditoria online via API pública TikTok oEmbed e verificação Shopee, salvando status persistente.
  - **🎨 DesignKit com Memória Persistente**: Lembra temas visuais, checklists anti-ban e opções de vídeo entre recarregamentos.
  - **🛡️ Escudo Anti-Ban Reddit**: Guardião de cadência e intervalo mínimo para contas novas (0 → 1.000 seguidores).

---

## 🚀 1 Clique: Piloto Automático Seguro (`RODAR_TUDO_AUTOMATICO.bat`)

Se você quer que o sistema faça **tudo sozinho de uma vez só**:
- Dê dois cliques em **`RODAR_TUDO_AUTOMATICO.bat`** (ou agende pelo `agendar_tarefa.ps1`). O padrão gera **1 vídeo local em loop, sem API paga**, adequado para uma conta TikTok nova.
- **O que ele faz sem intervenção:**
  1. Verifica se tem produtos na planilha. Se não tiver, busca produtos bombando na internet automaticamente, baixa as fotos e cria os ganchos.
  2. Roda o roteiro configurado e gera o vídeo no PC sem créditos. Para Google Flow, use explicitamente `python automatico.py --modo flow`.
  3. Edita com FFmpeg (coloca textos na tela, gancho nos 3s e chamada final).
  4. Deixa os vídeos prontos em `saida/` e envia aviso no Telegram.

---

## 1. Instalação (uma vez)

1. Dê dois cliques em **`instalar.bat`**.
2. Abra o arquivo **`.env`** no Bloco de Notas e preencha:
   - `GEMINI_API_KEY` → https://aistudio.google.com/apikey (ative o faturamento para usar o Veo)
   - *(opcional)* `SHOPEE_APP_ID` / `SHOPEE_SECRET` → Shopee Afiliados → Open API
   - *(opcional)* `TELEGRAM_BOT_TOKEN` / `TELEGRAM_CHAT_ID` → aviso no celular quando os vídeos ficarem prontos
3. Teste sem gastar nada: `rodar.bat --teste`

Para escolher o motor explicitamente:

```powershell
python automatico.py --modo zero-creditos --loop --limite 1
python automatico.py --modo flow --limite 1
python automatico.py --modo api --limite 1  # pode gerar custo
```

## 2. Minerar Produtos Bombando (100% Automático) ⚡

Para não ter que caçar fotos, inventar dores e digitar na planilha à mão, use o **minerador automático**:
- Dê dois cliques em **`0_minerar_produtos.bat`** (ou `python minerar.py`)
- Opções disponíveis:
  1. **Colar link de anúncio**: baixa a foto oficial de alta resolução, o Gemini analisa a dor exata e cadastra no `produtos.csv` com status `novo`.
  2. **Buscar na Shopee Afiliados (API)**: puxa os itens com mais vendas (`sortType: 5`), comissão alta, fotos e links prontos.
  3. **Sugerir com IA**: o Gemini sugere produtos virais por nicho (cozinha, gadgets, pet...).

Se preferir preencher manualmente, use a tabela abaixo:

### Cadastrar produtos manualmente – `produtos.csv` (abre no Excel)

| coluna | o que colocar |
|---|---|
| `produto` | nome do produto |
| `preco` | ex.: 39,90 |
| `dor` | problema que o produto resolve (é o gancho do vídeo) |
| `detalhes` | características **reais** do produto |
| `foto` | `fotos/nome.jpg` (salve a foto do anúncio na pasta `fotos`) ou uma URL. **Muito importante:** é o que mantém o produto fiel no vídeo |
| `link_shopee` | link do produto na Shopee |
| `id_tiktok_shop` | *(opcional)* ID do produto no TikTok Shop |
| `status` | `novo` → será processado. O script muda para `pronto` ou `erro` |

As demais colunas são preenchidas automaticamente.

## 3A. Modo GRÁTIS – Google Flow (assinatura Google AI Pro) ⭐ comece por aqui

Só precisa da `GEMINI_API_KEY` **grátis** (não precisa ativar faturamento): o Gemini escreve os roteiros e os clipes são gerados com os créditos do Flow que já vêm na sua assinatura.

1. Cadastre os produtos (status `novo`) e clique em **`🎬 Preparar Pacote Google Flow`** no painel
   (ou use `rodar.bat --flow --variacoes 3`).
2. Clique em **`▶ Iniciar fila Flow`**. A Central cria a sessão, mostra a cena atual e coloca a foto de referência em `Downloads`.
3. Na Central, clique em **Gerar no Google Flow 🤖**. A extensão (2.7) abre o [Google Flow](https://flow.google.com/), cria o projeto, ajusta vídeo 9:16, anexa a foto, cola o prompt, gera cada cena e manda o vídeo de volta para a Central, que monta o vídeo final sozinha.
4. Depois da última cena, a montagem gera `video_final.mp4`, `legenda.txt` e `POSTAR.txt` automaticamente. O botão **`📥 Puxar Download do Flow & Montar`** fica como fallback manual.
   Na planilha, o produto passa de `aguardando_flow` para `pronto`.

**Quanto rende:** o AI Pro dá 1.000 créditos/mês. No Fast são uns 50 clipes (cerca de 25 vídeos de 16s); no Lite, uns 100 clipes (cerca de 50 vídeos).
Você também pode usar a cota diária de vídeo do **app Gemini** com os mesmos prompts.
Para dobrar o rendimento, use `CLIPES_POR_VIDEO=1` no `.env` (vídeos de 8s).

**Rotina sugerida (cerca de 1h por semana):** no domingo, gere prompts para 7 vídeos, crie os clipes no Flow, monte os vídeos e
agende tudo no **TikTok Studio** (tiktok.com/tiktokstudio, que permite agendar até 10 dias antes).

## 3B. Modo API (pago, 100% automático)

```
rodar.bat                       # processa os produtos "novo" (mostra o custo e pede confirmação)
rodar.bat --variacoes 3         # 3 vídeos com ganchos diferentes por produto
rodar.bat --limite 1            # só 1 produto
rodar.bat --refazer-erros       # tenta de novo os que deram erro (reaproveita os clipes já gerados)
```

Resultado em `saida/AAAA-MM-DD/<produto>-vN/`:
- `video_final.mp4`: vídeo pronto (9:16, gancho, CTA e selo de IA)
- `legenda.txt`: legenda + hashtags
- `POSTAR.txt`: passo a passo para postar + link de afiliado
- `roteiro.json`, `clipe_N.mp4`: material bruto

## 4. Deixar automático todo dia

No PowerShell, dentro da pasta:
```powershell
.\agendar_tarefa.ps1 -Hora "06:00"
```
Todo dia, no horário escolhido, ele gera os vídeos dos produtos com status `novo`, até o limite de `MAX_VIDEOS_POR_EXECUCAO`, e avisa no Telegram.

## 5. Custos (Veo 3.1 Fast 720p, cerca de US\$ 0,10/s)

- 1 vídeo de 16s ≈ **US\$ 1,60** (≈ R$ 9)
- 3 vídeos/dia ≈ **R$ 800/mês**
- Para economizar: `CLIPES_POR_VIDEO=1` (vídeo de 8s) ou um modelo Lite no `.env`

## 6. Regras para NÃO perder a conta

- ✅ Sempre ative **"Conteúdo gerado por IA"** ao postar (o vídeo já leva um selo na tela)
- ✅ Use a **foto real** do produto. Nunca deixe a IA mudar a aparência ou a função dele
- ✅ No máximo de 3 a 5 vídeos por dia, todos diferentes (use `--variacoes`)
- ❌ Não remova marcas d'água nem metadados de IA, não use várias contas e não use bots de postagem
- ❌ Evite produtos de saúde, emagrecimento ou "milagre"
- 💡 Quando um vídeo vender, coloque o produto de volta como `novo` e rode `--variacoes 5`
