"""Gera o roteiro de venda ou de Loop Viral (0 a 1.000 seguidores) com o Gemini."""
from __future__ import annotations

from pydantic import BaseModel


class Cena(BaseModel):
    fala: str
    prompt_veo: str


class Roteiro(BaseModel):
    gancho_tela: str
    cenas: list[Cena]
    cta_tela: str
    legenda: str
    hashtags: list[str]


PROMPT = """Você é um dos maiores especialistas em roteiros UGC virais de alta conversão do TikTok Shop e Shopee Vídeo (Brasil), seguindo a estrutura ugc-ecommerce-prompt-creator.
Sua missão é criar roteiros com ritmo hipnótico, linguagem 100% natural brasileira de criador de conteúdo e ganchos no milissegundo zero (Action-First / Result-First) que prendem a atenção instantaneamente.

Produto: {produto}
Dor/problema que resolve: {dor}
Detalhes reais do produto: {detalhes}
{nota_imagem}

Crie um vídeo vertical com EXATAMENTE {n} cenas de 8 a 10 segundos ({total}s no total), em português do Brasil,
estilo UGC POV cinético com foco exclusivo em mãos e produto.

REGRA DE OURO (PROIBIÇÃO ABSOLUTA DE PREÇO):
- NUNCA, SOB NENHUMA HIPÓTESE, FALE OU CITE PREÇO, VALORES EM REAIS, CENTAVOS, CUSTOS ESPECÍFICOS OU "MENOS DE X REAIS" NA FALA, NO TEXTO OU NO PROMPT. Preços mudam dinamicamente e a plataforma pune divergências.

ESTRUTURA DE ALTA CONVERSÃO:
- Comece NO MILISSEGUNDO ZERO (Result-First / Action-First): zero saudações, nada de "oi gente" ou introduções lentas.
- Escolha 1 das 5 fórmulas comprovadas para o gancho inicial:
  1. Lacuna de Curiosidade: "Quase ninguém usa isso do jeito certo..."
  2. Quebra de Padrão: "Parece proibido de tão prático, mas..."
  3. Opinião Impopular: "90% dos itens dessa categoria são dinheiro jogado fora, menos esse."
  4. Desafio Direto: "Se você ainda sofre com {dor}, para tudo agora."
  5. Atalho Inteligente: "O jeito mais rápido de resolver {dor} sem esforço."
- Em seguida: agite o problema -> mostre o produto resolvendo na prática -> chamada para ação padrão ("Clica no carrinho").

REGRAS OBRIGATÓRIAS:
- Não invente funções, resultados, tamanho, cor ou material que o produto não tem.
- Não cite marcas de terceiros, celebridades ou influenciadores.
- Nada de promessas de saúde, emagrecimento, dinheiro fácil ou "milagre".
- Não diga "link na bio"; use sempre "Clica no carrinho" ou "Clica no carrinho e garante o seu".
- NUNCA use emoji na fala ou no prompt.
- Cada cena tem uma fala DIFERENTE. Na última cena, encerre com a chamada para ação ("Clica no carrinho").
- Na fala, chame o produto de um jeito curto e natural, nunca pelo título inteiro do anúncio.
{evitar}

Para cada cena:
- "fala": o que a narradora diz em PT-BR, no máximo 18 palavras, ritmo direto e comercial. NUNCA fale preço.
- "prompt_veo": prompt EM INGLÊS para o gerador de vídeo Veo (Google Flow).
  FORMATO: Vertical 9:16, 10s, 30fps.
  ESTILO VISUAL: Kinetic UGC POV video shot on smartphone, dynamic first-person perspective, natural lighting, high realism.
  ENQUADRAMENTO OBRIGATÓRIO: Restrito estritamente a MÃOS e PRODUTO (STRICTLY HANDS AND PRODUCT ONLY). NUNCA mostre rostos humanos, cabeças ou corpos inteiros (NO visible human faces, NO heads, NO full bodies).
  BLINDAGEM: SEM marcas d'água de redes sociais (no TikTok/Shopee watermarks), SEM elementos de interface, SEM texto na tela, SEM legendas embutidas, SEM logotipos.
  FILTRO DE COPYRIGHT: Anonimização visual de logos de terceiros e franquias.
  FIDELIDADE: Keep the exact product from the reference image with 100% visual fidelity: same shape, color, texture and size.
  Termine SEMPRE com:
  Audio: {voz} says in Brazilian Portuguese: "<a fala da cena>". Natural ambient sound, no music.

Também gere:
- "gancho_tela": texto da tela nos primeiros 3s (máx. 6 palavras, sem emoji).
- "cta_tela": "Clica no carrinho" (ou máx. 5 palavras, sem emoji).
- "legenda": legenda do post com foco 100% em SEO com palavras-chave de busca do nicho. ZERO EMOJIS e limite estrito de MENOS DE 150 CARACTERES (contando espaços e hashtags).
- "hashtags": de 3 a 5 hashtags com # (ex.: #achadinhos #shopee #utilidades).
"""

PROMPT_LOOP = """Você é especialista em vídeos virais de "Loop Perfeito" no TikTok Brasil (foco em bater 0 a 1.000 seguidores no nicho de achadinhos), seguindo a estrutura ugc-ecommerce-prompt-creator.

Produto em destaque: {produto}
Problema cotidiano que resolve: {dor}
Detalhes reais do produto: {detalhes}
{nota_imagem}

Crie um vídeo curto vertical em LOOP PERFEITO com EXATAMENTE {n} cena(s) de 8 a 10 segundos ({total}s no total), em português do Brasil.

REGRA DE OURO (PROIBIÇÃO ABSOLUTA DE PREÇO):
- NUNCA, SOB NENHUMA HIPÓTESE, FALE OU CITE PREÇO, VALORES EM REAIS OU CENTAVOS.

ESTRUTURA DE LOOP PERFEITO (OBRIGATÓRIA):
- O final da última fala DEVE se conectar gramaticalmente com a primeira palavra da primeira fala, de modo que quem assiste não perceba onde o vídeo terminou e assista 2x seguidas!
- Comece no milissegundo zero com curiosidade imediata.
- Foque na utilidade chocante do item e em fazer a pessoa SEGUIR o perfil e COMENTAR.

REGRAS OBRIGATÓRIAS:
- Não invente funções irreais, tamanho, cor ou material que o produto não tem.
- Nada de promessas de saúde, emagrecimento ou milagre.
- NUNCA use emoji, símbolos ou listas na fala ou no prompt.
- Cada cena tem uma fala DIFERENTE; chame o produto de um jeito curto e natural.
{evitar}

Para cada cena:
- "fala": o que a narradora diz em PT-BR, entre 14 e 18 palavras, construída em loop infinito. NUNCA fale preço.
- "prompt_veo": prompt EM INGLÊS para o Veo. Vertical 9:16, 10s, 30fps, kinetic UGC POV handheld smartphone video. Strictly hands and product in action (NO visible faces, NO heads, NO bodies). No watermarks, no logos, no on-screen text. Keep the exact product from the reference image with 100% visual fidelity: same shape, color, texture and size. Termine SEMPRE com:
  Audio: {voz} says in Brazilian Portuguese: "<a fala da cena>". Natural ambient sound, no music.

Também gere:
- "gancho_tela": gancho de curiosidade nos primeiros 3s (máx. 6 palavras, sem emoji).
- "cta_tela": chamada para seguir/comentar (máx. 6 palavras, sem emoji), ex.: "Segue para mais achadinhos".
- "legenda": pergunta engajadora focada em SEO e comentários. ZERO EMOJIS e MENOS DE 150 CARACTERES.
- "hashtags": exatamente 3 a 5 hashtags do nicho com #, incluindo #achadinhos.
"""


def _texto_prompt(
    produto: dict,
    n: int,
    voz: str,
    ganchos_evitar: list[str],
    tem_imagem: bool,
    modo_loop: bool = False,
) -> str:
    evitar = ""
    if ganchos_evitar:
        evitar = "- Use um GANCHO E ÂNGULO TOTALMENTE DIFERENTES destes já usados: " + " | ".join(ganchos_evitar)
    nota = "A imagem anexada é a foto real do produto: descreva-o fielmente." if tem_imagem else ""
    molde = PROMPT_LOOP if modo_loop else PROMPT
    return molde.format(
        produto=f'{produto["produto"]} (na fala, chame de: "{nome_curto(produto["produto"])}")',
        dor=_limpar_emojis(produto["dor"] or "") or "?",
        detalhes=limpar_detalhes(produto["detalhes"] or "") or "-",
        nota_imagem=nota,
        n=n,
        total=n * 8,
        voz=voz,
        evitar=evitar,
    )


def gerar(
    client,
    modelo: str,
    produto: dict,
    n: int,
    voz: str,
    ganchos_evitar: list[str],
    imagem: tuple[bytes, str] | None,
    modo_loop: bool = False,
) -> Roteiro:
    from fabrica import ia_cliente

    cfg_ia = ia_cliente.obter_config_ia()
    prompt_txt = _texto_prompt(produto, n, voz, ganchos_evitar, imagem is not None, modo_loop=modo_loop)

    # 1. Tenta 9Router / gateway OpenAI-compatível se configurado
    if cfg_ia.get("endpoint"):
        try:
            print(f"   [ia] Gerando roteiro com 9Router/OpenAI ({cfg_ia['endpoint']}, modelo={cfg_ia['modelo']})...")
            img_bytes = imagem[0] if imagem else None
            img_mime = imagem[1] if imagem else "image/jpeg"
            roteiro_ia = ia_cliente.gerar_com_openai_compatible(
                endpoint=cfg_ia["endpoint"],
                api_key=cfg_ia["api_key"],
                modelo=cfg_ia["modelo"],
                prompt_texto=prompt_txt,
                imagem_bytes=img_bytes,
                imagem_mime=img_mime,
            )
            if roteiro_ia and roteiro_ia.cenas:
                if len(roteiro_ia.cenas) < n:
                    complemento = gerar_teste(produto, n, len(ganchos_evitar) + 1, modo_loop=modo_loop)
                    roteiro_ia.cenas.extend(complemento.cenas[len(roteiro_ia.cenas):n])
                while len(roteiro_ia.cenas) < n:
                    roteiro_ia.cenas.append(roteiro_ia.cenas[-1].model_copy(deep=True))
                roteiro_ia.cenas = roteiro_ia.cenas[:n]
                return limpar_roteiro(roteiro_ia, produto, modo_loop=modo_loop)
        except Exception as e:
            print(f"   [aviso] Falha no provedor IA/9Router ({e}), tentando Gemini ou gerador local...")

    # 2. Tenta Gemini nativo se cliente disponível
    if client is not None:
        from google.genai import types

        partes: list = [prompt_txt]
        if imagem:
            partes.insert(0, types.Part.from_bytes(data=imagem[0], mime_type=imagem[1]))

        modelos_tentativa = []
        for m in [modelo, "gemini-3.6-flash", "gemini-3.5-flash", "gemini-3.8-flash", "gemini-3.1-flash-lite"]:
            if m and m not in modelos_tentativa:
                modelos_tentativa.append(m)

        ultimo_erro = None
        for mod_atual in modelos_tentativa:
            try:
                resp = client.models.generate_content(
                    model=mod_atual,
                    contents=partes,
                    config=types.GenerateContentConfig(
                        response_mime_type="application/json",
                        response_schema=Roteiro,
                        temperature=1.0,
                    ),
                )
                roteiro = resp.parsed if isinstance(resp.parsed, Roteiro) else Roteiro.model_validate_json(resp.text)
                if roteiro and roteiro.cenas:
                    if len(roteiro.cenas) < n:
                        complemento = gerar_teste(produto, n, len(ganchos_evitar) + 1, modo_loop=modo_loop)
                        roteiro.cenas.extend(complemento.cenas[len(roteiro.cenas):n])
                    while len(roteiro.cenas) < n:
                        roteiro.cenas.append(roteiro.cenas[-1].model_copy(deep=True))
                    roteiro.cenas = roteiro.cenas[:n]
                    return limpar_roteiro(roteiro, produto, modo_loop=modo_loop)
            except Exception as e:
                ultimo_erro = e
                print(f"   [aviso] Modelo {mod_atual} ocupou/indisponível ({str(e)[:70]}), tentando próximo Gemini gratuito...")

        print(f"   [aviso] Todos os modelos Gemini falharam ({ultimo_erro}), usando gerador local otimizado.")

    # 3. Fallback: gerador local sem IA
    reserva = gerar_teste(produto, n, len(ganchos_evitar) + 1, modo_loop=modo_loop)
    return limpar_roteiro(reserva, produto, modo_loop=modo_loop)


def gerar_teste(produto: dict, n: int, variacao: int, modo_loop: bool = False, _sem_filtro: bool = False) -> Roteiro:
    """Roteiro reserva (sem IA): falas curtas e diferentes por cena, feitas só com
    benefícios LIMPOS do produto, sem citar preço, estilo kinetic UGC POV hands-only."""
    nome = nome_curto(produto.get("produto", ""))
    detalhes = limpar_detalhes(produto.get("detalhes", ""))
    primeira = (nome.split() or [""])[0]
    plural = (primeira.isdigit() and primeira != "1") or primeira.endswith("s")
    beneficios = _beneficios(detalhes)
    if plural:
        beneficios = [b.replace("serve para", "servem para").replace("é feita de", "são feitas de") for b in beneficios]
    if not beneficios:  # a descrição não diz nada útil: fala neutra, sem inventar função
        beneficios = ["olha como fica na prática"]
    dor = _limpar_emojis(str(produto.get("dor") or "")).strip()
    # A "dor" às vezes já é uma pergunta-gancho ("Você ainda...?"): aí ela abre o vídeo.
    if dor.endswith("?") and len(dor.split()) <= 16 and "problema que" not in dor.lower():
        abertura = dor
    elif dor and not dor.endswith("?") and len(dor.split()) <= 12:
        abertura = f"Se você sofre com {dor.rstrip('.').lower()}, para tudo e olha isso."
    else:
        abertura = f"Para tudo: olha o que essas {nome} fazem." if nome.split()[0].isdigit() else f"Para tudo: olha o que esse {nome} faz."

    ganchos = ["Para de rolar e olha isso", "Ninguém me contou isso antes", "Testei e me surpreendi",
               "O achadinho que mudou minha rotina", "Você precisa ver isso"]
    gancho = ganchos[(variacao - 1) % len(ganchos)]

    falas = [_limitar_palavras(abertura)]
    falas.append(_limitar_palavras(f"Olha só: {beneficios[0]}."))
    if len(beneficios) > 1:
        falas.append(_limitar_palavras(f"E ainda {beneficios[1]}."))
    if modo_loop:
        final = "Segue o perfil e comenta EU QUERO para mais."
    else:
        final = "Clica no carrinho e garante o seu antes que acabe."
    # n cenas: abertura, demonstração(ões) e fechamento — sempre falas diferentes, NUNCA com preço.
    if n == 1:
        falas_cena = [_limitar_palavras(f"{abertura} {beneficios[0]}. {final}", 22)]
    else:
        meio = falas[1:][: max(0, n - 2)]
        while len(meio) < n - 2:
            meio.append(_limitar_palavras(f"Dá para usar todo dia: {beneficios[len(meio) % len(beneficios)]}."))
        falas_cena = [falas[0], *meio, _limitar_palavras(final)]
        if n == 2:
            falas_cena = [_limitar_palavras(f"{abertura} {beneficios[0]}.", 20), _limitar_palavras(final)]

    tomadas = [
        "Opening kinetic UGC POV shot: first-person perspective, hands holding and presenting the product from the reference image, dynamic slight push-in, bright natural daylight. Strictly hands and product only (no visible face, no head, no body).",
        "Hands-on kinetic demonstration: POV close-up of hands actively testing and demonstrating the product from the reference image in a real-life situation, showing material texture and seamless smooth operation. Strictly hands and product only.",
        "Action shot: first-person perspective hands interacting with the product from the reference image, demonstrating practical benefits and quality finish. Strictly hands and product only.",
        "Closing kinetic shot: first-person hands presenting the ready-to-use product from the reference image, dynamic angle, natural ambient lighting. Strictly hands and product only.",
    ]
    # maiúscula no começo e depois de ponto
    falas_cena = [_re.sub(r"([.!?]\s+)([a-zà-ú])", lambda m: m.group(1) + m.group(2).upper(), f[:1].upper() + f[1:])
                  for f in falas_cena]
    cenas = []
    for i, fala in enumerate(falas_cena):
        tomada = tomadas[0] if i == 0 else (tomadas[-1] if i == len(falas_cena) - 1 else tomadas[1 + (i - 1) % 2])
        cenas.append(Cena(fala=fala, prompt_veo=(
            f"Vertical 9:16, 10s, 30fps, kinetic UGC POV handheld smartphone video. {tomada} "
            f"Keep the exact product from the reference image ({nome}) with 100% visual fidelity: same shape, color, texture and size. "
            f"No on-screen text, no captions, no logos, no watermarks, no human faces. "
            f"Audio: a friendly young Brazilian woman says in Brazilian Portuguese: \"{fala}\". Natural ambient sound, no music."
        )))
    legenda_texto = (
        f"Achadinho aprovado: {nome} na prática. Segue e comenta!"
        if modo_loop else
        f"Testei {nome}: {beneficios[0]}. Clica no carrinho!"
    )
    r = Roteiro(
        gancho_tela=gancho,
        cenas=cenas,
        cta_tela="Segue para mais" if modo_loop else "Clica no carrinho",
        legenda=legenda_texto,
        hashtags=["#achadinhos", "#shopeevideo", "#utilidades"],
    )
    return r


# =============================================================================
# Limpeza de texto: a descrição do anúncio da Shopee vem cheia de emojis, passo a
# passo de compra, avisos de troca e tabela de medidas. Nada disso pode virar fala
# ou prompt de vídeo (foi o que gerou o roteiro "cheio de emoji" da print).
# =============================================================================
import re as _re

from fabrica.texto_utils import limpar_emojis as _limpar_emojis

_SIMBOLOS = _re.compile(r"[←-⇿①-⓿■-◿✀-➿　-〿！-～#*_|•·►▶▪◆✔✓❗❓]+")
_LIXO_VENDEDOR = _re.compile(
    r"(como comprar|passo.a.passo|selecione|adicion\w* ao carrinho|aten[cç][aã]o|troca|devolu|pedido|\bchat\b|"
    r"envio|enviamos|frete|garantia|nota fiscal|estoque|tamanhos? dispon|tabela|medidas|altura|largura|ombro|"
    r"comprimento|busto|cintura|quadril|seguir a loja|avalia[cç]|cupom|entre em contato|d[uú]vida|"
    r"compre|clique|mais de uma unidade|quantidade|\bsku\b|c[oó]digo)", _re.I)
_PALAVRAS_SEO = {
    "feminina", "feminino", "masculina", "masculino", "unissex", "blusa", "academia", "fitness", "treino", "manga",
    "original", "promoção", "promocao", "premium", "novo", "nova", "top", "envio", "imediato", "pronta", "entrega",
    "barato", "oferta", "lançamento", "lancamento", "atacado", "kit", "c/", "com", "de", "e", "para", "p/", "-", "|",
}


def limpar_detalhes(texto: str, max_chars: int = 170) -> str:
    """Fica só com frases de benefício/característica do produto, sem emoji nem papo de loja."""
    from fabrica.texto_utils import PADRAO_EMOJIS
    # emojis e símbolos viram QUEBRA de frase (eles separavam os itens do vendedor)
    t = _SIMBOLOS.sub("\n", PADRAO_EMOJIS.sub("\n", str(texto or "")))
    # títulos gritados no começo de um trecho ("4 CAMISETAS BABY LOOK DRY FIT Excelente…")
    t = _re.sub(r"(?m)^\s*(?:[A-ZÀ-Ú0-9]{2,}\s+){2,}[A-ZÀ-Ú0-9]{2,}\b\s*", "\n", t)
    partes = _re.split(r"(?<=[.!?;])\s+|\n+|\s{2,}", t)
    boas: list[str] = []
    for p in partes:
        p = _re.sub(r"\s+", " ", p).strip(" -–—:;,.")
        if len(p) < 10 or _LIXO_VENDEDOR.search(p):
            continue
        if p.isupper() and len(p) > 20:  # títulos gritados do vendedor
            continue
        if len(_re.findall(r"\d", p)) > 6:  # tabelas e medidas
            continue
        if p[:1].isupper() and not p[:2].isupper():
            p = p[0].lower() + p[1:]
        if p.lower() not in (b.lower() for b in boas):
            boas.append(p)
        if sum(len(b) for b in boas) >= max_chars:
            break
    texto_limpo = "; ".join(boas)
    if len(texto_limpo) > max_chars:
        texto_limpo = texto_limpo[:max_chars].rsplit(" ", 1)[0]
    return texto_limpo.rstrip(" ,;:-")


def nome_curto(nome: str, max_palavras: int = 5) -> str:
    """'4 Camisetas Feminina Blusa Academia Manga Dry Fit Fitness Treino' → '4 camisetas dry fit'."""
    palavras = _limpar_emojis(str(nome or "")).replace("/", " ").split()
    vistas: set[str] = set()
    saida: list[str] = []
    for p in palavras:
        chave = p.lower().strip(".,;:()[]")
        if not chave or chave in vistas or chave in _PALAVRAS_SEO:
            continue
        vistas.add(chave)
        saida.append(chave)
        if len(saida) >= max_palavras:
            break
    if len(saida) < 2:  # nome curto demais depois do filtro: usa as primeiras palavras originais
        saida = [p.lower() for p in palavras[:max_palavras]]
    return " ".join(saida) or "esse achadinho"


def _limitar_palavras(frase: str, maximo: int = 18) -> str:
    palavras = frase.split()
    if len(palavras) <= maximo:
        return frase.strip()
    return " ".join(palavras[:maximo]).rstrip(",;:") + "."


def _ate_virgula(trecho: str, maximo: int = 7) -> str:
    """Corta num ponto natural (vírgula/conjunção) em vez de no meio da frase."""
    palavras = trecho.strip().split()
    if len(palavras) <= maximo:
        return trecho.strip(" ,;.")
    corte = " ".join(palavras[:maximo])
    for sep in (",", " e ", " com ", " para "):
        if sep in corte:
            return corte.rsplit(sep, 1)[0].strip(" ,;.")
    return corte.strip(" ,;.")


def _beneficios(detalhes_limpos: str) -> list[str]:
    """Extrai frases faláveis: 'serve para X' e 'feita de Y'. Nunca inventa nada:
    se a descrição não disser, devolve vazio e a fala fica neutra."""
    texto = detalhes_limpos.lower()
    saida: list[str] = []
    uso = _re.search(r"\bpara (?:o |a |uso |a prática de |prática de )?([a-zà-ú][^;.]{4,80})", texto)
    if uso:
        saida.append("serve para " + _ate_virgula(uso.group(1), 7))
    mat = _re.search(r"\b(?:feit[ao]s? (?:em|de|com)|tecido|material)\s+([a-zà-ú][^;.,]{2,40})", texto)
    if mat:
        saida.append("é feita de " + _ate_virgula(mat.group(1), 4))
    return saida


def _remover_mencoes_preco(texto: str) -> str:
    """Garante que NENHUMA menção de preço ou valores em reais passe para o roteiro."""
    if not texto:
        return ""
    # Remove expressões como "e custa só 29 reais", "por apenas R$ 50,00", "custa 19 reais", "R$ 49,90"
    t = _re.sub(r"\b(?:e\s+)?(?:custa|custando|sai\s+por|por\s+apenas|apenas|só|so)\s+(?:r\$|\$)?\s*\d+(?:[.,]\d{1,2})?\s*(?:reais|centavos)?\.?", "", texto, flags=_re.I)
    t = _re.sub(r"(?:r\$|\$)\s*\d+(?:[.,]\d{1,2})?", "", t, flags=_re.I)
    t = _re.sub(r"\b\d+\s+reais\b", "", t, flags=_re.I)
    t = _re.sub(r"\s{2,}", " ", t).strip(" ,;.-")
    return t


def limpar_roteiro(r: "Roteiro", produto: dict, modo_loop: bool = False) -> "Roteiro":
    """Passa a resposta (IA ou reserva) por filtros rigorosos da skill ugc-ecommerce-prompt-creator:
    - Zero emojis em falas, telas e legendas.
    - Zero menção a preço de produtos em qualquer cena.
    - Prompts do Veo blindados (9:16 vertical, 10s, 30fps, kinetic UGC POV hands-and-product only, sem rostos, sem marcas d'água).
    - Legenda 100% SEO com limite estrito de menos de 150 caracteres.
    """
    reserva = gerar_teste(produto, len(r.cenas), 1, modo_loop=modo_loop, _sem_filtro=True)

    gancho = _limitar_palavras(_limpar_emojis(r.gancho_tela or ""), 6).rstrip(" .!?;:")
    r.gancho_tela = gancho or reserva.gancho_tela

    cta = _limitar_palavras(_limpar_emojis(r.cta_tela or ""), 6).rstrip(" .!?;:")
    r.cta_tela = cta or ("Segue para mais" if modo_loop else "Clica no carrinho")

    vistas: set[str] = set()
    for i, c in enumerate(r.cenas):
        # 1. Limpeza da fala: sem emojis, sem símbolos e SEM MENÇÃO DE PREÇO
        fala_limpa = _SIMBOLOS.sub(" ", _limpar_emojis(c.fala or "")).replace("  ", " ")
        fala_limpa = _remover_mencoes_preco(fala_limpa)
        fala_limpa = _limitar_palavras(fala_limpa, 22)
        if not fala_limpa or len(fala_limpa) < 8 or fala_limpa.lower() in vistas:
            fala_limpa = reserva.cenas[min(i, len(reserva.cenas) - 1)].fala
        vistas.add(fala_limpa.lower())
        c.fala = fala_limpa

        # 2. Blindagem e formatação do prompt Veo (Google Flow)
        p = _remover_mencoes_preco(_re.sub(r"\s+", " ", _SIMBOLOS.sub(" ", _limpar_emojis(c.prompt_veo or "")))).strip()
        p_lower = p.lower()
        if "9:16" not in p_lower:
            p = f"Vertical 9:16, 10s, 30fps. {p}"
        if "hands" not in p_lower or "face" not in p_lower:
            p = f"{p} Strictly hands and product only (no visible human faces, no heads, no full bodies)."
        if "watermark" not in p_lower:
            p = f"{p} No watermarks, no logos, no on-screen text, no UI icons."
        if "reference image" not in p_lower:
            nome_p = nome_curto(produto.get("produto", ""))
            p = f"{p} Keep the exact product from the reference image ({nome_p}) with 100% visual fidelity: same shape, color, texture and size."
        if "audio:" not in p_lower:
            p = f"{p} Audio: a friendly young Brazilian woman says in Brazilian Portuguese: \"{c.fala}\". Natural ambient sound, no music."
        c.prompt_veo = p

    # 3. Legenda e Hashtags: foco 100% SEO, ZERO emojis, estritamente < 150 caracteres
    leg = _remover_mencoes_preco(_limpar_emojis(r.legenda or "")).strip()
    if not leg:
        nome_p = nome_curto(produto.get("produto", ""))
        leg = f"Achadinho aprovado: {nome_p} na prática. Segue e comenta!" if modo_loop else f"Testei {nome_p} e aprovei. Clica no carrinho!"

    tags = []
    for t in (r.hashtags or ["#achadinhos", "#shopeevideo", "#utilidades"]):
        t_clean = _re.sub(r"[^\w#]", "", _limpar_emojis(t))
        if t_clean and not t_clean.startswith("#"):
            t_clean = f"#{t_clean}"
        if t_clean and t_clean not in tags:
            tags.append(t_clean)
    if not tags:
        tags = ["#achadinhos", "#shopeevideo", "#utilidades"]
    r.hashtags = tags[:4]

    tags_str = " ".join(r.hashtags)
    max_leg_len = 145 - len(tags_str)
    if max_leg_len < 30:
        r.hashtags = r.hashtags[:2]
        tags_str = " ".join(r.hashtags)
        max_leg_len = 145 - len(tags_str)
    if len(leg) > max_leg_len:
        leg = leg[:max_leg_len].rsplit(" ", 1)[0].rstrip(" ,;.-")
    r.legenda = leg

    return r
