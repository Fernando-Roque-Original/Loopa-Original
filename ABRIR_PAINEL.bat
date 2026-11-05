@echo off
REM Duplo clique: abre o Painel Studio Web no seu navegador
cd /d "%~dp0"
echo Iniciando o Painel Studio da Fabrica de Afiliados...
.venv\Scripts\python.exe painel.py
pause
