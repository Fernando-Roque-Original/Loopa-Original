> **Atualização de 02/12/2026:** a exportação local agora padroniza a duração final entre **11 e 12 segundos** (alvos de `11,1s` a `11,9s` em `DuracaoVideo`, alinhados a 30 fps), ajustando cenas, fechamento e fade ao alvo. O restante das regras de direção POV, capa, roupas e pausas abaixo permanece válido.

# Comerciais Ofertas Absurdas — 29/11/2026

A produção passa a usar POV de câmera na mão, mãos apresentando o produto e cortes entre referências compatíveis. O primeiro quadro mostra o produto; não há introdução preta. As fases são gancho (0–1,5s), desenvolvimento (1,5–7s) e fechamento (7–10s). Os prompts continuam pedindo 9:16, fotorrealismo e 30fps. A exportação local normaliza 1080×1920/30fps e 10s (ampliado para 11–12s em `DuracaoVideo` a partir de 01/12/2026); o gerador remoto pode retornar outra duração, que é ajustada na montagem.

Nenhum nível permite macro, zoom de textura, fibras/tramas ampliadas ou lados ocultos inventados. Fiel mantém a silhueta completa; Equilibrado e Criativo admitem aproximações moderadas e planos médios reconhecíveis. O ritmo vem das mãos, câmera e cortes. Funcionamento, elasticidade e resultados não podem ser inferidos de uma foto. As fotos úteis recebem papéis distintos (abertura, desenvolvimento e fechamento); isso orienta o modelo, sem garantir que ele obedecerá todas as referências.

## Roupas

No painel, ao lado das opções de geração, toque em **Roupas** e escolha:

- **Personalizado: Storyboard com modelo**: peças identificadas pelo título começam pelo Storyboard quando o item segue o método padrão. O par de geradores de imagem/vídeo continua configurável entre Flow e Gemini.
- **Padrão geral: mesmas regras dos outros produtos**: roupas seguem a ordem e as configurações gerais, sem a direção especial com modelo humano. Mesmo com Storyboard ativado globalmente, os novos pacotes não recebem a exceção de modelo.

A preferência antiga é preservada. A escolha vale para novas preparações; pedidos já preparados conservam seus prompts. Uma escolha explícita de gerador, inclusive montagem local, continua sendo respeitada.

O storyboard apresenta um único modelo adulto vestindo a peça, com o rosto fora do enquadramento. Corte, cor, estampa, proporções e vistas devem corresponder às fotos; sem inventar verso, interior, acessórios ou outros itens do conjunto. Os seis painéis são comparados às fotos pela análise visual antes da animação. Se a análise recusar ou estiver indisponível, a imagem é preservada e a etapa de vídeo não começa. Um parecer aprovado fica vinculado aos hashes da imagem e das referências para a retomada. A animação herda essas restrições. O indicador roupa_com_modelo é salvo no pacote, inclusive nas novas tentativas, sem alterar pedidos já enviados. A identificação por título é heurística, portanto precisa de conferência humana.

## Capa e identificação

No Painel, **Capa e foto no vídeo** reúne os controles:

- Capa: escolha entre **Sem capa**, **Ofertas Absurdas · foto do produto** ou **Minha imagem da galeria**. Instalações sem escolha explícita começam sem capa, sem impor uma marca. Quem marcou a capa antiga mantém sua escolha.
- Ofertas Absurdas usa laranja #EE4D2D e branco e insere a fotografia real inteira no centro, sem o logo da Shopee. A imagem personalizada é uma arte pronta escolhida pelo usuário: aparece inteira, sem esticar/cortar ou adicionar marcas; imagens fora de 9:16 recebem margens brancas. É copiada para o armazenamento privado do app e continua disponível mesmo sem o arquivo original na galeria.
- A capa escolhida ocupa os primeiros 0,20s, sem acrescentar tempo ou atrasar a fala. A importação usa o seletor de documentos do Android, aceita até 20 MB e preserva a capa anterior se a nova imagem for inválida. Selecionar Sem capa mantém a arte importada guardada para uma futura escolha.
- Foto nos vídeos gerados: fixa no canto (padrão preservado), transições, fechamento, transições + fechamento ou desligada. As transições inserem breves cartões da foto em tempos definidos (1,5, 4,2 e 6,6s); o fechamento usa 7–9,78s.
- Montagens locais, inclusive Local + voz Gemini, não recebem foto fixa extra no canto. As fotos já compõem a apresentação.
- Legendas da fala na tela: controle independente, desligado por padrão. A opção específica de Whisper no Local + voz Gemini continua independente.

Fotos e capa são compostas antes dos textos. Legendas internas e o fechamento **CONFIRA JÁ** são queimados por último. O fechamento tem duas palavras em caixa alta no centro da área segura; fade nos últimos 0,22s. Textos já embutidos em um vídeo importado não podem ser separados em camadas pelo aplicativo.

## Roteiro, voz e legenda do post

O roteirista busca 20–24 palavras, um gancho específico, um detalhe comprovado e **Clica no carrinho.** uma única vez no final. A legenda SEO do POST continua separada: até 149 caracteres e zero emojis; seu limite não se aplica a falas ou textos internos.

O tipo reconhecido do produto também deve aparecer na fala, não somente na legenda. Perfume/Deo Parfum precisa ser identificado na abertura como perfume ou fragrância: o cenário e o frasco não substituem o produto anunciado. A conferência de voz usa o roteiro e a identificação do produto; repetir corretamente um roteiro sobre o objeto errado não basta para validá-lo.

A auditoria de voz rejeita CTA e frases repetidos. Para a direção nova, também exige o convite no final, sem palavras acrescentadas depois. Quando não é possível auditar a voz do Gemini, o vídeo recebe a narração offline em vez de aprovar áudio não conferido. Não são misturadas duas locuções. A montagem admite ajuste de cadência de até 15% para acomodar a fala completa até 9,7s; roteiros maiores exigem encurtar/remontar, sem cortar palavras silenciosamente.

A capa e as fotos são opções visuais; não garantem aprovação, relevância ou entrega pela Shopee. A conferência do vídeo e a aprovação humana continuam necessárias. Alterações no painel valem para as próximas montagens; pedidos de geração em andamento mantêm seus prompts e criatividade salvos.

## Quando uma geração para com erro

Na fila ou na conferência, use **Ver / retomar geração** ou **Continuar geração existente** para abrir o pedido salvo. A retomada preserva roteiro, fotos, imagem e recibos; pedidos já enviados continuam sendo acompanhados sem reenviar silenciosamente. **Tentar preparar novamente** aparece somente quando ainda não existe um pacote de geração.

Se a imagem já foi gerada, mas precisa ser substituída (por exemplo, veio horizontal), ou o Flow confirmou falha na geração, a tela da geração oferece **Preparar nova imagem do Storyboard**. Essa ação pede confirmação, mantém roteiro e plano, arquiva a tentativa anterior e prepara outra versão. A geração começa ao tocar em **Iniciar ou retomar**. Um envio de imagem ainda incerto ou um vídeo em andamento impede essa substituição.

Avisos como **atividade incomum**, **muitas solicitações** e **tente novamente mais tarde** registram uma pausa persistente do Flow, sem rodízio de contas por esse motivo. O app respeita o prazo informado com margem de um minuto; sem prazo explícito, usa uma espera local de 30 minutos. Essa espera é uma decisão do app e não uma previsão da liberação pelo Google. Novos envios ficam bloqueados durante a pausa, com horário na tela de geração; o item fica em erro preservado e a fila continua. A retomada é explícita após a espera.

A mensagem real “Falha na geração. Não houve cobrança” junto de “Notamos uma atividade incomum” registra a falha da imagem, permitindo preparar outra versão depois de verificar o Flow. Um aviso sem confirmação de falha mantém o envio incerto protegido contra duplicação. Fotos, roteiro, resultados e recibos existentes são preservados.

No Flow, o app precisa confirmar **9:16 e x1** antes de enviar. O resumo “Imagem · x1” não é tratado como aba de modo, e “a geração vai usar 0 créditos” não é interpretado como saldo esgotado. Imagens horizontais continuam sendo recusadas na importação.

## Base da direção

- [Google: boas práticas de vídeo](https://docs.cloud.google.com/gemini-enterprise-agent-platform/models/video/best-practice): ações específicas, referência visual e gerações curtas focadas.
- [Runway: image-to-video](https://help.runwayml.com/hc/en-us/articles/48324313115155-Image-to-Video-Prompting-Guide): direção de movimento e câmera.
- [TikTok Creative Codes](https://ads.tiktok.com/business/en-US/creative-codes): gancho, desenvolvimento, fechamento, som e área segura.
- [Relato de gerador de comerciais](https://elevenlabs.io/blog/how-i-built-a-text-to-commercial-generator-using-elevenlabs-gemini-and-veo-2): planos visuais e narração única montados separadamente.

## Validação

DirecaoComercialTest cobre roteamento de roupas, CTA repetido, fechamento e persistência. ComercialDeviceTest usa preferências e arquivos temporários, sem fila/banco de produção, sem geração remota e sem postagem: mede duração/formato, verifica a capa no primeiro frame, ausência de canto no local e texto por cima da foto no fechamento, além de preparar as quatro combinações do storyboard de roupa. Evidências ficam em files/homologacao-comercial no aparelho.
