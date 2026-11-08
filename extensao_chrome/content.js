// ==============================================================================
// Fábrica de Afiliados · Extensão Chrome (leitura Shopee + piloto automático do Flow)
// Versão 2.8: Radar (lê listas da Shopee) + anúncio no formato -i.loja.item + piloto automático do Flow
// ==============================================================================

(function() {
  const CAPTURA_VERSAO = '3.9';
  if (/(^|\.)tiktok\.com$/i.test(location.hostname)) {
    iniciarTikTok();
    return;
  }
  if (/(^|\.)shopee\.com\.br$/i.test(location.hostname)) {
    // A Shopee é um site de página única: trocar de anúncio não recarrega a página.
    // Por isso a extensão observa o endereço e reage a cada troca.
    let ultimoEndereco = '';
    const rotear = () => {
      if (location.href === ultimoEndereco) return;
      ultimoEndereco = location.href;
      if (idsDoAnuncio()) iniciarLeituraProdutoShopee();
      montarBotaoRadar();
      if (new URLSearchParams(location.search).get('fab_radar') === '1') coletaAutomatica();
    };
    rotear();
    setInterval(rotear, 1000);
    // Menu do botão direito / atalho Alt+Shift+R: manda esta página para o Radar.
    try {
      chrome.runtime.onMessage.addListener((msg) => {
        if (msg?.type !== 'FAB_RADAR_AGORA') return;
        const itens = lerCartoesDaPagina();
        if (!itens.length) {
          const b = document.getElementById('fab-radar-btn');
          if (b) b.textContent = '📡 Nenhum produto visível: role a página e tente de novo';
          return;
        }
        enviarAoRadar(itens, nomeDaPagina()).then((r) => {
          const b = document.getElementById('fab-radar-btn');
          const txt = r.ok ? `✔ ${itens.length} enviados ao Radar (${r.data?.novos ?? 0} novos)` : `⚠️ ${r.erro || 'Central fechada?'}`;
          if (b) b.textContent = txt;
        });
      });
    } catch (_) { /* ok */ }
    return;
  }

  // ============================================================================
  // TIKTOK STUDIO · preenche o upload sozinho (vídeo, legenda, rótulo de IA)
  // Referências públicas do DOM: keon/browser-control (skills/domain-skills/tiktok/upload.md)
  // e leaperone/MultiPost-Extension. O clique FINAL em Publicar/Agendar é sempre seu.
  // ============================================================================
  function iniciarTikTok() {
    if (window.__fabTikTok) return;
    window.__fabTikTok = true;
    const dorme = (ms) => new Promise((ok) => setTimeout(ok, ms));
    const msgTT = (m) => new Promise((ok) => {
      try { chrome.runtime.sendMessage(m, (r) => ok(chrome.runtime.lastError ? { ok: false, erro: chrome.runtime.lastError.message } : (r || { ok: false }))); }
      catch (e) { ok({ ok: false, erro: 'A extensão foi atualizada: aperte F5.' }); }
    });
    const apiTT = (path, method = 'GET', body) => msgTT({ type: 'FAB_API', path, method, body });
    const vis = (el) => !!el && el.isConnected && (el.offsetParent !== null || el.getClientRects().length > 0);
    async function aguardar(fn, ms, passo = 400) {
      const fim = Date.now() + ms;
      while (Date.now() < fim) { try { const v = fn(); if (v) return v; } catch (_) { /* tenta de novo */ } await dorme(passo); }
      return null;
    }
    const porTexto = (seletor, re) => Array.from(document.querySelectorAll(seletor)).filter(vis).find((el) => re.test((el.innerText || el.textContent || '').trim()));

    // painel pequeno no canto
    let painel = null;
    function mostrar(html, cor = '#FF4D2D') {
      if (!painel) {
        painel = document.createElement('div');
        painel.id = 'fab-tt';
        painel.style.cssText = 'position:fixed;right:16px;bottom:16px;z-index:2147483646;width:330px;background:rgba(14,17,24,.97);color:#F3F5F8;border:2px solid #FF4D2D;border-radius:12px;padding:12px 14px;font:13px/1.45 system-ui,sans-serif;box-shadow:0 14px 40px rgba(0,0,0,.5)';
        document.body.appendChild(painel);
      }
      painel.style.borderColor = cor;
      painel.innerHTML = `<b style="color:${cor}">⚡ Fábrica · TikTok</b><div style="margin-top:6px">${html}</div>`;
    }

    async function cliqueReal(el) {
      el.scrollIntoView({ block: 'center' }); await dorme(300);
      const r = el.getBoundingClientRect();
      if (painel) painel.style.visibility = 'hidden';
      const res = await msgTT({ type: 'FAB_CLIQUE_REAL', x: Math.round(r.left + r.width / 2), y: Math.round(r.top + r.height / 2) });
      if (painel) painel.style.visibility = '';
      return res;
    }

    async function ligarRotuloIA() {
      // "Mostrar mais" / "Show more" esconde as opções avançadas
      const mais = porTexto('span, div, button', /^(exibir mais|mostrar mais|show more|ver mais|mais opções|more options)$/i);
      if (mais) { await cliqueReal(mais); await dorme(1200); }
      const rotulo = porTexto('span, div, p, label', /^(conteúdo gerado por ia|conteúdo gerado por inteligência artificial|ai-generated content|rótulo de conteúdo gerado por ia)$/i);
      if (!rotulo) return 'não achei a opção (ligue à mão em Mostrar mais)';
      let chave = null;
      for (let el = rotulo, i = 0; el && i < 6 && !chave; el = el.parentElement, i++) chave = el.querySelector('[role="switch"], [aria-checked], input[type="checkbox"]');
      if (!chave) return 'não achei o botão liga/desliga';
      const ligado = () => chave.getAttribute('aria-checked') === 'true' || chave.checked === true;
      if (ligado()) return 'já estava ligado ✓';
      await cliqueReal(chave); await dorme(1200);
      // o TikTok abre "Marcação de conteúdo gerado por IA" pedindo para ativar
      const confirmar = await aguardar(() => porTexto('[role="dialog"] button, button', /^(ativar|ligar|turn on|confirmar|ok|entendi)$/i), 4000, 300);
      if (confirmar) { await cliqueReal(confirmar); await dorme(1000); }
      return ligado() ? 'ligado ✓' : 'confira se ficou ligado';
    }

    async function escreverLegenda(texto) {
      const ed = await aguardar(() => document.querySelector('div[contenteditable="true"][role="combobox"]')
        || document.querySelector('.public-DraftEditor-content[contenteditable="true"]')
        || Array.from(document.querySelectorAll('div[contenteditable="true"]')).find(vis), 90000);
      if (!ed) return false;
      ed.focus();
      await dorme(300);
      const sel = window.getSelection(); const range = document.createRange();
      try { document.execCommand('selectAll', false); document.execCommand('delete', false); document.execCommand('insertText', false, texto); } catch (_) { /* tenta colar */ }
      await dorme(500);
      if (!(ed.innerText || '').includes(texto.slice(0, 20))) {
        range.selectNodeContents(ed); sel.removeAllRanges(); sel.addRange(range);
        const dt = new DataTransfer(); dt.setData('text/plain', texto);
        ed.dispatchEvent(new ClipboardEvent('paste', { bubbles: true, cancelable: true, clipboardData: dt }));
        await dorme(500);
      }
      document.body.click(); // fecha sugestões de hashtag sem tecla sintética
      return (ed.innerText || '').includes(texto.slice(0, 20));
    }

    async function preencher(p) {
      mostrar(`Postando: <b>${String(p.produto).slice(0, 60)}</b><br>1/4 · Pegando o vídeo na Central…`);
      const arq = await msgTT({ type: 'FAB_FOTO', path: p.video_url });
      if (!arq?.ok) { mostrar(`⚠️ Não consegui pegar o vídeo na Central (${arq?.erro || 'Central fechada?'}). Arraste à mão da pasta <b>Área de Trabalho → Fábrica - vídeos para postar</b>.`, '#F59E0B'); return; }

      mostrar('2/4 · Enviando o vídeo ao TikTok…');
      // Espera a página de upload terminar de carregar (botão "Selecionar vídeo" visível):
      // soltar o arquivo cedo demais derruba o TikTok Studio ("Algo deu errado").
      await aguardar(() => porTexto('button, div', /^(selecionar vídeo|select video|selecionar arquivo|select file)$/i), 30000);
      await aguardar(() => document.readyState === 'complete', 30000);
      await dorme(10000); // o SDK de segurança do TikTok ainda está iniciando nos primeiros segundos
      const input = await aguardar(() => document.querySelector('input[type="file"][accept*="video"]') || document.querySelector('input[type="file"]'), 30000);
      if (!input) { mostrar('⚠️ Não achei o campo de upload. Recarregue a página (F5) ou arraste o vídeo à mão.', '#F59E0B'); return; }
      const up = p.arquivo_abs
        ? await msgTT({ type: 'FAB_TT_ARQUIVO', caminho: p.arquivo_abs })
        : await msgTT({ type: 'FAB_TT_UPLOAD', b64: arq.b64, nome: p.nome_arquivo || 'video.mp4' });
      if (!up?.ok) { mostrar(`⚠️ Não consegui enviar o vídeo (${up?.erro || 'erro'}). Arraste à mão da pasta <b>Fábrica - vídeos para postar</b>.`, '#F59E0B'); return; }
      await aguardar(() => document.querySelector('div[contenteditable="true"]'), 90000);
      await dorme(3000);

      mostrar('3/4 · Esperando o TikTok processar e colando a legenda…');
      // digita como teclado (protocolo do Chrome): clica na caixa e insere o texto
      const caixa = document.querySelector('div[contenteditable="true"][role="combobox"]') || Array.from(document.querySelectorAll('div[contenteditable="true"]')).find(vis);
      let legendaOk = false;
      if (caixa) {
        caixa.scrollIntoView({ block: 'center' }); await dorme(500);
        const r = caixa.getBoundingClientRect();
        if (painel) painel.style.visibility = 'hidden';
        await msgTT({ type: 'FAB_TT_DIGITAR', x: Math.round(r.left + Math.min(r.width / 2, 120)), y: Math.round(r.top + Math.min(r.height / 2, 20)), texto: p.legenda || '' });
        if (painel) painel.style.visibility = '';
        await dorme(1200);
        legendaOk = (caixa.innerText || '').replace(/\s+/g, ' ').includes(String(p.legenda || '').replace(/\s+/g, ' ').slice(0, 20));
      }
      mostrar(`3/4 · Legenda ${legendaOk ? 'colada ✓' : 'não colou: aperte Ctrl+V na descrição (ela está na área de transferência)'}<br>4/4 · Ligando “Conteúdo gerado por IA”…`);
      const ia = await ligarRotuloIA();
      if (p.modo === 'agendar' && p.agendar_em) { await agendar(p, legendaOk, ia); return; }
      try { sessionStorage.setItem('fab_tt_enviado', p.video_rel); } catch (_) { /* ok */ }
      if (p.modo === 'rascunho') {
        mostrar(`4/4 · Esperando o TikTok terminar de processar para salvar o <b>rascunho</b>…<br>Legenda ${legendaOk ? '✓' : '✗'} · IA: ${ia}`);
        // o botão só funciona depois do upload: espera "Enviado"/100% e o botão habilitado
        const btn = await aguardar(() => {
          const b = Array.from(document.querySelectorAll('button')).filter(vis)
            .find((x) => /^(salvar rascunho|save draft|rascunho|salvar como rascunho)$/i.test((x.innerText || '').trim()));
          const enviando = /enviando|uploading|\b\d{1,2}%/i.test(document.body.innerText.slice(0, 5000)) && !/enviado|uploaded/i.test(document.body.innerText.slice(0, 5000));
          return b && !b.disabled && b.getAttribute('aria-disabled') !== 'true' && !enviando ? b : null;
        }, 45000, 1500);
        if (!btn) {
          // O TikTok Studio (web) desta conta não tem "Salvar rascunho": NUNCA publica sozinho.
          mostrar(`✅ <b>Tudo preenchido</b> (vídeo, legenda ${legendaOk ? '✓' : '✗'}, IA: ${ia}).<br>
            O site do TikTok não tem rascunho nesta conta, então <b>não publiquei</b>.<br>
            • Para publicar agora: confira e clique em <b>Publicar</b>.<br>
            • Para deixar em rascunho: use o app <b>Fábrica Celular</b> → “Postar o próximo no TikTok” (salva nos Rascunhos do app).`, '#10B981');
          msgTT({ type: 'FAB_NOTIFICAR', titulo: 'TikTok preenchido', texto: 'Confira e clique em Publicar (o site não tem rascunho).' });
          return;
        }
        await dorme(1500);
        btn.click(); await dorme(2500);
        if (/upload/.test(location.pathname) && document.body.contains(btn)) { await cliqueReal(btn); await dorme(2500); }
        const ok = !/\/tiktokstudio\/upload/.test(location.pathname) || !!porTexto('div, span, p', /rascunho salvo|draft saved|salvo nos rascunhos/i);
        try { sessionStorage.removeItem('fab_tt_enviado'); } catch (_) { /* ok */ }
        const r = await apiTT('/api/tiktok/concluido', 'POST', { video_rel: p.video_rel, rascunho: true });
        mostrar(ok && r.ok ? '📝 <b>Rascunho salvo no TikTok.</b><br>Publique pelo app do TikTok (Perfil → Rascunhos) quando quiser.' : '⚠️ Cliquei em Salvar rascunho: confira em Rascunhos.', ok ? '#10B981' : '#F59E0B');
        msgTT({ type: 'FAB_NOTIFICAR', titulo: '📝 Rascunho salvo no TikTok', texto: String(p.produto).slice(0, 80) });
        return;
      }
      mostrar(`✅ <b>Pronto para publicar.</b><br>Vídeo enviado · legenda ${legendaOk ? 'colada ✓' : 'cole com Ctrl+V'} · IA: ${ia}<br><br>
        Confira e clique em <b>Publicar</b>. Para agendar, escolha <b>Agendar</b> e o horário antes.<br>
        <span style="color:#94A3B8">A Central marca como postado sozinha quando o TikTok confirmar.</span>
        <div style="margin-top:8px;display:flex;gap:6px"><button id="fab-tt-ok" style="flex:1;background:#10B981;color:#fff;border:0;border-radius:8px;padding:7px;font-weight:700;cursor:pointer">✔ Já publiquei</button>
        <button id="fab-tt-x" style="background:#1E293B;color:#fff;border:1px solid #475569;border-radius:8px;padding:7px;cursor:pointer">Cancelar</button></div>`, '#10B981');
      painel.querySelector('#fab-tt-ok').onclick = () => concluir(p.video_rel, false);
      painel.querySelector('#fab-tt-x').onclick = async () => { await apiTT('/api/tiktok/cancelar', 'POST', {}); painel.remove(); painel = null; };
    }

    // ------------------------------------------------------------ agendamento
    // A data/hora vem da Agenda da Central (você escolheu): escolhe "Programar", a data no
    // calendário, a hora no relógio e clica em "Agendar". Se algo não bater, NÃO clica e avisa.
    const MESES = ['janeiro', 'fevereiro', 'março', 'abril', 'maio', 'junho', 'julho', 'agosto', 'setembro', 'outubro', 'novembro', 'dezembro'];
    async function falhaAgenda(p, motivo) {
      mostrar(`⚠️ <b>Não agendei</b>: ${motivo}<br>Confira a tela e agende à mão, ou corrija a data na Agenda da Central.`, '#F59E0B');
      await apiTT('/api/agenda/erro', 'POST', { video_rel: p.video_rel, erro: motivo });
      msgTT({ type: 'FAB_NOTIFICAR', titulo: 'TikTok: agendamento parou', texto: motivo });
    }

    async function agendar(p, legendaOk, ia) {
      const [dia, hora] = String(p.agendar_em).split(' ');
      const [ano, mes, d] = dia.split('-').map(Number);
      const [hh, mm] = hora.split(':');
      mostrar(`🗓️ Agendando para <b>${d}/${mes}/${ano} às ${hh}:${mm}</b>…<br>Legenda ${legendaOk ? '✓' : '✗'} · IA: ${ia}`);
      if (!legendaOk) return falhaAgenda(p, 'a legenda não colou.');
      if (!/✓/.test(ia)) return falhaAgenda(p, `rótulo de IA: ${ia}.`);
      // 1) "Programar"
      const prog = await aguardar(() => Array.from(document.querySelectorAll('[data-e2e="schedule_container"] label')).find((l) => /programar|schedule/i.test(l.innerText || '')), 15000);
      if (!prog) return falhaAgenda(p, 'não achei a opção “Programar”.');
      await cliqueReal(prog); await dorme(1500);
      const permitir = await aguardar(() => porTexto('[role="dialog"] button', /^(permitir|allow)$/i), 3000, 300);
      if (permitir) { await cliqueReal(permitir); await dorme(1500); }
      const campoData = await aguardar(() => document.querySelector('[aria-label="Select date"]'), 8000);
      const campoHora = document.querySelector('[aria-label="Select time"]');
      if (!campoData || !campoHora) return falhaAgenda(p, 'os campos de data e hora não apareceram.');
      // 2) data no calendário (avança até 2 meses)
      await cliqueReal(campoData); await dorme(1000);
      const rotulo = `, ${d} de ${MESES[mes - 1]} de ${ano}`;
      let botaoDia = null;
      for (let i = 0; i < 3 && !botaoDia; i++) {
        botaoDia = Array.from(document.querySelectorAll('button[aria-label]')).find((b) => (b.getAttribute('aria-label') || '').toLowerCase().endsWith(rotulo));
        if (!botaoDia) { const prox = document.querySelector('button[aria-label="Next month"]'); if (!prox) break; await cliqueReal(prox); await dorme(700); }
      }
      if (!botaoDia || botaoDia.disabled) return falhaAgenda(p, `o TikTok não deixa escolher ${d}/${mes}/${ano} (fora dos 10 dias?).`);
      await cliqueReal(botaoDia); await dorme(1000);
      // 3) hora e minuto no relógio
      await cliqueReal(campoHora); await dorme(1000);
      for (const [nome, v] of [['Hours', hh], ['Minutes', mm]]) {
        const b = await aguardar(() => document.querySelector(`button[aria-label="${nome} ${v}"]`), 4000);
        if (!b || b.getAttribute('data-disabled') === 'true') return falhaAgenda(p, `o horário ${hh}:${mm} não está disponível no TikTok.`);
        b.scrollIntoView({ block: 'center' }); await dorme(500);
        await cliqueReal(b); await dorme(800);
      }
      // fecha o relógio clicando no título "Configurações"/fora dele
      const fora = porTexto('span, div', /^(quando publicar|when to post)$/i);
      if (fora) { await cliqueReal(fora); await dorme(800); }
      const txtData = (campoData.innerText || '').trim(); const txtHora = (campoHora.innerText || '').trim();
      if (txtHora !== `${hh}:${mm}` || !new RegExp(`^${d} de`).test(txtData)) return falhaAgenda(p, `a tela mostra ${txtData} ${txtHora} em vez de ${d}/${mes} ${hh}:${mm}.`);
      // 4) espera o upload terminar e clica em "Agendar"
      const btn = await aguardar(() => {
        const b = document.querySelector('[data-e2e="post_video_button"]');
        return b && vis(b) && /agendar|schedule/i.test(b.innerText || '') && !b.disabled && b.getAttribute('aria-disabled') !== 'true' ? b : null;
      }, 120000, 1500);
      if (!btn) return falhaAgenda(p, 'o botão “Agendar” não ficou disponível (vídeo ainda enviando?).');
      if (p.simular) {
        mostrar(`🧪 <b>Simulação OK</b>: tudo preenchido para ${d}/${mes} às ${hh}:${mm}.<br>Não cliquei em “Agendar”.`, '#10B981');
        await apiTT('/api/agenda/simulado', 'POST', { video_rel: p.video_rel });
        return;
      }
      try { sessionStorage.removeItem('fab_tt_enviado'); } catch (_) { /* ok */ }
      await cliqueReal(btn);
      const ok = await aguardar(() => /\/tiktokstudio\/content/.test(location.pathname) || porTexto('div, span, p', /agendad|scheduled/i), 60000, 1000);
      if (!ok) return falhaAgenda(p, 'cliquei em “Agendar”, mas o TikTok não confirmou. Confira em Publicações.');
      const r = await apiTT('/api/tiktok/concluido', 'POST', { video_rel: p.video_rel, agendado: true, quando: p.agendar_em, continuar: !!p.continuar });
      msgTT({ type: 'FAB_NOTIFICAR', titulo: '🗓️ Agendado no TikTok', texto: `${String(p.produto).slice(0, 60)} · ${d}/${mes} ${hh}:${mm}` });
      if (r.ok && r.data?.proximo) {
        mostrar('🗓️ Agendado ✓. Abrindo o próximo vídeo da agenda…', '#10B981');
        await dorme(4000);
        location.href = 'https://www.tiktok.com/tiktokstudio/upload';
      } else {
        mostrar(`🗓️ <b>Agendado para ${d}/${mes} às ${hh}:${mm}</b> ✓<br>Fim da agenda por agora.`, '#10B981');
      }
    }

    async function concluir(videoRel, agendado) {
      const r = await apiTT('/api/tiktok/concluido', 'POST', { video_rel: videoRel, agendado });
      try { sessionStorage.removeItem('fab_tt_enviado'); } catch (_) { /* ok */ }
      mostrar(r.ok ? '🎉 Marcado como postado na Central. Agora poste na Shopee Vídeo pelo celular.' : '⚠️ Não consegui avisar a Central; clique em Postei lá.', r.ok ? '#10B981' : '#F59E0B');
      msgTT({ type: 'FAB_NOTIFICAR', titulo: '🎉 Postado no TikTok', texto: 'Próximo: Shopee Vídeo pelo celular.' });
    }

    // Publicou/agendou → o TikTok leva para /tiktokstudio/content: a Central é avisada.
    let rotaAnterior = '';
    setInterval(async () => {
      if (location.pathname === rotaAnterior) return;
      rotaAnterior = location.pathname;
      let enviado = '';
      try { enviado = sessionStorage.getItem('fab_tt_enviado') || ''; } catch (_) { /* ok */ }
      if (enviado && /\/tiktokstudio\/content/.test(location.pathname)) { concluir(enviado, false); return; }
      if (/\/tiktokstudio\/upload/.test(location.pathname)) {
        const r = await apiTT('/api/tiktok/pendente');
        if (r.ok && r.data?.pendente && !document.getElementById('fab-tt')) preencher(r.data.pendente);
      }
    }, 1500);
  }

  // Anúncio da Shopee: /product/<loja>/<item>, /opaanlp/<loja>/<item> ou o formato
  // mais comum "nome-do-produto-i.<loja>.<item>" (antes este não era reconhecido).
  function idsDoAnuncio(caminho = location.pathname) {
    const m = caminho.match(/\/(?:product|opaanlp)\/(\d+)\/(\d+)/i) || caminho.match(/-i\.(\d+)\.(\d+)(?:$|[/?#])/i);
    return m ? [m[1], m[2]] : null;
  }

  function vendidosDoTexto(texto) {
    const m = String(texto || '').match(/([\d.,]+\s*(?:mil|k|mi)?\s*\+?)\s*vendid/i);
    if (!m) return null;
    let t = m[1].toLowerCase().replace('+', '').trim();
    let mult = 1;
    if (/\bmi\b/.test(t)) mult = 1e6; else if (/mil|k/.test(t)) mult = 1e3;
    t = t.replace(/[^\d.,]/g, '');
    if (t.includes(',') && t.includes('.')) t = t.replace(/\./g, '').replace(',', '.');
    else if (t.includes(',')) t = t.replace(',', '.');
    else if (mult === 1 && /\.\d{3}$/.test(t)) t = t.replace(/\./g, '');
    const v = parseFloat(t);
    return Number.isFinite(v) ? Math.round(v * mult) : null;
  }

  function enviarAoRadar(itens, pagina) {
    return new Promise((resolve) => {
      try {
        chrome.runtime.sendMessage({ type: 'FAB_RADAR', payload: { itens, pagina } }, (r) => {
          resolve(chrome.runtime.lastError ? { ok: false, erro: chrome.runtime.lastError.message } : (r || { ok: false }));
        });
      } catch (e) {
        resolve({ ok: false, erro: 'A extensão foi atualizada: aperte F5 nesta aba.' });
      }
    });
  }

  // Lê os cartões de produto que estão na tela (busca, categoria, mais vendidos, loja).
  function lerCartoesDaPagina() {
    const vistos = new Map();
    document.querySelectorAll('a[href*="-i."], a[href*="/product/"]').forEach((a) => {
      const ids = idsDoAnuncio(new URL(a.href, location.origin).pathname);
      if (!ids || vistos.has(ids[1])) return;
      const img = a.querySelector('img');
      const texto = (a.innerText || '').replace(/\s+\n/g, '\n');
      if (!img || texto.length < 8) return;
      const linhas = texto.split('\n').map((l) => l.trim()).filter(Boolean);
      const nome = (img.alt && img.alt.length > 8 ? img.alt : linhas.find((l) => l.length > 12 && !/^R\$|vendid|%|off$/i.test(l))) || '';
      const preco = (texto.match(/R\$\s*([\d.]+,\d{2}|\d+)/) || [])[1] || '';
      let foto = img.currentSrc || img.src || '';
      if (foto.startsWith('//')) foto = location.protocol + foto;
      foto = foto.replace(/_tn(?=$|[?#])/, '');
      if (!nome || /deo\.shopeemobile\.com/.test(foto)) return;
      vistos.set(ids[1], {
        shop_id: ids[0], item_id: ids[1], produto: nome.slice(0, 160), preco,
        vendas: vendidosDoTexto(texto), foto, link: `https://shopee.com.br/product/${ids[0]}/${ids[1]}`,
      });
    });
    return [...vistos.values()];
  }

  function nomeDaPagina() {
    const busca = new URLSearchParams(location.search).get('keyword');
    if (busca) return `busca "${busca.slice(0, 30)}"`;
    if (/top_products|mais-vendidos/i.test(location.pathname)) return 'mais vendidos';
    if (/-cat\./i.test(location.pathname)) return 'categoria';
    return 'Shopee';
  }

  // Aba aberta pela própria extensão (pedido da Central): rola a página para
  // carregar os cartões, lê, envia ao Radar e avisa o background para fechar.
  async function coletaAutomatica() {
    if (window.__fabColetaFeita) return;
    window.__fabColetaFeita = true;
    const espera = (ms) => new Promise((ok) => setTimeout(ok, ms));
    await espera(3500);
    for (let i = 0; i < 8; i++) {
      window.scrollBy(0, Math.round(window.innerHeight * 0.9));
      await espera(900);
    }
    const itens = lerCartoesDaPagina();
    const termo = (new URLSearchParams(location.search).get('keyword') || '').slice(0, 30);
    const pagina = itens.length
      ? `coleta automática: ${termo}`
      : `coleta automática: ${termo} (0 produtos: a Shopee pediu login ou verificação?)`;
    await enviarAoRadar(itens, pagina);
    try { chrome.runtime.sendMessage({ type: 'FAB_RADAR_FIM', qtd: itens.length }); } catch (_) { /* aba será fechada por tempo */ }
  }

  function montarBotaoRadar() {
    if (idsDoAnuncio() || document.getElementById('fab-radar-btn') || !document.body) return;
    document.getElementById('fab-usar-central-btn')?.remove();
    const b = document.createElement('button');
    b.id = 'fab-radar-btn';
    b.textContent = '📡 Mandar para o Radar';
    b.title = 'Fábrica de Afiliados: envia os produtos desta página (vendas, preço e foto) para o Radar da Central';
    b.style.cssText = 'position:fixed;left:16px;bottom:16px;z-index:2147483646;background:#FF4D2D;color:#fff;border:0;border-radius:999px;padding:10px 16px;font:700 13px system-ui,sans-serif;box-shadow:0 8px 22px rgba(0,0,0,.35);cursor:pointer';
    b.onclick = async () => {
      const itens = lerCartoesDaPagina();
      if (!itens.length) { b.textContent = '📡 Role a página até aparecerem produtos'; return; }
      b.textContent = `📡 Enviando ${itens.length}…`;
      const r = await enviarAoRadar(itens, nomeDaPagina());
      if (r.ok) {
        b.innerHTML = `✔ ${itens.length} enviados (${r.data?.novos ?? 0} novos) · <a href="http://127.0.0.1:8765/" target="_blank" style="color:#fff;text-decoration:underline;font-weight:700">Abrir na Central ↗</a>`;
      } else {
        b.textContent = `⚠️ ${r.erro || r.data?.erro || 'Central fechada? Abra o ./abrir_painel.sh'}`;
      }
    };
    document.body.appendChild(b);
  }

  function iniciarLeituraProdutoShopee() {
    const ids = idsDoAnuncio();
    if (!ids) return;
    document.getElementById('fab-radar-btn')?.remove();
    let enviadoAoRadar = false;
    const [shopId, itemId] = ids;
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
      // v2.6: as fotos de produto da Shopee vêm de *.susercontent.com. Imagens de
      // deo.shopeemobile.com (/productdetailspage/) são selos e banners da
      // interface e eram capturadas por engano como "foto do produto".
      const ehImagemDeInterface = (src) => /deo\.shopeemobile\.com|\/productdetailspage\//i.test(src || '');
      const ehImagemDeProduto = (src) => /susercontent\.com\/file\//i.test(src || '');
      const imagemValida = (img) => {
        const rect = img.getBoundingClientRect();
        const src = img.currentSrc || img.src || img.dataset.src || img.dataset.original || '';
        const texto = `${img.alt || ''} ${src}`.toLowerCase();
        return img.offsetParent !== null
          && rect.width >= 160 && rect.height >= 160
          && src && !ehImagemDeInterface(src)
          && !/logo|icon|badge|selo|voucher|avatar|sprite/.test(texto);
      };
      const ordenarImagens = (a, b) => {
        const pa = ehImagemDeProduto(a.currentSrc || a.src) ? 1 : 0;
        const pb = ehImagemDeProduto(b.currentSrc || b.src) ? 1 : 0;
        if (pa !== pb) return pb - pa;
        const ra = a.getBoundingClientRect();
        const rb = b.getBoundingClientRect();
        return (rb.width * rb.height) - (ra.width * ra.height);
      };
      const imagensDoProduto = blocoProduto
        ? Array.from(blocoProduto.querySelectorAll('img'))
          .filter(imagemValida)
          .sort(ordenarImagens)
        : [];
      let fotoUrl = imagensDoProduto[0]?.currentSrc
        || imagensDoProduto[0]?.src
        || imagensDoProduto[0]?.dataset.src
        || imagensDoProduto[0]?.dataset.original
        || '';
      if (!fotoUrl) {
        const imagens = Array.from(document.images)
          .filter(imagemValida)
          .filter((img) => ehImagemDeProduto(img.currentSrc || img.src))
          .sort(ordenarImagens);
        fotoUrl = imagens[0]?.currentSrc || imagens[0]?.src || imagens[0]?.dataset.src || '';
      }
      if (!fotoUrl) {
        const meta = primeiroTexto([
          'meta[property="og:image"]',
          'meta[name="twitter:image"]'
        ]);
        fotoUrl = ehImagemDeInterface(meta) ? '' : meta;
      }
      if (fotoUrl && fotoUrl.startsWith('//')) fotoUrl = `${location.protocol}${fotoUrl}`;
      // miniatura (_tn) -> imagem em resolução cheia
      if (fotoUrl) fotoUrl = fotoUrl.replace(/_tn(?=$|[?#])/, '');

      const campos = [];
      if (produto && !/^shopee(?: brasil)?$/i.test(produto)) campos.push('produto');
      if (preco) campos.push('preco');
      if (detalhes) campos.push('detalhes');
      if (fotoUrl) campos.push('foto');
      const assinatura = `${produto}|${preco}|${detalhes}|${fotoUrl}`;
      if (!campos.length || assinatura === ultimaAssinatura) return;
      ultimaAssinatura = assinatura;

      // Cada anúncio visitado também vira uma leitura de vendas no Radar
      // (é assim que ele mede quem está crescendo).
      const vendas = vendidosDoTexto(textoBlocoProduto || textoVisivel());
      if (!enviadoAoRadar && campos.includes('produto') && fotoUrl && vendas !== null) {
        enviadoAoRadar = true;
        enviarAoRadar([{ shop_id: shopId, item_id: itemId, produto, preco, vendas, foto: fotoUrl,
          link: `https://shopee.com.br/product/${shopId}/${itemId}` }], 'anúncio aberto');
      }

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

      if (campos.includes('produto') && fotoUrl) {
        if (!document.getElementById('fab-usar-central-btn') && document.body) {
          const btn = document.createElement('button');
          btn.id = 'fab-usar-central-btn';
          btn.textContent = '⚡ Usar na Central';
          btn.title = 'Fábrica de Afiliados: envia este produto com foto, preço e detalhes direto para a Central Simples';
          btn.style.cssText = 'position:fixed;left:16px;bottom:16px;z-index:2147483646;background:#FF4D2D;color:#fff;border:0;border-radius:999px;padding:10px 18px;font:700 13px system-ui,sans-serif;box-shadow:0 8px 22px rgba(0,0,0,.35);cursor:pointer';
          btn.onclick = async () => {
            btn.textContent = '⏳ Enviando para a Central…';
            btn.disabled = true;
            try {
              chrome.runtime.sendMessage({
                type: 'FAB_API',
                path: '/api/produto/salvar',
                method: 'POST',
                body: {
                  produto,
                  preco,
                  foto: fotoUrl,
                  link: location.href,
                  link_anuncio: location.href,
                  detalhes: detalhes || '',
                }
              }, (r) => {
                if (r && r.ok) {
                  btn.textContent = '✔ Salvo na Central! Abrindo…';
                  window.open('http://127.0.0.1:8765/', '_blank');
                } else {
                  btn.textContent = '⚠️ ' + (r?.erro || r?.data?.erro || 'Central fechada?');
                  btn.disabled = false;
                }
              });
            } catch (e) {
              btn.textContent = '⚠️ Erro ao enviar';
              btn.disabled = false;
            }
          };
          document.body.appendChild(btn);
        }
      }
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

  // ============================================================================
  // GOOGLE FLOW · PILOTO AUTOMÁTICO (v2.7)
  //
  // Seletores do Flow novo (flow.google.com, Angular, set/2026). Nunca dependem
  // do idioma da tela: usam classes estáveis e o nome dos ícones (ligaduras).
  // Referência pública: touchizen/AutoFlowCut (electron/flow-composer-*.js).
  //   editor        div.ProseMirror[contenteditable=true]
  //   gerar         button.generate-icon-button[type=submit] com ícone arrow_forward
  //   ajustes       button.settings-trigger-button (.settings-summary)
  //   opções        button.mat-button-toggle-button[role=radio] — ícones videocam,
  //                 crop_9_16, chrome_extension (ingredientes), rótulos x1 e 8s
  //   foto anexada  button.chip-container (aria-busy=true enquanto envia)
  //   menu +        button.add-menu-trigger → aba drive_folder_upload
  //   novo projeto  botão com ícone add_2
  // ============================================================================
  const ehFlow = /(^|\.)flow\.google\.com$/i.test(location.hostname)
    || (/^labs\.google$/i.test(location.hostname) && /^\/fx(?:\/[a-z]{2}(?:-[a-z]{2})?)?\/tools\/flow/i.test(location.pathname));
  if (!ehFlow || window.__fabFlowPiloto) return;
  window.__fabFlowPiloto = true;

  const ICONES = "mat-icon, i, span[class*='symbols'], [class*='google-symbols'], [class*='material-symbols'], [class*='material-icons']";
  const ID_ABA = Math.random().toString(36).slice(2);
  const TEMPO_MAX_GERACAO_MS = 8 * 60 * 1000;
  const ERRO_FLOW = /(falha ao gerar|não foi possível gerar|nao foi possivel gerar|couldn.t generate|failed to generate|generation failed|violat|diretrizes|policy)/gi;

  let TAREFA = null;
  let executando = false;
  let assinaturaHud = '';
  let extensaoInvalida = false;

  const dormir = (ms) => new Promise((r) => setTimeout(r, ms));
  const visivel = (el) => !!el && el.isConnected && (el.offsetParent !== null || el.getClientRects().length > 0);
  const foraDoHud = (el) => !el.closest('#fab-hud');
  const ligaduras = (el) => Array.from(el.querySelectorAll(ICONES)).map((i) => (i.textContent || '').trim()).filter(Boolean);
  const temIcone = (el, nome) => ligaduras(el).includes(nome);
  const textoSemIcone = (el) => {
    const c = el.cloneNode(true);
    c.querySelectorAll(ICONES).forEach((i) => i.remove());
    return (c.textContent || '').replace(/\s+/g, ' ').trim();
  };
  const escapeHtml = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

  async function esperar(fn, timeoutMs, passoMs = 250) {
    const fim = Date.now() + timeoutMs;
    while (Date.now() < fim) {
      try { const v = fn(); if (v) return v; } catch (_) { /* tenta de novo */ }
      await dormir(passoMs);
    }
    try { return fn() || null; } catch (_) { return null; }
  }

  // ---------- comunicação com a Central (sempre via background.js) ----------
  function mensagem(msg) {
    return new Promise((resolve) => {
      try {
        chrome.runtime.sendMessage(msg, (r) => {
          if (chrome.runtime.lastError) {
            const erro = chrome.runtime.lastError.message || '';
            if (/context invalidated/i.test(erro)) extensaoInvalida = true;
            return resolve({ ok: false, status: 0, erro });
          }
          resolve(r || { ok: false, status: 0 });
        });
      } catch (e) {
        // A extensão foi recarregada: esta aba precisa de F5 para falar com a nova versão.
        extensaoInvalida = true;
        resolve({ ok: false, status: 0, erro: String(e?.message || e) });
      }
    });
  }
  const api = (path, method = 'GET', body = undefined) => mensagem({ type: 'FAB_API', path, method, body });

  async function evento(tipo, extra = {}) {
    const s = TAREFA?.sessao;
    if (!s?.session_id) return null;
    const idx = extra.scene_idx ?? Number(s.current_scene || 0);
    return api('/api/flow/sessao/evento', 'POST', {
      session_id: s.session_id,
      tipo,
      event_id: `${s.session_id}-${tipo}-${idx}-${Date.now()}`,
      scene_idx: idx,
      filename: extra.filename || '',
      detalhe: extra.detalhe || '',
    });
  }

  // ---------- localizadores do Flow ----------
  function acharEditor() {
    const candidatos = [
      document.querySelector('div.ProseMirror[contenteditable="true"]'),
      document.querySelector("[data-slate-editor='true']"),
      ...document.querySelectorAll("div[role='textbox'][contenteditable='true']:not([aria-hidden='true'])"),
      ...document.querySelectorAll('textarea'),
    ].filter(Boolean);
    return candidatos.find((el) => visivel(el) && el.id !== 'g-recaptcha-response' && foraDoHud(el)) || null;
  }
  function textoEditor(ed) {
    if (!ed) return '';
    if (ed.tagName === 'TEXTAREA') return ed.value || '';
    const ps = ed.querySelectorAll('p');
    const t = ps.length ? Array.from(ps).map((p) => p.textContent).join('\n') : (ed.textContent || '');
    return t.replace(/[​﻿]/g, '').trim();
  }
  function acharBotaoGerar() {
    const oficiais = Array.from(document.querySelectorAll('button.generate-icon-button[type="submit"]'))
      .filter((b) => temIcone(b, 'arrow_forward') && foraDoHud(b));
    if (oficiais.length) return oficiais.find(visivel) || oficiais[0];
    const comSeta = Array.from(document.querySelectorAll('button')).filter((b) => visivel(b) && foraDoHud(b) && temIcone(b, 'arrow_forward'));
    return comSeta.find((b) => b.type === 'submit') || (comSeta.length === 1 ? comSeta[0] : null);
  }
  function acharBotaoNovoProjeto() {
    const bs = Array.from(document.querySelectorAll('button, a, [role="button"]')).filter((b) => visivel(b) && foraDoHud(b));
    return bs.find((b) => temIcone(b, 'add_2'))
      || bs.find((b) => /^\+?\s*(novo projeto|new project|criar projeto|create project)$/i.test(textoSemIcone(b)))
      || null;
  }
  const chips = () => Array.from(document.querySelectorAll('button.chip-container')).filter(foraDoHud);
  const radios = () => Array.from(document.querySelectorAll('button.mat-button-toggle-button[role="radio"], [role="radio"][aria-checked]'))
    .filter((r) => visivel(r) && foraDoHud(r));
  const ligRadio = (r) => ligaduras(r).find((l) => l !== 'info') || '';
  const videosDaPagina = () => Array.from(document.querySelectorAll('video')).filter(foraDoHud);
  const fonteVideo = (v) => v.currentSrc || v.src || v.querySelector('source')?.src || '';

  function fecharMenus() {
    const esc = { key: 'Escape', code: 'Escape', keyCode: 27, which: 27, bubbles: true, cancelable: true };
    (document.activeElement || document.body).dispatchEvent(new KeyboardEvent('keydown', esc));
    document.body.dispatchEvent(new KeyboardEvent('keydown', esc));
    const fundo = document.querySelector('.cdk-overlay-backdrop');
    if (fundo) fundo.click();
  }

  // ---------- clique que o Flow aceita ----------
  // O Flow novo ignora alguns cliques feitos por código (evento "não confiável").
  // Tentamos em camadas e CONFERIMOS se funcionou antes de passar para a próxima:
  //   1) clique normal → 2) sequência completa de mouse → 3) clique REAL do Chrome
  //   (protocolo de depuração: o Chrome mostra por 1 s a faixa "está depurando").
  async function cliqueReal(el) {
    el.scrollIntoView({ block: 'center', inline: 'center' });
    await dormir(300);
    // O painel laranja não pode estar por cima do botão na hora do clique real.
    const hud = document.getElementById('fab-hud');
    const pilula = document.getElementById('fab-radar-btn');
    [hud, pilula].forEach((x) => { if (x) x.style.visibility = 'hidden'; });
    try {
      const r = el.getBoundingClientRect();
      // Procura um ponto do botão que esteja livre (nada por cima).
      const pontos = [[0.5, 0.5], [0.3, 0.5], [0.7, 0.5], [0.5, 0.3], [0.5, 0.7]];
      let alvo = null;
      for (const [fx, fy] of pontos) {
        const x = Math.round(r.left + r.width * fx);
        const y = Math.round(r.top + r.height * fy);
        const topo = document.elementFromPoint(x, y);
        if (topo && (topo === el || el.contains(topo))) { alvo = { x, y }; break; }
      }
      if (!alvo) return { ok: false, erro: 'o botão está coberto por outro elemento' };
      document.querySelectorAll('[data-fab-alvo]').forEach((x) => x.removeAttribute('data-fab-alvo'));
      el.setAttribute('data-fab-alvo', '1');
      return await mensagem({ type: 'FAB_CLIQUE_REAL', ...alvo });
    } finally {
      el.removeAttribute('data-fab-alvo');
      await dormir(150);
      [hud, pilula].forEach((x) => { if (x) x.style.visibility = ''; });
    }
  }
  function cliqueDeMouse(el) {
    const r = el.getBoundingClientRect();
    const o = { bubbles: true, cancelable: true, composed: true, view: window, button: 0, buttons: 1,
      clientX: r.left + r.width / 2, clientY: r.top + r.height / 2, pointerId: 1, pointerType: 'mouse', isPrimary: true };
    el.dispatchEvent(new PointerEvent('pointerover', o));
    el.dispatchEvent(new PointerEvent('pointerdown', o));
    el.dispatchEvent(new MouseEvent('mousedown', o));
    el.dispatchEvent(new PointerEvent('pointerup', { ...o, buttons: 0 }));
    el.dispatchEvent(new MouseEvent('mouseup', { ...o, buttons: 0 }));
    el.dispatchEvent(new MouseEvent('click', { ...o, buttons: 0 }));
  }
  async function clicarConfirmando(achar, confirmou, espera = 3000, camadas = ['normal', 'mouse', 'real']) {
    for (const camada of camadas) {
      if (await Promise.resolve(confirmou())) return camada === camadas[0] ? camada : camada + ' (já tinha funcionado)';
      const el = typeof achar === 'function' ? achar() : achar;
      if (!el || !el.isConnected) return '';
      if (camada === 'normal') el.click();
      else if (camada === 'mouse') cliqueDeMouse(el);
      else {
        const r = await cliqueReal(el);
        if (!r?.ok) registrarPasso(`clique real indisponível: ${r?.erro || 'sem resposta'}`);
      }
      if (await esperar(confirmou, espera, 250)) return camada;
    }
    return '';
  }

  // ---------- passos do piloto ----------
  async function garantirProjeto() {
    if (acharEditor()) return true;
    status('📂 Abrindo um projeto novo no Flow…');
    const fim = Date.now() + 25000;
    while (Date.now() < fim) {
      if (acharEditor()) return true;
      const novo = acharBotaoNovoProjeto();
      if (novo && await clicarConfirmando(acharBotaoNovoProjeto, acharEditor, 6000)) return true;
      await dormir(800);
    }
    return !!acharEditor();
  }

  async function configurarVideo() {
    // Flow novo (2026): o gatilho fica escondido (0×0) mas ainda abre o menu de formato/qualidade.
    const trig = Array.from(document.querySelectorAll('button.settings-trigger-button')).find((b) => foraDoHud(b));
    if (!trig) return 'sem botão de ajustes (mantive o que estava)';
    const resumo = ligaduras(trig);
    if (resumo.includes('videocam') && resumo.includes('crop_9_16') && !/\bx[2-4]\b/i.test(textoSemIcone(trig))) return 'já estava em vídeo 9:16';
    const achaTrig = () => Array.from(document.querySelectorAll('button.settings-trigger-button')).find((b) => foraDoHud(b));
    if (!(await clicarConfirmando(achaTrig, () => radios().length >= 4, 3000))) return 'painel de ajustes não abriu';
    const escolher = async (pred) => {
      const r = radios().find(pred);
      if (!r) return '–';
      if (r.getAttribute('aria-checked') === 'true') return '✓';
      const ok = await clicarConfirmando(() => radios().find(pred), () => radios().find(pred)?.getAttribute('aria-checked') === 'true', 2500);
      await dormir(350);
      return ok ? '✓' : '✗';
    };
    const r = {};
    r.video = await escolher((x) => ligRadio(x) === 'videocam');
    await dormir(500); // trocar para vídeo redesenha as outras opções
    r.ingredientes = await escolher((x) => ligRadio(x) === 'chrome_extension');
    r['9:16'] = await escolher((x) => ligRadio(x) === 'crop_9_16');
    r.x1 = await escolher((x) => /^x1$/i.test(textoSemIcone(x)));
    r['8s'] = await escolher((x) => /^8\s*\D{0,8}$/.test(textoSemIcone(x)));
    fecharMenus();
    await dormir(400);
    if (radios().length >= 4) { trig.click(); await dormir(400); }
    return Object.entries(r).map(([k, v]) => `${k} ${v}`).join(' · ');
  }

  async function arquivoDaFoto() {
    if (!TAREFA?.foto_url) return null;
    const r = await mensagem({ type: 'FAB_FOTO', path: TAREFA.foto_url });
    if (!r?.ok || !r.b64) return null;
    const bin = atob(r.b64);
    const bytes = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
    const ext = r.tipo.includes('png') ? 'png' : r.tipo.includes('webp') ? 'webp' : 'jpg';
    return new File([bytes], `foto_produto.${ext}`, { type: r.tipo || 'image/jpeg' });
  }

  // Janela do Google pedindo confirmação (ex.: "Direitos de uso desta imagem"): espera a pessoa.
  const termoAberto = () => Array.from(document.querySelectorAll('[role="dialog"], [role="alertdialog"], dialog[open]'))
    .some((el) => el.offsetParent !== null && /direitos de uso|termos|usage rights|terms of service|política de uso/i.test(el.innerText || ''));
  async function esperarTermo() {
    if (!termoAberto()) return;
    status('✋ O Google pediu sua confirmação (“Direitos de uso desta imagem”). Clique em <b>Concordo</b>: eu continuo sozinho.', true);
    await esperar(() => !termoAberto(), 15 * 60000, 1000);
    statusFixo = false;
    await dormir(1500);
  }

  async function anexarFoto(editor) {
    if (chips().length) return 'já anexada';
    const orig = anexarFotoTentar;
    const r = await orig(editor);
    if (r) return r;
    if (termoAberto() || chips().length) {
      await esperarTermo();
      if (await esperar(() => chips().length > 0, 20000)) return 'anexada (depois da confirmação)';
    }
    return '';
  }

  async function anexarFotoTentar(editor) {
    const arquivo = await arquivoDaFoto();
    if (!arquivo) return '';
    const antes = chips().length;
    const entrou = () => chips().length > antes;

    // 1) colar a imagem na caixa do prompt (como Ctrl+V)
    try {
      editor.focus();
      const dt = new DataTransfer();
      dt.items.add(arquivo);
      editor.dispatchEvent(new ClipboardEvent('paste', { bubbles: true, cancelable: true, clipboardData: dt }));
    } catch (_) { /* tenta o próximo */ }
    if (await esperar(() => entrou() || termoAberto(), 4000)) {
      await esperarTermo();
      if (await esperar(entrou, 15000)) return 'colada';
    }

    // 2) arrastar e soltar
    try {
      const dt = new DataTransfer();
      dt.items.add(arquivo);
      for (const tipo of ['dragenter', 'dragover', 'drop']) editor.dispatchEvent(new DragEvent(tipo, { bubbles: true, cancelable: true, dataTransfer: dt }));
    } catch (_) { /* tenta o próximo */ }
    if (await esperar(entrou, 4000)) return 'solta';

    // 3) botão + → aba de envio → arquivo
    const mais = Array.from(document.querySelectorAll('button.add-menu-trigger')).find(visivel);
    if (mais) {
      mais.click();
      await dormir(800);
      const aba = Array.from(document.querySelectorAll('[role="tab"]')).find((t) => temIcone(t, 'drive_folder_upload') || temIcone(t, 'upload'));
      if (aba) { aba.click(); await dormir(600); }
      const input = await esperar(() => Array.from(document.querySelectorAll('input[type="file"]')).find((i) => !/audio|video/i.test(i.accept || '')), 3000);
      if (input) {
        const dt = new DataTransfer();
        dt.items.add(arquivo);
        input.files = dt.files;
        input.dispatchEvent(new Event('input', { bubbles: true }));
        input.dispatchEvent(new Event('change', { bubbles: true }));
        const adicionar = await esperar(() => entrou() || Array.from(document.querySelectorAll('button.detail-add-to-prompt-btn')).find(visivel), 25000);
        if (adicionar && adicionar !== true) adicionar.click();
        if (await esperar(entrou, 8000)) { fecharMenus(); return 'enviada'; }
      }
      fecharMenus();
    }

    // 4) último recurso: deixa a foto no Ctrl+V e espera a pessoa colar
    try {
      await navigator.clipboard.write([new ClipboardItem({ [arquivo.type]: arquivo })]);
    } catch (_) { /* o botão "Copiar foto" do painel faz isso com um clique */ }
    status('🖼️ <b>Falta só a foto:</b> clique na caixa de texto do Flow e aperte <b>Ctrl+V</b> (se não colar, use "📋 Copiar foto" aqui e depois Ctrl+V). Eu continuo sozinho assim que ela aparecer.', true);
    if (await esperar(entrou, 120000, 500)) return 'colada por você';
    return '';
  }

  async function escreverPrompt(editor, texto) {
    const alvo = texto.slice(0, 50).replace(/\s+/g, ' ').trim();
    const confere = () => textoEditor(editor).replace(/\s+/g, ' ').includes(alvo);
    if (editor.tagName === 'TEXTAREA') {
      const setter = Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value')?.set;
      editor.focus();
      setter ? setter.call(editor, texto) : (editor.value = texto);
      editor.dispatchEvent(new Event('input', { bubbles: true }));
      return confere();
    }
    const selecionarTudo = () => {
      editor.focus();
      const sel = window.getSelection();
      const range = document.createRange();
      range.selectNodeContents(editor);
      sel.removeAllRanges();
      sel.addRange(range);
    };
    selecionarTudo();
    try { document.execCommand('insertText', false, texto); } catch (_) { /* próximo método */ }
    await dormir(350);
    if (confere()) return true;
    try {
      selecionarTudo();
      const dt = new DataTransfer();
      dt.setData('text/plain', texto);
      editor.dispatchEvent(new ClipboardEvent('paste', { bubbles: true, cancelable: true, clipboardData: dt }));
    } catch (_) { /* próximo método */ }
    await dormir(450);
    if (confere()) return true;
    try {
      selecionarTudo();
      editor.dispatchEvent(new InputEvent('beforeinput', { bubbles: true, cancelable: true, inputType: 'insertText', data: texto }));
    } catch (_) { /* sem mais métodos */ }
    await dormir(350);
    return confere();
  }

  function contarErrosNaTela() {
    return ((document.body?.innerText || '').match(ERRO_FLOW) || []).length;
  }

  // Retrato da tela antes de gerar, para saber se o Flow reagiu ao clique.
  function fotografiaDaGeracao() {
    const corpo = document.body?.innerText || '';
    return {
      trecho: String(TAREFA?.prompt || '').slice(0, 40).replace(/\s+/g, ' ').trim(),
      midias: document.querySelectorAll('video, [role="progressbar"], mat-progress-spinner, mat-spinner').length,
      fila: FILA_DO_FLOW.test(corpo),
      porcentos: (corpo.match(/\d{1,3}\s?%/g) || []).length,
    };
  }
  function geracaoComecou(base) {
    // Sinais FORTES: o Flow mostrou o botão "parar" ou a caixa do prompt esvaziou.
    // (Contar mídias da grade enganava: a própria foto enviada aparece como mídia nova.)
    if (gerandoAgora()) return true;
    const ed = acharEditor();
    const textoAtual = ed ? textoEditor(ed).replace(/\s+/g, ' ') : '';
    if (base.trecho && ed && !textoAtual.includes(base.trecho)) return true; // a caixa esvaziou
    if (document.querySelectorAll('video, [role="progressbar"], mat-progress-spinner, mat-spinner').length > base.midias) return true;
    const corpo = document.body?.innerText || '';
    if (!base.fila && FILA_DO_FLOW.test(corpo)) return true;
    if ((corpo.match(/\d{1,3}\s?%/g) || []).length > base.porcentos) return true;
    const b = acharBotaoGerar();
    return !!b && (b.disabled || b.getAttribute('aria-disabled') === 'true') && (!ed || !textoAtual);
  }

  // Modo AGENTE do Flow (chip "Agente" na caixa de texto): com ele LIGADO o prompt vai
  // para um chat, o vídeo entra na fila do agente e aparece só como PRÉVIA no chat
  // (foi o erro da sua print). Com ele DESLIGADO o Flow gera direto na grade e o
  // vídeo pode ser baixado. Referência: AutoFlowCut electron/flow-agent-toggle.js.
  async function desligarModoAgente() {
    const chip = () => Array.from(document.querySelectorAll('button.agent-mode-chip[aria-pressed]')).find(foraDoHud);
    const c = chip();
    if (!c) return 'sem modo agente';
    if (c.getAttribute('aria-pressed') !== 'true') return 'agente já desligado';
    const ok = await clicarConfirmando(chip, () => chip()?.getAttribute('aria-pressed') === 'false', 3500);
    await dormir(800);
    return ok ? 'agente desligado ✓' : 'não consegui desligar o agente ✗';
  }

  const FILA_DO_FLOW = /(waiting in the queue|high demand|na fila|alta demanda|aguardando na fila|scheduled)/i;
  const tentativasVideo = new WeakMap();

  // ---------- achar o resultado pronto na grade ----------
  // No Flow real o resultado aparece como MINIATURA (img com data-media-id e ícone
  // de play); o <video> só nasce quando o mouse passa por cima. Antes a extensão
  // procurava só <video> e ficava esperando para sempre.
  const ICONES_VIDEO = ['play_circle', 'play_arrow', 'videocam', 'movie', 'play_circle_filled'];
  // Geração em andamento: o Flow mostra um botão "parar" (flow-stop-icon-button).
  // Referência: ffroliva/gflow-cli (spike_agent_only_video_ready.py).
  const gerandoAgora = () => document.querySelectorAll('flow-stop-icon-button').length > 0;
  function midiasDaGrade() {
    const mapa = new Map();
    document.querySelectorAll('[data-media-id]').forEach((el) => {
      if (!foraDoHud(el) || el.closest('button.chip-container, flow-ingredient-bar')) return;
      const id = el.getAttribute('data-media-id');
      if (id && !mapa.has(id)) mapa.set(id, el);
    });
    // Flow novo (2026): o cartão de VÍDEO não tem data-media-id; identifica pela miniatura.
    document.querySelectorAll('flow-video-tile').forEach((el) => {
      if (!foraDoHud(el) || el.closest('[class*="agent-panel"]')) return;
      const img = el.querySelector('img.thumbnail, img');
      const chave = img?.getAttribute('src') ? 'tile:' + img.getAttribute('src').slice(-60) : '';
      if (chave && !mapa.has(chave)) mapa.set(chave, el);
    });
    return mapa;
  }
  function cartaoDaMidia(el) {
    return el.closest('flow-video-tile, flow-image-tile, [role="gridcell"], [role="listitem"], li, [class*="tile"], [class*="card"]') || el.parentElement || el;
  }
  function cartaoPronto(cartao) {
    const texto = cartao.innerText || '';
    if (/\b\d{1,3}\s?%/.test(texto) || cartao.querySelector('[role="progressbar"], mat-progress-spinner, mat-spinner')) return false;
    if (FILA_DO_FLOW.test(texto) || /(falh|fail|erro|error)/i.test(texto)) return false;
    // flow-video-tile = cartão de vídeo do Flow novo; nos outros, procura vídeo/ícone de play
    return cartao.tagName === 'FLOW-VIDEO-TILE' || !!cartao.querySelector('video') || ICONES_VIDEO.some((i) => temIcone(cartao, i));
  }

  async function esperarVideoNovo(base, errosAntes, idx, total) {
    const inicio = Date.now();
    let limite = TEMPO_MAX_GERACAO_MS;
    while (Date.now() - inicio < limite) {
      const seg = Math.round((Date.now() - inicio) / 1000);
      // Aviso antirrobô do Google ("atividade incomum"): PARA tudo e chama a pessoa.
      // Nunca clicamos em "Tentar de novo" sozinhos — insistir pode prejudicar a conta.
      if (/atividade incomum|unusual activity/i.test(document.body?.innerText || '')) {
        status('🛑 <b>O Flow avisou "atividade incomum"</b> e parou a geração. Parei o piloto automático para não prejudicar sua conta. Espere alguns minutos, gere esta cena você mesmo pelo Flow e use "Pegar vídeo pronto".', true);
        notificar('Flow pediu uma pausa', 'O Google detectou atividade incomum. O piloto automático parou.');
        throw new Error('o Flow avisou "atividade incomum" (proteção do Google). Piloto parado para proteger a conta');
      }
      const naFila = FILA_DO_FLOW.test(document.body?.innerText || '');
      if (naFila) limite = Math.max(limite, 25 * 60 * 1000); // fila do Google: espera até 25 min
      status(naFila
        ? `⏳ O Google pôs a cena <b>${idx + 1} de ${total}</b> na <b>fila</b> (muita demanda). Estou esperando sozinho… ${Math.floor(seg / 60)}min ${seg % 60}s. Não precisa clicar em nada.`
        : `🎬 O Veo está gerando a cena <b>${idx + 1} de ${total}</b>… ${Math.floor(seg / 60)}min ${seg % 60}s (normal: 1 a 3 min). Pode usar outras abas.`);

      // 1) miniatura nova na grade (jeito do Flow real)
      for (const [id, el] of midiasDaGrade()) {
        if (base.ids.has(id)) continue;
        const cartao = cartaoDaMidia(el);
        if (cartaoPronto(cartao) && !gerandoAgora()) return { cartao, video: cartao.querySelector('video'), mediaId: id };
      }
      // 2) <video> novo com duração de verdade (outras telas do Flow)
      for (const v of videosDaPagina()) {
        if (base.videos.has(v) || !fonteVideo(v) || base.fontes.has(fonteVideo(v))) continue;
        const n = (tentativasVideo.get(v) || 0) + 1;
        tentativasVideo.set(v, n);
        if (n > 4) continue;
        try { if (v.readyState === 0) { v.preload = 'metadata'; v.load(); } } catch (_) { /* ok */ }
        if (await esperar(() => v.readyState >= 1 && Number.isFinite(v.duration) && v.duration >= 3, 8000, 400)) {
          return { cartao: cartaoDaMidia(v), video: v, mediaId: '' };
        }
      }
      if (contarErrosNaTela() > errosAntes) return 'erro';
      await dormir(2500);
    }
    return null;
  }

  function paraBase64(bytes) {
    let bin = '';
    for (let i = 0; i < bytes.length; i += 0x8000) bin += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000));
    return btoa(bin);
  }

  async function cenaFoiCapturada(idx, timeoutMs) {
    const fim = Date.now() + timeoutMs;
    while (Date.now() < fim) {
      const r = await api('/api/flow/tarefa_ativa');
      if (r.data?.sessao?.scenes?.[idx]?.state === 'capturado') return true;
      await dormir(3000);
    }
    return false;
  }

  const acharGatilhoDownload = () => {
    const bs = Array.from(document.querySelectorAll('button')).filter((b) => visivel(b) && foraDoHud(b) && !b.hasAttribute('flowhotbarbutton'));
    return bs.find((b) => temIcone(b, 'download') && b.closest('[cta-buttons-content-marker], .cta-buttons'))
      || bs.find((b) => temIcone(b, 'download'))
      || bs.find((b) => /baixar|download/i.test(b.getAttribute('aria-label') || ''));
  };
  // Itens de menu: resolução (720p…) ou "Baixar/Download".
  const itensResolucao = () => {
    const l = Array.from(document.querySelectorAll('[role="menuitem"]')).filter(visivel).filter((m) => /^\s*(\d{3,4})\s*p\b|^\s*4\s*k\b|original/i.test(m.textContent || ''));
    return l.length ? l : null;
  };
  const itemBaixar = () => Array.from(document.querySelectorAll('[role="menuitem"]')).filter(visivel)
    .find((m) => temIcone(m, 'download') || /baixar|download/i.test(m.textContent || ''));
  async function escolherResolucao() {
    const itens = itensResolucao() || [];
    const livre = (m) => !(m.disabled || m.getAttribute('aria-disabled') === 'true' || m.classList.contains('mat-mdc-menu-item-disabled'));
    const escolha = itens.find((m) => /720\s*p|original/i.test(m.textContent) && livre(m)) || itens.find(livre);
    if (escolha) await clicarConfirmando(escolha, () => !escolha.isConnected || !visivel(escolha), 2500, ['normal', 'real']);
    return !!escolha;
  }

  // Menu ⋮ da própria miniatura → Baixar (é onde o botão fica no Flow atual — veio no diagnóstico).
  async function baixarPeloMenu(resultado) {
    const cartao = () => (resultado.mediaId && cartaoDaMidia(midiasDaGrade().get(resultado.mediaId) || resultado.cartao)) || resultado.cartao;
    const c = cartao();
    if (!c) return false;
    // passar o mouse revela os botões da miniatura
    ['pointerover', 'pointerenter', 'mouseover', 'mouseenter'].forEach((t) => c.dispatchEvent(new MouseEvent(t, { bubbles: true })));
    await dormir(500);
    const mais = () => Array.from(cartao().querySelectorAll('button')).find((b) => temIcone(b, 'more_vert') || temIcone(b, 'more_horiz') || /^(mais opções|more options)$/i.test(b.getAttribute('aria-label') || ''));
    if (!mais()) return false;
    if (!(await clicarConfirmando(mais, () => !!itemBaixar() || !!itensResolucao(), 3000))) { fecharMenus(); return false; }
    if (!itensResolucao()) {
      const ib = itemBaixar();
      if (!ib) { fecharMenus(); return false; }
      await clicarConfirmando(ib, () => !!itensResolucao() || !ib.isConnected, 3000, ['normal', 'real']);
    }
    const ok = itensResolucao() ? await escolherResolucao() : true; // sem submenu: já baixou
    await dormir(4000);
    fecharMenus();
    return ok;
  }

  // Abre o vídeo no editor do Flow e usa o botão "Baixar" de verdade (qualidade original 720p).
  // Referência: AutoFlowCut flow-video-download.js (cta-buttons → ícone download → menu de resolução).
  async function baixarPeloEditorDoFlow(resultado) {
    const voltarPara = location.pathname;
    const alvo = () => (resultado.mediaId && midiasDaGrade().get(resultado.mediaId)) || resultado.cartao;
    const abriu = await clicarConfirmando(alvo, () => !!acharGatilhoDownload(), 6000);
    // O editor tem um player com o vídeo inteiro: guarda o endereço como plano B.
    const player = videosDaPagina().find((v) => fonteVideo(v) && !fonteVideo(v).startsWith('blob:'));
    if (player) resultado.srcEditor = fonteVideo(player);
    if (!abriu) {
      if (location.pathname !== voltarPara) history.back();
      return false;
    }
    await clicarConfirmando(acharGatilhoDownload, () => !!itensResolucao() || !!itemBaixar(), 3000);
    if (!itensResolucao() && itemBaixar()) await clicarConfirmando(itemBaixar, () => !!itensResolucao(), 3000, ['normal', 'real']);
    const escolheu = itensResolucao() ? await escolherResolucao() : false;
    await dormir(5000); // o arquivo começa a baixar; a Central importa da pasta Downloads
    if (location.pathname !== voltarPara) history.back();
    return escolheu;
  }

  // Pega o vídeo pronto e entrega à Central, tentando do jeito mais garantido ao plano B.
  async function entregarVideo(resultado, idx) {
    const sessao = TAREFA?.sessao;
    const video = resultado.video;
    const tentativas = [];

    // 1) pelo ID do vídeo: media.getMediaUrlRedirect?name=<id> devolve o MP4 original
    //    (rota que o próprio Flow usa; ref.: ffroliva/gflow-cli routes.py). Sem clicar em nada.
    if (/^[0-9a-f-]{20,}$/i.test(resultado.mediaId || '')) {
      status('📥 Baixando o vídeo original direto do Flow…');
      const r = await mensagem({ type: 'FAB_ENVIAR_VIDEO_MEDIA', media_id: resultado.mediaId, origem: location.origin, session_id: sessao.session_id, scene_idx: idx });
      if (r?.ok) return { ok: true, como: 'arquivo original do Flow' };
      tentativas.push('id do vídeo: ' + (r?.erro || r?.data?.erro || 'falhou'));
    }
    // 1b) Flow novo: o <video> só nasce ao passar o mouse na miniatura. Passa o mouse,
    //     pega o endereço (flow.google.com/asb/…) e a extensão baixa em segundo plano.
    if (resultado.cartao && resultado.cartao.tagName === 'FLOW-VIDEO-TILE') {
      status('📥 Pegando o vídeo da miniatura…');
      const c = resultado.cartao;
      ['pointerover', 'pointerenter', 'mouseover', 'mouseenter', 'mousemove'].forEach((t) => c.dispatchEvent(new MouseEvent(t, { bubbles: true })));
      let v = await esperar(() => { const x = c.querySelector('video') || document.querySelector('flow-video-tile video'); return x && fonteVideo(x) && !fonteVideo(x).startsWith('blob:') ? x : null; }, 6000, 300);
      if (!v) {
        const r = c.getBoundingClientRect();
        await mensagem({ type: 'FAB_PASSAR_MOUSE', x: Math.round(r.left + r.width / 2), y: Math.round(r.top + r.height / 2) });
        v = await esperar(() => { const x = c.querySelector('video') || document.querySelector('flow-video-tile video'); return x && fonteVideo(x) && !fonteVideo(x).startsWith('blob:') ? x : null; }, 6000, 300);
      }
      if (v) {
        const r = await mensagem({ type: 'FAB_ENVIAR_VIDEO_URL', url: fonteVideo(v), session_id: sessao.session_id, scene_idx: idx });
        if (r?.ok) return { ok: true, como: 'vídeo da miniatura (Flow novo)' };
        tentativas.push('miniatura: ' + (r?.erro || r?.data?.erro || 'falhou'));
      } else tentativas.push('miniatura: o vídeo não carregou ao passar o mouse');
    }
    // 2) menu ⋮ (mais opções) da miniatura → Baixar → 720p
    status('📥 Abrindo o menu ⋮ do vídeo e clicando em <b>Baixar</b>…');
    if (await baixarPeloMenu(resultado)) {
      status('📥 Baixado. Esperando a Central importar…');
      if (await cenaFoiCapturada(idx, 120000)) return { ok: true, como: 'menu Baixar do Flow' };
      tentativas.push('menu: baixou, mas a Central não importou em 2 min');
    } else tentativas.push('menu ⋮: opção Baixar não apareceu');

    // 3) botão Baixar do editor do Flow (qualidade original) → pasta Downloads → Central importa
    status('📥 Abrindo o vídeo no Flow e clicando em <b>Baixar 720p</b>…');
    if (await baixarPeloEditorDoFlow(resultado)) {
      status('📥 Baixado. Esperando a Central importar…');
      if (await cenaFoiCapturada(idx, 120000)) return { ok: true, como: 'Baixar do Flow' };
      tentativas.push('editor: baixou, mas a Central não importou em 2 min');
    } else tentativas.push('editor: botão Baixar não apareceu');

    // 2) a extensão baixa pelo endereço do vídeo (sem o bloqueio da página)
    const src = resultado.srcEditor || (video ? fonteVideo(video) : '');
    if (src && !src.startsWith('blob:')) {
      const r = await mensagem({ type: 'FAB_ENVIAR_VIDEO_URL', url: src, session_id: sessao.session_id, scene_idx: idx });
      if (r?.ok) return { ok: true, como: 'download pela extensão' };
      tentativas.push('extensão: ' + (r?.erro || r?.data?.erro || 'falhou'));
      const d = await mensagem({ type: 'FAB_DOWNLOAD', url: src, nome: `fabrica_cena${idx + 1}_${Date.now()}.mp4` });
      if (d?.ok && await cenaFoiCapturada(idx, 90000)) return { ok: true, como: 'Downloads' };
      tentativas.push('Downloads: ' + (d?.erro || 'sem importação'));
    } else tentativas.push('sem endereço de vídeo na miniatura');
    diagnosticar('falha ao pegar vídeo', video || resultado.cartao, tentativas);
    return { ok: false, erro: tentativas.join(' · ') };
  }

  // Botão "Pegar vídeo pronto": usa o resultado mais recente da grade para a cena atual.
  async function pegarVideoPronto() {
    const s = TAREFA?.sessao;
    if (!s || executando) return;
    const idx = Number(s.current_scene || 0);
    const primeiro = [...midiasDaGrade().entries()].map(([id, el]) => ({ mediaId: id, cartao: cartaoDaMidia(el) }))
      .find((r) => cartaoPronto(r.cartao));
    const vid = videosDaPagina()[0];
    const v = primeiro || (vid ? { cartao: cartaoDaMidia(vid), video: vid, mediaId: '' } : null);
    if (!v) { status('⚠️ Não achei nenhum vídeo pronto na grade do Flow.', true); return; }
    v.video = v.video || v.cartao.querySelector('video');
    executando = true;
    try {
      const envio = await entregarVideo(v, idx);
      status(envio.ok ? `✅ Cena ${idx + 1} entregue (${envio.como}). Sigo para a próxima sozinho.` : `⚠️ ${escapeHtml(envio.erro)}`, !envio.ok);
    } finally { executando = false; setTimeout(sincronizar, 1500); }
  }

  // Manda à Central um retrato técnico da tela (sem textos seus) quando algo falha,
  // para dar para ajustar a extensão sem precisar de print.
  function diagnosticar(motivo, video, extra = []) {
    try {
      const host = (u) => { try { const x = new URL(u, location.href); return x.protocol === 'blob:' ? 'blob' : x.host + x.pathname.slice(0, 24); } catch (_) { return '?'; } };
      api('/api/flow/diagnostico', 'POST', {
        motivo,
        url: location.pathname.replace(/[0-9a-f-]{20,}/gi, '<id>'),
        agente: document.querySelector('button.agent-mode-chip')?.getAttribute('aria-pressed') ?? 'ausente',
        videos: videosDaPagina().slice(0, 8).map((v) => ({ src: host(fonteVideo(v)), dur: Math.round(v.duration || 0), h: v.videoHeight || 0, chat: !!v.closest('[class*="chat"], [class*="agent"], [class*="message"]') })),
        botoes_video: video ? Array.from((video.closest('[class*="tile"], [class*="card"], li, article') || video.parentElement || document.body).querySelectorAll('button')).slice(0, 10).map((b) => ligaduras(b).join('+') || (b.getAttribute('aria-label') || '').slice(0, 20)) : [],
        cta_download: !!document.querySelector('.cta-buttons button[aria-haspopup="menu"]'),
        extra,
      });
    } catch (_) { /* diagnóstico é opcional */ }
  }

  // ---------- uma cena do começo ao fim ----------
  async function gerarCena(origem = 'auto') {
    if (executando) return;
    const s = TAREFA?.sessao;
    if (!TAREFA?.tem_tarefa || !TAREFA.prompt || !s) {
      status('⚠️ Nenhuma fila ativa. Na Central, clique em <b>Gerar no Google Flow 🤖</b>.', true);
      return;
    }
    if (!pegarTrava()) {
      status('ℹ️ Outra aba do Flow já está gerando esta fila. Deixe só uma aba do Flow aberta.', true);
      return;
    }
    executando = true;
    const idx = Number(s.current_scene || 0);
    const total = Number(TAREFA.total_cenas || s.scene_count || 1);
    const batida = setInterval(pegarTrava, 5000);
    try {
      if (!(await garantirProjeto())) {
        status('⚠️ Não achei a caixa de texto do Flow. Confira se você está <b>logado</b> em flow.google.com e clique em <b>+ Novo projeto</b>. Eu tento de novo em instantes.', true);
        return;
      }
      status('🤖 Desligando o modo agente do Flow (para gerar direto na grade)…');
      registrarPasso(await desligarModoAgente());
      status('⚙️ Ajustando: vídeo · ingredientes · 9:16 · 1 resultado · 8s…');
      const ajustes = await configurarVideo();
      registrarPasso(`Ajustes: ${ajustes}`);

      let editor = await esperar(acharEditor, 8000);
      if (!editor) throw new Error('a caixa de texto do Flow sumiu depois dos ajustes');
      status('🖼️ Anexando a foto do produto…');
      const foto = await anexarFoto(editor);
      if (!foto) throw new Error('não consegui anexar a foto do produto. Cole a foto com Ctrl+V na caixa do Flow e clique em "Gerar esta cena"');
      registrarPasso(`Foto: ${foto}`);
      await esperar(() => chips().every((c) => c.getAttribute('aria-busy') !== 'true'), 60000, 500);

      editor = acharEditor() || editor;
      status('✍️ Colando o prompt da cena…');
      if (!(await escreverPrompt(editor, TAREFA.prompt))) {
        throw new Error('o Flow não aceitou o texto do prompt. Use "Copiar prompt" na Central e cole com Ctrl+V');
      }
      registrarPasso('Prompt colado');

      const botao = await esperar(() => { const b = acharBotaoGerar(); return b && !b.disabled && b.getAttribute('aria-disabled') !== 'true' ? b : null; }, 15000);
      if (!botao) throw new Error('o botão de gerar (seta →) não ficou disponível. Confira se há créditos no Flow');

      const baseGrade = { ids: new Set(midiasDaGrade().keys()), videos: new Set(videosDaPagina()), fontes: new Set(videosDaPagina().map(fonteVideo).filter(Boolean)) };
      const errosAntes = contarErrosNaTela();
      marcarCenaDisparada(s, idx);
      // Só conta como enviado quando o Flow REAGE (caixa esvazia, aparece cartão novo,
      // fila ou porcentagem). Antes o clique era ignorado e ninguém percebia.
      const base = fotografiaDaGeracao();
      // Flow novo ignora clique sintético no "→": começa pelo clique real (debugger), igual a um mouse.
      // Pausa curta: logo depois de colar, o Flow ainda está processando o texto/foto e
      // engole o primeiro clique. Se falhar, repete o clique real mais duas vezes.
      await dormir(2500);
      let como = await clicarConfirmando(() => acharBotaoGerar() || botao, () => geracaoComecou(base), 6000, ['real', 'normal', 'real', 'mouse', 'real']);
      if (!como) {
        // Envio pelo teclado (Enter na caixa do prompt) antes de pedir ajuda.
        const ed = acharEditor();
        if (ed) {
          ed.focus();
          ed.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true }));
          if (await esperar(() => geracaoComecou(base), 3000)) como = 'Enter';
        }
      }
      if (!como) {
        status('👆 <b>O Flow não aceitou meu clique.</b> Clique você na <b>setinha →</b> do Flow: eu percebo e continuo sozinho (baixo o vídeo e faço a próxima cena).', true);
        notificar('Clique na setinha do Flow', 'O Flow não aceitou o clique automático. Clique na setinha; o resto continua sozinho.');
        diagnosticar('clique no gerar ignorado', null, [`botão: ${acharBotaoGerar() ? 'achado' : 'não achado'}`]);
        // Enquanto espera o clique da pessoa, tenta o clique real de novo a cada 30 s.
        let comecou = false;
        for (let t = 0; t < 20 && !comecou; t++) {
          comecou = await esperar(() => geracaoComecou(base), 30000, 1000);
          if (!comecou && acharBotaoGerar()) { await cliqueReal(acharBotaoGerar()); comecou = await esperar(() => geracaoComecou(base), 6000, 500); }
        }
        if (!comecou) throw new Error('a geração não começou (nem pelo clique automático nem pelo seu)');
        como = 'nova tentativa ou clique seu';
        statusFixo = false;
      }
      await evento('geracao_iniciada', { scene_idx: idx, detalhe: `Gerado pelo piloto automático (${origem}, clique: ${como}).` });
      registrarPasso(`Cena ${idx + 1} enviada ao Veo (clique: ${como})`);

      const video = await esperarVideoNovo(baseGrade, errosAntes, idx, total);
      if (video === 'erro') throw new Error('o Flow recusou ou falhou ao gerar esta cena (veja a mensagem na tela do Flow). Ajuste o prompt e tente de novo');
      if (!video) {
        diagnosticar('vídeo não apareceu', null);
        throw new Error('o vídeo não apareceu a tempo. Se ele estiver pronto na tela, clique em Download que a Central importa e a próxima cena começa sozinha');
      }

      status('📥 Vídeo pronto! Baixando e entregando à Central…');
      const envio = await entregarVideo(video, idx);
      if (!envio.ok) {
        throw new Error(`não consegui baixar o vídeo sozinho (${envio.erro}). Clique em Download no vídeo: a Central importa e a próxima cena começa sozinha`);
      }
      registrarPasso(`Cena ${idx + 1} entregue à Central ✔ (${envio.como})`);
      status(`✅ Cena ${idx + 1} de ${total} entregue. ${idx + 1 < total ? 'Já vou começar a próxima…' : 'Todas prontas: a Central está montando o vídeo final.'}`);
      notificar(`Cena ${idx + 1} de ${total} pronta`, idx + 1 < total ? 'Começando a próxima cena sozinho.' : 'A Central está montando o vídeo final.');
    } catch (erro) {
      const msg = String(erro?.message || erro);
      registrarPasso(`Erro: ${msg}`);
      status(`⚠️ ${escapeHtml(msg)}.`, true);
      notificar(`Cena ${idx + 1}: precisa de você`, msg.slice(0, 180));
      await evento('erro_cena', { scene_idx: idx, detalhe: msg.slice(0, 280) });
    } finally {
      clearInterval(batida);
      soltarTrava();
      executando = false;
      setTimeout(sincronizar, 1500);
    }
  }

  // ---------- trava entre abas e controle do automático ----------
  function pegarTrava() {
    try {
      const atual = JSON.parse(localStorage.getItem('fab_trava') || 'null');
      if (atual && atual.id !== ID_ABA && Date.now() - atual.ts < 20000) return false;
      localStorage.setItem('fab_trava', JSON.stringify({ id: ID_ABA, ts: Date.now() }));
      return true;
    } catch (_) { return true; }
  }
  function soltarTrava() {
    try {
      const atual = JSON.parse(localStorage.getItem('fab_trava') || 'null');
      if (atual?.id === ID_ABA) localStorage.removeItem('fab_trava');
    } catch (_) { /* sem trava */ }
  }
  const tentativasDaCena = (s, idx) => (s.events || []).filter((e) => e.tipo === 'retry_cena' && Number(e.scene_idx) === idx).length;
  const chaveDisparo = (s, idx) => `fab_disparo_${s.session_id}_${idx}_${tentativasDaCena(s, idx)}`;
  function marcarCenaDisparada(s, idx) { try { localStorage.setItem(chaveDisparo(s, idx), String(Date.now())); } catch (_) { /* ok */ } }
  function cenaJaDisparada(s, idx) { try { return !!localStorage.getItem(chaveDisparo(s, idx)); } catch (_) { return false; } }
  // Pausa guardada no chrome.storage: vale para todas as abas e pode ser trocada pelo popup.
  let PAUSADO = false;
  try {
    chrome.storage.local.get('fab_auto_pausado', (v) => { PAUSADO = !!v?.fab_auto_pausado; atualizarBotaoPausa(); });
    chrome.storage.onChanged.addListener((mud) => { if (mud.fab_auto_pausado) { PAUSADO = !!mud.fab_auto_pausado.newValue; atualizarBotaoPausa(); assinaturaHud = ''; sincronizar(); } });
  } catch (_) { /* extensão recarregada */ }
  const pausado = () => PAUSADO;
  const definirPausa = (v) => { PAUSADO = v; try { chrome.storage.local.set({ fab_auto_pausado: v }); } catch (_) { /* ok */ } };
  const notificar = (titulo, texto) => { mensagem({ type: 'FAB_NOTIFICAR', titulo, texto }); };

  // Comandos vindos do popup / menu do botão direito / atalho de teclado.
  try {
    chrome.runtime.onMessage.addListener((msg) => {
      if (msg?.type === 'FAB_GERAR_AGORA') gerarCena('popup');
    });
  } catch (_) { /* ok */ }

  function deveRodarSozinho(t) {
    const s = t?.sessao;
    if (!t?.tem_tarefa || !s || !s.auto || s.status !== 'ativa' || pausado() || executando) return false;
    const idx = Number(s.current_scene || 0);
    const cena = (s.scenes || [])[idx];
    return !!cena && ['preparando', 'pendente'].includes(cena.state) && !cenaJaDisparada(s, idx);
  }

  // ---------- painel flutuante (HUD) ----------
  const passos = [];
  function registrarPasso(txt) {
    passos.push(`${new Date().toLocaleTimeString().slice(0, 5)} ${txt}`);
    while (passos.length > 6) passos.shift();
    const el = document.getElementById('fab-passos');
    if (el) el.innerHTML = passos.map((p) => `<div>${escapeHtml(p)}</div>`).join('');
  }
  let statusFixo = false;
  function status(html, fixo = false) {
    statusFixo = fixo;
    const el = document.getElementById('fab-status');
    if (el) el.innerHTML = html;
  }

  function montarHud() {
    if (document.getElementById('fab-hud') || !document.body) return;
    const hud = document.createElement('div');
    hud.id = 'fab-hud';
    hud.style.cssText = 'position:fixed;top:16px;right:16px;z-index:2147483646;width:340px;max-width:92vw;background:rgba(14,17,24,.97);color:#F3F5F8;border:2px solid #FF4D2D;border-radius:14px;padding:12px 14px;font:12.5px/1.4 system-ui,-apple-system,Segoe UI,Roboto,sans-serif;box-shadow:0 18px 44px rgba(0,0,0,.6);display:flex;flex-direction:column;gap:8px';
    hud.innerHTML = `
      <div id="fab-topo" style="display:flex;justify-content:space-between;align-items:center;cursor:move;gap:8px">
        <b style="color:#FF4D2D">⚡ Fábrica · Piloto do Flow</b>
        <span><button id="fab-min" title="Minimizar" style="background:none;border:0;color:#94A3B8;cursor:pointer;font-size:14px">─</button></span>
      </div>
      <div id="fab-corpo" style="display:flex;flex-direction:column;gap:8px">
        <div id="fab-produto" style="display:flex;gap:8px;align-items:center"></div>
        <div id="fab-cenas" style="display:flex;gap:4px;flex-wrap:wrap"></div>
        <div id="fab-status" style="background:rgba(0,0,0,.35);border-radius:8px;padding:8px;color:#E2E8F0">Conectando à Central…</div>
        <div style="display:flex;gap:6px;flex-wrap:wrap">
          <button id="fab-gerar" style="flex:1;background:#FF4D2D;color:#fff;border:0;border-radius:8px;padding:8px;font-weight:800;cursor:pointer">▶ Gerar esta cena</button>
          <button id="fab-pausa" style="background:#1E293B;color:#F8FAFC;border:1px solid #475569;border-radius:8px;padding:8px;cursor:pointer"></button>
        </div>
        <div style="display:flex;gap:6px">
          <button id="fab-pegar" title="Usa o vídeo pronto mais recente da grade para a cena atual" style="flex:1;background:#065F46;color:#F8FAFC;border:1px solid #10B981;border-radius:8px;padding:6px;cursor:pointer;font-size:11.5px">📥 Pegar vídeo pronto</button>
          <button id="fab-foto" style="flex:1;background:#1E293B;color:#F8FAFC;border:1px solid #475569;border-radius:8px;padding:6px;cursor:pointer;font-size:11.5px">📋 Copiar foto</button>
          <button id="fab-prompt" style="flex:1;background:#1E293B;color:#F8FAFC;border:1px solid #475569;border-radius:8px;padding:6px;cursor:pointer;font-size:11.5px">📋 Copiar prompt</button>
        </div>
        <div id="fab-passos" style="font-size:10.5px;color:#94A3B8;max-height:92px;overflow:auto"></div>
      </div>`;
    document.body.appendChild(hud);

    const corpo = hud.querySelector('#fab-corpo');
    const aplicarMin = () => { const min = localStorage.getItem('fab_hud_min') === '1'; corpo.style.display = min ? 'none' : 'flex'; hud.querySelector('#fab-min').textContent = min ? '▢' : '─'; };
    hud.querySelector('#fab-min').onclick = () => { localStorage.setItem('fab_hud_min', localStorage.getItem('fab_hud_min') === '1' ? '0' : '1'); aplicarMin(); };
    aplicarMin();

    let confirmarDeNovoAte = 0;
    hud.querySelector('#fab-gerar').onclick = async () => {
      const s = TAREFA?.sessao;
      if (executando) {
        status('⏳ Já estou gerando esta cena. Espere: quando o vídeo ficar pronto eu baixo e sigo para a próxima.', true);
        return;
      }
      const estadoAtual = s?.scenes?.[Number(s.current_scene || 0)]?.state;
      if (estadoAtual === 'gerando' && Date.now() > confirmarDeNovoAte) {
        // Gerar de novo enquanto o Flow ainda gera = gastar créditos em dobro.
        confirmarDeNovoAte = Date.now() + 8000;
        status('⚠️ Esta cena já foi enviada ao Flow. Se o vídeo já apareceu, use <b>📥 Pegar vídeo pronto</b>. Para gerar OUTRA vez (gasta créditos), clique em ▶ de novo em até 8 s.', true);
        return;
      }
      if (s) {
        const idx = Number(s.current_scene || 0);
        const estado = s.scenes?.[idx]?.state;
        if (['erro', 'gerando', 'baixando'].includes(estado)) {
          await evento('retry_cena', { scene_idx: idx, detalhe: 'Gerar de novo (painel do Flow)' });
          await sincronizar(false);
        }
      }
      gerarCena('manual');
    };
    hud.querySelector('#fab-pausa').onclick = () => {
      definirPausa(!pausado());
      atualizarBotaoPausa();
      if (!pausado()) sincronizar();
    };
    hud.querySelector('#fab-pegar').onclick = () => pegarVideoPronto();
    hud.querySelector('#fab-foto').onclick = async () => {
      const arq = await arquivoDaFoto();
      if (!arq) return status('⚠️ Foto do produto indisponível na Central.', true);
      try {
        await navigator.clipboard.write([new ClipboardItem({ [arq.type]: arq })]);
        status('🖼️ Foto copiada. Clique na caixa do Flow e aperte <b>Ctrl+V</b>.', true);
      } catch (_) {
        status('⚠️ O Chrome não deixou copiar a imagem (formato ' + escapeHtml(arq.type) + '). Arraste a miniatura acima para a caixa do Flow.', true);
      }
    };
    hud.querySelector('#fab-prompt').onclick = async () => {
      try { await navigator.clipboard.writeText(TAREFA?.prompt || ''); status('✍️ Prompt copiado. Cole na caixa do Flow com <b>Ctrl+V</b>.', true); } catch (_) { status('⚠️ Não consegui copiar o prompt.', true); }
    };

    // arrastar o painel pelo topo
    const topo = hud.querySelector('#fab-topo');
    topo.onmousedown = (e) => {
      if (e.target.tagName === 'BUTTON') return;
      const r = hud.getBoundingClientRect();
      const dx = e.clientX - r.left;
      const dy = e.clientY - r.top;
      const mover = (ev) => { hud.style.left = `${Math.max(4, ev.clientX - dx)}px`; hud.style.top = `${Math.max(4, ev.clientY - dy)}px`; hud.style.right = 'auto'; };
      const soltar = () => { document.removeEventListener('mousemove', mover); document.removeEventListener('mouseup', soltar); };
      document.addEventListener('mousemove', mover);
      document.addEventListener('mouseup', soltar);
      e.preventDefault();
    };
    atualizarBotaoPausa();
  }
  function atualizarBotaoPausa() {
    const b = document.getElementById('fab-pausa');
    if (b) b.textContent = pausado() ? '▶ Retomar automático' : '⏸ Pausar';
  }

  function atualizarHud(t) {
    montarHud();
    const s = t?.sessao;
    const assinatura = JSON.stringify([t?.projeto_id, t?.foto_url, s?.session_id, s?.status, s?.current_scene, (s?.scenes || []).map((c) => c.state), s?.auto, t?.produto]);
    if (assinatura === assinaturaHud) return;
    assinaturaHud = assinatura;

    const foto = document.getElementById('fab-produto');
    if (foto) {
      foto.innerHTML = t?.tem_tarefa
        ? `<div style="min-width:0"><div style="font-weight:700;white-space:nowrap;overflow:hidden;text-overflow:ellipsis">${escapeHtml(t.produto || t.projeto_id)}</div><div style="font-size:11px;color:#FF8A65;white-space:nowrap;overflow:hidden;text-overflow:ellipsis">${escapeHtml(t.gancho || '')}</div></div>`
        : '<span style="color:#94A3B8">Nenhum produto na fila.</span>';
    }
    const cenasEl = document.getElementById('fab-cenas');
    if (cenasEl) {
      const cor = { capturado: '#10B981', gerando: '#F59E0B', baixando: '#F59E0B', erro: '#EF4444' };
      cenasEl.innerHTML = (s?.scenes || []).map((c, i) => `<span title="${escapeHtml(c.state)}" style="padding:2px 7px;border-radius:6px;font-size:11px;font-weight:700;background:${cor[c.state] || (i === Number(s.current_scene) ? '#FF4D2D' : 'rgba(255,255,255,.1)')}">${c.state === 'capturado' ? '✓' : ''} Cena ${i + 1}</span>`).join('');
    }
    if (executando || statusFixo) return;
    if (!t?.tem_tarefa) return status('Nenhum roteiro do Flow ainda. Crie na Central (etapa 2 · Vídeo).');
    if (!s) return status('Fila parada. Na Central, clique em <b>Gerar no Google Flow 🤖</b> (ou aqui em "Gerar esta cena").');
    const idx = Number(s.current_scene || 0);
    const estado = s.scenes?.[idx]?.state;
    if (s.status === 'pronta_para_montagem' || s.status === 'montando') return status('🎞️ Todas as cenas chegaram. A Central está <b>montando o vídeo</b> com voz e legenda. Volte para a Central para revisar.');
    if (s.status === 'erro') return status(`⚠️ ${escapeHtml(s.last_error || 'A fila parou com erro.')}`);
    if (estado === 'erro') return status(`⚠️ Cena ${idx + 1}: ${escapeHtml(s.scenes[idx].error || 'falhou')}. Clique em <b>▶ Gerar esta cena</b> para tentar de novo.`);
    if (estado === 'gerando' || estado === 'baixando') return status(`⏳ Cena ${idx + 1} estava gerando. Se o vídeo já apareceu na grade, clique em <b>📥 Pegar vídeo pronto</b> (eu baixo e sigo para a próxima cena). Para refazer, clique em <b>▶ Gerar esta cena</b>.`);
    if (!s.auto) return status(`Cena ${idx + 1} de ${s.scene_count}. Clique em <b>▶ Gerar esta cena</b>: eu crio o projeto, anexo a foto, colo o prompt e gero.`);
    if (pausado()) return status('⏸ Piloto automático pausado. Clique em <b>Retomar automático</b>.');
    return status(`🤖 Piloto automático: vou gerar a cena ${idx + 1} de ${s.scene_count} agora…`);
  }

  // ---------- sincronização com a Central ----------
  async function sincronizar(disparar = true) {
    if (extensaoInvalida) {
      montarHud();
      status('🔄 A extensão foi atualizada. Aperte <b>F5</b> nesta aba para continuar.', true);
      return;
    }
    const r = await api('/api/flow/tarefa_ativa');
    if (!r.ok && r.status === 0) {
      montarHud();
      if (!executando) status(extensaoInvalida
        ? '🔄 A extensão foi atualizada. Aperte <b>F5</b> nesta aba.'
        : '🔌 Não achei a Central. Abra o <b>./abrir_painel.sh</b> e deixe a janela preta aberta.', true);
      return;
    }
    if (statusFixo && !executando && TAREFA && JSON.stringify(r.data?.sessao?.scenes) !== JSON.stringify(TAREFA?.sessao?.scenes)) statusFixo = false;
    TAREFA = r.data || null;
    atualizarHud(TAREFA);
    if (disparar && deveRodarSozinho(TAREFA)) gerarCena('auto');
  }

  sincronizar();
  setInterval(sincronizar, 4000);

  // Flow novo (agente Omni): antes de cada vídeo ele pergunta "Quer que eu inicie essa geração…
  // custa N créditos?" com Aprovar / Sempre aprovar / Rejeitar. Se a cena foi enviada por este
  // piloto, aprova SÓ esta geração (nunca liga "Sempre aprovar").
  setInterval(async () => {
    if (!executando) return;
    const pergunta = Array.from(document.querySelectorAll('div.option-row[role="radio"]'))
      .filter((el) => el.offsetParent !== null && !el.dataset.fabAprovado);
    const aprovar = pergunta.find((el) => /^(check\s*)?aprovar$/i.test((el.innerText || '').trim().replace(/\s+/g, ' ')));
    if (!aprovar) return;
    aprovar.dataset.fabAprovado = '1';
    registrarPasso('Flow pediu aprovação da geração → Aprovar');
    const r = await cliqueReal(aprovar);
    if (!r?.ok) aprovar.click();
  }, 1500);

  // Janelas do Google que pedem SUA confirmação (termos/direitos de uso): a extensão nunca
  // aceita por você; avisa no painel e numa notificação, e segue sozinha depois do seu clique.
  let avisouTermo = false;
  setInterval(() => {
    const d = Array.from(document.querySelectorAll('[role="dialog"], [role="alertdialog"], dialog[open]'))
      .find((el) => el.offsetParent !== null && /direitos de uso|termos|usage rights|terms of service|política de uso/i.test(el.innerText || ''));
    if (d && !avisouTermo) {
      avisouTermo = true;
      montarHud();
      status('✋ <b>O Google pediu sua confirmação</b> (“Direitos de uso desta imagem”).<br>Leia e clique em <b>Concordo</b> se estiver de acordo: o piloto continua sozinho em seguida. (Só aparece na 1ª vez.)', true);
      try { chrome.runtime.sendMessage({ type: 'FAB_NOTIFICAR', titulo: '✋ Flow precisa da sua confirmação', texto: 'Clique em “Concordo” na aba do Google Flow para o piloto continuar.' }); } catch (_) { /* ok */ }
    } else if (!d && avisouTermo) {
      avisouTermo = false;
      statusFixo = false;
    }
  }, 2000);
})();
