# Arquitetura e viabilidade do app Android para Shopee Vídeo

## Viabilidade de 15 vídeos por dia

**A agenda comporta quinze horários por dia. A taxa de publicação depende de homologação.** O Android permite receber links, sintetizar voz, codificar H.264/AAC, manter uma fila em Room e agendar notificações sem root. Isso comprova a viabilidade das operações locais quando passam nos testes de aparelho. Publicação em Shopee Vídeo depende da autorização da plataforma, da sessão, do estado da interface, da conexão, da disponibilidade do produto para a conta e de uma confirmação observável. Os termos atuais da Shopee Vídeo vedam scripts automatizados para interação com o serviço. A edição deste módulo encaminha o vídeo para a conferência e publicação no app da Shopee. O motor genérico reproduz passos gravados e disparados pelo usuário. [Termos de serviço do Shopee Vídeo](https://help.shopee.com.br/portal/4/article/150523-Termos-de-servi%C3%A7o-do-Shopee-V%C3%ADdeo) · [Política de acessibilidade do Google Play](https://support.google.com/googleplay/android-developer/answer/10964491)

| Camada | Condição para rodar | Evidência que falta para homologar |
| --- | --- | --- |
| Receber 15 links | A ação de compartilhamento persiste a URL localmente e retorna antes da rede. A extração corre em segundo plano. | Medir P50/P95 do clique em compartilhar até a gravação local, incluindo primeira abertura a frio. Separar esse tempo do tempo de resolução HTTP, download e extração. |
| Metadados | Redirecionamentos HTTPS da Shopee, JSON-LD e Open Graph, com limite de tamanho e hosts permitidos. | Exercitar links curtos e anúncios ativos na região da conta. Página com captcha, autenticação ou resposta incompleta precisa de tratamento manual. |
| Roteiro e UGC | Validação local de legenda, menção a preço, gancho sem saudação e CTA. A imagem passa por triagem antes de ser usada. | Medir falsos positivos e negativos com fotos reais e áudio transcrito. Revisar amostras, pois classificação por IA não é certificação visual. |
| Render local | FFmpegKit mantido, codificador H.264 MediaCodec, AAC e legendas ASS incorporadas. | Medir qualidade, taxa de quadros, duração do áudio, temperatura e energia com 15 trabalhos reais no aparelho alvo. |
| Alarmes e sessão | Alarmes exatos com autorização. Notificação encaminha ao painel após desbloqueio. | Rodar por um dia em bateria, em carregador e após reinício. Medir atrasos e comportamento do fabricante. |
| Carrinho e publicação | Conferência do anúncio e do vídeo pelo operador. | Em integração autorizada, comprovar associação por par loja/item e obter recibo ou URL do vídeo para fechar o estado publicado. |
| Conferência | Aprovação explícita do operador. Só `APROVADO` consome horário. | Medir quantos vídeos são reprovados e por quê, para calibrar a triagem de imagem. |

### Conferência antes da automação

O vídeo não entra na grade sozinho. A produção termina em `PRONTO`, que é um estado de espera: `distribuir()` lê apenas `APROVADO`, então nada recebe horário sem uma decisão do operador. A `ConferenciaActivity` mostra o player interno, as fotografias que geraram o vídeo, a legenda e o anúncio de origem.

As fotografias aprovadas na triagem são copiadas para `filesDir/videos/<postagemId>/`, porque a pasta de produção vive em `cacheDir` e é apagada ao fim do trabalho. O registro em `fotosBase` distingue as **aprovadas** das **usadas**, o que permite trocar a base na reprovação sem refazer a extração do anúncio. A serialização é JSON simples, escrito à mão em vez de `org.json`, para ter cobertura de teste na JVM: perder essa lista significaria perder a base de comparação.

Reprovar oferece três caminhos: regenerar com as mesmas fotos, promover outra foto aprovada a base e regenerar, ou descartar. `DESCARTADO` é terminal e `aprovar` não o ressuscita — a retomada acontece por uma nova postagem.

### Resumo permanente da agenda

Uma notificação fixa mostra quantos vídeos estão planejados hoje e nos dias seguintes, mais o próximo horário. Como o Android descarta notificações sem `POST_NOTIFICATIONS`, ela só existe depois que o setup conclui esse item do checklist — conceder a permissão é pré-requisito, não um detalhe.

O canal `fabrica_resumo` usa importância baixa, `sound=null` e `setOngoing(true)`, com `setOnlyAlertOnce` para não incomodar a cada atualização. A visibilidade na tela de bloqueio vem de `setVisibility(VISIBILITY_PUBLIC)` na própria notificação: o campo do canal aparece como `mLockscreenVisibility=-1000`, que é `VISIBILITY_NO_OVERRIDE` — o valor padrão de todos os canais do sistema, inclusive os do Android, e significa "usar a visibilidade da notificação". O modo de bloqueio do usuário ainda pode ocultá-la, e isso não é controlável pelo app.

A contagem exclui estados terminais: publicado, descartado, cancelado e erro não contam como planejado, para o número não inflar. A atualização acontece em três frentes — imediata quando a fila muda, periódica a cada 30 minutos pelo WorkManager, e ao abrir o painel, que também garante o ciclo periódico após reinstalação. Um reinício apaga a notificação, então `BOOT_COMPLETED` a restaura.

A notificação informa o que está agendado. Ela não é evidência de publicação: o resumo conta horários reservados, não vídeos confirmados pela Shopee.


### O que falta para funcionar de ponta a ponta

Conceder permissões e informar a chave **não** basta. Dois itens dependem de escolha no painel e não têm valor padrão útil:

1. **A macro de publicação.** Sem uma macro da Shopee escolhida em **Publicação automática**, o horário apenas encaminha o vídeo para conferência. É proposital: publicar é irreversível e o app não inventa esse caminho.
2. **O modo de confirmação.** Desligado, a macro executada conta como publicada. Ligado, o operador decide o desfecho.

Além disso, a triagem exige ao menos uma foto aprovada com mãos e produto. Anúncio só com foto de catálogo termina em `ERRO`, aguardando nova tentativa.

### Publicação assistida e desassistida

Há dois modos, e a diferença entre eles precisa ficar explícita:

- **Assistido (padrão).** O horário apenas encaminha o vídeo para conferência e publicação manual na Shopee. É o único caminho tecnicamente verificável hoje.
- **Desassistido.** Se existir uma macro de publicação escolhida e a acessibilidade estiver ativa, o alarme dispara a macro. O app **não recebe recibo da Shopee**: executar a macro comprova que os toques foram reproduzidos, não que a plataforma publicou.

O operador escolhe entre confirmar cada publicação ou tratar a execução bem-sucedida como publicada. No modo otimista o registro vai para `PUBLICADO` com `publicacaoObservada = false`, para que a contagem continue auditável. Ligar essa opção é o que permite afirmar publicação sem confirmação; o app não pode fazê-lo por conta própria.

A reserva usa compare-and-set: `EXECUTANDO` é tomado de `APROVADO`, `AGENDADO` ou `CONFERIR_PUBLICACAO`, de modo que uma segunda tentativa só ocorre depois de conciliar a primeira. Falha da macro devolve a postagem para `APROVADO`, não para `PUBLICADO`.

### Despertar, desbloqueio e permissões

`RTC_WAKEUP` dá oportunidade para o processo tratar o evento. Um wake lock parcial mantém a CPU disponível durante um trecho curto. Tela ligada e desbloqueio são condições diferentes. `KeyguardManager.isKeyguardLocked` informa o estado e `requestDismissKeyguard` é mediado pelo Android, que pode pedir PIN, padrão ou biometria. `FLAG_KEEP_SCREEN_ON` só vale enquanto a atividade está visível. Smart Lock ou Extend Unlock dependem do aparelho, de suas configurações e das condições de confiança. O estado `AGUARDA_DESBLOQUEIO` é explícito e retomável. [Alarmes no Android](https://developer.android.com/develop/background-work/services/alarms) · [KeyguardManager](https://developer.android.com/reference/android/app/KeyguardManager) · [Manter a tela ligada](https://developer.android.com/develop/background-work/background-tasks/awake/screen-on)

O checklist abre as telas oficiais e lê as permissões ao retornar. A exceção de bateria é solicitada para a configuração privada deste aparelho. Avalie a elegibilidade dessa solicitação e as declarações de uso de acessibilidade antes de uma distribuição pública. A execução de macros é limitada ao app escolhido, a uma tarefa por vez e à janela em primeiro plano. O gravador não lê campos de senha e a digitação é adicionada deliberadamente no editor. [Otimização de bateria e Doze](https://developer.android.com/training/monitoring-device-state/doze-standby) · [AccessibilityService](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService)

### Bateria, temperatura e armazenamento

A projeção inicial é **medida por tarefa**, sem estimar autonomia a partir do modelo do aparelho. Use um telefone de teste, registre temperatura da bateria e status térmico antes, durante e depois de cada trabalho, tempo de render, tamanho do MP4, nível de bateria e se estava carregando. Repita com tela desligada para produção e com tela ligada para navegação. Use o perfil por ABI do APK e mantenha espaço livre para arquivos intermediários.

O app serializa renderizações, limita threads de filtro, deixa a codificação H.264 para MediaCodec e configura WorkManager para rede conectada e bateria fora do nível crítico. Use pelo menos dois formatos de fotos e narradores diferentes na homologação. A renderização limita a saída a aproximadamente 9,67 s e verifica dimensões, duração e codecs. Contabilize as leituras públicas, a triagem de imagem na IA e o tempo de espera da Shopee separadamente. [Trabalho em segundo plano](https://developer.android.com/develop/background-work/background-tasks/persistent) · [API térmica](https://developer.android.com/games/optimize/adpf/thermal)

### Dependências e regras de conteúdo

O FFmpegKit original foi aposentado. O build usa a distribuição mantida `dev.ffmpegkit-maintained:ffmpeg-kit-full:6.0.3`, com codec Android por hardware, evitando vincular x264 GPL ao app. Confira as obrigações de redistribuição do AAR antes de distribuir APKs. O TTS atual usa o mecanismo nativo com voz PT-BR offline. O filtro corta silêncio inicial/final e ajusta o tempo para 9–10 s. Uma voz que não caiba nessa faixa dentro do limite de ajuste gera erro. [Projeto FFmpegKit original](https://github.com/arthenica/ffmpeg-kit) · [Artefato FFmpegKit mantido](https://central.sonatype.com/artifact/dev.ffmpegkit-maintained/ffmpeg-kit-full/6.0.3) · [TextToSpeech](https://developer.android.com/reference/android/speech/tts/TextToSpeech)

`RegrasUgc` exige CTA do carrinho e legenda de até 149 caracteres, com frase seguida de 2–3 hashtags e sem emoji. Busca menções monetárias em roteiro e legenda. A triagem multimodal pede demonstração POV com mãos e produto e rejeição de rosto, corpo, marca d’água, logotipo de terceiros e preços visuais. Use amostras independentes para revisar as regras. Uma foto estática com zoom cria movimento de enquadramento, enquanto uma demonstração com movimento real das mãos exige clipe aprovado. A integração Gemini via macro pode preparar essa mídia futuramente, com importação do arquivo e confirmação de origem. [Gemini API](https://ai.google.dev/gemini-api/docs) · [Diretrizes da comunidade Shopee Vídeo](https://help.shopee.com.br/portal/4/article/163017)

## Dados e transições

O esquema Room gerado fica em `app/schemas/br.fabricaafiliados.autonomo.FabricaDb/1.json` e `2.json`. As declarações e as transições SQL estão em `Dados.kt`. A migração 1→2 apenas acrescenta colunas, sem destruir a fila: a versão anterior agendava direto, e as postagens já agendadas permanecem como estão.

| Entidade | Campos e restrições |
| --- | --- |
| Produto | PK autoincremento; origem única; URL canônica; lojaId e itemId com índice composto único; título; URLs das imagens em JSON; timestamp de recebimento. |
| PostagemAgendada | PK; FK produtoId com cascade e índice único; horário único quando preenchido; estado e horário indexados; tentativa; URI, SHA-256, roteiro, legenda, data de publicação e detalhe. `fotosBase` guarda as fotos aprovadas e usadas. `aprovadaEm`, `confirmacaoManual` e `publicacaoObservada` registram a decisão da conferência e o modo de publicação. |
| Macro | PK; nome e pacote únicos em conjunto; data de atualização. |
| PassoMacro | PK composta macroId/ordem; FK cascade; tipo, seletor, texto, coordenadas normalizadas inicial/final, duração e pausa. |
| ConfiguracaoApp | Registro único; modelo, provedor, endpoint, referência da chave cifrada, confirmação da chave, consentimento, status de setup, estado da agenda e fuso. O segredo fica cifrado com chave AES-GCM no Android Keystore. |

```mermaid
stateDiagram-v2
    [*] --> PENDENTE: Share Target grava link
    PENDENTE --> PREPARANDO: WorkManager
    PREPARANDO --> PRONTO: MP4 validado e exportado
    PREPARANDO --> ERRO: extração, triagem ou render
    ERRO --> PENDENTE: nova tentativa explícita
    PRONTO --> APROVADO: operador aprova na conferência
    PRONTO --> DESCARTADO: operador reprova
    APROVADO --> AGENDADO: reserva de horário única
    AGENDADO --> AGUARDA_DESBLOQUEIO: alarme e tela bloqueada
    AGENDADO --> CONFERIR_PUBLICACAO: alarme sem macro de publicação
    AGENDADO --> EXECUTANDO: alarme com macro de publicação
    APROVADO --> EXECUTANDO: publicar agora, fora da grade
    EXECUTANDO --> PUBLICADO: execução concluída
    EXECUTANDO --> CONFERIR_PUBLICACAO: confirmação manual ligada
    EXECUTANDO --> APROVADO: macro falhou
    AGUARDA_DESBLOQUEIO --> CONFERIR_PUBLICACAO: operador abre o item
    CONFERIR_PUBLICACAO --> PUBLICADO: operador confirma vídeo e carrinho
```

Para uma futura integração autorizada, a fronteira de publicação deve reservar `EXECUTANDO` por compare-and-set, validar conta e SKU, executar o fluxo, gravar o identificador externo e avançar para `PUBLICADO`. Reinício ou resposta ambígua deve cair em `CONFERIR_PUBLICACAO`. Uma nova tentativa só ocorre depois de conciliar a primeira execução para evitar publicação duplicada. O banco já reserva os estados necessários para isso.

## Passos de execução

1. **Setup.** Abrir o projeto no Android Studio, compilar, testar a chave com um provedor autorizado, habilitar o checklist em um aparelho de teste e fechar/reabrir o app para confirmar a persistência. Exercitar recusa da chave e revogação de permissões.
2. **Share Target.** Compartilhar um link canônico e um link curto conhecidos. Verificar URL, loja e item no Room e observar o que ocorre quando o anúncio está indisponível. Medir separadamente a gravação local e a extração. Repetir o mesmo link para conferir deduplicação.
3. **Produção.** Testar o render com dados sintéticos, depois com referência autorizada e narração real. Verificar duração do áudio, H.264/AAC, 1080×1920, 30 FPS, sincronização, visibilidade na galeria e regras de conteúdo. Validar áudio de início imediato ouvindo a saída e medindo a primeira amostra ativa.
4. **Conferência.** Produzir dois vídeos do mesmo anúncio e aprovar um, reprovar o outro. Conferir que só o aprovado recebe horário. Exercitar os três caminhos da reprovação e confirmar que a foto trocada realmente foi usada no novo vídeo. Fechar e reabrir o app para garantir que as fotos de base persistem.
5. **Agenda e carrinho.** Verificar a grade de 15 horários, alarmes revogados, reboot e bloqueio de tela. Na Shopee, conferir que o produto permitido corresponde ao par loja/item e que o carrinho laranja aparece. Distinguir os dois modos: sem macro, o horário encaminha para conferência; com macro, os toques são reproduzidos. Para homologar publicação desassistida, obter permissão da plataforma e executar em conta de testes com associação verificável e recibo externo.
6. **Macros.** Gravar toques e rolagem num app de teste, alterar seletores, inserir digitação, reordenar, ensaiar passo a passo e testar o pacote errado. Para Gemini, gravar uma sequência estática escolhida pelo operador. A captura do download precisa validar MIME, duração, origem e conteúdo antes de alimentar a fila. Gravar a macro de publicação da Shopee e conferir que ela é reproduzida quando o alarme toca.

## Cadência, duplicatas e conformidade

A grade usa centros horários de 08h30 a 22h30 no fuso configurado. Cada horário recebe um deslocamento entre 7 e 15 minutos para mais ou para menos. Os centros distam 60 minutos; dois desvios opostos dão intervalo de 30–90 minutos. A janela resultante fica entre 08h15 e 22h45. A seed persistida reproduz a grade após reinício. Cada reserva é única no banco. O desvio é distribuição operacional, sem garantia de alcance ou de tratamento pela moderação.

SHA-256 é usado para reconhecer o arquivo que foi produzido e rejeitar duplicatas exatas. Mudar metadados ou reencodar pode mudar o SHA-256 do arquivo mantendo o mesmo conteúdo perceptual. Para identificar esse caso na origem, combine perceptual hash dos quadros, impressão digital do áudio e identidade do anúncio. Para publicar outro vídeo do mesmo produto, produza uma demonstração realmente distinta, com outro cenário ou ação útil e roteiro novo baseado em fatos. Confira direitos de imagem, elegibilidade do produto e relevância das hashtags. [Termos do Programa de Afiliados](https://help.shopee.com.br/portal/10/article/124094-Programa%20de%20Afiliados%20da%20Shopee%20-%20Termos%20e%20Condi%C3%A7%C3%B5es) · [Conteúdo e violações na Shopee Vídeo](https://help.shopee.com.br/portal/10/article/191300-Shopee-V%C3%ADdeo%3A-O-que-acontece-quando-seu-conte%C3%BAdo-viola-nossas-diretrizes%3F)

## Evidência do ponto de entrega

- Compilados o APK debug e o APK de instrumentação com Gradle 8.11.1, JDK 17 e Android SDK 34.
- Dez testes unitários passam. Cobrem regras UGC, validação de domínio e normalização de URL, os quinze horários determinísticos e seus limites, e as regras da conferência: elegibilidade de estado, ida e volta da base de fotos, tolerância a registro ausente ou corrompido e caracteres especiais nos caminhos.
- O teste de instrumentação no Redmi Note 8 com Android 13 gerou um MP4 H.264/AAC com uma imagem e áudio sintéticos. O teste verificou 1080×1920 e duração de 9–11 segundos. A execução do teste durou 13,7 s. O encoder Qualcomm do aparelho exigiu entrada NV12. A saída ficou em 9,65 s a cerca de 29 fps, sem elevação de temperatura (34,5 °C antes e depois, status térmico 0).
- A narração por TTS foi exercitada no mesmo aparelho e concluiu em 20,7 s, escolhendo a voz `pt-br-x-pte-local` (offline, qualidade 400) entre sete vozes pt-BR disponíveis.
- O portão de conferência foi provado contra o banco real do aparelho: uma postagem `PRONTO` não recebe horário após `distribuir()`, e a mesma postagem recebe horário depois de aprovada. Uma postagem descartada não volta para a grade nem aceita aprovação posterior.
- O resumo permanente foi verificado no aparelho: com dois vídeos agendados para hoje e um para amanhã, a notificação exibiu "2 vídeos planejados hoje" e "Hoje (08/11): 2 · restantes 2 · 09/11: 1". O sistema registrou `vis=PUBLIC` e `flags=0xa` (permanente e sem alerta repetido), confirmando presença na tela de bloqueio. A contagem exclui estados terminais.
- A permissão de notificação foi a causa de a notificação não aparecer na primeira tentativa: com `POST_NOTIFICATIONS` negada, o Android descarta a notificação em silêncio e o teste falha em `assertNotNull`. Concedida a permissão, os três testes do resumo passam.
- A migração 1→2 foi exercitada sobre um banco v1 existente no aparelho: `user_version` passou a 2 e as quatro colunas novas apareceram, sem perda de dados.
- A extração em anúncios ativos, a validação de credencial real, a captura de macros no aparelho, o dia completo de alarmes e a publicação por macro permanecem como gates de homologação.

## Pré-condição da macro Shopee — 20/11/2026

MacroEngine.reproduzir exige a home por texto/descrição exatos de Live e Vídeo
antes do passo 1, inclusive nas execuções da agenda e na retomada de publicação
que chegam por Publicacao.executar. ReinicioShopee decide a partir da janela
ativa, com cobertura JVM; ShopeeAutoPosterService aplica ações e revalida.
Até oito Voltar podem recuperar a home. Há um relançamento CLEAR_TASK e uma
reabertura via HOME limitados; nenhuma ação substitui a confirmação da âncora.
Dois alvos separados, editor com legenda ou confirmação de rascunho interrompem
com erro explícito. O motivo acompanha o detalhe da postagem em caso de falha.

O box live_video exige identidade acessível também em calibrações antigas:
seu caminho dedicado verifica a home, toca o nó e exige a tela com Criar.
Teste de galeria desde o início usa a mesma preparação. Passos avulsos do
editor/calibrador e o diagnóstico da lista já aberta mantêm a tela corrente.
Não há reinício entre passos. Detalhes: [reinício da Shopee](docs/reinicio-shopee.md).

MotionDesignLocal prepara fundo blur/card/brilho e grafo com paralaxe e xfade.
LegendasAss usa blocos curtos em Roboto 94 px acima do centro. CotaGemini guarda
a espera entre tentativas; PopupTrabalhoOverlay acompanha a tarefa com janela
animada sem foco nem toque. A montagem Flow tem 12s (2×6s), Gemini 10s e local
9,67s. Evidências e limites da validação atual constam no documento de reinício.


## Despertar automático da agenda — 20/11/2026

O AgendaReceiver agora encaminha a publicação configurada para a preparação de
tela mesmo quando o display está apagado. Uma reserva exclusiva no serviço
impede concorrência com Flow/Gemini e acompanha a preparação, o isolamento e a
macro. DespertarAgendaActivity é privada e só atende uma solicitação vigente:
acende a tela, dispensa Keyguard não seguro e confirma o estado antes dos toques.
Sem liberação em 6s ou com senha exigida, mantém AGUARDA_DESBLOQUEIO e o motivo.
O wake lock da publicação é transferido para a macro e liberado em seu finally;
na falha anterior ao início, a preparação o libera. Há limites de tempo e
liberação também na destruição do serviço. Nada altera o portão de aprovação.

Validado no Redmi Note 8 com alarme real/tela apagada e dados isolados, sem
executar publicação. Detalhes e limites em [agendamento com tela apagada](docs/agendamento-tela-apagada.md).
