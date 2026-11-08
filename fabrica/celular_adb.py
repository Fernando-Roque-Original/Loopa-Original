"""Celular Android pelo cabo USB (ADB) — sem depender da rede de casa.

Fase 1 (pronta): manda o vídeo final para a GALERIA do celular (DCIM/FabricaAfiliados)
e a legenda para Download/, com um clique na Central.
Fase 2 (em preparação): automação do app da Shopee para salvar o vídeo como rascunho
no Shopee Vídeo (uiautomator2 — github.com/openatx/uiautomator2, MIT). Para isso a
Central "fotografa" as telas do app (mapear_tela) e a automação é escrita em cima delas.

Pré-requisito no celular: Opções do desenvolvedor → Depuração USB ligada, cabo
conectado e "Permitir depuração USB" aceito na primeira vez.
"""
from __future__ import annotations

import os
import shutil
import subprocess
import time
from pathlib import Path

PASTA_NO_CELULAR = "/sdcard/DCIM/FabricaAfiliados"
LEGENDA_NO_CELULAR = "/sdcard/Download"
_CANDIDATOS = [
    Path(os.environ.get("LOCALAPPDATA", "")) / "Android" / "Sdk" / "platform-tools" / "adb.exe",
    Path(os.environ.get("ANDROID_HOME", "")) / "platform-tools" / "adb.exe",
    Path(os.environ.get("ANDROID_SDK_ROOT", "")) / "platform-tools" / "adb.exe",
    Path("C:/platform-tools/adb.exe"),
]


def achar_adb() -> str | None:
    no_path = shutil.which("adb")
    if no_path:
        return no_path
    for c in _CANDIDATOS:
        if str(c) not in ("", ".") and c.exists():
            return str(c)
    return None


def _adb(args: list[str], serial: str | None = None, timeout: int = 120, binario: bool = False):
    adb = achar_adb()
    if not adb:
        raise RuntimeError("ADB não encontrado. Instale: winget install Google.PlatformTools")
    cmd = [adb] + (["-s", serial] if serial else []) + args
    r = subprocess.run(cmd, capture_output=True, timeout=timeout, text=not binario)
    if r.returncode != 0:
        erro = r.stderr if not binario else r.stderr.decode("utf-8", "replace")
        raise RuntimeError((erro or "falha no adb").strip()[:300])
    return r.stdout


def dispositivos() -> list[dict]:
    """[{serial, estado, modelo}] — estado 'device' = pronto; 'unauthorized' = aceite no celular."""
    if not achar_adb():
        return []
    try:
        saida = _adb(["devices", "-l"], timeout=20)
    except Exception:  # noqa: BLE001
        return []
    lista = []
    for linha in saida.splitlines()[1:]:
        partes = linha.split()
        if len(partes) < 2:
            continue
        modelo = next((p.split(":", 1)[1] for p in partes if p.startswith("model:")), "")
        lista.append({"serial": partes[0], "estado": partes[1], "modelo": modelo.replace("_", " ")})
    return lista


def _pronto(serial: str | None) -> str:
    devs = [d for d in dispositivos() if d["estado"] == "device"]
    if serial:
        devs = [d for d in devs if d["serial"] == serial]
    if not devs:
        nao_aut = [d for d in dispositivos() if d["estado"] == "unauthorized"]
        if nao_aut:
            raise RuntimeError("O celular está conectado mas não autorizou: desbloqueie a tela e toque em 'Permitir depuração USB'.")
        raise RuntimeError("Nenhum celular conectado. Ligue a Depuração USB e conecte o cabo.")
    return devs[0]["serial"]


def enviar_video(video: Path, legenda: str, nome: str, serial: str | None = None) -> dict:
    """Copia o vídeo para a galeria do celular e a legenda para a pasta Download."""
    serial = _pronto(serial)
    nome = "".join(c for c in nome if c.isalnum() or c in "-_")[:60] or "video"
    destino = f"{PASTA_NO_CELULAR}/{nome}.mp4"
    _adb(["shell", "mkdir", "-p", PASTA_NO_CELULAR], serial)
    _adb(["push", str(video), destino], serial, timeout=300)
    # Avisa a galeria que existe um vídeo novo (Android 10+ ignora alguns jeitos; usamos os dois).
    for args in (["shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", f"file://{destino}"],
                 ["shell", "content", "call", "--uri", "content://media/external/file", "--method", "scan_file", "--arg", destino]):
        try:
            _adb(args, serial, timeout=30)
        except Exception:  # noqa: BLE001
            pass
    arq_leg = Path(os.environ.get("TEMP", ".")) / f"legenda_{nome}.txt"
    arq_leg.write_text(legenda or "", encoding="utf-8")
    try:
        _adb(["push", str(arq_leg), f"{LEGENDA_NO_CELULAR}/legenda_{nome}.txt"], serial, timeout=60)
    finally:
        arq_leg.unlink(missing_ok=True)
    return {"ok": True, "serial": serial, "no_celular": destino, "legenda": f"{LEGENDA_NO_CELULAR}/legenda_{nome}.txt"}


def mapear_tela(pasta_saida: Path, serial: str | None = None) -> dict:
    """Fotografa a tela atual do celular (imagem + estrutura dos botões) para escrever
    a automação da Shopee (fase 2). Abra a tela da Shopee e clique em 'Mapear tela'."""
    serial = _pronto(serial)
    pasta_saida.mkdir(parents=True, exist_ok=True)
    marca = time.strftime("%Y%m%d-%H%M%S")
    png = pasta_saida / f"tela_{marca}.png"
    xml = pasta_saida / f"tela_{marca}.xml"
    png.write_bytes(_adb(["exec-out", "screencap", "-p"], serial, timeout=60, binario=True))
    _adb(["shell", "uiautomator", "dump", "/sdcard/fab_tela.xml"], serial, timeout=60)
    _adb(["pull", "/sdcard/fab_tela.xml", str(xml)], serial, timeout=60)
    atual = ""
    try:
        atual = _adb(["shell", "dumpsys", "window", "|", "grep", "-E", "mCurrentFocus"], serial, timeout=20).strip()
    except Exception:  # noqa: BLE001
        pass
    return {"ok": True, "imagem": str(png), "estrutura": str(xml), "app": atual[:200]}
