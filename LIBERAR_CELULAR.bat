@echo off
chcp 65001 >nul
REM Libera o celular (mesma rede de casa) a abrir a Central na porta 8765.
REM Precisa ser executado COMO ADMINISTRADOR (botão direito > Executar como administrador).
REM O que ele faz: cria UMA regra no Firewall do Windows permitindo conexões na porta 8765,
REM só de aparelhos da rede local (LocalSubnet). Para desfazer: rode com o parâmetro "remover".

net session >nul 2>&1
if errorlevel 1 (
  echo.
  echo  [!] Abra este arquivo com o botao direito ^> "Executar como administrador".
  echo.
  pause
  exit /b 1
)

if /i "%~1"=="remover" (
  netsh advfirewall firewall delete rule name="Fabrica de Afiliados - Central 8765" >nul
  echo Regra removida. O celular nao acessa mais a Central.
  pause
  exit /b 0
)

netsh advfirewall firewall delete rule name="Fabrica de Afiliados - Central 8765" >nul 2>&1
netsh advfirewall firewall add rule name="Fabrica de Afiliados - Central 8765" dir=in action=allow protocol=TCP localport=8765 remoteip=localsubnet profile=any
echo.
echo  Pronto! Agora no celular (na mesma rede de casa) abra o endereco que aparece
echo  no cartao "Shopee Video" da Central, por exemplo: http://192.168.1.15:8765/celular
echo.
pause
