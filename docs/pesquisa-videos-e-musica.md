# Pesquisa de vídeo e música — 22/11/2026

## O que a pesquisa sustenta

A [orientação oficial da Shopee](https://shopee.com.br/blog/shopee-video-o-que-e-como-usar/)
recomenda formato vertical, imagens claras, um produto por vez, conteúdo variado,
revisão antes de publicar e música da biblioteca ou com direitos adequados.
Não foi encontrada evidência pública de ranking que permita afirmar qual estilo
de vídeo gerado por IA recebe mais distribuição na Shopee.

O [aviso específico da Shopee sobre IA e relevância](https://help.shopee.com.br/portal/10/article/224504)
explica que até pequenas mudanças de cor, costura, componente, estampa ou posição
de marca podem descaracterizar o anúncio. Por isso as marcas físicas do produto
permanecem na posição fotografada; a remoção de logotipos se limita a sobreposições
e interface. A [política de relevância](https://help.shopee.com.br/portal/10/article/191825)
também considera a correspondência da fala e da legenda com o produto vinculado.

Quanto a criadores, apareceu um [tutorial de foto → vídeo pelo celular](https://www.youtube.com/watch?v=Hmiuy_bP7QM),
cuja descrição apresenta esse processo. A reprodução não pôde ser inspecionada
por limitação de acesso; isso não foi tratado como prova de desempenho ou de
conformidade. Já a [orientação oficial de originalidade com IA](https://help.shopee.com.br/portal/10/article/224502)
destaca roteiro, narração e edição próprios, adaptação ao público e identidade
consistente. Apenas alternar a música não demonstra contribuição criativa.

O [guia oficial do Google para imagem → vídeo](https://docs.cloud.google.com/gemini-enterprise-agent-platform/models/video/best-practice)
recomenda foto nítida, prompts focados em movimento e um único momento por clipe
curto. Redesenhar em palavras a cena já fornecida pode confundir o gerador.

Aplicação no app: produto reconhecível desde o início, plano contínuo e apenas
movimento mínimo no plano da imagem. A locução faz o gancho. A preferência do
usuário por mostrar estritamente o que existe nas fotos tem prioridade sobre
sugestões genéricas de demonstrações ou closes.

Hipótese a medir em publicações futuras: retenção inicial, conclusão, cliques no
produto e vendas por vídeo. A pesquisa não prova aumento de alcance; comparar
resultados exige dados da conta e produtos equivalentes.

## Biblioteca incluída (10 faixas CC0-1.0)

O catálogo em `app/src/main/assets/musicas/catalogo.json` inclui **10 instrumentais CC0-1.0** (5 composições originais sintetizadas no repositório + 5 faixas de **AERIS MUSIC** da revisão `51ab767ca32558ae5686344fc3b29c7a4498b145` do [repositório de origem](https://github.com/farmmer938-lgtm/aeris-cc0-music)):

| Faixa | Origem | Perfil / Clima |
| --- | --- | --- |
| `upbeat-pop-groove` | Loopa / FabricaAfiliados (original) | Pop tropical house animado (122 BPM) |
| `funky-shop-bounce` | Loopa / FabricaAfiliados (original) | Nu-disco funky (118 BPM · gancho curioso) |
| `energy-drop-promo` | Loopa / FabricaAfiliados (original) | Future-house comercial vibrante (126 BPM) |
| `bright-tech-pulse` | Loopa / FabricaAfiliados (original) | Tech-pop limpo e preciso (120 BPM · detalhes) |
| `happy-cta-spark` | Loopa / FabricaAfiliados (original) | Feel-good pop comercial (124 BPM · conclusão/CTA) |
| `evergreen-open-road` | AERIS MUSIC | Leve e positiva |
| `horizon-monolith` | AERIS MUSIC | Clara e animada |
| `afterglow-vast` | AERIS MUSIC | Relaxada e quente |
| `quiet-room` | AERIS MUSIC | Ambiente e calma |
| `bedroom-window-outlands` | AERIS MUSIC | Lo-fi e calma |

A [CC0](https://creativecommons.org/publicdomain/zero/1.0/) permite copiar,
adaptar e usar comercialmente sem atribuição obrigatória. O app guarda a licença
e um catálogo com origem, revisão, alterações e SHA-256 em
`app/src/main/assets/musicas/`. As faixas originais estão em MP3 estéreo 44,1 kHz / 128 kbps em loop sem emendas; as faixas AERIS são trechos de até 28s a partir de
3s em MP3 estéreo 44,1 kHz / 96 kbps. Não há voz prevista nas trilhas.
Essas faixas são incorporadas ao MP4 pelo app; sua presença no catálogo nativo
da Shopee não foi verificada. Licença não garante ausência de reivindicação
automatizada da plataforma; os comprovantes permitem verificar a procedência.

O sorteio evita a última escolha entre montagens novas e conserva a faixa ao
retomar a mesma montagem. Fundo a -34 LUFS, voz a -16 LUFS, redução da música
durante a fala, fades e proteção de pico. Os clipes gerados continuam solicitados
sem áudio; a montagem aplica a voz e a trilha de forma controlada.

## Outras fontes pesquisadas

- [Mixkit — licença de música](https://mixkit.co/license/modal/musicFree/):
  autoriza posts sociais e anúncios online. Seus
  [termos](https://mixkit.co/terms/) restringem redistribuição em catálogo;
  a autorização para um vídeo não foi tratada como autorização para empacotar
  arquivos musicais em um aplicativo.
- [Kevin MacLeod / Incompetech](https://apps.incompetech.com/music/royalty-free/licenses/):
  opção gratuita exige crédito; a licença sem crédito é outra modalidade.
  Não foi incluída automaticamente para evitar conflitar com a legenda curta.
- A biblioteca nativa da Shopee é uma opção indicada pela própria plataforma;
  disponibilidade de uma faixa e condições do uso concreto devem ser verificadas
  na conta. Não foi automatizada seleção de títulos não observados no aplicativo.

## Validação técnica

Os testes e o APK desta mudança estão descritos em [testes](testes.md).
Não foi solicitada geração paga nem publicação para validar a mudança.
