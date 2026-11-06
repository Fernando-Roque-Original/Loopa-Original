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
        produto=produto["produto"],
        preco=produto["preco"] or "?",
        dor=produto["dor"] or "?",
        detalhes=produto["detalhes"] or "-",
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
                return roteiro
        except Exception as e:
            ultimo_erro = e
            print(f"   [aviso] Modelo {mod_atual} ocupou/indisponível ({str(e)[:70]}), tentando próximo Gemini gratuito...")

    print(f"   [aviso] Todos os modelos Gemini falharam ({ultimo_erro}), usando gerador local otimizado.")
    return gerar_teste(produto, n, len(ganchos_evitar) + 1, modo_loop=modo_loop)


def gerar_teste(produto: dict, n: int, variacao: int, modo_loop: bool = False) -> Roteiro:
    """Roteiro inteligente offline (usa os dados reais do produto quando sem GEMINI_API_KEY)."""
    nome = produto.get("produto", "esse achadinho").strip()
    dor = produto.get("dor", "perder tempo na rotina").strip()
    detalhes = produto.get("detalhes", "prático, portátil e super resistente").strip()
    preco = produto.get("preco", "39,90").strip()

    # Ganchos de alta curiosidade e retenção testados no TikTok Brasil
    ganchos_loop = [
        f"NUNCA MAIS passe raiva com isso!",
        f"Pare de jogar dinheiro fora!",
        f"Por que ninguém me contou isso antes?",
        f"O achadinho de R$ {preco} que salvou minha rotina!",
        f"Testei o viral da Shopee de R$ {preco}!",
        f"Eu tinha vergonha disso até descobrir essa solução!",
    ]
    gancho = ganchos_loop[(variacao - 1) % len(ganchos_loop)]

    # Fórmulas de fala UGC altamente conversacionais por nicho
    nome_l = nome.lower()
    if "seladora" in nome_l or "saco" in nome_l:
        fala_loop = f"...porque você também odeia abrir um salgadinho e ver que ele ficou murcho? Olha esse {nome} que lacra em 2 segundos e..."
    elif "escova" in nome_l or "limpeza" in nome_l:
        fala_loop = f"...porque cansaço de esfregar rejunte encardido na mão nunca mais! Essa {nome} tem 5 cabeças turbo que limpam tudo e..."
    elif "pelo" in nome_l or "pet" in nome_l:
        fala_loop = f"...porque quem tem cachorro ou gato sabe a luta com pelos no sofá! Esse {nome} autolimpante tira tudo na hora e..."
    elif "pasta" in nome_l or "dente" in nome_l:
        fala_loop = f"...porque pia bagunçada com pasta desperdiçada não dá mais! Esse {nome} dosa a quantidade certinha com um toque e..."
    elif "lumin" in nome_l or "led" in nome_l:
        fala_loop = f"...porque ninguém merece sofrer no escuro sem tomada por perto! Essa {nome} com sensor de presença gruda no ímã e..."
    elif "alho" in nome_l or "triturador" in nome_l or "processador" in nome_l:
        fala_loop = f"...porque mão com cheiro de alho e cebola nunca mais! Esse {nome} tritura o tempero inteiro em 5 segundos e..."
    else:
        fala_loop = f"...porque quem sofre com {dor} não imagina que o {nome} resolve em 3 segundos com {detalhes}, e o mais impressionante é..."


    if modo_loop:
        fala_loop = (
            f"...porque quem sofre com {dor} não imagina que o {nome} resolve em segundos "
            f"com {detalhes}, e o mais impressionante é..."
        )
        prompt_flow_loop = (
            f"Vertical 9:16 handheld smartphone UGC video in a bright modern Brazilian home. "
            f"Keep the exact product from the reference image ({nome}, {detalhes}) with 100% visual fidelity. "
            f"A person's hands actively demonstrate the product in real-time action solving '{dor}', with realistic "
            f"physical movement, natural daylight, shallow depth of field, and smooth camera motion that begins and "
            f"ends in a similar framing for a seamless loop. No on-screen text or watermarks. "
            f"A warm, enthusiastic young Brazilian woman narrates in natural Brazilian Portuguese: \"{fala_loop}\""
        )
        return Roteiro(
            gancho_tela=gancho,
            cenas=[
                Cena(
                    fala=fala_loop,
                    prompt_veo=prompt_flow_loop,
                )
                for _ in range(n)
            ],
            cta_tela="Segue e comenta EU QUERO",
            legenda=(
                f"Você também passava raiva com {dor}? 😱 Testei o {nome} ({detalhes}) e mudou minha rotina! "
                f"Segue o perfil e comenta EU QUERO que te mando onde achei!"
            ),
            hashtags=["#achadinhos", "#dicasdecasa", "#utilidadesdomesticas", "#achadinhosdashopee", "#tiktokmefezcomprar"],
        )

    fala_1 = f"Se você ainda sofre com {dor}, para tudo e olha o que esse {nome} faz na prática!"
    fala_2 = f"Ele tem {detalhes} e custa só {preco} reais! Toca no link da tela antes que acabe o estoque!"
    cenas_venda = [
        Cena(
            fala=fala_1,
            prompt_veo=(
                f"Vertical 9:16 handheld smartphone UGC video in a bright modern Brazilian home. "
                f"Keep the exact product from the reference image ({nome}) with 100% visual fidelity. "
                f"Dynamic close-up of a person's hands using the product in action to solve '{dor}', "
                f"showing realistic movement, texture, and immediate results. Natural lighting, no text or watermarks. "
                f"A friendly young Brazilian woman speaks in natural Brazilian Portuguese: \"{fala_1}\""
            ),
        ),
        Cena(
            fala=fala_2,
            prompt_veo=(
                f"Vertical 9:16 handheld smartphone UGC review video in a bright Brazilian home. "
                f"Keep the exact product from the reference image ({nome}) with 100% visual fidelity. "
                f"Smooth camera orbit and close-up highlighting the real features ({detalhes}) in action, "
                f"showing how practical and fast it is. Natural daylight, no on-screen text or watermarks. "
                f"The same friendly young Brazilian woman speaks in natural Brazilian Portuguese: \"{fala_2}\""
            ),
        ),
    ]
    if n == 1:
        fala_unica = f"Chega de sofrer com {dor}! O {nome} tem {detalhes} por apenas R$ {preco}. Garanta o seu no link!"
        cenas_venda = [
            Cena(
                fala=fala_unica,
                prompt_veo=(
                    f"Vertical 9:16 handheld smartphone UGC video in a bright modern Brazilian home. "
                    f"Keep the exact product from the reference image ({nome}) with 100% visual fidelity. "
                    f"A person's hands actively demonstrate the product solving '{dor}' ({detalhes}), "
                    f"with realistic motion and natural lighting. No text or watermarks. "
                    f"A friendly young Brazilian woman speaks in natural Brazilian Portuguese: \"{fala_unica}\""
                ),
            )
        ]
    while len(cenas_venda) < n:
        cenas_venda.append(cenas_venda[-1].model_copy(deep=True))
    return Roteiro(
        gancho_tela=gancho,
        cenas=cenas_venda[:n],
        cta_tela="Toca no carrinho / link da tela",
        legenda=(
            f"Chega de {dor}! 🔥 O {nome} ({detalhes}) está saindo por R$ {preco}. "
            f"Garanta o seu clicando no produto marcado no vídeo!"
        ),
        hashtags=["#achadinhos", "#shopeevideo", "#achadinhosdashopee", "#utilidades", "#desconto"],
    )
