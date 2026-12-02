# Gemini no celular

Documentação revisada em **02/12/2026**. Veja também
[ordem e recuperação](ordem-geracao.md), [Storyboard combinado](storyboard-combinado.md),
[Comerciais Ofertas Absurdas](comerciais-ofertas-absurdas.md) e [`STACK.md`](../STACK.md).

## Funcionamento atual

No painel (`PainelActivity`), **Ordem** define a prioridade entre **Gemini**,
**Flow**, **Local + voz Gemini** e **Montagem local**, além do modo **Storyboard 2×3**
(que permite combinar Gemini/Flow para imagem e vídeo de forma independente).
Alterar a ordem também sincroniza itens pendentes elegíveis em `AGUARDANDO_FLOW`;
veja as regras em [ordem dos geradores](ordem-geracao.md).

Links recebidos aguardam **Começar** ou **Começar todas as filas**. Todos os
comandos **Começar** também retomam erros sem vídeo e pausas elegíveis. Consulte
[fila manual e revisão visual](fila-manual-e-revisao-visual.md) e
[recuperação de início](recuperacao-inicio-e-reutilizacao.md).

### Contas e rotação

- Em **Configurar contas do Gemini** (`EditorContasGemini`), cadastre os e-mails
  das contas Google já conectadas ao Android com acesso a geração de vídeos. O
  app não armazena senhas nem usa clones; utiliza o seletor oficial de contas do
  Google (`ContasGemini`).
- A seleção entre vídeos é cíclica (`RotacaoContasGemini`): A → B → C → A,
  continuando da última conta tentada (`ultima_tentativa`).
- Antes de abrir a interface, `ContasGemini.reservar` vincula a conta à versão
  do pacote. Cada conta possui sua própria espera por cota (`CotaGemini`).
- Falhas antes do envio (`PREPARAR`) ou falhas confirmadas sem vídeo (como
  limite de cota ou resposta apenas textual em `MonitorGemini`) acrescentam a
  conta a `contasGeminiTentadas` no pacote e tentam a próxima conta disponível.
  Somente quando todas as contas disponíveis se esgotam o app passa para o
  próximo método da ordem (`OrdemGeracao.alternar`).
- Envios incertos (`ENVIO_ARMADO`), geração ativa (`GERANDO`), resultado
  observado (`RESULTADO`), download (`OPCOES_DOWNLOAD`/`BAIXANDO`) e importação
  (`IMPORTANDO`) bloqueiam a alternância automática de conta ou motor.

### Fluxo de geração, validação e montagem

1. **Abertura a frio e cota:** `GeminiAutomatico` abre o aplicativo Google/Gemini
   e aguarda a interface carregada antes de enviar a imagem (`garantirAppAberto`),
   evitando perda do anexo pelo trampoline de compartilhamento. Avisos de limite
   antes ou depois do envio são tratados por `MonitorGemini` e `RecusaGeracao`.
   `ParserCotaGemini` interpreta o prazo em português ou inglês e aplica margem
   de 2 minutos (padrão 5h sem horário explícito; 24h para "amanhã" sem hora;
   intervalo limitado de 5 min a 7 dias antes da margem). O painel exibe a espera
   em âmbar e permite liberação manual.
2. **Anexo e envio:** compartilha até três fotos de referência (`ACTION_SEND_MULTIPLE`),
   ou uma prancha com as mesmas fotos se múltiplos anexos não forem confirmados;
   com uma foto (ou imagem do Storyboard 2×3) usa `ACTION_SEND`. Aceita o
   diálogo de confirmação de compartilhamento quando exibido (`Share`/`Compartilhar`),
   confirma a quantidade de anexos, preenche o prompt de 10s/9:16 com a marca da
   solicitação (`PromptFlow.gemini`), localiza o botão de envio (`EnvioGemini`,
   inclusive no Compose com rótulo não clicável sobre container válido) e
   persiste `ENVIO_ARMADO` **antes** do toque em Enviar.
3. **Download e validação:** acompanha geração, player (`Mostrar controles do
   player` / `Show player controls`) e download por baseline do MediaStore,
   proprietário (`com.google.android.googlequicksearchbox`) e unicidade. Na
   importação automática, `GeminiAutomatico` exige **proporção 9:16** e duração
   válida (`> 0`), sem exigir exatamente 10s — clipes menores (como 8s) podem ser
   aproveitados.
4. **Auditoria visual, Groq Whisper e montagem final:** `MontagemFlowWorker`
   analisa quadros em 15%, 50% e 85% via `AnaliseVideoProduto`, usando até três
   referências. A primeira reprovação corrige o prompt e pede uma segunda geração;
   a segunda falha segue para montagem local (quando permitido). Análise indisponível
   pausa. A voz gerada pelo Gemini é auditada via **Groq Whisper (`whisper-large-v3-turbo`)**
   para idioma, cobertura, identidade do produto e integridade do CTA: se reprovada
   ou indisponível, o app substitui pela voz offline (Kokoro/Android) sem gerar outro
   vídeo. O corte de silêncio apara apenas o início mudo, preservando o silêncio final.
   Em **Local + voz Gemini**, um clipe visual aprovado pela IA pode ser salvo como
   versão separada para conferência. A exportação normaliza **1080×1920 @ 30fps**
   com duração validada entre **11 e 12s** (alvos de `11,1s` a `11,9s` em `DuracaoVideo`),
   incorporando capa e foto real conforme configurado. Ao finalizar em `PRONTO`,
   `ConclusaoVideo` cria notificação direta para a conferência e `ShopeeAutoPosterService`
   abre `ConferenciaActivity` quando o app Google ainda está visível, a tela está livre
   e não há outra automação.

---

## Registros históricos datados (20/11/2026)

> Os trechos abaixo preservam evidências e medições de versões anteriores de
> **20/11/2026**. Naquela versão, a importação ainda exigia ~10s (±500ms), o
> painel não possuía rotação de contas Gemini e os números de testes citados
> pertencem àquele momento do projeto.

### Validação inicial em 20/11/2026 (#105)

Redmi Note 8, serial `1242de28`, Android 13, conta Pro informada pelo usuário.
Teste real com foto do produto do anúncio `#105`:

- Gemini recebeu a imagem e confirmou geração.
- Download automático: MediaStore id `1002134918`, proprietário
  `com.google.android.googlequicksearchbox`, `720x1280`, `10027 ms`, `4000668`
  bytes.
- Montagem inicial revelou duração seguindo a voz (`14424 ms`). Naquela data,
  foi ajustada para 10 segundos no modo de um clipe e remontada sem consumir
  outra geração (regra posteriormente substituída em 21/11 para expandir com a
  locução natural).
- Saída daquela rodada: id `1002134920`, `1080x1920`, `10011 ms`.
- Postagem `#105` terminou `PRONTO`, sem `aprovadaEm`; nenhuma publicação
  executada.
- O primeiro prompt do teste real ainda pedia 8 segundos antes da alteração
  durante o teste; o Gemini entregou `10027 ms`.
- Registro daquela rodada: 84 testes JVM sem falhas e `GeminiPacoteDeviceTest`
  aprovado no aparelho (confirmando 1 cena no Gemini, 2 no Flow e prompt 10s/9:16).

### Retorno após a geração em 20/11/2026 (#23)

Em 20/11 foi reproduzido no anúncio `#23` um problema em que o Gemini permanecia
na tela após o recibo ir para `CONCLUIDA` e o vídeo ficar `PRONTO`
(`1080x1920/10011 ms`), porque a montagem só postava notificação genérica para
o painel. Foi implementado `ConclusaoVideo` e a reabertura automática da
`ConferenciaActivity`.

Validação registrada naquela data: 88 testes JVM sem falhas; no aparelho, o
retorno com o arquivo existente do `#23` (sem nova geração) levou a Activity
ativa do Gemini para `ConferenciaActivity`, exibindo `1080x1920 / 10,0s / com
áudio`, mantendo `#23` em `PRONTO` com `aprovadaEm NULL`.

### Ciclo real após ajuste de conta em 20/11/2026 (#132)

Após o dono corrigir a conta selecionada, o ciclo real `#132` abriu o Gemini a
frio e terminou em `PRONTO`: fonte `720×1280/10s`, final `1080×1920/10s` com
áudio, sem aprovação/horário, e abertura automática da conferência. A prova
exigiu corrigir `Send` não clicável no Compose (`EnvioGemini`) e reconhecer
`Show player controls` em inglês. A cópia de teste foi removida preservando o
vídeo da galeria; o pedido anterior `#131` permaneceu preservado em `RESULTADO`
sem reenvio. Veja detalhes e limites em [reinício e validação](reinicio-shopee.md).
O texto real de um aviso de cota em produção segue dependente de captura em uso
real para conferência adicional do parser.


## Confirmação de conteúdo colado ou compartilhado (PT/EN)

O Gemini pode abrir “This content was automatically added from another app. Share it with Gemini?” ou o equivalente em português, oferecendo **Share/Compartilhar** e **Not now/Agora não**. O aceite pode enviar a solicitação e iniciar a geração diretamente. Portanto, o executor persiste a intenção de envio antes de tocar em Share/Compartilhar e passa a observar o resultado, sem apertar Enviar novamente. O recibo guarda `envioPorCompartilhamento` para preservar esse comportamento após reinício, mantendo compatibilidade com recibos antigos.

A confirmação é detectada no recebimento de anexos, durante o preenchimento/colagem e enquanto prepara o envio. Os preparadores apenas devolvem essa necessidade ao executor; testes de rascunho não devem clicar no aceite. Com o aviso presente, o Enviar ao fundo fica bloqueado. Botão negativo, aviso invisível e texto de conversa que cite a mensagem não autorizam aceite. Sem aviso, o fluxo reconfirma texto, quantidade de anexos e Enviar normalmente.

`ConfirmacaoConteudoGeminiTest` cobre inglês, português, rótulos em descrição, controles negativos/inválidos e reconfirmação do texto. O teste opt-in `GeminiConfirmacaoConteudoDeviceTest` pode verificar um aviso real sem aceitá-lo (`verificarAvisoGemini=true`), ou retomar uma geração existente com recibo de envio e resultado já visível (`recuperarVideoGemini=<id>`). Nenhum desses testes deve disparar outra solicitação.


Na validação de 28/11/2026, o aceite do aviso real iniciou o vídeo da postagem #314. O resultado foi retomado usando o recibo existente, baixado e concluído em PRONTO para conferência, sem outro pedido de geração. A auditoria confirmou voz em português, roteiro completo e CTA intacto. Um timeout depois de Share conserva o envio incerto, sem disparar automaticamente outro pedido ou trocar de conta.
