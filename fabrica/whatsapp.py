"""Envio de vídeos e avisos para o WhatsApp e Portal Mobile Wi-Fi (Sem precisar de Telegram).

Suporta 3 métodos:
1. API WhatsApp em Background (Evolution API open-source, Z-API ou Webhook customizado):
   Envia o arquivo .mp4 + legenda direto no seu WhatsApp ("Mensagem para você mesmo") 100% sozinho.
2. WhatsApp Direto no PC (Sem precisar de API externa):
   Abre a conversa com seu próprio número no WhatsApp já com a legenda + link Wi-Fi do vídeo preenchidos
   e destaca o arquivo .mp4 para arrastar em 1 segundo.
3. Portal Mobile Wi-Fi (/celular + QR Code):
   Permite abrir uma página leve no celular (via Wi-Fi da sua casa) para baixar o vídeo na galeria
   e copiar a legenda com 1 toque.
"""
from __future__ import annotations

import base64
import shutil
import socket
import subprocess
import urllib.parse
import webbrowser
from pathlib import Path

import requests


_CACHE_IPS: dict = {"t": 0.0, "ips": []}


def _ip_pela_rota() -> str:
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
            s.connect(("8.8.8.8", 80))
            return s.getsockname()[0]
    except Exception:
        return "127.0.0.1"


def _rede_domestica(ip: str) -> bool:
    if ip.startswith(("192.168.", "10.")):
        return True
    partes = ip.split(".")
    return len(partes) == 4 and partes[0] == "172" and partes[1].isdigit() and 16 <= int(partes[1]) <= 31


def listar_ips_locais() -> list[dict]:
    """Endereços IPv4 privados das interfaces ativas."""
    import json
    import time

    if time.monotonic() - _CACHE_IPS["t"] < 300 and _CACHE_IPS["ips"]:
        return _CACHE_IPS["ips"]
    try:
        redes = json.loads(subprocess.check_output(["ip", "-j", "-4", "addr", "show", "up"], timeout=4))
        ips = [{"ip": a["local"], "interface": rede["ifname"], "categoria": "Private"}
               for rede in redes for a in rede.get("addr_info", []) if _rede_domestica(a.get("local", ""))]
    except (OSError, subprocess.SubprocessError, ValueError):
        ips = []
    rota = _ip_pela_rota()
    ips.sort(key=lambda d: d["ip"] != rota)
    ips = ips or [{"ip": rota, "interface": "", "categoria": ""}]
    _CACHE_IPS.update(t=time.monotonic(), ips=ips)
    return ips


def obter_ip_local() -> str:
    return listar_ips_locais()[0]["ip"]


def limpar_numero(numero: str) -> str:
    """Deixa apenas dígitos (ex: 5511999999999)."""
    digitos = "".join(c for c in (numero or "") if c.isdigit())
    if len(digitos) in (10, 11) and not digitos.startswith("55"):
        digitos = "55" + digitos
    return digitos


def enviar_whatsapp_api(
    api_url: str,
    api_token: str,
    numero: str,
    video_path: Path | None,
    texto: str,
    instancia: str = "fabrica",
) -> dict:
    """Envia mensagem/vídeo via Evolution API, Z-API ou Webhook HTTP."""
    num = limpar_numero(numero)
    if not api_url or not num:
        raise RuntimeError("Configure WHATSAPP_API_URL e WHATSAPP_NUMERO no arquivo .env.")

    headers = {"Content-Type": "application/json"}
    if api_token:
        headers["apikey"] = api_token
        headers["Authorization"] = f"Bearer {api_token}"

    url = api_url.rstrip("/")

    # Se houver vídeo e for Evolution API (/message/sendMedia/{instancia}) ou endpoint compatível
    if video_path and video_path.exists():
        b64 = base64.b64encode(video_path.read_bytes()).decode("ascii")
        endpoint_media = (
            f"{url}/message/sendMedia/{instancia}"
            if "/message/" not in url and "z-api" not in url.lower()
            else url
        )
        payload = {
            "number": num,
            "mediatype": "video",
            "mimetype": "video/mp4",
            "caption": texto[:1000],
            "media": b64,
            "video": f"data:video/mp4;base64,{b64}",
            "fileName": video_path.name,
        }
        r = requests.post(endpoint_media, json=payload, headers=headers, timeout=120)
        r.raise_for_status()
        return {"ok": True, "modo": "whatsapp_api_video", "status": r.status_code}

    # Apenas texto
    endpoint_txt = (
        f"{url}/message/sendText/{instancia}"
        if "/message/" not in url and "z-api" not in url.lower()
        else url
    )
    payload_txt = {"number": num, "phone": num, "text": texto, "message": texto}
    r = requests.post(endpoint_txt, json=payload_txt, headers=headers, timeout=30)
    r.raise_for_status()
    return {"ok": True, "modo": "whatsapp_api_texto", "status": r.status_code}


def abrir_whatsapp_direto(
    numero: str,
    video_path: Path,
    legenda: str,
    porta_painel: int = 8765,
) -> dict:
    """Abre o WhatsApp já com a legenda + link Wi-Fi local para baixar o vídeo no celular."""
    ip = obter_ip_local()
    link_celular = f"http://{ip}:{porta_painel}/celular"
    msg = (
        f"🎬 *VÍDEO PRONTO ({video_path.parent.name})*\n\n"
        f"📱 *Baixar vídeo no celular (Wi-Fi):*\n{link_celular}\n\n"
        f"📋 *Legenda para copiar:*\n{legenda}"
    )

    try:
        subprocess.run(["clip"], input=legenda.encode("utf-16le"), check=False)
    except Exception:
        pass

    if video_path.exists():
        try:
            subprocess.Popen(["explorer", f"/select,{str(video_path.resolve())}"])
        except Exception:
            pass

    num = limpar_numero(numero)
    texto_encoded = urllib.parse.quote(msg)
    if num:
        url_zap = f"https://wa.me/{num}?text={texto_encoded}"
    else:
        url_zap = f"https://api.whatsapp.com/send?text={texto_encoded}"

    webbrowser.open(url_zap)
    return {"ok": True, "url": url_zap, "link_celular": link_celular}


def sincronizar_pasta_celular(pasta_sync: str, video_path: Path, legenda: str) -> str:
    """Se o usuário configurou uma pasta sincronizada (Google Drive, OneDrive, iCloud), copia o vídeo e a legenda."""
    if not pasta_sync or not video_path.exists():
        return ""
    destino_dir = Path(pasta_sync)
    destino_dir.mkdir(parents=True, exist_ok=True)
    nome_base = video_path.parent.name
    arq_video = destino_dir / f"{nome_base}.mp4"
    arq_legenda = destino_dir / f"{nome_base}_legenda.txt"
    shutil.copy2(video_path, arq_video)
    arq_legenda.write_text(legenda, encoding="utf-8")
    return str(arq_video)
