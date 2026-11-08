// Fábrica de Afiliados · service worker da extensão (v3.0)
//
// Todas as chamadas à Central (http://127.0.0.1:8765) passam por aqui. O Chrome
// bloqueia (ou pede permissão de "rede local") quando uma página pública como o
// Google Flow tenta falar direto com o 127.0.0.1. A extensão tem permissão de
// host para a Central, então o pedido feito daqui sempre funciona.
const CENTRAL = 'http://127.0.0.1:8765';

async function chamarCentral(caminho, metodo = 'GET', corpo = undefined) {
  const opcoes = { method: metodo, headers: { 'Cache-Control': 'no-cache' } };
  if (corpo !== undefined) {
    opcoes.headers['Content-Type'] = 'application/json';
    opcoes.body = JSON.stringify(corpo);
  }
  const resposta = await fetch(CENTRAL + caminho, opcoes);
  const dados = await resposta.json().catch(() => ({}));
  return { ok: resposta.ok && dados.ok !== false, status: resposta.status, data: dados };
}

async function fotoComoDataUrl(caminho) {
  const resposta = await fetch(CENTRAL + caminho, { cache: 'no-store' });
  if (!resposta.ok) throw new Error(`foto HTTP ${resposta.status}`);
  const blob = await resposta.blob();
  const bytes = new Uint8Array(await blob.arrayBuffer());
  let binario = '';
  for (let i = 0; i < bytes.length; i += 0x8000) binario += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000));
  return { ok: true, tipo: blob.type || 'image/jpeg', b64: btoa(binario) };
}

function bytesParaBase64(bytes) {
  let binario = '';
  for (let i = 0; i < bytes.length; i += 0x8000) binario += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000));
  return btoa(binario);
}

// Baixa o vídeo pronto do Flow pelo endereço dele e entrega à Central. Feito aqui
// (e não na página) porque a extensão tem permissão para os servidores de mídia do
// Google: a página do Flow bloqueia essa leitura por segurança (CORS).
async function enviarVideoPorUrl({ url, session_id, scene_idx }) {
  const r = await fetch(url, { credentials: 'include' });
  if (!r.ok) throw new Error(`vídeo HTTP ${r.status}`);
  const blob = await r.blob();
  if (blob.size < 100000) throw new Error(`arquivo pequeno demais (${blob.size} bytes): é prévia, não o vídeo`);
  const b64 = bytesParaBase64(new Uint8Array(await blob.arrayBuffer()));
  return chamarCentral('/api/flow/clipe_enviar', 'POST', { session_id, scene_idx, video_b64: b64 });
}

// Clique REAL (confiável) na aba, pelo protocolo de depuração do Chrome. O Flow
// ignora cliques "simulados" no botão de gerar; este é igual ao do mouse.
// O Chrome mostra por um instante a faixa "Fábrica de Afiliados começou a depurar".
async function cliqueReal(tabId, x, y) {
  const alvo = { tabId };
  const chamar = (fn) => new Promise((ok, falha) => fn(() => (chrome.runtime.lastError ? falha(new Error(chrome.runtime.lastError.message)) : ok())));
  await chamar((cb) => chrome.debugger.attach(alvo, '1.3', cb));
  try {
    // A faixa "está depurando" aparece ao conectar e EMPURRA a página: recalcula a
    // posição do alvo (marcado pela página com data-fab-alvo) depois que ela aparece.
    await new Promise((ok) => setTimeout(ok, 700));
    const pos = await new Promise((ok) => chrome.debugger.sendCommand(alvo, 'Runtime.evaluate', {
      expression: "(() => { const e = document.querySelector('[data-fab-alvo]'); if (!e) return null; const r = e.getBoundingClientRect(); return [r.left + r.width / 2, r.top + r.height / 2]; })()",
      returnByValue: true,
    }, (r) => ok(chrome.runtime.lastError ? null : r?.result?.value)));
    if (Array.isArray(pos)) { x = Math.round(pos[0]); y = Math.round(pos[1]); }
    const mouse = (type, buttons) => chamar((cb) => chrome.debugger.sendCommand(alvo, 'Input.dispatchMouseEvent',
      { type, x, y, button: type === 'mouseMoved' ? 'none' : 'left', buttons, clickCount: 1, pointerType: 'mouse' }, cb));
    await mouse('mouseMoved', 0);
    await mouse('mousePressed', 1);
    await mouse('mouseReleased', 0);
  } finally {
    chrome.debugger.detach(alvo, () => void chrome.runtime.lastError);
  }
  return { ok: true };
}

// TikTok Studio: entrega o ARQUIVO do disco ao campo de upload e digita a legenda pelo
// protocolo do Chrome (DOM.setFileInputFiles / Input.insertText) — o mesmo caminho de uma
// pessoa escolhendo o arquivo e digitando. Uploads feitos por script derrubam o TikTok.
async function comDebugger(tabId, fn) {
  const alvo = { tabId };
  const chamar = (metodo, params) => new Promise((ok, falha) => chrome.debugger.sendCommand(alvo, metodo, params || {}, (r) => (chrome.runtime.lastError ? falha(new Error(chrome.runtime.lastError.message)) : ok(r))));
  await new Promise((ok, falha) => chrome.debugger.attach(alvo, '1.3', () => (chrome.runtime.lastError ? falha(new Error(chrome.runtime.lastError.message)) : ok())));
  try { return await fn(chamar); } finally { chrome.debugger.detach(alvo, () => void chrome.runtime.lastError); }
}
async function ttEnviarArquivo(tabId, caminho) {
  return comDebugger(tabId, async (cdp) => {
    const doc = await cdp('DOM.getDocument', { depth: -1, pierce: true });
    let q = await cdp('DOM.querySelector', { nodeId: doc.root.nodeId, selector: 'input[type="file"][accept*="video"]' });
    if (!q.nodeId) q = await cdp('DOM.querySelector', { nodeId: doc.root.nodeId, selector: 'input[type="file"]' });
    if (!q.nodeId) return { ok: false, erro: 'sem campo de upload' };
    await cdp('DOM.setFileInputFiles', { nodeId: q.nodeId, files: [caminho] });
    return { ok: true };
  });
}
async function ttDigitar(tabId, x, y, texto) {
  return comDebugger(tabId, async (cdp) => {
    const m = (type, buttons) => cdp('Input.dispatchMouseEvent', { type, x, y, button: type === 'mouseMoved' ? 'none' : 'left', buttons, clickCount: 1 });
    await m('mouseMoved', 0); await m('mousePressed', 1); await m('mouseReleased', 0);
    await new Promise((ok) => setTimeout(ok, 300));
    const tecla = (type, key, code, mods) => cdp('Input.dispatchKeyEvent', { type, key, code, windowsVirtualKeyCode: key === 'a' ? 65 : 8, modifiers: mods || 0 });
    await tecla('keyDown', 'a', 'KeyA', 2); await tecla('keyUp', 'a', 'KeyA', 2); // Ctrl+A
    await tecla('keyDown', 'Backspace', 'Backspace'); await tecla('keyUp', 'Backspace', 'Backspace');
    await cdp('Input.insertText', { text: texto });
    return { ok: true };
  });
}

// Passa o mouse "de verdade" num ponto (o Flow novo só cria o <video> com hover real).
async function passarMouse(tabId, x, y) {
  const alvo = { tabId };
  const chamar = (fn) => new Promise((ok, falha) => fn(() => (chrome.runtime.lastError ? falha(new Error(chrome.runtime.lastError.message)) : ok())));
  await chamar((cb) => chrome.debugger.attach(alvo, '1.3', cb));
  try {
    for (const d of [-6, 0, 4]) {
      await chamar((cb) => chrome.debugger.sendCommand(alvo, 'Input.dispatchMouseEvent', { type: 'mouseMoved', x: x + d, y: y + d, button: 'none', buttons: 0, pointerType: 'mouse' }, cb));
      await new Promise((ok) => setTimeout(ok, 250));
    }
  } finally {
    chrome.debugger.detach(alvo, () => void chrome.runtime.lastError);
  }
  return { ok: true };
}

// Baixa o MP4 ORIGINAL pelo id do vídeo do Flow (data-media-id da miniatura).
// media.getMediaUrlRedirect?name=<id> responde com um redirecionamento para o arquivo
// (rota que o próprio Flow usa; referência: ffroliva/gflow-cli src/gflow_cli/api/routes.py).
async function enviarVideoPorMediaId({ media_id, origem, session_id, scene_idx }) {
  const id = String(media_id || '').replace(/[^0-9a-zA-Z_-]/g, '');
  if (!id) throw new Error('id do vídeo vazio');
  const bases = [...new Set([origem, 'https://labs.google', 'https://flow.google.com'].filter((b) => /^https:\/\/(labs\.google|flow\.google\.com)$/.test(b || '')))];
  let ultimo = '';
  for (const base of bases) {
    try {
      const r = await fetch(`${base}/fx/api/trpc/media.getMediaUrlRedirect?name=${id}`, { credentials: 'include', redirect: 'follow' });
      const tipo = r.headers.get('content-type') || '';
      if (!r.ok) { ultimo = `${base}: HTTP ${r.status}`; continue; }
      const blob = await r.blob();
      if (blob.size < 100000 || (!tipo.includes('video') && !tipo.includes('octet-stream'))) { ultimo = `${base}: não veio vídeo (${tipo || 'sem tipo'}, ${blob.size} bytes)`; continue; }
      const b64 = bytesParaBase64(new Uint8Array(await blob.arrayBuffer()));
      return chamarCentral('/api/flow/clipe_enviar', 'POST', { session_id, scene_idx, video_b64: b64 });
    } catch (e) { ultimo = `${base}: ${e.message}`; }
  }
  throw new Error(ultimo || 'sem resposta');
}

function notificar(titulo, texto) {
  try {
    chrome.notifications.create({ type: 'basic', iconUrl: 'icons/icon128.png', title: titulo, message: texto || '', priority: 1 });
  } catch (_) { /* notificações desligadas no Windows */ }
}

// Avisa no Windows quando o próximo passo da Central muda (vídeo montado, cena capturada…).
async function vigiarCentral() {
  let r;
  try { r = await chamarCentral('/api/jornada'); } catch (_) { return; }
  const prox = r?.data?.proximo;
  const chave = r?.data?.concluido ? 'concluido' : (prox ? `${prox.chave}|${prox.titulo}` : '');
  const { fab_ultimo_passo } = await chrome.storage.local.get('fab_ultimo_passo');
  if (chave && fab_ultimo_passo && chave !== fab_ultimo_passo) {
    if (prox?.chave === 'revisao' || prox?.acao === 'revisar') notificar('🎬 Vídeo montado!', 'Abra a Central para assistir e aprovar.');
    else if (prox?.acao === 'publicar_tiktok') notificar('✅ Vídeo aprovado', 'Próximo passo: publicar no TikTok.');
  }
  if (chave) chrome.storage.local.set({ fab_ultimo_passo: chave });
}

// ---------------------------------------------------------------------------
// Menu do botão direito e atalhos de teclado
// ---------------------------------------------------------------------------
const CENTRAL_UI = 'http://127.0.0.1:8765/';
function criarMenus() {
  chrome.contextMenus.removeAll(() => {
    const shopee = ['https://shopee.com.br/*', 'https://*.shopee.com.br/*'];
    chrome.contextMenus.create({ id: 'fab_cadastrar_link', title: '➕ Cadastrar este produto na Fábrica', contexts: ['link'], targetUrlPatterns: shopee });
    chrome.contextMenus.create({ id: 'fab_cadastrar_pagina', title: '➕ Cadastrar este anúncio na Fábrica', contexts: ['page'], documentUrlPatterns: shopee });
    chrome.contextMenus.create({ id: 'fab_radar', title: '📡 Mandar os produtos desta página para o Radar', contexts: ['page'], documentUrlPatterns: shopee });
    chrome.contextMenus.create({ id: 'fab_foto', title: '🖼️ Usar esta imagem como foto do produto', contexts: ['image'] });
    chrome.contextMenus.create({ id: 'fab_flow_gerar', title: '▶ Gerar a cena atual agora', contexts: ['page'], documentUrlPatterns: ['https://flow.google.com/*', 'https://labs.google/fx/*'] });
  });
}
chrome.runtime.onInstalled.addListener(criarMenus);
chrome.runtime.onStartup.addListener(criarMenus);
chrome.contextMenus.onClicked.addListener((info, tab) => {
  if (info.menuItemId === 'fab_cadastrar_link' || info.menuItemId === 'fab_cadastrar_pagina') {
    chrome.tabs.create({ url: CENTRAL_UI + '?link=' + encodeURIComponent(info.linkUrl || info.pageUrl) });
  } else if (info.menuItemId === 'fab_foto') {
    chrome.tabs.create({ url: CENTRAL_UI + '?foto=' + encodeURIComponent(info.srcUrl) });
  } else if (info.menuItemId === 'fab_radar' && tab?.id) {
    chrome.tabs.sendMessage(tab.id, { type: 'FAB_RADAR_AGORA' });
  } else if (info.menuItemId === 'fab_flow_gerar' && tab?.id) {
    chrome.tabs.sendMessage(tab.id, { type: 'FAB_GERAR_AGORA' });
  }
});
chrome.commands.onCommand.addListener(async (comando) => {
  const [aba] = await chrome.tabs.query({ active: true, currentWindow: true });
  if (comando === 'abrir-central') chrome.tabs.create({ url: CENTRAL_UI });
  else if (comando === 'radar-pagina' && aba?.id) chrome.tabs.sendMessage(aba.id, { type: 'FAB_RADAR_AGORA' });
  else if (comando === 'gerar-cena' && aba?.id) chrome.tabs.sendMessage(aba.id, { type: 'FAB_GERAR_AGORA' });
});

// ---------------------------------------------------------------------------
// Coleta automática do Radar (sem chave de API)
// A Central deixa um "pedido" com algumas buscas da Shopee (mais vendidos).
// A extensão abre cada uma numa aba em segundo plano, o content.js rola a
// página, lê os cartões, manda para a Central e avisa; aí a aba é fechada.
// ---------------------------------------------------------------------------
const esperandoAba = new Map(); // tabId -> resolve
let coletando = false;

function esperarFimDaAba(tabId, ms) {
  return new Promise((resolve) => {
    const t = setTimeout(() => { esperandoAba.delete(tabId); resolve({ ok: false, motivo: 'tempo esgotado' }); }, ms);
    esperandoAba.set(tabId, (r) => { clearTimeout(t); esperandoAba.delete(tabId); resolve(r); });
  });
}

async function verificarPedidoDeColeta() {
  if (coletando) return;
  let resp;
  try { resp = await chamarCentral('/api/radar/pedido_coleta'); } catch (_) { return; } // Central fechada
  const pedido = resp?.data?.pedido;
  if (!pedido?.urls?.length) return;
  coletando = true;
  try {
    for (const url of pedido.urls) {
      const aba = await chrome.tabs.create({ url, active: false });
      const r = await esperarFimDaAba(aba.id, 60000);
      try { await chrome.tabs.remove(aba.id); } catch (_) { /* a pessoa fechou */ }
      if (!r.ok && r.motivo === 'tempo esgotado') {
        await chamarCentral('/api/radar/candidatos', 'POST', { itens: [], pagina: 'coleta automática (sem resposta da página)' }).catch(() => {});
      }
      await new Promise((ok) => setTimeout(ok, 5000)); // calma entre páginas
    }
  } finally {
    coletando = false;
  }
}

chrome.alarms.create('fab_radar', { periodInMinutes: 2 });
chrome.alarms.onAlarm.addListener((a) => { if (a.name === 'fab_radar') { verificarPedidoDeColeta(); vigiarCentral(); } });
chrome.runtime.onStartup.addListener(verificarPedidoDeColeta);
chrome.runtime.onInstalled.addListener(verificarPedidoDeColeta);

chrome.runtime.onMessage.addListener((message, _sender, sendResponse) => {
  if (message?.type === 'FAB_RADAR_FIM') {
    const fim = esperandoAba.get(_sender?.tab?.id);
    if (fim) fim({ ok: true, qtd: message.qtd || 0 });
    return false;
  }
  if (message?.type === 'FAB_RADAR_PROXIMA') {
    sendResponse({ automatico: esperandoAba.has(_sender?.tab?.id) });
    return false;
  }
  const responder = (promessa) => {
    promessa.then(sendResponse).catch((erro) => sendResponse({ ok: false, status: 0, erro: String(erro?.message || erro) }));
    return true; // resposta assíncrona
  };

  switch (message?.type) {
    case 'FAB_SHOPEE_PRODUCT_DATA':
      return responder(chamarCentral('/api/produto/capturado', 'POST', message.payload || {}));
    case 'FAB_CLIQUE_REAL':
      if (!_sender?.tab?.id) return false;
      return responder(cliqueReal(_sender.tab.id, Number(message.x) || 0, Number(message.y) || 0));
    case 'FAB_TT_ARQUIVO':
      if (!_sender?.tab?.id) return false;
      return responder(ttEnviarArquivo(_sender.tab.id, String(message.caminho || '')));
    case 'FAB_TT_DIGITAR':
      if (!_sender?.tab?.id) return false;
      return responder(ttDigitar(_sender.tab.id, Number(message.x) || 0, Number(message.y) || 0, String(message.texto || '')));
    case 'FAB_TT_UPLOAD':
      // Roda NO MUNDO DA PÁGINA (não no mundo isolado da extensão): o TikTok Studio quebra
      // ("Algo deu errado") quando lê um File criado no mundo isolado.
      if (!_sender?.tab?.id) return false;
      return responder(chrome.scripting.executeScript({
        target: { tabId: _sender.tab.id }, world: 'MAIN',
        args: [String(message.b64 || ''), String(message.nome || 'video.mp4')],
        func: (b64, nome) => {
          const bin = atob(b64); const bytes = new Uint8Array(bin.length);
          for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
          const input = document.querySelector('input[type="file"][accept*="video"]') || document.querySelector('input[type="file"]');
          if (!input) return { ok: false, erro: 'sem campo de upload' };
          const dt = new DataTransfer(); dt.items.add(new File([bytes], nome, { type: 'video/mp4' }));
          input.files = dt.files;
          input.dispatchEvent(new Event('change', { bubbles: true }));
          return { ok: true };
        },
      }).then((r) => (r && r[0] && r[0].result) || { ok: false, erro: 'sem resposta' }));
    case 'FAB_TT_LEGENDA':
      if (!_sender?.tab?.id) return false;
      return responder(chrome.scripting.executeScript({
        target: { tabId: _sender.tab.id }, world: 'MAIN',
        args: [String(message.texto || '')],
        func: (texto) => {
          const ed = document.querySelector('div[contenteditable="true"][role="combobox"]') || [...document.querySelectorAll('div[contenteditable="true"]')].find((e) => e.offsetParent);
          if (!ed) return { ok: false, erro: 'sem caixa de legenda' };
          ed.focus();
          document.execCommand('selectAll', false); document.execCommand('delete', false);
          document.execCommand('insertText', false, texto);
          return { ok: (ed.innerText || '').includes(texto.slice(0, 20)) };
        },
      }).then((r) => (r && r[0] && r[0].result) || { ok: false }));
    case 'FAB_PASSAR_MOUSE':
      if (!_sender?.tab?.id) return false;
      return responder(passarMouse(_sender.tab.id, Number(message.x) || 0, Number(message.y) || 0));
    case 'FAB_ENVIAR_VIDEO_MEDIA':
      return responder(enviarVideoPorMediaId(message));
    case 'FAB_ENVIAR_VIDEO_URL':
      return responder(enviarVideoPorUrl(message));
    case 'FAB_DOWNLOAD':
      return responder(new Promise((ok) => {
        chrome.downloads.download({ url: message.url, filename: message.nome, conflictAction: 'uniquify', saveAs: false }, (id) => {
          ok(chrome.runtime.lastError ? { ok: false, erro: chrome.runtime.lastError.message } : { ok: true, id });
        });
      }));
    case 'FAB_NOTIFICAR':
      notificar(message.titulo || 'Fábrica de Afiliados', message.texto || '');
      return false;
    case 'FAB_RADAR':
      return responder(chamarCentral('/api/radar/candidatos', 'POST', message.payload || {}));
    case 'FAB_API':
      return responder(chamarCentral(String(message.path || '/'), message.method || 'GET', message.body));
    case 'FAB_FOTO':
      return responder(fotoComoDataUrl(String(message.path || '')));
    default:
      return false;
  }
});
