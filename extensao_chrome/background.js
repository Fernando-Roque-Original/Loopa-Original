chrome.runtime.onMessage.addListener((message, _sender, sendResponse) => {
  if (message?.type !== 'FAB_SHOPEE_PRODUCT_DATA') return false;

  fetch('http://127.0.0.1:8765/api/produto/capturado', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(message.payload || {})
  })
    .then(async (response) => {
      const data = await response.json().catch(() => ({}));
      sendResponse({ ok: response.ok && data.ok !== false, status: response.status, data });
    })
    .catch((error) => sendResponse({ ok: false, erro: String(error?.message || error) }));

  return true;
});
