# Shopee Vídeo via USB no Linux Mint

A Central gera ou monta o MP4. Você revisa o vídeo, o produto e a legenda. A agenda envia o material aprovado via ADB ao Fábrica Celular, que usa o Serviço de Acessibilidade do Android para abrir a Shopee e salvar um rascunho. A publicação é feita por você no aplicativo da Shopee. Esse fluxo dispensa credenciais e APIs da Shopee.

## Instalação

Execute na raiz do repositório em **Projetos IA → FabricaAfiliados**.

```bash
./instalar.sh
```

No Mint, a produção local usa Python 3.12, FFmpeg e fontes DejaVu. A Central usa `xdg-open`, `xdg-user-dir` e `xclip` ou `xsel` no X11. Com Wayland, pode usar `wl-copy`. O navegador auxiliar para Flow/Studio usa Chrome ou Chromium, configurável com `FABRICA_CHROME`.

Para compilar o APK, instale o JDK 17, `zip` e as ferramentas do [Android SDK para Linux](https://developer.android.com/tools/sdkmanager). Execute na raiz do projeto.

```bash
sdkmanager "platforms;android-34" "build-tools;36.1.0"
./app_celular/build.sh
adb devices -l
adb install -r app_celular/dist/FabricaCelular.apk
```

O build procura o SDK em `ANDROID_HOME`, `ANDROID_SDK_ROOT` ou `~/Android/Sdk`. Preserve a chave e sua senha em `${XDG_DATA_HOME:-~/.local/share}/fabrica-afiliados/assinatura` para futuras atualizações do APK. Use `FABRICA_KS_DIR` para configurar outro diretório privado.

No Android 11 ou superior, autorize a depuração USB, abra **Fábrica Celular** e habilite o serviço em **Configurações → Acessibilidade**. Deixe a Shopee BR **3.85.37** com a sessão de afiliado pronta e conclua os avisos iniciais de câmera e galeria. Mantenha o telefone conectado, com a tela ligada e desbloqueada no horário. Use **Checar conexão do Android** na Central para verificar se o serviço está respondendo. Com mais de um dispositivo USB, defina `FABRICA_ADB_SERIAL` no `.env`.

## Usar a agenda pelo Wi-Fi

1. Conecte o PC e o Android à mesma rede. No Android, abra **Opções do desenvolvedor → Depuração sem fio → Parear dispositivo com código**.
2. No PC, execute `adb pair IP:PORTA_DE_PAREAMENTO` e digite o código temporário quando solicitado.
3. Execute `adb devices -l`. Se o telefone ainda não aparecer, use `adb connect IP:PORTA_DE_CONEXAO`, com a porta exibida na tela principal de **Depuração sem fio**.
4. Copie a primeira coluna da linha do telefone para `FABRICA_ADB_SERIAL` no `.env`. Reinicie a Central com `systemctl --user restart fabrica-afiliados.service` e clique em **Checar conexão do Android**. O diagnóstico deve mostrar **Wi-Fi · Android pronto**. Na tela inicial do Fábrica Celular, o primeiro passo passa a mostrar **Conectado ao PC via Wi-Fi (ADB)**.

No Mint com `avahi-utils`, use o nome estável `adb-…._adb-tls-connect._tcp` em `FABRICA_ADB_SERIAL` para localizar o mesmo Android quando o IP ou a porta mudar. Obtenha o nome em `avahi-browse -rt _adb-tls-connect._tcp`, usando a instância do seu aparelho seguida de `._adb-tls-connect._tcp`. Ao mudar de Wi-Fi, autorize a depuração na nova rede e conecte os dois aparelhos a ela. Se a rede não anunciar o aparelho, atualize `FABRICA_ADB_WIFI_ENDERECO` com o IP e a porta de conexão mostrados no Android e reinicie a Central.

Deixe a depuração sem fio ligada e mantenha a tela do celular ligada e desbloqueada na hora agendada. O fluxo usa o pareamento ADB do Android. [Guia oficial do ADB](https://developer.android.com/tools/adb#wireless).

## Central e agenda

Para manter a Central rodando automaticamente quando você entra na sessão do Linux, execute:

```bash
./instalar_agenda.sh
systemctl --user status fabrica-afiliados.service
```

Esse serviço abre a Central em [http://127.0.0.1:8765](http://127.0.0.1:8765). Para executar a Central em primeiro plano, pare o serviço com `systemctl --user stop fabrica-afiliados.service` e rode `./abrir_painel.sh`. O computador precisa estar ligado, com a Central rodando. Consulte os logs com `journalctl --user -u fabrica-afiliados.service`.

1. Gere ou monte o vídeo na Central.
2. Em **Revisar**, assista ao MP4, confira o produto, edite a legenda e aprove. Vídeos aprovados em versões anteriores precisam passar por essa etapa mais uma vez. Uma alteração posterior do MP4, do nome do produto ou da legenda exige nova aprovação.
3. Em **Publicar → Shopee Vídeo**, selecione data e hora e clique em **Agendar rascunho**. Se deixar o campo vazio, a Central ocupa o próximo horário livre entre **10h, 14h e 19h**, no fuso **America/Bahia**.
4. Acompanhe a **Agenda Shopee**. O Android abre a Shopee, seleciona o vídeo do álbum **FabricaUSB**, preenche a legenda, abre **Todos** no seletor, pesquisa por termos do título, confirma o nome completo do anúncio e aciona **Rascunhos**. Abra o rascunho, confirme produto, vídeo e rótulo e publique pelo app.

A fila sobrevive ao reinício da Central. Se o celular estiver indisponível no horário, a Central tenta por até **45 minutos**. O estado **Conferir** pausa novos envios. Nesse caso, confira no Android e escolha **Confirmei o rascunho** ou **Conferi e não há rascunho** antes de seguir. A versão mapeada da Shopee é verificada antes de cada envio e mudanças de tela podem interromper o fluxo. Atualize o mapeamento da macro e recompile o APK ao validar uma nova versão.

## Calibrar áreas de toque pelo PC

Em **Publicar → Agenda Shopee**, clique em **Calibrar áreas de toque**. Navegue na Shopee do celular até o botão desejado, capture a tela na Central, escolha a função e arraste um retângulo dentro do botão ou campo. Salve a zona. Você pode marcar só as etapas que precisam de ajuste e remover cada zona pelo mesmo menu.

Nos próximos rascunhos, os toques calibrados variam dentro da interseção entre o retângulo e o elemento identificado na Shopee. O aplicativo para se o elemento não for identificado ou estiver fora da área. No passo **Adicionar o produto aprovado**, continua valendo a confirmação pelo nome do produto. As pausas e rolagens variam em pequenos intervalos, preservando o tempo necessário para carregar a tela.

## Validação

```bash
.venv/bin/python -m unittest discover -s tests
```

O teste físico usa um Redmi Note 8 com Android 13 e verifica a conexão USB, o retorno do Serviço de Acessibilidade e a recusa de um MP4 cujo checksum diverge do pedido. O primeiro rascunho real deve ser validado com um vídeo aprovado pelo operador.
