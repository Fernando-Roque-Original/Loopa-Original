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


def buscar_produtos_em_alta(
    app_id: str,
    secret: str,
    palavra_chave: str = "",
    limite: int = 10,
    ordenacao: int = 5,
) -> list[dict]:
    """Busca produtos na Shopee Afiliados.

    ordenacao: 5 = Mais Populares / Bombando, 2 = Maior Comissão, 1 = Recentes.
    """
    query = """
    query GetTrendingProducts($keyword: String, $limit: Int, $sortType: Int) {
      productOfferV2(
        keyword: $keyword,
        listType: 1,
        sortType: $sortType,
        page: 1,
        limit: $limit
      ) {
        nodes {
          itemId
          productName
          price
          sales
          ratingStar
          commissionRate
          commission
          productLink
          offerLink
          imageUrl
        }
      }
    }
    """
    variables = {
        "keyword": palavra_chave or None,
        "limit": min(50, max(1, limite)),
        "sortType": ordenacao,
    }
    dados = _executar(app_id, secret, query, variables)
    return dados.get("productOfferV2", {}).get("nodes", []) or []
