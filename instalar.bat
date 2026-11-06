@echo off
cd /d "%~dp0"
echo == Criando ambiente Python (.venv) ==
python -m venv .venv || goto erro
call .venv\Scripts\python.exe -m pip install --upgrade pip
call .venv\Scripts\python.exe -m pip install -r requirements.txt || goto erro
if exist .venv\Scripts\scrapling.exe (
  echo == Instalando os componentes de captura do Scrapling ==
  call .venv\Scripts\scrapling.exe install
  if errorlevel 1 echo Aviso: o radar ainda funcionara por OpenGraph/API, mas a captura avancada do Scrapling nao foi instalada.
)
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
