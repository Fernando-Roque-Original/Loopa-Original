package br.fabricaafiliados.autonomo

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class PaginaLojaShopeeTest {
    private fun no(id: String = "", texto: String = "", desc: String = "", caixa: CaixaPx = CaixaPx(0, 0, 100, 100),
        clique: Boolean = false, visivel: Boolean = true, habilitado: Boolean = true) = CandidatoNo(
        0, id, texto, desc, "", "android.view.View", caixa, clique, false, visivel, habilitado)

    /** Identificadores e geometria observados na loja real; sem dados de conta. */
    private fun vitrine() = listOf(
        no("sectionShopHeaderView", caixa = CaixaPx(0, 0, 1080, 558)),
        no("labelShopPageShopName", "Loja\u00a0Exemplo", caixa = CaixaPx(209, 271, 538, 326)),
        no(desc = "shop_page_header_search_bar", caixa = CaixaPx(132, 108, 948, 207)),
        no("buttonActionBarRight", caixa = CaixaPx(948, 102, 1080, 212)),
        no("buttonActionBarIcon", caixa = CaixaPx(959, 102, 1069, 212), clique = true),
        no("buttonActionBarIcon", caixa = CaixaPx(11, 102, 121, 212), clique = true),
        no(desc = "shop_page_product_tab"), no(texto = "Produtos"), no(texto = "Categorias"),
    )

    @Test fun reconheceVitrineESelecionaMenuDaDireitaSemClicarEmVoltar() {
        val p = PaginaLojaShopee.identificar(vitrine(), 1080)!!
        assertEquals("Loja Exemplo", p.titulo)
        assertEquals(959, p.menu!!.caixa.left)
        assertNull(p.compartilhar)
        assertEquals(PaginaBolhaShopee.Tipo.LOJA, PaginaBolhaShopee.identificar(vitrine(), 1080)!!.tipo)
    }
    @Test fun menuAbertoUsaCompartilharDiretamente() {
        val compartilhar = no(texto = "Compartilhar", caixa = CaixaPx(511, 197, 769, 256))
        val p = PaginaLojaShopee.identificar(vitrine() + compartilhar, 1080)!!
        assertEquals(compartilhar, p.compartilhar)
    }
    @Test fun compartilhaLojaTambemPorDescricaoAcessivel() {
        val compartilhar = no(desc = "Compartilhar loja")
        assertEquals(compartilhar, PaginaLojaShopee.identificar(vitrine() + compartilhar, 1080)!!.compartilhar)
        assertFalse(PaginaLojaShopee.ehCompartilhar(no(texto = "Compartilhar produto")))
        assertFalse(PaginaLojaShopee.ehCompartilhar(no(texto = "Não compartilhar")))
    }
    @Test fun headerComPrefixoDePacoteTambemEReconhecido() {
        val nos = vitrine().map { it.copy(resourceId = "com.shopee.br:id/" + it.resourceId) }
        assertNotNull(PaginaLojaShopee.identificar(nos, 1080))
    }
    @Test fun paginaDeProdutoComSecaoDaLojaContinuaSendoProduto() {
        val nos = vitrine() + no("labelProductPageProductName", "Tênis do anúncio")
        assertNull(PaginaLojaShopee.identificar(nos, 1080))
        assertEquals(PaginaBolhaShopee.Tipo.PRODUTO, PaginaBolhaShopee.identificar(nos, 1080)!!.tipo)
    }
    @Test fun ofertaDeAfiliadoNaoViraLoja() {
        val nos = vitrine() + no("AN_ProductOfferDetail_NavbarShadowPng_Img") +
            no(texto = "Tênis confortável para caminhada") + no(texto = "Compartilhe para Ganhar")
        assertNull(PaginaLojaShopee.identificar(nos, 1080))
        assertEquals(PaginaBolhaShopee.Tipo.PRODUTO, PaginaBolhaShopee.identificar(nos, 1080)!!.tipo)
    }
    @Test fun nomeDeLojaEmCardOuNaBuscaNaoBastaParaIdentificarVitrine() {
        assertNull(PaginaLojaShopee.identificar(listOf(no("labelShopPageShopName", "Loja Exemplo")), 1080))
        assertNull(PaginaBolhaShopee.identificar(listOf(no(texto = "Buscar na Shopee"), no(texto = "Produtos")), 1080))
    }
    @Test fun vitrineRoladaAindaEReconhecidaPelaBarraEAbasFixas() {
        for (nome in listOf(no("labelShopPageShopName", "Loja", visivel = false), no("labelShopPageShopName", ""))) {
            val nos = vitrine().filterNot { it.resourceId == "labelShopPageShopName" } + nome
            assertEquals("Loja na Shopee", PaginaLojaShopee.identificar(nos, 1080)!!.titulo)
        }
        assertNull(PaginaLojaShopee.identificar(vitrine(), 0))
    }
    @Test fun cabecalhoRecolhidoSemNomeNemBuscaUsaDuasAbasEspecificasDaLoja() {
        val nos = vitrine().filterNot {
            it.resourceId == "labelShopPageShopName" || it.contentDesc == "shop_page_header_search_bar"
        } + no(desc = "shop_page_category_tab")
        val p = PaginaLojaShopee.identificar(nos, 1080)!!
        assertEquals("Loja na Shopee", p.titulo)
        assertEquals(959, p.menu!!.caixa.left)
    }
    @Test fun semNomeExigeBarraEAbasDeLojaJuntas() {
        assertNull(PaginaLojaShopee.identificar(listOf(no(desc = "shop_page_header_search_bar")), 1080))
        assertNull(PaginaLojaShopee.identificar(listOf(no(desc = "shop_page_product_tab")), 1080))
    }
    @Test fun ignoraMenusInvisiveisDesabilitadosEForaDoCabecalho() {
        val semMenu = vitrine().filterNot { it.resourceId == "buttonActionBarIcon" }
        val falsos = listOf(
            no("buttonActionBarIcon", caixa = CaixaPx(959, 102, 1069, 212), clique = true, visivel = false),
            no("buttonActionBarIcon", caixa = CaixaPx(959, 102, 1069, 212), clique = true, habilitado = false),
            no("buttonActionBarIcon", caixa = CaixaPx(959, 700, 1069, 812), clique = true))
        assertNull(PaginaLojaShopee.identificar(semMenu + falsos, 1080)!!.menu)
    }
    @Test fun encurtadorMantemODestinoDaPaginaEmQueFoiCopiado() {
        val curto = "https://s.shopee.com.br/fixture".toHttpUrl()
        PaginaBolhaShopee.validarLink(PaginaBolhaShopee.Tipo.LOJA, curto)
        PaginaBolhaShopee.validarLink(PaginaBolhaShopee.Tipo.PRODUTO, curto)
        PaginaBolhaShopee.validarLink(PaginaBolhaShopee.Tipo.LOJA, "https://br.shp.ee/fixture".toHttpUrl())
    }
    @Test fun lojaAceitaLinkDiretoESlugMasRecusaLinkDeProdutoCopiadoPorEngano() {
        for (s in listOf("https://shopee.com.br/shop/123456", "https://shopee.com.br/loja_exemplo")) {
            PaginaBolhaShopee.validarLink(PaginaBolhaShopee.Tipo.LOJA, s.toHttpUrl())
        }
        assertThrows(IllegalArgumentException::class.java) {
            PaginaBolhaShopee.validarLink(PaginaBolhaShopee.Tipo.LOJA, "https://shopee.com.br/product/123/456".toHttpUrl())
        }
    }
    @Test fun produtoNaoEnfileiraLojaELinksExternosSaoRecusados() {
        PaginaBolhaShopee.validarLink(PaginaBolhaShopee.Tipo.PRODUTO, "https://shopee.com.br/product/123/456".toHttpUrl())
        assertThrows(IllegalArgumentException::class.java) {
            PaginaBolhaShopee.validarLink(PaginaBolhaShopee.Tipo.PRODUTO, "https://shopee.com.br/shop/123".toHttpUrl())
        }
        assertThrows(IllegalArgumentException::class.java) {
            PaginaBolhaShopee.validarLink(PaginaBolhaShopee.Tipo.LOJA, "https://exemplo.test/loja".toHttpUrl())
        }
    }
}
