@echo off
REM Duplo clique: monta os videos com os clipes baixados do Flow
cd /d "%~dp0"
.venv\Scripts\python.exe fabrica.py --montar %*
explorer "saida\flow"
pause
