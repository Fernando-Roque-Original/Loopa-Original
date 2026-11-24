# Arquitetura do aplicativo Android

Estado da implementação revisado em **21/11/2026**. O [README](README.md)
descreve a operação; os [ajustes de produção](docs/ajustes-producao-e-conferencia.md)
registram a validação mais recente. Os executores operam as interfaces Google e
Shopee no Android; a geração de roteiro e as análises usam o provedor de IA configurado.

## Componentes

Os arquivos Kotlin abaixo estão em `app/src/main/java/br/fabricaafiliados/autonomo/`.

| Responsabilidade | Implementação principal |
| --- | --- |
| Receber e deduplicar links | `ShopeeShareReceiverActivity`, `FilaCompartilhamento`, `LinkShopee`, `ExtratorShopee` |
| Persistir a fila e suas transições | `Dados` / Room (`FabricaDb`, `FabricaDao`), `FilaLocal` |
| Preparar conteúdo e fotos | `ProducaoWorker` (em `FilaLocal.kt`), `ClienteIa`, `ConteudoUgc` (`RegrasUgc`), `FotosBase` |
| Configurar prioridade e alternar método | `FlowRepositorio`, `OrdemGeracao`, `RevisaoVisual` |
| Gerar no Google Flow | `FlowAutomatico`, `FlowInterface`, `ControlesFlow` |
| Gerar no Gemini e alternar contas | `GeminiAutomatico`, `ContasGemini`, `CotaGemini`, `EnvioGemini` / `MonitorGemini`, `ReferenciasGemini` |
| Persistir intenção e recibos de geração | `SessaoFlowAuto` (em `SessaoFlow.kt`), `FlowAutoStore`, `FlowDownloads` |
| Montar/exportar vídeo | `MontagemFlowWorker`, `VideoRenderEngine`, `TrilhaInstrumental`, `MotionDesignLocal` (`PlanejamentoAudioLocal`, `LegendasAss`) |
| Comparar cenas com o produto | `AnaliseVideoProduto`, `ClienteIa` |
| Reaproveitar vídeo escolhido pelo usuário | `ImportacaoVideo` / `ImportacaoVideoWorker` |
| Conferir e aprovar | `ConferenciaActivity` (`PreviaVideo`), `ConclusaoVideo` |
| Distribuir horários e despertar | `Agenda`, `FilaLocal`/`AgendaReceiver`/`DesbloqueioReceiver`, `DespertarAgenda`/`DespertarAgendaActivity`, `ReservaTelaPublicacao`, `ResumoAgenda` |
| Executar publicação | `Publicacao`, `ShopeeAutoPosterService`, `MacroEngine`, `MacroPadraoShopee` |
| Identificar controles e mídia | `BoxDetector`, `SelecaoGaleria`, `GaleriaHelper`, `SelecaoCurtidos`, `CurtidaProduto`, `ReinicioShopee`, `RotuloIaDetector` |

## Dados e arquivos

Room está na versão **2**, com migração aditiva 1→2. Os esquemas versionados
ficam em `app/schemas/br.fabricaafiliados.autonomo.FabricaDb/`.

| Entidade | Função e restrições |
| --- | --- |
| `Produto` | Origem única, URL canônica, loja/item com índice composto único, título e URLs das imagens |
| `PostagemAgendada` | Uma postagem por produto, horário único, estado, URI/hash, roteiro/legenda, fotos de base e registro de aprovação/publicação |
| `Macro` / `PassoMacro` | Biblioteca de perfis por nome/celular, pacote alvo, sequência ordenada, seletores, texto, gestos e pausas |
| `ConfiguracaoApp` | Provedor/modelo/endpoint, referência da chave, setup, agenda e fuso |

As chaves de API ficam cifradas via Android Keystore. Preferências operacionais
registram macro escolhida, confirmação manual, preparação sem publicar, ordem
dos geradores e contas Gemini; essas contas guardam e-mails, não senhas.

- `filesDir/perfis_macro/<macroId>/`: boxes calibrados e templates independentes por macro; a migração preserva a macro legada/ID e suas referências de template. A preferência `macroPublicacao` escolhe o perfil, e o executor/calibrador mantêm o ID durante a operação.
- `filesDir/videos/<id>/`: fotos de base persistentes para conferência e regeneração.
- `filesDir/flow/<id>/pacote.json`: prompts, motor, ordem, versão, direção de voz,
  indisponibilidades e contas Gemini já tentadas.
- `filesDir/flow/<id>/sessao-auto.json`: fases, projetos, intenção de envio,
  recibos, baseline de download, hashes e cancelamento. Sessões anteriores são arquivadas.
- `cacheDir`: intermediários de produção/montagem, apagados ao concluir o trabalho.
- MediaStore / `Movies/FabricaAfiliados/`: vídeos finais exportados. Remover da
  fila cancela a produção, mas preserva o vídeo já exportado.

## Estados da postagem

```mermaid
stateDiagram-v2
    [*] --> AGUARDANDO_INICIO: link recebido
    AGUARDANDO_INICIO --> PENDENTE: Começar ou Começar todos
    PENDENTE --> PREPARANDO: reserva exclusiva do pipeline
    PREPARANDO --> PRONTO: montagem local concluída
    PREPARANDO --> AGUARDANDO_FLOW: pacote de geração preparado
    PREPARANDO --> ERRO: extração ou produção falhou
    AGUARDANDO_FLOW --> MONTANDO_FLOW: clipes prontos ou alternativa local
    MONTANDO_FLOW --> PRONTO: MP4 exportado
    MONTANDO_FLOW --> AGUARDANDO_FLOW: prompt corrigido e segunda tentativa ou fallback local
    MONTANDO_FLOW --> AGUARDANDO_FLOW: montagem ou análise indisponível
    PRONTO --> IMPORTANDO_VIDEO: usuário escolhe arquivo
    IMPORTANDO_VIDEO --> PRONTO: importação e montagem concluídas
    PRONTO --> APROVADO: aprovação humana
    PRONTO --> EXECUTANDO: aprovar e iniciar agora
    PRONTO --> DESCARTADO: descarte humano
    APROVADO --> AGENDADO: reserva de horário
    AGENDADO --> AGUARDA_DESBLOQUEIO: tela indisponível
    AGUARDA_DESBLOQUEIO --> AGENDADO: retomada após desbloqueio
    AGENDADO --> EXECUTANDO: macro reservada
    APROVADO --> EXECUTANDO: ação imediata
    AGENDADO --> CONFERIR_PUBLICACAO: publicação assistida
    EXECUTANDO --> CONFERIR_PUBLICACAO: preparo sem postar ou confirmação manual
    EXECUTANDO --> PUBLICADO: resultado registrado
    EXECUTANDO --> APROVADO: macro falhou no modo normal
    EXECUTANDO --> PRONTO: preparo sem publicar falhou
    CONFERIR_PUBLICACAO --> PUBLICADO: operador confirma
```

O diagrama destaca os caminhos principais. Cancelamento, falhas de importação,
reprovação com regeneração e conciliação de duplicatas têm transições próprias
em `Dados.kt`. Não se deve alterar estado com SQL avulso para contornar aprovação.

`PRONTO` não entra na grade. A aprovação imediata usa uma reserva atômica
`PRONTO → EXECUTANDO`, com `aprovadaEm`, para impedir dois disparos simultâneos.
O modo sem publicar termina em `CONFERIR_PUBLICACAO` sem marcar data de publicação.
Pendências desse modo impedem a agenda de abrir outra preparação sobre o formulário.

`FilaLocal` reserva a produção em transação. Só um item passa por preparação,
geração, análise e montagem por vez; os demais autorizados ficam em `PENDENTE`.
`AGUARDANDO_INICIO` nunca é consumido pela recuperação do Android.

## Geração, rotação e recuperação

A ordem do painel é copiada para o pacote. `OrdemGeracao` verifica instalação,
internet e cotas antes de operar um aplicativo remoto. A troca automática exige
cenas em `PREPARAR`, `FALHOU_CONFIRMADO` ou `CONCLUIDA`, com ao menos uma pendente;
envio incerto, geração ativa, resultado ou download não autorizam troca automática.

No Gemini, a conta é reservada antes da seleção na interface e vinculada à
versão do pacote. A rotação continua da última tentativa entre vídeos. Falhas
antes do envio ou falhas confirmadas sem vídeo tentam as demais contas; cotas
ativas são puladas. O pacote persiste as contas já tentadas, evitando ciclo
infinito no mesmo vídeo. Somente ao esgotar as disponíveis segue outro motor.

No Flow, uma falha confirmada permite uma repetição automática, com sufixo `-T2`
e recibo anterior preservado. Esgotado esse limite, a ordem pode avançar ao
próximo método. A tela também oferece nova tentativa explicitamente autorizada.

A intenção de Gerar/Baixar é persistida **antes** do toque. O download exige
arquivo novo em relação ao baseline, publicado, não vazio e do proprietário
esperado. Ambiguidade e clipes duplicados interrompem a associação.

Mudanças explícitas de ordem/gerador sincronizam pendências elegíveis e podem
recriar sessões com erro. Essa operação é diferente da alternância automática;
confira o resultado remoto antes de substituir uma sessão interrompida.

## Render, fotos e voz

O build usa `dev.ffmpegkit-maintained:ffmpeg-kit-full:6.0.3`, H.264 via MediaCodec
com entrada NV12 e áudio AAC. A saída validada é 1080×1920, com áudio e pelo
menos 10s. O alvo mínimo do planejamento é 10,1s; a locução usa velocidade
natural e amplia a duração necessária, em vez de ser cortada para caber.

Gemini pede 10s e exige clipe 9:16; Flow pede duas cenas de 6s, com download
automático aceitando 5,5–8,5s por cena. Esses números são pedidos/validações de
entrada, não limites fixos do MP4 final. Vídeo importado pode preservar áudio
e/ou legendas conforme a escolha na conferência.

A triagem de fotos aceita catálogo e demonstração; pede rejeitar rosto frontal
nítido e banners que sejam somente cupons/frete ou sem produto. No código atual,
indisponibilidade dessa triagem não reprova a foto, e se todas as até quatro fotos
avaliadas forem reprovadas, `ProducaoWorker` ainda aproveita até três imagens
baixadas diretamente do anúncio. Já a análise das cenas geradas compara a
referência (até três fotos no Gemini) com quadros de 15%, 50% e 85% do vídeo.
A primeira reprovação corrige o prompt e inicia uma segunda geração no mesmo
motor; a segunda reprovação segue para montagem local. Análise indisponível pausa
sem gastar geração nem substituir o clipe. `correcoes_visuais` persiste no pacote.
Veja [fila e revisão visual](docs/fila-manual-e-revisao-visual.md).

A foto real é incorporada ao MP4 no canto superior esquerdo. A conferência deve
verificar identidade do produto, fala, legenda e resultado visual mesmo assim.
`RegrasUgc` exige gancho, CTA, legenda com identificação do produto, até 149
caracteres e duas ou três hashtags; recusa preço e emoji na legenda.

## Macro, agenda e confirmação

O modo noturno tem configuração e alarme próprios (`ModoNoturno`,
`ModoNoturnoReceiver`, `AgendaNoturna`), sem publicar. A navegação de leitura
(`GarimpoNoturno`) consulta o ranking real, entra na página normal do anúncio e
copia o link. Uma transação grava um produto novo e o resultado de um único
`CicloNoturno`. A produção usa o pipeline existente e termina em `PRONTO`.
Escolhas específicas ficam em `PostagemAgendada.metodoGeracao`; a origem
noturna fica em `.modoNoturno`. Room migra 2→3→4 preservando dados.
Veja [configuração, critérios e limites](docs/modo-noturno.md).

A macro padrão tem **19 passos**; a renovação da curtida ocorre na preparação,
antes deles. Usa Minhas Curtidas/Mais Recente e o primeiro produto, sem pesquisa.
A seleção de mídia exige álbum exato e arquivo isolado; o rótulo de IA precisa
ser confirmado ativo. `EdicaoLegendaShopee` identifica campo e `rl_overlay`:
fecha o teclado e toca a própria máscara antes de acessar produto/IA/Postar,
confirmando texto preservado e máscara ausente. O OK exige texto exato;
OCR não substitui identidade exigida por metadado. Capturas de acessibilidade
são serializadas com intervalo de 650 ms e até três tentativas quando o Android
responde `ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT`.
`btn_post_final` exige metadado explícito e é pulado se
a tela anterior já fechou a publicação e retornou ao feed/home; após postar,
`NavegacaoPosPostagem` e `MacroEngine` confirmam o feed `Live e Vídeo`, fecham
teclado virtual (`TYPE_INPUT_METHOD`) ou sobreposição editável e revalidam a tela
antes de cada deslize. A macro padrão é criada e escolhida no painel se não
houver outra definida. O modo de confirmação manual vem desligado por padrão.

Executar os toques não fornece recibo oficial da Shopee. A conclusão pode ser
registrada como `PUBLICADO` sem observação externa, conforme a configuração,
e o campo `publicacaoObservada` conserva essa diferença. Com confirmação manual,
o operador decide o desfecho; preparar sem publicar sempre deixa a decisão pendente.

A agenda tem 15 centros horários, de 08h30 a 22h30, deslocados em ±7–15 minutos:
janela final 08h15–22h45, no fuso configurado. Publicações imediatas também entram
no limite diário. A seed persistida conserva a grade após reinício.

Uma reserva exclusiva coordena Flow, Gemini, gravação e publicação. O despertar
da agenda tem prazo de 6s e não remove bloqueio seguro. A manutenção da tela
é liberada no `finally`, com teto de 15 minutos na publicação. A notificação
permanente da agenda informa planos; não comprova publicação.

## Evidências e limites

Em 21/11/2026 foram registrados 159 testes JVM aprovados e 25 instrumentados
isolados para fila/revisão/referências, além de testes de
contas, rotação, seleção de curtidos, renovação real da curtida e rolagem
pós-postagem do feed (`PosPostagemFeedDeviceTest`) no Redmi Note 8.
Os ciclos reais de Flow/Gemini anteriores e os testes de despertar estão nos
[guias de validação](README.md#documentação), com suas datas e limites.

A homologação está ligada à interface e ao aparelho observados. Não comprova
15 publicações reais por dia, operação em qualquer versão, fidelidade de toda
geração futura ou publicação efetiva apenas pela execução da macro. Consulte
o [guia de testes](docs/testes.md) antes de reproduzir ensaios no aparelho de uso.
