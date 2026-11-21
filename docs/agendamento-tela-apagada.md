# Agendamento com a tela apagada

Com o bloqueio de tela em **Nenhum**, não é necessário deixar o Redmi ligado
nem desbloquear manualmente a cada horário. Quando há uma postagem aprovada,
agenda ativa e macro configurada, a Fábrica tenta acordar a tela antes da macro.
Acessibilidade e alarmes exatos precisam continuar habilitados no checklist.

O alarme reserva o executor de tela, abre uma Activity interna de preparação e
confirma `isInteractive=true` e ausência de Keyguard. Um bloqueio de deslizar
sem senha pode ser dispensado pela API do Android. Se houver PIN/padrão/senha
quando a tela estiver indisponível, a operação mantém a espera de desbloqueio
manual, com motivo explícito. Não muda a configuração de segurança do aparelho.

A tentativa de preparação tem prazo de 6s. Se o Android impedir a abertura ou
a tela não ficar acessível, a postagem vai para AGUARDA_DESBLOQUEIO em vez de
executar toques. A Activity não publica e não é exportada para outros apps.
A intenção interna é vinculada à solicitação vigente para rejeitar aberturas
atrasadas ou sem uma preparação real em andamento.

A reserva bloqueia Flow, Gemini, gravação e outras macros enquanto a publicação
prepara a tela e isola a mídia. Ao iniciar a macro, a mesma reserva transfere a
manutenção da tela para a execução. Há um teto de 15 minutos e liberação no
finally, também em falhas/cancelamento e destruição do serviço. A Fábrica não
força apagar a tela no fim: libera a manutenção e o tempo normal do Android
volta a valer. O alarme mantém a CPU por um trecho curto, limitado a 10s e
liberado assim que seu processamento termina.

A confirmação humana do vídeo continua obrigatória. PRONTO não entra na grade;
uma agenda pausada ou sem macro não passa a publicar por causa desse recurso.
Os passos da Shopee mantêm a validação da home e os seletores de acessibilidade.

## Implementação

- `DespertarAgenda.kt`: regra pura de disponibilidade, solicitação com prazo e
  Activity interna com turnScreenOn/showWhenLocked/requestDismissKeyguard.
- `ReservaTelaPublicacao.kt`: manutenção da tela com liberação explícita.
- `ShopeeAutoPosterService.kt`: reserva exclusiva, transferência para a macro
  e limpeza de energia inclusive na destruição do serviço.
- `Publicacao.kt`: prepara a tela antes da reserva SQL e do isolamento do vídeo;
  revalida a agenda e preserva os caminhos de conferência e falha.
- `FilaLocal.kt`/`AgendaReceiver`: tenta a publicação preparada antes de classificar
  a tela apagada como espera manual; CPU limitada durante o processamento.
- `AndroidManifest.xml`: Activity privada, sem entrada nos recentes.

## Validação no Redmi Note 8 / Android 13 (20/11/2026)

Naquela data, 114 testes JVM e 17 instrumentados selecionados passaram (para
comandos e suíte atuais com `-s SERIAL`, consulte [o guia de testes](testes.md)).
O teste de despertar usa alarme RTC_WAKEUP real com a tela comprovadamente apagada e percorre a mesma
rotina de decisão do AgendaReceiver e a preparação real de Publicacao.executar.
Banco Room e preferências são próprios do ensaio. Um URI inválido faz a operação
parar antes de alterar o MediaStore ou executar a macro; nenhuma publicação é feita.
O teste confirmou a tela ligada e sem bloqueio, retorno à conferência e reserva
liberada. Outro teste verificou exclusão concorrente e transferência da energia
até o finally de uma macro inexistente, que falha antes de abrir outro app.

O dumpsys confirmou zero wake locks ativos depois do ensaio. Os logs registraram
as aquisições e liberações da reserva de publicação. Esse teste não comprova
uma publicação real na Shopee nem homologação de outros fabricantes/versões.

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew \
  :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin \
  :app:assembleDebug :app:assembleDebugAndroidTest
adb -d install -r app/build/outputs/apk/debug/app-debug.apk
adb -d install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -d shell am instrument -w \
  -e class br.fabricaafiliados.autonomo.DespertarAgendaDeviceTest \
  -e permitirTesteDespertar true \
  br.fabricaafiliados.autonomo.test/androidx.test.runner.AndroidJUnitRunner
```

A instrumentação encerra o processo alvo: conferir/reconectar o serviço depois.
Não executar toda a suíte Android no banco real do usuário: há testes legados
com limpeza de tabelas. Evidências locais: `saida/validacao-2026-11-20/`, arquivos
`despertar-aparelho.txt`, `logcat-despertar.txt` e `build-despertar-final.txt`.
