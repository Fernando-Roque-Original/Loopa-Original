"""Leitura e escrita da planilha produtos.csv (separador ';', abre direto no Excel)."""
from __future__ import annotations

import csv
from pathlib import Path

COLUNAS = [
    "produto", "preco", "dor", "detalhes", "foto", "link_shopee", "id_tiktok_shop",
    "comissao", "status", "variacoes_feitas", "link_afiliado", "link_afiliado_proprio", "pasta", "data", "obs",
]


def ler(caminho: Path) -> list[dict]:
    if not caminho.exists():
        return []
    with open(caminho, newline="", encoding="utf-8-sig") as f:
        linhas = list(csv.DictReader(f, delimiter=";"))
    for linha in linhas:
        for c in COLUNAS:
            linha[c] = (linha.get(c) or "").strip()
    return linhas


def salvar(caminho: Path, linhas: list[dict]) -> None:
    tmp = caminho.with_suffix(".tmp")
    with open(tmp, "w", newline="", encoding="utf-8-sig") as f:
        w = csv.DictWriter(f, fieldnames=COLUNAS, delimiter=";", extrasaction="ignore")
        w.writeheader()
        w.writerows(linhas)
    tmp.replace(caminho)
