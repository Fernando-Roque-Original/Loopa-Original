# 23 — Automação 100% Google Flow e Verificador de Postagens

## Visão Geral
Esta atualização resolve completamente os atritos de usabilidade, automação do Google Flow e persistência de escolhas relatados no uso prático do estúdio:

1. **Google Flow 100% Hands-Free (API-Anything + Reverse-API-Engineer)**
   - Integra os conceitos de `goodnight000/api-anything` e `kalil0321/reverse-api-engineer`.
   - Perfil de navegador persistente (`saida/flow_browser_profile`): o usuário faz login na conta Google apenas uma única vez; as sessões subsequentes entram direto no estúdio.
   - Detecção e desvio automático da landing page `/about` e navegação para `flow.google.com`.
   - Criação automática de projeto, injeção do prompt cinematográfico Veo 3.1 com gatilhos de digitação reais (compatíveis com Angular/Lit/React), seleção do aspect ratio 9:16 vertical e auto-vinculação da imagem do produto (`foto_produto.jpg`).
   - Disparo automático do clique em **Gerar**.
   - Tríplice interceptador de vídeo:
     - Interceptação de streams e requisições HTTP (`response.url` com `video/mp4` ou Google CDN);
     - Interceptador de eventos de download nativo do Playwright (`page.on("download")`);
     - Observer do elemento `<video src="...">` no DOM do projeto.
   - Ao capturar o vídeo, o motor audita a duração exata e integridade via `ffprobe`, move para `COLOQUE_OS_CLIPES_AQUI/1.mp4`, dispara a montagem com Voz Humana PT-BR + Legendas Karaokê (.ASS) e coloca o vídeo final no Monitor 9:16 com notificação em tempo real.

2. **In-Browser Bookmarklet (Execução Direta na Aba Aberta do Usuário)**
   - Para quem prefere usar a aba do Google Flow já aberta no seu navegador pessoal com login ativo, a Central disponibiliza o botão **"🌐 Bookmarklet Aba Pessoal"**.
   - Um script JavaScript de 1 linha que, ao ser executado na aba do Flow (via Console ou Favorito), preenche a caixa de texto, ativa os eventos de input e permite disparar com total agilidade.
   - Endpoint `/api/flow/upload_video` para receber vídeos gerados e importá-los instantaneamente para a Central.

3. **Correção Definitiva de Persistência de Design (Sem Resets no F5)**
   - **Hydration Instantânea no `<head>`:** Adicionada rotina inline antes da renderização do HTML que carrega `fabrica_afiliados_preferencias_v2` do `localStorage` e aplica `data-theme`, `--radius`, `--accent` e `--font-display`. Elimina qualquer piscar de tema ou reset visual.
   - **Remoção de Sobregravação Cíclica:** Eliminada a chamada desnecessária de `salvarPreferenciasUI` a cada 4 segundos no loop de polling. Agora a gravação só ocorre em eventos de clique intencional do usuário.
   - **Seleção Estável de Vídeos:** O seletor de vídeos prontos utiliza hash diffing para preservar a posição de reprodução e o vídeo em exibição no Monitor sem limpar o `<select>`.

4. **Verificador Duplo de Vídeos Postados (TikTok & Shopee com Certeza)**
   - Indicadores visuais independentes para **TikTok** e **Shopee**:
     - `🎵 TikTok: [ ✅ Postado | ⏳ Pendente ]`
     - `🛍️ Shopee: [ ✅ Postado | ⏳ Pendente ]`
     - Troféu de Certificação: `🏆 100% Postado nas 2 Plataformas!`
   - Botão **"✓ Alternar Postado"** para marcação rápida no estúdio.
   - Botão **"🔍 Auditar Link Online"**: aceita links públicos do TikTok (`tiktok.com/@...`) ou produtos/vídeos da Shopee e realiza verificação HTTP/oEmbed oficial, registrando autor, data e método no arquivo `status_postagem.json` de cada vídeo.
