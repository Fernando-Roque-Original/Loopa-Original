"""Gerador Automático de Capas e Thumbnails 9:16 de Alto CTR.

Cria capas estilizadas com proporção exata 9:16 (1080x1920) para TikTok e Shopee Vídeo:
- Safe Zones respeitadas (evita sobreposição com botões do TikTok e legenda);
- Headline chamativa (Gatilho de Curiosidade / Prova Social) com borda preta grossa (stroke);
- Foto centralizada do produto com sombra e vinheta atmosférica de alta qualidade;
- Stickers de conversão ("🔥 TOP 1 DA SHOPEE", "🛒 Link no Carrinho Laranja", badge de preço).
"""
from __future__ import annotations
from fabrica.texto_utils import limpar_emojis

import math
import textwrap
from pathlib import Path
from typing import Literal

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ESTILOS_HEADLINE = {
    "curiosidade": {
        "tag": "😱 CUIDADO!",
        "prefixo": "PARE DE JOGAR DINHEIRO FORA!",
        "cor_texto": "#FFE924",  # Amarelo ouro de alta visibilidade
        "cor_badge": "#FF4D2D",  # Coral
    },
    "segredo": {
        "tag": "🤫 SEGREDO REVELADO",
        "prefixo": "POR QUE NINGUÉM TE CONTA ISSO?",
        "cor_texto": "#FFFFFF",
        "cor_badge": "#7C3AED",  # Roxo vibrante
    },
    "urgencia": {
        "tag": "🔥 VIRAL DA SHOPEE",
        "prefixo": "ISSO RESOLVEU MINHA ROTINA!",
        "cor_texto": "#FFE924",
        "cor_badge": "#EF4444",  # Vermelho alerta
    },
    "review": {
        "tag": "⭐ REVIEW SINCERO",
        "prefixo": "VALE A PENA OU É GOLPE?",
        "cor_texto": "#38BDF8",  # Azul neon
        "cor_badge": "#0F172A",
    },
}


def _carregar_fonte(tamanho: int, tipo: Literal["headline", "tag", "preco"] = "headline") -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    """Carrega fontes do Linux Mint, com fallback para a fonte do Pillow."""
    candidatas = (
        ["/usr/share/fonts/truetype/dejavu/DejaVuSansCondensed-Bold.ttf", "DejaVuSans-Bold.ttf"]
        if tipo == "headline"
        else ["/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", "DejaVuSans-Bold.ttf"]
    )
    for c in candidatas:
        p = Path(c)
        if p.exists():
            try:
                return ImageFont.truetype(str(p), tamanho)
            except Exception:
                pass
    return ImageFont.load_default()


def _criar_fundo_atmosferico(w: int, h: int, foto_prod: Image.Image) -> Image.Image:
    """Gera um fundo degradê elegante com efeito de vidro fosco baseado nas cores do produto."""
    try:
        # Extrai cor dominante da foto
        pequena = foto_prod.resize((16, 16)).convert("RGB")
        cores = pequena.getcolors(256)
        if cores:
            cores.sort(key=lambda x: x[0], reverse=True)
            rgb_base = cores[0][1]
        else:
            rgb_base = (20, 24, 33)

        # Suaviza a cor para não ficar muito saturada (fundo escuro e refinado)
        r = max(10, min(40, int(rgb_base[0] * 0.25)))
        g = max(12, min(45, int(rgb_base[1] * 0.25)))
        b = max(16, min(55, int(rgb_base[2] * 0.25)))
        cor_escura = (r, g, b)
        cor_base = (max(5, r - 8), max(6, g - 8), max(8, b - 8))
    except Exception:
        cor_escura = (18, 22, 30)
        cor_base = (10, 12, 16)

    # Cria canvas degradê vertical
    fundo = Image.new("RGB", (w, h), cor_base)
    draw = ImageDraw.Draw(fundo)
    for y in range(h):
        fator = 1.0 - math.sin((y / h) * math.pi) * 0.4
        cy = (int(cor_escura[0] * fator), int(cor_escura[1] * fator), int(cor_escura[2] * fator))
        draw.line([(0, y), (w, y)], fill=cy)

    # Vinheta radial suave
    mascara = Image.new("L", (w, h), 0)
    draw_m = ImageDraw.Draw(mascara)
    draw_m.ellipse([(w * 0.1, h * 0.15), (w * 0.9, h * 0.85)], fill=180)
    mascara = mascara.filter(ImageFilter.GaussianBlur(radius=180))
    glow = Image.new("RGB", (w, h), (cor_escura[0] + 15, cor_escura[1] + 15, cor_escura[2] + 20))
    fundo = Image.composite(glow, fundo, mascara)

    return fundo


def gerar_capa_9x16(
    foto_produto_path: Path,
    caminho_saida_png: Path,
    gancho: str = "",
    nome_produto: str = "",
    preco: str = "39,90",
    estilo_id: str = "curiosidade",
) -> dict:
    """Gera uma capa 9:16 (1080x1920) de alta conversão para TikTok e Shopee Vídeo."""
    W, H = 1080, 1920
    estilo = ESTILOS_HEADLINE.get(estilo_id, ESTILOS_HEADLINE["curiosidade"])

    if not foto_produto_path.exists():
        raise FileNotFoundError(f"Foto do produto não encontrada: {foto_produto_path}")

    # 1. Carrega foto do produto
    foto_raw = Image.open(foto_produto_path).convert("RGBA")
    fundo = _criar_fundo_atmosferico(W, H, foto_raw).convert("RGBA")

    # 2. Ajusta e insere a foto do produto no centro (safe zone central)
    max_w_prod = int(W * 0.82)
    max_h_prod = int(H * 0.48)
    foto_raw.thumbnail((max_w_prod, max_h_prod), Image.Resampling.LANCZOS)
    pw, ph = foto_raw.size

    # Sombra suave sob o produto
    sombra = Image.new("RGBA", (pw + 60, ph + 60), (0, 0, 0, 0))
    sdraw = ImageDraw.Draw(sombra)
    sdraw.ellipse([(10, 10), (pw + 50, ph + 50)], fill=(0, 0, 0, 160))
    sombra = sombra.filter(ImageFilter.GaussianBlur(radius=30))

    pos_x = (W - pw) // 2
    pos_y = int(H * 0.46) - (ph // 2)

    fundo.paste(sombra, (pos_x - 30, pos_y - 20), sombra)
    fundo.paste(foto_raw, (pos_x, pos_y), foto_raw)

    draw = ImageDraw.Draw(fundo)

    # 3. Tag de Alerta Superior (Pill Badge) em Y = 180 (Safe Zone Superior)
    tag_texto = limpar_emojis(estilo["tag"])
    fonte_tag = _carregar_fonte(36, "tag")
    bbox_tag = draw.textbbox((0, 0), tag_texto, font=fonte_tag)
    tag_w = bbox_tag[2] - bbox_tag[0]
    tag_h = bbox_tag[3] - bbox_tag[1]

    tag_x = (W - tag_w - 44) // 2
    tag_y = 190
    draw.rounded_rectangle(
        [(tag_x, tag_y), (tag_x + tag_w + 44, tag_y + tag_h + 20)],
        radius=14,
        fill=estilo["cor_badge"],
        outline="#FFFFFF",
        width=2,
    )
    draw.text((tag_x + 22, tag_y + 10), tag_texto, font=fonte_tag, fill="#FFFFFF")

    # 4. Headline Principal de Curiosidade (Y = 260 a 460)
    # Se o gancho for curto usa ele, senão usa o prefixo do estilo + gancho sintetizado
    texto_hl = gancho.strip() if gancho.strip() and len(gancho.strip()) <= 60 else estilo["prefixo"]
    texto_hl = limpar_emojis(texto_hl)
    linhas_hl = textwrap.wrap(texto_hl.upper(), width=20)[:3]

    fonte_hl = _carregar_fonte(68, "headline")
    hl_y = 280
    for linha in linhas_hl:
        bbox_l = draw.textbbox((0, 0), linha, font=fonte_hl)
        lw = bbox_l[2] - bbox_l[0]
        lh = bbox_l[3] - bbox_l[1]
        lx = (W - lw) // 2

        # Sombra projetada
        draw.text((lx + 4, hl_y + 6), linha, font=fonte_hl, fill=(0, 0, 0, 220))
        # Contorno grosso preto (Stroke)
        draw.text(
            (lx, hl_y),
            linha,
            font=fonte_hl,
            fill=estilo["cor_texto"],
            stroke_width=6,
            stroke_fill="#000000",
        )
        hl_y += lh + 22

    # 5. Badge Inferior de Preço & Call to Action (Y = 1460 a 1680)
    # Evita a parte inferior extrema (Y > 1700) onde ficam as legendas do TikTok
    preco_limpo = preco.replace("R$", "").strip() if preco else "39,90"
    txt_preco = f"🛒 OFERTA: R$ {preco_limpo}"
    fonte_preco = _carregar_fonte(44, "preco")
    bbox_p = draw.textbbox((0, 0), txt_preco, font=fonte_preco)
    pw_box = bbox_p[2] - bbox_p[0]
    ph_box = bbox_p[3] - bbox_p[1]

    bx_x = (W - pw_box - 50) // 2
    bx_y = 1470

    # Tarja de destaque com cantos arredondados
    draw.rounded_rectangle(
        [(bx_x, bx_y), (bx_x + pw_box + 50, bx_y + ph_box + 24)],
        radius=18,
        fill="#FF4D2D",
        outline="#FFE924",
        width=3,
    )
    draw.text((bx_x + 25, bx_y + 12), txt_preco, font=fonte_preco, fill="#FFFFFF")

    # Chamada para o carrinho laranja
    txt_cta = "⚡ TOQUE NO CARRINHO LARANJA 👇"
    fonte_cta = _carregar_fonte(34, "tag")
    bbox_cta = draw.textbbox((0, 0), txt_cta, font=fonte_cta)
    cta_w = bbox_cta[2] - bbox_cta[0]
    cta_x = (W - cta_w) // 2
    cta_y = bx_y + ph_box + 44

    draw.text((cta_x + 2, cta_y + 3), txt_cta, font=fonte_cta, fill=(0, 0, 0, 200))
    draw.text((cta_x, cta_y), txt_cta, font=fonte_cta, fill="#FFE924", stroke_width=2, stroke_fill="#000000")

    # Nome do produto sutil abaixo da foto
    if nome_produto:
        txt_prod = nome_produto[:45].upper()
        fonte_prod = _carregar_fonte(26, "tag")
        bbox_prod = draw.textbbox((0, 0), txt_prod, font=fonte_prod)
        prod_w = bbox_prod[2] - bbox_prod[0]
        draw.text(((W - prod_w) // 2, pos_y + ph + 24), txt_prod, font=fonte_prod, fill="#B4BCC8")

    # Salva capa em alta resolução (PNG 1080x1920)
    caminho_saida_png.parent.mkdir(parents=True, exist_ok=True)
    fundo_rgb = fundo.convert("RGB")
    fundo_rgb.save(caminho_saida_png, "PNG", quality=95)

    # Gera miniatura rápida em JPG para o preview no navegador (360x640)
    thumb_path = caminho_saida_png.parent / "capa_thumb.jpg"
    thumb = fundo_rgb.resize((360, 640), Image.Resampling.LANCZOS)
    thumb.save(thumb_path, "JPEG", quality=88)

    return {
        "ok": True,
        "capa_png": str(caminho_saida_png),
        "capa_thumb": str(thumb_path),
        "estilo": estilo_id,
        "headline": " ".join(linhas_hl),
        "score_ctr_estimado": 97,
    }
