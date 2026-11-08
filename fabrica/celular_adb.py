"""Celular Android pelo cabo USB (ADB) — sem depender da rede de casa.

Pré-requisito no celular: Opções do desenvolvedor → Depuração USB ligada, cabo
conectado e "Permitir depuração USB" aceito na primeira vez.
"""
from __future__ import annotations

import os
from ipaddress import IPv4Address
import shutil
import subprocess
import time
from tempfile import TemporaryDirectory
from pathlib import Path

PASTA_NO_CELULAR = "/sdcard/DCIM/FabricaAfiliados"
LEGENDA_NO_CELULAR = "/sdcard/Download"
SERVICO_WIFI = "_adb-tls-connect._tcp"


def achar_adb() -> str | None:
    no_path = shutil.which("adb")
    if no_path:
        return no_path
    sdk = Path(os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT") or Path.home() / "Android/Sdk")
    candidato = sdk / "platform-tools" / "adb"
    return str(candidato) if os.access(candidato, os.X_OK) else None


def _adb(args: list[str], serial: str | None = None, timeout: int = 120, binario: bool = False):
    adb = achar_adb()
    if not adb:
        raise RuntimeError("ADB não encontrado. Instale: sudo apt install adb")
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
        lista.append({"serial": partes[0], "estado": partes[1], "modelo": modelo.replace("_", " "),
                      "usb": any(p.startswith("usb:") for p in partes[2:])})
    return lista


def endereco_wifi(serial: str) -> str | None:
    """Resolve o nome do Android já pareado pelo Avahi quando o ADB não descobre mDNS."""
    nome, separador, servico = serial.partition(".")
    if not separador or servico != SERVICO_WIFI or not nome.startswith("adb-"):
        return None
    try:
        saida = subprocess.check_output(["avahi-browse", "-prt", SERVICO_WIFI], text=True, timeout=4)
    except subprocess.TimeoutExpired as exc:
        saida = (exc.stdout or b"").decode("utf-8", errors="replace")
    except (OSError, subprocess.CalledProcessError):
        return None
    for linha in saida.splitlines():
        campos = linha.split(";")
        if len(campos) < 9 or campos[0] != "=" or campos[3:5] != [nome, SERVICO_WIFI]:
            continue
        try:
            ip = IPv4Address(campos[7])
            porta = int(campos[8])
            if 0 < porta < 65536:
                return f"{ip}:{porta}"
        except ValueError:
            continue
    return None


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
    with TemporaryDirectory(prefix="fabrica-adb-") as tmp:
        arq_leg = Path(tmp) / "legenda.txt"
        arq_leg.write_text(legenda or "", encoding="utf-8")
        _adb(["push", str(arq_leg), f"{LEGENDA_NO_CELULAR}/legenda_{nome}.txt"], serial, timeout=60)
    return {"ok": True, "serial": serial, "no_celular": destino, "legenda": f"{LEGENDA_NO_CELULAR}/legenda_{nome}.txt"}


def mapear_tela(pasta_saida: Path, serial: str | None = None) -> dict:
    """Fotografa a tela atual do celular (imagem + estrutura dos botões) para escrever
    a automação da Shopee. Abra a tela da Shopee e clique em 'Mapear tela'."""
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
