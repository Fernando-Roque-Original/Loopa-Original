package br.fabricaafiliados.autonomo

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ShopeeGraphqlTest {
    @Test fun aceitaCdnDaShopeeSemAceitarDominiosParecidosOuCredenciaisNaUrl() {
        assertTrue(ShopeeGraphql.imagemValida("https://cf.shopee.com.br/file/foto"))
        for (url in listOf("http://cf.shopee.com.br/file/foto", "https://cf.shopee.com.br.evil.test/file/foto",
            "https://evilcf.shopee.com.br/file/foto", "https://cf.shopee.com.br@evil.test/file/foto",
            "https://usuario@cf.shopee.com.br/file/foto", "https://cf.shopee.com.br:8080/file/foto")) {
            assertFalse(url, ShopeeGraphql.imagemValida(url))
        }
    }

    @Test fun assinaturaUsaBytesExatosEHexMinusculo() {
        // Vetor sintético; não usa nenhuma credencial de conta.
        val id = 7.toString(); val secret = "fixture"
        val payload = "{}"
        assertEquals("218d7cba71c38ec9b6f6243419d76ca5139d5475879ae8b24866e66bcbc5591c", ShopeeGraphql.assinatura(id, 1, payload, secret))
        assertEquals("SHA256 Credential=7, Timestamp=1, Signature=" + ShopeeGraphql.assinatura(id, 1, payload, secret),
            ShopeeGraphql.autorizacao(id, 1, payload, secret))
        assertNotEquals(ShopeeGraphql.assinatura(id, 1, payload, secret), ShopeeGraphql.assinatura(id, 1, "{ }", secret))
        assertEquals("{\"query\":\"{abc}\"}", ShopeeGraphql.payload("{abc}"))
    }
    @Test fun queryNaoUsaAmsNemCamposQueNaoExistemNoProductOffer() {
        val q = ShopeeGraphql.queryOfertas("200", "100", "a\"b\\c", limit = 1)
        assertTrue(q.contains("itemId:200")); assertTrue(q.contains("shopId:100"))
        assertFalse(q.contains("isAMSOffer")); assertFalse(q.contains("description")); assertFalse(q.contains("images"))
        assertTrue(q.contains("sellerCommissionRate")); assertTrue(q.contains("appExistRate"))
        assertThrows(IllegalArgumentException::class.java) { ShopeeGraphql.queryOfertas("1) {bad", limit = 1) }
        assertThrows(IllegalArgumentException::class.java) { ShopeeGraphql.queryDadosFeed("feed", -1, 10) }
    }
    @Test fun ofertaNumerosComoStringsENullNaoVirandoZero() {
        val oferta = ShopeeGraphql.ofertas(ShopeeGraphql.dados("""{"data":{"productOfferV2":{"nodes":[{
            "itemId":"200","shopId":100,"productName":"Suporte","price":"29.90","priceMin":"29.90","priceMax":"29.90",
            "commissionRate":"0.12","sellerCommissionRate":"0.03","appExistRate":"0.11","sales":123,"ratingStar":"4.9",
            "periodEndTime":"2000000000","productCatIds":[1,2],"imageUrl":"https://down-br.img.susercontent.com/file/capa",
            "offerLink":"https://shope.ee/abc"}]}}}""")).single()
        assertEquals(.12, oferta.comissao!!, .00001); assertNull(oferta.valorComissao)
        val p = oferta.aplicar(Produto(origem = "link", descricao = "Material: aço", imagens = """["https://down-br.img.susercontent.com/file/secundaria"]"""), 123)
        assertEquals("Material: aço", p.descricao); assertEquals(2, JSONArray(p.imagens).length())
        assertEquals(2_000_000_000_000L, p.ofertaExpiraEm)
        assertThrows(IllegalArgumentException::class.java) { oferta.aplicar(p.copy(lojaId = "999"), 1) }
    }
    @Test fun segundoParseDeColumnsEImagensDinamicasSemLimitarGaleria() {
        val cols = JSONObject().put("itemid", "200").put("title", "Suporte de mesa").put("description", "Material: aço")
            .put("item_rating", "4.9").put("image_link", "https://down-br.img.susercontent.com/file/a")
            .put("image_link_2", "https://down-br.img.susercontent.com/file/b")
            .put("image_link_17", "https://down-br.img.susercontent.com/file/c")
            .put("image_link_4", "http://fake.test/x").put("product_link", "https://shopee.com.br/product/100/200")
            .put("product_short link", "https://shope.ee/abc").put("global_catid1", "10")
        val raw = JSONObject().put("getItemFeedData", JSONObject()
            .put("rows", JSONArray().put(JSONObject().put("columns", cols.toString()).put("updateType", "UPDATE"))
                .put(JSONObject().put("columns", "{bad")))
            .put("pageInfo", JSONObject("""{"offset":0,"limit":2,"totalCount":5,"hasMore":true}""")))
        val p = ShopeeGraphql.paginaFeed(raw)
        assertEquals(2, p.linhasLidas); assertEquals(1, p.itens.size); assertEquals(3, p.itens.single().imagens.size)
        assertEquals("100", p.itens.single().produto()!!.lojaId)
        assertEquals("Material: aço", p.itens.single().produto()!!.descricao)
        assertNull(p.itens.single().copy(productLink = "https://shopee.com.br/product/100/201").produto())
    }
    @Test fun errosGraphqlNaoSaoInterpretadosComoOfertaInativa() {
        val erro = assertThrows(ErroShopeeApi::class.java) { ShopeeGraphql.dados("""{"errors":[{"message":"System Error","extensions":{"code":10000}}],"data":null}""") }
        assertTrue(erro.transitorio)
        assertThrows(ErroShopeeApi::class.java) { ShopeeGraphql.dados("invalid") }
        assertThrows(Exception::class.java) { ShopeeGraphql.ofertas(JSONObject("{}")) }
    }
    @Test fun feedsConversoesELinkCurto() {
        val feeds = ShopeeGraphql.feeds(JSONObject("""{"listItemFeeds":{"feeds":[{"datafeedId":"f","datafeedName":"Shopee Oficial BR","date":"2026-11-25","totalCount":100000,"feedMode":"FULL"}]}}"""))
        assertEquals("f", feeds.single().id)
        val c = ShopeeGraphql.conversoes(JSONObject("""{"conversionReport":{"nodes":[{"conversionId":"c","conversionStatus":"PENDING","totalCommission":"5.5","purchaseTime":100,"orders":[{"orderId":"o","items":[{"itemId":"200","itemName":"Suporte","itemCommission":"2.5"},{"itemId":"200","itemName":"Suporte","itemCommission":"3.0"}]}]}],"pageInfo":{"hasNextPage":true,"scrollId":"next"}}}"""), 200)
        assertEquals(1, c.itens.size); assertEquals(5.5, c.itens.single().itemCommission, .001)
        assertTrue(c.temMais); assertEquals("next", c.scrollId)
        assertTrue(ShopeeGraphql.mutationLink("https://shopee.com.br/product/100/200", listOf("fabrica","post_1")).contains("subIds:[\"fabrica\",\"post_1\"]"))
        assertThrows(IllegalArgumentException::class.java) { ShopeeGraphql.mutationLink("https://evil.test", emptyList()) }
        assertEquals("https://shope.ee/abc", ShopeeGraphql.link(JSONObject("""{"generateShortLink":{"shortLink":"https://shope.ee/abc"}}""")))
    }
    @Test fun distingueErroTransitorio10000DeRecusaDeSchemaEAuth() {
        val sysErr = assertThrows(ErroShopeeApi::class.java) {
            ShopeeGraphql.dados("""{"errors":[{"message":"System Error","extensions":{"code":10000}}],"data":null}""")
        }
        assertTrue(sysErr.transitorio)
        assertFalse(sysErr.schemaIncompativel)
        assertTrue(sysErr.message.orEmpty().contains("10000"))

        val schemaErr = assertThrows(ErroShopeeApi::class.java) {
            ShopeeGraphql.dados("""{"errors":[{"message":"Unknown argument \"isKeySeller\" on field \"shopOfferV2\"","extensions":{"code":"GRAPHQL_VALIDATION_FAILED"}}]}""")
        }
        assertFalse(schemaErr.transitorio)
        assertTrue(schemaErr.schemaIncompativel)

        val authErr = assertThrows(ErroShopeeApi::class.java) {
            ShopeeGraphql.dados("""{"errors":[{"message":"Invalid signature","extensions":{"code":10020}}]}""")
        }
        assertFalse(authErr.transitorio)
        assertFalse(authErr.schemaIncompativel)

        // Retry repete erro transitório 10000 com espera crescente até 3 tentativas e NÃO aciona fallback de schema.
        val esperas = mutableListOf<Long>()
        var tentativasSys = 0
        var chamouFallbackSys = false
        assertThrows(ErroShopeeApi::class.java) {
            consultarShopeeCompativel(
                estendida = {
                    repetirConsultaShopee(esperar = { esperas += it }) {
                        tentativasSys++
                        throw sysErr
                    }
                },
                base = { chamouFallbackSys = true; "fallback" },
            )
        }
        assertEquals(3, tentativasSys)
        assertEquals(listOf(1200L, 2400L), esperas)
        assertFalse(chamouFallbackSys)

        // Recusa de schema NÃO repete 3 vezes e ACIONA fallback compatível.
        var tentativasSchema = 0
        val resultadoCompativel = consultarShopeeCompativel(
            estendida = {
                repetirConsultaShopee(esperar = { fail("Erro de schema não deve aguardar retry.") }) {
                    tentativasSchema++
                    throw schemaErr
                }
            },
            base = { "query-base-ok" },
        )
        assertEquals(1, tentativasSchema)
        assertEquals("query-base-ok", resultadoCompativel)
    }
}
