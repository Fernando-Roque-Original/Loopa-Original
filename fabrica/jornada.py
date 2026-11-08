"""Jornada guiada: calcula o "próximo passo" a partir do estado REAL dos arquivos.

Inspirado no padrão `affiliate_launch.build_steps` do HyperMemoria:
- nada é guardado num segundo banco de tarefas (o estado é derivado de
  produtos.csv + pastas em saida/), então nunca fica dessincronizado;
- um fato ausente NUNCA conta como feito;
- a interface mostra só o primeiro passo pendente, com UM botão de ação.

Também expõe `diagnostico()`, um "doctor" no formato PASS/WARN/FAIL com a
instrução de correção de cada item.
"""
from __future__ import annotations

import json
import re
import shutil
import time
import unicodedata
from pathlib import Path

from fabrica import desktop
from urllib.parse import urlparse

from fabrica import config as cfgmod
from fabrica import planilha

RAIZ = cfgmod.RAIZ
PLANILHA = RAIZ / "produtos.csv"
SAIDA = RAIZ / "saida"
SAIDA_FLOW = SAIDA / "flow"
PASTA_CLIPES = "COLOQUE_OS_CLIPES_AQUI"
EXT_VIDEO = {".mp4", ".mov", ".webm", ".mkv"}
REVISAO_ARQ = "revisao.json"

OK, PENDENTE, ATENCAO = "ok", "pendente", "atencao"

# Imagens que a Shopee usa na interface (selos, banners, ícones). Nunca são a
# foto do produto e fazem o Flow gerar um vídeo de outra coisa.
_FOTO_SUSPEITA = re.compile(r"deo\.shopeemobile\.com|/productdetailspage/|exemplo\.jpg|logo|badge|icon|sprite", re.I)


# ------------------------------------------------------------------ utilidades
def slug(txt: str) -> str:
    """Mesmo algoritmo do fabrica.py: o nome da pasta de cada produto."""
    txt = unicodedata.normalize("NFKD", txt or "").encode("ascii", "ignore").decode()
    return re.sub(r"[^a-zA-Z0-9]+", "-", txt).strip("-").lower()[:40] or "produto"


def eh_link_afiliado(url: str) -> bool:
    """Reconhece links de afiliado Shopee (curto s.shopee.com.br ou com utm de afiliado)."""
    url = str(url or "").strip()
    if not url:
        return False
    p = urlparse(url if "://" in url else f"https://{url}")
    host = (p.hostname or "").lower()
    if host in {"s.shopee.com.br", "shope.ee", "shp.ee"}:
        return True
    q = (p.query or "").lower()
    return "utm_medium=affiliates" in q or "utm_source=an_" in q or "af_siteid" in q


def eh_link_anuncio(url: str) -> bool:
    """Link que aponta para UM anúncio (não para busca)."""
    url = str(url or "")
    if not url:
        return False
    if "/search" in url or "keyword=" in url:
        return False
    return bool(re.search(r"/(?:product|opaanlp)/\d+/\d+|-i\.\d+\.\d+", url)) or eh_link_afiliado(url)


def foto_status(foto: str) -> tuple[str, str]:
    """Retorna (status, mensagem) da foto de referência do produto."""
    foto = str(foto or "").strip()
    if not foto:
        return ATENCAO, "Sem foto. O vídeo precisa da foto real do anúncio."
    if _FOTO_SUSPEITA.search(foto):
        return ATENCAO, "A foto salva parece um selo/ícone da Shopee, não o produto. Capture o anúncio de novo."
    if re.match(r"^https?://", foto, re.I):
        return OK, "Foto remota (será baixada ao preparar o vídeo)."
    caminho = Path(foto)
    if not caminho.is_absolute():
        caminho = RAIZ / caminho
    if not caminho.is_file():
        return ATENCAO, f"Arquivo de foto não encontrado: {foto}"
    try:
        if caminho.stat().st_size < 8_000:
            return ATENCAO, "A foto é pequena demais (provavelmente miniatura). Capture a imagem grande do anúncio."
    except OSError:
        pass
    return OK, "Foto real salva no projeto."


def _ler_json(caminho: Path) -> dict:
    try:
        dados = json.loads(caminho.read_text(encoding="utf-8"))
        return dados if isinstance(dados, dict) else {}
    except Exception:
        return {}


def _rel(caminho: Path) -> str:
    try:
        return str(caminho.resolve().relative_to(RAIZ.resolve())).replace("\\", "/")
    except ValueError:
        return str(caminho)


# --------------------------------------------------------------- artefatos
def pastas_do_produto(produto_nome: str) -> list[Path]:
    """Todas as pastas (Flow e locais) que pertencem a este produto, mais recente primeiro."""
    s = slug(produto_nome)
    padrao = re.compile(rf"^{re.escape(s)}-v\d+$")
    achadas: list[Path] = []
    if SAIDA.exists():
        for base in [SAIDA_FLOW, *sorted((p for p in SAIDA.iterdir() if p.is_dir() and re.match(r"\d{4}-\d{2}-\d{2}$", p.name)), reverse=True)]:
            if not base.exists():
                continue
            for pasta in base.iterdir():
                if pasta.is_dir() and padrao.match(pasta.name):
                    achadas.append(pasta)
    return sorted(achadas, key=lambda p: p.stat().st_mtime, reverse=True)


def info_pasta(pasta: Path) -> dict:
    rot = _ler_json(pasta / "roteiro.json")
    cenas = rot.get("cenas", []) if isinstance(rot.get("cenas"), list) else []
    pasta_clipes = pasta / PASTA_CLIPES
    clipes = sorted(p.name for p in pasta_clipes.glob("*") if p.suffix.lower() in EXT_VIDEO) if pasta_clipes.exists() else []
    # modo local (zero créditos / API) guarda clipe_N.mp4 direto na pasta
    clipes_locais = sorted(p.name for p in pasta.glob("clipe_*.mp4"))
    video = pasta / "video_final.mp4"
    fotos = sorted(pasta.glob("foto_produto.*"))
    status_post = _ler_json(pasta / "status_postagem.json")
    revisao = _ler_json(pasta / REVISAO_ARQ)
    legenda = ""
    if (pasta / "legenda.txt").exists():
        try:
            legenda = (pasta / "legenda.txt").read_text(encoding="utf-8").strip()
        except Exception:
            legenda = ""
    return {
        "id": pasta.name,
        "tipo": "flow" if pasta.parent == SAIDA_FLOW else "local",
        "pasta": str(pasta),
        "pasta_rel": _rel(pasta),
        "tem_roteiro": bool(rot),
        "gancho": rot.get("gancho_tela", ""),
        "cta": rot.get("cta_tela", ""),
        "cenas": [{"idx": i, "fala": c.get("fala", ""), "prompt_veo": c.get("prompt_veo", "")} for i, c in enumerate(cenas)],
        "total_cenas": len(cenas),
        "clipes": clipes or clipes_locais,
        "clipes_baixados": len(clipes or clipes_locais),
        "foto_rel": _rel(fotos[0]) if fotos else "",
        "video_rel": _rel(video) if video.exists() else "",
        "video_mtime": video.stat().st_mtime if video.exists() else 0,
        "capa_rel": _rel(pasta / "capa_9x16.png") if (pasta / "capa_9x16.png").exists() else "",
        "legenda": legenda,
        "revisado": bool(revisao.get("aprovado")),
        "postado_tiktok": bool((status_post.get("tiktok") or {}).get("postado")),
        "postado_shopee": bool((status_post.get("shopee") or {}).get("postado")),
        "mtime": pasta.stat().st_mtime,
    }


def resumo_produto(linha: dict) -> dict:
    nome = linha.get("produto", "")
    f_status, f_msg = foto_status(linha.get("foto", ""))
    link_anuncio = linha.get("link_shopee", "")
    link_af = linha.get("link_afiliado", "")
    pastas = [info_pasta(p) for p in pastas_do_produto(nome)]
    alertas = []
    if f_status != OK:
        alertas.append(f_msg)
    if not eh_link_anuncio(link_anuncio) and not eh_link_anuncio(link_af):
        alertas.append("Sem link de um anúncio real (é só uma busca). Cole o link do produto ou seu link de afiliado.")
    if not link_af:
        alertas.append("Link de afiliado ainda não informado (cole o seu link s.shopee.com.br).")
    foto = linha.get("foto", "")
    foto_url = foto if re.match(r"^https?://", foto or "", re.I) else (f"/midia/{foto}" if foto else "")
    return {
        "id": slug(nome),
        "produto": nome,
        "preco": linha.get("preco", ""),
        "dor": linha.get("dor", ""),
        "detalhes": linha.get("detalhes", ""),
        "status": linha.get("status", ""),
        "foto": foto,
        "foto_url": foto_url,
        "foto_ok": f_status == OK,
        "foto_msg": f_msg,
        "link_shopee": link_anuncio,
        "link_afiliado": link_af,
        "link_afiliado_ok": bool(link_af) and (eh_link_afiliado(link_af) or str(linha.get("link_afiliado_proprio", "")).lower() in {"1", "true", "sim", "yes"}),
        "alertas": alertas,
        "pastas": pastas,
        "data": linha.get("data", ""),
    }


def listar_produtos() -> list[dict]:
    return [resumo_produto(l) for l in planilha.ler(PLANILHA) if l.get("produto")]


# ------------------------------------------------------------------ passos
def _passo(chave: str, titulo: str, status: str, detalhe: str, acao: str = "", rotulo: str = "", etapa: int = 1) -> dict:
    return {"chave": chave, "titulo": titulo, "status": status, "detalhe": detalhe, "acao": acao, "rotulo": rotulo, "etapa": etapa}


def construir_passos(produto: dict | None, sessao: dict | None = None, tarefa: dict | None = None) -> list[dict]:
    """Checklist ordenado. A UI mostra o primeiro passo não-OK com um único botão."""
    passos: list[dict] = []
    if not produto:
        passos.append(_passo("produto", "Escolha um produto", PENDENTE,
                             "Cole o link de afiliado de um produto Shopee para começar.",
                             "novo_produto", "Adicionar produto", 1))
        return passos

    produto_ok = produto["foto_ok"] and not any("anúncio real" in a for a in produto["alertas"])
    passos.append(_passo(
        "produto", "Produto com foto e link reais", OK if produto_ok else ATENCAO,
        "Foto e anúncio conferidos." if produto_ok else " ".join(produto["alertas"][:2]),
        "" if produto_ok else "corrigir_produto", "Corrigir produto", 1))

    pastas = produto["pastas"]
    com_video = [p for p in pastas if p["video_rel"]]
    com_video.sort(key=lambda p: p["video_mtime"], reverse=True)
    flow = next((p for p in pastas if p["tipo"] == "flow" and p["tem_roteiro"]), None)
    alvo = com_video[0] if com_video else flow
    rodando = bool(tarefa and tarefa.get("rodando"))

    if com_video:
        passos.append(_passo("roteiro", "Roteiro e prompts", OK, "Roteiro criado.", etapa=2))
        passos.append(_passo("clipes", "Clipes do vídeo", OK, f"{alvo['clipes_baixados']} clipe(s).", etapa=2))
        passos.append(_passo("video", "Vídeo montado", OK, "video_final.mp4 pronto.", etapa=2))
    else:
        if not flow:
            passos.append(_passo("roteiro", "Criar roteiro e prompts", PENDENTE,
                                 "A IA escreve o gancho, as falas e um prompt do Veo por cena, usando a foto do produto.",
                                 "preparar_flow", "Criar roteiro e prompts", 2))
            return passos
        passos.append(_passo("roteiro", "Roteiro e prompts", OK, f"Gancho: {flow['gancho'][:80]}", etapa=2))
        faltam = max(0, flow["total_cenas"] - flow["clipes_baixados"])
        if faltam:
            sessao_deste = bool(sessao and sessao.get("projeto_id") == flow["id"])
            atual = (int(sessao.get("current_scene", 0)) + 1) if sessao_deste else flow["clipes_baixados"] + 1
            auto = sessao_deste and bool(sessao.get("auto"))
            estado = ""
            if sessao_deste:
                cenas_s = sessao.get("scenes") or []
                idx = int(sessao.get("current_scene", 0))
                estado = cenas_s[idx].get("state", "") if 0 <= idx < len(cenas_s) else ""
            if auto and estado in {"gerando", "baixando"}:
                detalhe = (f"O Google Flow está gerando a cena {atual} (1 a 3 min). Deixe a aba do Flow aberta; "
                           "quando o vídeo ficar pronto a extensão manda para a Central e começa a próxima sozinha.")
                status = ATENCAO
            elif auto and estado == "erro":
                detalhe = f"A cena {atual} falhou: {sessao.get('last_error') or 'veja o painel da extensão no Flow'}. Clique para tentar de novo."
                status = ATENCAO
            elif auto:
                detalhe = "Piloto automático ligado. Abra a aba do Google Flow (logado na sua conta) e a extensão gera as cenas sozinha."
                status = PENDENTE
            else:
                detalhe = ("Um clique: a Central abre o Google Flow e a extensão cria o projeto, anexa a foto, cola o prompt, "
                           "gera cada cena e traz os vídeos de volta. Usa os créditos do seu plano Google.")
                status = PENDENTE
            passos.append(_passo(
                "clipes", f"Gerar cena {atual} de {flow['total_cenas']} no Google Flow", status, detalhe,
                "gerar_no_flow", "Tentar de novo no Flow" if estado == "erro" else
                ("Abrir o Google Flow" if auto else "Gerar no Google Flow"), 2))
            return passos
        passos.append(_passo("clipes", "Clipes do vídeo", OK, f"{flow['clipes_baixados']}/{flow['total_cenas']} clipes.", etapa=2))
        passos.append(_passo("video", "Montar o vídeo final", ATENCAO if rodando else PENDENTE,
                             "Montando agora…" if rodando else "Junta os clipes, coloca voz, legenda, gancho e chamada final.",
                             "" if rodando else "montar", "Montar vídeo", 2))
        return passos

    passos.append(_passo("revisar", "Revisar o vídeo", OK if alvo["revisado"] else PENDENTE,
                         "Aprovado." if alvo["revisado"] else "Assista: o produto é igual à foto? O gancho aparece nos 3 primeiros segundos?",
                         "" if alvo["revisado"] else "revisar", "Assistir e aprovar", 3))
    if not alvo["revisado"]:
        return passos
    passos.append(_passo("tiktok", "Publicar no TikTok", OK if alvo["postado_tiktok"] else PENDENTE,
                         "Postado." if alvo["postado_tiktok"] else "A Central copia a legenda e abre o TikTok Studio com o vídeo selecionado.",
                         "" if alvo["postado_tiktok"] else "publicar_tiktok", "Publicar no TikTok", 4))
    passos.append(_passo("shopee", "Publicar no Shopee Vídeo", OK if alvo["postado_shopee"] else PENDENTE,
                         "Postado." if alvo["postado_shopee"] else "Envie pelo app Shopee e anexe o MESMO produto pelo seletor.",
                         "" if alvo["postado_shopee"] else "publicar_shopee", "Publicar na Shopee", 4))
    return passos


def calcular(produto_ativo_id: str = "", sessao: dict | None = None, tarefa: dict | None = None) -> dict:
    produtos = listar_produtos()
    ativo = next((p for p in produtos if p["id"] == produto_ativo_id), None)
    if not ativo and sessao and sessao.get("status") not in {"encerrada", "concluida"}:
        proj = str(sessao.get("projeto_id", ""))
        ativo = next((p for p in produtos if any(f["id"] == proj for f in p["pastas"])), None)
    if not ativo:
        # o mais recente que ainda não foi totalmente publicado
        ativo = next((p for p in produtos if not any(f["postado_tiktok"] and f["postado_shopee"] for f in p["pastas"])), None)
    passos = construir_passos(ativo, sessao, tarefa)
    proximo = next((p for p in passos if p["status"] != OK), None)
    feitos = sum(1 for p in passos if p["status"] == OK)
    etapa = proximo["etapa"] if proximo else 4
    return {
        "produto_ativo": ativo,
        "produtos": produtos,
        "passos": passos,
        "proximo": proximo,
        "concluido": proximo is None,
        "feitos": feitos,
        "etapa": etapa,
    }


# -------------------------------------------------------------- diagnóstico
def diagnostico(extensao_ultimo_contato: float = 0.0) -> dict:
    cfg = cfgmod.carregar()
    itens: list[dict] = []

    def add(chave, nome, status, msg, correcao="", obrigatorio=True):
        itens.append({"chave": chave, "nome": nome, "status": status, "mensagem": msg,
                      "correcao": correcao or ("Nada a fazer." if status == "PASS" else msg), "obrigatorio": obrigatorio})

    ff = shutil.which("ffmpeg")
    fp = shutil.which("ffprobe")
    add("ffmpeg", "FFmpeg (montagem)", "PASS" if ff and fp else "FAIL",
        "Instalado." if ff and fp else "FFmpeg/ffprobe não encontrados no PATH.",
        "Instale ffmpeg pelo gerenciador de pacotes e reinicie a Central.")
    chave = cfg.gemini_api_key or ""
    if chave and (not chave.isascii() or len(chave) < 30):
        # Ex.: a máscara "••••1234" foi gravada no lugar da chave (bug da tela antiga).
        add("gemini", "Chave Gemini (roteiros)", "FAIL",
            "A chave salva está CORROMPIDA (não é uma chave do Google). Todos os roteiros estão saindo do modelo reserva.",
            "Copie a chave de novo em aistudio.google.com/apikey e cole em Avançado → Chaves de API → Google Gemini.", obrigatorio=False)
    else:
        add("gemini", "Chave Gemini (roteiros)", "PASS" if chave else "WARN",
            "Configurada." if chave else "Sem chave: os roteiros usam um modelo pronto, menos persuasivo.",
            "Crie grátis em aistudio.google.com/apikey e cole em Avançado → Chaves de API.", obrigatorio=False)
    idade = time.time() - extensao_ultimo_contato if extensao_ultimo_contato else None
    if idade is not None and idade < 600:
        add("extensao", "Extensão do Chrome", "PASS", "Conectada (vista há poucos minutos).")
    else:
        add("extensao", "Extensão do Chrome", "WARN",
            "Ainda não vi a extensão nesta sessão." if idade is None else "A extensão não fala com a Central há mais de 10 min.",
            "chrome://extensions → Modo do desenvolvedor → Carregar sem compactação → pasta extensao_chrome. Depois aperte F5 na aba da Shopee/Flow.",
            obrigatorio=False)
    downloads = desktop.pasta_usuario("DOWNLOAD", "Downloads")
    add("downloads", "Pasta Downloads", "PASS" if downloads.exists() else "FAIL",
        "Encontrada." if downloads.exists() else "Pasta Downloads não existe.",
        "Crie a pasta de Downloads do usuário ou ajuste o diretório no navegador.")
    try:
        livre_gb = shutil.disk_usage(RAIZ).free / 1024**3
        add("disco", "Espaço em disco", "PASS" if livre_gb > 3 else "WARN",
            f"{livre_gb:.1f} GB livres.", "Libere espaço: cada vídeo usa ~50–200 MB.", obrigatorio=False)
    except OSError:
        pass
    try:
        import edge_tts  # noqa: F401
        add("voz", "Voz neural (edge-tts)", "PASS", "Instalada.", obrigatorio=False)
    except Exception:
        add("voz", "Voz neural (edge-tts)", "WARN", "edge-tts não instalado.", "Rode ./instalar.sh novamente.", obrigatorio=False)

    geral = "FAIL" if any(i["status"] == "FAIL" for i in itens) else ("WARN" if any(i["status"] == "WARN" for i in itens) else "PASS")
    return {"geral": geral, "itens": itens}
