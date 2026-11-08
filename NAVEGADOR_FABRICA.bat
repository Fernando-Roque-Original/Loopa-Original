@echo off
chcp 65001 >nul
REM Abre o "Navegador da Fabrica": um Chrome com perfil separado (seus logins ficam salvos nele)
REM que a Central e o assistente conseguem controlar (porta 9222, so no seu PC).
REM 1a vez: entre no Google (Flow) e no TikTok e instale a extensao da Fabrica
REM        (chrome://extensions > Modo do desenvolvedor > Carregar sem compactacao > pasta extensao_chrome).
cd /d "%~dp0"
set "PERFIL=%LOCALAPPDATA%\FabricaAfiliados\perfil_chrome"
if not exist "%PERFIL%" mkdir "%PERFIL%"
set "CHROME=%ProgramFiles%\Google\Chrome\Application\chrome.exe"
if not exist "%CHROME%" set "CHROME=%ProgramFiles(x86)%\Google\Chrome\Application\chrome.exe"
if not exist "%CHROME%" set "CHROME=%LOCALAPPDATA%\Google\Chrome\Application\chrome.exe"
if not exist "%CHROME%" (
  echo [!] Nao encontrei o Google Chrome instalado.
  pause
  exit /b 1
)
start "" "%CHROME%" --user-data-dir="%PERFIL%" --remote-debugging-port=9222 --remote-allow-origins=http://127.0.0.1:9222 --no-first-run --no-default-browser-check "https://labs.google/fx/tools/flow" "https://www.tiktok.com/tiktokstudio/upload" "chrome://extensions"
echo Navegador da Fabrica aberto. Pode fechar esta janela.
timeout /t 3 >nul
