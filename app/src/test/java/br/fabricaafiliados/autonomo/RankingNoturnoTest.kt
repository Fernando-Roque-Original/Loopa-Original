package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class RankingNoturnoTest {
    private fun no(texto: String, y: Int, id: String = "", x: Int = 393) = CandidatoNo(1, id, texto, "", "", "android.widget.TextView",
        CaixaPx(x, y, x + 300, y + 45), false, false, true, true)
    private fun card(nota: String = "4.8", comissao: String = "9,5%") = listOf(
        no("Organizador de cozinha com divisórias", 760), no("+ 3,8mil Itens Vendidos", 865),
        no("R$37,99", 922), no(nota, 922, x = 700), no("Taxa de comissão", 1041), no(comissao, 1041, x = 700))
    @Test fun leSinaisReaisSemPreencherValoresAusentes() {
        val candidato = RankingNoturno.candidatos(card(), 2340).single()
        assertEquals(3800L, candidato.vendas); assertEquals(4.8, candidato.nota, .001); assertEquals(9.5, candidato.comissao, .001)
        assertTrue(RankingNoturno.candidatos(card().filterNot { it.texto == "4.8" }, 2340).isEmpty())
    }
    @Test fun rejeitaNotaBaixaSemComissaoECardCortado() {
        assertTrue(RankingNoturno.candidatos(card(nota = "4.4"), 2340).isEmpty())
        assertTrue(RankingNoturno.candidatos(card(comissao = "0%"), 2340).isEmpty())
        assertTrue(RankingNoturno.candidatos(card(), 790).isEmpty())
    }
    @Test fun quantidadesAbreviadasDaShopee() {
        assertEquals(34700L, RankingNoturno.quantidade("34,7mil Itens Vendidos"))
        assertEquals(1000L, RankingNoturno.quantidade("1mil+ Vendido"))
        assertEquals(97L, RankingNoturno.quantidade("97 Vendido(s)"))
        assertNull(RankingNoturno.quantidade("Sem dados"))
    }
    @Test fun compartilharRotuladoFuncionaComOutraTopologiaSemClicarEmIconeAmbiguo() {
        val titulo = no("Organizador de cozinha", 1460, "labelProductPageProductName")
        val compartilhar = no("Compartilhar produto", 100, "share_product", 700)
        assertEquals(compartilhar, RankingNoturno.compartilharAnuncio(listOf(titulo, compartilhar), 1080))
        assertNull(RankingNoturno.compartilharAnuncio(listOf(compartilhar), 1080))
        assertNull(RankingNoturno.compartilharAnuncio(listOf(titulo, compartilhar.copy(enabled = false)), 1080))
    }
    @Test fun compartilharSoNaPaginaNormalComTopologiaConfirmada() {
        val icones = listOf(596, 717, 959).map { no("", 102, "buttonActionBarIconItem", it) }
        assertNull(RankingNoturno.compartilharAnuncio(icones + no("Compartilhe para Ganhar", 2200), 1080))
        val normal = icones + no("Organizador de cozinha", 1460, "labelProductPageProductName")
        assertEquals(717, RankingNoturno.compartilharAnuncio(normal, 1080)!!.caixa.left)
        assertNull(RankingNoturno.compartilharAnuncio(normal.drop(1), 1080))
    }
}
