# Busca do álbum na Shopee

A falha observada em 20/11/2026 ocorria porque o seletor abria uma lista longa:
FabricaAfiliados estava fora da tela. A detecção antiga só procurava na área
visível; o passo de álbum obrigatório era ignorado e a seleção de vídeo falhava
no passo seguinte.

A macro agora trata album_fabrica como uma busca obrigatória:

- Usa a janela real da lista (com.shopee.br:id/rv_folder), que é separada da
  grade de mídia; o cabeçalho da grade não está disponível nessa janela.
- Procura somente um tv_folder_name cujo texto seja exatamente FabricaAfiliados.
- Se necessário, volta ao início da lista e procura para baixo, com limite de
  rolagens e interrupção quando o conteúdo deixa de avançar.
- Usa rolagem nativa; o gesto de rolagem, quando necessário, fica dentro da lista.
  O clique no álbum nunca usa uma posição fixa.
- Exige a janela de lista fechada, o cabeçalho FabricaAfiliados e a grade
  rv_gallery antes de continuar. Uma falha encerra o passo sem selecionar mídia.
- A seleção continua exigindo que o MediaStore e a grade contenham somente o
  vídeo alvo isolado e que a Shopee confirme exatamente uma seleção.

Nenhuma data de arquivo é alterada. As macros já gravadas com o box album_fabrica
recebem o comportamento novo sem recalibrar ou substituir seus outros passos.

## Validação no aparelho (20/11/2026)

Redmi Note 8/Android 13, Shopee ao vivo, anúncio #23 previamente aprovado.
Um diagnóstico debug, restrito ao receiver com permissão DUMP, executa somente
os seis passos iniciais até selecionar o vídeo. Existe uma guarda explícita da
lista desses passos; não executa Próximo, editor, carrinho nem Publicar.

Na reprodução da janela de lista da falha, o código encontrou FabricaAfiliados
após uma rolagem, confirmou sua abertura e selecionou FAB-23 (4).mp4. A árvore
mostrou o cabeçalho FabricaAfiliados, check=1 e Próximo (1). O diagnóstico terminou
sem avançar nem publicar e restaurou os 14 vídeos ocultados temporariamente.

Os testes JVM verificam nome exato, cabeçalho/grade visíveis e recusa de uma
janela de lista ainda aberta. O diagnóstico ao vivo não é teste instrumentado
JUnit e não é contabilizado como tal.

A versão de 20/11/2026 também passou no percurso completo dos seis primeiros
passos, partindo da tela inicial da Shopee: em 15:21:40 o álbum foi confirmado
após uma rolagem; em 15:21:44 a seleção de FAB-23 (4).mp4 foi confirmada; em
15:21:47 o ensaio parou e restaurou as outras mídias. Suíte JVM naquela entrega:
91 testes, zero falhas.

## Pré-condição antes de abrir a biblioteca

O diagnóstico teste_galeria agora confirma a home da Shopee antes de executar
live_video, criar e biblioteca, pelo mesmo caminho da macro de publicação.
O diagnóstico teste_album parte da lista já aberta e mantém essa tela.
Veja [reinício da Shopee](reinicio-shopee.md). Nenhuma dessas opções publica.
