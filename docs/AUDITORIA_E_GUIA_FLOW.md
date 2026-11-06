# Auditoria da Central e primeiro vídeo com Google Flow

Atualizado em 06/11/2026. Este documento registra o fluxo recomendado para Afiliado Shopee, as correções desta auditoria e os pontos que ainda dependem do navegador, da Shopee ou do Google Flow.

## Fluxo curto recomendado

1. Abra a Central em `http://127.0.0.1:8765/`.
2. Deixe **Modo guiado** ligado. Ele mantém visíveis Produto, Flow, Revisão e Publicação; clique no mesmo botão para mostrar os recursos avançados.
3. Em **Produto**, clique em **Cadastrar produto**, cole o link de afiliado e aguarde a resolução.
4. Clique em **Abrir anúncio e capturar dados reais**. Na aba Shopee, espere o nome, preço e a foto grande do produto aparecerem. Volte à Central e confira a prévia da foto.
5. Cadastre somente quando a prévia mostrar exatamente o produto. O cadastro guarda o seu link afiliado e copia a foto para `fotos/`, para o Flow não depender de um endereço temporário.
6. Em **Flow**, clique em **Preparar Pacote Google Flow** e depois em **Iniciar fila Flow**.
7. Abra o Google Flow. Na cena destacada, use **Injetar & Gerar Auto**. O pacote já leva a fala e o prompt da cena.
8. No Flow, confirme proporção `9:16`, anexe `foto_produto.jpg`, gere e baixe o clipe. Repita para a próxima cena. A Central acompanha a pasta `Downloads`, importa em ordem e monta quando todas as cenas estiverem capturadas.
9. Em **Revisar**, confira produto, preço, gancho dos três primeiros segundos, voz, legenda e formato vertical.
10. Baixe o vídeo final no celular. No Shopee Video, associe o mesmo produto do card e mantenha o link de afiliado. No TikTok, marque conteúdo comercial/gerado por IA quando aplicável, use uma descrição curta e responda aos primeiros comentários.

## O que foi corrigido

- **Foto errada:** a extensão não usa mais `og:image` como primeira opção. Ela procura a maior imagem visível dentro do bloco PDP (`.sll2-normal-pdp-main`) e ignora logos, selos, badges e avatars. A meta da página só é fallback.
- **Preço de recomendação:** a leitura usa apenas o bloco principal do anúncio. O HTML dinâmico da Shopee não preenche preço ou foto genéricos antes da captura visual.
- **Prévia antes do cadastro:** o modal mostra a foto carregada e avisa quando o caminho está quebrado. O servidor recusa cadastro sem foto real ou com arquivo inexistente.
- **Foto estável no projeto:** URLs remotas são baixadas para `fotos/` na criação do card. Uma falha de download não é substituída silenciosamente por `fotos/exemplo.jpg`.
- **Fila do Flow:** ao iniciar a sessão, os vídeos antigos de `Downloads` entram na linha de base e não são reutilizados. Se houver mais de um clipe novo, o mais antigo é processado primeiro; a fila não para pedindo escolha manual.
- **Eventos repetidos:** pulsos repetidos da extensão durante a mesma geração são idempotentes e não poluem a sessão.
- **Sessão visível:** sessões em erro ou prontas para montagem continuam aparecendo para recuperação. Sessões concluídas ou encerradas saem da visão ativa.
- **Navegação:** a barra fixa de quatro etapas leva diretamente ao bloco correto. O espaçamento foi reduzido e a tela estreita mantém os passos em uma linha rolável.

## Contornos que continuam disponíveis

- Sem API da Shopee, use o link de afiliado e a captura visual pela extensão. A API só é necessária para automações de catálogo e métricas.
- Se a captura mostrar a mensagem de extensão desatualizada, abra `chrome://extensions`, ative **Modo do desenvolvedor**, clique em **Recarregar** na Fábrica de Afiliados e atualize a aba do anúncio.
- Se o Flow baixar um arquivo mas a fila não avançar, aguarde o download terminar e use **Puxar último download do Flow**. A Central valida duração de 1 a 60 segundos antes de importar.
- Se o Google Flow mudar o nome de um botão, use o caminho manual do pacote: copie o prompt, anexe `foto_produto.jpg`, escolha `9:16`, gere e baixe.

## Problemas mais frequentes

| Sintoma | Causa provável | Ação |
| --- | --- | --- |
| Selo “Indicado” ou miniatura errada | Meta da Shopee apontando para um recurso da página | Recarregue a extensão 2.5 e capture a página já renderizada |
| Preço de outro item | Recomendação no mesmo HTML | Use **Abrir anúncio e capturar dados reais**; confira a prévia |
| Card não cadastra | Foto ausente ou caminho inválido | Aguarde a prévia ficar verde e tente novamente |
| Fila não avança | Download antigo ou múltiplos arquivos | Inicie uma nova fila; a linha de base e a ordem por data cuidam dos arquivos novos |
| Botão do Flow não aparece | A extensão está em versão antiga ou a aba não foi atualizada | Recarregue a extensão e a aba do Flow |
| Vídeo aparece em outra seção | Rolagem longa e ações espalhadas | Use a barra 01 Produto → 02 Flow → 03 Revisar → 04 Publicar |
| Montagem sem voz | VoiceStudio/voz local indisponível | Mantenha “Aplicar voz humana” marcado e verifique o status da voz antes de montar |

## O que ainda falta melhorar

- A Shopee pode alterar classes e bloquear dados durante verificação; a extensão precisa ser recarregada quando a estrutura mudar.
- O cadastro automático de preço e comissão via Open API aguarda a liberação da API da conta.
- O Flow é um site externo: nomes de botões, limites de créditos e disponibilidade podem mudar.
- A Central ainda pode ganhar uma biblioteca visual de produtos e um histórico de cliques por publicação.

## Checklist de publicação

- [ ] Foto do card é a mesma imagem/produto do Shopee Video.
- [ ] Preço conferido no anúncio aberto.
- [ ] Gancho aparece nos primeiros 3 segundos e é uma afirmação honesta.
- [ ] Vídeo em 9:16, duração válida e sem bordas cortadas.
- [ ] Link/produto afiliado selecionado no Shopee Video.
- [ ] Conteúdo comercial e rótulo de IA marcados quando aplicável no TikTok.
- [ ] Primeiro comentário respondido e métricas anotadas depois de 24 horas.
