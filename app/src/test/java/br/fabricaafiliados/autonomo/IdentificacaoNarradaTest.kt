package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class IdentificacaoNarradaTest {
    private val titulo = "Deo Parfum Avon Iconic Collection Sweet Honesty Fun 100ml"
    @Test fun deoParfumEhPerfumeNaoUmaSiglaSemIdentidade() {
        assertEquals("Perfume", LinguagemProduto.nomeComum(titulo))
        assertEquals("Perfume", LinguagemProduto.nomeComum("Eau de Parfum feminino"))
        assertEquals("Perfume", LinguagemProduto.nomeComum("Colônia feminina"))
        assertEquals("Frasco", LinguagemProduto.nomeComum("Frasco para perfume vazio"))
        assertEquals("Organizador", LinguagemProduto.nomeComum("Porta perfume organizador"))
    }
    @Test fun rejeitaRoteiroRealQueAnunciavaEmbalagemECenario() {
        val cenas = listOf(CenaNarracao("Esse frasco facetado chama atenção pelo formato.", "curioso"),
            CenaNarracao("O vidro dá um brilho que valoriza a penteadeira.", "precisao"), CenaNarracao("Clica no carrinho.", "conclusao"))
        val c = ConteudoUgc(cenas.joinToString(" ") { it.texto }, "Perfume feminino #perfume #beleza", "Use reference photos", cenas = cenas)
        assertThrows(IllegalArgumentException::class.java) { RegrasUgc.validarGerado(c, titulo) }
        assertThrows(IllegalArgumentException::class.java) { LinguagemProduto.exigirIdentificacaoNarrada("Essa penteadeira organiza os perfumes. Clica no carrinho.", titulo) }
    }
    @Test fun aceitaProdutoEmUsoSemExigirMarcaOuTituloCompleto() {
        LinguagemProduto.exigirIdentificacaoNarrada("Esse perfume acompanha seu momento de se arrumar. Clica no carrinho.", titulo)
        LinguagemProduto.exigirIdentificacaoNarrada("Essa fragrância acompanha seu momento de se arrumar. Clica no carrinho.", titulo)
        LinguagemProduto.exigirIdentificacaoNarrada("Essa panela vai ao fogão.", "Panela de inox")
    }
    @Test fun outroProdutoReconhecidoTambemNaoPodeVirarCenario() {
        assertThrows(IllegalArgumentException::class.java) { LinguagemProduto.exigirIdentificacaoNarrada("Essa cozinha ficou organizada. Clica no carrinho.", "Organizador de talheres") }
        assertThrows(IllegalArgumentException::class.java) { LinguagemProduto.exigirIdentificacaoNarrada("Esse frasco tem perfumeira elegante.", titulo) }
    }
}
