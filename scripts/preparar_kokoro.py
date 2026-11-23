#!/usr/bin/env python3
"""Prepara dependências verificadas do Kokoro Android; binários ficam fora do Git."""
import hashlib
import json
from pathlib import Path
import shutil
import tarfile
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
FILES = [
    ("https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.12.15/sherpa-onnx-1.12.15.aar",
     "vendor/sherpa-onnx/sherpa-onnx-1.12.15.aar", "6994c53380846107b0363fee02fa9db6176c61c746a2315893c6b01e7f6d4c1d"),
    ("https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-multi-lang-v1_0.tar.bz2",
     "vendor/kokoro/kokoro-multi-lang-v1_0.tar.bz2", "60703707bc05ccd48d60e1eb723f38b07d6e474795a0b6a588d7220400e0f7a4"),
]


def sha(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def main():
    for url, name, expected in FILES:
        p = ROOT / name
        p.parent.mkdir(parents=True, exist_ok=True)
        if not p.is_file():
            print(f"Baixando {p.name}...", flush=True)
            tmp = p.with_suffix(p.suffix + ".part")
            urllib.request.urlretrieve(url, tmp)
            if sha(tmp) != expected:
                tmp.unlink()
                raise ValueError(f"SHA-256 inválido: {p.name}")
            tmp.replace(p)
        if sha(p) != expected:
            raise ValueError(f"SHA-256 inválido: {p.name}. Remova o arquivo e execute novamente.")
        print(f"Verificado: {p.name}", flush=True)
    assets = ROOT / "vendor/kokoro/assets/kokoro"
    assets.mkdir(parents=True, exist_ok=True)
    print("Preparando modelo FP32 e dados de pronúncia...", flush=True)
    with tarfile.open(ROOT / FILES[1][1], mode="r|bz2") as archive:
        for m in archive:
            parts = Path(m.name).parts
            if len(parts) < 2 or parts[0] != "kokoro-multi-lang-v1_0":
                continue
            relative = Path(*parts[1:])
            if relative.parts[0] not in {"model.onnx", "voices.bin", "tokens.txt", "LICENSE", "espeak-ng-data"}:
                continue
            if not m.isfile():
                continue
            if relative.is_absolute() or ".." in relative.parts:
                raise ValueError("Caminho inválido no pacote")
            dest = assets / relative
            dest.parent.mkdir(parents=True, exist_ok=True)
            with archive.extractfile(m) as entrada, dest.open("wb") as saida:
                shutil.copyfileobj(entrada, saida)
    files = [{"nome": p.relative_to(assets).as_posix(), "bytes": p.stat().st_size, "sha256": sha(p)}
             for p in sorted(assets.rglob("*")) if p.is_file() and p.name != "manifest.json"]
    required = {"model.onnx", "voices.bin", "tokens.txt", "espeak-ng-data/pt_dict", "espeak-ng-data/lang/roa/pt-BR"}
    if not required.issubset({f["nome"] for f in files}):
        raise ValueError("Pacote de voz incompleto")
    (assets / "manifest.json").write_text(json.dumps({"modelo": "kokoro-multi-lang-v1_0", "sherpa": "1.12.15",
        "arquivoSha256": FILES[1][2], "vozes": {"pf_dora": 42, "pm_alex": 43}, "idioma": "pt-br", "arquivos": files},
        ensure_ascii=False, indent=2) + "\n")
    print(f"Pronto: {len(files)} arquivos, {sum(f['bytes'] for f in files) / 1024**2:.1f} MiB. Pode compilar o APK.")


if __name__ == "__main__":
    main()
