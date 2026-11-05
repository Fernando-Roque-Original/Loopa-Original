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

# Vozes Conversacionais de Nova Geração (Multilingual Copilot/DragonV2 - muito mais humanas que FranciscaNeural)
PERFIS_VOZ_HUMANA: dict[str, dict] = {
    "thalita_ugc": {
        "nome": "Thalita Conversacional (PT-BR Nativa Jovem · Recomendada)",
        "voice_id": "pt-BR-ThalitaMultilingualNeural",
        "rate": "+2%",
        "pitch": "-1Hz",
    },
    "gemini_aoede": {
        "nome": "✨ Aoede Gemini 3.8 Native Audio (Sua Chave Google · Ultra-Humana)",
        "voice_id": "pt-BR-ThalitaMultilingualNeural",
        "rate": "+2%",
        "pitch": "-1Hz",
    },
    "ava_copilot": {
        "nome": "Ava Copilot (Feminina Expressiva Quente · Estilo Influencer)",
        "voice_id": "en-US-AvaMultilingualNeural",
        "rate": "+0%",
        "pitch": "+0Hz",
    },
    "emma_casual": {
        "nome": "Emma Casual (Feminina Dinâmica Review)",
        "voice_id": "en-US-EmmaMultilingualNeural",
        "rate": "+2%",
        "pitch": "+0Hz",
    },
    "andrew_review": {
        "nome": "Andrew Copilot (Masculina Confiante Review Tech)",
        "voice_id": "en-US-AndrewMultilingualNeural",
        "rate": "+2%",
        "pitch": "-1Hz",
    },
    "antonio_br": {
        "nome": "Antonio (Masculina PT-BR Clássica)",
        "voice_id": "pt-BR-AntonioNeural",
        "rate": "+3%",
        "pitch": "-1Hz",
    },
}

VOZ_PADRAO = "pt-BR-ThalitaMultilingualNeural"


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


def masterizar_voz_humana(caminho_mp3: Path) -> None:
    """Aplica cadeia acústica de estúdio/iPhone UGC via FFmpeg para tirar o timbre metálico/artificial:
    - Aquecimento de graves médios (210Hz +2.5dB)
    - De-esser suave em 6.5kHz (-3dB)
    - Compressor vocal dinâmico + normalização
    """
    if not caminho_mp3.exists() or caminho_mp3.stat().st_size < 300:
        return
    temp_out = caminho_mp3.with_name(f"{caminho_mp3.stem}.master_{os.getpid()}.mp3")
    af = (
        "highpass=f=75,"
        "equalizer=f=215:t=q:w=1.1:g=2.8,"
        "equalizer=f=3200:t=q:w=1.5:g=1.2,"
        "equalizer=f=6500:t=q:w=2.0:g=-3.2,"
        "acompressor=threshold=-18dB:ratio=2.4:attack=12:release=160:makeup=2dB"
    )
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
    prompt_expressivo = (
        "Fale em português do Brasil de forma super natural, calorosa, autêntica e conversacional, "
        "como uma criadora de conteúdo real indicando um achadinho incrível para uma amiga no TikTok:\n"
        f"{humanizar_texto_fala(texto)}"
    )
    resp = None
    modelo_usado = ""
    for mod_tts in ("gemini-3.8-flash-tts", "gemini-3.8-flash-lite-tts", "gemini-3.1-flash-tts-preview", "gemini-2.5-flash-preview-tts"):
        try:
            resp = client.models.generate_content(
                model=mod_tts,
                contents=prompt_expressivo,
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


async def _gerar_edge_tts(texto: str, destino_mp3: Path, voz: str, velocidade: str = "+2%", pitch: str = "-1Hz") -> list[dict]:
    import edge_tts

    texto_humano = humanizar_texto_fala(texto)
    communicate = edge_tts.Communicate(texto_humano, voz, rate=velocidade, pitch=pitch)
    marcas: list[dict] = []
    with open(destino_mp3, "wb") as f:
        async for chunk in communicate.stream():
            if chunk["type"] == "audio":
                f.write(chunk["data"])
            elif chunk["type"] == "WordBoundary":
                inicio_s = chunk["offset"] / 10_000_000.0
                dur_s = chunk["duration"] / 10_000_000.0
                marcas.append({
                    "palavra": chunk["text"],
                    "inicio": inicio_s,
                    "fim": inicio_s + max(0.08, dur_s),
                })
    return marcas


def gerar_voz(texto: str, destino_mp3: Path, perfil: str | None = None) -> list[dict]:
    """Orquestrador de Voz Humana:
    1º Tenta VoiceStudio Local (debpalash/voicestudio em http://127.0.0.1:3900)
    2º Tenta Gemini 2.5 Native Audio TTS (se GEMINI_API_KEY estiver no .env)
    3º Usa Voz Conversacional Multilingual V2 (ThalitaMultilingualNeural / Ava Copilot) + Masterização Acústica FFmpeg
    """
    # 1. Tenta VoiceStudio (debpalash/voicestudio)
    try:
        if gerar_voz_voicestudio(texto, destino_mp3, voice_id=perfil if perfil and perfil not in PERFIS_VOZ_HUMANA else None):
            return []
    except Exception as e:
        print(f"   [aviso] VoiceStudio indisponível ({e}), tentando próximo motor...")

    # 2. Tenta Gemini 2.5 Native Audio TTS
    gemini_key = (os.getenv("GEMINI_API_KEY") or "").strip()
    if gemini_key and (not perfil or perfil.startswith("gemini")):
        try:
            if gerar_voz_gemini_nativo(texto, destino_mp3, gemini_key):
                return []
        except Exception as e:
            print(f"   [aviso] Gemini Native TTS falhou ({e}), usando voz Multilingual V2...")

    # 3. Voz Conversacional Multilingual V2 + Masterização Acústica Humana
    chave_perfil = perfil or os.getenv("VOICESTUDIO_VOICE") or "thalita_ugc"
    cfg_voz = PERFIS_VOZ_HUMANA.get(chave_perfil, PERFIS_VOZ_HUMANA["thalita_ugc"])
    print(f"   [voz] Gerando voz conversacional '{cfg_voz['nome']}' + Masterização Acústica UGC...")
    marcas = asyncio.run(
        _gerar_edge_tts(
            texto,
            destino_mp3,
            voz=cfg_voz["voice_id"],
            velocidade=cfg_voz["rate"],
            pitch=cfg_voz["pitch"],
        )
    )
    masterizar_voz_humana(destino_mp3)
    return marcas


def _fmt_ass_time(segundos: float) -> str:
    segundos = max(0.0, segundos)
    h = int(segundos // 3600)
    m = int((segundos % 3600) // 60)
    s = segundos % 60
    return f"{h}:{m:02d}:{s:05.2f}"


def _agrupar_palavras_curtas(palavras: list[str], max_chars: int = 16) -> list[str]:
    """Agrupa 1 a 3 palavras garantindo que nunca ultrapasse `max_chars` por linha (nunca corta na borda)."""
    blocos: list[str] = []
    atual: list[str] = []
    tam_atual = 0
    for p in palavras:
        extra = len(p) + (1 if atual else 0)
        if atual and (len(atual) >= 3 or tam_atual + extra > max_chars):
            blocos.append(" ".join(atual))
            atual = [p]
            tam_atual = len(p)
        else:
            atual.append(p)
            tam_atual += extra
    if atual:
        blocos.append(" ".join(atual))
    return blocos


def gerar_ass_de_cenas(
    cenas_falas: list[tuple[str, float, float]],
    destino_ass: Path,
    w: int = 720,
    h: int = 1280,
) -> Path:
    """Gera arquivo .ASS com posicionamento explícito `\\an5\\pos(x,y)` na zona segura do TikTok."""
    fs = int(h * 0.036)
    pos_x = w // 2
    pos_y = int(h * 0.72)

    cabecalho = f"""[Script Info]
ScriptType: v4.00+
PlayResX: {w}
PlayResY: {h}
WrapStyle: 2
ScaledBorderAndShadow: yes

[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: Karaoke,Arial,{fs},&H0000FFFF,&H00FFFFFF,&H00000000,&H80000000,-1,0,0,0,100,100,0,0,1,4,2,5,60,60,60,1

[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
"""
    linhas_eventos: list[str] = []
    for fala, t_ini, t_fim in cenas_falas:
        palavras = [p for p in re.split(r"\s+", fala.strip()) if p]
        if not palavras:
            continue
        blocos = _agrupar_palavras_curtas(palavras, max_chars=16)
        dur_total = max(0.5, t_fim - t_ini)
        passo = dur_total / len(blocos)
        for idx, bloco in enumerate(blocos):
            b_ini = t_ini + idx * passo
            b_fim = min(t_fim, b_ini + passo)
            txt_limpo = limpar_emojis(bloco).replace("{", "").replace("}", "").upper()
            if not txt_limpo:
                continue
            efeito = rf"{{\an5\pos({pos_x},{pos_y})\fscx110\fscy110\t(0,110,\fscx100\fscy100)}}"
            linhas_eventos.append(
                f"Dialogue: 0,{_fmt_ass_time(b_ini)},{_fmt_ass_time(b_fim)},Karaoke,,0,0,0,,{efeito}{txt_limpo}"
            )

    destino_ass.write_text(cabecalho + "\n".join(linhas_eventos) + "\n", encoding="utf-8")
    return destino_ass
