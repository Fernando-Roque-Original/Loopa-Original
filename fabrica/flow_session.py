"""Estado persistente e idempotente da fila de cenas do Google Flow."""
from __future__ import annotations

import json
import threading
import time
import uuid
from pathlib import Path
from typing import Any

from fabrica import config as cfgmod

RAIZ = cfgmod.RAIZ
SESSION_DIR = RAIZ / "saida" / "flow" / "sessoes"
ACTIVE_PATH = SESSION_DIR / "sessao_ativa.json"
SESSION_TTL_S = 24 * 60 * 60
MIN_SCENES = 1
MAX_SCENES = 24
TERMINAL_SESSION_STATES = {"encerrada", "concluida"}
_LOCK = threading.RLock()


def _agora() -> float:
    return time.time()


def _iso(ts: float | None = None) -> str:
    return time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(ts or _agora()))


def _novo_id() -> str:
    return f"flow-{int(_agora())}-{uuid.uuid4().hex[:8]}"


def _session_path(session_id: str) -> Path:
    seguro = "".join(c for c in str(session_id) if c.isalnum() or c in "-_")
    return SESSION_DIR / f"{seguro}.json"


def _salvar(sessao: dict[str, Any]) -> dict[str, Any]:
    SESSION_DIR.mkdir(parents=True, exist_ok=True)
    caminho = _session_path(sessao["session_id"])
    temporario = caminho.with_suffix(".tmp")
    temporario.write_text(json.dumps(sessao, ensure_ascii=False, indent=2), encoding="utf-8")
    temporario.replace(caminho)
    tmp_ativa = ACTIVE_PATH.with_suffix(".tmp")
    tmp_ativa.write_text(json.dumps(sessao, ensure_ascii=False, indent=2), encoding="utf-8")
    tmp_ativa.replace(ACTIVE_PATH)
    return sessao


def _normalizar(sessao: dict[str, Any]) -> dict[str, Any]:
    sessao.setdefault("events", [])
    sessao.setdefault("event_ids", [])
    sessao.setdefault("captured_clips", [])
    sessao.setdefault("observed_files", [])
    sessao.setdefault("last_error", "")
    sessao.setdefault("montage_started", False)
    sessao.setdefault("montage_finished", False)
    sessao.setdefault("current_scene", 0)
    sessao.setdefault("auto", False)
    sessao.setdefault("scene_count", len(sessao.get("scenes", [])) or 1)
    cenas = sessao.setdefault("scenes", [])
    while len(cenas) < int(sessao["scene_count"]):
        cenas.append({"idx": len(cenas), "state": "pendente", "filename": "", "duration_s": 0, "error": ""})
    for idx, cena in enumerate(cenas):
        cena.setdefault("idx", idx)
        cena.setdefault("state", "pendente")
        cena.setdefault("filename", "")
        cena.setdefault("duration_s", 0)
        cena.setdefault("error", "")
        cena.setdefault("updated_at", sessao.get("updated_at", sessao.get("created_at", _iso())))
    return sessao


def _carregar_caminho(caminho: Path) -> dict[str, Any] | None:
    try:
        if not caminho.exists():
            return None
        dados = json.loads(caminho.read_text(encoding="utf-8"))
        return _normalizar(dados) if isinstance(dados, dict) else None
    except json.JSONDecodeError:
        # Mantém a sessão visível para recuperação manual, em vez de fazê-la desaparecer.
        recuperada = _normalizar({
            "session_id": _novo_id(),
            "projeto_id": "",
            "scene_count": 1,
            "current_scene": 0,
            "status": "encerrada",
            "created_at": _iso(),
            "updated_at": _iso(),
            "started_at_epoch": _agora(),
            "scenes": [{"idx": 0, "state": "erro", "filename": "", "duration_s": 0, "error": "Arquivo da sessão corrompido; inicie uma nova fila."}],
            "last_error": "Arquivo da sessão corrompido; inicie uma nova fila.",
        })
        if caminho == ACTIVE_PATH:
            _salvar(recuperada)
        return recuperada
    except Exception:
        return None


def carregar(session_id: str | None = None) -> dict[str, Any] | None:
    with _LOCK:
        if session_id is not None and not str(session_id).strip():
            return None
        sessao = _carregar_caminho(_session_path(session_id)) if session_id else _carregar_caminho(ACTIVE_PATH)
        if not sessao:
            return None
        if sessao.get("status") not in TERMINAL_SESSION_STATES:
            idade = _agora() - float(sessao.get("started_at_epoch") or 0)
            if idade > SESSION_TTL_S:
                sessao["status"] = "encerrada"
                sessao["last_error"] = "Sessão expirada após 24 horas sem conclusão."
                sessao["updated_at"] = _iso()
                _salvar(sessao)
                return None
        return sessao


def iniciar(projeto_id: str, scene_count: int, cenas: list[dict[str, Any]] | None = None,
            auto: bool = False) -> dict[str, Any]:
    """Cria a fila de cenas. `auto=True` libera a extensão para gerar cada cena
    sozinha no Google Flow (sem clicar em nada); `False` = só modo guiado."""
    projeto_id = str(projeto_id or "").strip()
    if not projeto_id:
        raise ValueError("projeto_id é obrigatório")
    try:
        scene_count = max(MIN_SCENES, min(MAX_SCENES, int(scene_count)))
    except (TypeError, ValueError):
        scene_count = MIN_SCENES
    with _LOCK:
        ativa = carregar()
        if ativa and ativa.get("status") not in TERMINAL_SESSION_STATES:
            if ativa.get("projeto_id") == projeto_id:
                if auto and not ativa.get("auto"):
                    ativa["auto"] = True
                    ativa["updated_at"] = _iso()
                    _salvar(ativa)
                return {"ok": True, "session": ativa, "reused": True}
            return {"ok": False, "conflict": True, "session": ativa, "erro": "Já existe uma sessão Flow ativa."}
        agora = _agora()
        lista_cenas = []
        for idx in range(scene_count):
            origem = cenas[idx] if cenas and idx < len(cenas) else {}
            lista_cenas.append({
                "idx": idx,
                "state": "preparando" if idx == 0 else "pendente",
                "filename": "",
                "duration_s": 0,
                "error": "",
                "fala": origem.get("fala", "") if isinstance(origem, dict) else "",
            })
        sessao = {
            "session_id": _novo_id(),
            "projeto_id": projeto_id,
            "scene_count": scene_count,
            "current_scene": 0,
            "status": "ativa",
            "auto": bool(auto),
            "created_at": _iso(agora),
            "updated_at": _iso(agora),
            "started_at_epoch": agora,
            "scenes": lista_cenas,
            "events": [],
            "event_ids": [],
            "observed_files": [],
            "captured_clips": [],
            "last_error": "",
            "montage_started": False,
            "montage_finished": False,
        }
        _salvar(sessao)
        return {"ok": True, "session": sessao, "reused": False}


def _achar_cena(sessao: dict[str, Any], scene_idx: int) -> dict[str, Any]:
    cenas = sessao.get("scenes", [])
    if scene_idx < 0 or scene_idx >= len(cenas):
        raise ValueError("cena_idx fora do pacote atual")
    return cenas[scene_idx]


def registrar_evento(
    session_id: str,
    tipo: str,
    scene_idx: int | None = None,
    event_id: str | None = None,
    filename: str = "",
    duration_s: float | int = 0,
    detalhe: str = "",
) -> dict[str, Any]:
    with _LOCK:
        sessao = carregar(session_id)
        if not sessao:
            raise ValueError("Sessão Flow não encontrada ou expirada")
        event_id = str(event_id or f"{tipo}-{scene_idx}-{filename}-{int(_agora() * 1000)}")
        if event_id in sessao.get("event_ids", []):
            return {"ok": True, "idempotente": True, "session": sessao}
        idx = sessao.get("current_scene", 0) if scene_idx is None else int(scene_idx)
        if tipo not in {"montagem_iniciada", "montagem_concluida", "montagem_erro", "sessao_erro"}:
            cena = _achar_cena(sessao, idx)
            # A extensão observa a tela do Flow e pode reenviar o mesmo estado
            # várias vezes enquanto o botão continua visível. Não transforme
            # esses pulsos em dezenas de eventos nem faça a fila parecer presa.
            if tipo == "geracao_iniciada" and cena.get("state") in {"gerando", "baixando"}:
                return {"ok": True, "idempotente": True, "session": sessao}
            if tipo == "download_iniciado" and cena.get("state") == "baixando":
                return {"ok": True, "idempotente": True, "session": sessao}
        agora = _iso()
        if tipo == "geracao_iniciada":
            cena["state"] = "gerando"
            sessao["current_scene"] = idx
        elif tipo == "download_iniciado":
            cena["state"] = "baixando"
        elif tipo == "clip_capturado":
            cena["state"] = "capturado"
            cena["filename"] = str(filename or "")
            cena["duration_s"] = round(float(duration_s or 0), 2)
            cena["error"] = ""
            if filename and filename not in sessao["captured_clips"]:
                sessao["captured_clips"].append(filename)
            prox = next((c["idx"] for c in sessao["scenes"] if c.get("state") != "capturado"), None)
            if prox is None:
                sessao["status"] = "pronta_para_montagem"
                sessao["current_scene"] = max(0, len(sessao["scenes"]) - 1)
            else:
                sessao["current_scene"] = prox
                sessao["scenes"][prox]["state"] = "preparando"
        elif tipo == "erro_cena":
            cena["state"] = "erro"
            cena["error"] = str(detalhe or "Falha no Flow")
            sessao["last_error"] = cena["error"]
        elif tipo == "retry_cena":
            cena["state"] = "preparando"
            cena["error"] = ""
            sessao["current_scene"] = idx
            sessao["last_error"] = ""
        elif tipo == "montagem_iniciada":
            if sessao.get("montage_started"):
                return {"ok": True, "idempotente": True, "session": sessao}
            sessao["montage_started"] = True
            sessao["status"] = "montando"
        elif tipo == "montagem_concluida":
            sessao["montage_finished"] = True
            sessao["status"] = "concluida"
        elif tipo == "montagem_erro":
            sessao["status"] = "erro"
            sessao["last_error"] = str(detalhe or "Falha na montagem")
        elif tipo == "sessao_erro":
            sessao["status"] = "erro"
            sessao["last_error"] = str(detalhe or "Falha na sessão")
        else:
            raise ValueError(f"Evento Flow desconhecido: {tipo}")
        sessao["event_ids"].append(event_id)
        sessao["event_ids"] = sessao["event_ids"][-200:]
        sessao["events"].append({"id": event_id, "tipo": tipo, "scene_idx": idx, "filename": filename, "at": agora, "detalhe": detalhe})
        sessao["events"] = sessao["events"][-200:]
        sessao["updated_at"] = agora
        _salvar(sessao)
        return {"ok": True, "idempotente": False, "session": sessao}


def marcar_arquivo_observado(session_id: str, caminho: str) -> bool:
    with _LOCK:
        sessao = carregar(session_id)
        if not sessao:
            return False
        if caminho in sessao["observed_files"]:
            return False
        sessao["observed_files"].append(caminho)
        sessao["observed_files"] = sessao["observed_files"][-200:]
        sessao["updated_at"] = _iso()
        _salvar(sessao)
        return True


def avancar(session_id: str, scene_idx: int | None = None) -> dict[str, Any]:
    """Seleciona explicitamente a próxima cena sem apagar clipes capturados."""
    with _LOCK:
        sessao = carregar(session_id)
        if not sessao:
            raise ValueError("Sessão Flow não encontrada ou expirada")
        atual = int(sessao.get("current_scene", 0)) if scene_idx is None else int(scene_idx)
        prox = next((c["idx"] for c in sessao.get("scenes", []) if c.get("idx", 0) > atual and c.get("state") != "capturado"), None)
        if prox is None:
            return {"ok": True, "session": sessao, "fim": True}
        sessao["current_scene"] = prox
        sessao["scenes"][prox]["state"] = "preparando"
        sessao["scenes"][prox]["error"] = ""
        sessao["updated_at"] = _iso()
        _salvar(sessao)
        return {"ok": True, "session": sessao, "fim": False}


def encerrar(session_id: str, motivo: str = "Encerrada pelo usuário") -> dict[str, Any]:
    with _LOCK:
        sessao = carregar(session_id)
        if not sessao:
            return {"ok": True, "session": None}
        sessao["status"] = "encerrada"
        sessao["last_error"] = motivo
        sessao["updated_at"] = _iso()
        _salvar(sessao)
        return {"ok": True, "session": sessao}


def precisa_montagem(sessao: dict[str, Any] | None) -> bool:
    if not sessao or sessao.get("montage_started"):
        return False
    return bool(sessao.get("scenes")) and all(c.get("state") == "capturado" for c in sessao["scenes"])


def resumo(sessao: dict[str, Any] | None) -> dict[str, Any]:
    if not sessao:
        return {"ativa": False, "session": None}
    return {"ativa": sessao.get("status") not in TERMINAL_SESSION_STATES, "session": sessao}

