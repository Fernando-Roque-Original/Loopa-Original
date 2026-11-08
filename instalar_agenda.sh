#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
[[ -x .venv/bin/python ]] || { echo 'Execute ./instalar.sh primeiro.' >&2; exit 1; }

unidades="${XDG_CONFIG_HOME:-$HOME/.config}/systemd/user"
mkdir -p -- "$unidades"
# % e as aspas têm significado na sintaxe de unidades do systemd.
projeto=${PWD//%/%%}
projeto=${projeto//\\/\\\\}
projeto=${projeto//\"/\\\"}
cat > "$unidades/fabrica-afiliados.service" <<UNIT
[Unit]
Description=Central FabricaAfiliados e agenda Shopee USB

[Service]
Type=simple
Environment=HOST_PAINEL=127.0.0.1
Environment=FABRICA_RADAR_AUTOMATICO=0
Environment=PYTHONUNBUFFERED=1
ExecStart="$projeto/abrir_painel.sh" --sem-browser
Restart=on-failure
RestartSec=5

[Install]
WantedBy=default.target
UNIT
systemctl --user daemon-reload
systemctl --user enable --now fabrica-afiliados.service
