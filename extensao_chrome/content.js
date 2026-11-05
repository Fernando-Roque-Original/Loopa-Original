// ==============================================================================
// Fábrica de Afiliados · Extensão Chrome Oficial de Auto-Pilot do Google Flow
// Versão 2.0: HUD Arrastável, Seletor de Produtos, Foto de Referência & Injeção Veo 3.1
// ==============================================================================

(function() {
  const API_CENTRAL = 'http://127.0.0.1:8765';
  let DADOS_TAREFA = null;
  let hudElement = null;
  let pillElement = null;
  let isMinimized = localStorage.getItem('fab_hud_min') === 'true';
  let isDragging = false;
  let dragStartX = 0;
  let dragStartY = 0;
  let initialLeft = 0;
  let initialTop = 0;

  console.log('[Fábrica de Afiliados] Auto-Pilot Extension 2.0 Ativa no Google Flow!');

  async function obterTarefaAtiva(projetoId = '', cenaIdx = null) {
    try {
      const q = new URLSearchParams();
      if (projetoId) q.set('projeto_id', projetoId);
      if (cenaIdx !== null) q.set('cena_idx', cenaIdx);
      const url = `${API_CENTRAL}/api/flow/tarefa_ativa` + (q.toString() ? `?${q.toString()}` : '');
      const res = await fetch(url, { headers: { 'Cache-Control': 'no-cache' } });
      if (!res.ok) return null;
      return await res.json();
    } catch (e) {
      return null;
    }
  }

  async function trocarProjetoAtivo(projetoId, cenaIdx = 0) {
    try {
      await fetch(`${API_CENTRAL}/api/flow/selecionar_projeto`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ projeto_id: projetoId, cena_idx: cenaIdx })
      });
      const dados = await obterTarefaAtiva(projetoId, cenaIdx);
      if (dados) {
        DADOS_TAREFA = dados;
        renderizarHud(dados);
      }
    } catch (e) {
      console.warn('[Fábrica Auto-Pilot] Erro ao trocar projeto:', e);
    }
  }

  function injetarTextoNativo(elemento, texto) {
    if (!elemento) return;
    elemento.focus();

    // Suporte para textarea e input normais
    if (elemento.tagName === 'TEXTAREA' || elemento.tagName === 'INPUT') {
      const proto = Object.getPrototypeOf(elemento);
      const setter = Object.getOwnPropertyDescriptor(proto, 'value')?.set || Object.getOwnPropertyDescriptor(elemento, 'value')?.set;
      if (setter) {
        setter.call(elemento, texto);
      } else {
        elemento.value = texto;
      }
      elemento.dispatchEvent(new Event('input', { bubbles: true }));
      elemento.dispatchEvent(new Event('change', { bubbles: true }));
      return;
    }

    // Suporte para div contenteditable (utilizado por frameworks modernos da Google)
    try {
      document.execCommand('selectAll', false, null);
      document.execCommand('insertText', false, texto);
      elemento.dispatchEvent(new InputEvent('input', { bubbles: true, data: texto }));
    } catch (e) {
      elemento.textContent = texto;
      elemento.dispatchEvent(new Event('input', { bubbles: true }));
    }
  }

  async function tentarAnexarImagemNoFlow(fotoUrlAbsoluta, elementoAlvo) {
    if (!fotoUrlAbsoluta) return false;
    try {
      const resp = await fetch(fotoUrlAbsoluta);
      if (!resp.ok) return false;
      const blob = await resp.blob();
      const ext = blob.type.includes('png') ? 'png' : 'jpg';
      const file = new File([blob], `00_FOTO_PRODUTO_FLOW.${ext}`, { type: blob.type || 'image/jpeg' });

      // 1. Tenta simular evento de Paste com DataTransfer no elemento ativo
      try {
        const dt = new DataTransfer();
        dt.items.add(file);
        const pasteEv = new ClipboardEvent('paste', {
          bubbles: true,
          cancelable: true,
          clipboardData: dt
        });
        (elementoAlvo || document.activeElement || document.body).dispatchEvent(pasteEv);
      } catch (_) {}

      // 2. Procura input[type="file"] oculto no Flow e atribui arquivo
      try {
        const fileInputs = Array.from(document.querySelectorAll('input[type="file"]'));
        for (const fi of fileInputs) {
          const dt2 = new DataTransfer();
          dt2.items.add(file);
          fi.files = dt2.files;
          fi.dispatchEvent(new Event('change', { bubbles: true }));
          fi.dispatchEvent(new Event('input', { bubbles: true }));
        }
      } catch (_) {}

      // 3. Grava também no Clipboard do navegador (ClipboardItem) para permitir Ctrl+V manual imediato
      if (navigator.clipboard && window.ClipboardItem) {
        try {
          const itemType = blob.type.includes('png') ? 'image/png' : 'image/jpeg';
          await navigator.clipboard.write([new ClipboardItem({ [itemType]: blob })]);
        } catch (_) {}
      }

      return true;
    } catch (err) {
      console.warn('[Fábrica Auto-Pilot] Não foi possível injetar imagem automaticamente:', err);
      return false;
    }
  }

  function encontrarBotaoGerar() {
    // 1. Botões com aria-label ou texto explícito
    const botoes = Array.from(document.querySelectorAll('button, [role="button"]'));
    let btn = botoes.find(b => {
      const aria = (b.getAttribute('aria-label') || b.title || '').toLowerCase();
      const txt = (b.innerText || '').toLowerCase();
      return aria.includes('generate') || aria.includes('gerar') || aria.includes('submit') || 
             aria.includes('send') || aria.includes('enviar') || txt.includes('gerar') || txt.includes('generate');
    });
    if (btn) return btn;

    // 2. Procura botão com ícone de seta ou SVG dentro do container do prompt
    const caixas = Array.from(document.querySelectorAll('textarea, [contenteditable="true"], div[role="textbox"]'));
    for (const cx of caixas) {
      const container = cx.closest('form') || cx.parentElement?.parentElement;
      if (container) {
        const btnsNoContainer = Array.from(container.querySelectorAll('button, [role="button"]'));
        if (btnsNoContainer.length > 0) {
          // No Google Flow o botão de envio é o botão com a seta à direita
          return btnsNoContainer[btnsNoContainer.length - 1];
        }
      }
    }

    return null;
  }

  function inicializarPosicaoHud() {
    if (!hudElement) return;
    const salva = localStorage.getItem('fab_hud_pos');
    if (salva) {
      try {
        const { top, left } = JSON.parse(salva);
        // Garante que não fique grudado no rodapé cobrindo a caixa e a setinha
        if (typeof top === 'number' && typeof left === 'number' && top < (window.innerHeight - 260)) {
          hudElement.style.top = `${Math.max(10, Math.min(window.innerHeight - 200, top))}px`;
          hudElement.style.left = `${Math.max(10, Math.min(window.innerWidth - 400, left))}px`;
          hudElement.style.right = 'auto';
          hudElement.style.bottom = 'auto';
          return;
        }
      } catch (_) {}
    }
    // Posição padrão: TOPO DIREITO (completamente livre da caixa de texto e da setinha no rodapé!)
    hudElement.style.top = '24px';
    hudElement.style.right = '28px';
    hudElement.style.left = 'auto';
    hudElement.style.bottom = 'auto';
  }

  function configurarArrasteHud() {
    const handle = document.getElementById('fab-hud-header');
    if (!handle || !hudElement) return;

    handle.onmousedown = (e) => {
      if (e.target.tagName === 'BUTTON' || e.target.tagName === 'SELECT') return;
      isDragging = true;
      const rect = hudElement.getBoundingClientRect();
      dragStartX = e.clientX;
      dragStartY = e.clientY;
      initialLeft = rect.left;
      initialTop = rect.top;
      handle.style.cursor = 'grabbing';
      e.preventDefault();
    };

    window.onmousemove = (e) => {
      if (!isDragging || !hudElement) return;
      const dx = e.clientX - dragStartX;
      const dy = e.clientY - dragStartY;
      const newLeft = Math.max(8, Math.min(window.innerWidth - hudElement.offsetWidth - 8, initialLeft + dx));
      const newTop = Math.max(8, Math.min(window.innerHeight - hudElement.offsetHeight - 8, initialTop + dy));
      hudElement.style.left = `${newLeft}px`;
      hudElement.style.top = `${newTop}px`;
      hudElement.style.right = 'auto';
      hudElement.style.bottom = 'auto';
    };

    window.onmouseup = () => {
      if (isDragging && hudElement) {
        isDragging = false;
        handle.style.cursor = 'grab';
        const rect = hudElement.getBoundingClientRect();
        localStorage.setItem('fab_hud_pos', JSON.stringify({ top: rect.top, left: rect.left }));
      }
    };
  }

  function alternarMinimizar(minimizar) {
    isMinimized = minimizar;
    localStorage.setItem('fab_hud_min', String(isMinimized));
    if (hudElement) hudElement.style.display = isMinimized ? 'none' : 'flex';
    if (pillElement) pillElement.style.display = isMinimized ? 'flex' : 'none';
  }

  function criarEstruturaBase() {
    if (!document.getElementById('fab-style-anim')) {
      const style = document.createElement('style');
      style.id = 'fab-style-anim';
      style.textContent = `
        @keyframes fabPulse {
          0% { box-shadow: 0 0 0 0 rgba(255, 77, 45, 0.6); }
          70% { box-shadow: 0 0 0 12px rgba(255, 77, 45, 0); }
          100% { box-shadow: 0 0 0 0 rgba(255, 77, 45, 0); }
        }
        .fab-pulse { animation: fabPulse 2s infinite; }
        .fab-scene-pill {
          background: rgba(255,255,255,0.08);
          border: 1px solid rgba(255,255,255,0.15);
          color: #CBD5E1;
          border-radius: 6px;
          padding: 3px 8px;
          font-size: 11px;
          font-weight: 700;
          cursor: pointer;
          transition: all 0.15s ease;
        }
        .fab-scene-pill:hover, .fab-scene-pill.active {
          background: #FF4D2D;
          border-color: #FF4D2D;
          color: #FFFFFF;
        }
      `;
      document.head.appendChild(style);
    }

    if (!hudElement) {
      hudElement = document.createElement('div');
      hudElement.id = 'fabrica-autopilot-hud';
      hudElement.style.cssText = `
        position: fixed;
        z-index: 99999999;
        background: rgba(14, 17, 24, 0.96);
        backdrop-filter: blur(14px);
        border: 2px solid #FF4D2D;
        border-radius: 14px;
        padding: 12px 16px;
        color: #F3F5F8;
        font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
        font-size: 12.5px;
        display: flex;
        flex-direction: column;
        gap: 10px;
        box-shadow: 0 20px 48px rgba(0,0,0,0.85);
        width: 390px;
        max-width: 90vw;
        user-select: none;
      `;
      document.body.appendChild(hudElement);
      inicializarPosicaoHud();
    }

    if (!pillElement) {
      pillElement = document.createElement('div');
      pillElement.id = 'fabrica-autopilot-pill';
      pillElement.style.cssText = `
        position: fixed;
        top: 24px;
        right: 28px;
        z-index: 99999998;
        background: #0E1118;
        border: 2px solid #FF4D2D;
        border-radius: 20px;
        padding: 6px 14px;
        color: #FFFFFF;
        font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
        font-size: 12px;
        font-weight: 800;
        cursor: pointer;
        display: none;
        align-items: center;
        gap: 8px;
        box-shadow: 0 8px 24px rgba(255, 77, 45, 0.35);
      `;
      pillElement.innerHTML = `<span>⚡</span> <span>Fábrica Auto-Pilot</span> <span style="font-size: 10px; color: #10B981;">● Online</span>`;
      pillElement.onclick = () => alternarMinimizar(false);
      document.body.appendChild(pillElement);
    }

    alternarMinimizar(isMinimized);
  }

  function renderizarHud(tarefa) {
    criarEstruturaBase();
    if (!tarefa || !tarefa.tem_tarefa) {
      hudElement.innerHTML = `
        <div id="fab-hud-header" style="display: flex; align-items: center; justify-content: space-between; cursor: grab; padding-bottom: 6px; border-bottom: 1px solid rgba(255,255,255,0.1);">
          <div style="font-weight: 800; color: #FF4D2D; display: flex; align-items: center; gap: 6px;">
            <span>⚡</span> Fábrica Auto-Pilot
          </div>
          <div style="display: flex; gap: 4px;">
            <button id="fab-btn-min" style="background: transparent; border: none; color: #94A3B8; font-size: 14px; cursor: pointer; padding: 0 4px;" title="Minimizar">─</button>
            <button id="fab-btn-close" style="background: transparent; border: none; color: #94A3B8; font-size: 14px; cursor: pointer; padding: 0 4px;" title="Fechar">✕</button>
          </div>
        </div>
        <div style="color: #94A3B8; font-size: 12px; padding: 8px 0;">
          🔍 Conectado à Central (Aguardando produto na fila)...<br>
          Selecione ou gere um produto na Central em <strong>http://127.0.0.1:8765</strong>!
        </div>
      `;
      document.getElementById('fab-btn-min').onclick = () => alternarMinimizar(true);
      document.getElementById('fab-btn-close').onclick = () => alternarMinimizar(true);
      configurarArrasteHud();
      return;
    }

    const prodNome = tarefa.produto || tarefa.projeto_id || 'Produto Ativo';
    const totalCenas = tarefa.total_cenas || (tarefa.cenas ? tarefa.cenas.length : 1);
    const cenaAtual = tarefa.cena_idx || 0;
    const fotoUrlAbs = tarefa.foto_url ? `${API_CENTRAL}${tarefa.foto_url}` : '';

    const opcoesProjetos = (tarefa.todos_projetos || []).map(p => {
      const sel = p.id === tarefa.projeto_id ? 'selected' : '';
      return `<option value="${p.id}" ${sel}>${p.produto || p.id}</option>`;
    }).join('');

    const cenasHtml = (tarefa.cenas || []).map((c, i) => {
      const ativa = i === cenaAtual ? 'active' : '';
      return `<button class="fab-scene-pill ${ativa}" data-cena="${i}">Cena ${i + 1} (8s)</button>`;
    }).join('');

    hudElement.innerHTML = `
      <!-- CABEÇALHO ARRASTÁVEL -->
      <div id="fab-hud-header" style="display: flex; align-items: center; justify-content: space-between; cursor: grab; padding-bottom: 6px; border-bottom: 1px solid rgba(255,255,255,0.1);">
        <div style="font-weight: 800; color: #FF4D2D; display: flex; align-items: center; gap: 6px; font-size: 12.5px;">
          <span>⚡</span> <span>Fábrica Auto-Pilot</span>
          <span style="font-size: 10px; color: #94A3B8; font-weight: 500;">(Arraste aqui ⠿)</span>
        </div>
        <div style="display: flex; gap: 6px; align-items: center;">
          <button id="fab-btn-min" style="background: rgba(255,255,255,0.08); border: 1px solid rgba(255,255,255,0.15); color: #F3F5F8; border-radius: 4px; font-size: 11px; padding: 2px 7px; cursor: pointer;" title="Minimizar painel">─ Minimizar</button>
          <button id="fab-btn-close" style="background: transparent; border: none; color: #94A3B8; font-size: 13px; cursor: pointer; padding: 0 4px;" title="Fechar">✕</button>
        </div>
      </div>

      <!-- SELETOR DE PRODUTOS DA CENTRAL -->
      <div style="display: flex; flex-direction: column; gap: 4px;">
        <div style="display: flex; justify-content: space-between; font-size: 11px; color: #94A3B8;">
          <span>PRODUTO ATIVO NO FLOW:</span>
          <span style="color: #10B981; font-weight: 700;">● Sincronizado</span>
        </div>
        <select id="fab-hud-select-proj" style="background: #191E2B; border: 1px solid #334155; border-radius: 6px; color: #F3F5F8; padding: 5px 8px; font-size: 12px; width: 100%; outline: none; cursor: pointer;">
          ${opcoesProjetos || `<option value="${tarefa.projeto_id}">${prodNome}</option>`}
        </select>
      </div>

      <!-- FOTO DE REFERÊNCIA & GATILHOS -->
      <div style="display: flex; gap: 10px; align-items: center; background: rgba(255,255,255,0.03); border: 1px solid rgba(255,255,255,0.08); border-radius: 8px; padding: 6px 10px;">
        ${fotoUrlAbs ? `
          <img id="fab-hud-thumb" src="${fotoUrlAbs}" draggable="true" alt="Foto Produto" style="width: 44px; height: 44px; object-fit: cover; border-radius: 6px; border: 1.5px solid #FF4D2D; cursor: grab; flex-shrink: 0;" title="Arraste esta imagem direto para o chat do Google Flow!" />
        ` : ''}
        <div style="flex: 1; min-width: 0;">
          <div style="font-weight: 700; font-size: 12px; color: #FFFFFF; white-space: nowrap; overflow: hidden; text-overflow: ellipsis;">
            ${prodNome}
          </div>
          <div style="font-size: 11px; color: #FF8A65; margin-top: 2px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis;">
            🎯 ${tarefa.gancho || 'Gancho Viral Ativo'}
          </div>
        </div>
      </div>

      <!-- CENAS DO VÍDEO -->
      ${tarefa.cenas && tarefa.cenas.length > 1 ? `
        <div style="display: flex; flex-direction: column; gap: 4px;">
          <div style="font-size: 10.5px; color: #94A3B8; font-weight: 600;">SELECIONAR CENA PARA GERAR:</div>
          <div style="display: flex; gap: 6px; flex-wrap: wrap;">
            ${cenasHtml}
          </div>
        </div>
      ` : ''}

      <!-- STATUS AO VIVO -->
      <div id="fab-hud-status" style="font-size: 11.5px; color: #CBD5E1; line-height: 1.35; background: rgba(0,0,0,0.3); border-radius: 6px; padding: 6px 8px;">
        <span style="color: #34D399; font-weight: 700;">✓ Prompt Cena ${cenaAtual + 1}/${totalCenas} Pronto</span> · Clique em <strong>"Injetar & Gerar Auto"</strong> para colar o prompt, anexar a imagem e disparar o Veo 3.1!
      </div>

      <!-- BOTÕES DE AÇÃO ULTRA PODEROSOS -->
      <div style="display: flex; gap: 8px; flex-direction: column;">
        <div style="display: flex; gap: 8px;">
          <button id="fab-hud-inject-auto" style="
            flex: 1.4;
            background: #FF4D2D;
            color: #FFFFFF;
            border: none;
            border-radius: 8px;
            padding: 9px 12px;
            font-weight: 800;
            font-size: 12px;
            cursor: pointer;
            display: flex;
            align-items: center;
            justify-content: center;
            gap: 6px;
            box-shadow: 0 4px 14px rgba(255, 77, 45, 0.45);
          ">
            🚀 Injetar & Gerar Auto
          </button>
          <button id="fab-hud-copy-img" style="
            flex: 1;
            background: #1E293B;
            color: #F8FAFC;
            border: 1px solid #475569;
            border-radius: 8px;
            padding: 9px 10px;
            font-weight: 700;
            font-size: 11.5px;
            cursor: pointer;
            display: flex;
            align-items: center;
            justify-content: center;
            gap: 4px;
          " title="Copia a imagem real do produto para o seu Ctrl+V">
            📋 Copiar Foto
          </button>
        </div>
        <div style="font-size: 10px; color: #94A3B8; text-align: center;">
          ⚡ Auto-Watcher ativo: após o Download, a Central monta com voz e legendas sozinha!
        </div>
      </div>
    `;

    // Eventos
    document.getElementById('fab-btn-min').onclick = () => alternarMinimizar(true);
    document.getElementById('fab-btn-close').onclick = () => alternarMinimizar(true);

    const selProj = document.getElementById('fab-hud-select-proj');
    if (selProj) {
      selProj.onchange = () => trocarProjetoAtivo(selProj.value, 0);
    }

    document.querySelectorAll('.fab-scene-pill').forEach(btn => {
      btn.onclick = () => {
        const cIdx = parseInt(btn.getAttribute('data-cena'), 10) || 0;
        trocarProjetoAtivo(tarefa.projeto_id, cIdx);
      };
    });

    document.getElementById('fab-hud-copy-img').onclick = async () => {
      const elStatus = document.getElementById('fab-hud-status');
      if (fotoUrlAbs) {
        const ok = await tentarAnexarImagemNoFlow(fotoUrlAbs);
        if (elStatus) {
          elStatus.innerHTML = ok
            ? '🖼️ <strong>Foto do produto copiada pro Ctrl+V!</strong> Cole direto no Flow com Ctrl+V.'
            : '⚠️ Não foi possível copiar foto diretamente. Arraste a miniatura!';
        }
      }
    };

    document.getElementById('fab-hud-inject-auto').onclick = () => {
      executarAutoPreenchimentoCompleto();
    };

    configurarArrasteHud();
  }

  async function executarAutoPreenchimentoCompleto() {
    const elStatus = document.getElementById('fab-hud-status');
    const elBtn = document.getElementById('fab-hud-inject-auto');

    if (!DADOS_TAREFA || !DADOS_TAREFA.tem_tarefa) {
      DADOS_TAREFA = await obterTarefaAtiva();
    }

    if (!DADOS_TAREFA || !DADOS_TAREFA.prompt) {
      if (elStatus) elStatus.innerHTML = '<span style="color: #F87171;">⚠️ Nenhum prompt disponível na Central.</span>';
      return;
    }

    if (elBtn) {
      elBtn.disabled = true;
      elBtn.innerHTML = '⏳ Injetando Prompt & Imagem...';
    }

    // 1. Se estiver na página inicial do Flow (/), tenta abrir ou criar projeto
    const curPath = window.location.pathname;
    if (!curPath.includes('/project/')) {
      const botoes = Array.from(document.querySelectorAll('button, a, [role="button"]'));
      const btnNovo = botoes.find(b => {
        const t = (b.textContent || b.getAttribute('aria-label') || '').toLowerCase();
        return t.includes('new project') || t.includes('novo projeto') || t.includes('create') || t.includes('new');
      });
      if (btnNovo) {
        if (elStatus) elStatus.innerHTML = '📂 Abrindo novo projeto no Flow...';
        btnNovo.click();
        setTimeout(() => executarAutoPreenchimentoCompleto(), 2500);
        return;
      }
    }

    // 2. Localiza a caixa de texto do prompt
    const caixas = Array.from(document.querySelectorAll('textarea, [contenteditable="true"], div[role="textbox"]'));
    const caixaVisivel = caixas.find(c => c.offsetParent !== null);

    if (caixaVisivel) {
      // Injeta o texto do prompt Veo 3.1
      injetarTextoNativo(caixaVisivel, DADOS_TAREFA.prompt);

      // Anexa a imagem de referência
      const fotoUrlAbs = DADOS_TAREFA.foto_url ? `${API_CENTRAL}${DADOS_TAREFA.foto_url}` : '';
      if (fotoUrlAbs) {
        await tentarAnexarImagemNoFlow(fotoUrlAbs, caixaVisivel);
      }

      if (elStatus) {
        elStatus.innerHTML = '✅ <strong>Prompt & Imagem vinculados!</strong> Disparando geração...';
      }

      // 3. Localiza e aciona o botão de geração (setinha)
      setTimeout(() => {
        const btnGerar = encontrarBotaoGerar();
        if (btnGerar) {
          // Destaca o botão para o usuário ver
          btnGerar.style.boxShadow = '0 0 18px #FF4D2D';
          btnGerar.style.outline = '2px solid #FF4D2D';
          btnGerar.click();
          if (elStatus) {
            elStatus.innerHTML = `
              🎉 <strong style="color: #34D399;">Veo 3.1 Gerando com Sucesso!</strong><br>
              Aguarde o vídeo renderizar. Ao baixar o arquivo (ou cair na pasta Downloads),
              nossa Central puxa e monta o vídeo final 9:16 sozinho!
            `;
          }
          if (elBtn) {
            elBtn.disabled = false;
            elBtn.innerHTML = '✅ Veo 3.1 Gerando!';
          }
        } else {
          if (elStatus) {
            elStatus.innerHTML = `
              ✅ <strong>Prompt & Imagem prontos na caixa!</strong><br>
              Clique no botão circular preto com a setinha <strong>(➔)</strong> para gerar.
            `;
          }
          if (elBtn) {
            elBtn.disabled = false;
            elBtn.innerHTML = '👉 Clique na setinha ➔';
          }
        }
      }, 750);
    } else {
      if (elStatus) {
        elStatus.innerHTML = `
          ⚠️ <strong>Abra uma sessão primeiro.</strong><br>
          Clique em "+ New project" para abrir o painel de criação do Flow.
        `;
      }
      if (elBtn) {
        elBtn.disabled = false;
        elBtn.innerHTML = '🚀 Injetar & Gerar Auto';
      }
    }
  }

  // Loop de sincronização com a Central
  async function sincronizar() {
    const dados = await obterTarefaAtiva();
    if (dados) {
      DADOS_TAREFA = dados;
      renderizarHud(dados);
    }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', sincronizar);
  } else {
    sincronizar();
  }

  setInterval(sincronizar, 4000);
})();