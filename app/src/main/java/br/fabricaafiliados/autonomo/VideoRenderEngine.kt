package br.fabricaafiliados.autonomo

import android.content.ContentValues
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class VideoRenderEngine(private val contexto: Context) {
    suspend fun renderizar(imagens: List<File>, roteiro: String, pasta: File): File {
        VolumeAutomacao.zerar(contexto)
        val wav = File(pasta, "fala.wav")
        narrar(roteiro, wav)
        return renderizarComAudio(imagens, roteiro, wav, pasta)
    }

    internal suspend fun renderizarComAudio(imagens: List<File>, roteiro: String, wav: File, pasta: File): File {
        require(imagens.size in 1..3 && imagens.all(File::isFile))
        val semSilencio = File(pasta, "fala-ativa.wav")
        ffmpeg(listOf("-nostdin", "-y", "-i", wav.path, "-af",
            "silenceremove=start_periods=1:start_duration=0.03:start_threshold=-48dB," +
                "areverse,silenceremove=start_periods=1:start_duration=0.05:start_threshold=-48dB,areverse",
            "-c:a", "pcm_s16le", semSilencio.path))
        val duracao = FFprobeKit.getMediaInformation(semSilencio.path).mediaInformation?.duration?.toDoubleOrNull()
            ?: error("A voz não produziu áudio utilizável.")
        val plano = PlanejamentoAudioLocal.calcular(duracao)
        val total = plano.duracaoTotalSeg
        val tempo = plano.tempoAudio
        val totalStr = String.format(Locale.ROOT, "%.2f", total)

        val saida = File(pasta, "video.mp4")
        val legenda = File(pasta, "legenda.ass").apply {
            writeText(
                LegendasAss.gerar(
                    roteiro = roteiro,
                    centesimosLegenda = (plano.duracaoFalaFinalSeg * 100).toInt(),
                    fechamento = true,
                    centesimosVideo = (total * 100).toInt(),
                )
            )
        }
        val caminhoAss = legenda.path.also { require(it.matches(Regex("[a-zA-Z0-9/_.-]+"))) }
        val camadas = MotionDesignLocal.prepararCamadas(imagens, pasta)
        val transicao = if (imagens.size > 1) 0.42 else 0.0
        val duracaoSlide = (total + transicao * (imagens.size - 1)) / imagens.size
        val duracaoSlideStr = String.format(Locale.ROOT, "%.3f", duracaoSlide + 0.10)
        val grafico = MotionDesignLocal.montarFiltroGrafico(
            quantidadeSlides = imagens.size,
            duracaoSlideSeg = duracaoSlide,
            transicaoSeg = transicao,
            caminhoAss = caminhoAss,
            tempoAudio = tempo,
            duracaoTotalSeg = total,
        )
        val args = buildList {
            addAll(listOf("-nostdin", "-y", "-threads", "2"))
            camadas.slides.forEach { slide ->
                addAll(listOf("-loop", "1", "-framerate", "30", "-t", duracaoSlideStr, "-i", slide.fundo.path))
                addAll(listOf("-loop", "1", "-framerate", "30", "-t", duracaoSlideStr, "-i", slide.card.path))
            }
            addAll(listOf("-loop", "1", "-framerate", "30", "-t", duracaoSlideStr, "-i", camadas.brilho.path))
            addAll(listOf("-i", semSilencio.path, "-filter_complex_threads", "2", "-filter_complex", grafico,
                "-map", "[v]", "-map", "[a]", "-c:v", "h264_mediacodec", "-pix_fmt", "nv12",
                "-b:v", "5M", "-r", "30", "-c:a", "aac", "-b:a", "128k", "-movflags", "+faststart",
                "-map_metadata", "-1", "-t", totalStr, saida.path))
        }
        ffmpeg(args)
        verificarSaida(saida)
        return adicionarTrilha(saida, pasta)
    }

    suspend fun montarClipesFlow(clipes: List<File>, roteiro: String, pasta: File, manterAudio: Boolean = false, manterLegendas: Boolean = false): File {
        require(clipes.size in 1..2)
        clipes.forEach { validarClipeFlow(it) }
        val wav = File(pasta, "fala-flow.wav")
        val duracaoFonte = clipes.sumOf { FFprobeKit.getMediaInformation(it.path).mediaInformation?.duration?.toDoubleOrNull()
            ?: error("Não foi possível medir o vídeo.") }
        val duracao: Double
        if (manterAudio) {
            check(clipes.size == 1 && FFprobeKit.getMediaInformation(clipes.single().path).mediaInformation?.streams?.any {
                it.type == "audio"
            } == true) { "O vídeo escolhido não tem áudio. Desmarque a opção de locução pronta." }
            duracao = duracaoFonte
        } else {
            val vozOriginal = File(pasta, "fala-flow-original.wav")
            narrar(roteiro, vozOriginal)
            ffmpeg(listOf("-nostdin", "-y", "-i", vozOriginal.path, "-af",
                "silenceremove=start_periods=1:start_duration=0.03:start_threshold=-48dB", "-c:a", "pcm_s16le", wav.path))
            duracao = FFprobeKit.getMediaInformation(wav.path).mediaInformation?.duration?.toDoubleOrNull()
                ?: error("A voz não produziu áudio utilizável.")
        }
        val total = maxOf(10.1, duracaoFonte, duracao + if (manterAudio) 0.0 else 0.15)
        val tempo = 1.0
        fun numero(n: Double) = String.format(Locale.ROOT, "%.5f", n)
        val duracaoFalaFinal = (duracao / tempo).coerceAtMost(total)
        val ass = File(pasta, "flow.ass").apply {
            writeText(
                LegendasAss.gerar(
                    roteiro = roteiro,
                    centesimosLegenda = (duracaoFalaFinal * 100).toInt(),
                    fechamento = true,
                    centesimosVideo = (total * 100).toInt(),
                )
            )
        }
        val filtros = clipes.indices.joinToString(";") { i ->
            "[$i:v]fps=30,scale=1080:1920:force_original_aspect_ratio=increase,crop=1080:1920," +
                "setsar=1,setpts=PTS-STARTPTS,tpad=stop_mode=clone:stop_duration=${numero(total)},trim=duration=${numero(total / clipes.size)}[v$i]"
        } + ";" + clipes.indices.joinToString("") { "[v$it]" } + "concat=n=${clipes.size}:v=1:a=0[j];[j]" +
            (if (manterLegendas) "" else "ass=filename=${ass.path}:fontsdir=/system/fonts,") +
            "fade=t=out:st=${numero(total - .22)}:d=0.18[v];" +
            "[${if (manterAudio) 0 else clipes.size}:a]atempo=${numero(tempo)},loudnorm=I=-16:TP=-1.5:LRA=11,apad,atrim=duration=${numero(total)}[a]"
        val saida = File(pasta, "video-flow.mp4")
        ffmpeg((listOf("-nostdin", "-y", "-threads", "2") + clipes.flatMap { listOf("-i", it.path) } + (if (manterAudio) emptyList() else listOf("-i", wav.path)) + listOf(
            "-filter_complex_threads", "2", "-filter_complex", filtros,
            "-map", "[v]", "-map", "[a]", "-c:v", "h264_mediacodec", "-pix_fmt", "nv12", "-b:v", "5M",
            "-c:a", "aac", "-b:a", "128k", "-movflags", "+faststart", "-map_metadata", "-1", "-t", numero(total), saida.path)))
        verificarSaida(saida)
        return if (manterAudio) saida else adicionarTrilha(saida, pasta)
    }

    /** Escolha persistida por montagem: retomar uma renderização não troca a trilha. */
    private suspend fun adicionarTrilha(video: File, pasta: File): File {
        val escolha = File(pasta, "trilha-escolhida.txt")
        val id = synchronized(TRAVA_TRILHA) {
            val anterior = escolha.takeIf(File::isFile)?.readText()?.trim()
            if (anterior in TrilhaInstrumental.faixas) requireNotNull(anterior) else {
                val prefs = contexto.getSharedPreferences("trilha_instrumental", Context.MODE_PRIVATE)
                TrilhaInstrumental.escolher(prefs.getString("ultima", null)).also {
                    escolha.writeText(it)
                    check(prefs.edit().putString("ultima", it).commit()) { "Não foi possível guardar a escolha da música." }
                }
            }
        }
        val musica = File(pasta, "trilha-instrumental.mp3")
        contexto.assets.open("musicas/$id.mp3").use { entrada -> musica.outputStream().use(entrada::copyTo) }
        val duracao = FFprobeKit.getMediaInformation(video.path).mediaInformation?.duration?.toDoubleOrNull()
            ?: error("Não foi possível medir o vídeo para adicionar a trilha.")
        val saida = File(pasta, "${video.nameWithoutExtension}-musica.mp4")
        ffmpeg(listOf("-nostdin", "-y", "-threads", "2", "-i", video.path, "-stream_loop", "-1", "-i", musica.path,
            "-filter_complex_threads", "2", "-filter_complex", TrilhaInstrumental.filtro(duracao),
            "-map", "0:v:0", "-map", "[a]", "-c:v", "copy", "-c:a", "aac", "-b:a", "128k", "-ar", "48000", "-ac", "2",
            "-t", String.format(Locale.ROOT, "%.5f", duracao), "-movflags", "+faststart", "-map_metadata", "-1", saida.path))
        verificarSaida(saida)
        FabricaLog.i("TrilhaInstrumental", "Música instrumental CC0: $id; cama -34 LUFS com redução durante a voz.")
        return saida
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
        private val TRAVA_TRILHA = Any()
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

    private suspend fun narrar(texto: String, destino: File) = withTimeout(45_000) {
        suspendCancellableCoroutine<Unit> { c ->
            var engine: TextToSpeech? = null
            engine = TextToSpeech(contexto.applicationContext) { status ->
                val tts = engine ?: return@TextToSpeech
                if (!c.isActive) { tts.shutdown(); return@TextToSpeech }
                val voz = tts.voices.orEmpty().filter { it.locale.language == "pt" && it.locale.country == "BR" &&
                    !it.isNetworkConnectionRequired && "notInstalled" !in it.features }.maxByOrNull { it.quality }
                if (status != TextToSpeech.SUCCESS || voz == null || tts.setVoice(voz) != TextToSpeech.SUCCESS) {
                    tts.shutdown()
                    c.resumeWithException(IllegalStateException("Instale uma voz offline em português (Brasil) no Android."))
                    return@TextToSpeech
                }
                val id = UUID.randomUUID().toString()
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) {
                        tts.shutdown()
                        if (c.isActive) c.resume(Unit)
                    }
                    @Deprecated("Callback de compatibilidade")
                    override fun onError(utteranceId: String?) {
                        tts.shutdown()
                        if (c.isActive) c.resumeWithException(IllegalStateException("O Android não sintetizou a voz."))
                    }
                })
                if (tts.synthesizeToFile(texto, null, destino, id) != TextToSpeech.SUCCESS) {
                    tts.shutdown()
                    if (c.isActive) c.resumeWithException(IllegalStateException("Falha ao iniciar a narração."))
                }
            }
            c.invokeOnCancellation { engine?.shutdown() }
        }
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
        val valores = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, nome)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/FabricaAfiliados/")
            put(MediaStore.Video.Media.IS_PENDING, 1)
            put(MediaStore.Video.Media.OWNER_PACKAGE_NAME, contexto.packageName)
        }
        val uri = cr.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), valores)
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
