package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class ControlesFlowFormatoTest {
    private fun no(desc: String) = CandidatoNo(1, "", "", desc, "", "android.view.View",
        CaixaPx(0, 0, 200, 200), true, false, true, true)
    @Test fun formatoNaoDependeDaPosicaoDaGuia() {
        for (r in listOf("9:16\nGuia 2 de 2", "9:16\nGuia 5 de 5", "9:16")) {
            assertTrue(ControlesFlow.opcaoConfiguracao(no(r), "9:16"))
        }
        assertFalse(ControlesFlow.opcaoConfiguracao(no("16:9\nGuia 1 de 5"), "9:16"))
        assertFalse(ControlesFlow.opcaoConfiguracao(no("Imagem\nx1"), "x1"))
    }
    @Test fun quantidadeExataENoAcionavelSaoObrigatorios() {
        assertTrue(ControlesFlow.opcaoConfiguracao(no("x1\nGuia 1 de 4"), "x1"))
        assertFalse(ControlesFlow.opcaoConfiguracao(no("x2\nGuia 2 de 4"), "x1"))
        assertFalse(ControlesFlow.opcaoConfiguracao(no("x1").copy(enabled = false), "x1"))
        assertFalse(ControlesFlow.opcaoConfiguracao(no("x1").copy(visible = false), "x1"))
        assertFalse(ControlesFlow.opcaoConfiguracao(no("x1").copy(clickable = false), "x1"))
    }
    @Test fun resumoDoCompositorNaoPodeSerConfundidoComAbaDeModo() {
        assertTrue(ControlesFlow.abaModoImagem(no("Imagem\nGuia 1 de 2")))
        assertTrue(ControlesFlow.abaModoVideo(no("Vídeo\nGuia 2 de 2")))
        assertFalse(ControlesFlow.abaModoImagem(no("Imagem\nx1")))
        assertFalse(ControlesFlow.abaModoVideo(no("Vídeo\n9:16 · x1")))
        assertFalse(ControlesFlow.abaModoVideo(no("Animar\nx2")))
    }
}
