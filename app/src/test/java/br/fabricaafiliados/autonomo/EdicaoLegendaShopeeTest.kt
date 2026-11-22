package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class EdicaoLegendaShopeeTest {
    private fun no(id: String, texto: String, caixa: CaixaPx, editavel: Boolean = false) = CandidatoNo(1,
        "com.shopee.br.dfpluginshopee16:id/$id", texto, "", "", if (editavel) "android.widget.EditText" else "android.widget.TextView",
        caixa, true, editavel, true, true)
    private val campo = no("et_caption", "Microfone Karaokê #karaoke #audio", CaixaPx(352, 247, 1080, 508), true)
    private val mascara = no("rl_overlay", "", CaixaPx(0, 660, 1080, 2340))

    @Test fun karaokeNaoEConfirmacaoDeLegendaNemNoFallbackOcr() {
        val def = MacroPadraoShopee.BOXES_PADRAO.getValue("legenda_ok")
        assertNull(EdicaoLegendaShopee.confirmar(listOf(campo)))
        assertNull(BoxDetector.detectar(def, listOf(campo), 1080, 2340, permitirFallbackCoordenada = true))
        assertNull(BoxDetector.detectarPorOcrFallback(def, listOf(campo), "OK", 1080, 2340))
        assertNull(BoxDetector.detectarPorOcrFallback(def.copy(exigirMetadado = false), listOf(campo), null, 1080, 2340))
    }
    @Test fun mascaraTemPontoSeguroLongeDePostarESwitches() {
        assertNotNull(EdicaoLegendaShopee.campo(listOf(campo, mascara)))
        assertEquals(mascara, EdicaoLegendaShopee.mascara(listOf(campo, mascara)))
        val ponto = EdicaoLegendaShopee.pontoDaMascara(mascara, 1080, 2340)!!
        assertEquals(.5f, ponto.first, .001f)
        assertTrue(ponto.second * 2340 in 661f..800f)
        assertNull(EdicaoLegendaShopee.mascara(listOf(campo, mascara.copy(visible = false))))
        assertNull(EdicaoLegendaShopee.pontoDaMascara(mascara.copy(caixa = CaixaPx(0, 2174, 1080, 2340)), 1080, 2340))
    }
    @Test fun somenteRotuloExatoNaoEditavelPodeConfirmar() {
        val ok = no("ok", "OK", CaixaPx(930, 100, 1050, 160))
        assertEquals(ok, EdicaoLegendaShopee.confirmar(listOf(campo, ok)))
        assertNull(EdicaoLegendaShopee.confirmar(listOf(ok.copy(texto = "Salvar no dispositivo"))))
        assertNull(EdicaoLegendaShopee.confirmar(listOf(ok.copy(editable = true))))
    }
    @Test fun calibracaoLegadaNaoRemoveProtecaoDeConfirmacao() {
        val antiga = MacroPadraoShopee.BOXES_PADRAO.getValue("legenda_ok").copy(resourceIds = listOf(campo.resourceId), exigirMetadado = false, exigirTextoExato = false)
        val protegida = BoxRepositorio.aplicarProtecoesGaleria(antiga)
        assertTrue(protegida.exigirMetadado); assertTrue(protegida.exigirTextoExato)
        assertNull(BoxDetector.detectar(protegida, listOf(campo), 1080, 2340))
    }
}
