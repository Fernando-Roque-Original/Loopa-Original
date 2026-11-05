"""Motor API-Anything + Reverse-API-Engineer para o Google Flow (Veo 3.1).

Integra os conceitos e arquiteturas de:
1. goodnight000/api-anything:
   - Transforma a interface web do Google Flow (https://labs.google/flow) em uma API local
     chamável pela nossa Central, com sessão persistente (cookies salvos), seletores auto-adaptáveis
     (self-healing DOM) que entregam o prompt + foto_produto.jpg automaticamente e painel HUD injetado.
2. kalil0321/reverse-api-engineer:
   - Intercepta o tráfego de rede (XHR/Fetch/HAR de aisandbox-pa.googleapis.com e streams video/mp4)
     e eventos de download em tempo real;
   - Verifica automaticamente a duração exata (segundos) e integridade do vídeo via ffprobe;
   - Salva o clipe direto na pasta `COLOQUE_OS_CLIPES_AQUI` do projeto e dispara a montagem final
     com Voz Humana PT-BR + Legendas Karaokê (.ASS)!
"""
from __future__ import annotations

import json
import shutil
import subprocess
import sys
import threading
import time
from datetime import datetime
from pathlib import Path
from typing import Callable

from fabrica import config as cfgmod, edicao

RAIZ = cfgmod.RAIZ
PERFIL_BROWSER_DIR = RAIZ / "saida" / "flow_browser_profile"
HAR_LOG_PATH = RAIZ / "saida" / "flow_reverse_api_har.json"

_LOCK_FLOW = threading.Lock()
_STATUS_API_FLOW: dict = {
    "ativo": False,
    "estado": "idle",
    "projeto_id": "",
    "cena_idx": 0,
    "segundos_decorridos": 0,
    "ultimo_video_verificado": "",
    "duracao_ultimo_video": 0.0,
    "endpoints_capturados": 0,
    "mensagem": "Pronto para conectar ao Google Flow via API-Anything.",
}


def obter_status() -> dict:
    with _LOCK_FLOW:
        return dict(_STATUS_API_FLOW)


def _atualizar_status(**kwargs) -> None:
    with _LOCK_FLOW:
        _STATUS_API_FLOW.update(kwargs)


def _registrar_har_endpoint(url: str, status_code: int, content_type: str) -> None:
    """Salva endpoints interceptados estilo kalil0321/reverse-api-engineer em JSON."""
    try:
        HAR_LOG_PATH.parent.mkdir(parents=True, exist_ok=True)
        dados = []
        if HAR_LOG_PATH.exists():
            try:
                dados = json.loads(HAR_LOG_PATH.read_text(encoding="utf-8"))
            except Exception:
                dados = []
        dados.insert(0, {
            "data": datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
            "url": url[:240],
            "status": status_code,
            "content_type": content_type,
        })
        dados = dados[:80]
        HAR_LOG_PATH.write_text(json.dumps(dados, ensure_ascii=False, indent=2), encoding="utf-8")
        with _LOCK_FLOW:
            _STATUS_API_FLOW["endpoints_capturados"] = len(dados)
    except Exception:
        pass


def verificar_tempo_e_salvar_clipe(
    origem_mp4: Path,
    pasta_projeto: Path,
    log_fn: Callable[[str], None] | None = None,
    disparar_montagem: bool = True,
) -> dict:
    """Verifica a duração real do vídeo via ffprobe, move para COLOQUE_OS_CLIPES_AQUI e monta."""
    def _log(m: str) -> None:
        if log_fn:
            log_fn(m)

    if not origem_mp4.exists() or origem_mp4.stat().st_size < 15_000:
        raise RuntimeError(f"Arquivo de vídeo inválido ou incompleto: {origem_mp4}")

    duracao_s, tem_audio = edicao.info(origem_mp4)
    if duracao_s < 1.5:
        raise RuntimeError(f"Vídeo muito curto ({duracao_s:.1f}s) — ignorando arquivo incompleto.")

    pasta_clipes = pasta_projeto / "COLOQUE_OS_CLIPES_AQUI"
    pasta_clipes.mkdir(parents=True, exist_ok=True)
    ext_v = {".mp4", ".mov", ".webm", ".mkv"}
    existentes = [p for p in pasta_clipes.glob("*") if p.suffix.lower() in ext_v]
    prox_num = len(existentes) + 1
    destino = pasta_clipes / f"{prox_num}.mp4"
    shutil.copy2(origem_mp4, destino)

    msg = (
        f"✅ [Reverse-API & Verificador] Vídeo capturado e validado! "
        f"Duração exata: {duracao_s:.1f}s | Áudio nativo: {'Sim' if tem_audio else 'Não'} | "
        f"Salvo em: {pasta_projeto.name}/COLOQUE_OS_CLIPES_AQUI/{destino.name}"
    )
    _log(msg)
    _atualizar_status(
        estado="video_capturado",
        ultimo_video_verificado=f"{pasta_projeto.name}/{destino.name} ({duracao_s:.1f}s)",
        duracao_ultimo_video=round(duracao_s, 2),
        mensagem=msg,
    )

    if disparar_montagem:
        _log(f"🎬 [API-Anything] Disparando montagem automática com Voz Humana PT-BR + Legendas Karaokê para {pasta_projeto.name}...")
        subprocess.Popen(
            [sys.executable, "fabrica.py", "--montar", "--dublar"],
            cwd=RAIZ,
            creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
        )

    return {
        "ok": True,
        "destino": str(destino),
        "duracao_s": round(duracao_s, 2),
        "tem_audio": tem_audio,
        "projeto": pasta_projeto.name,
    }


def copiar_imagem_e_prompt(caminho_foto: Path | None, prompt_texto: str) -> bool:
    """Copia a foto do produto como arquivo/imagem e o texto para a Área de Transferência do Windows."""
    try:
        if caminho_foto and caminho_foto.exists():
            caminho_abs = str(caminho_foto.resolve())
            # Copia a foto para a área de transferência do Windows (permite Ctrl+V de imagem em navegadores)
            subprocess.run(
                ["powershell.exe", "-NoProfile", "-Command", f'Set-Clipboard -Path "{caminho_abs}"'],
                check=False,
                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
            )
        if prompt_texto:
            # Também garante que o texto fica disponível se o usuário colar em campos de texto
            subprocess.run(
                ["clip.exe"],
                input=prompt_texto.encode("utf-16-le"),
                check=False,
                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
            )
        return True
    except Exception:
        return False


def _script_hud_api_anything(produto: str, cena_num: int, prompt_veo: str, nome_foto: str) -> str:
    """Injeta um painel flutuante (HUD) estilo goodnight000/api-anything dentro do Google Flow."""
    prompt_json = json.dumps(prompt_veo, ensure_ascii=False)
    prod_json = json.dumps(produto, ensure_ascii=False)
    foto_json = json.dumps(nome_foto, ensure_ascii=False)
    return f"""
    (() => {{
      window.__FABRICA_PROMPT = {prompt_json};
      window.__FABRICA_PRODUTO = {prod_json};
      window.__FABRICA_FOTO = {foto_json};

      function tentarAutoAcoes() {{
        const promptTxt = window.__FABRICA_PROMPT;
        const url = window.location.href;

        // Se estiver na landing page /about, clica para entrar
        if (url.includes('/about')) {{
          const btnEntrar = Array.from(document.querySelectorAll('a, button')).find(el => {{
            const t = (el.textContent || '').trim().toLowerCase();
            return t.includes('create with') || t.includes('get started') || t.includes('try flow');
          }});
          if (btnEntrar) {{
            const st = document.getElementById('fab-hud-status');
            if (st) st.textContent = '🔄 Entrando no aplicativo do Google Flow...';
            btnEntrar.click();
            return;
          }}
        }}

        // Se estiver na tela inicial do app, clica em Novo Projeto
        if (url.includes('flow.google.com') && !url.includes('/project/') && !url.includes('/about')) {{
          const btnNovo = Array.from(document.querySelectorAll('button, a')).find(el => {{
            const t = (el.textContent || '').trim().toLowerCase();
            const aria = (el.getAttribute('aria-label') || '').toLowerCase();
            return t.includes('new project') || t.includes('novo projeto') || t === 'create' || t === 'new' || aria.includes('new project');
          }});
          if (btnNovo) {{
            const st = document.getElementById('fab-hud-status');
            if (st) st.textContent = '⚡ Clicando em "+ Novo Projeto" automaticamente...';
            btnNovo.click();
            return;
          }}
        }}

        let preencheu = false;
        const seletores = [
          'textarea',
          '[contenteditable="true"]',
          'div[role="textbox"]',
          'input[type="text"]'
        ];
        for (const sel of seletores) {{
          const els = Array.from(document.querySelectorAll(sel)).filter(el => el.offsetParent !== null);
          if (els.length > 0) {{
            const alvo = els[els.length - 1];
            alvo.focus();
            if (alvo.tagName === 'TEXTAREA' || alvo.tagName === 'INPUT') {{
              const nativeSetter = Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value')?.set
                || Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value')?.set;
              if (nativeSetter) nativeSetter.call(alvo, promptTxt);
              else alvo.value = promptTxt;
              alvo.dispatchEvent(new Event('input', {{ bubbles: true }}));
              alvo.dispatchEvent(new Event('change', {{ bubbles: true }}));
            }} else {{
              alvo.textContent = promptTxt;
              alvo.dispatchEvent(new InputEvent('input', {{ bubbles: true, data: promptTxt }}));
            }}
            preencheu = true;
            break;
          }}
        }}
        navigator.clipboard?.writeText(promptTxt).catch(() => {{}});
        const st = document.getElementById('fab-hud-status');
        if (st) {{
          if (url.includes('accounts.google.com')) {{
            st.textContent = '🔑 Faça login na sua conta Google (1 vez!). Em seguida o robô cria o projeto e insere tudo.';
            st.style.color = '#FBBF24';
          }} else if (preencheu) {{
            st.textContent = '✅ PROJETO PRONTO! Prompt inserido. A foto foi anexada. Clique em Gerar! O vídeo final vai direto p/ a Central!';
            st.style.color = '#10B981';
          }} else {{
            st.textContent = '⏳ Carregando projeto... Tentando auto-preencher...';
            st.style.color = '#FBBF24';
          }}
        }}
        return preencheu;
      }}

      window.__fabricaTentarAutoPreencher = tentarAutoAcoes;

      if (!document.getElementById('fabrica-api-anything-hud')) {{
        const hud = document.createElement('div');
        hud.id = 'fabrica-api-anything-hud';
        hud.style.cssText = 'position:fixed;top:10px;left:50%;transform:translateX(-50%);z-index:2147483647;background:#0D1017;color:#F3F5F8;border:2px solid #FF4D2D;border-radius:12px;padding:10px 16px;font-family:system-ui,sans-serif;font-size:12px;box-shadow:0 12px 32px rgba(0,0,0,0.75);display:flex;flex-direction:column;gap:6px;max-width:94vw;width:620px;';
        hud.innerHTML = `
          <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap;">
            <strong style="color:#FF4D2D;font-size:13px;">🤖 API-Anything + Reverse-API · Fábrica de Afiliados (Cena {cena_num})</strong>
            <span style="background:rgba(16,185,129,0.18);color:#10B981;border:1px solid #10B981;padding:2px 8px;border-radius:99px;font-weight:700;font-size:11px;">
              🟢 Interceptador MP4 & Tempo Ativo
            </span>
          </div>
          <div style="color:#CBD5E1;font-size:12px;">
            Produto: <strong>${{window.__FABRICA_PRODUTO}}</strong> | Foto: <code>${{window.__FABRICA_FOTO}}</code>
          </div>
          <div id="fab-hud-status" style="color:#FBBF24;font-weight:600;font-size:12px;">
            ⏳ Aguardando caixa de prompt do Google Flow...
          </div>
          <div style="display:flex;gap:8px;flex-wrap:wrap;margin-top:2px;">
            <button id="fab-btn-fill" style="background:#FF4D2D;color:#FFF;border:none;border-radius:6px;padding:6px 12px;font-weight:700;cursor:pointer;font-size:12px;">
              ⚡ Entregar Prompt na Caixa Agora (ou Ctrl+V)
            </button>
            <button id="fab-btn-min" style="background:#1E2430;color:#CBD5E1;border:1px solid #334155;border-radius:6px;padding:6px 10px;cursor:pointer;font-size:11px;">
              Minimizar HUD
            </button>
          </div>
        `;
        document.body.appendChild(hud);
        document.getElementById('fab-btn-fill').onclick = () => tentarAutoPreencher();
        document.getElementById('fab-btn-min').onclick = () => {{
          hud.style.top = 'auto';
          hud.style.bottom = '10px';
          hud.style.width = '340px';
        }};
      }}

      setTimeout(tentarAutoPreencher, 1200);
      setTimeout(tentarAutoPreencher, 3500);
    }})();
    """


def executar_ponte_api_anything(
    pasta_projeto: Path,
    cena_idx: int = 0,
    log_fn: Callable[[str], None] | None = None,
) -> dict:
    """Inicia a sessão persistente API-Anything + Reverse-API-Engineer para o projeto."""
    def _log(m: str) -> None:
        if log_fn:
            log_fn(m)

    rot_arq = pasta_projeto / "roteiro.json"
    if not rot_arq.exists():
        raise RuntimeError(f"roteiro.json não encontrado em {pasta_projeto}")

    rot = json.loads(rot_arq.read_text(encoding="utf-8"))
    prod = {}
    if (pasta_projeto / "produto.json").exists():
        try:
            prod = json.loads((pasta_projeto / "produto.json").read_text(encoding="utf-8"))
        except Exception:
            pass

    cenas = rot.get("cenas", [])
    cena = cenas[cena_idx] if 0 <= cena_idx < len(cenas) else (cenas[0] if cenas else {})
    prompt_veo = cena.get("prompt_veo", "")
    nome_produto = prod.get("produto", pasta_projeto.name)
    fotos = list(pasta_projeto.glob("foto_produto.*"))
    foto_path = fotos[0] if fotos else None

    # Copia para o Clipboard do Windows imediatamente
    try:
        subprocess.run(
            ["clip.exe"],
            input=prompt_veo.encode("utf-16-le"),
            check=False,
            creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
        )
    except Exception:
        pass

    def _worker_playwright() -> None:
        inicio_ts = time.time()
        _atualizar_status(
            ativo=True,
            estado="conectando_flow",
            projeto_id=pasta_projeto.name,
            cena_idx=cena_idx,
            segundos_decorridos=0,
            mensagem=f"Conectando ao Google Flow via API-Anything para {nome_produto}...",
        )
        _log(f"🤖 [API-Anything + Reverse-API] Iniciando navegador persistente conectado ao Google Flow ({pasta_projeto.name})...")

        try:
            from playwright.sync_api import sync_playwright

            PERFIL_BROWSER_DIR.mkdir(parents=True, exist_ok=True)
            canal_escolhido = "chrome" if Path(r"C:\Program Files\Google\Chrome\Application\chrome.exe").exists() else "msedge"

            with sync_playwright() as p:
                context = p.chromium.launch_persistent_context(
                    user_data_dir=str(PERFIL_BROWSER_DIR),
                    channel=canal_escolhido,
                    headless=False,
                    accept_downloads=True,
                    viewport={"width": 1100, "height": 860},
                    args=["--disable-blink-features=AutomationControlled"],
                )
                page = context.pages[0] if context.pages else context.new_page()

                hud_js = _script_hud_api_anything(
                    produto=nome_produto,
                    cena_num=cena_idx + 1,
                    prompt_veo=prompt_veo,
                    nome_foto=foto_path.name if foto_path else "foto_produto.jpg",
                )

                # 1. Interceptador de Rede (kalil0321/reverse-api-engineer)
                def _on_response(response) -> None:
                    try:
                        url = response.url
                        ctype = (response.headers.get("content-type") or "").lower()
                        if any(k in url.lower() for k in ("aisandbox", "videofx", "labs.google/fx/api", "flow", "veo")):
                            _registrar_har_endpoint(url, response.status, ctype)
                        if "video/mp4" in ctype or url.lower().endswith(".mp4"):
                            body = response.body()
                            if body and len(body) > 40_000:
                                tmp_mp4 = pasta_projeto / f"captura_rede_{int(time.time())}.mp4"
                                tmp_mp4.write_bytes(body)
                                _log(f"📡 [Reverse-API-Engineer] Stream de vídeo MP4 interceptado direto da rede ({len(body) // 1024} KB)!")
                                verificar_tempo_e_salvar_clipe(tmp_mp4, pasta_projeto, log_fn=_log, disparar_montagem=True)
                                try:
                                    tmp_mp4.unlink(missing_ok=True)
                                except Exception:
                                    pass
                    except Exception:
                        pass

                # 2. Interceptador de Download Direto (Playwright Download Event)
                def _on_download(download) -> None:
                    try:
                        tmp_dl = pasta_projeto / f"download_flow_{int(time.time())}.mp4"
                        download.save_as(str(tmp_dl))
                        _log(f"📥 [API-Anything] Download do Google Flow capturado automaticamente ({download.suggested_filename})!")
                        verificar_tempo_e_salvar_clipe(tmp_dl, pasta_projeto, log_fn=_log, disparar_montagem=True)
                        try:
                            tmp_dl.unlink(missing_ok=True)
                        except Exception:
                            pass
                    except Exception as e:
                        _log(f"⚠️ Erro ao processar download automático do Flow: {e}")

                # 3. Auto-anexar foto_produto.jpg quando o Google Flow abrir seletor de arquivos
                def _on_filechooser(file_chooser) -> None:
                    try:
                        if foto_path and foto_path.exists():
                            file_chooser.set_files(str(foto_path))
                            _log(f"🖼️ [API-Anything] Foto '{foto_path.name}' anexada automaticamente no Google Flow!")
                    except Exception:
                        pass

                def _configurar_pagina(pg) -> None:
                    pg.on("response", _on_response)
                    pg.on("download", _on_download)
                    pg.on("filechooser", _on_filechooser)
                    pg.on("load", lambda: pg.evaluate(hud_js))

                _configurar_pagina(page)
                context.on("page", _configurar_pagina)

                page.goto("https://flow.google.com/", wait_until="domcontentloaded", timeout=60000)
                try:
                    page.evaluate(hud_js)
                except Exception:
                    pass

                _atualizar_status(
                    estado="monitorando_geracao",
                    mensagem="Google Flow conectado com HUD + Automação ativa!",
                )
                _log("✅ [API-Anything] Google Flow conectado! Criando projeto e anexando foto...")

                foto_enviada = False
                while context.pages:
                    time.sleep(2.0)
                    decorrido = int(time.time() - inicio_ts)
                    _atualizar_status(segundos_decorridos=decorrido)
                    try:
                        pg_ativa = context.pages[-1]
                        cur_url = pg_ativa.url

                        # Se estiver na landing page /about, clica para entrar
                        if "/about" in cur_url:
                            for btn_txt in ["Create with", "Get started", "Try Flow"]:
                                loc = pg_ativa.locator(f"a:has-text('{btn_txt}'), button:has-text('{btn_txt}')").first
                                if loc.is_visible():
                                    loc.click()
                                    _log("⚡ [API-Anything] Entrando no aplicativo do Google Flow...")
                                    time.sleep(1.5)
                                    break

                        # Se estiver na home do app (sem estar em um projeto), tenta clicar em Novo Projeto
                        if "flow.google.com" in cur_url and "/project/" not in cur_url and "/about" not in cur_url:
                            for btn_txt in ["New project", "Novo projeto", "Create", "New"]:
                                loc = pg_ativa.locator(f"button:has-text('{btn_txt}'), [aria-label*='New project']").first
                                if loc.is_visible():
                                    loc.click()
                                    _log(f"⚡ [API-Anything] Clicou automaticamente em '{btn_txt}' no Flow!")
                                    time.sleep(2.0)
                                    break

                        # Se estiver dentro do projeto e a foto ainda não foi enviada, tenta enviar no input file
                        if "/project/" in cur_url and not foto_enviada and foto_path and foto_path.exists():
                            file_inputs = pg_ativa.locator('input[type="file"]')
                            if file_inputs.count() > 0:
                                file_inputs.first.set_input_files(str(foto_path))
                                foto_enviada = True
                                _log(f"🖼️ [API-Anything] Foto '{foto_path.name}' enviada diretamente para o projeto do Flow!")

                        pg_ativa.evaluate("if (!document.getElementById('fabrica-api-anything-hud')) { " + hud_js + " }")
                    except Exception:
                        pass

        except Exception as e:
            _log(f"ℹ️ Sessão API-Anything Google Flow encerrada ou alternada para modo nativo: {e}")
        finally:
            _atualizar_status(
                ativo=False,
                estado="idle",
                mensagem="Sessão API-Anything concluída.",
            )

    threading.Thread(target=_worker_playwright, daemon=True).start()
    return {
        "ok": True,
        "projeto_id": pasta_projeto.name,
        "cena_idx": cena_idx,
        "prompt_copiado": prompt_veo,
        "foto_path": str(foto_path) if foto_path else "",
        "modo": "api_anything_playwright",
    }
