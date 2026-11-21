package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class ControlesGeracaoTest {
    private fun no(desc: String = "", id: String = "") = CandidatoNo(1, id, "", desc, "", "android.widget.Button",
        CaixaPx(40, 40, 140, 140), true, false, true, true)

    @Test fun reconheceConfiguracaoFlowAntigaEAtualSemConfundirComAnimarFoto() {
        assertTrue(ControlesFlow.seletorModelo(no("Veo 3.1 - Lite\nx1")))
        assertTrue(ControlesFlow.seletorModelo(no("Animar\nx1")))
        assertTrue(ControlesFlow.seletorModelo(no("Animate\nx2")))
        assertFalse(ControlesFlow.seletorModelo(no("Animar")))
        assertFalse(ControlesFlow.seletorModelo(no("Animar foto")))
        assertFalse(ControlesFlow.seletorModelo(no("Animar\nx1").copy(enabled = false)))
    }
    @Test fun gerarExigeHabilitadoEAlvoUnico() {
        assertNotNull(ControlesFlow.botaoGerar(listOf(no("Gerar"))))
        assertNotNull(ControlesFlow.botaoGerar(listOf(no().copy(texto = "Generate"))))
        assertNull(ControlesFlow.botaoGerar(listOf(no("Gerar").copy(enabled = false))))
        assertThrows(IllegalStateException::class.java) {
            ControlesFlow.botaoGerar(listOf(no("Gerar"), no("Gerar").copy(indice = 2)))
        }
    }
    @Test fun curtidaNaoDesfazLikeExistente() {
        val antes = no(id = "buttonItemLike").copy(clickable = false)
        val depois = antes.copy(resourceId = "buttonItemLiked")
        assertTrue(CurtidaProduto.ehControle(antes))
        assertFalse(CurtidaProduto.jaCurtido(antes))
        assertTrue(CurtidaProduto.ehControle(depois))
        assertTrue(CurtidaProduto.jaCurtido(depois))
        assertFalse(CurtidaProduto.ehControle(no(id = "buttonProductBuyNow")))
    }
}
