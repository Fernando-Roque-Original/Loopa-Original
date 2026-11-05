@echo off
REM Duplo clique: abre o Publicador Seguro e mostra o status do Escudo Anti-Ban
cd /d "%~dp0"
.venv\Scripts\python.exe publicar.py %*
pause
