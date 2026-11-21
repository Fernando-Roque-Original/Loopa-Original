package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class SelecaoCurtidosTest {
    private fun no(texto: String, selected: Boolean = false, indice: Int = 1) = CandidatoNo(
        indice, "", texto, "", "", "android.widget.TextView", CaixaPx(400, 350, 600, 420),
        false, false, true, true, selected = selected)

    @Test fun exigeCurtidosSelecionadoEmVezDeTodos() {
        assertFalse(SelecaoCurtidos.confirmada(listOf(no("Todos", true), no("Curtidos"))))
        assertTrue(SelecaoCurtidos.confirmada(listOf(no("Todos"), no("Curtidos", true))))
        assertFalse(SelecaoCurtidos.confirmada(listOf(no("Meus produtos curtidos favoritos", true))))
    }

    @Test fun aceitaContadorDescricaoEEstadoNoAncestralClicavel() {
        val pai = no("", true, 2).copy(clickable = true)
        val aba = no("Curtidos (12)").copy(indiceAcionavel = 2)
        assertTrue(SelecaoCurtidos.confirmada(listOf(aba, pai)))
        assertTrue(SelecaoCurtidos.confirmada(listOf(no("").copy(contentDesc = "Favoritos", stateDescription = "Selecionado"))))
        assertFalse(SelecaoCurtidos.confirmada(listOf(aba, pai.copy(indice = 3))))
        assertFalse(SelecaoCurtidos.confirmada(listOf(aba.copy(visible = false), pai)))
    }

    @Test fun macroUsaCurtidosSeguidoDoPrimeiroProdutoSemBusca() {
        val passos = MacroPadraoShopee.obterPassos().map { it.seletor.removePrefix("box:") }
        assertFalse("pesquisar_produto" in passos)
        assertFalse("produtos_todos" in passos)
        assertEquals("adicionar_produto", passos[passos.indexOf("produtos_curtidos") + 1])
    }

    @Test fun webViewConfirmaMinhasCurtidasSomenteComTextoESublinhadoLaranja() {
        val w = 800; val h = 600
        val aba = no("Minhas Curtidas").copy(caixa = CaixaPx(200, 300, 400, 340))
        val pixels = IntArray(w * h) { 0xFFFFFFFF.toInt() }
        fun pintar(x1: Int, y1: Int, x2: Int, y2: Int) {
            for (y in y1 until y2) for (x in x1 until x2) pixels[y * w + x] = 0xFFEE4D2D.toInt()
        }
        pintar(500, 350, 700, 355) // Sublinhado em Todos não confirma Curtidos.
        assertFalse(SelecaoCurtidos.confirmadaVisual(w, h, pixels, aba))
        pintar(210, 310, 260, 320)
        assertFalse(SelecaoCurtidos.confirmadaVisual(w, h, pixels, aba))
        pintar(200, 360, 400, 365)
        assertTrue(SelecaoCurtidos.confirmadaVisual(w, h, pixels, aba))
        assertFalse(SelecaoCurtidos.confirmadaVisual(w, h, pixels, aba.copy(texto = "Todos")))
        assertFalse(SelecaoCurtidos.confirmadaVisual(w, h, pixels, aba.copy(caixa = CaixaPx(800, 300, 900, 340))))
    }
}
