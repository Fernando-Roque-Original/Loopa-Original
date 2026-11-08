"""FabricaAfiliados - linha de produção de vídeos de afiliado.

MODO GRÁTIS (Google Flow / assinatura Google AI Pro):
    python fabrica.py --flow       # Gemini (grátis) cria roteiro + PROMPTS_FLOW.txt para cada vídeo
    (você gera os clipes no Flow e salva na pasta COLOQUE_OS_CLIPES_AQUI)
    python fabrica.py --montar     # junta os clipes, coloca textos, legenda e link

MODO API (pago, 100% automático com Veo):
    python fabrica.py              # processa produtos "novo" (pede confirmação de custo)
    python fabrica.py -y           # sem confirmação (para agendamento)

Outros:
    --teste        roda sem APIs (vídeos coloridos falsos) para testar
    --variacoes N  vídeos com ganchos diferentes por produto
    --limite N     máx. de produtos nesta execução
"""
from __future__ import annotations

import argparse
import json
import mimetypes
import re
import sys
import traceback
import unicodedata
from datetime import datetime
from pathlib import Path

import requests

from fabrica import config as cfgmod
from fabrica import edicao, editor_video, notificar, planilha, roteiro, shopee, video, whatsapp

RAIZ = cfgmod.RAIZ
PLANILHA = RAIZ / "produtos.csv"
SAIDA = RAIZ / "saida"
SAIDA_FLOW = SAIDA / "flow"
PASTA_CLIPES = "COLOQUE_OS_CLIPES_AQUI"
EXT_VIDEO = {".mp4", ".mov", ".webm", ".mkv"}


# ----------------------------------------------------------------- utilidades
def slug(txt: str) -> str:
    txt = unicodedata.normalize("NFKD", txt).encode("ascii", "ignore").decode()
    return re.sub(r"[^a-zA-Z0-9]+", "-", txt).strip("-").lower()[:40] or "produto"


def carregar_imagem(ref: str) -> tuple[bytes, str] | None:
    if not ref:
        return None
    if ref.lower().startswith(("http://", "https://")):
        r = requests.get(ref, timeout=30)
        r.raise_for_status()
        mime = r.headers.get("content-type", "image/jpeg").split(";")[0]
        return r.content, mime
    caminho = Path(ref)
    if not caminho.is_absolute():
        caminho = RAIZ / caminho
    if not caminho.exists():
        print(f"   [aviso] Foto não encontrada: {caminho} (vídeo fica menos fiel ao produto!)")
        return None
    mime = mimetypes.guess_type(caminho.name)[0] or "image/jpeg"
    return caminho.read_bytes(), mime


def link_e_proprio(produto: dict, link: str) -> bool:
    """O link é do usuário quando ele mesmo colou (marcado como próprio), quando é um
    link curto/utm de afiliado Shopee, ou quando foi gerado pela Open API dele."""
    from fabrica.jornada import eh_link_afiliado
    if not link:
        return False
    if str(produto.get("link_afiliado_proprio", "")).lower() in {"1", "true", "sim", "yes"} and link == str(produto.get("link_afiliado") or "").strip():
        return True
    return eh_link_afiliado(link)


def link_afiliado(cfg, produto: dict, teste: bool) -> str:
    from fabrica.jornada import eh_link_afiliado
    salvo = str(produto.get("link_afiliado") or "").strip()
    if salvo and (str(produto.get("link_afiliado_proprio", "")).lower() in {"1", "true", "sim", "yes"} or eh_link_afiliado(salvo)):
        return salvo
    original = str(produto.get("link_shopee") or "").strip()
    if not original or teste:
        return ""
    if not (cfg.shopee_app_id and cfg.shopee_secret):
        print(f"   [aviso] Link afiliado seu não gerado para '{produto.get('produto', '')}': configure a Open API da Shopee.")
        return ""
    try:
        return shopee.gerar_link(cfg.shopee_app_id, cfg.shopee_secret, original,
                                 ["fabrica", slug(produto["produto"]).replace("-", "")])
    except Exception as e:  # noqa: BLE001
        print(f"   [aviso] Não consegui gerar link Shopee: {e}")
        return ""


def obter_roteiro(pasta: Path, client, cfg, produto: dict, variacao: int, ganchos: list[str],
                  imagem, teste: bool) -> roteiro.Roteiro:
    """Gera o roteiro com IA (9Router / OpenAI / Gemini), ou gerador local sem IA."""
    arq = pasta / "roteiro.json"
    if arq.exists():
        r = roteiro.Roteiro.model_validate_json(arq.read_text(encoding="utf-8"))
        print("   roteiro: reaproveitado")
    else:
        modo_str = "Loop Perfeito (0->1k seguidores)" if cfg.modo_loop else "Venda Direta"
        n = cfg.clipes_por_video
        if teste:
            print(f"   roteiro: gerando prompts Veo 3.1 locais [{modo_str}]...")
            r = roteiro.gerar_teste(produto, n, variacao, modo_loop=cfg.modo_loop)
        else:
            print(f"   roteiro: gerando com IA [{modo_str}]...")
            r = roteiro.gerar(client, cfg.modelo_texto, produto, n, cfg.voz, ganchos, imagem, modo_loop=cfg.modo_loop)
        arq.write_text(r.model_dump_json(indent=2), encoding="utf-8")
    print(f"   gancho: {r.gancho_tela}")
    ganchos.append(r.gancho_tela)
    return r


def escrever_arquivos_post(pasta: Path, produto: dict, r: roteiro.Roteiro, link: str) -> None:
    tags = " ".join(r.hashtags) if r.hashtags else ""
    legenda = f"{r.legenda} {tags}".strip()
    if len(legenda) >= 150:
        legenda = legenda[:145].rsplit(" ", 1)[0].rstrip(" ,;.-")
    (pasta / "legenda.txt").write_text(legenda, encoding="utf-8")
    id_tt = produto.get("id_tiktok_shop", "")
    checklist = f"""COMO POSTAR ESTE VÍDEO
=====================
Produto: {produto['produto']}  |  R$ {produto['preco']}

>> TIKTOK (celular ou TikTok Studio no PC para agendar)
1. + > Carregar > escolha video_final.mp4
2. Cole a legenda de legenda.txt
3. "Adicionar link" > Produto > busque: {produto['produto']}
   {('ID TikTok Shop: ' + id_tt) if id_tt else '(coloque o ID na planilha para achar mais rápido)'}
4. Mais opções > ATIVE "Conteúdo gerado por IA"  (obrigatório)
5. Publicar ou Agendar

>> SHOPEE VÍDEO
1. App Shopee > Eu > Shopee Vídeo > Criar > envie video_final.mp4
2. Cole a legenda e marque o produto (Adicionar produto)
3. Link de afiliado: {link or '-'}

>> OUTRAS REDES (WhatsApp / Instagram / Telegram)
Use o link: {link or '-'}
"""
    (pasta / "POSTAR.txt").write_text(checklist, encoding="utf-8")


def finalizar(pasta: Path, cfg, produto: dict, r: roteiro.Roteiro, link: str,
              clipes_brutos: list[Path], dublar: bool = False) -> Path:
    """Normaliza os clipes, junta, queima textos + legendas .ASS e escreve legenda/POSTAR."""
    escrever_arquivos_post(pasta, produto, r, link)
    w, h = cfg.largura_altura
    normalizados: list[str] = []
    falas = [c.fala for c in r.cenas]
    cortes: list[Path] = []
    # Estúdio de edição: se existe um plano (linha do tempo), ele manda na montagem.
    plano = editor_video.ler_edicao(pasta).get("timeline")
    pedacos = editor_video.preparar_timeline(pasta, [Path(c) for c in clipes_brutos]) if plano else None
    if pedacos:
        print(f"   [estúdio] montando pela linha do tempo: {len(pedacos)} clipe(s)")
        falas_seg: list[str] = []
        for i, p_ in enumerate(pedacos, start=1):
            norm = f"norm_{i}.mp4"
            fala_cena = falas[p_["cena"] - 1] if p_["cena"] - 1 < len(falas) else ""
            mudo = p_["audio"] == "mudo"
            # a fala (voz narrada e legenda) entra só no 1º pedaço de cada cena
            fala_seg = "" if mudo or not p_["primeiro_da_cena"] else fala_cena
            dublar_seg = {"narrado": True, "original": False}.get(p_["audio"], dublar)
            if dublar_seg and not fala_seg:
                dublar_seg = False
            edicao.normalizar(p_["arquivo"], pasta / norm, w, h, fala_fallback=fala_seg, forcar_dublagem=dublar_seg, silenciar=mudo)
            normalizados.append(norm)
            falas_seg.append(fala_seg)
            cortes.append(p_["arquivo"])
        falas = falas_seg
        clipes_brutos = []  # já processados acima
        if plano.get("gancho"):
            r.gancho_tela = plano["gancho"]
        if plano.get("cta"):
            r.cta_tela = plano["cta"]
    for i, bruto in enumerate(clipes_brutos, start=1):
        norm = f"norm_{i}.mp4"
        fala_cena = falas[i - 1] if i - 1 < len(falas) else ""
        # Editor de vídeo (edicao.json): corte e som escolhidos para esta cena.
        clipe, audio_cena = editor_video.preparar_clipe(Path(bruto), i, pasta)
        if clipe != Path(bruto):
            cortes.append(clipe)
            print(f"   [editor] cena {i}: corte aplicado ({editor_video.duracao(clipe)}s)")
        dublar_cena = {"narrado": True, "original": False}.get(audio_cena, dublar)
        mudo = audio_cena == "mudo"
        if mudo and i - 1 < len(falas):
            falas[i - 1] = ""  # sem fala nesta cena: sem legenda dela também
        edicao.normalizar(clipe, pasta / norm, w, h, fala_fallback=fala_cena, forcar_dublagem=dublar_cena, silenciar=mudo)
        normalizados.append(norm)
    for c in cortes:
        c.unlink(missing_ok=True)
    # Vídeo novo: o backup do corte rápido do final antigo não vale mais.
    (pasta / editor_video.ORIGINAL).unlink(missing_ok=True)
    print(f"   editando: juntando {len(normalizados)} clipe(s) + legendas dinâmicas .ASS + textos...")
    extras_montagem = {}
    if pedacos and plano:
        musica = plano.get("musica") or {}
        if musica.get("id"):
            extras_montagem["trilha_id"] = musica["id"]
            extras_montagem["volume_trilha"] = float(musica.get("volume", 0.08))
        extras_montagem["modo_legenda"] = plano.get("legenda") or None
    final = edicao.montar(pasta, normalizados, r.gancho_tela, r.cta_tela, cfg.rotulo_ia_na_tela,
                          cfg.fonte, w, h, falas=falas, **extras_montagem)
    for nome in normalizados + ["txt_gancho.txt", "txt_cta.txt", "txt_ia.txt", "fonte.ttf", "legendas.ass"]:
        try:
            (pasta / nome).unlink(missing_ok=True)
        except OSError:
            pass
    if cfg.pasta_sync_celular:
        try:
            legenda_sync = (pasta / "legenda.txt").read_text(encoding="utf-8") if (pasta / "legenda.txt").exists() else ""
            dest = whatsapp.sincronizar_pasta_celular(cfg.pasta_sync_celular, final, legenda_sync)
            print(f"   SYNC CELULAR: copiado para {dest}")
        except Exception as e:  # noqa: BLE001
            print(f"   [aviso] Falha ao sincronizar pasta celular: {e}")
    print(f"   PRONTO: {final}")
    return final


# -------------------------------------------- modo ZERO CRÉDITOS (Edge-TTS + Ken Burns)
def variacao_zero_creditos(client, cfg, produto: dict, variacao: int, ganchos: list[str],
                           imagem, teste: bool, link: str) -> Path:
    pasta = SAIDA / datetime.now().strftime("%Y-%m-%d") / f"{slug(produto['produto'])}-v{variacao}"
    pasta.mkdir(parents=True, exist_ok=True)
    w, h = cfg.largura_altura
    r = obter_roteiro(pasta, client, cfg, produto, variacao, ganchos, imagem, teste)

    brutos: list[Path] = []
    for i, cena in enumerate(r.cenas, start=1):
        bruto = pasta / f"clipe_{i}.mp4"
        if bruto.exists() and bruto.stat().st_size > 0:
            print(f"   clipe {i}/{len(r.cenas)}: reaproveitado")
        else:
            print(f"   clipe {i}/{len(r.cenas)}: gerando vídeo narrado no PC (Ken Burns + Voz Neural PT-BR)...")
            edicao.clipe_foto_narrado(bruto, imagem, cena.fala, i, w, h)
        brutos.append(bruto)

    finalizar(pasta, cfg, produto, r, link, brutos)
    return pasta


# ------------------------------------------------------------ modo API (Veo)
def variacao_api(client, cfg, produto: dict, variacao: int, ganchos: list[str],
                 imagem, teste: bool, link: str) -> Path:
    pasta = SAIDA / datetime.now().strftime("%Y-%m-%d") / f"{slug(produto['produto'])}-v{variacao}"
    pasta.mkdir(parents=True, exist_ok=True)
    w, h = cfg.largura_altura
    r = obter_roteiro(pasta, client, cfg, produto, variacao, ganchos, imagem, teste)

    brutos: list[Path] = []
    for i, cena in enumerate(r.cenas, start=1):
        bruto = pasta / f"clipe_{i}.mp4"
        if bruto.exists() and bruto.stat().st_size > 0:
            print(f"   clipe {i}/{len(r.cenas)}: reaproveitado")
        else:
            print(f"   clipe {i}/{len(r.cenas)}: gerando com Veo (1-3 min)...")
            if teste:
                edicao.clipe_teste(bruto, i, w, h)
            else:
                video.gerar_clipe(client, cfg.modelo_video, cfg.resolucao, cena.prompt_veo, imagem, bruto)
        brutos.append(bruto)

    finalizar(pasta, cfg, produto, r, link, brutos)
    return pasta


# ------------------------------------------------------- modo FLOW (grátis)
INSTRUCOES_FLOW = """COMO GERAR OS CLIPES DE GRAÇA (assinatura Google AI Pro)
=========================================================
Produto: {produto}
Gancho deste vídeo: {gancho}

OPÇÃO A - GOOGLE FLOW  (https://labs.google/flow)
 1. Novo projeto.
 2. Escolha o modo que usa IMAGEM como referência ("Frames to Video" / "Ingredients to Video")
    e envie o arquivo  foto_produto{ext}  desta pasta. Aguarde a miniatura/chip da imagem aparecer
    dentro do Flow antes de colar o prompt. (Isso mantém o produto fiel e evita um prompt sem referência.)
 3. Configurações: proporção 9:16 (vertical/retrato) | modelo Veo 3.1 Fast (ou Lite para
    economizar créditos) | 1 resultado por prompt.
 4. Cole o prompt da CENA 1 somente depois que a imagem estiver visível no projeto, gere e confira se o produto ficou igual à foto.
    Ficou bom? Baixe (Download) e salve dentro da pasta  {pasta_clipes}
 5. Repita para as próximas cenas, BAIXANDO NA ORDEM (cena 1, depois 2...).
    Dica: renomeie para 1.mp4, 2.mp4... para garantir a ordem.
 6. Quando todas as cenas estiverem na pasta, rode ./rodar.sh --montar

OPÇÃO B - APP GEMINI (gemini.google.com > Vídeo)
 Envie a foto, cole o prompt da cena e baixe o vídeo para a mesma pasta.
 (Bom para usar a cota diária extra além dos créditos do Flow.)

Custo aproximado no Flow: ~20 créditos por cena no Fast / ~10 no Lite
(AI Pro = 1.000 créditos/mês).
{cenas}
"""


def variacao_flow(client, cfg, produto: dict, variacao: int, ganchos: list[str],
                  imagem, teste: bool, link: str) -> Path:
    pasta = SAIDA_FLOW / f"{slug(produto['produto'])}-v{variacao}"
    pasta.mkdir(parents=True, exist_ok=True)
    (pasta / PASTA_CLIPES).mkdir(exist_ok=True)
    r = obter_roteiro(pasta, client, cfg, produto, variacao, ganchos, imagem, teste)

    ext = ""
    if imagem:
        ext = mimetypes.guess_extension(imagem[1]) or ".jpg"
        ext = ".jpg" if ext in (".jpe", ".jpeg") else ext
        (pasta / f"foto_produto{ext}").write_bytes(imagem[0])

    cenas_txt = ""
    for i, cena in enumerate(r.cenas, start=1):
        cenas_txt += (f"\n{'=' * 70}\nCENA {i} de {len(r.cenas)}  (8 segundos)\n"
                      f"Fala: \"{cena.fala}\"\n{'-' * 70}\nPROMPT (copie tudo abaixo):\n\n{cena.prompt_veo}\n")
    (pasta / "PROMPTS_FLOW.txt").write_text(
        INSTRUCOES_FLOW.format(produto=produto["produto"], gancho=r.gancho_tela,
                               ext=ext or " (sem foto! coloque uma na planilha)",
                               pasta_clipes=PASTA_CLIPES, cenas=cenas_txt),
        encoding="utf-8",
    )
    # dados para o --montar funcionar depois, sem planilha nem API
    dados = {k: produto.get(k, "") for k in planilha.COLUNAS}
    dados["link_afiliado"] = link
    dados["link_afiliado_proprio"] = "true" if (link_e_proprio(produto, link) or (link and cfg.shopee_app_id and cfg.shopee_secret)) else "false"
    (pasta / "produto.json").write_text(json.dumps(dados, ensure_ascii=False, indent=2), encoding="utf-8")

    if teste:  # simula o usuário baixando os clipes do Flow
        w, h = cfg.largura_altura
        for i in range(1, len(r.cenas) + 1):
            edicao.clipe_teste(pasta / PASTA_CLIPES / f"{i}.mp4", i, w, h)

    print(f"   prompts prontos: {pasta / 'PROMPTS_FLOW.txt'}")
    return pasta


def ordenar_clipes(arquivos: list[Path]) -> list[Path]:
    """Se todos começam com número (1.mp4, 2.mp4...), ordena pelo número; senão, pela hora do download."""
    def numero(p: Path):
        m = re.match(r"\s*(\d+)", p.stem)
        return int(m.group(1)) if m else None
    if arquivos and all(numero(p) is not None for p in arquivos):
        return sorted(arquivos, key=numero)
    return sorted(arquivos, key=lambda p: p.stat().st_mtime)


def montar_flow(cfg, linhas: list[dict], dublar: bool = False, projeto_id: str | None = None,
                forcar: bool = False) -> tuple[list[str], list[str], list[str]]:
    prontos, pendentes, erros = [], [], []
    if not SAIDA_FLOW.exists():
        return prontos, pendentes, erros
    for pasta in sorted(p for p in SAIDA_FLOW.iterdir() if p.is_dir()):
        if projeto_id and pasta.name != projeto_id:
            continue
        if not (pasta / "roteiro.json").exists():
            continue
        vf = pasta / "video_final.mp4"
        clipes_existentes = [p for p in (pasta / PASTA_CLIPES).glob("*") if p.suffix.lower() in EXT_VIDEO]
        if vf.exists() and clipes_existentes and not forcar:
            mais_novo_clipe = max(p.stat().st_mtime for p in clipes_existentes)
            if vf.stat().st_mtime > mais_novo_clipe:
                continue
        clipes = ordenar_clipes([p for p in (pasta / PASTA_CLIPES).glob("*")
                                 if p.suffix.lower() in EXT_VIDEO])
        r = roteiro.Roteiro.model_validate_json((pasta / "roteiro.json").read_text(encoding="utf-8"))
        if not clipes:
            pendentes.append(f"{pasta.name} (0/{len(r.cenas)} clipes)")
            continue
        if len(clipes) < len(r.cenas):
            print(f"[aviso] {pasta.name}: {len(clipes)}/{len(r.cenas)} clipes - montando só com o que tem.")
        print(f"\n=== Montando {pasta.name} {'[Dublando com VoiceStudio/TTS]' if dublar else '[Áudio Nativo do Flow]'} ===")
        try:
            produto = json.loads((pasta / "produto.json").read_text(encoding="utf-8"))
            finalizar(pasta, cfg, produto, r, produto.get("link_afiliado", ""), clipes, dublar=dublar)
            prontos.append(pasta.name)
        except Exception as e:  # noqa: BLE001
            traceback.print_exc()
            erros.append(f"{pasta.name}: {str(e)[:120]}")

    # Atualiza a planilha: produto vira "pronto" quando todas as suas pastas têm vídeo final
    for linha in linhas:
        if linha["status"].lower() != "aguardando_flow":
            continue
        pastas = list(SAIDA_FLOW.glob(f"{slug(linha['produto'])}-v*"))
        if pastas and all((p / "video_final.mp4").exists() for p in pastas):
            linha.update(status="pronto", data=datetime.now().strftime("%Y-%m-%d %H:%M"), obs="")
    return prontos, pendentes, erros


# ---------------------------------------------------------------------- main
def main() -> int:
    try:
        sys.stdout.reconfigure(encoding="utf-8")
    except Exception:  # noqa: BLE001
        pass

    ap = argparse.ArgumentParser(description="Fábrica de vídeos de afiliado")
    modo = ap.add_mutually_exclusive_group()
    modo.add_argument("--flow", action="store_true",
                      help="GRÁTIS: gera roteiro + prompts para você criar os clipes no Google Flow")
    modo.add_argument("--montar", action="store_true",
                      help="monta os vídeos com os clipes baixados do Flow")
    modo.add_argument("--zero-creditos", action="store_true",
                      help="100%% GRÁTIS E AUTOMÁTICO NO PC: transforma a foto em vídeo com Zoom + Voz Neural PT-BR + Legendas Karaoke (0 créditos Flow)")
    ap.add_argument("--teste", action="store_true", help="não usa APIs (vídeos falsos) - para testar")
    ap.add_argument("--loop", action="store_true",
                    help="Fase 0->1.000 seguidores: cria vídeo curto de 8s em Loop Perfeito focado em seguir/comentar")
    ap.add_argument("--dublar", action="store_true",
                    help="No --montar: substitui o áudio do clipe pela voz do VoiceStudio Local (debpalash/voicestudio) ou Gemini Native TTS")
    ap.add_argument("--projeto-flow", default="", help="No --montar: limita a montagem ao projeto Flow informado")
    ap.add_argument("--remontar", action="store_true", help="No --montar: monta de novo mesmo se o vídeo final já existir (ex.: trocar o áudio)")
    ap.add_argument("-y", "--sim", action="store_true", help="não pede confirmação de custo")
    ap.add_argument("--limite", type=int, default=None, help="máx. de produtos nesta execução")
    ap.add_argument("--variacoes", type=int, default=1, help="vídeos (ganchos diferentes) por produto")
    ap.add_argument("--refazer-erros", action="store_true", help="tenta de novo produtos com status 'erro'")
    ap.add_argument("--produto", default="",
                    help="processa SOMENTE este produto (nome ou id/slug), qualquer que seja o status")
    ap.add_argument("--nova-variacao", action="store_true",
                    help="com --produto: cria uma variação nova mesmo se já existir pacote")
    args = ap.parse_args()

    cfg = cfgmod.carregar()
    if args.loop:
        cfg.modo_loop = True
        cfg.clipes_por_video = 1
    edicao.checar_ffmpeg()
    if not PLANILHA.exists():
        print(f"Planilha não encontrada: {PLANILHA}")
        return 1
    linhas = planilha.ler(PLANILHA)

    # ---- montar (sem API)
    if args.montar:
        prontos, pendentes, erros = montar_flow(cfg, linhas, dublar=args.dublar, projeto_id=args.projeto_flow.strip() or None,
                                                  forcar=args.remontar)
        planilha.salvar(PLANILHA, linhas)
        print(f"\nMontados: {len(prontos)} | Aguardando clipes: {len(pendentes)} | Erros: {len(erros)}")
        for p in pendentes:
            print(f"  aguardando: {p}")
        for e in erros:
            print(f"  ERRO: {e}")
        if prontos:
            print(f"Vídeos em: {SAIDA_FLOW}  (abra o POSTAR.txt de cada pasta)")
        return 0 if not erros else 2

    # ---- fila de produtos
    status_ok = {"novo", ""} | ({"erro"} if args.refazer_erros else set())
    fila = [l for l in linhas if l["produto"] and l["status"].lower() in status_ok]
    if args.produto.strip():
        alvo = args.produto.strip()
        fila = [l for l in linhas if l["produto"] and (l["produto"].strip().lower() == alvo.lower() or slug(l["produto"]) == alvo)]
        if not fila:
            print(f"Produto não encontrado na planilha: {alvo}")
            return 1
        if not args.nova_variacao:
            # Reaproveita o último pacote em vez de criar -v2, -v3... a cada clique.
            feitas = int(fila[0].get("variacoes_feitas") or 0)
            fila[0]["variacoes_feitas"] = str(max(0, feitas - 1))
    if args.flow:
        max_produtos = args.limite or len(fila)  # no Flow não há custo de API
    else:
        max_produtos = max(1, cfg.max_videos_por_execucao // max(1, args.variacoes))
        if args.limite:
            max_produtos = min(max_produtos, args.limite)
    fila = fila[:max_produtos]
    if not fila:
        print("Nenhum produto com status 'novo' na planilha.")
        return 0

    total_videos = len(fila) * args.variacoes
    print(f"\n{len(fila)} produto(s) x {args.variacoes} variação(ões) = {total_videos} vídeo(s) "
          f"de ~{cfg.clipes_por_video * 8}s")
    if args.teste:
        print("MODO TESTE: nenhuma API será chamada.\n")
    elif args.flow:
        cenas = total_videos * cfg.clipes_por_video
        print(f"MODO GOOGLE FLOW: gerando pastas em saida/flow/ com foto_produto.jpg + PROMPTS_FLOW.txt para {cenas} cena(s) Veo 3.1!\n")
    elif args.zero_creditos:
        print("MODO ZERO CRÉDITOS: Foto Real + Ken Burns + VoiceStudio/TTS + Legendas Karaoke (.ASS).\n")
    elif not cfg.gemini_api_key:
        print("ERRO: preencha GEMINI_API_KEY no .env para usar a API paga do Veo, ou use --flow (Google Flow grátis).")
        return 1
    else:
        custo = total_videos * cfg.clipes_por_video * 8 * cfg.preco_usd_por_segundo
        print(f"Custo estimado Veo API: ~US$ {custo:.2f} (~R$ {custo * 5.5:.0f}) + refações\n")
        if not args.sim and input("Continuar? (s/n) ").strip().lower() not in ("s", "sim", "y"):
            return 0

    client = None
    if not args.teste and cfg.gemini_api_key and (not cfg.gemini_api_key.isascii() or len(cfg.gemini_api_key) < 30):
        print("⚠️  A GEMINI_API_KEY salva está CORROMPIDA (não é uma chave do Google). Cole de novo em "
              "Avançado → Chaves de API. Enquanto isso o roteiro sai do modelo reserva.")
    elif not args.teste and cfg.gemini_api_key:
        from google import genai
        client = genai.Client(api_key=cfg.gemini_api_key)

    if args.flow:
        gerar_variacao = variacao_flow
    elif args.zero_creditos:
        gerar_variacao = variacao_zero_creditos
    else:
        gerar_variacao = variacao_api
    prontos, erros = [], []
    for produto in fila:
        print(f"\n=== {produto['produto']} ===")
        try:
            imagem = carregar_imagem(produto["foto"])
            link = link_afiliado(cfg, produto, args.teste)
            ja_feitas = int(produto["variacoes_feitas"] or 0)
            ganchos: list[str] = []
            pasta = None
            for v in range(ja_feitas + 1, ja_feitas + args.variacoes + 1):
                print(f" -- variação {v}")
                pasta = gerar_variacao(client, cfg, produto, v, ganchos, imagem, args.teste, link)
                produto["variacoes_feitas"] = str(v)
                planilha.salvar(PLANILHA, linhas)
            produto.update(status="aguardando_flow" if args.flow else "pronto", link_afiliado=link,
                           link_afiliado_proprio="true" if (link_e_proprio(produto, link) or (link and cfg.shopee_app_id and cfg.shopee_secret)) else "false",
                           pasta=str(pasta.parent if pasta else ""),
                           data=datetime.now().strftime("%Y-%m-%d %H:%M"), obs="")
            prontos.append(produto["produto"])
        except Exception as e:  # noqa: BLE001
            traceback.print_exc()
            produto.update(status="erro", obs=str(e)[:300].replace("\n", " "))
            erros.append(f"{produto['produto']}: {str(e)[:120]}")
        planilha.salvar(PLANILHA, linhas)

    if args.flow:
        resumo = (f"Fábrica (modo Flow): prompts prontos para {len(prontos)} produto(s), {len(erros)} erro(s).\n"
                  f"Abra cada pasta em {SAIDA_FLOW}, siga o PROMPTS_FLOW.txt e depois rode: ./rodar.sh --montar")
    else:
        resumo = (f"Fábrica de Afiliados: {len(prontos)} produto(s) pronto(s), {len(erros)} erro(s).\n"
                  + "\n".join(f"OK  {p}" for p in prontos)
                  + f"\nPasta: {SAIDA / datetime.now().strftime('%Y-%m-%d')}")
    if erros:
        resumo += "\n" + "\n".join(f"ERRO {e}" for e in erros)
    print("\n" + resumo)
    if not args.teste:
        notificar.whatsapp_aviso(cfg, resumo)
        notificar.telegram(cfg.telegram_token, cfg.telegram_chat_id, resumo)
    return 0 if not erros else 2


if __name__ == "__main__":
    sys.exit(main())
