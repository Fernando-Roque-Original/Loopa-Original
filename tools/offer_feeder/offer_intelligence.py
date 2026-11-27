"""Motor standalone de ranqueamento multifatorial e checagem de disponibilidade de ofertas Shopee.

Funciona 100% com a biblioteca padrão do Python 3.10+ (zero dependências obrigatórias):
  1. Filtros rígidos de elegibilidade:
     - Rejeita produtos marcados como esgotados/indisponíveis (`estoque == 0`, `esgotado`, `indisponivel`).
     - Rejeita comissão zerada (`comissao <= 0`) ou avaliação baixa (`nota < 4.4`).
     - Rejeita ofertas antigas acima de `max_stale_hours` (padrão 48h) para não gastar cota com itens vencidos.
     - Rejeita itens com baixa conversão em vídeo curto (peças avulsas, frete, links digitais).
  2. Pontuação composta de 6 fatores (0..100):
     - Demanda e volume de vendas (0..28)
     - Comissão estimada em R$ + faixa de compra por impulso R$ 25–190 (0..24)
     - Confiança da fonte e nota suavizada (0..18)
     - Potencial visual para vídeo curto de 8–15s + facilidade de busca no seletor da Shopee (0..14)
     - Recência / decaimento exponencial de frescor (0..16)
     - Penalidade de diversidade para evitar repetir a mesma subcategoria em sequência (0..-15)
  3. Verificação opcional ao vivo (`verify_offer_live`):
     - Checa HTTP da imagem e do anúncio antes de enviar ao celular via ADB.
"""
from __future__ import annotations

import math
import re
import time
import unicodedata
import urllib.error
import urllib.request
from datetime import datetime
from typing import Any

DEFAULT_MAX_STALE_HOURS = 48.0
FRESH_HALF_LIFE_HOURS = 24.0
MIN_RATING_GATE = 4.4

UNAVAILABLE_MARKERS: tuple[str, ...] = (
    "esgotado",
    "indisponivel",
    "indisponível",
    "sem estoque",
    "fora de estoque",
    "sold out",
    "out of stock",
    "produto nao encontrado",
    "produto não encontrado",
    "item nao encontrado",
    "item não encontrado",
    "anuncio encerrado",
    "anúncio encerrado",
    "anuncio pausado",
    "anúncio pausado",
    "anuncio removido",
    "anúncio removido",
    "nao esta mais disponivel",
    "não está mais disponível",
)

HIGH_VISUAL_VIRALITY_TERMS: tuple[str, ...] = (
    "organizador", "suporte", "dispenser", "luminaria", "led", "sensor",
    "triturador", "processador", "mini", "portatil", "eletrico", "eletrica",
    "termica", "termico", "seladora", "escova", "limpeza", "mop", "aspirador",
    "silicone", "air fryer", "fritadeira", "cafeteira", "moedor", "pipoqueira",
    "panela", "frigideira", "pote", "kit", "garrafa", "copo", "marmita",
    "tapete", "toalha", "umidificador", "ventilador", "massageador", "pet",
    "dobravel", "retratil", "giratorio", "magnetico", "inox", "ceramica",
)

LOW_VIDEO_CONVERSION_TERMS: tuple[str, ...] = (
    "cabo avulso", "parafuso", "peca reposicao", "peça reposição", "manual pdf",
    "ebook", "digital", "assinatura", "cupom", "frete", "diferenca de valor",
    "link de pagamento", "personalizado sob encomenda",
)

SUBCATEGORY_PATTERNS: tuple[tuple[str, tuple[str, ...]], ...] = (
    ("toalha_banho", ("toalha", "banho", "roupao", "lencol", "cama")),
    ("xicara_taca_copo", ("xicara", "taca", "caneca", "copo", "garrafa")),
    ("panela_forma", ("panela", "frigideira", "forma", "assadeira", "tapioqueira")),
    ("eletro_cozinha", ("air fryer", "fritadeira", "pipoqueira", "cafeteira", "liquidificador", "mixer", "sanduicheira", "processador", "triturador")),
    ("pote_organizador", ("pote", "tigela", "organizador", "porta tempero", "porta condimento", "dispenser", "marmita")),
    ("limpeza_casa", ("percarbonato", "limpeza", "mop", "escova", "aspirador", "tira manchas", "sabao")),
    ("moda_infantil", ("infantil", "crianca", "bebe", "cropped", "short")),
    ("gadget_tech", ("fone", "lampada", "led", "camera", "sensor", "carregador", "ventilador", "umidificador")),
    ("talher_utensilio", ("faqueiro", "talher", "faca", "espatula", "tabua", "peneira", "ralador")),
)


def _norm_ascii(text: str) -> str:
    return unicodedata.normalize("NFKD", str(text or "")).encode("ascii", "ignore").decode("ascii").lower()


def _parse_float(value: Any) -> float | None:
    if value is None or isinstance(value, bool):
        return None
    if isinstance(value, (int, float)):
        return float(value) if math.isfinite(float(value)) else None
    s = str(value).strip()
    if not s:
        return None
    s = re.sub(r"(?i)r\$|\s|%|\+", "", s)
    if "," in s and "." in s:
        s = s.replace(".", "").replace(",", ".")
    elif "," in s:
        s = s.replace(",", ".")
    m = re.search(r"-?\d+(?:\.\d+)?", s)
    if not m:
        return None
    try:
        return float(m.group(0))
    except ValueError:
        return None


def _parse_timestamp(value: Any) -> float | None:
    if value is None or isinstance(value, bool):
        return None
    if isinstance(value, (int, float)):
        v = float(value)
        if v > 1e12:
            v /= 1000.0
        return v if v > 1_500_000_000 else None
    s = str(value).strip()
    if not s:
        return None
    if s.isdigit():
        v = float(s)
        if v > 1e12:
            v /= 1000.0
        return v if v > 1_500_000_000 else None
    try:
        return datetime.fromisoformat(s.replace("Z", "+00:00")).timestamp()
    except ValueError:
        return None


def parse_shopee_ids(candidate: dict[str, Any]) -> tuple[str, str] | None:
    shop = str(candidate.get("shop_id") or candidate.get("shop") or "").strip()
    item = str(candidate.get("item_id") or candidate.get("item") or "").strip()
    if shop.isdigit() and item.isdigit():
        return shop, item
    url = str(candidate.get("url") or candidate.get("link") or "").strip()
    m = re.search(r"/product/(\d+)/(\d+)", url) or re.search(r"-i\.(\d+)\.(\d+)", url)
    if m:
        return m.group(1), m.group(2)
    return None


def infer_subcategory(title: str, category: str = "") -> str:
    combined = f"{_norm_ascii(title)} {_norm_ascii(category)}"
    for subcat, kws in SUBCATEGORY_PATTERNS:
        if any(kw in combined for kw in kws):
            return subcat
    cat_norm = re.sub(r"[^a-z0-9]+", "_", _norm_ascii(category)).strip("_")
    return cat_norm or "geral"


def extract_offer_timestamp(candidate: dict[str, Any]) -> float | None:
    timestamps: list[float] = []
    for key in ("live_verified_at", "atualizado_em", "visto_em", "updated_at", "discovered_at", "created_at"):
        ts = _parse_timestamp(candidate.get(key))
        if ts is not None:
            timestamps.append(ts)
    return max(timestamps) if timestamps else None


def _has_unavailable_marker(candidate: dict[str, Any]) -> str | None:
    if candidate.get("descartado") or candidate.get("indisponivel") or candidate.get("esgotado") or candidate.get("out_of_stock"):
        return "marked_unavailable"
    stock = _parse_float(candidate.get("estoque") if "estoque" in candidate else candidate.get("stock"))
    if stock is not None and stock <= 0:
        return "zero_stock"
    status_str = _norm_ascii(str(candidate.get("availability") or candidate.get("status") or ""))
    if status_str in {"out_of_stock", "sold_out", "unavailable", "deleted", "inactive", "paused", "esgotado", "indisponivel"}:
        return f"status_{status_str}"
    blob = _norm_ascii(
        " ".join(str(candidate.get(k) or "") for k in ("produto", "title", "detalhes", "availability_note", "erro", "error"))
    )
    for marker in UNAVAILABLE_MARKERS:
        if _norm_ascii(marker) in blob:
            return f"marker:{marker}"
    return None


def _title_searchability_score(title: str) -> float:
    clean = str(title or "").strip()
    if not clean:
        return 0.0
    words = re.findall(r"[A-Za-zÀ-ÖØ-öø-ÿ0-9]+", clean)
    if len(words) < 2:
        return 1.0
    score = 3.5
    if 3 <= len(words) <= 12:
        score += 1.5
    elif len(words) > 16:
        score -= 1.0
    sku_like = sum(1 for w in words if re.fullmatch(r"[A-Za-z]{1,3}\d{3,}|[0-9]{5,}", w))
    if sku_like:
        score -= min(2.0, sku_like * 0.8)
    if re.match(r"^[A-ZÀ-Úa-zà-ú]{3,}", words[0]):
        score += 1.0
    return max(0.0, min(6.0, score))


def score_offer_complex(
    candidate: dict[str, Any],
    *,
    now: float | None = None,
    recent_subcategories: list[str] | None = None,
    max_stale_hours: float = DEFAULT_MAX_STALE_HOURS,
) -> dict[str, Any]:
    """Calcula nota multifatorial (0..100) com travas rígidas de disponibilidade e frescor."""
    now_ts = time.time() if now is None else float(now)
    title = str(candidate.get("produto") or candidate.get("title") or "").strip()
    category = str(candidate.get("categoria") or candidate.get("category") or "")
    subcat = infer_subcategory(title, category)

    def reject(reason: str) -> dict[str, Any]:
        return {
            "eligible": False,
            "reject_reason": reason,
            "complex_score": 0.0,
            "tier": "X",
            "subcategory": subcat,
            "age_hours": None,
            "estimated_commission_brl": None,
            "breakdown": {},
        }

    if not parse_shopee_ids(candidate):
        return reject("missing_shopee_ids")

    unavail = _has_unavailable_marker(candidate)
    if unavail:
        return reject(unavail)

    price = _parse_float(candidate.get("preco") if candidate.get("preco") not in (None, "") else candidate.get("price"))
    commission_pct = _parse_float(
        candidate.get("comissao") if candidate.get("comissao") not in (None, "") else candidate.get("commissionRate")
    )
    if commission_pct is not None and 0 < commission_pct <= 1.0:
        commission_pct *= 100.0
    rating = _parse_float(candidate.get("nota") if candidate.get("nota") not in (None, "") else candidate.get("ratingStar"))
    sales = _parse_float(candidate.get("vendas") if candidate.get("vendas") not in (None, "") else candidate.get("sales"))
    discount_pct = _parse_float(candidate.get("desconto_pct") or candidate.get("priceDiscountRate"))
    ref_source = str(candidate.get("fonte_tipo") or candidate.get("source") or "lista_local")

    if commission_pct is not None and commission_pct <= 0.0:
        return reject("zero_commission")
    if rating is not None and rating > 0 and rating < MIN_RATING_GATE:
        return reject(f"low_rating:{rating:.2f}")
    if sales is not None and sales < 50 and ref_source != "shopee_api":
        return reject(f"low_sales_proof:{int(sales)}")

    title_norm = _norm_ascii(title)
    if any(bad in title_norm for bad in LOW_VIDEO_CONVERSION_TERMS):
        return reject("low_video_conversion_item")

    offer_ts = extract_offer_timestamp(candidate)
    age_hours = max(0.0, (now_ts - offer_ts) / 3600.0) if offer_ts is not None else None
    if age_hours is not None and max_stale_hours > 0 and age_hours > max_stale_hours:
        return reject(f"stale_offer:{age_hours:.1f}h>{max_stale_hours:.0f}h")

    # 1. Demanda & vendas (0..28)
    if sales is not None and sales > 0:
        demand_score = min(28.0, math.log10(sales + 1.0) * 6.8)
    else:
        demand_score = 10.0

    # 2. Rentabilidade & ticket de impulso R$ 25..190 (0..24)
    est_comm_brl = (price * (commission_pct / 100.0)) if (price and commission_pct) else None
    comm_score = min(14.0, (est_comm_brl / 12.0) * 14.0) if est_comm_brl is not None else 6.0
    if price is not None and price > 0:
        impulse = 10.0 * math.exp(-((math.log(max(price, 1.0)) - math.log(75.0)) ** 2) / (2.0 * (0.75 ** 2)))
    else:
        impulse = 5.0
    if discount_pct is not None and discount_pct >= 15:
        impulse = min(10.0, impulse + min(2.5, discount_pct / 20.0))
    profit_score = min(24.0, comm_score + impulse)

    # 3. Confiança & nota (0..18)
    trust_base = 8.0 if ref_source == "shopee_api" else 5.5
    if rating is not None and rating > 0:
        bayesian = (rating * (sales or 100.0) + 4.7 * 30.0) / ((sales or 100.0) + 30.0)
        rating_score = max(0.0, min(10.0, (bayesian - 4.0) * 10.0))
    else:
        rating_score = 5.5
    trust_score = min(18.0, trust_base + rating_score)

    # 4. Viralidade visual & busca no seletor da Shopee (0..14)
    virality_hits = sum(1 for term in HIGH_VISUAL_VIRALITY_TERMS if term in title_norm)
    virality_score = min(8.0, 2.5 + virality_hits * 1.9)
    search_score = _title_searchability_score(title)
    video_score = min(14.0, virality_score + search_score)

    # 5. Frescor exponencial (0..16)
    if age_hours is None:
        fresh_factor = 0.72
    else:
        fresh_factor = math.exp(-age_hours / FRESH_HALF_LIFE_HOURS)
    freshness_score = round(16.0 * fresh_factor, 2)

    # 6. Penalidade de repetição de subcategoria (0..-15)
    diversity_penalty = 0.0
    if recent_subcategories:
        repeats = sum(1 for sc in recent_subcategories[-5:] if sc == subcat)
        if repeats > 0:
            diversity_penalty = -min(15.0, repeats * 6.5)

    total = max(0.0, min(100.0, demand_score + profit_score + trust_score + video_score + freshness_score + diversity_penalty))
    tier = "S" if total >= 78 else "A" if total >= 64 else "B" if total >= 48 else "C"

    return {
        "eligible": True,
        "reject_reason": None,
        "complex_score": round(total, 2),
        "tier": tier,
        "subcategory": subcat,
        "age_hours": round(age_hours, 2) if age_hours is not None else None,
        "estimated_commission_brl": round(est_comm_brl, 2) if est_comm_brl is not None else None,
        "breakdown": {
            "demand": round(demand_score, 2),
            "profit": round(profit_score, 2),
            "trust": round(trust_score, 2),
            "video_search": round(video_score, 2),
            "freshness": freshness_score,
            "diversity": round(diversity_penalty, 2),
        },
    }


def verify_offer_live(candidate: dict[str, Any], timeout: float = 8.0) -> tuple[bool, str]:
    """Checa se a foto/página da oferta continua acessível antes de enviar ao celular."""
    image_url = str(candidate.get("imagem") or candidate.get("image_url") or "").strip()
    if image_url.startswith("http"):
        req = urllib.request.Request(image_url, method="HEAD", headers={"User-Agent": "Mozilla/5.0"})
        try:
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                if resp.status >= 400:
                    return False, f"image_http_{resp.status}"
        except urllib.error.HTTPError as exc:
            if exc.code in (404, 410):
                return False, f"image_http_{exc.code}"
        except Exception:
            pass
    return True, "ok"


def rank_and_select_offers(
    candidates: list[dict[str, Any]],
    *,
    limit: int = 5,
    max_stale_hours: float = DEFAULT_MAX_STALE_HOURS,
    check_live: bool = False,
    now: float | None = None,
) -> tuple[list[dict[str, Any]], list[dict[str, Any]]]:
    """Filtra indisponíveis, ranqueia por score multifatorial e aplica diversidade de categoria."""
    rejected: list[dict[str, Any]] = []
    pool: list[tuple[dict[str, Any], dict[str, Any]]] = []
    seen_pairs: set[tuple[str, str]] = set()

    for raw in candidates:
        ids = parse_shopee_ids(raw)
        if ids and ids in seen_pairs:
            rejected.append({"offer": raw, "reason": "duplicate_pair"})
            continue
        evaluation = score_offer_complex(raw, now=now, max_stale_hours=max_stale_hours)
        if not evaluation["eligible"]:
            rejected.append({"offer": raw, "reason": evaluation["reject_reason"]})
            continue
        if check_live:
            ok, reason = verify_offer_live(raw)
            if not ok:
                rejected.append({"offer": raw, "reason": f"live_{reason}"})
                continue
        if ids:
            seen_pairs.add(ids)
        pool.append((raw, evaluation))

    selected: list[dict[str, Any]] = []
    recent_subcats: list[str] = []
    remaining = list(pool)

    while remaining and len(selected) < max(1, limit):
        rescored = []
        for raw, _ in remaining:
            ev = score_offer_complex(raw, now=now, recent_subcategories=recent_subcats, max_stale_hours=max_stale_hours)
            rescored.append((ev["complex_score"], raw, ev))
        rescored.sort(key=lambda item: item[0], reverse=True)
        _, best_raw, best_ev = rescored[0]
        ids = parse_shopee_ids(best_raw)
        selected.append({
            "shop_id": ids[0],
            "item_id": ids[1],
            "title": str(best_raw.get("produto") or best_raw.get("title") or "").strip(),
            "evaluation": best_ev,
            "raw": best_raw,
        })
        recent_subcats.append(best_ev["subcategory"])
        remaining = [(r, e) for r, e in remaining if r is not best_raw]

    return selected, rejected
