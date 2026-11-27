package br.fabricaafiliados.autonomo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalOfferAndQuarantineTest {
    @Test
    fun ofertaExternaValidaIdsNumericosETitulo() {
        val ok = OfertaExterna.parse("345678901", "22446688001", "  Mini Processador Elétrico USB  ")
        assertEquals("https://shopee.com.br/product/345678901/22446688001", ok.url)
        assertEquals("Mini Processador Elétrico USB", ok.title)

        val invalida = runCatching { OfertaExterna.parse("abc", "123", "Produto válido") }
        assertTrue(invalida.isFailure)
    }

    @Test
    fun sessaoFlowRebaixaParaResultadoQuandoDownloadExpira() {
        val base = CenaFlowAuto(indice = 0, projeto = "FAB1-C1")
            .armarEnvio(1_000L)
            .observarEnvio(2_000L)
            .observarResultado("res-123")
            .armarDownload(10_000L, setOf(1L, 2L))

        assertFalse(FlowDownloads.downloadWebExpirado(base, 60_000L))
        assertTrue(FlowDownloads.downloadWebExpirado(base, 131_000L))

        val rebaixada = base.rebaixarParaResultado("download_expirado")
        assertEquals(FaseCenaFlow.RESULTADO, rebaixada.fase)
        assertNull(rebaixada.downloadIniciadoEm)
        assertEquals("res-123", rebaixada.resultado)
    }

    @Test
    fun selecionarWebChromeIgnoraPendentesERetornaCompleto() {
        val cena = CenaFlowAuto(indice = 0, projeto = "FAB1-C1")
            .armarEnvio(1_000L)
            .observarResultado("res-1")
            .armarDownload(100_000L, setOf(10L))

        val pendente = VideoBaixadoFlow(11L, "content://media/external/video/media/11", "flow.mp4", "com.android.chrome", 101L, true, 0L)
        assertTrue(FlowDownloads.temDownloadWebPendente(listOf(pendente), cena))
        assertNull(FlowDownloads.selecionarWebChrome(listOf(pendente), cena))

        val completo = pendente.copy(pendente = false, bytes = 2_400_000L)
        val escolhido = FlowDownloads.selecionarWebChrome(listOf(completo), cena)
        assertNotNull(escolhido)
        assertEquals(11L, escolhido?.id)
    }

    @Test
    fun extratorDetectaProdutoEsgotadoAntesDeGerarVideo() {
        val jsonOut = org.json.JSONObject("""{"@type":"Product","offers":{"availability":"https://schema.org/OutOfStock"}}""")
        assertEquals("jsonld_out_of_stock", ExtratorShopee.verificarDisponibilidadePublica("<html></html>", jsonOut))
        assertEquals("is_sold_out", ExtratorShopee.verificarDisponibilidadePublica("""{"is_sold_out":true}""", null))
        val jsonIn = org.json.JSONObject("""{"@type":"Product","offers":{"availability":"https://schema.org/InStock"}}""")
        assertNull(ExtratorShopee.verificarDisponibilidadePublica("<html>produto disponivel</html>", jsonIn))
    }
}
