"""Agenda do TikTok: dia e hora de cada vídeo, controlados na Central.

Fluxo: você define a data de cada vídeo (ou distribui automático: N por dia nos horários
escolhidos) → "Agendar no TikTok" manda um vídeo por vez ao TikTok Studio do navegador da
Fábrica → a extensão preenche (vídeo, legenda, rótulo de IA), escolhe "Programar" com a
data/hora e clica em "Agendar" → a Central marca como agendado e passa ao próximo.

O TikTok só aceita agendar entre ~15 min e 10 dias à frente: o que estiver mais longe
fica "planejado" e é enviado depois (toque de novo em "Agendar no TikTok" nos dias seguintes).
"""
from __future__ import annotations

import json
import threading
import time
from datetime import date, datetime, timedelta
from pathlib import Path

from fabrica import config as cfgmod

ARQ = cfgmod.RAIZ / "saida" / "tiktok_agenda.json"
_LOCK = threading.Lock()

ANTECEDENCIA_MIN = timedelta(minutes=20)   # o TikTok exige pelo menos 15 min
JANELA_MAX = timedelta(days=10)            # e no máximo 10 dias
FMT = "%Y-%m-%d %H:%M"
CONFIG_PADRAO = {"por_dia": 1, "horarios": ["19:00", "12:00", "21:00"], "inicio": ""}


def _ler() -> dict:
    try:
        d = json.loads(ARQ.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError):
        d = {}
    d.setdefault("config", dict(CONFIG_PADRAO))
    d.setdefault("itens", {})
    return d


def _gravar(d: dict) -> None:
    ARQ.parent.mkdir(parents=True, exist_ok=True)
    tmp = ARQ.with_suffix(".tmp")
    tmp.write_text(json.dumps(d, ensure_ascii=False, indent=1), encoding="utf-8")
    tmp.replace(ARQ)


def _hora_valida(h: str) -> str:
    hh, mm = str(h).strip().split(":")
    hh, mm = int(hh), int(mm)
    if not (0 <= hh <= 23 and 0 <= mm <= 59):
        raise ValueError(f"horário inválido: {h}")
    mm = (mm // 5) * 5  # o relógio do TikTok anda de 5 em 5 minutos
    return f"{hh:02d}:{mm:02d}"


def normalizar_quando(quando: str) -> str:
    """'2026-11-09T19:03' ou '2026-11-09 19:03' → '2026-11-09 19:00' (múltiplo de 5 min)."""
    q = str(quando).strip().replace("T", " ")[:16]
    dt = datetime.strptime(q, FMT)
    return dt.replace(minute=(dt.minute // 5) * 5).strftime(FMT)


def config() -> dict:
    return _ler()["config"]


def salvar_config(por_dia: int, horarios: list[str], inicio: str = "") -> dict:
    por_dia = max(1, min(int(por_dia), 10))
    hs = sorted({_hora_valida(h) for h in horarios if str(h).strip()})
    if not hs:
        raise ValueError("Informe pelo menos um horário (ex.: 19:00).")
    if inicio:
        date.fromisoformat(inicio)
    with _LOCK:
        d = _ler()
        d["config"] = {"por_dia": por_dia, "horarios": hs, "inicio": inicio}
        _gravar(d)
    return d["config"]


def listar(candidatos: list[dict]) -> list[dict]:
    """candidatos = vídeos aprovados ainda não publicados no TikTok: {video_rel, id, produto, tiktok}."""
    itens = _ler()["itens"]
    saida = []
    for c in candidatos:
        it = itens.get(c["video_rel"], {})
        saida.append({**c, "quando": it.get("quando", ""), "status": it.get("status", "sem data"),
                      "detalhe": it.get("detalhe", "")})
    # itens já agendados que saíram da lista de candidatos (já marcados como postados)
    vistos = {c["video_rel"] for c in candidatos}
    for rel, it in itens.items():
        if rel not in vistos and it.get("status") == "agendado":
            saida.append({"video_rel": rel, "id": Path(rel).parent.name, "produto": it.get("produto", Path(rel).parent.name),
                          "tiktok": "agendado", **{k: it.get(k, "") for k in ("quando", "status", "detalhe")}})
    saida.sort(key=lambda x: (x["quando"] or "9999", x["id"]))
    return saida


def definir(video_rel: str, quando: str, produto: str = "") -> dict:
    with _LOCK:
        d = _ler()
        if not quando:
            d["itens"].pop(video_rel, None)
            _gravar(d)
            return {}
        q = normalizar_quando(quando)
        it = d["itens"].get(video_rel, {})
        if it.get("status") == "agendado":
            raise ValueError("Esse vídeo já foi agendado no TikTok: para mudar, edite em TikTok Studio → Publicações.")
        it.update({"quando": q, "status": "planejado", "detalhe": "", "produto": produto or it.get("produto", "")})
        d["itens"][video_rel] = it
        _gravar(d)
        return it


def distribuir(candidatos: list[dict], agora: datetime | None = None) -> int:
    """Dá data aos vídeos SEM data: N por dia nos horários da config, a partir do 1º horário livre."""
    agora = agora or datetime.now()
    with _LOCK:
        d = _ler()
        cfg = d["config"]
        por_dia, horarios = int(cfg.get("por_dia", 1)), list(cfg.get("horarios") or ["19:00"])
        dia = date.fromisoformat(cfg["inicio"]) if cfg.get("inicio") else agora.date()
        usados = {it["quando"] for it in d["itens"].values() if it.get("quando") and it.get("status") != "erro"}
        sem_data = [c for c in candidatos if not d["itens"].get(c["video_rel"], {}).get("quando")]
        n = 0
        while sem_data and n < 500:
            do_dia = [q for q in usados if q.startswith(dia.isoformat())]
            for h in horarios:
                if not sem_data or len(do_dia) >= por_dia:
                    break
                q = f"{dia.isoformat()} {h}"
                if q in usados or datetime.strptime(q, FMT) < agora + ANTECEDENCIA_MIN:
                    continue
                c = sem_data.pop(0)
                d["itens"][c["video_rel"]] = {"quando": q, "status": "planejado", "detalhe": "", "produto": c.get("produto", "")}
                usados.add(q)
                do_dia.append(q)
                n += 1
            dia += timedelta(days=1)
            if (dia - agora.date()).days > 365:
                break
        _gravar(d)
        return n


def proximo(agora: datetime | None = None) -> tuple[str, dict] | None:
    """Próximo vídeo planejado dentro da janela que o TikTok aceita (o mais cedo primeiro)."""
    agora = agora or datetime.now()
    itens = _ler()["itens"]
    prontos = []
    for rel, it in itens.items():
        if it.get("status") not in ("planejado", "enviando") or not it.get("quando"):
            continue
        q = datetime.strptime(it["quando"], FMT)
        if agora + ANTECEDENCIA_MIN <= q <= agora + JANELA_MAX:
            prontos.append((it["quando"], rel, it))
    if not prontos:
        return None
    prontos.sort()
    return prontos[0][1], prontos[0][2]


def atrasados(agora: datetime | None = None) -> list[str]:
    """Planejados cujo horário já passou (ou está perto demais): precisam de nova data."""
    agora = agora or datetime.now()
    return [rel for rel, it in _ler()["itens"].items()
            if it.get("status") in ("planejado", "enviando") and it.get("quando")
            and datetime.strptime(it["quando"], FMT) < agora + ANTECEDENCIA_MIN]


def marcar(video_rel: str, status: str, detalhe: str = "") -> None:
    with _LOCK:
        d = _ler()
        it = d["itens"].get(video_rel)
        if it is None:
            return
        it["status"] = status
        it["detalhe"] = str(detalhe)[:300]
        it["atualizado"] = time.time()
        _gravar(d)
