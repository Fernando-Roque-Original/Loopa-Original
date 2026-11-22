# Macro Shopee: home, curtida e proteção de conteúdo

Atualização de 22/11/2026: a curtida espera a página do produto correto e o
coração estáveis por 1,2s antes de cada toque. O gesto usa o centro do coração
medido na árvore atual, sem acionar ancestrais do layout; faz uma rolagem curta
se o título estiver confirmado e o coração não estiver visível. Cada mudança
de estado precisa ser confirmada na página do mesmo produto. Isso cobre o
reposicionamento de preço e outras seções em anúncios internacionais.

Ao reconectar a acessibilidade, execuções interrompidas voltam para
`CONFERIR_PUBLICACAO`, preservando o vídeo. A reserva da tela espera essa
recuperação; cancelamento de uma macro também registra a interrupção.
Confira na Shopee antes de repetir: o app não presume que uma execução
interrompida publicou ou deixou de publicar.

Documentação revisada em **21/11/2026**. Antes de executar os **19 passos**
da macro padrão da Shopee (`MacroPadraoShopee`), `MacroEngine.reproduzir` prepara
o estado inicial do aplicativo na janela ativa:

1. **Preparação inicial da home (`reiniciarAplicativo`):** confirma a aba
   **Live e Vídeo** na janela ativa da Shopee. Ter apenas o processo aberto ou
   qualquer raiz do pacote não basta; uma home já correta não é encerrada nem
   recebe Voltar.
2. **Renovação da curtida do anúncio (`curtirProduto`, quando há `LINK_PRODUTO`):**
   abre a página do anúncio na Shopee, confirma o título do produto
   (`labelProductPageProductName` validado por `RegrasUgc.validarProdutoNoTexto`),
   localiza o controle de curtida (`CurtidaProduto`) e renova a curtida: se já
   estiver curtido, descurte, confirma a remoção e curte novamente confirmando o
   estado final. Em seguida, chama `reiniciarAplicativo` novamente para retornar
   à home antes do passo 1.
3. **Execução da macro (19 passos):** inicia em `live_video` e segue até a
   seleção de mídia (álbum exato `FabricaAfiliados` com vídeo isolado), legenda,
   seleção em **Minhas Curtidas / Mais Recente** (primeiro item sem pesquisa),
   confirmação do rótulo de IA, validação do carrinho laranja e passos de
   postagem (ou parada antes de `btn_post` no modo **Preparar postagens sem
   clicar em Publicar**).

## Recuperação da home e proteção de conteúdo

A árvore precisa concordar em duas leituras antes de cada decisão em
`ReinicioShopee.decidir`. Se a tela estiver carregada e fora da home, são
permitidos até oito Voltar (`MAX_VOLTAS = 8`), sempre com nova leitura antes de
outro toque. Splash, árvore vazia e janela de outro pacote retornam `AGUARDAR`
e não autorizam Voltar. Ao atingir o teto, há um relançamento com
`NEW_TASK`/`CLEAR_TASK` e reabertura limitada via Home; o prazo total padrão é
de 45s. Nenhum relançamento dispensa a confirmação da home.

A intenção do launcher não é tratada como prova de reinício: seu efeito depende
da tarefa escolhida pelo Android ([referência FLAG_ACTIVITY_CLEAR_TASK](https://developer.android.com/reference/android/content/Intent#FLAG_ACTIVITY_CLEAR_TASK)).
A condição de sucesso é a árvore observada.

Editor com campo de legenda (`et_caption`), confirmação de salvar/descartar e
alvos ambíguos retornam `PRESERVAR` ou `AMBIGUO`, interrompendo com motivo
explícito. O operador resolve o rascunho antes de tentar novamente; não há
descarte, salvamento ou confirmação automática de diálogo.

O ícone `tab_bar_button_video_and_live` e o texto `Live e Vídeo` podem aparecer
em regiões separadas da mesma aba, como no Redmi Note 8. `indiceAcionavel` em
`BoxDetector` identifica se pertencem ao mesmo ancestral clicável. Dois alvos
acionáveis diferentes continuam sendo `AMBIGUO` e não são desempatados por
coordenada calibrada.

O passo `live_video` usa esse reconhecimento (`exigirMetadado = true`), toca o
nó e exige a pós-condição **Criar** (sem fallback de coordenada).

## Caminhos abrangidos

- `MacroEngine.reproduzir`: preparação da home, renovação da curtida (quando há
  `LINK_PRODUTO`) e nova preparação da home antes do primeiro passo.
- `Publicacao.executar` / retomada da agenda: entram na mesma reprodução.
- `testarSelecaoGaleria` (`acao=teste_galeria`): exige a mesma home.
- Passo avulso do editor/calibrador: preserva a tela corrente.
- Diagnóstico `acao=teste_album`: mantém a lista de álbuns já aberta.

Não há reinício durante uma macro em andamento. Outros aplicativos conservam
seu comportamento de abertura.

## Reprodução atual

Para comandos atuais de compilação e execução isolada do `ReinicioShopeeDeviceTest`
e demais testes de aparelho com `-s SERIAL`, consulte [o guia de testes](testes.md).
Após instalação ou instrumentação, confira o vínculo da acessibilidade e garanta
que o atalho flutuante de acessibilidade do próprio app não esteja sobre **Criar**
(o atalho pode desligar o serviço ao receber toque sobre a área do botão).

---

## Registro histórico da entrega de 20/11/2026

> Esta seção preserva integralmente os arquivos, comandos e medições datadas
> da validação realizada em **20/11/2026** no Redmi Note 8 (`ginkgo`,
> `1242de28`, Android 13). Contagens antigas de testes e durações locais de
> `9,67s` pertencem àquela revisão anterior aos ajustes de 21/11/2026.

### Arquivos da entrega de 20/11/2026

| Arquivo | Mudança |
| --- | --- |
| `ReinicioShopee.kt` | Decisão pura entre aguardar, pronto, Voltar, relançar, preservar e ambiguidade. |
| `ShopeeAutoPosterService.kt` | Executa recuperação com limite/pós-condições, coleta só da janela ativa e prepara o teste de galeria. |
| `BoxDetector.kt` | Candidato registra o ancestral acionável para identificar uma única aba. |
| `MacroEngine.kt` | Prepara a home só na reprodução; `live_video` exige metadado e confirmação de Criar. |
| `Publicacao.kt` | Propaga motivo específico da falha ao detalhe da postagem. |
| `EnvioGemini.kt` e `EnvioGeminiTest.kt` | Envio no Compose identificado mesmo com `clickable=false`, com recusa de ambiguidade antes de armar envio. |
| `ReinicioShopeeTest.kt` | Decisões, splash, diálogos, editores, pacotes, limite e ícone/rótulo reais do Redmi. |
| `ReinicioShopeeDeviceTest.kt` | Opt-ins de recuperação real 3× e abertura Google a frio; sem geração/publicação. |
| `PrepararHomologacaoFlowDeviceTest.kt` | Cópia isolada com motor explícito, transação, referência atual e cancelamento de preparação incompleta. |
| `CotaGeminiDeviceTest.kt` | Preferências isoladas; persistência, prazo, indisponibilidade, expiração e liberação manual. |
| `RenderDeviceTest.kt` | Uma/três fotos, codecs, resolução, duração, laterais, contraste card/blur e legenda acima do centro. |
| `FlowDeviceTest.kt` | Fixa o motor sem mudar a preferência do usuário e exige montagem de 12s. |
| `MotionDesignELegendasTest.kt` | Preservação das palavras e separação de espaços, tabulação e quebra de linha. |

### Evidências registradas em 20/11/2026

- 110 testes JVM sem falhas/erros naquela data, recompilados com `--rerun-tasks`.
- Recuperação real da biblioteca da Shopee repetida 3×: em todas, dois Voltar,
  home confirmada, `live_video` com `exigirMetadado=true` por TEXT/DESC e
  pós-condição Criar. Nenhuma seleção de mídia ou publicação nesse ensaio.
- 35 testes instrumentados selecionados aprovados em 134,7s (cota, fila, agenda,
  galeria, sessões, render local, Flow e fechamento do vídeo).
- Render local de uma/três fotos naquela revisão: H.264/AAC, 1080×1920, vídeo
  de `9,666667s`, áudio de `9,670s` (a versão atual expandiu a duração mínima
  para `10,1s` / `>= 10s`). Contraste do card >154 e do fundo <3; legenda branca
  acima do centro com >1700 pixels amostrados; laterais não pretas.
- Flow com clipes controlados: montagem de 12s terminou `PRONTO` sem aprovação,
  mantendo bloqueio do agendamento.
- O teste de abertura a frio confirmou o Flow; no Gemini encontrou inicialmente
  consentimento "Get started" (autorizado pelo dono para continuar a prova).

Resultados locais daquela rodada em `saida/validacao-2026-11-20/` (ignorado pelo
Git). O relançamento `CLEAR_TASK` após oito Voltar e o diálogo de rascunho
tinham cobertura JVM; não foram provocados destrutivamente no aparelho de uso.

#### Gemini a frio (20/11/2026)

Após autorização para "Get started", o teste de abertura a frio de Flow e Gemini
passou (14,7s), sem enviar geração. A tentativa real seguinte confirmou o anexo
e o prompt, mas o seletor antigo exigia `clickable=true` no rótulo `Send`. O
dump real mostrou `Send` e o container
`assistant_robin_input_send_button_compose` habilitados, ambos não clicáveis.
`EnvioGemini` passou a resolver esse par por identidade e sobreposição,
recusando alvos separados e mantendo a intenção persistida antes do toque.

#### Ciclo real na conta corrigida (20/11/2026)

O dono corrigiu a conta do Gemini durante a validação (com acessibilidade
suspensa até avisar). Foi comparado o identificador da conta antes/depois da
abertura a frio, sem acionar seletor de conta pela automação. O pedido anterior
`#131` ficou preservado em `RESULTADO` com erro de retomada, sem novo envio na
outra conta.

Na cópia `#132` (fonte `#23`), o executor abriu o Gemini a frio, anexou a foto,
preencheu o prompt, armou e enviou uma única solicitação, observou o resultado,
armou/baixou e montou o vídeo sem intervenção por etapa (reconhecendo também
`Show player controls` além de `Mostrar controles do player`):

- Fonte: H.264/AAC, `720×1280`, vídeo `10s` / áudio `10,026667s`.
- Final: H.264/AAC, `1080×1920`, vídeo e áudio `10s` (MediaStore `1002134965`).
- Banco: `PRONTO`, `aprovadaEm` e `horario` nulos; conferência aberta
  automaticamente.
- A cópia de teste foi removida pela lixeira instrumentada depois da prova,
  mantendo o MP4 exportado e os dados originais do `#23`.

Não se esgotou a cota para provocar um aviso real: o texto real de limite em
produção segue pendente de captura.

#### Flow real e limitação de primeira utilização (20/11/2026)

A cópia `#133` foi preparada explicitamente para Flow, com duas cenas de 6s e
sem alternativa automática de motor. A abertura a frio criou/retomou o projeto
correto. Ao anexar a referência, o Flow exibiu o aviso de direitos de uso com
Cancelar/Concordo em vez do seletor de arquivos. A sessão parou em `PREPARAR`,
sem `envioArmadoEm` em nenhuma cena e sem consumir geração.
