# Revisão dos repositórios e arquitetura recomendada

Esta nota registra o que foi aproveitado dos repositórios avaliados e o que ficou fora para manter a conta dentro dos fluxos oficiais.

## O que valeu a pena aproveitar

| Fonte | Padrão útil | Aplicação na Fábrica |
|---|---|---|
| [flow_automation_tool](https://github.com/MuazAshraf/flow_automation_tool) | fila de prompts, download automático, progresso e histórico | Fila Flow por sessão, timeline de cenas, Auto-Watcher e eventos idempotentes |
| [gflow-cli](https://github.com/swissmarley/gflow-cli) | usar o Chrome real autenticado, download pelo menu nativo e lotes | A extensão trabalha na aba real do Flow e a Central captura somente downloads novos |
| [flow-agent](https://github.com/kodelyx/flow-agent) | separar CLI, REST e MCP e declarar modelo, aspecto e duração | Pacote `roteiro.json`, prompts por cena e futura ponte opcional para CLI/REST |
| [Generate AI Viral Videos](https://github.com/hassanrauf1/Generate-AI-Viral-Videos-with-Seedance-and-Upload-to-TikTok-YouTube-Instagram) | pipeline ideia → cenas → montagem → metadados | Roteiro, clipes, montagem, capa, legenda e status ficam no mesmo projeto |
| [TiktokAutoUploader](https://github.com/makiisthenes/TiktokAutoUploader) | CLI tipada, agendamento e erros classificados | O painel separa preparação, confirmação e auditoria; a publicação final usa fluxo oficial |
| [shpee](https://github.com/nsiregar/shpee) | wrapper simples para `generateShortLink` da Shopee | `fabrica/shopee.py` mantém a geração de link oficial opcional |
| [BlueBot](https://github.com/SaulloGabryel/BlueBot) | filtros, links oficiais e logs | Radar e logs locais filtram produtos antes de produzir conteúdo |

Na busca atual do tópico `tiktok-automation-script`, também apareceram [Cineloop](https://github.com/AbubakarAmin/Cineloop), com foco em edição agentic, e [TickTock-Automation](https://github.com/Developer359/TickTock-Automation), com Supabase, Buffer e agendamento. Eles são referências para uma futura esteira de calendário; não foram colocados no caminho inicial porque a conta ainda precisa publicar manualmente e validar o formato.

## O que não foi incorporado

Não usamos bypass de CAPTCHA, evasão de detecção, compra de seguidores, comentários automáticos ou múltiplas contas. Esses atalhos aumentam a chance de bloqueio e não são necessários para gerar o vídeo, anexar o produto e publicar.

## Correção principal da imagem no Google Flow

1. A Central disponibiliza a foto com CORS para a extensão.
2. A extensão abre o controle de imagem do Flow.
3. Ela aguarda o `input[type=file]` criado pelo Flow e envia o arquivo real.
4. Se o build do Flow não expuser esse input, tenta paste e deixa a foto disponível no Ctrl+V.
5. O HUD informa quando a imagem não foi confirmada para que o prompt não seja gerado sem referência.

## Fluxo recomendado

1. **Central:** preparar pacote e iniciar fila.
2. **Flow:** selecionar Frames to Video ou Ingredients to Video.
3. **Extensão:** clicar em `Injetar & Gerar Auto`.
4. **Central:** baixar, validar duração, avançar a cena e montar.
5. **Shopee:** publicar pelo app e anexar exatamente o produto mostrado.
6. **TikTok:** publicar com rótulo de IA e divulgação comercial quando aplicável.

## Fontes oficiais consultadas

- [TikTok Content Posting API](https://developers.tiktok.com/docs/en/content-posting-api-get-started)
- [Shopee Video: dúvidas principais](https://help.shopee.com.br/portal/10/article/171162-Principais-d%C3%BAvidas-sobre-Shopee-Video)
- [Shopee: atribuição de comissão na Shopee Video](https://help.shopee.com.br/portal/10/article/165105-Como-funciona-a-atribui%C3%A7%C3%A3o-de-comiss%C3%A3o-na-Shopee-Video)
- [Shopee: geração de link de afiliado](https://help.shopee.com.br/portal/10/article/128461-Como-gerar-seus-links-de-Afiliado-ou-ID-de-produto-para-compartilhar)

## Huginn: referência para a camada de eventos

[Huginn](https://github.com/huginn/huginn) é uma boa referência para organizar automações como agentes que produzem e consomem eventos em um grafo. O projeto também cobre observação de páginas, webhooks, RSS, agendamento e notificações.

Vamos aproveitar esse modelo dentro da Fábrica, sem instalar o servidor Ruby/Rails do Huginn ao lado do painel Python. A instalação completa traria outro processo, banco e tela para cuidar, aumentando a confusão justamente no fluxo inicial.

| Conceito do Huginn | Equivalente na Fábrica | Uso prático |
|---|---|---|
| Scheduler Agent | sessão Flow + Auto-Watcher | inicia e acompanha uma fila de cenas |
| Website/Webhook Agent | captura de download e endpoints `/api/flow/*` | recebe o resultado criado no Flow |
| Event Formatting/Trigger Agent | `flow_session.registrar_evento` | transforma um resultado em próxima ação |
| Notification Agent | timeline, HUD e logs do painel | informa pronto, erro ou atenção necessária |
| Scenario | roteiro → cenas → montagem → pacote | deixa o caminho do afiliado visível e repetível |

A base já está preparada para isso: cada evento tem `session_id`, tipo e identificador idempotente; a sessão pode ser retomada por até 24 horas; e o painel mostra o estado da fila. O próximo encaixe natural é adicionar regras locais configuráveis, por exemplo:

- `video_pronto` → validar duração e colocar o pacote em “pronto para publicar”;
- `link_afiliado_faltando` → mostrar uma tarefa clara antes da postagem;
- `flow_erro` → pausar a fila e exibir a ação de recuperação;
- `cena_concluida` → avançar automaticamente para a próxima cena.

Isso entrega a principal vantagem do Huginn para o nosso caso: automações legíveis, auditáveis e recuperáveis, mantendo o uso diário em uma única Central.

## Auditoria específica de projetos Shopee

A busca por projetos Shopee mostrou que “automação Shopee” normalmente significa geração de links, coleta de ofertas, relatórios e analytics. Publicação automática de Shopee Video com vínculo de produto aparece pouco e, quando aparece, costuma dirigir um navegador com sessão/cookies.

| Projeto | O que realmente entrega | Veredito para a Fábrica |
|---|---|---|
| [nsiregar/shpee](https://github.com/nsiregar/shpee) | Wrapper Python da Open API de Afiliados, com `shortlink` e `sub_ids` | **Aproveitar conceito.** Pequeno e antigo; serve de referência, não como dependência principal. |
| [bcat95/shopee-aff](https://github.com/bcat95/shopee-aff) | Documentação e exemplos GraphQL: ofertas, `generateShortLink`, conversões e relatórios | **Aproveitar.** Boa referência para contratos e assinatura; validar endpoints no portal BR antes de usar em produção. |
| [bestpromo/shopee-affiliates-sdk](https://github.com/bestpromo/shopee-affiliates-sdk) | SDK Node/TypeScript para ofertas e links com assinatura SHA256 | **Referência de tipagem.** A Fábrica é Python; não adicionar outra stack apenas por esse SDK. |
| [jeffmonteiroo/shopee-br-affiliate-mcp](https://github.com/jeffmonteiroo/shopee-br-affiliate-mcp) | MCP para ofertas, feeds, links em lote, subIDs e relatórios; modo fixture e modo live | **Melhor referência de integração.** Usar o desenho de ferramentas, validação e modo simulado; nunca compartilhar credenciais ou expor HTTP. |
| [taffapereira/shopee-affiliate-ops](https://github.com/taffapereira/shopee-affiliate-ops) | Pipeline de coleta → ranking → conteúdo → links → analytics, com FastAPI/N8N | **Aproveitar arquitetura.** Não importar o pipeline inteiro; extrair aprovação, idempotência, métricas e subIDs. |
| [nonw1301-stack/Shopee-affiliate-auto-content-repo](https://github.com/nonw1301-stack/Shopee-affiliate-auto-content-repo) | Coleta, captions, banners, SQLite e fila para preparar canais | **Aproveitar fila e estado.** O próprio README indica endpoints de exemplo que precisam ser trocados pelos oficiais. |
| [Supparerkk/shopbot-hq-dashboard](https://github.com/Supparerkk/shopbot-hq-dashboard) | Dashboard visual de agentes para produto, vídeo, publicação e analytics | **Referência de UX.** Parece painel demonstrativo; não há motor Shopee comprovado no README. |
| [prianggaemilsyah/shopeeaffiliatelinks](https://github.com/prianggaemilsyah/shopeeaffiliatelinks) | Extensão que extrai produtos, imagens, comissão e links em lote do dashboard | **Aproveitar exportação e progresso.** Precisa respeitar login, limites e alterações do dashboard; não usar scraping massivo. |
| [Duke0503/shopee-aff](https://github.com/Duke0503/shopee-aff) | Sistema grande com bridge de navegador, cookies, lotes e ledger de cashback | **Não incorporar.** Inclui bypass de verificação GraphQL e operação financeira; escopo e risco são incompatíveis com o primeiro fluxo. |
| [Jidanza/shopee-affiliate-link-converter](https://github.com/Jidanza/shopee-affiliate-link-converter) | Conversão em lote de links usando Chrome logado e subIDs | **Aproveitar apenas o mapeamento de links.** A automação de formulário pode quebrar e depender de sessão. |
| [pakdosen/shopeelink](https://github.com/pakdosen/shopeelink) | CLI/desktop para resolver links e gerar links afiliados usando Chrome próprio | **Boa referência de utilitário local.** Não é publicador de vídeos. |
| [diepvantien/Shopee-Affiliate-Smart-Link](https://github.com/diepvantien/Shopee-Affiliate-Smart-Link) | Extensão para converter URL, subID e histórico local | **Aproveitar UX.** Não precisa controlar Shopee Video. |
| [VitorEsc/BotShopeeTelegram](https://github.com/VitorEsc/BotShopeeTelegram) | Documentação da Open API, `generateShortLink`, assinatura e códigos de erro | **Referência de erros.** Usar para mensagens claras no painel. |
| [JVitor26/Projeto_afiliado](https://github.com/JVitor26/Projeto_afiliado) | Projeto de afiliado com Open API, ofertas e busca; depende de liberação da conta | **Referência de onboarding.** Validar acesso da conta antes de implementar. |
| [Domezzxx/shopee-affiliate-autopilot](https://github.com/Domezzxx/shopee-affiliate-autopilot) | Autopilot de afiliados, geração de link e subID | **Usar apenas conceitos de fallback e rastreamento.** Não assumir que endpoints de outro país funcionam no Brasil. |

### O que entra no nosso produto

1. **Open API Shopee Brasil opcional:** ofertas, produto, link curto, subID e relatório.
2. **Modo simulado:** permitir testar o fluxo sem credenciais reais.
3. **SubID por vídeo:** `produto_plataforma_data`, para saber de onde veio o clique.
4. **Validação de relevância:** impedir anexar produto diferente do que aparece no vídeo.
5. **Fila com aprovação:** preparar tudo e deixar a publicação final no app Shopee.
6. **Analytics local:** registrar vídeo, produto, link, data, plataforma e resultado.

### O que fica fora

- bypass de GraphQL, CAPTCHA ou antifraude;
- automação de login e armazenamento de cookies da conta;
- scraping massivo do dashboard;
- publicação de Shopee Video por endpoints internos não documentados;
- cashback, pagamentos ou ledger financeiro nesta primeira fase.

A documentação oficial brasileira confirma que a Shopee oferece Open API para operações de afiliados, enquanto o Shopee Video exige vincular o produto no momento da publicação. [Open API/Playground](https://www.affiliateshopee.com.br/documentacao) · [Shopee Video](https://help.shopee.com.br/portal/10/article/165032)

## Matriz final de incorporação: TikTok, Flow e Shopee

| Repositório/fonte | Incorporar | Como entra |
|---|---:|---|
| [flow_automation_tool](https://github.com/MuazAshraf/flow_automation_tool) | Sim, padrões | fila, progresso, histórico e recuperação; já refletido na sessão Flow |
| [gflow-cli](https://github.com/swissmarley/gflow-cli) | Sim, padrões | Chrome real, download nativo e lotes; já refletido na extensão/Auto-Watcher |
| [flow-agent](https://github.com/kodelyx/flow-agent) | Sim, padrões | separação CLI/REST/MCP, pacote JSON e metadados |
| [Seedance/n8n pipeline](https://github.com/hassanrauf1/Generate-AI-Viral-Videos-with-Seedance-and-Upload-to-TikTok-YouTube-Instagram) | Sim, padrões | ideia → cenas → montagem → metadados; sem copiar o autopost não oficial |
| [makiisthenes/TiktokAutoUploader](https://github.com/makiisthenes/TiktokAutoUploader) | Parcial | CLI, agendamento, logs e erros; não importar navegador uploader |
| [haziq-exe/TikTokAutoUploader](https://github.com/haziq-exe/TikTokAutoUploader) | Parcial | fila e recuperação; não importar automação de login/sessão |
| [nsiregar/shpee](https://github.com/nsiregar/shpee) | Sim, como referência | wrapper de link curto e subIDs |
| [jeffmonteiroo/shopee-br-affiliate-mcp](https://github.com/jeffmonteiroo/shopee-br-affiliate-mcp) | Sim, como referência | ferramentas de ofertas, links, feeds, relatórios e modo fixture |
| [taffapereira/shopee-affiliate-ops](https://github.com/taffapereira/shopee-affiliate-ops) | Sim, como referência | aprovação, fila, analytics e atribuição |
| [bcat95/shopee-aff](https://github.com/bcat95/shopee-aff) | Sim, como referência | contratos GraphQL e assinatura da Open API |
| [Supparerkk/shopbot-hq-dashboard](https://github.com/Supparerkk/shopbot-hq-dashboard) | Sim, UX | painel de agentes e visão de pipeline |
| [prianggaemilsyah/shopeeaffiliatelinks](https://github.com/prianggaemilsyah/shopeeaffiliatelinks) | Sim, UX | progresso, exportação e seleção em massa |
| [huginn/huginn](https://github.com/huginn/huginn) | Sim, padrões | eventos, gatilhos, cenários e recuperação |
| [Duke0503/shopee-aff](https://github.com/Duke0503/shopee-aff) | Não | bridge de navegador, cookies e bypass de verificações |
| [GeckCore/TikTok_Bot](https://github.com/GeckCore/TikTok_Bot) | Não | stealth, bypass de detecção e upload por navegador |
| [human-browser-use](https://github.com/andyless/human-browser-use) | Não | mascaramento de fingerprint e evasão; não é integração oficial |

### Regra de decisão

Entram no código apenas APIs oficiais, fila, validação, subIDs, logs, revisão humana, recuperação e UX. Os repositórios de autopost por navegador servem para entender problemas de fila e sessão; não entram como dependências nem como método para tentar evitar detecção.

O TikTok oficial exige `video.publish`, autorização OAuth, consentimento explícito e auditoria para publicação pública. A própria política também limita clientes não auditados e não aceita um aplicativo feito apenas para operar contas internas. [Direct Post](https://developers.tiktok.com/docs/en/content-posting-api-reference-direct-post) · [Content Sharing Guidelines](https://developers.tiktok.com/docs/en/content-sharing-guidelines)

