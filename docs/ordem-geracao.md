# Ordem automática dos geradores

No painel, toque em **Ordem** e escolha a primeira e a segunda opção; a terceira
fica na posição restante. O aplicativo preserva a preferência antiga como
primeira opção e acrescenta as alternativas. A montagem local usa fotos e voz,
não gera movimento por IA; colocá-la primeiro faz com que ela seja usada direto.

Novos vídeos guardam uma cópia dessa ordem no pacote. Aplicativo ausente ou
rede sem internet fazem a preparação pular o serviço antes de enviar um pedido.
Quando o serviço recusa explicitamente por limite ou confirma uma falha, o app
avança para o próximo, registrando o motivo. No Flow, o limite de duas tentativas
confirmadas continua valendo antes da troca.

Não existe consulta independente de saldo/cota nesta integração por interface.
App instalado e internet não garantem acesso à geração: a cota é conhecida pela
resposta do Google. Se houver envio incerto, geração ativa, vídeo já disponível
ou download, a sessão é preservada para retomada. Não se inicia outra geração
apenas porque a interface demorou ou mudou. Falhas de importação ou montagem
não são tratadas como falta de cota.

Histórico de tentativas e clipes parciais é arquivado antes de alternar. Pacotes
anteriores que não têm ordem continuam no serviço original, evitando mudança
silenciosa de sessões antigas. A ordem modificada no painel vale para os próximos
vídeos. Gemini continua usando um clipe de 10s em 9:16, Flow duas cenas e montagem
local o renderizador com fotos, voz e legendas. Todos terminam na conferência.

Validação: testes JVM da migração, da identificação de recusa e das fases que
bloqueiam alternância; teste instrumentado com banco em memória e arquivos e
preferências isolados verifica Gemini → Flow → local, arquivo de histórico e
bloqueio durante envio incerto. Nenhuma cota real é esgotada para simular recusa.
