#!/usr/bin/env bash
# Calibração assistida por ADB dos boxes nomeados da macro Shopee.
#
# Uso:
#   ./calibrar.sh capturar <box> [box...]   # calibra boxes na tela ATUAL
#   ./calibrar.sh dump                      # despeja a árvore da tela atual
#   ./calibrar.sh listar                    # puxa o resumo consolidado
#   ./calibrar.sh tap <x> <y>               # toque de navegação
#   ./calibrar.sh voltar                    # KEYCODE_BACK
#   ./calibrar.sh abrir <pacote>            # abre um app
set -uo pipefail

SERIAL="${SERIAL:-1242de28}"
PKG="br.fabricaafiliados.autonomo"
ACAO_BROADCAST="br.fabricaafiliados.autonomo.CALIBRAR"
ARQ_SAIDA="$(cd "$(dirname "$0")" && pwd)/saida"
mkdir -p "$ARQ_SAIDA"

adbq() { adb -s "$SERIAL" "$@"; }

enviar() {
  adbq shell "am broadcast -a $ACAO_BROADCAST $* -p $PKG --receiver-foreground" >/dev/null 2>&1
}

puxar_json() {
  local remoto="$1" local_saida="$2"
  adbq exec-out "run-as $PKG cat files/$remoto" > "$local_saida" 2>/dev/null
}

case "${1:-}" in
  capturar)
    shift
    adbq logcat -c
    for b in "$@"; do
      enviar "--es acao capturar --es box $b"
      sleep 3
    done
    adbq logcat -d -s FabricaAuto | grep -E "✅ Box|NÃO encontrado" || true
    ;;

  dump)
    adbq logcat -c
    enviar "--es acao dump"
    sleep 3
    puxar_json "arvore_com_shopee_br.json" "$ARQ_SAIDA/arvore_atual.json"
    python3 - "$ARQ_SAIDA/arvore_atual.json" <<'PY'
import json,sys
d=json.load(open(sys.argv[1]))
print(f"tela={d['tela']} nos_visiveis={d['total']}")
for n in d["nos"]:
    txt=((n.get("texto") or "")+" | "+(n.get("desc") or "")).strip(" |")
    rid=(n.get("id") or "").split("/")[-1]
    cls=(n.get("classe") or "").split(".")[-1]
    print(f"  ({n['l']:>4},{n['t']:>4})-({n['r']:>4},{n['b']:>4}) {cls:<20} {rid:<24} {txt[:44]!r}")
PY
    ;;

  listar)
    adbq logcat -c
    enviar "--es acao listar"
    sleep 3
    puxar_json "calibracao_auto.json" "$ARQ_SAIDA/calibracao_auto.json"
    python3 - "$ARQ_SAIDA/calibracao_auto.json" <<'PY'
import json,sys
d=json.load(open(sys.argv[1]))
print(f"tela={d['tela']} boxes={d['total']}")
for b in d["boxes"]:
    print(f"  {b['nome']:<20} px=({b['pxL']:>4},{b['pxT']:>4}) {b['pxW']:>4}x{b['pxH']:<4} "
          f"tmpl={'sim' if b.get('template') else 'nao':<3} ids={b['ids']}")
PY
    ;;

  tap)    adbq shell "input tap $2 $3" ;;
  voltar) adbq shell "input keyevent KEYCODE_BACK" ;;
  abrir)  adbq shell "monkey -p $2 -c android.intent.category.LAUNCHER 1" >/dev/null 2>&1 ;;

  *)
    sed -n '2,10p' "$0"
    exit 1
    ;;
esac
