# Google Flow: fila de cenas e montagem automática

## Intenção

Transformar a integração com o Google Flow em uma esteira acompanhada para criar vídeos de afiliado. O usuário deve conseguir preparar um pacote, trabalhar nas cenas na ordem, saber o estado real da geração e receber a montagem final sem descobrir manualmente qual arquivo foi baixado.

## Por que agora

O projeto já possui três caminhos parcialmente sobrepostos: extensão Chrome, ponte Playwright/API-Anything e watcher da pasta Downloads. Eles funcionam isoladamente, mas não compartilham um identificador de sessão. Isso permite importar um vídeo antigo, abrir uma sessão de login inesperada ou mostrar “gerando” quando o prompt só foi preenchido.

## Objetivos

1. Criar uma sessão Flow rastreável por pacote, produto e cena.
2. Exibir uma fila de cenas com estados: `pendente`, `preparando`, `gerando`, `pronto`, `baixando`, `capturado`, `erro`.
3. Capturar apenas vídeos iniciados depois da geração da sessão ativa.
4. Avançar para a próxima cena depois de um download válido.
5. Montar automaticamente quando todas as cenas necessárias forem capturadas.
6. Reaproveitar a aba autenticada do usuário quando possível e deixar o fallback Playwright explícito.
7. Manter o fluxo manual disponível quando o layout do Google Flow mudar.
8. Dar feedback visual claro no painel e no HUD da extensão, com recuperação e retry.

## Fora do escopo

- Contornar login, CAPTCHA, limites, filtros ou controles do Google.
- Usar APIs privadas do Google Flow como contrato estável.
- Publicar automaticamente em TikTok ou Shopee.
- Reescrever o motor FFmpeg/OpenMontage já usado pela montagem.
- Adicionar dependências externas ao frontend vanilla.

## Decisões de produto

- O modo padrão será **fila completa de cenas + montagem automática**.
- A geração continua sendo iniciada pelo navegador/conta do usuário, com a extensão como caminho primário.
- O botão principal no painel será “Iniciar fila Flow”. A cena atual terá ações “Abrir no Flow”, “Injetar e gerar”, “Marcar captura” e “Tentar novamente”.
- A sessão deve sobreviver a refresh do painel, mas pode ser encerrada pelo usuário.
- A captura automática aceita `.mp4`, `.mov`, `.webm` e `.mkv`, desde que o arquivo tenha sido criado após o início da geração, esteja estável e passe pela validação de duração.
- Quando houver ambiguidade, o sistema deve parar e pedir seleção manual; nunca importar silenciosamente o arquivo mais recente.

## Arquitetura proposta

### Estado de sessão no backend

`painel.py` mantém uma sessão serializável em `saida/flow/sessoes/<session_id>.json` ou arquivo equivalente. A sessão registra `session_id`, `projeto_id`, `cena_idx`, `estado`, `iniciada_em`, `arquivos_observados`, `clipes_capturados`, `ultimo_erro` e `montagem_disparada`.

Endpoints novos ou ajustados devem ser idempotentes:

- `POST /api/flow/sessao/iniciar`
- `GET /api/flow/sessao`
- `POST /api/flow/sessao/avancar`
- `POST /api/flow/sessao/retry`
- `POST /api/flow/sessao/encerrar`

O watcher deve receber o `session_id` e rejeitar arquivos que já estavam presentes antes de `iniciada_em`, arquivos que continuam mudando ou arquivos que já foram associados à sessão.

### Extensão Chrome

`extensao_chrome/content.js` usa seletores resilientes e registra uma marca local de cada geração: horário, projeto, cena e conjunto de vídeos observados. O download automático só é armado depois do clique de geração e deve ignorar players existentes. O HUD mostra a etapa atual, a fila e o último evento confirmado. Se a injeção falhar, exibe o motivo e oferece reexecução manual.

### Frontend

`web/index.html` adiciona uma timeline compacta no Estúdio Flow, atualizada por `/api/estado` ou polling de sessão. Cada estado usa texto e ícone acessível, não apenas cor. O layout mantém o tema Obsidian existente, com uma única área de destaque para a sessão ativa e alvos de toque de pelo menos 44px.

### Montagem

O código existente de `fabrica.py --montar` continua responsável pela renderização. A sessão dispara a montagem apenas quando os clipes esperados estiverem capturados e nenhum clipe estiver em estado ambíguo. Uma montagem em andamento não pode ser disparada novamente por polling.

## Critérios de sucesso

- Um pacote com três cenas cria uma sessão única e mostra três estados independentes.
- Um vídeo antigo já presente em `Downloads` nunca é importado como resultado da sessão.
- Um arquivo que ainda cresce não é capturado.
- Ao capturar a cena 1, a interface destaca a cena 2 e oferece retry para a cena 1.
- Ao capturar todas as cenas, uma única montagem é iniciada.
- Refresh do painel recupera a sessão ativa.
- Se os seletores do Flow não forem encontrados, o HUD explica o próximo passo manual.
- Encerrar uma sessão impede novos imports e limpa o estado visual.

## Riscos e respostas

- **Mudança frequente no DOM do Flow:** manter múltiplos seletores sem depender de classes geradas e preservar o fallback manual.
- **Aba não autenticada:** detectar login e abrir a aba padrão do usuário com instrução explícita.
- **Downloads duplicados:** hash parcial/nome + janela temporal + registro de sessão.
- **Falha durante montagem:** manter clipes capturados e permitir retry sem gerar novamente.
- **Sessão antiga após reinício:** marcar como recuperável e exigir retomada explícita quando o arquivo de estado estiver inconsistente.

