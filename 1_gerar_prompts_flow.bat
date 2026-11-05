@echo off
REM Duplo clique: gera roteiros + PROMPTS_FLOW.txt (gratis) para os produtos "novo"
cd /d "%~dp0"
.venv\Scripts\python.exe fabrica.py --flow %*
explorer "saida\flow"
pause
