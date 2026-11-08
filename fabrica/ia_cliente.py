"""Cliente unificado de IA para a Fábrica de Afiliados.

Suporta:
1. 9Router ou qualquer gateway/provedor compatível com OpenAI (AI_BASE_URL / OPENAI_BASE_URL).
2. Google Gemini nativo (GEMINI_API_KEY).
3. Fallback inteligente e automático para o gerador local sem IA (zero créditos).
"""
from __future__ import annotations

import base64
import os
import re
from typing import TYPE_CHECKING

import requests

from fabrica import config

if TYPE_CHECKING:
    from fabrica import roteiro


def obter_config_ia() -> dict:
    cfg = config.carregar()
    base_url = (os.getenv("AI_BASE_URL") or os.getenv("OPENAI_BASE_URL") or "").strip()
    api_key = (os.getenv("AI_API_KEY") or os.getenv("OPENAI_API_KEY") or "").strip()
    modelo = (os.getenv("AI_MODELO") or os.getenv("OPENAI_MODEL") or "").strip()

    endpoint = ""
    if base_url:
        endpoint = base_url.rstrip("/")
        if not endpoint.endswith("/chat/completions"):
            if not endpoint.endswith("/v1"):
                endpoint = f"{endpoint}/v1"
            endpoint = f"{endpoint}/chat/completions"

    return {
        "endpoint": endpoint,
        "base_url": base_url,
        "api_key": api_key,
        "modelo": modelo or "default",
        "gemini_key": cfg.gemini_api_key,
        "modelo_gemini": cfg.modelo_texto or "gemini-3.6-flash",
    }


def gerar_com_openai_compatible(
    endpoint: str,
    api_key: str,
    modelo: str,
    prompt_texto: str,
    imagem_bytes: bytes | None,
    imagem_mime: str = "image/jpeg",
) -> "roteiro.Roteiro":
    """Chama 9Router, OpenRouter ou qualquer servidor com API OpenAI /v1/chat/completions."""
    from fabrica.roteiro import Roteiro

    headers = {
        "Content-Type": "application/json",
    }
    if api_key:
        headers["Authorization"] = f"Bearer {api_key}"

    user_content: list[dict] = []
    if imagem_bytes:
        b64 = base64.b64encode(imagem_bytes).decode("utf-8")
        user_content.append({
            "type": "image_url",
            "image_url": {"url": f"data:{imagem_mime};base64,{b64}"},
        })
    instrucao_formato = (
        "\n\nResponda ESTRITAMENTE um objeto JSON válido (sem comentários e sem markdown):\n"
        "{\n"
        '  "gancho_tela": "texto de gancho curto sem emojis",\n'
        '  "cenas": [{"fala": "fala em PT-BR sem preço", "prompt_veo": "prompt em inglês 9:16 hands and product only"}],\n'
        '  "cta_tela": "Clica no carrinho",\n'
        '  "legenda": "legenda SEO em PT-BR sem emojis menor que 150 caracteres",\n'
        '  "hashtags": ["#achadinhos", "#shopee", "#utilidades"]\n'
        "}"
    )
    user_content.append({
        "type": "text",
        "text": prompt_texto + instrucao_formato,
    })

    payload = {
        "model": modelo or "default",
        "messages": [
            {
                "role": "system",
                "content": (
                    "Você é o assistente ugc-ecommerce-prompt-creator. "
                    "NUNCA mencione preços de produtos. "
                    "Responda EXCLUSIVAMENTE em formato JSON puro, sem blocos de código markdown."
                ),
            },
            {
                "role": "user",
                "content": user_content if imagem_bytes else prompt_texto + instrucao_formato,
            },
        ],
        "temperature": 1.0,
        "response_format": {"type": "json_object"},
    }

    resp = requests.post(endpoint, headers=headers, json=payload, timeout=50)
    if resp.status_code != 200:
        raise RuntimeError(f"Provedor {endpoint} retornou status {resp.status_code}: {resp.text[:200]}")

    data = resp.json()
    conteudo = data["choices"][0]["message"]["content"]
    conteudo = re.sub(r"^```(?:json)?\s*", "", conteudo.strip(), flags=re.I)
    conteudo = re.sub(r"\s*```$", "", conteudo.strip())
    return Roteiro.model_validate_json(conteudo)
