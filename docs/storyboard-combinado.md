# Storyboard com geradores independentes

No Painel, use **Storyboard · Imagem: … → Vídeo: …** para escolher uma das quatro combinações Gemini/Flow. O interruptor **Usar modo Storyboard nas próximas produções** aplica o modo às novas preparações com método padrão. Também é possível escolher **Storyboard** no método de um item da fila. A escolha é copiada para `pacote.json` quando a produção é preparada; alterar o painel não muda pacotes já preparados.

A primeira etapa recebe as fotos reais aprovadas e gera **uma única imagem vertical 2×3**, contendo os seis painéis no mesmo arquivo. O app baixa a imagem, valida o formato e salva uma cópia privada por versão com SHA-256. A segunda etapa recebe somente essa imagem:

- **Vídeo no Gemini:** um pedido de vídeo único, com os seis painéis em sequência e voz pt-BR.
- **Vídeo no Flow:** três pedidos separados de 6 segundos: gancho (painéis 1–2), detalhe (3–5) e fechamento (6). Os três usam a mesma imagem salva, sem gerar outro storyboard. A montagem une os trechos em um vídeo final de **11 a 12 segundos** (alvos determinísticos de `11,1s` a `11,9s` em `DuracaoVideo`; em versões até 29/11 era 10s) e aplica a narração uma vez.

O Flow Comercial também usa esse fluxo de uma imagem e três trechos. Flow Clássico continua usando duas ou três cenas a partir das fotos reais. Pacotes antigos já preparados conservam seus prompts e recibos, inclusive os que pediam um único vídeo no Flow; o novo formato vale para novas preparações.

Imagem e vídeo têm recibos separados. A imagem pronta é reaproveitada ao retomar a etapa de vídeo. Antes de tocar em Gerar/Enviar ou iniciar download, o app salva a intenção. Após interrupção em envio incerto, acompanha o pedido anterior e não dispara outro automaticamente. Downloads antigos, pendentes ou ambíguos não são associados. Arquivos e recibos inválidos interrompem a produção com uma mensagem. No Gemini, a identificação da solicitação precisa ser confirmada na conversa; se o usuário mudou de conversa, é necessário abrir a conversa indicada para retomar.

Na tela da produção, **Trocar gerador do vídeo · manter imagem** cria um novo pacote com o outro gerador de vídeo e reaproveita a imagem com o mesmo SHA-256. A troca exige que não haja envio de vídeo incerto nem geração ativa; ela não inicia geração até o operador retomar. O pacote anterior fica arquivado.

A combinação escolhida não participa do fallback automático entre motores. Falhas preservam o pacote e a imagem. A configuração Flow Comercial permanece independente para os itens que usam diretamente o método Flow; nesses itens a ordem normal de fallback continua disponível.

## Roteiro UGC integrado à imagem e à animação

Na preparação nova, os trechos exatos da fala aprovada e os climas de voz também
entram como contexto editorial nos dois pedidos. O app distribui as três partes
do roteiro entre os seis painéis:

- **1–2:** gancho específico do produto.
- **3–5:** detalhe comprovado e sua relação com o uso.
- **6:** composição estável para “Clica no carrinho.”

O gerador escolhe as vistas fotografadas que melhor acompanham essas ideias.
A fala não autoriza criar recursos, ângulos ou demonstrações ausentes nas fotos,
nem deve aparecer escrita na grade. Flow permanece silencioso e recebe voz na
montagem; Gemini recebe a mesma fala com direção conversacional desde t=0.

Os prompts completos ficam salvos por versão. Em uma nova tentativa, se as cenas
não vierem no objeto de conteúdo, a preparação recupera o arquivo de narração
vinculado ao mesmo texto; roteiros antigos sem esse arquivo usam separação por
frases. Não é necessária migração nem mudança de gerador para usar o método.
Pacotes que já foram enviados conservam seus prompts e recibos.

A montagem agora conserva o silêncio depois da última palavra, inclusive no
caminho de voz externa com Whisper. O início mudo continua sendo removido.

## Validação sem geração remota

- `./gradlew testDebugUnitTest`
- `./gradlew assembleDebug assembleDebugAndroidTest`
- Teste `PlanoStoryboardDeviceTest`: as quatro combinações e as flags de áudio sobrevivem a mudança da preferência; a quantidade de pedidos (três no Flow, um no Gemini), os três trechos e seus climas persistem nos prompts de imagem/vídeo, inclusive quando recuperados em uma nova preparação sem cenas no objeto. Usa pasta e preferências com nomes exclusivos de teste, sem tocar em produções reais.
- Teste opt-in `FlowStoryboardAgrupadoDeviceTest`, com `-e projetoStoryboard <projeto existente> -e transferirStoryboard true`: reconhece um Storyboard já gerado, prepara o compositor Flow, baixa a imagem existente e prepara rascunhos de imagem e vídeo no Gemini. Não toca em Gerar nem em Enviar e compara os estados da fila antes/depois.

Os testes sem envio não homologam novas gerações remotas nas quatro combinações. Em especial, a detecção de uma nova imagem gerada pelo Gemini depende dos rótulos acessíveis do aplicativo instalado; uma saída sem identificação explícita é preservada para conferência, nunca substituída por um anexo.

## Observações da homologação no Redmi

O anúncio #310 (kit de 4 unidades) foi bloqueado na preparação automática porque os roteiros da IA divergiam na quantidade. A integração de imagem/vídeo foi isolada com roteiro de controle validado pelas mesmas regras, usando as três fotos aprovadas do anúncio. Nenhuma regra de quantidade foi removida.

O Gemini gerou e baixou a imagem 2×3. O Flow foi bloqueado pelo detector de créditos nas contas visitadas, antes de armar envio de vídeo. A troca explícita para vídeo no Gemini preservou a imagem, comprovada pela igualdade de SHA-256. Essa homologação não equivale a executar as quatro combinações com novas gerações remotas.

A combinação Gemini → Gemini concluiu a produção #310 em PRONTO, sem aprovação, horário ou publicação. O teste de aparelho passou. A auditoria validou voz em português com 100% do roteiro e CTA intacto; a análise visual confirmou o produto nas cenas.
