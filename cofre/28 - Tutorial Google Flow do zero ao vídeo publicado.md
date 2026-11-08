# 28 · Tutorial: do zero ao primeiro vídeo publicado (Google Flow → Shopee + TikTok)

> Tempo do primeiro vídeo: ~40 min (a maior parte é preparação, feita uma vez só). Nos próximos: ~15 min.
> Siga na ordem. Cada parte termina com um ✅ para você conferir.

---

## Parte 0 · O que você precisa ter (uma vez só)

| Item | Para quê | Onde |
|---|---|---|
| Conta **Google com AI Pro** | Créditos do Google Flow (Veo 3.1). O AI Pro dá ~1.000 créditos/mês | one.google.com |
| Conta de **Afiliado Shopee** aprovada | Gerar o seu link e receber comissão (aprovação em ~3 a 5 dias úteis) | shopee.com.br/m/afiliados |
| App **Shopee** no celular, logado na mesma conta | Postar no Shopee Vídeo e anexar o produto | Play Store / App Store |
| Conta **TikTok** | Ganhar seguidores. Com 1.000 seguidores dá para entrar no TikTok Shop | App TikTok |
| **Google Chrome** no PC | Rodar a extensão da Fábrica | — |

> Créditos: cada cena de 8 s custa ~20 créditos no Veo 3.1 Fast ou ~10 no Lite. Um vídeo de 2 cenas custa ~40 créditos no Fast. Confira os valores atuais na página de créditos do Flow, porque o Google muda.

---

## Parte 1 · Ligar a Central (5 min, uma vez)

1. Na pasta `FabricaAfiliados`, dê dois cliques em **`instalar.bat`** (só na primeira vez). Espere aparecer "PRONTO".
2. Dê dois cliques em **`ABRIR_PAINEL.bat`**. Uma janela preta abre (**deixe-a aberta**) e o navegador abre em `http://127.0.0.1:8765`.
3. Clique em **Sistema** (canto superior direito). Tudo tem que estar verde, exceto "Extensão", que você liga na Parte 2.
   - Se **FFmpeg** estiver em falha: abra o PowerShell, rode `winget install Gyan.FFmpeg`, feche e abra o painel de novo.
   - **Chave do Gemini** (grátis e recomendada): crie em aistudio.google.com/apikey, cole no campo da gaveta Sistema e clique em **Salvar**.

✅ A Central abre com as etapas **1 Produto · 2 Vídeo · 3 Revisar · 4 Publicar** e o cartão "Próximo passo".

---

## Parte 2 · Instalar a extensão do Chrome (3 min, uma vez)

1. No Chrome, abra `chrome://extensions`.
2. Ligue o **Modo do desenvolvedor** (canto superior direito).
3. Clique em **Carregar sem compactação** e escolha a pasta `FabricaAfiliados\extensao_chrome`.
   - Se ela **já estava instalada**, clique em **Recarregar ↻** no cartão "Fábrica de Afiliados". Ela precisa mostrar a **versão 3.1**.
4. Se o Chrome pedir acesso a `shopee.com.br`, `flow.google.com` ou à rede local, permita.
5. Aperte **F5** em qualquer aba da Shopee ou do Flow que já estivesse aberta (aba antiga não "enxerga" a extensão nova).

✅ O cartão da extensão mostra "3.1" e está ativado. Clique no ícone ⚡ da extensão na barra do Chrome: deve aparecer "Central conectada ✔".

---

## Parte 3 · Pegar o seu link de afiliado (3 min)

1. Abra **affiliate.shopee.com.br** → **Ofertas de produtos** (ou "Product Offer").
2. Escolha um produto que você consegue explicar em uma frase, com boa avaliação, muitas vendas e comissão de 10% ou mais. Bons nichos para começar: **cozinha, organização, utilidades**. Evite saúde, emagrecimento e produtos "milagrosos".
3. Clique em **Obter link** e copie o link `https://s.shopee.com.br/…`.

✅ Você tem um link que começa com `s.shopee.com.br`.

---

## Parte 4 · Etapa 1 da Central: Produto (3 min)

1. Na Central, clique em **+ Adicionar produto**.
2. Cole o link em "Cole o seu link de afiliado" e clique em **Ler dados**.
   - Deve aparecer em verde: "Link de afiliado reconhecido".
   - A Central abre o anúncio numa aba nova. **Espere a página carregar inteira** (foto grande e preço) e **volte para a aba da Central**.
3. Em poucos segundos, nome, preço e foto são preenchidos. **Confira a prévia da foto**: tem que ser o produto, não um selo, banner ou logo.
   - Se a foto vier errada: na aba da Shopee, clique com o botão direito na foto grande → **Copiar endereço da imagem** → cole no campo **Foto**. O endereço bom começa com `https://down-br.img.susercontent.com/file/…`.
4. Preencha **"Que problema ele resolve?"**. Esse é o gancho dos 3 primeiros segundos. Exemplo: *"Seus pacotes ficam murchos depois de abertos?"*
5. Clique em **Salvar produto**.

✅ O cartão "Próximo passo" muda para **"Criar roteiro e prompts"**.

---

## Parte 5 · Etapa 2: criar o roteiro (1 min)

1. Clique no botão grande **Criar roteiro e prompts →** (ou, na etapa 2, em *Google Flow (Veo 3.1)* → **Criar roteiro e prompts**).
2. Aguarde a barra "trabalhando…" sumir (~20 a 60 s). A IA escreve o gancho, as falas e um **prompt do Veo por cena** usando a foto.
3. Quando terminar, o cartão "Próximo passo" muda para **"Gerar no Google Flow"**.

✅ Na etapa 2 aparece **"Fila do Google Flow · 0/2 cenas"** com as falas e os prompts de cada cena.

---

## Parte 6 · Gerar as cenas no Google Flow: piloto automático (≈ 2 min por cena, sem clicar)

1. Antes da primeira vez: abra **flow.google.com** no Chrome e **entre com a conta do AI Pro** (só uma vez; o Chrome lembra).
2. Na Central, clique em **Gerar no Google Flow 🤖**. Uma aba do Flow abre sozinha.
3. **Não mexa** e acompanhe o painel laranja **"Fábrica · Piloto do Flow"** no canto da aba do Flow. A extensão faz tudo sozinha:
   1. clica em **Novo projeto**;
   2. ajusta: **Vídeo · Ingredientes (foto de referência) · 9:16 · 1 resultado · 8 s**;
   3. **anexa a foto do produto**;
   4. **cola o prompt** da cena 1;
   5. clica em **gerar (→)**;
   6. espera o Veo terminar (1 a 3 min);
   7. **manda o vídeo direto para a Central**, sem passar pela pasta Downloads;
   8. **começa a cena 2 sozinha**, no mesmo projeto.
4. Pode usar outras abas enquanto isso, mas **não feche a aba do Flow**.
5. Depois da última cena, a Central **monta o vídeo sozinha**: junta as cenas, coloca voz, legenda karaokê, gancho e chamada final. Leva de ~30 a 90 s.
6. Na Central, as cenas ficam **✔ capturada** uma a uma e o cartão vira **"Revisar o vídeo"**.

**Se o painel laranja pedir ajuda:**
- **"Falta só a foto: aperte Ctrl+V"**: o Flow não aceitou a foto automática. Clique na caixa de texto do Flow e aperte **Ctrl+V**; se nada colar, clique em **📋 Copiar foto** no painel e depois Ctrl+V. A extensão continua sozinha assim que a foto aparece.
- **"Cena X: …" em vermelho**: leia o motivo (sem créditos, recusa de política, prompt rejeitado). Corrija e clique em **▶ Gerar esta cena** no painel, ou em **Tentar de novo no Flow** na Central.
- **"Não achei a Central"**: a janela preta do `ABRIR_PAINEL.bat` foi fechada. Abra de novo.
- **"A extensão foi atualizada: aperte F5"**: aperte F5 na aba do Flow.
- **"Não achei a caixa de texto do Flow"**: você não está logado. Entre na conta, e a extensão tenta de novo sozinha.
- **Quer parar?** Clique em **⏸ Pausar** no painel. Para continuar, clique em **▶ Retomar automático**.

> **Antes de aprovar, confira a qualidade:** na etapa 3 assista ao vídeo. Se o produto saiu diferente da foto, clique em **▶ Gerar esta cena** no Flow para refazer (gasta créditos de novo).
> **Plano B (sem extensão):** clique em **Copiar prompt** na cena, cole no Flow com **Ctrl+V**, gere e clique em **Download**. A Central importa da pasta Downloads sozinha; se não importar, use **Já baixei: importar agora**.
> **Montagem não começou?** Clique em **Montar vídeo agora**.
> **Sem créditos no Flow?** Na etapa 2, use **Rápido no PC** (sem créditos) para não parar hoje.

✅ O cartão "Próximo passo" mostra **"Revisar o vídeo"**.

---

## Parte 7 · Etapa 3: revisar (2 min)

1. Assista ao vídeo inteiro no player.
2. Marque os 4 itens do checklist: produto igual à foto · gancho nos 3 primeiros segundos · vertical, sem cortes, voz e legenda sincronizadas · sem promessas falsas.
3. Ajuste a **legenda** se quiser. Uma fórmula curta funciona bem: *"Eu também sofria com [problema]. Esse [produto] resolve [como]. Toca no produto pra ver o preço 👇"* + 3 a 5 hashtags.
4. Achou um defeito pequeno (ex.: áudio ruim nos últimos segundos de uma cena)? Clique em **✂️ Editar vídeo**:
   - **Ajustar cenas**: na cena com problema, pause o vídeo dela onde quer cortar → **usar tempo do vídeo** (ou **−3 s no fim**) e, se quiser, **Som desta cena: Mudo**. Clique em **Aplicar e remontar** (~1 min). A legenda e a chamada final se ajustam sozinhas.
   - **Corte rápido**: tira começo/fim do vídeo pronto em segundos (cuidado: a chamada final fica nos últimos ~3 s). **↩️ Desfazer** volta ao original.
5. Clique em **Aprovar e ir para publicação**.

✅ A etapa 4 abre com os cartões **TikTok** e **Shopee Vídeo**.

---

## Parte 8 · Publicar no TikTok (5 min)

**Pelo PC (mais fácil):**
1. No cartão TikTok, clique em **Preparar no PC**. A legenda vai para o **Ctrl+V**, o `video_final.mp4` fica **selecionado na pasta** e o **TikTok Studio** abre.
2. No TikTok Studio, **arraste o vídeo** para a área de upload.
3. Na descrição, aperte **Ctrl+V** (legenda + hashtags).
4. Abra **Mais opções / Configurações avançadas** e ative **"Conteúdo gerado por IA"**. É obrigatório para vídeo feito com IA.
5. Se aparecer **"Divulgação de conteúdo comercial"**, ative ("Marca de terceiros"/"Conteúdo de marca", conforme o caso).
6. Tem **TikTok Shop**? Adicione o produto pelo seletor de produtos. **Não tem** (conta nova)? Publique sem produto: o objetivo agora é chegar a **1.000 seguidores**.
7. Clique em **Publicar**.
8. Volte à Central, cole o link do vídeo publicado (opcional) e clique em **Postei**.

**Pelo celular:** abra no celular (mesmo Wi-Fi) o endereço mostrado no cartão Shopee (`http://SEU-IP:8765/celular`), toque em **Baixar vídeo**, copie a legenda e poste pelo app TikTok seguindo os passos 3 a 7.

✅ O selo do TikTok fica **"postado ✔"**.

> Conta nova: **1 vídeo por dia** nos dias 1 a 3, até 2 por dia nos dias 4 a 7. A Central avisa se você passar do limite. Responda todos os comentários no mesmo dia.

---

## Parte 9 · Publicar no Shopee Vídeo (5 min)

O Shopee Vídeo é postado pelo **app no celular**, e o que gera comissão é **anexar o produto no vídeo**. Link na legenda ou nos comentários **não conta**.

1. **Passe o vídeo para o celular:** no celular (mesmo Wi-Fi do PC), abra o endereço mostrado no cartão (`http://SEU-IP:8765/celular`) → **Baixar vídeo MP4**. Toque também em **Copiar legenda**.
2. Abra o app **Shopee** → aba **Eu** (ou a aba **Vídeo**) → **Live e Vídeo / Shopee Vídeo** → botão **+** / **Criar**.
3. Escolha o vídeo baixado (vertical 9:16).
4. Toque em **Adicionar produto** e escolha **exatamente o mesmo produto** do vídeo (pela sua lista de afiliado ou pela busca). Confira a foto, a cor e a variação.
5. Cole a legenda.
6. Confira a capa e toque em **Postar / Publicar**.
7. Abra o vídeo publicado e confira se o **produto aparece anexado** (sacolinha).
8. Na Central, clique em **Postei** no cartão Shopee.

✅ Os dois selos ficam **"postado ✔"** e a Central mostra 🎉 **Publicado nas duas plataformas**.

> Regra de comissão da Shopee Vídeo: o comprador precisa colocar no carrinho em até 24 h e finalizar a compra em até 7 dias depois de ver o seu vídeo.

---

## Parte 10 · Depois de publicar (rotina diária)

- **Hoje:** responda todos os comentários. Perguntas viram roteiro do próximo vídeo.
- **Amanhã:** na etapa 2, clique em **Novo roteiro (outra variação)** no mesmo produto (outro gancho) ou adicione outro produto do mesmo nicho.
- **Dias 1 a 7:** um nicho só, um vídeo por dia, no mesmo horário.
- Depois de 24 h, anote visualizações, retenção e cliques. Repita o formato que segurou mais gente.

---

## Problemas comuns

| Sintoma | O que fazer |
|---|---|
| Cartão diz "A foto salva parece um selo/ícone" | Etapa 1 → **Editar** → cole o endereço da imagem grande (`down-br.img.susercontent.com/file/…`) |
| "Ler dados" não preenche foto/preço | Recarregue a extensão (3.1), aperte F5 no anúncio e confira se a Shopee não pediu verificação. Ou preencha à mão |
| Abri o Flow e nada aconteceu | 1) A extensão está na versão **3.1** e ativada? 2) Apertou **F5** na aba do Flow depois de recarregar a extensão? 3) Na Central, a etapa 2 diz "Extensão conectada ✔"? 4) O painel laranja aparece no canto do Flow? Se aparece "⏸ pausado", clique em **Retomar automático** |
| O painel laranja não aparece no Flow | Abra `chrome://extensions`, clique em **Detalhes** na extensão e confira se o "Acesso ao site" inclui `flow.google.com` |
| Cena não avança depois do download | Espere o download terminar → **Já baixei: importar agora** |
| Flow não mostra 9:16 | A extensão escolhe **Ingredientes + 9:16** sozinha. Se a sua conta não tiver, gere em 16:9: o vídeo é recortado para vertical, mas perde as laterais |
| "Já existe uma tarefa rodando" | Espere a barra "trabalhando…" sumir (veja **Atividade**) |
| A Central não abre / porta ocupada | Feche a janela preta antiga e abra o `ABRIR_PAINEL.bat` de novo (ele fecha a Central antiga sozinho) |
| Escudo bloqueou o TikTok | É o limite da conta nova. Poste amanhã ou use "abrir mesmo assim" se tiver certeza |
| Preciso das ferramentas antigas | Link **Avançado** no topo |
