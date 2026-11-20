package br.fabricaafiliados.autonomo

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class LinkCompartilhadoTest {
    @Test fun resolvePaginaMovelRealComHttpUrlEscapadaSemExecutarJavascript() {
        val html = """<script>var CONFIG={httpUrl:"https:\/\/shopee.com.br\/opaanlp\/1925695008\/58217919368?__mobile__=1\u0026x=2",deepLinkUrl:"shopee://x"};</script>"""
        val destino = LinkShopee.destinoIntermediario(html)!!
        assertEquals("shopee.com.br", destino.host)
        assertEquals("2", destino.queryParameter("x"))
        assertEquals("1925695008" to "58217919368", LinkShopee.ids(destino))
    }
    @Test fun recusaDestinoForaDaShopee() {
        assertNull(LinkShopee.destinoIntermediario("""CONFIG={httpUrl:"https://shopee.com.br.exemplo.net/product/1/2"}"""))
        assertNull(LinkShopee.destinoIntermediario("""CONFIG={httpUrl:"javascript:alert(1)"}"""))
    }
    @Test fun leIdsDeUniversalLinkEDeRedirecionamentoInterno() {
        assertEquals("123" to "456", LinkShopee.ids("https://shopee.com.br/universal-link?shopid=123&itemid=456".toHttpUrl()))
        assertEquals("123" to "456", LinkShopee.ids("https://shopee.com.br/verify?redirect=https%3A%2F%2Fshopee.com.br%2Fproduct%2F123%2F456".toHttpUrl()))
        assertNull(LinkShopee.ids("https://evil.example/product/123/456".toHttpUrl()))
    }
}
