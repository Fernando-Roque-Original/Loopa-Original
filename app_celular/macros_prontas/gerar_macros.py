"""Gera as macros prontas (feitas no PC a partir das telas reais) e coloca na Central.

Uso:  .venv\\Scripts\\python.exe app_celular\\macros_prontas\\gerar_macros.py [--sem-salvar]

O app do celular baixa a macro na próxima sincronização (se for mais nova que a dele).
Mapeado em 07/11/2026 com Shopee 3.85.37 (Galaxy S20 FE, 1080x2400). Se a Shopee mudar
as telas, gere o diagnóstico no celular (Aprender) e ajuste os ids aqui.
"""
from __future__ import annotations

import json
import sys
import time
from pathlib import Path

RAIZ = Path(__file__).resolve().parents[2]
DESTINO = RAIZ / "saida" / "celular" / "macros"
L, A = 1080, 2400
SHOPEE = "com.shopee.br"


TIKTOK = "com.zhiliaoapp.musically"


def passo(tipo="clique", *, view_id="", texto="", desc="", dica="", valor="", bounds=(0, 0, 0, 0),
          classe="", gesto=False, espera=0, enter=False, indice=-1, opcional=False, ancora="",
          pacote=SHOPEE, comeca=False, ligar=False, rolar=0):
    p = {
        "tipo": tipo, "valor": valor, "valorOriginal": valor,
        "viewId": f"{pacote}:id/{view_id}" if view_id else "",
        "texto": texto, "textoOriginal": texto, "desc": desc, "classe": classe, "pacote": pacote,
        "dica": dica, "textoInterno": "", "textoInternoOriginal": "", "indice": indice,
        "bounds": list(bounds), "telaL": L, "telaA": A, "editavel": tipo == "texto", "tempo": 0,
    }
    if gesto:
        p["gesto"] = True
    if espera:
        p["espera"] = espera
    if enter:
        p["enter"] = True
    if opcional:
        p["opcional"] = True
    if ancora:
        p["ancora"] = ancora
    if comeca:
        p["comeca"] = True
    if ligar:
        p["ligar"] = True
    if rolar:
        p["rolar"] = rolar
    return p


def macro_tiktok(salvar_rascunho: bool = True) -> dict:
    """Mapeado em 08/11/2026 com TikTok 45.4.2. Os ids do TikTok são embaralhados a cada versão,
    então a macro usa textos/descrições (Criar, Vídeos, Avançar, Rascunhos) e só ids legíveis."""
    t = dict(pacote=TIKTOK)
    passos = [
        passo(desc="Criar", bounds=(432, 2208, 648, 2355), espera=3500, **t),
        # galeria (miniatura no canto de baixo)
        passo(view_id="upload_hot_area", bounds=(0, 2124, 204, 2328), espera=2500, **t),
        # espera a grade carregar as miniaturas (com pressa o toque na bolinha não marca nada)
        passo(desc="Vídeos", bounds=(239, 232, 447, 367), espera=4000, **t),
        # 1º vídeo da grade (o app deixa o vídeo da fila como o mais recente): bolinha de seleção
        passo(classe="android.widget.Button", bounds=(258, 391, 342, 463), gesto=True, espera=1200, **t),
        # o botão se chama "Avançar" ou "Próximo (1)" conforme a versão/teste do TikTok
        passo(texto="Avançar||Próximo", comeca=True, bounds=(552, 2175, 1044, 2307), espera=5000, **t),
        # editor → Avançar / Próximo
        passo(texto="Avançar||Próximo", comeca=True, bounds=(702, 2154, 887, 2214), espera=4000, **t),
        # legenda
        passo("texto", dica="Adicionar descrição...", valor="{LEGENDA}", bounds=(48, 245, 615, 710),
              classe="android.widget.EditText", espera=1200, **t),
        # abre a folha "Mais opções" (clique de acessibilidade: funciona mesmo com o teclado aberto)
        passo(desc="Mais opções", bounds=(0, 1363, 1080, 1525), espera=2500, **t),
        # Rótulo "Conteúdo gerado por IA" (fica mais para baixo na folha; só liga se estiver desligado)
        passo(desc="Conteúdo gerado por IA", comeca=True, ligar=True, rolar=6,
              bounds=(48, 1323, 1032, 1659), espera=2000, **t),
        # confirmação "Etiquetagem de conteúdo gerado por IA" → Ativar (só na 1ª vez em cada post)
        passo(texto="Ativar", bounds=(96, 1977, 984, 2133), opcional=True, espera=1500, **t),
        # fecha a folha "Mais opções" (só aperta Voltar se a folha ainda estiver aberta)
        passo("voltar", texto="Conteúdo gerado por IA", bounds=(180, 1371, 742, 1437), espera=2000, **t),
    ]
    if salvar_rascunho:
        passos.append(passo(texto="Rascunhos", bounds=(36, 2175, 528, 2319), espera=4000, **t))
    return {
        "versao": 2, "criadaEm": int(time.time() * 1000), "resultado": "rascunho",
        "referencia": "feita no PC (telas reais do TikTok 45.4)", "plataforma": "tiktok",
        "pacote": TIKTOK, "passos": passos,
    }


def macro_shopee(salvar_rascunho: bool = True) -> dict:
    passos = [
        # aba "Live e Vídeo" (ícone sem texto, só descrição)
        passo(desc="tab_bar_button_video_and_live", bounds=(502, 2226, 577, 2301), gesto=True, espera=3000),
        # botão criar (+) no canto de cima (tela React Native)
        passo(desc="click top right create icon", bounds=(966, 136, 1038, 208), gesto=True, espera=2500),
        # câmera → Biblioteca
        passo(view_id="ll_gallery_entrance", bounds=(784, 1724, 940, 1969), espera=1500),
        # filtro "Vídeo" da galeria
        passo(desc="Vídeo", bounds=(360, 259, 720, 391), espera=1500),
        # 1º vídeo (o app deixa o vídeo da fila como o mais recente)
        passo(view_id="ll_check", bounds=(159, 394, 267, 502), indice=1, espera=1000),
        passo(view_id="tv_pick_top_next", bounds=(750, 1981, 1044, 2065), espera=4000),
        # editor → Próximo (comprime o vídeo)
        passo(view_id="tv_compress", bounds=(791, 2140, 1020, 2224), espera=5000),
        # legenda (curta: a Shopee aceita até 150 caracteres)
        passo("texto", view_id="et_caption", dica="Adicione legendas aos seus vídeos.", valor="{LEGENDA}",
              bounds=(384, 270, 1080, 563), classe="android.widget.EditText", espera=800),
        # fecha o modo de edição: toca no campo (abre o teclado e aparece o "OK" no topo) e toca em OK
        passo(view_id="et_caption", bounds=(384, 270, 1080, 563), gesto=True, espera=1500),
        passo(view_id="tv_right", texto="OK", bounds=(921, 88, 1080, 220), espera=1500),
        # Adicionar produto → busca pelo nome → 1º resultado → Feito
        passo(view_id="ll_add_product_symbol", bounds=(381, 756, 984, 831), espera=3500),
        passo("texto", dica="Pesquisar Produtos", valor="{BUSCA}", bounds=(138, 266, 1005, 322),
              classe="android.widget.EditText", enter=True, espera=4500),
        # "Adicionar" da linha cujo nome bate com o produto do vídeo (a ordem dos resultados muda)
        # o produto exato pode estar mais abaixo nos resultados: rola até 8 vezes procurando o NOME
        # (nunca escolhe um parecido — é o produto certo que gera a comissão)
        passo(texto="Adicionar", ancora="{PRODUTO}", bounds=(812, 1024, 993, 1072), gesto=True, espera=2500, rolar=8),
        passo(texto="Feito", bounds=(487, 2235, 594, 2295), gesto=True, espera=2500),
        # Rótulo de conteúdo gerado por IA (chave desenhada: só aceita toque de verdade)
        passo(view_id="ai_generated_toggle", bounds=(894, 1603, 1032, 1681), gesto=True, espera=1200),
    ]
    if salvar_rascunho:
        passos.append(passo(view_id="tv_drafts_box", texto="Rascunhos", bounds=(36, 2183, 216, 2331), espera=3000))
    return {
        "versao": 2, "criadaEm": int(time.time() * 1000), "resultado": "rascunho",
        "referencia": "feita no PC (telas reais da Shopee 3.85)", "plataforma": "shopee",
        "pacote": SHOPEE, "passos": passos,
    }


if __name__ == "__main__":
    salvar = "--sem-salvar" not in sys.argv
    DESTINO.mkdir(parents=True, exist_ok=True)
    for nome, m in (("shopee", macro_shopee(salvar)), ("tiktok", macro_tiktok(salvar))):
        if len(sys.argv) > 1 and sys.argv[-1] in ("shopee", "tiktok") and sys.argv[-1] != nome:
            continue
        arq = DESTINO / f"macro_{nome}.json"
        arq.write_text(json.dumps(m, ensure_ascii=False, indent=1), encoding="utf-8")
        print(f"{arq} ({len(m['passos'])} passos)")
