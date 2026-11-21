package br.fabricaafiliados.autonomo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CicloShopeeTest {

    private fun cand(
        idx: Int,
        texto: String = "",
        desc: String = "",
        id: String = "",
        caixa: CaixaPx = CaixaPx(140, 420, 940, 1820),
        visible: Boolean = true,
        enabled: Boolean = true,
    ) = CandidatoNo(
        indice = idx,
        resourceId = id,
        texto = texto,
        contentDesc = desc,
        hintText = "",
        className = "android.widget.FrameLayout",
        caixa = caixa,
        clickable = true,
        editable = false,
        visible = visible,
        enabled = enabled,
    )

    @Test
    fun rotuloShopeeAceitaShopeeENuncaCasaComNossoApp() {
        assertTrue(RecentesShopee.ehRotuloShopee("Shopee"))
        assertTrue(RecentesShopee.ehRotuloShopee("Ícone do app Shopee"))
        assertTrue(RecentesShopee.ehRotuloShopee("Shopee, recente"))
        assertTrue(RecentesShopee.ehRotuloShopee("com.shopee.br"))

        assertFalse(RecentesShopee.ehRotuloShopee("Fábrica Shopee Autônoma"))
        assertFalse(RecentesShopee.ehRotuloShopee("Fabrica Shopee"))
        assertFalse(RecentesShopee.ehRotuloShopee("Fábrica Afiliados"))
        assertFalse(RecentesShopee.ehRotuloShopee("Shopee Seller"))
        assertFalse(RecentesShopee.ehRotuloShopee("Chrome - Shopee"))
        assertFalse(RecentesShopee.ehRotuloShopee(""))
    }

    @Test
    fun encontrarCardShopeeIgnoraFabricaEBarraDeStatusEPegaMaiorCard() {
        val nos = listOf(
            cand(0, desc = "Fábrica Shopee Autônoma", caixa = CaixaPx(100, 350, 980, 1900)),
            cand(1, texto = "Shopee", caixa = CaixaPx(20, 10, 160, 60)), // barra de status
            cand(2, texto = "Shopee", caixa = CaixaPx(480, 340, 620, 390)), // rótulo pequeno
            cand(3, desc = "Shopee", caixa = CaixaPx(150, 400, 930, 1850)), // TaskView completo
        )
        val escolhido = RecentesShopee.encontrarCardShopee(nos, 1080, 2340)
        assertNotNull(escolhido)
        assertEquals(3, escolhido!!.indice)
    }

    @Test
    fun encontrarCardShopeeRetornaNullQuandoSoExisteNossoApp() {
        val nos = listOf(
            cand(0, texto = "Fábrica Shopee Autônoma", desc = "Fábrica Shopee Autônoma"),
            cand(1, desc = "WhatsApp"),
        )
        assertNull(RecentesShopee.encontrarCardShopee(nos, 1080, 2340))
    }

    @Test
    fun gestoFecharCardSobeEmCarrosselLargoEVaiParaLadoEmGradeEstreita() {
        val largo = CaixaPx(140, 420, 940, 1820)
        val gestoLargo = RecentesShopee.gestoFecharCard(largo, 1080, 2340)
        assertTrue("Carrossel horizontal deve deslizar para cima", gestoLargo.y1 > 0.50f && gestoLargo.y2 < 0.15f)
        assertEquals(gestoLargo.x1, gestoLargo.x2, 0.001f)

        val estreitoEsquerda = CaixaPx(40, 400, 500, 1200)
        val gestoGrade = RecentesShopee.gestoFecharCard(estreitoEsquerda, 1080, 2340)
        assertTrue("Card estreito à esquerda deve deslizar para fora", gestoGrade.x2 < 0.10f)
        assertEquals(gestoGrade.y1, gestoGrade.y2, 0.001f)
    }

    @Test
    fun cardParcialmenteForaDaTelaPedeCentralizacaoAntesDeArrastar() {
        val naEsquerda = CaixaPx(-400, 420, 260, 1820)
        assertTrue(RecentesShopee.cardPrecisaCentralizar(naEsquerda, 1080))
        val centralizar = RecentesShopee.gestoCentralizarCard(naEsquerda, 1080)
        assertTrue("Card à esquerda precisa deslizar para a direita", centralizar.x2 > centralizar.x1)

        val centralizado = CaixaPx(140, 420, 940, 1820)
        assertFalse(RecentesShopee.cardPrecisaCentralizar(centralizado, 1080))
    }

    @Test
    fun acaoFecharReconheceRotulosComunsDeAcessibilidade() {
        assertTrue(RecentesShopee.ehAcaoFechar("Fechar"))
        assertTrue(RecentesShopee.ehAcaoFechar("Dispensar app"))
        assertTrue(RecentesShopee.ehAcaoFechar("Dismiss"))
        assertFalse(RecentesShopee.ehAcaoFechar("Tela dividida"))
        assertFalse(RecentesShopee.ehAcaoFechar(null))
    }

    @Test
    fun deveExecutarPosPostagemRespeitaModoTesteSeguroETesteCurtoDaHome() {
        val passosCompletos = MacroPadraoShopee.obterPassos()
        assertTrue(NavegacaoPosPostagem.deveExecutarPosPostagem(MacroPadraoShopee.PACOTE_SHOPEE, passosCompletos, false))
        assertFalse(NavegacaoPosPostagem.deveExecutarPosPostagem(MacroPadraoShopee.PACOTE_SHOPEE, passosCompletos, true))
        assertFalse(NavegacaoPosPostagem.deveExecutarPosPostagem(MacroPadraoShopee.PACOTE_SHOPEE, passosCompletos.take(1), false))
        assertFalse(NavegacaoPosPostagem.deveExecutarPosPostagem("com.outro.app", passosCompletos, false))
    }

    @Test
    fun estaNoFeedLiveEVideoDistingueFeedDeHome() {
        val home = listOf(cand(0, texto = "Live e Vídeo", desc = "tab_bar_button_video_and_live"))
        assertFalse(NavegacaoPosPostagem.estaNoFeedLiveEVideo(home))

        val feed = home + cand(1, desc = "click top right create icon")
        assertTrue(NavegacaoPosPostagem.estaNoFeedLiveEVideo(feed))
    }

    @Test
    fun planoPosPostagemSomaExatamenteUmMinutoComDeslizesHumanizadosNaAreaCentral() {
        for (seed in 1..10) {
            val plano = NavegacaoPosPostagem.planejar(
                duracaoTotalMs = NavegacaoPosPostagem.DURACAO_PADRAO_MS,
                random = Random(seed),
            )
            val totalMs = plano.sumOf { it.pausaAntesMs + (it.deslize?.duracaoMs ?: 0L) }
            assertEquals("Seed $seed deve totalizar 60s exatos", 60_000L, totalMs)

            val deslizes = plano.mapNotNull { it.deslize }
            assertTrue("Seed $seed deve ter ao menos 4 deslizes em 1 min", deslizes.size >= 4)
            assertNull("Última ação deve apenas concluir o tempo restante sem deslizar", plano.last().deslize)

            for (acao in plano) {
                val d = acao.deslize ?: continue
                assertTrue(acao.pausaAntesMs in NavegacaoPosPostagem.PAUSA_MIN_MS..NavegacaoPosPostagem.PAUSA_MAX_MS)
                assertTrue("x1 na área central segura: ${d.x1}", d.x1 in 0.38f..0.62f)
                assertTrue("x2 na área central segura: ${d.x2}", d.x2 in 0.38f..0.62f)
                assertTrue("Deslize vertical para cima: ${d.y1} -> ${d.y2}", d.y1 > 0.65f && d.y2 < 0.35f)
                assertTrue("Duração natural do gesto: ${d.duracaoMs}", d.duracaoMs in 280L..470L)
            }
        }
    }
}
