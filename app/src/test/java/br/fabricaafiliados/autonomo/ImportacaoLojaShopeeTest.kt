package br.fabricaafiliados.autonomo

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class ImportacaoLojaShopeeTest {
    private fun oferta(itemId: String, shopId: String = "1592052667", vendas: Int = 10, comissao: Double = 0.12) = OfertaShopee(
        itemId = itemId,
        shopId = shopId,
        titulo = "Produto $itemId",
        imagem = "https://down-br.img.susercontent.com/file/img$itemId",
        productLink = "https://shopee.com.br/product/$shopId/$itemId",
        offerLink = "https://s.shopee.com.br/aff$itemId",
        preco = 50.0,
        precoMin = 50.0,
        precoMax = 60.0,
        desconto = 20,
        comissao = comissao,
        comissaoLoja = 0.09,
        comissaoShopee = 0.03,
        valorComissao = 50.0 * comissao,
        appExistRate = null,
        appNewRate = null,
        webExistRate = null,
        webNewRate = null,
        vendas = vendas,
        nota = 4.8,
        nomeLoja = "Loja Teste Oficial",
        tipoLoja = "[]",
        categorias = listOf("100532"),
        inicio = null,
        fim = null,
    )

    private class ApiFalsa(
        private val paginas: Map<Int, List<OfertaShopee>> = emptyMap(),
        private val lojasResp: List<LojaOfertaShopee> = emptyList(),
    ) : CatalogoShopee {
        override fun ofertas(itemId: String?, shopId: String?, keyword: String?, page: Int, limit: Int, fresco: Boolean, sortType: Int?, listType: Int?, isAMSSeller: Boolean?, isKeySeller: Boolean?, productCatId: Long?) =
            paginas[page].orEmpty()
        override fun feeds(modo: String) = emptyList<FeedShopee>()
        override fun dadosFeed(id: String, offset: Int, limit: Int) = PaginaFeed(emptyList(), offset, limit, 0, false, 0)
        override fun lojas(keyword: String?, page: Int, sortType: Int?, isKeySeller: Boolean?) = lojasResp
        override fun conversoes(inicio: Long, fim: Long, scrollId: String?) = PaginaConversoes(emptyList(), false, null)
        override fun linkCurto(origem: String, subIds: List<String>) = "https://s.shopee.com.br/x"
    }

    @Test fun identificaLinksDeLojaEShopIdEmVariosFormatos() {
        assertEquals("1592052667", LinkShopee.lojaId("https://shopee.com.br/shop/1592052667".toHttpUrl()))
        assertEquals("1592052667", LinkShopee.lojaId("https://shopee.com.br/shop/1592052667/search".toHttpUrl()))
        assertEquals("1592052667", LinkShopee.lojaId("https://shopee.com.br/loja?shopid=1592052667".toHttpUrl()))
        assertEquals("1592052667", LinkShopee.lojaId("https://shopee.com.br/product/1592052667/58213762841".toHttpUrl()))

        assertEquals("calcados_feetz", LinkShopee.usuarioLoja("https://shopee.com.br/calcados_feetz".toHttpUrl()))
        assertNull(LinkShopee.usuarioLoja("https://shopee.com.br/search?keyword=tenis".toHttpUrl()))
        assertNull(LinkShopee.usuarioLoja("https://shopee.com.br/product/1592052667/58213762841".toHttpUrl()))

        assertTrue(LinkShopee.ehLinkLoja("https://shopee.com.br/calcados_feetz".toHttpUrl()))
        assertTrue(LinkShopee.ehLinkLoja("https://shopee.com.br/shop/1592052667".toHttpUrl()))
        assertFalse(LinkShopee.ehLinkLoja("https://shopee.com.br/product/1592052667/58213762841".toHttpUrl()))
        assertFalse(LinkShopee.ehLinkLoja("https://s.shopee.com.br/20xLKwJWAZ".toHttpUrl()))
    }

    @Test fun extraiShopIdDoHtmlEBuscaPorNomeNaApi() {
        assertEquals("987654", ImportacaoLojaShopee.extrairShopIdDoHtml("""{"data":{"shopid":987654}}"""))
        assertEquals("123456", ImportacaoLojaShopee.extrairShopIdDoHtml("""<a href="/shop/123456">"""))

        val api = ApiFalsa(lojasResp = listOf(LojaOfertaShopee("555111", "Calçados Feetz", 0.15, null)))
        val achada = ImportacaoLojaShopee.buscarLojaPorNomeNaApi(api, "calcados_feetz")
        assertEquals("555111", achada?.shopId)
    }

    @Test fun paginaCatalogoDaLojaDeduplicaEOrdenaPorVendas() {
        val pag1 = (1..50).map { oferta(itemId = (1000 + it).toString(), vendas = it) }
        val pag2 = listOf(
            oferta(itemId = "1050", vendas = 50), // duplicado
            oferta(itemId = "2001", vendas = 500),
            oferta(itemId = "9999", shopId = "99999999", vendas = 999), // outra loja ignorada
        )
        val api = ApiFalsa(paginas = mapOf(1 to pag1, 2 to pag2))
        val resultado = ImportacaoLojaShopee.buscarProdutosDaLoja(
            entradaBruta = "https://shopee.com.br/shop/1592052667",
            api = api,
            resolverLink = { _, _ -> IdentidadeLojaShopee("1592052667") },
        )
        assertEquals("1592052667", resultado.shopId)
        assertEquals("Loja Teste Oficial", resultado.nomeLoja)
        assertEquals(51, resultado.produtos.size)
        assertEquals("2001", resultado.produtos.first().itemId)
    }

    @Test fun falhaComMensagemClaraQuandoSemApiEVitrinePublicaBloqueada() {
        val ex = assertThrows(IllegalStateException::class.java) {
            ImportacaoLojaShopee.buscarProdutosDaLoja(
                entradaBruta = "1592052667",
                api = null,
                resolverLink = { _, _ -> IdentidadeLojaShopee("1592052667") },
                buscarPublico = { emptyList() },
            )
        }
        assertTrue(ex.message.orEmpty().contains("API de Afiliados Shopee"))
    }

    @Test fun marcaCatalogoParcialQuandoPaginaSeguinteFalhaComSystemError() {
        val pag1 = (1..50).map { oferta(itemId = (3000 + it).toString(), vendas = it) }
        val apiParcial = object : CatalogoShopee {
            override fun ofertas(itemId: String?, shopId: String?, keyword: String?, page: Int, limit: Int, fresco: Boolean, sortType: Int?, listType: Int?, isAMSSeller: Boolean?, isKeySeller: Boolean?, productCatId: Long?): List<OfertaShopee> {
                if (page == 1) return pag1
                throw ErroShopeeApi(transitorio = true, mensagem = "Erro temporário na API da Shopee (código 10000). Tente novamente em instantes.")
            }
            override fun feeds(modo: String) = emptyList<FeedShopee>()
            override fun dadosFeed(id: String, offset: Int, limit: Int) = PaginaFeed(emptyList(), offset, limit, 0, false, 0)
            override fun lojas(keyword: String?, page: Int, sortType: Int?, isKeySeller: Boolean?) = emptyList<LojaOfertaShopee>()
            override fun conversoes(inicio: Long, fim: Long, scrollId: String?) = PaginaConversoes(emptyList(), false, null)
            override fun linkCurto(origem: String, subIds: List<String>) = "https://s.shopee.com.br/x"
        }

        val resultado = ImportacaoLojaShopee.buscarProdutosDaLoja(
            entradaBruta = "https://shopee.com.br/shop/1592052667",
            api = apiParcial,
            resolverLink = { _, _ -> IdentidadeLojaShopee("1592052667") },
        )
        assertEquals(50, resultado.produtos.size)
        assertTrue(resultado.catalogoParcial)
        assertTrue(resultado.avisoParcial.orEmpty().contains("Catálogo parcial", ignoreCase = true))
        assertTrue(resultado.avisoParcial.orEmpty().contains("página 2", ignoreCase = true))

        val tituloParcial = DialogoProdutosLoja.formatarTitulo(resultado.nomeLoja, 50, 0, resultado.catalogoParcial)
        assertTrue(tituloParcial.contains("catálogo parcial", ignoreCase = true))
        val tituloCompleto = DialogoProdutosLoja.formatarTitulo(resultado.nomeLoja, 50, 0, catalogoParcial = false)
        assertFalse(tituloCompleto.contains("catálogo parcial", ignoreCase = true))
    }

    @Test fun falhaNaPrimeiraPaginaPropagaErroSemFingirCatalogoParcial() {
        val apiQuebrada = object : CatalogoShopee {
            override fun ofertas(itemId: String?, shopId: String?, keyword: String?, page: Int, limit: Int, fresco: Boolean, sortType: Int?, listType: Int?, isAMSSeller: Boolean?, isKeySeller: Boolean?, productCatId: Long?): List<OfertaShopee> {
                throw ErroShopeeApi(transitorio = true, mensagem = "Erro temporário na API da Shopee (código 10000).")
            }
            override fun feeds(modo: String) = emptyList<FeedShopee>()
            override fun dadosFeed(id: String, offset: Int, limit: Int) = PaginaFeed(emptyList(), offset, limit, 0, false, 0)
            override fun lojas(keyword: String?, page: Int, sortType: Int?, isKeySeller: Boolean?) = emptyList<LojaOfertaShopee>()
            override fun conversoes(inicio: Long, fim: Long, scrollId: String?) = PaginaConversoes(emptyList(), false, null)
            override fun linkCurto(origem: String, subIds: List<String>) = "https://s.shopee.com.br/x"
        }
        assertThrows(ErroShopeeApi::class.java) {
            ImportacaoLojaShopee.buscarProdutosDaLoja(
                entradaBruta = "https://shopee.com.br/shop/1592052667",
                api = apiQuebrada,
                resolverLink = { _, _ -> IdentidadeLojaShopee("1592052667") },
            )
        }
    }
}
