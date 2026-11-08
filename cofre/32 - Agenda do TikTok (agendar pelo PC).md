# 32 · Agenda do TikTok: escolha dia e hora, a Fábrica agenda pelo PC

> Na Central você decide **quando** cada vídeo vai ao ar no TikTok. A Fábrica abre o **TikTok Studio** no Navegador da Fábrica e a extensão agenda sozinha: vídeo, legenda, **Conteúdo gerado por IA**, **Programar** com a sua data/hora e **Agendar**. Um vídeo depois do outro.

## Onde fica
Central → etapa **4 · Publicar** → **🗓️ Agenda do TikTok** (abra o quadro).

## Como usar
1. **Escolha as datas**
   - À mão: em cada vídeo, preencha **Dia e hora** (o TikTok anda de 5 em 5 minutos; a Central arredonda).
   - Automático: defina **Vídeos por dia** (ex.: 1 ou 2), os **Horários** (ex.: `12:00, 19:00`) e **A partir de** (opcional) → **⚡ Distribuir automático**. Só os vídeos **sem data** recebem data; horários que já passaram são pulados.
2. Deixe o **Navegador da Fábrica** aberto (`NAVEGADOR_FABRICA.bat`) com o **TikTok logado**.
3. Clique em **🗓️ Agendar no TikTok** e não mexa na aba do TikTok até terminar. A Central mostra cada vídeo como ⏳ enviando → ✅ agendado.

## Regras do TikTok
- Só dá para agendar de **15 min a 10 dias** à frente. Vídeos com data mais distante ficam **📅 planejado**: clique de novo em **Agendar no TikTok** nos próximos dias.
- Horário que já passou aparece como aviso: escolha nova data ou distribua de novo.
- Depois de agendado, a data só muda pelo próprio TikTok Studio → **Publicações**.
- Vídeo que já está em **rascunho no TikTok pelo celular** aparece marcado: agendar pelo PC cria outra publicação (apague o rascunho no app, se for agendar).

## Segurança
- A extensão confere tudo antes de clicar em **Agendar**: legenda colada, rótulo de IA ligado e a tela mostrando **exatamente** a data/hora escolhida. Se algo não bater, **não agenda** e marca ⚠️ erro com o motivo.
- Teste sem publicar: `POST /api/agenda/enviar {"simular": true}` preenche tudo e **para antes** de “Agendar” (testado em 08/11/2026: 9 de nov, 19:00 ✓).
- A janela “Permitir que o vídeo seja salvo para publicação agendada?” é um consentimento único da sua conta.

## Por dentro
- Dados: `saida/tiktok_agenda.json` (`config` + `itens` por vídeo). Código: `fabrica/agenda_tiktok.py`.
- Rotas: `GET /api/agenda`, `POST /api/agenda/config | definir | distribuir | enviar | erro | simulado`.
- A extensão (3.9, `content.js` → `agendar()`) usa o calendário (`aria-label` “segunda-feira, 9 de novembro de 2026”) e o relógio (`Hours 19`, `Minutes 00`).
- Ao terminar, `/api/tiktok/concluido {agendado: true, continuar: true}` marca o vídeo e já prepara o próximo; a extensão recarrega o upload sozinha.
