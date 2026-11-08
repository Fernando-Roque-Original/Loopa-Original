"""Radar de Tendências: produtos EM ALTA e EM ASCENSÃO, com dados reais e conta aberta.

Nada aqui é inventado: cada nota vem de números que uma fonte informou (vendas,
nota, comissão, preço) e de como esses números MUDARAM entre leituras.

Fontes (todas autorizadas):
  - Shopee Afiliados Open API (productOfferV2): vendas, nota, comissão, foto, link.
    Precisa de SHOPEE_APP_ID + SHOPEE_SECRET.
  - Extensão do Chrome: quando você abre uma busca/categoria/"mais vendidos" da
    Shopee e clica em "Mandar para o Radar", ela lê os cartões que você está vendo.
  - Google Trends (RSS público): termos de busca subindo no Brasil.
  - Apify (opcional, sua conta): vídeos em alta de uma hashtag do TikTok, com views reais.
  - Bright Data (opcional, sua conta): produtos do TikTok Shop por palavra-chave.

"Em ascensão" = vendas crescendo rápido entre duas leituras e ainda sem saturar.
Por isso o radar guarda um histórico: quanto mais vezes ele lê, melhor a previsão.
"""
from __future__ import annotations

import json
import math
import os
import re
import threading
import time
import unicodedata
import xml.etree.ElementTree as ET
from datetime import datetime
from pathlib import Path

import requests

from fabrica import config as cfgmod

RAIZ = cfgmod.RAIZ
PASTA = RAIZ / "saida" / "radar"
ARQ_CANDIDATOS = PASTA / "candidatos.json"
ARQ_EXTRAS = PASTA / "extras.json"
_LOCK = threading.RLock()
MAX_HIST = 60
MAX_CANDIDATOS = 800
JANELA_MIN_H = 6  # menos que isso entre leituras não dá para medir crescimento

NICHOS: dict[str, tuple[str, ...]] = {
    "cozinha": ("cozinha", "panela", "seladora", "triturador", "processador", "air fryer", "pote", "tempero", "garrafa", "copo", "faca", "fatiador"),
    "casa": ("organizador", "suporte", "dispenser", "banheiro", "cabide", "prateleira", "tapete", "cortina", "luminaria", "luminária", "lampada", "lâmpada", "led"),
    "limpeza": ("limpeza", "escova", "rodo", "mop", "aspirador", "esfregão", "removedor", "pano"),
    "beleza": ("maquiagem", "skin", "cabelo", "escova secadora", "chapinha", "unha", "perfume", "sérum", "serum", "batom", "cílios"),
    "moda": ("camiseta", "blusa", "vestido", "calça", "legging", "tênis", "tenis", "bolsa", "short", "top", "academia"),
    "pet": ("pet", "cachorro", "gato", "coleira", "comedouro", "areia", "tira pelos"),
    "tech": ("fone", "carregador", "cabo", "celular", "bluetooth", "smartwatch", "relógio", "relogio", "mouse", "teclado", "suporte celular", "câmera", "camera"),
    "bebê": ("bebê", "bebe", "infantil", "fralda", "mamadeira", "brinquedo"),
    "fitness": ("fitness", "academia", "elástico", "elastico", "garrafa", "corda", "halter", "yoga"),
}
PALAVRAS_PADRAO = ("achadinhos casa", "utilidades cozinha", "organizador", "limpeza", "gadget")


# ---------------------------------------------------------------- utilidades
def _slug(txt: str) -> str:
    txt = unicodedata.normalize("NFKD", str(txt or "")).encode("ascii", "ignore").decode().lower()
    return re.sub(r"[^a-z0-9]+", "-", txt).strip("-")[:70] or "produto"


def numero(valor) -> float | None:
    """'R$ 1.299,90' → 1299.9 · '1,2 mil' → 1200 · '10mil+' → 10000 · 523 → 523."""
    if valor is None or valor == "":
        return None
    if isinstance(valor, (int, float)):
        return float(valor)
    t = str(valor).lower().replace("r$", "").replace("+", "").strip()
    mult = 1.0
    if re.search(r"\bmi\b|milh", t):
        mult = 1_000_000
    elif "mil" in t or re.search(r"\d\s*k\b", t):
        mult = 1_000
    m = re.search(r"\d[\d.,]*", t)
    if not m:
        return None
    s = m.group(0)
    if "," in s and "." in s:
        s = s.replace(".", "").replace(",", ".")
    elif "," in s:
        s = s.replace(",", ".")
    elif s.count(".") >= 1 and mult == 1 and len(s.split(".")[-1]) == 3:
        s = s.replace(".", "")  # 1.234 = mil duzentos e trinta e quatro
    try:
        return float(s) * mult
    except ValueError:
        return None


def vendidos_do_texto(texto: str) -> int | None:
    """Acha '1,2 mil vendidos' / '10mil+ vendidos' / '523 vendidos' num texto."""
    m = re.search(r"([\d.,]+\s*(?:mil|k|mi)?\s*\+?)\s*vendid", str(texto or ""), flags=re.I)
    if not m:
        return None
    v = numero(m.group(1))
    return int(v) if v is not None else None


def nicho_de(nome: str) -> str:
    t = str(nome or "").lower()
    for nicho, palavras in NICHOS.items():
        if any(p in t for p in palavras):
            return nicho
    return "outros"


def _fmt(n: float | None) -> str:
    if n is None:
        return "?"
    if n >= 1_000_000:
        return f"{n / 1_000_000:.1f} mi".replace(".", ",")
    if n >= 1_000:
        return f"{n / 1_000:.1f} mil".replace(".", ",").replace(",0 mil", " mil")
    return f"{int(round(n))}"


def _ler(arq: Path, padrao):
    try:
        return json.loads(arq.read_text(encoding="utf-8")) if arq.exists() else padrao
    except (OSError, json.JSONDecodeError):
        return padrao


def _gravar(arq: Path, dados) -> None:
    arq.parent.mkdir(parents=True, exist_ok=True)
    tmp = arq.with_suffix(".tmp")
    tmp.write_text(json.dumps(dados, ensure_ascii=False, indent=1), encoding="utf-8")
    tmp.replace(arq)


# ---------------------------------------------------------------- registro
def registrar(itens: list[dict], fonte: str) -> dict:
    """Guarda/atualiza candidatos e acrescenta uma leitura de vendas ao histórico."""
    agora = time.time()
    novos = atualizados = 0
    with _LOCK:
        base: dict = _ler(ARQ_CANDIDATOS, {})
        for bruto in itens or []:
            nome = " ".join(str(bruto.get("produto") or "").split())[:160]
            if len(nome) < 4:
                continue
            item_id = str(bruto.get("item_id") or "").strip()
            chave = f"shopee:{item_id}" if item_id.isdigit() else f"nome:{_slug(nome)}"
            atual = base.get(chave)
            if atual is None:
                atual = {"id": chave, "primeira_vez": agora, "historico": [], "fontes": [], "descartado": False}
                base[chave] = atual
                novos += 1
            else:
                atualizados += 1
            atual["produto"] = nome
            for campo in ("shop_id", "item_id", "foto", "link", "link_oferta", "loja"):
                v = str(bruto.get(campo) or "").strip()
                if v:
                    atual[campo] = v
            for campo in ("preco", "nota", "comissao", "desconto"):
                v = numero(bruto.get(campo))
                if v is not None and v > 0:
                    atual[campo] = round(v, 2)
            if fonte not in atual["fontes"]:
                atual["fontes"].append(fonte)
            atual["nicho"] = bruto.get("nicho") or atual.get("nicho") or nicho_de(nome)
            atual["visto_em"] = agora
            vendas = numero(bruto.get("vendas"))
            if vendas is not None and vendas >= 0:
                hist = atual["historico"]
                ultimo = hist[-1] if hist else None
                # uma leitura por hora no máximo (ou quando o número mudou)
                if not ultimo or agora - ultimo["t"] >= 3600 or int(vendas) != ultimo["v"]:
                    hist.append({"t": round(agora), "v": int(vendas)})
                    del hist[:-MAX_HIST]
                atual["vendas"] = int(vendas)
        if len(base) > MAX_CANDIDATOS:
            # descarta os mais antigos e sem histórico primeiro
            ordem = sorted(base.values(), key=lambda c: (len(c.get("historico", [])) > 1, c.get("visto_em", 0)))
            for c in ordem[: len(base) - MAX_CANDIDATOS]:
                base.pop(c["id"], None)
        _gravar(ARQ_CANDIDATOS, base)
    return {"ok": True, "novos": novos, "atualizados": atualizados, "total": len(base)}


def descartar(chave: str, descartar_: bool = True) -> bool:
    with _LOCK:
        base: dict = _ler(ARQ_CANDIDATOS, {})
        if chave not in base:
            return False
        base[chave]["descartado"] = bool(descartar_)
        _gravar(ARQ_CANDIDATOS, base)
        return True


def obter(chave: str) -> dict | None:
    return _ler(ARQ_CANDIDATOS, {}).get(chave)


# ---------------------------------------------------------------- notas
def metricas(c: dict, agora: float | None = None) -> dict:
    """Calcula as duas notas (0–100) e explica cada ponto em 'motivos'."""
    agora = agora or time.time()
    vendas = c.get("vendas")
    nota = c.get("nota")
    comissao = c.get("comissao")
    preco = c.get("preco")
    motivos: list[str] = []
    alertas: list[str] = []

    # crescimento entre a leitura mais antiga útil (até 7 dias) e a mais nova
    hist = [h for h in c.get("historico", []) if agora - h["t"] <= 7 * 86400]
    vendas_dia = cresc_pct = None
    if len(hist) >= 2:
        a, b = hist[0], hist[-1]
        horas = (b["t"] - a["t"]) / 3600
        if horas >= JANELA_MIN_H:
            delta = max(0, b["v"] - a["v"])
            vendas_dia = delta / (horas / 24)
            cresc_pct = (vendas_dia / max(a["v"], 1)) * 100

    # --- EM ALTA: já vende muito e é bom de vender
    s_vendas = min(60.0, 12 * math.log10(vendas + 1)) if vendas else 0.0
    s_nota = max(0.0, min(20.0, (nota - 4.0) * 20)) if nota else 0.0
    s_com = min(15.0, comissao) if comissao else 0.0
    s_preco = 5.0 if preco and 15 <= preco <= 120 else 0.0
    em_alta = round(s_vendas + s_nota + s_com + s_preco)

    # --- EM ASCENSÃO: crescendo rápido e ainda sem saturar
    s_vel = min(45.0, 15 * math.log10(vendas_dia + 1)) if vendas_dia else 0.0
    s_cresc = min(25.0, cresc_pct * 2.5) if cresc_pct else 0.0
    s_espaco = 10.0 if vendas is not None and vendas < 20_000 else (5.0 if vendas is not None and vendas < 100_000 else 0.0)
    ascensao = round(s_vel + s_cresc + (s_espaco if vendas_dia else 0) + s_nota / 2 + s_com * 2 / 3) if vendas_dia is not None else 0

    if vendas is not None:
        motivos.append(f"{_fmt(vendas)} vendidos")
    if vendas_dia:
        motivos.append(f"+{_fmt(vendas_dia)} vendas/dia")
    if cresc_pct and cresc_pct >= 1:
        motivos.append(f"crescendo {cresc_pct:.1f}% ao dia".replace(".", ","))
    if nota:
        motivos.append(f"nota {nota:.1f}".replace(".", ","))
    if comissao:
        motivos.append(f"comissão {comissao:g}%".replace(".", ","))
    if s_preco:
        motivos.append("preço de impulso")
    if vendas is not None and vendas >= 100_000:
        alertas.append("muito concorrido: grave com um ângulo diferente")
    if nota and nota < 4.5:
        alertas.append("nota abaixo de 4,5: risco de devolução")
    if comissao is not None and comissao < 8:
        alertas.append("comissão baixa")
    if vendas is None:
        alertas.append("fonte não informou vendas")
    elif vendas_dia is None:
        alertas.append("crescimento: precisa de uma 2ª leitura (≥ 6 h depois)")

    # --- OPORTUNIDADE: vende bem, mas quase ninguém fez vídeo (pouca concorrência de afiliados)
    conc = c.get("concorrencia") or {}
    n_videos = conc.get("videos")
    oportunidade = 0
    if n_videos is not None and vendas:
        s_demanda = min(55.0, 11 * math.log10(vendas + 1))           # 10 mil vendidos ≈ 44
        s_pouca = max(0.0, 35.0 - 3.5 * n_videos)                     # 0 vídeos = 35, 10+ vídeos = 0
        s_views = 10.0 if conc.get("views_max", 0) < 200_000 else 0.0  # ninguém viralizou ainda
        oportunidade = round(s_demanda + s_pouca + s_views + s_nota / 4 + s_com / 3)
        motivos.append(f"{n_videos} vídeo(s) no TikTok sobre ele" if n_videos else "nenhum vídeo no TikTok sobre ele")
        if n_videos >= 10:
            alertas.append("muitos afiliados já fizeram vídeo")

    if n_videos is not None and oportunidade >= 60 and n_videos <= 5:
        rotulo = "oportunidade"
    elif vendas_dia is not None and ascensao >= 55 and (vendas or 0) < 100_000:
        rotulo = "ascensao"
    elif em_alta >= 60:
        rotulo = "em_alta"
    else:
        rotulo = "observando"
    return {
        "em_alta": em_alta,
        "ascensao": ascensao,
        "oportunidade": oportunidade,
        "videos_concorrentes": n_videos,
        "vendas_dia": round(vendas_dia, 1) if vendas_dia is not None else None,
        "crescimento_pct_dia": round(cresc_pct, 2) if cresc_pct is not None else None,
        "leituras": len(c.get("historico", [])),
        "rotulo": rotulo,
        "motivos": motivos,
        "alertas": alertas,
    }


def listar(nicho: str = "", incluir_descartados: bool = False) -> dict:
    base: dict = _ler(ARQ_CANDIDATOS, {})
    extras: dict = _ler(ARQ_EXTRAS, {})
    agora = time.time()
    itens = []
    for c in base.values():
        if c.get("descartado") and not incluir_descartados:
            continue
        if nicho and nicho != "todos" and c.get("nicho") != nicho:
            continue
        item = {k: v for k, v in c.items() if k != "historico"}
        item.update(metricas(c, agora))
        item["link_busca"] = f"https://shopee.com.br/search?keyword={requests.utils.quote(c.get('produto', '')[:60])}"
        itens.append(item)
    em_alta = sorted((i for i in itens if i["em_alta"] > 0), key=lambda i: -i["em_alta"])[:40]
    ascensao = sorted((i for i in itens if i["vendas_dia"] is not None), key=lambda i: -i["ascensao"])[:40]
    oportunidade = sorted((i for i in itens if i["videos_concorrentes"] is not None), key=lambda i: -i["oportunidade"])[:40]
    sem_dados = sum(1 for i in itens if i["vendas_dia"] is None)
    return {
        "ok": True,
        "total": len(itens),
        "em_alta": em_alta,
        "ascensao": ascensao,
        "oportunidade": oportunidade,
        "aguardando_2a_leitura": sem_dados,
        "buscas": extras.get("buscas", []),
        "videos": extras.get("videos", []),
        "fontes": status_fontes(extras),
        "ultima_coleta": extras.get("ultima_coleta", ""),
        "nichos": ["todos", *NICHOS.keys(), "outros"],
    }


# ---------------------------------------------------------------- fontes
def status_fontes(extras: dict | None = None) -> list[dict]:
    extras = extras if extras is not None else _ler(ARQ_EXTRAS, {})
    cfg = cfgmod.carregar()
    log = extras.get("log_fontes", {})
    def f(chave, nome, ativa, como):
        return {"chave": chave, "nome": nome, "ativa": ativa, "como_ativar": como, "ultimo": log.get(chave, "")}
    return [
        f("shopee_api", "Shopee Afiliados (API oficial)", bool(cfg.shopee_app_id and cfg.shopee_secret),
          "Cole SHOPEE_APP_ID e SHOPEE_SECRET em Chaves de API (affiliate.shopee.com.br → Open API)."),
        f("navegador", "Coleta automática pelo seu Chrome (sem chave)", True,
          "A extensão abre algumas buscas da Shopee em segundo plano, lê e fecha. Precisa do Chrome aberto."),
        f("extensao", "Extensão: páginas da Shopee que você abre", True,
          "Abra uma busca/categoria da Shopee no Chrome e clique no botão 📡 da extensão."),
        f("google_trends", "Google Trends Brasil (buscas em alta)", True, "Grátis, sem chave."),
        f("apify", "Apify · vídeos em alta no TikTok", bool(os.getenv("APIFY_API_TOKEN")),
          "Cole APIFY_API_TOKEN em Chaves de API (console.apify.com → Settings → Integrations)."),
        f("brightdata", "Bright Data · TikTok Shop", bool(os.getenv("BRIGHTDATA_API_TOKEN")),
          "Cole BRIGHTDATA_API_TOKEN em Chaves de API (brightdata.com → Account settings → API key)."),
    ]


def coletar_shopee_api(palavras: list[str] | None = None, log=print) -> int:
    from fabrica import shopee
    cfg = cfgmod.carregar()
    if not (cfg.shopee_app_id and cfg.shopee_secret):
        return 0
    consultas: list[tuple[str, int]] = [("", shopee.LISTA_TOP_PERFORMANCE)]
    consultas += [(p, shopee.LISTA_TODOS) for p in (palavras or PALAVRAS_PADRAO)]
    total = 0
    for termo, lista in consultas:
        try:
            nos = shopee.buscar_produtos_em_alta(cfg.shopee_app_id, cfg.shopee_secret, termo, limite=40,
                                                 ordenacao=shopee.ORDEM_MAIS_VENDIDOS, lista=lista)
        except Exception as exc:  # noqa: BLE001 - cada consulta é independente
            log(f"   [radar] Shopee API ({termo or 'top'}): {str(exc)[:140]}")
            continue
        itens = [{
            "item_id": n.get("itemId"), "shop_id": n.get("shopId"), "produto": n.get("productName"),
            "preco": n.get("priceMin") or n.get("price"), "vendas": n.get("sales"), "nota": n.get("ratingStar"),
            "comissao": shopee.comissao_pct(n), "desconto": n.get("priceDiscountRate"), "foto": n.get("imageUrl"),
            "link": n.get("productLink"), "link_oferta": n.get("offerLink"), "loja": n.get("shopName"),
        } for n in nos]
        total += registrar(itens, "Shopee API")["novos"]
        log(f"   [radar] Shopee API · {termo or 'top performance'}: {len(itens)} ofertas.")
    return total


def coletar_google_trends(log=print) -> list[dict]:
    marcadores = ("comprar", "preço", "preco", "promoção", "promocao", "shopee", "air fryer", "celular",
                  "fone", "tênis", "tenis", "perfume", "maquiagem", "aspirador", "escova", "garrafa", "kit")
    try:
        r = requests.get("https://trends.google.com/trending/rss?geo=BR", headers={"User-Agent": "Mozilla/5.0"}, timeout=15)
        r.raise_for_status()
        raiz = ET.fromstring(r.text)
    except Exception as exc:  # noqa: BLE001
        log(f"   [radar] Google Trends indisponível: {str(exc)[:120]}")
        return []
    ns = {"ht": "https://trends.google.com/trending/rss"}
    saida = []
    for item in raiz.findall("./channel/item")[:25]:
        termo = " ".join((item.findtext("title") or "").split())
        if not termo:
            continue
        trafego = item.findtext("ht:approx_traffic", default="", namespaces=ns)
        saida.append({
            "termo": termo,
            "buscas": trafego,
            "parece_produto": any(m in termo.lower() for m in marcadores),
            "link_shopee": f"https://shopee.com.br/search?keyword={requests.utils.quote(termo)}",
        })
    saida.sort(key=lambda b: (not b["parece_produto"], -(numero(b["buscas"]) or 0)))
    log(f"   [radar] Google Trends: {len(saida)} termos em alta no Brasil.")
    return saida


def coletar_apify_videos(hashtags: list[str] | None = None, log=print) -> list[dict]:
    token = (os.getenv("APIFY_API_TOKEN") or "").strip()
    if not token:
        return []
    ator = os.getenv("APIFY_ACTOR_ID", "clockworks~tiktok-scraper")
    tags = hashtags or ["achadinhos", "achadinhosshopee", "tiktokmefezcomprar"]
    try:
        r = requests.post(f"https://api.apify.com/v2/acts/{ator}/run-sync-get-dataset-items",
                          params={"token": token},
                          json={"hashtags": tags, "resultsPerPage": 15, "shouldDownloadVideos": False, "shouldDownloadCovers": False},
                          timeout=180)
        r.raise_for_status()
        dados = r.json() if isinstance(r.json(), list) else []
    except Exception as exc:  # noqa: BLE001
        log(f"   [radar] Apify: {str(exc)[:140]}")
        return []
    videos = []
    for v in dados:
        views = numero(v.get("playCount"))
        if not views:
            continue
        videos.append({
            "texto": str(v.get("text") or "")[:180],
            "views": int(views),
            "curtidas": int(numero(v.get("diggCount")) or 0),
            "url": v.get("webVideoUrl") or "",
            "autor": (v.get("authorMeta") or {}).get("name", ""),
            "data": str(v.get("createTimeISO") or "")[:10],
        })
    videos.sort(key=lambda x: -x["views"])
    log(f"   [radar] Apify: {len(videos)} vídeos em alta ({', '.join('#' + t for t in tags)}).")
    return videos[:30]


def coletar_brightdata(palavra: str = "kitchen", log=print) -> int:
    """Bright Data é assíncrono: dispara a coleta, espera o snapshot ficar pronto e baixa.
    (BUG antigo: o código tratava a resposta do disparo como se já fosse a lista.)"""
    token = (os.getenv("BRIGHTDATA_API_TOKEN") or "").strip()
    if not token:
        return 0
    ds = os.getenv("BRIGHTDATA_DATASET_ID", "gd_l1villgoiiidt09ci")
    h = {"Authorization": f"Bearer {token}"}
    try:
        r = requests.post("https://api.brightdata.com/datasets/v3/trigger",
                          params={"dataset_id": ds, "include_errors": "true", "type": "discover_new", "discover_by": "keyword"},
                          headers=h, json=[{"keyword": palavra}], timeout=30)
        r.raise_for_status()
        snap = r.json().get("snapshot_id")
        if not snap:
            return 0
        for _ in range(30):  # até ~5 min
            time.sleep(10)
            st = requests.get(f"https://api.brightdata.com/datasets/v3/progress/{snap}", headers=h, timeout=20).json()
            if st.get("status") == "ready":
                break
            if st.get("status") == "failed":
                log("   [radar] Bright Data: coleta falhou.")
                return 0
        dados = requests.get(f"https://api.brightdata.com/datasets/v3/snapshot/{snap}", params={"format": "json"}, headers=h, timeout=60).json()
    except Exception as exc:  # noqa: BLE001
        log(f"   [radar] Bright Data: {str(exc)[:140]}")
        return 0
    itens = []
    for d in dados if isinstance(dados, list) else []:
        itens.append({
            "produto": d.get("title") or d.get("product_name"),
            "preco": d.get("final_price") or d.get("price"),
            "vendas": d.get("sold") or d.get("sold_count"),
            "nota": d.get("rating"),
            "foto": d.get("main_image") or d.get("image") or (d.get("images") or [None])[0],
            "link": d.get("url"),
        })
    log(f"   [radar] Bright Data: {len(itens)} produtos do TikTok Shop.")
    return registrar(itens, "TikTok Shop (Bright Data)")["novos"]


_PALAVRAS_FRACAS = {"de", "da", "do", "com", "para", "e", "em", "kit", "a", "o", "os", "as", "por", "sem", "pç", "pcs", "un", "unidades"}


def termo_busca(nome: str, max_palavras: int = 4) -> str:
    palavras = [w for w in re.findall(r"[\wÀ-ÿ]+", nome or "") if w.lower() not in _PALAVRAS_FRACAS and not w.isdigit()]
    return " ".join(palavras[:max_palavras]).lower()


def medir_concorrencia(c: dict, log=print) -> dict | None:
    """Quantos vídeos do TikTok já falam deste produto (busca pelo nome curto, via Apify)."""
    token = (os.getenv("APIFY_API_TOKEN") or "").strip()
    if not token:
        return None
    termo = termo_busca(c.get("produto", ""))
    if len(termo) < 6:
        return None
    ator = os.getenv("APIFY_ACTOR_ID", "clockworks~tiktok-scraper")
    try:
        r = requests.post(f"https://api.apify.com/v2/acts/{ator}/run-sync-get-dataset-items",
                          params={"token": token},
                          json={"searchQueries": [termo], "resultsPerPage": 20, "searchSection": "/video",
                                "shouldDownloadVideos": False, "shouldDownloadCovers": False},
                          timeout=180)
        r.raise_for_status()
        dados = r.json() if isinstance(r.json(), list) else []
    except Exception as exc:  # noqa: BLE001
        log(f"   [radar] concorrência de '{termo}': {str(exc)[:120]}")
        return None
    chaves = [w for w in termo.split() if len(w) > 3][:3]
    relevantes = [v for v in dados if sum(k in str(v.get("text") or "").lower() for k in chaves) >= max(1, len(chaves) - 1)]
    views = [int(numero(v.get("playCount")) or 0) for v in relevantes]
    return {"videos": len(relevantes), "views_max": max(views or [0]), "termo": termo, "t": time.time()}


def medir_concorrencia_top(log=print, maximo: int = 8, validade_h: float = 72) -> int:
    """Mede a concorrência dos candidatos mais vendidos que ainda não foram medidos (ou estão velhos)."""
    if not (os.getenv("APIFY_API_TOKEN") or "").strip():
        return 0
    base: dict = _ler(ARQ_CANDIDATOS, {})
    agora = time.time()
    fila = sorted((c for c in base.values() if not c.get("descartado") and not c.get("usado") and c.get("foto")
                   and (c.get("vendas") or 0) >= 1000
                   and agora - (c.get("concorrencia") or {}).get("t", 0) > validade_h * 3600),
                  key=lambda c: -(c.get("vendas") or 0))[:maximo]
    feitos = 0
    for c in fila:
        m = medir_concorrencia(c, log)
        if m is None:
            continue
        with _LOCK:
            atual: dict = _ler(ARQ_CANDIDATOS, {})
            if c["id"] in atual:
                atual[c["id"]]["concorrencia"] = m
                _gravar(ARQ_CANDIDATOS, atual)
        feitos += 1
        log(f"   [radar] concorrência: '{m['termo']}' → {m['videos']} vídeo(s) no TikTok")
    return feitos


def coletar_tudo(nicho: str = "", log=print, pelo_navegador: bool = True, intervalo_navegador_s: float = 0) -> dict:
    """Roda todas as fontes disponíveis. Seguro para rodar de hora em hora."""
    palavras = list(NICHOS.get(nicho, ())[:4]) if nicho in NICHOS else None
    extras: dict = _ler(ARQ_EXTRAS, {})
    registro = extras.setdefault("log_fontes", {})
    agora = datetime.now().strftime("%d/%m %H:%M")
    if pelo_navegador:
        p = pedir_coleta_navegador(nicho, intervalo_min_s=intervalo_navegador_s)
        registro["navegador"] = f"{agora} · pedido de {len(p['urls'])} buscas enviado à extensão"
        log(f"   [radar] Pedido à extensão: abrir {len(p['urls'])} buscas da Shopee (mais vendidos) no seu Chrome.")
    n_api = coletar_shopee_api(palavras, log)
    if n_api or cfgmod.carregar().shopee_app_id:
        registro["shopee_api"] = f"{agora} · {n_api} novos"
    buscas = coletar_google_trends(log)
    if buscas:
        extras["buscas"] = buscas
        registro["google_trends"] = f"{agora} · {len(buscas)} termos"
    videos = coletar_apify_videos(log=log)
    if videos:
        extras["videos"] = videos
        registro["apify"] = f"{agora} · {len(videos)} vídeos"
    n_conc = medir_concorrencia_top(log)
    if n_conc:
        registro["concorrencia"] = f"{agora} · {n_conc} produtos medidos"
    if os.getenv("BRIGHTDATA_API_TOKEN"):
        n_bd = coletar_brightdata(palavras[0] if palavras else "kitchen", log)
        registro["brightdata"] = f"{agora} · {n_bd} novos"
    extras["ultima_coleta"] = agora
    _gravar(ARQ_EXTRAS, extras)
    return listar(nicho)


# ---------------------------------------------------------------- coleta pelo navegador
# Sem chave de API, o radar pede à extensão do Chrome para abrir algumas buscas da
# Shopee ordenadas por "mais vendidos" (numa aba em segundo plano, no SEU navegador),
# ler os cartões e fechar a aba. Poucas páginas, no máximo a cada 3 h, desligável.
ARQ_PEDIDO = PASTA / "pedido_coleta.json"
MAX_PAGINAS_POR_PEDIDO = 6


def pedir_coleta_navegador(nicho: str = "", termos_extra: list[str] | None = None, intervalo_min_s: float = 0) -> dict:
    """Cria um pedido de coleta. Se já houve um pedido há menos de `intervalo_min_s`,
    reaproveita o existente (evita abrir as mesmas buscas várias vezes seguidas)."""
    atual = _ler(ARQ_PEDIDO, None)
    if atual and intervalo_min_s and time.time() - atual.get("criado", 0) < intervalo_min_s:
        return atual
    termos = list(NICHOS.get(nicho, ())[:3]) if nicho in NICHOS else list(PALAVRAS_PADRAO)
    for t in termos_extra or []:
        if t and t.lower() not in (x.lower() for x in termos):
            termos.append(t)
    termos = termos[:MAX_PAGINAS_POR_PEDIDO]
    pedido = {
        "id": f"coleta-{int(time.time())}",
        "criado": time.time(),
        "entregue": 0,
        "termos": termos,
        "urls": [f"https://shopee.com.br/search?keyword={requests.utils.quote(t)}&sortBy=sales&fab_radar=1" for t in termos],
    }
    _gravar(ARQ_PEDIDO, pedido)
    return pedido


def pegar_pedido_coleta() -> dict | None:
    """Entrega o pedido pendente para a extensão (uma vez; expira em 6 h)."""
    with _LOCK:
        p = _ler(ARQ_PEDIDO, None)
        if not p or p.get("entregue") or time.time() - p.get("criado", 0) > 6 * 3600:
            return None
        p["entregue"] = time.time()
        _gravar(ARQ_PEDIDO, p)
        return p


def status_pedido() -> dict:
    p = _ler(ARQ_PEDIDO, None) or {}
    if not p:
        return {"estado": "nenhum"}
    if not p.get("entregue"):
        return {"estado": "aguardando_extensao", "desde": p.get("criado"), "termos": p.get("termos", [])}
    return {"estado": "entregue", "em": p.get("entregue"), "termos": p.get("termos", [])}


# ---------------------------------------------------------------- fila do piloto
def fila_para_piloto(nicho: str = "") -> list[dict]:
    """Produtos REAIS prontos para virar vídeo: têm foto, não foram usados nem
    descartados e têm sinal de venda (em alta ou em ascensão). Ordem: ascensão primeiro."""
    dados = listar(nicho)
    vistos: set[str] = set()
    fila = []
    # estratégia: primeiro o que vende e quase ninguém fez vídeo, depois o que está subindo
    for c in [*[o for o in dados["oportunidade"] if o["rotulo"] == "oportunidade"], *dados["ascensao"], *dados["em_alta"]]:
        if c["id"] in vistos or c.get("usado") or not c.get("foto"):
            continue
        if c["rotulo"] == "observando" and c["em_alta"] < 40:
            continue
        vistos.add(c["id"])
        fila.append(c)
    return fila


def marcar_usado(chave: str) -> None:
    with _LOCK:
        base: dict = _ler(ARQ_CANDIDATOS, {})
        if chave in base:
            base[chave]["usado"] = time.time()
            _gravar(ARQ_CANDIDATOS, base)


def anotar_extensao(qtd: int) -> None:
    extras: dict = _ler(ARQ_EXTRAS, {})
    extras.setdefault("log_fontes", {})["extensao"] = f"{datetime.now().strftime('%d/%m %H:%M')} · {qtd} cartões lidos"
    _gravar(ARQ_EXTRAS, extras)
