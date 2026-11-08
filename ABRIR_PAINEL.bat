@echo off
chcp 65001 >nul
REM Duplo clique: abre a Central Simples da Fabrica de Afiliados no navegador.
cd /d "%~dp0"

if not exist ".venv\Scripts\python.exe" (
  echo [!] Ambiente Python nao encontrado. Rodando a instalacao primeiro...
  call instalar.bat || exit /b 1
)

REM Se uma Central antiga ja estiver aberta na porta 8765, ela e fechada para
REM carregar a versao nova (os seus arquivos e videos nao sao afetados).
for /f "tokens=5" %%p in ('netstat -ano ^| findstr /r /c:"127.0.0.1:8765 .*LISTENING" /c:"0.0.0.0:8765 .*LISTENING"') do (
  echo Fechando a Central antiga - processo %%p
  taskkill /PID %%p /F >nul 2>&1
)

echo ==============================================================
echo   Central da Fabrica de Afiliados
echo   PC:      http://127.0.0.1:8765
echo   Mantenha esta janela aberta enquanto usa a Central.
echo ==============================================================
.venv\Scripts\python.exe painel.py
pause
