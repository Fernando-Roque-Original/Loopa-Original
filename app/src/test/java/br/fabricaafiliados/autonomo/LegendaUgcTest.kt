package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class LegendaUgcTest {
    private val titulo = "Tapete Infantil Decorativo 118x68cm Emborrachado Antiderrapante para Quarto Criança Bebê Macio Estampado e Lavável"
    private fun validar(legenda: String) = RegrasUgc.validar(ConteudoUgc(
        "Veja este tapete. Clica no carrinho laranja aqui embaixo", legenda, "Use only the referenced product"), titulo)

    @Test fun corrigeLegendaLongaDoProdutoQueFalhouNoAparelho() {
        val original = "$titulo para transformar a decoração do quarto com muito conforto e praticidade #infantil #decoracao #casa"
        val corrigida = RegrasUgc.normalizarLegenda(original, titulo)
        assertTrue(corrigida.length <= 149)
        assertTrue(corrigida.startsWith("Tapete para o dia a dia"))
        assertFalse(corrigida.contains("118x68cm"))
        validar(corrigida)
    }
    @Test fun normalizaQuebrasEPontuacaoDepoisDasHashtags() {
        val corrigida = RegrasUgc.normalizarLegenda("Tapete Infantil Decorativo\n118x68cm Emborrachado Antiderrapante\n#infantil #decoracao.", titulo)
        assertFalse(corrigida.contains('\n'))
        assertTrue(corrigida.endsWith("#infantil #decoracao"))
        validar(corrigida)
    }
    @Test fun adicionaHashtagsAusentesSemOutraChamadaDeIa() {
        val corrigida = RegrasUgc.normalizarLegenda(titulo, titulo)
        assertTrue(corrigida.endsWith("#achadinhos #shopee"))
        validar(corrigida)
    }
    @Test fun identificaTipoComumSemLerTituloDoAnuncio() {
        val corrigida = RegrasUgc.normalizarLegenda("Decore sua casa com praticidade #casa #decoracao", titulo)
        assertTrue(corrigida.startsWith("Tapete para o dia a dia"))
        validar(corrigida)
    }
    @Test fun tituloMuitoLongoMantemIdentificacaoSemEstourarOLimite() {
        val longo = "$titulo Para Decoração Infantil De Ambientes Variados Com Acabamento Especial e Outras Informações do Anúncio"
        val corrigida = RegrasUgc.normalizarLegenda(longo, longo)
        assertTrue(corrigida.length <= 149)
        RegrasUgc.validar(ConteudoUgc("Veja este tapete. Clica no carrinho laranja aqui embaixo", corrigida, "Referenced product"), longo)
    }
    @Test fun naoEliminaTravaContraPreco() {
        val corrigida = RegrasUgc.normalizarLegenda("Tapete Infantil Decorativo 118x68cm Emborrachado Antiderrapante por 10 reais #casa #infantil", titulo)
        assertThrows(IllegalArgumentException::class.java) { validar(corrigida) }
    }
}
