# 13 - Minerador automático de produtos

↩ [[00 - Início]]

O **Minerador Automático** (`minerar.py` / `0_minerar_produtos.bat`) elimina o trabalho manual de caçar fotos, inventar ganchos e preencher a planilha à mão.

---

## 🎯 3 Formas de Mineração Automática

### 1. Colar a URL de qualquer anúncio (Mais rápido)
Você viu um produto bombando na Shopee, TikTok Shop ou na web? Só copie e cole o link:
```
minerar.py --url "https://shopee.com.br/produto-exemplo-i.123.456"
```
**O que ele faz automaticamente:**
1. Acessa a página do anúncio.
2. Extrai a foto oficial em alta resolução e baixa para `fotos/<slug>.jpg`.
3. Pede ao Gemini para analisar a imagem + título original e extrair:
   - Nome limpo e comercial (sem poluição de título de marketplace)
   - A **dor exata** do cliente (gancho que para o scroll)
   - Os **detalhes reais** funcionais
   - Preço
4. Cadastra no `produtos.csv` com status `novo`.

---

### 2. Puxar produtos mais vendidos da Shopee Afiliados (API)
Se você tiver o `SHOPEE_APP_ID` e `SHOPEE_SECRET` preenchidos no `.env`:
```
minerar.py --shopee "cozinha" -n 5
```
**O que ele faz:**
- Faz uma chamada GraphQL na `productOfferV2` filtrando por `sortType: 5` (mais populares / bombando em vendas).
- Baixa as fotos oficiais de todos os produtos retornados.
- Sintetiza a dor e os detalhes de cada um via Gemini.
- Puxa o seu link de afiliado oficial (`offerLink`) e a taxa de comissão diretamente.
- Salva tudo no `produtos.csv`.

---

### 3. Sugestões de Virais com IA (Gemini)
Sem link e sem API da Shopee, o Gemini sugere produtos quentes com base no histórico de achadinhos:
```
minerar.py --ia "organizador de casa" -n 5
```
- Sugere os 5 produtos físicos mais visuais e de alta conversão para o nicho selecionado.
- Preenche a dor, preço e detalhes no `produtos.csv`.

---

## 🖱️ Como usar com 1 Clique
Dê dois cliques no atalho **`0_minerar_produtos.bat`** na pasta do projeto. Um menu interativo será exibido:
```
============================================================
  MINERADOR AUTOMÁTICO DE PRODUTOS BOMBARAM
============================================================
1. Colar URL de um anúncio (Shopee / Web) -> extrai foto e gancho
2. Buscar produtos em alta na Shopee Afiliados (via API)
3. Sugerir achadinhos virais com IA (Gemini)
4. Sair
```
