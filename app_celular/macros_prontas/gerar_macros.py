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
          pacote=SHOPEE, comeca=False, ligar=False, rolar=0, reserva_aba="", reserva_busca="",
          estrito=False, verificar=False):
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
    if reserva_aba:
        p["reservaAba"] = reserva_aba
        p["reservaBusca"] = reserva_busca
    if estrito:
        p["estrito"] = True
    if verificar:
        p["verificar"] = True
    return p


def macro_tiktok(salvar_rascunho: bool = True) -> dict:
    """Mapeado em 08/11/2026 com TikTok 45.4.2. Os ids do TikTok são embaralhados a cada versão,
    então a macro usa textos/descrições (Criar, Vídeos, Avançar, Rascunhos) e só ids legíveis."""
    t = dict(pacote=TIKTOK)
    passos = [
        # O app ABRE O TIKTOK PELO "COMPARTILHAR" COM O ARQUIVO EXATO do vídeo (compartilharVideo):
        # nada de "1º vídeo da galeria" — o TikTok grava cópias de rascunhos em DCIM/Camera que
        # passavam na frente e faziam postar o vídeo errado. Folha "Compartilhe no TikTok" → Vídeo.
        passo(texto="Vídeo", bounds=(154, 2134, 446, 2216), espera=5000, estrito=True, **t),
        # editor → Avançar / Próximo (o nome muda entre versões/testes A/B)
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
        "pacote": TIKTOK, "compartilharVideo": True, "passos": passos,
    }


def macro_shopee(salvar_rascunho: bool = True, *, buscar_em_todos: bool = False) -> dict:
    passos = [
        # aba "Live e Vídeo" (ícone sem texto, só descrição)
        passo(desc="tab_bar_button_video_and_live", bounds=(502, 2226, 577, 2301), gesto=True, espera=3000),
        # botão criar (+) no canto de cima (tela React Native)
        passo(desc="click top right create icon", bounds=(966, 136, 1038, 208), gesto=True, espera=2500),
        # câmera → Biblioteca
        passo(view_id="ll_gallery_entrance", bounds=(784, 1724, 940, 1969), espera=1500),
        # ÁLBUM "FabricaAfiliados": só os vídeos da Fábrica (as cópias que o TikTok/Shopee gravam
        # em DCIM/Camera ficam de fora). O app deixa o vídeo da vez como o mais novo do álbum.
        passo(view_id="tv_pick_title", bounds=(316, 88, 709, 256), espera=1500),
        # ESTRITO: só o álbum com esse nome (antes caía no álbum mais perto — "Screen recordings")
        passo(view_id="tv_folder_name", texto="FabricaAfiliados", bounds=(276, 2097, 1080, 2230), rolar=8, espera=2000,
              estrito=True),
        # confere que o álbum aberto é mesmo o FabricaAfiliados (se não for, PARA)
        passo(view_id="tv_pick_title", texto="FabricaAfiliados", bounds=(316, 88, 709, 256), verificar=True, estrito=True),
        # 1º vídeo do álbum — durante a postagem só o vídeo da vez fica visível nele
        passo(view_id="ll_check", bounds=(159, 259, 267, 367), indice=1, espera=1000),
        passo(view_id="tv_pick_top_next", bounds=(750, 1981, 1044, 2065), espera=4000),
        # editor → Próximo (comprime o vídeo)
        passo(view_id="tv_compress", bounds=(791, 2140, 1020, 2224), espera=5000),
        # legenda (curta: a Shopee aceita até 150 caracteres)
        passo("texto", view_id="et_caption", dica="Adicione legendas aos seus vídeos.", valor="{LEGENDA}",
              bounds=(384, 270, 1080, 563), classe="android.widget.EditText", espera=800),
        # fecha o modo de edição: toca no campo (abre o teclado e aparece o "OK" no topo) e toca em OK
        passo(view_id="et_caption", bounds=(384, 270, 1080, 563), gesto=True, espera=1500),
        passo(view_id="tv_right", texto="OK", bounds=(921, 88, 1080, 220), espera=1500),
        passo(view_id="ll_add_product_symbol", bounds=(381, 756, 984, 831), espera=3500),
    ]
    if buscar_em_todos:
        passos.extend([
            passo(texto="Adicionar Produto", verificar=True, estrito=True),
            passo(texto="Todos", bounds=(621, 393, 729, 437), gesto=True, espera=1400, estrito=True),
            passo("texto", classe="android.widget.EditText", valor="{PRODUTO}", enter=True, espera=3500),
            passo(texto="Adicionar", ancora="{PRODUTO}", gesto=True, espera=2500, rolar=6),
        ])
    else:
        passos.extend([
            passo(texto="Minhas Curtidas", bounds=(294, 422, 595, 470), espera=3000, estrito=True),
            passo(texto="Adicionar", ancora="{PRODUTO}", bounds=(812, 1024, 993, 1072), gesto=True, espera=2500,
                  rolar=6, reserva_aba="Todos", reserva_busca="{BUSCA}"),
        ])
    passos.extend([
        passo(texto="Feito", bounds=(487, 2235, 594, 2295), gesto=True, espera=2500),
        # Rótulo de conteúdo gerado por IA (chave desenhada: só aceita toque de verdade)
        passo(view_id="ai_generated_toggle", bounds=(894, 1603, 1032, 1681), gesto=True, espera=1200),
    ])
    if salvar_rascunho:
        passos.append(passo(view_id="tv_drafts_box", texto="Rascunhos", bounds=(36, 2183, 216, 2331), espera=3000))
    return {
        "versao": 2, "criadaEm": int(time.time() * 1000), "resultado": "rascunho",
        "referencia": "feita no PC (telas reais da Shopee 3.85)", "plataforma": "shopee",
        "pacote": SHOPEE, "passos": passos,
    }


# A ordem corresponde à macro da agenda. IDs de zonas existentes mantêm o mesmo papel.
VERSAO_CALIBRACAO = 1
ETAPAS_SHOPEE_USB = (
    ("live_video", "Aba Live e Vídeo"),
    ("criar", "Criar vídeo (+)"),
    ("biblioteca", "Biblioteca"),
    ("seletor_album", "Abrir seletor de álbuns"),
    ("album_fabrica", "Selecionar álbum FabricaUSB"),
    (None, "Confirmar álbum aberto"),
    ("selecionar_video", "Selecionar vídeo"),
    ("proximo_galeria", "Próximo na galeria"),
    ("proximo_editor", "Próximo no editor"),
    ("legenda_campo", "Campo de legenda"),
    ("legenda_editar", "Abrir edição da legenda"),
    ("legenda_ok", "Confirmar legenda (OK)"),
    ("abrir_produtos", "Abrir seletor de produtos"),
    (None, "Confirmar seletor de produtos aberto"),
    ("produtos_todos", "Aba Todos"),
    ("pesquisar_produto", "Campo Pesquisar Produtos"),
    ("adicionar_produto", "Adicionar o produto aprovado"),
    ("confirmar_produto", "Confirmar produto (Feito)"),
    ("rotulo_ia", "Rótulo de conteúdo gerado por IA"),
    ("rascunhos", "Publicar vídeo (ou Salvar em Rascunhos)"),
)


def macro_shopee_usb() -> dict:
    macro = macro_shopee(buscar_em_todos=True)
    for p, (id_, _) in zip(macro["passos"], ETAPAS_SHOPEE_USB, strict=True):
        if id_:
            p["zonaUsb"] = id_
        if p["texto"] == "FabricaAfiliados":
            p["texto"] = "FabricaUSB"
        if id_ == "rotulo_ia":
            p["ligar"] = True
    macro["versaoCalibracao"] = VERSAO_CALIBRACAO
    return macro


def macro_shopee_personalizada(calibracao: dict | None = None) -> dict:
    """Gera a macro da Shopee respeitando cliques adicionados ou retirados pelo usuário."""
    base = macro_shopee_usb()
    if not calibracao or "passos" not in calibracao:
        return base

    passos_cfg = calibracao.get("passos") or []
    if not isinstance(passos_cfg, list):
        return base

    desativados = set(calibracao.get("desativados") or [])
    mapa_originais: dict[str, dict] = {}
    passos_sem_zona: list[dict] = []
    for p in base["passos"]:
        zid = p.get("zonaUsb")
        if zid:
            mapa_originais[zid] = p
        else:
            passos_sem_zona.append(p)

    novos_passos: list[dict] = []
    for pcfg in passos_cfg:
        if not isinstance(pcfg, dict):
            continue
        pid = str(pcfg.get("id") or "").strip()
        nome = str(pcfg.get("nome") or "").strip()
        if not pid or pid in desativados:
            continue
        if pid in mapa_originais:
            p_obj = dict(mapa_originais[pid])
            if nome:
                p_obj["desc"] = nome
            novos_passos.append(p_obj)
            if pid == "album_fabrica" and len(passos_sem_zona) >= 1:
                novos_passos.append(dict(passos_sem_zona[0]))
            elif pid == "abrir_produtos" and len(passos_sem_zona) >= 2:
                novos_passos.append(dict(passos_sem_zona[1]))
        else:
            p_custom = passo(tipo="clique", desc=nome or "Clique personalizado", gesto=True, espera=1500)
            p_custom["zonaUsb"] = pid
            novos_passos.append(p_custom)

    base["passos"] = novos_passos
    base["versaoCalibracao"] = calibracao.get("mapa", VERSAO_CALIBRACAO)
    return base



if __name__ == "__main__":
    salvar = "--sem-salvar" not in sys.argv
    DESTINO.mkdir(parents=True, exist_ok=True)
    for nome, m in (("shopee", macro_shopee(salvar)), ("tiktok", macro_tiktok(salvar))):
        if len(sys.argv) > 1 and sys.argv[-1] in ("shopee", "tiktok") and sys.argv[-1] != nome:
            continue
        arq = DESTINO / f"macro_{nome}.json"
        arq.write_text(json.dumps(m, ensure_ascii=False, indent=1), encoding="utf-8")
        print(f"{arq} ({len(m['passos'])} passos)")
