@echo off
cd /d "%~dp0"
echo == Criando ambiente Python (.venv) ==
python -m venv .venv || goto erro
call .venv\Scripts\python.exe -m pip install --upgrade pip
call .venv\Scripts\python.exe -m pip install -r requirements.txt || goto erro
if not exist .env copy .env.example .env
if not exist fotos mkdir fotos
echo.
echo == PRONTO! Agora abra o arquivo .env e coloque sua GEMINI_API_KEY ==
pause
exit /b 0
:erro
echo Deu erro na instalacao.
pause
exit /b 1
