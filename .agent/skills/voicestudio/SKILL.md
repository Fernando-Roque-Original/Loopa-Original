---
name: voicestudio
description: Generate local speech with saved or designed voices, transcribe audio, and automate dubbing or narration workflows through VoiceStudio's REST API (http://localhost:3900) or MCP server.
---

# VoiceStudio (debpalash/VoiceStudio) Skill

Use the user's running [VoiceStudio](https://github.com/debpalash/VoiceStudio) backend (`http://127.0.0.1:3900`).

## Endpoints Principais (REST API Local)
1. **Health Check:** `GET http://127.0.0.1:3900/health`
2. **Listar Vozes / Perfis Clonados:** `GET http://127.0.0.1:3900/v1/audio/voices`
3. **Gerar Fala (TTS / Voice Cloning):**
   `POST http://127.0.0.1:3900/v1/audio/speech`
   ```json
   {
     "model": "tts-1",
     "voice": "<profile_id_ou_alloy>",
     "input": "Texto em português para narrar com voz ultra-realista.",
     "response_format": "wav"
   }
   ```
4. **Transcrever Áudio (Whisper Local):**
   `POST http://127.0.0.1:3900/v1/audio/transcriptions` (`multipart/form-data` com `file`, `model=whisper-1`, `response_format=verbose_json`)
5. **Servidor MCP:** `http://127.0.0.1:3900/mcp/` (ferramentas `generate_speech`, `clone_voice`, `design_voice`, `list_voices`).
