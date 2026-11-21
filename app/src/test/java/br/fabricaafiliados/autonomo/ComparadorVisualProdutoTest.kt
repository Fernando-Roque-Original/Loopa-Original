package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class ComparadorVisualProdutoTest {

    private fun criarImagemProduto(
        w: Int,
        h: Int,
        corFundo: Int,
        corObjeto: Int,
        corDetalhe: Int,
        comFaixaPromoInferior: Boolean = false,
        deslocarX: Int = 0,
    ): IntArray {
        val px = IntArray(w * h) { corFundo }
        // Objeto central (ex.: estante / produto colorido)
        for (y in (h * 0.20).toInt() until (h * 0.80).toInt()) {
            for (x in ((w * 0.25).toInt() + deslocarX).coerceAtLeast(0) until ((w * 0.75).toInt() + deslocarX).coerceAtMost(w)) {
                px[y * w + x] = corObjeto
            }
        }
        // Detalhe interno distinto
        for (y in (h * 0.35).toInt() until (h * 0.55).toInt()) {
            for (x in ((w * 0.35).toInt() + deslocarX).coerceAtLeast(0) until ((w * 0.65).toInt() + deslocarX).coerceAtMost(w)) {
                px[y * w + x] = corDetalhe
            }
        }
        // Faixa promocional laranja da Shopee na borda inferior (10% inferiores)
        if (comFaixaPromoInferior) {
            for (y in (h * 0.88).toInt() until h) {
                for (x in 0 until w) {
                    px[y * w + x] = 0xFFEE4D2D.toInt()
                }
            }
        }
        return px
    }

    @Test
    fun `mesma foto com faixa promocional na borda mantem alta similaridade`() {
        val branco = 0xFFFFFFFF.toInt()
        val ref = criarImagemProduto(96, 96, branco, 0xFF1F4E79.toInt(), 0xFFD99B26.toInt())
        val comBadge = criarImagemProduto(96, 96, branco, 0xFF1F4E79.toInt(), 0xFFD99B26.toInt(), comFaixaPromoInferior = true)

        val sim = MetricasVisuais.similaridade(ref, 96, 96, comBadge, 96, 96)
        assertTrue("Mesma foto com selo Shopee deve manter alta similaridade (>= 0.85), obtido=$sim", sim >= 0.85)
    }

    @Test
    fun `produtos diferentes em fundo branco nao geram falso positivo`() {
        val branco = 0xFFFFFFFF.toInt()
        val estanteAzul = criarImagemProduto(96, 96, branco, 0xFF1F4E79.toInt(), 0xFFD99B26.toInt())
        val chineloPreto = criarImagemProduto(96, 96, branco, 0xFF2B2B2B.toInt(), 0xFFC0392B.toInt(), deslocarX = 12)

        val sim = MetricasVisuais.similaridade(estanteAzul, 96, 96, chineloPreto, 96, 96)
        assertTrue("Produtos distintos em fundo branco devem ter baixa similaridade (< 0.60), obtido=$sim", sim < 0.60)
    }

    @Test
    fun `localizarRegiaoMiniatura prefere ImageView real a esquerda do card e faz fallback geometrico`() {
        val card = BuscaProgressivaProduto.CardProdutoResultado(
            botao = CandidatoNo(
                indice = 5, resourceId = "", texto = "Adicionar", contentDesc = "", hintText = "",
                className = "android.widget.TextView", caixa = CaixaPx(832, 740, 998, 785),
                clickable = true, editable = false, visible = true, enabled = true,
            ),
            jaAdicionado = false,
            textoCard = "Estante Organizadora",
            corresponde = true,
            cobertura = 0.8,
            palavrasCasadas = 2,
            scoreTexto = 0.8,
        )
        val thumbReal = CandidatoNo(
            indice = 2, resourceId = "com.shopee.br:id/iv_product", texto = "", contentDesc = "", hintText = "",
            className = "android.widget.ImageView", caixa = CaixaPx(36, 560, 276, 800),
            clickable = false, editable = false, visible = true, enabled = true,
        )
        val comNo = ComparadorVisualProduto.localizarRegiaoMiniatura(card, 0, listOf(card), listOf(thumbReal, card.botao), 1080, 2340)
        assertEquals(thumbReal.caixa, comNo)

        val semNo = ComparadorVisualProduto.localizarRegiaoMiniatura(card, 0, listOf(card), listOf(card.botao), 1080, 2340)
        assertTrue("Fallback deve ficar na esquerda da tela: $semNo", semNo.left < 100 && semNo.right <= 350)
        assertTrue("Fallback deve ter área quadrada válida: $semNo", semNo.width >= 200 && semNo.height >= 200)
    }
}
