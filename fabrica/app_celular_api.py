"""Lado da Central para o app "Fábrica Celular" (Android).

O celular fala com a Central pela rede de casa em rotas /m/* protegidas por token:
  GET  /m/ping          descoberta na rede (sem segredo)
  POST /m/parear        troca o código de 6 dígitos (mostrado na Central) por um token
  GET  /m/fila          vídeos APROVADOS ainda não postados na Shopee
  GET  /m/video?id=     o MP4
  POST /m/status        o app informa: baixado / postando / rascunho / publicado / erro
  GET  /m/app.apk       o próprio app (para instalar pelo navegador do celular)

Segurança: o código vale 10 min e aceita no máximo 8 tentativas; o token é guardado
só como hash; cada aparelho pode ser removido pela Central.
"""
from __future__ import annotations

import hashlib
import json
import secrets
import socket
import threading
import time
from pathlib import Path

from fabrica import config as cfgmod

RAIZ = cfgmod.RAIZ
PASTA = RAIZ / "saida" / "celular"
ARQ_APARELHOS = PASTA / "aparelhos.json"
ARQ_CODIGO = PASTA / "pareamento.json"
ARQ_STATUS = PASTA / "status_app.json"
APK = RAIZ / "app_celular" / "dist" / "FabricaCelular.apk"
_LOCK = threading.RLock()
VALIDADE_CODIGO_S = 600
MAX_TENTATIVAS = 8
ETAPAS = {"baixado", "postando", "rascunho", "publicado", "agendado", "erro"}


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


def _hash(token: str) -> str:
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


def nome_pc() -> str:
    return socket.gethostname()


# ------------------------------------------------------------------ pareamento
def novo_codigo() -> dict:
    with _LOCK:
        cod = f"{secrets.randbelow(1_000_000):06d}"
        dados = {"codigo": cod, "expira": time.time() + VALIDADE_CODIGO_S, "tentativas": 0}
        _gravar(ARQ_CODIGO, dados)
        return {"codigo": cod, "expira_em_s": VALIDADE_CODIGO_S}


def codigo_atual() -> dict | None:
    d = _ler(ARQ_CODIGO, None)
    if not d or time.time() > d.get("expira", 0) or d.get("tentativas", 0) >= MAX_TENTATIVAS:
        return None
    return {"codigo": d["codigo"], "expira_em_s": int(d["expira"] - time.time())}


def parear(codigo: str, aparelho: str) -> tuple[int, dict]:
    with _LOCK:
        d = _ler(ARQ_CODIGO, None)
        if not d or time.time() > d.get("expira", 0):
            return 403, {"ok": False, "erro": "Código expirado. Gere um novo na Central (cartão App no celular)."}
        if d.get("tentativas", 0) >= MAX_TENTATIVAS:
            return 429, {"ok": False, "erro": "Muitas tentativas. Gere um código novo na Central."}
        if not secrets.compare_digest(str(codigo or "").strip(), d["codigo"]):
            d["tentativas"] = d.get("tentativas", 0) + 1
            _gravar(ARQ_CODIGO, d)
            return 403, {"ok": False, "erro": "Código errado. Confira os 6 números na Central."}
        token = secrets.token_urlsafe(32)
        aparelhos = _ler(ARQ_APARELHOS, [])
        aparelhos.append({"hash": _hash(token), "aparelho": str(aparelho or "Celular")[:60],
                          "criado": time.time(), "visto": time.time()})
        _gravar(ARQ_APARELHOS, aparelhos[-10:])
        ARQ_CODIGO.unlink(missing_ok=True)  # código é de uso único
        return 200, {"ok": True, "token": token, "nome": nome_pc()}


def autenticar(token: str) -> dict | None:
    if not token:
        return None
    h = _hash(token)
    with _LOCK:
        aparelhos = _ler(ARQ_APARELHOS, [])
        for a in aparelhos:
            if secrets.compare_digest(a.get("hash", ""), h):
                if time.time() - a.get("visto", 0) > 30:
                    a["visto"] = time.time()
                    _gravar(ARQ_APARELHOS, aparelhos)
                return a
    return None


def aparelhos() -> list[dict]:
    return [{"aparelho": a.get("aparelho"), "criado": a.get("criado"), "visto": a.get("visto"), "id": a.get("hash", "")[:10]}
            for a in _ler(ARQ_APARELHOS, [])]


def remover_aparelho(id_curto: str) -> bool:
    with _LOCK:
        lista = _ler(ARQ_APARELHOS, [])
        nova = [a for a in lista if not a.get("hash", "").startswith(id_curto)]
        _gravar(ARQ_APARELHOS, nova)
        return len(nova) != len(lista)


# ------------------------------------------------------------------ legenda curta (Shopee)
LIMITE_LEGENDA_SHOPEE = 150


def legenda_curta(legenda: str, limite: int = LIMITE_LEGENDA_SHOPEE) -> str:
    """Encaixa a legenda no limite da Shopee: frases inteiras + o máximo de hashtags que couber."""
    import re

    legenda = (legenda or "").strip()
    if len(legenda) <= limite:
        return legenda
    tags = re.findall(r"#\w+", legenda)
    corpo = re.sub(r"#\w+", "", legenda)
    corpo = re.sub(r"\s+", " ", corpo).strip()
    frases = re.split(r"(?<=[.!?])\s+", corpo)
    texto = ""
    reserva = len(tags[0]) + 1 if tags else 0  # garante ao menos 1 hashtag
    for f in frases:
        cand = (texto + " " + f).strip()
        if len(cand) > limite - reserva:
            break
        texto = cand
    if not texto:  # 1ª frase já não cabe: corta na última palavra
        texto = corpo[: limite - 1].rsplit(" ", 1)[0].rstrip(",;:-") + "…"
    for t in tags:
        cand = f"{texto} {t}"
        if len(cand) > limite:
            break
        texto = cand
    return texto[:limite]


# ------------------------------------------------------------------ link de afiliado pelo celular
import re as _re
import urllib.request as _urlreq

_RE_ITEM = _re.compile(r"(?:/product/|/opaanlp/|-i\.)(\d+)[/.](\d+)")


def item_da_url(url: str) -> tuple[str, str] | None:
    """(loja, item) de um endereço da Shopee (produto, anúncio ou destino do link curto)."""
    m = _RE_ITEM.search(str(url or ""))
    return (m.group(1), m.group(2)) if m else None


def resolver_link_curto(link: str, timeout: float = 15) -> str:
    """Segue o s.shopee.com.br sem baixar a página e devolve o destino (com o ID de afiliado)."""
    class _SemRedirect(_urlreq.HTTPRedirectHandler):
        def redirect_request(self, *a, **k):  # noqa: D401
            return None

    abridor = _urlreq.build_opener(_SemRedirect)
    req = _urlreq.Request(link, method="GET", headers={"User-Agent": "Mozilla/5.0 FabricaAfiliados"})
    try:
        r = abridor.open(req, timeout=timeout)
        return r.geturl()
    except _urlreq.HTTPError as e:  # 301/302 caem aqui
        return e.headers.get("Location", "") or ""


def afiliado_do_destino(destino: str) -> str:
    m = _re.search(r"utm_source=(an_\d+)", destino or "")
    return m.group(1) if m else ""


def conferir_link_afiliado(link: str, url_produto: str, afiliado_esperado: str = "") -> tuple[bool, str, str]:
    """Garante que o link é SEU (ID de afiliado) e do PRODUTO certo. Devolve (ok, mensagem, id_afiliado)."""
    link = (link or "").strip()
    if not _re.match(r"^https://(s\.shopee\.com\.br|shope\.ee|shp\.ee)/\S+$", link):
        return False, "Não é um link curto de afiliado da Shopee (s.shopee.com.br).", ""
    try:
        destino = resolver_link_curto(link)
    except Exception as exc:  # noqa: BLE001
        return False, f"Não consegui abrir o link para conferir: {exc}", ""
    afiliado = afiliado_do_destino(destino)
    if not afiliado:
        return False, "O link não tem ID de afiliado (a conta está no programa de afiliados?).", ""
    if afiliado_esperado and afiliado != afiliado_esperado:
        return False, f"O link é de outro afiliado ({afiliado}), não do seu ({afiliado_esperado}).", afiliado
    esperado, obtido = item_da_url(url_produto), item_da_url(destino)
    if esperado and obtido and esperado[1] != obtido[1]:
        return False, "O link aponta para OUTRO produto.", afiliado
    return True, "Link de afiliado conferido (produto e ID de afiliado certos).", afiliado


# ------------------------------------------------------------------ macros feitas no PC
PASTA_MACROS = PASTA / "macros"


def macros_prontas() -> dict:
    """Macros que a Central entrega ao app (saida/celular/macros/macro_<rede>.json).

    O app só troca a dele se a daqui tiver criadaEm maior.
    """
    saida = {}
    for p in ("shopee", "tiktok"):
        m = _ler(PASTA_MACROS / f"macro_{p}.json", None)
        if isinstance(m, dict) and m.get("passos"):
            saida[p] = m
    return saida


# ------------------------------------------------------------------ fila
def _status_app() -> dict:
    return _ler(ARQ_STATUS, {})


PLATAFORMAS = ("shopee", "tiktok")


def registrar_status(vid: str, etapa: str, detalhe: str = "", plataforma: str = "shopee") -> None:
    if etapa not in ETAPAS:
        raise ValueError("etapa inválida")
    if plataforma not in PLATAFORMAS:
        raise ValueError("plataforma inválida")
    with _LOCK:
        st = _status_app()
        chave = vid if plataforma == "shopee" else f"{vid}::{plataforma}"
        st[chave] = {"etapa": etapa, "detalhe": str(detalhe)[:300], "quando": time.time()}
        _gravar(ARQ_STATUS, st)


def montar_fila(videos: list[dict], aprovado, nome_curto) -> list[dict]:
    """videos = publicador.listar_videos_prontos(); aprovado(pasta) -> bool."""
    st = _status_app()
    fila = []
    for v in videos:
        pasta = Path(v["pasta"])

        def _etapa(p):
            return (st.get(v["id"] if p == "shopee" else f"{v['id']}::{p}") or {}).get("etapa", "pendente")

        # rascunho/publicado pelo celular = essa rede já foi feita (não volta para a fila)
        pendente_em = [p for p in PLATAFORMAS if not v.get(f"postado_{p}") and _etapa(p) not in ("rascunho", "publicado", "agendado")]
        if not pendente_em or not aprovado(pasta):
            continue
        produto = v.get("id")
        url_produto = ""
        try:
            pj = json.loads((pasta / "produto.json").read_text(encoding="utf-8"))
            produto = pj.get("produto") or produto
            u = str(pj.get("link_shopee") or "")
            url_produto = u if u.startswith("https://shopee.com.br/") else ""  # página do produto (curtir antes de postar)
        except (OSError, json.JSONDecodeError):
            pass
        mp4 = Path(v["video_path"])
        fila.append({
            "id": v["id"],
            "produto": produto,
            "legenda": v.get("legenda", ""),
            "legenda_shopee": legenda_curta(v.get("legenda", "")),
            "busca": nome_curto(produto),
            "link": v.get("link_afiliado", ""),
            "url_produto": url_produto,
            "video": f"/m/video?id={v['id']}",
            "tamanho": mp4.stat().st_size if mp4.exists() else 0,
            "atualizado": mp4.stat().st_mtime if mp4.exists() else 0,
            "status": (st.get(v["id"]) or {}).get("etapa", "pendente"),
            # por rede: o app posta na Shopee e/ou no TikTok o que ainda falta
            "pendente_em": pendente_em,
            "status_por_rede": {p: _etapa(p) for p in PLATAFORMAS},
        })
    return fila
