# Ordem dos geradores e recuperação

## Correção automática de conteúdo antes do vídeo — 30/11/2026

A preparação corrige instruções visuais ou de voz vazias ou contendo referências comerciais/avaliações usando direções técnicas genéricas, sem modificar a fala. Roteiro, legenda e cenas continuam sujeitos à validação completa. Não se libera uma fala promocional removendo só uma palavra ou um valor.

Se a fala ou as cenas forem recusadas, a IA recebe o JSON anterior, a contagem de palavras e os campos/termos comerciais que precisam ser reescritos. São até duas tentativas por provedor e seis no total. Após falhas de conteúdo repetidas, usa o próximo provedor de texto configurado, além do fallback de conexão que já existia. Cancelamento interrompe as tentativas e os envios para geradores de vídeo continuam protegidos pelos recibos existentes.

O painel mostra **Corrigindo conteúdo automaticamente** durante a recuperação. Uma preparação corrigida segue diretamente para o vídeo, sem pedir outro toque em Tentar preparar novamente. Se todas as tentativas falharem, conserva um erro com o motivo final e a quantidade de tentativas.

## Método ao refazer um vídeo — 22/11/2026

Em **Reprovar → Gerar outro vídeo**, escolha **Padrão**, **Gemini**, **Flow** ou
**Montagem local**. A escolha é persistida na postagem, sem alterar a ordem do
painel. Padrão segue a ordem geral e seus fallbacks; um método específico usa
somente esse motor. Se ficar indisponível ou reprovar a segunda geração, o app
informa o erro e permite escolher como refazer, sem trocar silenciosamente.

A operação preserva as fotos aprovadas e sua ordem, remove aprovação/horário e
volta à produção sequencial. Cancelar o diálogo não muda a base do vídeo.
A migração Room 2→3 acrescenta `metodoGeracao` sem apagar registros.

Validação: 167 testes JVM e 7 instrumentados isolados aprovados, incluindo
escolha persistida, fotos, bloqueio de fallback, ordem e início manual. A
migração no Redmi manteve os 61 produtos e as 61 postagens existentes.

Documentação revisada em **21/11/2026**. A ordem padrão dos métodos de vídeo
fica em **Ordem**, no painel (`PainelActivity`), entre **Gemini**, **Flow** e
**Montagem local**.

## Configuração no painel e sincronização de pendentes

No painel, toque em **Ordem** para escolher a 1ª e a 2ª opção; a 3ª completa a
lista automaticamente (`FlowRepositorio.salvarOrdem`). O aplicativo também
preserva uma preferência antiga de motor único como primeira opção ao migrar.

Mudar **Ordem** no painel **não** afeta apenas vídeos futuros: logo ao salvar, o
app chama `OrdemGeracao.sincronizarPendentesComPreferencia`, percorrendo itens em
`AGUARDANDO_FLOW` que não estejam em execução ativa no momento:

- Se a sessão ainda estiver sem envio/download ativo (`podeAlternar`), não tiver
  sessão iniciada, tiver versão de pacote diferente **ou** possuir erro
  registrado (`permitirComErro = true`), o app arquiva a tentativa anterior
  (`FlowRepositorio.arquivarTentativa`) e recria `pacote.json` e `sessao-auto.json`
  para o primeiro método disponível da nova ordem (ou o primeiro da ordem, se
  todos estiverem indisponíveis).
- Sessões com envio incerto (`ENVIO_ARMADO`), geração em curso (`GERANDO`),
  resultado observado (`RESULTADO`), download (`OPCOES_DOWNLOAD`/`BAIXANDO`) ou
  importação (`IMPORTANDO`) **sem erro registrado** são preservadas.
- Ao tocar em **Iniciar ou retomar geração automática** em `FlowActivity`, o app
  também executa `OrdemGeracao.sincronizarComPreferencia` com `permitirComErro = true`.

Já o botão **Trocar gerador deste vídeo** em `FlowActivity` aplica uma troca
explícita (`forcarMotor`) para o método escolhido pelo operador. Quando a sessão
tem etapa que bloqueia troca automática (`!podeAlternar`), a tela pede
confirmação antes de arquivar a tentativa anterior e substituir o pacote.

> **Cuidado antes de substituir uma sessão com erro:** tanto a sincronização com
> `permitirComErro = true` quanto a troca explícita em `FlowActivity` arquivam o
> registro corrente e criam uma nova versão do pacote. Se o erro ocorreu após um
> envio que pode ter sido aceito no Gemini ou no Flow, confira o histórico no
> aplicativo Google antes de trocar ou iniciar outra geração.

## Alternância automática durante falhas

Ao produzir um vídeo em `OrdemGeracao.executar`, cada tentativa verifica primeiro
`OrdemGeracao.motivoIndisponivel` (contas/cotas no Gemini, app instalado e
conexão com internet validada).

No **Gemini**, o app usa as contas cadastradas em **Configurar contas do Gemini**
(`ContasGemini`) ciclicamente entre vídeos, continuando da última tentativa:

- Antes de abrir a interface, a conta é reservada e vinculada à versão do pacote.
- Falhas antes do envio ou falhas confirmadas sem vídeo (incluindo limites de
  cota ou resposta apenas em texto) registram a conta tentada em
  `contasGeminiTentadas` do pacote e tentam a próxima conta disponível que não
  esteja em espera de cota (`CotaGemini`).
- Somente depois de esgotar as contas Gemini disponíveis o app passa para o
  próximo método da ordem (`OrdemGeracao.alternar`).

No **Flow**, uma falha confirmada reembolsada permite uma tentativa extra
automática (`-T2`) antes de `OrdemGeracao.alternar` avançar na ordem.

A alternância automática (`OrdemGeracao.alternar` e
`GeminiAutomatico.alternarConta`) é **bloqueada** se a versão da sessão divergir,
se o item estiver cancelado ou fora de `AGUARDANDO_FLOW`, ou se `podeAlternar`
for falso. `podeAlternar` exige que todas as cenas estejam em `PREPARAR`,
`FALHOU_CONFIRMADO` ou `CONCLUIDA`, com ao menos uma cena pendente:

- `ENVIO_ARMADO`, `GERANDO`, `RESULTADO`, `OPCOES_DOWNLOAD`, `BAIXANDO` e
  `IMPORTANDO` preservam a sessão e **impedem** a troca automática.

## Cotas, papel de cada método e montagem

Não existe consulta independente de saldo/cota nesta integração por interface:
app instalado e internet não garantem geração; o limite de cota só é conhecido
pela resposta observada no Google. Cada conta Gemini possui espera própria em
`CotaGemini`. Falhas na etapa de montagem (`MontagemFlowWorker`) devolvem o item
para `AGUARDANDO_FLOW`, sem registrar cota ou falta de créditos.

- **Storyboard 2×3 (`storyboard`):** gera 1 imagem vertical 2×3 (Gemini ou Flow) e
  anima com o gerador de vídeo escolhido (1 clipe no Gemini ou 3 trechos de 6s no Flow).
  Não participa do fallback automático entre motores. Veja [Storyboard combinado](storyboard-combinado.md).
- **Gemini (`gemini`):** solicita um clipe de 10s em 9:16; na importação automática exige
  proporção 9:16 e duração válida (`> 0`), sem exigir exatamente 10s.
- **Google Flow (`flow`):** solicita cenas de 6s em 9:16; na importação automática
  aceita clipes de 5,5–8,5s por cena.
- **Local + voz Gemini (`local_gemini`):** aproveita a voz do Gemini auditada via Groq
  Whisper sobre as fotos reais; se o clipe visual do Gemini passar na IA, pode ser
  preservado como versão extra para conferência.
- **Montagem local (`local`):** renderiza a partir de 1 a 3 fotos reais do produto com
  motion design, voz offline Kokoro/Android, legendas ASS e trilha CC0.
- **Complexidade visual alta (`ComplexidadeVisual.ALTA`):** quando habilitado no modo
  Padrão, produtos com muitas peças, botões/visores ou estampas densas pulam Flow/Gemini
  e vão direto para montagem local (`local_gemini` → `local`).

Em todos os caminhos, novas montagens finalizam em **1080×1920 @ 30fps** com duração
validada entre **11 e 12 segundos** (alvos determinísticos de `11,1s` a `11,9s` em
`DuracaoVideo`), preservando a locução completa (ajuste moderado até 15%, sem corte de
palavras). Nos caminhos remotos, `AnaliseVideoProduto` revisa quadros em 15%, 50% e 85%:
a primeira reprovação corrige o prompt e gera novamente no mesmo motor; a segunda
reprovação usa montagem local (quando permitido). Análise indisponível pausa e preserva
o clipe. Capa e foto real seguem a configuração do painel antes de encaminhar para `PRONTO`.

Pacotes com `correcoes_visuais` preservam a segunda tentativa ao mudar a ordem
geral. Falha confirmada dessa segunda rodada segue diretamente para local; envio
incerto permanece protegido. Veja [fila e revisão visual](fila-manual-e-revisao-visual.md).

## Validação

As regras de normalização, fases que bloqueiam alternância, reconhecimento de
recusa/cota e sincronização de preferência estão cobertas em testes JVM
(`OrdemGeracaoTest`, `RotacaoContasGeminiTest`, `CotaGeminiTest`) e em testes
instrumentados isolados em memória (`OrdemGeracaoDeviceTest` e
`RotacaoGeminiDeviceTest`), sem consumir gerações reais do Google. Consulte o
[guia de testes](testes.md).
