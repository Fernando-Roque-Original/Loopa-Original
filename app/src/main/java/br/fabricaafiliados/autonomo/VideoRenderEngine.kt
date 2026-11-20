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
        val tempo = duracao / 9.65
        require(tempo in 0.75..1.35) { "O roteiro não cabe em 9 a 10 segundos com a voz configurada." }

        val saida = File(pasta, "video.mp4")
        val legenda = File(pasta, "legenda.ass").apply { writeText(legendas(roteiro)) }
        val framesTotais = 290
        val filtros = imagens.indices.joinToString(";") { i ->
            val frames = framesTotais / imagens.size + if (i < framesTotais % imagens.size) 1 else 0
            "[$i:v]scale=2160:3840:force_original_aspect_ratio=decrease,pad=2160:3840:(ow-iw)/2:(oh-ih)/2:color=black," +
                "setsar=1,zoompan=z='1+0.045*on/$frames':x='iw/2-iw/zoom/2':y='ih/2-ih/zoom/2':" +
                "d=$frames:s=1080x1920:fps=30,format=yuv420p[v$i]"
        }
        val fontes = imagens.indices.joinToString("") { "[v$it]" }
        val caminhoAss = legenda.path.also { require(it.matches(Regex("[a-zA-Z0-9/_.-]+"))) }
        val grafico = "$filtros;${fontes}concat=n=${imagens.size}:v=1:a=0[junto];" +
            "[junto]ass=filename=$caminhoAss:fontsdir=/system/fonts[v];" +
            "[${imagens.size}:a]atempo=${String.format(Locale.ROOT, "%.5f", tempo)}," +
            "loudnorm=I=-16:TP=-1.5:LRA=11,aresample=48000[a]"
        val args = buildList {
            addAll(listOf("-nostdin", "-y", "-threads", "2"))
            imagens.forEach { addAll(listOf("-i", it.path)) }
            addAll(listOf("-i", semSilencio.path, "-filter_complex_threads", "2", "-filter_complex", grafico,
                "-map", "[v]", "-map", "[a]", "-c:v", "h264_mediacodec", "-pix_fmt", "nv12",
                "-b:v", "5M", "-r", "30", "-c:a", "aac", "-b:a", "128k", "-movflags", "+faststart",
                "-map_metadata", "-1", "-t", "9.67", saida.path))
        }
        ffmpeg(args)
        verificarSaida(saida)
        return saida
    }

    suspend fun montarClipesFlow(clipes: List<File>, roteiro: String, pasta: File): File {
        require(clipes.size in 1..2)
        clipes.forEach(::validarClipeFlow)
        val vozOriginal = File(pasta, "fala-flow-original.wav")
        narrar(roteiro, vozOriginal)
        val wav = File(pasta, "fala-flow.wav")
        ffmpeg(listOf("-nostdin", "-y", "-i", vozOriginal.path, "-af",
            "silenceremove=start_periods=1:start_duration=0.03:start_threshold=-48dB", "-c:a", "pcm_s16le", wav.path))
        val duracao = FFprobeKit.getMediaInformation(wav.path).mediaInformation?.duration?.toDoubleOrNull()
            ?: error("A voz não produziu áudio utilizável.")
        val total = if (clipes.size == 1) 10.0 else duracao.coerceIn(9.67, 15.97)
        val tempo = duracao / total
        require(tempo in .5..1.5) { "O roteiro é longo demais para os clipes. Gere um roteiro mais curto." }
        fun numero(n: Double) = String.format(Locale.ROOT, "%.5f", n)
        val ass = File(pasta, "flow.ass").apply { writeText(legendas(roteiro, (total * 100).toInt(), fechamento = true)) }
        val filtros = clipes.indices.joinToString(";") { i ->
            "[$i:v]fps=30,scale=1080:1920:force_original_aspect_ratio=increase,crop=1080:1920," +
                "setsar=1,setpts=PTS-STARTPTS,tpad=stop_mode=clone:stop_duration=16,trim=duration=${numero(total / clipes.size)}[v$i]"
        } + ";" + clipes.indices.joinToString("") { "[v$it]" } + "concat=n=${clipes.size}:v=1:a=0[j];[j]ass=filename=${ass.path}:fontsdir=/system/fonts,fade=t=out:st=${numero(total - .22)}:d=0.18[v];" +
            "[${clipes.size}:a]atempo=${numero(tempo)},loudnorm=I=-16:TP=-1.5:LRA=11,apad,atrim=duration=${numero(total)}[a]"
        val saida = File(pasta, "video-flow.mp4")
        ffmpeg((listOf("-nostdin", "-y", "-threads", "2") + clipes.flatMap { listOf("-i", it.path) } + listOf(
            "-i", wav.path, "-filter_complex_threads", "2", "-filter_complex", filtros,
            "-map", "[v]", "-map", "[a]", "-c:v", "h264_mediacodec", "-pix_fmt", "nv12", "-b:v", "5M",
            "-c:a", "aac", "-b:a", "128k", "-movflags", "+faststart", "-map_metadata", "-1", "-t", numero(total), saida.path)))
        verificarSaida(saida, 16_250_000L)
        return saida
    }

    companion object {
        fun validarClipeFlow(arquivo: File, duracaoEsperadaUs: Long? = null, proporcaoEsperada: Double? = null) {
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
                require(w > 0 && h > 0 && w.toDouble() / h in .48.. .65) { "Gere o clipe no Flow em vertical 9:16." }
                require(f.getLong(MediaFormat.KEY_DURATION) in 3_000_000L..60_000_000L) { "Escolha um clipe de 3 a 60 segundos." }
                if (duracaoEsperadaUs != null) require(kotlin.math.abs(f.getLong(MediaFormat.KEY_DURATION) - duracaoEsperadaUs) <= 500_000L) {
                    "O serviço não produziu a duração esperada de ${duracaoEsperadaUs / 1_000_000} segundos para este clipe."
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

    private fun legendas(roteiro: String, centesimos: Int = 965, fechamento: Boolean = false): String {
        val termos = roteiro.replace(Regex("[{}\\\\]"), "").split(Regex("\\s+")).filter(String::isNotBlank)
        val blocos = termos.chunked(4)
        return buildString {
            appendLine("[Script Info]\nScriptType: v4.00+\nPlayResX: 1080\nPlayResY: 1920\nWrapStyle: 0")
            appendLine("[V4+ Styles]")
            appendLine("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding")
            appendLine("Style: Default,Roboto,64,&H00FFFFFF,&H0000FFFF,&H00111111,&H60000000,-1,0,0,0,100,100,0,0,1,4,0,2,90,90,335,1")
            appendLine("[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text")
            blocos.forEachIndexed { i, palavras ->
                val inicio = i * centesimos / blocos.size
                val fim = (i + 1) * centesimos / blocos.size
                appendLine("Dialogue: 0,${assTempo(inicio)},${assTempo(fim)},Default,,0,0,0,,{\\fad(70,70)}${palavras.joinToString(" ")}")
            }
            if (fechamento) {
                val inicio = centesimos * 7 / 10
                val fim = centesimos - 22
                appendLine("Dialogue: 1,${assTempo(inicio)},${assTempo(fim)},Default,,0,0,0,,{\\an5\\pos(540,960)\\fs80\\b1\\fad(80,80)}CONFIRA JÁ")
            }
        }
    }

    private fun assTempo(cent: Int) = String.format(Locale.ROOT, "0:00:%02d.%02d", cent / 100, cent % 100)

    private fun verificarSaida(arquivo: File, duracaoMaxima: Long = 11_000_000L) {
        val extrator = MediaExtractor()
        try {
            extrator.setDataSource(arquivo.path)
            val formatos = (0 until extrator.trackCount).map(extrator::getTrackFormat)
            val video = formatos.single { it.getString(MediaFormat.KEY_MIME) == "video/avc" }
            check(video.getInteger(MediaFormat.KEY_WIDTH) == 1080 && video.getInteger(MediaFormat.KEY_HEIGHT) == 1920)
            check(video.getLong(MediaFormat.KEY_DURATION) in 9_000_000L..duracaoMaxima)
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
