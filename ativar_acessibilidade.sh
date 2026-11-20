#!/usr/bin/env bash
# Reativa o servico de acessibilidade do app.
#
# O Android tira o servico de "Servicos ativos" a cada reinstalacao, mesmo
# mantendo a conexao viva. "settings put" nao resolve sozinho: e preciso abrir
# a tela e confirmar o dialogo "Permitir controle total".
#
# Cuidado: existe um app antigo (br.fabricaafiliados.celular) com um servico
# proprio. Habilitar por engano o servico dele deixa o app novo sem
# acessibilidade, e a busca por texto ("Shopee Autônoma") casa com os dois.
# Por isso aqui usamos sempre o nome de componente completo.
set -u
S="${1:-1242de28}"
export ANDROID_HOME="$HOME/Android/Sdk"
ADB="adb -s $S"
COMP="br.fabricaafiliados.autonomo/br.fabricaafiliados.autonomo.ShopeeAutoPosterService"

# O servico esta habilitado E vinculado?
#
# A checagem antiga era `grep -q 'label=Fábrica Shopee Autônoma'`. O dumpsys
# lista o servico AO MESMO TEMPO em "Enabled services" e em "Crashed services"
# quando ele habilitou e caiu (reinstalacao, economia de bateria): o grep casava
# nas duas linhas e o script anunciava "servico ja ativo e vinculado" com o
# servico morto, deixando a macro sem acessibilidade.
#
# Agora exigimos a linha de habilitados E a ausencia da linha de crash.
habilitado() { $ADB shell dumpsys accessibility 2>/dev/null | grep -q 'Enabled services:{{.*autonomo'; }
em_crash()   { $ADB shell dumpsys accessibility 2>/dev/null | grep -q 'Crashed services:{{.*autonomo'; }
vinculado()  { habilitado && ! em_crash; }

if vinculado; then
  echo "servico ja ativo e vinculado"; exit 0
fi

if em_crash; then
  echo "servico habilitado mas em estado de crash; reiniciando vinculo"
fi

# Caminho rapido: escrever direto na lista resolve quando o servico nunca foi
# habilitado. Se o Android recusar, cai no fluxo pela tela.
$ADB shell settings put secure enabled_accessibility_services "$COMP" >/dev/null 2>&1
$ADB shell settings put secure accessibility_enabled 1 >/dev/null 2>&1
sleep 3
if vinculado; then
  echo "servico ativado"; exit 0
fi

# Fluxo pela tela: obrigatorio quando o Android exige o dialogo de confirmacao.
dump() { $ADB shell uiautomator dump "/sdcard/$1.xml" >/dev/null 2>&1; $ADB shell cat "/sdcard/$1.xml" 2>/dev/null > "/tmp/$1.xml"; }
achar() {
  python3 - "$1" "$2" <<'PY'
import re,sys
d=open(f"/tmp/{sys.argv[1]}.xml",encoding="utf-8",errors="replace").read()
alvo=sys.argv[2]
for n in re.findall(r'<node[^>]*>',d):
    t=re.search(r'text="([^"]+)"',n); b=re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n)
    if t and b and alvo.lower() in t.group(1).lower():
        print((int(b.group(1))+int(b.group(3)))//2,(int(b.group(2))+int(b.group(4)))//2); break
PY
}

$ADB shell am start -a android.settings.ACCESSIBILITY_SETTINGS >/dev/null 2>&1; sleep 4
dump s1
POS=$(achar s1 "Shopee Autônoma")
[ -n "$POS" ] && $ADB shell input tap $POS && sleep 3

dump s3
if grep -q "Desativar Fábrica" /tmp/s3.xml 2>/dev/null; then
  CANCEL=$(achar s3 "Cancelar"); [ -n "$CANCEL" ] && $ADB shell input tap $CANCEL; sleep 2
fi

dump s4
SW=$(python3 - <<'PY'
import re
d=open("/tmp/s4.xml",encoding="utf-8",errors="replace").read()
for n in re.findall(r'<node[^>]*Switch[^>]*>',d):
    b=re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n); c=re.search(r'checked="([^"]*)"',n)
    if b and c and c.group(1)=='false':
        print((int(b.group(1))+int(b.group(3)))//2,(int(b.group(2))+int(b.group(4)))//2); break
PY
)
[ -n "$SW" ] && $ADB shell input tap $SW && sleep 3

dump s5
PERM=$(achar s5 "Permitir")
[ -n "$PERM" ] && $ADB shell input tap $PERM && sleep 3

if vinculado; then
  echo "servico ativado"
else
  echo "FALHOU: reative manualmente em Configuracoes > Acessibilidade"
  exit 1
fi
