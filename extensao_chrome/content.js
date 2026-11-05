// ==============================================================================
// Fábrica de Afiliados · Extensão Chrome Oficial de Auto-Pilot do Google Flow
// Injeta prompts do Veo 3.1, automatiza cliques e integra com a Central Local.
// ==============================================================================

(function() {
  const API_CENTRAL = 'http://127.0.0.1:8765';
  let DADOS_TAREFA = null;
  let hudElement = null;

  console.log('[Fábrica de Afiliados] Auto-Pilot Extension Ativa no Google Flow!');

  async function obterTarefaAtiva() {
    try {
      const res = await fetch(`${API_CENTRAL}/api/flow/tarefa_ativa`, {
        headers: { 'Cache-Control': 'no-cache' }
      });
      if (!res.ok) return null;
      return await res.json();
    } catch (e) {
      return null;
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

  function encontrarBotaoGerar() {
    // 1. Botão com aria-label explicativo
    const botoes = Array.from(document.querySelectorAll('button, [role="button"]'));
    let btn = botoes.find(b => {
      const aria = (b.getAttribute('aria-label') || b.title || '').toLowerCase();
      const txt = (b.innerText || '').toLowerCase();
      return aria.includes('generate') || aria.includes('gerar') || aria.includes('submit') || aria.includes('send') || aria.includes('enviar') || txt.includes('gerar') || txt.includes('generate');
    });
    if (btn) return btn;

    // 2. Procura botão com ícone de seta dentro do container do prompt
    const caixas = Array.from(document.querySelectorAll('textarea, [contenteditable="true"], div[role="textbox"]'));
    for (const cx of caixas) {
      const container = cx.closest('form') || cx.parentElement?.parentElement;
      if (container) {
        const btnsNoContainer = Array.from(container.querySelectorAll('button, [role="button"]'));
        if (btnsNoContainer.length > 0) {
          // Geralmente é o último botão (com a setinha para a direita)
          return btnsNoContainer[btnsNoContainer.length - 1];
        }
      }
    }

    return null;
  }

  function criarOuAtualizarHud(tarefa) {
    if (!hudElement) {
      hudElement = document.createElement('div');
      hudElement.id = 'fabrica-autopilot-hud';
      hudElement.style.cssText = `
        position: fixed;
        bottom: 24px;
        right: 24px;
        z-index: 99999999;
        background: rgba(13, 16, 23, 0.95);
        backdrop-filter: blur(12px);
        border: 2px solid #FF4D2D;
        border-radius: 14px;
        padding: 14px 20px;
        color: #F3F5F8;
        font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
        font-size: 13px;
        display: flex;
        flex-direction: column;
        gap: 10px;
        box-shadow: 0 16px 40px rgba(0,0,0,0.85);
        max-width: 420px;
        animation: fabSlideIn 0.3s ease;
      `;

      // Injeta keyframe se não existir
      if (!document.getElementById('fab-style-anim')) {
        const style = document.createElement('style');
        style.id = 'fab-style-anim';
        style.textContent = `
          @keyframes fabSlideIn {
            from { transform: translateY(30px); opacity: 0; }
            to { transform: translateY(0); opacity: 1; }
          }
        `;
        document.head.appendChild(style);
      }

      document.body.appendChild(hudElement);
    }

    const temTarefa = tarefa && tarefa.tem_tarefa;
    const nomeProj = temTarefa ? (tarefa.projeto_id || 'Produto Minerado') : 'Aguardando produto...';

    hudElement.innerHTML = `
      <div style="display: flex; align-items: center; justify-content: space-between; border-bottom: 1px solid rgba(255,255,255,0.1); padding-bottom: 8px;">
        <div style="display: flex; align-items: center; gap: 8px; font-weight: 800; color: #FF4D2D; font-size: 13px;">
          <span>⚡</span> Fábrica Auto-Pilot (Google Flow)
        </div>
        <button id="fab-hud-close" style="background: transparent; border: none; color: #94A3B8; font-size: 14px; cursor: pointer; padding: 2px 6px;">✕</button>
      </div>

      <div id="fab-hud-status" style="color: #CBD5E1; font-size: 12px; line-height: 1.4;">
        ${temTarefa 
          ? `📦 <strong>Produto Ativo:</strong> ${nomeProj}<br><span style="color: #10B981; font-size: 11px;">● Prompt Veo 3.1 pronto para injeção</span>` 
          : '🔍 Conectado à Central (Aguardando produto na fila...)'}
      </div>

      <div style="display: flex; gap: 8px; margin-top: 4px;">
        <button id="fab-hud-inject" style="
          flex: 1;
          background: #FF4D2D;
          color: #FFFFFF;
          border: none;
          border-radius: 8px;
          padding: 8px 14px;
          font-weight: 700;
          font-size: 12px;
          cursor: pointer;
          display: flex;
          align-items: center;
          justify-content: center;
          gap: 6px;
          box-shadow: 0 4px 12px rgba(255, 77, 45, 0.4);
        ">
          🚀 Injetar Prompt & Gerar
        </button>
      </div>
    `;

    document.getElementById('fab-hud-close').onclick = () => {
      hudElement.style.display = 'none';
    };

    document.getElementById('fab-hud-inject').onclick = () => {
      executarAutoPreenchimento();
    };
  }

  async function executarAutoPreenchimento() {
    const elStatus = document.getElementById('fab-hud-status');
    const elBtn = document.getElementById('fab-hud-inject');

    if (!DADOS_TAREFA || !DADOS_TAREFA.tem_tarefa) {
      DADOS_TAREFA = await obterTarefaAtiva();
    }

    if (!DADOS_TAREFA || !DADOS_TAREFA.prompt) {
      if (elStatus) elStatus.innerHTML = '<span style="color: #F87171;">⚠️ Nenhum prompt disponível na Central.</span>';
      return;
    }

    if (elBtn) {
      elBtn.disabled = true;
      elBtn.innerHTML = '⏳ Injetando...';
    }

    // 1. Se estiver na página inicial do Flow (/), tenta clicar em "New project"
    const curPath = window.location.pathname;
    if (!curPath.includes('/project/')) {
      const botoes = Array.from(document.querySelectorAll('button, a, [role="button"]'));
      const btnNovo = botoes.find(b => {
        const t = (b.textContent || b.getAttribute('aria-label') || '').toLowerCase();
        return t.includes('new project') || t.includes('novo projeto') || t.includes('create') || t.includes('new');
      });
      if (btnNovo) {
        if (elStatus) elStatus.innerHTML = '📂 Abrindo novo projeto...';
        btnNovo.click();
        setTimeout(() => executarAutoPreenchimento(), 2500);
        return;
      }
    }

    // 2. Localiza a caixa de texto do prompt
    const caixas = Array.from(document.querySelectorAll('textarea, [contenteditable="true"], div[role="textbox"]'));
    const caixaVisivel = caixas.find(c => c.offsetParent !== null);

    if (caixaVisivel) {
      injetarTextoNativo(caixaVisivel, DADOS_TAREFA.prompt);
      if (elStatus) {
        elStatus.innerHTML = '✅ <strong>Prompt injetado com sucesso!</strong> Clicando em Gerar...';
      }

      // 3. Localiza e clica no botão Gerar
      setTimeout(() => {
        const btnGerar = encontrarBotaoGerar();
        if (btnGerar) {
          btnGerar.click();
          if (elStatus) {
            elStatus.innerHTML = `
              🎉 <strong style="color: #34D399;">Veo 3.1 Gerando!</strong><br>
              Aguarde a renderização. Ao clicar em Download (ou quando o arquivo cair em Downloads), 
              a Central puxa o vídeo e monta 100% automático!
            `;
          }
          if (elBtn) {
            elBtn.disabled = false;
            elBtn.innerHTML = '✅ Gerando!';
          }
        } else {
          if (elStatus) {
            elStatus.innerHTML = `
              ✅ <strong>Prompt injetado!</strong><br>
              Clique no botão preto com a setinha <strong>(➔)</strong> para iniciar a geração.
            `;
          }
          if (elBtn) {
            elBtn.disabled = false;
            elBtn.innerHTML = '👉 Clique na setinha ➔';
          }
        }
      }, 700);
    } else {
      if (elStatus) {
        elStatus.innerHTML = `
          ⚠️ <strong>Abra ou crie uma sessão primeiro.</strong><br>
          Clique em "+ New project" para abrir o painel de geração.
        `;
      }
      if (elBtn) {
        elBtn.disabled = false;
        elBtn.innerHTML = '🚀 Injetar Prompt & Gerar';
      }
    }
  }

  // Loop de sincronização com a Central
  async function sincronizar() {
    const dados = await obterTarefaAtiva();
    if (dados) {
      DADOS_TAREFA = dados;
      criarOuAtualizarHud(dados);
    }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', sincronizar);
  } else {
    sincronizar();
  }

  setInterval(sincronizar, 4000);
})();
