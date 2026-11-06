# Primeiro vídeo afiliado: Shopee e TikTok

> **Fluxo revisado:** a auditoria da captura, fila e responsividade está em [docs/AUDITORIA_E_GUIA_FLOW.md](../docs/AUDITORIA_E_GUIA_FLOW.md). Use a barra fixa da Central na ordem **Produto → Flow → Revisar → Publicar**.

Este roteiro usa a Fábrica para preparar o arquivo e deixa a publicação final nas ferramentas oficiais das plataformas. O caminho principal é **Shopee Afiliado + crescimento do TikTok**; o modo vendedor fica como etapa posterior.

## 0. Estado inicial desta sessão

O painel foi resetado para começar do zero: a fila de produtos, os cards do Estúdio, os vídeos prontos e a sessão Flow estão vazios. Os pacotes anteriores foram preservados em `saida/.lixeira/20261106_163904_reset_experiencia_zero/`. A Central também não reposiciona a página durante o polling; ela só rola quando você clica em um botão de navegação.

> Diagnóstico do radar: o Scrapling está instalado com `scrapling[fetchers]`, mas o TheDailyVirals atual entrega seus produtos por JavaScript e não fornece uma lista no HTML. A Central registra esse caso e não transforma o catálogo local em “novidade”. Para descobrir itens novos de verdade, configure a Shopee Open API ou Bright Data/Apify; sem essas fontes, o radar pode retornar zero para evitar duplicatas.

> **Propriedade do link:** o Scrapling só descobre o anúncio. O `productLink` é a origem do produto. O `link_afiliado` só é preenchido depois que a Shopee Open API gera um link com o seu `SHOPEE_APP_ID` e `SHOPEE_SECRET`. Links `offerLink` vindos de fontes externas são descartados e o card fica como “link afiliado seu ainda não gerado” até você configurar a sua conta.

## 1. Escolha o caminho

| Caminho | Como você ganha | O que vincular no vídeo |
|---|---|---|
| **Shopee vendedor** | Margem da sua própria loja | O anúncio do seu produto |
| **Shopee afiliado** | Comissão do produto de outra loja | O produto adicionado pelo seletor da Shopee |
| **TikTok** | Alcance, seguidores e, se disponível na conta, produto do TikTok Shop | Produto do Seller Center/Central de Afiliados |

Use um produto que você consegue descrever com precisão. Um vídeo pode ser feito sem ter o item em mãos, mas a imagem, a cor, o tamanho e a função mostrados precisam corresponder ao anúncio.

## 2. Gerar o primeiro vídeo no projeto

1. Abra `http://127.0.0.1:8765/` e confira que não há card ativo nem vídeo pronto.
2. Em **Fila de Produtos**, clique **+ Manual** e cole seu link de afiliado no campo **Link do anúncio ou link de afiliado**. A Central resolve o anúncio e preserva seu link original. Se os campos não vierem no HTML público, clique **Abrir anúncio e preencher os dados**: a extensão lê nome, preço, descrição e foto exibidos na página Shopee e preenche o formulário. Confira os dados e complete somente o que não estiver no anúncio (por exemplo, o problema que o produto resolve).
3. Clique **Cadastrar como Novo** e, na linha criada, clique **Criar Card no Estúdio**.
4. Para o primeiro vídeo, clique **Gerar Vídeo Completo Aqui na Central (Sem Sair da Tela)** ou **Gerar Aqui na Central** dentro do card. Isso usa FFmpeg/OpenMontage no PC, sem créditos do Flow.
5. No **Monitor 9:16**, confirme produto, cor, texto, voz, CTA e formato vertical. Rode **Auditar Anti-Ban** quando a chave NVIDIA estiver configurada.
6. Copie ou baixe `video_final.mp4` e `legenda.txt`. Os envios finais são feitos manualmente nos apps oficiais.

### Se usar a extensão do Google Flow

Depois de atualizar a extensão, abra `chrome://extensions` e clique em **Recarregar** na extensão. Como a leitura do produto acontece na página Shopee, o Chrome pode pedir acesso a `shopee.com.br`; revise e permita esse acesso para ativar o preenchimento. Pressione `F5` nas abas Shopee/Flow já abertas. O download do Flow só é armado depois de clicar em **Injetar & Gerar Auto**.

### Fila automática do Google Flow

1. No card do produto, clique em **Preparar Pacote Google Flow**. A Central cria `roteiro.json`, copia a foto e deixa os prompts prontos.
2. Clique em **Iniciar fila Flow**. A Central cria uma sessão única e mostra a cena atual na timeline.
3. Abra um projeto de **vídeo** no Google Flow, abra a extensão e clique em **Injetar & Gerar Auto**. A extensão preenche o prompt, anexa a foto e clica em **Generate** ou **Iniciar geração**.
4. Quando o vídeo terminar, clique no botão **Download** do próprio Flow. A Central reconhece o arquivo novo em `Downloads`, valida a duração e marca a cena como capturada.
5. Repita o passo 3 para a cena destacada. A fila reaproveita clipes já capturados quando você precisar repetir uma cena.
6. Depois da última captura, a montagem com voz, música e legendas começa uma única vez. Aguarde o estado **Montagem concluída** antes de abrir o vídeo final.

Se a interface do Flow mudar, use o botão manual **Puxar Download do Flow & Montar**. A sessão continua sendo a fonte da ordem das cenas; não renomeie arquivos nem mova downloads durante a captura.

### Se aparecer “Botão Generate não encontrado”

Confira a URL e a tela aberta. A rota `/character` é o editor de personagens e não é o gerador de vídeo. Volte, crie um projeto de vídeo, escolha **Frames to Video** ou **Ingredients to Video**, cole o prompt e confirme que **Iniciar geração** está habilitado. Depois de alterar a extensão, abra `chrome://extensions`, clique **Recarregar** e pressione `F5` no Flow.

## 3. Publicar na Shopee como afiliado

### Primeiro vídeo gerado na Fábrica

Depois que o Monitor mostrar **Vídeo Montado**, selecione o arquivo pronto. Se for compartilhar o produto fora da Shopee, gere um link rastreável no painel do **Shopee Afiliados**: pesquise o produto, escolha **Obter link / Copiar link** e use o seu link. Um endereço `search?keyword=...` serve apenas para encontrar o item; no Shopee Video, a comissão depende de anexar o produto pelo seletor do aplicativo.

No painel, clique em **🛍️ Preparar Shopee afiliado**. A Central copia a legenda, destaca o MP4 e abre o portal para facilitar a seleção do produto. No celular, confirme que o produto afiliado correto foi anexado ao vídeo; esse vínculo no seletor da Shopee é o que deve valer para a comissão.

O fluxo oficial documentado pela Shopee é pelo aplicativo: abra **Live e Vídeo**, toque em **+**, escolha o MP4, escreva a legenda e adicione o produto no seletor. A Shopee informa que o produto precisa estar vinculado ao vídeo; link colado na descrição ou nos comentários não gera a comissão do vídeo. [Veja a explicação oficial da Shopee Video](https://help.shopee.com.br/portal/10/article/164977-Conhe%C3%A7a-a-Shopee-Video) e [a regra de atribuição](https://help.shopee.com.br/portal/10/article/165105-Como-funciona-a-atribui%C3%A7%C3%A3o-de-comiss%C3%A3o-na-Shopee-Video).

Passo a passo:

1. No PC, abra **Preparar Shopee afiliado** para copiar a legenda e deixar o MP4 em `Downloads`.
2. No celular, abra o app Shopee → **Live e Vídeo** → **+** → escolha o vídeo.
3. Adicione **um produto** da sua lista de afiliado. Comece com um só para medir conversão.
4. Use uma legenda curta: problema real, demonstração e convite para tocar no produto.
5. Revise a miniatura e publique. Depois confira se o produto aparece anexado ao vídeo.
6. Anote o produto, data e resultado no histórico do projeto. Na Shopee Video, o comprador precisa adicionar ao carrinho em até 24 horas e concluir a compra em até 7 dias para a atribuição descrita pela Shopee.

**Legenda modelo:** `Eu também perdia tempo com [dor]. Esse [produto] resolve em [modo real de uso]. Toque no produto para ver preço e detalhes.`

## 4. Shopee vendedor (deixar para depois)

1. Confira no Seller Center se o anúncio está ativo, com estoque, preço, variações e fotos corretas.
2. Gere o vídeo usando o anúncio da sua própria loja como referência. Não mostre uma variação diferente da que será vinculada.
3. Envie o vídeo pelo fluxo oficial do aplicativo **Live e Vídeo**. A Central de Ajuda informa que a Shopee Video está disponível no app; o PC pode ser usado para preparar e transferir o arquivo, mas o envio final pode exigir o celular. [FAQ oficial da Shopee Video](https://help.shopee.com.br/portal/10/article/171162-Principais-d%C3%BAvidas-sobre-Shopee-Video).
4. Selecione o produto da sua loja, revise a variação e publique.
5. Depois da aprovação, responda comentários com medidas, material, prazo e uso real. Evite responder com promessas que não estejam no anúncio.

O vendedor deve priorizar margem, estoque e atendimento. O afiliado deve priorizar comissão, produto com boa avaliação e clareza de que está recomendando um item de outra loja.

## 5. Publicar no TikTok com conta nova

Para este primeiro post, use o mesmo MP4 preparado pela Fábrica: abra **🎵 Preparar TikTok**, faça o download no celular pelo Portal Celular ou copie o arquivo pronto da pasta do produto, e publique pelo aplicativo. Ative o rótulo de conteúdo gerado por IA e a divulgação comercial quando aparecerem. Como a conta ainda está começando, termine a legenda com `Segue para mais achadinhos práticos` e responda os primeiros comentários no mesmo dia.

1. Publique pelo app TikTok ou pelo TikTok Studio, usando o arquivo final e a legenda gerada.
2. Se sua conta tiver TikTok Shop, adicione o produto pelo seletor de produtos da publicação. Se não tiver, use o vídeo para ganhar distribuição e seguidores sem inventar que há carrinho disponível.
3. Como o vídeo da Fábrica usa IA, abra **Mais opções** na tela de publicação e ative **Conteúdo gerado por IA**. O TikTok exige identificação para conteúdo realista gerado ou significativamente editado por IA; essa identificação não reduz a distribuição quando o conteúdo segue as regras. [Política oficial do TikTok sobre conteúdo gerado por IA](https://support.tiktok.com/pt_BR/using-tiktok/creating-videos/ai-generated-content).
4. Ative a divulgação de conteúdo comercial quando o TikTok mostrar essa opção e escreva uma chamada compatível com o que o produto realmente faz.
5. Para os primeiros 7 dias, use um nicho único, um vídeo por dia e horários consistentes. Responda comentários, transforme dúvidas em novos vídeos e acompanhe retenção, salvamentos e cliques.
6. Não compre seguidores, não use automação de curtidas e não replique o mesmo vídeo em massa. O objetivo inicial é ensinar ao algoritmo quem deve receber o conteúdo.

### Como chegar ao TikTok Shop Afiliado

No app TikTok, abra **Perfil → menu ☰ → TikTok Studio → TikTok Shop para criadores** e siga a lista de elegibilidade. A política brasileira atual informa idade mínima de 18 anos, conta em boa situação e pelo menos 1.000 seguidores para obter as permissões de comércio eletrônico do criador; confirme os requisitos mostrados na sua própria conta porque a política é atualizada. [Política de elegibilidade](https://seller-br.tiktok.com/university/essay?knowledge_id=1396756526679824) e [passo a passo oficial de inscrição](https://seller-br.tiktok.com/university/essay?knowledge_id=6807244117362448).

Plano prático para sair de 0 seguidores:

1. Escolha um único nicho por 30 dias: cozinha, organização ou utilidades.
2. Publique um loop curto por dia durante a primeira semana; use a mesma estrutura e troque o produto ou o gancho.
3. Responda comentários diariamente. Perguntas como “serve para qual tamanho?” viram o roteiro do próximo vídeo.
4. Quando chegar perto de 1.000 seguidores, abra novamente o TikTok Shop para criadores, faça a verificação de identidade e adicione produtos à Vitrine.
5. Depois de aprovado, vincule o produto ao vídeo dentro do TikTok. Não conte com link externo para substituir o produto marcado.

Criadores novos podem entrar em um programa piloto de 30 dias e ter limites de vídeos com produto; não agende vários vídeos para contornar limite. [Política do programa piloto](https://seller-br.tiktok.com/university/essay?knowledge_id=2918995033900817).

**Roteiro para conta com zero seguidores:**

- 0–2 s: mostre o problema já acontecendo.
- 2–6 s: demonstre o produto em close.
- 6–8 s: mostre o resultado e peça uma ação simples: `Segue para mais achadinhos práticos`.
- Final: deixe o enquadramento parecido com o início para criar loop.

## 6. Rotina segura para começar

- Dia 1: um vídeo de loop sem promessa de preço; responda todos os comentários.
- Dias 2–3: um vídeo por dia com ângulos diferentes do mesmo nicho.
- Dias 4–7: repita o formato que teve mais retenção, trocando o gancho e a demonstração.
- Só aumente a frequência quando a conta estiver estável. Use a proteção de cadência do painel como limite operacional, não como garantia de alcance.
- Não use vídeos de terceiros sem autorização. A Shopee recomenda que o criador tenha autorização de uso dos vídeos publicados e proíbe conteúdo estático na Shopee Video. [FAQ e termos oficiais](https://help.shopee.com.br/portal/10/article/171162-Principais-d%C3%BAvidas-sobre-Shopee-Video) e [termos do Programa de Afiliados](https://help.shopee.com.br/portal/10/article/124094-Programa%20de%20Afiliados%20da%20Shopee%20-%20Termos%20e%20Condi%C3%A7%C3%B5es).

## Checklist antes de tocar em Publicar

- [ ] O produto vinculado é exatamente o produto mostrado.
- [ ] A foto oficial, cor, tamanho e função conferem.
- [ ] O vídeo tem movimento e demonstração; não é apenas uma imagem parada.
- [ ] A legenda não promete cura, renda, estoque ou desconto que não estejam confirmados.
- [ ] O rótulo de IA e a divulgação comercial foram ativados quando aplicáveis.
- [ ] Shopee: produto adicionado pelo seletor do vídeo.
- [ ] TikTok: produto selecionado no Shop, quando disponível.
- [ ] O arquivo original e a legenda continuam salvos em `saida/`.
