"""Carrega as configurações do arquivo .env."""
from __future__ import annotations

import os
from dataclasses import dataclass
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent

try:
    from dotenv import load_dotenv

    load_dotenv(RAIZ / ".env")
except ImportError:  # python-dotenv ausente: usa só variáveis de ambiente
    pass


def _txt(nome: str, padrao: str = "") -> str:
    return os.getenv(nome, padrao).strip()


def _bool(nome: str, padrao: bool) -> bool:
    return _txt(nome, str(padrao)).lower() in ("1", "true", "sim", "yes", "s")


def _int(nome: str, padrao: int, minimo: int | None = None) -> int:
    try:
        valor = int(_txt(nome, str(padrao)))
    except (TypeError, ValueError):
        valor = padrao
    return max(minimo, valor) if minimo is not None else valor


def _float(nome: str, padrao: float, minimo: float | None = None) -> float:
    try:
        valor = float(_txt(nome, str(padrao)).replace(",", "."))
    except (TypeError, ValueError):
        valor = padrao
    return max(minimo, valor) if minimo is not None else valor


@dataclass
class Config:
    gemini_api_key: str
    modelo_texto: str
    modelo_video: str
    resolucao: str
    clipes_por_video: int
    preco_usd_por_segundo: float
    max_videos_por_execucao: int
    voz: str
    shopee_app_id: str
    shopee_secret: str
    telegram_token: str
    telegram_chat_id: str
    rotulo_ia_na_tela: bool
    fonte: str
    auto_minerar: bool
    nichos_mineracao: list[str]
    quantidade_minerar: int
    modo_loop: bool
    tiktok_access_token: str
    whatsapp_numero: str
    whatsapp_api_url: str
    whatsapp_api_token: str
    whatsapp_instancia: str
    pasta_sync_celular: str
    nvidia_api_key: str
    nvidia_modelo_vision: str
    ai_base_url: str = ""
    ai_api_key: str = ""
    ai_modelo: str = ""

    @property
    def largura_altura(self) -> tuple[int, int]:
        return (1080, 1920) if self.resolucao == "1080p" else (720, 1280)


def carregar() -> Config:
    nichos_raw = _txt("NICHOS_MINERACAO", "cozinha, utilidades, organizador, casa")
    nichos = [n.strip() for n in nichos_raw.split(",") if n.strip()]
    resolucao = _txt("RESOLUCAO", "720p").lower()
    if resolucao not in {"720p", "1080p"}:
        resolucao = "720p"
    return Config(
        gemini_api_key=_txt("GEMINI_API_KEY"),
        modelo_texto=_txt("MODELO_TEXTO", "gemini-3.6-flash"),
        modelo_video=_txt("MODELO_VIDEO", "veo-3.1-fast-generate-preview"),
        resolucao=resolucao,
        clipes_por_video=_int("CLIPES_POR_VIDEO", 2, 1),
        preco_usd_por_segundo=_float("PRECO_USD_POR_SEGUNDO", 0.10, 0.0),
        max_videos_por_execucao=_int("MAX_VIDEOS_POR_EXECUCAO", 3, 1),
        voz=_txt("VOZ", "a friendly young Brazilian woman"),
        shopee_app_id=_txt("SHOPEE_APP_ID"),
        shopee_secret=_txt("SHOPEE_SECRET"),
        telegram_token=_txt("TELEGRAM_BOT_TOKEN"),
        telegram_chat_id=_txt("TELEGRAM_CHAT_ID"),
        rotulo_ia_na_tela=_bool("ROTULO_IA_NA_TELA", True),
        fonte=_txt("FONTE", "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"),
        auto_minerar=_bool("AUTO_MINERAR", True),
        nichos_mineracao=nichos or ["cozinha", "utilidades"],
        quantidade_minerar=_int("QUANTIDADE_MINERAR", 3, 1),
        modo_loop=_bool("MODO_LOOP", False),
        tiktok_access_token=_txt("TIKTOK_ACCESS_TOKEN"),
        whatsapp_numero=_txt("WHATSAPP_NUMERO"),
        whatsapp_api_url=_txt("WHATSAPP_API_URL"),
        whatsapp_api_token=_txt("WHATSAPP_API_TOKEN"),
        whatsapp_instancia=_txt("WHATSAPP_INSTANCIA", "fabrica"),
        pasta_sync_celular=_txt("PASTA_SYNC_CELULAR"),
        nvidia_api_key=_txt("NVIDIA_API_KEY"),
        nvidia_modelo_vision=_txt("NVIDIA_MODELO_VISION", "meta/llama-3.2-90b-vision-instruct"),
        ai_base_url=_txt("AI_BASE_URL", _txt("OPENAI_BASE_URL")),
        ai_api_key=_txt("AI_API_KEY", _txt("OPENAI_API_KEY")),
        ai_modelo=_txt("AI_MODELO", _txt("OPENAI_MODEL", "default")),
    )
