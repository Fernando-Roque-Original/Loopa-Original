package br.fabricaafiliados.autonomo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtecaoTesteTest {
    private fun no(id: String, caixa: CaixaPx) = CandidatoNo(
        indice = 1, resourceId = id, texto = "", contentDesc = "", hintText = "",
        className = "android.view.View", caixa = caixa, clickable = true,
        editable = false, visible = true, enabled = true,
    )

    @Test fun bloqueiaCliqueCegoNoBotaoPostar() {
        val postar = no("com.shopee.br:id/btn_post", CaixaPx(256, 2174, 1036, 2308))
        assertFalse(ProtecaoTeste.permiteGesto(listOf(postar), 1080, 2340, .85f, .93f, .85f, .93f))
    }

    @Test fun falhaFechadoSemArvoreOuSemLimitesDoBotao() {
        assertFalse(ProtecaoTeste.permiteGesto(emptyList(), 1080, 2340, .5f, .5f, .5f, .5f))
        val postar = no("com.shopee.br:id/btn_post", CaixaPx(0, 0, 0, 0))
        assertFalse(ProtecaoTeste.permiteGesto(listOf(postar), 1080, 2340, .5f, .5f, .5f, .5f))
    }

    @Test fun protegeRodapeQuandoFormularioEstaVisivel() {
        val legenda = no("com.shopee.br:id/et_caption", CaixaPx(20, 200, 1000, 400))
        assertFalse(ProtecaoTeste.permiteGesto(listOf(legenda), 1080, 2340, .5f, .93f, .5f, .93f))
        assertTrue(ProtecaoTeste.permiteGesto(listOf(legenda), 1080, 2340, .5f, .3f, .5f, .3f))
    }

    @Test fun permiteProximoNaGaleriaSemBotaoPostar() {
        val proximo = no("com.shopee.br:id/tv_pick_next", CaixaPx(835, 2219, 1047, 2296))
        assertTrue(ProtecaoTeste.permiteGesto(listOf(proximo), 1080, 2340, .87f, .96f, .87f, .96f))
    }
}
