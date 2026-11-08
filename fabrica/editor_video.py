"""Editor rápido do vídeo (Central Simples → Revisar → ✂️ Editar vídeo).

Dois níveis, sempre sem gastar créditos:
  1. Vídeo final (rápido, sem remontar): cortar início/fim e suavizar o som no fim.
     Trabalha sempre a partir de uma cópia do original (video_final_original.mp4),
     então dá para refazer ou desfazer quantas vezes quiser.
  2. Por cena (remonta ~1 min): cortar início/fim de cada clipe e escolher o som da
     cena (áudio do Flow, voz narrada ou mudo). Fica salvo em edicao.json e a
     montagem (fabrica.finalizar) aplica antes de juntar: legendas e chamada final
     se reposicionam sozinhas.
"""
from __future__ import annotations

import json
import shutil
import subprocess
from pathlib import Path

ARQ_EDICAO = "edicao.json"
ORIGINAL = "video_final_original.mp4"
AUDIOS_CENA = {"padrao", "original", "narrado", "mudo"}


def duracao(caminho: Path) -> float:
    try:
        out = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(caminho)],
                             capture_output=True, text=True, timeout=30).stdout.strip()
        return round(float(out), 2)
    except (ValueError, OSError, subprocess.SubprocessError):
        return 0.0


def ler_edicao(pasta: Path) -> dict:
    try:
        return json.loads((pasta / ARQ_EDICAO).read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError):
        return {}


def salvar_edicao(pasta: Path, dados: dict) -> None:
    (pasta / ARQ_EDICAO).write_text(json.dumps(dados, ensure_ascii=False, indent=2), encoding="utf-8")


def _num(v, padrao: float | None = None) -> float | None:
    try:
        return max(0.0, float(str(v).replace(",", ".")))
    except (TypeError, ValueError):
        return padrao


def _run(cmd: list[str]) -> None:
    r = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="replace")
    if r.returncode != 0:
        raise RuntimeError("FFmpeg falhou: " + (r.stderr or "")[-400:])


# ------------------------------------------------------------- vídeo final
def editar_final(video: Path, inicio: float = 0.0, fim: float | None = None, suavizar: bool = True) -> dict:
    """Corta o vídeo final entre `inicio` e `fim` (segundos) a partir do ORIGINAL guardado."""
    pasta = video.parent
    original = pasta / ORIGINAL
    if not original.exists():
        shutil.copy2(video, original)
    total = duracao(original)
    ini = min(_num(inicio, 0.0) or 0.0, max(0.0, total - 1))
    fim_ = _num(fim, None)
    fim_ = total if not fim_ or fim_ > total else fim_
    if fim_ - ini < 1.0:
        raise ValueError("O trecho que sobra precisa ter pelo menos 1 segundo.")
    dur = round(fim_ - ini, 3)
    filtros_a = []
    if suavizar:
        filtros_a.append(f"afade=t=out:st={max(0.0, dur - 0.4):.3f}:d=0.4")
        if ini > 0:
            filtros_a.append("afade=t=in:st=0:d=0.15")
    tmp = pasta / "video_final_editando.mp4"
    cmd = ["ffmpeg", "-y", "-ss", f"{ini:.3f}", "-i", str(original), "-t", f"{dur:.3f}",
           "-c:v", "libx264", "-preset", "veryfast", "-crf", "19", "-pix_fmt", "yuv420p"]
    if filtros_a:
        cmd += ["-af", ",".join(filtros_a)]
    cmd += ["-c:a", "aac", "-b:a", "160k", "-movflags", "+faststart", str(tmp)]
    _run(cmd)
    tmp.replace(video)
    dados = ler_edicao(pasta)
    dados["final"] = {"inicio": round(ini, 2), "fim": round(fim_, 2), "suavizar": bool(suavizar), "duracao_original": total}
    salvar_edicao(pasta, dados)
    return {"ok": True, "duracao": duracao(video), "original": total}


def desfazer_final(video: Path) -> dict:
    pasta = video.parent
    original = pasta / ORIGINAL
    if original.exists():
        shutil.copy2(original, video)
        original.unlink()
    dados = ler_edicao(pasta)
    dados.pop("final", None)
    salvar_edicao(pasta, dados)
    return {"ok": True, "duracao": duracao(video)}


# ------------------------------------------------------------- por cena
def salvar_cenas(pasta: Path, cenas: list[dict]) -> dict:
    """Guarda cortes e som por cena. Cena = {n, inicio, fim, audio}."""
    limpas = {}
    for c in cenas or []:
        try:
            n = int(c.get("n"))
        except (TypeError, ValueError):
            continue
        audio = str(c.get("audio") or "padrao")
        ini = _num(c.get("inicio"), 0.0) or 0.0
        fim = _num(c.get("fim"), None)
        if audio not in AUDIOS_CENA:
            audio = "padrao"
        if ini <= 0 and not fim and audio == "padrao":
            continue  # sem mudança nesta cena
        limpas[str(n)] = {"inicio": round(ini, 2), "fim": round(fim, 2) if fim else None, "audio": audio}
    dados = ler_edicao(pasta)
    dados["cenas"] = limpas
    dados.pop("final", None)  # o vídeo vai ser remontado: corte do final antigo não vale mais
    salvar_edicao(pasta, dados)
    return limpas


def preparar_clipe(bruto: Path, n: int, pasta: Path) -> tuple[Path, str]:
    """Aplica o corte da cena `n` (se houver) e devolve (clipe, áudio da cena)."""
    edicao = (ler_edicao(pasta).get("cenas") or {}).get(str(n)) or {}
    audio = edicao.get("audio", "padrao")
    ini = _num(edicao.get("inicio"), 0.0) or 0.0
    fim = _num(edicao.get("fim"), None)
    if ini <= 0 and not fim:
        return bruto, audio
    total = duracao(bruto)
    fim = total if not fim or fim > total else fim
    if fim - ini < 0.8:
        return bruto, audio
    destino = pasta / f"corte_{n}.mp4"
    _run(["ffmpeg", "-y", "-ss", f"{ini:.3f}", "-i", str(bruto), "-t", f"{fim - ini:.3f}",
          "-c:v", "libx264", "-preset", "veryfast", "-crf", "17", "-c:a", "aac", "-b:a", "192k", str(destino)])
    return destino, audio


# ============================================================= Estúdio (linha do tempo)
# Plano de edição salvo em edicao.json["timeline"] (ideia do OpenMontage: um plano
# declarativo vira o vídeo final). Formato:
#   {"clipes": [{"cena": 1, "inicio": 0.0, "fim": 6.5, "audio": "padrao|original|narrado|mudo",
#                "volume": 1.0, "fade_in": 0.0, "fade_out": 0.3}, ...],
#    "musica": {"id": "01_ritmo...", "volume": 0.08}, "gancho": "...", "cta": "...",
#    "legenda": "karaoke|ambos|gancho_topo|limpo"}
PASTA_ESTUDIO = "estudio"


def gerar_midias_estudio(pasta: Path, clipes: list[Path]) -> list[dict]:
    """Para cada clipe: tira de miniaturas (filmstrip) e forma de onda do áudio (PNG).
    Ficam em cache em <pasta>/estudio/ e só são refeitas se o clipe mudar."""
    destino = pasta / PASTA_ESTUDIO
    destino.mkdir(exist_ok=True)
    saida = []
    for n, clipe in enumerate(clipes, start=1):
        dur = duracao(clipe)
        thumbs = destino / f"thumbs_{n}.jpg"
        wave = destino / f"wave_{n}.png"
        mtime = clipe.stat().st_mtime
        quadros = 10
        if not thumbs.exists() or thumbs.stat().st_mtime < mtime:
            fps = quadros / max(dur, 0.5)
            _run(["ffmpeg", "-y", "-i", str(clipe), "-vf", f"fps={fps:.4f},scale=72:128:force_original_aspect_ratio=increase,crop=72:128,tile={quadros}x1",
                  "-frames:v", "1", "-q:v", "4", str(thumbs)])
        if not wave.exists() or wave.stat().st_mtime < mtime:
            try:
                _run(["ffmpeg", "-y", "-i", str(clipe), "-filter_complex",
                      "aformat=channel_layouts=mono,showwavespic=s=1200x90:colors=0x34D399:scale=sqrt", "-frames:v", "1", str(wave)])
            except RuntimeError:  # clipe sem áudio
                _run(["ffmpeg", "-y", "-f", "lavfi", "-i", "color=c=0x00000000:s=1200x90", "-frames:v", "1", str(wave)])
        saida.append({"cena": n, "duracao": dur, "thumbs": thumbs, "wave": wave, "quadros": quadros})
    return saida


def salvar_timeline(pasta: Path, timeline: dict, duracoes: dict[int, float]) -> dict:
    """Valida e guarda o plano do Estúdio."""
    clipes = []
    for c in (timeline or {}).get("clipes", [])[:40]:
        try:
            cena = int(c.get("cena"))
        except (TypeError, ValueError):
            continue
        if cena not in duracoes:
            continue
        total = duracoes[cena]
        ini = min(_num(c.get("inicio"), 0.0) or 0.0, max(0.0, total - 0.3))
        fim = _num(c.get("fim"), total) or total
        fim = min(max(fim, ini + 0.3), total)
        audio = c.get("audio") if c.get("audio") in AUDIOS_CENA else "padrao"
        clipes.append({
            "cena": cena, "inicio": round(ini, 2), "fim": round(fim, 2), "audio": audio,
            "volume": round(min(2.0, max(0.0, _num(c.get("volume"), 1.0) or 0.0)), 2),
            "fade_in": round(min(2.0, _num(c.get("fade_in"), 0.0) or 0.0), 2),
            "fade_out": round(min(2.0, _num(c.get("fade_out"), 0.0) or 0.0), 2),
        })
    if not clipes:
        raise ValueError("A linha do tempo ficou vazia: deixe pelo menos um clipe.")
    musica = (timeline or {}).get("musica") or {}
    plano = {
        "clipes": clipes,
        "musica": {"id": str(musica.get("id") or ""), "volume": round(min(0.5, max(0.0, _num(musica.get("volume"), 0.08) or 0.0)), 3)},
        "gancho": str((timeline or {}).get("gancho") or "")[:140],
        "cta": str((timeline or {}).get("cta") or "")[:140],
        "legenda": (timeline or {}).get("legenda") if (timeline or {}).get("legenda") in {"karaoke", "ambos", "gancho_topo", "limpo"} else "karaoke",
    }
    dados = ler_edicao(pasta)
    dados["timeline"] = plano
    dados.pop("final", None)
    dados.pop("cenas", None)  # o Estúdio substitui o ajuste simples por cena
    salvar_edicao(pasta, dados)
    return plano


def preparar_timeline(pasta: Path, brutos: list[Path]) -> list[dict] | None:
    """Gera os pedaços da linha do tempo (corte + volume + fades). Devolve
    [{arquivo, cena, audio, primeiro_da_cena}] na ordem, ou None se não houver plano."""
    plano = ler_edicao(pasta).get("timeline")
    if not plano or not plano.get("clipes"):
        return None
    vistos: set[int] = set()
    pedacos = []
    for i, c in enumerate(plano["clipes"], start=1):
        n = int(c["cena"])
        if n < 1 or n > len(brutos):
            continue
        bruto = brutos[n - 1]
        ini, fim = float(c["inicio"]), float(c["fim"])
        dur = max(0.3, fim - ini)
        filtros = []
        if c.get("volume", 1.0) != 1.0:
            filtros.append(f"volume={c['volume']}")
        if c.get("fade_in"):
            filtros.append(f"afade=t=in:st=0:d={c['fade_in']}")
        if c.get("fade_out"):
            filtros.append(f"afade=t=out:st={max(0.0, dur - c['fade_out']):.3f}:d={c['fade_out']}")
        destino = pasta / f"seg_{i}.mp4"
        cmd = ["ffmpeg", "-y", "-ss", f"{ini:.3f}", "-i", str(bruto), "-t", f"{dur:.3f}",
               "-c:v", "libx264", "-preset", "veryfast", "-crf", "17"]
        if filtros:
            cmd += ["-af", ",".join(filtros)]
        cmd += ["-c:a", "aac", "-b:a", "192k", str(destino)]
        _run(cmd)
        pedacos.append({"arquivo": destino, "cena": n, "audio": c.get("audio", "padrao"), "primeiro_da_cena": n not in vistos})
        vistos.add(n)
    return pedacos
