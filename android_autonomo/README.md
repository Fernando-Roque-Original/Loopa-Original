# Fábrica Shopee Autônoma

Projeto Android Studio em Kotlin, com fila Room e processamento no aparelho. O módulo usa o pacote `br.fabricaafiliados.autonomo`, separado do Fábrica Celular. O APK debug pode ser instalado junto do app atual.

## Compilar e testar

Abra esta pasta no Android Studio com JDK 17 e SDK 34. No Linux, a partir da pasta `android_autonomo`, rode:

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME="$HOME/Android/Sdk"
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

O teste de renderização usa imagem e áudio sintéticos no cache privado do Android. Rode `./gradlew :app:connectedDebugAndroidTest` com um aparelho de teste. Para escolher um aparelho quando houver mais de um transporte ADB, compile `:app:assembleDebugAndroidTest` e use `adb -s SERIAL install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`, seguido de `adb -s SERIAL shell am instrument -w br.fabricaafiliados.autonomo.test/androidx.test.runner.AndroidJUnitRunner`.

## Primeiro uso

1. Abra **Fábrica Shopee Autônoma**. Escolha Gemini ou um provedor OpenAI compatível (ex.: River), informe o modelo e use **Testar e salvar chave**. A validação faz uma geração pequena real. Para provedores OpenAI compatíveis, informe a base HTTPS incluindo o caminho compatível com `chat/completions`.
2. Abra os atalhos de acessibilidade, bateria, alarmes exatos, notificações, mídia e janela flutuante. A tela atualiza o checklist quando você volta das Configurações. Confirme o consentimento e conclua o setup.
3. Na Shopee, compartilhe um anúncio com a Fábrica. O link é gravado primeiro no Room. Extração dos dados públicos, triagem visual, narração e renderização rodam depois em WorkManager.
4. Instale no Android uma voz offline de português do Brasil. A produção exige uma foto que passe na triagem de demonstração com mãos e produto. Um anúncio com fotos de catálogo pode exigir outra mídia.
5. Quando o vídeo fica pronto, ele **não entra na agenda sozinho**: aparece em **Conferência**. Abra, compare o vídeo com as fotos de base e escolha aprovar, reprovar ou postar agora. Ao reprovar, você decide entre gerar outro com as mesmas fotos, usar outra foto aprovada como base ou descartar.
6. Só o que você aprovar recebe horário. Para publicar sozinho, grave uma macro da Shopee e escolha-a em **Publicação automática**. Sem macro escolhida, o horário apenas encaminha o vídeo para conferência manual. Você também decide se quer confirmar cada publicação ou se a macro executada já conta como publicada.
7. Para criar uma macro, escolha o app alvo no painel, grave toques ou rolagens e salve pelo botão flutuante. Em **Editar passos**, ajuste seletores, coordenadas, pausas ou insira passos de digitação e teste cada passo.

## O que já funciona sozinho e o que exige configuração

Depois de concluir o setup, o app mantém uma notificação permanente na gaveta e na tela de bloqueio com a quantidade de vídeos planejados para hoje e para os próximos dias. Ela se atualiza quando a fila muda, a cada meia hora e ao abrir o painel. Sem `POST_NOTIFICATIONS` concedida, o Android descarta a notificação em silêncio.

Conceder permissões e informar a chave **não** é suficiente para publicar sozinho. Faltam duas escolhas no painel:

- **A macro de publicação.** Sem escolhê-la, o horário apenas encaminha o vídeo para conferência. Publicar é irreversível e o app não cria esse caminho sozinho.
- **O modo de confirmação.** Desligado, a macro executada conta como publicada. Ligado, você confirma o desfecho.

Também é preciso que o anúncio traga ao menos uma foto aprovada na triagem, com mãos e produto. Anúncio só com foto de catálogo fica em erro e espera nova tentativa.

O [relatório de arquitetura e viabilidade](ARQUITETURA.md) detalha o que foi implementado, os testes e as condições de homologação.
