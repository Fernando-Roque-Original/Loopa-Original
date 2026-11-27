# API opcional da Shopee e conformidade

Implementação de 26/11/2026. Cada instalação começa em **SEM_API**, sem
credenciais Shopee. No painel, abra **API de Afiliados Shopee**, informe sua
conta, toque em **Testar conexão e salvar** e selecione **Com API**. AppID e
Secret são cifrados juntos por Segredos/Android Keystore. O campo Secret é
mascarado. Não existem credenciais de conta no código ou APK.

Editar credenciais exige novo teste antes da substituição. Desativar Com API
cancela os trabalhos de catálogo e de sincronização da API.

## Dois caminhos

**SEM_API** conserva extração pública, garimpo por acessibilidade e publicação
por macro. **COM_API** usa GraphQL/catálogo oficial e complementa descrição e
galeria pela página pública. A API não publica vídeos nem curte anúncios:
publicação, rótulo IA, curtida e carrinho continuam pela acessibilidade.

Links manuais continuam em AGUARDANDO_INICIO. Títulos disponíveis são
classificados na entrada; os dados completos são extraídos quando o operador
autoriza a produção. Vídeos continuam exigindo aprovação humana.

## Proteções comuns

- FiltroRelevanciaProduto classifica restritos, kits mistos, quantidades,
  anúncios sortidos e variações. Garimpo rejeita restritos/mistos/sortidos;
  links manuais conservam os alertas para decisão humana.
- SanitizadorComercial bloqueia conteúdo comercial em roteiro, legenda,
  direção de voz e texto visual gerado, preservando medidas como 60x40 e 220V.
  A geração recusa o conteúdo e tenta corrigir, sem salvar fala mutilada.
- EspecificacoesProduto extrai somente trechos técnicos da descrição. Sem
  dados úteis, a visão transcreve especificações de até três fotos aprovadas.
  Não infere material/medidas pelo aspecto.
- Fotos reprovadas ou com triagem indisponível não são reutilizadas por
  fallback. Sem foto aprovada a produção para com motivo.
- A revisão exige confirmação de cor, formato, estampa, embalagem, proporção e
  ausência de extras. Divergências seguem repetição/correção e fallback local.
- O render local mantém fotos completas com movimento de composição, fundo e
  brilho. A triagem recusa screenshots com interface Shopee.
- Kits de itens idênticos exigem a quantidade exata na fala e na legenda,
  inclusive ao verificar vídeos antigos antes de publicar.
- A macro renova a curtida original e confere título/foto do primeiro curtido.
  IDs divergentes bloqueiam; a busca deixa de escolher card parcial, primeiro
  resultado genérico ou vizinho de um card que sumiu. Sem vendedor
  identificável na busca, pede conferência. Foto/título não são recibo oficial
  de identidade: confira o anúncio no formulário.

Preço, faixa de preço, comissão, vendas e avaliação ficam na conferência
interna. Prompts de vídeo não recebem preço/desconto. Textos de anúncio são
dados não confiáveis e não autorizam alegações novas.

## Catálogo e guarda

ShopeeGraphql contém assinatura SHA-256, queries e parsers sem Android;
CatalogoShopee é a porta substituível em testes. ClienteShopeeApi assina
exatamente o JSON enviado; usa timeout, intervalo mínimo, cache limitado e
erro GraphQL separado de lista vazia. A guarda pré-publicação ignora o cache.

O catálogo prioriza o feed Oficial BR e a data mais recente. A lista de feeds
tem cache diário persistido; o cursor datafeedId/data/offset também é
persistido. Alterar data/ID reinicia o cursor. Cada slot lê até três lotes de
60 linhas por feed e valida até seis candidatos de feed em ofertas.

O campo columns recebe um segundo parse JSON. Todas as chaves image_link*
válidas são coletadas dinamicamente. O pré-filtro exclui histórico, nota menor
que 4,7, descrição curta, imagem ausente e riscos. A oferta confirma loja/item,
comissão positiva/piso, período, vendas mínimas de 20 e nota 4,7. O ranking
privilegia preço sem variação, comissão extra, vendas, comissão estimada e
categorias com conversões reconhecidas.

Se o feed falhar, tenta outro feed e ofertas/lojas por HTTP; esse fallback não
abre Shopee nem clipboard. A página pública complementa dados. Sem dados
suficientes não escolhe produto. O garimpo tem teto de seis minutos e confere
modo/janela antes de persistir ou iniciar produção. A busca HTTP dispensa tela
e acessibilidade; produção e geradores seguem as condições operacionais do
app, incluindo Modo Trabalho.

O item noturno entra em PENDENTE, com modoNoturno=true e sem aprovação,
horário ou publicação. Termina em conferência humana.

Antes de reservar a tela, a publicação reconsulta a oferta por loja/item.
Oferta ausente, vencida, futura ou comissão insuficiente devolvem o item para
PRONTO, limpando aprovação e horário. Rede indisponível usa o mesmo retorno
seguro, com motivo próprio. Não publica com validação antiga nem bloqueia os
outros itens da fila.

## Conversões

Painel e Radar mostram 30 dias somente com Com API ativo. **Comissões e
desempenho** oferece 7/30/90 dias, sincronização manual e trabalho periódico
opcional de 12 horas, inicialmente desligado. Usa janelas de até sete dias,
scrollId, upsert e proteção contra cursor repetido. Status desconhecidos ficam
separados e não contam como validados.

A soma usa itemCommission, sem multiplicar totalCommission pelos itens. A
chave é conversionId/itemId; linhas repetidas desse item na mesma conversão
são agregadas. O cruzamento escolhe a última postagem PUBLICADO anterior à
compra, por itemId. Comparações por motor/categoria são atribuições estimadas,
não prova da origem da venda ou lucro. Novos vídeos registram o motor
concluído; históricos sem evidência aparecem como não registrados. Comissões
sem postagem correspondente continuam nos totais.

Na conferência, **Gerar e copiar link rastreável** usa subIds fabrica e
post_ID, apenas ao tocar no botão.

## Persistência e validação

Room v5 adiciona 16 campos opcionais em Produto e ConversaoShopee.
MIGRACAO_4_5 é aditiva, sem fallback destrutivo. O schema 5.json está em
app/schemas/br.fabricaafiliados.autonomo.FabricaDb/.

Testes JVM cobrem conteúdo, riscos, quantidades, fidelidade visual, assinatura,
payload, HTTP/cache, queries/parsers, galeria, cursor, ranking, extração híbrida,
guarda, vínculo e comissões. Os testes de aparelho selecionados usam banco em
memória/temporário e preferências isoladas por ContextWrapper. A migração
v2→v5 usa o schema público v2. Não rodar toda a suíte instrumentada no aparelho
de uso: existem testes legados que operam a interface real.

Conexão HTTP real validada para ofertas, feeds FULL, uma linha de feed, lojas
e conversionReport. Isso verifica conectividade e formato, não uma madrugada
inteira, geração remota ou postagem. Não houve nova publicação ou geração de
vídeo nesta validação.
