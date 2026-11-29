package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class LinguagemProdutoTest {
    private val titulo = "Panela Inox Antiaderente Premium Marca XPTO 24cm Original"
    private val roteiro = "Essa panela deixa sua cozinha pronta para a rotina. Clica no carrinho laranja aqui embaixo"
    private val conteudo = ConteudoUgc(roteiro, "Panela para sua cozinha #casa #cozinha", "Use the exact referenced product")

    @Test fun recusaAvaliacoesNumericasPorExtensoEIndiretas() {
        for (texto in listOf("Produto 5 estrelas", "Cinco estrelas na Shopee", "Nota 4,9", "avaliação 4.8 de 5",
            "Pontuação de 4,7", "Produto bem avaliado", "melhor avaliado", "nota máxima", "rating 4.9", "reviews excelentes", "4,9/5")) {
            assertTrue("Avaliação não detectada: $texto", LinguagemProduto.contemAvaliacao(texto))
            assertThrows(IllegalArgumentException::class.java) { RegrasUgc.validar(conteudo.copy(roteiro = "$texto. $roteiro"), titulo) }
        }
    }
    @Test fun impedeAvaliacaoEmLegendaPromptVisualEDirecaoDeVoz() {
        assertThrows(IllegalArgumentException::class.java) { RegrasUgc.validar(conteudo.copy(legenda = "Panela cinco estrelas #casa #cozinha"), titulo) }
        assertThrows(IllegalArgumentException::class.java) { RegrasUgc.validar(conteudo.copy(promptVisual = "Show a 5 stars rating"), titulo) }
        assertThrows(IllegalArgumentException::class.java) { RegrasUgc.validar(conteudo.copy(direcaoVoz = "Fale nota 5"), titulo) }
    }
    @Test fun nomesComunsEMedidasTecnicasContinuamPermitidos() {
        RegrasUgc.validar(conteudo, titulo)
        assertFalse(LinguagemProduto.contemAvaliacao("Luminária de estrela para decorar"))
        assertFalse(LinguagemProduto.contemAvaliacao("Panela 24 cm com capacidade de 5 litros"))
        assertFalse(LinguagemProduto.contemAvaliacao("Air fryer 200°C e potência de 1500 W"))
        assertEquals("Caixa de som", LinguagemProduto.nomeComum("Mini Caixa de Som Ltonex AL-2022"))
    }
    @Test fun leituraDoTituloERecusadaMasNomeComumNaturalEPermitido() {
        assertThrows(IllegalArgumentException::class.java) { RegrasUgc.validar(conteudo.copy(roteiro = "$titulo. $roteiro"), titulo) }
        assertThrows(IllegalArgumentException::class.java) { RegrasUgc.validar(conteudo.copy(legenda = "$titulo #casa #cozinha"), titulo) }
        RegrasUgc.validar(conteudo.copy(roteiro = "Olha essa panela. Clica no carrinho laranja aqui embaixo"), titulo)
        assertFalse(LinguagemProduto.leTituloDoAnuncio("Essa panela ajuda na rotina", "Panela"))
    }
    @Test fun normalizacaoNaoInjetaTituloNemEscondeAvaliacaoDaValidacao() {
        val normal = RegrasUgc.normalizarLegenda(titulo, titulo)
        assertEquals("Panela para o dia a dia #achadinhos #shopee", normal)
        val comNota = RegrasUgc.normalizarLegenda("Panela nota 4,9 #casa #cozinha", titulo)
        assertTrue(LinguagemProduto.contemAvaliacao(comNota))
        assertThrows(IllegalArgumentException::class.java) { RegrasUgc.validar(conteudo.copy(legenda = comNota), titulo) }
    }
    @Test fun promptsDeTodosOsGeradoresRecusamRoteiroComAvaliacao() {
        for (gerar in listOf<() -> Any>(
            { PromptFlow.gemini(titulo, "Referenced product", "Cinco estrelas! $roteiro") },
            { PromptFlow.cenas(titulo, "Referenced product", "Nota 4,9! $roteiro") },
            { PromptFlow.videoComercialStoryboard(titulo, "Referenced product", "Produto bem avaliado! $roteiro") })) {
            assertThrows(IllegalArgumentException::class.java) { gerar() }
        }
    }
    @Test fun fechamentoSubstituiBlocoSuperiorSemSobreporDoisTextos() {
        val ass = LegendasAss.montarAss(listOf(CueLegenda(0, 850, "Fala inicial"), CueLegenda(850, 1000, "Clica no carrinho")), true, 1020)
        val linhas = ass.lineSequence().filter { it.startsWith("Dialogue:") }.toList()
        val fechamento = linhas.single { it.contains("CONFIRA JÁ") }.split(',')
        val inicio = fechamento[1]
        assertTrue(linhas.filter { it.startsWith("Dialogue: 0") }.all { it.split(',')[2] <= inicio })
        assertTrue(ass.contains("\\an5\\pos(540,960)"))
        assertFalse(ass.contains("\\pos(540,200)"))
    }
}
