@echo off
REM Duplo clique: gera video 100% gratis no PC (Foto + Zoom Ken Burns + Voz Neural PT-BR + Legendas Karaoke)
cd /d "%~dp0"
.venv\Scripts\python.exe fabrica.py --zero-creditos --loop %*
pause
