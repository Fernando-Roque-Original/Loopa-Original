package br.fabricaafiliados.autonomo

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

internal data class PalavraWhisper(
    val palavra: String,
    val inicioSeg: Double,
    val fimSeg: Double,
)

internal data class TranscricaoWhisper(
    val texto: String,
    val idioma: String?,
    val duracaoSeg: Double,
    val palavras: List<PalavraWhisper>,
)

internal data class ParecerAuditoriaVoz(
    val aprovado: Boolean,
    val motivo: String,
    val textoTranscrito: String = "",
    val coberturaRoteiro: Double = 0.0,
    val ctaDetectado: Boolean = false,
    val idiomaDetectado: String? = null,
    val duracaoFalaSeg: Double = 0.0,
)

internal data class JanelaFalaWhisper(
    val inicioCorteSeg: Double,
    val fimCorteSeg: Double,
)

/**
 * Cliente Groq Whisper (`whisper-large-v3-turbo`) reaproveitando a chave já salva
 * no slot [SlotIa.GROQ] via [ProvedoresIa].
 */
internal object GroqWhisper {
    const val ENDPOINT = "https://api.groq.com/openai/v1/audio/transcriptions"
    const val MODELO = "whisper-large-v3-turbo"

    private val HTTP = OkHttpClient.Builder()
        .followRedirects(false)
        .callTimeout(35, TimeUnit.SECONDS)
        .build()

    fun chaveGroq(c: Context): String? {
        val perfil = ProvedoresIa.perfil(c, SlotIa.GROQ) ?: return null
        return runCatching { Segredos(c).ler(perfil.alias) }
            .getOrNull()
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }

    fun transcrever(c: Context, arquivoAudio: File): TranscricaoWhisper? {
        if (!arquivoAudio.isFile || arquivoAudio.length() <= 64L) return null
        val token = chaveGroq(c) ?: return null
        val inicioMs = System.currentTimeMillis()
        return try {
            val mime = when (arquivoAudio.extension.lowercase(Locale.ROOT)) {
                "mp3" -> "audio/mpeg"
                "m4a", "mp4" -> "audio/mp4"
                "ogg" -> "audio/ogg"
                "flac" -> "audio/flac"
                else -> "audio/wav"
            }
            val corpo = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", arquivoAudio.name, arquivoAudio.asRequestBody(mime.toMediaType()))
                .addFormDataPart("model", MODELO)
                .addFormDataPart("language", "pt")
                .addFormDataPart("response_format", "verbose_json")
                .addFormDataPart("timestamp_granularities[]", "word")
                .build()
            val req = Request.Builder()
                .url(ENDPOINT)
                .header("Authorization", "Bearer $token")
                .post(corpo)
                .build()
            val json = HTTP.newCall(req).execute().use { r ->
                check(r.isSuccessful) { "Groq Whisper retornou HTTP ${r.code}." }
                JSONObject(requireNotNull(r.body).lerAte(1024 * 1024).decodeToString())
            }
            parsearVerboseJson(json).also { t ->
                FabricaLog.i(
                    "GroqWhisper",
                    "Transcrição concluída em ${System.currentTimeMillis() - inicioMs}ms " +
                        "(${t.palavras.size} palavras, idioma=${t.idioma ?: "?"}, dur=${"%.2f".format(Locale.ROOT, t.duracaoSeg)}s)"
                )
            }
        } catch (e: Exception) {
            FabricaLog.w("GroqWhisper", "Transcrição Whisper indisponível: ${e.message}")
            null
        }
    }

    internal fun parsearVerboseJson(json: JSONObject): TranscricaoWhisper {
        val texto = json.optString("text", "").trim()
        val idioma = json.optString("language", "").trim().takeIf { it.isNotBlank() }
        val duracao = json.optDouble("duration", 0.0).takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val arr = json.optJSONArray("words")
        val palavras = mutableListOf<PalavraWhisper>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val w = o.optString("word", "").trim()
                val start = o.optDouble("start", -1.0)
                val end = o.optDouble("end", -1.0)
                if (w.isNotBlank() && start.isFinite() && end.isFinite() && start >= 0.0 && end >= start) {
                    palavras += PalavraWhisper(w, start, end)
                }
            }
        }
        return TranscricaoWhisper(texto = texto, idioma = idioma, duracaoSeg = duracao, palavras = palavras)
    }
}

/**
 * Regras puras para auditar a voz extraída do vídeo gerado pelo Gemini:
 * 1. Confirma fala audível (não mudo);
 * 2. Confirma português coerente com o roteiro (sem portunhol/espanhol grave);
 * 3. Confirma que o CTA final não foi cortado.
 */
internal object AuditoriaVozGemini {
    private val PALAVRAS_REGEX = Regex("""[\p{L}\p{N}]+""")
    private val MARCADORES_ESPANHOL = listOf(
        "carrito", "haz clic", "dale clic", "aqui abajo", "el tuyo", "compra ahora",
        "descuento", "mira esto", "tienda", "naranja", "producto", "increible",
        "facil de usar", "ahora mismo", "conseguilo", "en el enlace",
    )
    private val TERMOS_CTA_CARRINHO = setOf("carrinho", "laranja", "embaixo", "garantir", "clica", "clique", "toca", "toque")
    private val STOPWORDS = setOf(
        "para", "como", "com", "sem", "mais", "muito", "isso", "esse", "essa", "este",
        "esta", "aqui", "voce", "seus", "suas", "pelo", "pela", "numa", "tudo", "todo",
    )

    fun auditar(transcricao: TranscricaoWhisper, roteiroEsperado: String): ParecerAuditoriaVoz {
        val textoLimpo = transcricao.texto.trim()
        val normTranscrito = normalizar(textoLimpo)
        val tokensTranscritos = PALAVRAS_REGEX.findAll(normTranscrito).map { it.value }.toList()
        val durFala = when {
            transcricao.palavras.isNotEmpty() ->
                (transcricao.palavras.last().fimSeg - transcricao.palavras.first().inicioSeg).coerceAtLeast(0.0)
            else -> transcricao.duracaoSeg
        }
        val repetiuCta = RoteiroUgc.contarCta(textoLimpo) > maxOf(1, RoteiroUgc.contarCta(roteiroEsperado))
        val esperadoTokens = PALAVRAS_REGEX.findAll(normalizar(roteiroEsperado)).map { it.value }.toList()
        val repetiuFrase = tokensTranscritos.windowed(4).groupingBy { it }.eachCount().any { (trecho, n) ->
            n > maxOf(1, esperadoTokens.windowed(4).count { it == trecho })
        }
        if (repetiuCta || repetiuFrase) return ParecerAuditoriaVoz(
            aprovado = false, motivo = if (repetiuCta) "CTA repetido na narração." else "Frase repetida na narração.",
            textoTranscrito = textoLimpo, idiomaDetectado = transcricao.idioma, duracaoFalaSeg = durFala,
        )

        // 1. Verifica se há fala audível (não mudo)
        if (tokensTranscritos.size < 4 || textoLimpo.length < 15) {
            return ParecerAuditoriaVoz(
                aprovado = false,
                motivo = "Áudio mudo ou fala inaudível na transcrição.",
                textoTranscrito = textoLimpo,
                idiomaDetectado = transcricao.idioma,
                duracaoFalaSeg = durFala,
            )
        }
        if (transcricao.palavras.isNotEmpty() && durFala < 1.2) {
            return ParecerAuditoriaVoz(
                aprovado = false,
                motivo = "Fala excessivamente curta (${"%.1f".format(Locale.ROOT, durFala)}s).",
                textoTranscrito = textoLimpo,
                idiomaDetectado = transcricao.idioma,
                duracaoFalaSeg = durFala,
            )
        }

        // 2. Cobertura do roteiro esperado
        val normEsperado = normalizar(roteiroEsperado)
        val chavesEsperadas = PALAVRAS_REGEX.findAll(normEsperado)
            .map { it.value }
            .filter { it.length >= 4 && it !in STOPWORDS }
            .distinct()
            .toList()
        val setTranscrito = tokensTranscritos.toSet()
        val cobertura = if (chavesEsperadas.isEmpty()) 1.0 else {
            val casadas = chavesEsperadas.count { chave ->
                chave in setTranscrito || tokensTranscritos.any { token -> semelhante(chave, token) }
            }
            casadas.toDouble() / chavesEsperadas.size.toDouble()
        }

        // 3. Detecta portunhol / espanhol grave ou idioma incorreto
        val hitsEspanhol = MARCADORES_ESPANHOL.count { normTranscrito.contains(it) }
        if (hitsEspanhol >= 2) {
            return ParecerAuditoriaVoz(
                aprovado = false,
                motivo = "Portunhol/espanhol detectado na fala do Gemini.",
                textoTranscrito = textoLimpo,
                coberturaRoteiro = cobertura,
                idiomaDetectado = transcricao.idioma,
                duracaoFalaSeg = durFala,
            )
        }
        val idiomaNorm = transcricao.idioma?.lowercase(Locale.ROOT).orEmpty()
        val idiomaPt = idiomaNorm.isBlank() || idiomaNorm == "pt" || idiomaNorm.startsWith("portug")
        if (!idiomaPt && cobertura < 0.55) {
            return ParecerAuditoriaVoz(
                aprovado = false,
                motivo = "Idioma incompatível detectado (${transcricao.idioma}).",
                textoTranscrito = textoLimpo,
                coberturaRoteiro = cobertura,
                idiomaDetectado = transcricao.idioma,
                duracaoFalaSeg = durFala,
            )
        }

        // Na direção nova o convite é único e a última frase, não apenas palavras soltas.
        if (normalizar(roteiroEsperado).trimEnd('.', '!', '?').endsWith("clica no carrinho") &&
            tokensTranscritos.takeLast(3) != listOf("clica", "no", "carrinho")) {
            return ParecerAuditoriaVoz(false, "CTA final alterado ou com palavras extras depois do convite.", textoLimpo,
                coberturaRoteiro = cobertura, idiomaDetectado = transcricao.idioma, duracaoFalaSeg = durFala)
        }
        if (RoteiroUgc.contarCta(roteiroEsperado) == 1 && esperadoTokens.size >= 8 &&
            similaridadeOrdenada(esperadoTokens, tokensTranscritos) < .85) {
            return ParecerAuditoriaVoz(false, "Sequência da fala divergiu do roteiro.", textoLimpo,
                coberturaRoteiro = cobertura, idiomaDetectado = transcricao.idioma, duracaoFalaSeg = durFala)
        }

        // 4. Verifica se o CTA final não foi cortado
        val metadeFinal = tokensTranscritos.drop((tokensTranscritos.size / 2).coerceAtLeast(0)).toSet()
        val esperaCtaCarrinho = TERMOS_CTA_CARRINHO.any { normEsperado.contains(it) }
        val ctaOk = if (esperaCtaCarrinho) {
            val termosNoFinal = TERMOS_CTA_CARRINHO.count { termo ->
                termo in metadeFinal || metadeFinal.any { semelhante(termo, it) }
            }
            termosNoFinal >= 2 || ("carrinho" in metadeFinal)
        } else {
            val ultimasEsperadas = PALAVRAS_REGEX.findAll(normEsperado).map { it.value }.filter { it.length >= 4 }.toList().takeLast(3)
            ultimasEsperadas.isEmpty() || ultimasEsperadas.any { u -> u in metadeFinal || metadeFinal.any { semelhante(u, it) } }
        }
        if (!ctaOk) {
            return ParecerAuditoriaVoz(
                aprovado = false,
                motivo = "CTA final cortado ou ausente no encerramento da voz.",
                textoTranscrito = textoLimpo,
                coberturaRoteiro = cobertura,
                ctaDetectado = false,
                idiomaDetectado = transcricao.idioma,
                duracaoFalaSeg = durFala,
            )
        }

        // 5. Cobertura mínima do roteiro
        if (chavesEsperadas.size >= 5 && cobertura < 0.45) {
            return ParecerAuditoriaVoz(
                aprovado = false,
                motivo = "Narração divergiu do roteiro (${(cobertura * 100).roundToInt()}% de cobertura).",
                textoTranscrito = textoLimpo,
                coberturaRoteiro = cobertura,
                ctaDetectado = true,
                idiomaDetectado = transcricao.idioma,
                duracaoFalaSeg = durFala,
            )
        }

        return ParecerAuditoriaVoz(
            aprovado = true,
            motivo = "Voz PT-BR validada (${(cobertura * 100).roundToInt()}% do roteiro, CTA intacto).",
            textoTranscrito = textoLimpo,
            coberturaRoteiro = cobertura,
            ctaDetectado = true,
            idiomaDetectado = transcricao.idioma,
            duracaoFalaSeg = durFala,
        )
    }

    internal fun normalizar(valor: String): String =
        Normalizer.normalize(valor, Normalizer.Form.NFD)
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun similaridadeOrdenada(a: List<String>, b: List<String>): Double {
        var anterior = IntArray(b.size + 1) { it }
        for (i in a.indices) {
            val atual = IntArray(b.size + 1); atual[0] = i + 1
            for (j in b.indices) atual[j + 1] = minOf(atual[j] + 1, anterior[j + 1] + 1,
                anterior[j] + if (a[i] == b[j]) 0 else 1)
            anterior = atual
        }
        return 1.0 - anterior.last().toDouble() / maxOf(a.size, b.size, 1)
    }

    private fun semelhante(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.length < 4 || b.length < 4) return false
        val pref = minOf(a.length, b.length)
        if (a.startsWith(b.take(pref)) || b.startsWith(a.take(pref))) {
            return kotlin.math.abs(a.length - b.length) <= 2
        }
        return false
    }
}

/**
 * Regras puras para corte de silêncio inicial e geração de cues de legenda
 * sincronizados nos timestamps palavra-por-palavra do Groq Whisper.
 */
internal object LegendasWhisper {
    fun calcularJanelaCorteSilencio(
        palavras: List<PalavraWhisper>,
        duracaoOriginalSeg: Double,
        margemInicioSeg: Double = 0.08,
    ): JanelaFalaWhisper? {
        if (palavras.isEmpty() || !duracaoOriginalSeg.isFinite() || duracaoOriginalSeg <= 1.5) return null
        val inicio = (palavras.first().inicioSeg - margemInicioSeg).coerceIn(0.0, duracaoOriginalSeg)
        // A saída deve conservar todo o descanso depois do CTA, mesmo quando longo.
        if (duracaoOriginalSeg - inicio < 1.5 || inicio < 0.15) return null
        return JanelaFalaWhisper(inicioCorteSeg = inicio, fimCorteSeg = duracaoOriginalSeg)
    }

    fun gerarCuesPorPalavras(
        palavras: List<PalavraWhisper>,
        deslocamentoCorteSeg: Double = 0.0,
        maxCentVideo: Int = 60_000,
    ): List<CueLegenda> {
        if (palavras.isEmpty()) return emptyList()
        val grupos = mutableListOf<List<PalavraWhisper>>()
        val atual = mutableListOf<PalavraWhisper>()
        var chars = 0
        for (p in palavras) {
            val textoLimpo = p.palavra.replace(Regex("[{}\\\\]"), "").trim()
            if (textoLimpo.isEmpty()) continue
            val item = p.copy(palavra = textoLimpo)
            val pausaAnterior = atual.lastOrNull()?.let { item.inicioSeg - it.fimSeg } ?: 0.0
            val proximoChars = if (atual.isEmpty()) textoLimpo.length else chars + 1 + textoLimpo.length
            val terminaFraseAnterior = atual.lastOrNull()?.palavra?.lastOrNull() in setOf('.', '!', '?', ',')
            val excede = atual.size >= 3 ||
                (atual.size >= 2 && proximoChars > 18) ||
                (atual.isNotEmpty() && proximoChars > 22) ||
                (atual.isNotEmpty() && pausaAnterior > 0.35) ||
                (atual.isNotEmpty() && terminaFraseAnterior)
            if (excede) {
                grupos += atual.toList()
                atual.clear()
                chars = 0
            }
            atual += item
            chars = if (atual.size == 1) textoLimpo.length else chars + 1 + textoLimpo.length
        }
        if (atual.isNotEmpty()) grupos += atual.toList()

        val cues = mutableListOf<CueLegenda>()
        var cursor = 0
        val limite = maxCentVideo.coerceAtLeast(100)
        for (i in grupos.indices) {
            val g = grupos[i]
            val inicioBruto = ((g.first().inicioSeg - deslocamentoCorteSeg) * 100.0).roundToInt()
            val fimBruto = ((g.last().fimSeg - deslocamentoCorteSeg) * 100.0).roundToInt()
            val proximoInicio = grupos.getOrNull(i + 1)?.let {
                ((it.first().inicioSeg - deslocamentoCorteSeg) * 100.0).roundToInt()
            } ?: limite
            val inicio = maxOf(cursor, inicioBruto).coerceIn(0, (limite - 12).coerceAtLeast(0))
            val fimDesejado = maxOf(inicio + 22, fimBruto + 6)
            val fim = minOf(fimDesejado, maxOf(inicio + 14, proximoInicio)).coerceIn(inicio + 10, limite)
            cues += CueLegenda(inicioCent = inicio, fimCent = fim, texto = g.joinToString(" ") { it.palavra })
            cursor = fim
            if (cursor >= limite) break
        }
        return cues
    }
}
