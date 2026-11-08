#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
bt="$sdk/build-tools/${FABRICA_BUILD_TOOLS:-36.1.0}"
android="$sdk/platforms/${FABRICA_ANDROID_PLATFORM:-android-34}/android.jar"
for ferramenta in "$bt/aapt2" "$bt/d8" "$bt/zipalign" "$bt/apksigner"; do
    if [[ ! -x "$ferramenta" || ! -f "$android" ]]; then
        echo 'Instale platforms;android-34 e build-tools;36.1.0 com sdkmanager.' >&2
        exit 1
    fi
done

build=$(mktemp -d)
trap 'python3 -c "import shutil, sys; shutil.rmtree(sys.argv[1])" "$build"' EXIT
mkdir -p "$build"/{classes,gen,dex,assets} dist
python3 - "$build/assets/shopee_usb.json" <<'PY'
import json
import sys
from pathlib import Path
sys.path.insert(0, "macros_prontas")
from gerar_macros import macro_shopee

macro = macro_shopee()
for passo in macro["passos"]:
    if passo["texto"] == "FabricaAfiliados":
        passo["texto"] = "FabricaUSB"
    if passo["viewId"].endswith("/ai_generated_toggle"):
        passo["ligar"] = True
Path(sys.argv[1]).write_text(json.dumps(macro, ensure_ascii=False), encoding="utf-8")
PY
"$bt/aapt2" compile --dir res -o "$build/res.zip"
"$bt/aapt2" link -I "$android" --manifest AndroidManifest.xml --min-sdk-version 26 \
    --target-sdk-version 34 --java "$build/gen" -A "$build/assets" -o "$build/base.apk" "$build/res.zip"
mapfile -d '' fontes < <(find src "$build/gen" -name '*.java' -print0)
javac --release 17 -encoding UTF-8 -classpath "$android" -d "$build/classes" "${fontes[@]}"
jar cf "$build/classes.jar" -C "$build/classes" .
"$bt/d8" --release --min-api 26 --lib "$android" --output "$build/dex" "$build/classes.jar"
(cd -- "$build/dex" && zip -q -j "$build/base.apk" ./*.dex)
"$bt/zipalign" -f 4 "$build/base.apk" "$build/alinhado.apk"

umask 077
assinatura="${FABRICA_KS_DIR:-${XDG_DATA_HOME:-$HOME/.local/share}/fabrica-afiliados/assinatura}"
mkdir -p -- "$assinatura"
chave="$assinatura/fabrica.keystore"
arquivo_senha="$assinatura/keystore.senha"
if [[ -z "${FABRICA_KS_PASS:-}" ]]; then
    if [[ ! -e "$arquivo_senha" && ! -e "$chave" ]]; then
        python3 -c 'import secrets; print(secrets.token_urlsafe(32))' > "$arquivo_senha"
    fi
    if [[ ! -s "$arquivo_senha" ]]; then
        echo 'Informe FABRICA_KS_PASS para a chave existente.' >&2
        exit 1
    fi
    FABRICA_KS_PASS=$(<"$arquivo_senha")
fi
export FABRICA_KS_PASS
if [[ ! -f "$chave" ]]; then
    keytool -genkeypair -keystore "$chave" -alias fabrica -keyalg RSA -keysize 2048 \
        -validity 10000 -storetype PKCS12 -storepass:env FABRICA_KS_PASS -dname 'CN=Fabrica de Afiliados'
fi
"$bt/apksigner" sign --ks "$chave" --ks-key-alias fabrica --ks-pass env:FABRICA_KS_PASS \
    --out "$build/FabricaCelular.apk" "$build/alinhado.apk"
"$bt/apksigner" verify "$build/FabricaCelular.apk"
cp -- "$build/FabricaCelular.apk" dist/FabricaCelular.apk
printf 'APK assinado: %s/dist/FabricaCelular.apk\n' "$PWD"
