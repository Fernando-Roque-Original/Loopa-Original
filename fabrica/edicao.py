"""Edição automática com FFmpeg: padroniza clipes, junta, coloca gancho, legendas .ASS, CTA e selo de IA."""
from __future__ import annotations
from fabrica.texto_utils import limpar_emojis

import json
import mimetypes
import shutil
import subprocess
import textwrap
from pathlib import Path

from fabrica import capas, locucao, trilhas


def _run(cmd: list, cwd: Path | None = None) -> str:
    r = subprocess.run([str(c) for c in cmd], cwd=cwd, capture_output=True, text=True,
                       encoding="utf-8", errors="replace")
    if r.returncode != 0:
        raise RuntimeError(f"FFmpeg falhou:\n{' '.join(map(str, cmd))}\n{r.stderr[-2500:]}")
    return r.stdout


def checar_ffmpeg() -> None:
    if not shutil.which("ffmpeg") or not shutil.which("ffprobe"):
        raise RuntimeError("FFmpeg não encontrado no PATH. Instale: winget install Gyan.FFmpeg")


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
) -> None:
    """Deixa todos os clipes com o mesmo tamanho, fps e áudio (necessário para juntar).

    - Se `forcar_dublagem=True` (ex.: usuário quer dublar o vídeo do Google Flow com o VoiceStudio)
      ou se o clipe baixado não tiver trilha de áudio, gera a locução via `locucao.gerar_voz()`
      (VoiceStudio Local -> Gemini 2.5 Native TTS -> Fallback).
    """
    dur_orig, tem_audio = info(origem)
    vf = (f"scale={w}:{h}:force_original_aspect_ratio=decrease,"
          f"pad={w}:{h}:(ow-iw)/2:(oh-ih)/2:color=black,setsar=1,fps=30,format=yuv420p")
    cmd: list = ["ffmpeg", "-y", "-i", origem]
    mp3_fallback = destino.parent / f"tts_{destino.stem}.mp3"
    usou_tts = False
    precisa_gerar_voz = (not tem_audio or forcar_dublagem) and bool(fala_fallback.strip())
    if precisa_gerar_voz:
        try:
            locucao.gerar_voz(
                fala_fallback,
                mp3_fallback,
                perfil=perfil_voz,
                velocidade=velocidade_voz,
                pitch=pitch_voz,
                preset_acustico=preset_acustico,
            )
            if mp3_fallback.exists() and mp3_fallback.stat().st_size > 200:
                cmd += ["-i", mp3_fallback]
                usou_tts = True
        except Exception:
            usou_tts = False

    usar_audio_original = tem_audio and not usou_tts
    if not usar_audio_original and not usou_tts:
        cmd += ["-f", "lavfi", "-i", "anullsrc=r=44100:cl=stereo"]

    cmd += ["-vf", vf, "-map", "0:v:0", "-map", "0:a:0" if usar_audio_original else "1:a:0",
            "-c:v", "libx264", "-preset", "veryfast", "-crf", "18",
            "-c:a", "aac", "-ar", "44100", "-ac", "2", "-b:a", "160k"]
    if not usar_audio_original:
        cmd += ["-t", f"{dur_orig:.2f}"]
    cmd.append(destino)
    _run(cmd)
    mp3_fallback.unlink(missing_ok=True)


def _quebrar(texto: str, largura: int = 18) -> str:
    return "\n".join(textwrap.wrap(texto.strip(), largura)) or " "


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
    volume_trilha: float = 0.08,
    modo_legenda: str | None = None,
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

    # Gera legendas dinâmicas palavra por palavra / blocos (.ASS) na zona segura
    tem_ass = False
    if falas:
        cenas_falas: list[tuple[str, float, float]] = []
        acum = 0.0
        for idx, dur_c in enumerate(duracoes):
            fala_c = falas[idx] if idx < len(falas) else ""
            if fala_c.strip():
                cenas_falas.append((fala_c, acum + 0.15, acum + dur_c - 0.10))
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
                f"fontfile=fonte.ttf:expansion=none:fontcolor=white:borderw=3:bordercolor=black:"
                f"box=1:boxcolor=black@0.65:boxborderw=8:line_spacing=8:text_align=C:x=(w-text_w)/2"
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

    cmd: list = ["ffmpeg", "-y"]
    for c in clipes:
        cmd += ["-i", c]

    if caminho_trilha and caminho_trilha.exists():
        # Adiciona a música como entrada adicional [n]
        cmd += ["-i", str(caminho_trilha.resolve())]
        filtro_audio = (
            f"[{n}:a]aloop=loop=-1:size=2e+09,volume={volume_trilha:.3f}[bg_raw];"
            f"[bg_raw][ca]sidechaincompress=threshold=0.06:ratio=7:attack=35:release=280[bg_ducked];"
            f"[ca][bg_ducked]amix=inputs=2:duration=first:dropout_transition=2[aout]"
        )
        filtro = f"{entradas}concat=n={n}:v=1:a=1[cv][ca];[cv]{','.join(filtros_v)}[v];{filtro_audio}"
        mapa_audio = "[aout]"
    else:
        filtro = f"{entradas}concat=n={n}:v=1:a=1[cv][ca];[cv]{','.join(filtros_v)}[v]"
        mapa_audio = "[ca]"

    cmd += ["-filter_complex", filtro, "-map", "[v]", "-map", mapa_audio,
            "-map_metadata", "-1",
            "-c:v", "libx264", "-preset", "medium", "-crf", "20", "-pix_fmt", "yuv420p",
            "-c:a", "aac", "-b:a", "160k", "-movflags", "+faststart", saida]
    _run(cmd, cwd=pasta)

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

    return pasta / saida
