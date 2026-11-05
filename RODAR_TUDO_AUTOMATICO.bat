@echo off
REM Duplo clique: roda a fabrica inteira 100% no piloto automatico
cd /d "%~dp0"
echo ==============================================================
echo     INICIANDO PILOTO AUTOMATICO DA FABRICA DE AFILIADOS
echo ==============================================================
.venv\Scripts\python.exe automatico.py %*
echo.
echo Processo concluido!
pause
