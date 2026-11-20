package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class SelecaoGaleriaTest {
    private fun no(id: String, texto: String = "", caixa: CaixaPx = CaixaPx(168, 237, 267, 336)) =
        CandidatoNo(1, "com.shopee.br:id/$id", texto, "", "", "android.widget.LinearLayout",
            caixa, true, false, true, true)
    private val titulo = no("tv_pick_title", "FabricaAfiliados")
    private val grade = no("rv_gallery", caixa = CaixaPx(0, 237, 1080, 2175))
    private val check = no("ll_check").copy(resourceIdsAncestrais = listOf("com.shopee.br:id/rv_gallery"))

    @Test fun escolheMiniaturaUnicaIndependenteDaOrdemEDosDuplicadosDeJanela() {
        val nos = listOf(titulo, grade, check, check.copy(indice = 8))
        assertEquals(check.caixa, SelecaoGaleria.miniaturaUnica(nos.reversed()).caixa)
        assertEquals(check.caixa, SelecaoGaleria.miniaturaUnica(nos.map {
            if (it.resourceId.endsWith("ll_check")) it.copy(enabled = false) else it
        }).caixa)
    }
    @Test fun aberturaExigeNomeExatoNoCabecalhoEGradeVisivel() {
        assertFalse(SelecaoGaleria.albumAberto(listOf(no("album_name", "FabricaAfiliados"), grade)))
        assertFalse(SelecaoGaleria.albumAberto(listOf(titulo)))
        assertFalse(SelecaoGaleria.albumAberto(listOf(titulo.copy(texto = "FabricaAfiliadosTeste"), grade)))
        assertFalse(SelecaoGaleria.albumAberto(listOf(titulo, grade.copy(visible = false))))
        assertFalse(SelecaoGaleria.albumAberto(listOf(titulo, grade, no("rv_folder"))))
        assertTrue(SelecaoGaleria.albumAberto(listOf(titulo, grade)))
    }
    @Test fun recusaOutroAlbumMesmoComChecksValidos() {
        assertThrows(IllegalStateException::class.java) {
            SelecaoGaleria.miniaturaUnica(listOf(titulo.copy(texto = "FabricaUSB"), grade, check))
        }
    }
    @Test fun recusaGradeAmbiguaENaoEscolhePrimeiroArquivoArbitrariamente() {
        assertThrows(IllegalStateException::class.java) {
            SelecaoGaleria.miniaturaUnica(listOf(titulo, grade, check,
                check.copy(caixa = CaixaPx(439, 237, 538, 336))))
        }
    }
    @Test fun recusaCheckForaDaGradeEGradeSemMiniatura() {
        assertThrows(IllegalStateException::class.java) {
            SelecaoGaleria.miniaturaUnica(listOf(titulo, grade, no("ll_check")))
        }
        assertThrows(IllegalStateException::class.java) { SelecaoGaleria.miniaturaUnica(listOf(titulo, grade)) }
    }
    @Test fun exigeConfirmacaoDeExatamenteUmaSelecao() {
        val marcada = no("check", "1").copy(resourceIdsAncestrais = listOf("com.shopee.br:id/rv_gallery", "com.shopee.br:id/ll_check"))
        assertFalse(SelecaoGaleria.selecaoConfirmada(listOf(no("tv_pick_next", "Próximo"))))
        assertFalse(SelecaoGaleria.selecaoConfirmada(listOf(no("tv_pick_next", "Próximo (2)"))))
        assertFalse(SelecaoGaleria.selecaoConfirmada(listOf(no("tv_pick_top_next", "Próximo (1)"))))
        for (id in listOf("tv_pick_next", "tv_pick_top_next")) {
            assertTrue(SelecaoGaleria.selecaoConfirmada(listOf(no(id, "Próximo (1)"), marcada)))
            assertFalse(SelecaoGaleria.selecaoConfirmada(listOf(no(id, "Próximo (1)"), marcada.copy(texto = "2"))))
        }
    }
}
