# 27 · Relatório de melhorias: Central Simples (06/11/2026)

> Resumo: a Central virou um **assistente de 4 etapas com um único botão de "Próximo passo"**. O pipeline que travava (fila do Flow) foi consertado e testado de ponta a ponta. Oito bugs reais foram corrigidos e a API foi blindada.

## 1. O problema

- A tela tinha **~5.000 linhas, 102 botões e 7 seções** numa rolagem só. Os botões não levavam ao passo seguinte e o usuário se perdia.
- A fila automática do Google Flow **nunca avançava sozinha** (bug, ver item 3.1).
- Vários botões faziam coisa diferente do que diziam (gerar o produto errado, remontar todos os vídeos, travar a tela).

## 2. O que mudou na experiência

### Central Simples (nova tela inicial, `http://127.0.0.1:8765`)

| Antes | Agora |
|---|---|
| 102 botões, 7 seções, rolagem infinita | 4 etapas: **Produto → Vídeo → Revisar → Publicar** |
| Você precisava saber o que fazer | Um cartão **"Próximo passo"** calculado do estado real, com **um** botão |
| Botão não levava ao próximo | A tela **pula sozinha** para a etapa certa quando algo termina |
| Erros escondidos no console | Barra "trabalhando…" + gaveta **Atividade** com o registro |
| Sem diagnóstico | Gaveta **Sistema** (PASS/atenção/falha) com a correção de cada item |
| Foto errada passava despercebida | Produto com foto/link suspeito fica **bloqueado** no passo 1 com o motivo |

- **Ferramentas antigas preservadas** em `/avancado` (Radar, Hypit, VoiceStudio, capas, trilhas, esquadrão de agentes). Nada foi perdido.
- **Responsiva**: funciona no celular (testada em 390 px) e respeita o tema claro/escuro do sistema.
- `ABRIR_PAINEL.bat` agora fecha uma Central antiga presa na porta 8765 e instala o ambiente se faltar.

### Ideias trazidas do HyperMemoria (usado só como referência, sem alterar)

| Padrão do HyperMemoria | Onde virou código na Fábrica |
|---|---|
| `affiliate_launch.build_steps`: checklist ordenado; "fato ausente nunca conta como feito"; a tela mostra só o 1º passo pendente | `fabrica/jornada.py` → `construir_passos()` / `calcular()` |
| ADR-0026 "fila de ações derivada": sem segundo banco de tarefas que dessincroniza | A jornada lê `produtos.csv` + pastas `saida/` a cada consulta |
| `system_doctor.py` PASS/WARN/FAIL + remediation | `jornada.diagnostico()` → rota `/api/diagnostico` → gaveta "Sistema" |
| Menu curto + "ajuda tudo" para avançados | Central Simples + link "Avançado" |
| Estado vazio com instrução | Toda etapa vazia explica o que fazer |

## 3. Bugs corrigidos

### 3.1 Fila do Google Flow nunca importava os downloads (crítico)
`painel.py` chamava `registrar_evento(..., cena_idx=...)`, mas o parâmetro se chama `scene_idx`. A exceção era engolida a cada 2,5 s, então **nenhum clipe baixado do Flow entrava na fila**. Corrigido e **testado de ponta a ponta**: download da cena 1 → importada → fila avança → cena 2 → montagem automática com voz → "Revisar".

### 3.2 Seu link de afiliado perdia a marcação de "próprio"
Ao gerar o pacote do Flow, `link_afiliado_proprio` virava `false` se você não tivesse a Open API da Shopee, **mesmo com o seu link s.shopee.com.br salvo**. Na execução seguinte o link era ignorado. Agora links `s.shopee.com.br`/`utm_medium=affiliates` são reconhecidos como seus e preservados.

### 3.3 Foto do produto era um selo da Shopee
A extensão capturava imagens de `deo.shopeemobile.com/.../productdetailspage/` (selos e banners da interface). O seu produto das camisetas está com uma dessas. Correções:
- Extensão **2.6** prioriza fotos `susercontent.com/file/` e descarta imagens de interface. Também troca a miniatura `_tn` pela imagem grande.
- O servidor recusa essas imagens no cadastro e na captura.
- A jornada marca o produto como **"conferir"** e pede a correção.

### 3.4 "Criar card no Estúdio" gerava o produto errado
Rodava `fabrica.py --flow --limite 1`, que pega o **primeiro** produto "novo" da planilha, e não o produto clicado. Agora usa `--produto <id>` (opção nova) e roda em segundo plano.

### 3.5 "Gerar aqui na Central" travava a tela e remontava todos os vídeos
Gerava os clipes dentro da própria requisição (a página congelava) e chamava `--montar` sem projeto (remontava todos os pacotes). Agora roda em segundo plano e monta só o pacote certo.

### 3.6 Fila do Flow recusava iniciar ("Já existe uma sessão Flow ativa")
Com uma fila antiga aberta, a nova era recusada e o usuário ficava preso. Agora a antiga é encerrada automaticamente (os clipes são preservados). Clipes que já estão na pasta contam como capturados ao retomar.

### 3.7 Escudo Anti-Ban bloqueava a Shopee depois do TikTok
A postagem na Shopee era contada no limite de cadência da conta nova do TikTok: no dia 1 você postava no TikTok e ficava bloqueado para a Shopee. Agora o limite vale só para o TikTok, e reconfirmar uma postagem não duplica o histórico.

### 3.8 Outros
- Auto-Watcher repetia a mesma mensagem a cada 2,5 s no registro (log spam).
- `/api/capa/gerar` usava caminhos relativos ao diretório atual e aceitava pastas fora do projeto.
- `/api/publicar/verificar` aceitava qualquer caminho do disco.
- Link comum de anúncio era salvo como "link de afiliado próprio", fazendo você achar que ganharia comissão.
- Cadastrar o mesmo produto duas vezes criava linha duplicada. Agora atualiza a existente.

## 4. Segurança

- **Antes:** a API respondia com CORS `*` e escutava em toda a rede. Qualquer site aberto no seu Chrome conseguia **ler suas chaves (Gemini, NVIDIA)** em `/api/estado` e **reescrever o `.env`** via `/api/config`.
- **Agora:**
  - A API só aceita chamadas deste PC e das origens da Central, da extensão, do Google Flow e da Shopee. Testado: um site qualquer recebe **403**.
  - Chaves vão mascaradas para o navegador (`••••JxBw`), e a máscara nunca sobrescreve a chave real.
  - O `.env` só aceita nomes de variável válidos.
  - O celular na Wi-Fi continua acessando `/celular` e os vídeos, mas não a API.

## 5. Desempenho

A tela avançada consulta `/api/estado` a cada 2,5 s. Antes, cada consulta **pingava a API da NVIDIA (até 6 s)**, o VoiceStudio e rodava `ffprobe` em todos os vídeos. Agora esses resultados ficam em cache (5 min / 30 s / 8 s). A Central Simples usa a rota leve `/api/jornada`.

## 6. Arquivos

| Arquivo | Mudança |
|---|---|
| `web/index.html` | **Novo**: Central Simples (4 etapas) |
| `web/avancado.html` | A tela antiga, agora em `/avancado`, com link de volta |
| `fabrica/jornada.py` | **Novo**: próximo passo, regras de foto/link, diagnóstico |
| `painel.py` | Rotas novas, segurança, cache e correções 3.1, 3.3 a 3.6 e 3.8 |
| `fabrica.py` | `--produto`, `--nova-variacao`, correção 3.2 |
| `fabrica/publicador.py` | Correção 3.7 |
| `extensao_chrome/` | v2.6: captura correta da foto |
| `ABRIR_PAINEL.bat` | Fecha a Central antiga e instala se faltar |
| `tests/test_jornada.py` | **Novo**: 11 testes (rodam sem internet) |

Rotas novas: `GET /api/jornada`, `GET /api/diagnostico`, `POST /api/produto/salvar`, `/api/produto/remover`, `/api/produto/gerar`, `/api/flow/iniciar_produto`, `/api/flow/copiar_cena`, `/api/montar`, `/api/video/revisar`, `/api/abrir_pasta_video`, `/api/jornada/produto_ativo`.

## 7. Como foi verificado

- `python -m unittest discover -s tests` → **11/11 OK**.
- Teste de ponta a ponta numa cópia isolada do projeto: cadastro → roteiro → (clipes simulados) → montagem → aprovar → TikTok → Shopee → "concluído". Geração no PC sem créditos também testada.
- Fila do Flow com a pasta Downloads real: as duas cenas foram importadas sozinhas e a montagem automática terminou.
- Segurança: origem externa recebe 403; a origem do Flow é aceita; a chave mascarada não sobrescreve a real.
- Análise estática (ruff + mypy) e screenshots da UI em desktop e 390 px.

## 8. O que ainda depende de você / limites

- **Recarregue a extensão** (chrome://extensions → Recarregar → versão 2.7; veja o Changelog v2.1: piloto automático do Flow) e aperte F5 nas abas da Shopee e do Flow.
- **Corrija a foto do produto das camisetas** (passo 1 vai pedir). O produto "Mini Seladora" é um exemplo de catálogo com link de busca: troque pelo anúncio real ou remova.
- O Google Flow é um site externo: nomes de botões e créditos podem mudar. O caminho manual ("Copiar prompt") sempre funciona.
- Só sobram **~5 GB livres** no disco. O `VoiceStudio-Setup.exe` (222 MB) na pasta do projeto pode ser apagado depois de instalado.
- Nada foi commitado no git: revise e faça o commit quando quiser.
