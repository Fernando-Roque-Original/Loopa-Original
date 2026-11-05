# 03 - Planilha de produtos

↩ [[00 - Início]]

Arquivo: `produtos.csv`. Abre direto no **Excel**: separador `;`, codificação UTF-8.

## Colunas que VOCÊ preenche
| Coluna | Exemplo | Dica |
|---|---|---|
| `produto` | Mini seladora a vácuo portátil | Nome claro, como no anúncio |
| `preco` | 39,90 | Aparece no roteiro |
| `dor` | comida murcha depois de aberta | **É o gancho do vídeo.** Quanto mais específica, melhor |
| `detalhes` | recarregável USB, sela em 2s | Só características **reais**: a IA não pode inventar |
| `foto` | `fotos/seladora.jpg` ou uma URL | **Essencial.** Mantém o produto fiel no vídeo |
| `link_shopee` | https://shopee.com.br/... | Link do produto (ou seu link de afiliado) |
| `id_tiktok_shop` | 1729... | Opcional, ajuda a achar o produto na hora de postar |
| `comissao` | 12 | Só para sua organização |
| `status` | `novo` | Veja a tabela abaixo |

## Colunas que o SCRIPT preenche
`variacoes_feitas`, `link_afiliado`, `pasta`, `data`, `obs` (mensagem de erro, quando houver)

## Status
```mermaid
stateDiagram-v2
    [*] --> novo
    novo --> aguardando_flow: --flow
    aguardando_flow --> pronto: --montar (todos os clipes)
    novo --> pronto: modo API
    novo --> erro: falhou
    erro --> novo: corrigir / --refazer-erros
    pronto --> novo: quer mais variações
```

| Status | Significado |
|---|---|
| `novo` (ou vazio) | Vai ser processado na próxima execução |
| `aguardando_flow` | Prompts gerados; falta você criar os clipes no Flow |
| `pronto` | Vídeo(s) finalizado(s) |
| `erro` | Algo falhou; o motivo fica na coluna `obs` |

## Mais variações de um produto vencedor
Mude o `status` de volta para `novo` e rode `--variacoes 5`. A numeração continua de onde parou (v3, v4...) e o Gemini é instruído a **não repetir** os ganchos já usados na mesma execução.

## Como pegar a foto do produto
- No anúncio da Shopee ou do TikTok Shop, abra a foto principal, clique com o botão direito em **Salvar imagem como** e salve em `fotos/`
- Prefira fotos com **fundo limpo**, mostrando o produto inteiro

Próximo: [[04 - Modo Flow (grátis)]]
