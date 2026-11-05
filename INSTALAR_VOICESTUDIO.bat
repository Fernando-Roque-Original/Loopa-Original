@echo off
chcp 65001 >nul
title VoiceStudio Local (debpalash/voicestudio) - Fabrica de Afiliados
cd /d "%~dp0"

if exist "%LOCALAPPDATA%\Programs\voicestudio\VoiceStudio.exe" (
    echo =====================================================================
    echo   VOICESTUDIO JA ESTA INSTALADO! ABRINDO APLICATIVO...
    echo =====================================================================
    start "" "%LOCALAPPDATA%\Programs\voicestudio\VoiceStudio.exe"
    exit /b 0
)

if exist "VoiceStudio-Setup.exe" (
    echo =====================================================================
    echo   INSTALANDO VOICESTUDIO A PARTIR DO INSTALADOR LOCAL...
    echo =====================================================================
    VoiceStudio-Setup.exe /S
    if exist "%LOCALAPPDATA%\Programs\voicestudio\VoiceStudio.exe" (
        start "" "%LOCALAPPDATA%\Programs\voicestudio\VoiceStudio.exe"
    )
    exit /b 0
)

echo =====================================================================
echo   BAIXANDO E INSTALANDO VOICESTUDIO (https://voicestudio.sh)
echo =====================================================================
powershell -NoProfile -ExecutionPolicy Bypass -Command "irm https://voicestudio.sh/install.ps1 | iex"
pause
