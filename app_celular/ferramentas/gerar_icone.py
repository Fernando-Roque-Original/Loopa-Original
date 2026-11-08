# Gera o ícone do app (mipmap PNG) com Pillow.
# Uso: python gerar_icone.py <pasta_res>
import os
import sys

from PIL import Image, ImageDraw

TAMANHOS = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
LARANJA = (238, 77, 45, 255)
BRANCO = (255, 255, 255, 255)


def desenhar(tam: int) -> Image.Image:
    escala = 4  # desenha grande e reduz (antialias)
    t = tam * escala
    img = Image.new("RGBA", (t, t), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    m = int(t * 0.04)
    d.rounded_rectangle([m, m, t - m, t - m], radius=int(t * 0.22), fill=LARANJA)
    # "tela de celular" branca
    cw, ch = int(t * 0.42), int(t * 0.64)
    cx0, cy0 = (t - cw) // 2, (t - ch) // 2
    d.rounded_rectangle([cx0, cy0, cx0 + cw, cy0 + ch], radius=int(t * 0.07), fill=BRANCO)
    # triângulo de "play" laranja
    px, py = t // 2 + int(t * 0.02), t // 2
    r = int(t * 0.11)
    d.polygon([(px - r, py - int(r * 1.15)), (px - r, py + int(r * 1.15)), (px + int(r * 1.1), py)], fill=LARANJA)
    return img.resize((tam, tam), Image.LANCZOS)


def main() -> None:
    res = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), "..", "res")
    for nome, tam in TAMANHOS.items():
        pasta = os.path.join(res, "mipmap-" + nome)
        os.makedirs(pasta, exist_ok=True)
        desenhar(tam).save(os.path.join(pasta, "ic_launcher.png"))
    print("Ícones gerados em", os.path.abspath(res))


if __name__ == "__main__":
    main()
