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
        id_tiktok_shop=dados.get("id_tiktok_shop", ""),
        comissao=dados.get("comissao", ""),
        status="novo",
        variacoes_feitas="0",
        data=datetime.now().strftime("%Y-%m-%d %H:%M"),
        obs="minerado automaticamente",
    )
    linhas.append(nova)
    planilha.salvar(PLANILHA, linhas)
    print(f"   [OK] Cadastrado no produtos.csv: {nova['produto']} (R$ {nova['preco']})")


def processar_por_url(client, cfg, url: str) -> None:
    print(f"\n[1/3] Acessando link com Scrapling (D4Vinci/Scrapling) e extraindo metadados...")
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
        print(f"[2/3] Baixando imagem de alta resolução...")
        try:
            foto_local = baixar_imagem(meta["imagem_url"], meta["titulo"])
            foto_relativa = f"fotos/{foto_local.name}"
            print(f"   Foto salva em: {foto_relativa}")
        except Exception as e:
            print(f"   [aviso] Falha ao baixar imagem: {e}")

    print(f"[3/3] Gemini analisando dor de conversão e detalhes...")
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

        adicionar_produto_na_planilha({
            "produto": nome_limpo,
            "preco": str(item.get("price", "39,90")).replace(".", ","),
            "dor": dor or "facilita sua rotina e economiza tempo",
            "detalhes": detalhes or "item mais vendido com ótimas avaliações",
            "foto": foto_relativa,
            "link_shopee": item.get("offerLink") or item.get("productLink", ""),
            "comissao": str(item.get("commissionRate", "")),
        })


def processar_radar_virais(nicho: str = "todos", quantidade: int = 3) -> None:
    """Descobre e cadastra produtos em alta (TheDailyVirals / Scrapling / Bright Data / Apify) sem precisar colar link."""
    linhas = planilha.ler(PLANILHA) if PLANILHA.exists() else []
    existentes = {l["produto"] for l in linhas if l.get("produto")}
    print(f"\n[Radar Virais] Buscando {quantidade} produto(s) em alta (Nicho: '{nicho}') via Scrapling / TheDailyVirals / Bright Data / Apify...")
    achados = radar_virais.descobrir_produtos_em_alta(nicho=nicho, quantidade=quantidade, existentes=existentes)
    if not achados:
        print("Nenhum novo produto encontrado no radar.")
        return
    for item in achados:
        print(f"   🔥 [{item.get('fonte', 'Radar')}] {item['produto']} (R$ {item['preco']})")
        adicionar_produto_na_planilha(item)


def processar_ia_achadinhos(client, cfg, nicho: str, quantidade: int) -> None:
    if not client:
        print("\n[Info] Sem GEMINI_API_KEY ativa — acionando automaticamente o Radar Virais (Scrapling / TheDailyVirals)!")
        processar_radar_virais(nicho, quantidade)
        return

    print(f"\nConsultando IA sobre produtos bombando no nicho '{nicho}'...")
    achados = analisador.pesquisar_achadinhos_virais(client, cfg.modelo_texto, nicho, quantidade)
    if not achados:
        print("A IA não retornou sugestões no momento.")
        return

    print(f"Recebidas {len(achados)} sugestões virais:")
    for a in achados:
        print(f"-> {a['produto']} (R$ {a.get('preco','49,90')})")
        adicionar_produto_na_planilha({
            "produto": a["produto"],
            "preco": a.get("preco", "49,90"),
            "dor": a.get("dor", ""),
            "detalhes": a.get("detalhes", ""),
            "foto": "",  # Usuário ou busca coloca foto
            "link_shopee": f"https://shopee.com.br/search?keyword={slug(a['produto'])}",
        })
    print("\n[Dica] Dê uma olhada no produtos.csv para colar os links ou fotos reais.")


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
    ap.add_argument("-n", "--limite", type=int, default=3, help="Quantidade de produtos")
    args = ap.parse_args()

    cfg = cfgmod.carregar()
    client = None
    if cfg.gemini_api_key:
        from google import genai
        client = genai.Client(api_key=cfg.gemini_api_key)

    if args.url:
        processar_por_url(client, cfg, args.url)
    elif args.radar is not None:
        processar_radar_virais(args.radar, args.limite)
    elif args.shopee:
        processar_shopee_api(client, cfg, args.shopee, args.limite)
    elif args.ia:
        processar_ia_achadinhos(client, cfg, args.ia, args.limite)
    else:
        menu_interativo(client, cfg)

    return 0


if __name__ == "__main__":
    sys.exit(main())
