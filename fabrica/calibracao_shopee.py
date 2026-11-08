"""Áreas opcionais para os passos conhecidos da agenda Shopee."""
from __future__ import annotations

import json
import re
import threading
from pathlib import Path

from app_celular.macros_prontas.gerar_macros import ETAPAS_SHOPEE_USB, VERSAO_CALIBRACAO
from fabrica import celular_adb
from fabrica.config import RAIZ

ARQ = RAIZ / "saida" / "calibracao_shopee.json"
PASSOS_PADRAO = [(id_, nome) for id_, nome in ETAPAS_SHOPEE_USB if id_]
PASSOS = {id_: nome for id_, nome in PASSOS_PADRAO}
LOCK = threading.Lock()


def _gravar(dados: dict) -> None:
    ARQ.parent.mkdir(parents=True, exist_ok=True)
    tmp = ARQ.with_suffix(".tmp")
    tmp.write_text(json.dumps(dados, ensure_ascii=False, indent=2), encoding="utf-8")
    tmp.replace(ARQ)


def carregar() -> dict:
    try:
        dados = json.loads(ARQ.read_text(encoding="utf-8"))
    except FileNotFoundError:
        dados = {"mapa": VERSAO_CALIBRACAO, "tela": [], "zonas": {}}
    if dados.get("mapa") != VERSAO_CALIBRACAO:
        raise ValueError("O mapa da Shopee mudou. Remova ou renomeie a calibração anterior antes de usar a agenda.")
    if "passos" not in dados or not isinstance(dados["passos"], list):
        dados["passos"] = [{"id": id_, "nome": nome, "padrao": True} for id_, nome in PASSOS_PADRAO]
    if "desativados" not in dados or not isinstance(dados["desativados"], list):
        dados["desativados"] = []
    passos_ids = {p["id"] for p in dados["passos"] if isinstance(p, dict) and p.get("id")}
    dados["zonas"] = {id_: zona for id_, zona in dados.get("zonas", {}).items() if id_ in passos_ids}
    if not dados["zonas"]:
        dados["tela"] = []
    return dados


def obter_passos_dict(dados: dict | None = None) -> dict[str, str]:
    if dados is None:
        dados = carregar()
    return {p["id"]: p["nome"] for p in dados.get("passos", []) if isinstance(p, dict) and p.get("id")}


def salvar(passo: str, tela: object, zona: object) -> dict:
    with LOCK:
        dados = carregar()
        passos_conhecidos = {p["id"]: p["nome"] for p in dados.get("passos", []) if isinstance(p, dict) and p.get("id")}
        passos_conhecidos.update(PASSOS)
        if passo not in passos_conhecidos:
            raise ValueError("Escolha uma função da agenda Shopee.")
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
        _gravar(dados)
        return dados


def adicionar_passo(nome: str, depois_de: str | None = None) -> dict:
    nome = (nome or "").strip()
    if not nome:
        raise ValueError("Informe o nome do clique a adicionar.")
    with LOCK:
        dados = carregar()
        import unicodedata, uuid
        slug = unicodedata.normalize("NFKD", nome).encode("ascii", "ignore").decode("ascii")
        slug = re.sub(r"[^a-z0-9]+", "_", slug.lower()).strip("_")[:16] or "clique"
        id_ = f"clique_{slug}_{uuid.uuid4().hex[:6]}"
        novo = {"id": id_, "nome": nome, "padrao": False}
        passos = list(dados.get("passos", []))
        idx = -1
        if depois_de:
            for i, p in enumerate(passos):
                if p.get("id") == depois_de:
                    idx = i
                    break
        if idx >= 0:
            passos.insert(idx + 1, novo)
        else:
            idx_fim = next((i for i, p in enumerate(passos) if p.get("id") == "rascunhos"), len(passos))
            passos.insert(idx_fim, novo)
        dados["passos"] = passos
        _gravar(dados)
        return dados


def remover_passo(passo_id: str) -> dict:
    passo_id = (passo_id or "").strip()
    if not passo_id:
        raise ValueError("Identificador de clique inválido.")
    with LOCK:
        dados = carregar()
        passos = list(dados.get("passos", []))
        alvo = next((p for p in passos if p.get("id") == passo_id), None)
        if not alvo:
            raise ValueError("Clique não encontrado na lista atual.")
        if len(passos) <= 1:
            raise ValueError("A sequência de cliques não pode ficar vazia.")
        passos = [p for p in passos if p.get("id") != passo_id]
        dados["passos"] = passos
        desativados = list(dados.get("desativados", []))
        if alvo.get("padrao") and passo_id not in desativados:
            desativados.append(passo_id)
        dados["desativados"] = desativados
        dados["zonas"].pop(passo_id, None)
        if not dados["zonas"]:
            dados["tela"] = []
        _gravar(dados)
        return dados


def mover_passo(passo_id: str, direcao: str = "descer") -> dict:
    passo_id = (passo_id or "").strip()
    with LOCK:
        dados = carregar()
        passos = list(dados.get("passos", []))
        idx = next((i for i, p in enumerate(passos) if p.get("id") == passo_id), -1)
        if idx < 0:
            raise ValueError("Clique não encontrado na lista atual.")
        novo_idx = idx - 1 if direcao == "subir" else idx + 1
        if 0 <= novo_idx < len(passos):
            passos[idx], passos[novo_idx] = passos[novo_idx], passos[idx]
            dados["passos"] = passos
            _gravar(dados)
        return dados


def restaurar_passos_padrao() -> dict:
    with LOCK:
        dados = carregar()
        dados["passos"] = [{"id": id_, "nome": nome, "padrao": True} for id_, nome in PASSOS_PADRAO]
        dados["desativados"] = []
        padrao_ids = {id_ for id_, _ in PASSOS_PADRAO}
        dados["zonas"] = {id_: z for id_, z in dados.get("zonas", {}).items() if id_ in padrao_ids}
        if not dados["zonas"]:
            dados["tela"] = []
        _gravar(dados)
        return dados



def estado_tela(serial: str) -> dict:
    """Resolução em retrato do Android e se a Shopee está em primeiro plano.

    A imagem em si vem da transmissão ao vivo (fabrica.espelho_android)."""
    janela = celular_adb._adb(["shell", "dumpsys", "window"], serial, timeout=5)
    tamanho = celular_adb._adb(["shell", "wm", "size"], serial, timeout=5)
    m = (re.search(r"Override size:\s*(\d+)x(\d+)", tamanho)
         or re.search(r"Physical size:\s*(\d+)x(\d+)", tamanho))
    if not m:
        raise ValueError("Não consegui ler a resolução do Android.")
    return {"tela": sorted((int(m[1]), int(m[2]))),
            "shopee": bool(re.search(r"mCurrentFocus=.*\bcom\.shopee\.br/", janela))}

