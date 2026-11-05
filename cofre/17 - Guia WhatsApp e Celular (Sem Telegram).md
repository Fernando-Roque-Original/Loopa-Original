# 💬 17 - Guia WhatsApp e Celular (Sem Telegram)

↩ [[00 - Início]] · [[15 - Escudo Anti-Ban Reddit e Painel Studio]] · [[18 - Guia de Automações (Do Zero ao Piloto Automático)]]

Você **não precisa usar Telegram** para mandar os vídeos prontos e as legendas para o seu celular. A **Fábrica de Afiliados** possui **4 formas integradas** para entregar o vídeo `.mp4` e a legenda direto no seu telefone (para você anexar o carrinho laranja do TikTok Shop ou Shopee Vídeo e escolher o áudio viral em 1% de volume).

---

## 📱 Opção 1: Portal Celular Wi-Fi (`http://SEU-IP:8765/celular`) — *Mais Rápido e Zero Configuração*

Quando o Painel Studio está aberto (`ABRIR_PAINEL.bat` ou `python painel.py`), ele cria automaticamente um **Portal Mobile na sua rede Wi-Fi**.

### Como usar:
1. No PC, olhe no Painel Studio (abaixo dos botões de publicação) ou no terminal o endereço exibido, por exemplo:
   `http://192.168.15.10:8765/celular`
2. Abra esse link no navegador do seu celular (Safari no iPhone ou Chrome no Android) conectado no **mesmo Wi-Fi**.
3. Você verá todos os vídeos prontos com 3 botões grandes:
   - **📥 1. Baixar Vídeo MP4 no Celular**: baixa o arquivo `.mp4` direto na galeria/downloads do telefone em 1 segundo (velocidade local de Wi-Fi, sem compressão).
   - **📋 2. Copiar Legenda + Hashtags**: copia a legenda pronta para a área de transferência do celular.
   - **💬 3. Mandar Legenda pro Meu Zap**: abre uma conversa com você mesmo no WhatsApp já com a legenda e os dados do vídeo.

> **Dica:** Salve o endereço `http://SEU-IP:8765/celular` nos favoritos ou na tela inicial do celular!

---

## 💬 Opção 2: Envio Direto pelo seu WhatsApp (`wa.me` + Link Wi-Fi) — *Sem precisar de servidor extra*

Se você quer clicar em um botão no PC e já receber tudo no seu WhatsApp ("conversa com você mesmo"):

### Configuração no `.env` (ou pelo botão `⚙️ Chaves (.env)` no Painel):
```env
WHATSAPP_NUMERO=5511999999999
```
*(Coloque `55` + DDD + seu número apenas com dígitos).*

### O que acontece quando você clica em `💬 2. Enviar para Meu WhatsApp` (ou roda `python publicar.py --zap`):
1. O sistema copia a legenda + hashtags para o seu `Ctrl+V`.
2. Abre a janela do seu WhatsApp (`wa.me/5511999999999`) já preenchida com:
   - A **legenda completa + hashtags** pronta para copiar no celular;
   - O **link direto de download Wi-Fi** do vídeo (`http://SEU-IP:8765/midia/.../video_final.mp4?download=1`) para você tocar na mensagem do Zap pelo celular e baixar o MP4 na hora;
3. Também destaca o arquivo `video_final.mp4` no Windows Explorer caso você queira apenas arrastar para a conversa do WhatsApp Web.

---

## ☁️ Opção 3: Pasta Sincronizada Automática (Google Drive / OneDrive / iCloud) — *100% Invisível*

Se você tem o aplicativo do **Google Drive**, **OneDrive** ou **iCloud Drive** instalado no PC e no celular, a Fábrica pode jogar todos os vídeos prontos lá dentro automaticamente assim que terminam de renderizar!

### Configuração no `.env` (ou no Painel Studio):
```env
PASTA_SYNC_CELULAR=C:\Users\SeuUsuario\Google Drive\VideosTikTok
```
*(Ou `C:\Users\SeuUsuario\OneDrive\VideosTikTok`).*

### Como funciona:
- Toda vez que `fabrica.py` ou `automatico.py` finaliza um vídeo, ele copia automaticamente:
  - `nome-do-produto-v1.mp4`
  - `nome-do-produto-v1_legenda.txt`
  para dentro da sua pasta sincronizada.
- Em poucos segundos, o vídeo já aparece no app **Google Drive / OneDrive / Arquivos** do seu celular, mesmo que você esteja fora de casa (no 4G/5G)!

---

## 🤖 Opção 4: WhatsApp 100% Automático em Background (Evolution API / Z-API / n8n)

Se você quer que o robô envie o arquivo de vídeo `.mp4` e os avisos do Piloto Automático **sozinho em segundo plano** para o seu WhatsApp (exatamente como um bot, sem você clicar em nada):

O módulo [`fabrica/whatsapp.py`](file:///C:/Users/ferna/Desktop/03%20-%20Projetos%20e%20C%C3%B3digo/FabricaAfiliados/fabrica/whatsapp.py) já tem suporte nativo à **Evolution API v2** (gratuita/open-source via Docker), **Z-API** ou qualquer **Webhook do n8n / Make**.

### Passo a passo rápido com Evolution API (Docker no próprio PC):
1. Se tiver Docker instalado, suba a Evolution API:
   ```powershell
   docker run -d --name evolution-api -p 8080:8080 -e AUTHENTICATION_API_KEY=minha_senha_secreta atendai/evolution-api:latest
   ```
2. Crie uma instância chamada `fabrica` e leia o QR Code com seu WhatsApp.
3. No `.env` da Fábrica (ou no modal `⚙️ Chaves (.env)` do Painel), preencha:
   ```env
   WHATSAPP_NUMERO=5511999999999
   WHATSAPP_API_URL=http://localhost:8080/message/sendMedia/fabrica
   WHATSAPP_API_TOKEN=minha_senha_secreta
   WHATSAPP_INSTANCIA=fabrica
   ```
4. Pronto! Sempre que o Piloto Automático terminar ou você clicar em publicar pelo WhatsApp, o arquivo `.mp4` + legenda chegarão sozinhos no seu WhatsApp!
