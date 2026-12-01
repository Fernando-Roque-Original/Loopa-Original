# ShopeeMachine (Android)

App Android nativo em Kotlin para preparar, conferir e publicar vídeos de
produtos da Shopee no próprio celular. O PC é usado para desenvolvimento e
instalação; a produção usa o provedor de IA configurado e, quando escolhidos,
os aplicativos Gemini ou Google Flow.

Documentação revisada em **01/12/2026**. Vídeos gerados/importados passam pela conferência humana. No lote, o operador
pode dispensar a conferência individual das montagens locais validadas com fotos
do produto e voz offline ou Gemini auditada.

## Baixar e instalar o APK

O APK mais recente é compilado automaticamente e publicado na aba de Releases do GitHub:

- **Download direto:** [Releases (último APK — `ShopeeMachine.apk`)](https://github.com/pedrond654/Loopa/releases/latest)
- **Perfis pré-calibrados inclusos:** **Redmi Note 8**, **Moto G54**, **Poco M6 Pro 4G** e **Redmi 13C** (cada um com sua calibração independente).

As opções de capa (sem capa, Ofertas Absurdas ou imagem personalizada), identificação, roupas e direção de vídeo estão em [Comerciais Ofertas Absurdas](docs/comerciais-ofertas-absurdas.md).

## Como funciona

> **Chegou agora? Comece pelo [workflow completo do ShopeeMachine](WORKFLOW.md):**
> fluxogramas, configuração inicial, produção, conferência, publicação,
> recuperação de falhas e mapa do código.

```mermaid
flowchart LR
    A["Link do produto"] --> B["Em espera"]
    B --> C["Começar"]
    C --> D["Produzir vídeo"]
    D --> E["Conferência humana"]
    E -- "Aprovado" --> F["Agenda ou ação imediata"]
    F --> G["Publicar ou preparar formulário"]
    style E fill:#fef3c7,stroke:#b45309,color:#78350f
    style G fill:#dcfce7,stroke:#15803d,color:#14532d
```

1. **Receber:** compartilhe um anúncio com Fábrica Shopee Autônoma ou use
   **Colar link de um produto** no painel. O link fica **EM ESPERA** até tocar
   em **Começar** no item ou **Começar todos em espera** para produzir o lote, um por vez.
2. **Preparar:** o WorkManager extrai os dados públicos e fotos; o provedor de
   IA configurado escreve roteiro, legenda e direção de voz.
3. **Produzir:** Gemini gera um clipe, Flow gera duas cenas e a montagem local
   usa fotografias. Os executores Google operam a interface do celular, incluindo
   anexo, geração, acompanhamento e download. Login e configuração inicial dos
   aplicativos precisam estar concluídos.
4. **Montar e conferir:** o app exporta MP4 vertical 1080×1920, com duração variada entre
   11 e 12s, locução completa, legendas e foto real incorporada. Cenas geradas passam
   por análise visual. Os prompts mantêm o enquadramento fotografado, sem closes
   de textura, demonstrações ou conteúdo inventado. Novas montagens com locução
   recebem músicas instrumentais CC0 de acordo com o clima de cada trecho, baixas sob a voz. Cenas consecutivas com a mesma faixa mantêm a música contínua.
   [Pesquisa e licenças](docs/pesquisa-videos-e-musica.md).
   A primeira reprovação corrige o prompt e pede uma segunda
   geração no mesmo motor; se a segunda falhar, usa montagem local com fotos reais.
   Assista ao vídeo na conferência antes de aprovar.
5. **Publicar ou preparar:** o aprovado pode receber horário ou ser iniciado
   imediatamente. A opção **Preparar postagens sem clicar em Publicar** deixa
   o formulário da Shopee para revisão e publicação manual.

A publicação imediata e os vídeos sem liberação local exigem aprovação humana.
A opção do lote para locais validados autoriza esses vídeos sem revisão individual.
Toda macro/automação começa com o volume de mídia do celular em zero.
O [modo noturno](docs/modo-noturno.md) pode buscar e preparar produtos de
01:00 a 08:00, a cada meia hora, deixando os vídeos para sua conferência.
Possui liga/desliga, horários e método próprios; vem desligado por padrão.
Em **Configurar horário e método noturno**, escolha busca simples ou **Usar
Farmação no modo noturno**. A Farmação tem subopções próprias: só separar ou
produzir, bateria, duração, quantidade total, distribuição por tipo, busca
específica e gerador. Uma sessão por janela, com parada no fim do horário.
A execução da macro e o recebimento de um vídeo pela Shopee são fatos distintos:
consulte [os modos de confirmação](#macro-e-confirmação-da-publicação).

## Primeiro uso

1. Configure a conexão de IA em **Configurar Chaves de IA** e use
   **Testar e Salvar Conexão**. Há suporte a Gemini nativo e provedores
   compatíveis com `/v1/chat/completions`. Informe um modelo disponível na sua
   conta; os valores preenchidos pelo app podem precisar de ajuste.
2. Conclua **Permissões Operacionais do Android**: acessibilidade, bateria sem
   restrições, alarmes exatos, notificações, leitura de mídias e janela flutuante.
   O checklist adapta as permissões à versão do Android.
3. Instale e conecte os apps Google que pretende usar. No painel, configure
   **Ordem** para escolher a prioridade entre Gemini, Flow e montagem local.
4. Para várias contas Gemini, abra **Configurar contas do Gemini** e cadastre
   os e-mails das contas já conectadas ao Android e com acesso a vídeos.
5. Confira a macro de publicação selecionada, o modo de confirmação e a chave
   de preparação sem publicar antes de aprovar vídeos e ativar a agenda.

As chaves da conexão de IA são cifradas com Android Keystore. Essa conexão é
separada das contas usadas nos aplicativos Google para gerar vídeos. O app não
armazena a senha dessas contas nem contrata planos de geração.

## Geradores e duração

| Método | Pedido/fonte | Operação |
| --- | --- | --- |
| Gemini | Um clipe, pedido de 10s em 9:16; até três fotos | Anexos múltiplos ou prancha de referência, prompt, envio e download automáticos |
| Google Flow | Duas cenas, pedido de 6s cada | Projetos por cena, foto exata, configuração 9:16/x1, geração e download |
| Montagem local | Uma a três fotos do produto | Fundo com blur, card animado, voz e legendas |
| Vídeo do celular | Arquivo escolhido na conferência | Permite preservar locução e/ou legendas existentes |

A duração pedida ao Google não fixa a duração do MP4 final. Novas montagens usam
alvos de 11,1 a 11,9s, alinhados a 30 fps e variados pelo roteiro. A exportação
valida a faixa de 11 a 12s. Cenas, foto de fechamento e fade acompanham o alvo;
a locução é preservada inteira, com ajuste moderado de ritmo quando necessário.
Uma fala longa demais pede roteiro menor, sem cortar palavras. O download automático do
Flow aceita cenas de 5,5–8,5s; Gemini exige proporção 9:16 e duração válida, sem
exigir exatamente 10s na importação.

As contas Gemini são usadas ciclicamente: A → B → C → A, continuando da última
tentativa entre vídeos. Uma conta que falhar antes do envio ou tiver falha
confirmada sem vídeo dá lugar à próxima disponível. Só depois de esgotar as
contas disponíveis o app passa ao próximo método. Cada conta tem sua espera
por cota. Envios incertos e downloads em andamento são preservados para retomada.

Alterar **Ordem** também sincroniza itens pendentes elegíveis; não vale apenas
para vídeos futuros. Veja [ordem e recuperação](docs/ordem-geracao.md) antes de
substituir uma sessão com erro.

Na aba **Vídeos**, marque as lojas e use **Começar selecionadas** ou
**Recomeçar selecionadas** para retomar erros e produções pausadas. A produção
segue um vídeo por vez e preserva os pedidos e clipes existentes.

Veja [início manual, lote e revisão visual](docs/fila-manual-e-revisao-visual.md) para detalhes, recuperação e limites.

O [modo Farmação](docs/farmacao.md), na aba **Produtos**, busca pela API Shopee
ou pelas listas do modo noturno. Permite só separar ou também produzir, com
limites combináveis de bateria, tempo, quantidade total e por tipo de produto.

## Postagem em massa

Na aba **Postar**, abra **Postagem em massa · intervalos variados** (também
acessível pela Agenda). Selecione vídeos já aprovados e ajuste o intervalo base
e a variação em segundos. O padrão é **120 ± 30s**: entre **1min30 e 2min30**, a
partir da conclusão da postagem anterior. Variação zero mantém a cadência fixa.

O lote tem comandos de pausa, retomada e encerramento. Vídeos reservados saem da
grade diária para evitar disputa entre executores. Confirmação manual ou falha
pausa o lote; envio incerto não é repetido automaticamente. A opção **Postar locais validados sem conferência** inclui montagens locais em
PRONTO com evidência válida, dispensando revisão e confirmação por vídeo.
Versões Gemini aprovadas pela IA ficam separadas para sua revisão. Na conferência,
**Postar duas ou mais versões separadamente** prepara posts independentes do
mesmo produto. **Repetir os mesmos vídeos neste lote** permite escolher o total
e o intervalo mínimo entre repetições; começa desligado em cada novo lote. [Funcionamento e recuperação](docs/postagem-em-massa.md).

## Macro e confirmação da publicação

Em **Publicação Automática Shopee**, **Escolher macro ativa** seleciona o perfil
de execução e **Adicionar macro para outro celular** cadastra um nome com a
sequência padrão. Cada macro tem seus próprios passos, coordenadas e templates.
Os perfis iniciais são **redmi note 8** e **Moto G54**; o segundo é uma base para
calibrar no aparelho de destino. A macro anterior mantém seu ID e passa a se
chamar **redmi note 8**, preservando passos e calibração existentes.

A escolha permanece salva ao reabrir o app. **Editar passos**, **Calibrar** e
**Restaurar sequência e boxes desta macro** atuam apenas no perfil exibido.
Troca e calibração aguardam qualquer trabalho atual terminar. A execução e o
calibrador mantêm o ID do perfil escolhido, inclusive nos testes de um passo.
A abertura do painel não substitui passos editados pelo operador.

A sequência pode funcionar em vários celulares; posições, escala da tela e
versões da Shopee podem exigir calibração. A instalação nova cria as bases e
seleciona **Moto G54** quando o Android informa esse modelo; nos demais casos,
começa com **redmi note 8**, permitindo escolher ou adicionar outro perfil.
A versão atual tem **19 passos**, além da preparação inicial do produto:

- Abre o anúncio, confere o título e renova a curtida. Se já estiver curtido,
  descurte, confirma e curte novamente para atualizar sua posição.
- Abre a criação de vídeo, seleciona o álbum exato `FabricaAfiliados` e exige
  somente o vídeo isolado, com confirmação de uma seleção.
- Preenche a legenda, fecha teclado e camada de edição sem alterar o texto,
  abre **Minhas Curtidas**, confirma a aba e a ordenação
  **Mais Recente**, e adiciona o primeiro produto sem pesquisar pelo nome.
- Confirma o produto, ativa/verifica o rótulo de IA e valida o carrinho antes
  de executar os passos de postagem.

A chave **Preparar postagens sem clicar em Publicar** interrompe antes do botão
de postagem. Se a seleção de produto falhar nesse modo, o formulário pode ser
devolvido para vínculo manual. O item aguarda confirmação e bloqueia outra
preparação da agenda por cima dele.

O controle de confirmação manual (**Pedir minha confirmação antes de postar** /
**Mudar para 100% Automático**) tem outro propósito: quando ativo, a macro pode
publicar, mas a Fábrica aguarda o operador confirmar o resultado. Quando desligado
(padrão), uma macro concluída pode ser registrada como `PUBLICADO` mesmo sem
confirmação observada da Shopee. O banco registra essa distinção em
`publicacaoObservada`; o app não recebe URL ou recibo oficial de postagem.

A agenda permite configurar de **1 a 30 publicações por dia**, com **15 por
padrão**, no fuso configurado. Na grade padrão, os horários ficam entre 08h15 e
22h45, com deslocamentos determinísticos; outras quantidades redistribuem a
grade entre 08h e 23h. Com bloqueio não
seguro, tenta despertar a tela; senha exigida ou falha do Android mantêm espera
por desbloqueio. Veja [agenda com tela apagada](docs/agendamento-tela-apagada.md).

## Compilar e instalar

| Dependência | Configuração do projeto |
| --- | --- |
| JDK | 17 |
| Android SDK | compileSdk/targetSdk 34 |
| Android mínimo | API 30 / Android 11 |
| Gradle | 8.11.1, wrapper incluso |

Na raiz do repositório, com o SDK instalado e `local.properties` apontando para ele:

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME="$HOME/Android/Sdk"
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb -s SERIAL install -r app/build/outputs/apk/debug/app-debug.apk
```

Substitua `SERIAL` pelo identificador de `adb devices -l`. Após instalar,
force-stop ou instrumentação, confira o vínculo da acessibilidade. O script
`./ativar_acessibilidade.sh SERIAL` ajuda a reconectar o serviço.

Para testes de aparelho, use [o guia de testes](docs/testes.md). Há testes
legados que limpam o banco: não execute a suíte instrumentada inteira no
aparelho de uso. O teste completo é iniciado pelo botão interno do painel;
o antigo extra ADB `iniciar_teste_completo` não é mais atendido.

## Depuração e arquivos locais

```bash
adb -s SERIAL logcat -s FabricaAuto
adb -s SERIAL shell am broadcast \
  -a br.fabricaafiliados.autonomo.CALIBRAR --es acao dump --es pacote com.shopee.br
```

O broadcast grava a árvore em
`files/arvore_com_shopee_br.json` no armazenamento privado do app; o receiver
exige a permissão DUMP do shell ADB. Em instalação debug, use `adb shell run-as
br.fabricaafiliados.autonomo ...` para inspecionar arquivos. O binário `sqlite3`
não é pressuposto no aparelho.

O diretório `saida/` guarda evidências locais. APKs, logs, cópias do banco,
credenciais e mídias geradas são ignorados pelo Git. O repositório contém código,
testes e documentação; o APK não acompanha um push de código.

## Documentação

| Documento | Uso |
| --- | --- |
| [Workflow completo](WORKFLOW.md) | Guia de entrada com fluxogramas do produto à publicação e do código ao APK |
| [Produção e conferência](docs/ajustes-producao-e-conferencia.md) | Controles e validações de 21/11/2026 |
| [Ordem dos geradores](docs/ordem-geracao.md) | Alternância, sincronização e contas Gemini |
| [Modo noturno](docs/modo-noturno.md) | Busca a cada meia hora, critérios e método por fluxo |
| [Gemini no celular](docs/gemini-celular.md) | Contas, geração, retomada e registros anteriores |
| [Google Flow no celular](docs/google-flow-celular.md) | Uso automático, download e recuperação |
| [Direção visual e duração](docs/prompts-video.md) | Prompts, voz, legendas e montagem |
| [Testes](docs/testes.md) | Classes isoladas, navegação opt-in e limites das provas |
| [Galeria](docs/selecao-album-shopee.md) | Busca obrigatória do álbum e seleção única |
| [Reinício da Shopee](docs/reinicio-shopee.md) | Preparação da home e proteção de telas pendentes |
| [Agenda com tela apagada](docs/agendamento-tela-apagada.md) | Despertar, bloqueio seguro e reserva de tela |
| [Arquitetura](ARQUITETURA.md) | Componentes, persistência e estados |
| [Contexto de continuação](PROMPT_CONTINUACAO.md) | Ambiente e ponto de entrega atual |

Os relatos de [homologação do Flow](docs/homologacao-flow-autonomo.md),
[meta do Flow autônomo](docs/meta-flow-autonomo.md),
[auditoria](docs/correcoes-auditoria.md), [galeria/rótulo de IA](docs/galeria-e-rotulo-ia.md)
e [histórico de continuação](docs/historico-continuacao-2026-11-20.md)
registram versões e medições datadas até 20/11/2026. Contagens antigas de
testes e durações nesses relatos não descrevem necessariamente a versão atual.

## Dora e Alex offline

Em **Vozes offline · Dora e Alex**, escolha Dora (`pf_dora`, 42), Alex
(`pm_alex`, 43), Dora + Alex (alternância por trecho) ou uma voz PT-BR do Android
instalada para uso offline. Há prévias locais; ajuste o volume de mídia do
celular para ouvi-las. Padrão: Dora, velocidade base 1,00, ritmo Emocional.
A velocidade final permanece entre 0,80 e 1,25 em todos os ritmos.

O novo JSON do roteirista mantém `roteiro`, `legenda`, `prompt_visual` e
`direcao_voz`, acrescentando `cenas: [{"texto": "trecho exato", "clima": "curioso"}]`.
Os textos das cenas devem reproduzir o roteiro validado inteiro, na ordem,
sem acrescentar alegações ou omitir o CTA. `clima` é opcional: roteiros antigos
são separados por pontuação e recebem direção automática. Códigos:
`curioso`, `precisao`, `processo`, `tensao`, `conclusao`.

Na conferência, **Editar clima por cena e remontar com fotos reais** permite
ajustar cada trecho e produzir uma nova montagem local com as fotos aprovadas.
Essa ação substitui a versão de vídeo pela apresentação das fotos reais, usa a
voz configurada e exige nova conferência; não solicita geração ao Google.
O arquivo anterior é preservado se a montagem falhar. A mudança global de voz
vale para as próximas montagens; ela não modifica vídeos já exportados.

Os climas controlam escrita, cadência e trilha: Kokoro não tem tags nativas de
emoção. O foco continua sendo o produto vinculado, reconhecível desde a
abertura, com dados comprovados. O prompt proíbe depoimentos inventados,
benefícios sem comprovação e falsa urgência. As verificações visuais e a
aprovação humana continuam necessárias; a escolha de voz não garante decisões
de moderação da plataforma.

### Preparar e compilar

```bash
python3 scripts/preparar_kokoro.py
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
```

O script baixa o AAR sherpa-onnx 1.12.15 e o pacote Kokoro multilíngue v1.0,
verifica SHA-256 fixo, extrai modelo FP32, vozes e dados eSpeak para `vendor/`
e gera o manifesto dos assets. Nenhum caminho do projeto TikTok é necessário.
AAR, ONNX e BIN ficam fora do Git. O APK inclui todos os dados de voz;
na primeira utilização o app os copia com verificação de hashes para seu
armazenamento privado. Uma sessão de Kokoro atende todos os trechos da
montagem, salva WAVs de 24 kHz e é liberada antes do FFmpeg. As sessões são
serializadas, inclusive nas prévias, por causa do estado global do eSpeak.
A opção Android exige uma voz local instalada e não aceita vozes de rede.

Narração, prévias, trilha e montagem rodam no Android, sem Python, servidor ou
PC em runtime. A extração do anúncio e o roteirista IA/Gemini/Flow continuam
usando a rede quando solicitados pelo fluxo de produção.

Licenças e procedência: [vozes offline](docs/vozes-offline.md).

- [API Shopee opcional e conformidade](docs/api-afiliados-shopee.md) — modos, credenciais por instalação, catálogo, guarda e comissões.
