# 15 - Escudo Anti-Ban (Reddit) & Painel Studio Web

↩ [[00 - Início]]

Este documento reúne as descobertas das comunidades **`r/Tiktokhelp`** e **`r/TikTokLounge`** sobre como evitar o shadowban de 0 visualizações em contas novas com vídeos de IA, além do guia do **Painel Studio Web** (`painel.py` / `ABRIR_PAINEL.bat`) e do **Publicador Seguro** (`publicar.py` / `3_publicar_seguro.bat`).

---

## 🔍 O que o Reddit (`r/Tiktokhelp`) descobriu sobre Shadowban (0 Views) em 2026

1. **Por que bots furtivos (Playwright Stealth / Selenium) derrubam contas novas:**
   - Quando uma conta recém-criada recebe uploads via navegadores automatizados ou ferramentas não oficiais, o filtro antifraude marca o dispositivo/sessão e trava os vídeos em **0 visualizações** a partir do 2º ou 3º post.
   - **Regra:** Nunca use bots que tentam enganar a detecção de robôs do TikTok. Use apenas os canais oficiais (TikTok Studio no seu navegador real, envio para o app no celular via Telegram ou API Oficial `Content Posting API`).
2. **A Regra dos 3 a 7 Dias de Aquecimento:**
   - Não crie a conta e saia postando 5 vídeos no primeiro minuto.
   - Nos primeiros dias, assista vídeos do seu nicho (achadinhos, casa, gadgets), salve nos favoritos e deixe comentários reais.
   - **Proibido antes de 1.000 seguidores:** colocar link externo na bio no Dia 1 aciona o filtro automático de spam.
3. **O Teste do Botão "Adicionar ao Story" (*Add to Story*):**
   - Quer saber se o seu vídeo tomou shadowban real ou só está lento? Abra o vídeo postado no celular: se o botão **"Adicionar ao Story"** estiver visível, sua conta **não** está em shadowban. Se o botão sumiu e o vídeo está em 0 views, a conta foi filtrada.
   - **Nunca delete vídeos em massa:** deletar vários vídeos seguidos piora a pontuação da conta. Se precisar ocultar algum, apenas mude a privacidade para "Somente eu".
4. **Vídeos de IA precisam de edição + Loop Perfeito + Áudio em Alta (Volume 1%):**
   - Vídeos de 8 segundos em **Loop Perfeito** (`--loop`), onde o final da frase se conecta ao começo, dobram o tempo médio assistido.
   - Ao publicar pelo celular, adicione uma **música em alta da semana** com volume entre **1% e 3%** (mantendo o som original da locução em 100%) e ative o rótulo **"Conteúdo gerado por IA"**.

---

## 🛡️ Como funciona o `publicar.py` (Guardião de Cadência + 3 Canais Seguros)

O módulo `fabrica/publicador.py` controla a cadência diária em `saida/historico_publicacoes.json`:
- **Fase 1 (Dias 1 a 3):** máximo de **1 vídeo/dia**
- **Fase 2 (Dias 4 a 7):** máximo de **2 vídeos/dia** (intervalo mínimo de 4h entre envios)
- **Fase 3 (Dia 8+):** máximo de **3 vídeos/dia** (intervalo mínimo de 4h)

### Os 3 Canais Oficiais de Publicação:
| Canal | Comando | Como funciona |
|---|---|---|
| **1. Assistente TikTok Studio (PC)** | `python publicar.py --studio` | Copia a legenda + hashtags para o `Ctrl+V`, abre a pasta destacando o `video_final.mp4` e abre o TikTok Studio no seu navegador padrão real. Você só arrasta o arquivo. |
| **2. Ponte Mobile Telegram** | `python publicar.py --telegram` | Envia o arquivo `.mp4` + legenda pronta direto para o seu Telegram no celular (`sendVideo`), para você postar no app nativo com som em alta no volume 1%. |
| **3. API Oficial TikTok** | `python publicar.py --api-inbox` ou `--api-direto` | Usa o endpoint oficial `open.tiktokapis.com` (`Content Posting API`) para enviar aos Rascunhos do app no celular ou publicar direto com `is_aigc=True`. |

---

## 🖥️ Painel Studio Web (`ABRIR_PAINEL.bat`)

Construído aplicando os sistemas de design **`Leonxlnx/taste-skill`** (hierarquia tipográfica, tokens semânticos de superfície, zero *AI slop*, layout assimétrico em 4 famílias) e **`DesignKit`** (inspetor de temas e geometria ao vivo):

- **Como abrir:** dê dois cliques em **`ABRIR_PAINEL.bat`** (abre em `http://127.0.0.1:8765`).
- **Seletor de Fase no Topo:**
  - *Fase 1 · 0→1k Seguidores (Loop 8s)*: ativa o prompt de Loop Perfeito com chamada para seguir/comentar.
  - *Fase 2 · Venda Direta (Carrinho)*: ativa o roteiro completo de conversão para afiliado.
- **Monitor Vertical 9:16:** assiste aos vídeos gerados dentro do painel, copia a legenda em 1 clique e dispara para o TikTok Studio, Telegram ou API Oficial.
- **DesignKit Drawer (`🎨 DesignKit`):** alterna ao vivo entre 4 paletas (*Obsidian Vermilion*, *Swiss Editorial Paper*, *Brutalist Acid* e *Midnight Cobalt*) e 3 escalas geométricas de cantos (`0px`, `8px`, `14px`).
