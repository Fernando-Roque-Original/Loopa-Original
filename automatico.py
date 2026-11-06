"""Piloto Automático End-to-End da Fábrica de Afiliados.

Executa em um único comando sem intervenção manual:
1. Verifica se há produtos com status "novo" em produtos.csv.
   Se faltar produtos, minera itens bombando automaticamente (via Shopee API ou IA),
   baixa fotos de alta resolução e cadastra na planilha com gancho extraído pelo Gemini.
2. Dispara a produção de vídeos (modo API ou modo Flow).
3. Envia notificação consolidada via Telegram.

Uso:
    python automatico.py          # Piloto seguro local (zero créditos)
    python automatico.py --flow   # Piloto automático no modo Flow (Google AI Pro)
    python automatico.py --modo api  # Piloto API Veo (pode gerar custo)
    python automatico.py --teste  # Simula todo o fluxo sem custos
"""
from __future__ import annotations

import argparse
import os
import random
import subprocess
import sys
from datetime import datetime
from pathlib import Path

from fabrica import config as cfgmod, notificar, planilha
import minerar

RAIZ = cfgmod.RAIZ
PLANILHA = RAIZ / "produtos.csv"


def auto_abastecer_produtos(cfg, client, limite: int, teste: bool) -> int:
    """Verifica e minera novos produtos se a planilha estiver sem itens 'novo'."""
    linhas = planilha.ler(PLANILHA) if PLANILHA.exists() else []
    novos = [l for l in linhas if l["produto"] and l["status"].lower() in ("novo", "")]
    if len(novos) >= limite:
        print(f"[Automação] Planilha já possui {len(novos)} produto(s) com status 'novo'. Não precisa minerar.")
        return 0

    necessarios = limite - len(novos)
    nicho_escolhido = random.choice(cfg.nichos_mineracao)
    print(f"\n[Automação] Faltam {necessarios} produto(s). Minerando automaticamente nicho: '{nicho_escolhido}'...")

    if teste:
        print("[Automação - TESTE] Inserindo produto simulado na planilha...")
        minerar.adicionar_produto_na_planilha({
            "produto": f"Produto Automático Teste {random.randint(100, 999)}",
            "preco": "49,90",
            "dor": "perda de tempo e esforço na rotina diária",
            "detalhes": "design moderno e prático de alta durabilidade",
            "foto": "fotos/exemplo.jpg",
            "link_shopee": "https://shopee.com.br/produto-teste",
        })
        return 1

    # Modo Real: tenta via Shopee API se tiver chaves, senão vai via IA Gemini
    if cfg.shopee_app_id and cfg.shopee_secret:
        try:
            print("[Automação] Buscando produtos bombando na Shopee Afiliados (API)...")
            minerar.processar_shopee_api(client, cfg, nicho_escolhido, necessarios)
            return necessarios
        except Exception as e:
            print(f"[Automação] Falha ao minerar pela Shopee API: {e}. Tentando via IA...")

    # Fallback via IA Gemini
    if client:
        try:
            print(f"[Automação] Consultando IA sobre os produtos mais virais em '{nicho_escolhido}'...")
            minerar.processar_ia_achadinhos(client, cfg, nicho_escolhido, necessarios)
            return necessarios
        except Exception as e:
            print(f"[Automação] Falha ao minerar via IA: {e}")

    # Radar Virais Automático (Scrapling / TheDailyVirals / Bright Data / Apify)
    try:
        print(f"[Automação] Acionando Radar Virais (Scrapling / TheDailyVirals) para '{nicho_escolhido}'...")
        minerar.processar_radar_virais(nicho_escolhido, necessarios, cfg)
        return necessarios
    except Exception as e:
        print(f"[Automação] Falha no Radar Virais: {e}")

    return 0


def main() -> int:
    try:
        sys.stdout.reconfigure(encoding="utf-8")
    except Exception:
        pass

    ap = argparse.ArgumentParser(description="Piloto automático completo da Fábrica de Afiliados")
    ap.add_argument("--flow", action="store_true", help="Atalho para --modo flow: prepara prompts para o Google Flow")
    ap.add_argument("--zero-creditos", action="store_true", help="Atalho para --modo zero-creditos: gera vídeos completos no PC")
    ap.add_argument("--api", action="store_true", help="Atalho para --modo api: usa a API Veo")
    ap.add_argument(
        "--modo",
        choices=("zero-creditos", "flow", "api"),
        default=os.getenv("AUTOMACAO_MODO", "zero-creditos").strip().lower() or "zero-creditos",
        help="Modo principal da automação (padrão seguro: zero-creditos)",
    )
    ap.add_argument("--loop", action="store_true", help="Modo Fase 1: vídeos curtos de 8s em Loop Perfeito (0->1k seguidores)")
    ap.add_argument("--teste", action="store_true", help="Modo teste simulado (custo zero)")
    ap.add_argument("--limite", type=int, default=None, help="Limite de produtos a processar hoje")
    args = ap.parse_args()

    cfg = cfgmod.carregar()
    modo = args.modo
    if args.flow:
        modo = "flow"
    elif args.zero_creditos:
        modo = "zero-creditos"
    elif args.api:
        modo = "api"
    modo_label = {
        "flow": "FLOW (Google AI Pro)",
        "zero-creditos": "ZERO CRÉDITOS (PC + Voz Neural)",
        "api": "API VEO (pode gerar custo)",
    }[modo]
    print("=" * 65)
    print("   FÁBRICA DE AFILIADOS - PILOTO AUTOMÁTICO")
    print(f"   Data: {datetime.now().strftime('%d/%m/%Y %H:%M')}")
    print(f"   Modo: {modo_label}")
    print("=" * 65)

    client = None
    if not args.teste and cfg.gemini_api_key:
        from google import genai
        client = genai.Client(api_key=cfg.gemini_api_key)

    # 1. AUTO-MINERAÇÃO
    if cfg.auto_minerar:
        qtd_alvo = args.limite or cfg.quantidade_minerar
        auto_abastecer_produtos(cfg, client, qtd_alvo, args.teste)

    # 2. PRODUÇÃO DE VÍDEOS
    print("\n[Automação] Iniciando esteira de produção de vídeos...")
    cmd = [sys.executable, str(RAIZ / "fabrica.py"), "-y"]
    if modo == "flow":
        cmd.append("--flow")
    elif modo == "zero-creditos":
        cmd.append("--zero-creditos")
    if args.loop or cfg.modo_loop:
        cmd.append("--loop")
    if args.teste:
        cmd.append("--teste")
    if args.limite:
        cmd.extend(["--limite", str(args.limite)])

    res = subprocess.run(cmd, cwd=RAIZ)
    codigo = res.returncode

    # 3. NOTIFICAÇÃO WHATSAPP / TELEGRAM
    if not args.teste:
        msg = (
            f"🤖 *Piloto Automático Concluído!*\n"
            f"📅 {datetime.now().strftime('%d/%m/%Y %H:%M')}\n"
            f"Modo: {modo_label}\n"
            f"Confira os vídeos prontos na pasta `saida/` ou pelo Portal Celular Wi-Fi!"
        )
        notificar.whatsapp_aviso(cfg, msg)
        notificar.telegram(cfg.telegram_token, cfg.telegram_chat_id, msg)

    return codigo


if __name__ == "__main__":
    sys.exit(main())
