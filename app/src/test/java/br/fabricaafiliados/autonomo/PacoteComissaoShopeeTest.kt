package br.fabricaafiliados.autonomo

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RastreamentoShopeeTest {
    @Test fun subIdsFazemRoundTripComMotorNormalizado() {
        val ids = ShopeeGraphql.subIdsRastreaveis(42, " Local-Gemini! ")
        assertEquals(listOf("fabrica", "post_42", "m_local_gemini"), ids)
        for (separador in listOf("-", ",", "/", "|", "&", " ")) {
            assertEquals(42L to "local_gemini", ShopeeGraphql.parsearUtmContent(ids.joinToString(separador)))
        }
        assertEquals(42L to "flow", ShopeeGraphql.parsearUtmContent("fabrica%2Dpost_42%2Dm_FLOW"))
        assertTrue(ShopeeGraphql.mutationLink("https://shopee.com.br/product/100/200", ids).contains("m_local_gemini"))
    }
    @Test fun semMotorEEntradasInvalidasNaoInventamAtribuicao() {
        assertEquals(listOf("fabrica", "post_1"), ShopeeGraphql.subIdsRastreaveis(1, null))
        assertEquals(null to null, ShopeeGraphql.parsearUtmContent(null))
        assertEquals(null to null, ShopeeGraphql.parsearUtmContent("prefixpost_42suffix"))
        assertEquals(null to null, ShopeeGraphql.parsearUtmContent("post_0"))
        assertEquals(null to null, ShopeeGraphql.parsearUtmContent("post_99999999999999999999999"))
        assertThrows(IllegalArgumentException::class.java) { ShopeeGraphql.subIdsRastreaveis(0, "flow") }
        assertTrue(ShopeeGraphql.subIdsRastreaveis(Long.MAX_VALUE, "a".repeat(100)).all { it.length <= 50 })
    }
    private fun conversao(utm: String?, item: String = "200") = ConversaoShopee(
        "c", item, "o", "Produto", 5.0, 5.0, "COMPLETED", 100, 200,
        utmContent = utm, buyerType = "NEW_BUYER")
    private val posts = listOf(
        AtribuicaoShopee(1, "200", 50_000, "flow", listOf("10", "11")),
        AtribuicaoShopee(2, "200", 90_000, "local", listOf("20")))
    @Test fun utmExatoVenceUltimaPostagemESomaUmaVez() {
        val c = conversao("fabrica-post_1-m_flow")
        val r = RoiShopee.resumir(listOf(c, c), posts)
        assertEquals(mapOf("flow" to 5.0), r.motores)
        assertEquals(mapOf("10" to 5.0), r.categorias)
        assertEquals(1, r.atribuicoesExatasUtm)
        assertEquals(1, r.clientesNovos)
        assertEquals(0.0, r.semPostagem, .001)
    }
    @Test fun utmSoComPostUsaMotorRegistradoEPodeAtribuirCompraDeOutroItem() {
        val r = RoiShopee.resumir(listOf(conversao("post_1", item = "999")), posts)
        assertEquals(mapOf("flow" to 5.0), r.motores)
        assertEquals(1, r.atribuicoesExatasUtm)
    }
    @Test fun postAusenteOuFuturoUsaFallbackSemContarComoExato() {
        for (utm in listOf(null, "post_999", "post_3")) {
            val r = RoiShopee.resumir(listOf(conversao(utm)), posts + AtribuicaoShopee(3, "200", 110_000, "gemini", emptyList()))
            assertEquals(mapOf("local" to 5.0), r.motores)
            assertEquals(0, r.atribuicoesExatasUtm)
        }
    }
    @Test fun motorIsoladoNaoContaComoPostagemExataENaoEscondeComissaoSemPostagem() {
        val r = RoiShopee.resumir(listOf(conversao("m_flow")), emptyList())
        assertEquals(mapOf("flow" to 5.0), r.motores)
        assertEquals(0, r.atribuicoesExatasUtm)
        assertEquals(5.0, r.semPostagem, .001)
    }
}

class ValidadorComissaoEntradaTest {
    private val agora = 1_800_000_000_000L
    private val produto = Produto(origem = "x", comissaoPct = .12, dadosApiAtualizadosEm = agora)
    @Test fun ofertaVencidaBloqueiaInclusiveNoLimite() {
        val aviso = ValidadorComissaoEntrada.avaliarAntesDeProduzir(produto.copy(ofertaExpiraEm = agora), .1, agora)
        assertTrue(aviso!!.bloquear); assertTrue(aviso.motivo.contains("vencida"))
    }
    @Test fun comissaoZeradaAusenteOuInvalidaBloqueia() {
        for (pct in listOf(0.0, null, -.1, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertTrue(ValidadorComissaoEntrada.avaliarAntesDeProduzir(produto.copy(comissaoPct = pct), 0.0, agora)!!.bloquear)
        }
    }
    @Test fun abaixoDoPisoBloqueia() {
        assertTrue(ValidadorComissaoEntrada.avaliarAntesDeProduzir(produto, .13, agora)!!.motivo.contains("piso"))
    }
    @Test fun semDadosApiMantemFluxoSemApi() {
        assertNull(ValidadorComissaoEntrada.avaliarAntesDeProduzir(Produto(origem = "x"), .1, agora))
    }
    @Test fun dentroDoPisoInclusiveIgualdadePermite() {
        assertNull(ValidadorComissaoEntrada.avaliarAntesDeProduzir(produto, .12, agora))
        assertNull(ValidadorComissaoEntrada.avaliarAntesDeProduzir(produto.copy(ofertaExpiraEm = agora + 1), .1, agora))
    }
}

class QueriesEstendidasShopeeTest {
    @Test fun produtoIncluiFiltrosOpcionaisEPreservaEscapingEPaginacao() {
        val q = ShopeeGraphql.queryOfertas("200", "100", "a\"b", 3, 30,
            sortType = 5, listType = 1, isAMSSeller = true, isKeySeller = false, productCatId = 10)
        for (arg in listOf("page:3", "limit:30", "itemId:200", "shopId:100", "sortType:5", "listType:1",
            "isAMSSeller:true", "isKeySeller:false", "productCatId:10", "keyword:\"a\\\"b\"")) assertTrue(q.contains(arg))
        assertFalse(ShopeeGraphql.queryOfertas().contains("isAMSSeller"))
    }
    @Test fun lojaIncluiOrdenacaoPorComissaoESeller() {
        val q = ShopeeGraphql.queryLojas("a\"b", 2, ShopeeGraphql.SORT_LOJA_MAIOR_COMISSAO, true)
        assertTrue(q.contains("shopOfferV2(page:2,limit:20"))
        assertTrue(q.contains("sortType:2,isKeySeller:true"))
        assertTrue(q.contains("keyword:\"a\\\"b\""))
        assertFalse(ShopeeGraphql.queryLojas(null, 1).contains("sortType"))
    }
    @Test fun conversoesIncluemExtrasApenasQuandoPedidos() {
        val q = ShopeeGraphql.queryConversoes(1, 200, "x\"y", true)
        for (campo in listOf("utmContent", "buyerType", "qty", "itemPrice", "scrollId:\"x\\\"y\"")) assertTrue(q.contains(campo))
        val base = ShopeeGraphql.queryConversoes(1, 200, null, false)
        for (campo in listOf("utmContent", "buyerType", "qty", "itemPrice", ",scrollId:")) assertFalse(base.contains(campo))
        assertThrows(IllegalArgumentException::class.java) { ShopeeGraphql.queryConversoes(200, 1, null, true) }
    }
    @Test fun parserPreservaExtrasEAgrupaQuantidadeSemDuplicarComissao() {
        val raw = JSONObject("""{"conversionReport":{"nodes":[{"conversionId":"c","conversionStatus":"PENDING",
            "totalCommission":5,"purchaseTime":100,"utmContent":"post_1-m_flow","buyerType":"NEW_BUYER",
            "orders":[{"orderId":"o1","items":[{"itemId":"200","itemCommission":2,"qty":2,"itemPrice":30}]},
            {"orderId":"o2","items":[{"itemId":"200","itemCommission":3,"qty":1,"itemPrice":30}]}]}]}}""")
        val c = ShopeeGraphql.conversoes(raw, 200).itens.single()
        assertEquals("post_1-m_flow", c.utmContent); assertEquals("NEW_BUYER", c.buyerType)
        assertEquals(3, c.qty); assertEquals(30.0, c.itemPrice!!, .001)
        assertEquals(5.0, c.itemCommission, .001); assertEquals("o1,o2", c.orderId)
        val antiga = ShopeeGraphql.conversoes(JSONObject("""{"conversionReport":{"nodes":[{"conversionId":"c","orders":[{"items":[{"itemId":"1"}]}]}]}}"""), 200).itens.single()
        assertNull(antiga.utmContent); assertNull(antiga.qty); assertNull(antiga.itemPrice)
    }
    private fun erro(message: String, code: String = "GRAPHQL_VALIDATION_FAILED") = assertThrows(ErroShopeeApi::class.java) {
        ShopeeGraphql.dados(JSONObject().put("errors", org.json.JSONArray().put(JSONObject().put("message", message)
            .put("extensions", JSONObject().put("code", code)))).toString())
    }
    @Test fun schemaRecusadoReexecutaConsultaBaseUmaVez() {
        val e = erro("Unknown argument isAMSSeller on productOfferV2")
        assertTrue(e.schemaIncompativel)
        var bases = 0
        assertEquals("base", consultarShopeeCompativel({ throw e }, { bases++; "base" }))
        assertEquals(1, bases)
        assertTrue(erro("Cannot query field utmContent", "10000").schemaIncompativel)
    }
    @Test fun redeEAutenticacaoNaoDisparamFallbackSemFiltros() {
        for (e in listOf(erro("System Error", "10000"), erro("Forbidden", "FORBIDDEN"), ErroShopeeApi(true, "Timeout"))) {
            var bases = 0
            assertSame(e, assertThrows(ErroShopeeApi::class.java) { consultarShopeeCompativel({ throw e }, { bases++; "base" }) })
            assertEquals(0, bases)
        }
    }
    @Test fun respostaEstendidaComSucessoNaoConsultaBaseEFalhaDaBasePropaga() {
        assertEquals("ok", consultarShopeeCompativel({ "ok" }, { error("Não deveria chamar") }))
        val falhaBase = ErroShopeeApi(true, "Rede")
        assertSame(falhaBase, assertThrows(ErroShopeeApi::class.java) {
            consultarShopeeCompativel({ throw erro("Cannot query field qty") }, { throw falhaBase })
        })
    }
}

class RetentativaLeituraShopeeTest {
    @Test fun sucessoNaoEsperaNemRepete() {
        var chamadas = 0
        assertEquals("ok", repetirConsultaShopee(esperar = { error("Não deve esperar") }) { chamadas++; "ok" })
        assertEquals(1, chamadas)
    }
    @Test fun erroTransitorioRepeteComEsperaLimitadaEPreservaResultado() {
        var chamadas = 0
        val esperas = mutableListOf<Long>()
        val resultado = repetirConsultaShopee(esperar = esperas::add) {
            if (++chamadas < 3) throw ErroShopeeApi(true, "System Error")
            "ok"
        }
        assertEquals("ok", resultado)
        assertEquals(listOf(1200L, 2400L), esperas)
        assertEquals(3, chamadas)
    }
    @Test fun schemaEAutenticacaoNaoSaoRepetidos() {
        for (erro in listOf(ErroShopeeApi(true, "Schema", true), ErroShopeeApi(false, "Auth"))) {
            var chamadas = 0
            assertSame(erro, assertThrows(ErroShopeeApi::class.java) {
                repetirConsultaShopee(esperar = { error("Não deve esperar") }) { chamadas++; throw erro }
            })
            assertEquals(1, chamadas)
        }
    }
    @Test fun tresFalhasPreservamErroSemLoopInfinito() {
        val erro = ErroShopeeApi(true, "Timeout")
        var chamadas = 0
        assertSame(erro, assertThrows(ErroShopeeApi::class.java) {
            repetirConsultaShopee(esperar = {}) { chamadas++; throw erro }
        })
        assertEquals(3, chamadas)
    }
    @Test fun cancelamentoDaConsultaOuDaEsperaPropaga() {
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            repetirConsultaShopee(esperar = { error("Não deve esperar") }) { throw java.util.concurrent.CancellationException() }
        }
        var chamadas = 0
        assertThrows(InterruptedException::class.java) {
            repetirConsultaShopee(esperar = { throw InterruptedException() }) { chamadas++; throw ErroShopeeApi(true, "Rede") }
        }
        assertEquals(1, chamadas)
    }
}
