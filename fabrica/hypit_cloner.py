"""Clonador de Vídeos Bombásticos e Gerador de Workflows com Rosto UGC (inspirado em hypit-ai/hypit).

O que este módulo faz (100% gratuito com sua GEMINI_API_KEY + Scrapling + TikTok oEmbed):
1. Recebe o link de qualquer vídeo bombástico do TikTok / Reels / Shopee Vídeo (ou um formato viral com Rosto/Creator).
2. Desconstrói o vídeo de referência em um Workflow SVML (Short-form Video Markup Language do Hypit)
   ancorado por palavra-chave (Word-Level Anchoring: Gancho Facial 0-2s -> Palavra-Gatilho -> B-Roll do Produto -> CTA).
3. Adapta automaticamente a estrutura viral para o SEU produto da fila, gerando:
   - Roteiro clonado com o mesmo ritmo/psicologia do vídeo viral;
   - Prompts Veo 3.1 otimizados para VÍDEOS COM ROSTO HUMANO REALISTA (Creator Brasileira UGC segurando/usando o produto real da foto);
   - Pacote completo já salvo em `saida/flow/<produto>-hypit-v1` pronto para abrir no Google Flow (via API-Anything) ou renderizar na Central!
"""
from __future__ import annotations

import json
import re
import shutil
from datetime import datetime
from pathlib import Path

import requests
from google import genai
from google.genai import types

from fabrica import config as cfgmod, planilha, publicador, roteiro as rotmod

RAIZ = cfgmod.RAIZ
HISTORICO_HYPIT_PATH = RAIZ / "saida" / "hypit_workflows.json"

ESTILOS_ROSTO_UGC = {
    "talking_head_ugc": {
        "nome": "👩🏽‍🦱 Rosto Influencer UGC (Selfie Falando + Produto na Mão)",
        "descricao_camera": (
            "Authentic front-facing iPhone 15 Pro selfie-style UGC video in a bright Brazilian apartment. "
            "A charismatic young Brazilian woman (26yo, natural skin texture, warm expressive face, casual t-shirt) "
            "looks directly into the camera lens speaking enthusiastically in Portuguese while holding the exact "
            "product from the reference image in her hand, then cuts to a close-up using the product in action."
        ),
    },
    "reacao_chocada": {
        "nome": "😱 Reação Chocada nos 2s Iniciais (Rosto Surpreso + Teste Real)",
        "descricao_camera": (
            "Viral TikTok hook shot: extreme close-up of a young Brazilian creator's surprised, wide-eyed facial "
            "expression looking at the product in disbelief for the first 2 seconds, followed by a whip-pan camera "
            "move to her hands testing the exact product from the reference image with immediate dramatic results."
        ),
    },
    "review_sincero_casal": {
        "nome": "🧔🏻‍♂️ Review Masculino Tech / Casa Prática (Rosto + Demonstração)",
        "descricao_camera": (
            "Authentic handheld vertical 9:16 review video. A relatable 30yo Brazilian man in a modern kitchen/home "
            "looks at the camera with an impressed nod, holding the exact product from the reference image and "
            "demonstrating how fast it works in real time."
        ),
    },
    "pov_segredo_loja": {
        "nome": "🤫 POV Segredo Revelado (Sussurro p/ Câmera + Close Produto)",
        "descricao_camera": (
            "Intimate POV smartphone video: a young Brazilian woman leans closer to the camera lens as if sharing "
            "a secret discovery, holding up the exact product from the reference image so the camera focuses sharply "
            "on the product details before showing it working."
        ),
    },
}


def extrair_referencia_viral(url_viral: str) -> dict:
    """Extrai título, autor e estrutura de um vídeo bombástico do TikTok/Shopee via oEmbed + Scrapling."""
    url_limpa = (url_viral or "").strip()
    if not url_limpa:
        return {
            "url": "",
            "titulo_original": "Tendência Viral TikTok Shop Brasil (Gancho de Choque + Demonstração c/ Rosto)",
            "autor_original": "@tendencia_tiktokshop",
            "extraido_online": False,
        }

    try:
        if "tiktok.com" in url_limpa:
            ro = requests.get(
                f"https://www.tiktok.com/oembed?url={requests.utils.quote(url_limpa)}",
                timeout=3.5,
            )
            if ro.status_code == 200:
                jd = ro.json()
                return {
                    "url": url_limpa,
                    "titulo_original": jd.get("title") or "Vídeo Viral TikTok",
                    "autor_original": "@" + (jd.get("author_unique_id") or jd.get("author_name") or "creator"),
                    "thumbnail": jd.get("thumbnail_url") or "",
                    "extraido_online": True,
                }
        r = requests.get(
            url_limpa,
            headers={"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"},
            timeout=4,
            allow_redirects=True,
        )
        url_final = r.url or url_limpa
        # Fallback Scrapling / Regex title
        m = re.search(r"<title[^>]*>(.*?)</title>", r.text, re.I | re.S)
        titulo = re.sub(r"\s+", " ", m.group(1)).strip()[:180] if m else "Vídeo Referência Viral"
        return {
            "url": url_final,
            "titulo_original": titulo,
            "autor_original": "@referencia_viral",
            "extraido_online": True,
        }
    except Exception:
        return {
            "url": url_limpa,
            "titulo_original": f"Referência Viral ({url_limpa[:45]})",
            "autor_original": "@referencia",
            "extraido_online": False,
        }


def clonar_video_bombastico_hypit(
    url_viral: str = "",
    estilo_rosto: str = "talking_head_ugc",
    produto_alvo: dict | None = None,
    modo_loop: bool = True,
) -> dict:
    """Desconstrói o vídeo viral no formato SVML do `hypit-ai/hypit` e cria o pacote Flow/Central com Rosto UGC."""
    cfg = cfgmod.carregar()
    if not produto_alvo:
        planilha_path = RAIZ / "produtos.csv"
        prods = planilha.ler(planilha_path) if planilha_path.exists() else []
        produto_alvo = next((p for p in prods if (p.get("status") or "").lower() == "novo"), prods[0] if prods else {
            "produto": "Escova de limpeza elétrica giratória 5 em 1",
            "preco": "39,90",
            "dor": "dor nas costas esfregando azulejo e rejunte",
            "detalhes": "5 cabeças, bateria USB, à prova d'água",
            "foto": "fotos/escova_eletrica_giratoria.jpg",
        })

    ref_info = extrair_referencia_viral(url_viral)
    info_rosto = ESTILOS_ROSTO_UGC.get(estilo_rosto, ESTILOS_ROSTO_UGC["talking_head_ugc"])

    nome_prod = produto_alvo.get("produto", "Produto Viral")
    preco_prod = produto_alvo.get("preco", "39,90")
    dor_prod = produto_alvo.get("dor", "perder tempo no dia a dia")
    det_prod = produto_alvo.get("detalhes", "prático e portátil")

    prompt_hypit = f"""Você é o motor `hypit-ai/hypit` (Short-form Video Markup Language & Viral Video Cloner).
Sua missão é CLONAR a estrutura psicológica e de edição de um vídeo bombástico e adaptá-la para vender o nosso produto no TikTok Shop e Shopee Afiliados, usando um(a) CREATOR COM ROSTO HUMANO REALISTA (UGC).

VÍDEO VIRAL DE REFERÊNCIA:
- Link/Fonte: {ref_info['url'] or 'Formato Bombástico TikTok Shop Top 1%'}
- Legenda/Título do Viral Original: "{ref_info['titulo_original']}"
- Autor Original: {ref_info['autor_original']}
- Estilo de Rosto/Creator Escolhido: {info_rosto['nome']}
- Direção de Câmera Facial (Veo 3.1): {info_rosto['descricao_camera']}

NOSSO PRODUTO PARA VENDER:
- Produto: {nome_prod}
- Preço: R$ {preco_prod}
- Dor que resolve: {dor_prod}
- Detalhes reais: {det_prod}

Retorne APENAS um JSON válido com a seguinte estrutura exata:
{{
  "analise_clone_hypit": "Resumo de 1 frase explicando qual gatilho do vídeo bombástico foi clonado (ex: Quebra de padrão facial nos 1.5s + prova visual imediata)",
  "svml_word_anchors": [
    {{"palavra_gatilho": "palavra exata da fala", "acao_camera_broll": "Corte do rosto da creator para close-up do produto funcionando"}}
  ],
  "gancho_tela": "Texto curto na tela (máx 42 caracteres)",
  "cta_tela": "Chamada curta (ex: Toca no carrinho laranja 👇)",
  "legenda": "Legenda persuasiva de alta conversão para TikTok/Shopee",
  "hashtags": ["#achadinhos", "#tiktokshopbrasil", "#shopee", "#viral", "#testando"],
  "cenas": [
    {{
      "fala": "Fala natural em português do Brasil (20 a 24 palavras, ritmo humano conversacional, onde o final emenda com o começo se for loop)",
      "prompt_veo": "Prompt detalhado em INGLÊS para o Google Flow (Veo 3.1) combinando: 1) {info_rosto['descricao_camera']} 2) O produto exato da foto de referência ({nome_prod}) sendo segurado próximo ao rosto nos primeiros 2 segundos e depois demonstrado em ação real resolvendo {dor_prod}. Inclua a instrução de lip-sync/diálogo em português."
    }}
  ]
}}"""

    resultado_ia = None
    modelo_usado = "fallback-local"
    if cfg.gemini_api_key:
        try:
            client = genai.Client(api_key=cfg.gemini_api_key)
            for mod in [cfg.modelo_texto, "gemini-3.6-flash", "gemini-3.5-flash", "gemini-3.8-flash", "gemini-3.1-flash-lite"]:
                if not mod:
                    continue
                try:
                    resp = client.models.generate_content(
                        model=mod,
                        contents=[prompt_hypit],
                        config={"response_mime_type": "application/json", "temperature": 0.75},
                    )
                    resultado_ia = json.loads(resp.text)
                    modelo_usado = mod
                    break
                except Exception:
                    continue
        except Exception:
            pass

    if not resultado_ia or not isinstance(resultado_ia, dict):
        fala_padrao = (
            f"porque todo mundo me perguntou se esse {nome_prod} funciona mesmo! "
            f"Eu parei de sofrer com {dor_prod} no primeiro dia, e olha a potência disso aqui por menos de {preco_prod} reais, "
            f"eu só gravei esse vídeo"
        )
        resultado_ia = {
            "analise_clone_hypit": "Estrutura Hypit Clonada: Rosto UGC Expressivo (0-2s) + Palavra-Gatilho ancorada em corte B-Roll do produto em ação.",
            "svml_word_anchors": [
                {"palavra_gatilho": "funciona mesmo", "acao_camera_broll": "Close-up no rosto da creator olhando p/ câmera segurando o produto"},
                {"palavra_gatilho": "potência disso", "acao_camera_broll": "Whip-pan rápido para as mãos usando o produto na prática"},
            ],
            "gancho_tela": "Jurava que era mentira 😱",
            "cta_tela": "Toca no carrinho laranja 👇",
            "legenda": f"Testei o viral {nome_prod} na prática e fiquei chocada! Resolve {dor_prod} em segundos 🔥 Link no carrinho!",
            "hashtags": ["achadinhos", "tiktokshop", "shopeebrasil", "testandoprodutos", "viral"],
            "cenas": [
                {
                    "fala": fala_padrao,
                    "prompt_veo": (
                        f"Vertical 9:16 smartphone UGC video. {info_rosto['descricao_camera']} "
                        f"Keep 100% visual fidelity to the exact product in the reference image ({nome_prod}). "
                        f"In the first 2.5 seconds, the Brazilian creator looks directly at the camera holding the {nome_prod} "
                        f"next to her face, then pans down to show her hands using it to solve '{dor_prod}' with realistic motion. "
                        f"She speaks naturally in Brazilian Portuguese: \"{fala_padrao}\" No text or watermarks."
                    ),
                }
            ],
        }

    # Cria pacote pronto em saida/flow/<slug>-hypit-rosto/
    slug_base = re.sub(r"[^a-z0-9]+", "-", nome_prod.lower()).strip("-")[:32] or "produto"
    pasta_proj = RAIZ / "saida" / "flow" / f"{slug_base}-hypit-rosto"
    pasta_proj.mkdir(parents=True, exist_ok=True)
    (pasta_proj / "COLOQUE_OS_CLIPES_AQUI").mkdir(parents=True, exist_ok=True)

    # Copia foto do produto para a pasta do projeto
    caminho_foto_rel = (produto_alvo.get("foto") or "").strip()
    foto_origem = (RAIZ / caminho_foto_rel) if caminho_foto_rel else None
    if not foto_origem or not foto_origem.exists():
        fotos_disp = list((RAIZ / "fotos").glob("*.*")) if (RAIZ / "fotos").exists() else []
        foto_origem = fotos_disp[0] if fotos_disp else None

    if foto_origem and foto_origem.exists():
        shutil.copy2(foto_origem, pasta_proj / f"foto_produto{foto_origem.suffix.lower()}")

    anchors_norm = []
    for idx_a, a in enumerate(resultado_ia.get("svml_word_anchors") or [], start=1):
        anchors_norm.append({
            "palavra_gatilho": a.get("palavra_gatilho") or "olha isso",
            "segundo_estimado": a.get("segundo_estimado") or f"{idx_a * 2.2:.1f}s",
            "acao_camera_svml": a.get("acao_camera_broll") or a.get("acao_camera_svml") or "Corte rápido Rosto -> Produto",
        })

    roteiro_obj = {
        "gancho_tela": (resultado_ia.get("gancho_tela") or "Testei na prática 😱")[:42],
        "cta_tela": (resultado_ia.get("cta_tela") or "Link no carrinho 👇")[:42],
        "legenda": resultado_ia.get("legenda") or f"Olha esse {nome_prod}!",
        "hashtags": [h.lstrip("#") for h in (resultado_ia.get("hashtags") or ["achadinhos", "tiktokshop", "shopee"])],
        "cenas": resultado_ia.get("cenas") or [],
        "modo_hypit_rosto": True,
        "estilo_rosto": info_rosto["nome"],
        "hypit_clone_meta": {
            "referencia_url": ref_info["url"],
            "referencia_titulo": ref_info["titulo_original"],
            "estilo_rosto": info_rosto["nome"],
            "analise_clone": resultado_ia.get("analise_clone_hypit", ""),
            "svml_word_anchors": anchors_norm,
        },
    }

    (pasta_proj / "roteiro.json").write_text(json.dumps(roteiro_obj, ensure_ascii=False, indent=2), encoding="utf-8")
    (pasta_proj / "produto.json").write_text(json.dumps(produto_alvo, ensure_ascii=False, indent=2), encoding="utf-8")

    # Também gera o PROMPTS_FLOW.txt
    linhas_txt = [
        f"=== PACOTE HYPIT CLONE + ROSTO UGC ({nome_prod}) ===",
        f"Estilo de Rosto: {info_rosto['nome']}",
        f"Referência Clonada: {ref_info['titulo_original']} ({ref_info['autor_original']})",
        f"Análise SVML: {resultado_ia.get('analise_clone_hypit', '')}",
        "",
    ]
    for i, c in enumerate(roteiro_obj["cenas"], start=1):
        linhas_txt.append(f"--- CENA {i} ---")
        linhas_txt.append(f"Fala PT-BR: {c.get('fala', '')}")
        linhas_txt.append(f"Prompt Veo 3.1 (Com Rosto + Produto):\n{c.get('prompt_veo', '')}\n")
    (pasta_proj / "PROMPTS_FLOW.txt").write_text("\n".join(linhas_txt), encoding="utf-8")

    registro = {
        "ok": True,
        "data": datetime.now().strftime("%Y-%m-%d %H:%M"),
        "projeto_id": pasta_proj.name,
        "produto": nome_prod,
        "estilo_rosto": info_rosto["nome"],
        "estilo_rosto_info": info_rosto,
        "referencia": ref_info,
        "analise_video_original": {
            "estrutura_ritmo": resultado_ia.get("analise_clone_hypit", "Rosto UGC + Corte por Palavra-Gatilho"),
            "gatilho_psicologico": f"Clonado de: {ref_info['titulo_original']} ({ref_info['autor_original']})",
        },
        "svml_workflow": {
            "versao": "hypit-svml-1.0",
            "word_anchors": anchors_norm,
        },
        "analise_clone_hypit": resultado_ia.get("analise_clone_hypit", ""),
        "svml_word_anchors": anchors_norm,
        "gancho_tela": roteiro_obj["gancho_tela"],
        "cenas": roteiro_obj["cenas"],
        "modelo_gemini": modelo_usado,
    }
    (pasta_proj / "hypit_svml_clone.json").write_text(json.dumps(registro, ensure_ascii=False, indent=2), encoding="utf-8")

    # Salva histórico Hypit
    try:
        HISTORICO_HYPIT_PATH.parent.mkdir(parents=True, exist_ok=True)
        hist = []
        if HISTORICO_HYPIT_PATH.exists():
            try:
                hist = json.loads(HISTORICO_HYPIT_PATH.read_text(encoding="utf-8"))
            except Exception:
                hist = []
        hist.insert(0, registro)
        HISTORICO_HYPIT_PATH.write_text(json.dumps(hist[:30], ensure_ascii=False, indent=2), encoding="utf-8")
    except Exception:
        pass

    return registro
