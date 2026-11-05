"""Avisos automáticos via WhatsApp API (Evolution API / Z-API) ou Telegram."""
from __future__ import annotations

import requests

from fabrica import whatsapp


def whatsapp_aviso(cfg, texto: str, video_path=None) -> None:
    if not (cfg.whatsapp_api_url and cfg.whatsapp_numero):
        return
    try:
        whatsapp.enviar_whatsapp_api(
            api_url=cfg.whatsapp_api_url,
            api_token=cfg.whatsapp_api_token,
            numero=cfg.whatsapp_numero,
            video_path=video_path,
            texto=texto,
            instancia=cfg.whatsapp_instancia,
        )
    except Exception as e:
        print(f"[aviso] Falha ao enviar WhatsApp API: {e}")


def telegram(token: str, chat_id: str, texto: str) -> None:
    if not token or not chat_id:
        return
    try:
        requests.post(
            f"https://api.telegram.org/bot{token}/sendMessage",
            json={"chat_id": chat_id, "text": texto[:4000]},
            timeout=20,
        )
    except requests.RequestException as e:
        print(f"[aviso] Falha ao enviar Telegram: {e}")
