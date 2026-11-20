package br.fabricaafiliados.autonomo

import org.junit.Assert.assertEquals
import org.junit.Test

class ReinicioShopeeTest {
    private val pacote = MacroPadraoShopee.PACOTE_SHOPEE
    private fun no(texto: String = "", desc: String = "", id: String = "", x: Int = 10) = CandidatoNo(
        0, id, texto, desc, "", "android.widget.TextView", CaixaPx(x, 2000, x + 100, 2100),
        clickable = true, editable = false, visible = true, enabled = true,
    )
    private fun decidir(nos: List<CandidatoNo>, voltas: Int = 0, relancou: Boolean = false) =
        ReinicioShopee.decidir(pacote, nos, voltas, relancou)

    @Test fun homeCorretaNaoVoltaNemRelanca() {
        assertEquals(ReinicioShopee.Acao.PRONTO, decidir(listOf(no("Live e Vídeo"))))
        assertEquals(ReinicioShopee.Acao.PRONTO, decidir(listOf(no(desc = "tab_bar_button_video_and_live")), 8, true))
    }
    @Test fun telaProfundaVoltaAteOTetoERelancaUmaVez() {
        val nos = listOf(no("Biblioteca"))
        for (i in 0 until ReinicioShopee.MAX_VOLTAS) assertEquals(ReinicioShopee.Acao.VOLTAR, decidir(nos, i))
        assertEquals(ReinicioShopee.Acao.RELANCAR, decidir(nos, 8))
        assertEquals(ReinicioShopee.Acao.AGUARDAR, decidir(nos, 8, true))
    }
    @Test fun outroPacoteNaoAutorizaVoltarMesmoComHomeAntiga() {
        assertEquals(ReinicioShopee.Acao.AGUARDAR,
            ReinicioShopee.decidir("com.android.launcher", listOf(no("Live e Vídeo")), 0, false))
        assertEquals(ReinicioShopee.Acao.AGUARDAR, ReinicioShopee.decidir(null, emptyList(), 0, false))
    }
    @Test fun splashSemConteudoNaoAutorizaVoltar() {
        assertEquals(ReinicioShopee.Acao.AGUARDAR, decidir(emptyList()))
        assertEquals(ReinicioShopee.Acao.AGUARDAR, decidir(listOf(no().copy(clickable = false))))
        assertEquals(ReinicioShopee.Acao.AGUARDAR, decidir(listOf(no("Shopee"))))
    }
    @Test fun confirmacaoEEdicaoPrevalecemSobreHomeEncoberta() {
        for (n in listOf(no("Descartar alterações?"), no("Salvar como rascunho"),
            no(id = "com.shopee.br:id/et_caption"), no(id = "android:id/button1"))) {
            assertEquals(ReinicioShopee.Acao.PRESERVAR, decidir(listOf(no("Live e Vídeo"), n)))
            assertEquals(ReinicioShopee.Acao.PRESERVAR, decidir(listOf(n), 8))
        }
    }
    @Test fun duasAbasSeparadasSaoAmbiguasMasPaiEFilhoSaoUmaAba() {
        assertEquals(ReinicioShopee.Acao.AMBIGUO, decidir(listOf(no("Live e Vídeo"), no("Live e Vídeo", x = 400))))
        assertEquals(ReinicioShopee.Acao.PRONTO, decidir(listOf(no("Live e Vídeo"), no(desc = "tab_bar_button_video_and_live"))))
    }
    @Test fun ancoraPrecisaSerExataVisivelEHabilitada() {
        for (n in listOf(no("Vídeo"), no("Assista Live e Vídeo"), no("Live e Vídeo").copy(visible = false),
            no("Live e Vídeo").copy(enabled = false))) {
            org.junit.Assert.assertNotEquals(ReinicioShopee.Acao.PRONTO, decidir(listOf(n)))
        }
    }

    @Test fun iconeERotuloSeparadosDoRedmiCompartilhamOAlvoDaAba() {
        val icone = no(desc = "tab_bar_button_video_and_live").copy(
            caixa = CaixaPx(505, 2219, 574, 2288), indiceAcionavel = 4)
        val rotulo = no("Live e Vídeo").copy(caixa = CaixaPx(467, 2296, 612, 2334), indiceAcionavel = 4)
        assertEquals(ReinicioShopee.Acao.PRONTO, decidir(listOf(icone, rotulo)))
        assertEquals(ReinicioShopee.Acao.AMBIGUO, decidir(listOf(icone, rotulo.copy(indiceAcionavel = 5))))
    }
}
