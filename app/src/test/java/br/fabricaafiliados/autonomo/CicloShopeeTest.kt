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
        clickable: Boolean = true,
        editable: Boolean = false,
        focused: Boolean = false,
        className: String = "android.widget.FrameLayout",
        hintText: String = "",
    ) = CandidatoNo(
        indice = idx,
        resourceId = id,
        texto = texto,
        contentDesc = desc,
        hintText = hintText,
        className = className,
        caixa = caixa,
        clickable = clickable,
        editable = editable,
        visible = visible,
        enabled = enabled,
        focused = focused,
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
    fun popupWhatsappBloqueiaDeslizeMesmoComFeedVisivelPorBaixo() {
        val feed = listOf(cand(0, desc = "click top right create icon"))
        val popup = listOf(cand(1, texto = "Compartilhar"), cand(2, texto = "WhatsApp"))
        assertEquals(
            NavegacaoPosPostagem.EstadoTelaPosPostagem.COMPARTILHAMENTO_ABERTO,
            NavegacaoPosPostagem.diagnosticarTela(feed + popup, tecladoAberto = false),
        )
        assertFalse(NavegacaoPosPostagem.podeDeslizarNoFeed(feed + popup, tecladoAberto = false))
        assertTrue(NavegacaoPosPostagem.publicacaoJaConcluidaNaTela(popup))
        // Após Voltar, só o feed confirmado permite retomar a rolagem.
        assertTrue(NavegacaoPosPostagem.podeDeslizarNoFeed(feed, tecladoAberto = false))
    }

    @Test
    fun compartilharDoFeedELegendaSobreWhatsappNaoSaoPopup() {
        val feed = listOf(
            cand(0, desc = "click top right create icon"),
            cand(1, desc = "Compartilhar"),
            cand(2, texto = "Veja as novidades no WhatsApp"),
            cand(3, texto = "WhatsApp", visible = false),
        )
        assertFalse(NavegacaoPosPostagem.temCompartilhamentoAberto(feed))
        assertTrue(NavegacaoPosPostagem.podeDeslizarNoFeed(feed, tecladoAberto = false))
    }

    @Test
    fun reconhecePainelDoSistemaERotulosDeCompartilhamentoPosEnvio() {
        for (alvo in listOf(
            cand(0, texto = "WhatsApp Business"),
            cand(0, desc = "Compartilhar no WhatsApp"),
            cand(0, texto = "Compartilhe seu vídeo"),
            cand(0, texto = "Compartilhar com"),
            cand(0, id = "android:id/resolver_list"),
            cand(0, id = "com.shopee.br.dfpluginshopee7:id/share_panel"),
        )) {
            assertTrue(NavegacaoPosPostagem.temCompartilhamentoAberto(listOf(alvo)))
            assertFalse(NavegacaoPosPostagem.podeDeslizarNoFeed(listOf(alvo), tecladoAberto = false))
        }
        // O editor ainda aberto nunca deve ser considerado publicação concluída.
        val editor = listOf(cand(1, id = "com.shopee.br:id/btn_post"), cand(2, texto = "WhatsApp"))
        assertFalse(NavegacaoPosPostagem.publicacaoJaConcluidaNaTela(editor))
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
                assertTrue("Deslize deve permanecer acima do rodapé de comentário: ${d.y1}", d.y1 <= 0.72f)
                assertTrue("Duração natural do gesto: ${d.duracaoMs}", d.duracaoMs in 280L..470L)
            }
        }
    }

    @Test
    fun publicacaoJaConcluidaNaTelaDistinguiraFeedOuHomeDaTelaDePublicacao() {
        val naPublicacao = listOf(
            cand(0, id = "com.shopee.br.dfpluginshopee16:id/btn_post", texto = "Postar"),
            cand(1, id = "com.shopee.br.dfpluginshopee16:id/et_caption", texto = "legenda", editable = true),
        )
        assertTrue(NavegacaoPosPostagem.estaEmTelaDePublicacao(naPublicacao))
        assertFalse(NavegacaoPosPostagem.publicacaoJaConcluidaNaTela(naPublicacao))

        val deVoltaAoFeed = listOf(
            cand(0, desc = "click top right create icon"),
            cand(1, id = "com.shopee.br.dfpluginshopee7:id/tv_send_message", texto = "Diga alguma coisa..."),
        )
        assertFalse(NavegacaoPosPostagem.estaEmTelaDePublicacao(deVoltaAoFeed))
        assertTrue(NavegacaoPosPostagem.publicacaoJaConcluidaNaTela(deVoltaAoFeed))

        val deVoltaAHome = listOf(
            cand(0, desc = "tab_bar_button_video_and_live", texto = "Live e Vídeo"),
            cand(1, id = "com.shopee.br:id/homepage_main_recycler"),
        )
        assertTrue(NavegacaoPosPostagem.publicacaoJaConcluidaNaTela(deVoltaAHome))
        assertFalse(NavegacaoPosPostagem.estaNoFeedLiveEVideo(deVoltaAHome))
    }

    @Test
    fun diagnosticarTelaBloqueiaTecladoECampoEditavelEPermiteAdesivoPassivoDaLive() {
        val feedLimpo = listOf(
            cand(0, desc = "click top right create icon"),
            cand(1, desc = "click 0 tab", texto = "Vídeos"),
            cand(2, desc = "click 2 tab", texto = "Para você"),
        )
        assertEquals(
            NavegacaoPosPostagem.EstadoTelaPosPostagem.FEED_CONFIRMADO,
            NavegacaoPosPostagem.diagnosticarTela(feedLimpo, tecladoAberto = false)
        )
        assertTrue(NavegacaoPosPostagem.podeDeslizarNoFeed(feedLimpo, tecladoAberto = false))

        // Adesivo informativo passivo do topo de Live (visto na árvore real) não bloqueia o feed.
        val adesivoPassivoLive = cand(
            idx = 37,
            texto = "Último Cupom 20:00",
            hintText = "\u00a0",
            className = "android.widget.EditText",
            caixa = CaixaPx(286, 385, 873, 735),
            clickable = false,
            editable = true,
            focused = false,
        )
        assertTrue(NavegacaoPosPostagem.podeDeslizarNoFeed(feedLimpo + adesivoPassivoLive, tecladoAberto = false))

        // Se o teclado (IME) estiver aberto, é proibido deslizar.
        assertEquals(
            NavegacaoPosPostagem.EstadoTelaPosPostagem.TECLADO_ABERTO,
            NavegacaoPosPostagem.diagnosticarTela(feedLimpo, tecladoAberto = true)
        )
        assertFalse(NavegacaoPosPostagem.podeDeslizarNoFeed(feedLimpo, tecladoAberto = true))

        // Caixa de comentário aberta / focada ou na parte inferior bloqueia deslize mesmo antes do IME subir.
        val caixaComentario = cand(
            idx = 80,
            id = "com.shopee.br:id/et_comment",
            className = "android.widget.EditText",
            hintText = "Diga alguma coisa...",
            caixa = CaixaPx(32, 1320, 900, 1430),
            clickable = true,
            editable = true,
            focused = true,
        )
        assertEquals(
            NavegacaoPosPostagem.EstadoTelaPosPostagem.SOBREPOSICAO_EDITAVEL,
            NavegacaoPosPostagem.diagnosticarTela(feedLimpo + caixaComentario, tecladoAberto = false)
        )
        assertFalse(NavegacaoPosPostagem.podeDeslizarNoFeed(feedLimpo + caixaComentario, tecladoAberto = false))

        // Home da Shopee não é feed confirmado para deslize.
        val home = listOf(
            cand(0, desc = "tab_bar_button_video_and_live"),
            cand(1, id = "com.shopee.br:id/homepage_main_recycler"),
        )
        assertEquals(
            NavegacaoPosPostagem.EstadoTelaPosPostagem.HOME_SHOPEE,
            NavegacaoPosPostagem.diagnosticarTela(home, tecladoAberto = false)
        )
        assertFalse(NavegacaoPosPostagem.podeDeslizarNoFeed(home, tecladoAberto = false))
    }
}
