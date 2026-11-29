package br.fabricaafiliados.autonomo

import android.content.ContentValues
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class VideoRenderEngine(private val contexto: Context) {
    private var trechos = emptyList<TrechoSincronizado>()
    suspend fun renderizar(imagens: List<File>, roteiro: String, pasta: File, cenas: List<CenaNarracao> = emptyList()): File {
        VolumeAutomacao.zerar(contexto)
        val wav = File(pasta, "fala.wav")
        narrar(roteiro, wav, cenas)
        return renderizarComAudio(imagens, roteiro, wav, pasta)
    }

    suspend fun extrairWavDeVideo(fonteAudio: File, destinoWav: File): File {
        require(fonteAudio.isFile && fonteAudio.length() > 0L) { "Vídeo ou áudio de origem indisponível." }
        val temAudio = FFprobeKit.getMediaInformation(fonteAudio.path).mediaInformation?.streams?.any {
            it.type == "audio"
        } == true
        check(temAudio) { "O vídeo do Gemini não contém faixa de áudio para usar na montagem local." }
        ffmpeg(listOf(
            "-nostdin", "-y", "-i", fonteAudio.path,
            "-vn", "-acodec", "pcm_s16le", "-ar", "48000", "-ac", "2",
            destinoWav.path,
        ))
        return destinoWav
    }

    suspend fun renderizarComVozExterna(
        imagens: List<File>,
        roteiro: String,
        fonteAudio: File,
        pasta: File,
        comLegendas: Boolean = false,
        adicionarTrilhaInstrumental: Boolean = false,
        palavrasWhisper: List<PalavraWhisper> = emptyList(),
        cortarSilencioMorto: Boolean = true,
        wavJaExtraido: File? = null,
    ): File {
        VolumeAutomacao.zerar(contexto)
        val wavExtraido = if (wavJaExtraido != null && wavJaExtraido.isFile && wavJaExtraido.length() > 64L) {
            wavJaExtraido
        } else {
            extrairWavDeVideo(fonteAudio, File(pasta, "voz-gemini.wav"))
        }

        // Apara apenas o início; conserva o silêncio final e o CTA completos.
        var wavFinal = wavExtraido
        var deslocamentoWhisper = 0.0
        var usarSilenceremoveFallback = false
        if (cortarSilencioMorto) {
            val durOrig = FFprobeKit.getMediaInformation(wavExtraido.path).mediaInformation?.duration?.toDoubleOrNull() ?: 0.0
            val janela = LegendasWhisper.calcularJanelaCorteSilencio(palavrasWhisper, durOrig)
            if (janela != null) {
                val aparado = File(pasta, "voz-gemini-aparado.wav")
                val corteOk = runCatching {
                    ffmpeg(listOf(
                        "-nostdin", "-y",
                        "-ss", String.format(Locale.ROOT, "%.3f", janela.inicioCorteSeg),
                        "-to", String.format(Locale.ROOT, "%.3f", janela.fimCorteSeg),
                        "-i", wavExtraido.path,
                        "-c:a", "pcm_s16le",
                        aparado.path,
                    ))
                    val durNova = FFprobeKit.getMediaInformation(aparado.path).mediaInformation?.duration?.toDoubleOrNull() ?: 0.0
                    durNova >= 1.2
                }.getOrDefault(false)
                if (corteOk) {
                    wavFinal = aparado
                    deslocamentoWhisper = janela.inicioCorteSeg
                    FabricaLog.i(
                        "VideoRenderEngine",
                        "Silêncio morto aparado via Whisper: ${"%.2f".format(Locale.ROOT, janela.inicioCorteSeg)}s..${"%.2f".format(Locale.ROOT, janela.fimCorteSeg)}s (orig=${"%.2f".format(Locale.ROOT, durOrig)}s)"
                    )
                }
            } else if (palavrasWhisper.isEmpty()) {
                usarSilenceremoveFallback = true
            }
        }

        trechos = emptyList()
        return renderizarComAudio(
            imagens = imagens,
            roteiro = roteiro,
            wav = wavFinal,
            pasta = pasta,
            comLegendas = comLegendas,
            removerSilencio = usarSilenceremoveFallback,
            adicionarTrilhaInstrumental = adicionarTrilhaInstrumental,
            palavrasWhisper = palavrasWhisper,
            deslocamentoWhisperSeg = deslocamentoWhisper,
        )
    }

    internal suspend fun renderizarComAudio(
        imagens: List<File>,
        roteiro: String,
        wav: File,
        pasta: File,
        comLegendas: Boolean = true,
        removerSilencio: Boolean = true,
        adicionarTrilhaInstrumental: Boolean = true,
        palavrasWhisper: List<PalavraWhisper> = emptyList(),
        deslocamentoWhisperSeg: Double = 0.0,
    ): File {
        require(imagens.size in 1..6 && imagens.all(File::isFile))
        var semSilencio = if (!removerSilencio || trechos.isNotEmpty()) wav else File(pasta, "fala-ativa.wav")
        if (removerSilencio && trechos.isEmpty()) {
            val ok = runCatching {
                ffmpeg(listOf("-nostdin", "-y", "-i", wav.path, "-af",
                    "silenceremove=start_periods=1:start_duration=0.03:start_threshold=-48dB",
                    "-c:a", "pcm_s16le", semSilencio.path))
                val d = FFprobeKit.getMediaInformation(semSilencio.path).mediaInformation?.duration?.toDoubleOrNull() ?: 0.0
                d >= 1.0
            }.getOrDefault(false)
            if (!ok) semSilencio = wav
        }
        val duracao = FFprobeKit.getMediaInformation(semSilencio.path).mediaInformation?.duration?.toDoubleOrNull()
            ?: error("A voz não produziu áudio utilizável.")
        val plano = PlanejamentoAudioLocal.calcular(duracao)
        val total = plano.duracaoTotalSeg
        val tempo = plano.tempoAudio
        val totalStr = String.format(Locale.ROOT, "%.2f", total)

        val saida = File(pasta, "video.mp4")
        val filtroAss = if (comLegendas) {
            val textoAss = if (palavrasWhisper.isNotEmpty()) {
                LegendasAss.gerarPorPalavras(
                    palavras = palavrasWhisper,
                    deslocamentoCorteSeg = deslocamentoWhisperSeg,
                    fechamento = true,
                    centesimosVideo = (total * 100).toInt(),
                )
            } else {
                val trechosLegenda = trechos.ifEmpty {
                    val env = SincronizadorLegendaVoz.analisarWav(semSilencio)
                    listOf(
                        TrechoSincronizado(
                            texto = roteiro,
                            clima = ClimaCena.PROCESSO,
                            duracaoTotalSeg = duracao,
                            inicioFalaSeg = env?.inicioFalaSeg ?: 0.0,
                            fimFalaSeg = env?.fimFalaSeg ?: duracao,
                            pausasInternasSeg = env?.pausasInternasSeg.orEmpty(),
                        )
                    )
                }
                LegendasAss.gerarSincronizado(
                    trechos = trechosLegenda,
                    fechamento = true,
                    centesimosVideo = (total * 100).toInt(),
                )
            }
            val legenda = File(pasta, "legenda.ass").apply { writeText(textoAss) }
            val caminhoAss = legenda.path.also { require(it.matches(Regex("[a-zA-Z0-9/_.-]+"))) }
            "ass=filename=$caminhoAss:fontsdir=/system/fonts,"
        } else {
            ""
        }
        val camadas = MotionDesignLocal.prepararCamadas(imagens, pasta)
        val planoCenas = RitmoCenas.planejar(imagens.size, total)
        fun num(v: Double) = String.format(Locale.ROOT, "%.5f", v)

        // Renderiza cada cena isoladamente (3 entradas, sem split/concat simultâneo)
        // com sobra de overlap para transições xfade em pares (pico de RAM ~90–120 MB).
        val usarTransicao = planoCenas.size > 1 && planoCenas.all { it.duracaoSeg >= 0.70 }
        val overlap = if (usarTransicao) MotionDesignLocal.DURACAO_TRANSICAO_SEG else 0.0
        val duracoesCena = planoCenas.mapIndexed { idx, cena ->
            cena.duracaoSeg + if (usarTransicao && idx < planoCenas.lastIndex) overlap else 0.0
        }
        val arquivosCena = planoCenas.mapIndexed { idx, cena ->
            val slide = camadas.slides[cena.foto]
            val durCena = duracoesCena[idx]
            val durIn = String.format(Locale.ROOT, "%.3f", durCena + 0.14)
            val durOut = num(durCena)
            val arquivoCena = File(pasta, "cena-$idx.mp4")
            val filtroCena = MotionDesignLocal.montarFiltroCena(cena.foto, durCena, indiceCena = idx)
            ffmpeg(listOf(
                "-nostdin", "-y", "-threads", "2",
                "-loop", "1", "-framerate", "30", "-t", durIn, "-i", slide.fundo.path,
                "-loop", "1", "-framerate", "30", "-t", durIn, "-i", slide.card.path,
                "-loop", "1", "-framerate", "30", "-t", durIn, "-i", camadas.brilho.path,
                "-filter_complex_threads", "2", "-filter_complex", filtroCena,
                "-map", "[v]", "-an", "-c:v", "h264_mediacodec", "-pix_fmt", "nv12",
                "-b:v", "5M", "-r", "30", "-t", durOut, arquivoCena.path,
            ))
            arquivoCena
        }

        val videoBase = if (usarTransicao) {
            runCatching { encadearComTransicoes(arquivosCena, duracoesCena, overlap, pasta) }
                .onFailure { FabricaLog.w("VideoRenderEngine", "Transição xfade indisponível (${it.message}); usando corte direto.") }
                .getOrNull()
        } else null

        val fadeOutSt = (total - 0.22).coerceAtLeast(0.5)
        val filtroFinal = "[0:v]fps=30,setpts=PTS-STARTPTS,$filtroAss" +
            "fade=t=out:st=${num(fadeOutSt)}:d=0.22[v];" +
            "[1:a]atempo=${num(tempo)},loudnorm=I=-16:TP=-1.5:LRA=11,aresample=48000," +
            "alimiter=limit=0.84:level=false,apad,atrim=duration=${num(total)}[a]"
        if (videoBase != null && videoBase.isFile) {
            ffmpeg(listOf(
                "-nostdin", "-y", "-threads", "2",
                "-i", videoBase.path,
                "-i", semSilencio.path,
                "-filter_complex_threads", "2", "-filter_complex", filtroFinal,
                "-map", "[v]", "-map", "[a]", "-c:v", "h264_mediacodec", "-pix_fmt", "nv12",
                "-b:v", "5M", "-r", "30", "-c:a", "aac", "-b:a", "128k", "-movflags", "+faststart",
                "-map_metadata", "-1", "-t", totalStr, saida.path,
            ))
            videoBase.delete()
        } else {
            val listaCenas = File(pasta, "cenas.txt").apply {
                writeText(arquivosCena.joinToString("\n") { "file '${it.path.replace("'", "'\\''")}'" })
            }
            ffmpeg(listOf(
                "-nostdin", "-y", "-threads", "2",
                "-f", "concat", "-safe", "0", "-i", listaCenas.path,
                "-i", semSilencio.path,
                "-filter_complex_threads", "2", "-filter_complex", filtroFinal,
                "-map", "[v]", "-map", "[a]", "-c:v", "h264_mediacodec", "-pix_fmt", "nv12",
                "-b:v", "5M", "-r", "30", "-c:a", "aac", "-b:a", "128k", "-movflags", "+faststart",
                "-map_metadata", "-1", "-t", totalStr, saida.path,
            ))
            listaCenas.delete()
        }
        arquivosCena.forEach { it.delete() }
        verificarSaida(saida)
        return if (adicionarTrilhaInstrumental) adicionarTrilha(saida, pasta, roteiro) else saida
    }

    /** Encadeia cenas 2 a 2 com `xfade`, mantendo no máximo 2 decodificadores simultâneos em RAM. */
    private suspend fun encadearComTransicoes(
        arquivosCena: List<File>,
        duracoes: List<Double>,
        transicaoSeg: Double,
        pasta: File,
    ): File {
        if (arquivosCena.size == 1) return arquivosCena.single()
        var atual = arquivosCena[0]
        var durAtual = duracoes[0]
        for (i in 1 until arquivosCena.size) {
            val proximo = arquivosCena[i]
            val durProximo = duracoes[i]
            val intermediario = File(pasta, "transicao-$i.mp4")
            val transicao = MotionDesignLocal.escolherTransicao(i - 1)
            val filtro = MotionDesignLocal.montarFiltroTransicaoPar(durAtual, transicaoSeg, transicao)
            val novaDur = (durAtual + durProximo - transicaoSeg).coerceAtLeast(0.5)
            ffmpeg(listOf(
                "-nostdin", "-y", "-threads", "2",
                "-i", atual.path,
                "-i", proximo.path,
                "-filter_complex_threads", "2", "-filter_complex", filtro,
                "-map", "[v]", "-an", "-c:v", "h264_mediacodec", "-pix_fmt", "nv12",
                "-b:v", "5M", "-r", "30", "-t", String.format(Locale.ROOT, "%.5f", novaDur), intermediario.path,
            ))
            if (i > 1) atual.delete()
            atual = intermediario
            durAtual = novaDur
        }
        return atual
    }

    suspend fun montarClipesFlow(clipes: List<File>, roteiro: String, pasta: File, manterAudio: Boolean = false, manterLegendas: Boolean = false, cenas: List<CenaNarracao> = emptyList()): File {
        require(clipes.size in 1..3)
        clipes.forEach { validarClipeFlow(it, duracaoMinUs = 4_000_000L, duracaoMaxUs = 12_500_000L) }
        val wav = File(pasta, "fala-flow.wav")
        val duracoesClipes = clipes.map {
            FFprobeKit.getMediaInformation(it.path).mediaInformation?.duration?.toDoubleOrNull()
                ?: error("Não foi possível medir o vídeo.")
        }
        val duracaoFonte = duracoesClipes.sum()
        val duracao: Double
        if (manterAudio) {
            check(clipes.size == 1 && FFprobeKit.getMediaInformation(clipes.single().path).mediaInformation?.streams?.any {
                it.type == "audio"
            } == true) { "O vídeo não contém áudio para preservar. Refaça a geração com voz ou importe um vídeo com áudio." }
            duracao = duracaoFonte
            trechos = emptyList()
        } else {
            narrar(roteiro, wav, cenas)
            duracao = FFprobeKit.getMediaInformation(wav.path).mediaInformation?.duration?.toDoubleOrNull()
                ?: error("A voz não produziu áudio utilizável.")
        }
        val numTransicoes = (clipes.size - 1).coerceAtLeast(0)
        val overlapFlow = if (numTransicoes > 0) 0.35 else 0.0
        val duracaoFonteUtil = (duracaoFonte - overlapFlow * numTransicoes).coerceAtLeast(1.0)
        val total = maxOf(10.1, if (clipes.size == 3) minOf(duracaoFonteUtil, maxOf(11.0, duracao + 0.25)) else duracaoFonteUtil, duracao + if (manterAudio) 0.0 else 0.15)
        val tempo = 1.0
        fun numero(n: Double) = String.format(Locale.ROOT, "%.5f", n)
        val duracaoFalaFinal = (duracao / tempo).coerceAtMost(total)
        val ass = File(pasta, "flow.ass").apply {
            writeText(
                if (!manterAudio && trechos.isNotEmpty()) {
                    LegendasAss.gerarSincronizado(
                        trechos = trechos,
                        fechamento = true,
                        centesimosVideo = (total * 100).toInt(),
                    )
                } else {
                    LegendasAss.gerar(
                        roteiro = roteiro,
                        centesimosLegenda = (duracaoFalaFinal * 100).toInt(),
                        fechamento = true,
                        centesimosVideo = (total * 100).toInt(),
                    )
                }
            )
        }
        val filtroVideo = when (clipes.size) {
            3 -> {
                val durCada = ((total + 2.0 * overlapFlow) / 3.0).coerceAtLeast(1.5)
                val durC0 = durCada
                val durC1 = durCada
                val durC2 = (total + 2.0 * overlapFlow - durC0 - durC1).coerceAtLeast(1.5)
                val off1 = (durC0 - overlapFlow).coerceAtLeast(0.5)
                val off2 = (durC0 + durC1 - 2.0 * overlapFlow).coerceAtLeast(off1 + 0.5)
                "[0:v]fps=30,scale=1080:1920:force_original_aspect_ratio=increase,crop=1080:1920," +
                    "hue=s=1.06,setsar=1,settb=AVTB,setpts=PTS-STARTPTS," +
                    "tpad=stop_mode=clone:stop_duration=${numero(durC0)},trim=duration=${numero(durC0)}[v0];" +
                    "[1:v]fps=30,scale=1080:1920:force_original_aspect_ratio=increase,crop=1080:1920," +
                    "hue=s=1.06,setsar=1,settb=AVTB,setpts=PTS-STARTPTS," +
                    "tpad=stop_mode=clone:stop_duration=${numero(durC1)},trim=duration=${numero(durC1)}[v1];" +
                    "[2:v]fps=30,scale=1080:1920:force_original_aspect_ratio=increase,crop=1080:1920," +
                    "hue=s=1.06,setsar=1,settb=AVTB,setpts=PTS-STARTPTS," +
                    "tpad=stop_mode=clone:stop_duration=${numero(durC2)},trim=duration=${numero(durC2)}[v2];" +
                    "[v0][v1]xfade=transition=smoothleft:duration=${numero(overlapFlow)}:offset=${numero(off1)},format=yuv420p[j01];" +
                    "[j01][v2]xfade=transition=slideleft:duration=${numero(overlapFlow)}:offset=${numero(off2)},format=yuv420p[j]"
            }
            2 -> {
                val durC0 = ((total + overlapFlow) / 2.0).coerceAtLeast(1.5)
                val durC1 = (total + overlapFlow - durC0).coerceAtLeast(1.5)
                val offset = (durC0 - overlapFlow).coerceAtLeast(0.5)
                "[0:v]fps=30,scale=1080:1920:force_original_aspect_ratio=increase,crop=1080:1920," +
                    "hue=s=1.06,setsar=1,settb=AVTB,setpts=PTS-STARTPTS," +
                    "tpad=stop_mode=clone:stop_duration=${numero(durC0)},trim=duration=${numero(durC0)}[v0];" +
                    "[1:v]fps=30,scale=1080:1920:force_original_aspect_ratio=increase,crop=1080:1920," +
                    "hue=s=1.06,setsar=1,settb=AVTB,setpts=PTS-STARTPTS," +
                    "tpad=stop_mode=clone:stop_duration=${numero(durC1)},trim=duration=${numero(durC1)}[v1];" +
                    "[v0][v1]xfade=transition=smoothleft:duration=${numero(overlapFlow)}:offset=${numero(offset)},format=yuv420p[j]"
            }
            else -> {
                "[0:v]fps=30,scale=1080:1920:force_original_aspect_ratio=increase,crop=1080:1920," +
                    "hue=s=1.06,setsar=1,setpts=PTS-STARTPTS," +
                    "tpad=stop_mode=clone:stop_duration=${numero(total)},trim=duration=${numero(total)}[j]"
            }
        }
        val filtros = "$filtroVideo;[j]" +
            (if (manterLegendas) "" else "ass=filename=${ass.path}:fontsdir=/system/fonts,") +
            "fade=t=out:st=${numero(total - .22)}:d=0.18[v];" +
            "[${if (manterAudio) 0 else clipes.size}:a]atempo=${numero(tempo)},loudnorm=I=-16:TP=-1.5:LRA=11,aresample=48000,alimiter=limit=0.84:level=false,apad,atrim=duration=${numero(total)}[a]"
        val saida = File(pasta, "video-flow.mp4")
        ffmpeg((listOf("-nostdin", "-y", "-threads", "2") + clipes.flatMap { listOf("-i", it.path) } + (if (manterAudio) emptyList() else listOf("-i", wav.path)) + listOf(
            "-filter_complex_threads", "2", "-filter_complex", filtros,
            "-map", "[v]", "-map", "[a]", "-c:v", "h264_mediacodec", "-pix_fmt", "nv12", "-b:v", "5M",
            "-c:a", "aac", "-b:a", "128k", "-movflags", "+faststart", "-map_metadata", "-1", "-t", numero(total), saida.path)))
        verificarSaida(saida)
        return if (manterAudio) saida else adicionarTrilha(saida, pasta, roteiro)
    }

    /** Trilha animada CC0 segue os tempos reais dos WAVs, sem alterar imagens ou fatos do anúncio. */
    private suspend fun adicionarTrilha(video: File, pasta: File, roteiro: String): File {
        val duracao = duracaoAudio(video)
        val cenas = if (trechos.isNotEmpty()) trechos else {
            val plano = PlanoNarracao.resolver(roteiro)
            plano.mapIndexed { i, cena ->
                TrechoSincronizado(cena.texto, ClimaCena.resolver(cena, i, plano.size), duracao / plano.size)
            }
        }
        val faixas = cenas.map { TrilhaInstrumental.paraClima(it.clima) }
        val duracoes = cenas.map { it.duracaoTotalSeg }.toMutableList()
        duracoes[duracoes.lastIndex] += (duracao - duracoes.sum()).coerceAtLeast(0.0)
        val blocos = TrilhaInstrumental.agruparBlocos(faixas, duracoes)
        // Mantém evidência da direção e da continuidade da música no diretório da montagem.
        File(pasta, "trilha-escolhida.txt").writeText(faixas.first())
        File(pasta, "trilha-cenas.json").writeText(org.json.JSONArray().apply {
            cenas.forEachIndexed { i, cena -> put(org.json.JSONObject().put("clima", cena.clima.codigo)
                .put("faixa", faixas[i]).put("duracao", duracoes[i])) }
        }.toString())
        fun n(v: Double) = String.format(Locale.ROOT, "%.5f", v)
        val audios = blocos.mapIndexed { i, (id, d) ->
            val fonte = File(pasta, "$id.mp3")
            if (!fonte.isFile) contexto.assets.open("musicas/$id.mp3").use { entrada ->
                fonte.outputStream().use(entrada::copyTo)
            }
            val bloco = File(pasta, "trilha-bloco-$i.wav")
            val fade = minOf(.12, d / 4)
            ffmpeg(listOf("-nostdin", "-y", "-stream_loop", "-1", "-i", fonte.path, "-af",
                "loudnorm=I=-25:TP=-6:LRA=7,aresample=48000,aformat=channel_layouts=stereo," +
                    "atrim=duration=${n(d)},asetpts=PTS-STARTPTS,afade=t=in:d=${n(fade)}," +
                    "afade=t=out:st=${n(d - fade)}:d=${n(fade)}",
                "-c:a", "pcm_s16le", bloco.path))
            bloco
        }
        val musica = File(pasta, "trilha-instrumental.wav")
        concatenar(audios, musica, 48000, "stereo")
        val saida = File(pasta, "${video.nameWithoutExtension}-musica.mp4")
        // 0:a contém SOMENTE a voz, antes da música: o ducking nunca usa a mistura final.
        ffmpeg(listOf("-nostdin", "-y", "-threads", "2", "-i", video.path, "-i", musica.path,
            "-filter_complex_threads", "2", "-filter_complex", TrilhaInstrumental.filtro(duracao),
            "-map", "0:v:0", "-map", "[a]", "-c:v", "copy", "-c:a", "aac", "-b:a", "128k", "-ar", "48000", "-ac", "2",
            "-t", n(duracao), "-movflags", "+faststart", "-map_metadata", "-1", saida.path))
        verificarSaida(saida)
        FabricaLog.i("TrilhaInstrumental", "${cenas.size} cenas, ${blocos.size} blocos musicais animados; ducking pela voz isolada.")
        return saida
    }

    private fun duracaoAudio(arquivo: File): Double =
        FFprobeKit.getMediaInformation(arquivo.path).mediaInformation?.duration?.toDoubleOrNull()
            ?.takeIf { it.isFinite() && it > 0 } ?: error("Não foi possível medir o áudio/vídeo.")

    private suspend fun concatenar(arquivos: List<File>, destino: File, taxa: Int, canais: String) {
        val filtros = arquivos.indices.joinToString(";") {
            "[$it:a]aresample=$taxa,aformat=channel_layouts=$canais,asetpts=PTS-STARTPTS[a$it]"
        } + ";" + arquivos.indices.joinToString("") { "[a$it]" } + "concat=n=${arquivos.size}:v=0:a=1[a]"
        ffmpeg(listOf("-nostdin", "-y") + arquivos.flatMap { listOf("-i", it.path) } + listOf(
            "-filter_complex", filtros, "-map", "[a]", "-c:a", "pcm_s16le", "-ar", taxa.toString(), destino.path))
    }

    /** Queima a foto verdadeira no MP4: acompanha o vídeo também fora do aplicativo. */
    suspend fun incorporarProduto(video: File, foto: File, pasta: File): File {
        require(foto.isFile) { "Foto real do produto indisponível. Refaça a preparação do anúncio." }
        val saida = File(pasta, "video-produto.mp4")
        ffmpeg(listOf("-nostdin", "-y", "-threads", "2", "-i", video.path,
            "-loop", "1", "-i", foto.path, "-filter_complex_threads", "2", "-filter_complex",
            "[1:v]scale=300:300:force_original_aspect_ratio=decrease,pad=320:340:(ow-iw)/2:(oh-ih)/2:color=white,setsar=1[p];" +
                "[0:v][p]overlay=40:240:shortest=1[v]",
            "-map", "[v]", "-map", "0:a:0", "-c:v", "h264_mediacodec", "-pix_fmt", "nv12", "-b:v", "5M",
            "-c:a", "copy", "-movflags", "+faststart", "-map_metadata", "-1", saida.path))
        verificarSaida(saida)
        return saida
    }

    companion object {
        fun validarClipeFlow(
            arquivo: File,
            duracaoEsperadaUs: Long? = null,
            proporcaoEsperada: Double? = null,
            duracaoMinUs: Long? = null,
            duracaoMaxUs: Long? = null,
        ) {
            require(arquivo.isFile && arquivo.length() > 0) { "Clipe vazio ou indisponível." }
            val extrator = MediaExtractor()
            try {
                extrator.setDataSource(arquivo.path)
                val f = (0 until extrator.trackCount).map(extrator::getTrackFormat)
                    .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                    ?: error("O arquivo escolhido não contém vídeo.")
                var w = f.getInteger(MediaFormat.KEY_WIDTH); var h = f.getInteger(MediaFormat.KEY_HEIGHT)
                if (f.containsKey(MediaFormat.KEY_ROTATION) && f.getInteger(MediaFormat.KEY_ROTATION) % 180 != 0) {
                    val troca = w; w = h; h = troca
                }
                if (proporcaoEsperada != null) require(w > 0 && h > 0 && kotlin.math.abs(w.toDouble() / h - proporcaoEsperada) <= .01) { "O Gemini não entregou o clipe em 9:16. Confira a geração antes de continuar." }
                require(w > 0 && h > 0) { "Dimensões do vídeo inválidas." }
                val duracaoUs = f.getLong(MediaFormat.KEY_DURATION)
                require(duracaoUs > 0L) { "O vídeo não tem duração válida." }
                if (duracaoEsperadaUs != null) require(kotlin.math.abs(duracaoUs - duracaoEsperadaUs) <= 500_000L) {
                    "O serviço não produziu a duração esperada de ${duracaoEsperadaUs / 1_000_000} segundos para este clipe."
                }
                if (duracaoMinUs != null && duracaoMaxUs != null) require(duracaoUs in duracaoMinUs..duracaoMaxUs) {
                    "O clipe recebido (${"%.1f".format(Locale.ROOT, duracaoUs / 1_000_000.0)}s) está fora da faixa esperada."
                }
            } finally { extrator.release() }
        }
    }

    private suspend fun ffmpeg(args: List<String>) = withTimeout(240_000) {
        suspendCancellableCoroutine<Unit> { c ->
            val sessao = FFmpegKit.executeWithArgumentsAsync(args.toTypedArray()) {
                if (!c.isActive) return@executeWithArgumentsAsync
                if (ReturnCode.isSuccess(it.returnCode)) c.resume(Unit)
                else c.resumeWithException(IllegalStateException("FFmpeg falhou (${it.returnCode}). " +
                    it.output.orEmpty().takeLast(1200).trim()))
            }
            c.invokeOnCancellation { FFmpegKit.cancel(sessao.sessionId) }
        }
    }

    private suspend fun narrar(texto: String, destino: File, cenas: List<CenaNarracao>) {
        LinguagemProduto.exigirSemAvaliacao(texto)
        val plano = PlanoNarracao.resolver(texto, cenas)
        val escolha = ConfigVoz(contexto).obter()
        val originais = plano.indices.map { File(destino.parentFile, "voz-original-$it.wav") }
        // Todo o Kokoro é encerrado antes da primeira chamada ao FFmpeg.
        Narrador.comSessao(contexto, escolha) { narrador ->
            plano.forEachIndexed { i, cena ->
                narrador.narrar(cena.texto, originais[i], escolha.paraCena(i, ClimaCena.resolver(cena, i, plano.size)))
            }
        }
        prepararNarracao(plano, originais, destino)
    }

    internal suspend fun prepararNarracao(plano: List<CenaNarracao>, originais: List<File>, destino: File) {
        require(plano.isNotEmpty() && plano.size == originais.size && originais.all(File::isFile))
        val ativos = originais.mapIndexed { i, original ->
            File(destino.parentFile, "voz-cena-$i.wav").also { ativo ->
                // Compacta pausas entre trechos; o último conserva seu silêncio final natural.
                val finalTrecho = if (i == plano.lastIndex) "" else
                    ",areverse,silenceremove=start_periods=1:start_duration=0.03:start_threshold=-48dB,areverse,apad=pad_dur=0.12"
                ffmpeg(listOf("-nostdin", "-y", "-i", original.path, "-af",
                    "silenceremove=start_periods=1:start_duration=0.02:start_threshold=-48dB$finalTrecho",
                    "-ar", "24000", "-ac", "1", "-c:a", "pcm_s16le", ativo.path))
            }
        }
        trechos = ativos.mapIndexed { i, f ->
            val durTotal = duracaoAudio(f)
            val env = SincronizadorLegendaVoz.analisarWav(f)
            val pausaFinal = if (i == plano.lastIndex) 0.0 else 0.12
            val inicioFala = env?.inicioFalaSeg ?: 0.0
            val fimFala = env?.fimFalaSeg ?: (durTotal - pausaFinal).coerceAtLeast(inicioFala + 0.10)
            TrechoSincronizado(
                texto = plano[i].texto,
                clima = ClimaCena.resolver(plano[i], i, plano.size),
                duracaoTotalSeg = durTotal,
                inicioFalaSeg = inicioFala,
                fimFalaSeg = fimFala,
                pausasInternasSeg = env?.pausasInternasSeg.orEmpty(),
            )
        }
        concatenar(ativos, destino, 24000, "mono")
    }

    private fun verificarSaida(arquivo: File) {
        val extrator = MediaExtractor()
        try {
            extrator.setDataSource(arquivo.path)
            val formatos = (0 until extrator.trackCount).map(extrator::getTrackFormat)
            val video = formatos.single { it.getString(MediaFormat.KEY_MIME) == "video/avc" }
            check(video.getInteger(MediaFormat.KEY_WIDTH) == 1080 && video.getInteger(MediaFormat.KEY_HEIGHT) == 1920)
            check(video.getLong(MediaFormat.KEY_DURATION) >= 10_000_000L) { "O vídeo final precisa ter pelo menos 10 segundos." }
            check(formatos.any { it.getString(MediaFormat.KEY_MIME) == "audio/mp4a-latm" })
        } finally {
            extrator.release()
        }
    }

    fun exportar(arquivo: File, nome: String): Uri {
        val cr = contexto.contentResolver
        val colecao = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val rel = "${Environment.DIRECTORY_MOVIES}/FabricaAfiliados/"
        runCatching {
            val baseSemExt = nome.substringBeforeLast('.')
            val ext = nome.substringAfterLast('.', "mp4")
            cr.query(
                colecao,
                arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
                "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME}=?",
                arrayOf(rel, contexto.packageName),
                null,
            )?.use { cur ->
                val duplicatas = mutableListOf<Uri>()
                while (cur.moveToNext()) {
                    val disp = cur.getString(1).orEmpty()
                    if (disp.equals(nome, true) ||
                        (disp.startsWith("$baseSemExt (", true) && disp.endsWith(").$ext", true))
                    ) {
                        duplicatas += android.content.ContentUris.withAppendedId(colecao, cur.getLong(0))
                    }
                }
                duplicatas.forEach { runCatching { cr.delete(it, null, null) } }
            }
        }
        val valores = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, nome)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, rel)
            put(MediaStore.Video.Media.IS_PENDING, 1)
            put(MediaStore.Video.Media.OWNER_PACKAGE_NAME, contexto.packageName)
        }
        val uri = cr.insert(colecao, valores)
            ?: error("O Android não criou o arquivo na galeria.")
        try {
            arquivo.inputStream().use { entrada -> requireNotNull(cr.openOutputStream(uri)).use { saida -> entrada.copyTo(saida) } }
            check(cr.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null) == 1)
            FabricaLog.i("VideoRenderEngine", "Vídeo exportado para galeria: $uri (package=${contexto.packageName})")
            return uri
        } catch (e: Exception) {
            cr.delete(uri, null, null)
            throw e
        }
    }

    fun hash(arquivo: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        arquivo.inputStream().use { entrada ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val n = entrada.read(buffer)
                if (n < 0) break
                md.update(buffer, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
}
