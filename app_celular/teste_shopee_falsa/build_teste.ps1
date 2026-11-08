# Build do APP FALSO de teste (Shopee/TikTok de mentira) - SOMENTE para testar no emulador
# o motor de gravacao/repeticao da Fabrica Celular. Offline, sem Gradle.
#
# Uso:
#   powershell -ExecutionPolicy Bypass -File build_teste.ps1
#       -> pacote com.shopee.br, rotulo "Shopee (TESTE)", saida dist\ShopeeFalsa.apk
#   powershell -ExecutionPolicy Bypass -File build_teste.ps1 -Pacote com.zhiliaoapp.musically -Saida dist\TikTokFalso.apk
#       -> rotulo "TikTok (TESTE)" (ou passe -Rotulo "...")
#
# O codigo Java fica no namespace fixo br.fabricaafiliados.falsa (R gerado ali via --custom-package);
# o pacote do manifest (applicationId e pacote da tabela de recursos, ex.: com.shopee.br:id/btn_eu)
# e trocado na copia temporaria.
# Arquivo propositalmente so ASCII (PowerShell 5.1).

param(
    [string]$Pacote = "com.shopee.br",
    [string]$Saida = "",
    [string]$Rotulo = "",
    [string]$Sdk = $(if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }),
    [string]$BuildTools = "36.1.0",
    [string]$Plataforma = "android-36",
    [string]$Jdk = "C:\Program Files\Java\jdk-26"
)

$ErrorActionPreference = "Stop"
$Raiz = $PSScriptRoot
if (-not $Saida) { $Saida = "dist\ShopeeFalsa.apk" }
if (-not [System.IO.Path]::IsPathRooted($Saida)) { $Saida = Join-Path $Raiz $Saida }
if (-not $Rotulo) {
    if ($Pacote -eq "com.shopee.br") { $Rotulo = "Shopee (TESTE)" }
    elseif ($Pacote -like "com.zhiliaoapp.*" -or $Pacote -like "com.ss.android.ugc.*") { $Rotulo = "TikTok (TESTE)" }
    else { $Rotulo = "App (TESTE)" }
}
if ($Pacote -notmatch '^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$') { throw "Pacote invalido: $Pacote" }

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

$Utf8 = New-Object System.Text.UTF8Encoding $false
$Trab = Join-Path $env:TEMP ("fabrica_teste_build_" + ($Pacote -replace '\.', '_'))
if (Test-Path -LiteralPath $Trab) { Remove-Item -LiteralPath $Trab -Recurse -Force }
New-Item -ItemType Directory -Force -Path $Trab | Out-Null
Copy-Item -LiteralPath (Join-Path $Raiz "res") -Destination (Join-Path $Trab "res") -Recurse
Copy-Item -LiteralPath (Join-Path $Raiz "src") -Destination (Join-Path $Trab "src") -Recurse

# manifest com o pacote escolhido
$man = [System.IO.File]::ReadAllText((Join-Path $Raiz "AndroidManifest.xml"), $Utf8).Replace("__PACOTE__", $Pacote)
[System.IO.File]::WriteAllText((Join-Path $Trab "AndroidManifest.xml"), $man, $Utf8)
# rotulo do app
$rotXml = [System.Security.SecurityElement]::Escape($Rotulo)
$str = "<?xml version=""1.0"" encoding=""utf-8""?>`n<resources>`n    <string name=""app_name"">$rotXml</string>`n</resources>`n"
[System.IO.File]::WriteAllText((Join-Path $Trab "res\values\strings.xml"), $str, $Utf8)

$Gen = Join-Path $Trab "gen"; $Classes = Join-Path $Trab "classes"; $Dex = Join-Path $Trab "dex"
New-Item -ItemType Directory -Force -Path $Gen, $Classes, $Dex | Out-Null
$ResZip = Join-Path $Trab "res.zip"; $ApkBase = Join-Path $Trab "base.apk"
$ApkSemAssinar = Join-Path $Trab "sem_assinar.apk"; $ApkAlinhado = Join-Path $Trab "alinhado.apk"
$ApkFinalTmp = Join-Path $Trab "final.apk"

Executar "aapt2 compile" $Aapt2 @("compile", "--dir", (Join-Path $Trab "res"), "-o", $ResZip)
Executar "aapt2 link" $Aapt2 @("link", "-I", $AndroidJar, "--manifest", (Join-Path $Trab "AndroidManifest.xml"),
    "--min-sdk-version", "26", "--target-sdk-version", "36",
    "--java", $Gen, "--custom-package", "br.fabricaafiliados.falsa", "--auto-add-overlay", "-o", $ApkBase, $ResZip)

$fontes = @(Get-ChildItem -Path (Join-Path $Trab "src"), $Gen -Recurse -Filter *.java | ForEach-Object { $_.FullName })
$listaFontes = Join-Path $Trab "fontes.txt"
($fontes | ForEach-Object { '"' + ($_ -replace '\\', '/') + '"' }) | Set-Content -LiteralPath $listaFontes -Encoding ASCII
Executar "javac" $Javac @("--release", "17", "-encoding", "UTF-8", "-nowarn", "-Xlint:none",
    "-classpath", $AndroidJar, "-d", $Classes, "@$listaFontes")
$ClassesJar = Join-Path $Trab "classes.jar"
Executar "jar" $Jar @("cf", $ClassesJar, "-C", $Classes, ".")
Executar "d8" $D8 @("--release", "--min-api", "26", "--lib", $AndroidJar, "--output", $Dex, $ClassesJar)

Copy-Item -LiteralPath $ApkBase -Destination $ApkSemAssinar -Force
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open($ApkSemAssinar, [System.IO.Compression.ZipArchiveMode]::Update)
try {
    $e = $zip.GetEntry("classes.dex"); if ($e) { $e.Delete() }
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, (Join-Path $Dex "classes.dex"), "classes.dex",
        [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
} finally { $zip.Dispose() }
Executar "zipalign" $Zipalign @("-f", "-p", "4", $ApkSemAssinar, $ApkAlinhado)

# mesmo keystore do app real (cria se faltar)
$Keystore = Join-Path (Split-Path $Raiz -Parent) "fabrica.keystore"
# senha fora do código (mesma regra do build.ps1): $env:FABRICA_KS_PASS ou app_celular\keystore.senha
$ArqSenha = Join-Path (Split-Path $Raiz -Parent) "keystore.senha"
$KsSenha = $env:FABRICA_KS_PASS
if (-not $KsSenha -and (Test-Path -LiteralPath $ArqSenha)) { $KsSenha = (Get-Content -LiteralPath $ArqSenha -Raw).Trim() }
if (-not $KsSenha) { throw "Rode primeiro app_celular\build.ps1 (cria a chave e a senha) ou defina FABRICA_KS_PASS." }
if (-not (Test-Path -LiteralPath $Keystore)) {
    Executar "keytool" $Keytool @("-genkeypair", "-keystore", $Keystore, "-alias", "fabrica", "-keyalg", "RSA",
        "-keysize", "2048", "-validity", "10000", "-storepass", $KsSenha, "-keypass", $KsSenha,
        "-storetype", "PKCS12", "-dname", "CN=Fabrica de Afiliados")
}
$KeystoreTmp = Join-Path $Trab "fabrica.keystore"
Copy-Item -LiteralPath $Keystore -Destination $KeystoreTmp -Force
$env:FABRICA_KS_SENHA_TMP = $KsSenha
Executar "apksigner sign" $Apksigner @("sign", "--ks", $KeystoreTmp, "--ks-key-alias", "fabrica",
    "--ks-pass", "env:FABRICA_KS_SENHA_TMP", "--key-pass", "env:FABRICA_KS_SENHA_TMP", "--out", $ApkFinalTmp, $ApkAlinhado)
Remove-Item Env:FABRICA_KS_SENHA_TMP -ErrorAction SilentlyContinue
Executar "apksigner verify" $Apksigner @("verify", "--verbose", $ApkFinalTmp)

$dirSaida = Split-Path $Saida -Parent
New-Item -ItemType Directory -Force -Path $dirSaida | Out-Null
Copy-Item -LiteralPath $ApkFinalTmp -Destination $Saida -Force
Write-Host ("APK de teste pronto: {0} ({1:N0} bytes) - pacote {2}" -f $Saida, (Get-Item -LiteralPath $Saida).Length, $Pacote) -ForegroundColor Green
