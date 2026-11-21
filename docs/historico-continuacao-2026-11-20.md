# Histórico de continuação — até 20/11/2026

> Registro histórico preservado. Branches, comandos, limites e instruções abaixo
> descrevem entregas anteriores; não são orientações operacionais atuais.
> Para retomar o projeto, leia [o contexto atual](../PROMPT_CONTINUACAO.md).

ATUALIZAÇÃO — AGENDAMENTO COM TELA APAGADA, 20/11/2026

O dono removeu o bloqueio de tela e pediu despertar automático no horário.
Implementado e validado no Redmi Note 8/Android 13, sem publicar durante o ensaio.
Leia docs/agendamento-tela-apagada.md. Preservar as alterações anteriores e não
fazer commit/push sem pedido.

- AgendaReceiver chama Publicacao mesmo com display apagado quando há macro.
- Publicacao reserva exclusivamente a tela no serviço, desperta/confere antes
  da reserva SQL e do isolamento. Agenda pausada é revalidada antes de executar.
- DespertarAgendaActivity privada usa setTurnScreenOn/setShowWhenLocked e
  requestDismissKeyguard somente para bloqueio não seguro. Prazo de 6s;
  senha exigida ou falha mantém AGUARDA_DESBLOQUEIO com motivo.
- ReservaTelaPublicacao mantém a tela ligada até o finally da macro (teto 15min),
  bloqueia outros usos da tela e libera energia nas falhas/cancelamento/destruição.
  O alarme tem wake lock parcial curto, também liberado no finally.
- 114 testes JVM e 17 instrumentados selecionados passaram. Teste opt-in de
  alarme real/tela apagada usa Room/prefs próprios e para antes de tocar na Shopee.
  Verificado zero wake locks ativos ao terminar. Reativar acessibilidade após
  instrumentação. Não rodar indiscriminadamente os testes Android legados.

--- ATUALIZAÇÃO ANTERIOR ---

ATUALIZAÇÃO ATUAL — 20/11/2026, continuação da abertura a frio/motion design

Esta atualização prevalece sobre checkpoints e ordens antigas abaixo.
Não fazer commit nem push sem solicitação. Preservar as alterações existentes.

- Antes do primeiro passo, MacroEngine.reproduzir chama reiniciarAplicativo
  para a Shopee. A janela ativa precisa confirmar Live e Vídeo por metadados.
  Ícone e texto da aba compartilham indiceAcionavel; não são dois alvos.
- Até oito Voltar são observados individualmente; há um CLEAR_TASK e reabertura
  via HOME limitados. Nunca navegar durante splash nem em outro pacote.
  Editor/diálogo de rascunho e alvos ambíguos interrompem preservando o estado.
- O clique live_video usa nó acessível e exige a pós-condição Criar. O teste
  completo de galeria usa a mesma home; passo avulso e teste_album não reiniciam.
  Publicacao/FilaLocal chegam pela mesma reprodução; falhas guardam o motivo.
- RenderDeviceTest agora mede H.264/AAC, 1080×1920, 9,5–10s, laterais sem barras,
  nitidez do card em relação ao blur e legenda branca acima do centro. Testa
  uma e três fotos. A textura sintética permite distinguir card e fundo.
- FlowDeviceTest fixa motor=flow sem mudar preferências e exige final de 12s.
  CotaGeminiDeviceTest usa SharedPreferences exclusivas para não bloquear a conta.
- ReinicioShopeeDeviceTest tem opt-ins de navegação sem publicação e de abertura
  a frio sem gerar. A instrumentação reconecta a acessibilidade sem suprimir
  serviços. Não usar a suíte Android inteira: testes legados limpam o banco real.
- 110 testes JVM com --rerun-tasks e 35 instrumentados selecionados passaram.
  Render local de uma/três fotos e Flow de 12s validados. Recuperação da home
  Shopee passou 3×, com dois Voltar e passo 1 por metadado em cada repetição.
  Abertura a frio dos dois apps validada. Após o dono corrigir a conta, o ciclo
  real Gemini #132 terminou PRONTO: fonte 720×1280/10s, final 1080×1920/10s com
  áudio e sem aprovação/horário; cópia removida preservando MP4. A conta foi
  comparada antes/depois da abertura a frio sem acionar seletor de conta.
  #131 é a sessão da conta anterior, preservada sem reenvio.
  A cópia Flow #133 parou em PREPARAR no aviso de direitos de imagem; não
  armar/envio nem repetir geração sem observar a sessão. Resultado final em
  docs/reinicio-shopee.md. Não estender autorização para compra/assinatura.
- O atalho accessibility_button_targets do próprio app reapareceu sobre Criar
  e desligava o serviço; foi removido novamente, mantendo a acessibilidade.
- Leia docs/reinicio-shopee.md para resultados finais, limites e comandos.
  Evidências desta rodada: saida/validacao-2026-11-20/ (ignorado pelo Git).
- EnvioGemini.kt/EnvioGeminiTest.kt corrigem o Send do Compose não clicável;
  GeminiAutomatico aceita Show player controls e Mostrar controles do player.
  O preparador opt-in aceita motorHomologacao=gemini/flow, com um motor por
  ensaio, transação e fotos/roteiro já preparados; não exige prompt Kinetic antigo.
- CotaGemini, MotionDesignLocal, PopupTrabalhoOverlay e alterações da rodada
  anterior estavam no working tree. Não tratá-las como código novo desta sessão.
  Flow pede 2×6s e monta 12s; Gemini mantém 10s; local mantém 9,67s.

--- CHECKPOINT ANTERIOR ---

CORREÇÃO POSTERIOR — 20/11/2026: Publicar Imediatamente na conferência
recusava PRONTO. Agora a confirmação humana passa aprovarNaConferencia=true;
Publicacao.reservar usa aprovarEIniciarPublicacao (PRONTO → EXECUTANDO com
aprovadaEm) numa operação atômica. Agenda mantém aprovação prévia obrigatória.
PublicarAgoraDeviceTest usa banco em memória para testar aprovação explícita,
disparos concorrentes, agendamento e cancelamento, sem publicar na Shopee.

ATUALIZAÇÃO PRIORITÁRIA — 20/11/2026

O Flow autônomo foi implementado e homologado no Redmi Note 8/Android 13 com
Google Flow 1.620.2. Leia `docs/google-flow-celular.md`,
`docs/homologacao-flow-autonomo.md` e `docs/meta-flow-autonomo.md` antes de agir.
O texto abaixo desta atualização registra checkpoints históricos e pode descrever
um modo guiado que já foi substituído.

- Trabalhe somente na pasta atual do projeto; não mover para Documentos.
- Linux Mint/Bash, JDK 17, Android SDK em ~/Android/Sdk; nada de Windows/PowerShell.
- Branch sem-api-celular; commits pequenos em português e push para novo.
- Google Flow opera no próprio celular, sem API: projetos estáveis por cena,
  foto com ID/hash, Animar, prompt, Veo 3.1 Lite, 9:16/x1, espera real,
  download original, captura do MediaStore, validação e montagem FFmpeg/TTS.
- Intenção é gravada ANTES de Gerar/Baixar. Na dúvida, observar; nunca repetir
  pedido incerto. Falha explicitamente reembolsada permite uma tentativa extra,
  com projeto -T2 e histórico. Duas falhas param a sessão.
- Foto/vídeo não são escolhidos por posição arbitrária nem por arquivo mais recente.
- Acessibilidade coordena Flow e Shopee no mesmo executor; lixeira cancela a sessão.
- A geração automática acaba em PRONTO, sem aprovação nem horário. Nunca aprovar
  vídeos ou publicar em testes. Teste Flow termina aguardando conferência humana.
- Homologação #112: duas cenas reais, retomada após atualização do APK, downloads
  distintos, vídeo 1080×1920/10,6 s com áudio/legendas. Fonte: cópia isolada dos dados
  já preparados do anúncio #106; não houve escolha de foto/clique Gerar/importação
  manual durante esse ciclo. A cópia #112 foi removida pela lixeira após a prova,
  preservando o vídeo exportado. #106 permanece como anúncio real para conferência.
- #105: Google retornou duas falhas reembolsadas; na segunda apareceu falha ao gerar
  áudio. O app parou e não deve tentar indefinidamente. Não comprar créditos/plano.
- 69 testes JVM; quatro instrumentados de sessão/remoção. NÃO rodar toda a suíte
  Android: testes legados de conferência/resumo limpam o banco real do usuário.
- `PrepararHomologacaoFlowDeviceTest` exige opt-in explícito e usa créditos reais;
  seu sucesso só comprova preparação, não conclusão de geração. Não executar por padrão.
- Logs, vídeos, capturas e cópias do banco estão ignorados em saida/flow-autonomo/.
  Nunca commitar banco, tokens, contas, capturas pessoais nem mídia gerada do usuário.
- Confira git status/log antes de retomar. Aguarde as próximas ordens do usuário;
  não recrie o modo guiado nem repita gerações para refazer uma prova já registrada.

--- CHECKPOINTS HISTÓRICOS ---

META ATIVA CORRIGIDA PELO USUÁRIO EM 19/11/2026:
Google Flow deve fazer tudo sozinho no Android, como antes. Leia primeiro
`docs/meta-flow-autonomo.md`. A versão guiada atual é incompleta: automatizar
anexo da foto, configuração, geração, espera, download e associação das cenas,
além da montagem já existente. Não pedir operação manual por cena no caminho
automático nem declarar a meta concluída com preenchimento de prompt ou testes
de montagem com clipes controlados. Preservar a aprovação humana final antes
do agendamento/postagem. Esta definição prevalece sobre a descrição histórica
do modo guiado abaixo.

ATUALIZAÇÃO DE 19/11/2026 — houve novo trabalho depois do checkpoint abaixo.
Leia primeiro `docs/google-flow-celular.md` e confira `git log`/`git status`.

- Corrigido o link curto móvel da Shopee que usa CONFIG.httpUrl em JavaScript.
  O compartilhamento e a extração foram testados com anúncio real do aparelho.
- Adicionada lixeira: marca CANCELADO, libera horário, cancela workers e oculta
  o item da fila. Preserva o vídeo exportado. Recompartilhar permite nova produção.
- Corrigida a confusão entre o símbolo ° de 200°C e emojis.
- Google Flow no próprio celular integrado como modo inicial, com alternativa
  local no painel. Pacote por anúncio: foto, prompts de duas cenas, preenchimento
  assistido da UI nativa, importação explícita e montagem FFmpeg/TTS/legendas.
  A referência e o botão Gerar no Google Flow são operados pelo usuário.
  Não há automação integral da geração/download nem API privada do Google.
- Estados novos: AGUARDANDO_FLOW e MONTANDO_FLOW. A montagem termina em PRONTO,
  sem aprovação e sem horário. O teste completo aleatório informa que aguarda
  cenas quando Flow está selecionado; o checkpoint de 127,3 s abaixo é histórico
  e corresponde ao modo local anterior.
- Validação atual: 60 testes JVM e 3 instrumentados aprovados. Montagem do Flow
  testada com duas amostras controladas via worker real, exportação e bloqueio
  de agendamento sem aprovação. Nenhuma geração Google foi disparada no teste.
- Dois anúncios reais que falhavam chegaram a AGUARDANDO_FLOW. A versão foi
  instalada e o preenchimento do prompt no Google Flow foi conferido.

O restante deste documento descreve o checkpoint anterior e suas restrições.

---

Você vai continuar o projeto FabricaAfiliados. Primeiro leia este contexto e
os arquivos indicados. Na sua primeira resposta, confirme brevemente o
entendimento e **aguarde minhas ordens antes de alterar código ou operar o celular**.

Projeto atual:
- Pasta única de trabalho: `/mnt/5FB3C7701CABB9B3/Projetos IA/FabricaAfiliados`.
  Não crie nem use outra cópia em Documentos.
- Linux Mint, Bash, JDK 17, Android SDK em `$HOME/Android/Sdk`.
- Repositório Android nativo Kotlin; o módulo está em `app/`, na raiz.
- Branch `sem-api-celular`, remote de entrega `novo`:
  `git@github.com:pedrond654/FabricaAfiliados-Android.git`.
- Postagem pela interface da Shopee, sem API da Shopee. A geração de conteúdo
  conserva o provedor de IA configurado no app; não substitua a configuração.
- App `br.fabricaafiliados.autonomo`; Shopee `com.shopee.br`.
- Redmi Note 8 Android 13 por USB, serial confirmado `1242de28`.
  Reconfira com `adb devices -l`; endereços/portas Wi-Fi antigos não são permanentes.
- Vídeos de uso precisam de conferência humana antes do agendamento. Testes
  devem usar `modoTesteSeguro=true` e encerrar antes de Postar.

Último trabalho concluído:
1. Diagnóstico no aparelho mostrou que uma calibração antiga do álbum usava
   `tv_folder_name`, ID de todos os álbuns, e escolhia FabricaUSB em vez de
   FabricaAfiliados. Agora exige nome exato e aplica essa proteção também às
   calibrações antigas, preservando suas medidas/templates.
2. `GaleriaHelper` agora compara URIs pelo ID, valida o dono e a pasta do alvo,
   confere que o álbum tem somente a mídia correta e restaura pendentes com
   `MediaStore.MATCH_INCLUDE`. Não oculta vídeos de outras pastas de Movies.
3. A seleção confere o título do álbum, `rv_gallery`, ancestralidade e uma única
   miniatura `ll_check`; recusa ambiguidade. Após o clique, exige `check=1` e
   `Próximo (1)` nos IDs `tv_pick_top_next` ou `tv_pick_next`.
4. O rótulo de conteúdo gerado por IA foi corrigido: o switch em Canvas é
   localizado por cor/formato na região ancorada no título e na descrição
   acessíveis. Só toca se estiver cinza, confirma o verde e mantém ligado ao
   repetir. A coordenada antiga atingia outra opção após o produto ser adicionado.
5. Há screenshots de evidência após a seleção e após ativar o rótulo. A cascata
   geral do detector e as métricas FabricaLog/FabricaAuto foram preservadas.

Commits de código:
- `249a59e` Corrija a identidade do álbum em calibrações antigas
- `4f21030` Valide o vídeo isolado e restaure a visibilidade do álbum
- `09fbc01` Ative e confira o rótulo de conteúdo gerado por IA
- `658fdf4` Confira o marcador e os dois botões de avanço da galeria
Consulte `git log` para o registro de documentação e o estado atual do checkout.
Mantenha commits pequenos, em português, e não inclua chaves, bancos ou mídias
pessoais no Git. Faça push somente dentro do escopo de uma ordem minha.

Validação de 19/11/2026:
- 54 testes unitários aprovados e APK debug compilado e instalado.
- `GaleriaHelperDeviceTest`: 1 teste aprovado no aparelho.
- Teste completo seguro aprovado em 127,3 s, 17/17 boxes detectados,
  vídeo 1080×1920 de 9,67 s com áudio.
- Postagem 23, URI `content://media/external_primary/video/media/1002134853`,
  nome real `FAB-23 (3).mp4`, selecionado por ACCESSIBILITY_ID em
  `[168,237][267,336]`; screenshot comparado ao vídeo exportado.
- Rótulo de IA confirmado verde; carrinho validado pelo mecanismo existente.
- Banco: CONFERIR_PUBLICACAO, publicacaoObservada=0; nenhum clique em Postar.
  Isso não comprova publicação nem rascunho salvo.
- Nove outros vídeos ocultados e depois restaurados, total final dez visíveis.

Leia `docs/galeria-e-rotulo-ia.md` para diagnóstico, testes e limites observados.
Evidências locais, ignoradas pelo Git: `saida/diagnostico_galeria/`, especialmente
`final-video-selecionado.png`, `final-rotulo-ia.png`,
`final-arvore-selecionado.json`, `final-banco-verificado.json` e arquivos do MediaStore.

Arquivos principais:
`BoxDetector.kt`, `MacroPadraoShopee.kt`, `SelecaoGaleria.kt`,
`GaleriaHelper.kt`, `MacroEngine.kt`, `RotuloIaDetector.kt`,
`ShopeeAutoPosterService.kt`, `Publicacao.kt`, `TesteAutomatico.kt`, todos em
`app/src/main/java/br/fabricaafiliados/autonomo/`.

Cuidados operacionais já observados:
- O atalho flutuante cinza de acessibilidade estava sobre Criar e desligava o
  serviço quando a macro tocava ali. Foi removido somente esse atalho; mantenha
  o serviço habilitado e confira se está vinculado após instalar/force-stop/testes.
- `uiautomator dump` pode interromper serviços de acessibilidade durante a coleta.
  Prefira o dump do próprio app via broadcast CALIBRAR. Não rode scripts de
  calibração em paralelo à macro.
- Para testar, use retrato e tela desbloqueada. A rotação automática original
  foi restaurada ao encerrar a validação.
- A geração de IA ainda é variável: algumas tentativas falharam antes da galeria
  porque a legenda não passou na validação ou a narração não coube no tempo.
  Não marque isso como sucesso. Não amplie o escopo para consertá-la sem ordem.
- Não rode toda a suíte instrumentada no aparelho de uso: testes antigos de
  banco apagam tabelas. O teste de galeria cria/remove apenas suas amostras MP4.

Comandos, quando eu autorizar novo trabalho:
```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME="$HOME/Android/Sdk"
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb -s 1242de28 install -r app/build/outputs/apk/debug/app-debug.apk
# Confira/reative a acessibilidade e comece pela tela inicial da Shopee.
adb -s 1242de28 shell am start -n br.fabricaafiliados.autonomo/.PainelActivity \
  --activity-clear-top --activity-single-top --ez iniciar_teste_completo true
adb -s 1242de28 logcat -s FabricaAuto
```

O ponto de entrega está estável para a seleção verificada do vídeo e a ativação
verificada do rótulo de IA no aparelho testado. Não assuma que toda a automação
está homologada para qualquer versão, tema ou aparelho. Aguarde minhas próximas ordens.
