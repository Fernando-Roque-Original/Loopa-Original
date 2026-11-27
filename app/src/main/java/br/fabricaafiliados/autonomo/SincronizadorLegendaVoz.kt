package br.fabricaafiliados.autonomo

import java.io.File
import java.io.RandomAccessFile
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Sincronia precisa entre a narração sintetizada (WAV PCM) e as legendas ASS.
 *
 * Resolve dois problemas clássicos em vídeos de vendas PT-BR:
 * 1. Texto divergente: cada cena usa exatamente o mesmo texto entregue ao TTS.
 * 2. Legenda correndo na frente da voz: mede o envelope acústico real (início/fim da fala
 *    e pausas internas em cada `voz-cena-$i.wav`) e aplica peso fonético PT-BR para preços
 *    (`R$ 49,90`), porcentagens (`50%`), siglas (`USB`, `LED`, `mAh`) e pontuação.
 */
internal data class EnvelopeFala(
    val duracaoTotalSeg: Double,
    val inicioFalaSeg: Double,
    val fimFalaSeg: Double,
    val pausasInternasSeg: List<Pair<Double, Double>> = emptyList(),
)

internal data class TrechoSincronizado(
    val texto: String,
    val clima: ClimaCena,
    val duracaoTotalSeg: Double,
    val inicioFalaSeg: Double = 0.0,
    val fimFalaSeg: Double = duracaoTotalSeg,
    val pausasInternasSeg: List<Pair<Double, Double>> = emptyList(),
)

internal data class CueLegenda(
    val inicioCent: Int,
    val fimCent: Int,
    val texto: String,
)

internal object SincronizadorLegendaVoz {
    private val REGEX_PRECO = Regex("""r\$\s*\d+(?:[.,]\d{1,2})?""", RegexOption.IGNORE_CASE)
    private val REGEX_PCT = Regex("""\d+(?:[.,]\d+)?\s*%""")
    private val REGEX_NUMERO = Regex("""\d+(?:[.,]\d+)?""")
    private val SIGLAS_SOLETRADAS = setOf("usb", "led", "rgb", "hd", "4k", "gps", "uv", "lcd", "oled", "wifi", "wi-fi", "bluetooth", "mah", "ipx", "px", "ugc", "diy")
    private val UNIDADES_EXPANDIDAS = mapOf(
        "ml" to 11.0,
        "cm" to 12.0,
        "mm" to 11.0,
        "kg" to 7.0,
        "gb" to 10.0,
        "mah" to 15.0,
        "w" to 6.0,
        "v" to 6.0,
        "l" to 7.0,
        "x" to 6.0,
    )
    private val PALAVRAS_IMPACTO = setOf(
        "oferta", "promocao", "desconto", "barato", "carrinho", "confira", "gratis",
        "frete", "cupom", "imperdivel", "incrivel", "original", "garantia", "pratico",
        "economize", "aproveite", "agora", "hoje", "link", "laranja",
    )

    /**
     * Analisa um arquivo WAV PCM 16-bit mono/estéreo em janelas de 20 ms sem depender do Android.
     * Retorna onde a voz realmente começa/termina (descontando o padding entre cenas) e
     * onde o locutor fez pausas audíveis (>= 140 ms) no meio da frase.
     */
    fun analisarWav(arquivo: File): EnvelopeFala? {
        if (!arquivo.isFile || arquivo.length() <= 44L) return null
        return runCatching {
            RandomAccessFile(arquivo, "r").use { raf ->
                val cab = ByteArray(44)
                if (raf.read(cab) < 44) return null
                if (String(cab, 0, 4) != "RIFF" || String(cab, 8, 4) != "WAVE") return null
                val canais = le16(cab, 22).coerceIn(1, 2)
                val sampleRate = le32(cab, 24).coerceAtLeast(8_000)
                val bits = le16(cab, 34)
                if (bits != 16) return null

                // Localiza o chunk "data" (pode haver chunks extras como LIST/INFO antes de data)
                raf.seek(12L)
                var dataOffset = -1L
                var dataBytes = 0L
                val chunkHdr = ByteArray(8)
                while (raf.filePointer + 8L <= raf.length()) {
                    if (raf.read(chunkHdr) < 8) break
                    val id = String(chunkHdr, 0, 4)
                    val sz = le32(chunkHdr, 4).toLong() and 0xFFFFFFFFL
                    if (id == "data") {
                        dataOffset = raf.filePointer
                        dataBytes = minOf(sz, raf.length() - dataOffset)
                        break
                    }
                    val avanco = sz + (sz and 1L)
                    if (avanco <= 0L) break
                    raf.seek((raf.filePointer + avanco).coerceAtMost(raf.length()))
                }
                if (dataOffset < 0L || dataBytes < 32L) return null
                val totalFrames = dataBytes / (2L * canais)
                if (totalFrames <= 0L) return null
                val duracaoTotal = totalFrames.toDouble() / sampleRate.toDouble()

                val framesPorJanela = (sampleRate * 20 / 1000).coerceAtLeast(160) // 20ms
                val bytesPorJanela = framesPorJanela * 2 * canais
                val buf = ByteArray(bytesPorJanela)
                val rmsLista = ArrayList<Double>((totalFrames / framesPorJanela).toInt() + 2)
                raf.seek(dataOffset)
                var restante = dataBytes
                while (restante > 0L) {
                    val ler = minOf(restante, buf.size.toLong()).toInt()
                    val lidos = raf.read(buf, 0, ler)
                    if (lidos <= 0) break
                    restante -= lidos
                    val amostras = lidos / (2 * canais)
                    if (amostras <= 0) break
                    var somaQuad = 0.0
                    var i = 0
                    while (i + 1 < lidos) {
                        val s = ((buf[i + 1].toInt() shl 8) or (buf[i].toInt() and 0xFF)).toShort().toDouble() / 32768.0
                        somaQuad += s * s
                        i += 2 * canais
                    }
                    rmsLista += sqrt(somaQuad / amostras)
                }
                extrairEnvelopeDeRms(rmsLista, duracaoTotal, passoJanelaSeg = framesPorJanela.toDouble() / sampleRate.toDouble())
            }
        }.getOrNull()
    }

    internal fun extrairEnvelopeDeRms(
        rms: List<Double>,
        duracaoTotalSeg: Double,
        passoJanelaSeg: Double = 0.02,
    ): EnvelopeFala {
        if (rms.isEmpty() || duracaoTotalSeg <= 0.0) {
            return EnvelopeFala(duracaoTotalSeg.coerceAtLeast(0.0), 0.0, duracaoTotalSeg.coerceAtLeast(0.0))
        }
        val ordenados = rms.sorted()
        val p90 = ordenados[(ordenados.size * 90 / 100).coerceIn(0, ordenados.lastIndex)]
        val limiar = maxOf(0.008, p90 * 0.14)

        val primeiraAtiva = rms.indexOfFirst { it >= limiar }
        val ultimaAtiva = rms.indexOfLast { it >= limiar }
        if (primeiraAtiva < 0 || ultimaAtiva < primeiraAtiva) {
            return EnvelopeFala(duracaoTotalSeg, 0.0, duracaoTotalSeg)
        }
        val inicio = (primeiraAtiva * passoJanelaSeg).coerceIn(0.0, duracaoTotalSeg)
        // Pequena cauda de 40 ms para a última palavra não sumir abruptamente.
        val fim = ((ultimaAtiva + 1) * passoJanelaSeg + 0.04).coerceIn(inicio + 0.10, duracaoTotalSeg)

        val pausas = mutableListOf<Pair<Double, Double>>()
        var inicioSilencio = -1
        for (idx in primeiraAtiva..ultimaAtiva) {
            if (rms[idx] < limiar * 0.78) {
                if (inicioSilencio < 0) inicioSilencio = idx
            } else {
                if (inicioSilencio >= 0) {
                    val durPausa = (idx - inicioSilencio) * passoJanelaSeg
                    if (durPausa >= 0.14) {
                        pausas += (inicioSilencio * passoJanelaSeg) to (idx * passoJanelaSeg)
                    }
                    inicioSilencio = -1
                }
            }
        }
        return EnvelopeFala(duracaoTotalSeg, inicio, fim, pausas)
    }

    /**
     * Estima o peso fonético real em PT-BR de um bloco de legenda.
     * Números, preços (`R$ 49,90`), porcentagens (`50%`), unidades (`100ml`, `2000mAh`),
     * siglas soletradas (`USB`, `LED`) e pausas de pontuação pesam conforme o tempo falado pelo TTS.
     */
    fun pesoFoneticoPtBr(bloco: String): Double {
        val limpo = bloco.trim()
        if (limpo.isEmpty()) return 4.0
        var texto = limpo
        var extra = 0.0

        // Preço: "R$ 49,90" -> "quarenta e nove reais e noventa centavos" (~34 unid.)
        REGEX_PRECO.findAll(texto).forEach { m ->
            val temCentavos = m.value.contains(',') || m.value.contains('.')
            extra += if (temCentavos) 30.0 else 18.0
        }
        texto = REGEX_PRECO.replace(texto, " ")

        // Porcentagem: "50%" -> "cinquenta por cento" (~18 unid.)
        REGEX_PCT.findAll(texto).forEach { extra += 18.0 }
        texto = REGEX_PCT.replace(texto, " ")

        val palavras = texto.split(Regex("\\s+")).filter(String::isNotBlank)
        var peso = extra
        for (p in palavras) {
            val semPont = p.trim(',', '.', '!', '?', ';', ':', '…', '"', '\'', '(', ')')
            val norm = normalizar(semPont)
            when {
                norm.isEmpty() -> Unit
                norm in SIGLAS_SOLETRADAS -> peso += (norm.length * 4.5).coerceAtLeast(10.0)
                REGEX_NUMERO.matches(norm) -> peso += pesoNumero(norm)
                else -> {
                    val numComUnid = Regex("""^(\d+(?:[.,]\d+)?)([a-z]+)$""").matchEntire(norm)
                    if (numComUnid != null) {
                        val n = numComUnid.groupValues[1]
                        val u = numComUnid.groupValues[2]
                        peso += pesoNumero(n) + (UNIDADES_EXPANDIDAS[u] ?: (u.length * 2.5))
                    } else {
                        // Vogais + consoantes modelam melhor a duração falada em PT-BR do que só chars.
                        val vogais = norm.count { it in "aeiou" }.coerceAtLeast(1)
                        peso += maxOf(norm.length * 0.72 + vogais * 0.95, 3.0)
                    }
                }
            }
            // Pausa respiratória natural da pontuação no Kokoro / TTS
            val ultimo = p.lastOrNull()
            peso += when (ultimo) {
                ',', ';', ':' -> 3.6
                '.', '!', '?', '…' -> 6.2
                else -> 0.65
            }
        }
        return peso.coerceAtLeast(4.5)
    }

    private fun pesoNumero(num: String): Double {
        val digitos = num.count(Char::isDigit)
        val temDecimal = num.contains(',') || num.contains('.')
        return when {
            digitos <= 1 -> 5.5
            digitos == 2 -> 10.5
            digitos == 3 -> 15.0
            else -> 18.0 + (digitos - 3) * 3.5
        } + if (temDecimal) 6.0 else 0.0
    }

    /**
     * Gera cues sincronizados cena-a-cena ancorados no tempo real do WAV de cada cena.
     * Nunca acumula erro entre cenas e utiliza pausas internas reais quando alinháveis a pontuações.
     */
    fun planejarCuesPorTrechos(
        trechos: List<TrechoSincronizado>,
        centesimosVideo: Int,
    ): List<CueLegenda> {
        if (trechos.isEmpty()) return emptyList()
        val cues = mutableListOf<CueLegenda>()
        var cursorSeg = 0.0
        for (trecho in trechos) {
            val blocos = LegendasAss.agruparPalavras(trecho.texto)
            if (blocos.isNotEmpty()) {
                val inicioFala = cursorSeg + trecho.inicioFalaSeg.coerceIn(0.0, trecho.duracaoTotalSeg)
                val fimFala = (cursorSeg + trecho.fimFalaSeg.coerceIn(trecho.inicioFalaSeg, trecho.duracaoTotalSeg))
                    .coerceAtLeast(inicioFala + 0.12)
                cues += distribuirBlocosNaJanela(
                    blocos = blocos,
                    inicioSeg = inicioFala,
                    fimSeg = fimFala,
                    pausasAbsolutasSeg = trecho.pausasInternasSeg.map { (a, b) -> (cursorSeg + a) to (cursorSeg + b) },
                    maxCentVideo = centesimosVideo,
                )
            }
            cursorSeg += trecho.duracaoTotalSeg
        }
        return garantirMonotonicidade(cues, centesimosVideo)
    }

    internal fun distribuirBlocosNaJanela(
        blocos: List<String>,
        inicioSeg: Double,
        fimSeg: Double,
        pausasAbsolutasSeg: List<Pair<Double, Double>> = emptyList(),
        maxCentVideo: Int,
    ): List<CueLegenda> {
        if (blocos.isEmpty()) return emptyList()
        if (blocos.size == 1) {
            val ini = (inicioSeg * 100.0).roundToInt().coerceIn(0, (maxCentVideo - 12).coerceAtLeast(0))
            val fim = (fimSeg * 100.0).roundToInt().coerceIn(ini + 12, maxCentVideo.coerceAtLeast(ini + 12))
            return listOf(CueLegenda(ini, fim, blocos.first()))
        }

        // Se há exatamente 1 pausa acústica forte e 1 quebra de pontuação no meio, ancora nela!
        val indicesPontuacao = (0 until blocos.lastIndex).filter { idx ->
            blocos[idx].lastOrNull() in setOf(',', '.', '!', '?', ';', ':', '…')
        }
        if (indicesPontuacao.size == 1 && pausasAbsolutasSeg.isNotEmpty()) {
            val corte = indicesPontuacao.single()
            val pesoAntes = blocos.subList(0, corte + 1).sumOf(::pesoFoneticoPtBr)
            val pesoTotal = blocos.sumOf(::pesoFoneticoPtBr).coerceAtLeast(1.0)
            val alvoSeg = inicioSeg + (fimSeg - inicioSeg) * (pesoAntes / pesoTotal)
            val pausaMaisProxima = pausasAbsolutasSeg.minByOrNull { abs((it.first + it.second) / 2.0 - alvoSeg) }
            if (pausaMaisProxima != null && abs((pausaMaisProxima.first + pausaMaisProxima.second) / 2.0 - alvoSeg) <= (fimSeg - inicioSeg) * 0.22) {
                val primeiraParte = distribuirProporcional(blocos.subList(0, corte + 1), inicioSeg, pausaMaisProxima.first.coerceAtLeast(inicioSeg + 0.15), maxCentVideo)
                val segundaParte = distribuirProporcional(blocos.subList(corte + 1, blocos.size), pausaMaisProxima.second.coerceAtMost(fimSeg - 0.15), fimSeg, maxCentVideo)
                return primeiraParte + segundaParte
            }
        }
        return distribuirProporcional(blocos, inicioSeg, fimSeg, maxCentVideo)
    }

    private fun distribuirProporcional(
        blocos: List<String>,
        inicioSeg: Double,
        fimSeg: Double,
        maxCentVideo: Int,
    ): List<CueLegenda> {
        val pesos = blocos.map(::pesoFoneticoPtBr)
        val soma = pesos.sum().coerceAtLeast(1.0)
        val duracao = (fimSeg - inicioSeg).coerceAtLeast(0.12 * blocos.size)
        var acc = 0.0
        return blocos.mapIndexed { i, texto ->
            val iniSeg = inicioSeg + duracao * (acc / soma)
            acc += pesos[i]
            val fSeg = if (i == blocos.lastIndex) fimSeg else inicioSeg + duracao * (acc / soma)
            val iniCent = (iniSeg * 100.0).roundToInt().coerceAtLeast(0)
            val fimCent = (fSeg * 100.0).roundToInt().coerceAtLeast(iniCent + 12).coerceAtMost(maxCentVideo)
            CueLegenda(iniCent, fimCent, texto)
        }
    }

    private fun garantirMonotonicidade(cues: List<CueLegenda>, maxCentVideo: Int): List<CueLegenda> {
        if (cues.isEmpty()) return emptyList()
        val saida = mutableListOf<CueLegenda>()
        var anteriorFim = 0
        for (cue in cues) {
            val ini = maxOf(cue.inicioCent, anteriorFim).coerceAtMost((maxCentVideo - 10).coerceAtLeast(0))
            val fim = maxOf(cue.fimCent, ini + 12).coerceAtMost(maxCentVideo)
            saida += cue.copy(inicioCent = ini, fimCent = fim)
            anteriorFim = fim
        }
        return saida
    }

    /**
     * Formata o texto de um bloco ASS destacando em amarelo vibrante palavras de alto impacto
     * comercial (preço, desconto, oferta, carrinho) sem alterar uma única letra falada.
     */
    fun estilizarBlocoAss(bloco: String): String {
        val palavras = bloco.split(" ")
        return palavras.joinToString(" ") { palavra ->
            val norm = normalizar(palavra.trim(',', '.', '!', '?', ';', ':', '…', '"', '\''))
            val destaque = norm in PALAVRAS_IMPACTO ||
                palavra.contains("R$", ignoreCase = true) ||
                palavra.contains('%')
            if (destaque) "{\\c&H0033E0FF&}$palavra{\\c&H00FFFFFF&}" else palavra
        }
    }

    private fun normalizar(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT)
            .trim()

    private fun le16(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

    private fun le32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)
}
