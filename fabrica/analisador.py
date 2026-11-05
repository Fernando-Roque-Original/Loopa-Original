"""Analisa produtos e extrai ganchos de venda usando Gemini.

Transforma título bruto de marketplace e imagem em:
- Nome curto e atraente
- Dor exata (o gancho que para o scroll no TikTok)
- Detalhes reais de funcionamento
"""
from __future__ import annotations

import mimetypes
import re
from pathlib import Path
from pydantic import BaseModel
import requests


class AnaliseProduto(BaseModel):
    nome_limpo: str
    dor_gancho: str
    detalhes_reais: str
    preco_estimado: str


PROMPT_ANALISE = """Você é um especialista em vendas no TikTok Shop e Shopee Vídeo (Brasil).
Analise as informações e a imagem deste produto de comércio eletrônico:

Título original: {titulo}
Preço original: {preco}
Detalhes adicionais: {detalhes}

Gere uma análise direta e comercial:
1. "nome_limpo": nome curto do produto (máx. 5 palavras), sem palavras de spam como "frete grátis", "promoção", etc.
2. "dor_gancho": a DOR, frustração ou problema cotidiano que esse produto resolve em 1 frase informal e chamativa (isso será o gancho do vídeo).
3. "detalhes_reais": 2 ou 3 características funcionais e reais do produto (ex: recarregável USB, material resistente, uso prático). NUNCA invente benefícios milagrosos ou de saúde.
4. "preco_estimado": formato "39,90" (se já veio no texto, limpe; se não veio, estime um valor realista entre 20 e 120).
"""


def analisar_produto(
    client,
    modelo_texto: str,
    titulo: str,
    preco: str = "",
    detalhes: str = "",
    imagem_path: Path | None = None,
) -> AnaliseProduto:
    from google.genai import types

    partes: list = []
    if imagem_path and imagem_path.exists():
        mime = mimetypes.guess_type(imagem_path.name)[0] or "image/jpeg"
        partes.append(types.Part.from_bytes(data=imagem_path.read_bytes(), mime_type=mime))

    texto = PROMPT_ANALISE.format(titulo=titulo, preco=preco or "não informado", detalhes=detalhes or "-")
    partes.append(texto)

    modelos = []
    for m in [modelo_texto, "gemini-3.6-flash", "gemini-3.5-flash", "gemini-3.8-flash", "gemini-3.1-flash-lite"]:
        if m and m not in modelos:
            modelos.append(m)

    for m in modelos:
        try:
            resp = client.models.generate_content(
                model=m,
                contents=partes,
                config=types.GenerateContentConfig(
                    response_mime_type="application/json",
                    response_schema=AnaliseProduto,
                    temperature=0.7,
                ),
            )
            if isinstance(resp.parsed, AnaliseProduto):
                return resp.parsed
            return AnaliseProduto.model_validate_json(resp.text)
        except Exception:
            continue
    return AnaliseProduto(
        nome_limpo=titulo[:40],
        dor_gancho="resolver tarefas do dia a dia com praticidade",
        detalhes_reais=detalhes or "portátil, resistente e prático",
        preco_estimado=preco or "39,90",
    )


def extrair_metadados_url(url: str) -> dict:
    """Extrai título e imagem principal de uma URL de anúncio via OpenGraph tags."""
    headers = {
        "User-Agent": (
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        ),
        "Accept-Language": "pt-BR,pt;q=0.9,en-US;q=0.8,en;q=0.7",
    }
    r = requests.get(url, headers=headers, timeout=20)
    r.raise_for_status()
    html = r.text

    def achar(padrao: str) -> str:
        m = re.search(padrao, html, re.IGNORECASE)
        return m.group(1).strip() if m else ""

    imagem = (
        achar(r'<meta[^>]+property=["\']og:image["\'][^>]+content=["\']([^"\']+)["\']')
        or achar(r'<meta[^>]+content=["\']([^"\']+)["\'][^>]+property=["\']og:image["\']')
        or achar(r'<meta[^>]+name=["\']twitter:image["\'][^>]+content=["\']([^"\']+)["\']')
    )
    titulo = (
        achar(r'<meta[^>]+property=["\']og:title["\'][^>]+content=["\']([^"\']+)["\']')
        or achar(r'<title>([^<]+)</title>')
    )
    preco = achar(r'["\']price["\']\s*:\s*["\']?([0-9.,]+)["\']?')

    return {
        "titulo": re.sub(r"\s+", " ", titulo).strip() or "Produto sem título",
        "imagem_url": imagem,
        "preco": preco,
        "url_original": url,
    }


def pesquisar_achadinhos_virais(client, modelo_texto: str, nicho: str = "casa e cozinha", quantidade: int = 5) -> list[dict]:
    """Usa o Gemini para sugerir produtos que estão em alta no TikTok Shop e Shopee Brasil."""
    prompt = f"""Liste {quantidade} produtos FÍSICOS de achadinhos virais que estão bombando em vendas no TikTok Shop Brasil e Shopee no nicho "{nicho}".
Critérios:
- Preço de venda entre R$ 25 e R$ 120.
- Extremamente visuais (demonstração óbvia em vídeo de 15 segundos).
- Produtos reais, fáceis de encontrar à venda.
- NÃO liste produtos médicos, emagrecimento, cosméticos com promessa milagrosa ou cópias de marcas.

Entregue em JSON estruturado com esta lista de objetos:
[
  {{
    "produto": "Nome curto comercial do produto",
    "preco": "Ex: 49,90",
    "dor": "Problema cotidiano bem específico que ele resolve (o gancho do vídeo)",
    "detalhes": "2 ou 3 características funcionais reais (ex: bateria USB, lâmina de inox, portátil)",
    "busca_imagem": "Termo em inglês simples para buscar foto de produto limpa no Google"
  }}
]
"""
    import json
    for m in [modelo_texto, "gemini-3.6-flash", "gemini-3.5-flash", "gemini-3.8-flash", "gemini-3.1-flash-lite"]:
        if not m:
            continue
        try:
            resp = client.models.generate_content(
                model=m,
                contents=[prompt],
                config={"response_mime_type": "application/json", "temperature": 0.8},
            )
            dados = json.loads(resp.text)
            if isinstance(dados, list) and dados:
                return dados
        except Exception:
            continue
    return []
