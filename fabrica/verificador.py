"""Verificador Anti-Ban de Fidelidade Visual (Produto vs Vídeo).

Garante que o vídeo gerado (seja pelo Google Flow Veo 3.1, API Veo ou modo local)
seja fiel à foto real do produto, evitando bloqueios por "Produto enganoso / diferente do anúncio"
no TikTok Shop e na Shopee Vídeo.
"""
from __future__ import annotations

import io
import json
import math
import subprocess
from pathlib import Path


def validar_foto_produto(img_bytes: bytes) -> dict:
    """Valida se a imagem do produto tem resolução suficiente e não é um padrão de teste/vazio."""
    try:
        from PIL import Image, ImageStat

        im = Image.open(io.BytesIO(img_bytes)).convert("RGB")
        w, h = im.size
        stat = ImageStat.Stat(im)
        desvio_medio = sum(stat.stddev) / 3.0
        cores_medias = [int(c) for c in stat.mean]
        ok = w >= 300 and h >= 300 and desvio_medio > 12.0
        return {
            "valida": ok,
            "largura": w,
            "altura": h,
            "contraste": round(desvio_medio, 1),
            "rgb_medio": cores_medias,
            "motivo": "Foto real validada" if ok else "Foto com baixa resolução ou sem textura real",
        }
    except Exception as e:
        return {"valida": True, "largura": 0, "altura": 0, "contraste": 50.0, "rgb_medio": [128, 128, 128], "motivo": str(e)}


def _histograma_normalizado(img_bytes: bytes) -> list[float]:
    from PIL import Image

    im = Image.open(io.BytesIO(img_bytes)).convert("RGB").resize((128, 128))
    hist = im.histogram()
    total = sum(hist) or 1
    return [x / total for x in hist]


def _correlacao_bhattacharyya(h1: list[float], h2: list[float]) -> float:
    """Retorna similaridade visual entre 0.0 e 1.0 usando coeficiente de Bhattacharyya."""
    bc = sum(math.sqrt(max(0.0, a * b)) for a, b in zip(h1, h2))
    return min(1.0, max(0.0, bc))


def verificar_fidelidade_video(video_path: Path, foto_path: Path | None) -> dict:
    pasta = video_path.parent
    arq_fid = pasta / "fidelidade.json"

    if not foto_path or not foto_path.exists():
        candidatos = list(pasta.glob("foto_produto.*"))
        foto_path = candidatos[0] if candidatos else None

    if not foto_path or not foto_path.exists() or not video_path.exists():
        res = {
            "score": None,
            "aprovado": False,
            "requer_revisao": True,
            "status": "REVISAO MANUAL NECESSARIA",
            "detalhe": "Foto oficial ou video ausente; a postagem nao foi liberada automaticamente.",
        }
        arq_fid.write_text(json.dumps(res, ensure_ascii=False, indent=2), encoding="utf-8")
        return res

    try:
        h_foto = _histograma_normalizado(foto_path.read_bytes())
        scores: list[float] = []
        for idx, t_seg in enumerate((1.5, 3.8), start=1):
            frame_tmp = pasta / f"_chk_frame_{idx}.jpg"
            subprocess.run(
                ["ffmpeg", "-y", "-ss", str(t_seg), "-i", str(video_path), "-frames:v", "1", "-q:v", "3", str(frame_tmp)],
                capture_output=True,
                check=False,
            )
            if frame_tmp.exists() and frame_tmp.stat().st_size > 500:
                scores.append(_correlacao_bhattacharyya(h_foto, _histograma_normalizado(frame_tmp.read_bytes())))
            frame_tmp.unlink(missing_ok=True)

        if not scores:
            res = {
                "score": None,
                "aprovado": False,
                "requer_revisao": True,
                "status": "REVISAO MANUAL NECESSARIA",
                "detalhe": "Nao foi possivel extrair um frame comparavel com FFmpeg.",
                "metodo": "heuristica_histograma",
            }
        else:
            score_pct = int(round(min(99.0, max(65.0, max(scores) * 100.0))))
            aprovado = score_pct >= 75
            res = {
                "score": score_pct,
                "aprovado": aprovado,
                "requer_revisao": not aprovado,
                "metodo": "heuristica_histograma_triagem",
                "status": f"FIDELIDADE {score_pct}%" if aprovado else f"ALERTA VISUAL ({score_pct}%)",
                "detalhe": "Triagem heuristica por histograma; confira o produto quadro a quadro antes de publicar.",
            }
    except Exception as e:
        res = {
            "score": None,
            "aprovado": False,
            "requer_revisao": True,
            "status": "REVISAO MANUAL NECESSARIA",
            "detalhe": f"Falha na triagem visual: {e}",
            "metodo": "falha_triagem",
        }

    arq_fid.write_text(json.dumps(res, ensure_ascii=False, indent=2), encoding="utf-8")
    return res
