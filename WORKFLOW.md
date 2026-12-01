# ShopeeMachine · do produto à publicação

**Guia para quem está chegando** · Revisado em **26/11/2026**

O ShopeeMachine transforma um link de produto da Shopee em um vídeo vertical,
organiza a conferência e pode executar a postagem no próprio Android. Você
escolhe os produtos, autoriza a produção e aprova cada vídeo antes de publicar.
O modo noturno também pode buscar produtos e deixar os vídeos para conferir.

> **O caminho principal:** receber → produzir → conferir → aprovar → agendar
> ou publicar agora. **Vídeo pronto ainda precisa de aprovação humana.**

**Navegação:** [Fluxograma](#1-fluxograma-geral) · [Primeiro uso](#2-antes-do-primeiro-produto) ·
[Produção](#3-como-o-vídeo-é-produzido) · [Conferência](#4-a-decisão-humana) ·
[Publicação](#5-como-a-publicação-funciona) · [Modo noturno](#6-o-caminho-do-modo-noturno) ·
[Fila e recuperação](#7-como-ler-a-fila-e-resolver-pendências) ·
[Código](#8-onde-cada-parte-mora) · [GitHub e APK](#9-do-código-ao-apk)

## 1. Fluxograma geral

Azul indica trabalho do app; amarelo, decisão ou ação humana; verde, resultado;
roxo, configuração. As setas de retorno representam uma nova tentativa.

```mermaid
flowchart TD
    CONFIG["Configurar IA, permissões e perfil do celular"]:::config
    LINK["Compartilhar ou colar link da Shopee"]:::humano
    ESPERA["EM ESPERA<br/>Aguardando começar"]:::app
    INICIO["Tocar em Começar<br/>ou Começar todos em espera"]:::humano
    NOTURNO["Modo noturno opcional<br/>Busca um produto novo no ranking"]:::app
    FILA["Fila sequencial<br/>Um vídeo por vez"]:::app
    DADOS["Extrair anúncio e fotos<br/>Criar roteiro e legenda com IA"]:::app
    MOTOR["Produzir com o método configurado<br/>Gemini, Flow ou montagem local"]:::app
    MP4["Montar MP4 vertical<br/>Voz, legendas, trilha e foto real"]:::app
    PRONTO["PRONTO<br/>Disponível para conferência"]:::resultado
    REVISAO{"Assistiu e aprovou?"}:::humano
    REFAZER["Escolher como refazer o vídeo"]:::humano
    IMPORTAR["Importar vídeo ou<br/>remontar com fotos reais"]:::humano
    DESCARTAR["Descartar"]:::humano
    ACAO{"Como deseja publicar?"}:::humano
    AGENDA["Aprovar e agendar<br/>Aguardar horário e condições do Android"]:::app
    AGORA["Aprovar e iniciar agora"]:::humano
    MACRO["Executar macro da Shopee<br/>Vídeo, legenda, produto e rótulo de IA"]:::app
    MODO{"Preparar sem publicar<br/>está ligado?"}:::config
    FORM["Revisar formulário na Shopee<br/>Publicar manualmente e confirmar no app"]:::humano
    POST["Macro executa os passos de publicação"]:::app
    CONF{"Confirmação manual<br/>está ligada?"}:::config
    CONFERIR["Conferir resultado na Shopee<br/>Confirmar no app"]:::humano
    FIM["PUBLICADO<br/>Conforme o modo de confirmação"]:::resultado

    CONFIG --> LINK --> ESPERA --> INICIO --> FILA
    CONFIG -. "se ativado" .-> NOTURNO --> FILA
    FILA --> DADOS --> MOTOR --> MP4 --> PRONTO --> REVISAO
    REVISAO -- "Gerar novamente" --> REFAZER --> MOTOR
    REVISAO -- "Importar ou remontar" --> IMPORTAR --> MP4
    REVISAO -- "Descartar" --> DESCARTAR
    REVISAO -- "Sim" --> ACAO
    ACAO -- "Depois" --> AGENDA --> MACRO
    ACAO -- "Agora" --> AGORA --> MACRO
    MACRO --> MODO
    MODO -- "Sim: parar antes de Publicar" --> FORM --> FIM
    MODO -- "Não" --> POST --> CONF
    CONF -- "Sim" --> CONFERIR --> FIM
    CONF -- "Não" --> FIM

    classDef app fill:#e0f2fe,stroke:#0369a1,color:#0c4a6e
    classDef humano fill:#fef3c7,stroke:#b45309,color:#78350f
    classDef resultado fill:#dcfce7,stroke:#15803d,color:#14532d
    classDef config fill:#ede9fe,stroke:#7c3aed,color:#4c1d95
```

O diagrama mostra o caminho de sucesso. Falhas, envios incertos e pedidos de
desbloqueio seguem as regras de [recuperação](#7-como-ler-a-fila-e-resolver-pendências).
Refazer com um gerador remoto volta à geração antes de montar; importar um
arquivo ou remontar com fotos segue seu próprio preparo e exige nova conferência.

## 2. Antes do primeiro produto

| Preparação | Para que serve |
| --- | --- |
| Instalar o [APK mais recente](https://github.com/pedrond654/ShopeeMachine/releases/latest) | Executar o app no Android 11 ou superior |
| **Configurar Chaves de IA → Testar e Salvar Conexão** | Habilitar roteiro, legenda e análises; há provedor secundário opcional para falhas do principal |
| **Permissões Operacionais do Android** | Liberar acessibilidade, bateria sem restrições, alarmes, notificações, mídias e sobreposição conforme o Android |
| **Modo Trabalho** | Ativar a acessibilidade do ShopeeMachine e confirmar que o serviço está conectado e respondendo; obrigatório para entrar nas macros e iniciar produção |
| Conectar Shopee e os aplicativos Google escolhidos | Deixar login e acesso à geração de vídeo prontos antes de automatizar |
| Configurar **Ordem** e métodos habilitados | Definir quais geradores usar e em qual prioridade |
| **Escolher macro ativa** e conferir calibração | Usar o perfil do aparelho: Redmi Note 8, Moto G54, Poco M6 Pro 4G, Redmi 13C ou outro cadastrado |
| Conferir modos de publicação e limite diário | Escolher preparação sem publicar, confirmação do resultado e volume de postagens |

**Duas conexões diferentes:** a chave da API atende ao roteiro e às análises.
As contas conectadas aos aplicativos Gemini/Flow atendem à geração dos clipes.
Configurar uma delas não configura a outra. Chaves ficam cifradas pelo Android
Keystore; o app não armazena senhas das contas Google.

O PC serve para desenvolver e instalar. Narração offline, montagem e automação
rodam no celular. Extração do anúncio, chamadas de IA, geração remota e postagem
precisam de internet nas respectivas etapas.

As macros, a gravação, a calibração e o início da produção exigem **Modo Trabalho**.
Se a acessibilidade estiver marcada no Android, mas o serviço não responder, o app
bloqueia a entrada e orienta a desativar e ativar o serviço novamente. A fila não
inicia uma nova preparação enquanto o serviço estiver indisponível.

Na rolagem após publicar, o app fecha com **Voltar** o popup de compartilhamento
(inclusive a opção WhatsApp), confirma novamente o feed e só então desliza. Se o
popup reaparecer durante o minuto de navegação, essa verificação é repetida.

## 3. Como o vídeo é produzido

### Entrada e fila

Compartilhe um anúncio com o app ou use **Colar link de um produto**. O app
identifica o anúncio e evita duplicatas. O item fica em **EM ESPERA** até você
tocar em **Começar** ou **Começar todos em espera**. Autorizar um lote coloca
os itens na fila; a preparação, geração, análise e montagem são sequenciais.

### Conteúdo e imagens

O app extrai título, URL, descrição disponível e imagens do anúncio. O provedor de IA escreve
roteiro, legenda, direção visual e trechos da narração. O conteúdo passa por
regras de validação, incluindo identificação do produto e chamada para ação.

As fotos são avaliadas e até três aprovadas são usadas como base. Sem triagem
disponível ou aprovação, a produção para; fotos reprovadas não são reutilizadas.
A visão lê especificações nas fotos quando a descrição não traz esses dados.
A conferência humana continua necessária.

### Escolha do gerador

| Método | O que recebe | O que entrega à montagem |
| --- | --- | --- |
| **Gemini** | Prompt e até três fotos de referência | Um clipe; pedido de 10 segundos em 9:16 |
| **Google Flow** | Foto e prompt por cena | Duas cenas; pedido de 6 segundos por cena em 9:16 |
| **Montagem local** | Uma a três fotos reais | Apresentação animada do produto, produzida no Android |
| **Vídeo do celular** | Arquivo escolhido na conferência | Vídeo importado, com opção de preservar áudio e/ou legendas existentes |

Na opção **Padrão**, o app segue a ordem dos métodos habilitados. Um método
específico escolhido para o item é preservado; falhas pedem uma decisão em vez
de trocar silenciosamente. Desativar esse método nas configurações pode
devolver o item à ordem geral.

As contas Gemini cadastradas são alternadas ciclicamente. Falhas confirmadas
podem levar à próxima conta disponível; cotas têm espera por conta. Depois de
esgotar as disponíveis, o modo Padrão pode avançar ao próximo gerador. O Flow
permite uma repetição automática de falha confirmada elegível.

**Há dois tipos de alternativa:** trocar o provedor de API em uma falha de
requisição e trocar o gerador de vídeo. São configurações e decisões distintas.

### Análise das cenas e segunda tentativa

```mermaid
flowchart TD
    CLIP["Clipe remoto recebido"]:::app --> ANALISE{"Análise visual disponível?"}:::decisao
    ANALISE -- "Não" --> PAUSA["Preservar clipe e pausar<br/>Retomar análise sem nova geração"]:::espera
    ANALISE -- "Sim" --> FIEL{"Produto aprovado nas cenas?"}:::decisao
    FIEL -- "Sim" --> MONTAR["Concluir montagem e exportar<br/>Enviar à conferência humana"]:::resultado
    FIEL -- "Não" --> PRIMEIRA{"Primeira reprovação?"}:::decisao
    PRIMEIRA -- "Sim" --> CORRIGIR["Corrigir prompt com os defeitos<br/>Gerar outra vez no mesmo motor"]:::app --> CLIP
    PRIMEIRA -- "Não" --> PERMITE{"Padrão e montagem<br/>local habilitada?"}:::decisao
    PERMITE -- "Sim" --> FOTOS["Montagem com fotos reais"]:::app --> MONTAR
    PERMITE -- "Não" --> ERRO["Parar e informar o erro<br/>Operador escolhe como refazer"]:::espera

    classDef app fill:#e0f2fe,stroke:#0369a1,color:#0c4a6e
    classDef decisao fill:#ede9fe,stroke:#7c3aed,color:#4c1d95
    classDef espera fill:#fef3c7,stroke:#b45309,color:#78350f
    classDef resultado fill:#dcfce7,stroke:#15803d,color:#14532d
```

**Envio incerto, geração ativa ou download em andamento preservam a sessão.**
A alternância automática aguarda um desfecho seguro. Antes de substituir
manualmente uma sessão com erro, confira o histórico no aplicativo Google.

### Montagem final

O app monta MP4 **1080 × 1920**, com pelo menos **10 segundos**, preservando a
locução completa e incorporando uma foto real do produto. A duração solicitada
ao gerador não fixa a duração do vídeo final.

Nas montagens com narração local, entram voz PT-BR (Dora, Alex, alternância ou
voz offline do Android), legendas e música instrumental CC0 baixa sob a fala.
O clima de cada trecho orienta cadência e trilha. Arquivos importados ou clipes
com áudio preservado seguem as opções da montagem. Concluído o arquivo, o item
fica em **PRONTO**.

## 4. A decisão humana

Na conferência, assista ao vídeo inteiro e confira produto, fotos, fala,
legenda e resultado visual. A aprovação automática das cenas é anterior a essa
etapa e não substitui sua decisão.

| Sua decisão | O que acontece |
| --- | --- |
| **Aprovar para agenda** | Registra a aprovação; com a agenda ativa, recebe horário disponível |
| **Aprovar e iniciar agora** | A confirmação autoriza a execução imediata da publicação |
| **Gerar outro vídeo** | Permite escolher Padrão, Gemini, Flow ou local; retira aprovação/horário e volta à produção |
| **Editar clima por cena e remontar com fotos reais** | Faz nova montagem local com as fotos e a voz configurada; pede nova conferência |
| **Escolher vídeo do celular** | Importa o arquivo escolhido e encaminha para conferência |
| **Descartar** | Retira o item do caminho de publicação |

Mudar a voz global vale para próximas montagens. Para alterar um MP4 já pronto,
é preciso remontar e conferir novamente.

## 5. Como a publicação funciona

### Agenda ou ação imediata

A agenda recebe vídeos aprovados. O limite diário é configurável de **1 a 30**,
com **15 por padrão**; publicações imediatas também entram na contagem. Na grade
padrão de 15, os horários ficam entre **08h15 e 22h45**, no fuso configurado.
Outras quantidades redistribuem a grade entre 08h e 23h. Falta de internet pode
replanejar os horários restantes e levar o excedente ao próximo dia.

O Android pode despertar a tela, mas PIN, senha ou padrão exigem desbloqueio
humano. Uma reserva de tela coordena geração, gravação e postagem. Um formulário
pendente no modo sem publicar impede outra preparação de passar por cima dele.

### O que a macro faz

Toda automação começa com o volume de mídia em zero. A macro padrão prepara
o produto e executa **19 passos**. Em termos práticos:

1. Abre o anúncio, confere o título e renova a curtida do produto.
2. Abre a criação de vídeo e seleciona o álbum exato `FabricaAfiliados`, com
   somente o vídeo correto isolado e uma seleção confirmada.
3. Preenche a legenda e fecha teclado e camada de edição, preservando o texto.
4. Vincula o produto em **Minhas Curtidas → Mais Recente**, conferindo título e
   foto do primeiro curtido após renovar a curtida do anúncio original.
   Sem correspondência, para sem vincular um produto parecido.
5. Confirma produto, carrinho e rótulo de IA; segue o modo de publicação escolhido.

O nome do álbum e o pacote Android continuam usando nomes internos anteriores
ao ShopeeMachine. Cada perfil tem passos e calibração próprios; mudanças de
aparelho, escala ou interface podem exigir ajuste.

### Três resultados possíveis

| Configuração | Onde a automação termina | Próxima ação |
| --- | --- | --- |
| **Preparar postagens sem clicar em Publicar** ligado | Formulário preparado; `CONFERIR_PUBLICACAO` | Revisar na Shopee, publicar manualmente e confirmar o resultado no app |
| Preparação sem publicar desligada e **Pedir minha confirmação antes de postar** ligado | Macro pode postar; `CONFERIR_PUBLICACAO` | Conferir na Shopee e confirmar o resultado no app |
| Ambos desligados | Macro concluída pode registrar `PUBLICADO` | Conferir o resultado conforme sua rotina operacional |

> **`PUBLICADO` descreve o registro do app conforme o modo escolhido.** A
> conclusão dos toques pode registrar esse estado sem confirmação observada da
> Shopee. O campo `publicacaoObservada` distingue os casos; não há URL ou recibo
> oficial retornado por essa integração.

## 6. O caminho do modo noturno

O modo noturno vem **desligado**. Ao ligar, o padrão é **01h às 08h**, a cada
**30 minutos**, no fuso do app. O fim é exclusivo: a última busca é às 07h30.

```mermaid
flowchart LR
    ALARME["Horário dentro da janela"] --> LIVRE{"Celular e fila livres?"}
    LIVRE -- "Não" --> PULAR["Pular horário<br/>Sem acumular buscas"]
    LIVRE -- "Sim" --> RANK["Consultar Tendência<br/>ou Mais Vendidos"]
    RANK --> NOVO["Validar sinais do ranking<br/>e escolher anúncio novo"]
    NOVO --> PRODUZIR["Pipeline normal<br/>Produzir vídeo"]
    PRODUZIR --> PRONTO["PRONTO<br/>Conferência humana"]
    style PRONTO fill:#dcfce7,stroke:#15803d,color:#14532d
    style LIVRE fill:#fef3c7,stroke:#b45309,color:#78350f
```

O leitor busca vendas, nota e comissão exibidas na lista: pelo menos 20 vendas,
nota 4,5 e comissão positiva. Pula produtos já recebidos e registra a evidência
do ciclo. Uma busca sem candidato elegível ou com falha registra o motivo e
encerra sem criar vídeo.

**A busca noturna termina na preparação para conferência.** Publicações já
aprovadas continuam obedecendo à agenda normal, que tem configuração própria.
Veja [critérios, tentativas e horários](docs/modo-noturno.md).

## 7. Como ler a fila e resolver pendências

| Grupo no painel | Estados principais | O que significa / o que fazer |
| --- | --- | --- |
| **Em espera** | `AGUARDANDO_INICIO` | Link salvo; tocar em Começar para autorizar a produção |
| **Em produção / executando** | `PENDENTE`, `PREPARANDO` | Autorizado na fila ou preparando dados e conteúdo |
| **Em produção / executando** | `AGUARDANDO_FLOW`, `MONTANDO_FLOW` | Geração remota, espera/retomada ou montagem; os nomes também atendem Gemini e caminhos locais |
| **Em produção / executando** | `IMPORTANDO_VIDEO`, `EXECUTANDO` | Importando arquivo ou executando publicação |
| **Conferência e atenção** | `PRONTO` | Assistir e decidir o próximo passo |
| **Conferência e atenção** | `AGUARDA_DESBLOQUEIO` | Desbloquear o aparelho para permitir a retomada |
| **Conferência e atenção** | `CONFERIR_PUBLICACAO` | Conferir formulário ou resultado na Shopee antes de confirmar/repetir |
| **Conferência e atenção** | `ERRO` | Ler o detalhe da falha e escolher a recuperação apropriada |
| **Agendados e aprovados** | `APROVADO`, `AGENDADO` | Conferência aprovada; aguardando distribuição ou horário |
| **Publicados** | `PUBLICADO` | Resultado registrado conforme a configuração de confirmação |
| **Descartados** | `DESCARTADO`, `CANCELADO` | Item fora do fluxo ativo |

As recuperações dependem da etapa:

- **Sem internet na publicação:** o app adia/replaneja, preserva os vídeos e
  prepara a retomada quando a rede voltar.
- **Análise visual indisponível:** preserva os clipes e pausa; não consome outra
  geração só por falta do parecer.
- **Macro padrão falha antes de iniciar Publicar:** permite uma repetição
  completa; se falhar de novo, devolve o item a `PRONTO`, sem aprovação/horário,
  e a agenda segue com os demais.
- **Publicar já começou ou a execução foi interrompida:** mantém pendência de
  conferência; verifique a Shopee antes de tentar novamente.
- **Limpeza de armazenamento:** remove mídias de itens finalizados e resíduos
  elegíveis; preserva mídias ativas e os registros usados no histórico, limite
  diário e bloqueio de produtos duplicados.

As regras de repetição acima são da macro padrão com etapas de envio
identificáveis. Macros personalizadas por coordenadas têm comportamento próprio.

## 8. Onde cada parte mora

Para contribuir, siga o mesmo caminho do usuário no código. Os nomes abaixo
ficam em [`app/src/main/java/br/fabricaafiliados/autonomo/`](app/src/main/java/br/fabricaafiliados/autonomo/).

| Parte do fluxo | Implementações de entrada |
| --- | --- |
| Painel, configuração e entrada | `PainelActivity`, `SetupWizardActivity`, `ShopeeShareReceiverActivity`, `FilaCompartilhamento` |
| Banco, estados e fila sequencial | `Dados`, `FilaLocal` / `ProducaoWorker` |
| Dados do anúncio e conteúdo | `ExtratorShopee`, `ClienteIa`, `FallbackIa`, `ConteudoUgc`, `FotosBase` |
| Seleção e execução dos geradores | `MetodoGeracao`, `OrdemGeracao`, `FlowRepositorio`, `GeminiAutomatico`, `FlowAutomatico` |
| Sessões e downloads recuperáveis | `FlowAutoStore`, `SessaoFlow`, `FlowDownloads`, `ContasGemini`, `CotaGemini` |
| Análise, montagem e áudio | `AnaliseVideoProduto`, `RevisaoVisual`, `MontagemFlowWorker`, `VideoRenderEngine`, `Narrador`, `TrilhaInstrumental` |
| Importação e conferência | `ImportacaoVideo`, `ConferenciaActivity`, `ConclusaoVideo` |
| Agenda e publicação | `Agenda`, `Publicacao`, `ShopeeAutoPosterService`, `MacroEngine`, `MacroPadraoShopee` |
| Modo noturno e manutenção | `ModoNoturno`, `AgendaNoturna`, `GarimpoNoturno`, `RankingNoturno`, `LimpezaArmazenamento` |

O banco Room conserva produtos, postagens, aprovações, horários e ciclos
noturnos. Pacotes e sessões em arquivos guardam os detalhes de geração e
download. Os workers e alarmes usam esses registros para coordenar a execução
e a retomada após interrupções.

## 9. Do código ao APK

O repositório já possui um workflow do GitHub Actions para distribuir o app:

```mermaid
flowchart LR
    PUSH["Push na main<br/>ou execução manual"] --> AMBIENTE["GitHub Actions<br/>JDK 17 e Python 3.12"]
    AMBIENTE --> VOZES["Preparar dependências<br/>e vozes Kokoro"]
    VOZES --> BUILD["Gradle assembleDebug"]
    BUILD --> RELEASE["Release latest<br/>ShopeeMachine.apk"]
    RELEASE --> ANDROID["Baixar e instalar<br/>no Android"]
    style RELEASE fill:#dcfce7,stroke:#15803d,color:#14532d
```

Esse é o pipeline de distribuição; ele compila um APK debug e atualiza a release
`latest`. O workflow atual não executa a suíte de testes. Compilar/publicar um
APK e validar o funcionamento em um aparelho são etapas diferentes.

| Para continuar | Referência |
| --- | --- |
| Instalação, build local e comandos | [README](README.md) |
| Componentes, persistência e transições detalhadas | [Arquitetura](ARQUITETURA.md) |
| Tentativas, contas e troca de geradores | [Ordem dos geradores](docs/ordem-geracao.md) |
| Fila manual e análise das cenas | [Fila e revisão visual](docs/fila-manual-e-revisao-visual.md) |
| Android, bloqueio e agenda | [Agenda com tela apagada](docs/agendamento-tela-apagada.md) |
| Vozes, dependências e licenças | [Vozes offline](docs/vozes-offline.md) |
| Validação antes de alterar o app | [Guia de testes](docs/testes.md) |
| Automação de build e release | [Workflow do GitHub Actions](.github/workflows/publicar-apk.yml) |

Os fluxogramas usam Mermaid e podem ser lidos diretamente na visualização
Markdown do GitHub. Ao mudar estados, decisões ou comportamento de publicação,
atualize este guia junto com a implementação.


## 10. API de Afiliados Shopee (opcional)

Em **API de Afiliados Shopee**, teste e salve AppID/Secret e selecione **Com API**.
Cada instalação configura sua conta; o APK não contém credenciais. Sem API
permanece o padrão e pode ser reativado imediatamente.

Com API usa título/capa oficiais, descrição e galeria do catálogo e garimpo
noturno por HTTP em background. Antes da macro, revalida oferta e comissão.
Oferta inválida ou validação indisponível devolve o item à conferência sem
consumir horário. Publicação, rótulo IA, curtida e carrinho continuam na macro.

Os dois modos bloqueiam conteúdo comercial em roteiro/legenda, classificam
riscos e exigem quantidade correta para kits idênticos. Métricas financeiras
aparecem somente na conferência interna. Painel/Radar mostram comissões em
Com API; sincronização manual ou opcional a cada 12 horas.
Veja [configuração, filtros e limites](docs/api-afiliados-shopee.md).

## Recursos de lote e noite (01/12/2026)

- **Vídeos:** marque lojas para **Começar selecionadas** ou **Recomeçar
  selecionadas**. A sequência mantém um vídeo por vez e preserva pedidos/clipes.
- **Produtos → Modo noturno:** escolha busca simples ou Farmação, com subopções
  próprias e limites por janela. [Configuração noturna](docs/modo-noturno.md).
- **Postar → Postagem em massa:** selecione vídeos já aprovados e escolha base e
  variação entre postagens. Padrão 120 ± 30s, a partir do término da anterior.
  [Lotes e recuperação](docs/postagem-em-massa.md).
- Novas montagens terminam entre 11 e 12s; o alvo varia pelo roteiro. Vídeos já
  concluídos não são modificados sem uma nova montagem explícita.

No lote, **Postar locais validados sem conferência** dispensa a revisão dos locais
com voz offline/Gemini auditada. O Gemini visual aprovado pela IA fica separado
para conferência. **Postar duas ou mais versões separadamente**, na conferência,
prepara posts independentes. **Repetir os mesmos vídeos neste lote** permite
quantidade e intervalo mínimo; não vem ativado em um lote novo. Consulte
[versões e repetições](docs/postagem-em-massa.md).
