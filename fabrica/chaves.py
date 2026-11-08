"""Catálogo das chaves de API: o que cada uma libera, onde conseguir e se já está configurada.

A tela "Chaves de API" da Central Avançada é montada a partir desta lista. Nenhum
valor secreto sai daqui: só "configurada" (sim/não) e os 4 últimos caracteres.
"""
from __future__ import annotations

import os

GRUPOS = [
    ("essencial", "Essenciais (comece por aqui)"),
    ("radar", "Radar de produtos virais"),
    ("voz", "Voz e áudio"),
    ("celular", "Celular e avisos"),
    ("avancado", "Avançado / opcional"),
]

CATALOGO: list[dict] = [
    {
        "grupo": "essencial", "chaves": ["GEMINI_API_KEY"], "nome": "Google Gemini",
        "libera": "Roteiros, ganchos, prompts do Veo e análise da foto do produto.",
        "custo": "Grátis (limite diário generoso)",
        "link": "https://aistudio.google.com/apikey",
        "passos": ["Entre com sua conta Google", "Clique em 'Create API key'", "Copie a chave (começa com AIza…) e cole aqui"],
    },
    {
        "grupo": "essencial", "chaves": ["AI_BASE_URL", "AI_API_KEY", "AI_MODELO"],
        "obrigatorias": ["AI_BASE_URL"],
        "nome": "9Router / OpenAI Personalizado",
        "libera": "Roteia prompts e roteiros para o 9Router (local em http://localhost:20128/v1), OpenRouter, DeepSeek, Claude ou Ollama.",
        "custo": "Conforme seus provedores no 9Router / OpenRouter (ou local grátis)",
        "link": "https://github.com",
        "passos": ["Inicie o 9Router (ex.: http://localhost:20128/v1) ou outro roteador OpenAI",
                   "Cole a URL base (AI_BASE_URL), a chave se houver (AI_API_KEY) e o modelo (AI_MODELO)"],
    },
    {
        "grupo": "essencial", "chaves": ["SHOPEE_APP_ID", "SHOPEE_SECRET"], "nome": "Shopee Afiliados · Open API",
        "libera": "Seu link de afiliado gerado sozinho + Radar com vendas, nota e comissão REAIS.",
        "custo": "Grátis (precisa ser afiliado aprovado; a Shopee libera a API sob pedido)",
        "link": "https://affiliate.shopee.com.br/open_api",
        "passos": ["Entre no portal de afiliados", "Menu 'Open API' → solicitar acesso (pode levar alguns dias)",
                   "Depois de aprovado, copie o AppID e o Secret e cole aqui"],
    },
    {
        "grupo": "radar", "chaves": ["APIFY_API_TOKEN"], "nome": "Apify (vídeos em alta no TikTok)",
        "libera": "Lista de vídeos virais de #achadinhos com views e curtidas reais, para copiar o formato.",
        "custo": "Plano grátis com créditos mensais; depois pago por uso",
        "link": "https://console.apify.com/settings/integrations",
        "passos": ["Crie a conta em apify.com", "Settings → Integrations → copie o 'Personal API token'", "Cole aqui"],
    },
    {
        "grupo": "radar", "chaves": ["BRIGHTDATA_API_TOKEN"], "nome": "Bright Data (TikTok Shop)",
        "libera": "Produtos do TikTok Shop por palavra-chave (coleta demora alguns minutos).",
        "custo": "Pago por registro (tem teste grátis)",
        "link": "https://brightdata.com/cp/setting/users",
        "passos": ["Crie a conta em brightdata.com", "Account settings → API key → gerar", "Cole aqui"],
    },
    {
        "grupo": "voz", "chaves": ["VOICESTUDIO_URL", "VOICESTUDIO_API_KEY"], "nome": "VoiceStudio (voz local)",
        "libera": "Vozes de estúdio rodando no seu PC, sem internet.",
        "custo": "Grátis (instale pela aba Áudio e voz)",
        "link": "https://github.com/debpalash/VoiceStudio",
        "passos": ["Na aba 'Áudio e voz' clique em 'Abrir/instalar VoiceStudio'", "Normalmente o endereço é http://127.0.0.1:8000"],
    },
    {
        "grupo": "voz", "chaves": ["OMNIVOICE_API_KEY"], "nome": "OmniVoice",
        "libera": "Vozes premium extras (opcional).",
        "custo": "Pago", "link": "", "passos": ["Cole a chave do seu provedor OmniVoice, se tiver"],
    },
    {
        "grupo": "celular", "chaves": ["WHATSAPP_NUMERO"], "nome": "WhatsApp (mandar vídeo para você mesmo)",
        "libera": "Botão que abre o WhatsApp com a legenda pronta para mandar o vídeo ao seu celular.",
        "custo": "Grátis", "link": "",
        "passos": ["Digite seu número com DDI e DDD, só números (ex.: 5511999998888)"],
    },
    {
        "grupo": "celular", "chaves": ["WHATSAPP_API_URL", "WHATSAPP_API_TOKEN", "WHATSAPP_INSTANCIA"], "nome": "WhatsApp automático (Evolution API)",
        "libera": "Envio do vídeo ao WhatsApp em segundo plano, sem abrir nada.",
        "custo": "Grátis se você hospedar a Evolution API", "link": "https://doc.evolution-api.com/",
        "passos": ["Suba a Evolution API (Docker)", "Crie uma instância e copie URL + token aqui"],
    },
    {
        "grupo": "celular", "chaves": ["TELEGRAM_BOT_TOKEN", "TELEGRAM_CHAT_ID"], "nome": "Telegram (avisos)",
        "libera": "Aviso no Telegram quando um vídeo fica pronto.",
        "custo": "Grátis", "link": "https://t.me/BotFather",
        "passos": ["Fale com o @BotFather → /newbot → copie o token", "Mande uma mensagem ao bot e pegue seu chat_id (ex.: @userinfobot)"],
    },
    {
        "grupo": "celular", "chaves": ["PASTA_SYNC_CELULAR"], "nome": "Pasta sincronizada (Drive/OneDrive)",
        "libera": "Cada vídeo pronto é copiado para essa pasta e aparece no celular.",
        "custo": "Grátis", "link": "", "passos": ["Cole o caminho da pasta do Google Drive/OneDrive no PC"],
    },
    {
        "grupo": "avancado", "chaves": ["NVIDIA_API_KEY"], "nome": "NVIDIA NIM (auditoria por visão)",
        "libera": "Confere o vídeo com IA de visão antes de postar (anti-ban).",
        "custo": "Grátis com créditos", "link": "https://build.nvidia.com/",
        "passos": ["Entre em build.nvidia.com", "Abra um modelo → 'Get API Key'", "Cole aqui (começa com nvapi-)"],
    },
    {
        "grupo": "avancado", "chaves": ["TIKTOK_ACCESS_TOKEN"], "nome": "TikTok Content Posting API",
        "libera": "Envio do vídeo direto para a caixa de rascunhos do TikTok.",
        "custo": "Grátis, mas exige app aprovado no TikTok for Developers",
        "link": "https://developers.tiktok.com/products/content-posting-api/",
        "passos": ["Crie um app em developers.tiktok.com", "Peça o escopo video.upload", "Gere o access token e cole aqui"],
    },
]


def listar(env: dict[str, str] | None = None) -> list[dict]:
    env = env if env is not None else dict(os.environ)
    saida = []
    for item in CATALOGO:
        campos = []
        for k in item["chaves"]:
            v = (env.get(k) or "").strip()
            campos.append({"chave": k, "configurada": bool(v), "final": v[-4:] if len(v) > 8 else ""})
        obrigatorias = item.get("obrigatorias") or item["chaves"]
        pronta = all(bool((env.get(k) or "").strip()) for k in obrigatorias)
        saida.append({**item, "campos": campos, "pronta": pronta})
    return saida
