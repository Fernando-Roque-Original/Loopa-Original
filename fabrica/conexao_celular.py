"""Como o celular chega na Central: mesma rede (Wi-Fi/cabo de casa) ou Tailscale (de qualquer lugar).

- Mesma rede: http://192.168.x.x:8765 (só funciona em casa).
- Tailscale: http://100.x.y.z:8765 — rede privada e criptografada entre os SEUS aparelhos
  (mesma conta Tailscale no PC e no celular). Funciona no 4G e em qualquer Wi-Fi.

O modo é escolhido na Central (Automático / Mesma rede / Tailscale) e vai para o app
junto com a fila (/m/fila → "conexao"). O app tenta os endereços nessa ordem.
"""
from __future__ import annotations

import ipaddress
import json
import os
import shutil
import subprocess
import time
from pathlib import Path

MODOS = ("auto", "rede", "tailscale")
_CACHE: dict = {"t": 0.0, "dados": None}
_FAIXA_TS = ipaddress.ip_network("100.64.0.0/10")


def _exe() -> str | None:
    achado = shutil.which("tailscale")
    if achado:
        return achado
    for base in (os.environ.get("ProgramFiles", r"C:\Program Files"), os.environ.get("ProgramFiles(x86)", "")):
        p = Path(base or "") / "Tailscale" / "tailscale.exe"
        if base and p.exists():
            return str(p)
    return None


def tailscale() -> dict:
    """{'instalado', 'ligado', 'ip', 'nome', 'aparelhos': [{nome, ip, so, online}]} (cache de 60 s)."""
    if time.time() - _CACHE["t"] < 60 and _CACHE["dados"] is not None:
        return _CACHE["dados"]
    dados = {"instalado": False, "ligado": False, "ip": "", "nome": "", "aparelhos": []}
    exe = _exe()
    if exe:
        dados["instalado"] = True
        try:
            out = subprocess.run([exe, "status", "--json"], capture_output=True, text=True, timeout=8,
                                 creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0)).stdout
            st = json.loads(out or "{}")
            eu = st.get("Self") or {}
            ips = [i for i in (eu.get("TailscaleIPs") or []) if ":" not in i]
            dados["ligado"] = st.get("BackendState") == "Running" and bool(ips)
            dados["ip"] = ips[0] if ips else ""
            dados["nome"] = eu.get("HostName", "")
            for p in (st.get("Peer") or {}).values():
                pips = [i for i in (p.get("TailscaleIPs") or []) if ":" not in i]
                dados["aparelhos"].append({"nome": p.get("HostName", ""), "ip": pips[0] if pips else "",
                                           "so": p.get("OS", ""), "online": bool(p.get("Online"))})
        except (OSError, ValueError, subprocess.SubprocessError):
            pass
    _CACHE.update(t=time.time(), dados=dados)
    return dados


def eh_tailscale(ip: str) -> bool:
    try:
        return ipaddress.ip_address(ip) in _FAIXA_TS
    except ValueError:
        return False


def info(porta: int, modo: str, ip_rede: str) -> dict:
    """O que a Central manda ao app: modo + endereços + ordem de tentativa."""
    modo = modo if modo in MODOS else "auto"
    ts = tailscale()
    rede = f"http://{ip_rede}:{porta}" if ip_rede else ""
    tsurl = f"http://{ts['ip']}:{porta}" if ts["ligado"] and ts["ip"] else ""
    if modo == "rede":
        ordem = [rede]
    elif modo == "tailscale":
        ordem = [tsurl]
    else:
        ordem = [rede, tsurl]  # em casa usa a rede (mais rápida); fora, o Tailscale
    return {"modo": modo, "rede": rede, "tailscale": tsurl, "ordem": [u for u in ordem if u],
            "tailscale_ligado": ts["ligado"]}
