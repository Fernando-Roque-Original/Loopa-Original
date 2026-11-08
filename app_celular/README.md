# Fábrica Celular (app Android)

Para o fluxo de rascunhos da Shopee via USB no Linux Mint, use `./app_celular/build.sh`
e siga o [guia Shopee USB](../docs/SHOPEE_USB_LINUX.md).


Companheiro da **Central** (servidor Python no PC, porta 8765). O app:

1. encontra a Central na rede Wi‑Fi de casa e pareia com um código de 6 dígitos;
2. sincroniza a fila de vídeos aprovados a cada ~15 min (e quando você abre o app) e salva cada MP4 na galeria, em **Filmes/FabricaAfiliados** (`Movies/FabricaAfiliados`), para o app da Shopee conseguir escolher;
3. automatiza a postagem nos apps da **Shopee** (`com.shopee.br`) e do **TikTok** (`com.zhiliaoapp.musically` ou `com.ss.android.ugc.trill` — o que estiver instalado) com um serviço de acessibilidade no esquema **“grava uma vez, repete muitas”**. Há uma macro separada para cada rede.

## Instalação

**Pelo próprio celular (mais fácil):** com o celular no mesmo Wi‑Fi do PC e a Central aberta, abra no navegador do celular:

```
http://<IP-do-PC>:8765/m/app.apk
```

Baixe o arquivo e toque nele para instalar. O Android vai pedir para liberar **“Instalar apps desconhecidos”** para o navegador (Configurações → Apps → Chrome → Instalar apps desconhecidos → Permitir). Depois volte e instale.

**Pelo cabo (adb):**

```
adb install -r "app_celular\dist\FabricaCelular.apk"
```

Ao abrir pela primeira vez, permita as **notificações** (são usadas para avisos e para o botão “Parar gravação”).

## Parear com a Central

1. No PC, abra a Central e gere o código de pareamento (6 dígitos).
2. No celular, toque em **Procurar Central**. O app testa os endereços da sua rede (ex.: 192.168.1.1 a 254) na porta 8765.
3. Escolha a Central encontrada e digite o código.

Se não encontrar, toque em **Digitar endereço da Central** e informe o IP do PC (ex.: `192.168.0.10`). No **emulador Android**, o PC é `10.0.2.2`.

Se a Central deixar de aceitar o celular (erro 401), o app desfaz o pareamento e avisa por notificação — é só parear de novo.

## Ativar o serviço de acessibilidade

Toque em **Ativar acessibilidade** → procure **Fábrica Celular** (às vezes em “Apps instalados” / “Serviços baixados”) → ative.

> No Android 13 ou mais novo, apps instalados fora da Play Store podem aparecer como **“Configuração restrita”**. Nesse caso: Configurações → Apps → Fábrica Celular → menu **⋮** (canto superior) → **Permitir configurações restritas**. Depois ative a acessibilidade normalmente.

## Ensinar a postagem (“Aprender Shopee” / “Aprender TikTok”)

Cada rede tem a sua própria gravação (macro). O passo a passo abaixo é o da Shopee; o do TikTok vem logo depois.

Faça isso uma vez (ou de novo, se a Shopee mudar as telas). Antes, sincronize para ter pelo menos um vídeo da fila no celular — ele vira o “vídeo de referência”.

1. Toque em **Aprender Shopee** e em **Começar**. O app copia a legenda do vídeo de referência, abre a Shopee na tela inicial e mostra um botão vermelho flutuante **“■ Parar gravação”** (dá para arrastar).
2. Na Shopee, faça a postagem normalmente, com calma:
   - **Eu** → **Shopee Vídeo** → **+**
   - escolha o **vídeo mais recente** da galeria (o primeiro da lista)
   - toque no campo de **legenda** e **cole** a legenda
   - **adicione o produto**: pesquise pelo termo de busca mostrado nas instruções e selecione o produto
   - toque em **Salvar rascunho** (recomendado) — ou Publicar, se preferir
3. Toque em **“■ Parar gravação”** (ou no botão da notificação).

O app mostra a lista de passos gravados. Ali você pode:

- **Excluir** passos errados (toques sem querer);
- marcar um passo como **{LEGENDA}** ou **{BUSCA}** manualmente (o app já tenta detectar sozinho: quando o texto digitado é igual ou contém a legenda/termo de busca do vídeo de referência, ele vira variável);
- escolher se, no final, a Central deve ser avisada como **RASCUNHO** ou **PUBLICADO** (o app deduz pelo último botão tocado).

### TikTok

Toque em **Aprender TikTok** → **Começar** e faça a postagem no TikTok: **+** → **Carregar/Galeria** → vídeo **mais recente** → **Avançar** → cole a legenda na descrição → (opcional) adicione o link/produto.

> **Importante:** durante a gravação, abra **“Mais opções”** / **“Configurações avançadas”** e ligue **“Conteúdo gerado por IA”**. Só o que você fizer na gravação é repetido depois.

Termine em **“Rascunhos”/“Salvar rascunho”** (recomendado) ou **“Publicar”** e toque em **“■ Parar gravação”**. O app registra qual pacote do TikTok foi usado.

As macros ficam salvas em JSON no armazenamento interno do app (`macro_shopee.json`, `macro_tiktok.json`; uma `macro.json` de versões antigas é lida como a macro da Shopee).

## Postar

- **Postar o próximo na Shopee** / **Postar o próximo no TikTok**: pega o próximo vídeo baixado que ainda está pendente naquela rede, recria o arquivo na galeria para que ele seja o **mais recente**, copia a legenda, abre a Shopee e repete os passos. Cada passo espera até 15 s o elemento aparecer (rola a tela uma vez se não achar). Se algo der errado, para e avisa **“Parei no passo N: …”** e informa `erro` à Central (com a `plataforma` certa). Também dá para tocar em um vídeo da fila e escolher **Postar na Shopee** ou **Postar no TikTok**. A fila mostra o status de cada vídeo em cada rede.
- **Postagem automática** (desligada por padrão): depois de cada sincronização, posta cada vídeo novo **primeiro na Shopee e depois no TikTok**, **um de cada vez**, no máximo **“Máximo por dia”** (padrão 3) **em cada rede**. A opção **“Postar no TikTok também”** (ligada por padrão) permite deixar o TikTok de fora. Redes sem macro gravada ou sem o app instalado são puladas. A postagem roda **só com a tela ligada e desbloqueada**. Se o celular estiver bloqueado, aparece a notificação **“Toque para postar”**. Uma rede que deu erro num vídeo não é repetida sozinha (as outras seguem normalmente).

Durante a postagem não mexa no celular. Para interromper, use **Parar postagem** na notificação.

## Privacidade e segurança

- O serviço de acessibilidade **só recebe eventos dos apps da Shopee e do TikTok** (`android:packageNames` com os três pacotes na configuração) e o código também descarta qualquer evento de outro pacote. A gravação aceita só o app da rede escolhida, e cada macro só age nos pacotes da sua própria rede.
- Ele **só grava** quando você toca em “Aprender”, e só dentro do app escolhido. Fora da gravação, os eventos são ignorados.
- Ele **só age** (toques/texto) quando você manda postar ou com a postagem automática ligada, e só em janelas do app daquela rede.
- Senhas nunca são gravadas. Nada é enviado para a internet: o app só conversa com a Central na sua rede local.
- A macro apenas repete o que você gravou: se você gravou “Salvar rascunho”, ela salva rascunhos.

## Compilar (offline, sem Gradle)

Requisitos já instalados: Android SDK (`platforms\android-36`, `build-tools\36.1.0`) e JDK 26.

```
powershell -ExecutionPolicy Bypass -File "app_celular\build.ps1"
```

Saída: `app_celular\dist\FabricaCelular.apk` (assinado com `app_celular\fabrica.keystore`, criado na primeira vez — alias `fabrica`). A senha **não fica no código**: vem de `$env:FABRICA_KS_PASS` ou do arquivo local `app_celular\keystore.senha` (criado com uma senha aleatória na primeira vez). O keystore, a senha e os APKs ficam **fora do git** (`.gitignore`). Guarde os dois num backup: atualizações precisam da mesma assinatura.

Estrutura: código Java puro em `src\br\fabricaafiliados\celular\` (sem AndroidX/Kotlin), recursos em `res\`, ícone gerado por `ferramentas\gerar_icone.py` (Pillow).

## Apps falsos para teste (somente emulador)

`teste_shopee_falsa\` contém um app de mentira que usa o pacote da rede social **apenas para testar no emulador** a gravação/repetição (nunca instale num celular que tenha a Shopee/TikTok de verdade — o pacote é o mesmo):

```
powershell -ExecutionPolicy Bypass -File "app_celular\teste_shopee_falsa\build_teste.ps1"
powershell -ExecutionPolicy Bypass -File "app_celular\teste_shopee_falsa\build_teste.ps1" -Pacote com.zhiliaoapp.musically -Saida dist\TikTokFalso.apk
```

Cada “Salvar rascunho”/“Publicar” do app falso grava uma linha em `files/acoes.jsonl` e no log (`adb logcat -s ShopeeFalsa`).

## Limitações conhecidas

- A automação depende das telas da Shopee e do TikTok. Se um desses apps mudar, grave de novo em “Aprender”.
- O TikTok costuma ter ids de tela ofuscados e mostrar avisos/pop-ups variáveis; a repetição pode parar num passo (“Parei no passo N”) e pedir uma nova gravação com mais frequência que a Shopee.
- Se a Shopee abrir o **seletor de fotos do sistema** (outro app) em vez da galeria própria, esse passo não é gravado (o serviço só observa a Shopee). Nesse caso será preciso escolher o vídeo manualmente.
- No Android 14+, dê à Shopee acesso a **todas** as fotos e vídeos; com “acesso parcial” os vídeos novos não aparecem na galeria dela.
- Se o app for reinstalado, os vídeos baixados antes podem não ser reconhecidos (o Android deixa de considerá-los “do app”) e serão baixados de novo.
- A sincronização em segundo plano roda no máximo a cada 15 min (limite do Android) e pode atrasar com economia de bateria.
