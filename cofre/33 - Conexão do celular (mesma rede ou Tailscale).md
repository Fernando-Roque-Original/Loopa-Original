# 33 · Conexão do celular: mesma rede ou Tailscale (de qualquer lugar)

> O app Fábrica Celular fala com a Central do PC. Antes isso só funcionava no **mesmo Wi‑Fi**. Agora dá para usar também o **Tailscale**: uma rede privada e criptografada só entre os **seus** aparelhos. Funciona no 4G, em outro Wi‑Fi, em qualquer lugar. Grátis para uso pessoal.
> Testado em 08/11/2026: PC `100.101.102.103` ↔ Galaxy S20 FE `100.101.102.104`, com o cabo desligado. A Central registrou o contato “pelo Tailscale”, o app baixou o vídeo novo (suporte de fone) e salvou os rascunhos na **Shopee** e no **TikTok** só pelo Tailscale.

## Escolha na Central
Central → etapa **4 · Publicar** → cartão **Shopee Vídeo** → **📱 App Fábrica Celular** → **🌐 Como o celular chega na Central**:

| Modo | O que faz | Quando usar |
|---|---|---|
| **Automático** (padrão) | Tenta o endereço em uso, depois a **rede de casa**, depois o **Tailscale** | Quase sempre: em casa usa o Wi‑Fi (mais rápido), na rua cai no Tailscale sozinho |
| **Só pela mesma rede** | Só o endereço da rede de casa (`192.168.x.x:8765`) | Se você não usa Tailscale |
| **Só pelo Tailscale** | Só o endereço do Tailscale (`100.x.y.z:8765`) | Para forçar/testar o Tailscale |

O quadro mostra os dois endereços, se o Tailscale do PC está ligado, os celulares no Tailscale (🟢 online) e **por onde o app falou por último** (mesma rede / Tailscale / cabo USB).

## Configurar o Tailscale (uma vez, 10 min)
1. Instale o **Tailscale** no PC e no celular e entre com a **mesma conta** nos dois.
2. Deixe o **PC ligado**, com a **Central** e o **Tailscale** abertos: é o PC que guarda os vídeos.
3. Na Central, escolha **Automático** (ou **Só pelo Tailscale**).
4. Em casa, toque em **Fazer tudo agora** uma vez: o app recebe os endereços na sincronização. Pronto: depois disso ele troca sozinho quando um endereço não responde.
   - Já está fora de casa e nunca sincronizou? App → Opções avançadas → **Digitar endereço da Central** → o endereço do Tailscale mostrado na Central (ex.: `100.101.102.103:8765`).

No app, o passo 1 mostra **“Conectado ao PC (Tailscale)”**, **(mesma rede)** ou **(cabo USB)**.

## Segurança
- O Tailscale **não** coloca a Central na internet aberta: só aparelhos logados na sua conta enxergam o PC.
- As rotas do celular (`/m/…`) continuam exigindo o **token do pareamento**; as rotas de comando da Central continuam aceitando **só o próprio PC** (`127.0.0.1`).
- **Não** use túnel público (ngrok, Cloudflare Tunnel, abrir porta no roteador): isso exporia a Central (HTTP simples) para qualquer pessoa.

## Por dentro
- Central: `fabrica/conexao_celular.py` lê `tailscale status --json` (cache de 60 s) e monta `{modo, rede, tailscale, ordem}`; vai na resposta de `/m/fila` (`conexao`) e em `/api/celular/app`. Preferência: `celularConexao` = `auto | rede | tailscale`.
- App: `Prefs.aplicarConexao` guarda os endereços; `CentralApi.bases()` define a ordem; `requisitarComTroca` tenta o próximo endereço só em **erro de rede** (não em erro da Central) e passa a usar o que respondeu.
- Não precisou mexer no Firewall do Windows: o tráfego do Tailscale já chega na porta 8765.
