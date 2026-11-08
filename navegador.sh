#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
for navegador in "${FABRICA_CHROME:-}" google-chrome google-chrome-stable chromium chromium-browser; do
    if [[ -n "$navegador" ]] && command -v "$navegador" >/dev/null; then
        exec "$navegador" --remote-debugging-port=9222 --remote-debugging-address=127.0.0.1 \
            --user-data-dir="$PWD/saida/perfil_chrome" --load-extension="$PWD/extensao_chrome" \
            "http://127.0.0.1:${PORTA_PAINEL:-8765}"
    fi
done
echo 'Configure FABRICA_CHROME com o executável do Chrome ou Chromium.' >&2
exit 1
