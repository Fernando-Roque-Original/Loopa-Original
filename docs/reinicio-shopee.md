# Macro Shopee: começar pela home

Antes do passo 1, a reprodução completa confirma a aba **Live e Vídeo** na
janela ativa da Shopee. Ter um processo aberto ou qualquer raiz do pacote não
é suficiente. A home já correta não é encerrada nem recebe Voltar.

## Recuperação e proteção de conteúdo

A árvore precisa concordar em duas leituras antes de cada decisão. Se a tela
estiver carregada e fora da home, são permitidos até oito Voltar, sempre com
nova leitura antes de outro toque. Splash, árvore vazia e janela de outro
pacote não autorizam Voltar. Ao atingir o teto, há um relançamento com
NEW_TASK/CLEAR_TASK; uma reabertura via HOME também é limitada. O prazo total
padrão é de 45s. Nenhum relançamento dispensa a confirmação da home.

A intenção do launcher não é tratada como prova de reinício: seu efeito depende
da tarefa escolhida pelo Android. A condição de sucesso é a árvore observada.
Referência: [Intent no Android](https://developer.android.com/reference/android/content/Intent#FLAG_ACTIVITY_CLEAR_TASK).

Editor com campo de legenda, confirmação de salvar/descartar e alvos ambíguos
interrompem com motivo explícito. O operador resolve o rascunho antes de tentar
novamente. Não há descarte, salvamento ou confirmação automática de diálogo.

O ícone `tab_bar_button_video_and_live` e o texto `Live e Vídeo` podem aparecer
em regiões separadas da mesma aba, como no Redmi. `indiceAcionavel` identifica
se pertencem ao mesmo ancestral clicável. Dois alvos acionáveis diferentes
continuam sendo ambíguos; não se escolhe pela coordenada calibrada.

O passo `live_video` usa esse reconhecimento, toca o nó e exige a pós-condição
**Criar**. Mesmo calibrações antigas não autorizam fallback de coordenada nesse
passo. Falha interrompe a macro e o motivo acompanha o detalhe da postagem.

## Caminhos abrangidos

- `MacroEngine.reproduzir`: preparação única antes do primeiro passo.
- `Publicacao.executar`/retomada da fila: entram na mesma reprodução.
- `testarSelecaoGaleria` desde o início: exige a mesma home.
- Passo avulso do editor/calibrador: preserva a tela corrente.
- Diagnóstico `teste_album`: mantém a lista de álbuns já aberta.

Não há reinício durante uma macro em andamento. Outros aplicativos conservam
seu comportamento de abertura; não foi inventada uma âncora de home genérica.

## Arquivos desta continuação

| Arquivo | Mudança |
| --- | --- |
| `ReinicioShopee.kt` | Decisão pura entre aguardar, pronto, Voltar, relançar, preservar e ambiguidade. |
| `ShopeeAutoPosterService.kt` | Executa recuperação com limite/pós-condições, coleta só da janela ativa e prepara o teste de galeria. |
| `BoxDetector.kt` | Candidato registra o ancestral acionável para identificar uma única aba. |
| `MacroEngine.kt` | Prepara a home só na reprodução; live_video exige metadado e confirmação de Criar. |
| `Publicacao.kt` | Propaga motivo específico da falha ao detalhe da postagem. |
| `EnvioGemini.kt` e `EnvioGeminiTest.kt` | Envio no Compose identificado mesmo com clickable=false, com recusa de ambiguidade antes de armar envio. |
| `ReinicioShopeeTest.kt` | Decisões, splash, diálogos, editores, pacotes, limite e ícone/rótulo reais do Redmi. |
| `ReinicioShopeeDeviceTest.kt` | Opt-ins de recuperação real 3× e abertura Google a frio; sem geração/publicação. |
| `PrepararHomologacaoFlowDeviceTest.kt` | Cópia isolada com motor explícito, transação, referência atual e cancelamento de preparação incompleta. |
| `CotaGeminiDeviceTest.kt` | Preferências isoladas; persistência, prazo, indisponibilidade, expiração e liberação manual. |
| `RenderDeviceTest.kt` | Uma/três fotos, codecs, resolução, duração, laterais, contraste card/blur e legenda acima do centro. |
| `FlowDeviceTest.kt` | Fixa o motor sem mudar a preferência do usuário e exige montagem de 12s. |
| `MotionDesignELegendasTest.kt` | Preservação das palavras e separação de espaços, tabulação e quebra de linha. |
| Documentação | Arquitetura, Gemini, Flow, prompts, álbum e prompt de continuação atualizados. |

As alterações anteriores de cota, prompts, motion design e popup já estavam no
working tree. Não foram refeitas. A regex de palavras estava correta; a nova
cobertura de espaços não corresponde a uma correção do render.

## Reproduzir

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew \
  :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin \
  :app:assembleDebug :app:assembleDebugAndroidTest
adb -d install -r app/build/outputs/apk/debug/app-debug.apk
adb -d install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -d shell am instrument -w \
  -e class br.fabricaafiliados.autonomo.ReinicioShopeeDeviceTest \
  -e permitirNavegacaoShopee true -e permitirAberturaGoogle true \
  br.fabricaafiliados.autonomo.test/androidx.test.runner.AndroidJUnitRunner
```

O serviço precisa estar habilitado e a tela desbloqueada. O teste reconecta
somente o vínculo do serviço da Fábrica, preservando os demais serviços.
O atalho flutuante de acessibilidade da Fábrica deve estar ausente: no aparelho
ele reapareceu sobre **Criar**, recebeu o toque e desligou a acessibilidade.
Foi removido novamente somente esse atalho, mantendo o serviço habilitado.
Após instrumentação, confira também o vínculo: o runner encerra o processo alvo.

Não executar toda a suíte Android indiscriminadamente: testes legados de banco
podem limpar dados reais. Os testes novos não fazem publicação nem aprovam vídeos.

## Evidências em 20/11/2026

Redmi Note 8 (`ginkgo`, `1242de28`), Android 13, APK debug instalado.

- 110 testes JVM sem falhas/erros, recompilados com `--rerun-tasks`.
- Compilação do app e dos testes instrumentados aprovada.
- Recuperação real da biblioteca da Shopee repetida 3×: em todas, dois Voltar,
  home confirmada, `live_video` com `exigirMetadado=true` por TEXT/DESC e
  pós-condição Criar. Nenhuma seleção de mídia ou publicação nesse ensaio.
- 35 testes instrumentados selecionados passaram em 134,7s. Incluem cota,
  fila, agenda, galeria, sessões, render local, Flow e fechamento do vídeo.
- Render local de uma/três fotos: H.264/AAC, 1080×1920, vídeo de 9,666667s,
  áudio de 9,670s. Contraste do card >154 e do fundo <3; legenda branca acima
  do centro com >1700 pixels amostrados. Laterais não pretas. Quadros conferidos.
- Flow com clipes controlados: montagem de 12s terminou PRONTO sem aprovação,
  mantendo bloqueio do agendamento. Não consome geração do Google.
- O teste de abertura a frio confirmou o Flow; no Gemini encontrou inicialmente
  consentimento “Get started”. O dono autorizou esse toque para continuar a prova.

Resultados locais em `saida/validacao-2026-11-20/`: relatórios do Gradle/JUnit,
logcat, capturas e vídeos sintéticos. São ignorados pelo Git. Os números acima
não comprovam publicação nem identidade visual de uma nova geração remota.
O relançamento CLEAR_TASK após oito Voltar e o diálogo de rascunho têm cobertura
JVM; não foram provocados destrutivamente no aparelho de uso.

### Gemini a frio

Após a autorização do dono para Get started, o teste de abertura a frio de Flow
e Gemini passou (14,7s), sem enviar geração. A tentativa real seguinte confirmou
o anexo e o prompt, mas o seletor antigo exigia clickable=true no rótulo Send.
O dump real mostrou Send e o container assistant_robin_input_send_button_compose
habilitados, ambos não clicáveis. EnvioGemini resolve esse par por identidade e
sobreposição, recusa alvos separados e mantém a intenção persistida antes do toque.
Três testes JVM cobrem o caso do aparelho, ausência/desabilitação e ambiguidade.

### Ciclo real na conta corrigida

O dono corrigiu a conta do Gemini durante a validação. A automação foi pausada
com a acessibilidade da Fábrica suspensa e só retomou após ele avisar. Foi
comparado o identificador da conta antes/depois da abertura a frio; nenhum
seletor de conta foi acionado pela automação. O pedido anterior #131 ficou
preservado em RESULTADO com erro de retomada, sem novo envio na outra conta.

Na cópia #132, fonte #23, o executor abriu o Gemini a frio, anexou a foto,
preencheu o prompt, armou e enviou uma única solicitação, observou o resultado,
armou/baixou e montou o vídeo sem intervenção por etapa. A correção também
reconhece Show player controls além de Mostrar controles do player.

- Fonte: H.264/AAC, 720×1280, vídeo 10s/áudio 10,026667s.
- Final: H.264/AAC, 1080×1920, vídeo e áudio 10s (MediaStore 1002134965).
- Banco: PRONTO, aprovadaEm e horario nulos; conferência aberta automaticamente.
- Quadro final conferido: produto/mão e legenda maior acima do centro.
- A cópia de teste foi removida pela lixeira instrumentada depois da prova,
  mantendo o MP4 exportado e os dados originais do #23.

O aceite inicial Get started/Share ocorreu na preparação do ambiente. Na cópia
#132, na conta corrigida, não houve toque manual para gerar, baixar ou importar.
Não se esgotou a cota para provocar um aviso: o texto real de limite continua
pendente de captura. A persistência e o bloqueio por cota têm teste isolado.

### Flow real e limitação de primeira utilização

A cópia #133 foi preparada explicitamente para Flow, com duas cenas de 6s e
sem alternativa automática de motor. A abertura a frio criou/retomou o projeto
correto. Ao anexar a referência, o Flow exibiu o aviso de direitos de uso com
Cancelar/Concordo, em vez do seletor de arquivos. A sessão parou em PREPARAR,
sem envioArmadoEm em nenhuma cena e sem consumir geração. A decisão sobre
esse aviso foi solicitada ao dono. Não confundir essa parada com falha de
cota, arquivo perdido ou validação de duas gerações concluídas.
