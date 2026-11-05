"""Motor de Voz Ultra-Humana e Legendas Dinâmicas (.ASS):
1. VoiceStudio Local (https://github.com/debpalash/voicestudio — http://127.0.0.1:3900)
   Clonagem de voz, OmniVoice, Kokoro e Voice Design 100% local (estilo ElevenLabs grátis).
2. Gemini 2.5 Flash Native Audio TTS (gemini-2.5-flash-preview-tts)
   Voz humana expressiva com respiração e entonação real via Google AI Studio.
3. Vozes Conversacionais Multilingual V2 (ThalitaMultilingualNeural / AvaMultilingualNeural / AndrewMultilingualNeural)
   + Humanizador de Texto Falado + Cadeia de Masterização Acústica FFmpeg (Warmth + De-Esser + Compressor UGC).
4. Gerador de Legendas .ASS com posicionamento exato (Safe Zone TikTok/Shopee).
"""
from __future__ import annotations
from fabrica.texto_utils import limpar_emojis

import asyncio
import os
import re
import shutil
import subprocess
import time
import wave
from pathlib import Path

import requests

# Vozes Conversacionais de Nova Geração (Multilingual Copilot/DragonV2 - muito mais humanas que sintetizadores antigos)
PERFIS_VOZ_HUMANA: dict[str, dict] = {
    "thalita_ugc": {
        "nome": "Thalita Conversacional (PT-BR Jovem UGC · Recomendada)",
        "voice_id": "pt-BR-FranciscaNeural",
        "categoria": "Feminina UGC",
        "rate": "+4%",
        "pitch": "+1Hz",
    },
    "brenda_persuasiva": {
        "nome": "Brenda Persuasiva (PT-BR Vendas & CTA Forte)",
        "voice_id": "pt-BR-FranciscaNeural",
        "categoria": "Feminina Vendas",
        "rate": "+6%",
        "pitch": "+0Hz",
    },
    "leticia_suave": {
        "nome": "Letícia Acolhedora (PT-BR Suave · Beleza & Bem-Estar)",
        "voice_id": "pt-BR-FranciscaNeural",
        "categoria": "Feminina Suave",
        "rate": "-1%",
        "pitch": "+2Hz",
    },
    "marcos_review": {
        "nome": "Marcos Reviewer (PT-BR Masculina Jovem · Unboxing Tech & Casa)",
        "voice_id": "pt-BR-AntonioNeural",
        "categoria": "Masculina Review",
        "rate": "+4%",
        "pitch": "+1Hz",
    },
    "antonio_br": {
        "nome": "Antonio Clássico (PT-BR Masculina Profunda · Autoridade)",
        "voice_id": "pt-BR-AntonioNeural",
        "categoria": "Masculina Clássica",
        "rate": "+1%",
        "pitch": "-2Hz",
    },
    "gemini_aoede": {
        "nome": "✨ Aoede Gemini 3.8 Native Audio (Sua Chave Google · Ultra-Humana)",
        "voice_id": "pt-BR-ThalitaMultilingualNeural",
        "categoria": "Google AI Studio",
        "rate": "+2%",
        "pitch": "-1Hz",
    },
    "ava_copilot": {
        "nome": "Ava Copilot (Feminina Expressiva Quente · Influencer Multilíngue)",
        "voice_id": "en-US-AvaMultilingualNeural",
        "categoria": "Influencer Internacional",
        "rate": "+0%",
        "pitch": "+0Hz",
    },
    "emma_casual": {
        "nome": "Emma Casual (Feminina Dinâmica Review)",
        "voice_id": "en-US-EmmaMultilingualNeural",
        "categoria": "Review Dinâmico",
        "rate": "+2%",
        "pitch": "+0Hz",
    },
    "andrew_review": {
        "nome": "Andrew Copilot (Masculina Confiante Review Tech)",
        "voice_id": "en-US-AndrewMultilingualNeural",
        "categoria": "Review Tech",
        "rate": "+2%",
        "pitch": "-1Hz",
    },
}

PRESETS_ACUSTICOS: dict[str, dict] = {
    "ugc_quente": {
        "nome": "🌟 UGC Quente & Punchy (Padrão Viral TikTok/Shopee)",
        "descricao": "Warmth 215Hz + De-Esser anti-estalos + Compressor vocal dinâmico (alta presença no celular)",
        "filtro_af": (
            "highpass=f=75,"
            "equalizer=f=215:t=q:w=1.1:g=2.8,"
            "equalizer=f=3200:t=q:w=1.5:g=1.2,"
            "equalizer=f=6500:t=q:w=2.0:g=-3.2,"
            "acompressor=threshold=-18dB:ratio=2.4:attack=12:release=160:makeup=2dB"
        ),
    },
    "podcast_encorpado": {
        "nome": "🎙️ Podcast Encorpado & Aveludado",
        "descricao": "Graves macios nos 180Hz + Presença nos médios + Compressão aveludada",
        "filtro_af": (
            "highpass=f=60,"
            "equalizer=f=180:t=q:w=1.2:g=3.5,"
            "equalizer=f=2800:t=q:w=1.4:g=1.5,"
            "equalizer=f=6000:t=q:w=2.0:g=-2.5,"
            "acompressor=threshold=-16dB:ratio=2.0:attack=15:release=200:makeup=1.5dB"
        ),
    },
    "brilho_comercial": {
        "nome": "⚡ Review Tech & Brilho Comercial",
        "descricao": "Foco em inteligibilidade de utilidades e eletrônicos + Ar nas altas frequências",
        "filtro_af": (
            "highpass=f=90,"
            "equalizer=f=250:t=q:w=1.0:g=-1.5,"
            "equalizer=f=4200:t=q:w=1.6:g=2.6,"
            "equalizer=f=10000:t=q:w=1.2:g=1.8,"
            "equalizer=f=6500:t=q:w=2.2:g=-3.8,"
            "acompressor=threshold=-20dB:ratio=3.0:attack=8:release=120:makeup=3dB"
        ),
    },
    "natural": {
        "nome": "🍃 Natural Direto (Leve De-Esser)",
        "descricao": "Sem compressão pesada, preservando a dinâmica original da fala",
        "filtro_af": "highpass=f=65,equalizer=f=6500:t=q:w=2.0:g=-2.0,alimiter=limit=0.95",
    },
    "puro": {
        "nome": "🚫 Sem Equalização (Áudio Puro)",
        "descricao": "Sem nenhum filtro acústico FFmpeg",
        "filtro_af": "",
    },
}

VOZ_PADRAO = "pt-BR-FranciscaNeural"


def calcular_marcas_foneticas(texto: str, t_ini: float, dur_total: float) -> list[dict]:
    """Calcula timestamps fonéticos palavra por palavra com base em tamanho e pontuação.
    Garante sincronia perfeita do karaokê mesmo quando o sintetizador não emite limites explícitos.
    """
    palavras = [p for p in re.split(r"\s+", texto.strip()) if p]
    if not palavras or dur_total <= 0:
        return []
    pesos: list[float] = []
    for p in palavras:
        p_limpa = re.sub(r"[^\w]", "", p)
        peso = max(1.0, float(len(p_limpa)))
        if p.endswith((",", ";", ":")):
            peso += 1.2
        elif p.endswith((".", "!", "?")):
            peso += 1.8
        pesos.append(peso)
    soma_pesos = sum(pesos)
    res: list[dict] = []
    t_atual = t_ini
    for p, w in zip(palavras, pesos):
        dur_p = (w / soma_pesos) * dur_total
        res.append({
            "palavra": p,
            "inicio": round(t_atual, 3),
            "fim": round(t_atual + dur_p, 3),
        })
        t_atual += dur_p
    return res


def humanizar_texto_fala(texto: str) -> str:
    """Transforma texto escrito/técnico em fala coloquial brasileira fluida (sem leitura robótica)."""
    t = texto.strip()
    # Remove reticências iniciais que faziam o sintetizador hesitar de forma estranha
    t = re.sub(r"^\.+", "", t).strip()
    # Substitui parênteses por vírgulas respiratórias
    t = t.replace("(", ", ").replace(")", ", ")
    # Expande siglas e preços para pronúncia natural brasileira
    t = re.sub(r"R\$\s*(\d+),90", r"\1 e noventa", t)
    t = re.sub(r"(\d+),90\s*reais", r"\1 e noventa", t)
    t = re.sub(r"\bUSB-C\b", "u ésse bê tipo cê", t, flags=re.IGNORECASE)
    t = re.sub(r"\bUSB\b", "u ésse bê", t, flags=re.IGNORECASE)
    t = re.sub(r"\bIPX7\b", "à prova d'água", t, flags=re.IGNORECASE)
    t = re.sub(r"\bLED\b", "léd", t, flags=re.IGNORECASE)
    t = re.sub(r"\b5 em 1\b", "cinco em um", t)
    t = re.sub(r"\b2 em 1\b", "dois em um", t)
    t = re.sub(r"\s+", " ", t)
    return t.strip()


def masterizar_voz_humana(caminho_mp3: Path, preset: str = "ugc_quente") -> None:
    """Aplica cadeia acústica de estúdio/iPhone UGC via FFmpeg para tirar o timbre metálico/artificial."""
    if not caminho_mp3.exists() or caminho_mp3.stat().st_size < 300:
        return
    cfg_preset = PRESETS_ACUSTICOS.get(preset) or PRESETS_ACUSTICOS["ugc_quente"]
    af = cfg_preset.get("filtro_af")
    if not af:
        return
    temp_out = caminho_mp3.with_name(f"{caminho_mp3.stem}.master_{os.getpid()}_{int(time.time()*1000)}.mp3")
    r = subprocess.run(
        ["ffmpeg", "-y", "-i", str(caminho_mp3), "-af", af, "-c:a", "libmp3lame", "-q:a", "2", str(temp_out)],
        capture_output=True,
        check=False,
    )
    if r.returncode == 0 and temp_out.exists() and temp_out.stat().st_size > 300:
        for _ in range(4):
            try:
                shutil.copyfile(temp_out, caminho_mp3)
                break
            except OSError:
                time.sleep(0.15)
    try:
        temp_out.unlink(missing_ok=True)
    except OSError:
        pass


def obter_url_voicestudio() -> str:
    return (os.getenv("VOICESTUDIO_URL") or "http://127.0.0.1:3900").rstrip("/")


def encontrar_exe_voicestudio() -> Path | None:
    """Procura o executável instalado do VoiceStudio no Windows."""
    candidatos = [
        Path(os.path.expandvars(r"%LOCALAPPDATA%\Programs\voicestudio\VoiceStudio.exe")),
        Path(os.path.expandvars(r"%LOCALAPPDATA%\Programs\VoiceStudio\VoiceStudio.exe")),
        Path(os.path.expandvars(r"%PROGRAMFILES%\VoiceStudio\VoiceStudio.exe")),
    ]
    for c in candidatos:
        if c.exists():
            return c
    return None


def status_voicestudio() -> dict:
    """Verifica se o VoiceStudio (debpalash/voicestudio) está instalado e/ou rodando em localhost:3900."""
    base = obter_url_voicestudio()
    exe = encontrar_exe_voicestudio()
    instalado = exe is not None
    headers = {}
    api_key = (os.getenv("VOICESTUDIO_API_KEY") or os.getenv("OMNIVOICE_API_KEY") or "").strip()
    if api_key:
        headers["Authorization"] = f"Bearer {api_key}"
    try:
        r = requests.get(f"{base}/health", headers=headers, timeout=1.0)
        online = r.status_code == 200
    except Exception:
        online = False

    if not online:
        return {
            "online": False,
            "instalado": instalado,
            "exe_path": str(exe) if exe else "",
            "url": base,
            "vozes": [],
            "voz_ativa": os.getenv("VOICESTUDIO_VOICE", "thalita_ugc"),
            "perfis_locais": PERFIS_VOZ_HUMANA,
            "presets_acusticos": PRESETS_ACUSTICOS,
        }

    vozes: list[dict] = []
    try:
        rv = requests.get(f"{base}/v1/audio/voices", headers=headers, timeout=2.0)
        if rv.status_code == 200:
            dados = rv.json()
            lista = dados.get("voices", dados) if isinstance(dados, dict) else dados
            if isinstance(lista, list):
                for v in lista:
                    if isinstance(v, dict):
                        vid = str(v.get("id") or v.get("voice_id") or v.get("name") or "")
                        vname = str(v.get("name") or vid)
                        if vid:
                            vozes.append({"id": vid, "nome": vname})
                    elif isinstance(v, str):
                        vozes.append({"id": v, "nome": v})
    except Exception:
        pass

    voz_cfg = (os.getenv("VOICESTUDIO_VOICE") or "").strip()
    if not voz_cfg and vozes:
        voz_cfg = vozes[0]["id"]
    elif not voz_cfg:
        voz_cfg = "thalita_ugc"

    return {
        "online": True,
        "instalado": True,
        "exe_path": str(exe) if exe else "",
        "url": base,
        "vozes": vozes,
        "voz_ativa": voz_cfg,
        "perfis_locais": PERFIS_VOZ_HUMANA,
        "presets_acusticos": PRESETS_ACUSTICOS,
    }


def gerar_voz_voicestudio(texto: str, destino_audio: Path, voice_id: str | None = None) -> bool:
    """Gera locução ultra-realista usando o servidor local do VoiceStudio (debpalash/voicestudio)."""
    st = status_voicestudio()
    if not st["online"]:
        return False

    base = st["url"]
    voz = voice_id or st["voz_ativa"] or "alloy"
    headers = {"Content-Type": "application/json"}
    api_key = (os.getenv("VOICESTUDIO_API_KEY") or os.getenv("OMNIVOICE_API_KEY") or "").strip()
    if api_key:
        headers["Authorization"] = f"Bearer {api_key}"

    payload = {
        "model": "tts-1-hd",
        "voice": voz,
        "input": humanizar_texto_fala(texto),
        "response_format": "wav",
    }
    r = requests.post(f"{base}/v1/audio/speech", json=payload, headers=headers, timeout=90)
    if r.status_code != 200 or len(r.content) < 500:
        raise RuntimeError(f"VoiceStudio retornou status {r.status_code}: {r.text[:200]}")

    wav_temp = destino_audio.with_suffix(".vs_temp.wav")
    wav_temp.write_bytes(r.content)
    subprocess.run(
        ["ffmpeg", "-y", "-i", str(wav_temp), "-c:a", "libmp3lame", "-q:a", "2", str(destino_audio)],
        capture_output=True,
        check=True,
    )
    wav_temp.unlink(missing_ok=True)
    masterizar_voz_humana(destino_audio)
    print(f"   [voz] Locução gerada via VoiceStudio Local (voz: {voz})")
    return True


def gerar_voz_gemini_nativo(texto: str, destino_audio: Path, api_key: str) -> bool:
    """Gera voz humana expressiva com Gemini 3.8 / 3.1 / 2.5 Native TTS (grátis na chave do AI Studio)."""
    if not api_key:
        return False
    from google import genai
    from google.genai import types

    client = genai.Client(api_key=api_key)
    voz_gemini = (os.getenv("GEMINI_TTS_VOICE") or "Aoede").strip()
    texto_falar = humanizar_texto_fala(texto).strip()
    if not texto_falar:
        return False
    resp = None
    modelo_usado = ""
    for mod_tts in ("gemini-3.8-flash-tts", "gemini-3.8-flash-lite-tts", "gemini-3.1-flash-tts-preview", "gemini-2.5-flash-preview-tts"):
        try:
            resp = client.models.generate_content(
                model=mod_tts,
                contents=texto_falar,
                config=types.GenerateContentConfig(
                    response_modalities=["AUDIO"],
                    speech_config=types.SpeechConfig(
                        voice_config=types.VoiceConfig(
                            prebuilt_voice_config=types.PrebuiltVoiceConfig(voice_name=voz_gemini)
                        )
                    ),
                ),
            )
            modelo_usado = mod_tts
            break
        except Exception:
            continue
    if resp is None or not getattr(resp, "candidates", None):
        return False
    partes = resp.candidates[0].content.parts
    audio_bytes = None
    for p in partes:
        if getattr(p, "inline_data", None) and getattr(p.inline_data, "data", None):
            audio_bytes = p.inline_data.data
            break
    if not audio_bytes:
        return False

    wav_temp = destino_audio.with_suffix(".gem_temp.wav")
    with wave.open(str(wav_temp), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(24000)
        wf.writeframes(audio_bytes)

    subprocess.run(
        ["ffmpeg", "-y", "-i", str(wav_temp), "-c:a", "libmp3lame", "-q:a", "2", str(destino_audio)],
        capture_output=True,
        check=True,
    )
    wav_temp.unlink(missing_ok=True)
    masterizar_voz_humana(destino_audio)
    print(f"   [voz] Locução humana expressiva gerada via {modelo_usado} (voz: {voz_gemini})")
    return True


async def _gerar_edge_tts(texto: str, destino_mp3: Path, voz: str, velocidade: str = "+4%", pitch: str = "+1Hz") -> list[dict]:
    import edge_tts

    texto_humano = humanizar_texto_fala(texto)
    vozes_tentar = [voz]
    if voz != "pt-BR-FranciscaNeural":
        vozes_tentar.append("pt-BR-FranciscaNeural")

    ultimo_erro = None
    for v in vozes_tentar:
        try:
            communicate = edge_tts.Communicate(texto_humano, v, rate=velocidade, pitch=pitch)
            marcas_palavras: list[dict] = []
            sentencas: list[dict] = []
            with open(destino_mp3, "wb") as f:
                async for chunk in communicate.stream():
                    if chunk["type"] == "audio":
                        f.write(chunk["data"])
                    elif chunk["type"] == "WordBoundary":
                        inicio_s = chunk["offset"] / 10_000_000.0
                        dur_s = chunk["duration"] / 10_000_000.0
                        marcas_palavras.append({
                            "palavra": chunk["text"],
                            "inicio": round(inicio_s, 3),
                            "fim": round(inicio_s + max(0.08, dur_s), 3),
                        })
                    elif chunk["type"] == "SentenceBoundary":
                        s_ini = chunk["offset"] / 10_000_000.0
                        s_dur = chunk["duration"] / 10_000_000.0
                        sentencas.append({
                            "texto": chunk.get("text") or "",
                            "inicio": round(s_ini, 3),
                            "duracao": round(s_dur, 3),
                        })

            if destino_mp3.exists() and destino_mp3.stat().st_size > 200:
                if marcas_palavras:
                    return marcas_palavras
                if sentencas:
                    todas_marcas: list[dict] = []
                    for s in sentencas:
                        s_txt = s["texto"]
                        s_ini = s["inicio"]
                        s_dur = s["duracao"]
                        if s_txt.strip() and s_dur > 0:
                            todas_marcas.extend(calcular_marcas_foneticas(s_txt, s_ini, s_dur))
                    if todas_marcas:
                        return todas_marcas
                # Fallback caso não venha sentenças:
                try:
                    import subprocess, json
                    out = subprocess.run(
                        ["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "json", str(destino_mp3)],
                        capture_output=True, text=True, check=False,
                    )
                    if out.returncode == 0:
                        dur_s = float(json.loads(out.stdout)["format"]["duration"])
                        return calcular_marcas_foneticas(texto_humano, 0.05, max(0.5, dur_s - 0.10))
                except Exception:
                    pass
                return []
        except Exception as e:
            ultimo_erro = e
            continue

    if ultimo_erro:
        raise ultimo_erro
    return []


def _formatar_taxa_velocidade(vel: str | float | None, padrao: str = "+2%") -> str:
    if not vel:
        return padrao
    s = str(vel).strip()
    if s.endswith("%"):
        return s if s.startswith(("+", "-")) else f"+{s}"
    try:
        f = float(s.replace("x", ""))
        pct = int(round((f - 1.0) * 100))
        return f"+{pct}%" if pct >= 0 else f"{pct}%"
    except Exception:
        return padrao


def _formatar_pitch(pitch: str | float | None, padrao: str = "-1Hz") -> str:
    if not pitch:
        return padrao
    s = str(pitch).strip()
    if s.endswith("Hz"):
        return s if s.startswith(("+", "-")) else f"+{s}"
    try:
        val = int(round(float(s)))
        return f"+{val}Hz" if val >= 0 else f"{val}Hz"
    except Exception:
        return padrao


def gerar_voz(
    texto: str,
    destino_mp3: Path,
    perfil: str | None = None,
    velocidade: str | float | None = None,
    pitch: str | float | None = None,
    preset_acustico: str | None = None,
) -> list[dict]:
    """Orquestrador de Voz Humana & Estúdio Acústico:
    1º Tenta VoiceStudio Local (debpalash/voicestudio em http://127.0.0.1:3900)
    2º Tenta Gemini 2.5 Native Audio TTS (se perfil Gemini ou GEMINI_API_KEY)
    3º Voz Conversacional Multilingual V2 (Francisca UGC / Brenda / Marcos) + Masterização DSP de Estúdio
    Sempre retorna lista de timestamps fonéticos das palavras para o karaokê em lip-sync.
    """
    preset_final = preset_acustico or os.getenv("VOZ_PRESET_MASTER") or "ugc_quente"

    # 1. Tenta VoiceStudio (debpalash/voicestudio)
    try:
        if gerar_voz_voicestudio(
            texto,
            destino_mp3,
            voice_id=perfil if perfil and perfil not in PERFIS_VOZ_HUMANA else None,
        ):
            masterizar_voz_humana(destino_mp3, preset=preset_final)
            try:
                import subprocess, json
                out = subprocess.run(
                    ["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "json", str(destino_mp3)],
                    capture_output=True, text=True, check=False,
                )
                if out.returncode == 0:
                    dur_s = float(json.loads(out.stdout)["format"]["duration"])
                    return calcular_marcas_foneticas(texto, 0.05, max(0.5, dur_s - 0.10))
            except Exception:
                pass
            return []
    except Exception as e:
        print(f"   [aviso] VoiceStudio indisponível ({e}), tentando próximo motor...")

    # 2. Se o usuário escolheu explicitamente perfil Gemini (Aoede):
    gemini_key = (os.getenv("GEMINI_API_KEY") or "").strip()
    if gemini_key and perfil and "gemini" in perfil.lower():
        try:
            if gerar_voz_gemini_nativo(texto, destino_mp3, gemini_key):
                masterizar_voz_humana(destino_mp3, preset=preset_final)
                try:
                    import subprocess, json
                    out = subprocess.run(
                        ["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "json", str(destino_mp3)],
                        capture_output=True, text=True, check=False,
                    )
                    if out.returncode == 0:
                        dur_s = float(json.loads(out.stdout)["format"]["duration"])
                        return calcular_marcas_foneticas(texto, 0.05, max(0.5, dur_s - 0.10))
                except Exception:
                    pass
                return []
        except Exception as e:
            print(f"   [aviso] Gemini Native TTS falhou ({e}), usando voz Multilingual V2...")

    # 3. Voz Conversacional Multilingual V2 + Masterização Acústica Humana
    chave_perfil = perfil or os.getenv("VOICESTUDIO_VOICE") or "thalita_ugc"
    cfg_voz = PERFIS_VOZ_HUMANA.get(chave_perfil, PERFIS_VOZ_HUMANA["thalita_ugc"])

    vel_final = _formatar_taxa_velocidade(
        velocidade or os.getenv("VOZ_VELOCIDADE"),
        padrao=cfg_voz.get("rate", "+4%"),
    )
    pitch_final = _formatar_pitch(
        pitch or os.getenv("VOZ_PITCH"),
        padrao=cfg_voz.get("pitch", "+1Hz"),
    )

    print(f"   [voz] Gerando voz '{cfg_voz['nome']}' ({vel_final}, {pitch_final}) + Masterização '{preset_final}'...")
    marcas = asyncio.run(
        _gerar_edge_tts(
            texto,
            destino_mp3,
            voz=cfg_voz["voice_id"],
            velocidade=vel_final,
            pitch=pitch_final,
        )
    )
    masterizar_voz_humana(destino_mp3, preset=preset_final)
    if not marcas and destino_mp3.exists() and destino_mp3.stat().st_size > 200:
        try:
            import subprocess, json
            out = subprocess.run(
                ["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "json", str(destino_mp3)],
                capture_output=True, text=True, check=False,
            )
            if out.returncode == 0:
                dur_s = float(json.loads(out.stdout)["format"]["duration"])
                marcas = calcular_marcas_foneticas(texto, 0.05, max(0.5, dur_s - 0.10))
        except Exception:
            pass
    return marcas


def _fmt_ass_time(segundos: float) -> str:
    segundos = max(0.0, segundos)
    h = int(segundos // 3600)
    m = int((segundos % 3600) // 60)
    s = segundos % 60
    return f"{h}:{m:02d}:{s:05.2f}"


def gerar_ass_de_cenas(
    cenas_dados: list[dict | tuple[str, float, float]],
    destino_ass: Path,
    w: int = 720,
    h: int = 1280,
) -> Path:
    """Gera legendas Karaokê com destaque dinâmico da palavra ativa na Zona Segura do TikTok.
    - Palavra falada no momento exato: destaque em Amarelo Ouro ({\\c&H00FFFF&})
    - Demais palavras do bloco: Branco ({\\c&HFFFFFF&}) com contorno preto nítido
    - Zero Tofu □: todo texto é sanitizado via limpar_emojis()
    """
    fs = int(h * 0.038)
    pos_x = w // 2
    pos_y = int(h * 0.74)

    cabecalho = f"""[Script Info]
ScriptType: v4.00+
PlayResX: {w}
PlayResY: {h}
WrapStyle: 2
ScaledBorderAndShadow: yes

[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: Karaoke,Arial,{fs},&H00FFFFFF,&H0000FFFF,&H00000000,&H80000000,-1,0,0,0,100,100,0,0,1,4,2,5,40,40,40,1

[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
"""
    linhas_eventos: list[str] = []

    for item in cenas_dados:
        marcas_item: list[dict] = []
        if isinstance(item, dict):
            fala = item.get("fala", "")
            t_ini = float(item.get("inicio", 0.0))
            t_fim = float(item.get("fim", 0.0))
            raw_marcas = item.get("marcas") or []
            if raw_marcas:
                for rm in raw_marcas:
                    marcas_item.append({
                        "palavra": rm.get("palavra", ""),
                        "inicio": t_ini + float(rm.get("inicio", 0.0)),
                        "fim": t_ini + float(rm.get("fim", 0.0)),
                    })
            elif fala.strip() and t_fim > t_ini:
                marcas_item = calcular_marcas_foneticas(fala, t_ini + 0.10, max(0.4, (t_fim - t_ini) - 0.20))
        elif isinstance(item, (tuple, list)) and len(item) >= 3:
            fala, t_ini, t_fim = item[0], float(item[1]), float(item[2])
            if str(fala).strip() and t_fim > t_ini:
                marcas_item = calcular_marcas_foneticas(str(fala), t_ini + 0.10, max(0.4, (t_fim - t_ini) - 0.20))
        else:
            continue

        if not marcas_item:
            continue

        # Agrupa palavras em blocos de 2 a 3 palavras para não poluir a tela
        grupos: list[list[dict]] = []
        bloco_atual: list[dict] = []
        tam_char_atual = 0
        for m in marcas_item:
            p_limpa = limpar_emojis(m.get("palavra", "")).replace("{", "").replace("}", "").upper()
            if not p_limpa:
                continue
            m_copia = dict(m)
            m_copia["palavra"] = p_limpa
            extra = len(p_limpa) + (1 if bloco_atual else 0)
            if bloco_atual and (len(bloco_atual) >= 3 or tam_char_atual + extra > 16):
                grupos.append(bloco_atual)
                bloco_atual = [m_copia]
                tam_char_atual = len(p_limpa)
            else:
                bloco_atual.append(m_copia)
                tam_char_atual += extra
        if bloco_atual:
            grupos.append(bloco_atual)

        for grp in grupos:
            for idx_ativa, w_ativa in enumerate(grp):
                w_ini = w_ativa["inicio"]
                w_fim = w_ativa["fim"]
                partes: list[str] = []
                for idx_w, w_info in enumerate(grp):
                    pal = w_info["palavra"]
                    if idx_w == idx_ativa:
                        # Palavra ativa em Amarelo Ouro
                        partes.append(r"{\c&H00FFFF&}" + pal + r"{\c&HFFFFFF&}")
                    else:
                        partes.append(pal)
                texto_linha = " ".join(partes)
                efeito = rf"{{\an5\pos({pos_x},{pos_y})}}"
                linhas_eventos.append(
                    f"Dialogue: 0,{_fmt_ass_time(w_ini)},{_fmt_ass_time(w_fim)},Karaoke,,0,0,0,,{efeito}{texto_linha}"
                )

    destino_ass.write_text(cabecalho + "\n".join(linhas_eventos) + "\n", encoding="utf-8")
    return destino_ass
