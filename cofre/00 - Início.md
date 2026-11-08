# 🏭 Fábrica de Afiliados – Cofre

Documentação do projeto **FabricaAfiliados**: vídeos de produto gerados com IA para vender como afiliado no **TikTok Shop** e na **Shopee Vídeo**.

> Este cofre funciona no **Obsidian** (abra a pasta `cofre` como vault) e também em qualquer editor Markdown.

## 🚀 Começo rápido
0. [[28 - Tutorial Google Flow do zero ao vídeo publicado]] ⭐⭐ **COMECE AQUI: do zero ao vídeo publicado (Central Simples)**
0. [[27 - Relatório de melhorias (Central Simples)]]: o que mudou em 06/11/2026 e por quê
0. [[29 - Central Avançada (radar, áudio, automação e chaves)]] ⭐ **Radar de produtos virais, voz/música e onde colar cada chave de API**
1. [[21 - Tutorial Completo (Quem Gera o Video e Passo a Passo Google Flow)]] (versão anterior, tela antiga em `/avancado`)
2. [[20 - Guia Simplificado da Central e Quais APIs Usar]] ⭐ **NOVO: Onde pegar cada API e como usar a Central**
3. [[02 - Instalação e configuração]]
4. [[04 - Modo Flow (grátis)]]
5. [[06 - Como postar (TikTok e Shopee)]]

## 📚 Índice
| Nota | Assunto |
|---|---|
| [[01 - Visão geral e estratégia]] | O que é, como funciona, fluxo completo |
| [[02 - Instalação e configuração]] | Instalar, `.env`, chaves de API |
| [[03 - Planilha de produtos]] | Colunas do `produtos.csv` e status |
| [[04 - Modo Flow (grátis)]] | Gerar vídeos com a assinatura Google AI Pro / Flow |
| [[05 - Modo API Veo (pago)]] | 100% automático com o Veo pela API |
| [[06 - Como postar (TikTok e Shopee)]] | Passo a passo de publicação e agendamento |
| [[07 - Escolha de produtos]] | Como achar produtos que vendem |
| [[08 - Regras e segurança da conta]] | O que derruba conta e o que fazer |
| [[09 - Arquitetura do código]] | Módulos, fluxo interno, como mexer |
| [[10 - Solução de problemas]] | Erros comuns e soluções |
| [[11 - Custos e metas]] | Quanto custa e plano de 90 dias |
| [[12 - Repositórios avaliados]] | O que foi analisado no GitHub e por quê |
| [[13 - Minerador automático de produtos]] | Extração automática de fotos, preços e dores |
| [[14 - Piloto Automático Completo]] | Execução ponta a ponta sem intervenção |
| [[15 - Escudo Anti-Ban Reddit e Painel Studio]] | Regras r/Tiktokhelp, Modo Loop 8s, Publicador Seguro e Painel Web |
| [[16 - Melhorias Reddit e GitHub (Legendas Karaoke e Voz Neural)]] | Legendas .ASS Karaoke, Voz Neural Edge-TTS e Modo Zero Créditos |
| [[17 - Guia WhatsApp e Celular (Sem Telegram)]] | Como enviar vídeos e legendas pro celular via WhatsApp, Portal Wi-Fi `/celular` e Pasta Sync |
| [[18 - Guia de Automações (Do Zero ao Piloto Automático)]] | Guia passo a passo de todas as automações do sistema |
| [[19 - Radar Virais (Scrapling, BrightData, Apify) e Vozes Humanas]] | Radar sem link (TheDailyVirals/Scrapling/BrightData/Apify), Vozes Humanas V2 + VoiceStudio, Fidelidade Anti-Ban e Postagem pelo PC |
| [[20 - Guia Simplificado da Central e Quais APIs Usar]] | Explicação de cada chave do `.env` (onde pegar, como obter), Ponte Flow 1-Clique e Esquadrão de 8 Repositórios Gratuitos |
| [[21 - Tutorial Completo (Quem Gera o Video e Passo a Passo Google Flow)]] | Diferença entre Gerar na Central (FFmpeg+OpenMontage) vs Google Flow (Veo 3.1) e tutorial passo a passo do Flow |
| [[22 - Clonador Hypit AI e Rosto Humano UGC]] | Clonagem de vídeos bombásticos via SVML Word-Anchoring e Prompts Veo 3.1 com Creator Brasileiro UGC |
| [[23 - Automação 100% Google Flow e Verificador de Postagens]] | Motor 100% autônomo (API-Anything + Reverse-API-Engineer), Bookmarklet, Hydration Anti-Flicker e Verificador TikTok + Shopee |
| [[24 - Capas 9x16 de Alto CTR e Trilha Sonora com Auto-Ducking]] | Gerador 1080x1920 Safe Zones, Pillow local, 4 Estilos de Headline e Trilha Sonora com Ducking Nativo FFmpeg |
| [[29 - Central Avançada (radar, áudio, automação e chaves)]] | Radar Em alta / Em ascensão, áudio -14 LUFS, automação e chaves de API |
| [[30 - App Fábrica Celular (posta pelo celular sozinho)]] | ⭐ App do celular: “Fazer tudo agora” salva rascunhos na Shopee e no TikTok |
| [[31 - Erros, correções e limitações (log)]] | Diário de erros e correções + limitação “atividade incomum” do Google Flow |
| [[32 - Agenda do TikTok (agendar pelo PC)]] | Dia e hora por vídeo, N vídeos por dia, agendamento automático no TikTok Studio |
| [[33 - Conexão do celular (mesma rede ou Tailscale)]] | Usar o app fora de casa: Automático / mesma rede / Tailscale |
| [[Changelog]] | Histórico de mudanças |

## ⚡ Comandos
```
ABRIR_PAINEL.bat                -> abre o Painel Studio Web (http://127.0.0.1:8765)
RODAR_TUDO_AUTOMATICO.bat       -> minera produtos + gera videos sozinho
4_video_zero_creditos.bat       -> gera vídeo 100% grátis no PC (Foto + Voz Neural + Karaoke)
0_minerar_produtos.bat          -> extrai fotos e dados de produtos bombando
1_gerar_prompts_flow.bat        -> roteiros + prompts para o Flow (grátis)
2_montar_videos.bat             -> monta os vídeos com os clipes baixados
3_publicar_seguro.bat           -> publicador seguro + status do Escudo Anti-Ban
rodar.bat --loop                -> vídeo curto de 8s em Loop Perfeito (0->1k seguidores)
rodar.bat --teste               -> testa tudo sem gastar nada
rodar.bat                       -> modo API (pago, automático)
rodar.bat --variacoes 3         -> 3 ganchos diferentes por produto
```
