"""Integração com a Open API oficial da Shopee Afiliados (Brasil).

- Gerar links curtos de afiliado (mutation generateShortLink)
- Buscar produtos mais vendidos/em alta com alta comissão (query productOfferV2)
"""
from __future__ import annotations

import hashlib
import json
import re
import time

import requests

URL_API = "https://open-api.affiliate.shopee.com.br/graphql"


def _executar(app_id: str, secret: str, query: str, variables: dict | None = None) -> dict:
    payload_dict: dict = {"query": query}
    if variables:
        payload_dict["variables"] = variables
    payload = json.dumps(payload_dict, separators=(",", ":"))
    ts = str(int(time.time()))
    assinatura = hashlib.sha256((app_id + ts + payload + secret).encode("utf-8")).hexdigest()
    headers = {
        "Content-Type": "application/json",
        "Authorization": f"SHA256 Credential={app_id}, Timestamp={ts}, Signature={assinatura}",
    }
    r = requests.post(URL_API, data=payload.encode("utf-8"), headers=headers, timeout=30)
    r.raise_for_status()
    dados = r.json()
    if dados.get("errors"):
        raise RuntimeError(f"Shopee API erro: {dados['errors']}")
    return dados.get("data", {})


def gerar_link(app_id: str, secret: str, url_produto: str, sub_ids: list[str]) -> str:
    sub_ids = [re.sub(r"[^A-Za-z0-9]", "", s)[:30] for s in sub_ids if s][:5]
    query = "mutation{generateShortLink(input:{originUrl:%s,subIds:%s}){shortLink}}" % (
        json.dumps(url_produto),
        json.dumps(sub_ids),
    )
    dados = _executar(app_id, secret, query)
    return dados["generateShortLink"]["shortLink"]


# productOfferV2 (Open API Shopee Afiliados). Referência pública:
# github.com/RenanGalvao/saapi (queries/product_offer_v2.py) e bcat95/shopee-aff.
#   sortType: 1 = relevância · 2 = MAIS VENDIDOS · 3 = preço ↓ · 4 = preço ↑ · 5 = MAIOR COMISSÃO
#   listType: 0 = todos · 1 = maior comissão · 2 = TOP PERFORMANCE · 3/4 = categoria · 5 = loja
# BUG antigo: pedia o campo `price` (não existe no V2 → a API devolvia erro) e
# usava sortType 5 achando que era "mais vendidos" (é "maior comissão").
ORDEM_MAIS_VENDIDOS = 2
ORDEM_MAIOR_COMISSAO = 5
LISTA_TODOS = 0
LISTA_TOP_PERFORMANCE = 2


def comissao_pct(no: dict) -> str:
    """commissionRate vem como fração ("0.14"); a planilha guarda porcentagem ("14")."""
    try:
        v = float(str(no.get("commissionRate") or "0").replace(",", "."))
    except ValueError:
        return ""
    if v <= 0:
        return ""
    v = v * 100 if v <= 1 else v
    return f"{v:.1f}".rstrip("0").rstrip(".")


def buscar_produtos_em_alta(
    app_id: str,
    secret: str,
    palavra_chave: str = "",
    limite: int = 10,
    ordenacao: int = ORDEM_MAIS_VENDIDOS,
    lista: int | None = None,
    pagina: int = 1,
) -> list[dict]:
    """Busca ofertas reais na Shopee Afiliados (vendas, nota, comissão, foto e link
    de afiliado pronto em `offerLink`). Cada nó ganha `price` = priceMin para
    manter compatibilidade com o código antigo."""
    if lista is None:
        lista = LISTA_TODOS if palavra_chave else LISTA_TOP_PERFORMANCE
    query = """
    query Ofertas($keyword: String, $limit: Int, $sortType: Int, $listType: Int, $page: Int) {
      productOfferV2(keyword: $keyword, listType: $listType, sortType: $sortType, page: $page, limit: $limit) {
        nodes {
          itemId shopId productName priceMin priceMax sales ratingStar
          commissionRate commission priceDiscountRate productLink offerLink imageUrl shopName
        }
      }
    }
    """
    variables = {
        "keyword": palavra_chave or None,
        "limit": min(50, max(1, limite)),
        "sortType": ordenacao,
        "listType": lista,
        "page": max(1, pagina),
    }
    dados = _executar(app_id, secret, query, variables)
    nos = dados.get("productOfferV2", {}).get("nodes", []) or []
    for no in nos:
        no.setdefault("price", no.get("priceMin") or no.get("priceMax") or "")
    return nos
