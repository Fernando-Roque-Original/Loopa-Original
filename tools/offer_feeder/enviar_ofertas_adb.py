#!/usr/bin/env python3
"""Alimentador opcional de ofertas via USB/ADB para o ShopeeMachine.

Lê qualquer catálogo local (JSON ou CSV) mantido pelo próprio operador,
remove automaticamente produtos esgotados/antigos/sem comissão usando
`offer_intelligence.py`, ranqueia as melhores oportunidades e envia o top N
para o aparelho conectado via ADB.

Uso:
    python3 tools/offer_feeder/enviar_ofertas_adb.py \\
        --input tools/offer_feeder/ofertas_exemplo.json \\
        --limit 5 \\
        --dry-run
"""
from __future__ import annotations

import argparse
import csv
import json
import subprocess
import sys
from pathlib import Path

from offer_intelligence import DEFAULT_MAX_STALE_HOURS, rank_and_select_offers

PACKAGE = "br.fabricaafiliados.autonomo"
ACTION_ENFILEIRAR = f"{PACKAGE}.OFERTA_EXTERNA_ENFILEIRAR"
RECEIVER = f"{PACKAGE}/.ExternalOfferReceiver"


def load_offers(path: Path) -> list[dict]:
    if path.suffix.lower() == ".csv":
        with path.open("r", encoding="utf-8-sig", newline="") as f:
            return [dict(row) for row in csv.DictReader(f)]
    data = json.loads(path.read_text(encoding="utf-8"))
    if isinstance(data, list):
        return data
    if isinstance(data, dict):
        for key in ("ofertas", "offers", "items", "produtos"):
            if isinstance(data.get(key), list):
                return data[key]
    raise ValueError("Formato JSON inválido: informe uma lista de ofertas ou chave 'ofertas'.")


def send_via_adb(shop_id: str, item_id: str, title: str, *, auto_start: bool = False, serial: str | None = None) -> None:
    cmd = ["adb"]
    if serial:
        cmd.extend(["-s", serial])
    cmd.extend([
        "shell", "am", "broadcast",
        "-a", ACTION_ENFILEIRAR,
        "-n", RECEIVER,
        "--es", "shop", shop_id,
        "--es", "item", item_id,
        "--es", "title", title,
        "--ez", "auto_start", "true" if auto_start else "false",
    ])
    res = subprocess.run(cmd, capture_output=True, text=True, check=False)
    if res.returncode != 0:
        raise RuntimeError(f"ADB falhou ({res.returncode}): {(res.stderr or res.stdout).strip()}")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Filtra, ranqueia e envia ofertas da Shopee ao celular via ADB.")
    parser.add_argument("--input", "-i", required=True, type=Path, help="Arquivo .json ou .csv com sua lista de ofertas.")
    parser.add_argument("--limit", "-n", type=int, default=5, help="Quantidade máxima de ofertas para enviar (padrão: 5).")
    parser.add_argument("--max-stale-hours", type=float, default=DEFAULT_MAX_STALE_HOURS, help="Idade máxima da oferta em horas (padrão: 48).")
    parser.add_argument("--check-live", action="store_true", help="Verifica disponibilidade HTTP da imagem antes de enviar.")
    parser.add_argument("--auto-start", action="store_true", help="Já autoriza início automático na fila do app (requer Modo Trabalho ativo).")
    parser.add_argument("--serial", default=None, help="Serial ADB específico (opcional quando há mais de um celular conectado).")
    parser.add_argument("--dry-run", action="store_true", help="Apenas mostra o ranking e os descartes sem enviar ao celular.")
    args = parser.parse_args(argv)

    raw_offers = load_offers(args.input)
    selected, rejected = rank_and_select_offers(
        raw_offers,
        limit=args.limit,
        max_stale_hours=args.max_stale_hours,
        check_live=args.check_live,
    )

    print(f"Analisadas: {len(raw_offers)} | Selecionadas: {len(selected)} | Descartadas: {len(rejected)}")
    for idx, item in enumerate(selected, start=1):
        ev = item["evaluation"]
        print(
            f"  #{idx} [Tier {ev['tier']} · {ev['complex_score']:5.1f} pts · {ev['subcategory']}] "
            f"{item['shop_id']}/{item['item_id']} — {item['title']}"
        )

    if rejected:
        print("\nDescartadas:")
        for rej in rejected:
            t = str(rej["offer"].get("produto") or rej["offer"].get("title") or "sem título")[:60]
            print(f"  - {t}: {rej['reason']}")

    if args.dry_run:
        print("\n[dry-run] Nada enviado ao aparelho.")
        return 0

    for item in selected:
        send_via_adb(
            item["shop_id"],
            item["item_id"],
            item["title"],
            auto_start=args.auto_start,
            serial=args.serial,
        )
        print(f"Enviado ao celular: {item['shop_id']}/{item['item_id']} ({item['title'][:50]})")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
