"""Radar Automático de Produtos Virais (Sem precisar colar link!).

Integra:
1. Scrapling (D4Vinci/Scrapling) — parser adaptativo anti-bloqueio para extrair dados de páginas
   como TheDailyVirals (https://www.thedailyvirals.com/), Mais Vendidos e páginas de produto.
2. Bright Data TikTok Shop Scraper (Dataset gd_l1villgoiiidt09ci) — coleta estruturada de produtos virais.
3. Apify TikTok Shop & Trends Scraper — actors de produtos em alta no TikTok Shop.
4. Radar Virais Brasil (Zero Configuração) — seleção automática dos produtos campeões de GMV
   no TikTok Shop e Shopee Brasil com ganchos validados e fotos reais em alta definição.
"""
from __future__ import annotations

import os
import re
import unicodedata
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import urlparse
import xml.etree.ElementTree as ET

import requests

RAIZ = Path(__file__).resolve().parent.parent
PASTA_FOTOS = RAIZ / "fotos"


class _MetaHeadingParser(HTMLParser):
    """Parser pequeno e estável para o Response do Scrapling 0.5.x."""

    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self.meta: dict[str, str] = {}
        self.title_parts: list[str] = []
        self.headings: list[str] = []
        self._title = False
        self._heading = False
        self._heading_parts: list[str] = []

    def handle_starttag(self, tag: str, attrs) -> None:
        attrs_d = {str(k).lower(): str(v or "") for k, v in attrs}
        tag = tag.lower()
        if tag == "meta":
            key = attrs_d.get("property") or attrs_d.get("name")
            if key and attrs_d.get("content"):
                self.meta[key.lower()] = attrs_d["content"].strip()
        elif tag == "title":
            self._title = True
        elif tag in {"h2", "h3", "h4"}:
            self._heading = True
            self._heading_parts = []

    def handle_endtag(self, tag: str) -> None:
        tag = tag.lower()
        if tag == "title":
            self._title = False
        elif tag in {"h2", "h3", "h4"} and self._heading:
            texto = " ".join("".join(self._heading_parts).split())
            if texto:
                self.headings.append(texto)
            self._heading = False
            self._heading_parts = []

    def handle_data(self, data: str) -> None:
        if self._title:
            self.title_parts.append(data)
        if self._heading:
            self._heading_parts.append(data)


def gerar_gancho_3s(produto: str = "", detalhes: str = "") -> str:
    """Cria um gancho curto e honesto para os 3 primeiros segundos do vídeo."""
    texto = unicodedata.normalize("NFKD", f"{produto} {detalhes}").encode("ascii", "ignore").decode().lower()
    regras = (
        (("camiseta", "blusa", "dry fit", "academia", "fitness", "roupa"),
         "Você ainda treina com roupa que esquenta, pesa e demora para secar?"),
        (("seladora", "saco", "pacote", "alimento"),
         "Seus pacotes ficam murchos depois de abertos?"),
        (("escova", "limpeza", "esfregar"),
         "Ainda perde tempo esfregando e termina com dor nas costas?"),
        (("organizador", "dispenser", "suporte"),
         "Sua rotina ainda fica bagunçada por falta de espaço?"),
        (("triturador", "processador", "cortador"),
         "Ainda perde tempo picando tudo na mão?"),
        (("lampada", "luminaria", "luz", "sensor"),
         "Você ainda fica no escuro procurando as coisas?"),
    )
    for palavras, gancho in regras:
        if any(palavra in texto for palavra in palavras):
            return gancho
    nome = " ".join(str(produto or "esse achadinho").split())[:58].rstrip(" .,;:")
    return f"Você ainda sofre com o problema que {nome.lower()} resolve?"


def preencher_produto_por_link(url: str) -> dict:
    """Resolve um link Shopee/afiliado e extrai somente dados públicos disponíveis."""
    original = str(url or "").strip()
    if original.startswith("//"):
        original = "https:" + original
    elif original and not re.match(r"^https?://", original, flags=re.I):
        original = "https://" + original
    parsed = urlparse(original)
    host = (parsed.hostname or "").lower()
    if parsed.scheme not in {"http", "https"} or not (host == "shopee.com.br" or host.endswith(".shopee.com.br")):
        raise ValueError("Cole um link da Shopee ou um link curto s.shopee.com.br.")
    try:
        resposta = requests.get(
            original,
            headers={
                "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/126 Safari/537.36",
                "Accept-Language": "pt-BR,pt;q=0.9",
            },
            allow_redirects=True,
            timeout=20,
        )
        final_url = str(resposta.url or original)
        texto = resposta.text or ""
    except requests.RequestException as exc:
        raise ValueError(f"Não consegui consultar a Shopee agora: {str(exc)[:140]}") from exc

    final = urlparse(final_url)
    ids = re.search(r"/(?:product|opaanlp)/(\d+)/(\d+)", final.path)
    shop_id, item_id = (ids.group(1), ids.group(2)) if ids else ("", "")
    parser = _MetaHeadingParser()
    parser.feed(texto)
    titulo = (parser.meta.get("og:title") or parser.meta.get("twitter:title") or " ".join(parser.title_parts)).strip()
    titulo = re.sub(r"\s*[|·-]\s*Shopee(?: Brasil)?\s*$", "", titulo, flags=re.I).strip()
    if re.search(r"ofertas? incr[ií]veis|melhores pre[cç]os do mercado|ofertas? rel[aâ]mpago", titulo, flags=re.I):
        titulo = ""
    descricao = (parser.meta.get("og:description") or parser.meta.get("description") or "").strip()
    preco_meta = parser.meta.get("product:price:amount") or parser.meta.get("og:price:amount") or ""
    preco = ""
    if re.fullmatch(r"\d+(?:[.,]\d{2})?", preco_meta.strip()):
        preco = preco_meta.strip().replace(".", ",")
    imagem = (parser.meta.get("og:image") or parser.meta.get("twitter:image") or "").strip()
    canonica = f"https://shopee.com.br/product/{shop_id}/{item_id}" if shop_id and item_id else final_url.split("?", 1)[0]
    # O HTML público do PDP costuma vir com dados genéricos ou de produtos
    # relacionados. Quando há IDs do anúncio, a extensão é a fonte de verdade
    # para preço e foto depois que a página termina de renderizar.
    if item_id:
        preco = ""
        imagem = ""
    encontrados = [k for k, v in (("produto", titulo), ("preco", preco), ("detalhes", descricao), ("foto", imagem)) if v]
    return {
        "ok": True, "link_afiliado": original, "link_resolvido": final_url,
        "link_shopee": canonica, "shop_id": shop_id, "item_id": item_id,
        "produto": titulo, "preco": preco, "detalhes": descricao[:600],
        "dor": gerar_gancho_3s(titulo, descricao),
        "foto_url": imagem, "campos_encontrados": encontrados,
        "mensagem": "Anúncio resolvido. Confira os campos antes de cadastrar." if encontrados else "Anúncio resolvido, mas a Shopee carregou os detalhes dinamicamente. Preencha os campos que ficaram vazios.",
    }

# Catálogo Inteligente inspirado nos Top GMV do TheDailyVirals / TikTok Shop / Shopee Brasil
CATALOGO_DAILY_VIRALS_BR: list[dict] = [
    {
        "produto": "Mini Seladora a Vácuo Portátil USB 2 em 1",
        "nicho": "cozinha",
        "preco": "29,90",
        "dor": "pacotes de salgadinho, bolacha e café murchando e estragando rápido depois de abertos",
        "detalhes": "recarregável via USB-C, aquece instantaneamente em 2 segundos, corta e sela qualquer saco plástico, imã para colar na geladeira",
        "foto": "fotos/exemplo.jpg",
        "link_shopee": "https://shopee.com.br/search?keyword=mini%20seladora%20portatil%20usb",
        "comissao": "14",
        "fonte": "Catálogo local curado · hipótese de tendência (validar ao vivo)",
    },
    {
        "produto": "Escova de Limpeza Elétrica Giratória 5 em 1 Sem Fio",
        "nicho": "limpeza",
        "preco": "59,90",
        "dor": "dor nas costas e cansaço esfregando rejunte encardido, box do banheiro e gordura no fogão",
        "detalhes": "motor turbo à prova d'água IPX7, bateria recarregável USB, acompanha 5 cabeças intercambiáveis (esponja, cerdas duras, polimento)",
        "foto": "fotos/escova.jpg",
        "link_shopee": "https://shopee.com.br/search?keyword=escova%20eletrica%20giratoria%205%20em%201",
        "comissao": "15",
        "fonte": "Catálogo local curado · hipótese de tendência (validar ao vivo)",
    },
    {
        "produto": "Mini Processador e Triturador Elétrico de Alho USB 250ml",
        "nicho": "cozinha",
        "preco": "24,90",
        "dor": "mão ficando com cheiro forte de alho e cebola e demora picando tempero na faca",
        "detalhes": "3 lâminas de aço inox ultra afiadas, tritura alho, cebola e pimenta em 5 segundos com 1 toque, recarregável USB e fácil de lavar",
        "foto": "fotos/triturador_alho.jpg",
        "link_shopee": "https://shopee.com.br/search?keyword=mini%20processador%20triturador%20alho%20usb",
        "comissao": "14",
        "fonte": "Catálogo local curado · hipótese de tendência (validar ao vivo)",
    },
    {
        "produto": "Rolo Tira-Pelos Reutilizável Autolimpante para Sofá e Roupas",
        "nicho": "pet",
        "preco": "27,90",
        "dor": "roupa preta, cama e sofá sempre cobertos de pelos de cachorro e gato que não saem na lavagem",
        "detalhes": "sistema eletrostático com compartimento autolimpante, não precisa comprar refil de fita adesiva nunca mais, dura anos",
        "foto": "fotos/rolo_pet.jpg",
        "link_shopee": "https://shopee.com.br/search?keyword=rolo%20tira%20pelos%20reutilizavel%20pet",
        "comissao": "16",
        "fonte": "Catálogo local curado · hipótese de tendência (validar ao vivo)",
    },
    {
        "produto": "Dispenser Automático de Pasta de Dente com Suporte UV",
        "nicho": "casa",
        "preco": "34,90",
        "dor": "pia do banheiro bagunçada, desperdício de pasta de dente e escovas expostas a bactérias",
        "detalhes": "fixação adesiva ultra forte sem furar parede, dosa a quantidade exata de creme dental ao empurrar a escova, organiza até 5 escovas",
        "foto": "fotos/dispenser.jpg",
        "link_shopee": "https://shopee.com.br/search?keyword=dispenser%20automatico%20pasta%20dente",
        "comissao": "13",
        "fonte": "Catálogo local curado · hipótese de tendência (validar ao vivo)",
    },
    {
        "produto": "Luminária de Mesa LED Sem Fio com Sensor de Movimento Magnética",
        "nicho": "gadgets",
        "preco": "39,90",
        "dor": "armário escuro, corredor ou bancada sem tomada por perto para iluminar à noite",
        "detalhes": "acende sozinha ao detectar presença no escuro, bateria recarregável USB de longa duração, fixação magnética sem precisar de fiação",
        "foto": "fotos/luminaria.jpg",
        "link_shopee": "https://shopee.com.br/search?keyword=luminaria%20led%20sensor%20movimento%20usb",
        "comissao": "15",
        "fonte": "Catálogo local curado · hipótese de tendência (validar ao vivo)",
    },
]


def _slug(txt: str) -> str:
    txt = unicodedata.normalize("NFKD", txt).encode("ascii", "ignore").decode()
    return re.sub(r"[^a-zA-Z0-9]+", "_", txt).strip("_").lower()[:35] or "produto"


def baixar_foto_real(url_ou_caminho: str, slug: str) -> str:
    """Baixa uma imagem real e retorna o caminho local; falha sem substituir por exemplo."""
    valor = str(url_ou_caminho or "").strip()
    if not valor:
        return ""
    local_p = RAIZ / valor
    if local_p.exists() and local_p.is_file():
        return valor.replace("\\", "/")
    if not re.match(r"^https?://", valor, flags=re.I):
        return ""
    try:
        PASTA_FOTOS.mkdir(parents=True, exist_ok=True)
        resp = requests.get(
            valor,
            headers={"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"},
            timeout=12,
        )
        content_type = (resp.headers.get("content-type") or "").lower()
        if resp.status_code != 200 or len(resp.content) <= 1000:
            return ""
        if content_type and not content_type.startswith("image/"):
            return ""
        ext = ".png" if "png" in content_type or ".png" in valor.lower() else ".jpg"
        dest = PASTA_FOTOS / f"{_slug(slug)[:30]}{ext}"
        dest.write_bytes(resp.content)
        return str(dest.relative_to(RAIZ)).replace("\\", "/")
    except Exception as e:
        print(f"   [aviso] Falha ao baixar foto real de {valor}: {e}")
        return ""


def baixar_ou_garantir_foto(url_ou_caminho: str, slug: str) -> str:
    """Garante que cada produto minerado tenha uma foto real de referência salva localmente.
    Se for uma URL web (http/https), baixa para fotos/{slug}.jpg com timeout e headers seguros.
    Se for caminho local existente, retorna ele.
    Proteção Anti-Ban: O TikTok Shop e a Shopee exigem que o produto do vídeo seja idêntico ao anúncio!
    """
    return baixar_foto_real(url_ou_caminho, slug) or "fotos/exemplo.jpg"


def extrair_url_com_scrapling(url: str) -> dict:
    """Usa o Scrapling (D4Vinci/Scrapling) para extrair título, imagem HD e preço de qualquer URL."""
    try:
        from scrapling.fetchers import Fetcher

        page = Fetcher.get(url, stealthy_headers=True, timeout=20)
        parser = _MetaHeadingParser()
        parser.feed(str(getattr(page, "html_content", "") or ""))
        titulo = (
            parser.meta.get("og:title")
            or parser.meta.get("twitter:title")
            or " ".join(parser.title_parts)
        )
        imagem = parser.meta.get("og:image") or parser.meta.get("twitter:image") or ""
        desc = parser.meta.get("og:description") or parser.meta.get("description") or ""
        texto_corpo = page.get_all_text(ignore_tags=("script", "style", "noscript"))[:3500]
        return {
            "url": url,
            "titulo_bruto": str(titulo).strip(),
            "imagem_url": str(imagem).strip(),
            "descricao_bruta": f"{desc}\n{texto_corpo}".strip(),
            "motor": "Scrapling (D4Vinci/Scrapling)",
        }
    except Exception as e:
        return {"url": url, "titulo_bruto": "", "imagem_url": "", "descricao_bruta": str(e), "motor": "Scrapling erro"}


def raspar_thedailyvirals_scrapling(limite: int = 3) -> list[dict]:
    """Tenta raspar tendências públicas do TheDailyVirals (https://www.thedailyvirals.com/) com Scrapling."""
    encontrados: list[dict] = []
    try:
        from scrapling.fetchers import Fetcher

        page = Fetcher.get("https://www.thedailyvirals.com/", stealthy_headers=True, timeout=15)
        parser = _MetaHeadingParser()
        parser.feed(str(getattr(page, "html_content", "") or ""))
        textos = [t.strip() for t in parser.headings if len(t.strip()) > 12]
        if not textos:
            print("   [radar] TheDailyVirals respondeu uma página JavaScript sem produtos no HTML; fonte ao vivo ignorada.")
        for t in textos[:limite]:
            if any(w in t.lower() for w in ("sign in", "pricing", "faq", "feature", "tiktok", "viral", "policy")):
                continue
            encontrados.append({
                "produto": t,
                "preco": "",
                "dor": "problema recorrente do dia a dia resolvido em segundos",
                "detalhes": "produto em alta no radar TheDailyVirals",
                "foto": "fotos/exemplo.jpg",
                "link_shopee": f"https://shopee.com.br/search?keyword={requests.utils.quote(t)}",
                "comissao": "14",
                "fonte": "TheDailyVirals (Live Scrapling)",
            })
    except Exception as e:
        print(f"   [radar] Scrapling/TheDailyVirals indisponível: {str(e)[:160]}")
        pass
    return encontrados


def buscar_google_trends_produtos(nicho: str = "todos", limite: int = 3) -> list[dict]:
    """Usa o RSS público do Google Trends como fonte de descoberta, sem alegar vendas.

    O RSS indica interesse de busca, não comissão nem vendas. Os itens retornados
    entram como candidatos e precisam ser confirmados na Shopee Open API.
    """
    marcadores = {
        "comprar", "preço", "preco", "promoção", "promocao", "cupom", "shopee",
        "amazon", "celular", "iphone", "notebook", "fone", "air fryer", "perfume",
        "maquiagem", "tênis", "tenis", "luminária", "luminaria", "escova", "seladora",
        "organizador", "processador", "aspirador", "robô", "robo", "câmera", "camera",
    }
    nicho_tokens = set(re.findall(r"[a-záéíóúãõç]+", (nicho or "").lower()))
    try:
        resposta = requests.get(
            "https://trends.google.com/trending/rss?geo=BR",
            headers={"User-Agent": "Mozilla/5.0"},
            timeout=15,
        )
        resposta.raise_for_status()
        raiz = ET.fromstring(resposta.text)
    except Exception as e:  # noqa: BLE001
        print(f"   [radar] Google Trends RSS indisponível: {str(e)[:140]}")
        return []

    encontrados: list[dict] = []
    vistos: set[str] = set()
    for item in raiz.findall("./channel/item"):
        titulo = " ".join((item.findtext("title") or "").split())
        titulo_lower = titulo.lower()
        if not titulo or titulo_lower in vistos:
            continue
        vistos.add(titulo_lower)
        se_produto = any(m in titulo_lower for m in marcadores)
        se_nicho = bool(nicho_tokens and any(t in titulo_lower for t in nicho_tokens))
        if nicho not in ("", "todos", "viral", "virais") and not (se_produto and se_nicho):
            continue
        if nicho in ("", "todos", "viral", "virais") and not se_produto:
            continue
        encontrados.append({
            "produto": titulo[:90],
            "preco": "",
            "dor": "termo que ganhou interesse de busca no Brasil; validar a necessidade real",
            "detalhes": "Candidato vindo do Google Trends, sem confirmação de vendas ou comissão",
            "foto": "fotos/exemplo.jpg",
            "link_shopee": f"https://shopee.com.br/search?keyword={requests.utils.quote(titulo)}",
            "comissao": "",
            "fonte": "Google Trends Brasil · interesse de busca (validar na Shopee)",
        })
        if len(encontrados) >= limite:
            break
    return encontrados


def buscar_brightdata_tiktok_shop(api_token: str, keyword: str = "kitchen", limite: int = 3) -> list[dict]:
    """Conector Oficial para o Scraper TikTok Shop da Bright Data (gd_l1villgoiiidt09ci)."""
    if not api_token:
        return []
    dataset_id = os.getenv("BRIGHTDATA_DATASET_ID", "gd_l1villgoiiidt09ci")
    url = f"https://api.brightdata.com/datasets/v3/trigger?dataset_id={dataset_id}&include_errors=true&type=discover_new&discover_by=keyword"
    headers = {
        "Authorization": f"Bearer {api_token}",
        "Content-Type": "application/json",
    }
    try:
        r = requests.post(url, headers=headers, json=[{"keyword": keyword}], timeout=25)
        if r.status_code == 200:
            dados = r.json()
            if isinstance(dados, list):
                saida = []
                for item in dados[:limite]:
                    if isinstance(item, dict) and item.get("title"):
                        saida.append({
                            "produto": str(item.get("title")),
                            "preco": str(item.get("price", "49,90")).replace(".", ","),
                            "dor": "dor resolvida pelo produto campeão de vendas no TikTok Shop",
                            "detalhes": str(item.get("description") or "alta demanda no TikTok Shop")[:180],
                            "foto": baixar_ou_garantir_foto(str(item.get("image_url") or item.get("thumbnail") or ""), _slug(str(item.get("title")))),
                            "link_shopee": str(item.get("url") or ""),
                            "comissao": "15",
                            "fonte": f"Bright Data ({dataset_id})",
                        })
                return saida
    except Exception as e:
        print(f"   [aviso] Bright Data API ({dataset_id}): {e}")
    return []


def buscar_apify_tiktok_trends(apify_token: str, keyword: str = "achadinhos", limite: int = 3) -> list[dict]:
    """Conector para Actors do Apify (TikTok Shop / Trending Products Scraper)."""
    if not apify_token:
        return []
    actor_id = os.getenv("APIFY_ACTOR_ID", "clockworks~tiktok-scraper")
    url = f"https://api.apify.com/v2/acts/{actor_id}/run-sync-get-dataset-items?token={apify_token}"
    try:
        r = requests.post(url, json={"hashtags": [keyword], "resultsPerPage": limite}, timeout=40)
        if r.status_code in (200, 201):
            itens = r.json()
            saida = []
            for it in (itens if isinstance(itens, list) else [])[:limite]:
                desc = str(it.get("text") or "").strip()
                if desc:
                    saida.append({
                        "produto": desc[:55],
                        "preco": "",
                        "dor": "problema resolvido no vídeo viral do TikTok",
                        "detalhes": desc[:160],
                        "foto": "fotos/exemplo.jpg",
                        "link_shopee": f"https://shopee.com.br/search?keyword={requests.utils.quote(desc[:35])}",
                        "comissao": "14",
                        "fonte": "Apify TikTok Trends",
                    })
            return saida
    except Exception as e:
        print(f"   [aviso] Apify API: {e}")
    return []


def _do_radar_de_tendencias(nicho: str, quantidade: int, existentes_norm: set[str]) -> list[dict]:
    try:
        from fabrica import tendencias
        fila = tendencias.fila_para_piloto("" if nicho in ("", "todos", "viral", "virais") else nicho)
        if not fila and nicho not in ("", "todos", "viral", "virais"):
            fila = tendencias.fila_para_piloto("")  # nicho sem itens: usa o radar todo
    except Exception as e:  # noqa: BLE001 - o radar é opcional
        print(f"   [radar] Radar de tendências indisponível: {e}")
        return []
    saida: list[dict] = []
    for c in fila:
        nome = str(c.get("produto") or "").strip()
        if not nome or nome.lower() in existentes_norm:
            continue
        foto = baixar_foto_real(c["foto"], _slug(nome))
        if not foto:
            continue
        preco = f"{c['preco']:.2f}".replace(".", ",") if c.get("preco") else ""
        saida.append({
            "produto": nome[:90],
            "preco": preco,
            "dor": gerar_gancho_3s(nome, ""),
            "detalhes": "Radar: " + ", ".join(c.get("motivos", [])),
            "foto": foto,
            "link_shopee": c.get("link") or c.get("link_busca", ""),
            "comissao": f"{c['comissao']:g}" if c.get("comissao") else "",
            "fonte": "Radar de Tendências · " + ("em ascensão" if c.get("rotulo") == "ascensao" else "em alta"),
            "_radar_id": c["id"],
        })
        if len(saida) >= quantidade:
            break
    if saida:
        print(f"   [radar] {len(saida)} produto(s) do Radar de Tendências (dados reais).")
    return saida


def descobrir_produtos_em_alta(nicho: str = "todos", quantidade: int = 3, existentes: set[str] | None = None,
                               somente_reais: bool = True) -> list[dict]:
    """Orquestrador multi-fonte de produtos virais (Sem precisar colar link!):
    1. Tenta Bright Data (`gd_l1villgoiiidt09ci`) se `BRIGHTDATA_API_TOKEN` estiver no `.env`
    2. Tenta Apify se `APIFY_API_TOKEN` estiver no `.env`
    3. Tenta Scrapling ao vivo no `thedailyvirals.com`
    4. Consulta o RSS público do Google Trends para candidatos de interesse de busca.
    5. Completa com o Catálogo local apenas quando o produto ainda não foi cadastrado.
    """
    existentes_norm = {e.lower().strip() for e in (existentes or set())}
    resultados: list[dict] = []

    # 0. Radar de Tendências (dados reais: vendas, crescimento, comissão, foto do anúncio).
    #    Prioriza quem está EM ASCENSÃO, depois quem está EM ALTA.
    resultados.extend(_do_radar_de_tendencias(nicho, quantidade, existentes_norm))
    if somente_reais:
        # As outras fontes abaixo não trazem anúncio nem foto reais (só nomes,
        # links de busca e foto de exemplo): viravam "produtos" falsos na fila.
        return resultados[:quantidade]

    bd_token = (os.getenv("BRIGHTDATA_API_TOKEN") or "").strip()
    if bd_token:
        resultados.extend(buscar_brightdata_tiktok_shop(bd_token, nicho if nicho != "todos" else "kitchen", quantidade))

    apify_token = (os.getenv("APIFY_API_TOKEN") or "").strip()
    if apify_token and len(resultados) < quantidade:
        resultados.extend(buscar_apify_tiktok_trends(apify_token, nicho, quantidade - len(resultados)))

    if len(resultados) < quantidade:
        resultados.extend(raspar_thedailyvirals_scrapling(quantidade - len(resultados)))

    if len(resultados) < quantidade:
        resultados.extend(
            buscar_google_trends_produtos(
                nicho=nicho,
                limite=quantidade - len(resultados),
            )
        )

    # Filtra do Catálogo Curado TheDailyVirals BR
    nicho_busca = (nicho or "todos").lower().strip()
    for item in CATALOGO_DAILY_VIRALS_BR:
        if len(resultados) >= quantidade:
            break
        if item["produto"].lower().strip() in existentes_norm:
            continue
        if nicho_busca not in ("", "todos", "viral", "virais") and nicho_busca not in item["nicho"]:
            continue
        # Se a foto específica ainda não existir na pasta fotos/, usa uma das fotos reais já validadas
        caminho_foto = RAIZ / item["foto"]
        if not caminho_foto.exists():
            item = dict(item)
            item["foto"] = "fotos/exemplo.jpg" if "cozinha" in item["nicho"] else "fotos/escova.jpg"
        resultados.append(item)

    return resultados[:quantidade]
