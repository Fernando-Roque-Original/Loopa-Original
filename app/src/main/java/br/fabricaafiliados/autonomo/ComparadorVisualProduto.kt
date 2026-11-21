package br.fabricaafiliados.autonomo

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Núcleo matemático de comparação visual entre duas imagens (sem dependência do Android,
 * totalmente testável na JVM).
 *
 * Combina:
 * - Correlação cruzada normalizada (NCC) em grade 16×16 RGB no quadro inteiro e no miolo
 *   central (10%..90%) para ignorar selos/faixas promocionais nas bordas da Shopee.
 * - Histograma de cores 3D (4×4×4 = 64 bins) com peso reduzido para fundo branco/preto puro,
 *   evitando falsos positivos entre produtos diferentes fotografados em fundo branco.
 */
internal object MetricasVisuais {
    private const val GRADE = 16
    private const val BINS = 4

    fun similaridade(
        pixelsA: IntArray,
        wA: Int,
        hA: Int,
        pixelsB: IntArray,
        wB: Int,
        hB: Int,
    ): Double {
        if (wA <= 0 || hA <= 0 || wB <= 0 || hB <= 0) return 0.0
        if (pixelsA.size < wA * hA || pixelsB.size < wB * hB) return 0.0

        val sigFullA = gradeRgb(pixelsA, wA, hA, 0.0f, 1.0f)
        val sigFullB = gradeRgb(pixelsB, wB, hB, 0.0f, 1.0f)
        val nccFull = ncc(sigFullA, sigFullB).coerceAtLeast(0.0)

        val sigCentroA = gradeRgb(pixelsA, wA, hA, 0.10f, 0.90f)
        val sigCentroB = gradeRgb(pixelsB, wB, hB, 0.10f, 0.90f)
        val nccCentro = ncc(sigCentroA, sigCentroB).coerceAtLeast(0.0)

        val histA = histogramaRgb(pixelsA, wA, hA, 0.08f, 0.92f)
        val histB = histogramaRgb(pixelsB, wB, hB, 0.08f, 0.92f)
        val simHist = cosseno(histA, histB).coerceIn(0.0, 1.0)

        val melhorNcc = maxOf(nccFull, nccCentro)
        return (0.70 * melhorNcc + 0.30 * simHist).coerceIn(0.0, 1.0)
    }

    internal fun gradeRgb(pixels: IntArray, w: Int, h: Int, margemInicio: Float, margemFim: Float): FloatArray {
        val x0 = (w * margemInicio).toInt().coerceIn(0, (w - 1).coerceAtLeast(0))
        val y0 = (h * margemInicio).toInt().coerceIn(0, (h - 1).coerceAtLeast(0))
        val x1 = (w * margemFim).toInt().coerceIn(x0 + 1, w)
        val y1 = (h * margemFim).toInt().coerceIn(y0 + 1, h)
        val rw = (x1 - x0).coerceAtLeast(1)
        val rh = (y1 - y0).coerceAtLeast(1)

        val saida = FloatArray(GRADE * GRADE * 3)
        var pos = 0
        for (gy in 0 until GRADE) {
            val py0 = y0 + (gy * rh) / GRADE
            val py1 = (y0 + ((gy + 1) * rh) / GRADE).coerceAtLeast(py0 + 1).coerceAtMost(y1)
            for (gx in 0 until GRADE) {
                val px0 = x0 + (gx * rw) / GRADE
                val px1 = (x0 + ((gx + 1) * rw) / GRADE).coerceAtLeast(px0 + 1).coerceAtMost(x1)
                var sr = 0L
                var sg = 0L
                var sb = 0L
                var count = 0
                for (py in py0 until py1) {
                    val row = py * w
                    for (px in px0 until px1) {
                        val p = pixels[row + px]
                        sr += (p ushr 16) and 0xFF
                        sg += (p ushr 8) and 0xFF
                        sb += p and 0xFF
                        count++
                    }
                }
                val div = count.coerceAtLeast(1).toFloat()
                saida[pos++] = sr / div
                saida[pos++] = sg / div
                saida[pos++] = sb / div
            }
        }
        return saida
    }

    internal fun histogramaRgb(pixels: IntArray, w: Int, h: Int, margemInicio: Float, margemFim: Float): FloatArray {
        val x0 = (w * margemInicio).toInt().coerceIn(0, (w - 1).coerceAtLeast(0))
        val y0 = (h * margemInicio).toInt().coerceIn(0, (h - 1).coerceAtLeast(0))
        val x1 = (w * margemFim).toInt().coerceIn(x0 + 1, w)
        val y1 = (h * margemFim).toInt().coerceIn(y0 + 1, h)
        val hist = FloatArray(BINS * BINS * BINS)
        val passo = maxOf(1, minOf(w, h) / 64)
        var y = y0
        while (y < y1) {
            val row = y * w
            var x = x0
            while (x < x1) {
                val p = pixels[row + x]
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                // Fundo branco ou preto puro recebe peso reduzido para destacar o objeto em si.
                val peso = when {
                    r > 240 && g > 240 && b > 240 -> 0.15f
                    r < 18 && g < 18 && b < 18 -> 0.25f
                    else -> 1.0f
                }
                val idx = ((r * BINS / 256) * BINS + (g * BINS / 256)) * BINS + (b * BINS / 256)
                hist[idx] += peso
                x += passo
            }
            y += passo
        }
        return hist
    }

    internal fun ncc(a: FloatArray, b: FloatArray): Double {
        if (a.size != b.size || a.isEmpty()) return 0.0
        var somaA = 0.0
        var somaB = 0.0
        for (i in a.indices) {
            somaA += a[i]
            somaB += b[i]
        }
        val mediaA = somaA / a.size
        val mediaB = somaB / b.size
        var num = 0.0
        var denA = 0.0
        var denB = 0.0
        for (i in a.indices) {
            val da = a[i] - mediaA
            val db = b[i] - mediaB
            num += da * db
            denA += da * da
            denB += db * db
        }
        val denom = sqrt(denA * denB)
        if (denom <= 1e-6) return 0.0
        return (num / denom).coerceIn(-1.0, 1.0)
    }

    internal fun cosseno(a: FloatArray, b: FloatArray): Double {
        if (a.size != b.size || a.isEmpty()) return 0.0
        var num = 0.0
        var denA = 0.0
        var denB = 0.0
        for (i in a.indices) {
            num += a[i] * b[i]
            denA += a[i] * a[i]
            denB += b[i] * b[i]
        }
        val denom = sqrt(denA * denB)
        if (denom <= 1e-6) return 0.0
        return (num / denom).coerceIn(0.0, 1.0)
    }
}

internal data class CardAvaliadoVisual(
    val card: BuscaProgressivaProduto.CardProdutoResultado,
    val regiaoMiniatura: CaixaPx,
    val similaridadeVisual: Double,
    val scoreCombinado: Double,
)

internal data class ResultadoSelecaoVisualIa(
    val indice: Int,
    val confianca: Double,
    val motivo: String,
)

internal data class DecisaoVisualProduto(
    val confirmado: Boolean,
    val escolhido: CardAvaliadoVisual?,
    val avaliados: List<CardAvaliadoVisual>,
    val metodo: String,
    val motivo: String,
)

/**
 * Recorta as miniaturas dos cards na tela da Shopee, compara localmente contra
 * as fotos de referência do anúncio e, em caso de dúvida entre produtos parecidos,
 * monta uma colagem numerada para desempate por visão de IA.
 */
internal object ComparadorVisualProduto {
    /** Limiar forte de correspondência local (mesma foto com texto compatível). */
    const val LIMIAR_VISUAL_FORTE = 0.74
    /** Limiar muito alto (foto praticamente idêntica mesmo com título editado pelo vendedor). */
    const val LIMIAR_VISUAL_EXATO = 0.85
    /** Limiar mínimo de confiança quando o desempate vem da visão de IA. */
    const val LIMIAR_CONFIANCA_IA = 0.65

    /**
     * Localiza a caixa da miniatura do produto no card (à esquerda do texto e do botão Adicionar).
     * Prefere um ImageView real da árvore de acessibilidade; caso contrário usa a região esquerda do card.
     */
    fun localizarRegiaoMiniatura(
        card: BuscaProgressivaProduto.CardProdutoResultado,
        indiceCard: Int,
        todosCards: List<BuscaProgressivaProduto.CardProdutoResultado>,
        candidatos: List<CandidatoNo>,
        larguraTela: Int,
        alturaTela: Int,
    ): CaixaPx {
        val topoLista = (alturaTela * 0.18f).toInt()
        val fundoLista = (alturaTela * 0.92f).toInt()
        val limiteAnterior = if (indiceCard > 0) todosCards[indiceCard - 1].botao.caixa.bottom else topoLista
        val yMin = maxOf(topoLista, limiteAnterior, card.botao.caixa.top - (alturaTela * 0.16f).toInt())
        val yMax = minOf(fundoLista, card.botao.caixa.bottom + (alturaTela * 0.03f).toInt())

        val minLado = (larguraTela * 0.10f).toInt()
        val maxLado = (larguraTela * 0.40f).toInt()

        val imagemNo = candidatos.filter { c ->
            c.visible &&
                c.caixa.valida &&
                c.caixa.left < (larguraTela * 0.25f).toInt() &&
                c.caixa.width in minLado..maxLado &&
                c.caixa.height in minLado..maxLado &&
                abs(c.caixa.width - c.caixa.height) <= maxOf(40, c.caixa.width / 3) &&
                c.caixa.centerY in yMin..yMax &&
                (c.className.contains("ImageView", ignoreCase = true) || c.className.contains("Image", ignoreCase = true))
        }.maxByOrNull { it.caixa.area }

        if (imagemNo != null) return imagemNo.caixa

        // Fallback geométrico calibrado para cards da Shopee Vídeo (miniatura quadrada à esquerda).
        val left = (larguraTela * 0.035f).toInt()
        val lado = (larguraTela * 0.245f).toInt()
        val right = (left + lado).coerceAtMost(larguraTela - 1)
        val bottom = (card.botao.caixa.bottom + (alturaTela * 0.008f).toInt()).coerceAtMost(fundoLista)
        val top = (bottom - lado).coerceAtLeast(yMin)
        return CaixaPx(left, top, right, bottom.coerceAtLeast(top + 32))
    }

    fun avaliarCardsComScreenshot(
        screenshot: Bitmap,
        cards: List<BuscaProgressivaProduto.CardProdutoResultado>,
        candidatos: List<CandidatoNo>,
        fotosReferencia: List<File>,
        larguraTela: Int,
        alturaTela: Int,
    ): List<CardAvaliadoVisual> {
        if (cards.isEmpty()) return emptyList()
        val refs = fotosReferencia.filter(File::isFile).take(3).mapNotNull { decodificarReduzido(it, 96) }
        val escalaX = screenshot.width.toFloat() / larguraTela.coerceAtLeast(1)
        val escalaY = screenshot.height.toFloat() / alturaTela.coerceAtLeast(1)

        return try {
            val refsPixels = refs.map { bmp ->
                val p = IntArray(bmp.width * bmp.height)
                bmp.getPixels(p, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                Triple(p, bmp.width, bmp.height)
            }
            cards.mapIndexed { idx, card ->
                val regiao = localizarRegiaoMiniatura(card, idx, cards, candidatos, larguraTela, alturaTela)
                val sim = if (refsPixels.isEmpty()) {
                    0.0
                } else {
                    val recorte = recortarMiniatura(screenshot, regiao, escalaX, escalaY, 96)
                    if (recorte == null) {
                        0.0
                    } else {
                        try {
                            val px = IntArray(recorte.width * recorte.height)
                            recorte.getPixels(px, 0, recorte.width, 0, 0, recorte.width, recorte.height)
                            refsPixels.maxOf { (rp, rw, rh) ->
                                MetricasVisuais.similaridade(px, recorte.width, recorte.height, rp, rw, rh)
                            }
                        } finally {
                            recorte.recycle()
                        }
                    }
                }
                val combinado = if (refsPixels.isEmpty()) {
                    card.scoreTexto
                } else {
                    0.65 * sim + 0.35 * card.scoreTexto
                }
                CardAvaliadoVisual(card, regiao, sim, combinado)
            }
        } finally {
            refs.forEach(Bitmap::recycle)
        }
    }

    /**
     * Monta colagem compacta: à esquerda a foto real do produto alvo; à direita as miniaturas
     * numeradas (#1..#N) recortadas da tela de busca da Shopee para decisão precisa via visão de IA.
     */
    fun montarColagemComparacao(
        screenshot: Bitmap,
        avaliados: List<CardAvaliadoVisual>,
        fotoReferencia: File,
        larguraTela: Int,
        alturaTela: Int,
    ): ByteArray? {
        val refBmp = decodificarReduzido(fotoReferencia, 240) ?: return null
        val escalaX = screenshot.width.toFloat() / larguraTela.coerceAtLeast(1)
        val escalaY = screenshot.height.toFloat() / alturaTela.coerceAtLeast(1)
        val candidatosVisuais = avaliados.take(6)
        val minis = candidatosVisuais.mapNotNull { av ->
            recortarMiniatura(screenshot, av.regiaoMiniatura, escalaX, escalaY, 180)
        }
        if (minis.isEmpty()) {
            refBmp.recycle()
            return null
        }

        val cols = if (minis.size <= 2) 1 else 2
        val linhas = (minis.size + cols - 1) / cols
        val pad = 16
        val topoRotulo = 34
        val ladoRef = 240
        val ladoMini = 180
        val larguraTotal = pad + ladoRef + pad * 2 + cols * (ladoMini + pad)
        val alturaDireita = topoRotulo + linhas * (ladoMini + pad) + pad
        val alturaEsquerda = topoRotulo + ladoRef + pad * 2
        val alturaTotal = maxOf(alturaEsquerda, alturaDireita)

        val colagem = Bitmap.createBitmap(larguraTotal, alturaTotal, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(colagem)
            canvas.drawColor(Color.parseColor("#111827"))

            val paintTexto = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 22f
                isFakeBoldText = true
            }
            val paintBadgeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#EE4D2D")
            }
            val paintBmp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

            // Esquerda: produto alvo
            canvas.drawText("PRODUTO ALVO", pad.toFloat(), 26f, paintTexto)
            canvas.drawBitmap(refBmp, null, Rect(pad, topoRotulo, pad + ladoRef, topoRotulo + ladoRef), paintBmp)

            // Direita: candidatos numerados
            val inicioX = pad + ladoRef + pad * 2
            canvas.drawText("CANDIDATOS NA SHOPEE", inicioX.toFloat(), 26f, paintTexto)
            minis.forEachIndexed { idx, mini ->
                val col = idx % cols
                val lin = idx / cols
                val x = inicioX + col * (ladoMini + pad)
                val y = topoRotulo + lin * (ladoMini + pad)
                canvas.drawBitmap(mini, null, Rect(x, y, x + ladoMini, y + ladoMini), paintBmp)
                val badgeRect = RectF(x.toFloat(), y.toFloat(), (x + 52).toFloat(), (y + 34).toFloat())
                canvas.drawRoundRect(badgeRect, 8f, 8f, paintBadgeBg)
                canvas.drawText("#${idx + 1}", x + 10f, y + 25f, paintTexto)
            }

            ByteArrayOutputStream().use { out ->
                colagem.compress(Bitmap.CompressFormat.JPEG, 82, out)
                out.toByteArray()
            }
        } finally {
            refBmp.recycle()
            minis.forEach(Bitmap::recycle)
            colagem.recycle()
        }
    }

    private fun decodificarReduzido(arquivo: File, ladoAlvo: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(arquivo.path, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        var sample = 1
        while (opts.outWidth / (sample * 2) >= ladoAlvo && opts.outHeight / (sample * 2) >= ladoAlvo) {
            sample *= 2
        }
        val dec = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bruto = BitmapFactory.decodeFile(arquivo.path, dec) ?: return null
        return try {
            // Center-crop quadrado para alinhar com as miniaturas quadradas da Shopee
            val lado = minOf(bruto.width, bruto.height)
            val dx = (bruto.width - lado) / 2
            val dy = (bruto.height - lado) / 2
            val quadrado = Bitmap.createBitmap(bruto, dx, dy, lado, lado)
            val escalado = Bitmap.createScaledBitmap(quadrado, ladoAlvo, ladoAlvo, true)
            if (quadrado !== escalado) quadrado.recycle()
            escalado
        } finally {
            bruto.recycle()
        }
    }

    private fun recortarMiniatura(
        screenshot: Bitmap,
        regiao: CaixaPx,
        escalaX: Float,
        escalaY: Float,
        ladoAlvo: Int,
    ): Bitmap? {
        val l = (regiao.left * escalaX).toInt().coerceIn(0, (screenshot.width - 2).coerceAtLeast(0))
        val t = (regiao.top * escalaY).toInt().coerceIn(0, (screenshot.height - 2).coerceAtLeast(0))
        val r = (regiao.right * escalaX).toInt().coerceIn(l + 1, screenshot.width)
        val b = (regiao.bottom * escalaY).toInt().coerceIn(t + 1, screenshot.height)
        val w = r - l
        val h = b - t
        if (w < 20 || h < 20) return null
        val corte = runCatching { Bitmap.createBitmap(screenshot, l, t, w, h) }.getOrNull() ?: return null
        return try {
            Bitmap.createScaledBitmap(corte, ladoAlvo, ladoAlvo, true)
        } finally {
            corte.recycle()
        }
    }
}
