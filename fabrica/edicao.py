"""Edição automática com FFmpeg: padroniza clipes, junta, coloca gancho, legendas .ASS, CTA e selo de IA."""
from __future__ import annotations
from fabrica.texto_utils import limpar_emojis

import json
import mimetypes
import shutil
import subprocess
import textwrap
from pathlib import Path
from tempfile import TemporaryDirectory

from fabrica import capas, locucao, trilhas


def _run(cmd: list, cwd: Path | None = None) -> str:
    r = subprocess.run([str(c) for c in cmd], cwd=cwd, capture_output=True, text=True,
                       encoding="utf-8", errors="replace")
    if r.returncode != 0:
        raise RuntimeError(f"FFmpeg falhou:\n{' '.join(map(str, cmd))}\n{r.stderr[-2500:]}")
    return r.stdout


def checar_ffmpeg() -> None:
    if not shutil.which("ffmpeg") or not shutil.which("ffprobe"):
        raise RuntimeError("FFmpeg não encontrado no PATH. Instale com sudo apt install ffmpeg")


def info(caminho: Path) -> tuple[float, bool]:
    """Retorna (duração em segundos, tem_audio)."""
    out = _run(["ffprobe", "-v", "error", "-show_entries", "format=duration:stream=codec_type",
                "-of", "json", caminho])
    d = json.loads(out)
    return float(d["format"]["duration"]), any(s.get("codec_type") == "audio" for s in d.get("streams", []))


def clipe_teste(destino: Path, indice: int, w: int, h: int, segundos: int = 8) -> None:
    """Clipe colorido falso para o modo --teste."""
    _run(["ffmpeg", "-y",
          "-f", "lavfi", "-i", f"testsrc2=size={w}x{h}:rate=30:duration={segundos}",
          "-f", "lavfi", "-i", f"sine=frequency={300 + indice * 150}:duration={segundos}",
          "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest", destino])


def clipe_foto_narrado(
    destino: Path,
    imagem: tuple[bytes, str] | None,
    fala: str,
    indice: int,
    w: int,
    h: int,
) -> None:
    """Modo Zero Créditos (Slideshow/Ken Burns do r/TikTokshop + Voz Neural Edge-TTS).

    Transforma a foto real do produto + fala em um clipe vertical 9:16 com movimento de câmera
    (zoom progressivo Ken Burns) e locução neural brasileira gratuita (R$ 0 e 0 créditos do Flow).
    """
    pasta = destino.parent
    mp3_temp = pasta / f"voz_{indice}.mp3"
    tem_voz = False
    dur = 8.0
    if fala.strip():
        try:
            locucao.gerar_voz(fala, mp3_temp)
            if mp3_temp.exists() and mp3_temp.stat().st_size > 200:
                dur_voz, _ = info(mp3_temp)
                dur = max(5.5, min(10.0, dur_voz + 0.35))
                tem_voz = True
        except Exception as e:
            print(f"   [aviso] Edge-TTS falhou ({e}), usando duração padrão de 8s.")

    frames = int(dur * 30)
    corte1 = int(frames * 0.30)
    corte2 = int(frames * 0.68)
    # Câmera Multi-Corte Dinâmica (3 ângulos c/ Jump-Cut + Handheld sway + Loop Perfeito no final)
    if indice % 2 == 1:
        expr_z = (
            f"if(lt(on,{corte1}),min(1.0+on*0.0038,1.25),"
            f"if(lt(on,{corte2}),1.36-(on-{corte1})*0.0010,"
            f"max(1.0,1.24-(on-{corte2})*0.0035)))"
        )
        expr_x = (
            f"if(lt(on,{corte1}),iw/2-(iw/zoom/2)+sin(on/4)*18,"
            f"if(lt(on,{corte2}),iw*0.42-(iw/zoom/2)+(on-{corte1})*1.6,"
            f"iw/2-(iw/zoom/2)+cos(on/5)*12))"
        )
        expr_y = (
            f"if(lt(on,{corte1}),ih*0.46-(ih/zoom/2)+cos(on/5)*14,"
            f"if(lt(on,{corte2}),ih*0.56-(ih/zoom/2)-(on-{corte1})*1.2,"
            f"ih/2-(ih/zoom/2)))"
        )
    else:
        expr_z = (
            f"if(lt(on,{corte1}),1.32-on*0.0025,"
            f"if(lt(on,{corte2}),min(1.15+(on-{corte1})*0.0030,1.38),"
            f"max(1.0,1.26-(on-{corte2})*0.0036)))"
        )
        expr_x = (
            f"if(lt(on,{corte1}),iw*0.55-(iw/zoom/2)-(on)*1.4,"
            f"if(lt(on,{corte2}),iw/2-(iw/zoom/2)+sin(on/4)*16,"
            f"iw/2-(iw/zoom/2)))"
        )
        expr_y = (
            f"if(lt(on,{corte1}),ih*0.48-(ih/zoom/2),"
            f"if(lt(on,{corte2}),ih*0.44-(ih/zoom/2)+(on-{corte1})*1.1,"
            f"ih/2-(ih/zoom/2)))"
        )

    if imagem:
        ext = mimetypes.guess_extension(imagem[1]) or ".jpg"
        ext = ".jpg" if ext in (".jpe", ".jpeg") else ext
        img_temp = pasta / f"img_src_{indice}{ext}"
        img_temp.write_bytes(imagem[0])
        vf = (
            f"scale={w * 2}:{h * 2}:force_original_aspect_ratio=increase,"
            f"crop={w * 2}:{h * 2},"
            f"zoompan=z='{expr_z}':x='{expr_x}':y='{expr_y}':d={frames}:s={w}x{h}:fps=30,"
            f"eq=saturation=1.06:contrast=1.03,format=yuv420p"
        )
        cmd: list = ["ffmpeg", "-y", "-loop", "1", "-t", f"{dur:.2f}", "-i", img_temp]
    else:
        vf = f"scale={w}:{h},format=yuv420p"
        cmd = ["ffmpeg", "-y", "-f", "lavfi", "-i", f"color=c=#141820:s={w}x{h}:r=30:d={dur:.2f}"]

    if tem_voz:
        cmd += ["-i", mp3_temp]
    else:
        cmd += ["-f", "lavfi", "-i", f"anullsrc=r=44100:cl=stereo:d={dur:.2f}"]

    cmd += [
        "-vf", vf,
        "-map", "0:v:0", "-map", "1:a:0",
        "-t", f"{dur:.2f}",
        "-c:v", "libx264", "-preset", "veryfast", "-crf", "19",
        "-c:a", "aac", "-ar", "44100", "-ac", "2", "-b:a", "160k",
        destino,
    ]
    _run(cmd)
    mp3_temp.unlink(missing_ok=True)
    if imagem:
        img_temp.unlink(missing_ok=True)


def normalizar(
    origem: Path,
    destino: Path,
    w: int,
    h: int,
    fala_fallback: str = "",
    forcar_dublagem: bool = False,
    perfil_voz: str | None = None,
    velocidade_voz: str | None = None,
    pitch_voz: str | None = None,
    preset_acustico: str | None = None,
    silenciar: bool = False,
) -> None:
    """Deixa todos os clipes com o mesmo tamanho, fps e áudio (necessário para juntar).

    - `silenciar=True` (editor: "som da cena = mudo"): descarta o áudio do clipe e não
      gera voz; a cena fica só com a música de fundo da montagem.

    - Se `forcar_dublagem=True` (ex.: usuário quer dublar o vídeo do Google Flow com o VoiceStudio)
      ou se o clipe baixado não tiver trilha de áudio, gera a locução via `locucao.gerar_voz()`
      (VoiceStudio Local -> Gemini 2.5 Native TTS -> Fallback).
    """
    dur_orig, tem_audio = info(origem)
    filtros_vf = [
        f"scale={w}:{h}:force_original_aspect_ratio=decrease",
        f"pad={w}:{h}:(ow-iw)/2:(oh-ih)/2:color=black",
        "setsar=1",
    ]
    cmd: list = ["ffmpeg", "-y", "-i", origem]
    mp3_fallback = destino.parent / f"tts_{destino.stem}.mp3"
    marcas_json = destino.parent / f"marcas_{destino.stem}.json"
    usou_tts = False
    dur_audio = 0.0
    if silenciar:
        tem_audio = False
        fala_fallback = ""
    precisa_gerar_voz = (not tem_audio or forcar_dublagem) and bool(fala_fallback.strip())

    if precisa_gerar_voz:
        try:
            marcas = locucao.gerar_voz(
                fala_fallback,
                mp3_fallback,
                perfil=perfil_voz,
                velocidade=velocidade_voz,
                pitch=pitch_voz,
                preset_acustico=preset_acustico,
            )
            if mp3_fallback.exists() and mp3_fallback.stat().st_size > 200:
                dur_audio, _ = info(mp3_fallback)
                if marcas:
                    marcas_json.write_text(json.dumps(marcas, ensure_ascii=False), encoding="utf-8")
                cmd += ["-i", str(mp3_fallback)]
                usou_tts = True
        except Exception as e:
            print(f"   [aviso] Falha ao gerar voz neural para {destino.name}: {e}")
            usou_tts = False

    usar_audio_original = tem_audio and not usou_tts
    if usou_tts:
        # Sincronia de Ritmo TikTok UGC: corta o vídeo exatamente ao fim da fala (+250ms de respiração)
        dur_alvo = max(1.5, dur_audio + 0.25)
        if dur_orig >= dur_alvo:
            dur_corte = dur_alvo
        else:
            # Se o clipe for mais curto que a fala, segura o último frame com tpad para não cortar o áudio
            falta = round(dur_alvo - dur_orig + 0.10, 2)
            filtros_vf.append(f"tpad=stop_mode=clone:stop_duration={falta}")
            dur_corte = dur_alvo
    else:
        dur_corte = dur_orig

    filtros_vf.extend(["fps=30", "format=yuv420p"])
    vf = ",".join(filtros_vf)

    if not usar_audio_original and not usou_tts:
        cmd += ["-f", "lavfi", "-i", f"anullsrc=r=44100:cl=stereo:d={dur_corte:.2f}"]

    # Se usou voz TTS, aplica adelay de 100ms para casar o início da fala com a abertura da boca (lip-sync natural)
    filtro_audio_flags: list[str] = []
    if usou_tts:
        filtro_audio_flags = ["-af", "adelay=100|100,apad"]

    cmd += ["-vf", vf, "-map", "0:v:0", "-map", "0:a:0" if usar_audio_original else "1:a:0"]
    if filtro_audio_flags:
        cmd += filtro_audio_flags
    cmd += [
        "-t", f"{dur_corte:.2f}",
        "-c:v", "libx264", "-preset", "veryfast", "-crf", "18",
        "-c:a", "aac", "-ar", "44100", "-ac", "2", "-b:a", "160k",
        destino,
    ]
    _run(cmd)
    mp3_fallback.unlink(missing_ok=True)


def _quebrar(texto: str, largura: int = 18) -> str:
    return "\n".join(textwrap.wrap(texto.strip(), largura)) or " "


def _preferencias() -> dict:
    try:
        from fabrica import config as cfgmod
        p = cfgmod.RAIZ / "saida" / "preferencias_usuario.json"
        return json.loads(p.read_text(encoding="utf-8")) if p.exists() else {}
    except Exception:  # noqa: BLE001 - preferências são opcionais
        return {}


def _float_pref(valor, padrao: float, minimo: float, maximo: float) -> float:
    try:
        return max(minimo, min(maximo, float(str(valor).replace(",", "."))))
    except (TypeError, ValueError):
        return padrao


def montar(
    pasta: Path,
    clipes: list[str],
    gancho: str,
    cta: str,
    rotulo_ia: bool,
    fonte: str,
    w: int,
    h: int,
    saida: str = "video_final.mp4",
    falas: list[str] | None = None,
    trilha_id: str | None = None,
    volume_trilha: float | None = None,
    modo_legenda: str | None = None,
    loudness_lufs: float | None = None,
) -> Path:
    """Junta os clipes (já normalizados, dentro de `pasta`) e queima gancho limpo (sem caixa cinza),
    legendas .ASS na zona segura, CTA, selo discreto e trilha sonora viral com auto-ducking.
    Também gera automaticamente a Capa 9:16 de Alto CTR para TikTok e Shopee!
    """
    shutil.copyfile(fonte, pasta / "fonte.ttf")
    gancho_limpo = limpar_emojis(gancho)
    cta_limpo = limpar_emojis(cta)
    (pasta / "txt_gancho.txt").write_text(_quebrar(gancho_limpo, 18), encoding="utf-8")
    (pasta / "txt_cta.txt").write_text(_quebrar(cta_limpo, 18), encoding="utf-8")
    (pasta / "txt_ia.txt").write_text("IA", encoding="utf-8")

    duracoes = [info(pasta / c)[0] for c in clipes]
    total = sum(duracoes)
    inicio_cta = max(0.0, total - 2.8)
    fs = int(h * 0.038)
    # Sem caixa cinza pesada: contorno preto nítido + sombra estilo TikTok nativo
    estilo = (
        "fontfile=fonte.ttf:expansion=none:fontcolor=white:borderw=4:bordercolor=black:"
        "shadowcolor=black@0.8:shadowx=2:shadowy=3:line_spacing=8:text_align=C:x=(w-text_w)/2"
    )

    # Gera legendas dinâmicas palavra por palavra (.ASS) na zona segura com timestamps fonéticos
    tem_ass = False
    if falas:
        cenas_falas: list[dict] = []
        acum = 0.0
        for idx, dur_c in enumerate(duracoes):
            nome_clipe = clipes[idx]
            stem = Path(nome_clipe).stem
            marcas_arq = pasta / f"marcas_{stem}.json"
            marcas_clipe = []
            if marcas_arq.exists():
                try:
                    marcas_clipe = json.loads(marcas_arq.read_text(encoding="utf-8"))
                except Exception:
                    marcas_clipe = []
            fala_c = falas[idx] if idx < len(falas) else ""
            if fala_c.strip():
                cenas_falas.append({
                    "fala": fala_c,
                    "inicio": acum,
                    "fim": acum + dur_c,
                    "marcas": marcas_clipe,
                })
            acum += dur_c
        if cenas_falas:
            locucao.gerar_ass_de_cenas(cenas_falas, pasta / "legendas.ass", w, h)
            tem_ass = True

    n = len(clipes)
    entradas = "".join(f"[{i}:v][{i}:a]" for i in range(n))
    # Lê modo de legenda das preferências se não informado
    modo_legenda_final = modo_legenda
    if modo_legenda_final is None:
        try:
            from fabrica import config as cfgmod
            prefs_p = cfgmod.RAIZ / "saida" / "preferencias_usuario.json"
            if prefs_p.exists():
                prefs_d = json.loads(prefs_p.read_text(encoding="utf-8"))
                modo_legenda_final = prefs_d.get("modoLegenda", "karaoke")
            else:
                modo_legenda_final = "karaoke"
        except Exception:
            modo_legenda_final = "karaoke"

    filtros_v = ["eq=saturation=1.04:contrast=1.02"]

    # 1. Headline no Topo (exibido apenas se modo for 'ambos' ou 'gancho_topo')
    if modo_legenda_final in ("ambos", "gancho_topo") and gancho_limpo:
        if modo_legenda_final == "ambos":
            estilo_gancho = (
                "fontfile=fonte.ttf:expansion=none:fontcolor=white:borderw=3:bordercolor=black:"
                "box=1:boxcolor=black@0.65:boxborderw=8:line_spacing=8:text_align=C:x=(w-text_w)/2"
            )
        else:
            estilo_gancho = estilo
        filtros_v.append(f"drawtext=textfile=txt_gancho.txt:{estilo_gancho}:fontsize={fs}:y=h*0.14:enable='between(t,0,3)'")

    # 2. Legendas Karaokê Dinâmicas (.ASS na zona segura inferior)
    if modo_legenda_final in ("karaoke", "ambos") and tem_ass:
        filtros_v.append("subtitles=legendas.ass")

    # 3. CTA final
    if modo_legenda_final != "limpo" and cta_limpo:
        filtros_v.append(f"drawtext=textfile=txt_cta.txt:{estilo}:fontsize={fs}:y=h*0.56:enable='gte(t,{inicio_cta:.2f})'")
    if rotulo_ia:
        filtros_v.append(
            f"drawtext=textfile=txt_ia.txt:fontfile=fonte.ttf:expansion=none:fontcolor=white@0.45:"
            f"borderw=1:bordercolor=black@0.4:fontsize={int(h * 0.015)}:x=w-tw-20:y=24"
        )

    # Configuração de Trilha Sonora com Auto-Ducking
    if trilha_id is None:
        try:
            from fabrica import config as cfgmod
            prefs_p = cfgmod.RAIZ / "saida" / "preferencias_usuario.json"
            if prefs_p.exists():
                prefs_d = json.loads(prefs_p.read_text(encoding="utf-8"))
                trilha_id = prefs_d.get("trilhaFundo", "01_ritmo_curiosidade_uptempo")
            else:
                trilha_id = "01_ritmo_curiosidade_uptempo"
        except Exception:
            trilha_id = "01_ritmo_curiosidade_uptempo"

    caminho_trilha = trilhas.obter_caminho_trilha(trilha_id) if trilha_id and trilha_id != "sem_musica" else None

    # Volume da trilha e loudness final vêm das preferências (aba Áudio da Central
    # Avançada). ANTES o volume escolhido era ignorado na montagem principal.
    prefs_audio = _preferencias()
    if volume_trilha is None:
        volume_trilha = _float_pref(prefs_audio.get("volumeTrilha"), 0.08, 0.0, 0.5)
    if loudness_lufs is None:
        loudness_lufs = _float_pref(prefs_audio.get("loudnessAlvo"), -14.0, -24.0, -9.0)
    # Padrão das redes (TikTok/Reels/Shorts ≈ -14 LUFS, pico -1,5 dBTP): todos os
    # vídeos saem com o mesmo volume percebido, sem estourar no celular.
    # O loudnorm do FFmpeg 6.1 pode produzir amostras não finitas quando a entrada é silêncio.
    master = (f"loudnorm=I={loudness_lufs:.1f}:TP=-1.5:LRA=11,"
              "aeval=exprs='if(isnan(val(ch))+isinf(val(ch)),0,val(ch))':c=same")

    cmd: list = ["ffmpeg", "-y"]
    for c in clipes:
        cmd += ["-i", c]

    if caminho_trilha and caminho_trilha.exists():
        # Adiciona a música como entrada adicional [n] com loop contínuo nativo ultra-rápido (-stream_loop -1)
        cmd += ["-stream_loop", "-1", "-i", str(caminho_trilha.resolve())]
        filtro_audio = (
            f"[ca]asplit=2[ca_voice][ca_sc];"
            f"[{n}:a]volume={volume_trilha:.3f}[bg_raw];"
            f"[bg_raw][ca_sc]sidechaincompress=threshold=0.06:ratio=7:attack=35:release=280[bg_ducked];"
            f"[ca_voice][bg_ducked]amix=inputs=2:duration=first:dropout_transition=2:normalize=0[mix];"
            f"[mix]{master}[aout]"
        )
        filtro = f"{entradas}concat=n={n}:v=1:a=1[cv][ca];[cv]{','.join(filtros_v)}[v];{filtro_audio}"
        mapa_audio = "[aout]"
    else:
        filtro = f"{entradas}concat=n={n}:v=1:a=1[cv][ca];[cv]{','.join(filtros_v)}[v];[ca]{master}[aout]"
        mapa_audio = "[aout]"

    cmd += ["-filter_complex", filtro, "-map", "[v]", "-map", mapa_audio,
            "-map_metadata", "-1",
            "-c:v", "libx264", "-preset", "veryfast", "-crf", "20", "-pix_fmt", "yuv420p",
            "-c:a", "aac", "-b:a", "160k", "-ar", "48000", "-movflags", "+faststart"]
    destino = pasta / saida
    with TemporaryDirectory(prefix=".montagem-", dir=destino.parent.resolve()) as tmp:
        parcial = Path(tmp) / destino.name
        _run([*cmd, parcial], cwd=pasta)
        parcial.replace(destino)

    # Gera automaticamente a Capa 9:16 de Alto CTR para TikTok e Shopee
    try:
        fotos = list(pasta.glob("foto_produto.*"))
        if fotos:
            nome_prod_amigavel = pasta.name.replace("-", " ").title()
            preco_prod = "39,90"
            if (pasta / "produto.json").exists():
                try:
                    pjson = json.loads((pasta / "produto.json").read_text(encoding="utf-8"))
                    nome_prod_amigavel = pjson.get("produto", nome_prod_amigavel)
                    preco_prod = str(pjson.get("preco", preco_prod))
                except Exception:
                    pass
            capas.gerar_capa_9x16(
                foto_produto_path=fotos[0],
                caminho_saida_png=pasta / "capa_9x16.png",
                gancho=gancho,
                nome_produto=nome_prod_amigavel,
                preco=preco_prod,
                estilo_id="curiosidade",
            )
    except Exception:
        pass

    return destino
