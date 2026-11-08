"""Publicador Seguro e Guardião Anti-Shadowban (100% Oficial, sem bots de evasão).

Baseado nas diretrizes oficiais do TikTok e boas práticas da comunidade (r/Tiktokhelp):
1. Guardião de Cadência (Warm-up): controla o limite diário e o intervalo mínimo entre posts.
2. API Oficial do TikTok (Content Posting API):
   - Modo Rascunho/Inbox (/v2/post/publish/inbox/video/init/): envia o vídeo para a caixa de entrada
     do app TikTok no celular para você colocar áudio em alta (volume 1%) e publicar nativamente.
   - Modo Direto (/v2/post/publish/video/init/): publica via API oficial já com is_aigc=True (rótulo IA).
3. Ponte Mobile Telegram (sendVideo): envia o arquivo .mp4 + legenda pronta para o seu celular.
4. Assistente TikTok Studio Desktop: copia a legenda para a área de transferência, destaca o arquivo
   no Explorer e abre o TikTok Studio no seu navegador padrão real (sem automação/webdriver).
"""
from __future__ import annotations

import json
import os
import subprocess
import urllib.parse
import webbrowser
from datetime import datetime
from pathlib import Path

import requests

from fabrica import config as cfgmod, verificador, whatsapp
from fabrica.texto_utils import limpar_emojis

HISTORICO_PATH = cfgmod.RAIZ / "saida" / "historico_publicacoes.json"


def ler_historico() -> dict:
    if not HISTORICO_PATH.exists():
        return {
            "data_inicio_conta": datetime.now().strftime("%Y-%m-%d"),
            "warmup_concluido": False,
            "posts": [],
        }
    try:
        return json.loads(HISTORICO_PATH.read_text(encoding="utf-8"))
    except Exception:
        return {
            "data_inicio_conta": datetime.now().strftime("%Y-%m-%d"),
            "warmup_concluido": False,
            "posts": [],
        }


def salvar_historico(dados: dict) -> None:
    HISTORICO_PATH.parent.mkdir(parents=True, exist_ok=True)
    HISTORICO_PATH.write_text(json.dumps(dados, ensure_ascii=False, indent=2), encoding="utf-8")


def status_escudo_antiban() -> dict:
    """Calcula a fase atual da conta, limite seguro do dia e se pode postar agora."""
    hist = ler_historico()
    try:
        inicio = datetime.strptime(hist.get("data_inicio_conta", ""), "%Y-%m-%d")
    except ValueError:
        inicio = datetime.now()
    dias_conta = max(1, (datetime.now() - inicio).days + 1)

    if dias_conta <= 3:
        limite_dia = 1
        estagio = "Fase 1 (Dias 1-3: Aquecimento Inicial - máx 1 post/dia)"
    elif dias_conta <= 7:
        limite_dia = 2
        estagio = "Fase 2 (Dias 4-7: Subida Gradual - máx 2 posts/dia)"
    else:
        limite_dia = 3
        estagio = "Fase 3 (Dia 8+: Ritmo de Cruzeiro - máx 3 posts/dia)"

    hoje_str = datetime.now().strftime("%Y-%m-%d")
    # A cadência protege a conta NOVA do TikTok. Postar o mesmo vídeo na Shopee
    # não consome o limite do TikTok (antes contava e bloqueava a 2ª plataforma).
    canais_reais = {"tiktok_api_inbox", "tiktok_api_direto", "confirmado_tiktok"}
    posts = [p for p in hist.get("posts", []) if p.get("canal") in canais_reais]
    posts_hoje = [p for p in posts if p.get("data", "").startswith(hoje_str)]

    ultimo_post_dt = None
    if posts:
        try:
            ultimo_post_dt = datetime.strptime(posts[-1]["data"], "%Y-%m-%d %H:%M")
        except Exception:
            ultimo_post_dt = None

    horas_desde_ultimo = (
        round((datetime.now() - ultimo_post_dt).total_seconds() / 3600, 1)
        if ultimo_post_dt
        else 999.0
    )
    intervalo_minimo_h = 4.0

    pode_postar = len(posts_hoje) < limite_dia and horas_desde_ultimo >= intervalo_minimo_h
    motivo_bloqueio = ""
    if len(posts_hoje) >= limite_dia:
        motivo_bloqueio = f"Limite seguro do dia atingido ({len(posts_hoje)}/{limite_dia} para {estagio})."
    elif horas_desde_ultimo < intervalo_minimo_h:
        faltam = round(intervalo_minimo_h - horas_desde_ultimo, 1)
        motivo_bloqueio = f"Intervalo anti-spam ativo: aguarde mais {faltam}h entre posts."

    return {
        "dias_conta": dias_conta,
        "estagio": estagio,
        "limite_dia": limite_dia,
        "posts_hoje": len(posts_hoje),
        "total_posts": len(posts),
        "horas_desde_ultimo": horas_desde_ultimo if ultimo_post_dt else None,
        "pode_postar": pode_postar,
        "motivo_bloqueio": motivo_bloqueio,
        "historico_recente": posts[-10:][::-1],
    }


def registrar_post(pasta_video: Path, canal: str, detalhe: str = "") -> None:
    hist = ler_historico()
    hist.setdefault("posts", []).append({
        "data": datetime.now().strftime("%Y-%m-%d %H:%M"),
        "video": pasta_video.name,
        "caminho": str(pasta_video),
        "canal": canal,
        "detalhe": detalhe,
    })
    salvar_historico(hist)


def enviar_video_whatsapp(cfg, video_path: Path, legenda: str) -> dict:
    """Envia o vídeo + legenda para o WhatsApp (via API em background ou WhatsApp Direto + Link Wi-Fi)."""
    if not video_path.exists():
        raise FileNotFoundError(f"Vídeo não encontrado: {video_path}")

    if cfg.pasta_sync_celular:
        whatsapp.sincronizar_pasta_celular(cfg.pasta_sync_celular, video_path, legenda)

    if cfg.whatsapp_api_url and cfg.whatsapp_numero:
        texto = (
            f"🎬 *VÍDEO PRONTO ({video_path.parent.name})*\n\n"
            f"📋 *Legenda para copiar:*\n{legenda}\n\n"
            f"💡 *Dica:* Adicione um áudio em alta no volume 1% e marque Conteúdo gerado por IA."
        )
        res = whatsapp.enviar_whatsapp_api(
            api_url=cfg.whatsapp_api_url,
            api_token=cfg.whatsapp_api_token,
            numero=cfg.whatsapp_numero,
            video_path=video_path,
            texto=texto,
            instancia=cfg.whatsapp_instancia,
        )
        registrar_post(video_path.parent, "whatsapp_api", f"Enviado via API para {cfg.whatsapp_numero}")
        return res

    res = whatsapp.abrir_whatsapp_direto(cfg.whatsapp_numero, video_path, legenda)
    registrar_post(video_path.parent, "whatsapp_direto", f"WhatsApp aberto + Link Wi-Fi {res['link_celular']}")
    return res


def enviar_video_telegram(token: str, chat_id: str, video_path: Path, legenda: str, instrucoes: str = "") -> dict:
    """Envia o arquivo .mp4 + legenda pronta direto para o Telegram no celular."""
    if not token or not chat_id:
        raise RuntimeError("Configure TELEGRAM_BOT_TOKEN e TELEGRAM_CHAT_ID no arquivo .env.")
    if not video_path.exists():
        raise FileNotFoundError(f"Vídeo não encontrado: {video_path}")

    caption = (
        f"🎬 *VÍDEO PRONTO PARA POSTAR*\n\n"
        f"📋 *Copie a legenda abaixo:*\n`{legenda}`\n\n"
        f"💡 *Dica Anti-Ban / Viral:*\n"
        f"1. Adicione um *áudio em alta* no volume 1%.\n"
        f"2. Ative a opção *Conteúdo gerado por IA*.\n"
        f"{instrucoes}"
    )[:1020]

    url = f"https://api.telegram.org/bot{token}/sendVideo"
    with open(video_path, "rb") as f:
        r = requests.post(
            url,
            data={"chat_id": chat_id, "caption": caption, "parse_mode": "Markdown"},
            files={"video": (video_path.name, f, "video/mp4")},
            timeout=120,
        )
    r.raise_for_status()
    registrar_post(video_path.parent, "telegram_mobile", "Enviado para o app Telegram")
    return r.json()


def enviar_tiktok_api_oficial(
    access_token: str,
    video_path: Path,
    legenda: str,
    modo_rascunho: bool = True,
) -> dict:
    """Envia o vídeo pela API Oficial do TikTok (Content Posting API).

    - modo_rascunho=True (Recomendado pelo r/Tiktokhelp): envia para o Inbox do app TikTok
      (/v2/post/publish/inbox/video/init/) para finalizar com som em alta no celular.
    - modo_rascunho=False: publica direto (/v2/post/publish/video/init/) com is_aigc=True.
    """
    if not access_token:
        raise RuntimeError("Configure TIKTOK_ACCESS_TOKEN (Content Posting API oficial) no .env.")
    if not video_path.exists():
        raise FileNotFoundError(f"Vídeo não encontrado: {video_path}")

    video_size = os.path.getsize(video_path)
    endpoint = (
        "https://open.tiktokapis.com/v2/post/publish/inbox/video/init/"
        if modo_rascunho
        else "https://open.tiktokapis.com/v2/post/publish/video/init/"
    )
    headers = {
        "Authorization": f"Bearer {access_token}",
        "Content-Type": "application/json; charset=UTF-8",
    }
    payload: dict = {
        "source_info": {
            "source": "FILE_UPLOAD",
            "video_size": video_size,
            "chunk_size": video_size,
            "total_chunk_count": 1,
        }
    }
    if not modo_rascunho:
        payload["post_info"] = {
            "title": legenda[:2200],
            "privacy_level": "PUBLIC_TO_EVERYONE",
            "disable_comment": False,
            "is_aigc": True,  # Rótulo oficial de conteúdo gerado por IA
        }

    init_resp = requests.post(endpoint, headers=headers, json=payload, timeout=30)
    init_data = init_resp.json()
    if init_resp.status_code != 200 or init_data.get("error", {}).get("code") != "ok":
        raise RuntimeError(f"TikTok API Init erro: {init_data}")

    upload_url = init_data["data"]["upload_url"]
    publish_id = init_data["data"]["publish_id"]

    put_headers = {
        "Content-Range": f"bytes 0-{video_size - 1}/{video_size}",
        "Content-Type": "video/mp4",
    }
    with open(video_path, "rb") as vf:
        up_resp = requests.put(upload_url, headers=put_headers, data=vf, timeout=180)
    if up_resp.status_code not in (200, 201):
        raise RuntimeError(f"TikTok Upload erro ({up_resp.status_code}): {up_resp.text[:300]}")

    canal = "tiktok_api_inbox" if modo_rascunho else "tiktok_api_direto"
    registrar_post(video_path.parent, canal, f"publish_id={publish_id}")
    return {"publish_id": publish_id, "modo": canal}


def abrir_assistente_studio(video_path: Path, legenda: str) -> dict:
    """Copia a legenda para a área de transferência, destaca o vídeo no Explorer e abre o TikTok Studio no PC."""
    if not video_path.exists():
        raise FileNotFoundError(f"Vídeo não encontrado: {video_path}")

    try:
        subprocess.run(["clip"], input=legenda.encode("utf-16le"), check=False)
    except Exception:
        pass

    url = "https://www.tiktok.com/tiktokstudio/upload"
    no_navegador_fabrica = False
    try:  # Navegador da Fábrica aberto (NAVEGADOR_FABRICA.bat)? usa ele: já está logado e com a extensão
        from fabrica import navegador
        if navegador.disponivel():
            navegador.main(["abrir", url])
            no_navegador_fabrica = True
    except Exception:  # noqa: BLE001 - cai no navegador padrão
        no_navegador_fabrica = False
    if not no_navegador_fabrica:
        try:
            subprocess.Popen(["explorer", f"/select,{str(video_path.resolve())}"])
        except Exception:
            pass
        webbrowser.open(url)
    st = ler_status_postagem_video(video_path.parent)
    st["tiktok"]["assistente_aberto"] = True
    salvar_status_postagem_video(video_path.parent, st)
    return {"ok": True, "video": str(video_path), "legenda_copiada": True, "plataforma": "TikTok Studio PC"}


def abrir_assistente_shopee_pc(video_path: Path, legenda: str, nome_produto: str = "") -> dict:
    """Postagem e Afiliação pelo PC (Shopee Afiliados Web + TikTok Shop Affiliate Center PC).

    Copia a legenda para o Ctrl+V, destaca o vídeo MP4 no Explorer e abre o portal Shopee Afiliados
    no navegador do PC para pegar o link com maior comissão e gerenciar os envios sem precisar do celular.
    """
    if not video_path.exists():
        raise FileNotFoundError(f"Vídeo não encontrado: {video_path}")

    try:
        subprocess.run(["clip"], input=legenda.encode("utf-16le"), check=False)
    except Exception:
        pass

    try:
        subprocess.Popen(["explorer", f"/select,{str(video_path.resolve())}"])
    except Exception:
        pass

    q = requests.utils.quote(nome_produto or video_path.parent.name.replace("-", " "))
    webbrowser.open(f"https://affiliate.shopee.com.br/offer/product_offer?keyword={q}")
    st = ler_status_postagem_video(video_path.parent)
    st["shopee"]["assistente_aberto"] = True
    salvar_status_postagem_video(video_path.parent, st)
    return {"ok": True, "video": str(video_path), "legenda_copiada": True, "plataforma": "Shopee Afiliados PC"}


def ler_status_postagem_video(pasta_video: Path) -> dict:
    """Lê o estado individual de postagem no TikTok e na Shopee para este vídeo."""
    padrao = {
        "tiktok": {
            "assistente_aberto": False,
            "postado": False,
            "verificado_online": False,
            "url_post": "",
            "autor": "",
            "titulo_online": "",
            "data": "",
            "metodo": "",
        },
        "shopee": {
            "assistente_aberto": False,
            "postado": False,
            "verificado_online": False,
            "url_post": "",
            "titulo_online": "",
            "data": "",
            "metodo": "",
        },
    }
    arq = pasta_video / "status_postagem.json"
    if not arq.exists():
        return padrao
    try:
        lido = json.loads(arq.read_text(encoding="utf-8"))
        for plat in ("tiktok", "shopee"):
            if isinstance(lido.get(plat), dict):
                padrao[plat].update(lido[plat])
        return padrao
    except Exception:
        return padrao


def salvar_status_postagem_video(pasta_video: Path, dados: dict) -> None:
    arq = pasta_video / "status_postagem.json"
    arq.parent.mkdir(parents=True, exist_ok=True)
    arq.write_text(json.dumps(dados, ensure_ascii=False, indent=2), encoding="utf-8")


def verificar_e_confirmar_postagem(
    video_path: Path,
    plataforma: str,
    postado: bool = True,
    url_post: str = "",
) -> dict:
    """Confirma e/ou verifica online (via oEmbed TikTok ou HTTP/Scrapling Shopee) se o vídeo foi postado."""
    pasta = video_path.parent if video_path.is_file() else video_path
    plat = "shopee" if "shopee" in plataforma.lower() else "tiktok"
    st = ler_status_postagem_video(pasta)
    url_limpa = (url_post or "").strip()
    agora = datetime.now().strftime("%Y-%m-%d %H:%M")

    if url_limpa:
        if plat == "tiktok":
            # Verificação real pela API pública oficial oEmbed do TikTok + resolução de redirect
            try:
                resp_head = requests.get(
                    url_limpa,
                    headers={"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"},
                    timeout=10,
                    allow_redirects=True,
                )
                url_resolvida = resp_head.url or url_limpa
                oembed_url = f"https://www.tiktok.com/oembed?url={requests.utils.quote(url_resolvida)}"
                ro = requests.get(oembed_url, timeout=10)
                if ro.status_code == 200:
                    jd = ro.json()
                    autor = jd.get("author_unique_id") or jd.get("author_name") or ""
                    titulo = jd.get("title") or ""
                    st["tiktok"].update({
                        "postado": True,
                        "verificado_online": True,
                        "url_post": url_resolvida,
                        "autor": f"@{autor}" if autor and not autor.startswith("@") else autor,
                        "titulo_online": titulo[:120],
                        "data": agora,
                        "metodo": "Verificado Online (TikTok oEmbed Oficial)",
                    })
                elif resp_head.status_code == 200 and "tiktok.com" in url_resolvida:
                    st["tiktok"].update({
                        "postado": True,
                        "verificado_online": True,
                        "url_post": url_resolvida,
                        "data": agora,
                        "metodo": "Verificado Online (HTTP 200 TikTok)",
                    })
                else:
                    raise RuntimeError(f"O link TikTok retornou status {ro.status_code}. Confira se o vídeo está público.")
            except Exception as e:
                raise RuntimeError(f"Não foi possível verificar o link do TikTok online: {e}")
        else:
            # Verificação Shopee Vídeo / Produto Afiliado
            try:
                rs = requests.get(
                    url_limpa,
                    headers={"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"},
                    timeout=10,
                    allow_redirects=True,
                )
                host = (urllib.parse.urlparse(rs.url or url_limpa).hostname or "").lower()
                host_valido = host == "shopee.com.br" or host.endswith(".shopee.com.br") or host == "shopee.com"
                if rs.status_code < 400 and host_valido:
                    st["shopee"].update({
                        "postado": True,
                        "verificado_online": True,
                        "url_post": rs.url or url_limpa,
                        "data": agora,
                        "metodo": f"Verificado Online (Shopee HTTP {rs.status_code})",
                    })
                else:
                    raise RuntimeError(f"Link Shopee retornou erro {rs.status_code}.")
            except Exception as e:
                raise RuntimeError(f"Não foi possível verificar o link da Shopee: {e}")
    else:
        st[plat]["postado"] = bool(postado)
        st[plat]["data"] = agora if postado else ""
        st[plat]["metodo"] = "Confirmado na Central" if postado else ""
        if not postado:
            st[plat]["verificado_online"] = False

    ja_registrado = ler_status_postagem_video(pasta)[plat].get("postado")
    salvar_status_postagem_video(pasta, st)
    if st[plat]["postado"] and not ja_registrado:  # não duplica o histórico ao reconfirmar
        registrar_post(pasta, f"confirmado_{plat}", st[plat].get("metodo") or "Confirmado")
    return st


def listar_videos_prontos() -> list[dict]:
    """Varre a pasta saida/ em busca de todos os video_final.mp4 já renderizados."""
    from fabrica import edicao
    saida = cfgmod.RAIZ / "saida"
    if not saida.exists():
        return []

    encontrados = []
    for mp4 in sorted(saida.rglob("video_final.mp4"), key=lambda p: p.stat().st_mtime, reverse=True):
        pasta = mp4.parent
        if any(part.startswith(".") or "lixeira" in part.lower() for part in pasta.parts):
            continue
        legenda = ""
        if (pasta / "legenda.txt").exists():
            legenda = (pasta / "legenda.txt").read_text(encoding="utf-8").strip()
        roteiro_dados = {}
        if (pasta / "roteiro.json").exists():
            try:
                roteiro_dados = json.loads((pasta / "roteiro.json").read_text(encoding="utf-8"))
            except Exception:
                pass
        if not legenda and roteiro_dados.get("legenda"):
            tags = " ".join(roteiro_dados.get("hashtags", []))
            legenda = f"{roteiro_dados['legenda']}\n\n{tags}".strip()
            try:
                (pasta / "legenda.txt").write_text(legenda, encoding="utf-8")
            except Exception:
                pass
        fid_arq = pasta / "fidelidade.json"
        if fid_arq.exists():
            try:
                fidelidade = json.loads(fid_arq.read_text(encoding="utf-8"))
            except Exception:
                fidelidade = verificador.verificar_fidelidade_video(mp4, None)
        else:
            fidelidade = verificador.verificar_fidelidade_video(mp4, None)

        duracao_s = 8.0
        try:
            duracao_s, _ = edicao.info(mp4)
            duracao_s = round(duracao_s, 1)
        except Exception:
            pass

        status_plat = ler_status_postagem_video(pasta)
        p_tk = bool(status_plat["tiktok"]["postado"])
        p_sh = bool(status_plat["shopee"]["postado"])
        produto_dados = {}
        produto_arq = pasta / "produto.json"
        if produto_arq.exists():
            try:
                produto_dados = json.loads(produto_arq.read_text(encoding="utf-8"))
            except Exception:
                produto_dados = {}
        link_afiliado = str(produto_dados.get("link_afiliado") or produto_dados.get("link_shopee") or "")

        capa_png = pasta / "capa_9x16.png"
        capa_thumb = pasta / "capa_thumb.jpg"
        if not capa_png.exists():
            fotos_prod = list(pasta.glob("foto_produto.*"))
            if fotos_prod:
                try:
                    from fabrica import capas
                    p_nome = roteiro_dados.get("produto", pasta.name.replace("-", " ").title())
                    p_gancho = roteiro_dados.get("gancho_tela", p_nome)
                    capas.gerar_capa_9x16(
                        foto_produto_path=fotos_prod[0],
                        caminho_saida_png=capa_png,
                        gancho=p_gancho,
                        nome_produto=p_nome,
                        preco="39,90",
                        estilo_id="curiosidade",
                    )
                except Exception:
                    pass

        tem_capa = capa_png.exists()
        capa_rel = str(capa_png.relative_to(cfgmod.RAIZ)).replace("\\", "/") if tem_capa else ""
        thumb_rel = str(capa_thumb.relative_to(cfgmod.RAIZ)).replace("\\", "/") if capa_thumb.exists() else capa_rel

        encontrados.append({
            "id": pasta.name,
            "pasta": str(pasta),
            "video_path": str(mp4),
            "video_rel": str(mp4.relative_to(cfgmod.RAIZ)).replace("\\", "/"),
            "tem_capa": tem_capa,
            "capa_rel": capa_rel,
            "thumb_rel": thumb_rel,
            "data_criacao": datetime.fromtimestamp(mp4.stat().st_mtime).strftime("%Y-%m-%d %H:%M"),
            "tamanho_mb": round(mp4.stat().st_size / (1024 * 1024), 2),
            "duracao_s": duracao_s,
            "gancho": limpar_emojis(roteiro_dados.get("gancho_tela", "")),
            "cta": limpar_emojis(roteiro_dados.get("cta_tela", "")),
            "legenda": legenda,
            "link_afiliado": link_afiliado,
            "link_afiliado_configurado": bool(link_afiliado and "search?keyword=" not in link_afiliado),
            "fidelidade": fidelidade,
            "status_plataformas": status_plat,
            "postado_tiktok": p_tk,
            "postado_shopee": p_sh,
            "postado_ambos": p_tk and p_sh,
            "postado": p_tk or p_sh,
        })
    return encontrados
