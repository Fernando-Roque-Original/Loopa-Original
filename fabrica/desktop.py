"""Integração com a sessão gráfica do Linux."""
from pathlib import Path
import os
import shutil
import subprocess


def pasta_usuario(tipo: str, padrao: str) -> Path:
    try:
        pasta = subprocess.check_output(["xdg-user-dir", tipo], text=True, timeout=3).strip()
        if pasta and Path(pasta).is_absolute() and Path(pasta) != Path.home():
            return Path(pasta)
    except (OSError, subprocess.SubprocessError):
        pass
    return Path.home() / padrao


def copiar_texto(texto: str) -> bool:
    if not texto:
        return False
    comandos = []
    if os.getenv("WAYLAND_DISPLAY"):
        comandos.append(["wl-copy"])
    if os.getenv("DISPLAY"):
        comandos.extend([["xclip", "-selection", "clipboard"], ["xsel", "--clipboard", "--input"]])
    for cmd in comandos:
        if not shutil.which(cmd[0]):
            continue
        try:
            subprocess.run(cmd, input=texto.encode("utf-8"), stdout=subprocess.DEVNULL,
                           stderr=subprocess.DEVNULL, timeout=4, check=True)
            return True
        except (OSError, subprocess.SubprocessError):
            continue
    return False


def abrir_pasta(caminho: Path) -> None:
    subprocess.Popen(["xdg-open", str(caminho.resolve())])
