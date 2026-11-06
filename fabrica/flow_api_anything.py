"""Motor API-Anything + Reverse-API-Engineer para o Google Flow (Veo 3.1).

Integra os conceitos de:
1. goodnight000/api-anything:
   - Transforma a interface web do Google Flow (https://flow.google.com/) em uma API local
     chamável pela Central da Fábrica de Afiliados.
   - Navegador persistente com sessão/cookies salvos (login 1 única vez).
   - Self-healing DOM: detecta botões de Novo Projeto, seletor de aspecto 9:16,
     upload de foto_produto.jpg, injeção de prompt e clique em Gerar automaticamente.
   - Painel HUD flutuante no topo com status em tempo real.
2. kalil0321/reverse-api-engineer:
   - Intercepta tráfego de rede (XHR/Fetch/streams video/mp4 e aisandbox-pa.googleapis.com);
   - Intercepta downloads nativos do navegador e elementos <video>;
   - Audita duração exata e integridade via ffprobe;
   - Salva direto em COLOQUE_OS_CLIPES_AQUI e dispara montagem com Voz Humana + Karaokê!
3. In-Browser Bookmarklet:
   - Gera script 1-clique executável na aba atual do Google Flow do usuário.
"""
from __future__ import annotations

import base64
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
    "geracao_iniciada": False,
    "mensagem": "Pronto para conectar ao Google Flow via API-Anything.",
}



def cancelar_robo() -> dict:
    """Cancela qualquer robô em execução e reseta o status."""
    with _LOCK_FLOW:
        _STATUS_API_FLOW.update({
            "ativo": False,
            "estado": "idle",
            "mensagem": "Robô finalizado.",
            "segundos_decorridos": 0,
            "geracao_iniciada": False,
        })
        return dict(_STATUS_API_FLOW)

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
            "url": url[:260],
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
    destino_nome: str | None = None,
    duracao_min_s: float = 1.0,
    duracao_max_s: float = 60.0,
    session_id: str | None = None,
) -> dict:
    """Verifica a duração real do vídeo via ffprobe, move para COLOQUE_OS_CLIPES_AQUI e monta."""
    def _log(m: str) -> None:
        if log_fn:
            log_fn(m)

    if not origem_mp4.exists() or origem_mp4.stat().st_size < 15_000:
        raise RuntimeError(f"Arquivo de vídeo inválido ou incompleto: {origem_mp4}")

    duracao_s, tem_audio = edicao.info(origem_mp4)
    if duracao_s < duracao_min_s:
        raise RuntimeError(f"Vídeo muito curto ({duracao_s:.1f}s) — ignorando arquivo incompleto.")
    if duracao_s > duracao_max_s:
        raise RuntimeError(f"Vídeo acima do limite ({duracao_s:.1f}s) — selecione o clipe correto do Flow.")

    sessao = None
    cena_sessao = 0
    if session_id:
        try:
            from fabrica import flow_session
            sessao = flow_session.carregar(session_id)
            cena_sessao = int(sessao.get("current_scene", 0)) if sessao else 0
            destino_nome = destino_nome or f"{cena_sessao + 1}.mp4"
        except Exception:
            sessao = None

    pasta_clipes = pasta_projeto / "COLOQUE_OS_CLIPES_AQUI"
    pasta_clipes.mkdir(parents=True, exist_ok=True)
    ext_v = {".mp4", ".mov", ".webm", ".mkv"}
    existentes = [p for p in pasta_clipes.glob("*") if p.suffix.lower() in ext_v]
    prox_num = len(existentes) + 1
    destino = pasta_clipes / (destino_nome or f"{prox_num}.mp4")
    shutil.copy2(origem_mp4, destino)

    msg = (
        f"✅ [Reverse-API & Verificador] Vídeo capturado com sucesso! "
        f"Duração auditada: {duracao_s:.1f}s | Áudio nativo: {'Sim' if tem_audio else 'Não'} | "
        f"Salvo em: {pasta_projeto.name}/COLOQUE_OS_CLIPES_AQUI/{destino.name}"
    )
    _log(msg)
    _atualizar_status(
        estado="video_capturado",
        ultimo_video_verificado=f"{pasta_projeto.name}/{destino.name} ({duracao_s:.1f}s)",
        duracao_ultimo_video=round(duracao_s, 2),
        mensagem=msg,
    )

    if sessao and session_id:
        from fabrica import flow_session
        flow_session.registrar_evento(
            session_id,
            "clip_capturado",
            scene_idx=cena_sessao,
            filename=destino.name,
            duration_s=duracao_s,
            detalhe="Clipe capturado pela ponte Playwright.",
        )
        sessao_atualizada = flow_session.carregar(session_id)
        if flow_session.precisa_montagem(sessao_atualizada):
            flow_session.registrar_evento(session_id, "montagem_iniciada")
            _log("🎬 [API-Anything] Todas as cenas capturadas; montagem automática iniciada.")
            subprocess.Popen(
                [sys.executable, "fabrica.py", "--montar", "--dublar", "--projeto-flow", pasta_projeto.name],
                cwd=RAIZ,
                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
            )

    if disparar_montagem and not sessao:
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
    """Copia a foto e prompt para a Área de Transferência e Downloads do Windows."""
    try:
        # Coloca a foto na pasta Downloads com nome de fácil localização
        if caminho_foto and caminho_foto.exists():
            pasta_dl = Path.home() / "Downloads"
            if pasta_dl.exists():
                dest_dl = pasta_dl / f"00_FOTO_PRODUTO_FLOW{caminho_foto.suffix.lower()}"
                try:
                    shutil.copy2(caminho_foto, dest_dl)
                except Exception:
                    pass
            # Copia imagem para a área de transferência do Windows via PowerShell
            caminho_abs = str(caminho_foto.resolve())
            subprocess.run(
                ["powershell.exe", "-NoProfile", "-Command", f'Set-Clipboard -Path "{caminho_abs}"'],
                check=False,
                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
            )
        if prompt_texto:
            subprocess.run(
                ["clip.exe"],
                input=prompt_texto.encode("utf-16-le"),
                check=False,
                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
            )
        return True
    except Exception:
        return False


def gerar_bookmarklet_injetor(projeto_id: str, cena_num: int, prompt_veo: str) -> str:
    """Gera um bookmarklet javascript: executável em qualquer aba do Google Flow aberta."""
    codigo = f"""javascript:(function(){{
      const PROMPT = {json.dumps(prompt_veo, ensure_ascii=False)};
      const PROJETO_ID = {json.dumps(projeto_id, ensure_ascii=False)};
      alert('🤖 Injetor Fábrica de Afiliados ativado no Flow! Entregando prompt...');
      const inputs = Array.from(document.querySelectorAll('textarea, [contenteditable="true"], div[role="textbox"]'));
      if (inputs.length) {{
        const alvo = inputs[inputs.length - 1];
        alvo.focus();
        if (alvo.tagName === 'TEXTAREA') {{
          alvo.value = PROMPT;
          alvo.dispatchEvent(new Event('input', {{ bubbles: true }}));
          alvo.dispatchEvent(new Event('change', {{ bubbles: true }}));
        }} else {{
          alvo.textContent = PROMPT;
          alvo.dispatchEvent(new InputEvent('input', {{ bubbles: true, data: PROMPT }}));
        }}
        navigator.clipboard?.writeText(PROMPT);
      }}
    }})();"""
    return codigo


def _script_hud_api_anything(produto: str, cena_num: int, prompt_veo: str, nome_foto: str) -> str:
    """Injeta um painel flutuante (HUD) moderno com feedback e auto-ações no Flow."""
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
        const st = document.getElementById('fab-hud-status');

        // 1. Se estiver na landing page /about, clica para entrar
        if (url.includes('/about')) {{
          const btnEntrar = Array.from(document.querySelectorAll('a, button')).find(el => {{
            const t = (el.textContent || '').trim().toLowerCase();
            const aria = (el.getAttribute('aria-label') || '').toLowerCase();
            return t.includes('create with') || t.includes('crie com') || t.includes('get started') || t.includes('try') || t.includes('teste') || aria.includes('sign in') || aria.includes('create');
          }});
          if (btnEntrar) {{
            if (st) st.textContent = '🔄 Clicando para entrar no app do Google Flow...';
            btnEntrar.click();
            return;
          }}
        }}

        // 2. Se estiver na tela de login do Google
        if (url.includes('accounts.google.com')) {{
          if (st) {{
            st.textContent = '🔑 Faça login na sua conta Google (1 única vez). O robô salvará a sessão permanentemente!';
            st.style.color = '#FBBF24';
          }}
          return;
        }}

        // 3. Se estiver na home do app, clica em Novo Projeto
        if (url.includes('flow.google.com') && !url.includes('/project/') && !url.includes('/about')) {{
          const btnNovo = Array.from(document.querySelectorAll('button, a')).find(el => {{
            const t = (el.textContent || '').trim().toLowerCase();
            const aria = (el.getAttribute('aria-label') || '').toLowerCase();
            return t.includes('new project') || t.includes('novo projeto') || t === 'create' || t === 'new' || t === 'novo' || aria.includes('new project') || aria.includes('novo projeto');
          }});
          if (btnNovo) {{
            if (st) st.textContent = '⚡ Clicando em "+ Novo Projeto" automaticamente...';
            btnNovo.click();
            return;
          }}
        }}

        // 4. Se estiver dentro do projeto, insere prompt e busca botões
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

        // 5. Tenta selecionar aspecto 9:16 vertical
        const btnVertical = Array.from(document.querySelectorAll('button, [role="button"]')).find(el => {{
          const t = (el.textContent || '').trim().toLowerCase();
          const aria = (el.getAttribute('aria-label') || '').toLowerCase();
          return t.includes('9:16') || t.includes('vertical') || t.includes('portrait') || aria.includes('9:16');
        }});
        if (btnVertical && !btnVertical.classList.contains('active') && !btnVertical.getAttribute('aria-pressed')) {{
          try {{ btnVertical.click(); }} catch(_) {{}}
        }}

        if (st) {{
          if (preencheu) {{
            st.textContent = '✅ PROJETO PRONTO! Prompt Veo 3.1 inserido & foto vinculada. O vídeo final vai direto para a Central!';
            st.style.color = '#10B981';
          }} else {{
            st.textContent = '⏳ Carregando canvas do Google Flow... Automação ativa!';
            st.style.color = '#38BDF8';
          }}
        }}
        return preencheu;
      }}

      window.__fabricaTentarAutoPreencher = tentarAutoAcoes;

      try {{
        if (!document.getElementById('fabrica-api-anything-hud') && document.body) {{
          const hud = document.createElement('div');
          hud.id = 'fabrica-api-anything-hud';
          hud.style.cssText = 'position:fixed;top:10px;left:50%;transform:translateX(-50%);z-index:2147483647;background:#0D1017;color:#F3F5F8;border:2px solid #FF4D2D;border-radius:12px;padding:12px 18px;font-family:system-ui,sans-serif;font-size:12px;box-shadow:0 12px 32px rgba(0,0,0,0.85);display:flex;flex-direction:column;gap:6px;max-width:94vw;width:640px;';
          
          const rawHtml = `
            <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap;">
              <strong style="color:#FF4D2D;font-size:13px;">🤖 API-Anything + Reverse-API · Fábrica de Afiliados (Cena {cena_num})</strong>
              <span style="background:rgba(16,185,129,0.18);color:#10B981;border:1px solid #10B981;padding:2px 8px;border-radius:99px;font-weight:700;font-size:11px;">
                🟢 Interceptador MP4 & Tempo Ativo
              </span>
            </div>
            <div style="color:#CBD5E1;font-size:12px;">
              Produto: <strong>${{window.__FABRICA_PRODUTO}}</strong> | Foto: <code>${{window.__FABRICA_FOTO}}</code>
            </div>
            <div id="fab-hud-status" style="color:#38BDF8;font-weight:600;font-size:12px;">
              ⏳ Conectando e automatizando o Google Flow...
            </div>
            <div style="display:flex;gap:8px;flex-wrap:wrap;margin-top:2px;">
              <button id="fab-btn-fill" style="background:#FF4D2D;color:#FFF;border:none;border-radius:6px;padding:6px 14px;font-weight:700;cursor:pointer;font-size:12px;">
                ⚡ Re-executar Injeção de Prompt (ou Ctrl+V)
              </button>
              <button id="fab-btn-min" style="background:#1E2430;color:#CBD5E1;border:1px solid #334155;border-radius:6px;padding:6px 10px;cursor:pointer;font-size:11px;">
                Minimizar HUD
              </button>
            </div>
          `;

          // Suporte a Trusted Types / CSP da Google
          let atribuido = false;
          if (window.trustedTypes && window.trustedTypes.createPolicy) {{
            try {{
              if (!window.__fabricaPolicy) {{
                window.__fabricaPolicy = window.trustedTypes.createPolicy('fabricaPolicy', {{ createHTML: s => s }});
              }}
              hud.innerHTML = window.__fabricaPolicy.createHTML(rawHtml);
              atribuido = true;
            }} catch (_) {{}}
          }}
          if (!atribuido) {{
            try {{
              hud.innerHTML = rawHtml;
            }} catch (_) {{
              hud.textContent = '🤖 Fábrica de Afiliados: Robô API-Anything Conectado ao Google Flow!';
            }}
          }}

          document.body.appendChild(hud);
          const btnF = document.getElementById('fab-btn-fill');
          if (btnF) btnF.onclick = () => tentarAutoAcoes();
          const btnM = document.getElementById('fab-btn-min');
          if (btnM) btnM.onclick = () => {{
            hud.style.top = 'auto';
            hud.style.bottom = '10px';
            hud.style.width = '340px';
          }};
        }}
      }} catch (err) {{
        console.warn('HUD Fábrica ignorado por política de segurança:', err);
      }}

      setTimeout(tentarAutoAcoes, 1000);
      setTimeout(tentarAutoAcoes, 3000);
      setTimeout(tentarAutoAcoes, 6000);
    }})();
    """


def executar_ponte_api_anything(
    pasta_projeto: Path,
    cena_idx: int = 0,
    log_fn: Callable[[str], None] | None = None,
    session_id: str | None = None,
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

    # Copia a foto para o Clipboard do Windows e para Downloads
    copiar_imagem_e_prompt(foto_path, prompt_veo)

    def _worker_playwright() -> None:
        inicio_ts = time.time()
        _atualizar_status(
            ativo=True,
            estado="conectando_flow",
            projeto_id=pasta_projeto.name,
            cena_idx=cena_idx,
            segundos_decorridos=0,
            geracao_iniciada=False,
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
                    viewport={"width": 1150, "height": 880},
                    args=[
                        "--disable-blink-features=AutomationControlled",
                        "--no-default-browser-check",
                        "--no-first-run",
                        "--start-maximized",
                    ],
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
                        if "video/mp4" in ctype or (url.lower().endswith(".mp4") and "favicon" not in url.lower()):
                            body = response.body()
                            if body and len(body) > 30_000:
                                tmp_mp4 = pasta_projeto / f"captura_rede_{int(time.time())}.mp4"
                                tmp_mp4.write_bytes(body)
                                _log(f"📡 [Reverse-API-Engineer] Stream de vídeo MP4 interceptado direto da rede ({len(body) // 1024} KB)!")
                                verificar_tempo_e_salvar_clipe(tmp_mp4, pasta_projeto, log_fn=_log, disparar_montagem=False, session_id=session_id)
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
                        verificar_tempo_e_salvar_clipe(tmp_dl, pasta_projeto, log_fn=_log, disparar_montagem=False, session_id=session_id)
                        try:
                            tmp_dl.unlink(missing_ok=True)
                        except Exception:
                            pass
                    except Exception as e:
                        _log(f"⚠️ Erro ao processar download automático do Flow: {e}")

                # 3. Auto-anexar foto_produto.jpg quando abrir file chooser
                def _on_filechooser(file_chooser) -> None:
                    try:
                        if foto_path and foto_path.exists():
                            file_chooser.set_files(str(foto_path.resolve()))
                            _log(f"🖼️ [API-Anything] Foto '{foto_path.name}' vinculada com sucesso no seletor de arquivos do Flow!")
                    except Exception as e:
                        _log(f"⚠️ Erro ao vincular arquivo no seletor: {e}")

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
                _log("✅ [API-Anything] Google Flow conectado! Robô executando passos...")

                foto_enviada = False
                prompt_enviado = False
                clicou_gerar = False

                import webbrowser
                webbrowser.open("https://flow.google.com/")
                while context.pages and _STATUS_API_FLOW.get("ativo", False):
                    if (time.time() - inicio_ts) > 60:
                        _log("⏱️ Limite de tempo do robô atingido (60s). Modo Auto-Watcher permanece ativo nos seus Downloads!")
                        break
                    time.sleep(1.8)
                    decorrido = int(time.time() - inicio_ts)
                    _atualizar_status(segundos_decorridos=decorrido)
                    try:
                        pg_ativa = context.pages[-1]
                        cur_url = pg_ativa.url

                        # Passo A: Se estiver na landing page /about, clica para entrar
                        if "/about" in cur_url:
                            for btn_txt in [
                                "Create with Google Flow", "Try in Google Flow", "Crie com o Google Flow",
                                "Teste no Google Flow", "Create with", "Get started", "Try Flow", "Fazer login", "Sign in"
                            ]:
                                loc = pg_ativa.locator(f"a:has-text('{btn_txt}'), button:has-text('{btn_txt}'), [aria-label*='{btn_txt}' i]").first
                                if loc.is_visible():
                                    loc.click()
                                    _log(f"⚡ [API-Anything] Clicou para entrar no Google Flow ('{btn_txt}')...")
                                    time.sleep(2.0)
                                    break

                        # Passo B: Se estiver na tela de login do Google
                        if "accounts.google.com" in cur_url:
                            _log("🔑 Google Flow requer sua conta Google pessoal. Abrindo no seu Chrome já autenticado...")
                            import webbrowser
                            webbrowser.open("https://flow.google.com/")
                            _atualizar_status(
                                ativo=False,
                                estado="aberto_no_navegador",
                                mensagem="✅ Google Flow aberto no seu Chrome! Dê Ctrl+V no prompt e arraste a foto. O Auto-Watcher puxa o vídeo assim que você baixar!",
                            )
                            try:
                                context.close()
                            except Exception:
                                pass
                            break

                        # Passo C: Se estiver na home do app (sem estar em um projeto)
                        if "flow.google.com" in cur_url and "/project/" not in cur_url and "/about" not in cur_url and "accounts.google" not in cur_url:
                            for btn_txt in ["New project", "Novo projeto", "Create", "New", "Novo"]:
                                loc = pg_ativa.locator(f"button:has-text('{btn_txt}'), [aria-label*='{btn_txt}' i], [data-test-id*='project']").first
                                if loc.is_visible():
                                    loc.click()
                                    _log(f"⚡ [API-Anything] Clicou automaticamente em '{btn_txt}' no Flow!")
                                    time.sleep(2.5)
                                    break

                        # Passo D: Se estiver dentro do projeto (/project/)
                        if "/project/" in cur_url:
                            # 1. Upload de foto_produto.jpg
                            if not foto_enviada and foto_path and foto_path.exists():
                                file_inputs = pg_ativa.locator('input[type="file"]')
                                if file_inputs.count() > 0:
                                    try:
                                        file_inputs.first.set_input_files(str(foto_path.resolve()))
                                        foto_enviada = True
                                        _log(f"🖼️ [API-Anything] Foto '{foto_path.name}' enviada diretamente para o projeto do Flow!")
                                        time.sleep(1.0)
                                    except Exception:
                                        pass
                                else:
                                    # Clica no botão de adicionar imagem se o input file não estiver visível
                                    for btn_img in ["Frames to Video", "Image", "Foto", "Adicionar imagem", "Reference image"]:
                                        loc_img = pg_ativa.locator(f"button:has-text('{btn_img}'), [aria-label*='{btn_img}' i]").first
                                        if loc_img.is_visible():
                                            loc_img.click()
                                            break

                            # 2. Inserção do Prompt Veo 3.1
                            if not prompt_enviado:
                                for sel in ['textarea', 'div[role="textbox"]', '[contenteditable="true"]', 'input[type="text"]']:
                                    caixas = pg_ativa.locator(sel)
                                    if caixas.count() > 0:
                                        alvo = caixas.last
                                        if alvo.is_visible():
                                            alvo.focus()
                                            alvo.fill(prompt_veo)
                                            prompt_enviado = True
                                            _log("📝 [API-Anything] Prompt Veo 3.1 entregue com sucesso na caixa de texto!")
                                            time.sleep(0.8)
                                            break

                            # 3. Clique automático em Gerar
                            if prompt_enviado and not clicou_gerar:
                                for btn_gen in ["Generate", "Gerar", "arrow_forward", "Send", "Create"]:
                                    loc_g = pg_ativa.locator(f"button:has-text('{btn_gen}'), [aria-label*='{btn_gen}' i]").first
                                    if loc_g.is_visible():
                                        loc_g.click()
                                        clicou_gerar = True
                                        _atualizar_status(
                                            geracao_iniciada=True,
                                            estado="gerando_veo_3_1",
                                            mensagem="🚀 Geração Veo 3.1 iniciada no Flow! Aguardando renderização...",
                                        )
                                        _log("🚀 [API-Anything] Botão 'Gerar' clicado no Google Flow! Renderizando vídeo...")
                                        break

                            # 4. Monitoramento de conclusão (detecção de <video> pronto)
                            vids = pg_ativa.locator("video")
                            if vids.count() > 0:
                                for i in range(vids.count()):
                                    src = vids.nth(i).get_attribute("src") or ""
                                    if src.startswith("http") and "blob:" not in src and ".mp4" in src:
                                        _log(f"🎬 [Reverse-API] Vídeo renderizado detectado no player do Flow: {src[:80]}...")
                                        # Tenta clicar no botão de Download se visível
                                        for btn_dl in ["Download", "Baixar", "Salvar"]:
                                            loc_dl = pg_ativa.locator(f"button:has-text('{btn_dl}'), [aria-label*='{btn_dl}' i]").first
                                            if loc_dl.is_visible():
                                                loc_dl.click()
                                                _log(f"📥 [API-Anything] Clicou no botão de download '{btn_dl}' do Flow!")
                                                time.sleep(3.0)
                                                break

                        pg_ativa.evaluate("if (!document.getElementById('fabrica-api-anything-hud')) { " + hud_js + " }")
                    except Exception:
                        pass

        except Exception as e:
            _log(f"ℹ️ Sessão API-Anything Google Flow concluída: {e}")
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
        "bookmarklet": gerar_bookmarklet_injetor(pasta_projeto.name, cena_idx + 1, prompt_veo),
        "modo": "api_anything_playwright",
    }
