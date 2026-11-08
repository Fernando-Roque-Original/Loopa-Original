"""Minerador e Analisador Automático de Produtos Virais.

Extrai imagens, preços, dores de conversão e cadastra direto no produtos.csv.

Uso:
    python minerar.py                             # Menu interativo
    python minerar.py --url "https://shopee..."   # Extrai foto + dados de uma URL
    python minerar.py --shopee "cozinha" -n 5     # Puxa 5 produtos em alta na Shopee (API)
    python minerar.py --ia "cozinha" -n 5         # Sugere e cadastra 5 virais usando Gemini
"""
from __future__ import annotations

import argparse
import mimetypes
import re
import sys
import unicodedata
from datetime import datetime
from pathlib import Path
import requests

from fabrica import analisador, config as cfgmod, planilha, radar_virais, shopee

RAIZ = cfgmod.RAIZ
PLANILHA = RAIZ / "produtos.csv"
PASTA_FOTOS = RAIZ / "fotos"


def slug(txt: str) -> str:
    txt = unicodedata.normalize("NFKD", txt).encode("ascii", "ignore").decode()
    return re.sub(r"[^a-zA-Z0-9]+", "_", txt).strip("_").lower()[:35] or "produto"


def baixar_imagem(url: str, nome_base: str) -> Path:
    """Baixa a imagem de uma URL externa e salva em fotos/<nome_base>.<ext>."""
    PASTA_FOTOS.mkdir(exist_ok=True)
    r = requests.get(url, timeout=30, headers={"User-Agent": "Mozilla/5.0"})
    r.raise_for_status()
    mime = r.headers.get("content-type", "image/jpeg").split(";")[0]
    ext = mimetypes.guess_extension(mime) or ".jpg"
    ext = ".jpg" if ext in (".jpe", ".jpeg") else ext
    destino = PASTA_FOTOS / f"{slug(nome_base)}{ext}"
    destino.write_bytes(r.content)
    return destino


def adicionar_produto_na_planilha(dados: dict) -> None:
    """Insere ou atualiza um produto em produtos.csv."""
    linhas = planilha.ler(PLANILHA) if PLANILHA.exists() else []
    # Evita duplicar se o produto ou link já existir
    for l in linhas:
        if l["produto"].lower() == dados["produto"].lower() or (
            dados.get("link_shopee") and l["link_shopee"] == dados["link_shopee"]
        ):
            print(f"   [aviso] Produto '{dados['produto']}' já consta na planilha. Ignorando duplicata.")
            return

    nova = {c: "" for c in planilha.COLUNAS}
    nova.update(
        produto=dados["produto"],
        preco=dados.get("preco", ""),
        dor=dados.get("dor", ""),
        detalhes=dados.get("detalhes", ""),
        foto=dados.get("foto", ""),
        link_shopee=dados.get("link_shopee", ""),
        link_afiliado=dados.get("link_afiliado", ""),
        link_afiliado_proprio=str(dados.get("link_afiliado_proprio", bool(dados.get("link_afiliado")))).lower(),
        id_tiktok_shop=dados.get("id_tiktok_shop", ""),
        comissao=dados.get("comissao", ""),
        status="novo",
        variacoes_feitas="0",
        data=datetime.now().strftime("%Y-%m-%d %H:%M"),
        obs=dados.get("obs") or (
            f"Fonte: {dados['fonte']}" if dados.get("fonte") else "minerado automaticamente"
        ),
    )
    linhas.append(nova)
    planilha.salvar(PLANILHA, linhas)
    print(f"   [OK] Cadastrado no produtos.csv: {nova['produto']} (R$ {nova['preco']})")


def _tokens_nome(valor: str) -> set[str]:
    """Tokens úteis para escolher um anúncio exato entre as ofertas retornadas."""
    texto = unicodedata.normalize("NFKD", str(valor or "")).encode("ascii", "ignore").decode().lower()
    ignorar = {"de", "da", "do", "para", "com", "sem", "e", "um", "uma", "o", "a", "kit", "novo"}
    return {t for t in re.findall(r"[a-z0-9]+", texto) if len(t) > 2 and t not in ignorar}


def gerar_link_afiliado_seguro(cfg, origem: str, produto: str) -> str:
    if not origem or not (cfg.shopee_app_id and cfg.shopee_secret):
        return ""
    try:
        return shopee.gerar_link(
            cfg.shopee_app_id,
            cfg.shopee_secret,
            origem,
            ["fabrica", slug(produto).replace("_", "")],
        )
    except Exception as e:  # noqa: BLE001
        print(f"   [aviso] Link afiliado não gerado para '{produto}': {str(e)[:120]}")
        return ""


def enriquecer_item_com_shopee(cfg, item: dict) -> dict:
    """Troca link de busca por anúncio/link afiliado usando a Open API, quando configurada.

    Sem credenciais, mantém o fallback de busca e marca a origem para revisão humana.
    """
    # O item pode ter vindo de uma fonte que já trazia um offerLink de outra conta.
    # Limpe-o antes de qualquer tentativa para nunca atribuir comissão a terceiros.
    item["link_afiliado"] = ""
    item["link_afiliado_proprio"] = "false"
    if not (cfg.shopee_app_id and cfg.shopee_secret):
        item.setdefault("obs", "Link automático indisponível: configure SHOPEE_APP_ID e SHOPEE_SECRET.")
        return item

    nome = str(item.get("produto") or "").strip()
    try:
        candidatos = shopee.buscar_produtos_em_alta(
            cfg.shopee_app_id, cfg.shopee_secret, nome, limite=8, ordenacao=1
        )
    except Exception as e:  # noqa: BLE001
        item["obs"] = f"Radar sem link exato: erro na Open API Shopee ({str(e)[:120]})"
        return item
    if not candidatos:
        item["obs"] = "Radar sem link exato: a Open API não retornou ofertas para este nome."
        return item

    alvo_tokens = _tokens_nome(nome)
    def pontuar(c: dict) -> tuple[float, float, float]:
        cand_tokens = _tokens_nome(c.get("productName", ""))
        inter = len(alvo_tokens & cand_tokens)
        cobertura = inter / max(1, len(alvo_tokens))
        vendas = float(c.get("sales") or 0)
        avaliacao = float(c.get("ratingStar") or 0)
        return (cobertura, min(vendas, 1_000_000) / 1_000_000, avaliacao)

    escolhido = max(candidatos, key=pontuar)
    if pontuar(escolhido)[0] < 0.35:
        item["obs"] = "Radar sem link exato: ofertas retornadas não parecem corresponder ao produto; validar manualmente."
        return item

    # Apenas o anúncio canônico entra como origem. offerLink pode ser de outro afiliado.
    origem = str(escolhido.get("productLink") or "").strip()
    if not origem:
        item["obs"] = "Radar sem link exato: oferta não trouxe URL de produto."
        return item
    item["link_shopee"] = origem
    # Nunca reutilize o offerLink da fonte: ele pode pertencer a outro afiliado.
    item["link_afiliado"] = gerar_link_afiliado_seguro(cfg, origem, nome)
    item["link_afiliado_proprio"] = "true" if item["link_afiliado"] else "false"
    item["preco"] = str(escolhido.get("price") or item.get("preco") or "").replace(".", ",")
    item["comissao"] = shopee.comissao_pct(escolhido) or str(item.get("comissao") or "")
    item["obs"] = (
        ("Link afiliado seu gerado pela Shopee Open API; " if item["link_afiliado"] else "Anúncio encontrado pela Shopee Open API, mas link afiliado seu ainda não foi gerado; ")
        + f"oferta={escolhido.get('productName', '')}; vendas={escolhido.get('sales', 'n/d')}; "
        + f"avaliação={escolhido.get('ratingStar', 'n/d')}"
    )
    return item


def processar_por_url(client, cfg, url: str) -> None:
    print("\n[1/3] Acessando link com Scrapling (D4Vinci/Scrapling) e extraindo metadados...")
    meta_scrap = radar_virais.extrair_url_com_scrapling(url)
    meta = analisador.extrair_metadados_url(url)
    if meta_scrap.get("titulo_bruto") and not meta.get("titulo"):
        meta["titulo"] = meta_scrap["titulo_bruto"]
    if meta_scrap.get("imagem_url") and not meta.get("imagem_url"):
        meta["imagem_url"] = meta_scrap["imagem_url"]
    print(f"   Título encontrado: {meta['titulo']} [{meta_scrap.get('motor', 'OpenGraph')}]")

    foto_relativa = ""
    foto_local = None
    if meta.get("imagem_url"):
        print("[2/3] Baixando imagem de alta resolução...")
        try:
            foto_local = baixar_imagem(meta["imagem_url"], meta["titulo"])
            foto_relativa = f"fotos/{foto_local.name}"
            print(f"   Foto salva em: {foto_relativa}")
        except Exception as e:
            print(f"   [aviso] Falha ao baixar imagem: {e}")

    print("[3/3] Gemini analisando dor de conversão e detalhes...")
    if client:
        analise = analisador.analisar_produto(
            client=client,
            modelo_texto=cfg.modelo_texto,
            titulo=meta["titulo"],
            preco=meta.get("preco", ""),
            imagem_path=foto_local,
        )
        produto_nome = analise.nome_limpo
        preco = analise.preco_estimado or meta.get("preco", "39,90")
        dor = analise.dor_gancho
        detalhes = analise.detalhes_reais
    else:
        produto_nome = meta["titulo"][:45]
        preco = meta.get("preco", "39,90")
        dor = "resolve o dia a dia de forma prática"
        detalhes = "produto original de alta qualidade"

    adicionar_produto_na_planilha({
        "produto": produto_nome,
        "preco": preco,
        "dor": dor,
        "detalhes": detalhes,
        "foto": foto_relativa,
        "link_shopee": url,
    })


def processar_shopee_api(client, cfg, termo: str, limite: int) -> None:
    if not (cfg.shopee_app_id and cfg.shopee_secret):
        print("\n[ERRO] SHOPEE_APP_ID e SHOPEE_SECRET não configurados no .env.")
        print("Use a opção de IA (--ia) ou cadastre suas chaves no .env.")
        return

    print(f"\nBuscando produtos bombando na Shopee Afiliados para termo '{termo}' (limite {limite})...")
    itens = shopee.buscar_produtos_em_alta(cfg.shopee_app_id, cfg.shopee_secret, termo, limite)
    if not itens:
        print("Nenhum produto retornado pela API da Shopee.")
        return

    print(f"Encontrados {len(itens)} produtos. Processando imagens e análise de dor...\n")
    for idx, item in enumerate(itens, start=1):
        print(f"--- ({idx}/{len(itens)}) {item['productName'][:50]} ---")
        foto_relativa = ""
        foto_local = None
        if item.get("imageUrl"):
            try:
                foto_local = baixar_imagem(item["imageUrl"], item["productName"])
                foto_relativa = f"fotos/{foto_local.name}"
            except Exception as e:
                print(f"   [aviso] Falha na foto: {e}")

        dor, detalhes, nome_limpo = "", "", item["productName"][:45]
        if client:
            try:
                a = analisador.analisar_produto(
                    client=client,
                    modelo_texto=cfg.modelo_texto,
                    titulo=item["productName"],
                    preco=str(item.get("price", "")),
                    imagem_path=foto_local,
                )
                nome_limpo = a.nome_limpo
                dor = a.dor_gancho
                detalhes = a.detalhes_reais
            except Exception as e:
                print(f"   [aviso] Falha na análise de IA: {e}")

        # productLink é o anúncio canônico; offerLink pode ser de outra conta e nunca é reutilizado.
        origem_api = item.get("productLink", "")
        link_seu = gerar_link_afiliado_seguro(cfg, origem_api, nome_limpo)
        adicionar_produto_na_planilha({
            "produto": nome_limpo,
            "preco": str(item.get("price", "39,90")).replace(".", ","),
            "dor": dor or "facilita sua rotina e economiza tempo",
            "detalhes": detalhes or "item mais vendido com ótimas avaliações",
            "foto": foto_relativa,
            "link_shopee": origem_api,
            "link_afiliado": link_seu,
            "link_afiliado_proprio": "true" if link_seu else "false",
            "comissao": shopee.comissao_pct(item),
            "fonte": "Shopee Open API · Mais vendidos",
            "obs": (
                "Fonte: Shopee Open API · Mais vendidos; "
                f"vendas={item.get('sales', 'n/d')}; avaliação={item.get('ratingStar', 'n/d')}"
            ),
        })


def processar_radar_virais(nicho: str = "todos", quantidade: int = 3, cfg=None, somente_reais: bool = True) -> int:
    """Cadastra produtos do Radar de Tendências (dados reais). Devolve quantos ENTRARAM.
    Com somente_reais=False também usa as fontes antigas (nomes sem anúncio e catálogo de exemplos)."""
    from fabrica import tendencias
    linhas = planilha.ler(PLANILHA) if PLANILHA.exists() else []
    existentes = {l["produto"] for l in linhas if l.get("produto")}
    print(f"\n[Radar] Buscando {quantidade} produto(s) reais no Radar de Tendências (nicho: '{nicho}')...")
    achados = radar_virais.descobrir_produtos_em_alta(nicho=nicho, quantidade=quantidade, existentes=existentes,
                                                      somente_reais=somente_reais)
    if not achados:
        print("[Radar] Fila vazia: nenhum produto real disponível no radar.")
        return 0
    antes = len(linhas)
    for item in achados:
        radar_id = item.pop("_radar_id", "")
        if cfg is not None and cfg.shopee_app_id and cfg.shopee_secret:
            item = enriquecer_item_com_shopee(cfg, item)
        print(f"   🔥 [{item.get('fonte', 'Radar')}] {item['produto']} (R$ {item.get('preco') or '?'})")
        adicionar_produto_na_planilha(item)
        if radar_id:
            tendencias.marcar_usado(radar_id)
    depois = len(planilha.ler(PLANILHA)) if PLANILHA.exists() else 0
    return max(0, depois - antes)


def enriquecer_links_existentes(cfg, limite: int = 50) -> int:
    """Completa links dos produtos já cadastrados, sem duplicar nem gerar vídeo."""
    linhas = planilha.ler(PLANILHA) if PLANILHA.exists() else []
    alterados = 0
    for item in linhas[:max(1, limite)]:
        link = str(item.get("link_shopee") or "")
        proprio = str(item.get("link_afiliado_proprio", "")).lower() in {"1", "true", "sim", "yes"}
        if not item.get("produto") or (link and "search?keyword=" not in link and proprio):
            continue
        antes = (item.get("link_shopee"), item.get("link_afiliado"), item.get("obs"))
        atualizado = enriquecer_item_com_shopee(cfg, dict(item))
        item.update({k: atualizado.get(k, item.get(k, "")) for k in ("link_shopee", "link_afiliado", "preco", "comissao", "obs")})
        if antes != (item.get("link_shopee"), item.get("link_afiliado"), item.get("obs")):
            alterados += 1
    planilha.salvar(PLANILHA, linhas)
    print(f"[Links] {alterados} produto(s) atualizado(s) automaticamente.")
    return alterados


def processar_ia_achadinhos(client, cfg, nicho: str, quantidade: int) -> None:
    if not client:
        print("\n[Info] Sem GEMINI_API_KEY ativa — acionando automaticamente o Radar Virais (Scrapling / TheDailyVirals)!")
        processar_radar_virais(nicho, quantidade, cfg)
        return

    print(f"\nConsultando IA sobre produtos bombando no nicho '{nicho}'...")
    achados = analisador.pesquisar_achadinhos_virais(client, cfg.modelo_texto, nicho, quantidade)
    if not achados:
        print("A IA não retornou sugestões no momento.")
        return

    print(f"Recebidas {len(achados)} sugestões virais:")
    for a in achados:
        print(f"-> {a['produto']} (R$ {a.get('preco','49,90')})")
        item = {
            "produto": a["produto"],
            "preco": a.get("preco", "49,90"),
            "dor": a.get("dor", ""),
            "detalhes": a.get("detalhes", ""),
            "foto": "",  # Usuário ou busca coloca foto
            "link_shopee": f"https://shopee.com.br/search?keyword={slug(a['produto'])}",
            "fonte": "Sugestão Gemini · validar no anúncio antes de usar",
        }
        item = enriquecer_item_com_shopee(cfg, item)
        adicionar_produto_na_planilha(item)
    print("\n[Dica] A Central completou os links quando a Open API estava configurada; sem ela, revise os resultados marcados como busca.")


def menu_interativo(client, cfg) -> None:
    print("=" * 60)
    print("  MINERADOR AUTOMÁTICO DE PRODUTOS BOMBARAM")
    print("=" * 60)
    print("1. Colar URL de um anúncio (Shopee / Web) -> extrai foto e gancho")
    print("2. Buscar produtos em alta na Shopee Afiliados (via API)")
    print("3. Sugerir achadinhos virais com IA (Gemini)")
    print("4. Sair")
    opcao = input("\nEscolha uma opção (1-4): ").strip()

    if opcao == "1":
        url = input("Cole a URL completa do anúncio: ").strip()
        if url:
            processar_por_url(client, cfg, url)
    elif opcao == "2":
        termo = input("Palavra-chave ou categoria (ex: cozinha, organizador, pet): ").strip()
        qtd = input("Quantidade (padrão 5): ").strip()
        limite = int(qtd) if qtd.isdigit() else 5
        processar_shopee_api(client, cfg, termo, limite)
    elif opcao == "3":
        nicho = input("Qual nicho? (ex: casa e cozinha, beleza, gadgets, pets): ").strip() or "casa e cozinha"
        qtd = input("Quantidade (padrão 3): ").strip()
        limite = int(qtd) if qtd.isdigit() else 3
        processar_ia_achadinhos(client, cfg, nicho, limite)


def main() -> int:
    try:
        sys.stdout.reconfigure(encoding="utf-8")
    except Exception:
        pass

    ap = argparse.ArgumentParser(description="Minerador automático de produtos virais")
    ap.add_argument("--url", help="URL do anúncio para extrair foto e dor automaticamente")
    ap.add_argument("--radar", nargs="?", const="todos", help="Radar automático sem link (TheDailyVirals / Scrapling / Bright Data / Apify)")
    ap.add_argument("--shopee", help="Palavra-chave para buscar na Shopee Afiliados")
    ap.add_argument("--ia", help="Nicho para a IA sugerir produtos virais do momento")
    ap.add_argument("--enriquecer-links", action="store_true", help="Completa links Shopee dos produtos já cadastrados")
    ap.add_argument("-n", "--limite", type=int, default=3, help="Quantidade de produtos")
    args = ap.parse_args()

    cfg = cfgmod.carregar()
    client = None
    if cfg.gemini_api_key:
        from google import genai
        client = genai.Client(api_key=cfg.gemini_api_key)

    if args.enriquecer_links:
        enriquecer_links_existentes(cfg, args.limite)
    elif args.url:
        processar_por_url(client, cfg, args.url)
    elif args.radar is not None:
        processar_radar_virais(args.radar, args.limite, cfg)
    elif args.shopee:
        processar_shopee_api(client, cfg, args.shopee, args.limite)
    elif args.ia:
        processar_ia_achadinhos(client, cfg, args.ia, args.limite)
    else:
        menu_interativo(client, cfg)

    return 0


if __name__ == "__main__":
    sys.exit(main())
