"""Gera os clipes com o Veo (Gemini API) usando a foto real do produto como referência."""
from __future__ import annotations

import time
from pathlib import Path

PROMPT_NEGATIVO = (
    "text, subtitles, captions, watermark, logo, brand names, distorted product, "
    "extra limbs, deformed hands, cartoon, low quality"
)


def gerar_clipe(client, modelo: str, resolucao: str, prompt: str,
                imagem: tuple[bytes, str] | None, destino: Path,
                timeout_s: int = 900) -> None:
    from google.genai import types

    kwargs = dict(
        model=modelo,
        prompt=prompt,
        config=types.GenerateVideosConfig(
            aspect_ratio="9:16",
            resolution=resolucao,
            duration_seconds=8,
            number_of_videos=1,
            negative_prompt=PROMPT_NEGATIVO,
        ),
    )
    if imagem:
        kwargs["image"] = types.Image(image_bytes=imagem[0], mime_type=imagem[1])

    op = client.models.generate_videos(**kwargs)
    inicio = time.time()
    while not op.done:
        if time.time() - inicio > timeout_s:
            raise TimeoutError("Veo demorou mais de 15 min.")
        time.sleep(10)
        op = client.operations.get(op)

    if getattr(op, "error", None):
        raise RuntimeError(f"Veo erro: {op.error}")
    resp = op.response
    if not resp or not resp.generated_videos:
        motivo = getattr(resp, "rai_media_filtered_reasons", None) if resp else None
        raise RuntimeError(f"Veo não devolveu vídeo (filtro de segurança?). Motivo: {motivo}")

    video = resp.generated_videos[0]
    client.files.download(file=video.video)
    video.video.save(str(destino))
