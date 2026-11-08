# 29 · Central Avançada: radar, áudio, automação e chaves de API

> Endereço: `http://127.0.0.1:8765/avancado` (botão **Avançado** no topo da Central Simples).
> A tela antiga continua em `/classico` (Hypit, Flow API Anything, NVIDIA).

A Central Simples leva **um produto** do cadastro até a postagem. A Central Avançada é onde você:
1. **acha produtos melhores** (Radar);
2. **deixa o áudio profissional** (voz, música, volume);
3. **automatiza** (piloto e radar automático);
4. **liga recursos** colando chaves de API.

Cada área tem um **guia azul** no topo explicando o passo a passo. Clique no título do guia para fechar; ele lembra a sua escolha.

---

## 📡 Radar de produtos

### O que ele mostra
Duas notas de 0 a 100 para cada produto, sempre com os **motivos** visíveis:

| Nota | Quer dizer | Calculada com |
|---|---|---|
| 🔥 **Em alta** | Já vende muito e é bom de vender | vendas totais (escala log) + nota ≥ 4 + comissão + preço de impulso (R$ 15–120) |
| 🚀 **Em ascensão** | Vendas **crescendo rápido** e ainda sem saturar: a melhor chance de viralizar | vendas por dia entre duas leituras + % de crescimento ao dia + espaço (menos de 20 mil vendidos) + nota + comissão |

**Nada é inventado.** Se a fonte não informou vendas, o radar avisa. Se só existe uma leitura, ele mostra *"precisa de uma 2ª leitura (≥ 6 h depois)"* em vez de chutar um crescimento.

### Como alimentar (fontes)
| Fonte | Custo | Como ligar |
|---|---|---|
| **Coleta automática pelo seu Chrome** | Grátis, sem chave | Ligada por padrão (Radar → caixinha "Coleta automática pelo meu Chrome"). Clique em **Atualizar agora**: com o Chrome aberto, a extensão 3.1 abre até 6 buscas "mais vendidos" da Shopee em abas de fundo, lê e fecha (1–2 min). Também roda sozinha a cada 3 h. Se vierem 0 produtos, entre na sua conta da Shopee no Chrome. |
| **Extensão: páginas da Shopee que você abre** | Grátis | No Chrome, abra uma busca/categoria da Shopee (ordene por *Mais vendidos*), role a página e clique no botão laranja **📡 Mandar para o Radar** no canto. Cada anúncio que você abre também vira uma leitura. |
| **Shopee Afiliados Open API** | Grátis (pedido de acesso) | Cole `SHOPEE_APP_ID` e `SHOPEE_SECRET` em **Chaves de API**. O radar lê "top performance" e as palavras do nicho com vendas, nota, comissão e foto reais. |
| **Google Trends Brasil** | Grátis | Já vem ligado. Mostra termos de busca subindo; 🛍️ marca os que parecem produto. |
| **Apify** | Plano grátis | `APIFY_API_TOKEN`. Mostra vídeos em alta de #achadinhos com views reais, para estudar o formato do gancho. |
| **Bright Data** | Pago | `BRIGHTDATA_API_TOKEN`. Produtos do TikTok Shop (a coleta leva alguns minutos). |

### Rotina sugerida
1. **Manhã:** abra 2 ou 3 buscas da Shopee do seu nicho e clique em 📡 em cada uma.
2. **Noite (6 h depois ou mais):** abra as mesmas buscas e clique em 📡 de novo. Agora a aba **🚀 Em ascensão** mostra quem cresceu.
3. Escolha um produto com nota ≥ 4,7, comissão ≥ 10% e alerta "muito concorrido" ausente → **Usar este produto**. Ele vai para a Central Simples (etapa 1) pronto para virar vídeo.

> Com a Shopee Open API e a Central aberta, o radar relê sozinho a cada 3 horas (desligue em **Automação**).

---

## 🎙️ Áudio e voz

- **Voz do narrador:** escolha a voz, ajuste **velocidade** e **tom**, escolha o **tratamento** (UGC quente, podcast etc.) e clique em **▶ Ouvir amostra**. Gostou? **Salvar como voz padrão**.
- **Música:** ouça cada trilha (▶) e escolha. O volume da música **abaixa sozinho** quando a voz fala (*ducking*).
- **Volume final (loudness):** **-14 LUFS** é o padrão de TikTok, Reels e Shorts. Antes os vídeos saíam com cerca de -25 LUFS (baixos no celular); agora saem em -14.
- **Legenda:** karaokê, karaokê + gancho, só gancho ou sem texto.
- **Narrar com a voz escolhida:** desligado = mantém o áudio original gerado pelo Veo.
- Clique em **Salvar ajustes de áudio**. Vale para os próximos vídeos; para um vídeo pronto use **Vídeos prontos → Remontar** (não gasta créditos).

## 🎬 Vídeos prontos
**Assistir**, **Remontar** (aplica voz, música e legenda atuais), **Nova capa** (escolha o estilo) e **📂** (abre a pasta).

## 🛡️ Publicação segura
Escudo de cadência do TikTok (dias 1–3: 1 por dia; 4–7: 2; depois 3; sempre 4 h entre posts), idade da conta e histórico de publicações.

## 🤖 Automação
- **Piloto automático:** *Sem créditos* (grátis: foto + voz + legenda), *Google Flow* (prepara as cenas; a extensão gera) ou *API Veo* (pago, pede confirmação).
- **Radar automático:** relê as fontes a cada 3 h.
- **Esquadrão de IA:** o Gemini sugere ganchos, hashtags e uma dica de conversão. Sem a chave, ele avisa em vez de inventar estatística.

## 🔑 Chaves de API
Cada cartão diz **o que libera**, **quanto custa**, **o passo a passo** e tem o botão **Onde conseguir ↗**. Cole e clique em **Salvar**; vale na hora. Para manter uma chave, deixe o campo vazio. Ordem recomendada: **Gemini** → **Shopee Open API** → o resto quando precisar.

## 🩺 Sistema
Diagnóstico (FFmpeg, Gemini, extensão, disco, voz), atalhos (tutorial, tela clássica, portal do celular) e o registro de tudo que a Central fez.

---

## Segurança
- A rota `/midia/` agora só entrega **vídeos, fotos e músicas** (`saida/`, `fotos/`, `fabrica/trilhas/`). Antes qualquer aparelho no seu Wi-Fi conseguia baixar o `.env` com as suas chaves.
- As chaves aparecem mascaradas (só os 4 últimos caracteres) e ficam no `.env` do seu PC.
- O radar só usa fontes autorizadas: API oficial, páginas que **você** abre, RSS público e APIs pagas com a sua conta. Nada de robô entrando em sites de terceiros.
