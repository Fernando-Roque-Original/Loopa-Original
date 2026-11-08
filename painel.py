"""Servidor Web Local do Painel Studio (FabricaAfiliados).

Inicia um painel visual completo em http://127.0.0.1:8765 para controlar:
- Mineração automática de produtos (URL, Shopee API, IA)
- Geração de vídeos (Modo Loop Viral 0->1k seguidores, Modo Flow Grátis, Modo API Veo)
- Galeria de vídeos 9:16 com player embutido
- Escudo Anti-Ban (regras r/Tiktokhelp) e Publicador Oficial (Studio, Telegram, API TikTok)
- Configurações do .env e DesignKit Token Tuner
"""
from __future__ import annotations

import base64
import json
import mimetypes
import os
import re
import shutil
import subprocess
import sys
import threading
import time
import urllib.parse
import webbrowser
from datetime import datetime
from html import escape
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from fabrica import calibracao_shopee, conexao_celular, desktop, shopee_usb
from fabrica import agentes_virais, capas, chaves, config as cfgmod, edicao, editor_video, flow_api_anything, flow_session, hypit_cloner, jornada, locucao, nvidia_engine, planilha, publicador, radar_virais, tendencias, trilhas, whatsapp
from fabrica import app_celular_api as appcel

RAIZ = cfgmod.RAIZ
# Origens que podem chamar a API com o navegador. Qualquer outro site aberto no
# Chrome NÃO pode ler suas chaves nem disparar ações na Central (anti-CSRF).
_ORIGENS_PERMITIDAS = ("https://labs.google", "https://flow.google.com", "https://shopee.com.br")
_CHAVES_SECRETAS = re.compile(r"KEY|SECRET|TOKEN|SENHA|PASSWORD", re.I)
_MASCARA = "••••"
_EXT_CONTATO = {"ts": 0.0}
WEB_DIR = RAIZ / "web"
PLANILHA = RAIZ / "produtos.csv"
ENV_PATH = RAIZ / ".env"
PREFS_PATH = RAIZ / "saida" / "preferencias_usuario.json"
MAX_BODY_BYTES = 64 * 1024 * 1024

_LOCK = threading.Lock()
_LOGS: list[str] = [f"[{datetime.now().strftime('%H:%M:%S')}] Painel FabricaAfiliados iniciado e pronto."]
_TAREFA_ATIVA: dict = {"rodando": False, "comando": "", "inicio": ""}
_PRODUTOS_CAPTURADOS: dict[str, dict] = {}
_WATCHER_FLOW: dict = {
    "ativo": True,
    "projeto_id": "",
    "session_id": "",
    "desde": time.time(),
    "ultimo_importado": "",
    "arquivos_vistos": set(),
}


def _dentro_de(caminho: Path, base: Path) -> bool:
    try:
        caminho.resolve().relative_to(base.resolve())
        return True
    except ValueError:
        return False


def _ler_preferencias() -> dict:
    padrao = {
        "tema": "obsidian",
        "radius": "8px",
        "accent": "#FF4D2D",
        "fontDisplay": "'Syne', sans-serif",
        "modoLoop": True,
        "vozHumana": "thalita_ugc",
        "dublar": True,
        "variacoes": "1",
        "minerModo": "radar",
        "videoSelecionado": "",
        "checklists": [True, True, True, True],
        "trilhaFundo": "01_ritmo_curiosidade_uptempo",
        "estiloCapa": "curiosidade",
        "modoLegenda": "karaoke",
        "volumeTrilha": 0.08,
        "tiktokAtivo": os.getenv("TIKTOK_ATIVO", "1").strip().lower() not in ("0", "false", "nao", "no"),
    }
    if not PREFS_PATH.exists():
        return padrao
    try:
        lido = json.loads(PREFS_PATH.read_text(encoding="utf-8"))
        if isinstance(lido, dict):
            padrao.update(lido)
        return padrao
    except Exception:
        return padrao


def _salvar_preferencias(novas: dict) -> dict:
    atual = _ler_preferencias()
    for k, v in novas.items():
        if v is not None:
            atual[k] = v
    PREFS_PATH.parent.mkdir(parents=True, exist_ok=True)
    PREFS_PATH.write_text(json.dumps(atual, ensure_ascii=False, indent=2), encoding="utf-8")
    return atual


def _colocar_no_topo_downloads(origem: Path, nome_destino: str) -> str:
    """Copia um arquivo (ex: foto_produto.jpg ou video_final.mp4) para o topo da pasta Downloads do usuário."""
    if not origem or not origem.exists():
        return ""
    try:
        pasta_dl = desktop.pasta_usuario("DOWNLOAD", "Downloads")
        pasta_dl.mkdir(parents=True, exist_ok=True)
        dest = pasta_dl / nome_destino
        shutil.copy2(origem, dest)
        os.utime(dest, None)
        _WATCHER_FLOW.setdefault("arquivos_vistos", set()).add(str(dest))
        return str(dest)
    except Exception:
        return ""


def _abrir_janela_flow_nativa() -> str:
    """Abre o Google Flow diretamente no navegador principal do usuário sem bloqueio."""
    url_flow = "https://flow.google.com/"
    try:
        if not webbrowser.open(url_flow, new=2):
            raise RuntimeError("navegador nao abriu")
        return "Navegador Padrão (Aba Aberta)"
    except Exception:
        pass
    try:
        subprocess.Popen(["xdg-open", url_flow])
    except OSError:
        pass
    return "Navegador"


def _arquivo_estavel(caminho: Path, intervalo_s: float = 1.5) -> bool:
    """Confirma que o download terminou sem depender apenas de .crdownload."""
    try:
        tamanho_a = caminho.stat().st_size
        if tamanho_a < 30_000:
            return False
        time.sleep(intervalo_s)
        tamanho_b = caminho.stat().st_size
        return caminho.exists() and tamanho_a == tamanho_b and tamanho_b >= 30_000
    except (FileNotFoundError, OSError):
        return False


_RADAR = {"rodando": False}
PASTA_PARA_POSTAR = Path.home() / "Desktop" / "Fábrica - vídeos para postar"
TIKTOK_PENDENTE = RAIZ / "saida" / "tiktok_pendente.json"


def _copiar_para_postar(video_path: Path) -> Path | None:
    """Copia o vídeo final para a Área de Trabalho, com o nome do produto (antes ele
    ficava escondido em saida/… e no meio da pasta Downloads)."""
    try:
        PASTA_PARA_POSTAR.mkdir(parents=True, exist_ok=True)
        destino = PASTA_PARA_POSTAR / f"{video_path.parent.name}.mp4"
        shutil.copy2(video_path, destino)
        return destino
    except OSError as exc:
        _log(f"⚠️ Não consegui copiar o vídeo para a Área de Trabalho: {exc}")
        return None


def _salvar_pendente_tiktok(video_path: Path, legenda: str) -> None:
    produto = video_path.parent.name
    try:
        produto = json.loads((video_path.parent / "produto.json").read_text(encoding="utf-8")).get("produto") or produto
    except (OSError, json.JSONDecodeError):
        pass
    rel = str(video_path.resolve().relative_to(RAIZ.resolve())).replace("\\", "/")
    TIKTOK_PENDENTE.write_text(json.dumps({
        "video_rel": rel, "video_url": _url_midia(str(video_path)), "legenda": legenda, "produto": produto,
        "nome_arquivo": f"{video_path.parent.name}.mp4", "criado": time.time(),
        # caminho no disco: a extensão entrega o arquivo ao TikTok pelo protocolo do Chrome
        # (igual a escolher o arquivo à mão) — o SDK do TikTok derruba uploads feitos por script
        "arquivo_abs": str((PASTA_PARA_POSTAR / f"{video_path.parent.name}.mp4") if (PASTA_PARA_POSTAR / f"{video_path.parent.name}.mp4").exists() else video_path.resolve()),
        # padrão: a extensão salva como RASCUNHO sozinha (você revisa e publica no app do TikTok)
        "modo": "rascunho" if _ler_preferencias().get("tiktokModo", "rascunho") == "rascunho" else "manual",
    }, ensure_ascii=False), encoding="utf-8")


_ULTIMO_CONTATO_CEL: dict = {"ip": "", "ts": 0.0, "via": ""}


def _conexao_celular() -> dict:
    """Modo escolhido na Central (auto/rede/tailscale) + endereços que o app deve tentar."""
    porta = int(os.getenv("PORTA_PAINEL", "8765"))
    return conexao_celular.info(porta, str(_ler_preferencias().get("celularConexao", "auto")), whatsapp.obter_ip_local())


def _agenda_candidatos() -> list[dict]:
    """Vídeos aprovados que ainda não foram publicados/agendados no TikTok (para a agenda)."""
    st = appcel._status_app()
    saida = []
    for v in _cacheado("videos", 8, publicador.listar_videos_prontos):
        pasta = Path(v["pasta"])
        if v.get("postado_tiktok") or not jornada._ler_json(pasta / jornada.REVISAO_ARQ).get("aprovado"):
            continue
        produto = v["id"]
        try:
            produto = json.loads((pasta / "produto.json").read_text(encoding="utf-8")).get("produto") or produto
        except (OSError, json.JSONDecodeError):
            pass
        rel = str(Path(v["video_path"]).resolve().relative_to(RAIZ.resolve())).replace("\\", "/")
        saida.append({"video_rel": rel, "id": v["id"], "produto": produto,
                      "tiktok": (st.get(f"{v['id']}::tiktok") or {}).get("etapa", "pendente")})
    return saida


def _abrir_upload_tiktok() -> str:
    """Abre (ou recarrega) a página de upload do TikTok Studio no Navegador da Fábrica."""
    from fabrica import navegador
    if not navegador.disponivel():
        return "Navegador da Fábrica fechado: abra o ./navegador.sh (com o TikTok logado)."
    url = "https://www.tiktok.com/tiktokstudio/upload"

    def ir():
        pw, nav = navegador._conectar()
        try:
            abas = [p for p in navegador._paginas(nav) if "tiktok.com/tiktokstudio" in p.url]
            p = abas[0] if abas else nav.contexts[0].new_page()
            p.goto(url, wait_until="domcontentloaded")
            p.bring_to_front()
        finally:
            pw.stop()
    threading.Thread(target=ir, daemon=True).start()
    return ""


def _agenda_enviar_proximo(simular: bool = False) -> dict:
    """Prepara o próximo vídeo da agenda para a extensão agendar no TikTok Studio."""
    from fabrica import agenda_tiktok as ag
    prox = ag.proximo()
    if not prox:
        atras = ag.atrasados()
        msg = (f"{len(atras)} vídeo(s) com horário que já passou: dê uma nova data (ou “Distribuir automático”)."
               if atras else "Nenhum vídeo com data dentro dos próximos 10 dias para agendar.")
        return {"ok": False, "erro": msg}
    rel, it = prox
    video = _resolver_em_saida(rel)
    if not video or not video.exists():
        ag.marcar(rel, "erro", "Vídeo não encontrado no PC")
        return {"ok": False, "erro": f"Vídeo não encontrado: {rel}"}
    legenda = (video.parent / "legenda.txt").read_text(encoding="utf-8") if (video.parent / "legenda.txt").exists() else ""
    _copiar_para_postar(video)
    _salvar_pendente_tiktok(video, legenda)
    pend = json.loads(TIKTOK_PENDENTE.read_text(encoding="utf-8"))
    pend.update({"modo": "agendar", "agendar_em": it["quando"], "continuar": not simular, "simular": simular})
    TIKTOK_PENDENTE.write_text(json.dumps(pend, ensure_ascii=False), encoding="utf-8")
    ag.marcar(rel, "enviando", "Preenchendo no TikTok Studio")
    _log(f"🗓️ TikTok: agendando {video.parent.name} para {it['quando']} pelo TikTok Studio…")
    return {"ok": True, "video_rel": rel, "quando": it["quando"]}


def _url_midia(caminho: str) -> str:
    """Caminho absoluto dentro do projeto → endereço /midia/... (vazio se não der)."""
    if not caminho:
        return ""
    try:
        rel = Path(caminho).resolve().relative_to(RAIZ.resolve())
    except (ValueError, OSError):
        return ""
    return "/midia/" + urllib.parse.quote(str(rel).replace("\\", "/"))


def _iniciar_coleta_radar(nicho: str = "", manual: bool = False) -> bool:
    """Roda todas as fontes do radar em segundo plano (não usa a fila de tarefas)."""
    with _LOCK:
        if _RADAR["rodando"]:
            return False
        _RADAR["rodando"] = True

    def worker():
        _log("📡 Radar: coletando produtos (Shopee API, Google Trends, Apify, Bright Data)…")
        try:
            dados = tendencias.coletar_tudo(nicho, log=_log, pelo_navegador=bool(_ler_preferencias().get("coletaNavegador", True)),
                                            intervalo_navegador_s=0 if manual else 2 * 3600)
            _log(f"✔ Radar atualizado: {len(dados['em_alta'])} em alta · {len(dados['ascensao'])} com crescimento medido.")
        except Exception as exc:  # noqa: BLE001
            _log(f"✖ Radar: {exc}")
        finally:
            with _LOCK:
                _RADAR["rodando"] = False

    threading.Thread(target=worker, daemon=True).start()
    return True


def _importar_clipe_na_sessao(sessao: dict, alvo_proj: Path, arquivo: Path, cena_idx: int) -> dict:
    """Valida o clipe, salva como <cena>.mp4, avança a fila e monta quando todas
    as cenas chegam. Usado pelo Auto-Watcher (pasta Downloads) e pelo envio
    direto da extensão (/api/flow/clipe_enviar)."""
    sid = sessao["session_id"]
    # BUG antigo: era chamado com `cena_idx=` (parâmetro inexistente). A exceção
    # era engolida e o Auto-Watcher NUNCA importava os downloads do Flow.
    flow_session.registrar_evento(sid, "download_iniciado", scene_idx=cena_idx, filename=arquivo.name)
    destino_nome = f"{cena_idx + 1}.mp4"
    try:
        res_ver = flow_api_anything.verificar_tempo_e_salvar_clipe(
            arquivo,
            alvo_proj,
            log_fn=_log,
            disparar_montagem=False,
            destino_nome=destino_nome,
            duracao_min_s=1.0,
            duracao_max_s=60.0,
        )
    except Exception as exc:
        flow_session.marcar_arquivo_observado(sid, str(arquivo))
        flow_session.registrar_evento(sid, "erro_cena", scene_idx=cena_idx, filename=arquivo.name, detalhe=str(exc))
        _log(f"⚠️ Clipe rejeitado na cena {cena_idx + 1}: {exc}")
        return {"ok": False, "erro": str(exc)}
    flow_session.marcar_arquivo_observado(sid, str(arquivo))
    flow_session.registrar_evento(sid, "clip_capturado", scene_idx=cena_idx, filename=destino_nome,
                                  duration_s=res_ver["duracao_s"], detalhe=f"{arquivo.name} capturado")
    _log(f"✔ Cena {cena_idx + 1} capturada ({res_ver['duracao_s']}s) → {alvo_proj.name}/{destino_nome}")
    _WATCHER_FLOW["ultimo_importado"] = f"{arquivo.name} ({res_ver['duracao_s']}s) -> {alvo_proj.name}/{destino_nome}"
    atualizada = flow_session.carregar(sid)
    if atualizada:
        _WATCHER_FLOW["cena_idx"] = atualizada.get("current_scene", cena_idx)
    if flow_session.precisa_montagem(atualizada):
        _disparar_montagem_sessao(sid, alvo_proj)
    return {"ok": True, "cena": cena_idx, "duracao_s": res_ver["duracao_s"], "session": flow_session.carregar(sid)}


def _loop_auto_watcher_downloads() -> None:
    """Importa somente o clipe novo da sessão Flow ativa e monta uma vez."""
    pasta_downloads = desktop.pasta_usuario("DOWNLOAD", "Downloads")
    ext_v = {".mp4", ".mov", ".webm", ".mkv"}
    while True:
        time.sleep(2.5)
        try:
            sessao = flow_session.carregar()
            # A sessão fica salva em disco: mesmo depois de reabrir a Central, a
            # fila ativa continua sendo vigiada (antes dependia de memória).
            if not sessao or not pasta_downloads.exists():
                continue
            if sessao.get("status") in {"encerrada", "concluida", "montando"}:
                continue
            if list(pasta_downloads.glob("*.crdownload")) or list(pasta_downloads.glob("*.part")):
                continue
            desde = float(sessao.get("started_at_epoch") or _WATCHER_FLOW.get("desde") or 0)
            vistos = set(sessao.get("observed_files", [])) | set(_WATCHER_FLOW.get("arquivos_vistos", set()))
            candidatos = []
            for p in pasta_downloads.glob("*"):
                try:
                    info = p.stat()
                except OSError:
                    continue
                if p.is_file() and p.suffix.lower() in ext_v and info.st_mtime >= desde and info.st_size >= 30_000 and str(p) not in vistos:
                    candidatos.append(p)
            if not candidatos:
                continue
            if len(candidatos) > 1:
                # Se o Flow deixou mais de um arquivo na pasta, processamos o
                # mais antigo primeiro. Assim a fila mantém a ordem das cenas
                # e não fica travada esperando uma escolha manual.
                nomes = ", ".join(p.name for p in sorted(candidatos, key=lambda p: p.stat().st_mtime)[:4])
                aviso = f"{len(candidatos)} downloads novos; processando o mais antigo primeiro ({nomes})."
                if _WATCHER_FLOW.get("ambiguidade") != aviso:
                    _WATCHER_FLOW["ambiguidade"] = aviso
                    _log(f"ℹ️ Auto-Watcher: {aviso}")
            else:
                _WATCHER_FLOW["ambiguidade"] = ""
            candidato_atual = min(candidatos, key=lambda p: p.stat().st_mtime)
            if not _arquivo_estavel(candidato_atual):
                continue
            if str(candidato_atual) in sessao.get("observed_files", []):
                continue
            mais_novo = candidato_atual

            pasta_flow = RAIZ / "saida" / "flow"
            alvo_proj = pasta_flow / str(sessao.get("projeto_id", ""))
            if not _dentro_de(alvo_proj, pasta_flow) or not alvo_proj.exists():
                flow_session.registrar_evento(sessao["session_id"], "sessao_erro", detalhe="Projeto Flow da sessão não existe mais.")
                continue
            _importar_clipe_na_sessao(sessao, alvo_proj, mais_novo, int(sessao.get("current_scene", 0)))
        except Exception as exc:
            msg = f"⚠️ Auto-Watcher Flow aguardando recuperação: {exc}"
            if _WATCHER_FLOW.get("ultimo_erro") != msg:  # não inunda o registro a cada 2,5 s
                _WATCHER_FLOW["ultimo_erro"] = msg
                _log(msg)


def _log(msg: str) -> None:
    ts = datetime.now().strftime("%H:%M:%S")
    with _LOCK:
        _LOGS.append(f"[{ts}] {msg}")
        if len(_LOGS) > 400:
            del _LOGS[:100]


def _rodar_em_background(nome: str, cmd: list[str], on_finish=None) -> bool:
    with _LOCK:
        if _TAREFA_ATIVA["rodando"]:
            return False
        _TAREFA_ATIVA["rodando"] = True
        _TAREFA_ATIVA["comando"] = nome
        _TAREFA_ATIVA["inicio"] = datetime.now().strftime("%H:%M:%S")

    def worker():
        _log(f"▶ Iniciando: {nome} ({' '.join(cmd[1:])})")
        try:
            env = os.environ.copy()
            env["PYTHONIOENCODING"] = "utf-8"
            proc = subprocess.Popen(
                cmd,
                cwd=RAIZ,
                stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
                text=True,
                encoding="utf-8",
                errors="replace",
                env=env,
            )
            assert proc.stdout is not None
            for linha in proc.stdout:
                txt = linha.rstrip()
                if txt:
                    _log(txt)
            proc.wait()
            if on_finish:
                try:
                    on_finish(proc.returncode == 0, proc.returncode)
                except Exception as callback_error:
                    _log(f"Callback da tarefa ignorado: {callback_error}")
            if proc.returncode == 0:
                _log(f"✔ Concluído com sucesso: {nome}")
            else:
                _log(f"✖ Finalizado com código {proc.returncode}: {nome}")
        except Exception as e:
            _log(f"✖ Erro ao executar {nome}: {e}")
        finally:
            _CACHE.pop("videos", None)  # vídeo novo aparece na hora na tela avançada
            with _LOCK:
                _TAREFA_ATIVA["rodando"] = False
                _TAREFA_ATIVA["comando"] = ""

    threading.Thread(target=worker, daemon=True).start()
    return True


_CACHE: dict[str, tuple[float, object]] = {}


def _cacheado(chave: str, ttl_s: float, fn):
    """A tela avançada consulta /api/estado a cada 2,5 s. Antes isso pingava a API
    da NVIDIA (até 6 s), o VoiceStudio e rodava ffprobe em todos os vídeos A CADA
    consulta. Agora cada fonte lenta é recalculada no máximo a cada `ttl_s`."""
    agora = time.time()
    hit = _CACHE.get(chave)
    if hit and agora - hit[0] < ttl_s:
        return hit[1]
    valor = fn()
    _CACHE[chave] = (agora, valor)
    return valor


def _env_mascarado() -> dict[str, str]:
    """Versão do .env segura para enviar ao navegador: segredos viram ••••1234."""
    saida = {}
    for k, v in _ler_env_dict().items():
        if v and _CHAVES_SECRETAS.search(k):
            saida[k] = f"{_MASCARA}{v[-4:]}" if len(v) > 8 else _MASCARA
        else:
            saida[k] = v
    return saida


def _iniciar_sessao_flow(alvo_proj: Path, auto: bool = False) -> dict:
    """Cria (ou reaproveita) a sessão Flow do pacote e congela a linha de base de Downloads."""
    scene_count, cenas = 1, []
    rot_arq = alvo_proj / "roteiro.json"
    if rot_arq.exists():
        try:
            rot = json.loads(rot_arq.read_text(encoding="utf-8"))
            cenas = rot.get("cenas", []) if isinstance(rot.get("cenas", []), list) else []
            scene_count = max(1, len(cenas))
        except Exception:
            pass
    ativa = flow_session.carregar()
    if ativa and ativa.get("status") not in flow_session.TERMINAL_SESSION_STATES and ativa.get("projeto_id") != alvo_proj.name:
        # Só pode haver uma fila por vez: a anterior é encerrada (os clipes ficam salvos).
        flow_session.encerrar(ativa["session_id"], "Substituída por uma nova fila.")
    resultado = flow_session.iniciar(alvo_proj.name, scene_count, cenas, auto=auto)
    if not resultado.get("ok"):
        return resultado
    sessao = resultado["session"]
    # Cenas cujo clipe já está na pasta contam como capturadas (retomar sem refazer).
    pasta_clipes = alvo_proj / "COLOQUE_OS_CLIPES_AQUI"
    if not resultado.get("reused") and pasta_clipes.exists():
        for idx in range(scene_count):
            if (pasta_clipes / f"{idx + 1}.mp4").exists():
                try:
                    r = flow_session.registrar_evento(sessao["session_id"], "clip_capturado", scene_idx=idx,
                                                      filename=f"{idx + 1}.mp4", detalhe="clipe já existente")
                    sessao = r.get("session", sessao)
                except ValueError:
                    pass
    pasta_downloads = desktop.pasta_usuario("DOWNLOAD", "Downloads")
    ext_v = {".mp4", ".mov", ".webm", ".mkv"}
    baseline = [str(p) for p in pasta_downloads.glob("*") if p.is_file() and p.suffix.lower() in ext_v] if pasta_downloads.exists() else []
    for caminho in baseline:
        flow_session.marcar_arquivo_observado(sessao["session_id"], caminho)
    _WATCHER_FLOW.update({
        "ativo": True,
        "projeto_id": alvo_proj.name,
        "session_id": sessao["session_id"],
        "desde": sessao["started_at_epoch"],
        "cena_idx": sessao.get("current_scene", 0),
        "arquivos_vistos": set(baseline),
    })
    fotos = list(alvo_proj.glob("foto_produto.*"))
    if fotos:
        _colocar_no_topo_downloads(fotos[0], f"00_FOTO_PRODUTO_FLOW{fotos[0].suffix.lower()}")
    if flow_session.precisa_montagem(flow_session.carregar(sessao["session_id"])):
        _disparar_montagem_sessao(sessao["session_id"], alvo_proj)
    return {"ok": True, "session": flow_session.carregar(sessao["session_id"]) or sessao, "reused": resultado.get("reused", False)}


def _afiliado_id() -> str:
    """Seu ID de afiliado (an_...): da preferência ou aprendido de um link seu já salvo."""
    pid = str(_ler_preferencias().get("afiliadoId") or "")
    if pid:
        return pid
    try:
        for l in planilha.ler(PLANILHA) if PLANILHA.exists() else []:
            link = l.get("link_afiliado", "")
            if str(l.get("link_afiliado_proprio", "")).lower() in {"1", "true", "sim"} and "s.shopee.com.br" in link:
                pid = appcel.afiliado_do_destino(appcel.resolver_link_curto(link))
                if pid:
                    _salvar_preferencias({"afiliadoId": pid})
                    _log(f"🔑 ID de afiliado aprendido do seu link salvo: {pid}")
                    return pid
    except Exception:  # noqa: BLE001
        pass
    return ""


def _pedidos_link_afiliado() -> list[dict]:
    """Produtos que ainda não têm o SEU link de afiliado e têm o endereço do anúncio."""
    pedidos = []
    for l in planilha.ler(PLANILHA) if PLANILHA.exists() else []:
        if str(l.get("link_afiliado_proprio", "")).lower() in {"1", "true", "sim"}:
            continue
        if (l.get("status") or "") == "postado":
            continue
        url = (l.get("link_shopee") or "").strip()
        item = appcel.item_da_url(url)
        if not item:
            continue
        pedidos.append({"id": jornada.slug(l.get("produto", "")), "produto": l.get("produto", ""),
                        "url": f"https://shopee.com.br/product/{item[0]}/{item[1]}"})
    return pedidos[:10]


def _receber_link_afiliado(pid: str, link: str, erro: str) -> tuple[dict, int]:
    linhas = planilha.ler(PLANILHA) if PLANILHA.exists() else []
    linha = next((l for l in linhas if jornada.slug(l.get("produto", "")) == pid), None)
    if not linha:
        return {"ok": False, "erro": "Produto não encontrado na Central."}, 404
    nome = linha.get("produto", "")[:60]
    if erro or not link:
        _log(f"📱 Link de afiliado de “{nome}” falhou no celular: {erro or 'link vazio'}")
        return {"ok": False, "erro": erro or "link vazio"}, 200
    esperado = _afiliado_id()
    ok, msg, afiliado = appcel.conferir_link_afiliado(link, linha.get("link_shopee", ""), esperado)
    if not ok:
        _log(f"⚠️ Link do celular RECUSADO para “{nome}”: {msg} ({link})")
        return {"ok": False, "erro": msg}, 200
    if not esperado and afiliado:
        _salvar_preferencias({"afiliadoId": afiliado})
    linha["link_afiliado"] = link
    linha["link_afiliado_proprio"] = "1"
    planilha.salvar(PLANILHA, linhas)
    # vídeos já feitos desse produto passam a usar o link novo
    for pj in (RAIZ / "saida").rglob("produto.json"):
        try:
            d = json.loads(pj.read_text(encoding="utf-8"))
            if jornada.slug(d.get("produto", "")) == pid:
                d["link_afiliado"] = link
                pj.write_text(json.dumps(d, ensure_ascii=False, indent=2), encoding="utf-8")
        except Exception:  # noqa: BLE001
            continue
    _CACHE.pop("videos", None)
    _log(f"🔗 Link de afiliado do celular salvo para “{nome}”: {link} ({msg})")
    return {"ok": True, "link": link, "afiliado": afiliado}, 200


def _quer_dublar() -> bool:
    """True = narra com a voz da Central (VoiceStudio/neural). False = mantém o áudio
    que o Veo/Flow gerou no próprio clipe. ANTES a montagem da fila do Flow e o botão
    "Montar vídeo" mandavam --dublar SEMPRE, ignorando essa escolha."""
    return bool(_ler_preferencias().get("dublar", True))


def _cmd_montar(projeto: str, dublar: bool | None = None) -> list[str]:
    cmd = [sys.executable, "fabrica.py", "--montar", "--projeto-flow", projeto]
    if _quer_dublar() if dublar is None else dublar:
        cmd.append("--dublar")
    return cmd


def _disparar_montagem_sessao(session_id: str, alvo_proj: Path) -> bool:
    flow_session.registrar_evento(session_id, "montagem_iniciada")
    _log("🔊 Áudio da montagem: " + ("voz narrada pela Central" if _quer_dublar() else "áudio original do Flow (Veo)"))
    aceitou = _rodar_em_background(
        f"Montagem do vídeo ({alvo_proj.name})",
        _cmd_montar(alvo_proj.name),
        on_finish=lambda ok, _code, sid=session_id: flow_session.registrar_evento(
            sid, "montagem_concluida" if ok else "montagem_erro",
            detalhe="Montagem finalizada" if ok else "A montagem retornou erro. Veja o registro de atividade."),
    )
    if not aceitou:
        flow_session.registrar_evento(session_id, "montagem_erro", detalhe="Outra tarefa já está em execução; clique em Montar vídeo de novo em instantes.")
    return aceitou


def _pasta_flow_do_produto(produto_id: str) -> Path | None:
    prod = next((p for p in jornada.listar_produtos() if p["id"] == produto_id), None)
    if not prod:
        return None
    pasta = next((Path(p["pasta"]) for p in prod["pastas"] if p["tipo"] == "flow" and p["tem_roteiro"]), None)
    return pasta


def _resolver_em_saida(caminho_raw: str) -> Path | None:
    """Resolve um caminho vindo do navegador e garante que está dentro de saida/."""
    if not caminho_raw:
        return None
    p = Path(caminho_raw)
    if not p.is_absolute():
        p = RAIZ / p
    try:
        p = p.resolve()
    except OSError:
        return None
    return p if _dentro_de(p, RAIZ / "saida") and p.exists() else None


def _ler_env_dict() -> dict[str, str]:
    res: dict[str, str] = {}
    caminho = ENV_PATH if ENV_PATH.exists() else (RAIZ / ".env.example")
    if not caminho.exists():
        return res
    for linha in caminho.read_text(encoding="utf-8", errors="replace").splitlines():
        s = linha.strip()
        if not s or s.startswith("#") or "=" not in s:
            continue
        k, v = s.split("=", 1)
        res[k.strip()] = v.strip()
    return res


def _salvar_env_dict(novos: dict[str, str]) -> None:
    # Nunca grava a máscara "••••1234" por cima da chave real; aceita só chaves válidas.
    def _valor_ok(k: str, v: str) -> bool:
        # A máscara pode chegar corrompida (�): foi assim que a chave do Gemini virou lixo.
        if v.startswith(_MASCARA) or "•" in v or "�" in v:
            return False
        # Chaves/tokens de API são sempre ASCII: qualquer outra coisa é lixo colado.
        return not (_CHAVES_SECRETAS.search(k) and v and not v.isascii())

    novos = {
        str(k).strip(): str(v).replace("\n", " ").replace("\r", " ").strip()
        for k, v in (novos or {}).items()
        if re.fullmatch(r"[A-Z][A-Z0-9_]{1,63}", str(k).strip()) and _valor_ok(str(k).strip(), str(v).strip())
    }
    if not novos:
        return
    caminho_base = ENV_PATH if ENV_PATH.exists() else (RAIZ / ".env.example")
    linhas = caminho_base.read_text(encoding="utf-8", errors="replace").splitlines() if caminho_base.exists() else []
    chaves_vistas = set()
    saida = []
    for linha in linhas:
        s = linha.strip()
        if s and not s.startswith("#") and "=" in s:
            k, _ = s.split("=", 1)
            k = k.strip()
            if k in novos:
                saida.append(f"{k}={novos[k]}")
                chaves_vistas.add(k)
                continue
        saida.append(linha)
    for k, v in novos.items():
        if k not in chaves_vistas:
            saida.append(f"{k}={v}")
    ENV_PATH.write_text("\n".join(saida) + "\n", encoding="utf-8")
    for k, v in novos.items():
        os.environ[k] = str(v)


def _listar_projetos_flow() -> list[dict]:
    saida_flow = RAIZ / "saida" / "flow"
    if not saida_flow.exists():
        return []
    projetos: list[dict] = []
    ext_video = {".mp4", ".mov", ".webm", ".mkv"}
    for pasta in sorted((p for p in saida_flow.iterdir() if p.is_dir()), key=lambda x: x.stat().st_mtime, reverse=True):
        if pasta.name.startswith(".") or "lixeira" in pasta.name.lower():
            continue
        rot_arq = pasta / "roteiro.json"
        if not rot_arq.exists():
            continue
        try:
            rot = json.loads(rot_arq.read_text(encoding="utf-8"))
        except Exception:
            continue
        prod = {}
        if (pasta / "produto.json").exists():
            try:
                prod = json.loads((pasta / "produto.json").read_text(encoding="utf-8"))
            except Exception:
                pass
        pasta_clipes = pasta / "COLOQUE_OS_CLIPES_AQUI"
        clipes = [p.name for p in pasta_clipes.glob("*") if p.suffix.lower() in ext_video] if pasta_clipes.exists() else []
        fotos = list(pasta.glob("foto_produto.*"))
        foto_rel = str(fotos[0].relative_to(RAIZ)).replace("\\", "/") if fotos else ""
        hypit_meta = {}
        if (pasta / "hypit_svml_clone.json").exists():
            try:
                hypit_meta = json.loads((pasta / "hypit_svml_clone.json").read_text(encoding="utf-8"))
            except Exception:
                pass
        projetos.append({
            "id": pasta.name,
            "produto": prod.get("produto", pasta.name),
            "link_afiliado": prod.get("link_afiliado", ""),
            "link_anuncio": prod.get("link_shopee", ""),
            "link_afiliado_configurado": bool(
                prod.get("link_afiliado")
                and str(prod.get("link_afiliado_proprio", "")).lower() in {"1", "true", "sim", "yes"}
            ),
            "gancho": rot.get("gancho_tela", ""),
            "cta": rot.get("cta_tela", ""),
            "cenas": rot.get("cenas", []),
            "foto_rel": foto_rel,
            "pasta": str(pasta),
            "pasta_clipes": str(pasta_clipes),
            "clipes_baixados": len(clipes),
            "total_cenas": len(rot.get("cenas", [])),
            "pronto": (pasta / "video_final.mp4").exists(),
            "hypit_rosto": bool(rot.get("modo_hypit_rosto") or hypit_meta),
            "estilo_rosto": rot.get("estilo_rosto", ""),
            "svml_anchors": hypit_meta.get("svml_workflow", {}).get("word_anchors", []),
            "analise_viral": hypit_meta.get("analise_video_original", {}),
        })
    return projetos


def _pastas_flow_validas() -> list[Path]:
    """Retorna somente pacotes Flow reais; ignora diretórios de sessão e temporários."""
    pasta_flow = RAIZ / "saida" / "flow"
    if not pasta_flow.exists():
        return []
    return sorted(
        (p for p in pasta_flow.iterdir() if p.is_dir() and (p / "roteiro.json").exists()),
        key=lambda x: x.stat().st_mtime,
        reverse=True,
    )


def _gerar_html_celular(ip_local: str, porta: int) -> bytes:
    videos = publicador.listar_videos_prontos()
    cfg = cfgmod.carregar()
    num = "".join(c for c in cfg.whatsapp_numero if c.isdigit())
    cards_html = ""
    for v in videos[:15]:
        rel_url = "/midia/" + urllib.parse.quote(v["video_rel"])
        dl_url = rel_url + "?download=1"
        leg_js = json.dumps(v.get("legenda", ""), ensure_ascii=False)
        wa_txt = urllib.parse.quote(f"*{v['id']}*\n\n{v.get('legenda', '')}")
        wa_link = f"https://wa.me/{num}?text={wa_txt}" if num else f"https://wa.me/?text={wa_txt}"
        id_html = escape(str(v.get("id", "")))
        data_html = escape(str(v.get("data_criacao", "")))
        rel_html = escape(rel_url, quote=True)
        dl_html = escape(dl_url, quote=True)
        leg_html = escape(str(v.get("legenda", "")))
        leg_js_html = escape(leg_js, quote=True)
        wa_html = escape(wa_link, quote=True)
        cards_html += f"""
        <div class="card">
          <div class="card-head">
            <strong>🎬 {id_html}</strong>
            <span class="badge">{data_html}</span>
          </div>
          <video src="{rel_html}" controls playsinline preload="metadata"></video>
          <div class="legenda">{leg_html}</div>
          <div class="acoes">
            <a class="btn btn-primary" href="{dl_html}" download="{id_html}.mp4">📥 1. Baixar Vídeo MP4 no Celular</a>
            <button class="btn" onclick='navigator.clipboard.writeText({leg_js_html}); this.textContent="✔ Legenda Copiada!";'>📋 2. Copiar Legenda + Hashtags</button>
            <a class="btn btn-zap" href="{wa_html}" target="_blank">💬 3. Mandar Legenda pro Meu Zap</a>
          </div>
        </div>
        """
    if not cards_html:
        cards_html = "<div class='card'><p>Nenhum vídeo pronto ainda. Gere um vídeo no PC primeiro!</p></div>"

    html = f"""<!DOCTYPE html>
<html lang="pt-BR">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>Portal Celular Wi-Fi — Fábrica de Afiliados</title>
  <style>
    body {{ background:#0A0B0E; color:#F3F5F8; font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif; margin:0; padding:16px; }}
    h1 {{ font-size:18px; margin:0 0 4px 0; }}
    .sub {{ color:#8A94A6; font-size:13px; margin-bottom:16px; }}
    .card {{ background:#111318; border:1px solid #262B36; border-radius:12px; padding:14px; margin-bottom:16px; }}
    .card-head {{ display:flex; justify-content:space-between; align-items:center; margin-bottom:10px; font-size:14px; }}
    .badge {{ font-size:12px; color:#8A94A6; background:#171A21; padding:3px 8px; border-radius:6px; }}
    video {{ width:100%; max-height:420px; border-radius:8px; background:#000; margin-bottom:10px; }}
    .legenda {{ background:#171A21; border:1px solid #262B36; border-radius:8px; padding:10px; font-size:12px; color:#B4BCC8; white-space:pre-wrap; margin-bottom:12px; }}
    .acoes {{ display:flex; flex-direction:column; gap:8px; }}
    .btn {{ display:block; text-align:center; padding:12px; border-radius:8px; font-weight:700; font-size:14px; text-decoration:none; border:1px solid #262B36; background:#1F232D; color:#F3F5F8; cursor:pointer; }}
    .btn-primary {{ background:#FF4D2D; border-color:#FF4D2D; color:#FFF; }}
    .btn-zap {{ background:rgba(16,185,129,0.15); border-color:#10B981; color:#10B981; }}
  </style>
</head>
<body>
  <h1>📱 Portal Celular Wi-Fi</h1>
  <div class="sub">Baixe o vídeo direto na galeria do celular e cole a legenda no TikTok ou Shopee Vídeo (Sem Telegram).</div>
  {cards_html}
</body>
</html>"""
    return html.encode("utf-8")


class PainelHandler(BaseHTTPRequestHandler):
    def log_message(self, format: str, *args) -> None:  # silencia log HTTP padrão
        return

    def _cliente_local(self) -> bool:
        return (self.client_address[0] if self.client_address else "") in {"127.0.0.1", "::1", "localhost"}

    def _origem_permitida(self) -> bool:
        """Sem Origin (curl/scripts/mesma aba) ou origem da própria Central/extensão/Flow."""
        origem = (self.headers.get("Origin") or "").strip()
        if not origem or origem == "null":
            return True
        if origem.startswith("chrome-extension://"):
            return True
        if origem in _ORIGENS_PERMITIDAS:
            return True
        host = urllib.parse.urlparse(origem).hostname or ""
        return host in {"127.0.0.1", "localhost"}

    def _cors_origem(self) -> str:
        origem = (self.headers.get("Origin") or "").strip()
        return origem if origem and self._origem_permitida() else "http://127.0.0.1:" + os.getenv("PORTA_PAINEL", "8765")

    def _json(self, dados: dict, status: int = 200) -> None:
        corpo = json.dumps(dados, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(corpo)))
        self.send_header("Access-Control-Allow-Origin", self._cors_origem())
        self.send_header("Vary", "Origin")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type")
        self.send_header("Access-Control-Allow-Private-Network", "true")
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(corpo)

    def do_OPTIONS(self) -> None:
        self.send_response(204)
        self.send_header("Access-Control-Allow-Origin", self._cors_origem())
        self.send_header("Vary", "Origin")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type")
        self.send_header("Access-Control-Allow-Private-Network", "true")
        self.end_headers()

    def _servir_html(self, arq: Path) -> None:
        if not arq.exists():
            self._json({"erro": f"{arq.name} não encontrado"}, 404)
            return
        conteudo = arq.read_bytes()
        self.send_response(200)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.send_header("Content-Length", str(len(conteudo)))
        self.send_header("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0")
        self.end_headers()
        self.wfile.write(conteudo)

    def _transmitir_android(self) -> None:
        """Tela do Android ao vivo pela ADB, como MJPEG (multipart/x-mixed-replace)."""
        from fabrica import espelho_android
        try:
            quadros = espelho_android.ESPELHO.quadros(shopee_usb._serial())
            primeiro = next(quadros)
        except Exception as e:  # noqa: BLE001 - mostra o motivo na página
            self._json({"ok": False, "erro": str(e)}, 503)
            return
        self.close_connection = True
        self.send_response(200)
        self.send_header("Content-Type", f"multipart/x-mixed-replace; boundary={espelho_android.FRONTEIRA}")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Connection", "close")
        self.end_headers()
        try:
            quadro = primeiro
            while True:
                self.wfile.write(f"--{espelho_android.FRONTEIRA}\r\nContent-Type: image/jpeg\r\n"
                                 f"Content-Length: {len(quadro)}\r\n\r\n".encode("ascii") + quadro + b"\r\n")
                self.wfile.flush()
                quadro = next(quadros)
        except (OSError, RuntimeError, StopIteration):
            pass  # aba fechada ou transmissão encerrada; a página reconecta sozinha

    def _ler_body_json(self) -> dict:
        try:
            tam = int(self.headers.get("Content-Length", "0"))
        except ValueError as e:
            raise ValueError("Content-Length invalido") from e
        if tam > MAX_BODY_BYTES:
            raise ValueError(f"Corpo excede o limite de {MAX_BODY_BYTES // (1024 * 1024)} MB")
        if tam <= 0:
            return {}
        raw = self.rfile.read(tam).decode("utf-8", errors="replace")
        return json.loads(raw) if raw else {}

    # ------------------------------------------------------------------
    # App "Fábrica Celular" (rede de casa, protegido por token). /m/*
    # ------------------------------------------------------------------
    def _rotas_app_celular(self, metodo: str, rota: str, parsed) -> bool:
        if not rota.startswith("/m/"):
            return False
        from fabrica import app_celular_api as appcel
        from fabrica import roteiro as roteiro_mod
        if metodo == "GET" and rota == "/m/ping":
            self._json({"ok": True, "app": "fabrica-afiliados", "versao": "1", "nome": appcel.nome_pc()})
            return True
        if metodo == "GET" and rota == "/m/app.apk":
            if not appcel.APK.exists():
                self._json({"ok": False, "erro": "O app ainda não foi compilado (app_celular/build.ps1)."}, 404)
                return True
            dados = appcel.APK.read_bytes()
            self.send_response(200)
            self.send_header("Content-Type", "application/vnd.android.package-archive")
            self.send_header("Content-Disposition", 'attachment; filename="FabricaCelular.apk"')
            self.send_header("Content-Length", str(len(dados)))
            self.end_headers()
            self.wfile.write(dados)
            return True
        if metodo == "POST" and rota == "/m/parear":
            try:
                body = self._ler_body_json()
            except Exception:  # noqa: BLE001
                body = {}
            status, res = appcel.parear(str(body.get("codigo") or ""), str(body.get("aparelho") or ""))
            if status == 200:
                _log(f"📱 Celular pareado: {body.get('aparelho') or 'Celular'}")
            self._json(res, status)
            return True
        aparelho = appcel.autenticar(self.headers.get("X-Fabrica-Token", ""))
        if not aparelho:
            self._json({"ok": False, "erro": "Celular não pareado (ou removido). Pareie de novo com o código da Central."}, 401)
            return True
        if metodo == "GET" and rota == "/m/pedidos_link":
            self._json({"ok": True, "pedidos": _pedidos_link_afiliado()})
            return True
        if metodo == "POST" and rota == "/m/link":
            body = self._ler_body_json()
            self._json(*_receber_link_afiliado(str(body.get("id") or ""), str(body.get("link") or ""), str(body.get("erro") or "")))
            return True
        if metodo == "GET" and rota == "/m/macros":
            self._json({"ok": True, "macros": appcel.macros_prontas()})
            return True
        if metodo == "GET" and rota == "/m/fila":
            prefs = _ler_preferencias()
            videos = _cacheado("videos", 8, publicador.listar_videos_prontos)
            aprovado = lambda pasta: bool(jornada._ler_json(pasta / jornada.REVISAO_ARQ).get("aprovado"))  # noqa: E731
            fila = appcel.montar_fila(videos, aprovado, roteiro_mod.nome_curto)
            self._json({"ok": True, "videos": fila, "auto": bool(prefs.get("celularAuto", False)),
                        "max_dia": int(prefs.get("celularMaxDia", 3) or 3), "conexao": _conexao_celular()})
            # registra por onde o celular chegou (aparece na Central)
            ip = self.client_address[0] if self.client_address else ""
            _ULTIMO_CONTATO_CEL.update(ip=ip, ts=time.time(),
                                      via="tailscale" if conexao_celular.eh_tailscale(ip) else ("cabo" if ip in ("127.0.0.1", "::1") else "rede"))
            return True
        if metodo == "GET" and rota == "/m/video":
            vid = urllib.parse.parse_qs(parsed.query).get("id", [""])[0]
            videos = _cacheado("videos", 8, publicador.listar_videos_prontos)
            alvo = next((Path(v["video_path"]) for v in videos if v["id"] == vid), None)
            if not alvo or not alvo.exists() or not _dentro_de(alvo, RAIZ / "saida"):
                self._json({"ok": False, "erro": "Vídeo não encontrado."}, 404)
                return True
            tamanho = alvo.stat().st_size
            self.send_response(200)
            self.send_header("Content-Type", "video/mp4")
            self.send_header("Content-Length", str(tamanho))
            self.send_header("Connection", "close")
            self.end_headers()
            enviados = 0
            try:
                with open(alvo, "rb") as f:
                    while True:
                        bloco = f.read(256 * 1024)
                        if not bloco:
                            break
                        self.wfile.write(bloco)
                        enviados += len(bloco)
                self.wfile.flush()
            except Exception as exc:  # noqa: BLE001 - registra para diagnosticar o celular
                _log(f"⚠️ Download do celular interrompido em {enviados}/{tamanho} bytes: {exc}")
            return True
        if metodo == "POST" and rota == "/m/status":
            try:
                body = self._ler_body_json()
                plataforma = str(body.get("plataforma") or "shopee")
                appcel.registrar_status(str(body.get("id") or ""), str(body.get("etapa") or ""), str(body.get("detalhe") or ""), plataforma)
            except Exception as exc:  # noqa: BLE001
                self._json({"ok": False, "erro": str(exc)[:200]}, 400)
                return True
            etapa = body.get("etapa")
            _log(f"📱 {aparelho.get('aparelho')} [{plataforma}]: {body.get('id')} → {etapa}" + (f" ({body.get('detalhe')})" if body.get("detalhe") else ""))
            if etapa in ("rascunho", "publicado"):
                videos = _cacheado("videos", 8, publicador.listar_videos_prontos)
                alvo = next((Path(v["video_path"]) for v in videos if v["id"] == body.get("id")), None)
                if alvo:
                    publicador.verificar_e_confirmar_postagem(video_path=alvo, plataforma=plataforma, postado=(etapa == "publicado"), url_post="")
                    _CACHE.pop("videos", None)
            self._json({"ok": True})
            return True
        self._json({"ok": False, "erro": "Rota do app não encontrada."}, 404)
        return True

    def do_GET(self) -> None:
        parsed = urllib.parse.urlparse(self.path)
        rota = parsed.path
        try:
            if self._rotas_app_celular("GET", rota, parsed):
                return
        except Exception as exc:  # noqa: BLE001 - nunca derruba a conexão do celular sem resposta
            import traceback
            _log(f"✖ Rota do celular {rota} falhou: {exc} | {traceback.format_exc().splitlines()[-3:]}")
            self._json({"ok": False, "erro": f"Erro na Central: {exc}"}, 500)
            return

        # O celular na rede Wi-Fi só acessa o portal e os vídeos. A API (que
        # contém configurações) fica restrita a este PC e a origens confiáveis.
        if rota.startswith("/api/") and (not self._cliente_local() or not self._origem_permitida()):
            self._json({"ok": False, "erro": "Acesso à API permitido somente neste PC."}, 403)
            return
        if rota == "/api/flow/tarefa_ativa":
            _EXT_CONTATO["ts"] = time.time()

        if rota == "/api/jornada":
            qs = urllib.parse.parse_qs(parsed.query)
            prefs = _ler_preferencias()
            produto_id = (qs.get("produto", [""])[0] or prefs.get("produtoAtivo", "")).strip()
            sessao = flow_session.carregar()
            if sessao and sessao.get("status") in flow_session.TERMINAL_SESSION_STATES:
                sessao = None
            with _LOCK:
                tarefa = dict(_TAREFA_ATIVA)
                logs = list(_LOGS[-40:])
            dados = jornada.calcular(produto_id, sessao, tarefa)
            porta = int(os.getenv("PORTA_PAINEL", "8765"))
            dados.update({
                "ok": True,
                "sessao_flow": sessao,
                "tarefa": tarefa,
                "logs": logs,
                "escudo": publicador.status_escudo_antiban(),
                "extensao_ts": _EXT_CONTATO["ts"],
                "url_celular": f"http://{whatsapp.obter_ip_local()}:{porta}/celular",
                "redes_celular": [{**d, "url": f"http://{d['ip']}:{porta}/celular"} for d in whatsapp.listar_ips_locais()],
                "gemini_configurado": bool(_ler_env_dict().get("GEMINI_API_KEY")),
                "audio_narrado": _quer_dublar(),
                "preferencias": prefs,
                "tiktok_ativo": prefs.get("tiktokAtivo", True),
            })
            self._json(dados)
            return

        if rota == "/api/diagnostico":
            self._json({"ok": True, **jornada.diagnostico(_EXT_CONTATO["ts"])})
            return

        if rota == "/api/radar":
            nicho = urllib.parse.parse_qs(parsed.query).get("nicho", [""])[0]
            dados = tendencias.listar(nicho)
            dados["coletando"] = _RADAR["rodando"]
            dados["fila_piloto"] = len(tendencias.fila_para_piloto(nicho))
            dados["pedido_navegador"] = tendencias.status_pedido()
            dados["coleta_navegador"] = bool(_ler_preferencias().get("coletaNavegador", True))
            self._json(dados)
            return

        if rota == "/estudio":
            self._servir_html(WEB_DIR / "estudio.html")
            return

        if rota == "/api/estudio":
            video = _resolver_em_saida(urllib.parse.parse_qs(parsed.query).get("video", [""])[0])
            if not video or video.name != "video_final.mp4":
                self._json({"ok": False, "erro": "Vídeo não encontrado."}, 404)
                return
            pasta = video.parent
            pasta_clipes = pasta / jornada.PASTA_CLIPES
            clipes = sorted(pasta_clipes.glob("*.mp4"), key=lambda p: (len(p.stem), p.stem)) if pasta_clipes.exists() else []
            if not clipes:
                self._json({"ok": False, "erro": "Este vídeo não tem cenas separadas (só vídeos do Google Flow abrem no Estúdio)."}, 422)
                return
            try:
                rot = json.loads((pasta / "roteiro.json").read_text(encoding="utf-8"))
            except (OSError, json.JSONDecodeError):
                rot = {}
            try:
                midias = editor_video.gerar_midias_estudio(pasta, clipes)
            except Exception as exc:  # noqa: BLE001
                self._json({"ok": False, "erro": f"Não consegui preparar as miniaturas: {exc}"}, 500)
                return
            falas = [c.get("fala", "") for c in rot.get("cenas", [])]
            prefs = _ler_preferencias()
            cenas = [{
                "cena": m["cena"], "duracao": m["duracao"], "url": _url_midia(str(clipes[m["cena"] - 1])),
                "thumbs": _url_midia(str(m["thumbs"])) + f"?v={int(m['thumbs'].stat().st_mtime)}",
                "wave": _url_midia(str(m["wave"])) + f"?v={int(m['wave'].stat().st_mtime)}",
                "quadros": m["quadros"], "fala": falas[m["cena"] - 1] if m["cena"] - 1 < len(falas) else "",
            } for m in midias]
            plano = editor_video.ler_edicao(pasta).get("timeline")
            padrao = {
                "clipes": [{"cena": c["cena"], "inicio": 0, "fim": c["duracao"], "audio": "padrao", "volume": 1, "fade_in": 0, "fade_out": 0} for c in cenas],
                "musica": {"id": prefs.get("trilhaFundo", ""), "volume": float(prefs.get("volumeTrilha", 0.08) or 0.08)},
                "gancho": rot.get("gancho_tela", ""), "cta": rot.get("cta_tela", ""),
                "legenda": prefs.get("modoLegenda", "karaoke"),
            }
            produto = {}
            try:
                produto = json.loads((pasta / "produto.json").read_text(encoding="utf-8"))
            except (OSError, json.JSONDecodeError):
                pass
            self._json({
                "ok": True, "video": str(video.relative_to(RAIZ)).replace("\\", "/"),
                "produto": produto.get("produto") or pasta.name, "cenas": cenas,
                "timeline": plano or padrao, "padrao": padrao, "tem_plano": bool(plano),
                "trilhas": [{**t, "url": _url_midia(t.get("caminho", ""))} for t in trilhas.listar_trilhas()],
                "audio_padrao": "narrado" if _quer_dublar() else "original",
                "video_url": _url_midia(str(video)) + f"?v={int(video.stat().st_mtime)}",
            })
            return

        if rota == "/api/editor":
            video = _resolver_em_saida(urllib.parse.parse_qs(parsed.query).get("video_rel", [""])[0])
            if not video or video.name != "video_final.mp4":
                self._json({"ok": False, "erro": "Vídeo não encontrado."}, 404)
                return
            pasta = video.parent
            edicao_atual = editor_video.ler_edicao(pasta)
            falas = []
            try:
                falas = [c.get("fala", "") for c in json.loads((pasta / "roteiro.json").read_text(encoding="utf-8")).get("cenas", [])]
            except (OSError, json.JSONDecodeError):
                pass
            pasta_clipes = pasta / jornada.PASTA_CLIPES
            clipes = sorted((p for p in pasta_clipes.glob("*.mp4")), key=lambda p: (len(p.stem), p.stem)) if pasta_clipes.exists() else []
            cenas = []
            for i, c in enumerate(clipes, start=1):
                cenas.append({
                    "n": i,
                    "url": _url_midia(str(c)),
                    "duracao": editor_video.duracao(c),
                    "fala": falas[i - 1] if i - 1 < len(falas) else "",
                    "edicao": (edicao_atual.get("cenas") or {}).get(str(i), {}),
                })
            self._json({
                "ok": True,
                "duracao": editor_video.duracao(video),
                "tem_original": (pasta / editor_video.ORIGINAL).exists(),
                "final": edicao_atual.get("final"),
                "cenas": cenas,
                "por_cena": _dentro_de(pasta, RAIZ / "saida" / "flow") and bool(cenas),
                "audio_padrao": "narrado" if _quer_dublar() else "original",
            })
            return

        if rota == "/api/celular/app":
            from fabrica import app_celular_api as appcel
            porta = int(os.getenv("PORTA_PAINEL", "8765"))
            prefs = _ler_preferencias()
            self._json({
                "ok": True, "codigo": appcel.codigo_atual(), "aparelhos": appcel.aparelhos(),
                "apk": appcel.APK.exists(), "nome_pc": appcel.nome_pc(),
                "redes": [{**d, "url_apk": f"http://{d['ip']}:{porta}/m/app.apk"} for d in whatsapp.listar_ips_locais()],
                "auto": bool(prefs.get("celularAuto", False)), "max_dia": int(prefs.get("celularMaxDia", 3) or 3),
                "conexao": _conexao_celular(), "tailscale": conexao_celular.tailscale(),
                "ultimo_contato": {**_ULTIMO_CONTATO_CEL, "ha_s": int(time.time() - _ULTIMO_CONTATO_CEL["ts"]) if _ULTIMO_CONTATO_CEL["ts"] else None},
            })
            return

        if rota in {"/api/calibrar-shopee", "/api/calibrar-shopee/tela", "/api/calibrar-shopee/ao-vivo"}:
            host = f"http://{self.headers.get('Host', '')}"
            origem = self.headers.get("Origin")
            if (urllib.parse.urlparse(host).hostname not in {"127.0.0.1", "localhost", "::1"}
                    or (origem is not None and origem != host)):
                self._json({"ok": False, "erro": "Abra a calibração diretamente na Central."}, 403)
                return
            if rota.endswith("/ao-vivo"):
                self._transmitir_android()
                return
            try:
                if rota.endswith("/tela"):
                    self._json({"ok": True, **calibracao_shopee.estado_tela(shopee_usb._serial())})
                else:
                    dados = calibracao_shopee.carregar()
                    self._json({
                        "ok": True,
                        **dados,
                        "passos": calibracao_shopee.obter_passos_dict(dados),
                        "passos_lista": dados.get("passos", []),
                    })
            except Exception as e:
                self._json({"ok": False, "erro": str(e)}, 409)
            return

        if rota == "/api/shopee-usb":
            self._json({"ok": True, "itens": shopee_usb.listar()})
            return

        if rota == "/api/celular/status":
            from fabrica import celular_adb
            self._json({"ok": True, "adb": bool(celular_adb.achar_adb()), "dispositivos": celular_adb.dispositivos(),
                        "shopee_usb": shopee_usb.diagnostico()})
            return

        if rota == "/api/agenda":
            from fabrica import agenda_tiktok as ag
            self._json({"ok": True, "config": ag.config(), "itens": ag.listar(_agenda_candidatos()),
                        "atrasados": len(ag.atrasados())})
            return

        if rota == "/api/tiktok/pendente":
            # A extensão pergunta, na página de upload do TikTok Studio, se há vídeo para postar.
            _EXT_CONTATO["ts"] = time.time()
            pend = None
            try:
                pend = json.loads(TIKTOK_PENDENTE.read_text(encoding="utf-8"))
                if time.time() - float(pend.get("criado", 0)) > 6 * 3600:
                    pend = None
            except (OSError, json.JSONDecodeError):
                pend = None
            self._json({"ok": True, "pendente": pend})
            return

        if rota == "/api/radar/pedido_coleta":
            # A extensão pergunta a cada 2 min se há buscas da Shopee para abrir.
            _EXT_CONTATO["ts"] = time.time()
            pedido = tendencias.pegar_pedido_coleta() if _ler_preferencias().get("coletaNavegador", True) else None
            if pedido:
                _log(f"📡 Extensão buscando {len(pedido['urls'])} páginas da Shopee no seu Chrome: {', '.join(pedido['termos'])}.")
            self._json({"ok": True, "pedido": pedido})
            return

        if rota == "/api/chaves":
            self._json({"ok": True, "grupos": chaves.GRUPOS, "itens": chaves.listar(_ler_env_dict())})
            return

        if rota == "/api/painel_avancado":
            # Estado leve da Central Avançada (sem os cálculos pesados de /api/estado).
            with _LOCK:
                tarefa = dict(_TAREFA_ATIVA)
                logs = list(_LOGS[-80:])
            prefs = _ler_preferencias()
            self._json({
                "ok": True,
                "tarefa": tarefa,
                "logs": logs,
                "videos": _cacheado("videos", 8, publicador.listar_videos_prontos),
                "escudo": publicador.status_escudo_antiban(),
                "preferencias": prefs,
                "trilhas": [{**t, "url": _url_midia(t.get("caminho", ""))} for t in trilhas.listar_trilhas()],
                "estilos_capa": capas.ESTILOS_HEADLINE,
                "vozes": {k: {"nome": v.get("nome", k)} for k, v in locucao.PERFIS_VOZ_HUMANA.items()},
                "presets_voz": {k: {"nome": v.get("nome", k), "descricao": v.get("descricao", "")} for k, v in locucao.PRESETS_ACUSTICOS.items()},
                "voicestudio": _cacheado("voicestudio", 30, locucao.status_voicestudio),
                "historico": publicador.ler_historico(),
                "extensao_ts": _EXT_CONTATO["ts"],
                "radar_coletando": _RADAR["rodando"],
                "chaves_prontas": sum(1 for c in chaves.listar(_ler_env_dict()) if c["pronta"]),
            })
            return

        if rota == "/avancado":
            self._servir_html(WEB_DIR / "avancado.html")
            return

        if rota == "/classico":
            self._servir_html(WEB_DIR / "classico.html")
            return

        if rota == "/api/produto/capturado":
            item_id = urllib.parse.parse_qs(parsed.query).get("item_id", [""])[0]
            desde_raw = urllib.parse.parse_qs(parsed.query).get("desde", ["0"])[0]
            try:
                desde = float(desde_raw or 0)
            except ValueError:
                desde = 0.0
            with _LOCK:
                dados = _PRODUTOS_CAPTURADOS.get(str(item_id)) if item_id else None
                if dados and time.time() - float(dados.get("capturado_em", 0)) > 900:
                    _PRODUTOS_CAPTURADOS.pop(str(item_id), None)
                    dados = None
                if dados and float(dados.get("capturado_em", 0)) <= desde:
                    dados = None
            self._json({"ok": True, "produto": dados})
            return

        if rota in ("/", "/index.html", "/calibrar-shopee"):
            arq = WEB_DIR / ("calibrar_shopee.html" if rota == "/calibrar-shopee" else "index.html")
            if not arq.exists():
                self._json({"erro": "Página não encontrada."}, 404)
                return
            conteudo = arq.read_bytes()
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(conteudo)))
            self.send_header("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0")
            self.send_header("Pragma", "no-cache")
            self.end_headers()
            self.wfile.write(conteudo)
            return

        if rota == "/celular":
            porta = int(os.getenv("PORTA_PAINEL", "8765"))
            ip_local = whatsapp.obter_ip_local()
            conteudo = _gerar_html_celular(ip_local, porta)
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(conteudo)))
            self.end_headers()
            self.wfile.write(conteudo)
            return

        if rota == "/api/flow/tarefa_ativa":
            qs = urllib.parse.parse_qs(parsed.query)
            proj_req = (qs.get("projeto_id", [""])[0]).strip()
            cena_req = qs.get("cena_idx", [None])[0]

            projs = _pastas_flow_validas()
            if not projs:
                self._json({"tem_tarefa": False, "todos_projetos": []})
                return

            alvo = None
            if proj_req:
                alvo = next((p for p in projs if p.name == proj_req), None)
            sessao_disco = flow_session.carregar()
            if not alvo and sessao_disco and sessao_disco.get("status") not in flow_session.TERMINAL_SESSION_STATES:
                alvo = next((p for p in projs if p.name == sessao_disco.get("projeto_id")), None)
            if not alvo and _WATCHER_FLOW.get("projeto_id"):
                alvo = next((p for p in projs if p.name == _WATCHER_FLOW.get("projeto_id")), None)
            if not alvo:
                alvo = projs[0]

            cena_idx = int(cena_req) if cena_req is not None else int(_WATCHER_FLOW.get("cena_idx", 0))
            sessao_ativa = sessao_disco
            if sessao_ativa and (sessao_ativa.get("status") in flow_session.TERMINAL_SESSION_STATES
                                 or sessao_ativa.get("projeto_id") != alvo.name):
                sessao_ativa = None
            if sessao_ativa and sessao_ativa.get("projeto_id") == alvo.name and cena_req is None:
                cena_idx = int(sessao_ativa.get("current_scene", cena_idx))

            rot_arq = alvo / "roteiro.json"
            prod_nome = alvo.name
            gancho = ""
            cenas_lista = []
            prompt = ""

            if rot_arq.exists():
                try:
                    rot = json.loads(rot_arq.read_text(encoding="utf-8"))
                    prod_nome = rot.get("produto") or alvo.name
                    gancho = rot.get("gancho_tela", "")
                    raw_cenas = rot.get("cenas", [])
                    for i, c in enumerate(raw_cenas):
                        cenas_lista.append({
                            "idx": i,
                            "fala": c.get("fala", ""),
                            "prompt_veo": c.get("prompt_veo", ""),
                        })
                    if 0 <= cena_idx < len(cenas_lista):
                        prompt = cenas_lista[cena_idx]["prompt_veo"]
                    elif cenas_lista:
                        prompt = cenas_lista[0]["prompt_veo"]
                except Exception:
                    pass

            prod_arq = alvo / "produto.json"
            if prod_arq.exists():
                try:
                    prod_d = json.loads(prod_arq.read_text(encoding="utf-8"))
                    prod_nome = prod_d.get("produto") or prod_d.get("nome") or prod_nome
                except Exception:
                    pass

            fotos = list(alvo.glob("foto_produto.*"))
            foto_nome = fotos[0].name if fotos else ""
            foto_rel = f"saida/flow/{alvo.name}/{foto_nome}" if foto_nome else ""
            foto_url = f"/midia/{foto_rel}" if foto_rel else ""

            todos = []
            for p in projs:
                p_rot = p / "roteiro.json"
                p_prod = p.name
                p_gancho = ""
                p_fotos = list(p.glob("foto_produto.*"))
                p_foto_url = f"/midia/saida/flow/{p.name}/{p_fotos[0].name}" if p_fotos else ""
                p_cenas_qtd = 1
                if p_rot.exists():
                    try:
                        p_d = json.loads(p_rot.read_text(encoding="utf-8"))
                        p_prod = p_d.get("produto") or p.name
                        p_gancho = p_d.get("gancho_tela", "")
                        p_cenas_qtd = len(p_d.get("cenas", []))
                    except Exception:
                        pass
                p_prod_arq = p / "produto.json"
                if p_prod_arq.exists():
                    try:
                        p_d_prod = json.loads(p_prod_arq.read_text(encoding="utf-8"))
                        p_prod = p_d_prod.get("produto") or p_d_prod.get("nome") or p_prod
                    except Exception:
                        pass
                todos.append({
                    "id": p.name,
                    "produto": p_prod,
                    "gancho": p_gancho,
                    "foto_url": p_foto_url,
                    "total_cenas": p_cenas_qtd,
                    "ativo": p.name == alvo.name,
                })

            self._json({
                "tem_tarefa": True,
                "projeto_id": alvo.name,
                "produto": prod_nome,
                "gancho": gancho,
                "cena_idx": cena_idx,
                "total_cenas": len(cenas_lista),
                "prompt": prompt,
                "cenas": cenas_lista,
                "foto_nome": foto_nome,
                "foto_rel": foto_rel,
                "foto_url": foto_url,
                "todos_projetos": todos,
                "sessao": sessao_ativa,
            })
            return

        if rota == "/api/flow/sessao":
            sessao = flow_session.carregar()
            if sessao and sessao.get("status") in {"encerrada", "concluida"}:
                sessao = None
            self._json(flow_session.resumo(sessao))
            return

        if rota == "/api/estado":
            produtos = planilha.ler(PLANILHA) if PLANILHA.exists() else []
            for p in produtos:
                p["lucro_info"] = agentes_virais.calcular_lucro_e_trendscore(p)
            videos = _cacheado("videos", 8, publicador.listar_videos_prontos)
            escudo = publicador.status_escudo_antiban()
            env_atual = _env_mascarado()
            porta = int(os.getenv("PORTA_PAINEL", "8765"))
            ip_local = whatsapp.obter_ip_local()
            with _LOCK:
                logs_copia = list(_LOGS[-120:])
                tarefa = dict(_TAREFA_ATIVA)
            sessao_flow = flow_session.carregar()
            if sessao_flow and sessao_flow.get("status") in {"encerrada", "concluida"}:
                sessao_flow = None
            self._json({
                "produtos": produtos,
                "videos": videos,
                "projetos_flow": _listar_projetos_flow(),
                "voicestudio": _cacheado("voicestudio", 30, locucao.status_voicestudio),
                "gemini_status": agentes_virais.verificar_status_gemini(),
                "nvidia_status": _cacheado("nvidia", 300, nvidia_engine.status_nvidia),
                "memoria_agentes": agentes_virais.ler_memoria(),
                "escudo": escudo,
                "env": env_atual,
                "preferencias": _ler_preferencias(),
                "trilhas": trilhas.listar_trilhas(),
                "estilos_capa": capas.ESTILOS_HEADLINE,
                "api_anything_flow": flow_api_anything.obter_status(),
                "sugestoes_hypit": hypit_cloner.obter_sugestoes_virais(),
                "radar_info": hypit_cloner.obter_info_radar(),
                "previsao_crescimento": hypit_cloner.obter_produtos_previsao_crescimento(),
                "radar_crescimento_info": hypit_cloner.obter_info_radar_crescimento(),
                "tarefa": tarefa,
                "watcher_flow": {
                    "ativo": _WATCHER_FLOW.get("ativo", True),
                    "projeto_id": _WATCHER_FLOW.get("projeto_id", ""),
                    "session_id": _WATCHER_FLOW.get("session_id", ""),
                    "ultimo_importado": _WATCHER_FLOW.get("ultimo_importado", ""),
                },
                "flow_session": flow_session.resumo(sessao_flow),
                "logs": logs_copia,
                "ip_local": ip_local,
                "url_celular": f"http://{ip_local}:{porta}/celular",
            })
            return

        if rota.startswith("/cofre/"):
            rel = urllib.parse.unquote(rota[len("/cofre/"):]).lstrip("/\\")
            alvo = (RAIZ / "cofre" / rel).resolve()
            cofre_raiz = (RAIZ / "cofre").resolve()
            if not _dentro_de(alvo, cofre_raiz) or not alvo.exists() or not alvo.is_file():
                self.send_error(HTTPStatus.NOT_FOUND, "Tutorial não encontrado")
                return
            dados = alvo.read_bytes()
            mime = "text/markdown; charset=utf-8" if alvo.suffix.lower() == ".md" else (mimetypes.guess_type(alvo.name)[0] or "application/octet-stream")
            self.send_response(HTTPStatus.OK)
            self.send_header("Content-Type", mime)
            self.send_header("Content-Length", str(len(dados)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(dados)
            return

        if rota.startswith("/midia/"):
            rel = urllib.parse.unquote(rota[len("/midia/"):]).lstrip("/\\")
            alvo = (RAIZ / rel).resolve()
            # Só pastas de mídia. ANTES servia QUALQUER arquivo do projeto, inclusive
            # o .env com as chaves, para qualquer aparelho na mesma rede Wi-Fi.
            pastas_midia = (RAIZ / "saida", RAIZ / "fotos", RAIZ / "fabrica" / "trilhas")
            permitido = any(_dentro_de(alvo, p) for p in pastas_midia) and not any(
                parte.startswith(".") for parte in alvo.relative_to(RAIZ.resolve()).parts
            ) if _dentro_de(alvo, RAIZ) else False
            if not permitido or alvo.suffix.lower() in {".env", ".py", ".bat", ".ps1", ".pem", ".key"}:
                self.send_error(HTTPStatus.NOT_FOUND, "Arquivo não encontrado")
                return
            if not alvo.exists() or not alvo.is_file():
                self.send_error(HTTPStatus.NOT_FOUND, "Arquivo não encontrado")
                return
            mime = mimetypes.guess_type(alvo.name)[0] or "application/octet-stream"
            tamanho_total = alvo.stat().st_size
            qs = urllib.parse.parse_qs(parsed.query)

            # Suporte a HTTP Byte-Range (RFC 7233) para streaming de áudio e vídeo sem travar buffers no Chrome
            range_header = self.headers.get("Range")
            if range_header and range_header.startswith("bytes=") and "download" not in qs:
                try:
                    bytes_range = range_header[6:].strip()
                    partes = bytes_range.split("-")
                    if len(partes) != 2 or (not partes[0] and not partes[1]):
                        raise ValueError("Range invalido")
                    if not partes[0]:
                        sufixo = int(partes[1])
                        if sufixo <= 0:
                            raise ValueError("Range invalido")
                        inicio = max(0, tamanho_total - sufixo)
                        fim = tamanho_total - 1
                    else:
                        inicio = int(partes[0])
                        fim = int(partes[1]) if partes[1] else tamanho_total - 1
                    if inicio < 0 or inicio >= tamanho_total or fim < inicio:
                        raise ValueError("Range invalido")
                    if fim >= tamanho_total:
                        fim = tamanho_total - 1
                    comprimento = (fim - inicio) + 1

                    self.send_response(HTTPStatus.PARTIAL_CONTENT)
                    self.send_header("Content-Type", mime)
                    self.send_header("Content-Range", f"bytes {inicio}-{fim}/{tamanho_total}")
                    self.send_header("Content-Length", str(comprimento))
                    self.send_header("Accept-Ranges", "bytes")
                    self.send_header("Access-Control-Allow-Origin", "*")
                    self.send_header("Access-Control-Allow-Methods", "GET, OPTIONS")
                    self.send_header("Access-Control-Allow-Headers", "*")
                    self.send_header("Cache-Control", "no-cache, no-store, must-revalidate")
                    self.end_headers()

                    with open(alvo, "rb") as f_mid:
                        f_mid.seek(inicio)
                        restante = comprimento
                        chunk = 64 * 1024
                        while restante > 0:
                            ler = min(chunk, restante)
                            buf = f_mid.read(ler)
                            if not buf:
                                break
                            self.wfile.write(buf)
                            restante -= len(buf)
                    return
                except (ConnectionResetError, BrokenPipeError):
                    return
                except Exception:
                    pass

            self.send_response(HTTPStatus.OK)
            self.send_header("Content-Type", mime)
            self.send_header("Accept-Ranges", "bytes")
            self.send_header("Access-Control-Allow-Origin", "*")
            self.send_header("Access-Control-Allow-Methods", "GET, OPTIONS")
            self.send_header("Access-Control-Allow-Headers", "*")
            self.send_header("Cache-Control", "no-cache, no-store, must-revalidate")
            if "download" in qs:
                nome_dl = f"{alvo.parent.name}.mp4" if alvo.suffix.lower() == ".mp4" else alvo.name
                self.send_header("Content-Disposition", f'attachment; filename="{nome_dl}"')
            self.send_header("Content-Length", str(tamanho_total))
            self.end_headers()
            try:
                with open(alvo, "rb") as f_mid:
                    shutil.copyfileobj(f_mid, self.wfile, length=64 * 1024)
            except (ConnectionResetError, BrokenPipeError):
                pass
            return

        self.send_error(HTTPStatus.NOT_FOUND, "Rota não encontrada")

    # ------------------------------------------------------------------
    # Rotas da Central Simples (jornada guiada). Retorna True se tratou.
    # ------------------------------------------------------------------
    def _rotas_agenda(self, rota: str, body: dict) -> bool:
        """Agenda do TikTok: datas por vídeo, distribuição automática e envio ao TikTok Studio."""
        if not rota.startswith("/api/agenda/"):
            return False
        from fabrica import agenda_tiktok as ag
        try:
            if rota == "/api/agenda/config":
                cfg = ag.salvar_config(body.get("por_dia", 1), body.get("horarios") or [], str(body.get("inicio") or ""))
                self._json({"ok": True, "config": cfg})
            elif rota == "/api/agenda/definir":
                rel = str(body.get("video_rel") or "")
                cand = {c["video_rel"]: c for c in _agenda_candidatos()}
                if rel not in cand:
                    raise ValueError("Vídeo não está na lista (precisa estar aprovado e ainda não postado no TikTok).")
                self._json({"ok": True, "item": ag.definir(rel, str(body.get("quando") or ""), cand[rel]["produto"])})
            elif rota == "/api/agenda/distribuir":
                n = ag.distribuir(_agenda_candidatos())
                _log(f"🗓️ Agenda do TikTok: {n} vídeo(s) receberam data automática.")
                self._json({"ok": True, "datados": n})
            elif rota == "/api/agenda/simulado":
                # teste: a extensão preencheu tudo e NÃO clicou em Agendar
                ag.marcar(str(body.get("video_rel") or ""), "planejado", "Simulação OK (preenchido, sem agendar)")
                TIKTOK_PENDENTE.unlink(missing_ok=True)
                _log("🧪 Agenda do TikTok: simulação OK (não agendou).")
                self._json({"ok": True})
            elif rota == "/api/agenda/enviar":
                r = _agenda_enviar_proximo(simular=bool(body.get("simular")))
                if r.get("ok"):
                    aviso = _abrir_upload_tiktok()
                    if aviso:
                        r = {"ok": False, "erro": aviso}
                self._json(r)
            elif rota == "/api/agenda/erro":
                # a extensão não conseguiu agendar: registra o motivo e para a sequência
                rel = str(body.get("video_rel") or "")
                ag.marcar(rel, "erro", str(body.get("erro") or "erro no TikTok Studio"))
                TIKTOK_PENDENTE.unlink(missing_ok=True)
                _log(f"✖ Agenda do TikTok: {rel} — {body.get('erro')}")
                self._json({"ok": True})
            else:
                return False
        except ValueError as exc:
            self._json({"ok": False, "erro": str(exc)}, 400)
        return True

    def _rotas_jornada(self, rota: str, body: dict, py: str) -> bool:
        if rota == "/api/flow/diagnostico":
            # Retrato técnico da tela do Flow quando a extensão falha (sem textos do usuário).
            arq = RAIZ / "saida" / "flow" / "diagnostico_extensao.jsonl"
            arq.parent.mkdir(parents=True, exist_ok=True)
            registro = {"em": datetime.now().strftime("%Y-%m-%d %H:%M:%S"), **{k: body.get(k) for k in
                        ("motivo", "url", "agente", "videos", "botoes_video", "cta_download", "extra")}}
            with arq.open("a", encoding="utf-8") as f:
                f.write(json.dumps(registro, ensure_ascii=False)[:8000] + "\n")
            _EXT_CONTATO["ts"] = time.time()
            _log(f"🔎 Diagnóstico do Flow salvo ({body.get('motivo')}): agente={body.get('agente')} · vídeos={len(body.get('videos') or [])}.")
            self._json({"ok": True})
            return True

        if rota in ("/api/celular/novo_codigo", "/api/celular/remover"):
            from fabrica import app_celular_api as appcel
            if rota == "/api/celular/novo_codigo":
                self._json({"ok": True, **appcel.novo_codigo()})
            else:
                self._json({"ok": appcel.remover_aparelho(str(body.get("id") or ""))})
            return True

        if rota == "/api/calibrar-shopee":
            try:
                acao = body.get("acao")
                if acao == "adicionar":
                    nome = str(body.get("nome") or "").strip()
                    depois_de = body.get("depois_de")
                    dados = calibracao_shopee.adicionar_passo(nome, depois_de)
                    self._json({
                        "ok": True,
                        **dados,
                        "passos": calibracao_shopee.obter_passos_dict(dados),
                        "passos_lista": dados.get("passos", []),
                    })
                    return True
                if acao == "remover":
                    passo_id = str(body.get("id") or body.get("passo") or "").strip()
                    dados = calibracao_shopee.remover_passo(passo_id)
                    self._json({
                        "ok": True,
                        **dados,
                        "passos": calibracao_shopee.obter_passos_dict(dados),
                        "passos_lista": dados.get("passos", []),
                    })
                    return True
                if acao == "mover":
                    passo_id = str(body.get("id") or body.get("passo") or "").strip()
                    direcao = str(body.get("direcao") or "descer").strip()
                    dados = calibracao_shopee.mover_passo(passo_id, direcao)
                    self._json({
                        "ok": True,
                        **dados,
                        "passos": calibracao_shopee.obter_passos_dict(dados),
                        "passos_lista": dados.get("passos", []),
                    })
                    return True
                if acao == "restaurar":
                    dados = calibracao_shopee.restaurar_passos_padrao()
                    self._json({
                        "ok": True,
                        **dados,
                        "passos": calibracao_shopee.obter_passos_dict(dados),
                        "passos_lista": dados.get("passos", []),
                    })
                    return True

                zona, tela = body.get("zona"), None
                if zona is not None:
                    if any(it["status"] in {"transferindo", "executando"} for it in shopee_usb.listar()):
                        raise ValueError("Aguarde a postagem atual terminar antes de calibrar.")
                    estado = calibracao_shopee.estado_tela(shopee_usb._serial())
                    if not estado["shopee"]:
                        raise ValueError("Deixe a Shopee em primeiro plano no Android para salvar a área.")
                    tela = estado["tela"]
                dados = calibracao_shopee.salvar(str(body.get("passo") or ""), tela, zona)
                self._json({
                    "ok": True,
                    **dados,
                    "passos": calibracao_shopee.obter_passos_dict(dados),
                    "passos_lista": dados.get("passos", []),
                })
            except (ValueError, RuntimeError) as e:
                self._json({"ok": False, "erro": str(e)}, 400)
            return True

        if rota == "/api/shopee-usb":
            rel = str(body.get("video_rel") or "")
            acao = str(body.get("acao") or "")
            try:
                if acao in ("agendar", "publicar_agora"):
                    imediato = acao == "publicar_agora" or str(body.get("quando") or "").strip() == "agora"
                    item = shopee_usb.agendar(rel, str(body.get("quando") or ""), imediato=imediato)
                    self._json({"ok": True, "item": item})
                else:
                    shopee_usb.decidir(rel, acao)
                    self._json({"ok": True})
            except ValueError as e:
                self._json({"ok": False, "erro": str(e)}, 400)
            return True

        if rota in ("/api/celular/enviar", "/api/celular/mapear"):
            from fabrica import celular_adb
            if rota == "/api/celular/mapear":
                res = celular_adb.mapear_tela(RAIZ / "saida" / "celular" / "telas")
                _log(f"📸 Tela do celular mapeada: {Path(res['imagem']).name}")
                self._json(res)
                return True
            video = _resolver_em_saida(str(body.get("video_rel") or ""))
            if not video:
                self._json({"ok": False, "erro": "Vídeo não encontrado."}, 404)
                return True
            legenda = (video.parent / "legenda.txt").read_text(encoding="utf-8") if (video.parent / "legenda.txt").exists() else ""
            res = celular_adb.enviar_video(video, legenda, video.parent.name)
            _log(f"📲 Vídeo enviado para a galeria do celular pelo cabo: {res['no_celular']}")
            self._json(res)
            return True

        if rota in ("/api/tiktok/concluido", "/api/tiktok/cancelar"):
            video = _resolver_em_saida(str(body.get("video_rel") or ""))
            TIKTOK_PENDENTE.unlink(missing_ok=True)
            if rota == "/api/tiktok/cancelar" or not video:
                self._json({"ok": True})
                return True
            if body.get("rascunho"):
                # rascunho não é postagem: registra o estado para a fila não repetir
                appcel.registrar_status(video.parent.name, "rascunho", "Rascunho salvo no TikTok pelo PC", "tiktok")
                _CACHE.pop("videos", None)
                _log(f"📝 TikTok: rascunho salvo pelo TikTok Studio ({video.parent.name}). Publique pelo app do TikTok quando quiser.")
                self._json({"ok": True, "rascunho": True})
                return True
            st = publicador.verificar_e_confirmar_postagem(video_path=video, plataforma="tiktok", postado=True, url_post="")
            _CACHE.pop("videos", None)
            _log(f"✅ TikTok: {'agendado' if body.get('agendado') else 'publicado'} pelo TikTok Studio ({video.parent.name}).")
            resp = {"ok": True, "status_plataformas": st}
            if body.get("agendado"):
                from fabrica import agenda_tiktok as ag
                rel = str(body.get("video_rel") or "")
                ag.marcar(rel, "agendado", f"Agendado no TikTok para {body.get('quando') or ''}".strip())
                appcel.registrar_status(video.parent.name, "agendado", "Agendado no TikTok pelo PC", "tiktok")
                if body.get("continuar"):
                    prox = _agenda_enviar_proximo()
                    resp["proximo"] = bool(prox.get("ok"))  # a extensão abre o upload de novo
                    if not prox.get("ok"):
                        _log(f"🗓️ Agenda do TikTok: fim da sequência ({prox.get('erro')})")
            self._json(resp)
            return True

        if rota in ("/api/estudio/exportar", "/api/estudio/resetar"):
            video = _resolver_em_saida(str(body.get("video") or ""))
            if not video or video.name != "video_final.mp4" or not _dentro_de(video, RAIZ / "saida" / "flow"):
                self._json({"ok": False, "erro": "Vídeo do Google Flow não encontrado."}, 404)
                return True
            pasta = video.parent
            if rota == "/api/estudio/resetar":
                dados = editor_video.ler_edicao(pasta)
                dados.pop("timeline", None)
                editor_video.salvar_edicao(pasta, dados)
                self._json({"ok": True})
                return True
            pasta_clipes = pasta / jornada.PASTA_CLIPES
            clipes = sorted(pasta_clipes.glob("*.mp4"), key=lambda p: (len(p.stem), p.stem))
            duracoes = {i: editor_video.duracao(c) for i, c in enumerate(clipes, start=1)}
            plano = editor_video.salvar_timeline(pasta, body.get("timeline") or {}, duracoes)
            (pasta / jornada.REVISAO_ARQ).unlink(missing_ok=True)
            _CACHE.pop("videos", None)
            if not _rodar_em_background(f"Exportar do Estúdio ({pasta.name})", _cmd_montar(pasta.name) + ["--remontar"]):
                self._json({"ok": False, "erro": "Já existe uma tarefa rodando. Espere terminar e exporte de novo."}, 409)
                return True
            total = round(sum(c["fim"] - c["inicio"] for c in plano["clipes"]), 1)
            _log(f"🎬 Estúdio: exportando {pasta.name} ({len(plano['clipes'])} clipes, ~{total}s).")
            self._json({"ok": True, "duracao_prevista": total})
            return True

        if rota in ("/api/editor/final", "/api/editor/desfazer", "/api/editor/cenas"):
            video = _resolver_em_saida(str(body.get("video_rel") or ""))
            if not video or video.name != "video_final.mp4":
                self._json({"ok": False, "erro": "Vídeo não encontrado."}, 404)
                return True
            pasta = video.parent
            if _TAREFA_ATIVA["rodando"]:
                self._json({"ok": False, "erro": "Espere a tarefa atual terminar (barra 'trabalhando…')."}, 409)
                return True
            (pasta / jornada.REVISAO_ARQ).unlink(missing_ok=True)  # vídeo mudou: revisar de novo
            _CACHE.pop("videos", None)
            if rota == "/api/editor/final":
                res = editor_video.editar_final(video, body.get("inicio", 0), body.get("fim"), bool(body.get("suavizar", True)))
                _log(f"✂️ Vídeo final cortado: {res['duracao']}s (original {res['original']}s).")
                self._json(res)
            elif rota == "/api/editor/desfazer":
                res = editor_video.desfazer_final(video)
                _log("↩️ Cortes do vídeo final desfeitos.")
                self._json(res)
            else:
                if not _dentro_de(pasta, RAIZ / "saida" / "flow"):
                    self._json({"ok": False, "erro": "Ajuste por cena só existe para vídeos do Google Flow."}, 422)
                    return True
                cenas = editor_video.salvar_cenas(pasta, body.get("cenas") or [])
                cmd = _cmd_montar(pasta.name) + ["--remontar"]
                if not _rodar_em_background(f"Remontar com os cortes ({pasta.name})", cmd):
                    self._json({"ok": False, "erro": "Já existe uma tarefa rodando."}, 409)
                    return True
                _log(f"✂️ Remontando {pasta.name} com {len(cenas)} cena(s) ajustada(s).")
                self._json({"ok": True, "cenas": cenas})
            return True

        if rota == "/api/radar/atualizar":
            iniciou = _iniciar_coleta_radar(str(body.get("nicho") or ""), manual=True)
            self._json({"ok": True, "iniciou": iniciou, "mensagem": "Coletando…" if iniciou else "Já está coletando."})
            return True

        if rota == "/api/radar/candidatos":
            itens = body.get("itens") if isinstance(body.get("itens"), list) else []
            res = tendencias.registrar(itens[:200], "Extensão · " + str(body.get("pagina") or "Shopee")[:40])
            tendencias.anotar_extensao(len(itens))
            _EXT_CONTATO["ts"] = time.time()
            pagina = str(body.get("pagina") or "")
            if itens:
                _log(f"📡 Radar: {len(itens)} produtos lidos pela extensão em {pagina[:50]} ({res['novos']} novos).")
            else:
                _log(f"⚠️ Radar: nenhum produto em '{pagina[:80]}'. Se a Shopee pediu login/verificação, entre na sua conta da Shopee no Chrome.")
            self._json(res)
            return True

        if rota == "/api/radar/descartar":
            ok = tendencias.descartar(str(body.get("id") or ""), not body.get("desfazer"))
            self._json({"ok": ok}, 200 if ok else 404)
            return True

        if rota == "/api/radar/usar":
            c = tendencias.obter(str(body.get("id") or ""))
            if not c:
                self._json({"ok": False, "erro": "Produto do radar não encontrado."}, 404)
                return True
            if not c.get("foto"):
                self._json({"ok": False, "erro": "Esse item não tem foto. Abra o anúncio e cadastre pela Central Simples."}, 422)
                return True
            link = c.get("link") or ""
            cfg = cfgmod.carregar()
            if link and cfg.shopee_app_id and cfg.shopee_secret:
                try:
                    from fabrica import shopee as shopee_api
                    link = shopee_api.gerar_link(cfg.shopee_app_id, cfg.shopee_secret, link, ["radar"]) or link
                except Exception as exc:  # noqa: BLE001 - sem link próprio o produto ainda é cadastrado
                    _log(f"⚠️ Radar: não consegui gerar seu link de afiliado ({str(exc)[:100]}).")
            corpo = {
                "produto": c.get("produto", "").strip()[:180],
                "link": link or c.get("link_busca", ""),
                "link_anuncio": c.get("link", ""),
                "foto": c.get("foto", ""),
                "preco": f"{c['preco']:.2f}".replace(".", ",") if c.get("preco") else "",
                "detalhes": f"Radar: {', '.join(tendencias.metricas(c)['motivos'])}",
            }
            _log(f"➕ Radar → produto '{corpo['produto'][:50]}' enviado para a Central Simples.")
            tendencias.marcar_usado(c["id"])
            return self._rotas_jornada("/api/produto/salvar", corpo, py)

        if rota == "/api/jornada/produto_ativo":
            _salvar_preferencias({"produtoAtivo": str(body.get("id") or "").strip()})
            self._json({"ok": True})
            return True

        if rota == "/api/produto/salvar":
            nome = str(body.get("produto") or "").strip()
            link_colado = str(body.get("link") or "").strip()
            link_anuncio = str(body.get("link_anuncio") or "").strip() or link_colado
            foto = str(body.get("foto") or "").strip()
            id_original = str(body.get("id_original") or "").strip()
            if not nome:
                self._json({"ok": False, "erro": "Informe o nome do produto."}, 400)
                return True
            if not foto:
                self._json({"ok": False, "erro": "Falta a foto real do produto. Clique em 'Ler dados do anúncio' ou cole o endereço da imagem."}, 400)
                return True
            if jornada._FOTO_SUSPEITA.search(foto):
                self._json({"ok": False, "erro": "Essa imagem é um selo/ícone da Shopee, não o produto. Capture de novo com a extensão atualizada ou cole a imagem grande do anúncio."}, 422)
                return True
            if re.match(r"^https?://", foto, flags=re.I):
                foto_url = re.sub(r"_tn(?=$|[?#])", "", foto)  # miniatura -> imagem grande
                foto_local = radar_virais.baixar_foto_real(foto_url, jornada.slug(nome)) or radar_virais.baixar_foto_real(foto, jornada.slug(nome))
                if not foto_local:
                    self._json({"ok": False, "erro": "Não consegui baixar essa foto. Confira se é a imagem do produto e tente de novo."}, 422)
                    return True
                foto = foto_local
            elif not (RAIZ / foto).is_file():
                self._json({"ok": False, "erro": "O arquivo da foto não existe na pasta do projeto."}, 422)
                return True
            link_af = link_colado if jornada.eh_link_afiliado(link_colado) else str(body.get("link_afiliado") or "").strip()
            linhas = planilha.ler(PLANILHA) if PLANILHA.exists() else []
            alvo_id = id_original or jornada.slug(nome)
            existente = next((l for l in linhas if jornada.slug(l.get("produto", "")) == alvo_id), None)
            dados = {
                "produto": nome,
                "preco": str(body.get("preco") or "").strip(),
                "dor": str(body.get("dor") or "").strip() or radar_virais.gerar_gancho_3s(nome, str(body.get("detalhes") or "")),
                "detalhes": str(body.get("detalhes") or "").strip()[:1500],
                "foto": foto,
                "link_shopee": link_anuncio,
                "link_afiliado": link_af,
                "link_afiliado_proprio": "1" if link_af else "",
                "data": datetime.now().strftime("%Y-%m-%d %H:%M"),
            }
            if existente:
                existente.update(dados)
                if existente.get("status") in {"", "erro", "pausado"}:
                    existente["status"] = "novo"
                _log(f"✏️ Produto atualizado: {nome}")
            else:
                nova = {c: "" for c in planilha.COLUNAS}
                nova.update(dados)
                nova.update({"status": "novo", "variacoes_feitas": "0"})
                linhas.insert(0, nova)
                _log(f"➕ Produto adicionado: {nome}")
            planilha.salvar(PLANILHA, linhas)
            _salvar_preferencias({"produtoAtivo": jornada.slug(nome)})
            self._json({"ok": True, "id": jornada.slug(nome), "link_afiliado_ok": bool(link_af)})
            return True

        if rota == "/api/produto/remover":
            pid = str(body.get("id") or "").strip()
            linhas = planilha.ler(PLANILHA) if PLANILHA.exists() else []
            restantes = [l for l in linhas if jornada.slug(l.get("produto", "")) != pid]
            if len(restantes) == len(linhas):
                self._json({"ok": False, "erro": "Produto não encontrado."}, 404)
                return True
            planilha.salvar(PLANILHA, restantes)
            _log(f"🗑️ Produto removido da lista (os vídeos em saida/ foram mantidos): {pid}")
            self._json({"ok": True})
            return True

        if rota == "/api/produto/gerar":
            pid = str(body.get("id") or "").strip()
            modo = str(body.get("modo") or "flow").strip()
            prod = next((p for p in jornada.listar_produtos() if p["id"] == pid), None)
            if not prod:
                self._json({"ok": False, "erro": "Produto não encontrado. Adicione-o primeiro."}, 404)
                return True
            if not prod["foto_ok"]:
                self._json({"ok": False, "erro": prod["foto_msg"]}, 422)
                return True
            _salvar_preferencias({"produtoAtivo": pid})
            if modo == "local":
                cmd = [py, "fabrica.py", "--zero-creditos", "--produto", pid]
                nome_tarefa = f"Gerar vídeo no PC ({prod['produto'][:40]})"
                on_finish = None
            else:
                cmd = [py, "fabrica.py", "--flow", "--produto", pid]
                nome_tarefa = f"Criar roteiro e prompts do Flow ({prod['produto'][:40]})"

                def on_finish(ok, _code, pid=pid):
                    if not ok:
                        return
                    pasta = _pasta_flow_do_produto(pid)
                    if pasta:
                        res = _iniciar_sessao_flow(pasta)
                        _log("▶ Roteiro pronto. Clique em 'Gerar no Google Flow' na Central: a extensão faz o resto sozinha." if res.get("ok") else f"⚠️ {res.get('erro')}")
            if body.get("nova"):
                cmd.append("--nova-variacao")
            if not _rodar_em_background(nome_tarefa, cmd, on_finish=on_finish):
                self._json({"ok": False, "erro": "Já existe uma tarefa rodando. Aguarde terminar (veja 'Atividade')."}, 409)
                return True
            self._json({"ok": True})
            return True

        if rota == "/api/flow/iniciar_produto":
            pid = str(body.get("id") or "").strip()
            pasta = _pasta_flow_do_produto(pid) if pid else None
            if not pasta:
                self._json({"ok": False, "erro": "Este produto ainda não tem roteiro do Flow. Clique em 'Criar roteiro e prompts'."}, 404)
                return True
            _salvar_preferencias({"produtoAtivo": pid})
            res = _iniciar_sessao_flow(pasta, auto=bool(body.get("auto", True)))
            sess = res.get("session") or {}
            cenas_s = sess.get("scenes") or []
            idx_atual = int(sess.get("current_scene", 0))
            if res.get("ok") and 0 <= idx_atual < len(cenas_s) and cenas_s[idx_atual].get("state") == "erro":
                # "Tentar de novo": devolve a cena travada/falha para a fila do piloto automático.
                res = {**res, "session": flow_session.registrar_evento(sess["session_id"], "retry_cena", scene_idx=idx_atual)["session"]}
            if res.get("ok") and res.get("session", {}).get("auto"):
                _log(f"🤖 Piloto automático do Flow ligado para {pasta.name}: a extensão vai gerar cada cena sozinha.")
            self._json(res)
            return True

        if rota == "/api/flow/clipe_enviar":
            # A extensão baixa o vídeo pronto direto da página do Flow e manda
            # para cá: não depende da pasta Downloads nem de clicar em Download.
            sessao = flow_session.carregar(str(body.get("session_id") or "").strip() or None)
            if not sessao or sessao.get("status") in flow_session.TERMINAL_SESSION_STATES:
                self._json({"ok": False, "erro": "Nenhuma fila ativa para receber o clipe."}, 409)
                return True
            alvo = RAIZ / "saida" / "flow" / str(sessao.get("projeto_id", ""))
            if not _dentro_de(alvo, RAIZ / "saida" / "flow") or not alvo.exists():
                self._json({"ok": False, "erro": "Pacote do Flow da fila não existe mais."}, 404)
                return True
            cena_idx = int(body.get("scene_idx", sessao.get("current_scene", 0)))
            if cena_idx < len(sessao.get("scenes", [])) and sessao["scenes"][cena_idx].get("state") == "capturado":
                self._json({"ok": True, "idempotente": True, "session": sessao})
                return True
            try:
                dados = base64.b64decode(str(body.get("video_b64") or ""), validate=False)
            except Exception:
                dados = b""
            if len(dados) < 30_000:
                self._json({"ok": False, "erro": "Arquivo de vídeo vazio ou incompleto."}, 422)
                return True
            recebidos = alvo / "_recebidos_flow"
            recebidos.mkdir(parents=True, exist_ok=True)
            arq = recebidos / f"cena{cena_idx + 1}_{int(time.time())}.mp4"
            arq.write_bytes(dados)
            _EXT_CONTATO["ts"] = time.time()
            res = _importar_clipe_na_sessao(sessao, alvo, arq, cena_idx)
            self._json(res, 200 if res.get("ok") else 422)
            return True

        if rota == "/api/flow/copiar_cena":
            projeto_id = str(body.get("projeto_id") or "").strip()
            cena_idx = max(0, int(body.get("cena_idx", 0)))
            pasta = RAIZ / "saida" / "flow" / projeto_id
            if not projeto_id or not _dentro_de(pasta, RAIZ / "saida" / "flow") or not (pasta / "roteiro.json").exists():
                self._json({"ok": False, "erro": "Pacote do Flow não encontrado."}, 404)
                return True
            cenas = json.loads((pasta / "roteiro.json").read_text(encoding="utf-8")).get("cenas", [])
            prompt = cenas[cena_idx].get("prompt_veo", "") if cena_idx < len(cenas) else ""
            desktop.copiar_texto(prompt)
            fotos = list(pasta.glob("foto_produto.*"))
            if fotos:
                _colocar_no_topo_downloads(fotos[0], f"00_FOTO_PRODUTO_FLOW{fotos[0].suffix.lower()}")
            self._json({"ok": True, "prompt": prompt})
            return True

        if rota == "/api/montar":
            pid = str(body.get("id") or "").strip()
            pasta = _pasta_flow_do_produto(pid) if pid else None
            projeto_id = str(body.get("projeto_id") or "").strip()
            if not pasta and projeto_id:
                cand = RAIZ / "saida" / "flow" / projeto_id
                pasta = cand if _dentro_de(cand, RAIZ / "saida" / "flow") and cand.exists() else None
            if not pasta:
                self._json({"ok": False, "erro": "Nenhum pacote do Flow para montar."}, 404)
                return True
            sessao = flow_session.carregar()
            sid = ""
            if sessao and sessao.get("projeto_id") == pasta.name and sessao.get("status") not in flow_session.TERMINAL_SESSION_STATES:
                sid = sessao["session_id"]
            # Clique do usuário = monta de novo (ex.: trocou o áudio). O vídeo novo precisa
            # ser revisado outra vez, então a aprovação antiga é desfeita.
            cmd = [py, "fabrica.py", "--montar", "--remontar", "--projeto-flow", pasta.name]
            if bool(body.get("dublar", _quer_dublar())):
                cmd.append("--dublar")
            if (pasta / "video_final.mp4").exists():
                (pasta / jornada.REVISAO_ARQ).unlink(missing_ok=True)
            _log("🔊 Áudio da montagem: " + ("voz narrada pela Central" if "--dublar" in cmd else "áudio original do Flow (Veo)"))

            def fim(ok, _code, sid=sid):
                if sid:
                    try:
                        flow_session.registrar_evento(sid, "montagem_concluida" if ok else "montagem_erro",
                                                      detalhe="Montagem finalizada" if ok else "A montagem retornou erro.")
                    except ValueError:
                        pass
            if not _rodar_em_background(f"Montagem do vídeo ({pasta.name})", cmd, on_finish=fim):
                self._json({"ok": False, "erro": "Já existe uma tarefa rodando. Aguarde terminar."}, 409)
                return True
            if sid:
                try:
                    flow_session.registrar_evento(sid, "montagem_iniciada")  # evita montagem dupla pelo Auto-Watcher
                except ValueError:
                    pass
            self._json({"ok": True})
            return True

        if rota == "/api/video/revisar":
            pasta = _resolver_em_saida(str(body.get("video_rel") or body.get("pasta") or ""))
            if not pasta:
                self._json({"ok": False, "erro": "Vídeo não encontrado."}, 404)
                return True
            pasta = pasta.parent if pasta.is_file() else pasta
            dados = {"aprovado": body.get("aprovado") is True, "nota": str(body.get("nota") or "")[:500],
                     "data": datetime.now().strftime("%Y-%m-%d %H:%M")}
            with shopee_usb.LOCK:
                if dados["aprovado"]:
                    video = shopee_usb.video_final(str(pasta / "video_final.mp4"))
                    if body.get("video_mtime") is not None and body["video_mtime"] != video.stat().st_mtime:
                        self._json({"ok": False, "erro": "O vídeo mudou. Assista à versão atual e aprove novamente."}, 409)
                        return True
                if body.get("legenda") is not None:
                    (pasta / "legenda.txt").write_text(str(body.get("legenda"))[:2200], encoding="utf-8")
                if dados["aprovado"]:
                    dados["shopee_usb"] = shopee_usb.assinatura(video)
                revisao = pasta / jornada.REVISAO_ARQ
                tmp = revisao.with_suffix(".tmp")
                tmp.write_text(json.dumps(dados, ensure_ascii=False, indent=2), encoding="utf-8")
                tmp.replace(revisao)
            _log(f"👀 Revisão {'aprovada' if dados['aprovado'] else 'reaberta'}: {pasta.name}")
            self._json({"ok": True})
            return True

        if rota == "/api/abrir_pasta_video":
            pasta = _resolver_em_saida(str(body.get("video_rel") or ""))
            if not pasta:
                self._json({"ok": False, "erro": "Vídeo não encontrado."}, 404)
                return True
            alvo = pasta if pasta.is_file() else pasta / "video_final.mp4"
            desktop.abrir_pasta(alvo.parent)
            self._json({"ok": True})
            return True

        return False

    def do_POST(self) -> None:
        parsed = urllib.parse.urlparse(self.path)
        rota = parsed.path
        try:
            if self._rotas_app_celular("POST", rota, parsed):
                return
        except Exception as exc:  # noqa: BLE001 - nunca derruba a conexão do celular sem resposta
            import traceback
            _log(f"✖ Rota do celular {rota} falhou: {exc} | {traceback.format_exc().splitlines()[-3:]}")
            self._json({"ok": False, "erro": f"Erro na Central: {exc}"}, 500)
            return
        if not self._cliente_local() or not self._origem_permitida():
            self._json({"ok": False, "erro": "Ação bloqueada: só a Central neste PC (ou a extensão) pode executar comandos."}, 403)
            return
        if rota in {"/api/calibrar-shopee", "/api/shopee-usb", "/api/video/revisar"}:
            origem = self.headers.get("Origin")
            host = self.headers.get("Host", "")
            if origem is not None and (origem != f"http://{host}" or
                    urllib.parse.urlparse(origem).hostname not in {"127.0.0.1", "localhost", "::1"}):
                self._json({"ok": False, "erro": "Abra a Central neste computador para revisar ou agendar."}, 403)
                return
        try:
            body = self._ler_body_json()
            if not isinstance(body, dict):
                raise ValueError("o corpo precisa ser um objeto JSON")
        except Exception as e:
            self._json({"ok": False, "erro": f"JSON inválido: {e}"}, 400)
            return
        if rota in {"/api/produto/capturado", "/api/flow/sessao/evento", "/api/flow/selecionar_projeto"}:
            _EXT_CONTATO["ts"] = time.time()

        py = sys.executable

        try:
            if self._rotas_agenda(rota, body):
                return
            if self._rotas_jornada(rota, body, py):
                return
        except Exception as exc:  # noqa: BLE001
            _log(f"✖ Erro em {rota}: {exc}")
            self._json({"ok": False, "erro": str(exc)[:300]}, 500)
            return

        if rota == "/api/executar":
            acao = body.get("acao", "")
            loop = bool(body.get("loop", False))
            variacoes = max(1, int(body.get("variacoes", 1)))
            limite = max(1, int(body.get("limite", 1)))

            if acao == "teste_rapido":
                cmd = [py, "fabrica.py", "--teste", "--variacoes", str(variacoes), "--limite", str(limite)]
                if loop:
                    cmd.append("--loop")
                iniciou = _rodar_em_background("Simulação Rápida (--teste)", cmd)
            elif acao == "zero_creditos":
                cmd = [py, "fabrica.py", "--zero-creditos", "--variacoes", str(variacoes), "--limite", str(limite)]
                if loop:
                    cmd.append("--loop")
                if not _ler_env_dict().get("GEMINI_API_KEY"):
                    cmd.append("--teste")
                iniciou = _rodar_em_background("Gerar Vídeo Zero Créditos (Foto + Voz Neural + Karaoke)", cmd)
            elif acao == "gerar_flow":
                cmd = [py, "fabrica.py", "--flow", "--variacoes", str(variacoes), "--limite", str(limite)]
                if loop:
                    cmd.append("--loop")
                iniciou = _rodar_em_background("Gerar Roteiros + Prompts Flow", cmd)
            elif acao == "montar_flow":
                cmd = [py, "fabrica.py", "--montar"]
                if body.get("dublar"):
                    cmd.append("--dublar")
                iniciou = _rodar_em_background("Montar Vídeos do Flow" + (" + Dublar VoiceStudio" if body.get("dublar") else ""), cmd)
            elif acao == "gerar_api":
                cmd = [py, "fabrica.py", "-y", "--variacoes", str(variacoes), "--limite", str(limite)]
                if loop:
                    cmd.append("--loop")
                iniciou = _rodar_em_background("Gerar Vídeos via API Veo", cmd)
            elif acao == "piloto_automatico":
                modo_auto = str(body.get("modo") or "zero-creditos").strip().lower()
                if modo_auto not in {"zero-creditos", "flow", "api"}:
                    modo_auto = "zero-creditos"
                cmd = [py, "automatico.py", "--modo", modo_auto, "--limite", str(limite)]
                if loop:
                    cmd.append("--loop")
                if body.get("teste"):
                    cmd.append("--teste")
                iniciou = _rodar_em_background(f"Piloto Automático ({modo_auto})", cmd)
            else:
                self._json({"ok": False, "erro": f"Ação desconhecida: {acao}"}, 400)
                return

            if not iniciou:
                self._json({"ok": False, "erro": "Já existe uma tarefa rodando. Aguarde terminar."}, 409)
                return
            self._json({"ok": True})
            return

        if rota == "/api/minerar":
            modo = body.get("modo", "radar")
            valor = (body.get("valor") or "").strip()
            qtd = max(1, int(body.get("quantidade", 3)))
            if modo == "radar":
                termo_radar = valor or "todos"
                cmd = [py, "minerar.py", "--radar", termo_radar, "-n", str(qtd)]
                nome = f"Radar Virais (Scrapling + fontes públicas: {termo_radar})"
            elif not valor:
                self._json({"ok": False, "erro": "Informe a URL ou o nicho/palavra-chave."}, 400)
                return
            elif modo == "url":
                cmd = [py, "minerar.py", "--url", valor]
                nome = f"Minerar URL c/ Scrapling ({valor[:35]}...)"
            elif modo == "shopee":
                cmd = [py, "minerar.py", "--shopee", valor, "-n", str(qtd)]
                nome = f"Minerar Shopee API ({valor})"
            else:
                cmd = [py, "minerar.py", "--ia", valor, "-n", str(qtd)]
                nome = f"Minerar Virais com IA ({valor})"
            if not _rodar_em_background(nome, cmd):
                self._json({"ok": False, "erro": "Já existe uma tarefa rodando."}, 409)
                return
            self._json({"ok": True})
            return

        if rota == "/api/produtos/enriquecer_links":
            limite = max(1, min(100, int(body.get("quantidade", 50))))
            cmd = [py, "minerar.py", "--enriquecer-links", "-n", str(limite)]
            if not _rodar_em_background("Completar links Shopee automaticamente", cmd):
                self._json({"ok": False, "erro": "Já existe uma tarefa rodando. Aguarde terminar."}, 409)
                return
            self._json({"ok": True, "mensagem": "A Central está completando os links pela Open API da Shopee."})
            return

        if rota == "/api/produto/adicionar":
            linhas = planilha.ler(PLANILHA) if PLANILHA.exists() else []
            nova = {c: "" for c in planilha.COLUNAS}
            nova.update({
                "produto": (body.get("produto") or "").strip(),
                "preco": (body.get("preco") or "").strip(),
                "dor": (body.get("dor") or "").strip(),
                "detalhes": (body.get("detalhes") or "").strip(),
                "foto": (body.get("foto") or "").strip(),
                "link_shopee": (body.get("link_shopee") or "").strip(),
                # Só é "link afiliado próprio" se for de fato um link de afiliado
                # (s.shopee.com.br / utm de afiliados). Link comum do anúncio não gera comissão.
                "link_afiliado": (body.get("link_afiliado") or "").strip() if jornada.eh_link_afiliado(body.get("link_afiliado") or "") else "",
                "link_afiliado_proprio": "1" if jornada.eh_link_afiliado(body.get("link_afiliado") or "") else "",
                "status": "novo",
                "variacoes_feitas": "0",
                "data": datetime.now().strftime("%Y-%m-%d %H:%M"),
            })
            if not nova["produto"]:
                self._json({"ok": False, "erro": "Nome do produto é obrigatório."}, 400)
                return
            if not nova["foto"]:
                self._json({"ok": False, "erro": "Foto real do produto é obrigatória. Capture o anúncio ou informe uma imagem antes de cadastrar."}, 400)
                return
            if jornada._FOTO_SUSPEITA.search(nova["foto"]):
                self._json({"ok": False, "erro": "Essa imagem é um selo/ícone da Shopee, não o produto. Recarregue a extensão e capture de novo."}, 422)
                return
            link_shopee = nova["link_shopee"]
            parsed_link = urllib.parse.urlparse(link_shopee)
            if not link_shopee or parsed_link.scheme not in ("http", "https") or not parsed_link.netloc:
                self._json({"ok": False, "erro": "Cole o link http(s) do anúncio Shopee. O link afiliado será gerado pela sua conta."}, 400)
                return
            if re.match(r"^https?://", nova["foto"], flags=re.I):
                foto_local = radar_virais.baixar_foto_real(nova["foto"], nova["produto"])
                if not foto_local:
                    self._json({"ok": False, "erro": "Não consegui baixar essa foto. Confirme que é a imagem do produto e tente capturar novamente."}, 422)
                    return
                nova["foto"] = foto_local
            elif not (RAIZ / nova["foto"]).is_file():
                self._json({"ok": False, "erro": "O caminho da foto não existe na pasta do projeto."}, 422)
                return
            linhas.insert(0, nova)
            planilha.salvar(PLANILHA, linhas)
            _log(f"➕ Produto adicionado na fila: {nova['produto']}")
            self._json({"ok": True})
            return

        if rota == "/api/produto/preencher":
            try:
                dados = radar_virais.preencher_produto_por_link(str(body.get("url") or ""))
                item_id = str(dados.get("item_id") or "")
                if item_id:
                    # Uma nova captura deve começar limpa; não reutilize preço/imagem
                    # de uma leitura anterior do mesmo anúncio.
                    with _LOCK:
                        _PRODUTOS_CAPTURADOS.pop(item_id, None)
                self._json(dados)
            except ValueError as exc:
                self._json({"ok": False, "erro": str(exc)}, 400)
            except Exception as exc:  # noqa: BLE001
                self._json({"ok": False, "erro": f"Falha ao consultar o anúncio: {str(exc)[:180]}"}, 502)
            return

        if rota == "/api/produto/capturado":
            shop_id = str(body.get("shop_id") or "").strip()
            item_id = str(body.get("item_id") or "").strip()
            if not (shop_id.isdigit() and item_id.isdigit()):
                self._json({"ok": False, "erro": "IDs do anúncio Shopee inválidos."}, 400)
                return
            imagem = str(body.get("foto_url") or "").strip()
            if imagem and urllib.parse.urlparse(imagem).scheme not in {"https", "http"}:
                imagem = ""
            if imagem and jornada._FOTO_SUSPEITA.search(imagem):
                imagem = ""  # selo/ícone da interface Shopee, nunca a foto do produto
            imagem = re.sub(r"_tn(?=$|[?#])", "", imagem)  # miniatura -> imagem grande
            dados_capturados = {
                "captura_versao": str(body.get("captura_versao") or "").strip()[:16],
                "shop_id": shop_id,
                "item_id": item_id,
                "produto": str(body.get("produto") or "").strip()[:240],
                "preco": str(body.get("preco") or "").strip()[:32],
                "detalhes": str(body.get("detalhes") or "").strip()[:1000],
                "dor": radar_virais.gerar_gancho_3s(
                    str(body.get("produto") or "").strip(),
                    str(body.get("detalhes") or "").strip(),
                ),
                "foto_url": imagem[:2000],
                "campos_encontrados": [str(x)[:32] for x in body.get("campos_encontrados", []) if x][:8],
                "capturado_em": time.time(),
            }
            if not (dados_capturados["produto"] or dados_capturados["preco"] or dados_capturados["foto_url"]):
                self._json({"ok": False, "erro": "Não encontrei dados do produto renderizados nesta página. Verifique se o anúncio abriu sem tela de verificação."}, 422)
                return
            with _LOCK:
                _PRODUTOS_CAPTURADOS[item_id] = dados_capturados
            self._json({"ok": True, "produto": dados_capturados})
            return

        if rota == "/api/produto/status":
            idx = int(body.get("index", -1))
            novo_status = (body.get("status") or "novo").strip()
            linhas = planilha.ler(PLANILHA) if PLANILHA.exists() else []
            if 0 <= idx < len(linhas):
                linhas[idx]["status"] = novo_status
                planilha.salvar(PLANILHA, linhas)
                _log(f"↻ Status de '{linhas[idx]['produto']}' alterado para '{novo_status}'.")
                self._json({"ok": True})
                return
            self._json({"ok": False, "erro": "Índice inválido."}, 400)
            return

        if rota == "/api/publicar":
            canal = body.get("canal", "studio")
            video_path = Path(body.get("video_path", ""))
            if not video_path.is_absolute():
                video_path = RAIZ / video_path
            video_path = video_path.resolve()
            forcar = bool(body.get("forcar", False))
            escudo = publicador.status_escudo_antiban()
            # O limite de cadência protege a conta NOVA do TikTok. Abrir o
            # assistente da Shopee/WhatsApp não publica nada no TikTok.
            canal_tiktok = canal in {"studio", "api_inbox", "api_direto"}
            if canal_tiktok and not escudo["pode_postar"] and not forcar:
                self._json({"ok": False, "erro": f"Escudo Anti-Ban ativo: {escudo['motivo_bloqueio']}"}, 429)
                return
            if not _dentro_de(video_path, RAIZ / "saida") or not video_path.is_file():
                self._json({"ok": False, "erro": f"Vídeo não encontrado: {video_path}"}, 404)
                return
            legenda_arq = video_path.parent / "legenda.txt"
            legenda = legenda_arq.read_text(encoding="utf-8") if legenda_arq.exists() else ""
            cfg = cfgmod.carregar()
            try:
                if canal == "studio":
                    # Cópia num lugar FÁCIL de achar (Área de Trabalho) + pedido para a extensão
                    # preencher o TikTok Studio sozinha (vídeo, legenda e rótulo de IA).
                    copia = _copiar_para_postar(video_path)
                    _salvar_pendente_tiktok(video_path, legenda)
                    res = publicador.abrir_assistente_studio(copia or video_path, legenda)
                    res["arquivo"] = str(copia or video_path)
                    res["pasta"] = str((copia or video_path).parent)
                    capa_p = video_path.parent / "capa_9x16.png"
                    if capa_p.exists():
                        res["download_capa"] = _colocar_no_topo_downloads(capa_p, f"00_CAPA_9x16_{video_path.parent.name}.png")
                    _log(f"🚀 Assistente TikTok Studio PC aberto para {video_path.parent.name} (legenda no Ctrl+V + MP4 e Capa no topo dos Downloads).")
                elif canal == "shopee_pc":
                    nome_produto = ""
                    produto_arq = video_path.parent / "produto.json"
                    if produto_arq.exists():
                        try:
                            nome_produto = str(json.loads(produto_arq.read_text(encoding="utf-8")).get("produto") or "")
                        except Exception:
                            nome_produto = ""
                    res = publicador.abrir_assistente_shopee_pc(video_path, legenda, nome_produto)
                    dl_mp4 = _colocar_no_topo_downloads(video_path, f"00_VIDEO_PRONTO_{video_path.parent.name}.mp4")
                    res["download_topo"] = dl_mp4
                    _log(f"🛍️ Central Shopee Afiliados PC aberta para {video_path.parent.name} (legenda no Ctrl+V + MP4 no topo dos Downloads).")
                elif canal in ("whatsapp", "zap"):
                    res = publicador.enviar_video_whatsapp(cfg, video_path, legenda)
                    _log(f"💬 Vídeo {video_path.parent.name} enviado/aberto no WhatsApp! Link Wi-Fi Celular: {res.get('url_celular', '')}")
                elif canal == "telegram":
                    res = publicador.enviar_video_telegram(cfg.telegram_token, cfg.telegram_chat_id, video_path, legenda)
                    _log(f"📲 Vídeo {video_path.parent.name} enviado para o seu Telegram!")
                elif canal == "api_inbox":
                    res = publicador.enviar_tiktok_api_oficial(cfg.tiktok_access_token, video_path, legenda, modo_rascunho=True)
                    _log(f"📥 Vídeo enviado para os Rascunhos (Inbox) do app TikTok! ID: {res['publish_id']}")
                elif canal == "api_direto":
                    res = publicador.enviar_tiktok_api_oficial(cfg.tiktok_access_token, video_path, legenda, modo_rascunho=False)
                    _log(f"✅ Vídeo publicado via API Oficial TikTok (is_aigc=True)! ID: {res['publish_id']}")
                else:
                    self._json({"ok": False, "erro": "Canal desconhecido"}, 400)
                    return
                self._json({"ok": True, "resultado": res})
            except Exception as e:
                _log(f"✖ Erro ao publicar ({canal}): {e}")
                self._json({"ok": False, "erro": str(e)}, 500)
            return

        if rota == "/api/flow/abrir_pasta":
            caminho_raw = (body.get("caminho") or "").strip()
            if caminho_raw:
                caminho = Path(caminho_raw)
                if not caminho.is_absolute():
                    caminho = RAIZ / caminho
            else:
                caminho = RAIZ / "saida" / "flow"
            if not _dentro_de(caminho, RAIZ):
                self._json({"ok": False, "erro": "Caminho fora da pasta do projeto."}, 403)
                return
            if not caminho.exists():
                caminho = RAIZ / "saida" / "flow"
            caminho.mkdir(parents=True, exist_ok=True)
            if not body.get("somente_site"):
                desktop.abrir_pasta(caminho)
            if body.get("abrir_site"):
                _abrir_janela_flow_nativa()
            _log(f"📂 Pasta aberta no gerenciador de arquivos: {caminho.name}")
            self._json({"ok": True, "caminho": str(caminho)})
            return

        if rota == "/api/flow/selecionar_projeto":
            projeto_id = (body.get("projeto_id") or "").strip()
            cena_idx = max(0, int(body.get("cena_idx", 0)))
            pasta_flow = RAIZ / "saida" / "flow"
            alvo = (pasta_flow / projeto_id) if projeto_id else None
            if alvo and alvo.exists():
                sessao_atual = flow_session.carregar()
                if not sessao_atual or sessao_atual.get("projeto_id") != alvo.name:
                    try:
                        rot = json.loads((alvo / "roteiro.json").read_text(encoding="utf-8")) if (alvo / "roteiro.json").exists() else {}
                        sessao_atual = flow_session.iniciar(alvo.name, len(rot.get("cenas", [])) or 1, rot.get("cenas", []))["session"]
                    except Exception:
                        sessao_atual = None
                _WATCHER_FLOW["ativo"] = True
                _WATCHER_FLOW["projeto_id"] = alvo.name
                _WATCHER_FLOW["session_id"] = (sessao_atual or {}).get("session_id", "")
                _WATCHER_FLOW["cena_idx"] = cena_idx
                _WATCHER_FLOW["desde"] = (sessao_atual or {}).get("started_at_epoch", time.time())
                fotos = list(alvo.glob("foto_produto.*"))
                if fotos:
                    _colocar_no_topo_downloads(fotos[0], f"00_FOTO_PRODUTO_FLOW{fotos[0].suffix.lower()}")
                _log(f"📦 [Auto-Pilot Flow] Projeto ativo alterado para '{alvo.name}' (Cena {cena_idx + 1})")
                self._json({"ok": True, "projeto_id": alvo.name, "cena_idx": cena_idx})
            else:
                self._json({"ok": False, "erro": "Projeto não encontrado."}, 404)
            return

        if rota == "/api/flow/acionar_cena":
            projeto_id = (body.get("projeto_id") or "").strip()
            cena_idx = max(0, int(body.get("cena_idx", 0)))
            abrir_site = bool(body.get("abrir_site", True))
            abrir_pasta = bool(body.get("abrir_pasta", True))

            pasta_flow = RAIZ / "saida" / "flow"
            alvo_proj = (pasta_flow / projeto_id) if projeto_id else None
            if not alvo_proj or not alvo_proj.exists():
                projs = _pastas_flow_validas()
                if not projs:
                    self._json({"ok": False, "erro": "Nenhum pacote Google Flow encontrado. Clique primeiro em '🎬 Preparar Pacote Google Flow'."}, 404)
                    return
                alvo_proj = projs[0]

            rot_arq = alvo_proj / "roteiro.json"
            prompt_veo = ""
            if rot_arq.exists():
                try:
                    rot = json.loads(rot_arq.read_text(encoding="utf-8"))
                    cenas = rot.get("cenas", [])
                    if 0 <= cena_idx < len(cenas):
                        prompt_veo = cenas[cena_idx].get("prompt_veo", "")
                    elif cenas:
                        prompt_veo = cenas[0].get("prompt_veo", "")
                except Exception:
                    pass

            fotos = list(alvo_proj.glob("foto_produto.*"))
            foto_str = str(fotos[0]) if fotos else str(alvo_proj)
            foto_dl = ""
            if fotos:
                foto_dl = _colocar_no_topo_downloads(fotos[0], f"00_FOTO_PRODUTO_FLOW{fotos[0].suffix.lower()}")
            copiou_os = desktop.copiar_texto(prompt_veo)

            if abrir_pasta:
                desktop.abrir_pasta(alvo_proj)

            modo_janela = ""
            if abrir_site:
                modo_janela = _abrir_janela_flow_nativa()

            _WATCHER_FLOW["ativo"] = True
            _WATCHER_FLOW["projeto_id"] = alvo_proj.name
            sessao_atual = flow_session.carregar()
            if not sessao_atual or sessao_atual.get("projeto_id") != alvo_proj.name:
                try:
                    rot_sessao = json.loads((alvo_proj / "roteiro.json").read_text(encoding="utf-8")) if (alvo_proj / "roteiro.json").exists() else {}
                    sessao_atual = flow_session.iniciar(alvo_proj.name, len(rot_sessao.get("cenas", [])) or 1, rot_sessao.get("cenas", []))["session"]
                except Exception:
                    sessao_atual = None
            _WATCHER_FLOW["session_id"] = (sessao_atual or {}).get("session_id", "")
            _WATCHER_FLOW["desde"] = (sessao_atual or {}).get("started_at_epoch", time.time())

            _log(
                f"🚀 [API Ponte Flow] Cena {cena_idx + 1} de '{alvo_proj.name}': "
                f"Prompt copiado pro Ctrl+V ({'OS OK' if copiou_os else 'Web'}) + "
                f"Foto 00_FOTO_PRODUTO_FLOW colocada no topo dos Downloads + Auto-Watcher ATIVO!"
            )
            self._json({
                "ok": True,
                "projeto_id": alvo_proj.name,
                "cena_idx": cena_idx,
                "prompt_copiado": prompt_veo,
                "foto_path": foto_str,
                "foto_download_topo": foto_dl,
                "modo_janela": modo_janela,
                "auto_watcher": True,
            })
            return

        if rota == "/api/flow/importar_download":
            projeto_id = (body.get("projeto_id") or "").strip()
            pasta_flow = RAIZ / "saida" / "flow"
            if projeto_id and (pasta_flow / projeto_id).exists():
                alvo_proj = pasta_flow / projeto_id
            else:
                projs = _pastas_flow_validas()
                if not projs:
                    self._json({"ok": False, "erro": "Crie um pacote Flow primeiro clicando no Passo 1."}, 404)
                    return
                alvo_proj = projs[0]

            pasta_downloads = desktop.pasta_usuario("DOWNLOAD", "Downloads")
            ext_v = {".mp4", ".mov", ".webm", ".mkv"}
            sessao = flow_session.carregar()
            if sessao and sessao.get("status") in {"encerrada", "concluida"}:
                sessao = None
            desde = float(sessao.get("started_at_epoch") or 0) if sessao else 0
            vistos = set(sessao.get("observed_files", [])) if sessao else set()
            candidatos = []
            if pasta_downloads.exists():
                for p in pasta_downloads.glob("*"):
                    try:
                        info = p.stat()
                    except OSError:
                        continue
                    if p.is_file() and p.suffix.lower() in ext_v and info.st_size >= 30_000 and (not sessao or info.st_mtime >= desde) and str(p) not in vistos:
                        candidatos.append(p)
            if not candidatos:
                self._json({"ok": False, "erro": "Nenhum download novo válido encontrado. Baixe o vídeo no Google Flow e tente novamente."}, 404)
                return

            mais_recente = min(candidatos, key=lambda p: p.stat().st_mtime)
            if not _arquivo_estavel(mais_recente):
                self._json({"ok": False, "erro": "O download ainda está sendo gravado. Tente novamente em alguns segundos."}, 409)
                return
            destino_nome = None
            sessao_da_pasta = sessao and sessao.get("projeto_id") == alvo_proj.name
            if sessao_da_pasta:
                cena_idx = int(sessao.get("current_scene", 0))
                destino_nome = f"{cena_idx + 1}.mp4"
            res_ver = flow_api_anything.verificar_tempo_e_salvar_clipe(
                mais_recente,
                alvo_proj,
                log_fn=_log,
                disparar_montagem=False,
                destino_nome=destino_nome,
                duracao_min_s=1.0,
                duracao_max_s=60.0,
            )
            if sessao_da_pasta:
                flow_session.marcar_arquivo_observado(sessao["session_id"], str(mais_recente))
                flow_session.registrar_evento(sessao["session_id"], "clip_capturado", scene_idx=int(sessao.get("current_scene", 0)), filename=destino_nome or "", duration_s=res_ver["duracao_s"], detalhe=f"{mais_recente.name} capturado manualmente")
                atualizada = flow_session.carregar(sessao["session_id"])
                if atualizada:
                    _WATCHER_FLOW["cena_idx"] = atualizada.get("current_scene", 0)
                if flow_session.precisa_montagem(atualizada):
                    flow_session.registrar_evento(sessao["session_id"], "montagem_iniciada")
                    cmd = [py, "fabrica.py", "--montar", "--projeto-flow", alvo_proj.name]
                    if bool(body.get("dublar", _quer_dublar())):
                        cmd.append("--dublar")
                    _rodar_em_background(f"Montar Vídeo Flow ({alvo_proj.name})", cmd)
            else:
                cmd = [py, "fabrica.py", "--montar"]
                if bool(body.get("dublar", _quer_dublar())):
                    cmd.append("--dublar")
                _rodar_em_background(f"Montar Vídeo Flow ({alvo_proj.name})", cmd)
            self._json({"ok": True, "arquivo_importado": mais_recente.name, "projeto": alvo_proj.name, "sessao": flow_session.carregar(sessao["session_id"]) if sessao_da_pasta else None})
            return

        if rota == "/api/flow/gerar_aqui":
            projeto_id = (body.get("projeto_id") or "").strip()
            pasta_flow = RAIZ / "saida" / "flow"
            alvo_proj = pasta_flow / projeto_id if projeto_id else None
            if not alvo_proj or not alvo_proj.exists():
                projs = _pastas_flow_validas()
                if not projs:
                    self._json({"ok": False, "erro": "Nenhum pacote Flow encontrado."}, 404)
                    return
                alvo_proj = projs[0]

            def _gerar_e_montar():
                try:
                    _log(f"⚡ Gerando vídeo Multi-Corte 9:16 + Voz Humana direto na Central para {alvo_proj.name}...")
                    rot = json.loads((alvo_proj / "roteiro.json").read_text(encoding="utf-8"))
                    fotos = list(alvo_proj.glob("foto_produto.*"))
                    img_tuple = (fotos[0].read_bytes(), "image/jpeg") if fotos else None
                    pasta_clipes = alvo_proj / "COLOQUE_OS_CLIPES_AQUI"
                    pasta_clipes.mkdir(parents=True, exist_ok=True)
                    (alvo_proj / "video_final.mp4").unlink(missing_ok=True)
                    cfg = cfgmod.carregar()
                    w, h = cfg.largura_altura
                    for idx, cena in enumerate(rot.get("cenas", []), start=1):
                        dest_clipe = pasta_clipes / f"{idx}.mp4"
                        edicao.clipe_foto_narrado(dest_clipe, img_tuple, cena.get("fala", ""), idx, w, h)
                    _log(f"🎬 Clipes dinâmicos gerados para {alvo_proj.name}! Iniciando montagem final...")
                except Exception as e:
                    _log(f"✖ Erro ao gerar clipe local: {e}")

            # Antes: gerava os clipes DENTRO da requisição (a tela congelava) e o
            # --montar sem projeto remontava todos os pacotes. Agora roda em
            # segundo plano e monta só este pacote.
            def _em_segundo_plano(proj=alvo_proj, dublar=bool(body.get("dublar", False))):
                _gerar_e_montar()
                cmd = [py, "fabrica.py", "--montar", "--projeto-flow", proj.name]
                if dublar:
                    cmd.append("--dublar")
                if not _rodar_em_background(f"Renderizar & Montar na Central ({proj.name})", cmd):
                    _log("⚠️ Outra tarefa estava rodando; clique em Montar vídeo quando ela terminar.")

            threading.Thread(target=_em_segundo_plano, daemon=True).start()
            self._json({"ok": True, "projeto": alvo_proj.name})
            return

        if rota == "/api/voz/testar":
            perfil = (body.get("perfil") or "thalita_ugc").strip()
            texto = (body.get("texto") or "Gente, olha esse achadinho que acabei de testar aqui em casa! Sela qualquer pacote em dois segundos e custa só vinte e nove e noventa!").strip()
            _salvar_env_dict({"VOICESTUDIO_VOICE": perfil})
            pasta_saida = RAIZ / "saida"
            pasta_saida.mkdir(parents=True, exist_ok=True)
            for antigo in pasta_saida.glob("amostra_voz_*.mp3"):
                try:
                    antigo.unlink()
                except OSError:
                    pass
            ts = int(datetime.now().timestamp() * 1000)
            arq_teste = pasta_saida / f"amostra_voz_{perfil}_{ts}.mp3"
            try:
                locucao.gerar_voz(texto, arq_teste, perfil=perfil)
                _log(f"🔊 Amostra de voz humana gerada com perfil '{perfil}' (salvo como padrão).")
                self._json({"ok": True, "audio_url": f"/midia/saida/{arq_teste.name}", "perfil": perfil})
            except Exception as e:
                self._json({"ok": False, "erro": str(e)}, 500)
            return

        if rota == "/api/voicestudio/instalar":
            self._json({"ok": False, "erro": "Use as vozes da Central na aba de locução no Linux."}, 501)
            return

        if rota == "/api/voicestudio/testar":
            perfil = (body.get("perfil") or "thalita_ugc").strip()
            texto = (body.get("texto") or "Gente, para tudo e olha essa maravilha que acabou de chegar!").strip()
            velocidade = body.get("velocidade")
            pitch = body.get("pitch")
            preset_acustico = (body.get("preset_acustico") or "ugc_quente").strip()

            pasta_saida = RAIZ / "saida" / "amostras_voz"
            pasta_saida.mkdir(parents=True, exist_ok=True)
            for antiga in pasta_saida.glob("amostra_vs_*.mp3"):
                try:
                    if (time.time() - antiga.stat().st_mtime) > 1800:
                        antiga.unlink()
                except OSError:
                    pass

            ts = int(datetime.now().timestamp() * 1000)
            arq_teste = pasta_saida / f"amostra_vs_{perfil}_{ts}.mp3"
            try:
                locucao.gerar_voz(
                    texto,
                    arq_teste,
                    perfil=perfil,
                    velocidade=velocidade,
                    pitch=pitch,
                    preset_acustico=preset_acustico,
                )
                _log(f"🎙️ [VoiceStudio] Amostra de estúdio gerada ({perfil} · {velocidade or '1.0x'} · {preset_acustico})")
                self._json({
                    "ok": True,
                    "audio_url": f"/midia/saida/amostras_voz/{arq_teste.name}",
                    "perfil": perfil,
                    "preset_acustico": preset_acustico,
                })
            except Exception as e:
                self._json({"ok": False, "erro": str(e)}, 500)
            return

        if rota == "/api/voicestudio/salvar_padrao":
            perfil = (body.get("perfil") or "thalita_ugc").strip()
            velocidade = (str(body.get("velocidade") or "+2%")).strip()
            pitch = (str(body.get("pitch") or "-1Hz")).strip()
            preset_acustico = (body.get("preset_acustico") or "ugc_quente").strip()

            _salvar_env_dict({
                "VOICESTUDIO_VOICE": perfil,
                "VOZ_VELOCIDADE": velocidade,
                "VOZ_PITCH": pitch,
                "VOZ_PRESET_MASTER": preset_acustico,
            })
            prefs_p = RAIZ / "saida" / "preferencias_usuario.json"
            prefs_d = {}
            if prefs_p.exists():
                try:
                    prefs_d = json.loads(prefs_p.read_text(encoding="utf-8"))
                except Exception:
                    pass
            prefs_d.update({
                "vozHumana": perfil,
                "vozAtiva": perfil,
                "vozVelocidade": velocidade,
                "vozPitch": pitch,
                "vozPresetMaster": preset_acustico,
            })
            prefs_p.write_text(json.dumps(prefs_d, ensure_ascii=False, indent=2), encoding="utf-8")
            _log(f"⭐ [VoiceStudio] Voz '{perfil}' ({velocidade}, {pitch}, {preset_acustico}) salva como padrão do canal!")
            self._json({"ok": True, "perfil": perfil})
            return

        if rota == "/api/config":
            _salvar_env_dict(body)
            _log("⚙ Configurações do arquivo .env atualizadas.")
            self._json({"ok": True})
            return

        if rota == "/api/antiban/idade":
            dias = max(1, int(body.get("dias", 1)))
            hist = publicador.ler_historico()
            from datetime import timedelta
            nova_data = (datetime.now() - timedelta(days=dias - 1)).strftime("%Y-%m-%d")
            hist["data_inicio_conta"] = nova_data
            publicador.salvar_historico(hist)
            _log(f"🛡 Idade da conta no Escudo Anti-Ban ajustada para Dia {dias}.")
            self._json({"ok": True})
            return

        if rota == "/api/agentes/executar":
            produtos = planilha.ler(PLANILHA) if PLANILHA.exists() else []
            prod_alvo = next((p for p in produtos if (p.get("status") or "").lower() == "novo"), produtos[0] if produtos else None)
            nicho = (body.get("nicho") or "casa, cozinha e utilidades").strip()
            _log("🤖 Acionando Esquadrão Gratuito (Last30Days + TikTok-Trends + Agency-Agents + ViralMint + OpenMontage) c/ Gemini 3.6...")
            res = agentes_virais.executar_esquadrao_agentes(nicho=nicho, produto_alvo=prod_alvo)
            _log(f"💎 Relatório ViralMint concluído ({res.get('modelo_gemini')}): Lucro estimado R$ {res['metricas_lucro']['lucro_10k_views_brl']} a cada 10k views!")
            self._json({"ok": True, "resultado": res})
            return

        if rota == "/api/flow/sessao/iniciar":
            projeto_id = (body.get("projeto_id") or "").strip()
            pasta_flow = RAIZ / "saida" / "flow"
            if projeto_id:
                alvo_proj = pasta_flow / projeto_id
            else:
                projs = _pastas_flow_validas()
                alvo_proj = projs[0] if projs else None
            if not alvo_proj or not _dentro_de(alvo_proj, pasta_flow) or not alvo_proj.exists():
                self._json({"ok": False, "erro": "Nenhum pacote Google Flow encontrado."}, 404)
                return
            # Antes: se existisse outra fila ativa, a Central recusava e o usuário
            # ficava preso. Agora a fila antiga é encerrada (clipes preservados).
            self._json(_iniciar_sessao_flow(alvo_proj))
            return

        if rota == "/api/flow/sessao/evento":
            session_id = (body.get("session_id") or "").strip()
            try:
                resultado = flow_session.registrar_evento(
                    session_id=session_id,
                    tipo=(body.get("tipo") or "").strip(),
                    scene_idx=body.get("scene_idx"),
                    event_id=body.get("event_id"),
                    filename=(body.get("filename") or "").strip(),
                    duration_s=body.get("duration_s", 0),
                    detalhe=(body.get("detalhe") or "").strip(),
                )
                self._json(resultado)
            except (ValueError, TypeError) as exc:
                self._json({"ok": False, "erro": str(exc)}, 400)
            return

        if rota == "/api/flow/sessao/retry":
            try:
                resultado = flow_session.registrar_evento(
                    session_id=(body.get("session_id") or "").strip(),
                    tipo="retry_cena",
                    scene_idx=body.get("scene_idx"),
                    event_id=body.get("event_id"),
                    detalhe="Retry solicitado no painel.",
                )
                self._json(resultado)
            except (ValueError, TypeError) as exc:
                self._json({"ok": False, "erro": str(exc)}, 400)
            return

        if rota == "/api/flow/sessao/avancar":
            try:
                resultado = flow_session.avancar((body.get("session_id") or "").strip(), body.get("scene_idx"))
                self._json(resultado)
            except (ValueError, TypeError) as exc:
                self._json({"ok": False, "erro": str(exc)}, 400)
            return

        if rota == "/api/flow/sessao/encerrar":
            resultado = flow_session.encerrar((body.get("session_id") or "").strip())
            _WATCHER_FLOW.update({"ativo": False, "session_id": "", "projeto_id": ""})
            self._json(resultado)
            return

        if rota == "/api/flow/cancelar_robo":
            res = flow_api_anything.cancelar_robo()
            self._json({"ok": True, "status": res})
            return

        if rota == "/api/flow/api_anything":
            projeto_id = (body.get("projeto_id") or "").strip()
            cena_idx = max(0, int(body.get("cena_idx", 0)))
            pasta_flow = RAIZ / "saida" / "flow"
            alvo_proj = (pasta_flow / projeto_id) if projeto_id else None
            if not alvo_proj or not alvo_proj.exists():
                projs = _pastas_flow_validas()
                if not projs:
                    self._json({"ok": False, "erro": "Nenhum pacote Google Flow encontrado. Clique primeiro em '🎬 Preparar Pacote Google Flow'."}, 404)
                    return
                alvo_proj = projs[0]

            _WATCHER_FLOW["ativo"] = True
            _WATCHER_FLOW["projeto_id"] = alvo_proj.name
            rot_ap = json.loads((alvo_proj / "roteiro.json").read_text(encoding="utf-8")) if (alvo_proj / "roteiro.json").exists() else {}
            sessao_ap = flow_session.carregar()
            if not sessao_ap or sessao_ap.get("projeto_id") != alvo_proj.name:
                sessao_ap = flow_session.iniciar(alvo_proj.name, len(rot_ap.get("cenas", [])) or 1, rot_ap.get("cenas", []))["session"]
            _WATCHER_FLOW["session_id"] = sessao_ap.get("session_id", "")
            _WATCHER_FLOW["desde"] = sessao_ap.get("started_at_epoch", time.time())

            fotos_ap = list(alvo_proj.glob("foto_produto.*"))
            if fotos_ap:
                _colocar_no_topo_downloads(fotos_ap[0], f"00_FOTO_PRODUTO_FLOW{fotos_ap[0].suffix.lower()}")

            res = flow_api_anything.executar_ponte_api_anything(
                pasta_projeto=alvo_proj,
                cena_idx=cena_idx,
                log_fn=_log,
                session_id=sessao_ap.get("session_id", "") if sessao_ap else None,
            )
            self._json(res)
            return

        if rota == "/api/flow/upload_video":
            import base64
            projeto_id = (body.get("projeto_id") or "").strip()
            video_b64 = body.get("video_base64", "")
            pasta_flow = RAIZ / "saida" / "flow"
            alvo_proj = (pasta_flow / projeto_id) if projeto_id else None
            if not alvo_proj or not alvo_proj.exists():
                projs = _pastas_flow_validas()
                if not projs:
                    self._json({"ok": False, "erro": "Nenhum projeto Google Flow encontrado."}, 404)
                    return
                alvo_proj = projs[0]

            if not video_b64:
                self._json({"ok": False, "erro": "Vídeo em base64 não fornecido."}, 400)
                return

            try:
                dados_bytes = base64.b64decode(video_b64)
                tmp_mp4 = alvo_proj / f"upload_direto_{int(time.time())}.mp4"
                tmp_mp4.write_bytes(dados_bytes)
                res = flow_api_anything.verificar_tempo_e_salvar_clipe(
                    origem_mp4=tmp_mp4,
                    pasta_projeto=alvo_proj,
                    log_fn=_log,
                    disparar_montagem=True,
                )
                try:
                    tmp_mp4.unlink(missing_ok=True)
                except Exception:
                    pass
                self._json(res)
            except Exception as e:
                self._json({"ok": False, "erro": str(e)}, 500)
            return

        if rota == "/api/capa/gerar":
            video_path_raw = str(body.get("video_path") or body.get("pasta") or body.get("slug") or "").strip()
            # Antes usava caminhos relativos ao diretório atual e aceitava qualquer pasta do disco.
            video_path = _resolver_em_saida(video_path_raw) or _resolver_em_saida(f"saida/flow/{video_path_raw}") \
                or _resolver_em_saida(f"saida/prontos/{video_path_raw}")
            if not video_path:
                self._json({"ok": False, "erro": "Vídeo/pasta não encontrado dentro de saida/."}, 404)
                return
            estilo_id = (body.get("estilo_id") or body.get("estilo") or "curiosidade").strip()
            gancho_custom = (body.get("gancho") or "").strip()
            preco_custom = (body.get("preco") or "39,90").strip()
            pasta = video_path.parent if video_path.is_file() else video_path
            fotos = list(pasta.glob("foto_produto.*"))
            if not fotos:
                self._json({"ok": False, "erro": "Nenhuma foto de produto encontrada na pasta."}, 404)
                return
            try:
                res = capas.gerar_capa_9x16(
                    foto_produto_path=fotos[0],
                    caminho_saida_png=pasta / "capa_9x16.png",
                    gancho=gancho_custom or pasta.name.replace("-", " ").title(),
                    nome_produto=pasta.name.replace("-", " ").title(),
                    preco=preco_custom,
                    estilo_id=estilo_id,
                )
                _log(f"🎨 Capa 9:16 gerada para {pasta.name} (Estilo: {estilo_id})!")
                self._json(res)
            except Exception as e:
                self._json({"ok": False, "erro": str(e)}, 500)
            return

        if rota == "/api/publicar/verificar":
            video_path = _resolver_em_saida(str(body.get("video_path", "")))
            plataforma = (body.get("plataforma") or "tiktok").strip()
            postado = bool(body.get("postado", True))
            url_post = (body.get("url_post") or "").strip()
            if not video_path:
                self._json({"ok": False, "erro": "Vídeo não encontrado."}, 404)
                return
            try:
                st = publicador.verificar_e_confirmar_postagem(
                    video_path=video_path,
                    plataforma=plataforma,
                    postado=postado,
                    url_post=url_post,
                )
                plat_key = "shopee" if "shopee" in plataforma.lower() else "tiktok"
                info_p = st[plat_key]
                _log(
                    f"✅ [Verificador de Postagem] {video_path.parent.name} -> {plat_key.upper()}: "
                    f"{'POSTADO (' + (info_p.get('metodo') or 'OK') + ')' if info_p.get('postado') else 'Marcado como pendente'}"
                )
                if postado and PLANILHA.exists():
                    try:
                        p_json = video_path.parent / "produto.json"
                        prod_nome = ""
                        if p_json.exists():
                            prod_nome = json.loads(p_json.read_text(encoding="utf-8")).get("produto", "")
                        linhas = planilha.ler(PLANILHA)
                        for l in linhas:
                            if (prod_nome and l["produto"].strip().lower() == prod_nome.strip().lower()) or (video_path.parent.name.startswith(l["produto"].strip().lower().replace(" ", "-")[:12])):
                                l["status"] = "postado"
                                l["data"] = datetime.now().strftime("%Y-%m-%d %H:%M")
                                break
                        planilha.salvar(PLANILHA, linhas)
                        _log(f"🔄 [Rotação] '{prod_nome or video_path.parent.name}' marcado como postado na planilha!")
                    except Exception as err:
                        _log(f"Aviso atualização planilha: {err}")
                self._json({"ok": True, "status_plataformas": st})
            except Exception as e:
                self._json({"ok": False, "erro": str(e)}, 400)
            return

        if rota == "/api/hypit/clonar":
            url_viral = (body.get("url_viral") or "").strip()
            estilo_rosto = (body.get("estilo_rosto") or "talking_head_ugc").strip()
            modo_loop = bool(body.get("modo_loop", True))
            sugestao_id = (body.get("sugestao_id") or "").strip()
            produtos = planilha.ler(PLANILHA) if PLANILHA.exists() else []
            prod_alvo = next((p for p in produtos if (p.get("status") or "").lower() == "novo"), produtos[0] if produtos else None)
            _log(f"🧬 [Hypit AI Cloner] Desconstruindo vídeo bombástico e gerando pacote UGC ({sugestao_id or estilo_rosto})...")
            try:
                res = hypit_cloner.clonar_video_bombastico_hypit(
                    url_viral=url_viral,
                    estilo_rosto=estilo_rosto,
                    produto_alvo=prod_alvo,
                    modo_loop=modo_loop,
                    sugestao_id=sugestao_id or None,
                )
                anchors_str = ", ".join(a.get("palavra_gatilho", "") for a in res.get("svml_workflow", {}).get("word_anchors", []))
                _log(
                    f"🧬 [Hypit AI Cloner] Pacote '{res['projeto_id']}' criado! "
                    f"Âncoras SVML: [{anchors_str}] | Estilo: {res['estilo_rosto_info']['nome']}"
                )
                self._json(res)
            except Exception as e:
                _log(f"✖ Erro no Hypit AI Cloner: {e}")
                self._json({"ok": False, "erro": str(e)}, 500)
            return

        if rota == "/api/hypit/atualizar_tendencias":
            try:
                res = hypit_cloner.atualizar_tendencias_virais_ao_vivo(forcar=True)
                _log(f"🔄 Tendências virais mineradas ao vivo ({res.get('total', 0)} novos formatos de vídeo).")
                self._json(res)
            except Exception as e:
                self._json({"ok": False, "erro": str(e)}, 500)
            return

        if rota == "/api/hypit/atualizar_crescimento":
            try:
                res = hypit_cloner.atualizar_radar_crescimento(forcar=True)
                _log(f"🚀 Radar de Previsão de Crescimento (Canais Famosos) atualizado com sucesso ({res.get('total', 0)} produtos Oceano Azul).")
                self._json(res)
            except Exception as e:
                self._json({"ok": False, "erro": str(e)}, 500)
            return

        if rota == "/api/nvidia/auditar_anti_ban":
            video_path_str = (body.get("video_path") or "").strip()
            foto_path_str = (body.get("foto_path") or "").strip()
            nome_prod = (body.get("produto") or "").strip()
            dor_prod = (body.get("dor") or "").strip()

            foto_alvo = None
            if foto_path_str:
                p_f = Path(foto_path_str)
                foto_alvo = p_f if p_f.is_absolute() else (RAIZ / p_f)

            if not foto_alvo and video_path_str:
                p_v = Path(video_path_str)
                if not p_v.is_absolute():
                    p_v = RAIZ / p_v
                pasta_vid = p_v.parent if p_v.is_file() else p_v
                fotos = list(pasta_vid.glob("foto_produto.*")) or list(pasta_vid.glob("*.jpg"))
                if fotos:
                    foto_alvo = fotos[0]

            if not foto_alvo or not foto_alvo.exists():
                disp = list((RAIZ / "fotos").glob("*.*"))
                if disp:
                    foto_alvo = disp[0]

            if not foto_alvo or not foto_alvo.exists():
                self._json({"ok": False, "erro": "Nenhuma imagem de referência encontrada para auditar."}, 404)
                return

            try:
                p_vid_check = Path(video_path_str) if video_path_str else None
                if p_vid_check and not p_vid_check.is_absolute():
                    p_vid_check = RAIZ / p_vid_check
                if p_vid_check and p_vid_check.exists() and p_vid_check.is_file():
                    res = nvidia_engine.comparar_produto_vs_video(foto_alvo, p_vid_check)
                else:
                    res = nvidia_engine.auditar_fidelidade_anti_ban(foto_alvo, nome_prod, dor_prod)
                _log(f"🛡️ Auditoria Anti-Ban NVIDIA 90B concluída para '{foto_alvo.name}'.")
                self._json(res)
            except Exception as e:
                self._json({"ok": False, "erro": str(e)}, 500)
            return

        if rota == "/api/nvidia/gerar_ganchos":
            prod = (body.get("produto") or "Achadinho").strip()
            dor = (body.get("dor") or "praticidade").strip()
            cat = (body.get("categoria") or "").strip()
            try:
                res = nvidia_engine.gerar_ganchos_nvidia(prod, dor, cat)
                self._json(res)
            except Exception as e:
                self._json({"ok": False, "erro": str(e)}, 500)
            return

        if rota == "/api/video/remontar":
            body_vid = (body.get("video_path") or "").strip()
            modo_legenda = body.get("modo_legenda", "karaoke")
            trilha_id = body.get("trilha_id")
            volume_trilha = float(body.get("volume_trilha", 0.08))
            voz_id = (body.get("voz_id") or "").strip()
            fonte_audio = (body.get("fonte_audio") or "dublado").strip()

            if not body_vid:
                prefs = _ler_preferencias()
                body_vid = prefs.get("videoSelecionado", "")

            pasta_alvo = None
            if body_vid:
                p = Path(body_vid)
                if not p.is_absolute():
                    p = RAIZ / p
                p = p.resolve()
            if body_vid and _dentro_de(p, RAIZ / "saida") and p.exists():
                pasta_alvo = p.parent if p.is_file() else p
            else:
                pasta_flow = RAIZ / "saida" / "flow"
                projs = _pastas_flow_validas()
                if projs:
                    pasta_alvo = projs[0]

            if not pasta_alvo or not (pasta_alvo / "roteiro.json").exists():
                self._json({"ok": False, "erro": "Projeto não encontrado para remontagem."}, 404)
                return

            try:
                _log(f"⚡ Remontando vídeo em {pasta_alvo.name} (modo={modo_legenda}, trilha={trilha_id}, voz={voz_id or 'padrão'}, fonte={fonte_audio})...")
                rot = json.loads((pasta_alvo / "roteiro.json").read_text(encoding="utf-8"))
                cfg = cfgmod.carregar()
                w, h = cfg.largura_altura
                clipes_dir = pasta_alvo / "COLOQUE_OS_CLIPES_AQUI"
                clipes_lista = list(clipes_dir.glob("*.mp4")) if clipes_dir.exists() else []
                if not clipes_lista:
                    self._json({"ok": False, "erro": f"Nenhum clipe MP4 encontrado em {pasta_alvo.name}/COLOQUE_OS_CLIPES_AQUI"}, 400)
                    return

                def chave_natural(p: Path):
                    num = re.search(r"\d+", p.stem)
                    return (int(num.group()) if num else 9999, p.name.lower())

                clipes_ordenados = sorted(clipes_lista, key=chave_natural)
                cenas = rot.get("cenas", [])
                if not cenas:
                    cenas = [{"fala": rot.get("gancho_tela", "")}]

                if voz_id:
                    os.environ["VOICESTUDIO_VOICE"] = voz_id

                usar_dublagem = (fonte_audio == "dublado")
                velocidade = body.get("velocidade") or os.getenv("VOZ_VELOCIDADE")
                pitch = body.get("pitch") or os.getenv("VOZ_PITCH")
                preset_acustico = body.get("preset_acustico") or os.getenv("VOZ_PRESET_MASTER")

                total_cenas = len(cenas)
                total_clipes = len(clipes_ordenados)
                total_pares = min(total_clipes, total_cenas)
                if total_pares == 0:
                    total_pares = 1

                normalizados: list[str] = []
                falas_usadas: list[str] = []

                for idx in range(1, total_pares + 1):
                    clipe = clipes_ordenados[idx - 1]
                    fala_cena = cenas[idx - 1].get("fala", "") if idx - 1 < len(cenas) else ""
                    norm_name = f"norm_{idx}.mp4"
                    norm_path = pasta_alvo / norm_name

                    edicao.normalizar(
                        origem=clipe,
                        destino=norm_path,
                        w=w,
                        h=h,
                        fala_fallback=fala_cena if usar_dublagem else "",
                        forcar_dublagem=usar_dublagem,
                        perfil_voz=voz_id or None,
                        velocidade_voz=velocidade,
                        pitch_voz=pitch,
                        preset_acustico=preset_acustico,
                    )
                    normalizados.append(norm_name)
                    falas_usadas.append(fala_cena)

                final_path = edicao.montar(
                    pasta=pasta_alvo,
                    clipes=normalizados,
                    gancho=rot.get("gancho_tela", ""),
                    cta=rot.get("cta_tela", "Comente QUERO pro link"),
                    rotulo_ia=cfg.rotulo_ia_na_tela,
                    fonte=cfg.fonte,
                    w=w,
                    h=h,
                    saida="video_final.mp4",
                    falas=falas_usadas,
                    trilha_id=trilha_id,
                    volume_trilha=volume_trilha,
                    modo_legenda=modo_legenda,
                )

                # Limpa intermediários temporários
                for n in normalizados:
                    (pasta_alvo / n).unlink(missing_ok=True)
                for m in pasta_alvo.glob("marcas_norm_*.json"):
                    m.unlink(missing_ok=True)

                _log(f"🎉 Vídeo remontado com sucesso: {final_path.name} ({final_path.stat().st_size} bytes) com {len(normalizados)} cena(s) sincronizada(s)!")

                _salvar_preferencias({
                    "modoLegenda": modo_legenda,
                    "trilhaFundo": trilha_id,
                    "volumeTrilha": volume_trilha,
                    "vozHumana": voz_id,
                    "fonteAudio": fonte_audio,
                    "videoSelecionado": str(final_path),
                })

                self._json({
                    "ok": True,
                    "projeto": pasta_alvo.name,
                    "video_path": str(final_path),
                    "modo_legenda": modo_legenda,
                    "cenas_processadas": len(normalizados),
                })
            except Exception as e:
                _log(f"✖ Erro na remontagem do vídeo: {e}")
                self._json({"ok": False, "erro": str(e)}, 500)
            return

        if rota == "/api/flow/excluir_pacote":
            import shutil
            projeto_id = (body.get("projeto_id") or "").strip()
            if not projeto_id:
                self._json({"ok": False, "erro": "projeto_id é obrigatório."}, 400)
                return
            pasta_alvo = RAIZ / "saida" / "flow" / projeto_id
            pasta_flow = RAIZ / "saida" / "flow"
            if _dentro_de(pasta_alvo, pasta_flow) and pasta_alvo.exists() and pasta_alvo.is_dir():
                try:
                    shutil.rmtree(pasta_alvo)
                    _log(f"🗑️ Pacote '{projeto_id}' excluído com sucesso do Estúdio de Vídeo.")
                    self._json({"ok": True, "projeto_id": projeto_id})
                except Exception as e:
                    self._json({"ok": False, "erro": str(e)}, 500)
            else:
                self._json({"ok": False, "erro": "Pacote não encontrado."}, 404)
            return

        if rota in ("/api/video/remover_fila", "/api/video/excluir"):
            import shutil
            video_path_str = (body.get("video_path") or "").strip()
            projeto_id = (body.get("projeto_id") or "").strip()
            apagar_tudo = bool(body.get("apagar_tudo", True))

            pasta_alvo = None
            if video_path_str:
                p_vid = Path(video_path_str)
                if p_vid.exists():
                    pasta_alvo = p_vid.parent if p_vid.is_file() else p_vid
                else:
                    p_vid_rel = RAIZ / video_path_str
                    if p_vid_rel.exists():
                        pasta_alvo = p_vid_rel.parent if p_vid_rel.is_file() else p_vid_rel

            if not pasta_alvo and projeto_id:
                candidatos = [p for p in (RAIZ / "saida").rglob(projeto_id) if p.is_dir()]
                if candidatos:
                    pasta_alvo = candidatos[0]

            _CACHE.pop("videos", None)
            if not pasta_alvo or not pasta_alvo.exists():
                self._json({"ok": False, "erro": "Vídeo ou pasta não encontrado."}, 404)
                return

            try:
                pasta_alvo.resolve().relative_to((RAIZ / "saida").resolve())
            except Exception:
                self._json({"ok": False, "erro": "Operação não permitida fora da pasta saída."}, 403)
                return

            try:
                pasta_lixeira = RAIZ / "saida" / ".lixeira"
                pasta_lixeira.mkdir(parents=True, exist_ok=True)
                timestamp_str = datetime.now().strftime("%Y%m%d_%H%M%S")
                destino_lixeira = pasta_lixeira / f"{timestamp_str}_{pasta_alvo.name}"

                if apagar_tudo:
                    shutil.move(str(pasta_alvo), str(destino_lixeira))
                    _log(f"🗑️ Vídeo e pasta '{pasta_alvo.name}' movidos para Lixeira ({destino_lixeira.name}).")
                else:
                    destino_lixeira.mkdir(parents=True, exist_ok=True)
                    for arq_nome in ("video_final.mp4", "capa_9x16.png", "capa_thumb.jpg", "preview_frame.jpg"):
                        arq = pasta_alvo / arq_nome
                        if arq.exists():
                            shutil.move(str(arq), str(destino_lixeira / arq_nome))
                    _log(f"🗑️ Vídeo montado de '{pasta_alvo.name}' removido da fila e enviado à Lixeira.")

                prefs = _ler_preferencias()
                if prefs.get("videoSelecionado") and pasta_alvo.name in prefs.get("videoSelecionado"):
                    prefs["videoSelecionado"] = ""
                    _salvar_preferencias(prefs)

                self._json({"ok": True, "projeto": pasta_alvo.name})
            except Exception as e:
                _log(f"Erro ao mover vídeo para lixeira: {e}")
                self._json({"ok": False, "erro": str(e)}, 500)
            return

        if rota == "/api/flow/limpar_repetidos":
            pasta_flow = RAIZ / "saida" / "flow"
            if not pasta_flow.exists():
                self._json({"ok": True, "removidos": []})
                return

            grupos = {}
            for p_dir in pasta_flow.iterdir():
                if not p_dir.is_dir():
                    continue
                rot_arq = p_dir / "roteiro.json"
                prod_nome = ""
                if rot_arq.exists():
                    try:
                        rot = json.loads(rot_arq.read_text(encoding="utf-8"))
                        prod_nome = rot.get("produto", "")
                    except Exception:
                        pass
                if not prod_nome and (p_dir / "produto.json").exists():
                    try:
                        pj = json.loads((p_dir / "produto.json").read_text(encoding="utf-8"))
                        prod_nome = pj.get("produto", "")
                    except Exception:
                        pass
                chave = prod_nome.strip().lower() if prod_nome else re.sub(r"-v\d+$", "", p_dir.name).lower()
                grupos.setdefault(chave, []).append(p_dir)

            removidos = []
            for chave, pastas in grupos.items():
                if len(pastas) <= 1:
                    continue
                # Dá prioridade absoluta para a pasta que possui video_final.mp4 montado
                # Em seguida, ordena pelo mtime mais recente
                pastas.sort(key=lambda x: (
                    1 if (x / "video_final.mp4").exists() else 0,
                    x.stat().st_mtime
                ), reverse=True)

                manter = pastas[0]
                for p_antiga in pastas[1:]:
                    try:
                        shutil.rmtree(p_antiga)
                        removidos.append(p_antiga.name)
                        _log(f"🧹 Card duplicado '{p_antiga.name}' removido (mantido '{manter.name}').")
                    except Exception as e:
                        _log(f"Erro ao remover {p_antiga.name}: {e}")

            self._json({"ok": True, "removidos": removidos, "total_removidos": len(removidos)})
            return

        if rota == "/api/tendencia/proxima_para_estudio":
            cfg = cfgmod.carregar()

            linhas = planilha.ler(PLANILHA) if PLANILHA.exists() else []
            nomes_existentes = {l["produto"].strip().lower() for l in linhas if l.get("produto")}

            # Descobre produto com score alto
            proximos = radar_virais.descobrir_produtos_em_alta(
                nicho="todos",
                quantidade=1,
                existentes=nomes_existentes
            )
            if not proximos:
                proximos = radar_virais.CATALOGO_DAILY_VIRALS_BR[:1]

            prod_alvo = proximos[0]
            prod_nome = prod_alvo["produto"]

            # Atualiza ou adiciona na planilha
            idx_existente = next((i for i, l in enumerate(linhas) if l["produto"].strip().lower() == prod_nome.strip().lower()), None)
            if idx_existente is not None:
                linhas[idx_existente]["status"] = "novo"
            else:
                novo_reg = {k: prod_alvo.get(k, "") for k in planilha.COLUNAS}
                novo_reg["status"] = "novo"
                novo_reg["data"] = datetime.now().strftime("%Y-%m-%d %H:%M")
                linhas.insert(0, novo_reg)
            planilha.salvar(PLANILHA, linhas)

            # Cria o pacote SÓ deste produto, em segundo plano (sem travar a tela).
            _rodar_em_background(
                f"Pacote Flow da tendência ({prod_nome[:40]})",
                [py, "fabrica.py", "--flow", "--produto", jornada.slug(prod_nome)],
            )
            _log(f"🚀 Próxima tendência '{prod_nome}' enviada para o Estúdio (atenção: confira foto e link reais antes de postar).")
            self._json({
                "ok": True,
                "produto": prod_nome,
                "preco": prod_alvo.get("preco", ""),
                "log": "Em andamento",
            })
            return

        if rota == "/api/produto/criar_card_estudio":
            linhas = planilha.ler(PLANILHA) if PLANILHA.exists() else []
            idx = int(body.get("indice", -1))
            prod_nome = (body.get("produto_nome") or "").strip()

            alvo = None
            if 0 <= idx < len(linhas):
                alvo = linhas[idx]
            elif prod_nome:
                alvo = next((l for l in linhas if l["produto"].strip().lower() == prod_nome.lower()), None)

            if not alvo:
                self._json({"ok": False, "erro": "Produto não encontrado na planilha."}, 404)
                return

            alvo["status"] = "novo"
            planilha.salvar(PLANILHA, linhas)

            # Antes: rodava `--flow --limite 1`, que pegava o PRIMEIRO produto "novo"
            # (não necessariamente o clicado) e travava a requisição até o Gemini responder.
            iniciou = _rodar_em_background(
                f"Criar card no Estúdio ({alvo['produto'][:40]})",
                [py, "fabrica.py", "--flow", "--produto", jornada.slug(alvo["produto"])],
            )
            if not iniciou:
                self._json({"ok": False, "erro": "Já existe uma tarefa rodando. Aguarde terminar."}, 409)
                return
            _log(f"🎬 Criando card do produto '{alvo['produto']}' no Estúdio…")
            self._json({"ok": True, "produto": alvo["produto"], "log": "Em andamento"})
            return

        if rota == "/api/preferencias":
            salvas = _salvar_preferencias(body)
            self._json({"ok": True, "preferencias": salvas})
            return

        self.send_error(HTTPStatus.NOT_FOUND, "Rota POST não encontrada")


def main() -> int:
    try:
        sys.stdout.reconfigure(encoding="utf-8")
    except Exception:
        pass

    porta = int(os.getenv("PORTA_PAINEL", "8765"))
    ip_local = whatsapp.obter_ip_local()
    threading.Thread(target=_loop_auto_watcher_downloads, daemon=True).start()

    def _loop_auto_radar_horario():
        # Cada leitura vira um ponto no histórico de vendas: é assim que o radar
        # descobre quem está CRESCENDO (tende a viralizar). A cada 3 h.
        time.sleep(90)
        while True:
            try:
                if _ler_preferencias().get("radarAutomatico", True):
                    _iniciar_coleta_radar()
            except Exception as e:  # noqa: BLE001
                _log(f"Aviso no radar automático: {e}")
            time.sleep(3 * 3600)

    host = os.getenv("HOST_PAINEL", "0.0.0.0")
    servidor = ThreadingHTTPServer((host, porta), PainelHandler)
    if os.getenv("FABRICA_RADAR_AUTOMATICO", "1") != "0":
        threading.Thread(target=_loop_auto_radar_horario, daemon=True).start()

    def _loop_shopee_usb():
        while True:
            try:
                shopee_usb.processar()
            except Exception as e:
                _log(f"Erro na agenda Shopee USB: {e}")
            time.sleep(15)

    def _loop_conexao_android():
        while True:
            shopee_usb.diagnostico()
            time.sleep(15)

    threading.Thread(target=_loop_conexao_android, daemon=True, name="conexao-android").start()
    threading.Thread(target=_loop_shopee_usb, daemon=True, name="shopee-usb").start()
    url = f"http://127.0.0.1:{porta}"
    url_cel = f"http://{ip_local}:{porta}/celular"
    print("=" * 65)
    print(f"  STUDIO FABRICA DE AFILIADOS (PC):      {url}")
    if host == "0.0.0.0":
        print(f"  PORTAL CELULAR WI-FI (SEM TELEGRAM):   {url_cel}")
    print("  Pressione Ctrl+C para encerrar.")
    print("=" * 65)
    if "--sem-browser" not in sys.argv:
        threading.Timer(0.6, lambda: webbrowser.open(url)).start()
    try:
        servidor.serve_forever()
    except KeyboardInterrupt:
        print("\nEncerrando painel...")
    return 0


if __name__ == "__main__":
    sys.exit(main())
