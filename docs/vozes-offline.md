# Vozes offline — procedência e validação

Implementação adaptada dos padrões de ConfigVoz, Narrador, ClimaCena,
MotorVideo, TrilhaInstrumental e preparar_kokoro do projeto irmão TikTok,
com fontes, dependências, pacotes e dados próprios. Não há imports, symlinks,
serviços nem referência de build ao outro aplicativo.

- Runtime: [sherpa-onnx 1.12.15](https://github.com/k2-fsa/sherpa-onnx/tree/v1.12.15), Apache-2.0.
- Modelo: [Kokoro-82M](https://huggingface.co/hexgrad/Kokoro-82M), pesos Apache-2.0;
  conversão [kokoro-multi-lang-v1_0](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models).
- Pronúncia e dados: [eSpeak NG](https://github.com/espeak-ng/espeak-ng), GPL-3.0-or-later.
- Runtime ONNX: [ONNX Runtime](https://github.com/microsoft/onnxruntime), MIT.

Os textos integrais estão empacotados em `app/src/main/assets/licencas/`.
A licença do pacote Kokoro também é extraída nos assets pelo script.
As licenças do modelo não substituem as do runtime ou dos dados de pronúncia.

**Atualização de `02/12/2026`:**
- **Proteção contra OOM (`Narrador.ehDispositivoMemoriaRestrita`):** aparelhos com RAM total `<= 3,1 GB` (como Galaxy A20) ou que lancem `OutOfMemoryError` alternam automaticamente para o TTS PT-BR offline nativo do Android (`TextToSpeech.synthesizeToFile`).
- **Auditoria de voz Gemini (`GroqWhisper`):** quando um clipe Gemini traz voz própria, o áudio é transcrito via `whisper-large-v3-turbo`; em caso de reprovação ou indisponibilidade da auditoria, o app aplica automaticamente a voz offline (Kokoro/Android) sem gerar outro vídeo. Veja [`STACK.md`](../STACK.md).

## Ensaios

JVM: VozNarracaoTest cobre identificadores, alternância, modo emocional,
limites, pontuação, clima explícito, JSON antigo/novo, preservação exata do
roteiro e CTA, agrupamento musical e filtro de ducking/limitador.

Android: KokoroDeviceTest gera Dora e Alex na mesma sessão real com callback
JNI, verifica RIFF/WAVE, taxa de 24 kHz, duração, energia e áudios distintos.
Arquivos de evidência: `files/homologacao-kokoro/` na área privada do app.
Use sempre `adb devices -l` e o serial explícito do Redmi Note 8 da Shopee:

```bash
adb -s 1242de28 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s 1242de28 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s 1242de28 shell am instrument -w -e class br.fabricaafiliados.autonomo.KokoroDeviceTest br.fabricaafiliados.autonomo.test/androidx.test.runner.AndroidJUnitRunner
```

A suíte de instrumentação completa inclui testes de automação e postagem;
para validar voz e render, execute somente as classes locais selecionadas.

## Resultado em 23/11/2026

- Redmi Note 8 (`1242de28`), Android API 33, aplicativo da Shopee atualizado
  com `adb install -r`, preservando seus dados.
- 191 testes JVM aprovados, sem falhas nem testes ignorados.
- Cinco testes Android aprovados em execução sem rede padrão disponível
  (`Active default network: none`): síntese real Dora/Alex, montagem completa
  com a dupla e três regressões de render (uma foto, três fotos, fala longa).
- Dora e Alex: WAVs RIFF de 24 kHz com fala não silenciosa e resultados distintos,
  sintetizados sequencialmente na mesma sessão de Kokoro.
- MP4 da montagem com dupla: H.264 1080×1920, 10,1 s, AAC 48 kHz; pico medido
  após decodificar o AAC: -4,2 dBFS. Duas cenas `processo` compartilham o mesmo
  bloco instrumental, seguidas de um bloco `conclusao`.
- Conferidos no APK os assets ONNX/BIN sem compressão, somente as ABIs
  `arm64-v8a`/`x86_64` e os três textos de licença. APK de depuração: 478 MiB.
- Conexões do aparelho restauradas após os testes. Nenhuma publicação foi
  acionada pelos ensaios. Os vídeos usados nos testes são sintéticos.

Logs, WAVs e MP4 de evidência ficam em `saida/homologacao-kokoro/`, ignorada pelo Git.
