# 31 · Erros, correções e limitações (log)

> Diário dos problemas encontrados ao testar o fluxo completo de verdade (celular real + Flow + TikTok Studio), com a causa e o que foi feito. Mais recente primeiro.

## ⛔ Limitação do Google Flow: “Notamos uma atividade incomum”
**O que aparece:** “Notamos uma atividade incomum. As extensões do navegador que modificam a página podem causar problemas.” e o botão “Tentar de novo”. A geração da cena para.

**Por quê:** é a **proteção antirrobô do Google**. Ela aparece quando o Flow percebe muitas gerações seguidas comandadas por extensão/automação (cliques sintéticos, painel injetado na página, depurador do Chrome ligado).

**O que a Fábrica faz (e o que NÃO faz):**
- A extensão **para o piloto** e avisa (🛑) assim que vê a mensagem. **Nunca** clica em “Tentar de novo” sozinha.
- A Fábrica **não tenta disfarçar** a automação (“clique humanizado”, esconder a extensão etc.). Burlar a detecção viola os termos do Google e arrisca **bloquear a sua conta Google** inteira (Flow, Gmail, Drive).

**Caminhos que funcionam:**
1. **Grátis, semi-automático (recomendado):** a Fábrica prepara o projeto, a imagem e o prompt; **você toca na setinha →** de cada cena. Baixar, montar, aprovar e mandar ao celular continua automático.
2. **Ritmo baixo:** poucos vídeos por hora, com pausas. Se o aviso aparecer, pare por algumas horas.
3. **Veo pela API do Gemini (pago):** o caminho oficial para automação total, sem navegador (`fabrica/video.py`, chave `GEMINI_API_KEY`). Cobra por segundo de vídeo.

## 2026-11-08 (tarde) · VÍDEO ERRADO e PUBLICAÇÃO indevida — corrigido (v3.4)
| Problema | Causa | Correção |
|---|---|---|
| **TikTok publicou** o vídeo da cola (público, ~10:22) em vez de salvar rascunho | Caminho antigo pela galeria + sobras de edição do TikTok (“Continuar editando esta publicação?”) levaram a uma tela onde um toque virou publicação | **Trava de segurança**: macro de rascunho **nunca** toca em “Publicar/Postar/Agendar” (nem em filho do botão); se cair nisso, para e salva a tela em `diagnostico/tela_*_bloqueado_*`. |
| Rascunho com o **vídeo errado** (cola no lugar do suporte) | A macro pegava “o 1º vídeo da galeria”; o TikTok grava **cópias** dos rascunhos/publicações em `DCIM/Camera`, mais novas que o vídeo da Fábrica (e as duas tinham 20 s) | **TikTok**: o app abre o TikTok pelo **Compartilhar** com o **arquivo exato** (`SystemShareActivity`) — não escolhe na galeria. |
| Shopee abriu o álbum **“Screen recordings”** e usou um vídeo de jiu-jitsu | O passo do álbum, sem achar “FabricaAfiliados” na tela, aceitava “qualquer álbum perto da posição gravada” | **Passo estrito** (só o texto exato; rola até achar; senão para) + **conferência** do título do álbum + durante a postagem **só o vídeo da vez fica visível** no álbum (os outros ficam “pendentes”, invisíveis, e voltam no fim). |
| Produto: o exato não aparecia na busca (só parecidos de 1,5%) | Busca da Shopee por relevância | O app **curte** o produto (só se ainda não curtido: id `buttonItemLike` → `buttonItemLiked`) e, na postagem, escolhe em **“Minhas Curtidas”** pelo **nome exato**; plano B: aba “Todos” + busca + mesmo nome. |
| Não conferi qual vídeo entrou no rascunho | Teste olhava só “ok” | Testes agora gravam a tela a cada 3–4 s e conferem vídeo, produto e rótulo de IA. |

## 2026-11-08 (tarde) · Teste completo pelo Tailscale
| Problema | Causa | Correção |
|---|---|---|
| Shopee parou no passo 13 (“não encontrei Adicionar”) | O produto exato não estava entre os primeiros resultados da busca (só suportes parecidos) | O passo **rola a lista até 8 vezes** procurando o **nome exato**; continua nunca escolhendo um parecido. Testado: suporte de fone salvo certo. |
| Flow “parado” na página inicial | A cena 2 ficou marcada “gerando” desde o bloqueio antirrobô; o piloto esperava confirmação para não gastar créditos à toa | Clicar em **▶ Gerar esta cena** duas vezes (a 2ª confirma em até 8 s). O Flow abre no **Navegador da Fábrica** (janela separada). |
| Vídeo pronto, mas “Nenhum vídeo novo” no app | Toque fora do botão (a tela muda de posição conforme a mensagem) | Só teste por cabo; no uso normal você toca no botão. |
| Repositório “Google-Flow-Helper” sugerido | Ele altera respostas do servidor do Google para “desbloquear limitações”, com regras baixadas de um servidor de terceiros | **Não usado**: burla limites do serviço (risco à conta Google) e roda código de terceiros na sua sessão; não resolve o aviso “atividade incomum”. |

## 2026-11-08 · App celular
| Problema | Causa | Correção |
|---|---|---|
| Permissão de toque sumiu sozinha | `adb shell am force-stop` (e “Forçar parada”) no Samsung **desliga** o serviço de acessibilidade | Nunca forçar parada; reabrir só com `am start`. Aviso no app e aqui. Só o usuário pode religar. |
| “Postagem cancelada por você” no meio do TikTok | `adb shell uiautomator dump` (usado para olhar a tela) **interrompe** a acessibilidade | Não usar uiautomator durante a postagem; ver a tela por `screencap` ou pelo broadcast `FOTO_TELA`. |
| “Fazer tudo agora” pulava o TikTok | Seguia a chave escondida “Postar no TikTok também” (desligada) | O lote sempre faz Shopee **e** TikTok (a chave vale só para a postagem automática). Texto explicativo no app. |
| Vídeo que falhou nunca mais era tentado | Marca local “tentado” (anti-loop) valia também para o botão manual | Cada toque em **Fazer tudo agora** limpa “tentado” = mais uma chance; status antigos “erro/postando” da Central não bloqueiam o lote. |
| TikTok parava no passo 5 (“não encontrei Avançar”) | O TikTok mudou o botão para **“Próximo (1)”** (teste A/B) | Passo aceita alternativas: `Avançar||Próximo` + “começa com”. |
| TikTok parava no passo 7 (legenda) | A grade da galeria ainda carregava quando a macro tocou na bolinha do 1º vídeo → nada marcado, “Avançar” desabilitado | Espera maior depois da aba **Vídeos** (2 → 4 s). |
| Lote dizia “Salvando 2 rascunho(s)” e não abria nada | Saídas silenciosas: erro engolido (`catch ignored`), postagem manual em andamento não encadeava a próxima, retorno de `iniciarPostagem` ignorado | Registro `FabricaLote` em cada decisão; erro vira notificação; se ocupado, confere de novo em 15 s; vigia de 40 s reinicia se nada começou; postagem manual durante o lote continua a fila. |
| Link de afiliado: “não encontrei Comissão de Afiliados” (cola) | Produto/página sem a folha de comissão naquele momento | Fica para a próxima rodada; a Central só aceita link com o **seu** `an_…`. |

## 2026-11-08 · Extensão / Flow
| Problema | Causa | Correção |
|---|---|---|
| Flow ignorava o clique no → | O 1º clique logo depois de colar o prompt era engolido; a faixa “está depurando” empurrava a página e o clique errava o botão | Espera 2,5 s, repete o clique real e recalcula a posição do botão depois da faixa aparecer. |
| Flow: “atividade incomum” | Ver a limitação acima | Para e avisa; nunca contorna. |

## 2026-11-08 · TikTok Studio (PC)
| Problema | Causa | Correção |
|---|---|---|
| Sem “Salvar rascunho” no site | A conta não tem rascunho no TikTok Studio web | Rascunho fica pelo app do celular; no PC, **agendamento** (ver [[32 - Agenda do TikTok (agendar pelo PC)]]). |
| Clique por script em “Programar” não marcava | O site (React) ignora `element.click()` | Clique real (protocolo do Chrome) em tudo que muda estado. |
| Janela “Permitir que o vídeo seja salvo para publicação agendada?” | Consentimento único da conta para agendar | Aceito uma vez com autorização do usuário; a extensão clica em **Permitir** se aparecer de novo. |
