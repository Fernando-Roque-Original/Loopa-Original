# Gemini no celular

O seletor do painel mantém Flow (duas cenas), Gemini (um vídeo de 10 segundos,
9:16) e montagem local. O motor é gravado no pacote de cada anúncio: mudar a
preferência não converte silenciosamente sessões existentes.

A automação compartilha a foto com o aplicativo Gemini, confirma o anexo e o
prompt, persiste a intenção antes de enviar e acompanha o resultado na mesma
conversa identificada pelo código da solicitação. Uma interrupção depois do
envio não autoriza outro pedido. Para retomar, mantenha a conversa correta
aberta. A primeira utilização pode exigir aceitar a tela do próprio Google
sobre envio de imagens; aceite no Gemini e retome no painel.

O download é associado por baseline do MediaStore, proprietário do arquivo e
unicidade. Antes da montagem o clipe precisa ser vertical e ter aproximadamente
10 segundos (tolerância de 500 ms). A montagem usa um único clipe, adiciona voz
e legendas e entrega 10 segundos em 1080x1920 para aprovação humana. Roteiro
longo demais gera erro, em vez de publicar sem conferência.

## Validação em 20/11/2026

Redmi Note 8, serial 1242de28, Android 13, conta Pro informada pelo usuário.
Teste real com foto do produto do anúncio #105:

- Gemini recebeu a imagem e confirmou geração.
- Download automático: MediaStore id 1002134918, proprietário
  com.google.android.googlequicksearchbox, 720x1280, 10027 ms, 4000668 bytes.
- Montagem inicial revelou duração seguindo a voz (14424 ms). Corrigido para
  10 segundos no modo de um clipe; remontado sem consumir outra geração.
- Saída corrigida: id 1002134920, 1080x1920, 10011 ms.
- Postagem #105 terminou PRONTO, sem aprovadaEm; nenhuma publicação executada.
- O primeiro prompt do teste real ainda pedia 8 segundos antes da alteração
  solicitada durante o teste; o Gemini entregou 10027 ms. O prompt instalado
  agora pede explicitamente 10 segundos. Não foi consumida outra geração só
  para repetir o teste de texto.
- 84 testes JVM sem falhas e GeminiPacoteDeviceTest aprovado no aparelho
  (preferências próprias e arquivos temporários). Esse teste confirma uma cena
  no Gemini, duas no Flow e persistência do motor e do prompt de 10s/9:16.

A automação depende da interface atual do Google e da conta conectada. Cotas,
permissões e alterações na interface podem interromper o caminho, com erro
preservado na sessão. Login e assinatura não são alterados pelo aplicativo.

## Retorno após a geração

Em 20/11 foi reproduzido um problema de navegação no teste do anúncio #23:
o Gemini permanecia na tela, mas o recibo já estava CONCLUIDA, o download havia
sido importado e o banco estava PRONTO com o vídeo final 1080x1920/10011 ms.
A montagem só publicava uma notificação genérica para o painel.

Agora a conclusão cria notificação com destino direto à conferência do anúncio.
O serviço de acessibilidade também abre a conferência quando o gerador ainda
está visível, a tela está livre, não há outra automação e o vídeo segue PRONTO
sem aprovação. Se o usuário mudou de aplicativo ou bloqueou a tela, fica o
acesso pela notificação. A aprovação humana continua obrigatória.

Validação: 88 testes JVM sem falhas. No aparelho foi chamado o mesmo retorno
usado pela conclusão da montagem, com o arquivo existente do #23 (sem nova
solicitação ao Gemini): a Activity ativa passou de Gemini para ConferenciaActivity,
a tela exibiu 1080x1920/10,0s/com áudio e o banco continuou PRONTO, aprovadaEm NULL.
