// ==============================================================================
// Fábrica de Afiliados · Extensão Chrome Oficial de Auto-Pilot do Google Flow
// Versão 2.5: Captura confiável do anúncio Shopee + Fila de Cenas e Google Flow
// ==============================================================================

(function() {
  const CAPTURA_VERSAO = '2.5';
  if (/(^|\.)shopee\.com\.br$/i.test(location.hostname)) {
    iniciarLeituraProdutoShopee();
    return;
  }

  function iniciarLeituraProdutoShopee() {
    const ids = location.pathname.match(/\/(?:product|opaanlp)\/(\d+)\/(\d+)/i);
    if (!ids) return;
    const [shopId, itemId] = [ids[1], ids[2]];
    let tentativas = 0;
    let ultimaAssinatura = '';

    const textoVisivel = () => document.body?.innerText || '';
    const primeiroTexto = (seletores) => {
      for (const seletor of seletores) {
        const no = document.querySelector(seletor);
        const valor = (no?.getAttribute('content') || no?.getAttribute('src') || no?.currentSrc || no?.textContent || '').trim();
        if (valor && valor.length > 4) return valor;
      }
      return '';
    };

    const tentarCapturar = () => {
      tentativas += 1;
      // Os metadados da Shopee podem conter "Ofertas incríveis...". O h1
      // visível do bloco PDP é a fonte de verdade para o nome do anúncio.
      const tituloVisivel = Array.from(document.querySelectorAll('h1, [data-testid*="product-title"]'))
        .find((el) => el.offsetParent !== null && (el.textContent || '').trim().length > 8);
      const titulo = (tituloVisivel?.textContent || primeiroTexto([
        'meta[property="og:title"]',
        'meta[name="twitter:title"]'
      ]) || document.title).trim();
      const produto = titulo
        .replace(/\s*[|·-]\s*Shopee(?: Brasil)?\s*$/i, '')
        .replace(/^Shopee Brasil\s*[-|·]\s*/i, '')
        .trim();
      // O PDP atual da Shopee coloca recomendações e preços relacionados fora
      // deste contêiner. Use o root visual do anúncio antes de procurar preço
      // ou imagem para nunca capturar o card vizinho.
      const blocoProduto = document.querySelector('.sll2-normal-pdp-main')
        || tituloVisivel?.closest('main')
        || tituloVisivel?.closest('section')
        || tituloVisivel?.parentElement?.parentElement;
      const textoBlocoProduto = blocoProduto?.innerText || '';
      const precoRegex = /R\$\s*((?:\d{1,3}(?:\.\d{3})*|\d+),\d{2})/;
      // Primeiro leia o contêiner que contém o título do anúncio. A Shopee
      // também renderiza preços de produtos relacionados na mesma página.
      const candidatosPreco = [blocoProduto]
        .filter(Boolean);
      const precoMatch = candidatosPreco
        .map((el) => (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim())
        .map((texto) => texto.match(precoRegex))
        .find(Boolean) || textoBlocoProduto.match(precoRegex);
      const preco = precoMatch?.[1] || '';
      const tituloDescricao = Array.from(document.querySelectorAll('h2, h3, h4'))
        .find((el) => /descri..o do produto/i.test((el.textContent || '').trim()));
      const secaoDescricao = tituloDescricao?.closest('section');
      const detalhesVisiveis = (secaoDescricao?.innerText || '')
        .replace(/^descri..o do produto\s*/i, '')
        .replace(/\s+/g, ' ')
        .trim();
      const detalhes = (detalhesVisiveis || primeiroTexto([
        '[data-testid*="description"]',
        'meta[property="og:description"]',
        'meta[name="description"]'
      ])).slice(0, 1000);
      // A meta og:image frequentemente aponta para o selo “Indicado” ou para
      // uma recomendação. A foto usada no vídeo precisa ser a maior imagem
      // visível dentro do PDP do produto.
      const imagemValida = (img) => {
        const rect = img.getBoundingClientRect();
        const src = img.currentSrc || img.src || img.dataset.src || img.dataset.original || '';
        const texto = `${img.alt || ''} ${src}`.toLowerCase();
        return img.offsetParent !== null
          && rect.width >= 160 && rect.height >= 160
          && src && !/logo|icon|badge|selo|voucher|avatar|sprite/.test(texto);
      };
      const imagensDoProduto = blocoProduto
        ? Array.from(blocoProduto.querySelectorAll('img'))
          .filter(imagemValida)
          .sort((a, b) => {
            const ra = a.getBoundingClientRect();
            const rb = b.getBoundingClientRect();
            return (rb.width * rb.height) - (ra.width * ra.height);
          })
        : [];
      let fotoUrl = imagensDoProduto[0]?.currentSrc
        || imagensDoProduto[0]?.src
        || imagensDoProduto[0]?.dataset.src
        || imagensDoProduto[0]?.dataset.original
        || '';
      if (!fotoUrl) {
        const imagens = Array.from(document.images)
          .filter(imagemValida)
          .sort((a, b) => (b.naturalWidth * b.naturalHeight) - (a.naturalWidth * a.naturalHeight));
        fotoUrl = imagens[0]?.currentSrc || imagens[0]?.src || imagens[0]?.dataset.src || '';
      }
      if (!fotoUrl) {
        fotoUrl = primeiroTexto([
          'meta[property="og:image"]',
          'meta[name="twitter:image"]'
        ]);
      }
      if (fotoUrl && fotoUrl.startsWith('//')) fotoUrl = `${location.protocol}${fotoUrl}`;

      const campos = [];
      if (produto && !/^shopee(?: brasil)?$/i.test(produto)) campos.push('produto');
      if (preco) campos.push('preco');
      if (detalhes) campos.push('detalhes');
      if (fotoUrl) campos.push('foto');
      const assinatura = `${produto}|${preco}|${detalhes}|${fotoUrl}`;
      if (!campos.length || assinatura === ultimaAssinatura) return;
      ultimaAssinatura = assinatura;

      chrome.runtime.sendMessage({
        type: 'FAB_SHOPEE_PRODUCT_DATA',
        payload: {
          captura_versao: CAPTURA_VERSAO,
          shop_id: shopId,
          item_id: itemId,
          produto: campos.includes('produto') ? produto : '',
          preco,
          detalhes,
          foto_url: fotoUrl,
          campos_encontrados: campos
        }
      }, (resposta) => {
        if (chrome.runtime.lastError) {
          console.warn('[Fábrica Afiliados] Não consegui enviar dados à Central:', chrome.runtime.lastError.message);
          return;
        }
        if (!resposta?.ok) console.info('[Fábrica Afiliados] Dados Shopee ainda não aceitos pela Central:', resposta?.erro || resposta?.data?.erro || resposta?.status);
      });
    };

    const observer = new MutationObserver(() => tentarCapturar());
    if (document.documentElement) observer.observe(document.documentElement, { childList: true, subtree: true });
    const timer = setInterval(() => {
      tentarCapturar();
      if (tentativas >= 30) {
        clearInterval(timer);
        observer.disconnect();
      }
    }, 1500);
    tentarCapturar();
  }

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
  let autoDownloadArmed = false;
  let videoObserver = null;
  const videosComDownloadAgendado = new WeakSet();
  const videosComDownloadIniciado = new WeakSet();
  let geracaoIniciadaEm = 0;
  let fontesVideosAntesDaGeracao = new Set();
  let ultimoEventoSessao = '';

  console.log('[Fábrica de Afiliados] Auto-Pilot Extension 2.2 Ativa no Google Flow!');

  function escapeHtml(valor) {
    return String(valor ?? '').replace(/[&<>"']/g, (caractere) => ({
      '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
    }[caractere]));
  }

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

  async function registrarEventoSessao(tipo, extra = {}) {
    const sessao = DADOS_TAREFA?.sessao;
    if (!sessao?.session_id) return null;
    const eventId = `${sessao.session_id}-${tipo}-${extra.scene_idx ?? sessao.current_scene ?? 0}-${Date.now()}`;
    try {
      const res = await fetch(`${API_CENTRAL}/api/flow/sessao/evento`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          session_id: sessao.session_id,
          tipo,
          event_id: eventId,
          scene_idx: extra.scene_idx ?? DADOS_TAREFA.cena_idx ?? 0,
          filename: extra.filename || '',
          detalhe: extra.detalhe || ''
        })
      });
      if (!res.ok) return null;
      const json = await res.json();
      ultimoEventoSessao = tipo;
      return json;
    } catch (_) {
      return null;
    }
  }

  function chaveVideo(video) {
    return [video.currentSrc || video.src || '', video.poster || '', video.videoWidth || '', video.videoHeight || ''].join('|');
  }

  function registrarVideosExistentes() {
    fontesVideosAntesDaGeracao = new Set(Array.from(document.querySelectorAll('video')).map(chaveVideo).filter(Boolean));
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

  function encontrarBotaoAnexarImagem() {
    const candidatos = Array.from(document.querySelectorAll('button, [role="button"], [aria-label]'))
      .filter((el) => el.offsetParent !== null && !el.disabled);
    const rejeitar = /video|audio|music|voz|sound|microphone|mic|avatar|character|personagem|generate|gerar|send|enviar/i;
    const termosImagem = /image|imagem|photo|foto|upload|attach|anexar|reference|referência|ingredient|frame/i;
    return candidatos.find((el) => {
      const texto = `${el.getAttribute('aria-label') || ''} ${el.getAttribute('title') || ''} ${el.textContent || ''}`.trim();
      return termosImagem.test(texto) && !rejeitar.test(texto);
    }) || null;
  }

  function aguardarInputArquivo(timeoutMs = 1800) {
    return new Promise((resolve) => {
      const inicio = Date.now();
      const procurar = () => {
        const input = Array.from(document.querySelectorAll('input[type="file"]'))
          .find((el) => {
            const accept = (el.accept || '').toLowerCase();
            return (el.offsetParent !== null || accept.includes('image') || accept.includes('*'))
              && !accept.includes('audio');
          });
        if (input) return resolve(input);
        if (Date.now() - inicio >= timeoutMs) return resolve(null);
        setTimeout(procurar, 120);
      };
      procurar();
    });
  }

  async function tentarAnexarImagemNoFlow(fotoUrlAbsoluta, elementoAlvo) {
    if (!fotoUrlAbsoluta) return false;
    try {
      const resp = await fetch(fotoUrlAbsoluta);
      if (!resp.ok) return false;
      const blob = await resp.blob();
      const ext = blob.type.includes('png') ? 'png' : 'jpg';
      const file = new File([blob], `00_FOTO_PRODUTO_FLOW.${ext}`, { type: blob.type || 'image/jpeg' });

      // O Flow cria o input de arquivo depois que o botão de imagem é aberto.
      const botaoImagem = encontrarBotaoAnexarImagem();
      if (botaoImagem) {
        botaoImagem.click();
        await new Promise((resolve) => setTimeout(resolve, 250));
      }
      const inputArquivo = await aguardarInputArquivo();
      if (inputArquivo) {
        try {
          const dtArquivo = new DataTransfer();
          dtArquivo.items.add(file);
          inputArquivo.files = dtArquivo.files;
          inputArquivo.dispatchEvent(new Event('input', { bubbles: true }));
          inputArquivo.dispatchEvent(new Event('change', { bubbles: true }));
          await new Promise((resolve) => setTimeout(resolve, 450));
          if (inputArquivo.files && inputArquivo.files.length > 0) return true;
        } catch (_) {}
      }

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
    const botoes = Array.from(document.querySelectorAll('button, [role="button"], input[type="submit"], [data-testid]'))
      .filter((b) => b.offsetParent !== null && !b.disabled);
    let btn = botoes.find(b => {
      const aria = (b.getAttribute('aria-label') || b.title || '').toLowerCase();
      const txt = (b.innerText || '').toLowerCase();
      return aria.includes('generate') || aria.includes('gerar') || aria.includes('geração') || aria.includes('geracao') ||
             aria.includes('iniciar geração') || aria.includes('iniciar geracao') || aria.includes('start generation') ||
             aria.includes('submit') ||
             aria.includes('send') || aria.includes('enviar') || aria.includes('create video') ||
             aria.includes('render') || txt.includes('gerar') || txt.includes('geração') || txt.includes('geracao') ||
             txt.includes('iniciar geração') || txt.includes('iniciar geracao') || txt.includes('start generation') ||
             txt.includes('generate') ||
             txt.includes('create video') || txt.includes('render');
    });
    if (btn) return btn;

    // 2. Procura botão com ícone de seta ou SVG dentro do container do prompt
    const caixas = Array.from(document.querySelectorAll('textarea, [contenteditable="true"], div[role="textbox"]'));
    for (const cx of caixas) {
      const container = cx.closest('form') || cx.parentElement?.parentElement;
      if (container) {
        const btnsNoContainer = Array.from(container.querySelectorAll('button, [role="button"], input[type="submit"]'))
          .filter((b) => b.offsetParent !== null && !b.disabled);
        if (btnsNoContainer.length > 0) {
          // No Google Flow o botão de envio é o botão com a seta à direita
          return btnsNoContainer[btnsNoContainer.length - 1];
        }
      }
    }

    return null;
  }

  function encontrarBotaoDownload(video) {
    const raizes = [
      video?.closest('article, [role="article"], section, form'),
      video?.parentElement,
      video?.parentElement?.parentElement,
    ].filter(Boolean);
    const candidatos = raizes.flatMap((raiz) => Array.from(raiz.querySelectorAll('button, [role="button"], a')));
    const visiveis = candidatos.filter((el) => {
      const texto = `${el.getAttribute('aria-label') || ''} ${el.getAttribute('title') || ''} ${el.textContent || ''}`.toLowerCase();
      return /download|baixar|salvar|save/.test(texto) && el.offsetParent !== null && !el.disabled;
    });
    return visiveis.sort((a, b) => {
      const textoA = `${a.getAttribute('aria-label') || ''} ${a.getAttribute('title') || ''}`.toLowerCase();
      const textoB = `${b.getAttribute('aria-label') || ''} ${b.getAttribute('title') || ''}`.toLowerCase();
      return Number(/download|baixar/.test(textoB)) - Number(/download|baixar/.test(textoA));
    })[0] || null;
  }

  function tentarDownloadAutomatico(video) {
    if (!autoDownloadArmed || !video || videosComDownloadAgendado.has(video)) return;
    if (Date.now() < geracaoIniciadaEm || fontesVideosAntesDaGeracao.has(chaveVideo(video))) return;
    if (video.readyState < 3 || !Number.isFinite(video.duration) || video.duration <= 0) return;
    videosComDownloadAgendado.add(video);
    const status = document.getElementById('fab-hud-status');
    const botao = encontrarBotaoDownload(video);
    const marcarDownload = (detalhe) => {
      if (videosComDownloadIniciado.has(video)) return;
      videosComDownloadIniciado.add(video);
      registrarEventoSessao('download_iniciado', { detalhe });
    };
    if (botao) {
      botao.click();
      marcarDownload('Botão de download acionado pela extensão.');
      if (status) status.innerHTML = '📥 <strong>Download do Flow iniciado automaticamente.</strong> A Central vai montar o vídeo final.';
      return;
    }
    videosComDownloadAgendado.delete(video);
    setTimeout(() => {
      if (!video.isConnected) return;
      const botaoTardio = encontrarBotaoDownload(video);
      if (botaoTardio) {
        botaoTardio.click();
        marcarDownload('Botão de download acionado após renderização.');
        if (status) status.innerHTML = '📥 <strong>Download do Flow iniciado automaticamente.</strong> A Central vai montar o vídeo final.';
      }
    }, 1200);
  }

  function observarVideosParaDownload() {
    if (videoObserver || !document.body) return;
    const observar = (video) => {
      if (!(video instanceof HTMLVideoElement) || video.dataset.fabDownloadObserved === '1') return;
      video.dataset.fabDownloadObserved = '1';
      ['loadedmetadata', 'canplay', 'durationchange'].forEach((evento) => {
        video.addEventListener(evento, () => tentarDownloadAutomatico(video), { passive: true });
      });
      tentarDownloadAutomatico(video);
    };
    document.querySelectorAll('video').forEach(observar);
    videoObserver = new MutationObserver((mutacoes) => {
      mutacoes.forEach((mutacao) => mutacao.addedNodes.forEach((node) => {
        if (node.nodeType !== Node.ELEMENT_NODE) return;
        if (node.matches?.('video')) observar(node);
        node.querySelectorAll?.('video').forEach(observar);
      }));
    });
    videoObserver.observe(document.body, { childList: true, subtree: true });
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
    const fotoUrlHtml = escapeHtml(fotoUrlAbs);

    const opcoesProjetos = (tarefa.todos_projetos || []).map(p => {
      const sel = p.id === tarefa.projeto_id ? 'selected' : '';
      return `<option value="${escapeHtml(p.id)}" ${sel}>${escapeHtml(p.produto || p.id)}</option>`;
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
          ${opcoesProjetos || `<option value="${escapeHtml(tarefa.projeto_id)}">${escapeHtml(prodNome)}</option>`}
        </select>
      </div>

      <!-- FOTO DE REFERÊNCIA & GATILHOS -->
      <div style="display: flex; gap: 10px; align-items: center; background: rgba(255,255,255,0.03); border: 1px solid rgba(255,255,255,0.08); border-radius: 8px; padding: 6px 10px;">
        ${fotoUrlAbs ? `
          <img id="fab-hud-thumb" src="${fotoUrlHtml}" draggable="true" alt="Foto Produto" style="width: 44px; height: 44px; object-fit: cover; border-radius: 6px; border: 1.5px solid #FF4D2D; cursor: grab; flex-shrink: 0;" title="Arraste esta imagem direto para o chat do Google Flow!" />
        ` : ''}
        <div style="flex: 1; min-width: 0;">
          <div style="font-weight: 700; font-size: 12px; color: #FFFFFF; white-space: nowrap; overflow: hidden; text-overflow: ellipsis;">
            ${escapeHtml(prodNome)}
          </div>
          <div style="font-size: 11px; color: #FF8A65; margin-top: 2px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis;">
            🎯 ${escapeHtml(tarefa.gancho || 'Gancho Viral Ativo')}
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

      <div style="font-size: 10.5px; color: #94A3B8; display: flex; justify-content: space-between; gap: 8px;">
        <span>SESSÃO: ${escapeHtml(tarefa.sessao?.session_id || 'manual')}</span>
        <span style="color: #10B981;">${escapeHtml(tarefa.sessao?.status || 'pronto')}</span>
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
      autoDownloadArmed = false;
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
      let imagemOk = false;
      if (fotoUrlAbs) {
        imagemOk = await tentarAnexarImagemNoFlow(fotoUrlAbs, caixaVisivel);
      }

      if (elStatus) {
        elStatus.innerHTML = '✅ <strong>Prompt & Imagem vinculados!</strong> Disparando geração...';
      }

      // 3. Localiza e aciona o botão de geração (setinha)
      const tentarAcionarGeracao = (tentativa = 0) => {
        const btnGerar = encontrarBotaoGerar();
        if (!btnGerar && tentativa < 3) {
          if (elStatus) elStatus.innerHTML = `â³ <strong>Aguardando o editor do Flow...</strong> tentativa ${tentativa + 1}/3`;
          setTimeout(() => tentarAcionarGeracao(tentativa + 1), 650);
          return;
        }
        if (btnGerar) {
          // Destaca o botão para o usuário ver
          btnGerar.style.boxShadow = '0 0 18px #FF4D2D';
          btnGerar.style.outline = '2px solid #FF4D2D';
          registrarVideosExistentes();
          geracaoIniciadaEm = Date.now();
          btnGerar.click();
          autoDownloadArmed = true;
          registrarEventoSessao('geracao_iniciada', { detalhe: 'Generate confirmado pela extensao.' });
          observarVideosParaDownload();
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
          registrarEventoSessao('erro_cena', { detalhe: 'Botão Generate não encontrado no Google Flow. Abra o editor da cena e tente novamente.' });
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
      };
      setTimeout(() => tentarAcionarGeracao(), 750);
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
