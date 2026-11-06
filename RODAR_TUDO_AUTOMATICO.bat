@echo off
REM Duplo clique: roda a fabrica no modo seguro local (sem API paga)
cd /d "%~dp0"
echo ==============================================================
echo     INICIANDO PILOTO AUTOMATICO DA FABRICA DE AFILIADOS
echo ==============================================================
.venv\Scripts\python.exe automatico.py --modo zero-creditos --loop --limite 1 %*
echo.
echo Processo concluido!
pause
