const $ = (id) => document.getElementById(id);
$('ver').textContent = 'v' + chrome.runtime.getManifest().version;

const api = (path, method = 'GET', body) => new Promise((ok) => {
  chrome.runtime.sendMessage({ type: 'FAB_API', path, method, body }, (r) => ok(chrome.runtime.lastError ? { ok: false, status: 0 } : (r || { ok: false, status: 0 })));
});
const aviso = (t) => { $('msg').textContent = t; };

document.querySelectorAll('[data-abrir]').forEach((b) => { b.onclick = () => chrome.tabs.create({ url: b.dataset.abrir }); });

let J = null;
async function carregar() {
  const r = await api('/api/jornada');
  if (!r || r.status === 0) {
    $('dot').className = 'dot bad';
    $('stTxt').textContent = 'Central fechada';
    $('stSub').textContent = 'Abra o ./abrir_painel.sh e deixe a janela preta aberta.';
    ['bGerar', 'bRadar'].forEach((id) => { $(id).disabled = true; });
    return;
  }
  J = r.data;
  $('dot').className = 'dot ok';
  $('stTxt').textContent = J.produto_ativo ? J.produto_ativo.produto.slice(0, 60) : 'Central conectada ✔';
  $('stSub').textContent = J.concluido ? 'Tudo publicado. Comece o próximo!' : (J.proximo ? `Próximo: ${J.proximo.titulo}` : '');

  const s = J.sessao_flow;
  if (s) {
    $('flowBox').style.display = 'flex';
    const feitas = (s.scenes || []).filter((c) => c.state === 'capturado').length;
    $('dotFlow').className = 'dot ' + (s.last_error ? 'warn' : 'ok');
    $('flowTxt').textContent = `Flow: ${feitas}/${s.scene_count} cenas ${s.auto ? '· piloto ligado' : '· manual'}`;
    $('cenas').innerHTML = (s.scenes || []).map((c, i) => `<span class="${c.state}">${c.state === 'capturado' ? '✓ ' : ''}Cena ${i + 1}</span>`).join('');
  }

  const rad = await api('/api/radar');
  if (rad.ok) {
    $('dotRadar').className = 'dot ' + (rad.data.fila_piloto ? 'ok' : 'warn');
    $('radarTxt').textContent = `Radar: ${rad.data.fila_piloto} produto(s) na fila do piloto`;
    $('radarSub').textContent = rad.data.coletando ? 'Coletando agora…' : (rad.data.ultima_coleta ? 'última coleta ' + rad.data.ultima_coleta : 'Ainda sem coleta');
  }
}

chrome.storage.local.get('fab_auto_pausado', (v) => { $('bPausa').textContent = v?.fab_auto_pausado ? '▶ Retomar piloto' : '⏸ Pausar piloto'; });
$('bPausa').onclick = () => chrome.storage.local.get('fab_auto_pausado', (v) => {
  const novo = !v?.fab_auto_pausado;
  chrome.storage.local.set({ fab_auto_pausado: novo });
  $('bPausa').textContent = novo ? '▶ Retomar piloto' : '⏸ Pausar piloto';
  aviso(novo ? 'Piloto do Flow pausado.' : 'Piloto do Flow retomado.');
});

$('bRadar').onclick = async () => {
  const r = await api('/api/radar/atualizar', 'POST', {});
  aviso(r.ok ? '📡 Coletando… com o Chrome aberto, as buscas abrem e fecham sozinhas.' : 'Não consegui iniciar a coleta.');
  setTimeout(carregar, 3000);
};

$('bGerar').onclick = async () => {
  if (!J?.produto_ativo) { chrome.tabs.create({ url: 'http://127.0.0.1:8765/' }); return; }
  const r = await api('/api/flow/iniciar_produto', 'POST', { id: J.produto_ativo.id, auto: true });
  if (!r.ok) { aviso('⚠️ ' + (r.data?.erro || 'Crie o roteiro na Central primeiro (etapa 2).')); return; }
  const abas = await chrome.tabs.query({ url: ['https://flow.google.com/*'] });
  if (abas.length) chrome.tabs.update(abas[0].id, { active: true });
  else chrome.tabs.create({ url: 'https://flow.google.com/' });
  aviso('🤖 Piloto ligado: a aba do Flow vai gerar as cenas sozinha.');
};

carregar();
