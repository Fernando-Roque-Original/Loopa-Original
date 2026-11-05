"""CLI do Publicador Seguro & Guardião Anti-Shadowban.

Modos 100% oficiais (sem automação de navegador furtiva que causa shadowban):
    python publicar.py --status                # Mostra o status do Escudo Anti-Ban e aquecimento
    python publicar.py --studio                # Abre o vídeo + copia legenda + abre TikTok Studio
    python publicar.py --telegram              # Envia o vídeo pronto + legenda para o seu Telegram
    python publicar.py --api-inbox             # Envia para os Rascunhos do app via API Oficial TikTok
    python publicar.py --api-direto            # Publica direto via API Oficial TikTok (com is_aigc=True)
"""
from __future__ import annotations

import argparse
import sys
from pathlib import Path

from fabrica import config as cfgmod, publicador


def main() -> int:
    try:
        sys.stdout.reconfigure(encoding="utf-8")
    except Exception:
        pass

    ap = argparse.ArgumentParser(description="Publicador Seguro Anti-Shadowban")
    ap.add_argument("--status", action="store_true", help="Mostra status de aquecimento e limite do dia")
    ap.add_argument("--studio", action="store_true", help="Copia legenda, abre pasta e TikTok Studio Web")
    ap.add_argument("--whatsapp", "--zap", dest="whatsapp", action="store_true",
                    help="Envia o vídeo + legenda para o seu WhatsApp (API ou WhatsApp Direto + Link Wi-Fi)")
    ap.add_argument("--telegram", action="store_true", help="Envia o vídeo .mp4 pronto para o seu Telegram")
    ap.add_argument("--api-inbox", action="store_true", help="Envia para o Inbox/Rascunhos do TikTok via API Oficial")
    ap.add_argument("--api-direto", action="store_true", help="Publica direto via API Oficial do TikTok")
    ap.add_argument("--video", type=str, default="", help="Caminho para o video_final.mp4 (opcional: pega o mais recente não postado)")
    ap.add_argument("--forcar", action="store_true", help="Ignora o aviso de intervalo do Escudo Anti-Ban")
    args = ap.parse_args()

    cfg = cfgmod.carregar()
    escudo = publicador.status_escudo_antiban()

    print("=" * 65)
    print("  ESCUDO ANTI-BAN & GUARDIÃO DE CADÊNCIA (r/Tiktokhelp Rules)")
    print("=" * 65)
    print(f"  Idade da operação : Dia {escudo['dias_conta']} — {escudo['estagio']}")
    print(f"  Posts hoje        : {escudo['posts_hoje']}/{escudo['limite_dia']} permitidos")
    if escudo["horas_desde_ultimo"] is not None:
        print(f"  Último envio há   : {escudo['horas_desde_ultimo']}h (mínimo recomendado: 4.0h)")
    print(f"  Status de envio   : {'LIBERADO ✅' if escudo['pode_postar'] else 'AGUARDAR ⚠️  ' + escudo['motivo_bloqueio']}")
    print("=" * 65)

    if args.status:
        return 0

    videos = publicador.listar_videos_prontos()
    if not videos:
        print("\nNenhum vídeo pronto encontrado em saida/. Rode a fábrica primeiro!")
        return 1

    alvo = None
    if args.video:
        p = Path(args.video)
        if p.is_dir():
            p = p / "video_final.mp4"
        alvo = {"video_path": str(p), "legenda": (p.parent / "legenda.txt").read_text(encoding="utf-8") if (p.parent / "legenda.txt").exists() else ""}
    else:
        nao_postados = [v for v in videos if not v["postado"]]
        alvo = nao_postados[0] if nao_postados else videos[0]

    video_path = Path(alvo["video_path"])
    legenda = alvo["legenda"]
    print(f"\nVídeo selecionado : {video_path}")
    print(f"Legenda           : {legenda[:90]}...")

    if not escudo["pode_postar"] and not args.forcar:
        print(f"\n[PROTEÇÃO ANTI-BAN] {escudo['motivo_bloqueio']}")
        print("Para proteger sua conta contra shadowban (0 views), aguarde o intervalo ou use --forcar.")
        return 2

    if args.whatsapp:
        print("\nEnviando vídeo + legenda para o seu WhatsApp...")
        res = publicador.enviar_video_whatsapp(cfg, video_path, legenda)
        print(f"OK! Acesse pelo WhatsApp ou pelo link Wi-Fi no celular: {res.get('link_celular', 'Enviado via API')}")
    elif args.telegram:
        print("\nEnviando vídeo .mp4 + legenda para o seu Telegram...")
        publicador.enviar_video_telegram(cfg.telegram_token, cfg.telegram_chat_id, video_path, legenda)
        print("OK! Abra o Telegram no celular, baixe o vídeo e poste com áudio em alta no volume 1%.")
    elif args.api_inbox:
        print("\nEnviando vídeo para o Inbox/Rascunhos do app TikTok via API Oficial...")
        res = publicador.enviar_tiktok_api_oficial(cfg.tiktok_access_token, video_path, legenda, modo_rascunho=True)
        print(f"OK! Publish ID: {res['publish_id']}. Abra as notificações do sistema no app TikTok do celular.")
    elif args.api_direto:
        print("\nPublicando vídeo via API Oficial do TikTok (com is_aigc=True)...")
        res = publicador.enviar_tiktok_api_oficial(cfg.tiktok_access_token, video_path, legenda, modo_rascunho=False)
        print(f"OK! Publicado oficialmente. Publish ID: {res['publish_id']}.")
    else:
        print("\nAbrindo Assistente TikTok Studio (legenda copiada + pasta destacada)...")
        publicador.abrir_assistente_studio(video_path, legenda)
        print("OK! Arraste o arquivo destacado para a janela do seu navegador e dê Ctrl+V na legenda.")

    return 0


if __name__ == "__main__":
    sys.exit(main())
