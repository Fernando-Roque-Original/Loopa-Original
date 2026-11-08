# 30 · App Fábrica Celular: o celular salva os rascunhos na Shopee e no TikTok sozinho

> O PC faz os vídeos (Flow + montagem). O app no celular **baixa os vídeos aprovados**, **pega o seu link de afiliado** na Shopee e **salva cada vídeo como RASCUNHO** no Shopee Vídeo (com o produto certo e o rótulo de IA) e no TikTok (com o rótulo de IA). Você só confere e toca em **Postar**.
> Testado no celular real (Galaxy S20 FE, Shopee 3.85.37, TikTok 45.4.2) em 08/11/2026.

## O dia a dia (1 botão)
1. Aprove os vídeos na Central (etapa 3 · Revisar).
2. No celular, abra o app e toque em **▶ Fazer tudo agora**. Deixe o celular **desbloqueado** e **não mexa** até a notificação **“Fábrica: rascunhos prontos”**.
   - 1/3 · busca os vídeos aprovados no PC e baixa para a galeria (álbum *FabricaAfiliados*);
   - 2/3 · pega os links de afiliado que faltam (até 12 por rodada) — Shopee → Compartilhar → **Copiar link** na folha “Comissão de Afiliados”; a Central confere se o link é **seu** (`an_…`) antes de salvar;
   - 3/3 · salva **todos** os vídeos novos, um de cada vez: **Shopee primeiro, depois TikTok**.
3. Para publicar: **Shopee → Live e Vídeo → + → Rascunhos** e **TikTok → Perfil → Rascunhos**.

Se algum vídeo falhar, toque em **Fazer tudo agora** de novo: o lote dá **mais uma chance** a quem falhou (uma vez por rodada, para não ficar em loop).

## Instalar e parear (5 min, uma vez)
1. Na Central: etapa 4 → cartão **Shopee Vídeo** → **📱 App Fábrica Celular**.
2. No celular (mesma rede de casa), abra o endereço mostrado (ex.: `http://192.168.1.15:8765/m/app.apk`) e instale (permita **Instalar apps desconhecidos**).
   - Não abriu? Rode **LIBERAR_CELULAR.bat** no PC (botão direito → Executar como administrador) ou deixe a rede do PC como **Privada**.
   - Com cabo USB: `adb install -r FabricaCelular.apk` (o `-r` **mantém** a permissão de acessibilidade).
3. No app: **Procurar Central** → código de 6 números (Central → **Gerar código**; vale 10 min).
4. **Permissão de toque**: Configurações → Acessibilidade → Apps instalados → **Fábrica Celular** → Ligar. (Só você pode ligar: é uma chave de segurança do Android.)
5. Pronto: os **caminhos** (macros) da Shopee e do TikTok vêm prontos da Central (`/m/macros`). Não precisa gravar nada.

## O que o app faz em cada rede (v3.4 — vídeo e produto com certeza)
**Shopee:** (antes, uma vez) **curte o produto** → Live e Vídeo → + → Biblioteca → álbum **FabricaAfiliados** (passo estrito + conferência; durante a postagem só o vídeo da vez fica visível no álbum) → legenda curta (≤150) → **Adicionar produto** → **Minhas Curtidas** → **Adicionar** na linha com o **nome exato** (plano B: aba Todos + busca) → liga **Rótulo de conteúdo gerado por IA** → **Rascunhos**.

**TikTok:** abre pelo **Compartilhar com o arquivo exato** do vídeo → **Vídeo** → **Avançar/Próximo** → legenda → **Mais opções** → liga **Conteúdo gerado por IA** (só se estiver desligado; confirma “Ativar”) → Voltar → **Rascunhos**.

**Trava de segurança:** em macro de rascunho o app **nunca** toca em “Publicar/Postar/Agendar”; se uma tela inesperada levar a isso, ele para e avisa.

O TikTok troca nomes e ids entre versões e testes A/B (ex.: “Avançar” virou “Próximo (1)”). Por isso a macro procura por **texto/descrição**, aceita alternativas (`Avançar||Próximo`) e só usa ids legíveis.

## Opções avançadas (no app)
- **Postar o próximo no TikTok** / **Só postar o próximo na Shopee**: um vídeo só, na hora.
- **Postagem automática** + **Máximo por dia**: posta sozinho depois de cada sincronização (fora do lote).
- **Postar no TikTok também**: vale só para a postagem automática. O **Fazer tudo agora** sempre faz Shopee **e** TikTok.
- **Aprender Shopee/TikTok**: grava um caminho novo se a rede mudar as telas. **Ver passos** mostra a macro.

## Quando algo dá errado
- O app **para no passo** com problema, notifica (“Parei no passo N: não encontrei …”) e salva a tela em `Android/data/br.fabricaafiliados.celular/files/diagnostico/tela_*_falhou_*.txt`.
- O lote nunca para em silêncio: se não conseguir começar, avisa o motivo (“lote em espera”, “não consegui começar”, “o lote parou”).
- Registros para o PC: `adb logcat -s FabricaLote:I` mostra cada decisão do lote.
- Foto da árvore da tela pelo cabo: `adb shell am broadcast -a br.fabricaafiliados.celular.FOTO_TELA` (só Shopee/TikTok).
- Erros já vistos e as correções: [[31 - Erros, correções e limitações (log)]].

## ⚠️ Cuidados (importante)
- **Nunca** use “Forçar parada” no app (nem `adb shell am force-stop`): no Samsung isso **desliga a permissão de acessibilidade** e só você pode ligar de novo.
- **Nunca** rode `adb shell uiautomator dump` enquanto o app posta: ele interrompe a acessibilidade e cancela a postagem (“Postagem cancelada por você”). Para ver a tela use `adb exec-out screencap -p` ou o FOTO_TELA.
- O app só age dentro da **Shopee/TikTok**, só salva **rascunho** (nunca publica) e nunca grava senhas.
- Fora de casa: use o **Tailscale** (Central → App Fábrica Celular → **Conexão**). Ver [[33 - Conexão do celular (mesma rede ou Tailscale)]]. Pelo cabo também dá: `adb reverse tcp:8765 tcp:8765`.
