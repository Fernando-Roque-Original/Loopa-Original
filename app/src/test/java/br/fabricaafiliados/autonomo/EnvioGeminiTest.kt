package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class EnvioGeminiTest {
    private fun no(indice: Int, caixa: CaixaPx, desc: String = "", id: String = "") = CandidatoNo(
        indice, id, "", desc, "", "android.view.View", caixa,
        clickable = false, editable = false, visible = true, enabled = true,
    )
    private val send = no(44, CaixaPx(877, 1326, 954, 1403), "Send")

    @Test fun composeNaoClicavelUsaRotuloIdentificadoDentroDoContainer() {
        val container = no(21, CaixaPx(849, 1298, 981, 1430), id =
            "com.google.android.googlequicksearchbox:id/assistant_robin_input_send_button_compose")
        assertEquals(send, EnvioGemini.localizar(listOf(container, send)))
    }
    @Test fun ausenteDesabilitadoOuInvisivelNaoAutorizaEnvio() {
        assertNull(EnvioGemini.localizar(emptyList()))
        assertNull(EnvioGemini.localizar(listOf(send.copy(enabled = false))))
        assertNull(EnvioGemini.localizar(listOf(send.copy(visible = false))))
        assertNull(EnvioGemini.localizar(listOf(send.copy(contentDesc = "Enviar feedback"))))
    }
    @Test fun doisBotoesSeparadosSaoRecusadosAntesDeArmarEnvio() {
        try {
            EnvioGemini.localizar(listOf(send, send.copy(indice = 45, caixa = CaixaPx(10, 10, 60, 60))))
            fail("Não deve escolher um envio arbitrariamente.")
        } catch (e: IllegalStateException) { assertTrue(e.message!!.contains("ambíguo")) }
    }

    @Test fun monitorDetectaVideoProntoGerandoRecusaERespostaSemVideo() {
        val box = CaixaPx(10, 10, 500, 100)
        val player = no(1, box, desc = "Video Player", id = "com.google.android.googlequicksearchbox:id/assistant_robin_toucan_video_gen_player")
        assertEquals(EstadoMonitorGemini.VideoPronto, MonitorGemini.avaliar(listOf(player)))

        val gerando = no(2, box, id = "com.google.android.googlequicksearchbox:id/assistant_robin_toucan_working_header_text")
            .copy(texto = "Gerando vídeo…")
        assertEquals(EstadoMonitorGemini.Gerando, MonitorGemini.avaliar(listOf(gerando)))

        val recusaCota = no(3, box, id = "com.google.android.googlequicksearchbox:id/assistant_robin_text")
            .copy(texto = "You\u2019ve reached your video generation limit until Nov 21, 16:30.")
        val estadoRecusa = MonitorGemini.avaliar(listOf(recusaCota))
        assertTrue(estadoRecusa is EstadoMonitorGemini.Recusa)
        assertTrue((estadoRecusa as EstadoMonitorGemini.Recusa).ehLimiteCota)

        val textoSemVideo = no(4, box, id = "com.google.android.googlequicksearchbox:id/assistant_robin_text")
            .copy(texto = "Desculpe, no momento só posso ajudar com descrições em texto sobre este produto.")
        val estadoTexto = MonitorGemini.avaliar(listOf(textoSemVideo))
        assertTrue(estadoTexto is EstadoMonitorGemini.RespostaSemVideo)
    }

    @Test fun avisoDeVideoProntoSemPlayerNuncaConfirmaFalhaNemAutorizaOutroPedido() {
        for (texto in listOf("Your video is ready!", "Seu vídeo está pronto!", "Vídeo pronto")) {
            val resposta = no(1, CaixaPx(10, 10, 500, 100), id = "app:id/assistant_robin_text").copy(texto = texto)
            assertEquals(EstadoMonitorGemini.Gerando, MonitorGemini.avaliar(listOf(resposta)))
        }
    }

    @Test fun monitorNaoConfundeCampoEditavelComMensagemEnviadaEDetectaDialogoShare() {
        val box = CaixaPx(10, 10, 500, 100)
        val editavel = no(1, box).copy(editable = true, texto = "Referência da solicitação: FAB137-C1.")
        assertFalse(MonitorGemini.mensagemUsuarioVisivel(listOf(editavel), "Referência da solicitação: FAB137-C1.", "FAB137-C1"))
        assertTrue(MonitorGemini.promptAindaNoCampo(listOf(editavel), "FAB137-C1"))

        val enviada = no(2, box, id = "com.google.android.googlequicksearchbox:id/assistant_robin_user_message_text")
            .copy(texto = "Create a single 10-second vertical 9:16 video...")
        assertTrue(MonitorGemini.mensagemUsuarioVisivel(listOf(enviada), "Referência da solicitação: FAB137-C1.", "FAB137-C1"))

        val msgShare = no(3, box).copy(texto = "This content was automatically added from another app. Share with Gemini?")
        val btnShare = no(4, box, id = "android:id/button1").copy(clickable = true, texto = "Share")
        assertEquals(btnShare, MonitorGemini.botaoConfirmarShare(listOf(msgShare, btnShare)))
    }
}
