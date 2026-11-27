package br.fabricaafiliados.autonomo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PaginaProdutoShopeeTest {
    private var i = 0
    private fun no(texto: String = "", id: String = "") = CandidatoNo(
        indice = i++, resourceId = id, texto = texto, contentDesc = "", hintText = "", className = "android.widget.TextView",
        caixa = CaixaPx(0, 0, 10, 10), clickable = false, editable = false, visible = true, enabled = true,
    )

    @Test
    fun `reconhece a oferta da area de afiliados`() {
        val nos = listOf(
            no(id = "AN_ProductImages_Image_Img"), no("5 variações"), no("11,5%"),
            no("Garrafa Térmica aço inoxidável K-POP BTS BT21 x ARMY com termômetro digital 500ml"),
            no("Afiliados promoveram"), no("Aprenda Com Outros Criadores"),
            no(id = "AN_FullScreenTitleBar_CircleShare_Img"), no(id = "AN_ProductOfferDetail_NavbarShadowPng_Img"),
            no("Compartilhe para Ganhar"),
        )
        val p = PaginaProdutoShopee.identificar(nos, 720)
        assertNotNull(p)
        assertEquals(PaginaProdutoShopee.Tipo.AFILIADO, p!!.tipo)
        assertEquals("Garrafa Térmica aço inoxidável K-POP BTS BT21 x ARMY com termômetro digital 500ml", p.titulo)
        assertEquals("AN_FullScreenTitleBar_CircleShare_Img", p.compartilhar?.resourceId)
    }

    @Test
    fun `tela inicial da shopee nao e pagina de produto`() {
        val nos = listOf(no("Buscar na Shopee"), no("Garrafa Térmica Personalizada 800ml H. Aranha com Nome"))
        assertNull(PaginaProdutoShopee.identificar(nos, 720))
    }
}
