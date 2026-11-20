package br.fabricaafiliados.autonomo

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regressoes de link, preco e fila de compartilhamento.
 *
 * Todas puras: rodam na JVM sem Android.
 */
class LinksEPrecosTest {

    // ---------------------------------------------------------------- BUG-10

    @Test
    fun `shope ee oficial e aceito como anuncio`() {
        // O encurtador que a Shopee Brasil mais usa. Faltava na lista: `anuncio()`
        // so tinha shopee.ee (dois "e") e shp.ee.
        val url = "https://shope.ee/3fX9abc123".toHttpUrl()
        assertTrue("shope.ee precisa ser aceito", LinkShopee.anuncio(url))
        assertEquals(url, LinkShopee.doTexto("Confira https://shope.ee/3fX9abc123"))
    }

    @Test
    fun `dominios curtos antigos continuam aceitos`() {
        assertTrue(LinkShopee.anuncio("https://shp.ee/abc".toHttpUrl()))
        assertTrue(LinkShopee.anuncio("https://shopee.ee/abc".toHttpUrl()))
        assertTrue(LinkShopee.anuncio("https://shopee.com.br/product/1/2".toHttpUrl()))
    }

    @Test
    fun `dominio falso que termina parecido nao e aceito`() {
        // endsWith(".shope.ee") nao pode casar com "shope.ee.exemplo.net".
        for (host in listOf(
            "https://shope.ee.exemplo.net/abc",
            "https://falsoshope.ee/abc",
            "https://shopee.com.br.exemplo.net/product/1/2",
            "http://shope.ee/abc",           // exige HTTPS
        )) {
            assertFalse("$host nao pode ser aceito", LinkShopee.anuncio(host.toHttpUrl()))
        }
    }

    @Test
    fun `http sem tls e recusado mesmo em dominio oficial`() {
        assertNull(LinkShopee.doTexto("veja http://shopee.com.br/product/1/2"))
    }

    // ---------------------------------------------------------------- BUG-15

    private fun conteudo(roteiro: String, legenda: String) = ConteudoUgc(
        roteiro = roteiro,
        legenda = legenda,
        promptVisual = "Hands using the referenced product",
    )

    private val tituloTapete = "Tapete Antiderrapante 60x40 Para Banheiro Absorvente"

    @Test
    fun `dimensao de produto nao e confundida com preco`() {
        // O ramo \b\d{1,5}\s*[x×]\s*\d casava "60x40": titulos reais com medidas
        // faziam a legenda ser recusada com "mencao a preco".
        val c = conteudo(
            "Seque os pés na hora com este tapete absorvente antiderrapante de sessenta por quarenta para banheiro e mantenha o piso sempre seco. Clica no carrinho laranja aqui embaixo",
            "Tapete Antiderrapante 60x40 Para Banheiro Absorvente #banheiro #casa",
        )
        RegrasUgc.validar(c, tituloTapete)
    }

    @Test
    fun `tres dimensoes seguidas tambem sao aceitas`() {
        val c = conteudo(
            "Organize seus itens com esta caixa pratica de trinta por vinte por quinze centimetros e veja cada detalhe deste produto em uso. Clica no carrinho laranja aqui embaixo",
            "Caixa Organizadora 30x20x15 Para Diversos Itens #casa #organizacao",
        )
        RegrasUgc.validar(c, "Caixa Organizadora 30x20x15 Para Diversos Itens")
    }

    @Test
    fun `parcelamento continua sendo recusado`() {
        for (legenda in listOf(
            "Tapete Antiderrapante 60x40 Para Banheiro em 3x sem juros #banheiro #casa",
            "Tapete Antiderrapante 60x40 Para Banheiro 3x de 12 #banheiro #casa",
            "Tapete Antiderrapante 60x40 Para Banheiro 3x 12 #banheiro #casa",
            "Tapete Antiderrapante 60x40 Para Banheiro 3x R$ 12 #banheiro #casa",
            "Tapete Antiderrapante 60x40 Para Banheiro por 49,90 #banheiro #casa",
            "Tapete Antiderrapante 60x40 Para Banheiro barato #banheiro #casa",
            "Tapete Antiderrapante 60x40 Para Banheiro 5 reais #banheiro #casa",
        )) {
            val c = conteudo(
                "Seque os pés na hora com este tapete absorvente antiderrapante de sessenta por quarenta para banheiro e mantenha o piso sempre seco. Clica no carrinho laranja aqui embaixo",
                legenda,
            )
            val e = runCatching { RegrasUgc.validar(c, tituloTapete) }.exceptionOrNull()
            assertNotNull("precisa recusar preco em: $legenda", e)
            assertTrue("motivo errado em '$legenda': ${e?.message}",
                e!!.message!!.contains("preço"))
        }
    }

    @Test
    fun `titulo com medida segue aceito no nome do produto`() {
        // A validacao do nome do produto nao pode ser afetada pela mudanca do preco.
        val c = conteudo(
            "Seque os pés na hora com este tapete absorvente antiderrapante para banheiro e mantenha o piso sempre seco em qualquer canto. Clica no carrinho laranja aqui embaixo",
            "Tapete Antiderrapante Para Banheiro Absorvente #banheiro #casa",
        )
        RegrasUgc.validar(c, tituloTapete)
    }
}
