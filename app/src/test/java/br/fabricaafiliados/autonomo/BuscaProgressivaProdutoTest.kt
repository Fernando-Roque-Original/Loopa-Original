package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class BuscaProgressivaProdutoTest {

    private fun no(
        idx: Int,
        texto: String,
        l: Int,
        t: Int,
        r: Int,
        b: Int,
        clickable: Boolean = false,
        editable: Boolean = false,
        desc: String = "",
    ) = CandidatoNo(
        indice = idx,
        resourceId = "",
        texto = texto,
        contentDesc = desc,
        hintText = "",
        className = "android.widget.TextView",
        caixa = CaixaPx(l, t, r, b),
        clickable = clickable,
        editable = editable,
        visible = true,
        enabled = true,
    )

    @Test
    fun `encurta progressivamente do comeco sem deixar conectivo solto no fim`() {
        val titulo = "Organizador Movel Com 4 Prateleiras Para Diversos Itens Com Rodinha"
        val buscaInicial = ExtratorShopee.nomeCurto(titulo)
        val consultas = BuscaProgressivaProduto.gerarConsultas(titulo, buscaInicial)

        assertEquals(buscaInicial, consultas.first())
        assertTrue("Deve incluir 5 palavras sem 'Para'", "Organizador Movel Com 4 Prateleiras" in consultas)
        assertTrue("Deve incluir 4 palavras", "Organizador Movel Com 4" in consultas)
        assertFalse("Não deve gerar consulta terminando com conectivo 'Com'", "Organizador Movel Com" in consultas)
        assertTrue("Deve incluir 2 palavras", "Organizador Movel" in consultas)
        assertTrue("Deve ter fallback de palavra única forte", consultas.any { it == "Organizador" })
        assertTrue("Quantidade limitada para não travar a macro", consultas.size <= 8)
    }

    @Test
    fun `pula ruido promocional no inicio do titulo e gera versao sem acentos`() {
        val titulo = "[Promoção] Original Mesa de Cabeceira Retrô Pé Palito Com Prateleira"
        val consultas = BuscaProgressivaProduto.gerarConsultas(titulo, ExtratorShopee.nomeCurto(titulo))

        assertTrue(
            "Deve gerar consulta sem 'Promoção Original': $consultas",
            consultas.any { it.startsWith("Mesa de Cabeceira", ignoreCase = true) }
        )
        assertTrue(
            "Deve incluir versão sem acentos quando há acentuação: $consultas",
            consultas.any { it.contains("Retro", ignoreCase = false) }
        )
    }

    @Test
    fun `seleciona exatamente o card correspondente mesmo quando aparece em segundo lugar`() {
        val titulo = "Chinelo Masculino Palmilha 100% EVA Extramacia Solado Tratorado"
        val candidatos = listOf(
            // Cabeçalho no topo (deve ser ignorado)
            no(0, "Adicionar Produto", 350, 80, 730, 140),
            // Card 1: produto diferente
            no(1, "Sandália Feminina Rasteira Brilho Verão", 260, 560, 980, 650),
            no(2, "R$ 29,90", 260, 680, 420, 720),
            no(3, "Adicionar", 790, 720, 990, 795, clickable = true),
            // Card 2: produto correto!
            no(4, "Chinelo Masculino Palmilha EVA Extramacia Tratorado", 260, 920, 980, 1010),
            no(5, "R$ 49,90", 260, 1040, 420, 1080),
            no(6, "Adicionar", 790, 1080, 990, 1155, clickable = true),
            // Rodapé Feito (fora da lista)
            no(7, "Feito", 40, 2190, 1040, 2310, clickable = true),
        )

        val avaliacao = BuscaProgressivaProduto.avaliarTela(candidatos, titulo, 1080, 2340)

        assertFalse(avaliacao.semResultadosExplicito)
        assertTrue(avaliacao.temTextosDeCard)
        assertEquals(2, avaliacao.botoesAdicionar.size)
        val escolhido = avaliacao.melhorCorrespondente
        assertNotNull("Deve encontrar o card correspondente", escolhido)
        assertEquals("Deve escolher o botão do Card 2 (idx=6), não o do Card 1", 6, escolhido!!.botao.indice)
        assertFalse(escolhido.jaAdicionado)
    }

    @Test
    fun `detecta busca vazia e reconhece produto ja adicionado`() {
        val titulo = "Fritadeira Elétrica Air Fryer 4L"
        val vazia = listOf(
            no(0, "Adicionar Produto", 350, 80, 730, 140),
            no(1, "Nenhum produto encontrado", 220, 900, 860, 980),
        )
        val avVazia = BuscaProgressivaProduto.avaliarTela(vazia, titulo, 1080, 2340)
        assertTrue(avVazia.semResultadosExplicito)
        assertTrue(avVazia.botoesAdicionar.isEmpty())
        assertNull(avVazia.melhorCorrespondente)

        val adicionado = listOf(
            no(1, "Fritadeira Elétrica Air Fryer 4 Litros", 260, 560, 980, 650),
            no(2, "Adicionado", 790, 720, 990, 795, clickable = true),
        )
        val avAdd = BuscaProgressivaProduto.avaliarTela(adicionado, titulo, 1080, 2340)
        assertNotNull(avAdd.melhorCorrespondente)
        assertTrue(avAdd.melhorCorrespondente!!.jaAdicionado)
    }

    @Test
    fun `sem titulos expostos na arvore ainda encontra o primeiro botao adicionar`() {
        val candidatos = listOf(
            no(1, "R$ 39,90", 260, 680, 420, 720),
            no(2, "Adicionar", 790, 720, 990, 795, clickable = true),
        )
        val av = BuscaProgressivaProduto.avaliarTela(candidatos, "Organizador Multiuso", 1080, 2340)
        assertFalse(av.temTextosDeCard)
        assertEquals(1, av.botoesAdicionar.size)
        assertEquals(2, av.primeiroBotao?.botao?.indice)
    }

    @Test
    fun `scoreTexto prioriza titulo exato sobre anuncio parecido de outro vendedor`() {
        val titulo = "Estante Organizadora Multiuso com Rodinhas 360 Prateleira"
        val parecido = "[S-DP] Estante Com Rodinhas Prateleira Organizadora Carrinho"
        val exato = "Estante Organizadora Multiuso com Rodinhas 360° 4 Andares"

        val scoreParecido = BuscaProgressivaProduto.calcularScoreTexto(
            parecido, titulo, RegrasUgc.validarProdutoNoTexto(parecido, titulo)
        )
        val scoreExato = BuscaProgressivaProduto.calcularScoreTexto(
            exato, titulo, RegrasUgc.validarProdutoNoTexto(exato, titulo)
        )
        assertTrue("Título exato ($scoreExato) deve superar parecido ($scoreParecido)", scoreExato > scoreParecido + 0.15)
    }
}
