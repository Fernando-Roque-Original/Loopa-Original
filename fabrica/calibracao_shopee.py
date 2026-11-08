"""Áreas opcionais para os passos conhecidos da agenda Shopee."""
from __future__ import annotations

import json
import re
import struct
import threading
from pathlib import Path

from app_celular.macros_prontas.gerar_macros import ETAPAS_SHOPEE_USB, VERSAO_CALIBRACAO
from fabrica import celular_adb
from fabrica.config import RAIZ

ARQ = RAIZ / "saida" / "calibracao_shopee.json"
PASSOS = {id_: nome for id_, nome in ETAPAS_SHOPEE_USB if id_}
LOCK = threading.Lock()


def carregar() -> dict:
    try:
        dados = json.loads(ARQ.read_text(encoding="utf-8"))
    except FileNotFoundError:
        return {"mapa": VERSAO_CALIBRACAO, "tela": [], "zonas": {}}
    if dados.get("mapa") != VERSAO_CALIBRACAO:
        raise ValueError("O mapa da Shopee mudou. Remova ou renomeie a calibração anterior antes de usar a agenda.")
    dados["zonas"] = {id_: zona for id_, zona in dados["zonas"].items() if id_ in PASSOS}
    if not dados["zonas"]:
        dados["tela"] = []
    return dados


def salvar(passo: str, tela: object, zona: object) -> dict:
    if passo not in PASSOS:
        raise ValueError("Escolha uma função da agenda Shopee.")
    with LOCK:
        dados = carregar()
        if zona is None:
            dados["zonas"].pop(passo, None)
            if not dados["zonas"]:
                dados["tela"] = []
        else:
            if (not isinstance(tela, list) or len(tela) != 2
                    or not all(type(v) is int and 100 <= v <= 10000 for v in tela)
                    or tela[0] >= tela[1]):
                raise ValueError("Capture a tela em modo retrato antes de marcar.")
            if (not isinstance(zona, list) or len(zona) != 4
                    or not all(type(v) in {int, float} and 0 <= v <= 1 for v in zona)
                    or zona[2] - zona[0] < 0.008 or zona[3] - zona[1] < 0.008):
                raise ValueError("Desenhe um retângulo maior dentro da tela.")
            if dados["zonas"] and dados["tela"] != tela:
                raise ValueError("A resolução mudou. Remova as áreas anteriores antes de calibrar esta tela.")
            dados["tela"] = tela
            dados["zonas"][passo] = zona
        ARQ.parent.mkdir(parents=True, exist_ok=True)
        tmp = ARQ.with_suffix(".tmp")
        tmp.write_text(json.dumps(dados, ensure_ascii=False, indent=2), encoding="utf-8")
        tmp.replace(ARQ)
        return dados


def tela_shopee(serial: str) -> tuple[bytes, tuple[int, int]]:
    def shopee_em_foco() -> bool:
        saida = celular_adb._adb(["shell", "dumpsys", "window"], serial, timeout=5)
        return bool(re.search(r"mCurrentFocus=.*\bcom\.shopee\.br/", saida))

    if not shopee_em_foco():
        raise ValueError("Abra a Shopee no Android e deixe a tela que deseja marcar em primeiro plano.")
    png = celular_adb._adb(["exec-out", "screencap", "-p"], serial, timeout=8, binario=True)
    if not png.startswith(b"\x89PNG\r\n\x1a\n") or len(png) < 24 or not shopee_em_foco():
        raise ValueError("A tela mudou durante a captura. Tente novamente na Shopee.")
    return png, struct.unpack(">II", png[16:24])
