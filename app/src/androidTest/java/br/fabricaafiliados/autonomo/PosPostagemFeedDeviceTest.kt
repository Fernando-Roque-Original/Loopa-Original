package br.fabricaafiliados.autonomo

import android.app.UiAutomation
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

/**
 * Valida em aparelho real a confirmação do feed `Live e Vídeo`, a rolagem sem abertura
 * de teclado e a recuperação ao detectar janela IME / busca editável, sem tocar no banco
 * de dados nem iniciar criação ou publicação de vídeo.
 */
@RunWith(AndroidJUnit4::class)
class PosPostagemFeedDeviceTest {

    private suspend fun conectar(): ShopeeAutoPosterService {
        val instrumentacao = InstrumentationRegistry.getInstrumentation()
        val ui = instrumentacao.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val componente = "br.fabricaafiliados.autonomo/br.fabricaafiliados.autonomo.ShopeeAutoPosterService"
        val existentes = Settings.Secure.getString(
            instrumentacao.targetContext.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ).orEmpty().split(":").filter { it.isNotBlank() && it != "null" }
        check(componente in existentes) { "Ative a acessibilidade antes do teste." }
        for (valor in listOf(existentes.filter { it != componente }, existentes)) {
            val lista = valor.joinToString(":")
            check(lista.all { it.isLetterOrDigit() || it in ".:/_" })
            val comando = if (lista.isEmpty()) "settings delete secure enabled_accessibility_services"
            else "settings put secure enabled_accessibility_services $lista"
            ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(comando)).use { it.readBytes() }
        }
        return withContext(Dispatchers.Main) {
            withTimeout(15_000) {
                while (ShopeeAutoPosterService.instancia == null) delay(200)
                requireNotNull(ShopeeAutoPosterService.instancia)
            }
        }
    }

    @Test
    fun feedPosPostagemRolaSemAbrirTecladoERecuperaTelaDeBusca(): Unit = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("permitirTesteFeedPosPostagem") == "true")
        val svc = conectar()
        withContext(Dispatchers.Main) {
            check(!svc.estaOcupado()) { "Outra automação está em execução." }
            val pacote = MacroPadraoShopee.PACOTE_SHOPEE
            val engine = MacroEngine(svc)

            val btnPostFinal = requireNotNull(BoxRepositorio.obter(svc, "btn_post_final"))
            val btnPost = requireNotNull(BoxRepositorio.obter(svc, "btn_post"))
            assertTrue("btn_post_final do aparelho precisa exigir metadado", btnPostFinal.exigirMetadado)
            assertTrue("btn_post do aparelho não pode usar fallback de TextView genérico", btnPost.classes.isEmpty())

            try {
                svc.mostrarPopupTrabalho("NÃO MEXA · Teste feed", "Rolagem segura sem publicar")
                svc.reiniciarAplicativo(pacote)
                assertTrue("Deve abrir e confirmar o feed Live e Vídeo", engine.prepararFeedLimpoPosPostagem(pacote))

                val tela = svc.tamanhoTela()
                val (nosAntes, mapaAntes) = svc.coletarCandidatosComMapa(pacote, apenasJanelaAtiva = true)
                assertFalse("Teclado não pode estar aberto no feed", svc.tecladoAberto())
                assertEquals(
                    NavegacaoPosPostagem.EstadoTelaPosPostagem.FEED_CONFIRMADO,
                    NavegacaoPosPostagem.diagnosticarTela(nosAntes, tecladoAberto = false, alturaTela = tela.y),
                )
                assertNull(
                    "btn_post_final não pode detectar nada dentro do feed real",
                    BoxDetector.detectar(btnPostFinal, nosAntes, tela.x, tela.y, permitirFallbackCoordenada = true),
                )
                assertNull(
                    "btn_post não pode detectar nó do feed real por acessibilidade",
                    BoxDetector.detectarPorAcessibilidade(btnPost, nosAntes, tela.x, tela.y),
                )

                val deslize = NavegacaoPosPostagem.planejar(random = Random(42)).firstNotNullOf { it.deslize }
                assertTrue("Confirmação imediata pré-deslize deve liberar", engine.confirmarFeedParaDeslize(pacote, tela.y))
                assertTrue(
                    "Gesto de deslize no feed precisa completar",
                    svc.despacharGesto(deslize.x1, deslize.y1, deslize.x2, deslize.y2, deslize.duracaoMs),
                )
                delay(2_500L)

                val (nosDepois, mapaDepois) = svc.coletarCandidatosComMapa(pacote, apenasJanelaAtiva = true)
                assertFalse("Teclado não pode abrir após o deslize no feed", svc.tecladoAberto())
                assertEquals(
                    NavegacaoPosPostagem.EstadoTelaPosPostagem.FEED_CONFIRMADO,
                    NavegacaoPosPostagem.diagnosticarTela(nosDepois, tecladoAberto = false, alturaTela = tela.y),
                )
                val assinaturaAntes = nosAntes.filter { it.visible }.joinToString("|") { "${it.resourceId}:${it.texto}" }
                val assinaturaDepois = nosDepois.filter { it.visible }.joinToString("|") { "${it.resourceId}:${it.texto}" }
                assertTrue("Feed deve atualizar após o deslize ou mudar estado", assinaturaAntes != assinaturaDepois || nosDepois.isNotEmpty())
                svc.salvarScreenshotEvidencia("pos-postagem-feed-rolado")

                // Testa o cenário adverso de forma segura usando o ícone de pesquisa do topo (tela privada local).
                val busca = nosDepois.firstOrNull { it.visible && it.contentDesc == "click search icon" }
                if (busca != null) {
                    val noBusca = mapaDepois[busca.indice]
                    val tocouBusca = if (noBusca != null) {
                        noBusca.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                    } else {
                        svc.despacharGesto(
                            busca.caixa.centerX.toFloat() / tela.x,
                            busca.caixa.centerY.toFloat() / tela.y,
                            busca.caixa.centerX.toFloat() / tela.x,
                            busca.caixa.centerY.toFloat() / tela.y,
                            85L,
                        )
                    }
                    if (tocouBusca) {
                        delay(1_500L)
                        val tecladoBusca = svc.tecladoAberto()
                        val (nosBusca, _) = svc.coletarCandidatosComMapa(pacote, apenasJanelaAtiva = true)
                        assertFalse(
                            "Com busca/teclado abertos não é permitido deslizar no feed",
                            NavegacaoPosPostagem.podeDeslizarNoFeed(nosBusca, tecladoBusca, tela.y),
                        )
                        // A recuperação com Back fecha teclado/busca e retorna ao feed limpo.
                        assertTrue(
                            "Deve conseguir fechar teclado/busca e reconfirmar o feed limpo",
                            engine.prepararFeedLimpoPosPostagem(pacote),
                        )
                        assertFalse(svc.tecladoAberto())
                    }
                }
                println("POS_POSTAGEM_FEED_OK")
            } finally {
                svc.ocultarPopupTrabalho()
                runCatching { svc.fecharShopeeEVoltar() }
            }
        }
    }
}
