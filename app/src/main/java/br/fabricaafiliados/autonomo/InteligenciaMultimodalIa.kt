package br.fabricaafiliados.autonomo

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.NumberFormat
import java.util.Locale

internal data class ResultadoSelecaoFotos(
    /** Índices 0-based na ordem escolhida: capa principal -> ângulo alternativo -> detalhe/uso. */
    val indicesOrdenados: List<Int>,
    val variante: String = "",
    val motivo: String = "",
)

internal data class PadraoVencedorRoi(
    val itemId: String,
    val titulo: String,
    val gancho: String,
    val comissaoTotal: Double,
    val vendas: Int,
)

/**
 * Regras puras para seleção de até 3 fotos da mesma variante a partir da grade #1..#N.
 */
internal object SelecaoFotosVariante {
    fun parsearResposta(json: JSONObject, totalFotos: Int, maximo: Int = 3): ResultadoSelecaoFotos? {
        if (totalFotos <= 0 || maximo <= 0) return null
        val arr = json.optJSONArray("selecionadas")
            ?: json.optJSONArray("indices")
            ?: json.optJSONArray("fotos")
            ?: return null
        val escolhidos = mutableListOf<Int>()
        for (i in 0 until arr.length()) {
            val bruto = arr.optInt(i, -1)
            val idx0 = bruto - 1 // IA recebe numeração humana #1..#N
            if (idx0 in 0 until totalFotos && idx0 !in escolhidos) {
                escolhidos += idx0
                if (escolhidos.size >= maximo) break
            }
        }
        if (escolhidos.isEmpty()) return null
        return ResultadoSelecaoFotos(
            indicesOrdenados = escolhidos,
            variante = json.optString("variante", "").trim().take(80),
            motivo = json.optString("motivo", "").trim().take(180),
        )
    }
}

/**
 * Formata prova social real vinda da Shopee API (vendas, nota e selo de loja)
 * respeitando rigorosamente a regra de ZERO menção a preço, desconto ou promoção.
 */
internal object ProvaSocialProduto {
    private val formatoInteiroPtBr = NumberFormat.getIntegerInstance(Locale.forLanguageTag("pt-BR"))

    fun descreverTipoLoja(tipoLoja: String?): String? {
        val norm = tipoLoja?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (norm.isBlank()) return null
        return when {
            norm.contains("MALL") || norm.contains("OFFICIAL") || norm.contains("OFICIAL") -> "Loja Oficial (Shopee Mall)"
            norm.contains("PREFERRED") || norm.contains("INDICAD") || norm.contains("STAR") -> "Loja Indicada na Shopee"
            else -> null
        }
    }

    fun montarTexto(produto: Produto): String? {
        val partes = mutableListOf<String>()
        val vendas = produto.vendas ?: 0
        if (vendas >= 50) {
            val formatado = formatoInteiroPtBr.format(vendas)
            partes += if (vendas >= 1000) "mais de $formatado unidades vendidas na Shopee"
            else "$formatado unidades vendidas na Shopee"
        }
        val nota = produto.nota
        if (nota != null && nota.isFinite() && nota >= 4.0 && nota <= 5.0) {
            partes += "avaliação ${String.format(Locale.forLanguageTag("pt-BR"), "%.1f", nota)} de 5 estrelas"
        }
        descreverTipoLoja(produto.tipoLoja)?.let { partes += it }

        if (partes.isEmpty()) return null
        val texto = partes.joinToString("; ")
        return if (SanitizadorComercial.contem(texto)) null else texto
    }
}

/**
 * Loop de aprendizado com ROI real (ConversaoShopee + PostagemAgendada):
 * identifica produtos e ganchos que efetivamente geraram comissão e gera resumos
 * compactos para injetar em ClienteIa.criar e ClienteIa.sugerirVirais.
 */
internal object AprendizadoRoiIa {
    private const val JANELA_DIAS_PADRAO = 90L

    fun extrairGancho(roteiro: String?): String {
        val limpo = roteiro.orEmpty().replace(Regex("""\s+"""), " ").trim()
        if (limpo.isBlank()) return ""
        val fimFrase = limpo.indexOfAny(charArrayOf('.', '!', '?'))
        val primeira = if (fimFrase in 8..100) limpo.substring(0, fimFrase + 1) else limpo.take(90)
        return primeira.trim()
    }

    fun extrairPadroesVencedores(
        conversoes: List<ConversaoShopee>,
        postagens: List<PostagemAgendada>,
        produtos: Map<Long, Produto>,
        limite: Int = 5,
    ): List<PadraoVencedorRoi> {
        if (conversoes.isEmpty() || limite <= 0) return emptyList()
        val aceitas = conversoes
            .distinctBy { it.conversionId to it.itemId }
            .filter { RoiShopee.aceita(it.conversionStatus) && it.itemCommission.isFinite() && it.itemCommission > 0.0 }
        if (aceitas.isEmpty()) return emptyList()

        val produtosPorItemId = produtos.values
            .filter { !it.itemId.isNullOrBlank() }
            .associateBy { it.itemId!! }
        val postagemPorProdutoId = postagens
            .filter { !it.roteiro.isNullOrBlank() }
            .sortedByDescending { it.publicadaEm ?: it.atualizadoEm }
            .associateBy { it.produtoId }

        val agrupado = aceitas.groupBy { it.itemId }
        return agrupado.entries.map { (itemId, lista) ->
            val prod = produtosPorItemId[itemId]
            val post = prod?.let { postagemPorProdutoId[it.id] }
            val tituloBruto = prod?.titulo?.takeIf { it.isNotBlank() }
                ?: lista.firstOrNull { it.itemName.isNotBlank() }?.itemName
                ?: itemId
            val tituloSeguro = SanitizadorComercial.nomeSeguro(tituloBruto).take(60)
            val ganchoBruto = extrairGancho(post?.roteiro)
            val ganchoSeguro = if (ganchoBruto.isNotBlank() && !SanitizadorComercial.contem(ganchoBruto)) {
                ganchoBruto
            } else ""
            PadraoVencedorRoi(
                itemId = itemId,
                titulo = tituloSeguro,
                gancho = ganchoSeguro,
                comissaoTotal = lista.sumOf { it.itemCommission },
                vendas = lista.size,
            )
        }
            .sortedWith(compareByDescending<PadraoVencedorRoi> { it.comissaoTotal }.thenByDescending { it.vendas })
            .take(limite)
    }

    /**
     * Resumo para roteiros: sem valores monetários para nunca induzir menção a preço no texto narrado.
     */
    fun resumoParaRoteiro(padroes: List<PadraoVencedorRoi>): String? {
        val comGancho = padroes.filter { it.gancho.isNotBlank() }.take(3)
        if (comGancho.isEmpty()) return null
        val linhas = comGancho.mapIndexed { i, p ->
            "${i + 1}) \"${p.gancho}\" (${p.titulo})"
        }
        val resumo = "Estilo de ganchos que mais geraram vendas confirmadas neste canal (use apenas como inspiração de ritmo, sem copiar outro produto): ${linhas.joinToString(" | ")}"
        return if (SanitizadorComercial.contem(resumo)) null else resumo
    }

    /**
     * Resumo para mineração de virais: indica produtos que realmente converteram no canal.
     */
    fun resumoParaMineracao(padroes: List<PadraoVencedorRoi>): String? {
        val top = padroes.filter { it.titulo.isNotBlank() }.take(5)
        if (top.isEmpty()) return null
        val itens = top.joinToString("; ") { p ->
            val sufixoVendas = if (p.vendas == 1) "1 venda" else "${p.vendas} vendas"
            "${p.titulo} ($sufixoVendas)"
        }
        return "Produtos que já geraram vendas confirmadas neste canal (priorize formatos e apelos visuais semelhantes): $itens"
    }

    suspend fun carregarPadroes(dao: FabricaDao, limite: Int = 5): List<PadraoVencedorRoi> {
        val agoraSeg = System.currentTimeMillis() / 1000L
        val inicioSeg = agoraSeg - (JANELA_DIAS_PADRAO * 86_400L)
        val conversoes = dao.conversoes(inicioSeg, agoraSeg + 3600L)
        if (conversoes.isEmpty()) return emptyList()
        val postagens = dao.todasPostagens()
        val produtos = dao.todosProdutos().associateBy { it.id }
        return extrairPadroesVencedores(conversoes, postagens, produtos, limite)
    }
}

/**
 * Monta grades/colagens compactas de fotos do anúncio para envio multimodal em 1 chamada.
 */
internal object ColagemFotosIa {
    fun montarGradeNumerada(fotos: List<Pair<ByteArray, String>>, tamanhoCelula: Int = 360): ByteArray? {
        if (fotos.isEmpty()) return null
        val bitmaps = fotos.map { (bytes, _) -> decodificarLimitado(bytes, tamanhoCelula) }
        if (bitmaps.all { it == null }) return null
        val n = bitmaps.size
        val colunas = when {
            n <= 2 -> n
            n <= 4 -> 2
            else -> 3
        }
        val linhas = (n + colunas - 1) / colunas
        val espaco = 12
        val largura = colunas * tamanhoCelula + (colunas + 1) * espaco
        val altura = linhas * tamanhoCelula + (linhas + 1) * espaco

        val saida = Bitmap.createBitmap(largura, altura, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(saida)
        canvas.drawColor(Color.parseColor("#181A20"))

        val paintCelula = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#252934") }
        val paintBadge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(220, 238, 77, 45) }
        val paintTexto = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = tamanhoCelula * 0.12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val paintBorda = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.parseColor("#444B5C")
        }

        bitmaps.forEachIndexed { idx, bmp ->
            val col = idx % colunas
            val row = idx / colunas
            val left = espaco + col * (tamanhoCelula + espaco)
            val top = espaco + row * (tamanhoCelula + espaco)
            val dest = RectF(left.toFloat(), top.toFloat(), (left + tamanhoCelula).toFloat(), (top + tamanhoCelula).toFloat())
            canvas.drawRect(dest, paintCelula)
            if (bmp != null) {
                desenharCentralizado(canvas, bmp, dest)
                bmp.recycle()
            }
            canvas.drawRect(dest, paintBorda)

            val tag = "#${idx + 1}"
            val badgeW = tamanhoCelula * 0.28f
            val badgeH = tamanhoCelula * 0.18f
            val badgeRect = RectF(left + 8f, top + 8f, left + 8f + badgeW, top + 8f + badgeH)
            canvas.drawRoundRect(badgeRect, 10f, 10f, paintBadge)
            val baseline = badgeRect.centerY() - (paintTexto.descent() + paintTexto.ascent()) / 2f
            canvas.drawText(tag, badgeRect.centerX(), baseline, paintTexto)
        }

        val out = ByteArrayOutputStream()
        saida.compress(Bitmap.CompressFormat.JPEG, 82, out)
        saida.recycle()
        return out.toByteArray()
    }

    fun montarColagemAprovadas(fotos: List<File>, tamanhoCelula: Int = 380): ByteArray? {
        val existentes = fotos.filter { it.isFile }.take(3)
        if (existentes.isEmpty()) return null
        val pares = existentes.mapNotNull { f ->
            runCatching { f.readBytes() to "image/jpeg" }.getOrNull()
        }
        if (pares.isEmpty()) return null
        return montarGradeNumerada(pares, tamanhoCelula)
    }

    private fun decodificarLimitado(bytes: ByteArray, alvo: Int): Bitmap? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        var sample = 1
        while (opts.outWidth / (sample * 2) >= alvo && opts.outHeight / (sample * 2) >= alvo) sample *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()

    private fun desenharCentralizado(canvas: Canvas, bmp: Bitmap, dest: RectF) {
        val escala = minOf(dest.width() / bmp.width.toFloat(), dest.height() / bmp.height.toFloat())
        val dw = bmp.width * escala
        val dh = bmp.height * escala
        val l = dest.centerX() - dw / 2f
        val t = dest.centerY() - dh / 2f
        canvas.drawBitmap(bmp, Rect(0, 0, bmp.width, bmp.height), RectF(l, t, l + dw, t + dh), null)
    }
}
