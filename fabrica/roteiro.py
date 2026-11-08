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


PROMPT = """Você é um dos maiores especialistas em roteiros UGC virais de alta conversão do TikTok Shop e Shopee Vídeo (Brasil).
Sua missão é criar roteiros com ritmo hipnótico, linguagem 100% natural brasileira de criador de conteúdo (sem tom robótico ou publicitário formal) e ganchos nos primeiros 2 segundos que impedem o usuário de rolar o feed.

Produto: {produto}
Preço: R$ {preco}
Dor/problema que resolve: {dor}
Detalhes reais do produto: {detalhes}
{nota_imagem}

Crie um vídeo vertical com EXATAMENTE {n} cenas de 8 segundos ({total}s no total), em português do Brasil,
tom informal de "achadinho".

ESTRUTURA DE ALTA CONVERSÃO (r/TikTokshop Framework):
- Comece NO MEIO DA AÇÃO (Result-First / Action-First): nada de "oi gente, hoje vou mostrar".
- Escolha 1 das 5 fórmulas de gancho comprovadas para abrir o vídeo:
  1. Lacuna de Curiosidade: "Quase ninguém usa isso do jeito certo..."
  2. Quebra de Padrão: "Parece proibido de tão prático, mas..."
  3. Opinião Impopular: "90% dos itens de casa são dinheiro jogado fora, menos esse."
  4. Desafio Direto: "Se você ainda sofre com {dor}, para agora."
  5. Atalho Inteligente: "O jeito mais preguiçoso de resolver {dor} em 3 segundos."
- Em seguida: agite o problema -> mostre o produto resolvendo sem esforço -> fale do custo-benefício -> chamada ("toca no carrinho laranja").

REGRAS OBRIGATÓRIAS:
- Não exagere nem invente funções, resultados, tamanho, cor ou material que o produto não tem.
- Não cite marcas de terceiros, celebridades ou influenciadores.
- Nada de promessas de saúde, emagrecimento, dinheiro fácil ou "milagre".
- Não diga "link na bio"; diga "carrinho laranja" ou "link do produto".
- NUNCA use emoji, símbolos, listas, números de tabela/medidas nem copie a descrição da loja na fala ou no prompt.
- Cada cena tem uma fala DIFERENTE: cena 1 = gancho/problema, meio = produto em ação, última = custo-benefício + chamada.
- Na fala, chame o produto de um jeito curto e natural (como uma pessoa falaria), nunca pelo título inteiro do anúncio.
{evitar}

Para cada cena:
- "fala": o que a narradora diz em PT-BR, no máximo 18 palavras (precisa caber em 8s).
- "prompt_veo": prompt EM INGLÊS para o gerador de vídeo Veo. Vertical 9:16, UGC filmado com celular, realista,
  luz natural, cena concreta (mãos ou pessoa usando o produto exatamente como na imagem de referência),
  movimento de câmera leve. Use a imagem anexada como referência principal e única do produto; não invente outro modelo. SEM texto na tela, SEM legendas, SEM logotipos. O produto deve manter
  exatamente a mesma aparência, cor e tamanho da referência. Termine SEMPRE com:
  Audio: {voz} says in Brazilian Portuguese: "<a fala da cena>". Natural ambient sound, no music.

Também gere:
- "gancho_tela": texto da tela nos primeiros 3s (máx. 6 palavras, sem emoji).
- "cta_tela": texto da tela no final (máx. 6 palavras, sem emoji), ex.: "Toca no carrinho laranja".
- "legenda": legenda do post (1 a 2 frases, PT-BR, convidando a comprar).
- "hashtags": exatamente 5 hashtags com #, incluindo #achadinhos.
"""

PROMPT_LOOP = """Você é especialista em vídeos virais de "Loop Perfeito" no TikTok Brasil (foco em bater 0 a 1.000 seguidores no nicho de achadinhos).

Produto em destaque: {produto}
Problema cotidiano que resolve: {dor}
Detalhes reais do produto: {detalhes}
{nota_imagem}

Crie um vídeo curto vertical em LOOP PERFEITO com EXATAMENTE {n} cena(s) de 8 segundos ({total}s no total), em português do Brasil.

ESTRUTURA DE LOOP PERFEITO (OBRIGATÓRIA):
- O final da última fala DEVE se conectar gramaticalmente com a primeira palavra da primeira fala, de modo que quem assiste não perceba onde o vídeo terminou e assista 2x seguidas!
  Exemplo de Loop:
  Início da fala: "...por isso todo mundo está trocando o jeito antigo por esse achadinho que resolve {dor} em segundos, e o motivo é simples: é..." -> volta pro início ("...por isso todo mundo...").
- Gere curiosidade imediata nos primeiros 2 segundos.
- Como a conta ainda está crescendo (0 a 1.000 seguidores), NÃO fale de preço nem de carrinho; foque na utilidade chocante do item e em fazer a pessoa SEGUIR o perfil e COMENTAR.

REGRAS OBRIGATÓRIAS:
- Não invente funções irreais, tamanho, cor ou material que o produto não tem.
- Nada de promessas de saúde, emagrecimento ou milagre.
- NUNCA use emoji, símbolos, listas, números de tabela/medidas nem copie a descrição da loja na fala ou no prompt.
- Cada cena tem uma fala DIFERENTE; chame o produto de um jeito curto e natural, nunca pelo título inteiro do anúncio.
{evitar}

Para cada cena:
- "fala": o que a narradora diz em PT-BR, entre 14 e 18 palavras, construída em loop infinito.
- "prompt_veo": prompt EM INGLÊS para o Veo. Vertical 9:16, UGC filmado com celular, realista, iluminação natural, mãos demonstrando o produto exatamente como na imagem de referência em ação contínua que favoreça visual loop. Use a imagem anexada como referência principal e única do produto; não invente outro modelo. SEM texto na tela, SEM logotipos. Termine SEMPRE com:
  Audio: {voz} says in Brazilian Portuguese: "<a fala da cena>". Natural ambient sound, no music.

Também gere:
- "gancho_tela": gancho de curiosidade nos primeiros 3s (máx. 6 palavras, sem emoji), ex.: "Para de fazer isso em casa" ou "Como eu não conhecia isso antes".
- "cta_tela": chamada para seguir/comentar (máx. 6 palavras, sem emoji), ex.: "Segue para mais achadinhos".
- "legenda": pergunta engajadora que incentive comentários (para responder em vídeo depois) + convite para seguir o perfil.
- "hashtags": exatamente 5 hashtags do nicho com #, incluindo #achadinhos.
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
        preco=produto["preco"] or "?",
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
    from google.genai import types

    partes: list = [_texto_prompt(produto, n, voz, ganchos_evitar, imagem is not None, modo_loop=modo_loop)]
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
    return gerar_teste(produto, n, len(ganchos_evitar) + 1, modo_loop=modo_loop)


def gerar_teste(produto: dict, n: int, variacao: int, modo_loop: bool = False, _sem_filtro: bool = False) -> Roteiro:
    """Roteiro reserva (sem Gemini): falas curtas e diferentes por cena, feitas só com
    benefícios LIMPOS do produto (sem emoji, sem passo a passo de compra, sem tabelas)."""
    nome = nome_curto(produto.get("produto", ""))
    detalhes = limpar_detalhes(produto.get("detalhes", ""))
    primeira = (nome.split() or [""])[0]
    plural = (primeira.isdigit() and primeira != "1") or primeira.endswith("s")
    beneficios = _beneficios(detalhes)
    if plural:
        beneficios = [b.replace("serve para", "servem para").replace("é feita de", "são feitas de") for b in beneficios]
    if not beneficios:  # a descrição não diz nada útil: fala neutra, sem inventar função
        beneficios = ["olha como fica na prática"]
    preco = str(produto.get("preco") or "").strip()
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
        final = "Segue o perfil e comenta EU QUERO que eu te mostro mais."
    elif preco:
        final = f"E custa só {preco} reais. Toca no carrinho laranja e garanta já."
    else:
        final = "Toca no carrinho laranja e garanta antes que acabe."
    # n cenas: abertura, demonstração(ões) e fechamento — sempre falas diferentes.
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
        "Opening shot: a young Brazilian woman holds the product from the reference image close to the camera, "
        "slight push-in, surprised and curious expression",
        "Hands-on demonstration: close-up of hands using the product from the reference image exactly as intended, "
        "showing texture and real details, gentle handheld movement",
        "Detail shot: slow orbit around the product from the reference image, then the woman uses it naturally "
        "in her routine",
        "Closing shot: the woman smiles at the camera holding the product from the reference image, "
        "points down toward the screen, warm and confident",
    ]
    # maiúscula no começo e depois de ponto
    falas_cena = [_re.sub(r"([.!?]\s+)([a-zà-ú])", lambda m: m.group(1) + m.group(2).upper(), f[:1].upper() + f[1:])
                  for f in falas_cena]
    cenas = []
    for i, fala in enumerate(falas_cena):
        tomada = tomadas[0] if i == 0 else (tomadas[-1] if i == len(falas_cena) - 1 else tomadas[1 + (i - 1) % 2])
        cenas.append(Cena(fala=fala, prompt_veo=(
            f"Vertical 9:16 handheld smartphone UGC video, bright modern Brazilian home, natural daylight. {tomada}. "
            f"Keep the exact product from the reference image ({nome}) with 100% visual fidelity: same shape, color and size. "
            f"No on-screen text, no captions, no logos. "
            f"Audio: a friendly young Brazilian woman says in Brazilian Portuguese: \"{fala}\". Natural ambient sound, no music."
        )))
    r = Roteiro(
        gancho_tela=gancho,
        cenas=cenas,
        cta_tela="Segue para mais achadinhos" if modo_loop else "Toca no carrinho laranja",
        legenda=(f"Você também precisava disso? Testei {nome} e aprovei. Segue o perfil e comenta EU QUERO!"
                 if modo_loop else f"Testei {nome} e aprovei: {beneficios[0]}. Toca no produto marcado no vídeo!"),
        hashtags=["#achadinhos", "#shopeevideo", "#achadinhosdashopee", "#utilidades", "#tiktokmefezcomprar"],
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


def limpar_roteiro(r: "Roteiro", produto: dict, modo_loop: bool = False) -> "Roteiro":
    """Passa a resposta (Gemini ou reserva) por um filtro: sem emoji nas falas e textos de
    tela, prompt do Veo sem símbolos e falas diferentes entre as cenas."""
    r.gancho_tela = _limitar_palavras(_limpar_emojis(r.gancho_tela), 7).rstrip(".")
    r.cta_tela = _limitar_palavras(_limpar_emojis(r.cta_tela), 7).rstrip(".")
    reserva = gerar_teste(produto, len(r.cenas), 1, modo_loop=modo_loop, _sem_filtro=True)
    vistas: set[str] = set()
    for i, c in enumerate(r.cenas):
        c.fala = _limitar_palavras(_SIMBOLOS.sub(" ", _limpar_emojis(c.fala)).replace("  ", " "), 22)
        if c.fala.lower() in vistas or len(c.fala) < 8:  # cena repetida: troca por uma fala diferente
            c.fala = reserva.cenas[min(i, len(reserva.cenas) - 1)].fala
            c.prompt_veo = reserva.cenas[min(i, len(reserva.cenas) - 1)].prompt_veo
        vistas.add(c.fala.lower())
        c.prompt_veo = _re.sub(r"\s+", " ", _SIMBOLOS.sub(" ", _limpar_emojis(c.prompt_veo))).strip()
        # O Veo precisa ser lembrado em TODA cena de copiar o produto da foto de referência.
        if "reference image" not in c.prompt_veo.lower():
            fidelidade = ("Keep the exact product from the reference image with 100% visual fidelity: same shape, color and size. "
                          "No on-screen text, no captions, no logos. ")
            c.prompt_veo = c.prompt_veo.replace("Audio:", fidelidade + "Audio:", 1) if "Audio:" in c.prompt_veo else c.prompt_veo + " " + fidelidade
    return r
