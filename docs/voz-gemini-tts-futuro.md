# Possível implementação futura — Voz expressiva com Gemini TTS (estilo NotebookLM)

Registro de ideia para avaliação futura. Não está implementado no código atual; o app segue usando as vozes offline Kokoro (Dora e Alex) e TTS do Android.

## Motivação

As vozes e a entonação emocional do **NotebookLM** têm naturalidade superior às vozes offline locais. O aplicativo NotebookLM em si não oferece API para narrar um roteiro curto exato (ele reescreve o conteúdo em formato de resumo/podcast), mas a mesma tecnologia de síntese expressiva é exposta pela **Gemini API (modelos Flash TTS)** no Google AI Studio.

## Como funciona na Gemini API

- **Modelos:** família *Gemini Flash TTS* / *Flash-Lite TTS* com resposta nativa em modalidade `AUDIO` (vozes prontas como *Kore*, *Puck*, *Aoede*, *Fenrir*, etc.).
- **Controle de emoção em PT-BR:** o estilo, o ritmo, as pausas e a emoção são descritos em linguagem natural no prompt, aproveitando diretamente o campo `direcaoVoz` já produzido em `ConteudoUgc.kt`.
- **1 chamada por vídeo:** como os roteiros têm 20 a 45 palavras (~10 a 15 segundos), enviar o roteiro inteiro em uma única requisição maximiza a cota diária e preserva a continuidade natural da fala.

## Limites gratuitos e custos

- **Free Tier (Google AI Studio):** gratuito e sem necessidade de cartão de crédito, porém com cotas rígidas para áudio/TTS — tipicamente em torno de **3 requisições por minuto (RPM)** e **~10 requisições por dia (RPD)** por projeto/chave (sujeito a variação por modelo e conta no painel do AI Studio).
- **Tier pago (se um dia precisar escalar):** cobrado por tokens de entrada (texto) e saída (áudio), resultando em frações de centavo por vídeo curto de ~12 segundos.
- **Privacidade no Free Tier:** solicitações gratuitas no Google AI Studio podem ser usadas pelo Google para melhoria de produtos; enviar apenas o texto do roteiro do anúncio, sem dados sensíveis.

## Arquitetura sugerida caso seja implementado

1. **`ConfigVoz.kt` / `VozActivity.kt`:** adicionar opção opcional de motor de voz **Gemini TTS (online, estilo NotebookLM)** com escolha de voz pré-definida e uso da chave Gemini já configurada em `Segredos.kt` (ou múltiplas chaves em rotação).
2. **`Narrador.kt`:** chamar o endpoint de geração de áudio do Gemini enviando `direcaoVoz` + texto do roteiro, salvar o PCM/WAV retornado em 24 kHz no mesmo formato esperado pelo `VideoRenderEngine.kt`.
3. **Fallback automático obrigatório:** se o aparelho estiver sem internet (`Conectividade.online(c) == false`), se a cota diária do Free Tier acabar (`HTTP 429` / `RESOURCE_EXHAUSTED`) ou se houver erro de rede, cair automaticamente para a voz offline **Kokoro (Dora/Alex)** sem interromper a produção da fila.
4. **Respeito ao RPM:** aplicar pausa mínima (~21 s) entre chamadas consecutivas quando o modo lote estiver produzindo vários vídeos seguidos.
