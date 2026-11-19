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

    private fun legendas(roteiro: String): String {
        val termos = roteiro.replace(Regex("[{}\\\\]"), "").split(Regex("\\s+")).filter(String::isNotBlank)
        val blocos = termos.chunked(4)
        return buildString {
            appendLine("[Script Info]\nScriptType: v4.00+\nPlayResX: 1080\nPlayResY: 1920\nWrapStyle: 0")
            appendLine("[V4+ Styles]")
            appendLine("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding")
            appendLine("Style: Default,Roboto,64,&H00FFFFFF,&H0000FFFF,&H00111111,&H60000000,-1,0,0,0,100,100,0,0,1,4,0,2,90,90,335,1")
            appendLine("[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text")
            blocos.forEachIndexed { i, palavras ->
                val inicio = i * 965 / blocos.size
                val fim = (i + 1) * 965 / blocos.size
                appendLine("Dialogue: 0,${assTempo(inicio)},${assTempo(fim)},Default,,0,0,0,,{\\fad(70,70)}${palavras.joinToString(" ")}")
            }
        }
    }

    private fun assTempo(cent: Int) = String.format(Locale.ROOT, "0:00:%02d.%02d", cent / 100, cent % 100)

    private fun verificarSaida(arquivo: File) {
        val extrator = MediaExtractor()
        try {
            extrator.setDataSource(arquivo.path)
            val formatos = (0 until extrator.trackCount).map(extrator::getTrackFormat)
            val video = formatos.single { it.getString(MediaFormat.KEY_MIME) == "video/avc" }
            check(video.getInteger(MediaFormat.KEY_WIDTH) == 1080 && video.getInteger(MediaFormat.KEY_HEIGHT) == 1920)
            check(video.getLong(MediaFormat.KEY_DURATION) in 9_000_000L..11_000_000L)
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
