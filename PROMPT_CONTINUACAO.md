# Contexto para continuar o projeto

Revisado em **22/11/2026**. Use este documento para localizar a implementação
atual; checkpoints antigos estão no [histórico de continuação](docs/historico-continuacao-2026-11-20.md).
As instruções atuais do usuário determinam o trabalho a executar.

## Atualização de 22/11/2026

- Corrigido o travamento da postagem #190 em `rotulo_ia`: o fallback de OK
  casou com Karaokê na legenda, deixando `rl_overlay` sobre o formulário.
  `EdicaoLegendaShopee`/`MacroEngine` agora fecham teclado e máscara e conferem
  texto preservado antes de produto/IA/Postar; OK exige identidade exata mesmo
  com calibração antiga. Screenshots são serializadas e respeitam o intervalo
  do Android (erro 3). 180 testes JVM e `RecuperacaoLegendaDeviceTest` passaram
  no aparelho, incluindo reprodução por toque real, IA idempotente e três
  capturas concorrentes. Postagem/banco preservados, nenhum Postar executado.
  APK instalado; formulário permanece aberto com IA ligada.
  Veja [diagnóstico](docs/legenda-bloqueando-publicacao.md).
- `PromptFlow` e `RegrasUgc`: somente conteúdo fotografado, enquadramento
  reconhecível e movimento mínimo; sem closes de textura, ações, mãos ou cenário
  inventados. Marcas físicas e estampas preservadas; remover apenas sobreposições.
  A análise visual também reprova esses desvios.
- `TrilhaInstrumental`: cinco instrumentais CC0 em `assets/musicas`, sorteio sem
  repetição imediata entre montagens novas e escolha persistida por pasta.
  `VideoRenderEngine` mistura a música baixa com redução durante a voz. Importações
  com manter áudio preservam seu áudio.
- Curtida espera página/coração estáveis e toca o centro atual do ícone. A
  reconexão da acessibilidade e o cancelamento recuperam `EXECUTANDO` para
  `CONFERIR_PUBLICACAO`, sem repetir automaticamente.
- 164 testes JVM e 8 instrumentados passaram (6 de montagem/recuperação e 2 de
  curtida nos anúncios existentes), sem geração remota nem publicação. APK
  instalado e salvo em `saida/FabricaAfiliados-2026-11-22-fidelidade-musica.apk`.
- Veja [pesquisa e licenças](docs/pesquisa-videos-e-musica.md),
  [direção dos prompts](docs/prompts-video.md) e [testes](docs/testes.md).

## Ambiente e entrega

- Android nativo em Kotlin, módulo `app/`, applicationId `br.fabricaafiliados.autonomo`.
- Pasta de trabalho usada nesta entrega: `/mnt/5FB3C7701CABB9B3/Projetos IA/FabricaAfiliados`.
- Linux/Bash, JDK 17, Android SDK 34; wrapper Gradle 8.11.1.
- Branch de entrega: `main`; remote `novo`, repositório
  [pedrond654/FabricaAfiliados-Android](https://github.com/pedrond654/FabricaAfiliados-Android).
  O remote `origin` aponta para outro repositório; confira o destino antes de enviar.
- Consulte `git status`, `git log` e `git remote -v` antes de editar ou publicar.
  Preserve alterações existentes e use a autorização da conversa para commit/push.
- Aparelho usado na validação: Redmi Note 8/Android 13, serial `1242de28`.
  Reconfirme a conexão com `adb devices -l` antes de operar.

## Comportamento atual

Por pedido do usuário em 22/11/2026, `VolumeAutomacao.zerar` confirma o volume
de mídia do celular em zero ao iniciar qualquer macro/automação. Cobre macros
externas, testes/passos, gravação, busca noturna, Gemini, Flow e montagem local.
Não restaura o volume ao concluir. `VolumeAutomacaoDeviceTest` validou o início
de uma macro em Configurações, com volume 2→0, sem publicar.

O modo noturno (`ModoNoturno`) foi acrescentado em 22/11/2026 e vem desligado.
Permite janela própria (padrão 01:00–08:00, fim exclusivo), buscas a cada 30 min
e método específico ou ordem padrão. `GarimpoNoturno` consulta Tendência/Mais
Vendidos reais, toca novamente no nome para abrir o anúncio normal e só então
copia o link. Não compartilha pela tela intermediária de afiliado. Evita itens
já vistos e termina em PRONTO, sem publicar. Cada horário é único em
`CicloNoturno`; horários ocupados são pulados. A produção já iniciada pode acabar
depois da janela. [Detalhes](docs/modo-noturno.md).

**Refazer vídeo** também oferece Padrão/Gemini/Flow/Montagem local e preserva as
fotos selecionadas. Método específico não cai automaticamente em outro motor;
Padrão segue a ordem do painel. O banco atual é versão 4, com migrações 1→2→3→4.

1. Compartilhar/colar links no painel ou Radar grava `AGUARDANDO_INICIO`. Só
   **Começar** ou **Começar todos em espera** autoriza produção; o lote é FIFO e
   espera o MP4 final de cada item. Novos links ficam fora do lote em andamento.
2. A ordem do painel oferece Gemini, Flow e montagem local. A mudança de ordem
   também sincroniza itens pendentes elegíveis. Veja [as regras de troca](docs/ordem-geracao.md).
3. Gemini pede um clipe de 10s/9:16; Flow pede duas cenas de 6s. A montagem final
   tem pelo menos 10s e cresce para preservar a locução. O pedido ao gerador
   não é uma garantia da duração exata do resultado.
4. A montagem incorpora foto real do produto. Cenas geradas passam por análise
   visual: primeira reprovação corrige o prompt e gera uma segunda vez no mesmo
   motor; a segunda falha vai para montagem local. Análise indisponível pausa.
   Só Gemini usa até três fotos, por anexos múltiplos ou prancha de referência.
5. A produção termina em `PRONTO`, sem aprovação/horário. A conferência humana
   libera a agenda ou a ação imediata. Aprovação não é conclusão de publicação.
6. A macro padrão tem **19 passos**. Antes deles, abre o produto e renova a
   curtida: já curtido → descurtir → confirmar → curtir → confirmar. Depois usa
   **Minhas Curtidas / Mais Recente** e adiciona o primeiro produto, sem busca.
7. A seleção do álbum exige `FabricaAfiliados`, uma mídia isolada e confirmação
   do marcador. O rótulo de IA é ativado e conferido visualmente.
8. O modo **Preparar postagens sem clicar em Publicar** para antes do botão de
   postagem e exige a macro padrão atual. Pendências manuais bloqueiam a agenda.
9. A agenda tenta despertar tela com bloqueio não seguro; PIN/padrão/senha ou
   falha do Android mantêm espera por desbloqueio. Nenhum teste comprova todos
   os aparelhos ou versões da Shopee/Google.

## Contas e retomada

`ContasGemini` reserva e vincula a conta antes de operá-la. A rotação continua
ciclicamente da última tentativa, pula cotas ativas e persiste as contas que já
falharam no pacote. Falhas antes do envio ou falhas confirmadas sem vídeo tentam
as demais contas antes de passar ao próximo método.

A intenção de gerar/baixar é persistida antes do toque. A troca automática
preserva envio incerto, geração ativa, resultado e download. Não refazer um
pedido só porque a interface mudou. Mudanças explícitas de gerador/ordem podem
recriar pacotes com erro; confira o resultado remoto antes de usá-las para recuperação.

## Validação registrada em 21/11/2026

- 159 testes JVM aprovados, APK debug compilado e instalado.
- 25 testes instrumentados isolados aprovados para fila/revisão/referências e
  regressões de compartilhamento, rotação e ordem; sem gerar nem publicar.
- Teste de interface confirmou três anexos individuais no Gemini; sem enviar geração.
- Testes isolados de contas e rotação confirmaram três contas antes do fallback
  para Flow, persistência e bloqueio de troca em envio incerto; sem geração real.
- Macro testada a partir de Todos: Minhas Curtidas confirmada, primeiro item
  adicionado sem pesquisa e vínculo confirmado no formulário; sem publicar.
- `RenovacaoCurtidaDeviceTest` passou com produto já curtido: estados observados
  `[true, false, true]`, curtida persistente ao reabrir e postagem inalterada.
- `PosPostagemFeedDeviceTest` confirmou `btn_post_final` com `exigirMetadado = true`
  sem clicar em `"Diga alguma coisa..."` no feed, rolagem do `Live e Vídeo` sem
  abrir teclado e recuperação de busca/teclado aberto (`POS_POSTAGEM_FEED_OK`), sem publicar.
- Evidências locais: `saida/correcoes-gemini-curtidos/`, ignoradas pelo Git.
  Logs, bancos, contas, chaves e mídia pessoal não fazem parte da entrega Git.

Detalhes da mudança atual: [fila manual e revisão visual](docs/fila-manual-e-revisao-visual.md).

## Desenvolvimento e testes

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME="$HOME/Android/Sdk"
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
```

Não execute toda a suíte Android no aparelho de uso: há testes legados que
limpam tabelas reais. Selecione a classe, confira o isolamento e os argumentos
opt-in no [guia de testes](docs/testes.md). O gatilho externo
`iniciar_teste_completo` não é atendido; use o botão interno do painel.

Após instalação, force-stop ou instrumentação, confira que a acessibilidade
está vinculada. O atalho flutuante do Android já encobriu Criar e desligou o
serviço por engano; o atalho e o serviço são controles diferentes. Prefira o
dump do próprio app para diagnosticar a árvore durante automações.

## Referências

- [README](README.md): instalação, configuração, operação e índice da documentação.
- [Arquitetura](ARQUITETURA.md): componentes, estados e limites técnicos.
- [Produção e conferência](docs/ajustes-producao-e-conferencia.md): controles e provas atuais.
- [Gemini](docs/gemini-celular.md), [Flow](docs/google-flow-celular.md) e
  [ordem dos geradores](docs/ordem-geracao.md): execução e recuperação.
- [Galeria](docs/selecao-album-shopee.md), [reinício da Shopee](docs/reinicio-shopee.md)
  e [despertar da agenda](docs/agendamento-tela-apagada.md): verificações de interface.
