# Build offline do APK "Fabrica Celular" (sem Gradle), usando apenas o Android SDK + JDK.
# Uso:  powershell -ExecutionPolicy Bypass -File build.ps1
# Saida: dist\FabricaCelular.apk
#
# Obs.: este arquivo e propositalmente so ASCII (o PowerShell 5.1 le .ps1 sem BOM como ANSI).
# Como o caminho do projeto tem acentos/espacos, o build roda numa pasta temporaria ASCII
# e so o APK final (e o keystore) ficam na pasta do projeto.

param(
    [string]$Sdk = $(if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }),
    [string]$BuildTools = "36.1.0",
    [string]$Plataforma = "android-36",
    [string]$Jdk = "C:\Program Files\Java\jdk-26"
)

$ErrorActionPreference = "Stop"
$Raiz = $PSScriptRoot
$BT = Join-Path $Sdk "build-tools\$BuildTools"
$AndroidJar = Join-Path $Sdk "platforms\$Plataforma\android.jar"
$JdkBin = Join-Path $Jdk "bin"

$Aapt2 = Join-Path $BT "aapt2.exe"
$D8 = Join-Path $BT "d8.bat"
$Zipalign = Join-Path $BT "zipalign.exe"
$Apksigner = Join-Path $BT "apksigner.bat"
$Javac = Join-Path $JdkBin "javac.exe"
$Jar = Join-Path $JdkBin "jar.exe"
$Keytool = Join-Path $JdkBin "keytool.exe"

foreach ($f in @($Aapt2, $D8, $Zipalign, $Apksigner, $AndroidJar, $Javac, $Jar, $Keytool)) {
    if (-not (Test-Path -LiteralPath $f)) { throw "Ferramenta nao encontrada: $f" }
}

# Os .bat (d8/apksigner) usam o java do PATH / JAVA_HOME
$env:JAVA_HOME = $Jdk
$env:Path = "$JdkBin;$env:Path"

function Executar([string]$Nome, [string]$Exe, [string[]]$Argumentos) {
    Write-Host ">> $Nome" -ForegroundColor Cyan
    $eap = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    & $Exe @Argumentos
    $codigo = $LASTEXITCODE
    $ErrorActionPreference = $eap
    if ($codigo -ne 0) { throw "$Nome falhou (codigo $codigo)" }
}

# ---------- pasta de trabalho ASCII ----------
$Trab = Join-Path $env:TEMP "fabrica_celular_build"
if (Test-Path -LiteralPath $Trab) { Remove-Item -LiteralPath $Trab -Recurse -Force }
New-Item -ItemType Directory -Force -Path $Trab | Out-Null
Copy-Item -LiteralPath (Join-Path $Raiz "AndroidManifest.xml") -Destination $Trab
Copy-Item -LiteralPath (Join-Path $Raiz "res") -Destination (Join-Path $Trab "res") -Recurse
Copy-Item -LiteralPath (Join-Path $Raiz "src") -Destination (Join-Path $Trab "src") -Recurse

# icone: gera se estiver faltando
if (-not (Test-Path -LiteralPath (Join-Path $Trab "res\mipmap-mdpi\ic_launcher.png"))) {
    $py = Join-Path (Split-Path $Raiz -Parent) ".venv\Scripts\python.exe"
    if (-not (Test-Path -LiteralPath $py)) { $py = "python" }
    Executar "gerar icone" $py @((Join-Path $Raiz "ferramentas\gerar_icone.py"), (Join-Path $Trab "res"))
}

$Gen = Join-Path $Trab "gen"
$Classes = Join-Path $Trab "classes"
$Dex = Join-Path $Trab "dex"
New-Item -ItemType Directory -Force -Path $Gen, $Classes, $Dex | Out-Null

$ResZip = Join-Path $Trab "res_compilados.zip"
$ApkBase = Join-Path $Trab "base.apk"
$ApkSemAssinar = Join-Path $Trab "sem_assinar.apk"
$ApkAlinhado = Join-Path $Trab "alinhado.apk"
$ApkFinalTmp = Join-Path $Trab "FabricaCelular.apk"

# ---------- 1. recursos ----------
Executar "aapt2 compile" $Aapt2 @("compile", "--dir", (Join-Path $Trab "res"), "-o", $ResZip)
Executar "aapt2 link" $Aapt2 @("link", "-I", $AndroidJar,
    "--manifest", (Join-Path $Trab "AndroidManifest.xml"),
    "--min-sdk-version", "26", "--target-sdk-version", "36",
    "--java", $Gen, "--auto-add-overlay",
    "-o", $ApkBase, $ResZip)

# ---------- 2. javac ----------
$fontes = @(Get-ChildItem -Path (Join-Path $Trab "src"), $Gen -Recurse -Filter *.java | ForEach-Object { $_.FullName })
$listaFontes = Join-Path $Trab "fontes.txt"
($fontes | ForEach-Object { '"' + ($_ -replace '\\', '/') + '"' }) | Set-Content -LiteralPath $listaFontes -Encoding ASCII
Executar "javac" $Javac @("--release", "17", "-encoding", "UTF-8", "-nowarn", "-Xlint:none",
    "-classpath", $AndroidJar, "-d", $Classes, "@$listaFontes")

# ---------- 3. d8 ----------
$ClassesJar = Join-Path $Trab "classes.jar"
Executar "jar" $Jar @("cf", $ClassesJar, "-C", $Classes, ".")
Executar "d8" $D8 @("--release", "--min-api", "26", "--lib", $AndroidJar, "--output", $Dex, $ClassesJar)

# ---------- 4. classes.dex dentro do APK ----------
Copy-Item -LiteralPath $ApkBase -Destination $ApkSemAssinar -Force
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open($ApkSemAssinar, [System.IO.Compression.ZipArchiveMode]::Update)
try {
    $existente = $zip.GetEntry("classes.dex")
    if ($existente) { $existente.Delete() }
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, (Join-Path $Dex "classes.dex"), "classes.dex",
        [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
} finally {
    $zip.Dispose()
}

# ---------- 5. zipalign ----------
Executar "zipalign" $Zipalign @("-f", "-p", "4", $ApkSemAssinar, $ApkAlinhado)

# ---------- 6. keystore + assinatura ----------
$Keystore = Join-Path $Raiz "fabrica.keystore"
# A senha da chave NÃO fica no código: vem de $env:FABRICA_KS_PASS ou do arquivo local
# app_celular\keystore.senha (os dois ficam fora do git). Sem nenhum dos dois, cria uma senha aleatória.
$ArqSenha = Join-Path $Raiz "keystore.senha"
$KsSenha = $env:FABRICA_KS_PASS
if (-not $KsSenha -and (Test-Path -LiteralPath $ArqSenha)) { $KsSenha = (Get-Content -LiteralPath $ArqSenha -Raw).Trim() }
if (-not $KsSenha) {
    if (Test-Path -LiteralPath $Keystore) { throw "Falta a senha da chave: crie app_celular\keystore.senha (ou defina FABRICA_KS_PASS)." }
    $KsSenha = -join ((48..57) + (65..90) + (97..122) | Get-Random -Count 24 | ForEach-Object { [char]$_ })
    [System.IO.File]::WriteAllText($ArqSenha, $KsSenha)
}
if (-not (Test-Path -LiteralPath $Keystore)) {
    Executar "keytool (criar keystore)" $Keytool @("-genkeypair", "-v", "-keystore", $Keystore,
        "-alias", "fabrica", "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000",
        "-storepass", $KsSenha, "-keypass", $KsSenha, "-storetype", "PKCS12",
        "-dname", "CN=Fabrica de Afiliados")
}
$KeystoreTmp = Join-Path $Trab "fabrica.keystore"
Copy-Item -LiteralPath $Keystore -Destination $KeystoreTmp -Force
$env:FABRICA_KS_SENHA_TMP = $KsSenha  # o apksigner lê a senha da variável (não aparece na linha de comando)
Executar "apksigner sign" $Apksigner @("sign", "--ks", $KeystoreTmp, "--ks-key-alias", "fabrica",
    "--ks-pass", "env:FABRICA_KS_SENHA_TMP", "--key-pass", "env:FABRICA_KS_SENHA_TMP",
    "--out", $ApkFinalTmp, $ApkAlinhado)
Remove-Item Env:FABRICA_KS_SENHA_TMP -ErrorAction SilentlyContinue
Executar "apksigner verify" $Apksigner @("verify", "--verbose", $ApkFinalTmp)

# ---------- 7. saida ----------
$Dist = Join-Path $Raiz "dist"
New-Item -ItemType Directory -Force -Path $Dist | Out-Null
$Saida = Join-Path $Dist "FabricaCelular.apk"
Copy-Item -LiteralPath $ApkFinalTmp -Destination $Saida -Force
$tam = (Get-Item -LiteralPath $Saida).Length
Write-Host ""
Write-Host ("APK pronto: {0} ({1:N0} bytes)" -f $Saida, $tam) -ForegroundColor Green
