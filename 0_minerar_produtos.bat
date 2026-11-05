@echo off
REM Duplo clique: abre o minerador interativo de produtos
cd /d "%~dp0"
.venv\Scripts\python.exe minerar.py %*
pause
