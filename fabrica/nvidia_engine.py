"""Motor de Inteligência Artificial da NVIDIA (NVIDIA NIM / H100 Cloud).
Integra modelos multimodais de 90B (Llama 3.2 Vision) para Auditoria Visual Anti-Ban,
geração de ganchos de alta retenção e conferência de fidelidade do produto.
"""
from __future__ import annotations

import base64
import json
import re
import subprocess
import time
import urllib.error
import urllib.request
from pathlib import Path

from fabrica import config as cfgmod

RAIZ = Path(__file__).resolve().parent.parent
API_URL = "https://integrate.api.nvidia.com/v1/chat/completions"
DEFAULT_MODEL = "meta/llama-3.2-90b-vision-instruct"


def status_nvidia() -> dict:
    """Verifica se a API da NVIDIA está configurada e responde corretamente."""
    cfg = cfgmod.carregar()
    key = cfg.nvidia_api_key.strip()
    if not key:
        return {
            "ativa": False,
            "modelo": DEFAULT_MODEL,
            "mascara": "Nenhuma chave configurada",
            "msg": "Sem chave NVIDIA configurada",
            "hardware": "N/A",
        }

    mascara = f"{key[:8]}...{key[-4:]}" if len(key) > 12 else "nvapi-***"
    t0 = time.time()
    try:
        url_ping = f"https://integrate.api.nvidia.com/v1/models/{DEFAULT_MODEL}"
        req = urllib.request.Request(
            url_ping,
            headers={"Authorization": f"Bearer {key}", "Accept": "application/json"}
        )
        with urllib.request.urlopen(req, timeout=6) as resp:
            if resp.status == 200:
                latencia = int((time.time() - t0) * 1000)
                return {
                    "ativa": True,
                    "modelo": DEFAULT_MODEL,
                    "mascara": mascara,
                    "latencia_ms": latencia,
                    "hardware": "NVIDIA H100 Cloud NIM",
                    "msg": f"Conectado ({latencia}ms · Llama-3.2 90B Vision)",
                }
    except Exception as e:
        return {
            "ativa": False,
            "modelo": DEFAULT_MODEL,
            "mascara": mascara,
            "erro": str(e),
            "msg": f"Erro de conexão NVIDIA: {e}",
            "hardware": "N/A",
        }

    return {
        "ativa": False,
        "modelo": DEFAULT_MODEL,
        "mascara": mascara,
        "msg": "Não foi possível validar a chave NVIDIA",
    }


def auditar_fidelidade_anti_ban(
    foto_caminho: Path | str,
    nome_produto: str = "",
    dor: str = "",
) -> dict:
    """Audita a imagem do produto usando o modelo Llama 3.2 90B Vision da NVIDIA.
    Identifica fidelidade visual, riscos de banimento no TikTok Shop / Shopee e gera parecer comercial.
    """
    cfg = cfgmod.carregar()
    key = cfg.nvidia_api_key.strip()
    if not key:
        return {
            "ok": False,
            "erro": "Chave NVIDIA_API_KEY não configurada no arquivo .env.",
        }

    caminho = Path(foto_caminho)
    if not caminho.is_absolute():
        caminho = RAIZ / caminho

    if not caminho.exists() or not caminho.is_file():
        return {"ok": False, "erro": f"Arquivo de foto não encontrado: {caminho}"}

    try:
        b64 = base64.b64encode(caminho.read_bytes()).decode("utf-8")
        ext = caminho.suffix.lower().lstrip(".")
        mime = "image/png" if ext == "png" else ("image/webp" if ext == "webp" else "image/jpeg")

        prompt_sistema = (
            "Você é o Auditor Oficial Anti-Ban da Fábrica de Afiliados TikTok Shop e Shopee Brasil. "
            "Sua missão é inspecionar minuciosamente a imagem do produto para garantir que o vídeo "
            "não seja banido por violação de políticas comerciais, propaganda enganosa, produtos divergentes ou baixa qualidade."
        )

        prompt_usuario = f"""Inspecione criticamente esta imagem de produto para campanha de Afiliado (TikTok Shop / Shopee Vídeo).
Produto declarado: "{nome_produto or 'Achadinho Viral'}"
Dor resolvida: "{dor or 'Praticidade no dia a dia'}"

Retorne ESTRITAMENTE um objeto JSON válido (sem tags markdown nem código extra) com os seguintes campos:
{{
  "score_fidelidade": 92,
  "nivel_risco": "BAIXO",
  "produto_identificado": "Descrição exata do item visto na imagem",
  "cor_e_acabamento": "Cores e materiais identificados",
  "aprovado_para_postar": true,
  "pontos_fortes": ["Iluminação limpa", "Produto em foco nítido"],
  "alertas_anti_ban": ["Nenhum risco detectado" ou "Cuidado com..."],
  "parecer_estrategico": "Recomendação comercial direta para o afiliado maximizar as conversões no carrinho laranja"
}}"""

        payload = {
            "model": cfg.nvidia_modelo_vision or DEFAULT_MODEL,
            "messages": [
                {"role": "system", "content": prompt_sistema},
                {
                    "role": "user",
                    "content": [
                        {"type": "text", "text": prompt_usuario},
                        {"type": "image_url", "image_url": {"url": f"data:{mime};base64,{b64}"}},
                    ],
                },
            ],
            "max_tokens": 600,
            "temperature": 0.2,
        }

        req = urllib.request.Request(
            API_URL,
            data=json.dumps(payload).encode("utf-8"),
            headers={"Authorization": f"Bearer {key}", "Content-Type": "application/json"},
        )

        with urllib.request.urlopen(req, timeout=60) as resp:
            res = json.loads(resp.read().decode("utf-8"))
            texto_raw = res["choices"][0]["message"]["content"].strip()

        # Parse JSON
        m = re.search(r"\{.*\}", texto_raw, re.DOTALL)
        if m:
            dados = json.loads(m.group(0))
        else:
            dados = json.loads(texto_raw)

        dados["ok"] = True
        dados["motor_usado"] = "NVIDIA NIM H100 (Llama 3.2 90B Vision)"
        dados["foto_auditada"] = caminho.name
        return dados

    except Exception as e:
        return {
            "ok": False,
            "erro": f"Erro na auditoria NVIDIA Vision: {e}",
        }


def comparar_produto_vs_video(
    foto_produto_path: Path | str,
    video_path: Path | str,
) -> dict:
    """Extrai um frame do vídeo aos 1.5s e compara visualmente com a foto do produto
    usando Llama 3.2 90B Vision para garantir 100% de consistência antes de postar.
    """
    cfg = cfgmod.carregar()
    key = cfg.nvidia_api_key.strip()
    if not key:
        return {"ok": False, "erro": "Chave NVIDIA não configurada."}

    p_foto = Path(foto_produto_path)
    if not p_foto.is_absolute():
        p_foto = RAIZ / p_foto

    p_vid = Path(video_path)
    if not p_vid.is_absolute():
        p_vid = RAIZ / p_vid

    if not p_foto.exists() or not p_vid.exists():
        return {"ok": False, "erro": "Foto do produto ou vídeo não encontrado."}

    # Extrai frame do vídeo com ffmpeg
    frame_extraido = p_vid.parent / "_frame_anti_ban_temp.jpg"
    cmd = [
        "ffmpeg", "-y",
        "-ss", "00:00:01.500",
        "-i", str(p_vid),
        "-vframes", "1",
        "-q:v", "2",
        str(frame_extraido),
    ]
    try:
        subprocess.run(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, check=True)
    except Exception:
        # Tenta pegar no início se o vídeo tiver menos de 1.5s
        cmd[3] = "00:00:00.500"
        try:
            subprocess.run(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, check=True)
        except Exception as e:
            return {"ok": False, "erro": f"Falha ao extrair frame do vídeo para conferência: {e}"}

    try:
        # O Llama 3.2 Vision da NVIDIA aceita UMA imagem por pedido (mandar duas dava
        # "HTTP 400 Bad Request" e a conferência nunca funcionava). Juntamos as duas
        # lado a lado: ESQUERDA = foto do anúncio, DIREITA = quadro do vídeo.
        from io import BytesIO

        from PIL import Image
        altura = 512
        lados = []
        for caminho in (p_foto, frame_extraido):
            im = Image.open(caminho).convert("RGB")
            lados.append(im.resize((max(1, int(im.width * altura / im.height)), altura)))
        painel = Image.new("RGB", (lados[0].width + lados[1].width + 16, altura), "white")
        painel.paste(lados[0], (0, 0))
        painel.paste(lados[1], (lados[0].width + 16, 0))
        buf = BytesIO()
        painel.save(buf, "JPEG", quality=85)
        b64_painel = base64.b64encode(buf.getvalue()).decode("utf-8")

        prompt = """A imagem tem duas partes. ESQUERDA = foto real do produto vendido na Shopee. DIREITA = quadro do vídeo gerado por IA para divulgar esse produto.
Primeiro descreva o que você VÊ de cada lado (tipo de objeto, cor, formato, quantidade, detalhes marcantes).
Depois compare: o produto do vídeo é o mesmo do anúncio? Diferença de cor, formato, quantidade ou um objeto
diferente pode gerar denúncia de propaganda enganosa e banimento do afiliado. Seja rigoroso e honesto: se não
der para ver o produto no quadro do vídeo, diga isso.

Responda SÓ com um JSON neste formato (preencha com a sua análise real, sem copiar estes textos de instrução):
{
  "visto_no_anuncio": "<descrição curta do produto da esquerda>",
  "visto_no_video": "<descrição curta do que aparece na direita>",
  "fidelidade_visual_score": <número de 0 a 100>,
  "produtos_sao_iguais": <true ou false>,
  "nivel_risco_ban": "<BAIXO, MEDIO ou ALTO>",
  "diferencas_notadas": "<diferenças concretas ou 'nenhuma relevante'>",
  "recomendacao": "<o que fazer antes de postar>"
}"""

        payload = {
            "model": cfg.nvidia_modelo_vision or DEFAULT_MODEL,
            "messages": [
                {
                    "role": "user",
                    "content": [
                        {"type": "text", "text": prompt},
                        {"type": "image_url", "image_url": {"url": f"data:image/jpeg;base64,{b64_painel}"}},
                    ],
                }
            ],
            "max_tokens": 400,
            "temperature": 0.1,
        }

        req = urllib.request.Request(
            API_URL,
            data=json.dumps(payload).encode("utf-8"),
            headers={"Authorization": f"Bearer {key}", "Content-Type": "application/json"},
        )

        with urllib.request.urlopen(req, timeout=60) as resp:
            res = json.loads(resp.read().decode("utf-8"))
            texto_raw = res["choices"][0]["message"]["content"].strip()

        m = re.search(r"\{.*\}", texto_raw, re.DOTALL)
        bruto = m.group(0) if m else texto_raw
        try:
            dados = json.loads(bruto)
        except json.JSONDecodeError:
            # o modelo às vezes escapa caracteres de um jeito inválido (\_ \' …)
            dados = json.loads(re.sub(r'\\(?!["\\/bfnrtu])', "", bruto))
        dados["ok"] = True
        dados["motor"] = "NVIDIA NIM · Llama 3.2 90B Vision"
        return dados
    except Exception as e:
        return {"ok": False, "erro": f"Erro na comparação NVIDIA Vision: {e}"}
    finally:
        if frame_extraido.exists():
            try:
                frame_extraido.unlink()
            except Exception:
                pass


def gerar_ganchos_nvidia(produto: str, dor: str, categoria: str = "") -> dict:
    """Gera ganchos magnéticos de alta retenção utilizando o modelo Llama 3.2 90B da NVIDIA."""
    cfg = cfgmod.carregar()
    key = cfg.nvidia_api_key.strip()
    if not key:
        return {"ok": False, "erro": "Chave NVIDIA não configurada."}

    prompt = f"""Você é o Especialista em Retenção e Ganchos Virais no TikTok Shop Brasil da NVIDIA AI.
Produto: "{produto}"
Dor do cliente: "{dor}"
Categoria: "{categoria or 'Achadinho'}"

Crie 3 opções de ganchos de 2 segundos que param o feed no primeiro milissegundo:
1. Choque / Anti-Intuitivo
2. Curiosidade Irresistível
3. Segredo Revelado / Prova Visual

Retorne estritamente um JSON:
{{
  "ganchos": [
    {{"tipo": "Choque", "fala": "...", "texto_tela": "..."}},
    {{"tipo": "Curiosidade", "fala": "...", "texto_tela": "..."}},
    {{"tipo": "Segredo", "fala": "...", "texto_tela": "..."}}
  ],
  "motivo_psicologico": "Explicação curta do gatilho"
}}"""

    payload = {
        "model": cfg.nvidia_modelo_vision or DEFAULT_MODEL,
        "messages": [{"role": "user", "content": prompt}],
        "max_tokens": 400,
        "temperature": 0.7,
    }

    try:
        req = urllib.request.Request(
            API_URL,
            data=json.dumps(payload).encode("utf-8"),
            headers={"Authorization": f"Bearer {key}", "Content-Type": "application/json"},
        )
        with urllib.request.urlopen(req, timeout=45) as resp:
            res = json.loads(resp.read().decode("utf-8"))
            raw = res["choices"][0]["message"]["content"].strip()
            m = re.search(r"\{.*\}", raw, re.DOTALL)
            dados = json.loads(m.group(0)) if m else json.loads(raw)
            dados["ok"] = True
            return dados
    except Exception as e:
        return {"ok": False, "erro": f"Erro ao gerar ganchos NVIDIA: {e}"}
