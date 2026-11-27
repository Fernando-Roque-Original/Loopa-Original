package br.fabricaafiliados.autonomo

import android.app.ActivityManager
import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.Closeable
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Uma sessão por montagem: carrega o modelo uma vez e libera antes de codificar o vídeo. */
internal class Narrador private constructor(private val c: Context, val escolha: EscolhaVoz = ConfigVoz(c).obter()) : Closeable {
    private var kokoro: OfflineTts? = null

    suspend fun narrar(texto: String, destino: File, cena: EscolhaVoz = escolha.paraCena(0)) {
        require(texto.isNotBlank() && texto.length <= 2000) { "Use um texto de 1 a 2000 caracteres por trecho." }
        currentCoroutineContext().ensureActive()
        destino.parentFile?.mkdirs()
        if (cena.voz == VozNarracao.ANDROID || ehDispositivoMemoriaRestrita(c)) {
            if (cena.voz != VozNarracao.ANDROID) {
                FabricaLog.i("Narrador", "Dispositivo com RAM restrita (<= 3,1 GB); usando voz do Android para evitar OOM.")
            }
            narrarAndroid(texto, destino, cena.velocidade)
            return
        }
        try {
            withContext(Dispatchers.IO) {
                // eSpeak usa estado global; serializa sessões também durante inicialização/liberação.
                run {
                    currentCoroutineContext().ensureActive()
                    val motor = kokoro ?: run {
                        val pasta = ModelosKokoro.preparar(c)
                        OfflineTts(config = OfflineTtsConfig(model = OfflineTtsModelConfig(
                            kokoro = OfflineTtsKokoroModelConfig(model = File(pasta, "model.onnx").path,
                                voices = File(pasta, "voices.bin").path, tokens = File(pasta, "tokens.txt").path,
                                dataDir = File(pasta, "espeak-ng-data").path, lang = "pt-br"),
                            numThreads = 2, debug = false, provider = "cpu"), maxNumSentences = 1)).also {
                            if (it.sampleRate() != 24000 || it.numSpeakers() <= 43) {
                                it.release(); error("Pacote de vozes Kokoro incompatível.")
                            }
                            kokoro = it
                        }
                    }
                    val contexto = currentCoroutineContext()
                    val audio = motor.generateWithCallback(texto, requireNotNull(cena.voz.speaker), cena.velocidade) {
                        if (contexto.isActive) 1 else 0
                    }
                    contexto.ensureActive()
                    check(audio.sampleRate == 24000 && audio.samples.isNotEmpty() && audio.samples.all { it.isFinite() }) {
                        "A voz ${escolha.voz.rotulo} não produziu áudio válido."
                    }
                    val tmp = File(destino.parentFile, "${destino.name}.${UUID.randomUUID()}.tmp")
                    try {
                        check(audio.save(tmp.path) && tmp.length() > 44) { "Não foi possível salvar a narração." }
                        contexto.ensureActive()
                        check(tmp.renameTo(destino)) { "Não foi possível guardar a narração." }
                    } finally { tmp.delete() }
                }
            }
        } catch (oom: OutOfMemoryError) {
            close()
            FabricaLog.w("Narrador", "Memória insuficiente no Kokoro (${oom.message}); alternando para voz offline do Android.")
            narrarAndroid(texto, destino, cena.velocidade)
        }
    }

    override fun close() { kokoro?.release(); kokoro = null }

    private suspend fun narrarAndroid(texto: String, destino: File, velocidade: Float) = withTimeout(90_000) {
        val pronto = CompletableDeferred<Int>()
        val tts = withContext(Dispatchers.Main) { TextToSpeech(c.applicationContext) { pronto.complete(it) } }
        try {
            check(pronto.await() == TextToSpeech.SUCCESS) { "O motor de voz do Android não iniciou." }
            val voz = tts.voices.orEmpty().filter { it.locale.language == "pt" && it.locale.country == "BR" &&
                !it.isNetworkConnectionRequired && "notInstalled" !in it.features }.maxByOrNull { it.quality }
                ?: error("Instale uma voz offline em português (Brasil) nas configurações de voz do Android.")
            check(tts.setVoice(voz) == TextToSpeech.SUCCESS)
            tts.setSpeechRate(velocidade)
            suspendCancellableCoroutine<Unit> { cont ->
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) { if (cont.isActive) cont.resume(Unit) }
                    @Deprecated("Compatibilidade")
                    override fun onError(utteranceId: String?) {
                        if (cont.isActive) cont.resumeWithException(IllegalStateException("Falha na síntese de voz PT-BR."))
                    }
                })
                if (tts.synthesizeToFile(texto, null, destino, UUID.randomUUID().toString()) != TextToSpeech.SUCCESS && cont.isActive)
                    cont.resumeWithException(IllegalStateException("O Android recusou a síntese de voz."))
                cont.invokeOnCancellation { tts.stop() }
            }
            check(destino.isFile && destino.length() > 44) { "A voz não produziu áudio." }
        } finally { tts.shutdown() }
    }

    companion object {
        // Protege aparelhos de 2–3 GB (ex: Galaxy A20), mantendo Dora/Alex ativas em 4 GB+ (ex: Redmi Note 8).
        private const val LIMITE_RAM_RESTRITA_BYTES = 3_100L * 1024L * 1024L
        private val travaMotor = Mutex()

        internal fun ehDispositivoMemoriaRestrita(c: Context): Boolean = runCatching {
            val am = c.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            am.isLowRamDevice || (info.totalMem > 0L && info.totalMem <= LIMITE_RAM_RESTRITA_BYTES)
        }.getOrDefault(false)

        /** eSpeak tem estado global: nunca há dois modelos vivos, incluindo prévias. */
        suspend fun <T> comSessao(c: Context, escolha: EscolhaVoz = ConfigVoz(c).obter(),
            bloco: suspend (Narrador) -> T): T = travaMotor.withLock {
            withContext(Dispatchers.IO) { Narrador(c.applicationContext, escolha).use { bloco(it) } }
        }
    }
}

/** Instala os dados empacotados em área privada, verificando hashes e publicando a pasta só ao concluir. */
internal object ModelosKokoro {
    private val trava = Mutex()
    suspend fun preparar(c: Context): File = trava.withLock {
        val manifestBytes = c.assets.open("kokoro/manifest.json").use { it.readBytes() }
        val manifest = JSONObject(manifestBytes.toString(Charsets.UTF_8))
        val arquivos = manifest.getJSONArray("arquivos")
        val raiz = File(c.noBackupFilesDir, "vozes").apply { mkdirs() }
        val pasta = File(raiz, "kokoro-${hash(manifestBytes).take(16)}")
        if (pasta.isDirectory && File(pasta, "pronto").isFile && (0 until arquivos.length()).all {
                val item = arquivos.getJSONObject(it)
                File(pasta, item.getString("nome")).length() == item.getLong("bytes")
            }) return@withLock pasta
        pasta.deleteRecursively()
        val tmp = File(raiz, ".instalando-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            for (i in 0 until arquivos.length()) {
                currentCoroutineContext().ensureActive()
                val item = arquivos.getJSONObject(i)
                val nome = item.getString("nome")
                val destino = File(tmp, nome)
                check(destino.canonicalPath.startsWith(tmp.canonicalPath + File.separator))
                destino.parentFile!!.mkdirs()
                val md = MessageDigest.getInstance("SHA-256")
                c.assets.open("kokoro/$nome").use { entrada -> destino.outputStream().use { saida ->
                    val b = ByteArray(65536)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = entrada.read(b); if (n < 0) break
                        saida.write(b, 0, n); md.update(b, 0, n)
                    }
                } }
                check(destino.length() == item.getLong("bytes") && hex(md.digest()) == item.getString("sha256")) {
                    "Dados de voz inválidos. Reinstale o aplicativo para recuperar Dora e Alex."
                }
            }
            File(tmp, "pronto").writeText("1")
            check(tmp.renameTo(pasta)) { "Não foi possível preparar as vozes offline." }
            pasta
        } finally { tmp.deleteRecursively() }
    }
    private fun hash(bytes: ByteArray) = hex(MessageDigest.getInstance("SHA-256").digest(bytes))
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 255) }
}
