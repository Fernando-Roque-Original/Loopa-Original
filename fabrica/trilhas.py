"""Gerenciador de Trilhas Sonoras Virais e Sintetizador Royalty-Free.

Fornece trilhas musicais de fundo instrumentais sem direitos autorais para vídeos do TikTok/Shopee:
1. 01_ritmo_curiosidade_uptempo.mp3 (120 BPM · Tech, Gadgets e Utilidades)
2. 02_lofi_suave_comercial.mp3 (85 BPM · Casa, Cozinha e Bem-estar)
3. 03_lifehack_dinamico.mp3 (128 BPM · Rápido, Vida Prática e Curiosidade)

Permite também que o usuário adicione seus próprios arquivos .mp3 na pasta.
"""
from __future__ import annotations

import math
import struct
import subprocess
import wave
from pathlib import Path

from fabrica import config as cfgmod

PASTA_TRILHAS = cfgmod.RAIZ / "fabrica" / "trilhas"
PASTA_TRILHAS_CUSTOM = cfgmod.RAIZ / "saida" / "trilhas_personalizadas"


def _sintetizar_trilha(caminho_mp3: Path, tipo: str, duracao: float = 16.0) -> None:
    """Gera uma trilha instrumental agradável via matemática de áudio (44.1kHz stereo) e converte para MP3."""
    sample_rate = 44100
    num_samples = int(sample_rate * duracao)
    caminho_wav = caminho_mp3.with_suffix(".wav")

    if tipo == "lofi":
        # Acordes de Cmaj7 -> Am7 -> Fmaj7 -> G7
        chords = [
            [261.63, 329.63, 392.00, 493.88],  # Cmaj7
            [220.00, 261.63, 329.63, 392.00],  # Am7
            [174.61, 220.00, 261.63, 329.63],  # Fmaj7
            [196.00, 246.94, 293.66, 392.00],  # G7
        ]
        bpm = 85.0
    elif tipo == "dinamico":
        # Progressão energética pop/viral: Dm -> Bb -> F -> C
        chords = [
            [146.83, 220.00, 261.63, 349.23],  # Dm
            [116.54, 233.08, 293.66, 349.23],  # Bb
            [174.61, 220.00, 261.63, 349.23],  # F
            [130.81, 196.00, 261.63, 329.63],  # C
        ]
        bpm = 128.0
    else:
        # Uptempo curioso: Em -> G -> C -> D
        chords = [
            [164.81, 246.94, 293.66, 392.00],  # Em
            [196.00, 246.94, 293.66, 392.00],  # G
            [130.81, 261.63, 329.63, 392.00],  # C
            [146.83, 220.00, 293.66, 369.99],  # D
        ]
        bpm = 120.0

    beat_dur = 60.0 / bpm
    dur_por_acorde = duracao / len(chords)

    frames = bytearray()
    for i in range(num_samples):
        t = i / sample_rate
        chord_idx = int((t / dur_por_acorde)) % len(chords)
        cur_chord = chords[chord_idx]

        # Envelope suave de ataque e release por acorde
        chord_t = (t % dur_por_acorde) / dur_por_acorde
        env = math.sin(chord_t * math.pi) ** 0.55

        # Harmônicos e sub-bass estéreo
        s_left = 0.0
        s_right = 0.0
        for f in cur_chord:
            # Fundamental e oitavas
            s_left += math.sin(2 * math.pi * f * t) * 0.16
            s_right += math.sin(2 * math.pi * (f * 1.003) * t) * 0.16
            # Sub-bass suave
            sub = math.sin(2 * math.pi * (f * 0.5) * t) * 0.22
            s_left += sub
            s_right += sub

        # Pulso rítmico leve estilo TikTok (kick lo-fi e hi-hat tick)
        beat_phase = (t % beat_dur) / beat_dur
        kick = math.exp(-beat_phase * 22.0) * math.sin(2 * math.pi * 58.0 * beat_phase) * 0.28
        hihat = math.exp(-((t % (beat_dur / 2.0)) / (beat_dur / 2.0)) * 55.0) * 0.08 * (math.sin(2 * math.pi * 6500.0 * t))

        vl = max(-0.95, min(0.95, (s_left * env * 0.45) + kick + hihat))
        vr = max(-0.95, min(0.95, (s_right * env * 0.45) + kick - hihat))

        frames += struct.pack("<hh", int(vl * 32767), int(vr * 32767))

    with wave.open(str(caminho_wav), "wb") as wf:
        wf.setnchannels(2)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        wf.writeframes(frames)

    # Converte WAV -> MP3 via FFmpeg com compressão limpa
    subprocess.run(
        [
            "ffmpeg", "-y", "-i", str(caminho_wav),
            "-c:a", "libmp3lame", "-b:a", "192k",
            str(caminho_mp3),
        ],
        capture_output=True,
        check=False,
    )
    caminho_wav.unlink(missing_ok=True)


def garantir_trilhas_padrao() -> None:
    """Cria a pasta e as 3 trilhas padrão se ainda não existirem."""
    PASTA_TRILHAS.mkdir(parents=True, exist_ok=True)
    PASTA_TRILHAS_CUSTOM.mkdir(parents=True, exist_ok=True)

    trilhas_defs = [
        ("01_ritmo_curiosidade_uptempo.mp3", "uptempo"),
        ("02_lofi_suave_comercial.mp3", "lofi"),
        ("03_lifehack_dinamico.mp3", "dinamico"),
    ]
    for nome_arq, tipo in trilhas_defs:
        alvo = PASTA_TRILHAS / nome_arq
        if not alvo.exists() or alvo.stat().st_size < 10_000:
            try:
                _sintetizar_trilha(alvo, tipo, duracao=16.0)
            except Exception:
                pass


def listar_trilhas() -> list[dict]:
    """Retorna a lista de trilhas disponíveis (embutidas e personalizadas)."""
    garantir_trilhas_padrao()
    nomes_bonitos = {
        "01_ritmo_curiosidade_uptempo": "🎵 1. Upbeat Curiosidade (Tech, Casa & Gadgets)",
        "02_lofi_suave_comercial": "☕ 2. Lo-Fi Suave Comercial (Cozinha & Bem-Estar)",
        "03_lifehack_dinamico": "🔥 3. Viral Lifehack (Rápido, Vida Prática & Solução)",
    }

    resultado: list[dict] = []
    # 1. Trilhas nativas
    for p in sorted(PASTA_TRILHAS.glob("*.mp3")):
        stem = p.stem
        rotulo = nomes_bonitos.get(stem, f"🎵 {stem.replace('_', ' ').title()}")
        resultado.append({
            "id": stem,
            "nome": rotulo,
            "caminho": str(p),
            "custom": False,
        })

    # 2. Trilhas personalizadas do usuário
    if PASTA_TRILHAS_CUSTOM.exists():
        for p in sorted(PASTA_TRILHAS_CUSTOM.glob("*.mp3")):
            resultado.append({
                "id": f"custom_{p.stem}",
                "nome": f"⭐ Personalizada: {p.stem.replace('_', ' ')}",
                "caminho": str(p),
                "custom": True,
            })

    # Opção sem música
    resultado.append({
        "id": "sem_musica",
        "nome": "🚫 Sem Trilha Sonora (Apenas Voz Humana Pura)",
        "caminho": "",
        "custom": False,
    })

    return resultado


def obter_caminho_trilha(trilha_id: str) -> Path | None:
    """Localiza o arquivo .mp3 a partir do ID da trilha."""
    if not trilha_id or trilha_id == "sem_musica":
        return None

    # Tenta na pasta nativa
    p_nativo = PASTA_TRILHAS / f"{trilha_id}.mp3"
    if p_nativo.exists():
        return p_nativo

    # Tenta com sufixo ou nome exato
    for p in PASTA_TRILHAS.glob("*.mp3"):
        if p.stem == trilha_id:
            return p

    # Tenta nas personalizadas
    if PASTA_TRILHAS_CUSTOM.exists():
        for p in PASTA_TRILHAS_CUSTOM.glob("*.mp3"):
            if p.stem == trilha_id or f"custom_{p.stem}" == trilha_id:
                return p

    return None
