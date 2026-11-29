package br.fabricaafiliados.autonomo

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InteligenciaMultimodalIaTest {

    @Test fun parseiaSelecaoDaMesmaVariantePreservandoOrdemELimite() {
        val json = JSONObject()
            .put("selecionadas", JSONArray(listOf(3, 1, 3, 5, 99, 0, 2)))
            .put("variante", "Preto Fosco")
            .put("motivo", "Todas da variante preta")

        val res = SelecaoFotosVariante.parsearResposta(json, totalFotos = 6, maximo = 3)
        assertNotNull(res)
        // #3 -> 2, #1 -> 0, #5 -> 4 (ignorou duplicado #3, fora de faixa #99/#0 e cortou no máximo 3)
        assertEquals(listOf(2, 0, 4), res!!.indicesOrdenados)
        assertEquals("Preto Fosco", res.variante)
    }

    @Test fun selecaoVaziaOuInvalidaRetornaNullParaAcionarFallback() {
        assertNull(SelecaoFotosVariante.parsearResposta(JSONObject(), totalFotos = 4))
        assertNull(
            SelecaoFotosVariante.parsearResposta(
                JSONObject().put("selecionadas", JSONArray(listOf(0, 9, -2))),
                totalFotos = 4,
            )
        )
    }

    @Test fun provaSocialUsaVendasELojaSemEnviarNotaParaNarracao() {
        val produto = Produto(
            origem = "https://shopee.com.br/product/1/2",
            titulo = "Mini Processador Elétrico",
            vendas = 1520,
            nota = 4.9,
            tipoLoja = "SHOPEE_MALL",
            precoMin = 39.90,
            descontoPct = 50,
        )
        val texto = ProvaSocialProduto.montarTexto(produto)
        assertNotNull(texto)
        assertTrue(texto!!.contains("1.520") || texto.contains("1,520"))
        assertFalse(texto.contains("4,9") || texto.contains("4.9"))
        assertFalse(LinguagemProduto.contemAvaliacao(texto))
        assertTrue(texto.contains("Loja Oficial"))
        assertFalse(SanitizadorComercial.contem(texto))
    }

    @Test fun provaSocialIgnoraMetricasBaixasOuAusentes() {
        val fraco = Produto(
            origem = "https://shopee.com.br/product/1/3",
            vendas = 12,
            nota = 3.5,
            tipoLoja = "NORMAL",
        )
        assertNull(ProvaSocialProduto.montarTexto(fraco))
    }

    @Test fun aprendizadoRoiExtraiTopVencedoresEGeraResumosLimpos() {
        val prodA = Produto(id = 10, origem = "u1", itemId = "100", titulo = "Organizador Giratório Acrílico")
        val prodB = Produto(id = 20, origem = "u2", itemId = "200", titulo = "Luminária LED Sensor Movimento")
        val postA = PostagemAgendada(
            id = 1,
            produtoId = 10,
            estado = Estado.PUBLICADO.name,
            roteiro = "Sua pia vive bagunçada? Esse organizador giratório deixa tudo à mão. Clica no carrinho laranja aqui embaixo.",
            publicadaEm = 1_000_000L,
        )
        val postB = PostagemAgendada(
            id = 2,
            produtoId = 20,
            estado = Estado.PUBLICADO.name,
            roteiro = "Nunca mais procure interruptor no escuro! Essa luminária acende sozinha. Clica no carrinho para garantir o seu.",
            publicadaEm = 1_000_100L,
        )
        val conversoes = listOf(
            ConversaoShopee("c1", "100", "o1", "Organizador", 4.50, 4.50, "COMPLETED", 1000L, 2000L),
            ConversaoShopee("c2", "200", "o2", "Luminária", 8.00, 8.00, "PENDING", 1001L, 2000L),
            ConversaoShopee("c3", "200", "o3", "Luminária", 6.00, 6.00, "COMPLETED", 1002L, 2000L),
            ConversaoShopee("c4", "100", "o4", "Organizador", 99.00, 99.00, "CANCELLED", 1003L, 2000L),
        )

        val padroes = AprendizadoRoiIa.extrairPadroesVencedores(
            conversoes = conversoes,
            postagens = listOf(postA, postB),
            produtos = mapOf(10L to prodA, 20L to prodB),
        )

        assertEquals(2, padroes.size)
        // Luminária tem R$14,00 (2 vendas), Organizador tem R$4,50 (1 venda; cancelada ignorada)
        assertEquals("200", padroes[0].itemId)
        assertEquals(2, padroes[0].vendas)
        assertEquals("Nunca mais procure interruptor no escuro!", padroes[0].gancho)
        assertEquals("100", padroes[1].itemId)
        assertEquals("Sua pia vive bagunçada?", padroes[1].gancho)

        val resumoRoteiro = AprendizadoRoiIa.resumoParaRoteiro(padroes)
        assertNotNull(resumoRoteiro)
        assertTrue(resumoRoteiro!!.contains("Nunca mais procure interruptor no escuro!"))
        assertFalse(SanitizadorComercial.contem(resumoRoteiro))

        val resumoMineracao = AprendizadoRoiIa.resumoParaMineracao(padroes)
        assertNotNull(resumoMineracao)
        assertTrue(resumoMineracao!!.contains("Luminária LED Sensor Movimento (2 vendas)"))
    }
}
